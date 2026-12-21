package no.nav.ekspertbistand.saksbehandling

import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.infrastruktur.teamLogger
import no.nav.ekspertbistand.norg.BehandlendeEnhetService
import no.nav.ekspertbistand.norg.BehandlendeEnhetUtleder
import org.slf4j.LoggerFactory
import java.util.*

private object KostnadsstedForslag

private val log = LoggerFactory.getLogger("Kostnadssted")
private val teamLog = KostnadsstedForslag.teamLogger()

/**
 * Om saksbehandler kan velge kostnadssted ved foreløpig vedtak. Når `false` viser skjemaet forslaget
 * fra [foreslaKostnadssted] uten å la det endres, og API-et avviser et annet kostnadssted. Sett til `true`
 * for å koble velgeren til igjen. Se `specifications/kostnadssted_behandlende_enhet.md` (kort 772).
 */
const val KOSTNADSSTED_KAN_VELGES = false

/** Enheten i OeBS som belastes for tilskuddet. [navn] er uten enhetsnummer. */
@Serializable
data class Kostnadssted(val enhetsnummer: String, val navn: String)

/**
 * De gyldige kostnadsstedene. Saksbehandler kan bare velge fra lista når [KOSTNADSSTED_KAN_VELGES] er `true`.
 * Midlertidig liste til kort 727 har avklart alle kostnadssteder. Se `specifications/kostnadssted_forelopig_vedtak.md`.
 */
val KOSTNADSSTEDER: List<Kostnadssted> = listOf(
    Kostnadssted("0291", "Nav arbeidslivssenter Øst-Viken"),
    Kostnadssted("0391", "Nav arbeidslivssenter Oslo"),
    Kostnadssted("0491", "Nav arbeidslivssenter Innlandet"),
    Kostnadssted("0691", "Nav arbeidslivssenter Vest-Viken"),
    Kostnadssted("0891", "Nav arbeid og helse Vestfold og Telemark"),
    Kostnadssted("1091", "Nav arbeidslivssenter Agder"),
    Kostnadssted("1191", "Nav arbeidslivssenter Rogaland"),
    Kostnadssted("1291", "Nav arbeidslivssenter Vestland"),
    Kostnadssted("1591", "Nav arbeidslivssenter Møre og Romsdal"),
    Kostnadssted("1891", "Nav arbeidslivssenter Nordland"),
    Kostnadssted("1991", "Nav arbeidslivssenter Troms og Finnmark"),
    Kostnadssted("5772", "Nav arbeidslivssenter Trøndelag"),
)

private val KOSTNADSSTEDER_ETTER_NUMMER = KOSTNADSSTEDER.associateBy { it.enhetsnummer }

fun finnKostnadssted(enhetsnummer: String): Kostnadssted? = KOSTNADSSTEDER_ETTER_NUMMER[enhetsnummer]

/**
 * Kostnadsstedet for saken: [behandlendeEnhet]. For saker hos [BehandlendeEnhetService.NAV_VIKAFOSSEN] er det
 * enheten saken hadde fått uten adressebeskyttelse, slått opp i Ereg og Norg ved hvert kall.
 *
 * Null når oppslaget feiler eller enheten ikke står i [KOSTNADSSTEDER]. Begge deler skal ikke skje og logges
 * som feil. Se `specifications/kostnadssted_forelopig_vedtak.md` og
 * `specifications/kostnadssted_behandlende_enhet.md`.
 */
internal suspend fun foreslaKostnadssted(
    sakId: UUID,
    behandlendeEnhet: String?,
    virksomhetsnummer: String,
    utleder: BehandlendeEnhetUtleder,
): String? {
    val enhet = when (behandlendeEnhet) {
        null -> return null
        BehandlendeEnhetService.NAV_VIKAFOSSEN -> try {
            utleder.enhetForVirksomhet(virksomhetsnummer)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            teamLog.error("Fant ikke forslag til kostnadssted for sakId={}, virksomhet={}", sakId, virksomhetsnummer, e)
            log.error("Fant ikke forslag til kostnadssted for sakId={}. Detaljer i teamLogs.", sakId)
            return null
        }

        else -> behandlendeEnhet
    }
    if (finnKostnadssted(enhet) == null) {
        log.error(
            "Enhet {} er ikke et kostnadssted, sakId={}, behandlendeEnhet={}. Saken kan ikke innvilges før dataene er rettet.",
            enhet, sakId, behandlendeEnhet,
        )
        return null
    }
    return enhet
}
