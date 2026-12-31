package no.nav.ekspertbistand.event.domain

import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.ForelopigVedtakDTO
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.RefusjonsvurderingsbrevData
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.VedtaksbrevData
import no.nav.ekspertbistand.saksbehandling.Vilkar
import no.nav.ekspertbistand.saksbehandling.VilkarsvurderingDTO
import no.nav.ekspertbistand.saksbehandling.hentVilkarsvurdering
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.refusjon.Refusjonsutfall
import no.nav.ekspertbistand.notifikasjon.graphql.generated.enums.SaksStatus as GraphQLSaksStatus
import no.nav.ekspertbistand.notifikasjon.graphql.generated.enums.Sendevindu as GraphQLSendevindu
import no.nav.ekspertbistand.oebs.integration.BestillingStatusType
import no.nav.ekspertbistand.oebs.integration.FakturaStatusType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.util.UUID
import kotlin.time.ExperimentalTime

/*
 * Oversettelser fra API-DTO-er, API-enums og tabellrader til domain-typene. Dette er det eneste stedet som kjenner
 * begge modellene. Enum-oversettelsene er uttømmende `when` uten `else`, så en ny API-verdi ikke kompilerer før
 * noen har bestemt hva den blir i domain. Søknaden bygges fra tabellraden i `soknad/Db.kt`.
 */

fun Refusjonsutfall.tilDomain(): RefusjonsutfallDomain = when (this) {
    Refusjonsutfall.GODKJENN -> RefusjonsutfallDomain.GODKJENN
    Refusjonsutfall.GODKJENN_REDUSERT -> RefusjonsutfallDomain.GODKJENN_REDUSERT
    Refusjonsutfall.AVSLAA -> RefusjonsutfallDomain.AVSLAA
}

fun ReturArsak.tilDomain(): ReturArsakDomain = when (this) {
    ReturArsak.FEIL_REGELFORSTAELSE -> ReturArsakDomain.FEIL_REGELFORSTAELSE
    ReturArsak.FEIL_FAKTA -> ReturArsakDomain.FEIL_FAKTA
    ReturArsak.ANNET -> ReturArsakDomain.ANNET
}

fun BestillingStatusType.tilDomain(): OebsBestillingStatusDomain.Status = when (this) {
    BestillingStatusType.SENDT -> OebsBestillingStatusDomain.Status.SENDT
    BestillingStatusType.AKTIV -> OebsBestillingStatusDomain.Status.AKTIV
    BestillingStatusType.ANNULLERING_SENDT -> OebsBestillingStatusDomain.Status.ANNULLERING_SENDT
    BestillingStatusType.ANNULLERT -> OebsBestillingStatusDomain.Status.ANNULLERT
    BestillingStatusType.OPPGJORT -> OebsBestillingStatusDomain.Status.OPPGJORT
    BestillingStatusType.FEILET -> OebsBestillingStatusDomain.Status.FEILET
}

fun FakturaStatusType.tilDomain(): OebsFakturaStatusDomain.Status = when (this) {
    FakturaStatusType.SENDT -> OebsFakturaStatusDomain.Status.SENDT
    FakturaStatusType.IKKE_BETALT -> OebsFakturaStatusDomain.Status.IKKE_BETALT
    FakturaStatusType.DELVIS_BETALT -> OebsFakturaStatusDomain.Status.DELVIS_BETALT
    FakturaStatusType.FULLT_BETALT -> OebsFakturaStatusDomain.Status.FULLT_BETALT
    FakturaStatusType.FEILET -> OebsFakturaStatusDomain.Status.FEILET
}

fun SoknadStatus.tilDomain(): SoknadDomainV2.Status = when (this) {
    SoknadStatus.innsendt -> SoknadDomainV2.Status.innsendt
    SoknadStatus.godkjent -> SoknadDomainV2.Status.godkjent
    SoknadStatus.avlyst -> SoknadDomainV2.Status.avlyst
    SoknadStatus.avslatt -> SoknadDomainV2.Status.avslatt
    SoknadStatus.trukket -> SoknadDomainV2.Status.trukket
    SoknadStatus.avvist -> SoknadDomainV2.Status.avvist
    SoknadStatus.utkast -> error("Søknad med status utkast kan ikke bli SoknadDomainV2")
}

fun SoknadStatus.tilDomainV1(): SoknadDomainV1.Status = when (this) {
    SoknadStatus.utkast -> SoknadDomainV1.Status.utkast
    SoknadStatus.innsendt -> SoknadDomainV1.Status.innsendt
    SoknadStatus.godkjent -> SoknadDomainV1.Status.godkjent
    SoknadStatus.avlyst -> SoknadDomainV1.Status.avlyst
    SoknadStatus.avslatt -> SoknadDomainV1.Status.avslatt
    SoknadStatus.trukket -> SoknadDomainV1.Status.trukket
    SoknadStatus.avvist -> SoknadDomainV1.Status.avvist
}

