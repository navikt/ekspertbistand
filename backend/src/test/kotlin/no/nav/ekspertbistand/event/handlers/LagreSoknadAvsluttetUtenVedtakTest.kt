package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.domain.SoknadDomainV2
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.SoknadAvsluttetUtenVedtakTable
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.soknad.arbeidsgiverTilgangVarighet
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
private fun avsluttet(
    sak: LagretSak,
    arsak: SoknadAvsluttetUtenVedtak.Arsak = SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET,
) = TestEventData.soknadAvsluttetUtenVedtak(
    sakId = sak.sakId.toString(),
    soknadId = sak.soknadId.toString(),
    arsak = arsak,
    avsluttetAvIdent = SAKSBEHANDLER_IDENT,
    tidspunkt = Instant.parse("2026-12-10T09:00:00Z"),
)

private fun hentAvsluttetUtenVedtakRader(database: Database, sak: LagretSak): List<ResultRow> = transaction(database) {
    SoknadAvsluttetUtenVedtakTable.selectAll().where { SoknadAvsluttetUtenVedtakTable.sakId eq sak.sakId }.toList()
}

private fun hentLagret(database: Database): List<EventData.SoknadAvsluttetUtenVedtakLagret> = transaction(database) {
    QueuedEvents.selectAll()
        .orderBy(QueuedEvents.id)
        .map { it.tilQueuedEvent().eventData }
        .filterIsInstance<EventData.SoknadAvsluttetUtenVedtakLagret>()
}

private fun hentSoknad(database: Database, sak: LagretSak): ResultRow = transaction(database) {
    SoknadTable.selectAll().where { SoknadTable.id eq sak.soknadId }.single()
}

@OptIn(ExperimentalTime::class)
class LagreSoknadAvsluttetUtenVedtakTest {

    private val now = Instant.parse("2026-12-10T10:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = this@LagreSoknadAvsluttetUtenVedtakTest.now
    }

    private fun underBehandling(database: Database): LagretSak =
        lagreSoknadOgSak(database).also { settStatus(database, it, Saksstatus.UNDER_BEHANDLING) }

    @Test
    fun `trukket setter sak og søknad, lagrer tekstene og publiserer SakOppdatert`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = underBehandling(database)
        val sakslogg = hentSakOppdatert(database).size

