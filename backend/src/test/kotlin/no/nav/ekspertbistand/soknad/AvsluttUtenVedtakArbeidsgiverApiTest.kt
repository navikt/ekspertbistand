package no.nav.ekspertbistand.soknad

import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.plugins.di.*
import io.ktor.server.testing.*
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.altinn.AltinnTilgangerClientResponse
import no.nav.ekspertbistand.altinn3Ressursid
import no.nav.ekspertbistand.configureServer
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.mockAltinnTilganger
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.SoknadAvsluttetUtenVedtakTable
import no.nav.ekspertbistand.saksbehandling.nesteSaksnummer
import org.jetbrains.exposed.v1.datetime.CurrentDate
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class AvsluttUtenVedtakArbeidsgiverApiTest {

    private val orgnr = "987654321"
    private val stier = listOf("avslutt-uten-vedtak", "avslutt-uten-vedtak/brev-pdf")

    private fun tilgangTil(orgnr: String) = AltinnTilgangerClientResponse(
        isError = false,
        hierarki = emptyList(),
        orgNrTilTilganger = mapOf(orgnr to setOf(altinn3Ressursid)),
        tilgangTilOrgNr = mapOf(altinn3Ressursid to setOf(orgnr)),
    )

    private val ingenTilgang = AltinnTilgangerClientResponse(
        isError = false,
        hierarki = emptyList(),
        orgNrTilTilganger = emptyMap(),
        tilgangTilOrgNr = emptyMap(),
    )

    private fun ApplicationTestBuilder.konfigurer(
        jdbcDatabase: Database,
        altinnResponse: AltinnTilgangerClientResponse,
        onConvert: (String) -> Unit = {},
    ) {
        mockAltinnTilganger(altinnResponse)
        client = createClient {
            install(ContentNegotiation) { json() }
        }
        val altinnTilgangerClient = AltinnTilgangerClient(
            defaultHttpClient = client,
            tokenExchanger = successTokenXTokenExchanger,
        )
        application {
            dependencies {
                provide { jdbcDatabase }
                provide<TokenXTokenIntrospector> {
                    MockTokenIntrospector {
                        if (it == "faketoken") mockIntrospectionResponse.withPid("42") else null
                    }
                }
                provide { altinnTilgangerClient }
                provide { DokumentService(StubPdfKonverterer(onConvert = onConvert)) }
            }
            configureAuthentication()
            configureServer()
            configureAvsluttUtenVedtakArbeidsgiverApiV1()
        }
    }

    @Test
    fun `trukket søknad gir avslutningen`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, tilgangTil(orgnr))
        val soknadId = settInnAvsluttet(database, Arsak.SOKNAD_TRUKKET)

        with(client.get("/api/soknad/v1/$soknadId/avslutt-uten-vedtak") { bearerAuth("faketoken") }) {
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(
                AvsluttUtenVedtakArbeidsgiverDto(
                    arsak = Arsak.SOKNAD_TRUKKET,
                    dato = "11. desember 2026",
                    deltakerNavn = "Ansatt Navn",
                    virksomhetsnavn = "Testbedrift AS",
                    soknadssum = "9\u00A0000",
                ),
                body<AvsluttUtenVedtakArbeidsgiverDto>(),
            )
        }
    }

    @Test
    fun `avvist søknad gir årsaken avvist`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, tilgangTil(orgnr))
        val soknadId = settInnAvsluttet(database, Arsak.SOKNAD_AVVIST)

        with(client.get("/api/soknad/v1/$soknadId/avslutt-uten-vedtak") { bearerAuth("faketoken") }) {
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(Arsak.SOKNAD_AVVIST, body<AvsluttUtenVedtakArbeidsgiverDto>().arsak)
        }
    }

    @Test
    fun `ukjent soknad gir 404`() = testApplicationWithDatabase { testDb ->
        konfigurer(testDb.config.jdbcDatabase, tilgangTil(orgnr))

        stier.forEach { sti ->
            with(client.get("/api/soknad/v1/${UUID.randomUUID()}/$sti") { bearerAuth("faketoken") }) {
                assertEquals(HttpStatusCode.NotFound, status, sti)
            }
        }
    }

    @Test
    fun `utlopt tilgang for arbeidsgiver gir 404`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, tilgangTil(orgnr))
        val soknadId = settInnAvsluttet(database, tilgangUtlopt = true)

        stier.forEach { sti ->
            with(client.get("/api/soknad/v1/$soknadId/$sti") { bearerAuth("faketoken") }) {
                assertEquals(HttpStatusCode.NotFound, status, sti)
                assertEquals("søknad ikke funnet", bodyAsText(), sti)
            }
        }
    }

    @Test
    fun `uten altinn-tilgang gir 403 ogsa uten avslutning`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, ingenTilgang)
        val avsluttet = settInnAvsluttet(database)
        val ikkeAvsluttet = transaction(database) { settInnSoknadMedSak(tilgangUtlopt = false) }.first

        listOf(avsluttet, ikkeAvsluttet).forEach { soknadId ->
            stier.forEach { sti ->
                with(client.get("/api/soknad/v1/$soknadId/$sti") { bearerAuth("faketoken") }) {
                    assertEquals(HttpStatusCode.Forbidden, status, sti)
                }
            }
        }
    }

    @Test
    fun `soknad som ikke er avsluttet uten vedtak gir 404`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, tilgangTil(orgnr))
        val soknadId = transaction(database) { settInnSoknadMedSak(tilgangUtlopt = false) }.first

        stier.forEach { sti ->
            with(client.get("/api/soknad/v1/$soknadId/$sti") { bearerAuth("faketoken") }) {
                assertEquals(HttpStatusCode.NotFound, status, sti)
                assertEquals("avslutning uten vedtak ikke funnet", bodyAsText(), sti)
            }
        }
    }

    @Test
    fun `brev-pdf gir brevet til arbeidsgiver usladdet og publiserer ingen eventer`() =
        testApplicationWithDatabase { testDb ->
            val database = testDb.config.jdbcDatabase
            val html = StringBuilder()
            konfigurer(database, tilgangTil(orgnr), onConvert = { html.append(it) })
            val soknadId = settInnAvsluttet(database, Arsak.SOKNAD_AVVIST)

            with(client.get("/api/soknad/v1/$soknadId/avslutt-uten-vedtak/brev-pdf") { bearerAuth("faketoken") }) {
                assertEquals(HttpStatusCode.OK, status)
                assertEquals(ContentType.Application.Pdf, contentType()?.withoutParameters())
                val disposition = headers[HttpHeaders.ContentDisposition]!!
                assertTrue(disposition.startsWith("attachment"))
                assertContains(disposition, "soknad-avvist-arbeidsgiver.pdf")
                assertEquals("%PDF-mock", bodyAsText())
            }

            assertContains(html, "Mottaker: Testbedrift AS")
            assertContains(html, "Lagret til arbeidsgiver")
            assertFalse(html.contains("Lagret til deltaker"), "brevet har bare teksten til arbeidsgiver")
            assertContains(html, "11. desember 2026")
            assertTrue(transaction(database) { QueuedEvents.selectAll().empty() })
        }

    private fun settInnAvsluttet(
        database: Database,
        arsak: Arsak = Arsak.SOKNAD_TRUKKET,
        tilgangUtlopt: Boolean = false,
    ): UUID = transaction(database) {
        val (soknadId, sakId) = settInnSoknadMedSak(tilgangUtlopt)
        SoknadAvsluttetUtenVedtakTable.insert {
            it[SoknadAvsluttetUtenVedtakTable.sakId] = sakId
            it[SoknadAvsluttetUtenVedtakTable.arsak] = arsak.name
            it[tekstDeltaker] = "Lagret til deltaker"
            it[tekstArbeidsgiver] = "Lagret til arbeidsgiver"
            it[avsluttetAvIdent] = "Z999999"
            it[avsluttetAvNavn] = "Navn Z999999"
            it[tidspunkt] = Instant.parse("2026-12-10T23:30:00Z")
        }
        soknadId
    }

    private fun settInnSoknadMedSak(tilgangUtlopt: Boolean): Pair<UUID, UUID> {
        val soknadId = UUID.randomUUID()
        SoknadTable.insert {
            it[id] = soknadId
            it[virksomhetsnavn] = "Testbedrift AS"
            it[virksomhetsnummer] = orgnr
            it[opprettetAv] = "42"
            it[kontaktpersonNavn] = ""
            it[kontaktpersonEpost] = ""
            it[kontaktpersonTelefon] = ""
            it[ansattFnr] = ""
            it[ansattNavn] = "Ansatt Navn"
            it[ekspertNavn] = ""
            it[ekspertVirksomhet] = ""
            it[ekspertKompetanse] = ""
            it[behovForBistand] = ""
            it[behovForBistandBegrunnelse] = ""
            it[behovForBistandTilrettelegging] = ""
            it[behovForBistandEstimertKostnad] = "9000"
            it[behovForBistandTimer] = ""
            it[behovForBistandStartdato] = CurrentDate
            it[navKontaktPerson] = ""
            it[beliggenhetsadresse] = ""
            it[status] = "trukket"
            if (tilgangUtlopt) it[arbeidsgiverTilgangTil] = Clock.System.now() - 1.days
        }
        val sakId = SakTable.insertReturning {
            it[SakTable.soknadId] = soknadId
            it[status] = Saksstatus.SOKNAD_TRUKKET.name
            it[kildeTilBehandling] = KildeTilBehandling.EKSPERTBISTAND.name
            it[saksnummer] = nesteSaksnummer()
        }.single()[SakTable.sakId]
        return soknadId to sakId
    }
}
