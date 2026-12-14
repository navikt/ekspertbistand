package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status

/**
 * Startstatusen til deltakelsen per [dato]. Brukes ved vedtak, med vedtaksdatoen, og av
 * [TiltakshistorikkStatusjobb]. `AVSLUTTET` kommer bare fra `TiltaksgjennomforingAvsluttet`, og
 * sluttilstander fra saken (`AVBRUTT`, `ANNULLERT`) kommer heller ikke herfra.
 */
fun statusForStartDato(startDato: LocalDate, dato: LocalDate): Status =
    if (dato < startDato) Status.KLAR_FOR_OPPSTART else Status.GJENNOMFORES
