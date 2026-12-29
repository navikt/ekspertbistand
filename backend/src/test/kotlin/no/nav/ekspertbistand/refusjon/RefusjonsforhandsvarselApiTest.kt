package no.nav.ekspertbistand.refusjon

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.*
import io.ktor.server.testing.ApplicationTestBuilder
import no.nav.common.audit_log.cef.CefMessage
import no.nav.common.audit_log.log.AuditLogger
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.altinn.AltinnTilgangerClientResponse
import no.nav.ekspertbistand.altinn3Ressursid
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.clamav.ClamAvClient
import no.nav.ekspertbistand.configureServer
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.entraproxy.EntraBerikelseCache
import no.nav.ekspertbistand.entraproxy.EntraProxyClient
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.handlers.SendRefusjonsforhandsvarsel
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.mockAltinnTilganger
import no.nav.ekspertbistand.mocks.mockEntraProxyFull
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreFattetVedtak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.*
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import no.nav.ekspertbistand.vedlegg.SluttrapportTable
import no.nav.ekspertbistand.vedlegg.VedleggTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.jdbc.*
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class RefusjonsforhandsvarselApiTest {
    private val orgnr = "987654321"
    private val ident = "A123456"
    private val pdf = "%PDF-1.7\n%%EOF".toByteArray()
    private val staffToken = "staff-token"
    private val arbeidsgiverToken = "arbeidsgiver-token"

    private fun staff(sak: LagretSak, kravId: UUID) =
        "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/$kravId/forhandsvarsel"
    private fun arbeidsgiver(sak: LagretSak, kravId: UUID) =
        "/api/soknad/v1/${sak.soknadId}/refusjon/$kravId/forhandsvarsel"

    private fun opprett(database: Database): Pair<LagretSak, UUID> {
        val sak = lagreSoknadOgSak(database, behandlendeEnhet = "1234")
        transaction(database) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[status] = Saksstatus.INNVILGET.name
                it[saksbehandlerIdent] = ident
                it[saksbehandlerNavn] = "Saksbehandler"
            }
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) { it[status] = SoknadStatus.godkjent.name }
            lagreFattetVedtak(sak.sakId, ForelopigUtfall.INNVILGE, 1000)
            SluttrapportTable.insert { it[sakId] = sak.sakId; it[status] = SluttrapportStatus.BEKREFTET.name }
        }
        val kravId = RefusjonDb(database).lagreRefusjonskrav(
            sak.soknadId, orgnr, "42", 500, listOf(RefusjonsfilInput("faktura.pdf", pdf)),
        )
        transaction(database) {
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                it[status] = RefusjonskravStatuskode.KONTROLLERT.name
            }
        }
        return sak to kravId
    }

    private class Audit : AuditLogger {
        val meldinger = mutableListOf<CefMessage>()
        override fun log(message: CefMessage) { meldinger += message }
        override fun log(message: String) = error("Ikke i bruk")
    }

    private fun ApplicationTestBuilder.oppsett(
        database: Database, arbeidsgivertilgang: Boolean = true,
        enheter: String = """[{"enhetnummer":"1234","navn":"Nav Test"}]""",
        grupper: String = """[{"rolle":"0000-CA-Ekspertbistand_Saksbehandler"}]""",
        populasjonStatus: HttpStatusCode = HttpStatusCode.NoContent,
        skann: () -> String = { "OK" },
    ): Audit {
        mockEntraProxyFull(enheterProvider = { enheter }, grupperProvider = { grupper })
        mockAltinnTilganger(AltinnTilgangerClientResponse(
            false, emptyList(),
            if (arbeidsgivertilgang) mapOf(orgnr to setOf(altinn3Ressursid)) else emptyMap(),
            if (arbeidsgivertilgang) mapOf(altinn3Ressursid to setOf(orgnr)) else emptyMap(),
        ))
        externalServices {
            hosts(TilgangsmaskinClient.ingress) {
                routing {
                    post("/api/v1/kjerne") {
                        if (populasjonStatus == HttpStatusCode.Forbidden) {
                            call.respondText(
                                """{"title":"AVVIST","status":403,"begrunnelse":"Mangler persontilgang"}""",
                                ContentType.Application.Json, populasjonStatus,
                            )
                        } else call.respond(populasjonStatus)
                    }
                }
            }
            hosts("http://clamav.test") {
                routing {
                    post("/api/v2/scan") {
                        val resultat = skann()
                        call.respondText(
                            """[{"filename":"svar.pdf","result":"$resultat"}]""",
                            ContentType.Application.Json,
                            if (resultat == "ERROR") HttpStatusCode.ServiceUnavailable else HttpStatusCode.OK,
                        )
                    }
                }
            }
        }
        client = createClient { install(ContentNegotiation) { json() } }
        val http = client
        val audit = Audit()
        application {
            dependencies {
                provide { database }
                provide<HttpClient> { http }
                provide<AzureAdTokenProvider> { successAzureAdTokenProvider }
                provide<AzureAdTokenExchanger> {
                    object : AzureAdTokenExchanger {
                        override suspend fun exchange(target: String, userToken: String) = TokenResponse.Success("obo-token", 3600)
                    }
                }
                provide(EntraProxyClient::class)
                provide { EntraBerikelseCache(resolve()) }
                provide(TilgangsmaskinClient::class)
                provide { ArcSightAuditClient(auditLogger = audit) }
                provide {
                    AltinnTilgangerClient(
                        tokenExchanger = successTokenXTokenExchanger,
                        defaultHttpClient = http,
                    )
                }
                provide { ClamAvClient(defaultHttpClient = http, endpoint = "http://clamav.test/api/v2/scan") }
                provide { DokumentService(StubPdfKonverterer()) }
                provide<AzureAdTokenIntrospector> {
                    MockAzureAdIntrospector { if (it == staffToken) mockAzureAdIntrospectionResponse.withNavIdent(ident) else null }
                }
                provide<TokenXTokenIntrospector> {
                    MockTokenIntrospector { if (it == arbeidsgiverToken) mockIntrospectionResponse.withPid("42") else null }
                }
            }
            configureAuthentication()
            configureServer()
            configureRefusjonsforhandsvarselApiV1()
        }
        return audit
    }

    private suspend fun ApplicationTestBuilder.bestillOgSend(database: Database, sak: LagretSak, kravId: UUID) {
        val response = client.post(staff(sak, kravId)) {
            bearerAuth(staffToken)
            contentType(ContentType.Application.Json)
            setBody(RefusjonsforhandsvarselRequest("Utgiftene oppfyller ikke vilkårene."))
        }
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
        val event = transaction(database) {
            QueuedEvents.selectAll().map { it.tilQueuedEvent() }
                .last { it.eventData is EventData.RefusjonskravForhandsvarselBestilt }
        }
        assertIs<EventHandledResult.Success>(
            SendRefusjonsforhandsvarsel(DokumentService(StubPdfKonverterer()), database)
                .handle(Event(event.id, assertIs<EventData.RefusjonskravForhandsvarselBestilt>(event.eventData))),
        )
    }

    private suspend fun ApplicationTestBuilder.svar(
        sak: LagretSak, kravId: UUID, tekst: String = "Nye opplysninger", filer: List<ByteArray> = emptyList(),
    ) = client.post("${arbeidsgiver(sak, kravId)}/svar") {
        bearerAuth(arbeidsgiverToken)
        setBody(MultiPartFormDataContent(formData {
            append("tekst", tekst)
            filer.forEachIndexed { index, bytes ->
                append("filer", bytes, Headers.build {
                    append(HttpHeaders.ContentType, "application/pdf")
                    append(HttpHeaders.ContentDisposition, "filename=\"svar-$index.pdf\"")
                })
            }
        }))
    }

    @Test
    fun `arbeidsgiver kan svare og laste ned bare egne svarfiler mens staff-oppslag auditeres`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val audit = oppsett(database)
        val (sak, kravId) = opprett(database)
        val (annenSak, annetKravId) = opprett(database)
        bestillOgSend(database, sak, kravId)
        val response = svar(sak, kravId, filer = listOf(pdf))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val dto = client.get(arbeidsgiver(sak, kravId)) { bearerAuth(arbeidsgiverToken) }.body<RefusjonsforhandsvarselDto>()
        assertEquals("Nye opplysninger", dto.svar?.tekst)
        val vedleggId = assertNotNull(dto.svar).vedlegg.single().id
        listOf(staff(sak, kravId), "${staff(sak, kravId)}/brev", "${staff(sak, kravId)}/svar/vedlegg/$vedleggId").forEach { sti ->
            val antall = audit.meldinger.size
            val hentet = client.get(sti) { bearerAuth(staffToken) }
            assertEquals(HttpStatusCode.OK, hentet.status)
            assertTrue(audit.meldinger.size > antall)
            assertContains(hentet.headers[HttpHeaders.CacheControl].orEmpty(), "no-store")
        }
        assertEquals(HttpStatusCode.OK,
            client.get("${arbeidsgiver(sak, kravId)}/svar/vedlegg/$vedleggId") { bearerAuth(arbeidsgiverToken) }.status)
        assertEquals(HttpStatusCode.NotFound,
            client.get("${arbeidsgiver(annenSak, annetKravId)}/svar/vedlegg/$vedleggId") { bearerAuth(arbeidsgiverToken) }.status)
        assertEquals(HttpStatusCode.NotFound,
            client.get(arbeidsgiver(annenSak, kravId)) { bearerAuth(arbeidsgiverToken) }.status)
        assertEquals(HttpStatusCode.Conflict, svar(sak, kravId).status)
    }

    @Test
    fun `arbeidsgivertilgang kontrolleres før varsel eller filer kan leses eller skrives`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        oppsett(database, arbeidsgivertilgang = false)
        val (sak, kravId) = opprett(database)
        listOf("", "/brev", "/svar/vedlegg/${UUID.randomUUID()}").forEach { sti ->
            assertEquals(HttpStatusCode.Forbidden,
                client.get("${arbeidsgiver(sak, kravId)}$sti") { bearerAuth(arbeidsgiverToken) }.status)
        }
        assertEquals(HttpStatusCode.Forbidden, svar(sak, kravId).status)
        assertEquals(HttpStatusCode.Unauthorized, client.get(arbeidsgiver(sak, kravId)).status)
    }

    @Test
    fun `manglende rolle avvises på alle staff-endepunkter`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        oppsett(database, grupper = "[]")
        val (sak, kravId) = opprett(database)
        assertEquals(HttpStatusCode.Forbidden, client.get(staff(sak, kravId)) { bearerAuth(staffToken) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("${staff(sak, kravId)}/brev") { bearerAuth(staffToken) }.status)
        assertEquals(HttpStatusCode.Forbidden,
            client.get("${staff(sak, kravId)}/svar/vedlegg/${UUID.randomUUID()}") { bearerAuth(staffToken) }.status)
    }

    @Test
    fun `feil i populasjonstilgang stopper oppslag`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val audit = oppsett(database, populasjonStatus = HttpStatusCode.ServiceUnavailable)
        val (sak, kravId) = opprett(database)
        assertEquals(HttpStatusCode.ServiceUnavailable,
            client.get(staff(sak, kravId)) { bearerAuth(staffToken) }.status)
        assertTrue(audit.meldinger.isEmpty())
    }

    @Test
    fun `avvist enhet og persontilgang auditeres som Deny for alle dokumentoppslag`() {
        listOf(true, false).forEach { manglerEnhet ->
            testApplicationWithDatabase { db ->
                val database = db.config.jdbcDatabase
                val audit = oppsett(
                    database,
                    enheter = if (manglerEnhet) "[]" else """[{"enhetnummer":"1234","navn":"Nav Test"}]""",
                    populasjonStatus = if (manglerEnhet) HttpStatusCode.NoContent else HttpStatusCode.Forbidden,
                )
                val (sak, kravId) = opprett(database)
                listOf("", "/brev", "/svar/vedlegg/${UUID.randomUUID()}").forEach { sti ->
                    val antall = audit.meldinger.size
                    assertEquals(HttpStatusCode.Forbidden,
                        client.get("${staff(sak, kravId)}$sti") { bearerAuth(staffToken) }.status)
                    assertEquals(antall + 1, audit.meldinger.size)
                    assertContains(audit.meldinger.last().toString(), "flexString1=Deny")
                }
            }
        }
    }

    @Test
    fun `ugyldig svar eller filer lagrer ingenting og 4000 tegn og fem filer er tillatt`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        oppsett(database)
        val (sak, kravId) = opprett(database)
        bestillOgSend(database, sak, kravId)
        assertEquals(HttpStatusCode.BadRequest, svar(sak, kravId, tekst = "x".repeat(4001)).status)
        assertEquals(HttpStatusCode.BadRequest, svar(sak, kravId, tekst = " ").status)
        assertEquals(HttpStatusCode.BadRequest, svar(sak, kravId, filer = listOf("ikke pdf".toByteArray())).status)
        assertEquals(HttpStatusCode.BadRequest, svar(sak, kravId, filer = List(6) { pdf }).status)
        assertEquals(HttpStatusCode.PayloadTooLarge,
            svar(sak, kravId, filer = listOf(ByteArray(10 * 1024 * 1024 + 1) { 37 })).status)
        transaction(database) { assertTrue(RefusjonsforhandsvarselSvarTable.selectAll().empty()) }
        assertEquals(HttpStatusCode.Created, svar(sak, kravId, tekst = "x".repeat(4000), filer = List(5) { pdf }).status)
    }

    @Test
    fun `infisert fil og skanningsfeil lagrer verken svar filer eller svarevent`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        var skanneresultat = "FOUND"
        oppsett(database, skann = { skanneresultat })
        val (sak, kravId) = opprett(database)
        bestillOgSend(database, sak, kravId)
        assertEquals(HttpStatusCode.UnprocessableEntity, svar(sak, kravId, filer = listOf(pdf)).status)
        skanneresultat = "ERROR"
        val skanningsfeil = svar(sak, kravId, filer = listOf(pdf))
        assertEquals(HttpStatusCode.ServiceUnavailable, skanningsfeil.status)
        assertEquals("Virusskanning feilet. Prøv igjen.", skanningsfeil.body<Map<String, String>>()["message"])
        transaction(database) {
            assertTrue(RefusjonsforhandsvarselSvarTable.selectAll().empty())
            assertTrue(VedleggTable.selectAll().where { VedleggTable.forhandsvarselSvarId.isNotNull() }.empty())
            assertTrue(QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
                .none { it is EventData.RefusjonskravForhandsvarselBesvart })
        }
        skanneresultat = "OK"
        assertEquals(HttpStatusCode.Created, svar(sak, kravId, filer = listOf(pdf)).status)
    }

    @Test
    fun `svar som stenges under skanning avvises uten delvis lagring`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        oppsett(database, skann = {
            transaction(database) { registrerRefusjonsvurderingSending(kravId, 900, Clock.System.now()) }
            "OK"
        })
        bestillOgSend(database, sak, kravId)
        assertEquals(HttpStatusCode.Conflict, svar(sak, kravId, filer = listOf(pdf)).status)
        transaction(database) {
            assertTrue(RefusjonsforhandsvarselSvarTable.selectAll().empty())
            assertTrue(VedleggTable.selectAll().where { VedleggTable.forhandsvarselSvarId.isNotNull() }.empty())
        }
    }
}
