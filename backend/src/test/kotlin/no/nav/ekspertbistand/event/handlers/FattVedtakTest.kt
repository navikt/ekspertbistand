package no.nav.ekspertbistand.event.handlers

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.tilVedtakLagret
import no.nav.ekspertbistand.event.domain.VedtakDomain
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.VedtakTable
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal const val SAKSBEHANDLER_IDENT = "Z123456"
internal const val BESLUTTER_IDENT = "B123456"

@OptIn(ExperimentalTime::class)
private val innstiltTidspunkt = Instant.parse("2026-11-23T08:00:00Z")

/** Lagrer søknad og sak og sender et foreløpig vedtak til beslutter, så saken står i `TIL_BESLUTNING`. */
@OptIn(ExperimentalTime::class)
internal suspend fun tilBeslutning(
    database: Database,
    utfall: ForelopigUtfall = ForelopigUtfall.INNVILGE,
    sak: LagretSak = lagreSoknadOgSak(database),
    eventId: Long = 100L,
): LagretSak {
    settStatus(database, sak, Saksstatus.UNDER_BEHANDLING)
    val resultat = LagreForelopigVedtak(database).handle(
        Event(
            eventId,
            EventData.ForelopigVedtakSendtTilBeslutter(
                sakId = sak.sakId.toString(),
                soknadId = sak.soknadId.toString(),
                utfall = utfall,
                innvilgetBelop = if (utfall == ForelopigUtfall.AVSLAA) null else 9999,
                tiltaksperiodeFra = if (utfall == ForelopigUtfall.AVSLAA) null else LocalDate(2026, 11, 22),
                tiltaksperiodeTil = if (utfall == ForelopigUtfall.AVSLAA) null else LocalDate(2026, 12, 31),
                begrunnelseDeltaker = "Til deltaker",
                begrunnelseArbeidsgiver = if (utfall == ForelopigUtfall.INNVILGE) null else "Til arbeidsgiver",
                innstiltAvIdent = SAKSBEHANDLER_IDENT,
                tidspunkt = innstiltTidspunkt,
                kostnadssted = if (utfall == ForelopigUtfall.AVSLAA) null else "0391",
            )
        )
    )
    assertIs<EventHandledResult.Success>(resultat)
    return sak
}

internal fun hentVedtakRader(database: Database, sak: LagretSak): List<ResultRow> = transaction(database) {
    VedtakTable.selectAll().where { VedtakTable.sakId eq sak.sakId }.toList()
}

internal fun hentVedtakLagret(database: Database): List<EventData.VedtakLagret> = transaction(database) {
    QueuedEvents.selectAll()
        .orderBy(QueuedEvents.id)
        .map { it.tilQueuedEvent().eventData }
        .filterIsInstance<EventData.VedtakLagret>()
}

/** Kjører [FattVedtak] på [fattet] og gir [EventData.VedtakLagret] som ble publisert. */
internal suspend fun lagreVedtak(database: Database, fattet: EventData.VedtakFattet): Event<EventData.VedtakLagret> {
    assertIs<EventHandledResult.Success>(FattVedtak(database).handle(Event(1L, fattet)))
    return Event(2L, hentVedtakLagret(database).single())
}

@OptIn(ExperimentalTime::class)
internal fun vedtakFattet(
    sak: LagretSak,
    utfall: Saksstatus = Saksstatus.INNVILGET,
    versjon: Int = 1,
    fattetAv: String = BESLUTTER_IDENT,
) = TestEventData.vedtakFattet(
    sakId = sak.sakId.toString(),
    soknadId = sak.soknadId.toString(),
    utfall = if (utfall == Saksstatus.AVSLATT) VedtakDomain.Utfall.AVSLAA else VedtakDomain.Utfall.INNVILGE,
    versjon = versjon,
    fattetAvIdent = fattetAv,
    tidspunkt = Instant.parse("2026-11-24T09:00:00Z"),
)

@OptIn(ExperimentalTime::class)
class FattVedtakTest {

    @Test
    fun `lagrer vedtaket, setter INNVILGET og publiserer VedtakLagret og SakOppdatert`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        val sakslogg = hentSakOppdatert(database).size
        val vedtakFattet = vedtakFattet(sak)

        val resultat = FattVedtak(database).handle(Event(1L, vedtakFattet))

