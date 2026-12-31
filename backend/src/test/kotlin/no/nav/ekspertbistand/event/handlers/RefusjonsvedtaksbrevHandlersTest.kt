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
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.event.domain.RefusjonsvedtaksbrevDomain
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.infrastruktur.successAzureAdTokenProvider
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.mocks.OpprettJournalpostRequest
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.mockDokArkiv
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.SLADDET_NAVN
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
class RefusjonsvedtaksbrevHandlersTest {

    private val now = Instant.parse("2026-11-24T10:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = this@RefusjonsvedtaksbrevHandlersTest.now
    }

    private class Dokarkiv {
        val requests = mutableListOf<OpprettJournalpostRequest>()
    }

    private class Gotenberg {
        val html = mutableListOf<String>()
        var feil: Exception? = null
    }

    private class Avhengigheter(
        val dokumentService: DokumentService,
        val dokArkivClient: DokArkivClient,
        val fagsakIdService: FagsakIdService,
    )

    private fun ApplicationTestBuilder.avhengigheter(
        database: Database,
        dokarkiv: Dokarkiv,
        gotenberg: Gotenberg,
        dokarkivStatus: HttpStatusCode = HttpStatusCode.Created,
        ferdigstilt: Boolean = true,
    ): Avhengigheter {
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
        return Avhengigheter(
            DokumentService(pdf),
            DokArkivClient(successAzureAdTokenProvider, createClient {}),
            FagsakIdService(database),
        )
    }

    private fun ApplicationTestBuilder.vedtakHandler(
        database: Database,
        dokarkiv: Dokarkiv = Dokarkiv(),
        gotenberg: Gotenberg = Gotenberg(),
        dokarkivStatus: HttpStatusCode = HttpStatusCode.Created,
        ferdigstilt: Boolean = true,
    ) = avhengigheter(database, dokarkiv, gotenberg, dokarkivStatus, ferdigstilt).let {
        JournalfoerRefusjonsvedtaksbrev(it.dokumentService, it.dokArkivClient, it.fagsakIdService, database, clock)
    }

    private fun ApplicationTestBuilder.avslagHandler(
        database: Database,
        dokarkiv: Dokarkiv = Dokarkiv(),
        gotenberg: Gotenberg = Gotenberg(),
    ) = avhengigheter(database, dokarkiv, gotenberg).let {
        JournalfoerRefusjonsavslagsbrev(it.dokumentService, it.dokArkivClient, it.fagsakIdService, database, clock)
    }

    private fun brev(utfall: RefusjonsutfallDomain) = TestEventData.sampleRefusjonsvedtaksbrev(utfall).copy(
        deltaker = RefusjonsvedtaksbrevDomain.Deltaker("Deltaker Fra Eventen", "12345678910"),
        arbeidsgiver = RefusjonsvedtaksbrevDomain.Arbeidsgiver("Fra Eventen AS", "912345670"),
        godkjentBelop = when (utfall) {
            RefusjonsutfallDomain.GODKJENN -> "10\u00a0000"
            RefusjonsutfallDomain.GODKJENN_REDUSERT -> "7\u00a0500"
            RefusjonsutfallDomain.AVSLAA -> "0"
        },
        begrunnelseArbeidsgiver = when (utfall) {
            RefusjonsutfallDomain.GODKJENN -> null
            RefusjonsutfallDomain.GODKJENN_REDUSERT -> "Bare deler av utgiftene er dokumentert."
            RefusjonsutfallDomain.AVSLAA -> "Utgiftene oppfyller ikke vilkårene."
        },
    )

    private fun sak(adressebeskyttelse: SakDomain.Adressebeskyttelse? = null, skjermet: Boolean = false) =
        TestEventData.sampleRefusjonsSakDomain.copy(adressebeskyttelse = adressebeskyttelse, skjermet = skjermet)

    private fun lagret(
        utfall: RefusjonsutfallDomain,
        adressebeskyttelse: SakDomain.Adressebeskyttelse? = null,
        skjermet: Boolean = false,
    ) = Event(
        700L,
        TestEventData.refusjonsvedtakLagret.copy(
            utfall = utfall,
            brev = brev(utfall),
            sak = sak(adressebeskyttelse, skjermet),
        ),
    )

