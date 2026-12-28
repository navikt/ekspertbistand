package no.nav.ekspertbistand.event.projections

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventQueue
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.TestDatabase
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class EventLogProjectionBuilderTest {

    private lateinit var testDb: TestDatabase
    private lateinit var projection: OppsamlendeProjection

    @BeforeTest
    fun setup() {
        testDb = TestDatabase.isolert()
        projection = OppsamlendeProjection(testDb.config.jdbcDatabase)
    }

    @AfterTest
    fun teardown() {
        testDb.close()
    }

    @Test
    fun `venter paa hendelse i koen selv om en senere hendelse er logget`() {
        val forste = publiser()
        val iKo = publiser()
        val senere = publiser()
        ferdigstill(forste)
        ferdigstill(senere)

        pollAlt()

        assertEquals(listOf(forste), projection.behandlet)
        assertEquals(forste, posisjon())

        ferdigstill(iKo)
        pollAlt()

        assertEquals(listOf(forste, iKo, senere), projection.behandlet)
        assertEquals(senere, posisjon())
    }

    @Test
    fun `gaar forbi hull i id-ene som ikke ligger i koen`() {
        val forste = publiser()
        transaction(testDb.config.jdbcDatabase) {
            publishEventQueue(TestEventData.soknadInnsendt)
            rollback()
        }
        val senere = publiser()
        ferdigstill(forste)
        ferdigstill(senere)

        pollAlt()

        assertEquals(forste + 2, senere)
        assertEquals(listOf(forste, senere), projection.behandlet)
    }

    @Test
    fun `hopper over hendelse som er ferdig med feil`() {
        val feilet = publiser()
        val senere = publiser()
        ferdigstill(feilet, listOf(EventHandledResult.UnrecoverableError("test", "feil")))
        ferdigstill(senere)

        pollAlt()

        assertEquals(listOf(senere), projection.behandlet)
    }

    @Test
    fun `venter naar en publisering med lavere id ikke er committet`() {
        val publisert = CountDownLatch(1)
        val kanCommitte = CountDownLatch(1)
        var aapen = 0L
        val publisering = thread {
            transaction(testDb.config.jdbcDatabase) {
                aapen = publishEventQueue(TestEventData.soknadInnsendt).id
                publisert.countDown()
                kanCommitte.await()
            }
        }
        try {
            assertTrue(publisert.await(10, TimeUnit.SECONDS))
            val senere = publiser()
            ferdigstill(senere)

            pollAlt()

            assertEquals(emptyList(), projection.behandlet)

            kanCommitte.countDown()
            publisering.join()
            ferdigstill(aapen)
            pollAlt()

            assertEquals(listOf(aapen, senere), projection.behandlet)
        } finally {
            kanCommitte.countDown()
            publisering.join()
        }
    }

    private fun publiser(): Long = transaction(testDb.config.jdbcDatabase) {
        publishEventQueue(TestEventData.soknadInnsendt).id
    }

    private fun ferdigstill(id: Long, feil: List<EventHandledResult.UnrecoverableError> = emptyList()) {
        transaction(testDb.config.jdbcDatabase) { EventQueue.finalize(id, feil) }
    }

    private fun pollAlt() {
        while (projection.poll()) Unit
    }

    private fun posisjon(): Long = transaction(testDb.config.jdbcDatabase) {
        ProjectionBuilderState
            .selectAll()
            .where { ProjectionBuilderState.builderName eq projection.name }
            .single()[ProjectionBuilderState.position]
    }

    private class OppsamlendeProjection(database: Database) : EventLogProjectionBuilder(database) {
        override val name = "Oppsamlende"
        val behandlet = mutableListOf<Long>()

        override fun handle(event: Event<out EventData>, eventTimestamp: Instant) {
            behandlet += event.id
        }
    }
}
