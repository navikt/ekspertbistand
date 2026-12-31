package no.nav.ekspertbistand.event

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.arena.TilsagnData
import no.nav.ekspertbistand.arena.TiltakssakEndret
import no.nav.ekspertbistand.arena.TiltaksgjennomforingEndret
import no.nav.ekspertbistand.event.domain.ArbeidsgiverVarselDomain
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak
import no.nav.ekspertbistand.event.domain.OebsBestillingStatusDomain
import no.nav.ekspertbistand.event.domain.OebsFakturaStatusDomain
import no.nav.ekspertbistand.event.domain.OebsKvitteringDomain
import no.nav.ekspertbistand.event.domain.RefusjonskravArsakDomain
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.event.domain.RefusjonsforhandsvarselDomain
import no.nav.ekspertbistand.event.domain.RefusjonsvedtaksbrevDomain
import no.nav.ekspertbistand.event.domain.ReturArsakDomain
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.domain.SoknadDomainV2
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.event.domain.VedleggDomain
import no.nav.ekspertbistand.event.domain.VedtakDomain
import no.nav.ekspertbistand.event.domain.VedtaksbrevDomain
import no.nav.ekspertbistand.event.domain.tilSaksstatus
import no.nav.ekspertbistand.event.handlers.arbeidsgiverVarsel
import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.Vilkar
import no.nav.ekspertbistand.saksbehandling.VilkarsvurderingRequest
import no.nav.ekspertbistand.event.domain.SoknadDomainV1
import no.nav.ekspertbistand.tilsagndata.concat
import java.util.UUID
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

object TestEventData {

