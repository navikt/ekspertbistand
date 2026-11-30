package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Payload til brevet på foreløpig vurdering av refusjonskrav (mal `refusjonsvurderingArbeidsgiverGodkjent`).
 * Brevet er et utkast. Bare forhåndsvisning, ingen journalføring. Se `specifications/godkjenn_refusjonskrav.md`.
 */
@Serializable
data class RefusjonsvurderingsbrevData(
    val dato: String,
    val deltaker: VedtaksbrevData.Deltaker,
    val arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    val kravBelop: String,
    val godkjentBelop: String,
    val navEnhet: String?,
    val saksbehandler: String?,
)

fun refusjonsvurderingsbrevData(
    deltakerNavn: String,
    arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    kravBelopKroner: Int,
    godkjentBelopKroner: Int,
    navEnhet: String?,
    saksbehandler: String?,
    dato: LocalDate,
) = RefusjonsvurderingsbrevData(
    dato = dato.somBrevdato(),
    deltaker = VedtaksbrevData.Deltaker(navn = deltakerNavn),
    arbeidsgiver = arbeidsgiver,
    kravBelop = kravBelopKroner.somBelop(),
    godkjentBelop = godkjentBelopKroner.somBelop(),
    navEnhet = navEnhet,
    saksbehandler = saksbehandler,
)
