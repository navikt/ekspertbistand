package no.nav.ekspertbistand.event.handlers

import io.ktor.http.*
import io.ktor.server.testing.*
import no.nav.ekspertbistand.dokarkiv.DokArkivClient
import no.nav.ekspertbistand.dokarkiv.FagsakIdService
import no.nav.ekspertbistand.dokarkiv.OpprettJournalpostDokument
import no.nav.ekspertbistand.dokarkiv.OpprettJournalpostResponse
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.infrastruktur.successAzureAdTokenProvider
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.mocks.OpprettJournalpostRequest
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.mockDokArkiv
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class JournalfoerAvsluttUtenVedtakBrevArbeidsgiverTest {

    private val now = Instant.parse("2026-12-11T10:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = this@JournalfoerAvsluttUtenVedtakBrevArbeidsgiverTest.now
    }

    private val fnr = "12345678910"
    private val orgnr = "912345670"

    private class Dokarkiv {
        val requests = mutableListOf<OpprettJournalpostRequest>()
    }

    private class Gotenberg {
        val html = mutableListOf<String>()
        var feil: Exception? = null
    }

    private fun ApplicationTestBuilder.handler(
        database: Database,
        dokarkiv: Dokarkiv = Dokarkiv(),
        gotenberg: Gotenberg = Gotenberg(),
        dokarkivStatus: HttpStatusCode = HttpStatusCode.Created,
        ferdigstilt: Boolean = true,
    ): JournalfoerAvsluttUtenVedtakBrevArbeidsgiver {
        mockDokArkiv(status = dokarkivStatus) { request ->
            dokarkiv.requests += request
            OpprettJournalpostResponse(
                dokumenter = listOf(OpprettJournalpostDokument("9876")),
                journalpostId = "1234",
                journalpostferdigstilt = ferdigstilt,
            )
        }
        val pdf = StubPdfKonverterer(onConvert = { html ->
            gotenberg.feil?.let { throw it }
            gotenberg.html += html
        })
        return JournalfoerAvsluttUtenVedtakBrevArbeidsgiver(
            dokumentService = DokumentService(pdf),
            dokArkivClient = DokArkivClient(successAzureAdTokenProvider, createClient {}),
            fagsakIdService = FagsakIdService(database),
            database = database,
            clock = clock,
        )
    }

    /** Eventens data skiller seg fra projeksjonene, så testene ser at brevet bygges fra eventen. */
    private fun event(
        sak: LagretSak,
        arsak: Arsak = Arsak.SOKNAD_TRUKKET,
        adressebeskyttelse: SakDomain.Adressebeskyttelse? = null,
    ) = Event(
        1L,
        TestEventData.soknadAvsluttetUtenVedtakLagret.copy(
            sakId = sak.sakId.toString(),
            soknadId = sak.soknadId.toString(),
            arsak = arsak,
            tidspunkt = Instant.parse("2026-12-10T23:30:00Z"),
            soknad = TestEventData.sampleSoknadDomain.copy(
                id = sak.soknadId.toString(),
                ansatt = TestEventData.sampleSoknadDomain.ansatt.copy(fnr = fnr, navn = "Deltaker Fra Eventen"),
                virksomhet = TestEventData.sampleSoknadDomain.virksomhet.copy(
                    virksomhetsnummer = orgnr,
                    virksomhetsnavn = "Fra Eventen AS",
                ),
            ),
            sak = TestEventData.sampleSakDomain.copy(
                sakId = sak.sakId.toString(),
                adressebeskyttelse = adressebeskyttelse,
            ),
        ),
    )

    private fun koen(database: Database): List<EventData> = transaction(database) {
        QueuedEvents.selectAll().orderBy(QueuedEvents.id).map { it.tilQueuedEvent().eventData }
    }

    private fun journalfoert(database: Database) =
        koen(database).filterIsInstance<EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert>()

    private fun sakslogg(database: Database) =
        koen(database).filterIsInstance<EventData.SakOppdatert>()
            .filter { it.notat == "Brev til arbeidsgiver journalført" }

    private fun journalfoerer(arsak: Arsak, tittel: String, overskrift: String) = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val event = event(sak, arsak)
        val dokarkiv = Dokarkiv()
        val gotenberg = Gotenberg()

        assertIs<EventHandledResult.Success>(handler(database, dokarkiv, gotenberg).handle(event))

        val request = dokarkiv.requests.single()
        assertEquals(tittel, request.tittel)
        assertEquals("UTGAAENDE", request.journalposttype)
        assertEquals(orgnr, request.bruker.id)
        assertEquals(OpprettJournalpostRequest.Ident(orgnr, "ORGNR"), request.avsenderMottaker)
        assertEquals("${sak.soknadId}-avslutt-uten-vedtak-brev-arbeidsgiver", request.eksternReferanseId)

        val html = gotenberg.html.single()
        assertContains(html, overskrift)
        assertContains(html, "Mottaker: Fra Eventen AS")
        assertContains(html, event.data.tekstArbeidsgiver)
        assertFalse(event.data.tekstDeltaker in html, "brevet har bare teksten til arbeidsgiveren")
        assertContains(html, "11. desember 2026", message = "brevdato er tidspunkt i Oslo-tid")

        assertEquals(
            EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert(
                sakId = sak.sakId.toString(),
                soknadId = sak.soknadId.toString(),
                arsak = arsak,
                virksomhetsnummer = orgnr,
                virksomhetsnavn = "Fra Eventen AS",
                journalpostId = "1234",
                dokumentInfoId = "9876",
                tidspunkt = now,
            ),
            journalfoert(database).single(),
        )
        val logg = sakslogg(database).single()
        assertEquals(AktorRolle.SYSTEM, logg.utfortAvRolle)
        assertNull(logg.utfortAvIdent)
    }

    @Test
    fun `trukket søknad journalføres med brevet om trukket søknad til arbeidsgiver`() = journalfoerer(
        Arsak.SOKNAD_TRUKKET,
        "Søknad om ekspertbistand er trukket tilbake",
        "Søknaden er trukket tilbake",
    )

    @Test
    fun `avvist søknad journalføres med brevet om avvist søknad til arbeidsgiver`() = journalfoerer(
        Arsak.SOKNAD_AVVIST,
        "Søknad om ekspertbistand er avvist",
        "Søknad om tilskudd til ekspertbistand er avvist",
    )

    @Test
    fun `brevet har ikke deltakers navn, heller ikke ved adressebeskyttelse`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val gotenberg = Gotenberg()

        val event = event(sak, adressebeskyttelse = SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG)
        assertIs<EventHandledResult.Success>(handler(database, gotenberg = gotenberg).handle(event))

        assertFalse("Deltaker Fra Eventen" in gotenberg.html.single())
    }

    @Test
    fun `feil fra Gotenberg gir transientError og ingen eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val dokarkiv = Dokarkiv()
        val gotenberg = Gotenberg().apply { feil = IllegalStateException("Gotenberg nede") }

        assertIs<EventHandledResult.TransientError>(handler(database, dokarkiv, gotenberg).handle(event(sak)))

        assertTrue(dokarkiv.requests.isEmpty())
        assertTrue(koen(database).isEmpty())
    }

    @Test
    fun `feil fra Dokarkiv gir transientError og ingen eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)

        val result = handler(database, dokarkivStatus = HttpStatusCode.InternalServerError).handle(event(sak))

        assertIs<EventHandledResult.TransientError>(result)
        assertTrue(koen(database).isEmpty())
    }

    @Test
    fun `journalpost som ikke er ferdigstilt gir transientError og ingen eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)

        assertIs<EventHandledResult.TransientError>(handler(database, ferdigstilt = false).handle(event(sak)))
        assertTrue(koen(database).isEmpty())
    }

    @Test
    fun `ny kjøring etter suksess gjør ingen nye kall og publiserer ingen nye eventer`() =
        testApplicationWithDatabase {
            val database = it.config.jdbcDatabase
            val sak = lagreSoknadOgSak(database)
            val event = event(sak)
            val dokarkiv = Dokarkiv()
            val gotenberg = Gotenberg()
            val handler = handler(database, dokarkiv, gotenberg)

            assertIs<EventHandledResult.Success>(handler.handle(event))
            assertIs<EventHandledResult.Success>(handler.handle(event))

            assertEquals(1, dokarkiv.requests.size)
            assertEquals(1, gotenberg.html.size)
            assertEquals(1, journalfoert(database).size)
            assertEquals(1, sakslogg(database).size)
        }
}
