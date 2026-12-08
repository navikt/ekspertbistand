package no.nav.ekspertbistand.refusjon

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
import no.nav.ekspertbistand.dokument.pdf.PdfKonverterer
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.mockAltinnTilganger
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreFattetVedtak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class RefusjonsvedtakArbeidsgiverApiTest {
    private val orgnr = "987654321"
    private val tidspunkt = Instant.parse("2026-04-04T22:30:00Z")
    private val stier = listOf("", "/brevutkast-pdf")

    @Test
    fun `viser endelig utfall og belop uten interne opplysninger`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, true, StubPdfKonverterer())
        val (sak, _) = opprettGodkjent(database, Refusjonsutfall.GODKJENN_REDUSERT)
        with(client.get(sti(sak.soknadId, "")) { bearerAuth("faketoken") }) {
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(
                RefusjonsvedtakArbeidsgiverDto(
                    Refusjonsutfall.GODKJENN_REDUSERT, 800, "2026-04-05", "Dette er den godkjente begrunnelsen.",
                ),
                body<RefusjonsvedtakArbeidsgiverDto>(),
            )
            assertTrue(headers[HttpHeaders.CacheControl].orEmpty().contains("no-store"))
            assertFalse(bodyAsText().contains("Saksbehandler"))
            assertFalse(bodyAsText().contains("Beslutter"))
            assertFalse(bodyAsText().contains("Z111111"))
        }
    }

    @Test
    fun `full godkjenning viser hele belopet`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, true, StubPdfKonverterer())
        val (sak, _) = opprettGodkjent(database, Refusjonsutfall.GODKJENN)
        val response = client.get(sti(sak.soknadId, "")) { bearerAuth("faketoken") }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            RefusjonsvedtakArbeidsgiverDto(Refusjonsutfall.GODKJENN, 1000, "2026-04-05", null),
            response.body<RefusjonsvedtakArbeidsgiverDto>(),
        )
    }

    @Test
    fun `brevutkast bruker vedtaket og referert vurdering ikke siste vurdering`() =
        testApplicationWithDatabase { testDb ->
            val database = testDb.config.jdbcDatabase
            val html = StringBuilder()
            konfigurer(database, true, StubPdfKonverterer(onConvert = { html.append(it) }))
            val (sak, kravId) = opprettGodkjent(database, Refusjonsutfall.GODKJENN_REDUSERT)
            transaction(database) {
                ForelopigRefusjonsvurderingTable.insert {
                    it[refusjonskravId] = kravId
                    it[versjon] = 2
                    it[eventId] = 3
                    it[utfall] = Refusjonsutfall.GODKJENN.name
                    it[godkjentBelop] = 100_000
                    it[innstiltAvIdent] = "Z333333"
                    it[innstiltAvNavn] = "Feil saksbehandler"
                    it[sendtTidspunkt] = tidspunkt
                }
            }
            with(client.get(sti(sak.soknadId, "/brevutkast-pdf")) { bearerAuth("faketoken") }) {
                assertEquals(HttpStatusCode.OK, status)
                assertEquals(ContentType.Application.Pdf, contentType()?.withoutParameters())
                assertTrue(headers[HttpHeaders.ContentDisposition].orEmpty().contains("attachment"))
                assertTrue(headers[HttpHeaders.ContentDisposition].orEmpty().contains("vedtak-refusjon.pdf"))
                assertTrue(headers[HttpHeaders.CacheControl].orEmpty().contains("no-store"))
                assertEquals("%PDF-mock", bodyAsText())
            }
            assertTrue(html.contains("Utkast. Teksten i brevet er ikke ferdig."))
            assertTrue(html.contains("<h1>Vedtak - refusjon</h1>"))
            assertFalse(html.contains("Foreløpig vurdering - refusjon"))
            assertTrue(html.contains("800 kroner"))
            assertTrue(html.contains("5. april 2026"))
            assertTrue(html.contains("Dette er den godkjente begrunnelsen."))
            assertFalse(html.contains("Feil saksbehandler"))
        }

    @Test
    fun `krever autentisering og gyldig id`() = testApplicationWithDatabase { testDb ->
        konfigurer(testDb.config.jdbcDatabase, true, StubPdfKonverterer())
        stier.forEach { slutt ->
            assertEquals(HttpStatusCode.Unauthorized, client.get(sti(UUID.randomUUID(), slutt)).status)
            assertEquals(
                HttpStatusCode.BadRequest,
                client.get("/api/soknad/v1/ugyldig/refusjon/vedtak$slutt") { bearerAuth("faketoken") }.status,
            )
        }
    }

    @Test
    fun `nekter tilgang til annen virksomhet og skjuler om vedtak finnes`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, false, StubPdfKonverterer())
        val (sak, _) = opprettGodkjent(database, Refusjonsutfall.GODKJENN)
        val utenVedtak = lagreSoknadOgSak(database)
        listOf(sak.soknadId, utenVedtak.soknadId).forEach { soknadId ->
            stier.forEach { slutt ->
                assertEquals(
                    HttpStatusCode.Forbidden,
                    client.get(sti(soknadId, slutt)) { bearerAuth("faketoken") }.status,
                )
            }
        }
    }

    @Test
    fun `ukjent soknad og utlopt arbeidsgivertilgang gir 404`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, true, StubPdfKonverterer())
        val (sak, _) = opprettGodkjent(database, Refusjonsutfall.GODKJENN)
        transaction(database) {
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) {
                it[arbeidsgiverTilgangTil] = Clock.System.now() - 1.days
            }
        }
        listOf(sak.soknadId, UUID.randomUUID()).forEach { soknadId ->
            stier.forEach { slutt ->
                assertEquals(
                    HttpStatusCode.NotFound,
                    client.get(sti(soknadId, slutt)) { bearerAuth("faketoken") }.status,
                )
            }
        }
    }

    @Test
    fun `interne statuser gir ikke tilgang til vedtak eller brev`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, true, StubPdfKonverterer())
        val (sak, kravId) = opprettGodkjent(database, Refusjonsutfall.GODKJENN)
        RefusjonskravStatuskode.entries.filter {
            it !in setOf(RefusjonskravStatuskode.GODKJENT, RefusjonskravStatuskode.AVSLATT)
        }.forEach { status ->
            transaction(database) {
                RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) { it[RefusjonskravTable.status] = status.name }
            }
            stier.forEach { slutt ->
                assertEquals(
                    HttpStatusCode.NotFound,
                    client.get(sti(sak.soknadId, slutt)) { bearerAuth("faketoken") }.status,
                    status.name,
                )
            }
        }
    }

    @Test
    fun `Arena og eldre godkjent krav vises ikke`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, true, StubPdfKonverterer())
        val (sak, _) = opprettGodkjent(database, Refusjonsutfall.GODKJENN)
        transaction(database) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) { it[kildeTilBehandling] = KildeTilBehandling.ARENA.name }
        }
        stier.forEach { slutt ->
            assertEquals(
                HttpStatusCode.NotFound,
                client.get(sti(sak.soknadId, slutt)) { bearerAuth("faketoken") }.status,
            )
        }
        transaction(database) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[kildeTilBehandling] = KildeTilBehandling.EKSPERTBISTAND.name
            }
            RefusjonskravTable.insert {
                it[sakId] = sak.sakId
                it[belopOre] = 100_000
                it[status] = RefusjonskravStatuskode.MOTTATT.name
                it[opprettet] = Clock.System.now() + 1.days
            }
        }
        stier.forEach { slutt ->
            assertEquals(
                HttpStatusCode.NotFound,
                client.get(sti(sak.soknadId, slutt)) { bearerAuth("faketoken") }.status,
            )
        }
    }

    @Test
    fun `PDF-feil gir 503 uten aa returnere et tomt brev`() = testApplicationWithDatabase { testDb ->
        val database = testDb.config.jdbcDatabase
        konfigurer(database, true, StubPdfKonverterer(onConvert = { error("PDF utilgjengelig") }))
        val (sak, _) = opprettGodkjent(database, Refusjonsutfall.GODKJENN)
        assertEquals(
            HttpStatusCode.ServiceUnavailable,
            client.get(sti(sak.soknadId, "/brevutkast-pdf")) { bearerAuth("faketoken") }.status,
        )
    }

    private fun sti(soknadId: UUID, slutt: String) = "/api/soknad/v1/$soknadId/refusjon/vedtak$slutt"

    private fun opprettGodkjent(database: Database, utfall: Refusjonsutfall): Pair<LagretSak, UUID> {
        val sak = lagreSoknadOgSak(database)
        transaction(database) {
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) {
                it[status] = SoknadStatus.godkjent.name
                it[ansattNavn] = "Test Deltaker"
            }
            SakTable.update({ SakTable.sakId eq sak.sakId }) { it[status] = Saksstatus.INNVILGET.name }
            lagreFattetVedtak(sak.sakId, ForelopigUtfall.INNVILGE, 1000)
        }
        val kravId = RefusjonDb(database).lagreRefusjonskrav(
            sak.soknadId, orgnr, "42", 100_000, listOf(RefusjonsfilInput("faktura.pdf", byteArrayOf(1))),
        )
        transaction(database) {
            val vurderingId = ForelopigRefusjonsvurderingTable.insert {
                it[refusjonskravId] = kravId
                it[versjon] = 1
                it[eventId] = 1
                it[ForelopigRefusjonsvurderingTable.utfall] = utfall.name
                it[godkjentBelop] = if (utfall == Refusjonsutfall.GODKJENN) 100_000 else 80_000
                it[begrunnelseArbeidsgiver] =
                    if (utfall == Refusjonsutfall.GODKJENN_REDUSERT) "Dette er den godkjente begrunnelsen." else null
                it[innstiltAvIdent] = "Z111111"
                it[innstiltAvNavn] = "Saksbehandler"
                it[sendtTidspunkt] = tidspunkt
            }[ForelopigRefusjonsvurderingTable.id]
            RefusjonsvedtakTable.insert {
                it[refusjonskravId] = kravId
                it[forelopigRefusjonsvurderingId] = vurderingId
                it[RefusjonsvedtakTable.utfall] = utfall.name
                it[godkjentBelop] = if (utfall == Refusjonsutfall.GODKJENN) 100_000 else 80_000
                it[fattetAvIdent] = "Z222222"
                it[fattetAvNavn] = "Beslutter"
                it[fattetTidspunkt] = tidspunkt
                it[eventId] = 2
            }
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                it[status] = RefusjonskravStatuskode.GODKJENT.name
            }
        }
        return sak to kravId
    }

    private fun ApplicationTestBuilder.konfigurer(database: Database, tilgang: Boolean, pdf: PdfKonverterer) {
        mockAltinnTilganger(
            AltinnTilgangerClientResponse(
                isError = false,
                hierarki = emptyList(),
                orgNrTilTilganger = if (tilgang) mapOf(orgnr to setOf(altinn3Ressursid)) else emptyMap(),
                tilgangTilOrgNr = if (tilgang) mapOf(altinn3Ressursid to setOf(orgnr)) else emptyMap(),
            )
        )
        client = createClient { install(ContentNegotiation) { json() } }
        val altinnClient = AltinnTilgangerClient(
            defaultHttpClient = client,
            tokenExchanger = successTokenXTokenExchanger,
        )
        application {
            dependencies {
                provide { database }
                provide<TokenXTokenIntrospector> {
                    MockTokenIntrospector {
                        if (it == "faketoken") mockIntrospectionResponse.withPid("42") else null
                    }
                }
                provide { altinnClient }
                provide { DokumentService(pdf) }
            }
            configureAuthentication()
            configureServer()
            configureRefusjonsvedtakArbeidsgiverApiV1()
        }
    }
}
