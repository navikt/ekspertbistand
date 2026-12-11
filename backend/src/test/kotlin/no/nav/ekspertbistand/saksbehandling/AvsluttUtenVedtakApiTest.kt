package no.nav.ekspertbistand.saksbehandling

import io.ktor.client.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.plugins.di.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.configureServer
import no.nav.ekspertbistand.entraproxy.EntraBerikelseCache
import no.nav.ekspertbistand.entraproxy.EntraProxyClient
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.mocks.mockEntraProxyFull
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.soknad.encodeStringList
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class AvsluttUtenVedtakApiTest {

    private val navIdent = "Z123456"
    private val annenSaksbehandler = "Z999999"
    private val gyldigToken = "valid-azure-token"
    private val fnr = "12058512345"

    private val saksbehandlerGrupper = """[{ "rolle": "${Role.SAKSBEHANDLER.groupId}" }]"""
    private val beslutterGrupper = """[{ "rolle": "${Role.BESLUTTER.groupId}" }]"""

    private val egenEnhet = "1234"
    private val annenEnhet = "5678"
    private val egneEnheter = """[{ "enhetnummer": "$egenEnhet", "navn": "Nav Test" }]"""

    private fun url(sakId: Any) = "/api/saksbehandling/v1/saker/$sakId/avslutt-uten-vedtak"

    private fun avsluttUtenVedtak(
        arsak: String = "SOKNAD_TRUKKET",
        tekstDeltaker: String = "  Til deltaker  ",
        tekstArbeidsgiver: String = "  Til arbeidsgiver  ",
    ) = """{ "arsak": "$arsak", "tekstDeltaker": ${Json.encodeToString(tekstDeltaker)}, "tekstArbeidsgiver": ${Json.encodeToString(tekstArbeidsgiver)} }"""

    // Vellykket

    @Test
    fun `trukket gir 202 og publiserer SoknadAvsluttetUtenVedtak uten å endre saken`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db)
        val oppsett = oppsett(db)

        val response = oppsett.send(url(sakId), avsluttUtenVedtak())

        assertEquals(HttpStatusCode.Accepted, response.status)
        val event = assertIs<EventData.SoknadAvsluttetUtenVedtak>(hentEvents(db).single())
        assertEquals(sakId.toString(), event.sakId)
        assertEquals(SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET, event.arsak)
        assertEquals("Til deltaker", event.tekstDeltaker)
        assertEquals("Til arbeidsgiver", event.tekstArbeidsgiver)
        assertEquals(navIdent, event.avsluttetAvIdent)
        assertTrue(event.avsluttetAvNavn.isNotBlank())
        assertEquals(SakDomain.Status.UNDER_BEHANDLING, event.sak.status)
        assertEquals("Nav Test", event.sak.behandlendeEnhetNavn)
        assertEquals("Eksempel Bedrift AS", event.soknad.virksomhet.virksomhetsnavn)
        assertEquals(fnr, event.soknad.ansatt.fnr)
        assertIngenEndring(db, sakId, Saksstatus.UNDER_BEHANDLING)
    }

    @Test
    fun `avvist gir arsak SOKNAD_AVVIST`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db)
        val oppsett = oppsett(db)

        assertEquals(HttpStatusCode.Accepted, oppsett.send(url(sakId), avsluttUtenVedtak(arsak = "SOKNAD_AVVIST")).status)

        assertEquals(SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST, assertIs<EventData.SoknadAvsluttetUtenVedtak>(hentEvents(db).single()).arsak)
    }

    @Test
    fun `sak hos beslutter kan avsluttes av saksbehandleren`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db, status = Saksstatus.TIL_BESLUTNING)
        val oppsett = oppsett(db)

        assertEquals(HttpStatusCode.Accepted, oppsett.send(url(sakId), avsluttUtenVedtak()).status)

        val event = assertIs<EventData.SoknadAvsluttetUtenVedtak>(hentEvents(db).single())
        assertEquals(SakDomain.Status.TIL_BESLUTNING, event.sak.status)
        assertIngenEndring(db, sakId, Saksstatus.TIL_BESLUTNING)
    }

    // Tilgang

    @Test
    fun `uten token gir 401`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db)
        val oppsett = oppsett(db)

        val response = oppsett.client.post(url(sakId)) {
            contentType(ContentType.Application.Json)
            setBody(avsluttUtenVedtak())
        }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertTrue(hentEvents(db).isEmpty())
    }

    @Test
    fun `beslutterrolle gir 403`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db)
        val oppsett = oppsett(db, grupper = beslutterGrupper)

        assertEquals(HttpStatusCode.Forbidden, oppsett.send(url(sakId), avsluttUtenVedtak()).status)
        assertEquals(0, oppsett.tilgangsmaskinKall)
        assertTrue(hentEvents(db).isEmpty())
    }

    @Test
    fun `ukjent sak gir 404`() = testApplicationWithDatabase { db ->
        val oppsett = oppsett(db)

        assertEquals(HttpStatusCode.NotFound, oppsett.send(url(UUID.randomUUID()), avsluttUtenVedtak()).status)
    }

    @Test
    fun `sak på annen enhet gir 403`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db, behandlendeEnhet = annenEnhet)
        val oppsett = oppsett(db)

        val response = oppsett.send(url(sakId), avsluttUtenVedtak())

        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals(IKKE_TILGANG_ENHET, response.kode())
        assertEquals(0, oppsett.tilgangsmaskinKall)
        assertTrue(hentEvents(db).isEmpty())
    }

    @Test
    fun `avslag fra Tilgangsmaskinen gir 403`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db)
        val oppsett = oppsett(db, tilgangsmaskinSvar = {
            it.respondText(avvistBody, ContentType.Application.ProblemJson, HttpStatusCode.Forbidden)
        })

        val response = oppsett.send(url(sakId), avsluttUtenVedtak())

        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals(1, oppsett.tilgangsmaskinKall)
        assertTrue(hentEvents(db).isEmpty())
    }

    @Test
    fun `Arena-sak gir 409`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db, kilde = KildeTilBehandling.ARENA)
        val oppsett = oppsett(db)

        val response = oppsett.send(url(sakId), avsluttUtenVedtak())

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals(SAK_UGYLDIG_KILDE, response.kode())
        assertTrue(hentEvents(db).isEmpty())
    }

    @Test
    fun `annen saksbehandler på saken gir 403`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db, saksbehandlerIdent = annenSaksbehandler)
        val oppsett = oppsett(db)

        val response = oppsett.send(url(sakId), avsluttUtenVedtak())

        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals(IKKE_TILDELT_SAK, response.kode())
        assertTrue(hentEvents(db).isEmpty())
    }

    // Status

    @Test
    fun `sak som ikke kan avsluttes gir 409`() = testApplicationWithDatabase { db ->
        val oppsett = oppsett(db)
        listOf(
            Saksstatus.OPPRETTET,
            Saksstatus.INNVILGET,
            Saksstatus.AVSLATT,
            Saksstatus.AVSLUTTET,
            Saksstatus.SOKNAD_TRUKKET,
            Saksstatus.SOKNAD_AVVIST,
        ).forEach { status ->
            val sakId = lagreSak(db, status = status)

            val response = oppsett.send(url(sakId), avsluttUtenVedtak())

            assertEquals(HttpStatusCode.Conflict, response.status, status.name)
            assertEquals(SAK_UGYLDIG_STATUS, response.kode(), status.name)
        }
        assertTrue(hentEvents(db).isEmpty())
    }

    // Validering

    @Test
    fun `ugyldig kropp gir 400`() = testApplicationWithDatabase { db ->
        val sakId = lagreSak(db)
        val oppsett = oppsett(db)

        listOf(
            "{}",
            avsluttUtenVedtak(arsak = "UKJENT"),
            avsluttUtenVedtak(tekstDeltaker = "   "),
            avsluttUtenVedtak(tekstArbeidsgiver = ""),
            avsluttUtenVedtak(tekstDeltaker = "x".repeat(MAKS_TEKST_LENGDE + 1)),
        ).forEach { body ->
            assertEquals(HttpStatusCode.BadRequest, oppsett.send(url(sakId), body).status, body.take(80))
        }
        assertTrue(hentEvents(db).isEmpty())
    }

    private val avvistBody = """{ "title": "AVVIST_STRENGT_FORTROLIG_ADRESSE", "status": 403, "brukerIdent": "$fnr", "navIdent": "$navIdent", "begrunnelse": "Nei", "kanOverstyres": false }"""

    private suspend fun HttpResponse.kode(): String? =
        Json.parseToJsonElement(bodyAsText()).jsonObject["kode"]?.jsonPrimitive?.content

    private class Oppsett(
        val client: HttpClient,
        private val token: String,
        private val tilgangsmaskinTeller: () -> Int,
    ) {
        val tilgangsmaskinKall get() = tilgangsmaskinTeller()

        suspend fun send(url: String, body: String): HttpResponse = client.post(url) {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    private fun ApplicationTestBuilder.oppsett(
        db: TestDatabase,
        grupper: String = saksbehandlerGrupper,
        tilgangsmaskinSvar: suspend (io.ktor.server.application.ApplicationCall) -> Unit = {
            it.respond(HttpStatusCode.NoContent)
        },
    ): Oppsett {
        var tilgangsmaskinKall = 0

        mockEntraProxyFull(
            enheterProvider = { egneEnheter },
            grupperProvider = { grupper },
        )
        externalServices {
            hosts(TilgangsmaskinClient.ingress) {
                routing {
                    post("/api/v1/kjerne") {
                        tilgangsmaskinKall++
                        tilgangsmaskinSvar(call)
                    }
                }
            }
        }

        val client = createClient {
            install(ContentNegotiation) { json() }
        }

        application {
            dependencies {
                provide<AzureAdTokenProvider> { successAzureAdTokenProvider }
                provide<AzureAdTokenExchanger> {
                    object : AzureAdTokenExchanger {
                        override suspend fun exchange(target: String, userToken: String) =
                            TokenResponse.Success("obo-token", 3600)
                    }
                }
                provide<HttpClient> { client }
                provide<Database> { db.config.jdbcDatabase }
                provide(EntraProxyClient::class)
                provide<EntraBerikelseCache> { EntraBerikelseCache(resolve()) }
                provide(TilgangsmaskinClient::class)
                provide<ArcSightAuditClient> { ArcSightAuditClient(auditLogger = NoopAuditLogger) }
                provide<AzureAdTokenIntrospector> {
                    MockAzureAdIntrospector {
                        if (it == gyldigToken) mockAzureAdIntrospectionResponse.withNavIdent(navIdent) else null
                    }
                }
            }

            configureAuthentication()
            configureAvsluttUtenVedtakApiV1()
            configureServer()
        }

        return Oppsett(client, gyldigToken) { tilgangsmaskinKall }
    }

    private object NoopAuditLogger : no.nav.common.audit_log.log.AuditLogger {
        override fun log(message: no.nav.common.audit_log.cef.CefMessage) = Unit
        override fun log(message: String) = Unit
    }

    private fun lagreSoknad(db: TestDatabase): UUID {
        val soknadId = UUID.randomUUID()
        transaction(db.config.jdbcDatabase) {
            SoknadTable.insert {
                it[id] = soknadId
                it[virksomhetsnummer] = "123456780"
                it[virksomhetsnavn] = "Eksempel Bedrift AS"
                it[kontaktpersonNavn] = "Kontaktperson NN"
                it[kontaktpersonEpost] = "kontaktperson@bedrift.no"
                it[kontaktpersonTelefon] = "41519999"
                it[ansattFnr] = fnr
                it[ansattNavn] = "Ansatt NN"
                it[ekspertNavn] = "Ekspert NN"
                it[ekspertVirksomhet] = "ErgoConsult AS"
                it[ekspertKompetanse] = "Ergoterapeut"
                it[ekspertGodkjentUtdanningEllerAutorisasjon] = encodeStringList(listOf("Autorisert ergoterapeut"))
                it[ekspertRelevantKompetanse] = encodeStringList(listOf("Arbeidsplassvurdering"))
                it[behovForBistand] = "Arbeidsplassvurdering"
                it[behovForBistandBegrunnelse] = "Langvarig skulderplage"
                it[behovForBistandEstimertKostnad] = "9999"
                it[behovForBistandTimer] = "16"
                it[behovForBistandTilrettelegging] = "Høydejustert bord"
                it[behovForBistandStartdato] = LocalDate(2026, 11, 22)
                it[navKontaktPerson] = "Navkontaktperson NN"
                it[opprettetAv] = "98765432109"
                it[status] = SoknadStatus.innsendt.name
            }
        }
        return soknadId
    }

    private fun lagreSak(
        db: TestDatabase,
        status: Saksstatus = Saksstatus.UNDER_BEHANDLING,
        saksbehandlerIdent: String = navIdent,
        behandlendeEnhet: String = egenEnhet,
        kilde: KildeTilBehandling = KildeTilBehandling.EKSPERTBISTAND,
    ): UUID = transaction(db.config.jdbcDatabase) {
        SakTable.insert {
            it[soknadId] = lagreSoknad(db)
            it[this.status] = status.name
            it[kildeTilBehandling] = kilde.name
            it[saksnummer] = nesteSaksnummer()
            it[this.behandlendeEnhet] = behandlendeEnhet
            it[this.saksbehandlerIdent] = saksbehandlerIdent
            it[saksbehandlerNavn] = "Navn $saksbehandlerIdent"
        }[SakTable.sakId]
    }

    private fun hentEvents(db: TestDatabase): List<EventData> =
        transaction(db.config.jdbcDatabase) {
            QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
        }

    /** Lagringen gjøres av handleren, så endepunktet skal ikke endre `sak` eller `soknad_avsluttet_uten_vedtak`. */
    private fun assertIngenEndring(db: TestDatabase, sakId: UUID, status: Saksstatus) =
        transaction(db.config.jdbcDatabase) {
            val sak = SakTable.selectAll().where { SakTable.sakId eq sakId }.single()
            assertEquals(status.name, sak[SakTable.status])
            assertTrue(SoknadAvsluttetUtenVedtakTable.selectAll().where { SoknadAvsluttetUtenVedtakTable.sakId eq sakId }.empty())
        }
}
