package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.soknad.DTO
import kotlin.time.ExperimentalTime

/**
 * Payload til brevene om søknad trukket tilbake eller avvist. Brevene har ingen hilsen, så enhet og
 * saksbehandler er ikke med. Har deltakers fødselsnummer, og [tekst] er fritekst fra saksbehandleren til
 * mottakeren og kan ha helseopplysninger. Se `specifications/soknad_trukket_og_avvist.md`.
 */
@Serializable
data class AvsluttUtenVedtakBrevData(
    val dato: String,
    val saksnummer: String?,
    val deltaker: VedtaksbrevData.Deltaker,
    val arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    val tekst: String,
)

fun avsluttUtenVedtakBrevMal(arsak: Arsak, mottaker: Mottaker): String = when (arsak) {
    Arsak.SOKNAD_TRUKKET -> when (mottaker) {
        Mottaker.DELTAKER -> "trukketDeltaker"
        Mottaker.ARBEIDSGIVER -> "trukketArbeidsgiver"
    }

    Arsak.SOKNAD_AVVIST -> when (mottaker) {
        Mottaker.DELTAKER -> "avvistDeltaker"
        Mottaker.ARBEIDSGIVER -> "avvistArbeidsgiver"
    }
}

fun avsluttUtenVedtakBrevFilnavn(arsak: Arsak, mottaker: Mottaker): String {
    val hva = when (arsak) {
        Arsak.SOKNAD_TRUKKET -> "soknad-trukket"
        Arsak.SOKNAD_AVVIST -> "soknad-avvist"
    }
    return "$hva-${mottaker.name.lowercase()}.pdf"
}

/** Bygger payloaden til brevet for [mottaker]. Bare teksten til [mottaker] kommer med. */
fun avsluttUtenVedtakBrevData(
    saksnummer: String?,
    deltaker: VedtaksbrevData.Deltaker,
    arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    tekstDeltaker: String,
    tekstArbeidsgiver: String,
    mottaker: Mottaker,
    dato: LocalDate,
) = AvsluttUtenVedtakBrevData(
    dato = dato.somBrevdato(),
    saksnummer = saksnummer,
    deltaker = deltaker,
    arbeidsgiver = arbeidsgiver,
    tekst = when (mottaker) {
        Mottaker.DELTAKER -> tekstDeltaker
        Mottaker.ARBEIDSGIVER -> tekstArbeidsgiver
    },
)

private val OSLO = TimeZone.of("Europe/Oslo")

/**
 * Brevet til [mottaker], bygd bare fra eventen, slik søknaden var da den ble avsluttet. Brevdato er
 * [EventData.SoknadAvsluttetUtenVedtakLagret.tidspunkt] i Oslo-tid. Brevet er usladdet.
 */
@OptIn(ExperimentalTime::class)
fun EventData.SoknadAvsluttetUtenVedtakLagret.avsluttUtenVedtakBrev(mottaker: Mottaker): AvsluttUtenVedtakBrevData =
    avsluttUtenVedtakBrevData(
        saksnummer = sak.saksnummer,
        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
            navn = soknad.virksomhet.virksomhetsnavn,
            orgnr = soknad.virksomhet.virksomhetsnummer,
        ),
        tekstDeltaker = tekstDeltaker,
        tekstArbeidsgiver = tekstArbeidsgiver,
        mottaker = mottaker,
        dato = tidspunkt.toLocalDateTime(OSLO).date,
    )

/** Samme regel som [VedtaksbrevData.sladdVedAdressebeskyttelse]: navn og fødselsnummer sladdes ved kode 6 og 7. */
fun AvsluttUtenVedtakBrevData.sladdVedAdressebeskyttelse(
    adressebeskyttelse: SakDomain.Adressebeskyttelse?,
): AvsluttUtenVedtakBrevData = when (adressebeskyttelse) {
    SakDomain.Adressebeskyttelse.FORTROLIG,
    SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG -> copy(deltaker = SLADDET_DELTAKER)
    null -> this
}

/** Brevdatoen: tidspunktet avslutningen ble lagret, i Oslo-tid. */
@OptIn(ExperimentalTime::class)
fun AvsluttUtenVedtakDTO.brevdato(): LocalDate = tidspunkt.toLocalDateTime(OSLO).date

/**
 * Brevet til [mottaker], bygd fra den lagrede avslutningen og søknaden. Gir samme brev som
 * [EventData.SoknadAvsluttetUtenVedtakLagret.avsluttUtenVedtakBrev]. Brevet er usladdet.
 */
fun AvsluttUtenVedtakDTO.brev(soknad: DTO.Soknad, saksnummer: String?, mottaker: Mottaker): AvsluttUtenVedtakBrevData =
    avsluttUtenVedtakBrevData(
        saksnummer = saksnummer,
        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
            navn = soknad.virksomhet.virksomhetsnavn,
            orgnr = soknad.virksomhet.virksomhetsnummer,
        ),
        tekstDeltaker = tekstDeltaker,
        tekstArbeidsgiver = tekstArbeidsgiver,
        mottaker = mottaker,
        dato = brevdato(),
    )