    @OptIn(ExperimentalTime::class)
    val sakOppdatert by lazy {
        EventData.SakOppdatert(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            utfortAvRolle = AktorRolle.SAKSBEHANDLER,
            utfortAvIdent = "Z123456",
            notat = "Sak tildelt",
            tidspunkt = Instant.parse("2026-04-02T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravMottatt by lazy {
        EventData.RefusjonskravMottatt(
            refusjonskravId = UUID.randomUUID().toString(),
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            virksomhetsnummer = "987654321",
            innsendtAv = "01010112345",
            belop = 12000,
            innvilgetBelopKroner = 12000,
            vedlegg = listOf(VedleggDomain(UUID.randomUUID().toString(), "refusjonskrav.pdf", 1024)),
            tidspunkt = Instant.parse("2026-04-02T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravNyInnsendingKrevd by lazy {
        EventData.RefusjonskravNyInnsendingKrevd(
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            arsaker = listOf(RefusjonskravArsakDomain.DOKUMENT_IKKE_LESELIG),
            begrunnelse = "Vedleggene må være leselige.",
            vurdertAvIdent = "Z123456",
            vurdertAvNavn = "Sara Saksbehandler",
            tidspunkt = Instant.parse("2026-04-03T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravKontrollert by lazy {
        EventData.RefusjonskravKontrollert(
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            kontrollertAvIdent = "Z123456",
            kontrollertAvNavn = "Sara Saksbehandler",
            tidspunkt = Instant.parse("2026-04-03T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravSendtTilBeslutter by lazy {
        EventData.RefusjonskravSendtTilBeslutter(
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            utfall = RefusjonsutfallDomain.GODKJENN,
            kravBelop = 10_000,
            godkjentBelop = 10_000,
            innvilgetBelop = 20_000,
            begrunnelseArbeidsgiver = null,
            innstiltAvIdent = "Z123456",
            innstiltAvNavn = "Sara Saksbehandler",
            tidspunkt = Instant.parse("2026-04-04T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravTildeltBeslutter by lazy {
        EventData.RefusjonskravTildeltBeslutter(
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            beslutterIdent = "Z654321",
            beslutterNavn = "Bjørn Beslutter",
            tidspunkt = Instant.parse("2026-04-05T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravGodkjent by lazy {
        EventData.RefusjonskravGodkjent(
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            forelopigVurderingVersjon = 1,
            godkjentBelop = 10_000,
            utfall = RefusjonsutfallDomain.GODKJENN,
            fattetAvIdent = "Z654321",
            fattetAvNavn = "Bjørn Beslutter",
            tidspunkt = Instant.parse("2026-04-06T08:00:00Z"),
            brev = sampleRefusjonsvedtaksbrev(RefusjonsutfallDomain.GODKJENN),
            sak = sampleRefusjonsSakDomain,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonsvedtakLagret by lazy {
        EventData.RefusjonsvedtakLagret(
            refusjonsvedtakId = 1,
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            utfall = RefusjonsutfallDomain.GODKJENN,
            godkjentBelop = 10_000,
            innstiltAvIdent = "Z123456",
            innstiltAvNavn = "Siri Saksbehandler",
            innstiltTidspunkt = Instant.parse("2026-04-05T08:00:00Z"),
            fattetAvIdent = "Z654321",
            fattetAvNavn = "Bjørn Beslutter",
            tidspunkt = Instant.parse("2026-04-06T08:00:00Z"),
            brev = sampleRefusjonsvedtaksbrev(RefusjonsutfallDomain.GODKJENN),
            sak = sampleRefusjonsSakDomain,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravAvslatt by lazy {
        EventData.RefusjonskravAvslatt(
            refusjonskravMottatt.refusjonskravId, refusjonskravMottatt.sakId, sampleSoknad.id!!,
            1, "Z654321", "Beslutter", Instant.parse("2026-04-06T08:00:00Z"),
            sampleRefusjonsvedtaksbrev(RefusjonsutfallDomain.AVSLAA), sampleRefusjonsSakDomain,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonsavslagLagret by lazy {
        EventData.RefusjonsavslagLagret(
            refusjonsvedtakId = 2,
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            fattetAvIdent = "Z654321",
            fattetAvNavn = "Bjørn Beslutter",
            tidspunkt = Instant.parse("2026-04-06T08:00:00Z"),
            brev = sampleRefusjonsvedtaksbrev(RefusjonsutfallDomain.AVSLAA),
            sak = sampleRefusjonsSakDomain,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonsvedtaksbrevJournalfoert by lazy {
        EventData.RefusjonsvedtaksbrevJournalfoert(
            refusjonsvedtakId = 1,
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            brev = sampleRefusjonsvedtaksbrev(RefusjonsutfallDomain.GODKJENN),
            sak = sampleRefusjonsSakDomain,
            journalpostId = "jp-1",
            dokumentInfoId = "dok-1",
            tidspunkt = Instant.parse("2026-04-06T08:05:00Z"),
        )
    }

    val sampleRefusjonsSakDomain by lazy {
        sampleSakDomain.copy(sakId = refusjonskravMottatt.sakId, status = SakDomain.Status.INNVILGET)
    }

    fun sampleRefusjonsvedtaksbrev(utfall: RefusjonsutfallDomain) = RefusjonsvedtaksbrevDomain(
        utfall = utfall,
        dato = "6. april 2026",
        saksnummer = "2026/1000001",
        deltaker = RefusjonsvedtaksbrevDomain.Deltaker(sampleSoknad.ansatt.navn, sampleSoknad.ansatt.fnr),
        arbeidsgiver = RefusjonsvedtaksbrevDomain.Arbeidsgiver(
            sampleSoknad.virksomhet.virksomhetsnavn, sampleSoknad.virksomhet.virksomhetsnummer,
        ),
        ekspert = RefusjonsvedtaksbrevDomain.Ekspert(sampleSoknad.ekspert.navn, sampleSoknad.ekspert.virksomhet),
        tilsagnsdato = "2. april 2026",
        tiltaksperiode = RefusjonsvedtaksbrevDomain.Periode("1. april 2026", "30. juni 2026"),
        innvilgetBelop = "20\u00a0000",
        refusjonsfrist = "30. august 2026",
        kravBelop = "10\u00a0000",
        godkjentBelop = if (utfall == RefusjonsutfallDomain.AVSLAA) "0" else "10\u00a0000",
        begrunnelseArbeidsgiver = "Utgiftene oppfyller ikke vilkårene.".takeIf { utfall == RefusjonsutfallDomain.AVSLAA },
        saksbehandler = "Siri Saksbehandler",
    )

    @OptIn(ExperimentalTime::class)
    val refusjonskravForhandsvarselBestilt by lazy {
        EventData.RefusjonskravForhandsvarselBestilt(
            varselId = UUID.randomUUID().toString(),
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            brev = RefusjonsforhandsvarselDomain(
                brev = RefusjonsforhandsvarselDomain.Brev(
                    dato = "3. april 2026",
                    deltaker = RefusjonsforhandsvarselDomain.Deltaker(sampleSoknad.ansatt.navn),
                    arbeidsgiver = RefusjonsforhandsvarselDomain.Arbeidsgiver(
                        sampleSoknad.virksomhet.virksomhetsnavn, sampleSoknad.virksomhet.virksomhetsnummer,
                    ),
                    soknadssum = "500",
                    innvilgetBelop = null,
                    tiltaksperiode = null,
                    refusjonsfrist = null,
                    begrunnelse = "Utgiftene oppfyller ikke vilkårene.",
                    navEnhet = "Nav Test",
                    saksbehandler = "Saksbehandler",
                ),
                kravDato = "2. april 2026",
                svarfrist = "24. april 2026",
                svarfristDato = LocalDate(2026, 4, 24),
                malversjon = 1,
            ),
            adressebeskyttelse = SakDomain.Adressebeskyttelse.FORTROLIG,
            bestiltAvIdent = "Z123456",
            bestiltAvNavn = "Saksbehandler",
            tidspunkt = Instant.parse("2026-04-03T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravForhandsvarslet by lazy {
        val bestilt = refusjonskravForhandsvarselBestilt
        EventData.RefusjonskravForhandsvarslet(
            bestilt.varselId, bestilt.refusjonskravId, bestilt.sakId, bestilt.soknadId,
            bestilt.brev, bestilt.adressebeskyttelse, bestilt.tidspunkt,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravForhandsvarselJournalfoert by lazy {
        val sendt = refusjonskravForhandsvarslet
        EventData.RefusjonskravForhandsvarselJournalfoert(
            sendt.varselId, sendt.refusjonskravId, sendt.sakId, sendt.soknadId,
            sendt.brev, "1234", "9876", sendt.tidspunkt,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravForhandsvarselVarslet by lazy {
        val sendt = refusjonskravForhandsvarslet
        EventData.RefusjonskravForhandsvarselVarslet(
            sendt.varselId, sendt.refusjonskravId, sendt.sakId, sendt.soknadId, sendt.tidspunkt,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravForhandsvarselBesvart by lazy {
        val sendt = refusjonskravForhandsvarslet
        EventData.RefusjonskravForhandsvarselBesvart(
            sendt.varselId, UUID.randomUUID().toString(), sendt.refusjonskravId, sendt.sakId, sendt.soknadId,
            "Nye opplysninger", emptyList(), sendt.tidspunkt,
        )
    }

    @OptIn(ExperimentalTime::class)
    val refusjonskravReturnert by lazy {
        EventData.RefusjonskravReturnert(
            refusjonskravId = refusjonskravMottatt.refusjonskravId,
            sakId = refusjonskravMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            forelopigVurderingVersjon = 1,
            aarsaker = setOf(ReturArsakDomain.FEIL_FAKTA),
            forklaring = "Beløpet stemmer ikke med fakturaen.",
            returnertAvIdent = "Z654321",
            returnertAvNavn = "Bjørn Beslutter",
            tidspunkt = Instant.parse("2026-04-06T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sluttrapportMottatt by lazy {
        EventData.SluttrapportMottatt(
            sluttrapportId = UUID.randomUUID().toString(),
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            virksomhetsnummer = "987654321",
            innsendtAv = "01010112345",
            vedlegg = VedleggDomain(UUID.randomUUID().toString(), "sluttrapport.pdf", 2048),
            tidspunkt = Instant.parse("2026-04-02T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sluttrapportBekreftet by lazy {
        EventData.SluttrapportBekreftet(
            sluttrapportId = sluttrapportMottatt.sluttrapportId,
            sakId = sluttrapportMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            vurdertAvIdent = "Z123456",
            vurdertAvNavn = "Sara Saksbehandler",
            tidspunkt = Instant.parse("2026-04-03T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sluttrapportNyInnsendingKrevd by lazy {
        EventData.SluttrapportNyInnsendingKrevd(
            sluttrapportId = sluttrapportMottatt.sluttrapportId,
            sakId = sluttrapportMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            vurdertAvIdent = "Z123456",
            vurdertAvNavn = "Sara Saksbehandler",
            begrunnelse = "Vedlegget mangler signatur",
            tidspunkt = Instant.parse("2026-04-03T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val tiltaksgjennomforingAvsluttet by lazy {
        EventData.TiltaksgjennomforingAvsluttet(
            sakId = sluttrapportMottatt.sakId,
            soknadId = sampleSoknad.id!!,
            tiltaksperiodeFra = LocalDate(2026, 1, 1),
            tiltaksperiodeTil = LocalDate(2026, 6, 30),
            arsak = TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET,
            sluttrapportId = sluttrapportMottatt.sluttrapportId,
            tidspunkt = Instant.parse("2026-04-03T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val oebsKvittering by lazy {
        OebsKvitteringDomain(
            kafkaTopic = "team-mulighetsrommet.tiltaksokonomi.bestilling-status-v1",
            kafkaPartition = 0,
            kafkaOffset = 42,
            mottattTidspunkt = Instant.parse("2026-11-17T10:31:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val oebsBestillingStatusMottatt by lazy {
        EventData.OebsBestillingStatusMottatt(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            bestilling = OebsBestillingStatusDomain(
                bestillingsnummer = "E-2026/1000001-1",
                status = OebsBestillingStatusDomain.Status.AKTIV,
                statusSistOppdatert = Instant.parse("2026-11-17T10:30:28Z"),
                feilKode = null,
                feilMelding = null,
                kvittering = oebsKvittering,
            ),
        )
    }

    @OptIn(ExperimentalTime::class)
    val oebsFakturaStatusMottatt by lazy {
        EventData.OebsFakturaStatusMottatt(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            faktura = OebsFakturaStatusDomain(
                fakturanummer = "E-2026/1000001-1-1",
                bestillingsnummer = "E-2026/1000001-1",
                status = OebsFakturaStatusDomain.Status.FULLT_BETALT,
                statusSistOppdatert = Instant.parse("2026-11-17T10:30:28Z"),
                feilKode = null,
                feilMelding = null,
                kvittering = oebsKvittering,
            ),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sakTildeltSaksbehandler by lazy {
        EventData.SakTildeltSaksbehandler(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            saksbehandlerIdent = "Z123456",
            saksbehandlerNavn = "Tore Tang",
            tidspunkt = Instant.parse("2026-04-02T08:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sakTildeltBeslutter by lazy {
        EventData.SakTildeltBeslutter(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            beslutterIdent = "Z654321",
            beslutterNavn = "Berit Beslutter",
            tidspunkt = Instant.parse("2026-04-02T09:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sakFrigjort by lazy {
        EventData.SakFrigjort(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            saksbehandlerIdent = "Z123456",
            tidspunkt = Instant.parse("2026-04-02T08:30:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val saksnotatOpprettet by lazy {
        EventData.SaksnotatOpprettet(
            notatId = UUID.randomUUID().toString(),
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            tekst = "Ringte arbeidsgiver, venter på svar.",
            skrevetAvRolle = AktorRolle.SAKSBEHANDLER,
            skrevetAvIdent = "Z123456",
            skrevetAvNavn = "Sara Saksbehandler",
            tidspunkt = Instant.parse("2026-04-02T09:15:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val saksnotatEndret by lazy {
        EventData.SaksnotatEndret(
            notatId = UUID.randomUUID().toString(),
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            tekst = "Arbeidsgiver har svart.",
            endretAvRolle = AktorRolle.SAKSBEHANDLER,
            endretAvIdent = "Z123456",
            tidspunkt = Instant.parse("2026-04-02T09:20:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val saksnotatSlettet by lazy {
        EventData.SaksnotatSlettet(
            notatId = UUID.randomUUID().toString(),
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            slettetAvRolle = AktorRolle.BESLUTTER,
            slettetAvIdent = "Z654321",
            tidspunkt = Instant.parse("2026-04-02T09:25:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val vilkarsvurderingOppdatert by lazy {
        EventData.VilkarsvurderingOppdatert(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            vurdering = VilkarsvurderingRequest(
                vilkar = Vilkar.DELTAKER_HAR_ARBEIDSFORHOLD,
                godkjent = true,
                notat = "Bekreftet i Aa-registeret",
            ),
            vurdertAvIdent = "Z123456",
            tidspunkt = Instant.parse("2026-04-02T09:00:00Z"),
        )
    }


    @OptIn(ExperimentalTime::class)
    val forelopigVedtakSendtTilBeslutter by lazy {
        EventData.ForelopigVedtakSendtTilBeslutter(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            utfall = ForelopigUtfall.INNVILGE,
            innvilgetBelop = 12000,
            tiltaksperiodeFra = LocalDate(2026, 4, 1),
            tiltaksperiodeTil = LocalDate(2026, 6, 30),
            begrunnelseDeltaker = "Vilkårene er oppfylt",
            begrunnelseArbeidsgiver = null,
            innstiltAvIdent = "Z123456",
            tidspunkt = Instant.parse("2026-04-03T09:00:00Z"),
            kostnadssted = "0391",
        )
    }

    @OptIn(ExperimentalTime::class)
    val vedtakFattet by lazy {
        vedtakFattet(sakId = UUID.randomUUID().toString(), soknadId = sampleSoknad.id!!)
    }

    /** [EventData.VedtakFattet] med gyldige domain-felt. [utfall] gir også `utfall` på eventen. */
    @OptIn(ExperimentalTime::class)
    fun vedtakFattet(
        sakId: String,
        soknadId: String,
        utfall: VedtakDomain.Utfall = VedtakDomain.Utfall.INNVILGE,
        versjon: Int = 1,
        fattetAvIdent: String = "B123456",
        tidspunkt: Instant = Instant.parse("2026-04-04T09:00:00Z"),
        soknad: SoknadDomainV2 = sampleSoknadDomain.copy(id = soknadId),
        sak: SakDomain = sampleSakDomain.copy(sakId = sakId),
        vedtak: VedtakDomain = sampleVedtakDomain(utfall).copy(versjon = versjon),
    ) = EventData.VedtakFattet(
        sakId = sakId,
        soknadId = soknadId,
        forelopigVedtakVersjon = versjon,
        utfall = utfall.tilSaksstatus(),
        fattetAvIdent = fattetAvIdent,
        fattetAvNavn = "Beslutter Navn",
        tidspunkt = tidspunkt,
        soknad = soknad,
        sak = sak,
        vedtak = vedtak,
    )

    @OptIn(ExperimentalTime::class)
    val vedtakLagret by lazy { vedtakFattet.tilVedtakLagret(vedtakId = 1L) }

    @OptIn(ExperimentalTime::class)
    val soknadAvsluttetUtenVedtak by lazy {
        soknadAvsluttetUtenVedtak(sakId = UUID.randomUUID().toString(), soknadId = sampleSoknad.id!!)
    }

    /** [EventData.SoknadAvsluttetUtenVedtak] med gyldige domain-felt. [sak] har statusen før avslutningen uten vedtak. */
    @OptIn(ExperimentalTime::class)
    fun soknadAvsluttetUtenVedtak(
        sakId: String,
        soknadId: String,
        arsak: SoknadAvsluttetUtenVedtak.Arsak = SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET,
        avsluttetAvIdent: String = "Z123456",
        tidspunkt: Instant = Instant.parse("2026-04-04T09:00:00Z"),
        soknad: SoknadDomainV2 = sampleSoknadDomain.copy(id = soknadId),
        sak: SakDomain = sampleSakDomain.copy(sakId = sakId, status = SakDomain.Status.UNDER_BEHANDLING),
    ) = EventData.SoknadAvsluttetUtenVedtak(
        sakId = sakId,
        soknadId = soknadId,
        arsak = arsak,
        tekstDeltaker = "Tekst til deltaker",
        tekstArbeidsgiver = "Tekst til arbeidsgiver",
        avsluttetAvIdent = avsluttetAvIdent,
        avsluttetAvNavn = "Saksbehandler Navn",
        tidspunkt = tidspunkt,
        soknad = soknad,
        sak = sak,
    )

    @OptIn(ExperimentalTime::class)
    val soknadAvsluttetUtenVedtakLagret by lazy {
        soknadAvsluttetUtenVedtak.let {
            EventData.SoknadAvsluttetUtenVedtakLagret(
                sakId = it.sakId,
                soknadId = it.soknadId,
                arsak = it.arsak,
                tekstDeltaker = it.tekstDeltaker,
                tekstArbeidsgiver = it.tekstArbeidsgiver,
                avsluttetAvIdent = it.avsluttetAvIdent,
                avsluttetAvNavn = it.avsluttetAvNavn,
                tidspunkt = it.tidspunkt,
                soknad = it.soknad.copy(status = SoknadDomainV2.Status.trukket),
                sak = it.sak.copy(status = SakDomain.Status.SOKNAD_TRUKKET),
            )
        }
    }

    @OptIn(ExperimentalTime::class)
    val avsluttUtenVedtakBrevDeltakerJournalfoert by lazy {
        EventData.AvsluttUtenVedtakBrevDeltakerJournalfoert(
            sakId = soknadAvsluttetUtenVedtakLagret.sakId,
            soknadId = soknadAvsluttetUtenVedtakLagret.soknadId,
            arsak = soknadAvsluttetUtenVedtakLagret.arsak,
            journalpostId = "jp-avsluttet-deltaker-1",
            dokumentInfoId = "dok-avsluttet-deltaker-1",
            tidspunkt = Instant.parse("2026-04-04T09:05:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val avsluttUtenVedtakBrevDeltakerDistribuert by lazy {
        EventData.AvsluttUtenVedtakBrevDeltakerDistribuert(
            sakId = avsluttUtenVedtakBrevDeltakerJournalfoert.sakId,
            soknadId = avsluttUtenVedtakBrevDeltakerJournalfoert.soknadId,
            journalpostId = avsluttUtenVedtakBrevDeltakerJournalfoert.journalpostId,
            bestillingsId = "bestilling-avsluttet-1",
            tidspunkt = Instant.parse("2026-04-04T09:06:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val avsluttUtenVedtakBrevArbeidsgiverJournalfoert by lazy {
        EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert(
            sakId = soknadAvsluttetUtenVedtakLagret.sakId,
            soknadId = soknadAvsluttetUtenVedtakLagret.soknadId,
            arsak = soknadAvsluttetUtenVedtakLagret.arsak,
            virksomhetsnummer = soknadAvsluttetUtenVedtakLagret.soknad.virksomhet.virksomhetsnummer,
            virksomhetsnavn = soknadAvsluttetUtenVedtakLagret.soknad.virksomhet.virksomhetsnavn,
            journalpostId = "jp-avsluttet-arbeidsgiver-1",
            dokumentInfoId = "dok-avsluttet-arbeidsgiver-1",
            tidspunkt = Instant.parse("2026-04-04T09:05:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val arbeidsgiverVarsletSoknadAvsluttet by lazy {
        EventData.ArbeidsgiverVarsletSoknadAvsluttet(
            sakId = avsluttUtenVedtakBrevArbeidsgiverJournalfoert.sakId,
            soknadId = avsluttUtenVedtakBrevArbeidsgiverJournalfoert.soknadId,
            arsak = avsluttUtenVedtakBrevArbeidsgiverJournalfoert.arsak,
            journalpostId = avsluttUtenVedtakBrevArbeidsgiverJournalfoert.journalpostId,
            varsel = arbeidsgiverVarsel(avsluttUtenVedtakBrevArbeidsgiverJournalfoert),
            tidspunkt = Instant.parse("2026-04-04T09:06:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val vedtaksbrevArbeidsgiverJournalfoert by lazy {
        EventData.VedtaksbrevArbeidsgiverJournalfoert(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            utfall = VedtakDomain.Utfall.INNVILGE,
            virksomhetsnummer = "987654321",
            virksomhetsnavn = "Testbedrift AS",
            vedtaksbrev = VedtaksbrevDomain(
                dato = "4. april 2026",
                saksnummer = "2026/1000001",
                deltaker = VedtaksbrevDomain.Deltaker(navn = "Ansatt Navn", fnr = "12345678910"),
                arbeidsgiver = VedtaksbrevDomain.Arbeidsgiver(navn = "Testbedrift AS", orgnr = "987654321"),
                ekspert = VedtaksbrevDomain.Ekspert(navn = "Ekspert Navn", virksomhet = "Ekspertfirma AS"),
                soknadssum = "9\u00A0000",
                innvilgetBelop = "9\u00A0000",
                tiltaksperiode = VedtaksbrevDomain.Periode(fra = "1. april 2026", til = "30. juni 2026"),
                refusjonsfrist = "30. august 2026",
                begrunnelse = null,
                navEnhet = "Nav arbeidslivssenter Oslo",
                saksbehandler = "Tore Tang",
            ),
            adressebeskyttelse = null,
            journalpostId = "123",
            dokumentInfoId = "456",
            tidspunkt = Instant.parse("2026-04-04T09:05:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val vedtaksbrevDeltakerJournalfoert by lazy {
        EventData.VedtaksbrevDeltakerJournalfoert(
            sakId = vedtaksbrevArbeidsgiverJournalfoert.sakId,
            soknadId = sampleSoknad.id!!,
            utfall = VedtakDomain.Utfall.INNVILGE,
            vedtaksbrev = vedtaksbrevArbeidsgiverJournalfoert.vedtaksbrev.copy(begrunnelse = "Vilkårene er oppfylt"),
            journalpostId = "124",
            dokumentInfoId = "457",
            tidspunkt = Instant.parse("2026-04-04T09:05:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val vedtaksbrevDeltakerDistribuert by lazy {
        EventData.VedtaksbrevDeltakerDistribuert(
            sakId = vedtaksbrevDeltakerJournalfoert.sakId,
            soknadId = sampleSoknad.id!!,
            journalpostId = vedtaksbrevDeltakerJournalfoert.journalpostId,
            bestillingsId = "bestilling-vedtak-1",
            tidspunkt = Instant.parse("2026-04-04T09:06:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val arbeidsgiverVarsletVedtakFattet by lazy {
        EventData.ArbeidsgiverVarsletVedtakFattet(
            sakId = vedtaksbrevArbeidsgiverJournalfoert.sakId,
            soknadId = sampleSoknad.id!!,
            utfall = VedtakDomain.Utfall.INNVILGE,
            journalpostId = vedtaksbrevArbeidsgiverJournalfoert.journalpostId,
            varsel = arbeidsgiverVarsel(vedtaksbrevArbeidsgiverJournalfoert),
            tidspunkt = Instant.parse("2026-04-04T09:06:00Z"),
        )
    }

    private val sampleEksterntVarsel by lazy {
        ArbeidsgiverVarselDomain.EksterntVarsel(
            epostTittel = "Nav – angående søknad om ekspertbistand",
            epostHtmlBody = "${sampleSoknadDomain.virksomhet.virksomhetsnavn} har fått svar på en søknad om ekspertbistand. Logg inn på Min side – arbeidsgiver på Nav sine sider for å se det.",
            smsTekst = "${sampleSoknadDomain.virksomhet.virksomhetsnavn} har fått svar på en søknad om ekspertbistand. Logg inn på Min side – arbeidsgiver på Nav sine sider for å se det.",
            sendevindu = ArbeidsgiverVarselDomain.Sendevindu.NKS_AAPNINGSTID,
        )
    }

    @OptIn(ExperimentalTime::class)
    val arbeidsgiverVarsletSoknadMottatt by lazy {
        EventData.ArbeidsgiverVarsletSoknadMottatt(
            soknadId = sampleSoknad.id!!,
            varsel = ArbeidsgiverVarselDomain(
                merkelapp = "Ekspertbistand",
                mottaker = ArbeidsgiverVarselDomain.Mottaker(altinnRessursId = "nav_tiltak_ekspertbistand"),
                virksomhetsnummer = sampleSoknadDomain.virksomhet.virksomhetsnummer,
                grupperingsid = sampleSoknadDomain.id,
                sak = ArbeidsgiverVarselDomain.Sak(
                    tittel = "Ekspertbistand ${sampleSoknadDomain.ansatt.navn} f. 01.01.01",
                    lenke = "https://arbeidsgiver.nav.no/ekspertbistand/skjema/${sampleSoknadDomain.id}/kvittering",
                ),
                beskjed = ArbeidsgiverVarselDomain.Beskjed(
                    eksternId = "${sampleSoknadDomain.id}-soknad-mottatt",
                    tekst = "Nav har mottatt deres søknad om ekspertbistand.",
                    lenke = "https://arbeidsgiver.nav.no/ekspertbistand/skjema/${sampleSoknadDomain.id}/kvittering",
                    eksterntVarsel = null,
                ),
                saksstatus = null,
            ),
            tidspunkt = Instant.parse("2026-04-01T09:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val arbeidsgiverVarsletSoknadGodkjent by lazy {
        EventData.ArbeidsgiverVarsletSoknadGodkjent(
            soknadId = sampleSoknad.id!!,
            tilsagnNummer = sampleTilsagnData.tilsagnNummer.concat(),
            varsel = ArbeidsgiverVarselDomain(
                merkelapp = "Ekspertbistand",
                mottaker = ArbeidsgiverVarselDomain.Mottaker(altinnRessursId = "nav_tiltak_ekspertbistand"),
                virksomhetsnummer = sampleSoknadDomain.virksomhet.virksomhetsnummer,
                grupperingsid = sampleSoknadDomain.id,
                sak = null,
                beskjed = ArbeidsgiverVarselDomain.Beskjed(
                    eksternId = "${sampleSoknadDomain.id}-godkjent-${sampleTilsagnData.tilsagnNummer.concat()}",
                    tekst = "Søknaden er godkjent og ekspertbistand kan nå tas i bruk.",
                    lenke = "https://arbeidsgiver.nav.no/ekspertbistand/skjema/${sampleSoknadDomain.id}/kvittering",
                    eksterntVarsel = sampleEksterntVarsel,
                ),
                saksstatus = ArbeidsgiverVarselDomain.Saksstatus(
                    status = ArbeidsgiverVarselDomain.Status.FERDIG,
                    statusTekst = "Søknad godkjent",
                    nyLenkeTilSak = null,
                ),
            ),
            tidspunkt = Instant.parse("2026-04-02T09:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val arbeidsgiverVarsletSoknadAvlyst by lazy {
        EventData.ArbeidsgiverVarsletSoknadAvlyst(
            soknadId = sampleSoknad.id!!,
            varsel = ArbeidsgiverVarselDomain(
                merkelapp = "Ekspertbistand",
                mottaker = ArbeidsgiverVarselDomain.Mottaker(altinnRessursId = "nav_tiltak_ekspertbistand"),
                virksomhetsnummer = sampleSoknadDomain.virksomhet.virksomhetsnummer,
                grupperingsid = sampleSoknadDomain.id,
                sak = null,
                beskjed = ArbeidsgiverVarselDomain.Beskjed(
                    eksternId = "${sampleSoknadDomain.id}-soknad-avlyst",
                    tekst = "Søknaden om ekspertbistand trukket eller avslått.",
                    lenke = "https://arbeidsgiver.nav.no/ekspertbistand/skjema/${sampleSoknadDomain.id}/kvittering",
                    eksterntVarsel = sampleEksterntVarsel,
                ),
                saksstatus = ArbeidsgiverVarselDomain.Saksstatus(
                    status = ArbeidsgiverVarselDomain.Status.FERDIG,
                    statusTekst = "Søknad trukket eller avslått",
                    nyLenkeTilSak = null,
                ),
            ),
            tidspunkt = Instant.parse("2026-04-03T09:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val vedtaksbrevVist by lazy {
        EventData.VedtaksbrevVist(
            sakId = vedtaksbrevArbeidsgiverJournalfoert.sakId,
            soknadId = sampleSoknad.id!!,
            utfall = VedtakDomain.Utfall.INNVILGE,
            virksomhetsnummer = "987654321",
            vistTil = "42",
            tidspunkt = Instant.parse("2026-04-05T10:00:00Z"),
        )
    }

    @OptIn(ExperimentalTime::class)
    val sampleSoknadDomain = SoknadDomainV2(
        id = "00000000-0000-4000-8000-000000000001",
        virksomhet = SoknadDomainV2.Virksomhet(
            virksomhetsnummer = "987654321",
            virksomhetsnavn = "Testbedrift AS",
            kontaktperson = SoknadDomainV2.Kontaktperson("Kontakt Person", "kontakt@testbedrift.no", "12345678"),
            beliggenhetsadresse = "Testveien 1, 0557 Oslo",
        ),
        ansatt = SoknadDomainV2.Ansatt(fnr = "01010112345", navn = "Ansatt Navn"),
        ekspert = SoknadDomainV2.Ekspert(
            navn = "Ekspert Navn",
            virksomhet = "Ekspertselskap",
            virksomhetNavn = "Ekspertselskap AS",
            virksomhetOrgnr = "912345678",
            godkjentUtdanningEllerAutorisasjon = listOf("Ergoterapeut"),
            relevantKompetanse = listOf("Ergonomi"),
        ),
        behovForBistand = SoknadDomainV2.BehovForBistand(
            begrunnelse = "Behov begrunnelse",
            behov = "Behov",
            estimertKostnad = "9000",
            timer = "12",
            tilrettelegging = "Tilrettelegging tekst",
            startdato = LocalDate(2026, 4, 1),
        ),
        nav = SoknadDomainV2.Nav(kontaktperson = "Veileder Navn"),
        opprettetAv = "42",
        opprettetTidspunkt = Instant.parse("2026-03-01T09:00:00Z"),
        status = SoknadDomainV2.Status.innsendt,
    )

    @OptIn(ExperimentalTime::class)
    val sampleSakDomain = SakDomain(
        sakId = "00000000-0000-4000-8000-0000000000aa",
        saksnummer = "2026/1000001",
        status = SakDomain.Status.TIL_BESLUTNING,
        kildeTilBehandling = SakDomain.KildeTilBehandling.EKSPERTBISTAND,
        behandlendeEnhet = "0315",
        behandlendeEnhetNavn = "Nav arbeidslivssenter Oslo",
        saksbehandlerIdent = "Z123456",
        saksbehandlerNavn = "Tore Tang",
        beslutterIdent = "B123456",
        beslutterNavn = "Beslutter Navn",
        adressebeskyttelse = null,
        skjermet = false,
        vilkarsvurderinger = listOf(
            SakDomain.Vilkarsvurdering(
                vilkar = SakDomain.Vilkarsvurdering.Vilkar.DELTAKER_HAR_ARBEIDSFORHOLD,
                godkjent = true,
                notat = null,
                vurdertAvIdent = "Z123456",
                vurdertTidspunkt = Instant.parse("2026-04-02T09:00:00Z"),
            ),
        ),
    )

    @OptIn(ExperimentalTime::class)
    fun sampleVedtakDomain(utfall: VedtakDomain.Utfall = VedtakDomain.Utfall.INNVILGE): VedtakDomain {
        val innvilget = utfall != VedtakDomain.Utfall.AVSLAA
        return VedtakDomain(
            versjon = 1,
            utfall = utfall,
            innvilgetBelop = 6000.takeIf { utfall == VedtakDomain.Utfall.INNVILGE_REDUSERT },
            tiltaksperiodeFra = LocalDate(2026, 4, 1).takeIf { innvilget },
            tiltaksperiodeTil = LocalDate(2026, 6, 30).takeIf { innvilget },
            begrunnelseDeltaker = "Begrunnelse til deltaker",
            begrunnelseArbeidsgiver = "Begrunnelse til arbeidsgiver".takeIf { utfall != VedtakDomain.Utfall.INNVILGE },
            innstiltAvIdent = "Z123456",
            sendtTidspunkt = Instant.parse("2026-04-03T09:00:00Z"),
            kostnadssted = "0391".takeIf { innvilget },
        )
    }

    @OptIn(ExperimentalTime::class)
    val forelopigVedtakReturnert by lazy {
        EventData.ForelopigVedtakReturnert(
            sakId = UUID.randomUUID().toString(),
            soknadId = sampleSoknad.id!!,
            forelopigVedtakVersjon = 1,
            aarsaker = setOf(ReturArsak.FEIL_FAKTA),
            forklaring = "Sjekk perioden",
            returnertAvIdent = "B123456",
            returnertAvNavn = "Beslutter Navn",
            tidspunkt = Instant.parse("2026-04-04T09:00:00Z"),
        )
    }

    val sampleSoknad = SoknadDomainV1(
        id = UUID.randomUUID().toString(),
        virksomhet = SoknadDomainV1.Virksomhet(
            virksomhetsnummer = "987654321",
            virksomhetsnavn = "Testbedrift AS",
            kontaktperson = SoknadDomainV1.Kontaktperson(
                navn = "Kontakt Person",
                epost = "kontakt@testbedrift.no",
                telefonnummer = "12345678",
            )
        ),
        ansatt = SoknadDomainV1.Ansatt(
            fnr = "01010112345",
            navn = "Ansatt Navn",
        ),
        ekspert = SoknadDomainV1.Ekspert(
            navn = "Ekspert Navn",
            virksomhet = "Ekspertselskap",
            kompetanse = "Ekspertise",
        ),
        behovForBistand = SoknadDomainV1.BehovForBistand(
            begrunnelse = "Behov begrunnelse",
            behov = "Behov",
            estimertKostnad = "9000",
            timer = "12",
            tilrettelegging = "Tilrettelegging tekst",
            startdato = LocalDate(2024, 12, 1),
        ),
        nav = SoknadDomainV1.Nav(
            kontaktperson = "Veileder Navn"
        ),
        status = SoknadDomainV1.Status.innsendt,
    )

    val sampleTilsagnData = TilsagnData(
        tilsagnNummer = TilsagnData.TilsagnNummer(
            aar = 1337,
            loepenrSak = 42,
            loepenrTilsagn = 43,
        ),
        tilsagnDato = "01.01.2021",
        periode = TilsagnData.Periode(
            fraDato = "01.01.2021",
            tilDato = "01.02.2021"
        ),
        tiltakKode = "42",
        tiltakNavn = "Ekspertbistand",
        administrasjonKode = "etellerannet",
        refusjonfristDato = "10.01.2021",
        tiltakArrangor = TilsagnData.TiltakArrangor(
            arbgiverNavn = "Arrangøren",
            landKode = "1337",
            postAdresse = "et sted",
            postNummer = "1337",
            postSted = "hos naboen",
            orgNummerMorselskap = 7331,
            orgNummer = 1337,
            kontoNummer = "1234.12.12345",
            maalform = "norsk"
        ),
        totaltTilskuddbelop = 24000,
        valutaKode = "NOK",
        tilskuddListe = listOf(
            TilsagnData.Tilskudd(
                tilskuddType = "ekspertbistand",
                tilskuddBelop = 24000,
                visTilskuddProsent = false,
                tilskuddProsent = null
            )
        ),
        deltaker = TilsagnData.Deltaker(
            fodselsnr = "42",
            fornavn = "navn",
            etternavn = "navnesen",
            landKode = "NO",
            postAdresse = "et sted",
            postNummer = "1234",
            postSted = "hos den andre naboen",
        ),
        antallDeltakere = 1,
        antallTimeverk = 100,
        navEnhet = TilsagnData.NavEnhet(
            navKontorNavn = "kontor1",
            navKontor = "Kontor1",
            postAdresse = "hos den tredje",
            postNummer = "1234",
            postSted = "hos den tredje",
            telefon = "12341234",
            faks = null
        ),
        beslutter = TilsagnData.Person(
            fornavn = "Ole",
            etternavn = "Brum",
        ),
        saksbehandler = TilsagnData.Person(
            fornavn = "Nasse",
            etternavn = "Nøff",
        ),
        kommentar = "testdata"
    )

    val sampleTiltaksgjennomforingEndret = TiltaksgjennomforingEndret(
        tiltaksgjennomfoeringId = 1,
        tiltakKode = "EKSPEBIST",
        tiltakStatusKode = TiltaksgjennomforingEndret.TiltakStatusKode.AVLYST,
    )

    val sampleTiltakssakEndret = TiltakssakEndret(
        sakId = 13769058,
        sakskode = "TILT",
        aar = 2026,
        lopenrsak = 202,
        sakstatuskode = TiltakssakEndret.Sakstatuskode.AKTIV,
        brukeridAnsvarlig = "K123456",
        aetatenhetAnsvarlig = "1899",
    )

    val soknadInnsendt = EventData.SoknadInnsendt(
        soknad = sampleSoknad
    )

    val innsendtSoknadJournalfoert = EventData.InnsendtSoknadJournalfoert(
        soknad = sampleSoknad,
        dokumentId = 123456,
        journaldpostId = 654321,
        behandlendeEnhetId = "9876",
    )

    val soknadKopiDeltakerJournalfoert = EventData.SoknadKopiDeltakerJournalfoert(
        soknad = sampleSoknad,
        journalpostId = 654322,
    )

    val soknadKopiDeltakerDistribuert = EventData.SoknadKopiDeltakerDistribuert(
        soknad = sampleSoknad,
        journalpostId = 654322,
        bestillingsId = "bestilling-1",
    )

    /**
     * Ett eksempel per [EventData]-subklasse, brukt av modelltestene til å verifisere at
     * `aggregateRootId` er implementert og gir riktig verdi for hver type.
     */
    val allEventSamples: List<EventData> = listOf(
        soknadInnsendt,
        innsendtSoknadJournalfoert,
        soknadKopiDeltakerJournalfoert,
        soknadKopiDeltakerDistribuert,
        EventData.SakOpprettet(
            sakId = "11111111-1111-1111-1111-111111111111",
            saksnummer = "2026/1000001",
            soknad = sampleSoknad,
            adressebeskyttelse = Adressebeskyttelse.FORTROLIG,
            skjermet = true,
        ),
        EventData.TiltaksgjennomforingOpprettet(
            soknad = sampleSoknad,
            saksnummer = "2026202",
            tiltaksgjennomfoeringId = 1,
        ),
        EventData.TilskuddsbrevMottatt(
            soknad = sampleSoknad,
            tilsagnbrevId = 1,
            tilsagnData = sampleTilsagnData,
        ),
        EventData.TilskuddsbrevMottattKildeAltinn(
            tilsagnbrevId = 1,
            tilsagnData = sampleTilsagnData,
        ),
        EventData.TilskuddsbrevJournalfoert(
            soknad = sampleSoknad,
            dokumentId = 1,
            journaldpostId = 2,
            tilsagnData = sampleTilsagnData,
        ),
        EventData.TilskuddsbrevJournalfoertKildeAltinn(
            dokumentId = 1,
            journaldpostId = 2,
            tilsagnData = sampleTilsagnData,
        ),
        EventData.SoknadAvlystIArena(
            soknad = sampleSoknad,
            tiltaksgjennomforingEndret = sampleTiltaksgjennomforingEndret,
        ),
        EventData.SaksbehandlingStartetIArena(
            soknad = sampleSoknad,
            tiltakssakEndret = sampleTiltakssakEndret,
        ),
        EventData.TilsagnsdataLagret(
            soknad = sampleSoknad,
            tilsagnData = sampleTilsagnData,
        ),
        EventData.TilskuddsbrevVist(
            tilsagnNummer = "1337:42:43",
            soknad = sampleSoknad,
        ),
        EventData.TilskuddsbrevVist(
            tilsagnNummer = "1337:42:43",
            soknad = null,
        ),
        sakOppdatert,
        refusjonskravMottatt,
        refusjonskravNyInnsendingKrevd,
        refusjonskravKontrollert,
        refusjonskravSendtTilBeslutter,
        refusjonskravTildeltBeslutter,
        refusjonskravGodkjent,
        refusjonsvedtakLagret,
        refusjonskravAvslatt,
        refusjonsavslagLagret,
        refusjonsvedtaksbrevJournalfoert,
        refusjonskravForhandsvarselBestilt,
        refusjonskravForhandsvarslet,
        refusjonskravForhandsvarselJournalfoert,
        refusjonskravForhandsvarselVarslet,
        refusjonskravForhandsvarselBesvart,
        refusjonskravReturnert,
        sluttrapportMottatt,
        sluttrapportBekreftet,
        sluttrapportNyInnsendingKrevd,
        tiltaksgjennomforingAvsluttet,
        sakTildeltSaksbehandler,
        sakFrigjort,
        saksnotatOpprettet,
        saksnotatEndret,
        saksnotatSlettet,
        sakTildeltBeslutter,
        vilkarsvurderingOppdatert,
        forelopigVedtakSendtTilBeslutter,
        vedtakFattet,
        vedtakLagret,
        forelopigVedtakReturnert,
        soknadAvsluttetUtenVedtak,
        soknadAvsluttetUtenVedtakLagret,
        avsluttUtenVedtakBrevDeltakerJournalfoert,
        avsluttUtenVedtakBrevDeltakerDistribuert,
        avsluttUtenVedtakBrevArbeidsgiverJournalfoert,
        arbeidsgiverVarsletSoknadAvsluttet,
        vedtaksbrevArbeidsgiverJournalfoert,
        vedtaksbrevDeltakerJournalfoert,
        vedtaksbrevDeltakerDistribuert,
        arbeidsgiverVarsletVedtakFattet,
        arbeidsgiverVarsletSoknadMottatt,
        arbeidsgiverVarsletSoknadGodkjent,
        arbeidsgiverVarsletSoknadAvlyst,
        vedtaksbrevVist,
        oebsBestillingStatusMottatt,
        oebsFakturaStatusMottatt,
    )
}

/** [EventData.VedtakLagret] med de samme feltene som [this] og [vedtakId], slik `FattVedtak` publiserer den. */
fun EventData.VedtakFattet.tilVedtakLagret(vedtakId: Long) = EventData.VedtakLagret(
    vedtakId = vedtakId,
    sakId = sakId,
    soknadId = soknadId,
    forelopigVedtakVersjon = forelopigVedtakVersjon,
    utfall = utfall,
    fattetAvIdent = fattetAvIdent,
    fattetAvNavn = fattetAvNavn,
    tidspunkt = tidspunkt,
    soknad = soknad,
    sak = sak,
    vedtak = vedtak,
)