fun Saksstatus.tilDomain(): SakDomain.Status = when (this) {
    Saksstatus.OPPRETTET -> SakDomain.Status.OPPRETTET
    Saksstatus.UNDER_BEHANDLING -> SakDomain.Status.UNDER_BEHANDLING
    Saksstatus.TIL_BESLUTNING -> SakDomain.Status.TIL_BESLUTNING
    Saksstatus.INNVILGET -> SakDomain.Status.INNVILGET
    Saksstatus.AVSLATT -> SakDomain.Status.AVSLATT
    Saksstatus.AVSLUTTET -> SakDomain.Status.AVSLUTTET
    Saksstatus.SOKNAD_TRUKKET -> SakDomain.Status.SOKNAD_TRUKKET
    Saksstatus.SOKNAD_AVVIST -> SakDomain.Status.SOKNAD_AVVIST
}

fun KildeTilBehandling.tilDomain(): SakDomain.KildeTilBehandling = when (this) {
    KildeTilBehandling.EKSPERTBISTAND -> SakDomain.KildeTilBehandling.EKSPERTBISTAND
    KildeTilBehandling.ARENA -> SakDomain.KildeTilBehandling.ARENA
}

fun Adressebeskyttelse.tilDomain(): SakDomain.Adressebeskyttelse = when (this) {
    Adressebeskyttelse.FORTROLIG -> SakDomain.Adressebeskyttelse.FORTROLIG
    Adressebeskyttelse.STRENGT_FORTROLIG -> SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG
}

fun Vilkar.tilDomain(): SakDomain.Vilkarsvurdering.Vilkar = when (this) {
    Vilkar.DELTAKER_HAR_ARBEIDSFORHOLD -> SakDomain.Vilkarsvurdering.Vilkar.DELTAKER_HAR_ARBEIDSFORHOLD
    Vilkar.FYLLES_UT_I_SAMRAD_GODKJENT -> SakDomain.Vilkarsvurdering.Vilkar.FYLLES_UT_I_SAMRAD_GODKJENT
    Vilkar.ARBEIDSGIVER_HAR_PROVD_TILRETTELEGGING ->
        SakDomain.Vilkarsvurdering.Vilkar.ARBEIDSGIVER_HAR_PROVD_TILRETTELEGGING
    Vilkar.DELTAKER_HAR_SYKEFRAVAERSHISTORIKK -> SakDomain.Vilkarsvurdering.Vilkar.DELTAKER_HAR_SYKEFRAVAERSHISTORIKK
    Vilkar.EKSPERT_HAR_KOMPETANSE -> SakDomain.Vilkarsvurdering.Vilkar.EKSPERT_HAR_KOMPETANSE
    Vilkar.DELTAKER_DELTAR_IKKE_I_ANDRE_ARBEIDSMARKEDSTILTAK ->
        SakDomain.Vilkarsvurdering.Vilkar.DELTAKER_DELTAR_IKKE_I_ANDRE_ARBEIDSMARKEDSTILTAK
    Vilkar.DELTAKER_HAR_IKKE_MOTTATT_EKSPERTBISTAND ->
        SakDomain.Vilkarsvurdering.Vilkar.DELTAKER_HAR_IKKE_MOTTATT_EKSPERTBISTAND
    Vilkar.EKSPERTBISTAND_FOLGER_FORSKRIFTEN -> SakDomain.Vilkarsvurdering.Vilkar.EKSPERTBISTAND_FOLGER_FORSKRIFTEN
}

fun ForelopigUtfall.tilDomain(): VedtakDomain.Utfall = when (this) {
    ForelopigUtfall.INNVILGE -> VedtakDomain.Utfall.INNVILGE
    ForelopigUtfall.INNVILGE_REDUSERT -> VedtakDomain.Utfall.INNVILGE_REDUSERT
    ForelopigUtfall.AVSLAA -> VedtakDomain.Utfall.AVSLAA
}

/** Brevmalene velges med [ForelopigUtfall], så handlerne må tilbake fra domain for å lage brevet. */
fun VedtakDomain.Utfall.tilForelopigUtfall(): ForelopigUtfall = when (this) {
    VedtakDomain.Utfall.INNVILGE -> ForelopigUtfall.INNVILGE
    VedtakDomain.Utfall.INNVILGE_REDUSERT -> ForelopigUtfall.INNVILGE_REDUSERT
    VedtakDomain.Utfall.AVSLAA -> ForelopigUtfall.AVSLAA
}

