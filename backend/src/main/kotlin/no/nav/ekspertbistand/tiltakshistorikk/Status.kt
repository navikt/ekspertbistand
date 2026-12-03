package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status

/**
 * Statusen deltakelsen har ut fra tiltaksperioden. [sluttDato] er inklusiv. Brukes ved vedtak og av
 * [TiltakshistorikkStatusjobb]. Sluttilstander fra saken (`AVBRUTT`, `ANNULLERT`) kommer ikke herfra.
 */
fun statusForPeriode(startDato: LocalDate, sluttDato: LocalDate, idag: LocalDate): Status = when {
    idag < startDato -> Status.KLAR_FOR_OPPSTART
    idag <= sluttDato -> Status.GJENNOMFORES
    else -> Status.AVSLUTTET
}
