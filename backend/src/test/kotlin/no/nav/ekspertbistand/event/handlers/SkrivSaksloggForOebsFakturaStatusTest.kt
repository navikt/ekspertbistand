package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.OebsFakturaStatusDomain
import no.nav.ekspertbistand.event.domain.OebsFakturaStatusDomain.Status
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class SkrivSaksloggForOebsFakturaStatusTest {

    private val nr = "E-2026/1000001-1-1"
    private val statusTidspunkt = Instant.parse("2026-11-17T10:30:28Z")

    private fun faktura(status: Status, feilKode: String? = null, feilMelding: String? = null) =
        OebsFakturaStatusDomain(
            fakturanummer = nr,
            bestillingsnummer = "E-2026/1000001-1",
            status = status,
            statusSistOppdatert = statusTidspunkt,
            feilKode = feilKode,
            feilMelding = feilMelding,
            kvittering = TestEventData.oebsKvittering,
        )

    private fun event(faktura: OebsFakturaStatusDomain) =
        Event(1L, TestEventData.oebsFakturaStatusMottatt.copy(faktura = faktura))

    @Test
    fun `FULLT_BETALT gir sakslogg med tidspunktet fra VALP`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val event = event(faktura(Status.FULLT_BETALT))

        assertIs<EventHandledResult.Success>(SkrivSaksloggForOebsFakturaStatus(database).handle(event))

        val logg = hentSakOppdatert(database).single()
        assertEquals(event.data.sakId, logg.sakId)
        assertEquals(event.data.soknadId, logg.soknadId)
        assertEquals(AktorRolle.SYSTEM, logg.utfortAvRolle)
        assertNull(logg.utfortAvIdent)
        assertEquals("Utbetaling sendt til banken: $nr", logg.notat)
        assertEquals(statusTidspunkt, logg.tidspunkt)
    }

    @Test
    fun `samme event to ganger gir en sakslogg`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val handler = SkrivSaksloggForOebsFakturaStatus(database)
        val event = event(faktura(Status.SENDT))

        assertIs<EventHandledResult.Success>(handler.handle(event))
        assertIs<EventHandledResult.Success>(handler.handle(event))

        assertEquals("Utbetaling til OeBS sendt: $nr", hentSakOppdatert(database).single().notat)
    }

    @Test
    fun `notat for hver status`() {
        assertEquals("Utbetaling til OeBS sendt: $nr", saksloggNotat(faktura(Status.SENDT)))
        assertEquals("Utbetaling til OeBS opprettet: $nr", saksloggNotat(faktura(Status.IKKE_BETALT)))
        assertEquals("Utbetaling delvis sendt til banken: $nr", saksloggNotat(faktura(Status.DELVIS_BETALT)))
        assertEquals("Utbetaling sendt til banken: $nr", saksloggNotat(faktura(Status.FULLT_BETALT)))
    }

    @Test
    fun `FEILET tar med det VALP sendte av feilkode og feilmelding`() {
        assertEquals(
            "Utbetaling til OeBS feilet: $nr. Ugyldig kontonummer (AP_INVALID_BANK)",
            saksloggNotat(faktura(Status.FEILET, "AP_INVALID_BANK", "Ugyldig kontonummer")),
        )
        assertEquals(
            "Utbetaling til OeBS feilet: $nr. Ugyldig kontonummer",
            saksloggNotat(faktura(Status.FEILET, feilMelding = "Ugyldig kontonummer")),
        )
        assertEquals("Utbetaling til OeBS feilet: $nr", saksloggNotat(faktura(Status.FEILET)))
    }
}
