@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.event.handlers

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkDeltakelse
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkOutbox
import no.nav.ekspertbistand.tiltakshistorikk.registrerDeltakelse
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class AvsluttDeltakelseITiltakshistorikkTest {

    private val vedtakTidspunkt = Instant.parse("2026-03-01T09:00:00Z")
    private val avsluttetTidspunkt = Instant.parse("2026-05-10T08:00:00Z")

    private fun handler(database: Database) = AvsluttDeltakelseITiltakshistorikk(database)

    private fun registrer(database: Database, sak: LagretSak, status: Status) = transaction(database) {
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

    private fun avsluttet(
        sak: LagretSak,
        arsak: TiltaksgjennomforingAvsluttetArsakDomain = TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT,
    ) = EventData.TiltaksgjennomforingAvsluttet(
        sakId = sak.sakId.toString(),
        soknadId = sak.soknadId.toString(),
        tiltaksperiodeFra = LocalDate(2026, 4, 1),
        tiltaksperiodeTil = LocalDate(2026, 6, 30),
        arsak = arsak,
        sluttrapportId = if (arsak == TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET) "1" else null,
        tidspunkt = avsluttetTidspunkt,
    )

    private fun meldinger(database: Database, sak: LagretSak) = transaction(database) {
        TiltakshistorikkOutbox.selectAll()
            .where { TiltakshistorikkOutbox.sakId eq sak.sakId }
            .orderBy(TiltakshistorikkOutbox.id, SortOrder.ASC)
            .map { it[TiltakshistorikkOutbox.meldingJson]!! }
    }

    private fun deltakelse(database: Database, sak: LagretSak) = transaction(database) {
        TiltakshistorikkDeltakelse.selectAll()
            .where { TiltakshistorikkDeltakelse.sakId eq sak.sakId }
            .single()[TiltakshistorikkDeltakelse.meldingJson]
    }

    @Test
    fun `KLAR_FOR_OPPSTART og GJENNOMFORES blir AVSLUTTET for begge årsakene`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        var eventId = 1L
        for (status in listOf(Status.KLAR_FOR_OPPSTART, Status.GJENNOMFORES)) {
            for (arsak in TiltaksgjennomforingAvsluttetArsakDomain.entries) {
                val sak = lagreSoknadOgSak(database)
                registrer(database, sak, status)

                assertIs<EventHandledResult.Success>(handler(database).handle(Event(eventId++, avsluttet(sak, arsak))))

                val meldinger = meldinger(database, sak)
                assertEquals(listOf(status, Status.AVSLUTTET), meldinger.map { it.status }, "$status $arsak")
                assertEquals(avsluttetTidspunkt, meldinger.last().sistEndret)
                assertEquals(meldinger.last(), deltakelse(database, sak))
            }
        }
    }

    @Test
    fun `samme hendelse to ganger gir en melding`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        registrer(database, sak, Status.GJENNOMFORES)

        handler(database).handle(Event(1L, avsluttet(sak)))
        assertIs<EventHandledResult.Success>(handler(database).handle(Event(1L, avsluttet(sak))))
        assertIs<EventHandledResult.Success>(handler(database).handle(Event(2L, avsluttet(sak))))

        assertEquals(listOf(Status.GJENNOMFORES, Status.AVSLUTTET), meldinger(database, sak).map { it.status })
    }

    @Test
    fun `sluttilstander overskrives ikke`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        listOf(Status.AVSLUTTET, Status.AVBRUTT, Status.ANNULLERT).forEachIndexed { i, status ->
            val sak = lagreSoknadOgSak(database)
            registrer(database, sak, status)

            assertIs<EventHandledResult.Success>(handler(database).handle(Event(i + 1L, avsluttet(sak))))

            assertEquals(listOf(status), meldinger(database, sak).map { it.status })
            assertEquals(status, deltakelse(database, sak).status)
        }
    }

    @Test
    fun `hendelse før registrering gir transient feil og AVSLUTTET når deltakelsen finnes`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val event = Event(1L, avsluttet(sak))

        assertIs<EventHandledResult.TransientError>(handler(database).handle(event))
        assertEquals(emptyList(), meldinger(database, sak))

        registrer(database, sak, Status.KLAR_FOR_OPPSTART)
        assertIs<EventHandledResult.Success>(handler(database).handle(event))

        assertEquals(listOf(Status.KLAR_FOR_OPPSTART, Status.AVSLUTTET), meldinger(database, sak).map { it.status })
    }
}
