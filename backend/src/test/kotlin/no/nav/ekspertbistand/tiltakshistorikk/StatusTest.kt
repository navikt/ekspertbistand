@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.infrastruktur.idag
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class StatusTest {

    private val start = LocalDate(2026, 4, 1)

    @Test
    fun `startstatus ut fra startdatoen, aldri AVSLUTTET`() {
        assertEquals(Status.KLAR_FOR_OPPSTART, statusForStartDato(start, LocalDate(2026, 3, 31)))
        assertEquals(Status.GJENNOMFORES, statusForStartDato(start, start))
        assertEquals(Status.GJENNOMFORES, statusForStartDato(start, LocalDate(2026, 7, 1)))
    }

    @Test
    fun `idag er norsk dato`() {
        val klokke = object : Clock {
            override fun now() = Instant.parse("2026-03-31T22:30:00Z")
        }
        assertEquals(LocalDate(2026, 4, 1), idag(klokke))
    }
}