/** Statusen saken får når vedtaket fattes. Samme svar som [no.nav.ekspertbistand.saksbehandling.saksstatus]. */
fun VedtakDomain.Utfall.tilSaksstatus(): Saksstatus = when (this) {
    VedtakDomain.Utfall.INNVILGE, VedtakDomain.Utfall.INNVILGE_REDUSERT -> Saksstatus.INNVILGET
    VedtakDomain.Utfall.AVSLAA -> Saksstatus.AVSLATT
}

fun GraphQLSendevindu.tilDomain(): ArbeidsgiverVarselDomain.Sendevindu = when (this) {
    GraphQLSendevindu.NKS_AAPNINGSTID -> ArbeidsgiverVarselDomain.Sendevindu.NKS_AAPNINGSTID
    GraphQLSendevindu.DAGTID_IKKE_SOENDAG,
    GraphQLSendevindu.LOEPENDE,
    GraphQLSendevindu.__UNKNOWN_VALUE -> error("Sendevindu $this har ikke motstykke i ArbeidsgiverVarselDomain")
}

/** Varselet sendes med statusen fra domain, så her går oversettelsen andre veien. */
fun ArbeidsgiverVarselDomain.Status.tilSaksStatus(): GraphQLSaksStatus = when (this) {
    ArbeidsgiverVarselDomain.Status.FERDIG -> GraphQLSaksStatus.FERDIG
}

@OptIn(ExperimentalTime::class)
fun ForelopigVedtakDTO.tilDomain() = VedtakDomain(
    versjon = versjon,
    utfall = utfall.tilDomain(),
    innvilgetBelop = innvilgetBelop,
    tiltaksperiodeFra = tiltaksperiodeFra,
    tiltaksperiodeTil = tiltaksperiodeTil,
    begrunnelseDeltaker = begrunnelseDeltaker,
    begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
    innstiltAvIdent = innstiltAvIdent,
    sendtTidspunkt = sendtTidspunkt,
    kostnadssted = kostnadssted,
)

fun VedtaksbrevData.tilDomain() = VedtaksbrevDomain(
    dato = dato,
    saksnummer = saksnummer,
    deltaker = VedtaksbrevDomain.Deltaker(navn = deltaker.navn, fnr = deltaker.fnr),
    arbeidsgiver = VedtaksbrevDomain.Arbeidsgiver(navn = arbeidsgiver.navn, orgnr = arbeidsgiver.orgnr),
    ekspert = VedtaksbrevDomain.Ekspert(navn = ekspert.navn, virksomhet = ekspert.virksomhet),
    soknadssum = soknadssum,
    innvilgetBelop = innvilgetBelop,
    tiltaksperiode = tiltaksperiode?.let { VedtaksbrevDomain.Periode(fra = it.fra, til = it.til) },
    refusjonsfrist = refusjonsfrist,
    begrunnelse = begrunnelse,
    navEnhet = navEnhet,
    saksbehandler = saksbehandler,
)

/** Malene tar [VedtaksbrevData], så brevet må tilbake fra domain for å rendres på nytt. */
fun VedtaksbrevDomain.tilVedtaksbrevData() = VedtaksbrevData(
    dato = dato,
    saksnummer = saksnummer,
    deltaker = VedtaksbrevData.Deltaker(navn = deltaker.navn, fnr = deltaker.fnr),
    arbeidsgiver = VedtaksbrevData.Arbeidsgiver(navn = arbeidsgiver.navn, orgnr = arbeidsgiver.orgnr),
    ekspert = VedtaksbrevData.Ekspert(navn = ekspert.navn, virksomhet = ekspert.virksomhet),
    soknadssum = soknadssum,
    innvilgetBelop = innvilgetBelop,
    tiltaksperiode = tiltaksperiode?.let { VedtaksbrevData.Periode(fra = it.fra, til = it.til) },
    refusjonsfrist = refusjonsfrist,
    begrunnelse = begrunnelse,
    navEnhet = navEnhet,
    saksbehandler = saksbehandler,
)

