# Journalfør vedtaksbrev om refusjon

Trello: https://trello.com/c/leqZ3pIE/778-journalf%C3%B8r-vedtaksbrev-om-refusjon
(kort-ID `6b2118a9bf146db025352698`)

Henger sammen med:

- Kort 758, «Vurdering av refusjonskrav: godkjenn og godkjenn redusert»
  (<https://trello.com/c/VpYG6n6E>): vedtaket som journalføres her. Journalføring,
  utsending og varsling var utenfor scope der. Se `godkjenn_refusjonskrav.md` og
  `godkjenn_refusjonskrav_redusert.md`.
- Kort 750, «Avslå refusjonskrav» (<https://trello.com/c/B0m15puw>, #320, merget):
  avslaget som også skal journalføres. Se `avsla_refusjonskrav.md`.
- [journalfor_vedtaksbrev_arbeidsgiver.md](journalfor_vedtaksbrev_arbeidsgiver.md):
  mønsteret for vedtaksbrevet på søknaden, med brevdata i eventen, sladding og
  idempotent journalføring.
- `JournalfoerRefusjonsforhandsvarsel` i `RefusjonsforhandsvarselHandlers.kt`:
  journalføring av forhåndsvarselet, med brevdata som domain-type og `arkivkopi`.
- [fakturere_oebs_refusjon_godkjent.md](fakturere_oebs_refusjon_godkjent.md):
  innførte `RefusjonsvedtakLagret`, som denne spec-en utvider.
- Kort 752, «Varsle arbeidsgiver refusjon» (<https://trello.com/c/yPKPEVcv>):
  neste kort. Det bruker eventen om journalført brev.

## Mål

Når beslutter fatter vedtak om et refusjonskrav, journalfører vi vedtaksbrevet
i arbeidsgivermappa. Det gjelder godkjent, godkjent med redusert beløp og
avslag. Hvert vedtak gir én journalpost, også når handleren prøver på nytt, og
saksloggen viser at brevet er journalført.

`RefusjonBeslutterApi` bygger brevet når beslutter fatter vedtaket, med samme
funksjon som arbeidsgivers visning av brevet. Brevet følger med i eventene fram
til journalføringen, slik `VedtakFattet` gjør for søknaden. Den journalførte
versjonen har ikke noe arbeidsgiver ikke ser. Det eneste som skiller dem, er at
den journalførte kopien sladder deltakers navn og fødselsnummer ved kode 6
og 7. Arbeidsgiver får fortsatt brevet usladdet i egen løsning, aldri fra
Joark.

Prod endres ikke i praksis. Handlerne registreres i alle miljøer, men
beslutter-API-et for refusjon er stengt i prod.

## Bakgrunn

Fra før:

- `RefusjonBeslutterApi.publiserRefusjonsvedtak` låser saken, sjekker status,
  versjon og habilitet og publiserer `RefusjonskravGodkjent` eller
  `RefusjonskravAvslatt`. Ingen av dem har brevdata.
- `GodkjennRefusjonskrav` lagrer vedtaket og publiserer `RefusjonsvedtakLagret`
  med beløp og identer. Eventen har ikke søknad, tilsagn, kravbeløp eller
  begrunnelse. `FakturerRefusjonIOebs` er eneste konsument.
- `AvslaRefusjonskrav` lagrer avslaget, men publiserer ingen vedtakshendelse.
  `avslaRefusjonskrav` returnerer bare `Boolean`.
- Brevet bygges av `refusjonsvurderingsbrevData(...)` til
  `RefusjonsvurderingsbrevData` og rendres av
  `DokumentService.genererRefusjonsvurderingsbrevPdf`. Malen velges med
  `avslatt`: `refusjonsvurderingArbeidsgiverGodkjent` eller
  `refusjonsvurderingArbeidsgiverAvslatt`. Payloaden har deltakers fnr, og KDoc
  sier at brevene ikke journalføres.
- Det finnes to måter å bygge brevet på i dag:
  - Forhåndsvisningene i saksbehandling (`SakDokumentApi.hentRefusjonsvurderingsbrevData`)
    har enhetsnavn fra innlogget og saksbehandler etter regelen i
    `saksbehandlerForBrev`. `GET /refusjon/{refusjonskravId}/forelopig-vurdering/brev`
    viser brevet før innstilling, til beslutning og etter vedtak. Til beslutning
    er datoen `sendtTidspunkt` for vurderingen. `POST
    /refusjon/{refusjonskravId}/forelopig-vurdering/forhandsvisning` viser
    saksbehandlers vurdering før den sendes.
  - Arbeidsgivers visning (`RefusjonsvedtakArbeidsgiverApi.hentBrevutkastPdf`)
    har `navEnhet = null`, så hilsenen er «Nav». Den viser alltid navnet til den
    som innstilte (`innstiltAvNavn`), og datoen er `fattetTidspunkt` i
    Oslo-tid.
- Brevteksten for godkjenning er gått gjennom med fag (#327, «rett brevtekster
  etter QA med fag»). Avslagsmalen har fortsatt linjen «Utkast. Teksten i brevet
  er ikke ferdig.».
- `DokArkivClient.opprettOgFerdigstillJournalpost` setter
  `journalfoerendeEnhet = "9999"`. Et nytt kall med samme `eksternReferanseId`
  gir 409 og samme journalpost.
- Sladdingen ved kode 6 og 7 gjelder bare kopien som journalføres
  (ROS 2106 - 28079). `SLADDET_DELTAKER` sladder navn og fnr.

## Beslutninger

Kortet har ingen kommentarer, sjekklister eller vedlegg (sjekket 2026-12-29).
Beslutningene står i beskrivelsen.

| Kilde | Beslutning |
|-------|------------|
| Kort 778, beskrivelsen | Vedtaksbrevet om refusjon (godkjent og godkjent redusert) journalføres i arbeidsgivermappa når beslutter godkjenner, på samme måte som vedtaksbrevet på søknaden. |
| Kort 778, beskrivelsen, og ROS 2106 - 28079 | Deltakers personopplysninger sladdes ved kode 6 og 7 i den journalførte kopien. |
| Kort 778, beskrivelsen | Arbeidsgiver får brevet usladdet i egen løsning, ikke fra Joark. |
| Ken, 2026-12-30 (review av spec-en) | Den journalførte versjonen får ikke noe nytt. Den er lik arbeidsgivers visning, bortsett fra sladdingen, og har derfor ikke enhetsnavn. |
| Ken, 2026-12-30 (review av spec-en) | Beslutters forhåndsvisning skal være lik det arbeidsgiver ser. |
| Ken, 2026-12-30 | Avslag journalføres nå med dagens tekst. Endelig avslagstekst er eget kort: [786](https://trello.com/c/SOJHQp46). |
| Ken, 2026-12-31 (review av spec-en) | Eventene får `sak: SakDomain`, et øyeblikksbilde av saken da vedtaket ble fattet, som `VedtakFattet`. Da følger behandlende enhet og enhetsnavn med. Brevet endres ikke. |
| Ken, 2026-12-31 (review av spec-en) | KDoc på eventene skiller aktørene: aktørene på eventen gjelder refusjonen, aktørene i `sak` gjelder søknaden. |
| Kort 778, beskrivelsen | Brevteksten er den fra fag i #327. |
| Kort 778, beskrivelsen | Avslag journalføres på samme måte når «Avslå refusjonskrav» er på plass. Kort 750 er merget (#320), så avslag er med her. |
| Kort 778, *Ferdig når* | Hvert vedtak journalføres én gang, også ved nye forsøk, og journalføringen vises i hendelsene på saken. |
| Anders, 2026-12-18 (review av `vedtak_lagret_event.md`) | Vi håndterer ikke gamle eventer i dev. |
| Ken (minne) | Eventer har nok data til at handlerne ikke leser projeksjoner. Nye eventfelt bruker domain-typer i `event/domain/`. Personopplysninger kan ligge i eventer, men ikke i applogger. |

### Valg i spec-en

Disse er ikke avklart i kortet. De er valgt her og kan endres ved review.

- **API-et bygger brevet, ikke handleren.** `publiserRefusjonsvedtak` bygger
  brevet i samme låste transaksjon som sjekkene, og legger det i
  `RefusjonskravGodkjent` og `RefusjonskravAvslatt`. Det er samme mønster som
  `VedtakFattet`: eventen viser hva som ble besluttet og sendt. Å bygge brevet
  i `GodkjennRefusjonskrav` ble forkastet, fordi handleren da måtte lese søknad,
  tilsagn og sak fra projeksjonene.
- **Samme byggefunksjon overalt.** Byggingen i
  `RefusjonsvedtakArbeidsgiverApi.hentBrevutkastPdf` flyttes til en felles
  funksjon. Arbeidsgivers visning, vedtaket og begge forhåndsvisningene i
  saksbehandling bruker den. Da kan ikke versjonene skille lag. Brevet har
  ingen enhet, så hilsenen er «Nav». Saksbehandler er den som innstilte, og
  brevdato er `tidspunkt` i Oslo-tid. `GodkjennRefusjonskrav` og
  `AvslaRefusjonskrav` lagrer `tidspunkt` som `fattetTidspunkt`, så visningen
  får samme dato.
- **Forhåndsvisningene får samme regel.** Beslutters forhåndsvisning skal være
  lik det arbeidsgiver ser. Saksbehandlers forhåndsvisning får samme regel,
  ellers ville saksbehandler og beslutter se ulik hilsen på samme brev. Før
  vedtaket er datoen dagens dato, også til beslutning. Det er datoen brevet får
  hvis beslutter fatter vedtaket nå.
- **Saken står på eventene som `SakDomain`, ikke i brevet.** Alle fem eventene
  får `sak`, lest med `hentSakDomain` under samme lås som sjekken av versjonen.
  Eventen viser da saken slik den var da vedtaket ble fattet, som
  `VedtakFattet`. `sak` erstatter et eget `adressebeskyttelse`-felt, og
  sladdingen leser `sak.adressebeskyttelse`. `RefusjonsvedtaksbrevDomain`
  speiler fortsatt bare det arbeidsgiver ser.
  - Prisen er at `sak` har data om søknaden: `saksbehandlerIdent/Navn`,
    `beslutterIdent/Navn` og `vilkarsvurderinger`. KDoc på hver event sier at
    aktørene på eventen (`fattetAvIdent/Navn`, `innstiltAvIdent/Navn` og
    saksbehandleren i `brev`) gjelder refusjonen, og at aktørene i `sak` er dem
    som behandlet søknaden.
  - Forkastet: bare `behandlendeEnhet` og `adressebeskyttelse` som egne felt.
    Det gir mindre data, men ikke et helt øyeblikksbilde av saken og ikke
    enhetsnavnet.
  - Forkastet: enheten i brevtypen. Brevtypen ville da blandet tekst i brevet
    med data som ikke vises.
- **Brevet er en domain-type med ferdig formatert tekst.**
  `RefusjonsvedtaksbrevDomain` speiler `RefusjonsvurderingsbrevData`, som
  `VedtaksbrevDomain` og `RefusjonsforhandsvarselDomain.Brev`. Brevet blir likt
  også om formateringen av beløp og datoer endres senere. Den har `utfall` i
  stedet for `redusert` og `avslatt`, og ikke `fattet`, som alltid er `true`.
- **`RefusjonsvedtakLagret` utvides, avslag får egen event.**
  `RefusjonsvedtakLagret` er det som starter fakturaen og krever
  `godkjentBelop > 0`. Avslag får `RefusjonsavslagLagret`, så
  `FakturerRefusjonIOebs` ikke må filtrere bort avslag. Å la
  `RefusjonsvedtakLagret` gjelde begge ble forkastet: en feil i filteret ville
  gitt utbetaling ved avslag.
- **To tynne handlere med felles funksjon.** En `EventHandler` lytter på én
  eventtype. `JournalfoerRefusjonsvedtaksbrev` lytter på `RefusjonsvedtakLagret`,
  og `JournalfoerRefusjonsavslagsbrev` på `RefusjonsavslagLagret`. Begge kaller
  samme private funksjon.
- **Én journalpost per vedtak.** `eksternReferanseId` er
  `<soknadId>-refusjonsvedtak-<refusjonsvedtakId>`. Et nytt refusjonskrav på
  samme sak gir nytt vedtak og ny journalpost.
- **Ny event `RefusjonsvedtaksbrevJournalfoert`** med det usladdede brevet,
  journalpost-ID og dokumentinfo-ID, slik `VedtaksbrevArbeidsgiverJournalfoert`.
  Kort 752 varsler arbeidsgiver fra den. Til da har den en no-op-handler.
- **Saksloggen** får notatet «Vedtaksbrev om refusjon journalført» med rolle
  `SYSTEM`, i samme transaksjon som eventen.
- **Titler i Joark:**
  - Godkjent og godkjent redusert: «Vedtak om refusjon av tilskudd til ekspertbistand».
  - Avslag: «Avslag på refusjonskrav for tilskudd til ekspertbistand».
- **Registreres i alle miljøer**, som `JournalfoerRefusjonsforhandsvarsel`.
  `RefusjonskravGodkjent` og `RefusjonskravAvslatt` publiseres ikke i prod, så
  handlerne får ingen eventer der før refusjon åpnes.

## Avgrensning

Ikke i dette arbeidet:

- Varsel til arbeidsgiver om vedtaket (kort 752).
- Endring av arbeidsgivers visning, utover at den bruker den felles
  byggefunksjonen.
- Distribusjon via dokdist. Arbeidsgiver leser brevet i egen løsning.
- Brev til deltaker.
- Journalføring av vedtak som er fattet i dev før deploy.
- Lagring av journalpost-ID i `refusjonsvedtak`. Den ligger i eventen.
- Endelig avslagstekst fra fag (kort 786). Avslag journalføres med dagens
  tekst til da.
- Enhet eller enhetsnavn i brevet. Eventene har dem i `sak`, men brevet
  bruker dem ikke.

## Tilnærming

```text
POST /refusjon/{kravId}/vedtak
  → RefusjonskravGodkjent(brev, sak)
      → GodkjennRefusjonskrav → RefusjonsvedtakLagret(brev, sak)
          → FakturerRefusjonIOebs (uendret)
          → JournalfoerRefusjonsvedtaksbrev
  → RefusjonskravAvslatt(brev, sak)
      → AvslaRefusjonskrav → RefusjonsavslagLagret(brev, sak)
          → JournalfoerRefusjonsavslagsbrev
  JournalfoerRefusjonsvedtaksbrev / JournalfoerRefusjonsavslagsbrev
      → RefusjonsvedtaksbrevJournalfoert + SakOppdatert
```

### 1. `RefusjonsvedtaksbrevDomain`

Ny fil `event/domain/RefusjonsvedtaksbrevDomain.kt`:

```kotlin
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
    @Serializable data class Deltaker(val navn: String, val fnr: String)
    @Serializable data class Arbeidsgiver(val navn: String, val orgnr: String)
    @Serializable data class Ekspert(val navn: String, val virksomhet: String)
    @Serializable data class Periode(val fra: String, val til: String)

    fun arkivkopi(adressebeskyttelse: SakDomain.Adressebeskyttelse?): RefusjonsvedtaksbrevDomain
}
```

- `arkivkopi` setter navn og fnr til `SLADDET_NAVN` ved `FORTROLIG` og
  `STRENGT_FORTROLIG`. Skjerming alene gir ingen sladding.
- I `TilDomain.kt`:
  - `RefusjonsvurderingsbrevData.tilRefusjonsvedtaksbrevDomain(utfall)`.
    Krever `fattet = true` og `navEnhet = null`.
  - `RefusjonsvedtaksbrevDomain.tilRefusjonsvurderingsbrevData()` med
    `fattet = true`, `navEnhet = null`, og `redusert` og `avslatt` fra `utfall`.
- Typene i `Ekspert` følger `VedtaksbrevData.Ekspert`.
- Domenetypen har ikke `navEnhet`. Arbeidsgivers visning har ingen enhet, og
  den journalførte versjonen skal ikke ha noe mer enn den.

### 2. API-et bygger brevet

- Ny felles funksjon i `Refusjonsvurderingsbrev.kt`, flyttet fra
  `RefusjonsvedtakArbeidsgiverApi.hentBrevutkastPdf`:

  ```kotlin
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
  ): RefusjonsvurderingsbrevData?
  ```

  Den henter det innvilgede tilsagnet og saksnummeret og kaller
  `refusjonsvurderingsbrevData(...)` med `navEnhet = null`,
  `saksbehandler = innstiltAvNavn` og `dato` fra `tidspunkt` i Oslo-tid. Uten
  innvilget tilsagn returnerer den null.
- `RefusjonsvedtakArbeidsgiverApi.hentBrevutkastPdf` bruker funksjonen med
  verdiene fra `hentRefusjonsvedtakForArbeidsgiver`, `fattetTidspunkt` og
  `fattet = true`. Svarene er uendret, også 404 «tilsagn ikke funnet».
- `publiserRefusjonsvedtak` leser søknaden med
  `findSoknadById(soknadId, filterForArbeidsgiver = false)` etter sjekkene, og
  bygger brevet med `krav.belopKroner`, `godkjentBelopKroner`, `utfall`,
  `begrunnelseArbeidsgiver` og `innstiltAvNavn` fra `vurdering`, `tidspunkt`
  og `fattet = true`.
- `publiserRefusjonsvedtak` leser saken med
  `hentSakDomain(sakId, behandlendeEnhetNavn)` etter sjekkene. Saksraden er
  allerede låst av `laasInnvilgetSak`, så øyeblikksbildet er det samme som
  sjekkene så. `sak.status` er `INNVILGET`.
- Ruten `/vedtak` sender `behandlendeEnhetNavn =
  kall.principal.enhetsnavn(kall.sak.behandlendeEnhet)` til
  `publiserRefusjonsvedtak`, som `BeslutterApi`. Navnet er null hvis enheten
  ikke står i tokenet til beslutter.
- Mangler søknaden, det innvilgede tilsagnet eller saken med behandlende
  enhet (`hentSakDomain` gir null), svarer API-et 409 med `kravEndret`. Ingen
  event publiseres. Det er samme regel som `BeslutterApi` har for
  `VedtakFattet`.
- Forhåndsvisningene i `SakDokumentApi` bruker funksjonen.
  `hentRefusjonsvurderingsbrevData` fjernes. `hentSaksbehandlerNavn` blir,
  fordi vedtaksbrevet på søknaden bruker den.
  - `GET …/forelopig-vurdering/brev`:
    - Saksbehandler er `innstiltAvNavn` fra vurderingen. Før innstilling er
      det navnet til den innloggede (`principal.navn`), som blir
      `innstiltAvNavn` når vurderingen sendes.
    - Datoen er `fattetTidspunkt` etter vedtak. Før vedtak er den
      `Clock.System.now()`, også til beslutning.
  - `POST …/forelopig-vurdering/forhandsvisning`: saksbehandler er
    `principal.navn`, og datoen er uendret.
  - Svarkodene er uendret.

### 3. Eventene

- `RefusjonskravGodkjent` og `RefusjonskravAvslatt` får
  `brev: RefusjonsvedtaksbrevDomain` og `sak: SakDomain`, uten standardverdi.
  `init` krever at `brev.utfall` er `utfall` (godkjent) eller `AVSLAA` (avslag).
- `RefusjonsvedtakLagret` får de samme to feltene. `GodkjennRefusjonskrav`
  kopierer dem fra `RefusjonskravGodkjent`.
- KDoc på alle fem eventene, i samme stil som `VedtakFattet`:
  - `sak` er saken slik den var da refusjonsvedtaket ble fattet, lest under
    samme lås som sjekken av versjonen. Handlere bruker den i stedet for å
    lete i projeksjonene.
  - Aktørene på eventen gjelder refusjonen: `fattetAvIdent/Navn` er
    beslutter av refusjonskravet. `innstiltAvIdent/Navn`, der eventen har dem,
    og saksbehandleren i `brev` er den som innstilte.
  - `sak.saksbehandlerIdent/Navn`, `sak.beslutterIdent/Navn` og
    `sak.vilkarsvurderinger` gjelder søknaden. De sier ikke hvem som behandlet
    refusjonskravet.
  - Eventen har fødselsnummer og navn på deltaker, identer, navn, notater fra
    vilkårsvurderingen og begrunnelser. Ingenting av dette logges utenfor
    teamLog.
- Ny `RefusjonsavslagLagret`:

  ```kotlin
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
  ) : EventData
  ```

  `init` krever `brev.utfall == AVSLAA`. `avslaRefusjonskrav` returnerer
  `LagretRefusjonsvedtak?`, og `AvslaRefusjonskrav` publiserer eventen når
  avslaget ble lagret, i samme transaksjon.
- Ny `RefusjonsvedtaksbrevJournalfoert`:

  ```kotlin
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
  ) : EventData
  ```

  `brev` er usladdet. No-op-handler til kort 752.
- Alle har `aggregateRootId = soknadId` og KDoc om aktørene og logging, se
  over.

### 4. Journalføringshandlerne

Ny fil `event/handlers/RefusjonsvedtaksbrevHandlers.kt` med
`JournalfoerRefusjonsvedtaksbrev` og `JournalfoerRefusjonsavslagsbrev`. Begge
kaller en felles funksjon med `refusjonsvedtakId`, `refusjonskravId`, `sakId`,
`soknadId`, `brev` og `sak` fra eventen:

1. Guard på `refusjonsvedtaksbrev_journalfoert`. Er den satt, `success()`.
2. Utenfor transaksjon, bare med data fra eventen:
   - `dokumentService.genererRefusjonsvurderingsbrevPdf(brev.arkivkopi(sak.adressebeskyttelse).tilRefusjonsvurderingsbrevData())`.
   - `dokArkivClient.opprettOgFerdigstillJournalpost(...)` med tittel etter
     `utfall`, `Bruker.orgnr`, fagsak fra `FagsakIdService`,
     `eksternReferanseId`, `UTGAAENDE` og `AvsenderMottaker.orgnr`.
   - Feil gir `transientError`, med `rethrowIfCancellation()`.
3. Ikke ferdigstilt gir `transientError`. Mangler `dokumentInfoId`, gir det
   `unrecoverableError`.
4. I én transaksjon: sjekk guarden igjen, publiser
   `RefusjonsvedtaksbrevJournalfoert` og `SakOppdatert`, sett guarden og tell
   `refusjon_vedtaksbrev_journalfoert_total`. Feil gir `rollback()` og
   `transientError`.

Handlerne logger bare id-er. Registreres etter `AvslaRefusjonskrav` og
`FakturerRefusjonIOebs` i `Events.kt`.

### 5. Lokal kjøring

`LocalApplication` har mock for Dokarkiv. `LokaleSaker.kt` lager refusjonseventene
med de nye feltene, der den lager dem.

### 6. Dokumentasjon

- KDoc på de fem eventene og på `RefusjonsvurderingsbrevData` («journalføres ikke
  her» fjernes).
- `event-flow.md` genereres med `EventFlowDiagram.kt`.
- `godkjenn_refusjonskrav.md` og `avsla_refusjonskrav.md` får en henvisning hit
  der de sier at brevet ikke journalføres.

### 7. Tester

Med `testApplicationWithDatabase` og mønsteret fra
`JournalfoerVedtaksbrevArbeidsgiverTest` og forhåndsvarseltestene.

- `RefusjonBeslutterTest`:
  - `RefusjonskravGodkjent` og `RefusjonskravAvslatt` i køen har brevet med
    tall og begrunnelse fra den godkjente vurderingen, `innstiltAvNavn` som
    saksbehandler, og `sak` lik `hentSakDomain` for saken, med enhetsnavnet
    fra tokenet til beslutter.
  - Brevet i eventen gir samme `RefusjonsvurderingsbrevData` som
    arbeidsgivers visning for samme vedtak.
  - `RefusjonsvedtakLagret` og `RefusjonsavslagLagret` har brevet fra
    beslutningen. Avvist beslutning gir ingen av dem.
- `RefusjonsvedtaksbrevHandlersTest`:
  - Hvert av de tre utfallene gir riktig mal og tittel, `UTGAAENDE` til orgnr,
    og én `RefusjonsvedtaksbrevJournalfoert` og én `SakOppdatert` i køen.
  - Kode 6 og 7: navn og fnr er `***********` i dataene til malen. Ikke sladdet
    uten gradering. `brev` i den nye eventen er usladdet.
  - Feil fra Gotenberg eller Dokarkiv gir `transientError` og ingen eventer.
  - Retry etter suksess gir ingen nye kall og ingen nye eventer.
- `FakturerRefusjonIOebsTest` og `RefusjonsvedtakArbeidsgiverApiTest` er grønne
  etter flyttingen og de nye feltene.
- `SakDokumentApiTest`: forhåndsvisningen av refusjonsbrevet har ingen enhet og
  `innstiltAvNavn` som saksbehandler, også når en annen har saken. Til
  beslutning er datoen dagens dato.
- Nye og utvidede eventer i `TestEventData.allEventSamples` og
  `EventDataAggregateRootIdTest`.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `event/domain/RefusjonsvedtaksbrevDomain.kt` | Ny |
| `event/domain/TilDomain.kt` | Oversettelser til og fra `RefusjonsvurderingsbrevData` |
| `event/Events.kt` | Utvidet `RefusjonskravGodkjent`, `RefusjonskravAvslatt` og `RefusjonsvedtakLagret`, to nye eventer, KDoc, registrering, no-op-handler |
| `refusjon/RefusjonBeslutterApi.kt` | Bygger brevet og leser `SakDomain` i `publiserRefusjonsvedtak`. `/vedtak` sender enhetsnavnet fra tokenet |
| `refusjon/RefusjonBeslutterDb.kt` | `avslaRefusjonskrav` returnerer `LagretRefusjonsvedtak?` |
| `refusjon/RefusjonsvedtakArbeidsgiverApi.kt` | Bruker den felles byggefunksjonen |
| `saksbehandling/SakDokumentApi.kt` | Forhåndsvisningene bruker den felles byggefunksjonen, `hentRefusjonsvurderingsbrevData` fjernes |
| `saksbehandling/Refusjonsvurderingsbrev.kt` | Felles `refusjonsvedtaksbrevData`, KDoc |
| `event/handlers/GodkjennRefusjonskrav.kt` | Kopierer brevet til `RefusjonsvedtakLagret` |
| `event/handlers/AvslaRefusjonskrav.kt` | Publiserer `RefusjonsavslagLagret` |
| `event/handlers/RefusjonsvedtaksbrevHandlers.kt` | Ny |
| `statistikk/SaksbehandlingsstatistikkProjection.kt` | Filtrerer tidligere eventer på type før deserialisering, se «Ubehandlede eventer i dev ved deploy» |
| `event/event-flow.md` | Generert |
| `test/.../LokaleSaker.kt` | Nye felt, der refusjonseventene lages |
| `test/.../RefusjonBeslutterTest.kt`, `RefusjonsvedtakArbeidsgiverApiTest.kt`, `SakDokumentApiTest.kt`, `FakturerRefusjonIOebsTest.kt` | Nye felt og tester |
| `test/.../RefusjonsvedtaksbrevHandlersTest.kt` | Ny |
| `test/.../SaksbehandlingsstatistikkProjectionTest.kt` | Gammel refusjonsrad uten de nye feltene stopper ikke statistikken |
| `test/.../TestEventData.kt`, `EventDataAggregateRootIdTest.kt` | Nye og utvidede eventer |
| `specifications/godkjenn_refusjonskrav.md`, `avsla_refusjonskrav.md` | Henvisning hit |

## Kanttilfeller og feilmodus

- **Retry etter journalføring, før eventen er publisert.** Dokarkiv gir 409 og
  samme journalpost på `eksternReferanseId`. Eventen publiseres én gang.
- **Gotenberg eller Dokarkiv nede.** `transientError` og retry. Fakturaen går
  uavhengig av journalføringen.
- **Journalposten blir ikke ferdigstilt.** `transientError`. Et nytt forsøk får
  409 og samme journalpost og kan ferdigstille.
- **Beslutningen avvises i handleren.** Ny versjon eller status gjør at
  `GodkjennRefusjonskrav` eller `AvslaRefusjonskrav` ikke lagrer. Da publiseres
  ingen vedtakshendelse, og ingenting journalføres.
- **Saksbehandler har byttet etter innstilling, eller beslutter er i en annen
  enhet.** Brevet er signert «Nav» og den som innstilte, uansett hvem som har
  saken nå. Det er det samme som arbeidsgiver ser.
- **Graderingen endres etter vedtaket.** Arkivkopien sladdes med graderingen da
  vedtaket ble fattet. Får deltaker kode 6 senere, er brevet allerede
  journalført. Det gjelder også vedtaksbrevet på søknaden.
- **Ubehandlede eventer i dev ved deploy.** `RefusjonskravGodkjent`,
  `RefusjonskravAvslatt` og `RefusjonsvedtakLagret` får påkrevde felt. Ligger en
  slik event i `event_queue` uten de nye feltene, kan den ikke leses. Vi sjekker
  at køen er tom for disse typene før deploy til dev. Handlerne leser ikke gamle
  rader i `event_log` på nytt (Anders, 2026-12-18). Saksbehandlingsstatistikken
  leser tidligere eventer for søknaden, men filtrerer på eventtype før den
  deserialiserer, så gamle refusjonsrader leses ikke der heller. Sender vi
  statistikken på nytt i dev (ny versjon av projeksjonen), leses hele loggen,
  og projeksjonen stopper på gamle refusjonsrader. Refusjon er ikke åpnet i
  prod, så det gjelder bare dev.
- **Saken mangler behandlende enhet.** Alle saker i ny flyt får enheten i
  `OpprettSak`, så det skal ikke skje. Skjer det, svarer `/vedtak` 409 og
  ingen event publiseres, slik `BeslutterApi` gjør for søknaden.
- **Enheten står ikke i tokenet til beslutter.** Da er
  `sak.behandlendeEnhetNavn` null, som i `VedtakFattet`. Brevet påvirkes ikke.
- **Vedtak fattet i dev før deploy** journalføres ikke. Handlerne finnes ikke
  da eventene ble behandlet.
- **Personopplysninger i logger.** Eventene har deltakers navn og fnr,
  begrunnelsen, identer og notater fra vilkårsvurderingen. De står i
  `event_log` og i PDF-en, ikke i applikasjonslogger eller saksloggen.

## Åpne spørsmål

Ingen.

## Rød og grønn sone

🟢 Gjør · høy risiko: brevet i eventene, sladdingen og journalføringshandlerne.
Personopplysninger og journalføring.

🟢 Gjør: flytting av byggefunksjonen, lokal kjøring, dokumentasjon og tester.

🔴 Rød sone: ingen for denne oppgaven.

Krever menneskelig review før merge.

## Ferdig når

- [ ] Godkjent, godkjent redusert og avslag gir hvert sitt journalførte brev i arbeidsgivermappa, med riktig mal og tittel
- [ ] Brevet bygges bare fra eventen og er likt arbeidsgivers visning, bortsett fra sladdingen
- [ ] Beslutters forhåndsvisning er lik det arbeidsgiver ser etter vedtaket
- [ ] Journalposten er `UTGAAENDE`, på søknadens fagsak, med `journalfoerendeEnhet` `9999`
- [ ] Deltakers navn og fnr er `***********` i det journalførte brevet ved kode 6 og 7
- [ ] Ingen dobbel journalpost eller dobbel event ved retry
- [ ] Saksloggen viser «Vedtaksbrev om refusjon journalført»
- [ ] `RefusjonsvedtaksbrevJournalfoert` har det usladdede brevet og journalposten, så kort 752 kan varsle
- [ ] Alle fem refusjonseventene har `sak` som øyeblikksbilde, og KDoc skiller aktørene på eventen fra aktørene i `sak`
- [ ] Avslag starter ingen faktura
- [ ] Navn, fnr, gradering og begrunnelse logges ikke
- [ ] `event-flow.md` er generert, og KDoc og de berørte specene er oppdatert
- [ ] `mvn -B package` er grønn
