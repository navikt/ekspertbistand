@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class TiltakshistorikkStatusjobbTest {

    private val vedtakTidspunkt = Instant.parse("2026-03-01T09:00:00Z")

    private fun jobb(database: Database, naa: String) = TiltakshistorikkStatusjobb(
        database,
        object : Clock {
            override fun now() = Instant.parse(naa)
        },
    )

    private fun registrer(database: Database, status: Status = Status.KLAR_FOR_OPPSTART): LagretSak {
        val sak = lagreSoknadOgSak(database)
        transaction(database) {
            registrerDeltakelse(
                EkspertbistandDeltakelseMelding(
                    deltakelseId = sak.sakId.toString(),
                    deltakerFnr = "12345678910",
                    virksomhetsnummer = "987654321",
                    startDato = LocalDate(2026, 4, 1),
                    sluttDato = LocalDate(2026, 6, 30),
                    status = status,
                    opprettetTidspunkt = vedtakTidspunkt,
                    sistEndret = vedtakTidspunkt,
                )
            )
        }
        return sak
    }

    private fun meldinger(database: Database, sak: LagretSak) = transaction(database) {
        TiltakshistorikkOutbox.selectAll()
            .where { TiltakshistorikkOutbox.sakId eq sak.sakId }
            .orderBy(TiltakshistorikkOutbox.id, SortOrder.ASC)
            .map { it[TiltakshistorikkOutbox.meldingJson]!! }
    }

    private fun gjeldendeStatus(database: Database, sak: LagretSak) = transaction(database) {
        TiltakshistorikkDeltakelse.selectAll()
            .where { TiltakshistorikkDeltakelse.sakId eq sak.sakId }
            .single()[TiltakshistorikkDeltakelse.status]
    }

    @Test
    fun `flytter deltakelsen gjennom perioden med ny melding per overgang`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = registrer(database)

        assertEquals(0, jobb(database, "2026-03-31T21:00:00Z").kjor())
        assertEquals(1, jobb(database, "2026-03-31T22:30:00Z").kjor())
        assertEquals(0, jobb(database, "2026-04-01T12:00:00Z").kjor())
        assertEquals(1, jobb(database, "2026-06-30T22:30:00Z").kjor())

        val meldinger = meldinger(database, sak)
        assertEquals(
            listOf(Status.KLAR_FOR_OPPSTART, Status.GJENNOMFORES, Status.AVSLUTTET),
            meldinger.map { it.status },
        )
        assertEquals(
            listOf(vedtakTidspunkt, Instant.parse("2026-03-31T22:30:00Z"), Instant.parse("2026-06-30T22:30:00Z")),
            meldinger.map { it.sistEndret },
        )
        assertEquals(Status.AVSLUTTET, gjeldendeStatus(database, sak))
        assertEquals(meldinger.last(), transaction(database) {
            TiltakshistorikkDeltakelse.selectAll().single()[TiltakshistorikkDeltakelse.meldingJson]
        })
    }

    @Test
    fun `tar igjen overganger den har gatt glipp av`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = registrer(database)

        assertEquals(1, jobb(database, "2026-08-01T12:00:00Z").kjor())

        assertEquals(listOf(Status.KLAR_FOR_OPPSTART, Status.AVSLUTTET), meldinger(database, sak).map { it.status })
    }

    @Test
    fun `rorer ikke sluttilstander fra saken`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val saker = listOf(Status.AVSLUTTET, Status.AVBRUTT, Status.ANNULLERT).map { registrer(database, it) }

        assertEquals(0, jobb(database, "2026-08-01T12:00:00Z").kjor())

        saker.forEach { assertEquals(1, meldinger(database, it).size) }
    }
}