/** Bare fattede brev uten Nav-enhet hører hjemme i eventene, slik arbeidsgiver ser dem. */
fun RefusjonsvurderingsbrevData.tilRefusjonsvedtaksbrevDomain(utfall: RefusjonsutfallDomain): RefusjonsvedtaksbrevDomain {
    require(fattet) { "brevet må være fattet" }
    require(navEnhet == null) { "brevet skal ikke ha Nav-enhet" }
    require(redusert == (utfall == RefusjonsutfallDomain.GODKJENN_REDUSERT)) { "redusert må stemme med utfall" }
    require(avslatt == (utfall == RefusjonsutfallDomain.AVSLAA)) { "avslatt må stemme med utfall" }
    return RefusjonsvedtaksbrevDomain(
        utfall = utfall,
        dato = dato,
        saksnummer = saksnummer,
        deltaker = RefusjonsvedtaksbrevDomain.Deltaker(navn = deltaker.navn, fnr = deltaker.fnr),
        arbeidsgiver = RefusjonsvedtaksbrevDomain.Arbeidsgiver(navn = arbeidsgiver.navn, orgnr = arbeidsgiver.orgnr),
        ekspert = RefusjonsvedtaksbrevDomain.Ekspert(navn = ekspert.navn, virksomhet = ekspert.virksomhet),
        tilsagnsdato = tilsagnsdato,
        tiltaksperiode = RefusjonsvedtaksbrevDomain.Periode(fra = tiltaksperiode.fra, til = tiltaksperiode.til),
        innvilgetBelop = innvilgetBelop,
        refusjonsfrist = refusjonsfrist,
        kravBelop = kravBelop,
        godkjentBelop = godkjentBelop,
        begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
        saksbehandler = saksbehandler,
    )
}

/** Malen tar [RefusjonsvurderingsbrevData], så brevet må tilbake fra domain for å rendres på nytt. */
fun RefusjonsvedtaksbrevDomain.tilRefusjonsvurderingsbrevData() = RefusjonsvurderingsbrevData(
    fattet = true,
    dato = dato,
    saksnummer = saksnummer,
    deltaker = VedtaksbrevData.Deltaker(navn = deltaker.navn, fnr = deltaker.fnr),
    arbeidsgiver = VedtaksbrevData.Arbeidsgiver(navn = arbeidsgiver.navn, orgnr = arbeidsgiver.orgnr),
    ekspert = VedtaksbrevData.Ekspert(navn = ekspert.navn, virksomhet = ekspert.virksomhet),
    tilsagnsdato = tilsagnsdato,
    tiltaksperiode = VedtaksbrevData.Periode(fra = tiltaksperiode.fra, til = tiltaksperiode.til),
    innvilgetBelop = innvilgetBelop,
    refusjonsfrist = refusjonsfrist,
    kravBelop = kravBelop,
    godkjentBelop = godkjentBelop,
    redusert = utfall == RefusjonsutfallDomain.GODKJENN_REDUSERT,
    begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
    navEnhet = null,
    saksbehandler = saksbehandler,
    avslatt = utfall == RefusjonsutfallDomain.AVSLAA,
)

@OptIn(ExperimentalTime::class)
fun VilkarsvurderingDTO.tilDomain() = SakDomain.Vilkarsvurdering(
    vilkar = vilkar.tilDomain(),
    godkjent = godkjent,
    notat = notat,
    vurdertAvIdent = vurdertAvIdent,
    vurdertTidspunkt = vurdertTidspunkt,
)

/**
 * Saken med vilkårsvurderingene, eller null når saken ikke finnes eller mangler behandlende enhet.
 * [behandlendeEnhetNavn] kommer fra den innloggede, siden enhetsnavnet ikke lagres på saken.
 * Må kalles i en pågående transaksjon.
 */
fun hentSakDomain(sakId: UUID, behandlendeEnhetNavn: String?): SakDomain? {
    val rad = SakTable.selectAll().where { SakTable.sakId eq sakId }.singleOrNull() ?: return null
    val behandlendeEnhet = rad[SakTable.behandlendeEnhet] ?: return null
    return SakDomain(
        sakId = sakId.toString(),
        saksnummer = rad[SakTable.saksnummer],
        status = Saksstatus.valueOf(rad[SakTable.status]).tilDomain(),
        kildeTilBehandling = KildeTilBehandling.valueOf(rad[SakTable.kildeTilBehandling]).tilDomain(),
        behandlendeEnhet = behandlendeEnhet,
        behandlendeEnhetNavn = behandlendeEnhetNavn,
        saksbehandlerIdent = rad[SakTable.saksbehandlerIdent],
        saksbehandlerNavn = rad[SakTable.saksbehandlerNavn],
        beslutterIdent = rad[SakTable.beslutterIdent],
        beslutterNavn = rad[SakTable.beslutterNavn],
        adressebeskyttelse = rad[SakTable.adressebeskyttelse]?.let(Adressebeskyttelse::valueOf)?.tilDomain(),
        skjermet = rad[SakTable.skjermet],
        vilkarsvurderinger = hentVilkarsvurdering(sakId).map { it.tilDomain() },
    )
}
