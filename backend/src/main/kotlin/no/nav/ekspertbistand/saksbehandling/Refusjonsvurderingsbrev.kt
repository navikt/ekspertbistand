package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.refusjon.Refusjonsutfall
import no.nav.ekspertbistand.refusjon.refusjonsfrist
import kotlin.time.ExperimentalTime

/**
 * Payload til brev om foreløpig vurdering og vedtak om godkjenning eller avslag på refusjonskrav.
 * Brevene journalføres ikke her. Se `specifications/godkjenn_refusjonskrav.md` og
 * `specifications/avsla_refusjonskrav.md`. Payloaden inneholder deltakerens fødselsnummer
 * og skal ikke logges.
 */
@Serializable
data class RefusjonsvurderingsbrevData(
    val fattet: Boolean,
    val dato: String,
    val saksnummer: String?,
    val deltaker: VedtaksbrevData.Deltaker,
    val arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    val ekspert: VedtaksbrevData.Ekspert,
    val tilsagnsdato: String,
    val tiltaksperiode: VedtaksbrevData.Periode,
    val innvilgetBelop: String,
    val refusjonsfrist: String,
    val kravBelop: String,
    val godkjentBelop: String,
    val redusert: Boolean,
    val begrunnelseArbeidsgiver: String?,
    val navEnhet: String?,
    val saksbehandler: String?,
    val avslatt: Boolean = false,
)

private val OSLO = TimeZone.of("Europe/Oslo")

@OptIn(ExperimentalTime::class)
fun refusjonsvurderingsbrevData(
    saksnummer: String?,
    deltaker: VedtaksbrevData.Deltaker,
    arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    ekspert: VedtaksbrevData.Ekspert,
    tilsagn: InnvilgetTilsagn,
    kravBelopKroner: Int,
    godkjentBelopKroner: Int,
    utfall: Refusjonsutfall,
    begrunnelseArbeidsgiver: String?,
    navEnhet: String?,
    saksbehandler: String?,
    dato: LocalDate,
    fattet: Boolean,
) = RefusjonsvurderingsbrevData(
    fattet = fattet,
    dato = dato.somBrevdato(),
    saksnummer = saksnummer,
    deltaker = deltaker,
    arbeidsgiver = arbeidsgiver,
    ekspert = ekspert,
    tilsagnsdato = tilsagn.fattetTidspunkt.toLocalDateTime(OSLO).date.somBrevdato(),
    tiltaksperiode = VedtaksbrevData.Periode(
        fra = tilsagn.tiltaksperiodeFra.somBrevdato(),
        til = tilsagn.tiltaksperiodeTil.somBrevdato(),
    ),
    innvilgetBelop = tilsagn.innvilgetBelopKroner.somBelop(),
    refusjonsfrist = refusjonsfrist(tilsagn.tiltaksperiodeTil).somBrevdato(),
    kravBelop = kravBelopKroner.somBelop(),
    godkjentBelop = godkjentBelopKroner.somBelop(),
    redusert = utfall == Refusjonsutfall.GODKJENN_REDUSERT,
    begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
    navEnhet = navEnhet,
    saksbehandler = saksbehandler,
    avslatt = utfall == Refusjonsutfall.AVSLAA,
)
