@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.tiltaksgjennomforing

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.event.handlers.hentSakOppdatert
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreFattetVedtak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.SakTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Sluttdatoen fra [lagreFattetVedtak] er 2026-12-31. Dagen etter i Norge starter 2026-12-31T23:00:00Z. */
class TiltaksgjennomforingAvsluttetJobbTest {

    private fun jobb(database: Database, naa: String) = TiltaksgjennomforingAvsluttetJobb(
        database,
        object : Clock {
            override fun now() = Instant.parse(naa)
        },
    )

    private fun innvilgetSak(database: Database): LagretSak {
        val sak = lagreSoknadOgSak(database)
        transaction(database) { lagreFattetVedtak(sak.sakId, ForelopigUtfall.INNVILGE, 10_000) }
        return sak
    }

    @Test
    fun `publiserer dagen etter sluttdatoen med periode og sakslogg`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = innvilgetSak(database)

        assertEquals(0, jobb(database, "2026-12-31T22:59:00Z").kjor())
        assertEquals(1, jobb(database, "2026-12-31T23:30:00Z").kjor())

        val hendelse = hentTiltaksgjennomforingAvsluttet(database).single()
        assertEquals(sak.sakId.toString(), hendelse.sakId)
        assertEquals(sak.soknadId.toString(), hendelse.soknadId)
        assertEquals(LocalDate(2026, 11, 1), hendelse.tiltaksperiodeFra)
        assertEquals(LocalDate(2026, 12, 31), hendelse.tiltaksperiodeTil)
        assertEquals(TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT, hendelse.arsak)
        assertNull(hendelse.sluttrapportId)
        assertEquals(Instant.parse("2026-12-31T23:30:00Z"), hendelse.tidspunkt)

        val sakslogg = hentSakOppdatert(database).single()
        assertEquals(AktorRolle.SYSTEM, sakslogg.utfortAvRolle)
        assertNull(sakslogg.utfortAvIdent)
        assertEquals("Tiltaksgjennomføringen er avsluttet: sluttdato passert", sakslogg.notat)
    }

    @Test
    fun `publiserer én gang per sak`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        innvilgetSak(database)

        assertEquals(1, jobb(database, "2027-01-02T12:00:00Z").kjor())
        assertEquals(0, jobb(database, "2027-01-02T13:00:00Z").kjor())

        assertEquals(1, hentTiltaksgjennomforingAvsluttet(database).size)
        assertEquals(1, hentSakOppdatert(database).size)
    }

    @Test
    fun `publiserer ikke for avslag, Arena-saker eller saker uten vedtak`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val avslag = lagreSoknadOgSak(database)
        transaction(database) { lagreFattetVedtak(avslag.sakId, ForelopigUtfall.AVSLAA, null) }
        val arena = innvilgetSak(database)
        transaction(database) {
            SakTable.update({ SakTable.sakId eq arena.sakId }) {
                it[kildeTilBehandling] = KildeTilBehandling.ARENA.name
            }
        }
        lagreSoknadOgSak(database)

        assertEquals(0, jobb(database, "2027-06-01T12:00:00Z").kjor())

        assertTrue(hentTiltaksgjennomforingAvsluttet(database).isEmpty())
        assertTrue(transaction(database) { TiltaksgjennomforingAvsluttetTable.selectAll().empty() })
    }
}

internal fun hentTiltaksgjennomforingAvsluttet(database: Database): List<EventData.TiltaksgjennomforingAvsluttet> =
    transaction(database) {
        QueuedEvents.selectAll()
            .orderBy(QueuedEvents.id)
            .map { it.tilQueuedEvent().eventData }
            .filterIsInstance<EventData.TiltaksgjennomforingAvsluttet>()
    }