        val resultat = LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(1L, avsluttet(sak)))

        assertIs<EventHandledResult.Success>(resultat)
        assertEquals(Saksstatus.SOKNAD_TRUKKET.name, hentSak(database, sak)[SakTable.status])
        val soknad = hentSoknad(database, sak)
        assertEquals(SoknadStatus.trukket.name, soknad[SoknadTable.status])
        assertEquals(now.plus(arbeidsgiverTilgangVarighet), soknad[SoknadTable.arbeidsgiverTilgangTil])

        val rad = hentAvsluttetUtenVedtakRader(database, sak).single()
        assertEquals(SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET.name, rad[SoknadAvsluttetUtenVedtakTable.arsak])
        assertEquals("Tekst til deltaker", rad[SoknadAvsluttetUtenVedtakTable.tekstDeltaker])
        assertEquals("Tekst til arbeidsgiver", rad[SoknadAvsluttetUtenVedtakTable.tekstArbeidsgiver])
        assertEquals(SAKSBEHANDLER_IDENT, rad[SoknadAvsluttetUtenVedtakTable.avsluttetAvIdent])
        assertEquals("Saksbehandler Navn", rad[SoknadAvsluttetUtenVedtakTable.avsluttetAvNavn])
        assertEquals(Instant.parse("2026-12-10T09:00:00Z"), rad[SoknadAvsluttetUtenVedtakTable.tidspunkt])

        val lagret = hentLagret(database).single()
        val data = avsluttet(sak)
        assertEquals(SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET, lagret.arsak)
        assertEquals(data.tekstDeltaker, lagret.tekstDeltaker)
        assertEquals(data.tekstArbeidsgiver, lagret.tekstArbeidsgiver)
        assertEquals(data.avsluttetAvIdent, lagret.avsluttetAvIdent)
        assertEquals(data.tidspunkt, lagret.tidspunkt)
        assertEquals(SakDomain.Status.SOKNAD_TRUKKET, lagret.sak.status)
        assertEquals(SoknadDomainV2.Status.trukket, lagret.soknad.status)

        val logg = hentSakOppdatert(database).drop(sakslogg).single()
        assertEquals(AktorRolle.SAKSBEHANDLER, logg.utfortAvRolle)
        assertEquals(SAKSBEHANDLER_IDENT, logg.utfortAvIdent)
        assertEquals("Søknaden er trukket tilbake", logg.notat)
        assertEquals(Instant.parse("2026-12-10T09:00:00Z"), logg.tidspunkt)
    }

    @Test
    fun `avvist setter SOKNAD_AVVIST og avvist`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = underBehandling(database)

        LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(1L, avsluttet(sak, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST)))

        assertEquals(Saksstatus.SOKNAD_AVVIST.name, hentSak(database, sak)[SakTable.status])
        assertEquals(SoknadStatus.avvist.name, hentSoknad(database, sak)[SoknadTable.status])
        assertEquals("Søknaden er avvist", hentSakOppdatert(database).last().notat)
        val lagret = hentLagret(database).single()
        assertEquals(SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST, lagret.arsak)
        assertEquals(SakDomain.Status.SOKNAD_AVVIST, lagret.sak.status)
        assertEquals(SoknadDomainV2.Status.avvist, lagret.soknad.status)
    }

    @Test
    fun `sak hos beslutter kan avsluttes`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)

        assertIs<EventHandledResult.Success>(LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(1L, avsluttet(sak))))

        assertEquals(Saksstatus.SOKNAD_TRUKKET.name, hentSak(database, sak)[SakTable.status])
        assertEquals(SoknadStatus.trukket.name, hentSoknad(database, sak)[SoknadTable.status])
    }

    @Test
    fun `vedtak etter avslutning uten vedtak avvises`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(1L, avsluttet(sak)))

        assertIs<EventHandledResult.Success>(FattVedtak(database).handle(Event(2L, vedtakFattet(sak))))

        assertEquals(Saksstatus.SOKNAD_TRUKKET.name, hentSak(database, sak)[SakTable.status])
        assertTrue(hentVedtakRader(database, sak).isEmpty())
    }

    @Test
    fun `avslutning uten vedtak etter vedtak avvises`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        FattVedtak(database).handle(Event(1L, vedtakFattet(sak)))
        val sakslogg = hentSakOppdatert(database).size

        assertIs<EventHandledResult.Success>(LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(2L, avsluttet(sak))))

        assertEquals(Saksstatus.INNVILGET.name, hentSak(database, sak)[SakTable.status])
        assertEquals(SoknadStatus.innsendt.name, hentSoknad(database, sak)[SoknadTable.status])
        assertTrue(hentAvsluttetUtenVedtakRader(database, sak).isEmpty())
        assertEquals(sakslogg, hentSakOppdatert(database).size)
        assertTrue(hentLagret(database).isEmpty())
    }

    @Test
    fun `sak som er OPPRETTET gir ingen endring`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = lagreSoknadOgSak(database)

        assertIs<EventHandledResult.Success>(LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(1L, avsluttet(sak))))

        assertEquals(Saksstatus.OPPRETTET.name, hentSak(database, sak)[SakTable.status])
        assertTrue(hentAvsluttetUtenVedtakRader(database, sak).isEmpty())
        assertEquals(SoknadStatus.innsendt.name, hentSoknad(database, sak)[SoknadTable.status])
        assertTrue(hentLagret(database).isEmpty())
    }

    @Test
    fun `samme event to ganger gir én rad, én SakOppdatert og én Lagret`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = underBehandling(database)
        val sakslogg = hentSakOppdatert(database).size
        val handler = LagreSoknadAvsluttetUtenVedtak(database, clock)
        val event = Event(1L, avsluttet(sak))

        assertIs<EventHandledResult.Success>(handler.handle(event))
        assertIs<EventHandledResult.Success>(handler.handle(event))

        assertEquals(1, hentAvsluttetUtenVedtakRader(database, sak).size)
        assertEquals(sakslogg + 1, hentSakOppdatert(database).size)
        assertEquals(1, hentLagret(database).size)
    }

    @Test
    fun `ny avslutning uten vedtak på avsluttet sak gir ingen ny rad`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = underBehandling(database)
        val handler = LagreSoknadAvsluttetUtenVedtak(database, clock)

        handler.handle(Event(1L, avsluttet(sak)))
        val sakslogg = hentSakOppdatert(database).size
        assertIs<EventHandledResult.Success>(handler.handle(Event(2L, avsluttet(sak, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST))))

        assertEquals(Saksstatus.SOKNAD_TRUKKET.name, hentSak(database, sak)[SakTable.status])
        assertEquals(SoknadStatus.trukket.name, hentSoknad(database, sak)[SoknadTable.status])
        assertEquals(sakslogg, hentSakOppdatert(database).size)
        assertEquals(SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET.name, hentAvsluttetUtenVedtakRader(database, sak).single()[SoknadAvsluttetUtenVedtakTable.arsak])
        assertEquals(1, hentLagret(database).size)
    }

    @Test
    fun `søknad som ikke er innsendt beholder statusen, men saken avsluttes`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = underBehandling(database)
        transaction(database) {
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) { it[status] = SoknadStatus.avlyst.name }
        }

        assertIs<EventHandledResult.Success>(LagreSoknadAvsluttetUtenVedtak(database, clock).handle(Event(1L, avsluttet(sak))))

        assertEquals(Saksstatus.SOKNAD_TRUKKET.name, hentSak(database, sak)[SakTable.status])
        assertEquals(SoknadStatus.avlyst.name, hentSoknad(database, sak)[SoknadTable.status])
    }
}
