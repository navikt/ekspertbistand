package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.refusjon.Refusjonsutfall

/**
 * Payload til brevutkast for godkjenning eller avslag på refusjonskrav.
 * Bare forhåndsvisning, ingen journalføring. Se `specifications/avsla_refusjonskrav.md`.
 */
@Serializable
data class RefusjonsvurderingsbrevData(
    val fattet: Boolean,
    val dato: String,
    val deltaker: VedtaksbrevData.Deltaker,
    val arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    val kravBelop: String,
    val godkjentBelop: String,
    val redusert: Boolean,
    val begrunnelseArbeidsgiver: String?,
    val navEnhet: String?,
    val saksbehandler: String?,
    val avslatt: Boolean = false,
)

fun refusjonsvurderingsbrevData(
    deltakerNavn: String,
    arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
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
    deltaker = VedtaksbrevData.Deltaker(navn = deltakerNavn),
    arbeidsgiver = arbeidsgiver,
    kravBelop = kravBelopKroner.somBelop(),
    godkjentBelop = godkjentBelopKroner.somBelop(),
    redusert = utfall == Refusjonsutfall.GODKJENN_REDUSERT,
    begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
    navEnhet = navEnhet,
    saksbehandler = saksbehandler,
    avslatt = utfall == Refusjonsutfall.AVSLAA,
)
