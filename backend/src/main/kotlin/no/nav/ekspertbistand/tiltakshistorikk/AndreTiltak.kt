package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("no.nav.ekspertbistand.tiltakshistorikk.AndreTiltak")

private class Statuser(val telles: Set<String>, val tellesIkke: Set<String>)

private val statuserPerType = mapOf(
    "ArenaDeltakelse" to Statuser(
        telles = setOf(
            "AKTUELL", "INFORMASJONSMOTE", "TAKKET_JA_TIL_TILBUD", "TILBUD", "VENTELISTE", "GJENNOMFORES",
        ),
        tellesIkke = setOf(
            "AVSLAG", "DELTAKELSE_AVBRUTT", "FEILREGISTRERT", "FULLFORT", "GJENNOMFORING_AVBRUTT",
            "GJENNOMFORING_AVLYST", "IKKE_AKTUELL", "IKKE_MOTT", "TAKKET_NEI_TIL_TILBUD",
        ),
    ),
    "TeamKometDeltakelse" to Statuser(
        telles = setOf(
            "UTKAST_TIL_PAMELDING", "SOKT_INN", "VURDERES", "VENTELISTE", "VENTER_PA_OPPSTART", "DELTAR",
        ),
        tellesIkke = setOf(
            "AVBRUTT", "AVBRUTT_UTKAST", "FEILREGISTRERT", "FULLFORT", "HAR_SLUTTET", "IKKE_AKTUELL",
            "KLADD", "PABEGYNT_REGISTRERING",
        ),
    ),
    "TeamTiltakAvtale" to Statuser(
        telles = setOf("PAABEGYNT", "MANGLER_GODKJENNING", "KLAR_FOR_OPPSTART", "GJENNOMFORES"),
        tellesIkke = setOf("AVSLUTTET", "AVBRUTT", "ANNULLERT"),
    ),
)

/**
 * Antall pågående og planlagte tiltak, uten deltakelsen for saken [sakId].
 * Ukjent type eller status telles, så vi heller viser ett tiltak for mye enn ett for lite.
 */
fun antallAndreTiltak(deltakelser: List<Tiltaksdeltakelse>, sakId: String, idag: LocalDate): Int =
    deltakelser.count { deltakelse ->
        !deltakelse.id.equals(sakId, ignoreCase = true) &&
            deltakelse.sluttDato.let { it == null || it >= idag } &&
            deltakelse.harTellendeStatus()
    }

private fun Tiltaksdeltakelse.harTellendeStatus(): Boolean {
    val statuser = statuserPerType[type]
    if (statuser != null && status in statuser.tellesIkke) return false
    if (statuser == null || status !in statuser.telles) {
        log.warn("Ukjent deltakelse fra tiltakshistorikken telles med: type={}, status={}", type, status)
    }
    return true
}
