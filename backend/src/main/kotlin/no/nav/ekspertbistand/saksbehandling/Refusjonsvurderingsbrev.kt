package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.refusjon.Refusjonsutfall
import no.nav.ekspertbistand.refusjon.refusjonsfrist
import no.nav.ekspertbistand.soknad.DTO
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import java.util.UUID
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Payload til brev om foreløpig vurdering og vedtak om godkjenning eller avslag på refusjonskrav.
 * Se `specifications/godkjenn_refusjonskrav.md`, `specifications/avsla_refusjonskrav.md` og
 * `specifications/journalfor_vedtaksbrev_refusjon.md`. Payloaden inneholder deltakerens fødselsnummer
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

/**
 * Brevet slik arbeidsgiver ser det: uten Nav-enhet, signert av [innstiltAvNavn] og datert [tidspunkt] i Oslo-tid.
 * Brukes av arbeidsgivers visning, forhåndsvisningene og beslutningen, så de gir samme brev. Returnerer null uten
 * innvilget tilsagn.
 */
@OptIn(ExperimentalTime::class)
fun JdbcTransaction.refusjonsvedtaksbrevData(
    sakId: UUID,
    soknad: DTO.Soknad,
    kravBelopKroner: Int,
    godkjentBelopKroner: Int,
    utfall: Refusjonsutfall,
    begrunnelseArbeidsgiver: String?,
    innstiltAvNavn: String,
    tidspunkt: Instant,
    fattet: Boolean,
): RefusjonsvurderingsbrevData? {
    val tilsagn = hentInnvilgetTilsagn(sakId) ?: return null
    return refusjonsvurderingsbrevData(
        saksnummer = hentSaksnummer(sakId),
        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
            navn = soknad.virksomhet.virksomhetsnavn,
            orgnr = soknad.virksomhet.virksomhetsnummer,
        ),
        ekspert = VedtaksbrevData.Ekspert(navn = soknad.ekspert.navn, virksomhet = soknad.ekspert.virksomhet),
        tilsagn = tilsagn,
        kravBelopKroner = kravBelopKroner,
        godkjentBelopKroner = godkjentBelopKroner,
        utfall = utfall,
        begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
        navEnhet = null,
        saksbehandler = innstiltAvNavn,
        dato = tidspunkt.toLocalDateTime(OSLO).date,
        fattet = fattet,
    )
}