        assertIs<EventHandledResult.Success>(resultat)
        assertEquals(Saksstatus.INNVILGET.name, hentSak(database, sak)[SakTable.status])
        val vedtak = hentVedtakRader(database, sak).single()
        assertEquals(Saksstatus.INNVILGET.name, vedtak[VedtakTable.utfall])
        assertEquals(BESLUTTER_IDENT, vedtak[VedtakTable.fattetAvIdent])
        assertEquals("Beslutter Navn", vedtak[VedtakTable.fattetAvNavn])
        assertEquals(1L, vedtak[VedtakTable.eventId])
        assertEquals(Instant.parse("2026-11-24T09:00:00Z"), vedtak[VedtakTable.fattetTidspunkt])

        val logg = hentSakOppdatert(database).drop(sakslogg).single()
        assertEquals(AktorRolle.BESLUTTER, logg.utfortAvRolle)
        assertEquals(BESLUTTER_IDENT, logg.utfortAvIdent)
        assertEquals("Vedtak fattet: innvilget", logg.notat)

        assertEquals(vedtakFattet.tilVedtakLagret(vedtak[VedtakTable.id]), hentVedtakLagret(database).single())
    }

    @Test
    fun `avslag setter AVSLATT`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database, ForelopigUtfall.AVSLAA)

        FattVedtak(database).handle(Event(1L, vedtakFattet(sak, Saksstatus.AVSLATT)))

        assertEquals(Saksstatus.AVSLATT.name, hentSak(database, sak)[SakTable.status])
        assertEquals("Vedtak fattet: avslått", hentSakOppdatert(database).last().notat)
        assertEquals(Saksstatus.AVSLATT, hentVedtakLagret(database).single().utfall)
    }

    @Test
    fun `samme event to ganger gir én rad, én VedtakLagret og én SakOppdatert`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        val sakslogg = hentSakOppdatert(database).size
        val handler = FattVedtak(database)
        val event = Event(1L, vedtakFattet(sak))

        assertIs<EventHandledResult.Success>(handler.handle(event))
        assertIs<EventHandledResult.Success>(handler.handle(event))

        assertEquals(1, hentVedtakRader(database, sak).size)
        assertEquals(1, hentVedtakLagret(database).size)
        assertEquals(sakslogg + 1, hentSakOppdatert(database).size)
    }

    @Test
    fun `utdatert versjon gir ingen endring`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        val sakslogg = hentSakOppdatert(database).size

        val resultat = FattVedtak(database).handle(Event(1L, vedtakFattet(sak, versjon = 2)))

        assertIs<EventHandledResult.Success>(resultat)
        assertEquals(Saksstatus.TIL_BESLUTNING.name, hentSak(database, sak)[SakTable.status])
        assertTrue(hentVedtakRader(database, sak).isEmpty())
        assertTrue(hentVedtakLagret(database).isEmpty())
        assertEquals(sakslogg, hentSakOppdatert(database).size)
    }

    @Test
    fun `sak som ikke er TIL_BESLUTNING gir ingen endring`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        settStatus(database, sak, Saksstatus.UNDER_BEHANDLING)

        assertIs<EventHandledResult.Success>(FattVedtak(database).handle(Event(1L, vedtakFattet(sak))))

        assertEquals(Saksstatus.UNDER_BEHANDLING.name, hentSak(database, sak)[SakTable.status])
        assertTrue(hentVedtakRader(database, sak).isEmpty())
        assertTrue(hentVedtakLagret(database).isEmpty())
    }

    @Test
    fun `inhabil beslutter gir ingen endring`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        val sakslogg = hentSakOppdatert(database).size

        val resultat = FattVedtak(database).handle(Event(1L, vedtakFattet(sak, fattetAv = SAKSBEHANDLER_IDENT)))

        assertIs<EventHandledResult.Success>(resultat)
        assertEquals(Saksstatus.TIL_BESLUTNING.name, hentSak(database, sak)[SakTable.status])
        assertTrue(hentVedtakRader(database, sak).isEmpty())
        assertTrue(hentVedtakLagret(database).isEmpty())
        assertEquals(sakslogg, hentSakOppdatert(database).size)
    }

    @Test
    fun `nytt vedtak på allerede besluttet sak gir ingen ny rad`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val sak = tilBeslutning(database)
        val handler = FattVedtak(database)

        handler.handle(Event(1L, vedtakFattet(sak)))
        assertIs<EventHandledResult.Success>(handler.handle(Event(2L, vedtakFattet(sak))))

        assertEquals(1L, hentVedtakRader(database, sak).single()[VedtakTable.eventId])
        assertEquals(1, hentVedtakLagret(database).size)
    }
}
