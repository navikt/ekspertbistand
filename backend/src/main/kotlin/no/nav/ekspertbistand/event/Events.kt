package no.nav.ekspertbistand.event

import io.ktor.server.application.*
import io.ktor.server.plugins.di.*
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.arena.Saksnummer
import no.nav.ekspertbistand.arena.TilsagnData
import no.nav.ekspertbistand.arena.TiltakssakEndret
import no.nav.ekspertbistand.arena.TiltaksgjennomforingEndret
import no.nav.ekspertbistand.event.domain.ArbeidsgiverVarselDomain
import no.nav.ekspertbistand.event.domain.OebsBestillingStatusDomain
import no.nav.ekspertbistand.event.domain.OebsFakturaStatusDomain
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.domain.SoknadDomainV2
import no.nav.ekspertbistand.event.domain.VedleggDomain
import no.nav.ekspertbistand.event.domain.RefusjonskravArsakDomain
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.event.domain.RefusjonsvedtaksbrevDomain
import no.nav.ekspertbistand.event.domain.ReturArsakDomain
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.event.domain.VedtakDomain
import no.nav.ekspertbistand.event.domain.VedtaksbrevDomain
import no.nav.ekspertbistand.event.domain.tilSaksstatus
import no.nav.ekspertbistand.event.handlers.*
import no.nav.ekspertbistand.infrastruktur.basedOnEnvSuspending
import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.MAKS_FORKLARING_LENGDE
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.VilkarsvurderingRequest
import no.nav.ekspertbistand.saksbehandling.kravTilSaksnotat
import no.nav.ekspertbistand.event.domain.SoknadDomainV1
import no.nav.ekspertbistand.soknad.aggregateRootId
import no.nav.ekspertbistand.tilsagndata.aggregateRootId
import kotlin.time.ExperimentalTime
import kotlin.time.Instant


data class Event<T : EventData>(
    val id: Long,
    val data: T
) {
    val aggregateRootId: String get() = data.aggregateRootId
}

@Serializable
sealed interface EventData {

    /**
     * Id til aggregatroten hendelsen tilhører.
     *
     * Deriveres fra payload — den lagres bevisst IKKE i event_json, kun i kolonnen
     * aggregate_root_id, slik at vi ikke får to sannheter i samme rad.
     */
    val aggregateRootId: String

