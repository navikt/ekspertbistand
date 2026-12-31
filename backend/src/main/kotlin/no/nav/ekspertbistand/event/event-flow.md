# Event-flyt

<!-- GENERERT FIL – ikke rediger manuelt. -->
<!-- Oppdater ved å kjøre main i backend/src/test/kotlin/no/nav/ekspertbistand/executables/EventFlowDiagram.kt -->

Generert ved statisk analyse av `src/main/kotlin` (se `executables/EventFlowDiagram.kt`).

- **Kilde** (oransje parallellogram): kode utenfor event-systemet som publiserer events (API, Kafka-konsumenter).
- **Event** (blå, avrundet): `EventData`-type. Rød betyr at eventen mangler publiserer eller konsument.
- **Handler** (mørkt rektangel): `EventHandler` som konsumerer én event-type og kan publisere nye.
- **Projeksjon** (grønn, stiplet): `EventLogProjectionBuilder` som leser fra event-loggen.

```mermaid
flowchart TD
    classDef source fill:#ff9100,stroke:#7a3d00,stroke-width:2px,color:#000,font-weight:bold
    classDef event fill:#0067c5,stroke:#002d5a,stroke-width:2px,color:#fff,font-weight:bold
    classDef handler fill:#262626,stroke:#000,stroke-width:2px,color:#fff
    classDef projection fill:#06893a,stroke:#00341a,stroke-width:2px,stroke-dasharray: 5 3,color:#fff
    classDef orphan fill:#c30000,stroke:#5c0000,stroke-width:3px,color:#fff,font-weight:bold

    s_ArenaTilsagnsbrevProcessor[/"ArenaTilsagnsbrevProcessor"/]:::source
    s_ArenaTiltaksgjennomforingEndretProcessor[/"ArenaTiltaksgjennomforingEndretProcessor"/]:::source
    s_ArenaTiltakssakEndretProcessor[/"ArenaTiltakssakEndretProcessor"/]:::source
    s_AvsluttTiltaksgjennomforing[/"AvsluttTiltaksgjennomforing"/]:::source
    s_AvsluttUtenVedtakApi[/"AvsluttUtenVedtakApi"/]:::source
    s_BeslutterApi[/"BeslutterApi"/]:::source
    s_ForelopigVedtakApi[/"ForelopigVedtakApi"/]:::source
    s_RefusjonBeslutterApi[/"RefusjonBeslutterApi"/]:::source
    s_RefusjonDb[/"RefusjonDb"/]:::source
    s_RefusjonsforhandsvarselDb[/"RefusjonsforhandsvarselDb"/]:::source
    s_RefusjonskravVurderingApi[/"RefusjonskravVurderingApi"/]:::source
    s_RefusjonsvedtaksbrevKilde[/"RefusjonsvedtaksbrevKilde"/]:::source
    s_SakApi[/"SakApi"/]:::source
    s_SaksnotatApi[/"SaksnotatApi"/]:::source
    s_SluttrapportVurderingApi[/"SluttrapportVurderingApi"/]:::source
    s_SoknadApi[/"SoknadApi"/]:::source
    s_TilsagnDataApi[/"TilsagnDataApi"/]:::source
    s_TiltaksokonomiConsumer[/"TiltaksokonomiConsumer"/]:::source
    s_VedleggDb[/"VedleggDb"/]:::source
    s_VedtaksbrevApi[/"VedtaksbrevApi"/]:::source
    s_VilkarsvurderingApi[/"VilkarsvurderingApi"/]:::source
    e_ArbeidsgiverVarsletSoknadAvlyst(["ArbeidsgiverVarsletSoknadAvlyst"]):::event
    e_ArbeidsgiverVarsletSoknadAvsluttet(["ArbeidsgiverVarsletSoknadAvsluttet"]):::event
    e_ArbeidsgiverVarsletSoknadGodkjent(["ArbeidsgiverVarsletSoknadGodkjent"]):::event
    e_ArbeidsgiverVarsletSoknadMottatt(["ArbeidsgiverVarsletSoknadMottatt"]):::event
    e_ArbeidsgiverVarsletVedtakFattet(["ArbeidsgiverVarsletVedtakFattet"]):::event
    e_AvsluttUtenVedtakBrevArbeidsgiverJournalfoert(["AvsluttUtenVedtakBrevArbeidsgiverJournalfoert"]):::event
    e_AvsluttUtenVedtakBrevDeltakerDistribuert(["AvsluttUtenVedtakBrevDeltakerDistribuert"]):::event
    e_AvsluttUtenVedtakBrevDeltakerJournalfoert(["AvsluttUtenVedtakBrevDeltakerJournalfoert"]):::event
    e_ForelopigVedtakReturnert(["ForelopigVedtakReturnert"]):::event
    e_ForelopigVedtakSendtTilBeslutter(["ForelopigVedtakSendtTilBeslutter"]):::event
    e_InnsendtSoknadJournalfoert(["InnsendtSoknadJournalfoert"]):::event
    e_OebsBestillingStatusMottatt(["OebsBestillingStatusMottatt"]):::event
    e_OebsFakturaStatusMottatt(["OebsFakturaStatusMottatt"]):::event
    e_RefusjonsavslagLagret(["RefusjonsavslagLagret"]):::event
    e_RefusjonskravAvslatt(["RefusjonskravAvslatt"]):::event
    e_RefusjonskravForhandsvarselBestilt(["RefusjonskravForhandsvarselBestilt"]):::event
    e_RefusjonskravForhandsvarselBesvart(["RefusjonskravForhandsvarselBesvart"]):::event
    e_RefusjonskravForhandsvarselJournalfoert(["RefusjonskravForhandsvarselJournalfoert"]):::event
    e_RefusjonskravForhandsvarselVarslet(["RefusjonskravForhandsvarselVarslet"]):::event
    e_RefusjonskravForhandsvarslet(["RefusjonskravForhandsvarslet"]):::event
    e_RefusjonskravGodkjent(["RefusjonskravGodkjent"]):::event
    e_RefusjonskravKontrollert(["RefusjonskravKontrollert"]):::event
    e_RefusjonskravMottatt(["RefusjonskravMottatt"]):::event
    e_RefusjonskravNyInnsendingKrevd(["RefusjonskravNyInnsendingKrevd"]):::event
    e_RefusjonskravReturnert(["RefusjonskravReturnert"]):::event
    e_RefusjonskravSendtTilBeslutter(["RefusjonskravSendtTilBeslutter"]):::event
    e_RefusjonskravTildeltBeslutter(["RefusjonskravTildeltBeslutter"]):::event
    e_RefusjonsvedtakLagret(["RefusjonsvedtakLagret"]):::event
    e_RefusjonsvedtaksbrevJournalfoert(["RefusjonsvedtaksbrevJournalfoert"]):::event
    e_SakFrigjort(["SakFrigjort"]):::event
    e_SakOppdatert(["SakOppdatert"]):::event
    e_SakOpprettet(["SakOpprettet"]):::event
    e_SakTildeltBeslutter(["SakTildeltBeslutter"]):::event
    e_SakTildeltSaksbehandler(["SakTildeltSaksbehandler"]):::event
    e_SaksbehandlingStartetIArena(["SaksbehandlingStartetIArena"]):::event
    e_SaksnotatEndret(["SaksnotatEndret"]):::event
    e_SaksnotatOpprettet(["SaksnotatOpprettet"]):::event
    e_SaksnotatSlettet(["SaksnotatSlettet"]):::event
    e_SluttrapportBekreftet(["SluttrapportBekreftet"]):::event
    e_SluttrapportMottatt(["SluttrapportMottatt"]):::event
    e_SluttrapportNyInnsendingKrevd(["SluttrapportNyInnsendingKrevd"]):::event
    e_SoknadAvlystIArena(["SoknadAvlystIArena"]):::event
    e_SoknadAvsluttetUtenVedtak(["SoknadAvsluttetUtenVedtak"]):::event
    e_SoknadAvsluttetUtenVedtakLagret(["SoknadAvsluttetUtenVedtakLagret"]):::event
    e_SoknadInnsendt(["SoknadInnsendt"]):::event
    e_SoknadKopiDeltakerDistribuert(["SoknadKopiDeltakerDistribuert"]):::event
    e_SoknadKopiDeltakerJournalfoert(["SoknadKopiDeltakerJournalfoert"]):::event
    e_TilsagnsdataLagret(["TilsagnsdataLagret"]):::event
    e_TilskuddsbrevJournalfoert(["TilskuddsbrevJournalfoert"]):::event
    e_TilskuddsbrevJournalfoertKildeAltinn(["TilskuddsbrevJournalfoertKildeAltinn"]):::event
    e_TilskuddsbrevMottatt(["TilskuddsbrevMottatt"]):::event
    e_TilskuddsbrevMottattKildeAltinn(["TilskuddsbrevMottattKildeAltinn"]):::event
    e_TilskuddsbrevVist(["TilskuddsbrevVist"]):::event
    e_TiltaksgjennomforingAvsluttet(["TiltaksgjennomforingAvsluttet"]):::event
    e_TiltaksgjennomforingOpprettet(["TiltaksgjennomforingOpprettet"]):::event
    e_VedtakFattet(["VedtakFattet"]):::event
    e_VedtakLagret(["VedtakLagret"]):::event
    e_VedtaksbrevArbeidsgiverJournalfoert(["VedtaksbrevArbeidsgiverJournalfoert"]):::event
    e_VedtaksbrevDeltakerDistribuert(["VedtaksbrevDeltakerDistribuert"]):::event
    e_VedtaksbrevDeltakerJournalfoert(["VedtaksbrevDeltakerJournalfoert"]):::event
    e_VedtaksbrevVist(["VedtaksbrevVist"]):::event
    e_VilkarsvurderingOppdatert(["VilkarsvurderingOppdatert"]):::event
    h_ArbeidsgiverVarsletSoknadAvlystNoop["ArbeidsgiverVarsletSoknadAvlystNoop"]:::handler
    h_ArbeidsgiverVarsletSoknadAvsluttetNoop["ArbeidsgiverVarsletSoknadAvsluttetNoop"]:::handler
    h_ArbeidsgiverVarsletSoknadGodkjentNoop["ArbeidsgiverVarsletSoknadGodkjentNoop"]:::handler
    h_ArbeidsgiverVarsletSoknadMottattNoop["ArbeidsgiverVarsletSoknadMottattNoop"]:::handler
    h_ArbeidsgiverVarsletVedtakFattetNoop["ArbeidsgiverVarsletVedtakFattetNoop"]:::handler
    h_AvslaRefusjonskrav["AvslaRefusjonskrav"]:::handler
    h_AvsluttDeltakelseITiltakshistorikk["AvsluttDeltakelseITiltakshistorikk"]:::handler
    h_AvsluttUtenVedtakBrevDeltakerDistribuertNoop["AvsluttUtenVedtakBrevDeltakerDistribuertNoop"]:::handler
    h_BestillTilsagnIOebs["BestillTilsagnIOebs"]:::handler
    h_DistribuerAvsluttUtenVedtakBrevDeltaker["DistribuerAvsluttUtenVedtakBrevDeltaker"]:::handler
    h_DistribuerSoknadKopiDeltaker["DistribuerSoknadKopiDeltaker"]:::handler
    h_DistribuerVedtaksbrevDeltaker["DistribuerVedtaksbrevDeltaker"]:::handler
    h_EndreSaksnotat["EndreSaksnotat"]:::handler
    h_FakturerRefusjonIOebs["FakturerRefusjonIOebs"]:::handler
    h_FattVedtak["FattVedtak"]:::handler
    h_FrigjoerSak["FrigjoerSak"]:::handler
    h_GodkjennRefusjonskrav["GodkjennRefusjonskrav"]:::handler
    h_JournalfoerAvsluttUtenVedtakBrevArbeidsgiver["JournalfoerAvsluttUtenVedtakBrevArbeidsgiver"]:::handler
    h_JournalfoerAvsluttUtenVedtakBrevDeltaker["JournalfoerAvsluttUtenVedtakBrevDeltaker"]:::handler
    h_JournalfoerInnsendtSoknad["JournalfoerInnsendtSoknad"]:::handler
    h_JournalfoerNotatArenaSakOpprettet["JournalfoerNotatArenaSakOpprettet"]:::handler
    h_JournalfoerRefusjonsavslagsbrev["JournalfoerRefusjonsavslagsbrev"]:::handler
    h_JournalfoerRefusjonsforhandsvarsel["JournalfoerRefusjonsforhandsvarsel"]:::handler
    h_JournalfoerRefusjonsvedtaksbrev["JournalfoerRefusjonsvedtaksbrev"]:::handler
    h_JournalfoerSoknadKopiDeltaker["JournalfoerSoknadKopiDeltaker"]:::handler
    h_JournalfoerTilskuddsbrev["JournalfoerTilskuddsbrev"]:::handler
    h_JournalfoerTilskuddsbrevKildeAltinn["JournalfoerTilskuddsbrevKildeAltinn"]:::handler
    h_JournalfoerVedtaksbrevArbeidsgiver["JournalfoerVedtaksbrevArbeidsgiver"]:::handler
    h_JournalfoerVedtaksbrevDeltaker["JournalfoerVedtaksbrevDeltaker"]:::handler
    h_LagreForelopigRefusjonsvurdering["LagreForelopigRefusjonsvurdering"]:::handler
    h_LagreForelopigVedtak["LagreForelopigVedtak"]:::handler
    h_LagreRefusjonskravKontrollert["LagreRefusjonskravKontrollert"]:::handler
    h_LagreRefusjonskravNyInnsendingKrevd["LagreRefusjonskravNyInnsendingKrevd"]:::handler
    h_LagreSluttrapportBekreftet["LagreSluttrapportBekreftet"]:::handler
    h_LagreSluttrapportNyInnsendingKrevd["LagreSluttrapportNyInnsendingKrevd"]:::handler
    h_LagreSoknadAvsluttetUtenVedtak["LagreSoknadAvsluttetUtenVedtak"]:::handler
    h_LagreTilsagnsData["LagreTilsagnsData"]:::handler
    h_LagreTilsagnsDataKildeAltinn["LagreTilsagnsDataKildeAltinn"]:::handler
    h_LagreVedtaksbrev["LagreVedtaksbrev"]:::handler
    h_MarkerSakUnderBehandlingIArena["MarkerSakUnderBehandlingIArena"]:::handler
    h_OppdaterVilkarsvurdering["OppdaterVilkarsvurdering"]:::handler
    h_OpprettSak["OpprettSak"]:::handler
    h_OpprettSaksnotat["OpprettSaksnotat"]:::handler
    h_OpprettTiltaksgjennomfoeringForInnsendtSoknad["OpprettTiltaksgjennomfoeringForInnsendtSoknad"]:::handler
    h_PubliserDeltakelseTilTiltakshistorikk["PubliserDeltakelseTilTiltakshistorikk"]:::handler
    h_RefusjonskravForhandsvarselBesvartNoop["RefusjonskravForhandsvarselBesvartNoop"]:::handler
    h_RefusjonskravForhandsvarselVarsletNoop["RefusjonskravForhandsvarselVarsletNoop"]:::handler
    h_RefusjonsvedtaksbrevJournalfoertNoop["RefusjonsvedtaksbrevJournalfoertNoop"]:::handler
    h_ReturnerForelopigVedtak["ReturnerForelopigVedtak"]:::handler
    h_ReturnerRefusjonsvurdering["ReturnerRefusjonsvurdering"]:::handler
    h_SendRefusjonsforhandsvarsel["SendRefusjonsforhandsvarsel"]:::handler
    h_SettAvlystSoknadStatus["SettAvlystSoknadStatus"]:::handler
    h_SettGodkjentSoknadStatus["SettGodkjentSoknadStatus"]:::handler
    h_SettSoknadStatusVedtakFattet["SettSoknadStatusVedtakFattet"]:::handler
    h_SkrivSakslogg["SkrivSakslogg"]:::handler
    h_SkrivSaksloggForOebsBestillingStatus["SkrivSaksloggForOebsBestillingStatus"]:::handler
    h_SkrivSaksloggForOebsFakturaStatus["SkrivSaksloggForOebsFakturaStatus"]:::handler
    h_SkrivSaksloggForRefusjonskrav["SkrivSaksloggForRefusjonskrav"]:::handler
    h_SkrivSaksloggForSluttrapport["SkrivSaksloggForSluttrapport"]:::handler
    h_SlettSaksnotat["SlettSaksnotat"]:::handler
    h_SoknadKopiDeltakerDistribuertNoop["SoknadKopiDeltakerDistribuertNoop"]:::handler
    h_TildelBeslutter["TildelBeslutter"]:::handler
    h_TildelRefusjonBeslutter["TildelRefusjonBeslutter"]:::handler
    h_TildelSaksbehandler["TildelSaksbehandler"]:::handler
    h_TilskuddsbrevVistNoop["TilskuddsbrevVistNoop"]:::handler
    h_VarsleArbeidsgiverSakOpprettet["VarsleArbeidsgiverSakOpprettet"]:::handler
    h_VarsleArbeidsgiverSoknadAvlyst["VarsleArbeidsgiverSoknadAvlyst"]:::handler
    h_VarsleArbeidsgiverSoknadAvsluttet["VarsleArbeidsgiverSoknadAvsluttet"]:::handler
    h_VarsleArbeidsgiverSoknadGodkjent["VarsleArbeidsgiverSoknadGodkjent"]:::handler
    h_VarsleArbeidsgiverSoknadGodkjentKildeAltinn["VarsleArbeidsgiverSoknadGodkjentKildeAltinn"]:::handler
    h_VarsleArbeidsgiverSoknadMottattBehandlesIArena["VarsleArbeidsgiverSoknadMottattBehandlesIArena"]:::handler
    h_VarsleArbeidsgiverVedtakFattet["VarsleArbeidsgiverVedtakFattet"]:::handler
    h_VarsleRefusjonsforhandsvarsel["VarsleRefusjonsforhandsvarsel"]:::handler
    h_VedtaksbrevDeltakerDistribuertNoop["VedtaksbrevDeltakerDistribuertNoop"]:::handler
    h_VedtaksbrevVistNoop["VedtaksbrevVistNoop"]:::handler
    p_SakProjection[["SakProjection"]]:::projection
    p_SaksbehandlingsstatistikkProjection[["SaksbehandlingsstatistikkProjection"]]:::projection
    p_SoknadBehandletForsinkelseProjection[["SoknadBehandletForsinkelseProjection"]]:::projection
    p_TilskuddsbrevVistProjection[["TilskuddsbrevVistProjection"]]:::projection

    s_ArenaTilsagnsbrevProcessor --> e_TilskuddsbrevMottatt
    s_ArenaTilsagnsbrevProcessor --> e_TilskuddsbrevMottattKildeAltinn
    s_ArenaTiltaksgjennomforingEndretProcessor --> e_SoknadAvlystIArena
    s_ArenaTiltakssakEndretProcessor --> e_SaksbehandlingStartetIArena
    h_AvslaRefusjonskrav --> e_RefusjonsavslagLagret
    h_AvslaRefusjonskrav --> e_SakOppdatert
    s_AvsluttTiltaksgjennomforing --> e_SakOppdatert
    s_AvsluttTiltaksgjennomforing --> e_TiltaksgjennomforingAvsluttet
    s_AvsluttUtenVedtakApi --> e_SoknadAvsluttetUtenVedtak
    s_BeslutterApi --> e_ForelopigVedtakReturnert
    s_BeslutterApi --> e_VedtakFattet
    h_DistribuerAvsluttUtenVedtakBrevDeltaker --> e_AvsluttUtenVedtakBrevDeltakerDistribuert
    h_DistribuerSoknadKopiDeltaker --> e_SoknadKopiDeltakerDistribuert
    h_DistribuerVedtaksbrevDeltaker --> e_VedtaksbrevDeltakerDistribuert
    h_EndreSaksnotat --> e_SakOppdatert
    h_FattVedtak --> e_SakOppdatert
    h_FattVedtak --> e_VedtakLagret
    s_ForelopigVedtakApi --> e_ForelopigVedtakSendtTilBeslutter
    h_FrigjoerSak --> e_SakOppdatert
    h_GodkjennRefusjonskrav --> e_RefusjonsvedtakLagret
    h_GodkjennRefusjonskrav --> e_SakOppdatert
    h_JournalfoerAvsluttUtenVedtakBrevArbeidsgiver --> e_AvsluttUtenVedtakBrevArbeidsgiverJournalfoert
    h_JournalfoerAvsluttUtenVedtakBrevArbeidsgiver --> e_SakOppdatert
    h_JournalfoerAvsluttUtenVedtakBrevDeltaker --> e_AvsluttUtenVedtakBrevDeltakerJournalfoert
    h_JournalfoerAvsluttUtenVedtakBrevDeltaker --> e_SakOppdatert
    h_JournalfoerInnsendtSoknad --> e_InnsendtSoknadJournalfoert
    h_JournalfoerRefusjonsforhandsvarsel --> e_RefusjonskravForhandsvarselJournalfoert
    h_JournalfoerSoknadKopiDeltaker --> e_SoknadKopiDeltakerJournalfoert
    h_JournalfoerTilskuddsbrev --> e_TilskuddsbrevJournalfoert
    h_JournalfoerTilskuddsbrevKildeAltinn --> e_TilskuddsbrevJournalfoertKildeAltinn
    h_JournalfoerVedtaksbrevArbeidsgiver --> e_SakOppdatert
    h_JournalfoerVedtaksbrevArbeidsgiver --> e_VedtaksbrevArbeidsgiverJournalfoert
    h_JournalfoerVedtaksbrevDeltaker --> e_SakOppdatert
    h_JournalfoerVedtaksbrevDeltaker --> e_VedtaksbrevDeltakerJournalfoert
    h_LagreForelopigVedtak --> e_SakOppdatert
    h_LagreRefusjonskravKontrollert --> e_SakOppdatert
    h_LagreRefusjonskravNyInnsendingKrevd --> e_SakOppdatert
    h_LagreSluttrapportNyInnsendingKrevd --> e_SakOppdatert
    h_LagreSoknadAvsluttetUtenVedtak --> e_SakOppdatert
    h_LagreSoknadAvsluttetUtenVedtak --> e_SoknadAvsluttetUtenVedtakLagret
    h_LagreTilsagnsData --> e_TilsagnsdataLagret
    h_OpprettSak --> e_SakOppdatert
    h_OpprettSak --> e_SakOpprettet
    h_OpprettSaksnotat --> e_SakOppdatert
    h_OpprettTiltaksgjennomfoeringForInnsendtSoknad --> e_TiltaksgjennomforingOpprettet
    s_RefusjonBeslutterApi --> e_RefusjonskravAvslatt
    s_RefusjonBeslutterApi --> e_RefusjonskravGodkjent
    s_RefusjonBeslutterApi --> e_RefusjonskravReturnert
    s_RefusjonBeslutterApi --> e_RefusjonskravSendtTilBeslutter
    s_RefusjonBeslutterApi --> e_RefusjonskravTildeltBeslutter
    s_RefusjonDb --> e_RefusjonskravMottatt
    s_RefusjonsforhandsvarselDb --> e_RefusjonskravForhandsvarselBestilt
    s_RefusjonsforhandsvarselDb --> e_RefusjonskravForhandsvarselBesvart
    s_RefusjonsforhandsvarselDb --> e_SakOppdatert
    s_RefusjonskravVurderingApi --> e_RefusjonskravKontrollert
    s_RefusjonskravVurderingApi --> e_RefusjonskravNyInnsendingKrevd
    s_RefusjonsvedtaksbrevKilde --> e_RefusjonsvedtaksbrevJournalfoert
    s_RefusjonsvedtaksbrevKilde --> e_SakOppdatert
    h_ReturnerForelopigVedtak --> e_SakOppdatert
    s_SakApi --> e_SakFrigjort
    s_SakApi --> e_SakTildeltBeslutter
    s_SakApi --> e_SakTildeltSaksbehandler
    s_SaksnotatApi --> e_SaksnotatEndret
    s_SaksnotatApi --> e_SaksnotatOpprettet
    s_SaksnotatApi --> e_SaksnotatSlettet
    h_SendRefusjonsforhandsvarsel --> e_RefusjonskravForhandsvarslet
    h_SendRefusjonsforhandsvarsel --> e_SakOppdatert
    h_SkrivSaksloggForOebsBestillingStatus --> e_SakOppdatert
    h_SkrivSaksloggForOebsFakturaStatus --> e_SakOppdatert
    h_SkrivSaksloggForRefusjonskrav --> e_SakOppdatert
    h_SkrivSaksloggForSluttrapport --> e_SakOppdatert
    h_SlettSaksnotat --> e_SakOppdatert
    s_SluttrapportVurderingApi --> e_SluttrapportBekreftet
    s_SluttrapportVurderingApi --> e_SluttrapportNyInnsendingKrevd
    s_SoknadApi --> e_SoknadInnsendt
    h_TildelBeslutter --> e_SakOppdatert
    h_TildelSaksbehandler --> e_SakOppdatert
    s_TilsagnDataApi --> e_TilskuddsbrevVist
    s_TiltaksokonomiConsumer --> e_OebsBestillingStatusMottatt
    s_TiltaksokonomiConsumer --> e_OebsFakturaStatusMottatt
    h_VarsleArbeidsgiverSakOpprettet --> e_ArbeidsgiverVarsletSoknadMottatt
    h_VarsleArbeidsgiverSoknadAvlyst --> e_ArbeidsgiverVarsletSoknadAvlyst
    h_VarsleArbeidsgiverSoknadAvsluttet --> e_ArbeidsgiverVarsletSoknadAvsluttet
    h_VarsleArbeidsgiverSoknadAvsluttet --> e_SakOppdatert
    h_VarsleArbeidsgiverSoknadGodkjent --> e_ArbeidsgiverVarsletSoknadGodkjent
    h_VarsleArbeidsgiverSoknadMottattBehandlesIArena --> e_ArbeidsgiverVarsletSoknadMottatt
    h_VarsleArbeidsgiverVedtakFattet --> e_ArbeidsgiverVarsletVedtakFattet
    h_VarsleArbeidsgiverVedtakFattet --> e_SakOppdatert
    h_VarsleRefusjonsforhandsvarsel --> e_RefusjonskravForhandsvarselVarslet
    s_VedleggDb --> e_SluttrapportMottatt
    s_VedtaksbrevApi --> e_VedtaksbrevVist
    s_VilkarsvurderingApi --> e_VilkarsvurderingOppdatert
    e_ArbeidsgiverVarsletSoknadAvlyst --> h_ArbeidsgiverVarsletSoknadAvlystNoop
    e_ArbeidsgiverVarsletSoknadAvsluttet --> h_ArbeidsgiverVarsletSoknadAvsluttetNoop
    e_ArbeidsgiverVarsletSoknadGodkjent --> h_ArbeidsgiverVarsletSoknadGodkjentNoop
    e_ArbeidsgiverVarsletSoknadMottatt --> h_ArbeidsgiverVarsletSoknadMottattNoop
    e_ArbeidsgiverVarsletVedtakFattet --> h_ArbeidsgiverVarsletVedtakFattetNoop
    e_RefusjonskravAvslatt --> h_AvslaRefusjonskrav
    e_TiltaksgjennomforingAvsluttet --> h_AvsluttDeltakelseITiltakshistorikk
    e_AvsluttUtenVedtakBrevDeltakerDistribuert --> h_AvsluttUtenVedtakBrevDeltakerDistribuertNoop
    e_VedtakLagret --> h_BestillTilsagnIOebs
    e_AvsluttUtenVedtakBrevDeltakerJournalfoert --> h_DistribuerAvsluttUtenVedtakBrevDeltaker
    e_SoknadKopiDeltakerJournalfoert --> h_DistribuerSoknadKopiDeltaker
    e_VedtaksbrevDeltakerJournalfoert --> h_DistribuerVedtaksbrevDeltaker
    e_SaksnotatEndret --> h_EndreSaksnotat
    e_RefusjonsvedtakLagret --> h_FakturerRefusjonIOebs
    e_VedtakFattet --> h_FattVedtak
    e_SakFrigjort --> h_FrigjoerSak
    e_RefusjonskravGodkjent --> h_GodkjennRefusjonskrav
    e_SoknadAvsluttetUtenVedtakLagret --> h_JournalfoerAvsluttUtenVedtakBrevArbeidsgiver
    e_SoknadAvsluttetUtenVedtakLagret --> h_JournalfoerAvsluttUtenVedtakBrevDeltaker
    e_SoknadInnsendt --> h_JournalfoerInnsendtSoknad
    e_TiltaksgjennomforingOpprettet --> h_JournalfoerNotatArenaSakOpprettet
    e_RefusjonsavslagLagret --> h_JournalfoerRefusjonsavslagsbrev
    e_RefusjonskravForhandsvarslet --> h_JournalfoerRefusjonsforhandsvarsel
    e_RefusjonsvedtakLagret --> h_JournalfoerRefusjonsvedtaksbrev
    e_SoknadInnsendt --> h_JournalfoerSoknadKopiDeltaker
    e_TilskuddsbrevMottatt --> h_JournalfoerTilskuddsbrev
    e_TilskuddsbrevMottattKildeAltinn --> h_JournalfoerTilskuddsbrevKildeAltinn
    e_VedtakLagret --> h_JournalfoerVedtaksbrevArbeidsgiver
    e_VedtakLagret --> h_JournalfoerVedtaksbrevDeltaker
    e_RefusjonskravSendtTilBeslutter --> h_LagreForelopigRefusjonsvurdering
    e_ForelopigVedtakSendtTilBeslutter --> h_LagreForelopigVedtak
    e_RefusjonskravKontrollert --> h_LagreRefusjonskravKontrollert
    e_RefusjonskravNyInnsendingKrevd --> h_LagreRefusjonskravNyInnsendingKrevd
    e_SluttrapportBekreftet --> h_LagreSluttrapportBekreftet
    e_SluttrapportNyInnsendingKrevd --> h_LagreSluttrapportNyInnsendingKrevd
    e_SoknadAvsluttetUtenVedtak --> h_LagreSoknadAvsluttetUtenVedtak
    e_TilskuddsbrevJournalfoert --> h_LagreTilsagnsData
    e_TilskuddsbrevJournalfoertKildeAltinn --> h_LagreTilsagnsDataKildeAltinn
    e_VedtaksbrevArbeidsgiverJournalfoert --> h_LagreVedtaksbrev
    e_SaksbehandlingStartetIArena --> h_MarkerSakUnderBehandlingIArena
    e_VilkarsvurderingOppdatert --> h_OppdaterVilkarsvurdering
    e_InnsendtSoknadJournalfoert --> h_OpprettSak
    e_SaksnotatOpprettet --> h_OpprettSaksnotat
    e_InnsendtSoknadJournalfoert --> h_OpprettTiltaksgjennomfoeringForInnsendtSoknad
    e_VedtakLagret --> h_PubliserDeltakelseTilTiltakshistorikk
    e_RefusjonskravForhandsvarselBesvart --> h_RefusjonskravForhandsvarselBesvartNoop
    e_RefusjonskravForhandsvarselVarslet --> h_RefusjonskravForhandsvarselVarsletNoop
    e_RefusjonsvedtaksbrevJournalfoert --> h_RefusjonsvedtaksbrevJournalfoertNoop
    e_ForelopigVedtakReturnert --> h_ReturnerForelopigVedtak
    e_RefusjonskravReturnert --> h_ReturnerRefusjonsvurdering
    e_RefusjonskravForhandsvarselBestilt --> h_SendRefusjonsforhandsvarsel
    e_SoknadAvlystIArena --> h_SettAvlystSoknadStatus
    e_TilskuddsbrevJournalfoert --> h_SettGodkjentSoknadStatus
    e_VedtakLagret --> h_SettSoknadStatusVedtakFattet
    e_SakOppdatert --> h_SkrivSakslogg
    e_OebsBestillingStatusMottatt --> h_SkrivSaksloggForOebsBestillingStatus
    e_OebsFakturaStatusMottatt --> h_SkrivSaksloggForOebsFakturaStatus
    e_RefusjonskravMottatt --> h_SkrivSaksloggForRefusjonskrav
    e_SluttrapportMottatt --> h_SkrivSaksloggForSluttrapport
    e_SaksnotatSlettet --> h_SlettSaksnotat
    e_SoknadKopiDeltakerDistribuert --> h_SoknadKopiDeltakerDistribuertNoop
    e_SakTildeltBeslutter --> h_TildelBeslutter
    e_RefusjonskravTildeltBeslutter --> h_TildelRefusjonBeslutter
    e_SakTildeltSaksbehandler --> h_TildelSaksbehandler
    e_TilskuddsbrevVist --> h_TilskuddsbrevVistNoop
    e_SakOpprettet --> h_VarsleArbeidsgiverSakOpprettet
    e_SoknadAvlystIArena --> h_VarsleArbeidsgiverSoknadAvlyst
    e_AvsluttUtenVedtakBrevArbeidsgiverJournalfoert --> h_VarsleArbeidsgiverSoknadAvsluttet
    e_TilsagnsdataLagret --> h_VarsleArbeidsgiverSoknadGodkjent
    e_TilskuddsbrevJournalfoertKildeAltinn --> h_VarsleArbeidsgiverSoknadGodkjentKildeAltinn
    e_TiltaksgjennomforingOpprettet --> h_VarsleArbeidsgiverSoknadMottattBehandlesIArena
    e_VedtaksbrevArbeidsgiverJournalfoert --> h_VarsleArbeidsgiverVedtakFattet
    e_RefusjonskravForhandsvarselJournalfoert --> h_VarsleRefusjonsforhandsvarsel
    e_VedtaksbrevDeltakerDistribuert --> h_VedtaksbrevDeltakerDistribuertNoop
    e_VedtaksbrevVist --> h_VedtaksbrevVistNoop
    e_InnsendtSoknadJournalfoert -.-> p_SakProjection
    e_SakFrigjort -.-> p_SakProjection
    e_SakTildeltSaksbehandler -.-> p_SakProjection
    e_SaksbehandlingStartetIArena -.-> p_SakProjection
    e_SoknadAvlystIArena -.-> p_SakProjection
    e_SoknadInnsendt -.-> p_SakProjection
    e_TilskuddsbrevMottatt -.-> p_SakProjection
    e_TiltaksgjennomforingOpprettet -.-> p_SakProjection
    e_ForelopigVedtakReturnert -.-> p_SaksbehandlingsstatistikkProjection
    e_ForelopigVedtakSendtTilBeslutter -.-> p_SaksbehandlingsstatistikkProjection
    e_InnsendtSoknadJournalfoert -.-> p_SaksbehandlingsstatistikkProjection
    e_SakFrigjort -.-> p_SaksbehandlingsstatistikkProjection
    e_SakOpprettet -.-> p_SaksbehandlingsstatistikkProjection
    e_SakTildeltBeslutter -.-> p_SaksbehandlingsstatistikkProjection
    e_SakTildeltSaksbehandler -.-> p_SaksbehandlingsstatistikkProjection
    e_SoknadAvsluttetUtenVedtak -.-> p_SaksbehandlingsstatistikkProjection
    e_SoknadInnsendt -.-> p_SaksbehandlingsstatistikkProjection
    e_TiltaksgjennomforingAvsluttet -.-> p_SaksbehandlingsstatistikkProjection
    e_VedtakFattet -.-> p_SaksbehandlingsstatistikkProjection
    e_SoknadAvlystIArena -.-> p_SoknadBehandletForsinkelseProjection
    e_SoknadInnsendt -.-> p_SoknadBehandletForsinkelseProjection
    e_TilskuddsbrevMottatt -.-> p_SoknadBehandletForsinkelseProjection
    e_TilskuddsbrevMottatt -.-> p_TilskuddsbrevVistProjection
    e_TilskuddsbrevMottattKildeAltinn -.-> p_TilskuddsbrevVistProjection
    e_TilskuddsbrevVist -.-> p_TilskuddsbrevVistProjection
    linkStyle default stroke:#555,stroke-width:2px
```
