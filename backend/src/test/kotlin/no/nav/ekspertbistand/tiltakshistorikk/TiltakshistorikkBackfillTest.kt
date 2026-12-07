@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.coroutines.runBlocking
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventQueue
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.handlers.PubliserDeltakelseTilTiltakshistorikk
import no.nav.ekspertbistand.event.handlers.vedtakFattet
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.TestDatabase
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Tiltaksperioden i [TestEventData.sampleVedtakDomain] er 2026-04-01 til 2026-06-30. */
class TiltakshistorikkBackfillTest {

    private val klokke = object : Clock {
        override fun now() = Instant.parse("2026-03-15T12:00:00Z")
    }

    private lateinit var testDb: TestDatabase
    private lateinit var database: Database
    private lateinit var backfill: TiltakshistorikkBackfill

    @BeforeTest
    fun setup() {
        testDb = TestDatabase.isolert()
        database = testDb.config.jdbcDatabase
        backfill = TiltakshistorikkBackfill(database, klokke)
    }

    @AfterTest
    fun teardown() {
        testDb.close()
    }

    private fun leggIEventLog(data: EventData) = transaction(database) {
        EventQueue.finalize(publishEventQueue(data).id)
    }

    private fun outbox(sak: LagretSak) = transaction(database) {
        TiltakshistorikkOutbox.selectAll().where { TiltakshistorikkOutbox.sakId eq sak.sakId }.toList()
    }

    private fun deltakelser(sak: LagretSak) = transaction(database) {
        TiltakshistorikkDeltakelse.selectAll().where { TiltakshistorikkDeltakelse.sakId eq sak.sakId }.toList()
    }

    @Test
    fun `innvilget vedtak uten deltakelse gir deltakelse og outbox-rad med feltene fra eventen`() {
        val sak = lagreSoknadOgSak(database)
        val event = vedtakFattet(sak)
        leggIEventLog(event)

        backfill.poll()

        val melding = outbox(sak).single()[TiltakshistorikkOutbox.meldingJson]!!
        assertEquals(sak.sakId.toString(), melding.deltakelseId)
        assertEquals(event.soknad.ansatt.fnr, melding.deltakerFnr)
        assertEquals(event.soknad.virksomhet.virksomhetsnummer, melding.virksomhetsnummer)
        assertEquals(event.vedtak.tiltaksperiodeFra, melding.startDato)
        assertEquals(event.vedtak.tiltaksperiodeTil, melding.sluttDato)
        assertEquals(Status.KLAR_FOR_OPPSTART, melding.status)
        assertEquals(event.tidspunkt, melding.opprettetTidspunkt)
        assertEquals(event.tidspunkt, melding.sistEndret)
        assertEquals(melding, deltakelser(sak).single()[TiltakshistorikkDeltakelse.meldingJson])
    }

    @Test
    fun `deltakelse fra handleren gir ingen ny outbox-rad`() {
        val sak = lagreSoknadOgSak(database)
        val event = vedtakFattet(sak)
        runBlocking {
            PubliserDeltakelseTilTiltakshistorikk(database, klokke).handle(Event(1L, event))
        }
        leggIEventLog(event)

        backfill.poll()

        assertEquals(1, deltakelser(sak).size)
        assertEquals(1, outbox(sak).size)
    }

    @Test
    fun `avslag, Arena-sak og vedtak uten tiltaksperiode gir ingen deltakelse`() {
        val avslag = lagreSoknadOgSak(database)
        val arena = lagreSoknadOgSak(database)
        val utenPeriode = lagreSoknadOgSak(database)
        leggIEventLog(vedtakFattet(avslag, Saksstatus.AVSLATT))
        leggIEventLog(
            TestEventData.vedtakFattet(
                sakId = arena.sakId.toString(),
                soknadId = arena.soknadId.toString(),
                sak = TestEventData.sampleSakDomain.copy(
                    sakId = arena.sakId.toString(),
                    kildeTilBehandling = SakDomain.KildeTilBehandling.ARENA,
                ),
            )
        )
        leggIEventLog(
            TestEventData.vedtakFattet(
                sakId = utenPeriode.sakId.toString(),
                soknadId = utenPeriode.soknadId.toString(),
                vedtak = TestEventData.sampleVedtakDomain().copy(tiltaksperiodeTil = null),
            )
        )

        backfill.poll()

        listOf(avslag, arena, utenPeriode).forEach { sak ->
            assertEquals(0, deltakelser(sak).size)
            assertEquals(0, outbox(sak).size)
        }
    }
}