    /**
     * Arbeidsgiver har sendt inn en søknad om ekspertbistand.
     *
     * Første hendelse i livsløpet til en søknad. Publiseres av søknads-API-et i samme
     * transaksjon som søknaden lagres og utkastet slettes.
     *
     * Payload er hele søknaden slik den ble sendt inn, og er dermed sannheten om hva
     * arbeidsgiver faktisk søkte om — senere endringer i søknadstabellen påvirker ikke eventen.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.JournalfoerInnsendtSoknad],
     * [no.nav.ekspertbistand.event.handlers.JournalfoerSoknadKopiDeltaker] og
     * [no.nav.ekspertbistand.event.projections.SoknadBehandletForsinkelseProjection]
     * (starter måling av behandlingstid).
     */
    @Serializable
    @SerialName("soknadInnsendt")
    data class SoknadInnsendt(
        val soknad: SoknadDomainV1
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Den innsendte søknaden er journalført i Dokarkiv.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerInnsendtSoknad] etter at
     * PDF er generert og journalpost opprettet. [behandlendeEnhetId] er Arena-enhetsnummeret til enheten
     * som ble utledet fra søkers adressebeskyttelse og geografiske tilknytning, og bæres videre fordi
     * Arena trenger det ved opprettelse av sak.
     *
     * [virksomhetKommunenummer] er kommunen til virksomheten som ble brukt mot Norg. Den er null når:
     * - deltakeren har strengt fortrolig adresse. Da rutes saken på deltakerens geografiske tilknytning,
     *   og vi lagrer ikke bostedet.
     * - eventen ble publisert før feltet ble innført (PR #211). I prod er disse eventene bare brukt av
     *   [no.nav.ekspertbistand.event.projections.SakProjection], som lager Arena-saker og ignorerer feltet.
     *
     * Ut fra eventen alene skiller vi ikke de to tilfellene. Feltet skal derfor ikke brukes til å utlede
     * adressebeskyttelse. Det sier bare hvilken kommune saken ble rutet på, og brukes av kommunefilteret
     * i saksbehandling.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.OpprettSak] (mapper enheten tilbake til
     * Norg-enhetsnummer) og [no.nav.ekspertbistand.event.handlers.OpprettTiltaksgjennomfoeringForInnsendtSoknad].
     */
    @Serializable
    @SerialName("innsendtSoknadJournalfoert")
    data class InnsendtSoknadJournalfoert(
        val soknad: SoknadDomainV1,
        val dokumentId: Int,
        val journaldpostId: Int,
        val behandlendeEnhetId: String,
        /** Se klassedokumentasjonen for når feltet er null. */
        val virksomhetKommunenummer: String? = null,
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * En kopi av den innsendte søknaden, med infoskriv, er journalført på personmappen til deltakeren.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerSoknadKopiDeltaker]. Journalposten er
     * utgående og ferdigstilt, men ikke distribuert. [journalpostId] brukes når den skal distribueres til
     * deltakeren med dokdist.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.DistribuerSoknadKopiDeltaker].
     */
    @Serializable
    @SerialName("soknadKopiDeltakerJournalfoert")
    data class SoknadKopiDeltakerJournalfoert(
        val soknad: SoknadDomainV1,
        val journalpostId: Int,
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Kopien av søknaden er sendt til dokdist for distribusjon til deltakeren.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.DistribuerSoknadKopiDeltaker]. [bestillingsId]
     * er dokdist sin id for forsendelsen, og brukes ved feilsøking mot Team Dokumentløsninger.
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @Serializable
    @SerialName("soknadKopiDeltakerDistribuert")
    data class SoknadKopiDeltakerDistribuert(
        val soknad: SoknadDomainV1,
        val journalpostId: Int,
        val bestillingsId: String,
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Det er opprettet sak for søknaden i ekspertbistand.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.OpprettSak] i samme transaksjon som saken
     * opprettes, og bare én gang per [InnsendtSoknadJournalfoert].
     *
     * [adressebeskyttelse] og [skjermet] er deltakerens adressebeskyttelse i PDL og skjerming i
     * `skjermede-personer-pip` da saken ble opprettet. De oppdateres ikke senere. Defaultene gjelder eldre events.
     *
     * [sektorkode] er sektorkoden til juridisk enhet på toppen av kjeden over virksomheten, fra Ereg da saken ble
     * opprettet. Null når Ereg ikke har den, og for eldre events.
     *
     * [saksnummer] er det korte saksnummeret fra `sak.saksnummer`. Eldre events i dev ble beriket med verdien
     * etter deploy, se `specifications/tiltaksgjennomforing_avsluttet_konsumenter.md`.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSakOpprettet] og
     * [no.nav.ekspertbistand.statistikk.SaksbehandlingsstatistikkProjection].
     */
    @Serializable
    @SerialName("sakOpprettet")
    data class SakOpprettet(
        val sakId: String,
        val saksnummer: String,
        val soknad: SoknadDomainV1,
        val adressebeskyttelse: Adressebeskyttelse? = null,
        val skjermet: Boolean = false,
        val sektorkode: String? = null,
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Det er opprettet sak og tiltaksgjennomføring for søknaden i Arena.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.OpprettTiltaksgjennomfoeringForInnsendtSoknad]
     * i samme transaksjon som arena_sak lagres. [saksnummer] og [tiltaksgjennomfoeringId] er
     * nøklene vi senere kobler Arena-meldinger tilbake til søknaden med, og er derfor beviset
     * på at vi er kilde til saken.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.JournalfoerNotatArenaSakOpprettet] og
     * [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadMottattBehandlesIArena].
     */
    @Serializable
    @SerialName("tiltaksgjennomforingOpprettet")
    data class TiltaksgjennomforingOpprettet(
        val soknad: SoknadDomainV1,
        val saksnummer: Saksnummer,
        val tiltaksgjennomfoeringId: Int
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Arena har sendt tilsagnsbrev for en sak vi er kilde til, altså er søknaden godkjent.
     *
     * Publiseres av [no.nav.ekspertbistand.arena.ArenaTilsagnsbrevProcessor] når
     * tilsagnsnummeret i kafka-meldingen treffer en rad i arena_sak. Publiseringen er
     * idempotent per tilsagnbrevId.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.JournalfoerTilskuddsbrev],
     * [no.nav.ekspertbistand.event.projections.SoknadBehandletForsinkelseProjection]
     * (godkjenttidspunkt) og
     * [no.nav.ekspertbistand.event.projections.TilskuddsbrevVistProjection]
     * (oppretter rad for bruksmetrikk).
     *
     * Se [TilskuddsbrevMottattKildeAltinn] for samme melding når søknaden ikke er vår.
     */
    @Serializable
    @SerialName("tilskuddsbrevMottatt")
    data class TilskuddsbrevMottatt(
        val soknad: SoknadDomainV1,
        val tilsagnbrevId: Int,
        val tilsagnData: TilsagnData
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Arena har sendt tilsagnsbrev for en sak vi *ikke* er kilde til.
     *
     * Samme kafka-melding som [TilskuddsbrevMottatt], men tilsagnsnummeret finnes ikke i
     * arena_sak. Eneste grunn til det er at søknaden ble sendt inn via det gamle Altinn 2-skjemaet
     * og rutet rett til Arena, noe som bare skjedde i starten etter at vi gikk i produksjon.
     * Det kommer ikke nye slike søknader, så dette er en legacy-løype. Den skal ikke tilpasses
     * for nye feilsituasjoner i tilsagnsmeldinger, og saker opprettet direkte i Arena finnes ikke.
     * Vi har ingen [SoknadDomainV1] å henge hendelsen på, og aggregatroten utledes fra
     * tilsagnsdataene i stedet.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.JournalfoerTilskuddsbrevKildeAltinn] og
     * [no.nav.ekspertbistand.event.projections.TilskuddsbrevVistProjection].
     */
    @Serializable
    @SerialName("tilskuddsbrevMottattKildeAltinn")
    data class TilskuddsbrevMottattKildeAltinn(
        val tilsagnbrevId: Int,
        val tilsagnData: TilsagnData
    ) : EventData {
        override val aggregateRootId: String get() = tilsagnData.aggregateRootId
    }

    /**
     * Tilskuddsbrevet er journalført i Dokarkiv, for en søknad vi er kilde til.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerTilskuddsbrev].
     * [tilsagnData] bæres med videre slik at etterfølgende handlere kan lagre og vise
     * tilskuddsbrevet uten å gå tilbake til Arena.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.LagreTilsagnsData] og
     * [no.nav.ekspertbistand.event.handlers.SettGodkjentSoknadStatus].
     */
    @Serializable
    @SerialName("tilskuddsbrevJournalfoert")
    data class TilskuddsbrevJournalfoert(
        val soknad: SoknadDomainV1,
        val dokumentId: Int,
        val journaldpostId: Int,
        val tilsagnData: TilsagnData
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Tilskuddsbrevet er journalført i Dokarkiv, for en søknad sendt inn via Altinn 2.
     *
     * Altinn 2-varianten av [TilskuddsbrevJournalfoert]. Publiseres av
     * [no.nav.ekspertbistand.event.handlers.JournalfoerTilskuddsbrevKildeAltinn]. Uten søknad
     * i vårt system er tilsagnsdataene alt vi har, og aggregatroten utledes derfra.
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.LagreTilsagnsDataKildeAltinn] og
     * [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadGodkjentKildeAltinn].
     */
    @Serializable
    @SerialName("tilskuddsbrevJournalfoertKildeAltinn")
    data class TilskuddsbrevJournalfoertKildeAltinn(
        val dokumentId: Int,
        val journaldpostId: Int,
        val tilsagnData: TilsagnData,
    ) : EventData {
        override val aggregateRootId: String get() = tilsagnData.aggregateRootId
    }

    /**
     * Tiltaksgjennomføringen er satt til AVLYST i Arena, altså er søknaden avslått eller trukket.
     *
     * Publiseres av [no.nav.ekspertbistand.arena.ArenaTiltaksgjennomforingEndretProcessor] når
     * en endringsmelding med status AVLYST treffer en tiltaksgjennomføring vi er kilde til.
     * Publiseringen er idempotent per tiltaksgjennomfoeringId. Avlysning av søknader sendt inn
     * via Altinn 2 håndteres ikke, se [TilskuddsbrevMottattKildeAltinn].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.SettAvlystSoknadStatus],
     * [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadAvlyst] og
     * [no.nav.ekspertbistand.event.projections.SoknadBehandletForsinkelseProjection]
     * (avlysttidspunkt).
     */
    @Serializable
    @SerialName("soknadAvlystIArena")
    data class SoknadAvlystIArena(
        val soknad: SoknadDomainV1,
        val tiltaksgjennomforingEndret: TiltaksgjennomforingEndret
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * En saksbehandler har tatt tiltakssaken vår til behandling i Arena.
     *
     * Publiseres av [no.nav.ekspertbistand.arena.ArenaTiltakssakEndretProcessor] når en
     * oppdatering på tiltakssak-topicet er tatt av saksbehandler og saksnummeret finnes i
     * arena_sak. Publiseringen er idempotent per sakId. Merk at [tiltakssakEndret] inneholder
     * saksbehandlerident og derfor ikke skal logges utenfor teamLog.
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.MarkerSakUnderBehandlingIArena].
     */
    @Serializable
    @SerialName("saksbehandlingStartetIArena")
    data class SaksbehandlingStartetIArena(
        val soknad: SoknadDomainV1,
        val tiltakssakEndret: TiltakssakEndret,
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Tilsagnsdataene er lagret i vår egen database, slik at tilskuddsbrevet kan vises til
     * arbeidsgiver.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.LagreTilsagnsData] i samme
     * transaksjon som lagringen. Dette er signalet om at tilskuddsbrevet faktisk er
     * tilgjengelig for arbeidsgiver, og er derfor det varselet om godkjent søknad henger på.
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadGodkjent].
     *
     * NB: serienavnet har stor forbokstav, i motsetning til de andre. Det er lagret slik i
     * event_json og kan ikke endres uten migrering.
     */
    @Serializable
    @SerialName("TilsagnsdataLagret")
    data class TilsagnsdataLagret(
        val soknad: SoknadDomainV1,
        val tilsagnData: TilsagnData,
    ) : EventData {
        override val aggregateRootId: String get() = soknad.aggregateRootId
    }

    /**
     * Arbeidsgiver har hentet tilskuddsbrevet, som HTML eller PDF.
     *
     * Publiseres av [no.nav.ekspertbistand.tilsagndata.TilsagnDataApi] ved hvert oppslag, og
     * kan derfor forekomme mange ganger for samme tilsagn. Brukes per nå kun til bruksmetrikk:
     * [no.nav.ekspertbistand.event.projections.TilskuddsbrevVistProjection] registrerer første
     * visning, og eventen har ellers bare en no-op-handler.
     *
     * [soknad] er null når oppslaget er gjort på tilsagnsnummer alene, altså for søknader vi
     * ikke er kilde til. Aggregatroten faller da tilbake til [tilsagnNummer].
     */
    @Serializable
    @SerialName("tilskuddsbrevVist")
    data class TilskuddsbrevVist(
        val tilsagnNummer: String,
        val soknad: SoknadDomainV1?
    ) : EventData {
        override val aggregateRootId: String get() = soknad?.aggregateRootId ?: tilsagnNummer
    }

    /**
     * Noe har skjedd i en sak som skal vises i saksloggen.
     *
     * Publiseres av handlerne for saksbehandlingshandlinger, blant annet
     * [no.nav.ekspertbistand.event.handlers.TildelSaksbehandler],
     * [no.nav.ekspertbistand.event.handlers.FrigjoerSak] og
     * [no.nav.ekspertbistand.event.handlers.TildelBeslutter]. Se `specifications/sakslogg.md`.
     *
     * [notat] er teksten som vises i saksloggen, for eksempel «Sak tildelt».
     * [utfortAvIdent] er NAV-identen til saksbehandler eller beslutter, og er null når
     * [utfortAvRolle] er [AktorRolle.SYSTEM]. Identen skal ikke logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.SkrivSakslogg].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sakOppdatert")
    data class SakOppdatert(
        val sakId: String,
        val soknadId: String,
        val utfortAvRolle: AktorRolle,
        val utfortAvIdent: String?,
        val notat: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(notat.isNotBlank()) { "notat kan ikke være blank" }
            if (utfortAvRolle == AktorRolle.SYSTEM) {
                require(utfortAvIdent == null) { "SYSTEM kan ikke ha ident" }
            } else {
                require(!utfortAvIdent.isNullOrBlank()) { "$utfortAvRolle krever ident" }
            }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver har sendt inn et refusjonskrav.
     *
     * Publiseres av [no.nav.ekspertbistand.refusjon.RefusjonDb.registrerRefusjonskrav] i samme
     * transaksjon som lagringen. [SkrivSaksloggForRefusjonskrav] publiserer [SakOppdatert].
     * [belop] er i hele kroner.
     * [innsendtAv] er fødselsnummer og skal aldri logges. Filinnholdet ligger i vedlegg-tabellen.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravMottatt")
    data class RefusjonskravMottatt(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val virksomhetsnummer: String,
        val innsendtAv: String,
        val belop: Int,
        val innvilgetBelopKroner: Int,
        val vedlegg: List<VedleggDomain>,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /** Dokumentkontroll, ikke et vedtak om avslag. Konsument: [LagreRefusjonskravNyInnsendingKrevd]. */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravNyInnsendingKrevd")
    data class RefusjonskravNyInnsendingKrevd(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val arsaker: List<RefusjonskravArsakDomain>,
        val begrunnelse: String,
        val vurdertAvIdent: String,
        val vurdertAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(arsaker.isNotEmpty() && arsaker.distinct().size == arsaker.size)
            require(begrunnelse.isNotBlank())
            require(vurdertAvIdent.isNotBlank() && vurdertAvNavn.isNotBlank())
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har kontrollert vedleggene, og refusjonskravet kan behandles. Ikke et vedtak.
     * Se `specifications/kontroll_refusjonskrav_oppgaver.md`. Konsument: [LagreRefusjonskravKontrollert].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravKontrollert")
    data class RefusjonskravKontrollert(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val kontrollertAvIdent: String,
        val kontrollertAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(kontrollertAvIdent.isNotBlank() && kontrollertAvNavn.isNotBlank())
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har godkjent refusjonskravet foreløpig og sendt det til beslutter.
     *
     * Beløpene er i hele kroner: [kravBelop] er kravets beløp, [godkjentBelop] er det saksbehandler godkjenner
     * (alltid lik [kravBelop] så langt) og [innvilgetBelop] er innvilget tilskudd på søknaden.
     * Identer, navn og beløp skal ikke logges utenfor teamLog. Se `specifications/godkjenn_refusjonskrav.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [LagreForelopigRefusjonsvurdering].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravSendtTilBeslutter")
    data class RefusjonskravSendtTilBeslutter(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val utfall: RefusjonsutfallDomain,
        val kravBelop: Int,
        val godkjentBelop: Int,
        val innvilgetBelop: Int,
        val innstiltAvIdent: String,
        val innstiltAvNavn: String,
        val tidspunkt: Instant,
        val begrunnelseArbeidsgiver: String?,
        val forhandsvarselId: String? = null,
        val arbeidsgiverSvarId: String? = null,
    ) : EventData {
        init {
            require(godkjentBelop >= 0) { "godkjentBelop kan ikke være negativt" }
            require(godkjentBelop <= innvilgetBelop) { "godkjentBelop kan ikke være over innvilget beløp" }
            when (utfall) {
                RefusjonsutfallDomain.GODKJENN -> {
                    require(godkjentBelop > 0)
                    require(godkjentBelop == kravBelop)
                    require(begrunnelseArbeidsgiver == null)
                }
                RefusjonsutfallDomain.GODKJENN_REDUSERT -> {
                    require(godkjentBelop > 0)
                    require(godkjentBelop < kravBelop)
                    require(!begrunnelseArbeidsgiver.isNullOrBlank() && begrunnelseArbeidsgiver.length <= 4000)
                }
                RefusjonsutfallDomain.AVSLAA -> {
                    require(godkjentBelop == 0)
                    require(forhandsvarselId != null)
                    require(!begrunnelseArbeidsgiver.isNullOrBlank() && begrunnelseArbeidsgiver.length <= 4000)
                }
            }
            require(innstiltAvIdent.isNotBlank() && innstiltAvNavn.isNotBlank())
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har tildelt seg et refusjonskrav som venter på beslutning. Beslutteren lagres på kravet,
     * ikke på saken. Se `specifications/godkjenn_refusjonskrav.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [TildelRefusjonBeslutter].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravTildeltBeslutter")
    data class RefusjonskravTildeltBeslutter(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val beslutterIdent: String,
        val beslutterNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(beslutterIdent.isNotBlank() && beslutterNavn.isNotBlank())
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har godkjent refusjonskravet. [godkjentBelop] er i hele kroner og er beløpet som skal
     * utbetales, slik at utbetalingen ikke trenger å lese projeksjoner.
     * Se `specifications/godkjenn_refusjonskrav.md`.
     *
     * [brev] er vedtaksbrevet slik arbeidsgiver ser det, bygget av API-et. Se
     * `specifications/journalfor_vedtaksbrev_refusjon.md`.
     * [sak] er saken slik den var da refusjonsvedtaket ble fattet, lest under samme lås som sjekken av
     * versjonen. Handlere bruker den i stedet for å lete i projeksjonene. Aktørene på eventen gjelder
     * refusjonen: [fattetAvIdent] og [fattetAvNavn] er beslutter av refusjonskravet, og
     * [RefusjonsvedtaksbrevDomain.saksbehandler] i [brev] er den som innstilte.
     * [SakDomain.saksbehandlerIdent], [SakDomain.beslutterIdent], navnene deres og
     * [SakDomain.vilkarsvurderinger] gjelder søknaden. De sier ikke hvem som behandlet refusjonskravet.
     *
     * Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra vilkårsvurderingen og
     * begrunnelser. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [GodkjennRefusjonskrav], som publiserer [RefusjonsvedtakLagret] når vedtaket er lagret.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravGodkjent")
    data class RefusjonskravGodkjent(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val forelopigVurderingVersjon: Int,
        val godkjentBelop: Int,
        val fattetAvIdent: String,
        val fattetAvNavn: String,
        val tidspunkt: Instant,
        val utfall: RefusjonsutfallDomain,
        val brev: RefusjonsvedtaksbrevDomain,
        val sak: SakDomain,
    ) : EventData {
        init {
            require(godkjentBelop > 0) { "godkjentBelop må være større enn 0" }
            require(utfall != RefusjonsutfallDomain.AVSLAA)
            require(fattetAvIdent.isNotBlank() && fattetAvNavn.isNotBlank())
            require(brev.utfall == utfall) { "brev.utfall må være utfall" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Et endelig refusjonsvedtak er lagret. Publiseres av [GodkjennRefusjonskrav] i samme transaksjon som
     * vedtaket, og bare når vedtaket faktisk ble lagret. [RefusjonskravGodkjent] er beslutters handling, som kan
     * bli avvist i handleren. Denne eventen er det som ble vedtatt.
     *
     * Har nok data til at utbetalingen og journalføringen ikke leser projeksjoner: [godkjentBelop] i hele
     * kroner, hvem som innstilte og hvem som fattet vedtaket, og [brev] og [sak] fra [RefusjonskravGodkjent].
     * Se `specifications/fakturere_oebs_refusjon_godkjent.md` og
     * `specifications/journalfor_vedtaksbrev_refusjon.md`.
     * [sak] er saken slik den var da refusjonsvedtaket ble fattet, lest under samme lås som sjekken av
     * versjonen. Handlere bruker den i stedet for å lete i projeksjonene. Aktørene på eventen gjelder
     * refusjonen: [fattetAvIdent] og [fattetAvNavn] er beslutter av refusjonskravet.
     * [innstiltAvIdent], [innstiltAvNavn] og [RefusjonsvedtaksbrevDomain.saksbehandler] i [brev] er den som innstilte.
     * [SakDomain.saksbehandlerIdent], [SakDomain.beslutterIdent], navnene deres og
     * [SakDomain.vilkarsvurderinger] gjelder søknaden. De sier ikke hvem som behandlet refusjonskravet.
     *
     * Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra vilkårsvurderingen og
     * begrunnelser. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [FakturerRefusjonIOebs] og [JournalfoerRefusjonsvedtaksbrev].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonsvedtakLagret")
    data class RefusjonsvedtakLagret(
        val refusjonsvedtakId: Long,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val utfall: RefusjonsutfallDomain,
        val godkjentBelop: Int,
        val innstiltAvIdent: String,
        val innstiltAvNavn: String,
        val innstiltTidspunkt: Instant,
        val fattetAvIdent: String,
        val fattetAvNavn: String,
        val tidspunkt: Instant,
        val brev: RefusjonsvedtaksbrevDomain,
        val sak: SakDomain,
    ) : EventData {
        init {
            require(godkjentBelop > 0) { "godkjentBelop må være større enn 0" }
            require(utfall != RefusjonsutfallDomain.AVSLAA)
            require(innstiltAvIdent.isNotBlank() && innstiltAvNavn.isNotBlank())
            require(fattetAvIdent.isNotBlank() && fattetAvNavn.isNotBlank())
            require(brev.utfall == utfall) { "brev.utfall må være utfall" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har avslått refusjonskravet. Se `specifications/avsla_refusjonskrav.md`.
     *
     * [brev] er avslagsbrevet slik arbeidsgiver ser det, bygget av API-et. Se
     * `specifications/journalfor_vedtaksbrev_refusjon.md`.
     * [sak] er saken slik den var da refusjonsvedtaket ble fattet, lest under samme lås som sjekken av
     * versjonen. Handlere bruker den i stedet for å lete i projeksjonene. Aktørene på eventen gjelder
     * refusjonen: [fattetAvIdent] og [fattetAvNavn] er beslutter av refusjonskravet, og
     * [RefusjonsvedtaksbrevDomain.saksbehandler] i [brev] er den som innstilte.
     * [SakDomain.saksbehandlerIdent], [SakDomain.beslutterIdent], navnene deres og
     * [SakDomain.vilkarsvurderinger] gjelder søknaden. De sier ikke hvem som behandlet refusjonskravet.
     *
     * Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra vilkårsvurderingen og
     * begrunnelser. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [AvslaRefusjonskrav], som publiserer [RefusjonsavslagLagret] når avslaget er lagret.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravAvslatt")
    data class RefusjonskravAvslatt(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val forelopigVurderingVersjon: Int,
        val fattetAvIdent: String,
        val fattetAvNavn: String,
        val tidspunkt: Instant,
        val brev: RefusjonsvedtaksbrevDomain,
        val sak: SakDomain,
    ) : EventData {
        init {
            require(forelopigVurderingVersjon > 0)
            require(fattetAvIdent.isNotBlank() && fattetAvNavn.isNotBlank())
            require(brev.utfall == RefusjonsutfallDomain.AVSLAA) { "brev.utfall må være AVSLAA" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Et avslag på refusjonskrav er lagret. Publiseres av [AvslaRefusjonskrav] i samme transaksjon som
     * avslaget, og bare når avslaget faktisk ble lagret. Starter ingen faktura.
     * Se `specifications/journalfor_vedtaksbrev_refusjon.md`.
     * [sak] er saken slik den var da refusjonsvedtaket ble fattet, lest under samme lås som sjekken av
     * versjonen. Handlere bruker den i stedet for å lete i projeksjonene. Aktørene på eventen gjelder
     * refusjonen: [fattetAvIdent] og [fattetAvNavn] er beslutter av refusjonskravet, og
     * [RefusjonsvedtaksbrevDomain.saksbehandler] i [brev] er den som innstilte.
     * [SakDomain.saksbehandlerIdent], [SakDomain.beslutterIdent], navnene deres og
     * [SakDomain.vilkarsvurderinger] gjelder søknaden. De sier ikke hvem som behandlet refusjonskravet.
     *
     * Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra vilkårsvurderingen og
     * begrunnelser. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [JournalfoerRefusjonsavslagsbrev].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonsavslagLagret")
    data class RefusjonsavslagLagret(
        val refusjonsvedtakId: Long,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val fattetAvIdent: String,
        val fattetAvNavn: String,
        val tidspunkt: Instant,
        val brev: RefusjonsvedtaksbrevDomain,
        val sak: SakDomain,
    ) : EventData {
        init {
            require(fattetAvIdent.isNotBlank() && fattetAvNavn.isNotBlank())
            require(brev.utfall == RefusjonsutfallDomain.AVSLAA) { "brev.utfall må være AVSLAA" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Vedtaksbrevet om refusjon er journalført i arbeidsgivermappa. [brev] er usladdet, så varselet til
     * arbeidsgiver kan bruke det. Journalposten har arkivkopien, som er sladdet ved kode 6 og 7.
     * Se `specifications/journalfor_vedtaksbrev_refusjon.md`.
     *
     * [sak] er saken slik den var da refusjonsvedtaket ble fattet. [RefusjonsvedtaksbrevDomain.saksbehandler]
     * i [brev] er den som innstilte refusjonskravet. [SakDomain.saksbehandlerIdent],
     * [SakDomain.beslutterIdent], navnene deres og [SakDomain.vilkarsvurderinger] gjelder søknaden.
     *
     * Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra vilkårsvurderingen og
     * begrunnelser. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Publiseres av [JournalfoerRefusjonsvedtaksbrev] og [JournalfoerRefusjonsavslagsbrev]. Ingen konsument ennå.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonsvedtaksbrevJournalfoert")
    data class RefusjonsvedtaksbrevJournalfoert(
        val refusjonsvedtakId: Long,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val brev: RefusjonsvedtaksbrevDomain,
        val sak: SakDomain,
        val journalpostId: String,
        val dokumentInfoId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravForhandsvarselBestilt")
    data class RefusjonskravForhandsvarselBestilt(
        val varselId: String,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val brev: no.nav.ekspertbistand.event.domain.RefusjonsforhandsvarselDomain,
        val adressebeskyttelse: SakDomain.Adressebeskyttelse?,
        val bestiltAvIdent: String,
        val bestiltAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravForhandsvarslet")
    data class RefusjonskravForhandsvarslet(
        val varselId: String,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val brev: no.nav.ekspertbistand.event.domain.RefusjonsforhandsvarselDomain,
        val adressebeskyttelse: SakDomain.Adressebeskyttelse?,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravForhandsvarselJournalfoert")
    data class RefusjonskravForhandsvarselJournalfoert(
        val varselId: String,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val brev: no.nav.ekspertbistand.event.domain.RefusjonsforhandsvarselDomain,
        val journalpostId: String,
        val dokumentInfoId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravForhandsvarselVarslet")
    data class RefusjonskravForhandsvarselVarslet(
        val varselId: String,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravForhandsvarselBesvart")
    data class RefusjonskravForhandsvarselBesvart(
        val varselId: String,
        val svarId: String,
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val tekst: String,
        val vedlegg: List<VedleggDomain>,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har returnert den foreløpige vurderingen av refusjonskravet til saksbehandler.
     * [forklaring] er fritekst og skal ikke logges. Se `specifications/godkjenn_refusjonskrav.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [ReturnerRefusjonsvurdering].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("refusjonskravReturnert")
    data class RefusjonskravReturnert(
        val refusjonskravId: String,
        val sakId: String,
        val soknadId: String,
        val forelopigVurderingVersjon: Int,
        val aarsaker: Set<ReturArsakDomain>,
        val forklaring: String,
        val returnertAvIdent: String,
        val returnertAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(aarsaker.isNotEmpty()) { "aarsaker kan ikke være tom" }
            require(forklaring.isNotBlank()) { "forklaring kan ikke være blank" }
            require(returnertAvIdent.isNotBlank() && returnertAvNavn.isNotBlank())
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver har sendt inn en sluttrapport. En sak kan få flere sluttrapporter, og hver
     * innsending gir én event.
     *
     * Publiseres av [no.nav.ekspertbistand.vedlegg.VedleggDb.registrerSluttrapport] i samme
     * transaksjon som lagringen. [SkrivSaksloggForSluttrapport] publiserer [SakOppdatert].
     * [innsendtAv] er fødselsnummer og skal aldri logges. Filinnholdet ligger i vedlegg-tabellen.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sluttrapportMottatt")
    data class SluttrapportMottatt(
        val sluttrapportId: String,
        val sakId: String,
        val soknadId: String,
        val virksomhetsnummer: String,
        val innsendtAv: String,
        val vedlegg: VedleggDomain,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har bekreftet en mottatt sluttrapport.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/sluttrapport/{sluttrapportId}/vurdering`
     * når sluttrapporten er nyeste innsending og har status `MOTTATT`. [vurdertAvIdent] og
     * [vurdertAvNavn] gjelder en Nav-ansatt og skal ikke logges utenfor teamLog. Navnet kommer fra
     * entra-proxy via `AzureAdPrincipal`. Se `specifications/vurdering_sluttrapport.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.LagreSluttrapportBekreftet], som også publiserer
     * [TiltaksgjennomforingAvsluttet] når bekreftelsen kommer til og med sluttdatoen.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sluttrapportBekreftet")
    data class SluttrapportBekreftet(
        val sluttrapportId: String,
        val sakId: String,
        val soknadId: String,
        val vurdertAvIdent: String,
        val vurdertAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(vurdertAvNavn.isNotBlank()) { "vurdertAvNavn kan ikke være blank" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler krever at arbeidsgiver sender inn sluttrapporten på nytt.
     *
     * Publiseres av samme endepunkt som [SluttrapportBekreftet]. [begrunnelse] er fritekst til
     * arbeidsgiver og skal ikke logges. Se `specifications/vurdering_sluttrapport.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.LagreSluttrapportNyInnsendingKrevd].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sluttrapportNyInnsendingKrevd")
    data class SluttrapportNyInnsendingKrevd(
        val sluttrapportId: String,
        val sakId: String,
        val soknadId: String,
        val vurdertAvIdent: String,
        val vurdertAvNavn: String,
        val begrunnelse: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(vurdertAvNavn.isNotBlank()) { "vurdertAvNavn kan ikke være blank" }
            require(begrunnelse.isNotBlank()) { "begrunnelse kan ikke være blank" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Tiltaksgjennomføringen er avsluttet: sluttdatoen er passert, eller saksbehandler bekreftet
     * sluttrapporten til og med sluttdatoen. Kommer én gang per sak, og bare for innvilgede saker med
     * kilde `EKSPERTBISTAND`. Betyr ikke at saken er avsluttet.
     *
     * Publiseres av [no.nav.ekspertbistand.tiltaksgjennomforing.TiltaksgjennomforingAvsluttetJobb]
     * ([TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT]) eller av
     * [no.nav.ekspertbistand.event.handlers.LagreSluttrapportBekreftet]
     * ([TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET]), sammen med [SakOppdatert].
     * [tiltaksperiodeTil] er inklusiv. [sluttrapportId] er satt bare ved bekreftelse. Har ingen
     * personopplysninger. Se `specifications/tiltaksgjennomforing_avsluttet.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.AvsluttDeltakelseITiltakshistorikk] og
     * [no.nav.ekspertbistand.statistikk.SaksbehandlingsstatistikkProjection]. Se
     * `specifications/tiltaksgjennomforing_avsluttet_konsumenter.md`.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("tiltaksgjennomforingAvsluttet")
    data class TiltaksgjennomforingAvsluttet(
        val sakId: String,
        val soknadId: String,
        val tiltaksperiodeFra: LocalDate,
        val tiltaksperiodeTil: LocalDate,
        val arsak: TiltaksgjennomforingAvsluttetArsakDomain,
        val sluttrapportId: String?,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require((arsak == TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET) == (sluttrapportId != null)) {
                "sluttrapportId skal være satt bare når arsak er SLUTTRAPPORT_BEKREFTET"
            }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har tildelt seg en sak, enten en ledig sak eller ved å overta den fra en kollega.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/tildeling`. [saksbehandlerNavn]
     * kommer fra entra-proxy via `AzureAdPrincipal`. [tidspunkt] er da saksbehandleren klikket.
     * Identen og navnet gjelder en Nav-ansatt og skal ikke logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.TildelSaksbehandler] og
     * [no.nav.ekspertbistand.event.projections.SakProjection].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sakTildeltSaksbehandler")
    data class SakTildeltSaksbehandler(
        val sakId: String,
        val soknadId: String,
        val saksbehandlerIdent: String,
        val saksbehandlerNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(saksbehandlerNavn.isNotBlank()) { "saksbehandlerNavn kan ikke være blank" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har tildelt seg en sak som venter på beslutning, enten en ledig sak eller ved å
     * overta den fra en annen beslutter.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/tildeling/beslutter` etter at
     * tilgang, status og habilitet er sjekket. [beslutterNavn] kommer fra entra-proxy via
     * `AzureAdPrincipal`. Identen og navnet gjelder en Nav-ansatt og skal ikke logges utenfor
     * teamLog. Se `specifications/listevisning.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.TildelBeslutter].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sakTildeltBeslutter")
    data class SakTildeltBeslutter(
        val sakId: String,
        val soknadId: String,
        val beslutterIdent: String,
        val beslutterNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(beslutterNavn.isNotBlank()) { "beslutterNavn kan ikke være blank" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har frigjort en sak hen hadde.
     *
     * Publiseres av `DELETE /api/saksbehandling/v1/saker/{sakId}/tildeling`. Identen skal ikke
     * logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.FrigjoerSak] og
     * [no.nav.ekspertbistand.event.projections.SakProjection].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("sakFrigjort")
    data class SakFrigjort(
        val sakId: String,
        val soknadId: String,
        val saksbehandlerIdent: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler eller beslutter har skrevet et internt notat på en sak.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/notater`. [notatId] lages av API-et.
     * [tekst] er fritekst og kan ha personopplysninger. [skrevetAvIdent] og [skrevetAvNavn] gjelder en
     * Nav-ansatt, og navnet kommer fra entra-proxy via `AzureAdPrincipal`. Teksten, identen og navnet skal
     * ikke logges. Se `specifications/notat_i_saken.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.OpprettSaksnotat].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("saksnotatOpprettet")
    data class SaksnotatOpprettet(
        val notatId: String,
        val sakId: String,
        val soknadId: String,
        val tekst: String,
        val skrevetAvRolle: AktorRolle,
        val skrevetAvIdent: String,
        val skrevetAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            kravTilSaksnotat(tekst, skrevetAvRolle, skrevetAvIdent)
            require(skrevetAvNavn.isNotBlank()) { "skrevetAvNavn kan ikke være blank" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Forfatteren har endret teksten i et notat.
     *
     * Publiseres av `PUT /api/saksbehandling/v1/saker/{sakId}/notater/{notatId}` når innlogget skrev
     * notatet. [tekst] og [endretAvIdent] skal ikke logges. Se `specifications/notat_i_saken.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.EndreSaksnotat].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("saksnotatEndret")
    data class SaksnotatEndret(
        val notatId: String,
        val sakId: String,
        val soknadId: String,
        val tekst: String,
        val endretAvRolle: AktorRolle,
        val endretAvIdent: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            kravTilSaksnotat(tekst, endretAvRolle, endretAvIdent)
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Forfatteren har slettet et notat.
     *
     * Publiseres av `DELETE /api/saksbehandling/v1/saker/{sakId}/notater/{notatId}` når innlogget skrev
     * notatet. Teksten finnes fortsatt i [SaksnotatOpprettet] og [SaksnotatEndret] i eventloggen.
     * [slettetAvIdent] skal ikke logges. Se `specifications/notat_i_saken.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.SlettSaksnotat].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("saksnotatSlettet")
    data class SaksnotatSlettet(
        val notatId: String,
        val sakId: String,
        val soknadId: String,
        val slettetAvRolle: AktorRolle,
        val slettetAvIdent: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(slettetAvRolle != AktorRolle.SYSTEM) { "SYSTEM kan ikke slette notater" }
            require(slettetAvIdent.isNotBlank()) { "slettetAvIdent kan ikke være blank" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har vurdert ett vilkår i en sak.
     *
     * Publiseres av `PATCH /api/saksbehandling/v1/saker/{sakId}/vilkarsvurdering` etter at
     * tilgang, status og vilkårsrad er sjekket. Payload er vurderingen som skal lagres (notat trimmet).
     * `vurdering.godkjent` er null når vurderingen nullstilles. [vurdertAvIdent] er NAV-identen til
     * saksbehandleren og skal ikke logges utenfor teamLog. [tidspunkt] er da endepunktet tok imot
     * vurderingen, og er det som lagres i databasen.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.OppdaterVilkarsvurdering].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vilkarsvurderingOppdatert")
    data class VilkarsvurderingOppdatert(
        val sakId: String,
        val soknadId: String,
        val vurdering: VilkarsvurderingRequest,
        val vurdertAvIdent: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har fattet et foreløpig vedtak og sendt saken til beslutter.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/forelopig-vedtak` etter at tilgang,
     * kilde, status, vilkår og beløp er sjekket. [innvilgetBelop] og periodefeltene er null ved
     * [ForelopigUtfall.AVSLAA]. [innstiltAvIdent] er NAV-identen til saksbehandleren og skal ikke
     * logges utenfor teamLog. Begrunnelsene skal ikke logges. Se `specifications/forelopig_vedtak.md`.
     *
     * [kostnadssted] er enhetsnummeret saksbehandler valgte ved innvilgelse, og null ved avslag.
     * Standardverdien er der fordi eventer fra før feltet fantes (bare i dev) mangler det. Se
     * `specifications/kostnadssted_forelopig_vedtak.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.LagreForelopigVedtak].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("forelopigVedtakSendtTilBeslutter")
    data class ForelopigVedtakSendtTilBeslutter(
        val sakId: String,
        val soknadId: String,
        val utfall: ForelopigUtfall,
        val innvilgetBelop: Int?,
        val tiltaksperiodeFra: LocalDate?,
        val tiltaksperiodeTil: LocalDate?,
        val begrunnelseDeltaker: String,
        val begrunnelseArbeidsgiver: String?,
        val innstiltAvIdent: String,
        val tidspunkt: Instant,
        val kostnadssted: String? = null,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har godkjent det foreløpige vedtaket, og vedtaket er fattet.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/vedtak` etter at tilgang, kilde,
     * status, versjon og habilitet er sjekket. [utfall] er [Saksstatus.INNVILGET] eller
     * [Saksstatus.AVSLATT]. Se `specifications/beslutter_vedtak.md`.
     *
     * [soknad], [sak] og [vedtak] er dataene slik de var da vedtaket ble fattet, lest under samme
     * lås som sjekken av versjonen. Handlere skal bruke dem i stedet for å lete i projeksjonene.
     * [sak] har statusen før vedtaket ([SakDomain.Status.TIL_BESLUTNING]), og [vedtak] er det
     * foreløpige vedtaket beslutter godkjente. Se `specifications/journalfor_vedtaksbrev_arbeidsgiver.md`.
     *
     * Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra vilkårsvurderingen og
     * begrunnelser som kan ha helseopplysninger. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.FattVedtak]. Den publiserer [VedtakLagret] når vedtaket er lagret.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vedtakFattet")
    data class VedtakFattet(
        val sakId: String,
        val soknadId: String,
        val forelopigVedtakVersjon: Int,
        val utfall: Saksstatus,
        val fattetAvIdent: String,
        val fattetAvNavn: String,
        val tidspunkt: Instant,
        val soknad: SoknadDomainV2,
        val sak: SakDomain,
        val vedtak: VedtakDomain,
    ) : EventData {
        init {
            require(utfall == Saksstatus.INNVILGET || utfall == Saksstatus.AVSLATT) {
                "utfall må være INNVILGET eller AVSLATT, var $utfall"
            }
            require(vedtak.versjon == forelopigVedtakVersjon) { "vedtak.versjon må være forelopigVedtakVersjon" }
            require(vedtak.utfall.tilSaksstatus() == utfall) { "vedtak.utfall må gi utfall $utfall" }
            require(soknad.id == soknadId) { "soknad.id må være soknadId" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Vedtaket i [VedtakFattet] er lagret, og saken har fått [utfall] som status.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.FattVedtak] i samme transaksjon som vedtaket, og bare
     * når vedtaket faktisk ble lagret. Avviser `FattVedtak` vedtaket, kommer ingen [VedtakLagret]. Handlerne på
     * denne eventen trenger derfor ikke sjekke om vedtaket er lagret. Se `specifications/vedtak_lagret_event.md`.
     *
     * Feltene er de samme som i [VedtakFattet], pluss [vedtakId] (`vedtak.id`). [sak] har fortsatt statusen før
     * vedtaket. Eventen har de samme personopplysningene som [VedtakFattet], og ingenting av dem skal logges
     * utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.BestillTilsagnIOebs],
     * [no.nav.ekspertbistand.event.handlers.SettSoknadStatusVedtakFattet],
     * [no.nav.ekspertbistand.event.handlers.JournalfoerVedtaksbrevArbeidsgiver],
     * [no.nav.ekspertbistand.event.handlers.JournalfoerVedtaksbrevDeltaker] og
     * [no.nav.ekspertbistand.event.handlers.PubliserDeltakelseTilTiltakshistorikk].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vedtakLagret")
    data class VedtakLagret(
        val vedtakId: Long,
        val sakId: String,
        val soknadId: String,
        val forelopigVedtakVersjon: Int,
        val utfall: Saksstatus,
        val fattetAvIdent: String,
        val fattetAvNavn: String,
        val tidspunkt: Instant,
        val soknad: SoknadDomainV2,
        val sak: SakDomain,
        val vedtak: VedtakDomain,
    ) : EventData {
        init {
            require(utfall == Saksstatus.INNVILGET || utfall == Saksstatus.AVSLATT) {
                "utfall må være INNVILGET eller AVSLATT, var $utfall"
            }
            require(vedtak.versjon == forelopigVedtakVersjon) { "vedtak.versjon må være forelopigVedtakVersjon" }
            require(vedtak.utfall.tilSaksstatus() == utfall) { "vedtak.utfall må gi utfall $utfall" }
            require(soknad.id == soknadId) { "soknad.id må være soknadId" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Beslutter har sendt det foreløpige vedtaket tilbake til saksbehandler.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/retur` etter at tilgang, kilde,
     * status og versjon er sjekket. [forklaring] er trimmet og kan inneholde helseopplysninger, så
     * den skal ikke logges. [returnertAvIdent] og [returnertAvNavn] skal ikke logges utenfor teamLog.
     * Se `specifications/beslutter_vedtak.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.ReturnerForelopigVedtak].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("forelopigVedtakReturnert")
    data class ForelopigVedtakReturnert(
        val sakId: String,
        val soknadId: String,
        val forelopigVedtakVersjon: Int,
        val aarsaker: Set<ReturArsak>,
        val forklaring: String,
        val returnertAvIdent: String,
        val returnertAvNavn: String,
        val tidspunkt: Instant,
    ) : EventData {
        init {
            require(aarsaker.isNotEmpty()) { "aarsaker kan ikke være tom" }
            require(forklaring.length in 1..MAKS_FORKLARING_LENGDE) { "forklaring må være 1–$MAKS_FORKLARING_LENGDE tegn" }
        }

        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Saksbehandler har registrert at søknaden er trukket tilbake eller avvist, før vedtak.
     *
     * Publiseres av `POST /api/saksbehandling/v1/saker/{sakId}/avslutt-uten-vedtak` etter at tilgang, kilde
     * og status er sjekket på den låste sakraden. Saken må være `UNDER_BEHANDLING` eller
     * `TIL_BESLUTNING`. Det er ikke et vedtak, og ingen beslutter er involvert. Se
     * `specifications/soknad_trukket_og_avvist.md`.
     *
     * [soknad] og [sak] er dataene slik de var da søknaden ble avsluttet, lest under samme lås som
     * sjekken av status. [sak] har statusen før avslutningen uten vedtak. Handlere skal bruke dem i stedet for å
     * lete i projeksjonene.
     *
     * [tekstDeltaker] og [tekstArbeidsgiver] er trimmet og kan ha helseopplysninger. De lagres i
     * `soknad_avsluttet_uten_vedtak`. Eventen har også
     * fødselsnummer og navn på deltaker, identer og navn. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.LagreSoknadAvsluttetUtenVedtak], som publiserer
     * [SoknadAvsluttetUtenVedtakLagret] når avslutningen uten vedtak er lagret. Andre handlere skal lytte på den.
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("soknadAvsluttetUtenVedtak")
    data class SoknadAvsluttetUtenVedtak(
        val sakId: String,
        val soknadId: String,
        val arsak: Arsak,
        val tekstDeltaker: String,
        val tekstArbeidsgiver: String,
        val avsluttetAvIdent: String,
        val avsluttetAvNavn: String,
        val tidspunkt: Instant,
        val soknad: SoknadDomainV2,
        val sak: SakDomain,
    ) : EventData {
        init {
            require(tekstDeltaker.isNotBlank()) { "tekstDeltaker kan ikke være tom" }
            require(tekstArbeidsgiver.isNotBlank()) { "tekstArbeidsgiver kan ikke være tom" }
            require(soknad.id == soknadId) { "soknad.id må være soknadId" }
            require(sak.sakId == sakId) { "sak.sakId må være sakId" }
        }

        override val aggregateRootId: String get() = soknadId

        /** Hvorfor søknaden ble avsluttet uten vedtak. */
        @Serializable
        enum class Arsak { SOKNAD_TRUKKET, SOKNAD_AVVIST }
    }

    /**
     * Avslutningen uten vedtak i [SoknadAvsluttetUtenVedtak] er lagret: saken har fått status `SOKNAD_TRUKKET`
     * eller `SOKNAD_AVVIST`, og tekstene ligger i `soknad_avsluttet_uten_vedtak`. Publiseres bare når lagringen
     * godtok eventen, så konsumentene trenger ikke sjekke saken selv.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.LagreSoknadAvsluttetUtenVedtak] i samme transaksjon
     * som lagringen. Feltene er de samme som i [SoknadAvsluttetUtenVedtak], men [sak] og [soknad] har
     * statusene etter lagringen.
     *
     * Har helseopplysninger, fødselsnummer, identer og navn. Ingenting av dette skal logges utenfor
     * teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.JournalfoerAvsluttUtenVedtakBrevDeltaker] og
     * [no.nav.ekspertbistand.event.handlers.JournalfoerAvsluttUtenVedtakBrevArbeidsgiver].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("soknadAvsluttetUtenVedtakLagret")
    data class SoknadAvsluttetUtenVedtakLagret(
        val sakId: String,
        val soknadId: String,
        val arsak: SoknadAvsluttetUtenVedtak.Arsak,
        val tekstDeltaker: String,
        val tekstArbeidsgiver: String,
        val avsluttetAvIdent: String,
        val avsluttetAvNavn: String,
        val tidspunkt: Instant,
        val soknad: SoknadDomainV2,
        val sak: SakDomain,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Brevet om søknad trukket tilbake eller avvist er journalført til deltakeren som utgående og ferdigstilt på
     * personmappen. Kvitterer hvilket brev ([arsak]) som ble journalført.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerAvsluttUtenVedtakBrevDeltaker]. Brevet er
     * bygd fra [SoknadAvsluttetUtenVedtakLagret] uten sladding, og rendres med malen for [arsak] og
     * [no.nav.ekspertbistand.saksbehandling.Mottaker.DELTAKER]. Se `specifications/soknad_trukket_og_avvist.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.DistribuerAvsluttUtenVedtakBrevDeltaker].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("avsluttUtenVedtakBrevDeltakerJournalfoert")
    data class AvsluttUtenVedtakBrevDeltakerJournalfoert(
        val sakId: String,
        val soknadId: String,
        val arsak: SoknadAvsluttetUtenVedtak.Arsak,
        val journalpostId: String,
        val dokumentInfoId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Brevet om søknad trukket tilbake eller avvist er sendt til deltakeren med dokdist, med distribusjonstype
     * `ANNET`. Kvitterer at dokdist tok imot bestillingen, ikke at deltakeren har fått eller lest brevet.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.DistribuerAvsluttUtenVedtakBrevDeltaker].
     * [bestillingsId] er fra dokdist, også når dokdist svarer 409 fordi journalposten allerede er distribuert.
     * Se `specifications/soknad_trukket_og_avvist.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("avsluttUtenVedtakBrevDeltakerDistribuert")
    data class AvsluttUtenVedtakBrevDeltakerDistribuert(
        val sakId: String,
        val soknadId: String,
        val journalpostId: String,
        val bestillingsId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Brevet om søknad trukket tilbake eller avvist er journalført til arbeidsgiveren som utgående og ferdigstilt i
     * arbeidsgivermappa. Kvitterer hvilket brev ([arsak]) som ble journalført, og til hvem.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerAvsluttUtenVedtakBrevArbeidsgiver]. Brevet er
     * bygd fra [SoknadAvsluttetUtenVedtakLagret] og sladdet ved kode 6 og 7. Arbeidsgiveren får brevet rendret fra
     * `soknad_avsluttet_uten_vedtak`, aldri fra Joark. Se `specifications/soknad_trukket_og_avvist.md`.
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadAvsluttet].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("avsluttUtenVedtakBrevArbeidsgiverJournalfoert")
    data class AvsluttUtenVedtakBrevArbeidsgiverJournalfoert(
        val sakId: String,
        val soknadId: String,
        val arsak: SoknadAvsluttetUtenVedtak.Arsak,
        val virksomhetsnummer: String,
        val virksomhetsnavn: String,
        val journalpostId: String,
        val dokumentInfoId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver er varslet i notifikasjonsplattformen om at søknaden er trukket tilbake eller avvist: beskjed med
     * eksternt varsel, og saken satt til ferdig. Kvitterer hva vi bestilte, ikke at e-post og SMS er levert.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadAvsluttet] når plattformen har
     * tatt imot både beskjeden og statusen. [varsel] er det som ble sendt. [journalpostId] er brevet arbeidsgiver
     * ble varslet om, fra [AvsluttUtenVedtakBrevArbeidsgiverJournalfoert].
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("arbeidsgiverVarsletSoknadAvsluttet")
    data class ArbeidsgiverVarsletSoknadAvsluttet(
        val sakId: String,
        val soknadId: String,
        val arsak: SoknadAvsluttetUtenVedtak.Arsak,
        val journalpostId: String,
        val varsel: ArbeidsgiverVarselDomain,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Vedtaksbrevet til arbeidsgiver er journalført i arbeidsgivermappa. Kvitterer hvilket brev
     * ([utfall]) som ble journalført, til hvem, og hva det sa.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerVedtaksbrevArbeidsgiver].
     * [vedtaksbrev] er brevet usladdet, slik arbeidsgiver skal se det, og rendres med malen for [utfall]
     * og [no.nav.ekspertbistand.saksbehandling.Mottaker.ARBEIDSGIVER]. Den journalførte kopien er
     * [vedtaksbrev] sladdet med [adressebeskyttelse] (`sladdVedAdressebeskyttelse`). Konsumenter trenger
     * derfor verken projeksjonene eller [VedtakFattet] for å bygge brevet på nytt.
     *
     * [journalpostId] er en kvittering, ikke en peker: arbeidsgiver får brevet rendret fra dataene, aldri
     * fra Joark. Se `specifications/journalfor_vedtaksbrev_arbeidsgiver.md`.
     *
     * Eventen har deltakers navn, adressebeskyttelse og begrunnelsen til arbeidsgiver, som kan ha
     * helseopplysninger. Ingenting av dette skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: [no.nav.ekspertbistand.event.handlers.LagreVedtaksbrev] og
     * [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverVedtakFattet].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vedtaksbrevArbeidsgiverJournalfoert")
    data class VedtaksbrevArbeidsgiverJournalfoert(
        val sakId: String,
        val soknadId: String,
        val utfall: VedtakDomain.Utfall,
        val virksomhetsnummer: String,
        val virksomhetsnavn: String,
        val vedtaksbrev: VedtaksbrevDomain,
        val adressebeskyttelse: SakDomain.Adressebeskyttelse?,
        val journalpostId: String,
        val dokumentInfoId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Vedtaksbrevet til deltakeren er journalført som utgående og ferdigstilt på personmappen. Kvitterer hvilket
     * brev ([utfall]) som ble journalført, og hva det sa.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.JournalfoerVedtaksbrevDeltaker]. [vedtaksbrev] er brevet
     * slik det ble journalført, uten sladding, og rendres med malen for [utfall] og
     * [no.nav.ekspertbistand.saksbehandling.Mottaker.DELTAKER]. Se `specifications/vedtaksbrev_deltaker.md`.
     *
     * Eventen har deltakers navn og begrunnelsen til deltakeren, som kan ha helseopplysninger. Ingenting av dette
     * skal logges utenfor teamLog.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [no.nav.ekspertbistand.event.handlers.DistribuerVedtaksbrevDeltaker].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vedtaksbrevDeltakerJournalfoert")
    data class VedtaksbrevDeltakerJournalfoert(
        val sakId: String,
        val soknadId: String,
        val utfall: VedtakDomain.Utfall,
        val vedtaksbrev: VedtaksbrevDomain,
        val journalpostId: String,
        val dokumentInfoId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Vedtaksbrevet til deltakeren er sendt med dokdist, med distribusjonstype `VEDTAK`. Kvitterer at dokdist tok
     * imot bestillingen, ikke at deltakeren har fått eller lest brevet.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.DistribuerVedtaksbrevDeltaker]. [bestillingsId] er fra
     * dokdist, også når dokdist svarer 409 fordi journalposten allerede er distribuert.
     * Se `specifications/vedtaksbrev_deltaker.md`.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vedtaksbrevDeltakerDistribuert")
    data class VedtaksbrevDeltakerDistribuert(
        val sakId: String,
        val soknadId: String,
        val journalpostId: String,
        val bestillingsId: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver er varslet om vedtaket i notifikasjonsplattformen: beskjed med eksternt varsel, og saken
     * satt til ferdig. Kvitterer hva vi bestilte, ikke at e-post og SMS er levert. Plattformen sender dem senere,
     * i [ArbeidsgiverVarselDomain.EksterntVarsel.sendevindu].
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverVedtakFattet] når plattformen har tatt
     * imot både beskjeden og statusen. [varsel] er det som ble sendt. [journalpostId] er vedtaksbrevet arbeidsgiver
     * ble varslet om, fra [VedtaksbrevArbeidsgiverJournalfoert].
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("arbeidsgiverVarsletVedtakFattet")
    data class ArbeidsgiverVarsletVedtakFattet(
        val sakId: String,
        val soknadId: String,
        val utfall: VedtakDomain.Utfall,
        val journalpostId: String,
        val varsel: ArbeidsgiverVarselDomain,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver er varslet om at søknaden er mottatt: sak og beskjed i notifikasjonsplattformen, uten eksternt
     * varsel. Kvitterer hva vi bestilte, ikke hva arbeidsgiver har sett.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadMottattBehandlesIArena] (prod) og
     * [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSakOpprettet] (utenfor prod) når plattformen har tatt
     * imot både saken og beskjeden. [varsel] er det som ble sendt.
     *
     * Ikke backfillet: varsler sendt før eventen fantes, har ingen kvittering.
     *
     * `varsel.sak.tittel` har deltakers navn og fødselsdato, og skal ikke logges. Søknaden er aggregatroten, så
     * [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("arbeidsgiverVarsletSoknadMottatt")
    data class ArbeidsgiverVarsletSoknadMottatt(
        val soknadId: String,
        val varsel: ArbeidsgiverVarselDomain,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver er varslet om at søknaden er godkjent i Arena: beskjed med eksternt varsel, og saken satt til
     * ferdig. Kvitterer hva vi bestilte, ikke at e-post og SMS er levert.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadGodkjent] når plattformen har tatt
     * imot både beskjeden og statusen, én gang per tilsagn. [tilsagnNummer] er tilsagnet arbeidsgiver ble varslet
     * om (`aar:loepenrSak:loepenrTilsagn`). [varsel] er det som ble sendt.
     *
     * Ikke backfillet: varsler sendt før eventen fantes, har ingen kvittering.
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("arbeidsgiverVarsletSoknadGodkjent")
    data class ArbeidsgiverVarsletSoknadGodkjent(
        val soknadId: String,
        val tilsagnNummer: String,
        val varsel: ArbeidsgiverVarselDomain,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver er varslet om at søknaden er avlyst i Arena: beskjed med eksternt varsel, og saken satt til
     * ferdig. Kvitterer hva vi bestilte, ikke at e-post og SMS er levert.
     *
     * Publiseres av [no.nav.ekspertbistand.event.handlers.VarsleArbeidsgiverSoknadAvlyst] når plattformen har tatt
     * imot både beskjeden og statusen. [varsel] er det som ble sendt.
     *
     * Ikke backfillet: varsler sendt før eventen fantes, har ingen kvittering.
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsumenter: ingen. Registrert med en noop-handler i [configureEventHandlers].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("arbeidsgiverVarsletSoknadAvlyst")
    data class ArbeidsgiverVarsletSoknadAvlyst(
        val soknadId: String,
        val varsel: ArbeidsgiverVarselDomain,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * Arbeidsgiver har hentet vedtaksbrevet som PDF.
     *
     * Publiseres av [no.nav.ekspertbistand.vedtaksbrev.VedtaksbrevApi] ved hvert oppslag, og kan derfor
     * forekomme mange ganger for samme vedtak. Har per nå bare en no-op-handler.
     *
     * [vistTil] er fødselsnummeret til personen som hentet brevet (`pid` fra TokenX). Det skal ikke logges.
     *
     * Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     */
    @OptIn(ExperimentalTime::class)
    @Serializable
    @SerialName("vedtaksbrevVist")
    data class VedtaksbrevVist(
        val sakId: String,
        val soknadId: String,
        val utfall: VedtakDomain.Utfall,
        val virksomhetsnummer: String,
        val vistTil: String,
        val tidspunkt: Instant,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * VALP har meldt ny status på en bestilling i OeBS. Publiseres av
     * [no.nav.ekspertbistand.oebs.integration.TiltaksokonomiConsumer] for hver statusmelding på en
     * bestilling som tilhører en sak. Statusen er det VALP meldte, ikke tolket. Samme status kan komme
     * flere ganger.
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [SkrivSaksloggForOebsBestillingStatus].
     */
    @Serializable
    @SerialName("oebsBestillingStatusMottatt")
    data class OebsBestillingStatusMottatt(
        val sakId: String,
        val soknadId: String,
        val bestilling: OebsBestillingStatusDomain,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }

    /**
     * VALP har meldt ny status på en faktura i OeBS. Publiseres av
     * [no.nav.ekspertbistand.oebs.integration.TiltaksokonomiConsumer] med referansen til bestillingen
     * fakturaen hører til.
     *
     * Har ingen personopplysninger. Søknaden er aggregatroten, så [aggregateRootId] er [soknadId].
     *
     * Konsument: [SkrivSaksloggForOebsFakturaStatus].
     */
    @Serializable
    @SerialName("oebsFakturaStatusMottatt")
    data class OebsFakturaStatusMottatt(
        val sakId: String,
        val soknadId: String,
        val faktura: OebsFakturaStatusDomain,
    ) : EventData {
        override val aggregateRootId: String get() = soknadId
    }
}

@OptIn(ExperimentalTime::class)
suspend fun Application.configureEventHandlers() {
    val eventManager = EventManager {
        // Registrer all event handlers here
        register(dependencies.create(JournalfoerInnsendtSoknad::class))
        register(dependencies.create(JournalfoerSoknadKopiDeltaker::class))
        register(dependencies.create(DistribuerSoknadKopiDeltaker::class))
        basedOnEnvSuspending(
            prod = {
                register(dependencies.create(OpprettTiltaksgjennomfoeringForInnsendtSoknad::class))
                register(dependencies.create(JournalfoerNotatArenaSakOpprettet::class))
                register(dependencies.create(VarsleArbeidsgiverSoknadMottattBehandlesIArena::class))
            },
            other = {
                register(dependencies.create(OpprettSak::class))
                register(dependencies.create(VarsleArbeidsgiverSakOpprettet::class))
            }
        )

        register(dependencies.create(JournalfoerTilskuddsbrev::class))
        register(dependencies.create(JournalfoerTilskuddsbrevKildeAltinn::class))
        register(dependencies.create(VarsleArbeidsgiverSoknadGodkjent::class))
        register(dependencies.create(VarsleArbeidsgiverSoknadGodkjentKildeAltinn::class))
        register(dependencies.create(VarsleArbeidsgiverSoknadAvlyst::class))
        register(dependencies.create(SettGodkjentSoknadStatus::class))
        register(dependencies.create(SettAvlystSoknadStatus::class))
        register(dependencies.create(MarkerSakUnderBehandlingIArena::class))
        register(dependencies.create(LagreTilsagnsData::class))
        register(dependencies.create(LagreTilsagnsDataKildeAltinn::class))
        register(dependencies.create(SkrivSakslogg::class))
        register(dependencies.create(TildelSaksbehandler::class))
        register(dependencies.create(FrigjoerSak::class))
        register(dependencies.create(OpprettSaksnotat::class))
        register(dependencies.create(EndreSaksnotat::class))
        register(dependencies.create(SlettSaksnotat::class))
        register(dependencies.create(TildelBeslutter::class))
        register(dependencies.create(OppdaterVilkarsvurdering::class))
        register(dependencies.create(LagreForelopigVedtak::class))
        register(dependencies.create(FattVedtak::class))
        register(dependencies.create(BestillTilsagnIOebs::class))
        register(dependencies.create(PubliserDeltakelseTilTiltakshistorikk::class))
        register(dependencies.create(SettSoknadStatusVedtakFattet::class))
        register(dependencies.create(JournalfoerVedtaksbrevArbeidsgiver::class))
        register(dependencies.create(JournalfoerVedtaksbrevDeltaker::class))
        register(dependencies.create(DistribuerVedtaksbrevDeltaker::class))
        register<EventData.VedtaksbrevDeltakerDistribuert>("VedtaksbrevDeltakerDistribuertNoop") { _ ->
            // VedtaksbrevDeltakerDistribuert lagrer bestillingsId fra dokdist i eventloggen. Ingen konsumenter per nå.
            EventHandledResult.Success()
        }
        register(dependencies.create(ReturnerForelopigVedtak::class))
        register(dependencies.create(LagreSoknadAvsluttetUtenVedtak::class))
        register(dependencies.create(JournalfoerAvsluttUtenVedtakBrevDeltaker::class))
        register(dependencies.create(DistribuerAvsluttUtenVedtakBrevDeltaker::class))
        register<EventData.AvsluttUtenVedtakBrevDeltakerDistribuert>("AvsluttUtenVedtakBrevDeltakerDistribuertNoop") { _ ->
            // AvsluttUtenVedtakBrevDeltakerDistribuert lagrer bestillingsId fra dokdist i eventloggen. Ingen konsumenter per nå.
            EventHandledResult.Success()
        }
        register(dependencies.create(JournalfoerAvsluttUtenVedtakBrevArbeidsgiver::class))
        register(dependencies.create(VarsleArbeidsgiverSoknadAvsluttet::class))
        register<EventData.ArbeidsgiverVarsletSoknadAvsluttet>("ArbeidsgiverVarsletSoknadAvsluttetNoop") { _ ->
            // Kvitterer hva arbeidsgiver ble varslet om, i eventloggen. Ingen konsumenter per nå.
            EventHandledResult.Success()
        }
        register<EventData.TilskuddsbrevVist>("TilskuddsbrevVistNoop") { event ->
            // TilskuddsbrevVist brukes kun i projection builder for bruksmetrikk per nå
            EventHandledResult.Success()
        }
        register(dependencies.create(LagreVedtaksbrev::class))
        register(dependencies.create(VarsleArbeidsgiverVedtakFattet::class))
        register<EventData.ArbeidsgiverVarsletVedtakFattet>("ArbeidsgiverVarsletVedtakFattetNoop") { _ ->
            // Kvitterer hva arbeidsgiver ble varslet om, i eventloggen. Ingen konsumenter per nå.
            EventHandledResult.Success()
        }
        register<EventData.ArbeidsgiverVarsletSoknadMottatt>("ArbeidsgiverVarsletSoknadMottattNoop") { _ ->
            EventHandledResult.Success()
        }
        register<EventData.ArbeidsgiverVarsletSoknadGodkjent>("ArbeidsgiverVarsletSoknadGodkjentNoop") { _ ->
            EventHandledResult.Success()
        }
        register<EventData.ArbeidsgiverVarsletSoknadAvlyst>("ArbeidsgiverVarsletSoknadAvlystNoop") { _ ->
            EventHandledResult.Success()
        }
        register<EventData.VedtaksbrevVist>("VedtaksbrevVistNoop") { event ->
            // Ingen konsument ennå. Metrikk og projeksjon kommer eventuelt i et eget kort.
            EventHandledResult.Success()
        }
        register<EventData.SoknadKopiDeltakerDistribuert>("SoknadKopiDeltakerDistribuertNoop") { _ ->
            // SoknadKopiDeltakerDistribuert lagrer bestillingsId fra dokdist i eventloggen. Ingen konsumenter per nå.
            EventHandledResult.Success()
        }
        register(dependencies.create(SkrivSaksloggForRefusjonskrav::class))
        register(dependencies.create(SkrivSaksloggForSluttrapport::class))
        register(dependencies.create(LagreSluttrapportBekreftet::class))
        register(dependencies.create(LagreSluttrapportNyInnsendingKrevd::class))
        register(dependencies.create(AvsluttDeltakelseITiltakshistorikk::class))
        register(dependencies.create(LagreRefusjonskravNyInnsendingKrevd::class))
        register(dependencies.create(LagreRefusjonskravKontrollert::class))
        register(dependencies.create(LagreForelopigRefusjonsvurdering::class))
        register(dependencies.create(TildelRefusjonBeslutter::class))
        register(dependencies.create(GodkjennRefusjonskrav::class))
        register(dependencies.create(AvslaRefusjonskrav::class))
        basedOnEnvSuspending(
            prod = {},
            other = { register(dependencies.create(FakturerRefusjonIOebs::class)) },
        )
        register(dependencies.create(JournalfoerRefusjonsvedtaksbrev::class))
        register(dependencies.create(JournalfoerRefusjonsavslagsbrev::class))
        register<EventData.RefusjonsvedtaksbrevJournalfoert>("RefusjonsvedtaksbrevJournalfoertNoop") {
            // Varsel til arbeidsgiver kommer i kort 752.
            EventHandledResult.Success()
        }
        register(dependencies.create(SendRefusjonsforhandsvarsel::class))
        register(dependencies.create(JournalfoerRefusjonsforhandsvarsel::class))
        register(dependencies.create(VarsleRefusjonsforhandsvarsel::class))
        register<EventData.RefusjonskravForhandsvarselVarslet>("RefusjonskravForhandsvarselVarsletNoop") {
            EventHandledResult.Success()
        }
        register<EventData.RefusjonskravForhandsvarselBesvart>("RefusjonskravForhandsvarselBesvartNoop") {
            EventHandledResult.Success()
        }
        register(dependencies.create(ReturnerRefusjonsvurdering::class))
        register(dependencies.create(SkrivSaksloggForOebsBestillingStatus::class))
        register(dependencies.create(SkrivSaksloggForOebsFakturaStatus::class))
    }

    // Start event processing loop
    launch {
        eventManager.runProcessLoop()
    }
}