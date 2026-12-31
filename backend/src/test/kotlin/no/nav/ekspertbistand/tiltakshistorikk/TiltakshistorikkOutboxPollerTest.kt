@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.common.serialization.StringSerializer
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class TiltakshistorikkOutboxPollerTest {

    private fun melding(sakId: String) = EkspertbistandDeltakelseMelding(
        deltakelseId = sakId,
        deltakerFnr = "12345678910",
        virksomhetsnummer = "987654321",
        startDato = LocalDate(2026, 4, 1),
        sluttDato = LocalDate(2026, 6, 30),
        status = Status.KLAR_FOR_OPPSTART,
        opprettetTidspunkt = Instant.parse("2026-03-01T09:00:00Z"),
        sistEndret = Instant.parse("2026-03-01T09:00:00Z"),
    )

    private fun statuser(database: Database) = transaction(database) {
        TiltakshistorikkOutbox.selectAll().map { it[TiltakshistorikkOutbox.status] }
    }

    private fun kjorPoller(database: Database, mock: MockProducer<String, String?>, ferdig: () -> Boolean) =
        runBlocking {
            val poller = TiltakshistorikkOutboxPoller(
                database = database,
                producer = TiltakshistorikkProducer(mock, DELTAKELSER_TOPIC),
                pollInterval = 20.milliseconds,
                feilBackoff = 20.milliseconds,
            )
            val job = launch { poller.startProcessing() }
            withTimeout(5.seconds) {
                while (!ferdig()) delay(20.milliseconds)
            }
            job.cancelAndJoin()
        }

    @Test
    fun `publiserer melding og tombstone med sak-ID som nokkel`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val melding = melding(sak.sakId.toString())
        transaction(database) {
            registrerDeltakelse(melding)
            leggIOutbox(sak.sakId, null)
        }

        val mock = MockProducer<String, String?>(true, null, StringSerializer(), StringSerializer())
        kjorPoller(database, mock) { statuser(database).all { s -> s == TiltakshistorikkOutboxStatus.PUBLISHED } }

        val sendt = mock.history()
        assertEquals(listOf(DELTAKELSER_TOPIC, DELTAKELSER_TOPIC), sendt.map { r -> r.topic() })
        assertEquals(listOf(sak.sakId.toString(), sak.sakId.toString()), sendt.map { r -> r.key() })
        assertEquals(melding, EkspertbistandDeltakelseMelding.json.decodeFromString(sendt[0].value()!!))
        assertNull(sendt[1].value())
        transaction(database) {
            assertEquals(listOf(1, 1), TiltakshistorikkOutbox.selectAll().map { r -> r[TiltakshistorikkOutbox.attempts] })
        }
    }

    @Test
    fun `sender ikke nyere rad for samme sak mens eldre rad er last av en annen pod`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val annenSak = lagreSoknadOgSak(database)
        transaction(database) {
            registrerDeltakelse(melding(sak.sakId.toString()))
            leggIOutbox(sak.sakId, null)
            registrerDeltakelse(melding(annenSak.sakId.toString()))
        }
        val eldsteId = transaction(database) {
            TiltakshistorikkOutbox.selectAll().minOf { r -> r[TiltakshistorikkOutbox.id] }
        }

        val last = CountDownLatch(1)
        val slipp = CountDownLatch(1)
        val annenPod = thread {
            transaction(database) {
                TiltakshistorikkOutbox.selectAll()
                    .where { TiltakshistorikkOutbox.id eq eldsteId }
                    .forUpdate()
                    .single()
                last.countDown()
                slipp.await()
            }
        }
        last.await()

        val mock = MockProducer<String, String?>(true, null, StringSerializer(), StringSerializer())
        var runderEtterForste = 0
        try {
            kjorPoller(database, mock) { mock.history().isNotEmpty() && ++runderEtterForste > 10 }
        } finally {
            slipp.countDown()
            annenPod.join()
        }

        assertEquals(listOf(annenSak.sakId.toString()), mock.history().map { r -> r.key() })
    }

    @Test
    fun `publiseringsfeil lar raden bli PENDING`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        transaction(database) { registrerDeltakelse(melding(sak.sakId.toString())) }

        val mock = MockProducer<String, String?>(true, null, StringSerializer(), StringSerializer())
        mock.sendException = RuntimeException("simulert Kafka-feil")
        var runder = 0
        kjorPoller(database, mock) { ++runder > 10 }

        assertEquals(listOf(TiltakshistorikkOutboxStatus.PENDING), statuser(database))
        assertEquals(0, mock.history().size)
    }
}