    private fun avslag() = Event(
        701L,
        TestEventData.refusjonsavslagLagret.copy(brev = brev(RefusjonsutfallDomain.AVSLAA), sak = sak()),
    )

    private fun koen(database: Database): List<EventData> = transaction(database) {
        QueuedEvents.selectAll().orderBy(QueuedEvents.id).map { it.tilQueuedEvent().eventData }
    }

    private fun journalfoert(database: Database) =
        koen(database).filterIsInstance<EventData.RefusjonsvedtaksbrevJournalfoert>()

    private fun sakslogg(database: Database) =
        koen(database).filterIsInstance<EventData.SakOppdatert>()
            .filter { it.notat == "Vedtaksbrev om refusjon journalført" }

    private fun assertJournalfoert(
        database: Database,
        dokarkiv: Dokarkiv,
        gotenberg: Gotenberg,
        refusjonsvedtakId: Long,
        brev: RefusjonsvedtaksbrevDomain,
        tittel: String,
        overskrift: String,
    ) {
        val soknadId = TestEventData.sampleSoknad.id!!
        val request = dokarkiv.requests.single()
        assertEquals(tittel, request.tittel)
        assertEquals("UTGAAENDE", request.journalposttype)
        assertEquals(OpprettJournalpostRequest.Ident("912345670", "ORGNR"), request.avsenderMottaker)
        assertEquals("912345670", request.bruker.id)
        assertEquals("$soknadId-refusjonsvedtak-$refusjonsvedtakId", request.eksternReferanseId)

        val html = gotenberg.html.single()
        assertContains(html, overskrift)
        assertContains(html, "Fra Eventen AS")
        assertContains(html, "Deltaker Fra Eventen")
        assertFalse("Nav arbeidslivssenter Oslo" in html, "brevet har ikke Nav-enhet, som hos arbeidsgiver")

        assertEquals(
            EventData.RefusjonsvedtaksbrevJournalfoert(
                refusjonsvedtakId = refusjonsvedtakId,
                refusjonskravId = TestEventData.refusjonskravMottatt.refusjonskravId,
                sakId = TestEventData.refusjonskravMottatt.sakId,
                soknadId = soknadId,
                brev = brev,
                sak = sak(),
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

    private fun journalfoererGodkjenning(utfall: RefusjonsutfallDomain, overskrift: String) =
        testApplicationWithDatabase {
            val database = it.config.jdbcDatabase
            val dokarkiv = Dokarkiv()
            val gotenberg = Gotenberg()
            val event = lagret(utfall)

            assertIs<EventHandledResult.Success>(vedtakHandler(database, dokarkiv, gotenberg).handle(event))

            assertJournalfoert(
                database, dokarkiv, gotenberg, event.data.refusjonsvedtakId, brev(utfall),
                "Vedtak om refusjon av tilskudd til ekspertbistand", overskrift,
            )
        }

    @Test
    fun `godkjent refusjon journalføres med vedtaksbrevet`() = journalfoererGodkjenning(
        RefusjonsutfallDomain.GODKJENN, "Dere har fått godkjent refusjonskravet",
    )

    @Test
    fun `redusert refusjon journalføres med brevet for delvis godkjenning`() = journalfoererGodkjenning(
        RefusjonsutfallDomain.GODKJENN_REDUSERT, "Dere har fått godkjent deler av refusjonskravet",
    )

    @Test
    fun `avslått refusjon journalføres med avslagsbrevet`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val dokarkiv = Dokarkiv()
        val gotenberg = Gotenberg()
        val event = avslag()

        assertIs<EventHandledResult.Success>(avslagHandler(database, dokarkiv, gotenberg).handle(event))

        assertJournalfoert(
            database, dokarkiv, gotenberg, event.data.refusjonsvedtakId, brev(RefusjonsutfallDomain.AVSLAA),
            "Avslag på refusjonskrav for tilskudd til ekspertbistand", "Avslag på refusjonskrav",
        )
        assertContains(gotenberg.html.single(), "Utgiftene oppfyller ikke vilkårene.")
    }

    private fun sladding(adressebeskyttelse: SakDomain.Adressebeskyttelse?, skjermet: Boolean, sladdet: Boolean) =
        testApplicationWithDatabase {
            val database = it.config.jdbcDatabase
            val gotenberg = Gotenberg()
            val event = lagret(RefusjonsutfallDomain.GODKJENN, adressebeskyttelse, skjermet)

            assertIs<EventHandledResult.Success>(vedtakHandler(database, gotenberg = gotenberg).handle(event))

            val html = gotenberg.html.single()
            assertEquals(sladdet, SLADDET_NAVN in html)
            assertEquals(!sladdet, "Deltaker Fra Eventen" in html)
            assertEquals(!sladdet, "12345678910" in html, "fødselsnummeret sladdes sammen med navnet")

            val kvittering = journalfoert(database).single()
            assertEquals("Deltaker Fra Eventen", kvittering.brev.deltaker.navn, "eventen har brevet usladdet")
            assertEquals("12345678910", kvittering.brev.deltaker.fnr)
            assertEquals(adressebeskyttelse, kvittering.sak.adressebeskyttelse)
        }

    @Test
    fun `deltakers navn og fødselsnummer sladdes ved strengt fortrolig adresse`() =
        sladding(SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG, skjermet = false, sladdet = true)

    @Test
    fun `deltakers navn og fødselsnummer sladdes ved fortrolig adresse`() =
        sladding(SakDomain.Adressebeskyttelse.FORTROLIG, skjermet = false, sladdet = true)

    @Test
    fun `skjermet deltaker uten adressebeskyttelse sladdes ikke`() =
        sladding(null, skjermet = true, sladdet = false)

    @Test
    fun `feil fra Gotenberg gir transientError og ingen eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val dokarkiv = Dokarkiv()
        val gotenberg = Gotenberg().apply { feil = IllegalStateException("Gotenberg nede") }

        val result = vedtakHandler(database, dokarkiv, gotenberg).handle(lagret(RefusjonsutfallDomain.GODKJENN))

        assertIs<EventHandledResult.TransientError>(result)
        assertTrue(dokarkiv.requests.isEmpty())
        assertTrue(journalfoert(database).isEmpty())
        assertTrue(sakslogg(database).isEmpty())
    }

    @Test
    fun `feil fra Dokarkiv gir transientError og ingen eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase

        val result = vedtakHandler(database, dokarkivStatus = HttpStatusCode.InternalServerError)
            .handle(lagret(RefusjonsutfallDomain.GODKJENN))

        assertIs<EventHandledResult.TransientError>(result)
        assertTrue(journalfoert(database).isEmpty())
        assertTrue(sakslogg(database).isEmpty())
    }

    @Test
    fun `journalpost som ikke er ferdigstilt gir transientError og ingen eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase

        val result = vedtakHandler(database, ferdigstilt = false).handle(lagret(RefusjonsutfallDomain.GODKJENN))

        assertIs<EventHandledResult.TransientError>(result)
        assertTrue(journalfoert(database).isEmpty())
    }

    @Test
    fun `ny kjøring etter suksess gjør ingen nye kall og publiserer ingen nye eventer`() =
        testApplicationWithDatabase {
            val database = it.config.jdbcDatabase
            val dokarkiv = Dokarkiv()
            val gotenberg = Gotenberg()
            val handler = vedtakHandler(database, dokarkiv, gotenberg)
            val event = lagret(RefusjonsutfallDomain.GODKJENN)

            assertIs<EventHandledResult.Success>(handler.handle(event))
            assertIs<EventHandledResult.Success>(handler.handle(event))

            assertEquals(1, dokarkiv.requests.size)
            assertEquals(1, gotenberg.html.size)
            assertEquals(1, journalfoert(database).size)
            assertEquals(1, sakslogg(database).size)
        }
}
