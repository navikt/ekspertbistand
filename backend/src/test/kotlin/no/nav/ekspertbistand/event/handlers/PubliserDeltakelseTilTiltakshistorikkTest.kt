@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.tilVedtakLagret
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkDeltakelse
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkOutbox
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Tiltaksperioden i [TestEventData.sampleVedtakDomain] er 2026-04-01 til 2026-06-30. */
class PubliserDeltakelseTilTiltakshistorikkTest {

    private val vedtakId = 1L

    private fun handler(database: Database) = PubliserDeltakelseTilTiltakshistorikk(database)

    private fun vedtakLagret(sak: LagretSak, tidspunkt: String = "2026-03-15T12:00:00Z") =
        vedtakFattet(sak).copy(tidspunkt = Instant.parse(tidspunkt)).tilVedtakLagret(vedtakId)

    private fun outbox(database: Database, sak: LagretSak) = transaction(database) {
        TiltakshistorikkOutbox.selectAll().where { TiltakshistorikkOutbox.sakId eq sak.sakId }.toList()
    }

    private fun deltakelser(database: Database, sak: LagretSak) = transaction(database) {
        TiltakshistorikkDeltakelse.selectAll().where { TiltakshistorikkDeltakelse.sakId eq sak.sakId }.toList()
    }

    @Test
    fun `innvilget vedtak gir deltakelse og outbox-rad med feltene fra eventen`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val event = vedtakLagret(sak, "2026-03-15T12:00:00Z")

        assertIs<EventHandledResult.Success>(handler(database).handle(Event(1L, event)))

        val melding = outbox(database, sak).single()[TiltakshistorikkOutbox.meldingJson]!!
        assertEquals(sak.sakId.toString(), melding.deltakelseId)
        assertEquals(event.soknad.ansatt.fnr, melding.deltakerFnr)
        assertEquals(event.soknad.virksomhet.virksomhetsnummer, melding.virksomhetsnummer)
        assertEquals(event.vedtak.tiltaksperiodeFra, melding.startDato)
        assertEquals(event.vedtak.tiltaksperiodeTil, melding.sluttDato)
        assertEquals(Status.KLAR_FOR_OPPSTART, melding.status)
        assertEquals(event.tidspunkt, melding.opprettetTidspunkt)
        assertEquals(event.tidspunkt, melding.sistEndret)
        assertEquals(melding, deltakelser(database, sak).single()[TiltakshistorikkDeltakelse.meldingJson])
    }

    @Test
    fun `forste status regnes fra vedtaksdatoen i norsk tid og blir aldri AVSLUTTET`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        listOf(
            "2026-03-31T21:59:00Z" to Status.KLAR_FOR_OPPSTART,
            "2026-03-31T22:00:00Z" to Status.GJENNOMFORES,
            "2026-07-01T12:00:00Z" to Status.GJENNOMFORES,
        ).forEachIndexed { i, (vedtakstidspunkt, forventet) ->
            val sak = lagreSoknadOgSak(database)
            handler(database).handle(Event(i + 1L, vedtakLagret(sak, vedtakstidspunkt)))
            assertEquals(forventet, deltakelser(database, sak).single()[TiltakshistorikkDeltakelse.status], vedtakstidspunkt)
        }
    }

    @Test
    fun `avslag gir ingen deltakelse`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)

        assertIs<EventHandledResult.Success>(handler(database).handle(Event(1L, vedtakFattet(sak, Saksstatus.AVSLATT).tilVedtakLagret(vedtakId))))

        assertEquals(0, deltakelser(database, sak).size)
        assertEquals(0, outbox(database, sak).size)
    }

    @Test
    fun `Arena-sak gir ingen deltakelse`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val event = TestEventData.vedtakFattet(
            sakId = sak.sakId.toString(),
            soknadId = sak.soknadId.toString(),
            sak = TestEventData.sampleSakDomain.copy(
                sakId = sak.sakId.toString(),
                kildeTilBehandling = SakDomain.KildeTilBehandling.ARENA,
            ),
        ).tilVedtakLagret(vedtakId)

        assertIs<EventHandledResult.Success>(handler(database).handle(Event(1L, event)))

        assertEquals(0, deltakelser(database, sak).size)
        assertEquals(0, outbox(database, sak).size)
    }

    @Test
    fun `innvilget vedtak uten tiltaksperiode feiler permanent`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val event = TestEventData.vedtakFattet(
            sakId = sak.sakId.toString(),
            soknadId = sak.soknadId.toString(),
            vedtak = TestEventData.sampleVedtakDomain().copy(tiltaksperiodeTil = null),
        ).tilVedtakLagret(vedtakId)

        assertIs<EventHandledResult.UnrecoverableError>(handler(database).handle(Event(1L, event)))
        assertEquals(0, outbox(database, sak).size)
    }

    @Test
    fun `samme vedtak to ganger gir en melding`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)
        val event = vedtakLagret(sak)

        handler(database).handle(Event(1L, event))
        assertIs<EventHandledResult.Success>(handler(database).handle(Event(1L, event)))
        assertIs<EventHandledResult.Success>(handler(database).handle(Event(2L, event)))

        assertEquals(1, deltakelser(database, sak).size)
        assertEquals(1, outbox(database, sak).size)
    }
}
