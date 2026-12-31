package no.nav.ekspertbistand.event.domain

import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.saksbehandling.SLADDET_NAVN

/**
 * Vedtaksbrevet om refusjon slik arbeidsgiver ser det, med ferdig formaterte datoer og beløp. Har ingen Nav-enhet:
 * brevet er signert «Nav» og [saksbehandler], som er den som innstilte. Se
 * `specifications/journalfor_vedtaksbrev_refusjon.md`.
 *
 * Har deltakers navn og fødselsnummer og begrunnelsen til arbeidsgiver. Skal ikke logges.
 */
@Serializable
data class RefusjonsvedtaksbrevDomain(
    val utfall: RefusjonsutfallDomain,
    val dato: String,
    val saksnummer: String?,
    val deltaker: Deltaker,
    val arbeidsgiver: Arbeidsgiver,
    val ekspert: Ekspert,
    val tilsagnsdato: String,
    val tiltaksperiode: Periode,
    val innvilgetBelop: String,
    val refusjonsfrist: String,
    val kravBelop: String,
    val godkjentBelop: String,
    val begrunnelseArbeidsgiver: String?,
    val saksbehandler: String?,
) {
    @Serializable
    data class Deltaker(val navn: String, val fnr: String)

    @Serializable
    data class Arbeidsgiver(val navn: String, val orgnr: String)

    @Serializable
    data class Ekspert(val navn: String, val virksomhet: String)

    @Serializable
    data class Periode(val fra: String, val til: String)

    /** Kopien som journalføres i arbeidsgivermappa. Navn og fnr sladdes ved kode 6 og 7, ikke ved skjerming alene. */
    fun arkivkopi(adressebeskyttelse: SakDomain.Adressebeskyttelse?) =
        when (adressebeskyttelse) {
            SakDomain.Adressebeskyttelse.FORTROLIG,
            SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG -> copy(deltaker = Deltaker(SLADDET_NAVN, SLADDET_NAVN))
            null -> this
        }
}
