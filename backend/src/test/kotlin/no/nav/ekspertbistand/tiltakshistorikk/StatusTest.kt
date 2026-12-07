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
    private val slutt = LocalDate(2026, 6, 30)

    @Test
    fun `status ut fra perioden med inklusiv sluttdato`() {
        assertEquals(Status.KLAR_FOR_OPPSTART, statusForPeriode(start, slutt, LocalDate(2026, 3, 31)))
        assertEquals(Status.GJENNOMFORES, statusForPeriode(start, slutt, start))
        assertEquals(Status.GJENNOMFORES, statusForPeriode(start, slutt, slutt))
        assertEquals(Status.AVSLUTTET, statusForPeriode(start, slutt, LocalDate(2026, 7, 1)))
    }

    @Test
    fun `start og slutt samme dag`() {
        assertEquals(Status.KLAR_FOR_OPPSTART, statusForPeriode(start, start, LocalDate(2026, 3, 31)))
        assertEquals(Status.GJENNOMFORES, statusForPeriode(start, start, start))
        assertEquals(Status.AVSLUTTET, statusForPeriode(start, start, LocalDate(2026, 4, 2)))
    }

    @Test
    fun `idag er norsk dato`() {
        val klokke = object : Clock {
            override fun now() = Instant.parse("2026-03-31T22:30:00Z")
        }
        assertEquals(LocalDate(2026, 4, 1), idag(klokke))
    }
}
