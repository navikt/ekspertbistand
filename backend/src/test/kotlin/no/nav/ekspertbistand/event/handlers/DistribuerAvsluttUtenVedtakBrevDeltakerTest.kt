package no.nav.ekspertbistand.event.handlers

import io.ktor.http.*
import io.ktor.server.testing.*
import no.nav.ekspertbistand.dokdist.DistribuerJournalpostRequest
import no.nav.ekspertbistand.dokdist.DistribuerJournalpostResponse
import no.nav.ekspertbistand.dokdist.Distribusjonstidspunkt
import no.nav.ekspertbistand.dokdist.Distribusjonstype
import no.nav.ekspertbistand.dokdist.DokDistClient
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.infrastruktur.successAzureAdTokenProvider
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.mocks.mockDokDist
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class DistribuerAvsluttUtenVedtakBrevDeltakerTest {

    private val now = Instant.parse("2026-11-24T10:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = this@DistribuerAvsluttUtenVedtakBrevDeltakerTest.now
    }

    private val journalfoert = TestEventData.avsluttUtenVedtakBrevDeltakerJournalfoert

    private fun ApplicationTestBuilder.handler(
        database: Database,
        status: HttpStatusCode = HttpStatusCode.OK,
        bestillingsId: String = "bestilling-1",
        requests: MutableList<DistribuerJournalpostRequest> = mutableListOf(),
    ): DistribuerAvsluttUtenVedtakBrevDeltaker {
        mockDokDist(status = status) { request ->
            requests += request
            DistribuerJournalpostResponse(bestillingsId = bestillingsId)
        }
        return DistribuerAvsluttUtenVedtakBrevDeltaker(
            dokDistClient = DokDistClient(successAzureAdTokenProvider, createClient {}),
            database = database,
            clock = clock,
        )
    }

    @Test
    fun `distribuerer journalposten som annet og publiserer event`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val requests = mutableListOf<DistribuerJournalpostRequest>()
        val handler = handler(database, requests = requests)

        val result = handler.handle(Event(id = 1L, data = journalfoert))

        assertIs<EventHandledResult.Success>(result)
        val request = requests.single()
        assertEquals(journalfoert.journalpostId, request.journalpostId)
        assertEquals(Distribusjonstype.ANNET, request.distribusjonstype)
        assertEquals(Distribusjonstidspunkt.KJERNETID, request.distribusjonstidspunkt)
        assertEquals("EKSPERTBISTAND", request.bestillendeFagsystem)
        assertEquals("EKSPERTBISTAND", request.dokumentProdApp)

        val distribuert = assertIs<EventData.AvsluttUtenVedtakBrevDeltakerDistribuert>(koeteEventer(database).single())
        assertEquals(journalfoert.sakId, distribuert.sakId)
        assertEquals(journalfoert.soknadId, distribuert.soknadId)
        assertEquals(journalfoert.journalpostId, distribuert.journalpostId)
        assertEquals("bestilling-1", distribuert.bestillingsId)
        assertEquals(now, distribuert.tidspunkt)
    }

    @Test
    fun `409 fra dokdist regnes som suksess`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val handler = handler(database, status = HttpStatusCode.Conflict, bestillingsId = "eksisterende-bestilling")

        val result = handler.handle(Event(id = 2L, data = journalfoert))

        assertIs<EventHandledResult.Success>(result)
        val distribuert = assertIs<EventData.AvsluttUtenVedtakBrevDeltakerDistribuert>(koeteEventer(database).single())
        assertEquals("eksisterende-bestilling", distribuert.bestillingsId)
    }

    @Test
    fun `400 fra dokdist gir transient feil og ingen eventer`() = transientVed(HttpStatusCode.BadRequest)

    @Test
    fun `410 fra dokdist gir transient feil og ingen eventer`() = transientVed(HttpStatusCode.Gone)

    @Test
    fun `500 fra dokdist gir transient feil og ingen eventer`() = transientVed(HttpStatusCode.InternalServerError)

    private fun transientVed(status: HttpStatusCode) = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val handler = handler(database, status = status)

        val result = handler.handle(Event(id = 3L, data = journalfoert))

        assertIs<EventHandledResult.TransientError>(result)
        assertEquals(emptyList(), koeteEventer(database))
    }

    @Test
    fun `nytt forsøk etter suksess gir ingen nye kall og ingen nye eventer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val requests = mutableListOf<DistribuerJournalpostRequest>()
        val handler = handler(database, requests = requests)
        val event = Event(id = 4L, data = journalfoert)

        assertIs<EventHandledResult.Success>(handler.handle(event))
        assertIs<EventHandledResult.Success>(handler.handle(event))

        assertEquals(1, requests.size)
        assertEquals(1, koeteEventer(database).size)
    }

    private fun koeteEventer(database: Database): List<EventData> = transaction(database) {
        QueuedEvents.selectAll().map { it[QueuedEvents.eventData] }
    }
}
