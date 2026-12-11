# Søknad trukket tilbake og søknad avvist

Trello:

- Kort 739, [Søknad trukket tilbake](https://trello.com/c/SyXB58aF/739-s%C3%B8knad-trukket-tilbake)
  (kort-ID `6b06857fd4397f8662726bbe`)
- Kort 740, [Søknad avvist](https://trello.com/c/QPzCH0td/740-s%C3%B8knad-avvist)
  (kort-ID `6b0686b07412581233863386`)

Kortene løses sammen fordi flyten er den samme. Bare tekstene, fargene og årsaken er forskjellige.

Henger sammen med:

- [beslutter_vedtak.md](beslutter_vedtak.md). `VedtakFattet` og `FattVedtak` er mønsteret for
  eventen og for lagringen. Ken bestemte 2026-10-14 at trekking får en egen søknadsstatus når den kommer.
- [journalfor_vedtaksbrev_arbeidsgiver.md](journalfor_vedtaksbrev_arbeidsgiver.md) og
  [vedtaksbrev_deltaker.md](vedtaksbrev_deltaker.md). Mønsteret for journalføring og utsending.
- [varsle_arbeidsgiver_vedtak.md](varsle_arbeidsgiver_vedtak.md). Mønsteret for beskjed og saksstatus
  på notifikasjonsplattformen.
- [vis_vedtak_arbeidsgiver.md](vis_vedtak_arbeidsgiver.md). Mønsteret for visningen hos arbeidsgiver.
- [tildel_meg_sak.md](tildel_meg_sak.md). Skissen der viste allerede gruppen «Avslutt behandling» i
  «Meny». Den ble holdt utenfor da.

## Mål

Saksbehandleren skal kunne avslutte behandlingen av en søknad uten vedtak, på to måter:

1. **Trukket tilbake (kort 739).** Arbeidsgiveren (eller deltakeren) har sagt fra til Nav at de vil
   trekke søknaden.
2. **Avvist (kort 740).** Søknaden skulle ikke vært sendt inn, for eksempel fordi deltakeren ikke var
   informert. Nav behandler den ikke og fatter ikke vedtak. Avvisningen er ikke et enkeltvedtak og
   kan ikke påklages.

I begge tilfeller:

- Saksbehandleren skriver én tekst til deltakeren og én til arbeidsgiveren, ser brevene og
  registrerer.
- Brevet til deltakeren journalføres som utgående på personmappen og sendes med dokdist.
- Brevet til arbeidsgiveren journalføres som utgående på arbeidsgivermappen. Arbeidsgiveren får en
  beskjed på notifikasjonsplattformen, og saken der settes til ferdig.
- Arbeidsgiveren ser ny status, både på søknaden og i listen over søknader, og kan åpne brevet.
- Saken får ny status og forsvinner fra oppgavelisten.

## Beslutninger og innspill

| Kilde | Innhold |
|-------|---------|
| Kort 739, beskrivelse | Saksbehandleren kan bare sette en søknad som trukket før det er fattet vedtak. Arbeidsgiveren og deltakeren mister klageretten når søknaden trekkes. |
| Kort 739, beskrivelse | Arbeidsgiveren kan ikke trekke søknaden selv ennå. Det støttes bare fra saksbehandlingsløsningen i første omgang. |
| Kort 740, beskrivelse | Søknaden kan bare avvises før det er fattet vedtak. Saksbehandleren behandler ikke søknaden ordinært og fatter ikke vedtak om innvilgelse eller avslag. |
| Kort 740, beskrivelse | Avvisningen er ikke et vedtak, men brevene journalføres som utgående post. |
| Begge kort, beskrivelse | Utgående brev journalføres i Gosys for deltakeren (personmappen) og arbeidsgiveren (arbeidsgivermappen). Arbeidsgiveren varsles med en beskjed på notifikasjonsplattformen, og deltakeren med dokdist. |
| Kort 739, beskrivelse | Arbeidsgiveren ser statusen «Søknaden trukket tilbake» med oransje bakgrunn. Brevet ligger i et lukket ekspanderbart kort med tittelen «Nav har registrert at søknaden er trukket tilbake». I søknadslisten vises «Trukket tilbake» og tidspunkt i en oransje tag. |
| Kort 740, beskrivelse | Arbeidsgiveren ser statusen «Søknaden avvist» med rød bakgrunn. Brevet ligger i et lukket ekspanderbart kort med tittelen «Nav har avvist søknaden». I søknadslisten vises «Avvist» og tidspunkt i en rød tag. |
| Kort 739, kommentarer fra Hanna, 2026-11-27 | Utkast til brevene om trukket søknad, til arbeidsgiveren og til deltakeren. «Venter på godkjenning». Se *Brevene*. |
| Kort 740, kommentarer fra Hanna, 2026-11-27 | Utkast til brevene om avvist søknad, til arbeidsgiveren og til deltakeren. «Venter på Espen og Ida» og «venter på godkjenning». Se *Brevene*. |
| Begge kort, sjekkliste | «Hvordan det ser ut for saksbehandler» og «for arbeidsgiver» er ferdige. «Infoskrivet til deltaker og arbeidsgiver» er ikke ferdig. |
| Ken, 2026-10-14 (`beslutter_vedtak.md`) | `avlyst` fra Arena betyr avslått eller trukket. I ny løsning får trekking en egen status, lagt til eksplisitt. |
| Anders, 2026-12-10 (review av spec-en) | Brevtekstene fra Hanna er godkjent. |
| Anders, 2026-12-10 (review av spec-en) | Saksbehandleren skal kunne avslutte en sak som ligger hos beslutteren (`TIL_BESLUTNING`). |
| Anders, 2026-12-10 (review av spec-en) | Taggen i søknadslisten viser innsendingstidspunktet, som for de andre statusene. |
| Anders, 2026-12-10 (review av spec-en) | Brevet til deltakeren sendes med distribusjonstypen `ANNET` hos dokdist, både for trukket og avvist. |
| Anders, 2026-12-11 (review av delproblem 1) | `SettAvlystSoknadStatus` og avlysning fra Arena gjelder bare saker fra Arena. Saker i det nye saksbehandlingssystemet påvirkes ikke, så handleren endres ikke. |
| Anders, 2026-12-11 (review av delproblem 1) | De nye statusene heter `SOKNAD_TRUKKET` og `SOKNAD_AVVIST` i saksstatus, årsak og domene. Søknadsstatusene forblir `trukket` og `avvist`. |
| Anders, 2026-12-11 (review av delproblem 1) | Tekstene lagres i en egen tabell. Raden lagres av `LagreSoknadAvsluttetUtenVedtak`, som også oppdaterer sak- og søknadsstatus. |
| Anders, 2026-12-11 (review av delproblem 1) | Saksbehandlerens handling heter «avslutt uten vedtak» i kode og spec: `AvsluttUtenVedtak`/`avsluttUtenVedtak` i Kotlin, `/avslutt-uten-vedtak` i URL-ene og tabellen `soknad_avsluttet_uten_vedtak`. |
| Anders, 2026-12-11 (review av delproblem 1) | `LagreSoknadAvsluttetUtenVedtak` er eneste handler for `SoknadAvsluttetUtenVedtak` og publiserer `SoknadAvsluttetUtenVedtakLagret`, som de andre handlerne lytter på. Vi skal ikke ha avhengigheter mellom handlere. |

Kortene har ingen vedlegg.

### Valg i spec-en

Disse er ikke avklart på kortene. De er valgt her og kan endres i review:

- **Én event for begge, med årsak.** `SoknadAvsluttetUtenVedtak` har `arsak` `SOKNAD_TRUKKET` eller
  `SOKNAD_AVVIST`. Alt annet er likt, så to eventer ville gitt dobbelt så mange handlere med samme kode.
  Navnet unngår «avsluttet» alene, fordi `Saksstatus.AVSLUTTET` og kort 753 gjelder saken etter
  utbetaling.
- **Ingen beslutter.** Kortene sier at saksbehandleren gjør det, og skissene viser ikke noe steg hos
  beslutteren. Eventen publiseres direkte fra API-et, som `VedtakFattet` publiseres fra `BeslutterApi`.
- **Bare saker som er `UNDER_BEHANDLING` eller `TIL_BESLUTNING`, og bare saksbehandleren på saken.**
  Saken beholder saksbehandleren mens den ligger hos beslutteren, så det er samme sjekk i begge
  statusene (Anders, 2026-12-10). Beslutteren kan ikke avslutte. En sak som er `OPPRETTET`, må
  tildeles først.
- **To nye saksstatuser: `SOKNAD_TRUKKET` og `SOKNAD_AVVIST`.** De er sluttilstander som `AVSLATT`. Saken får ingen
  oppgave og kan ikke tildeles.
- **To nye søknadsstatuser: `trukket` og `avvist`**, som Ken bestemte for `avslatt`. `avlyst` fra Arena
  beholder betydningen «trukket eller avslått».
- **Lagringen gjør alt i én transaksjon.** `LagreSoknadAvsluttetUtenVedtak` setter saksstatus, lagrer raden i
  `soknad_avsluttet_uten_vedtak`, setter søknadsstatus og publiserer `SakOppdatert`. For vedtak er
  søknadsstatusen en egen handler. Her er det ikke noen grunn til å skille dem, og da kan ikke
  søknaden og saken bli uenige.
- **Arbeidsgiveren ser avslutningen uten vedtak fra `soknad_avsluttet_uten_vedtak`.** Brevet bygges fra raden når
  arbeidsgiveren åpner det, slik `VedtaksbrevApi` bygger fra `vedtaksbrev`. Vi trenger ingen egen
  brevtabell, fordi raden har alt brevet viser.
- **Brevene bygges bare fra eventen** i handlerne, slik vedtaksbrevene gjør.
  `SoknadAvsluttetUtenVedtakLagret` har søknaden og saken (`SoknadDomainV2`, `SakDomain`), som `VedtakFattet`.
- **Brevet til arbeidsgiveren sladdes ved kode 6 og 7**, som vedtaksbrevet. Brevet til deltakeren
  sladdes ikke.
- **Varselet til arbeidsgiveren sendes når brevet er journalført**, som ved vedtak. Da finnes brevet i
  arkivet når arbeidsgiveren får beskjeden.
- **Dokdist med distribusjonstypen `ANNET`.** Brevet er ikke et vedtak. `ANNET` brukes også for kopien
  av søknaden. Bestemt av Anders, 2026-12-10.
- **Registreres i alle miljøer, uten feature toggle.** Saksrutene er ikke åpnet i prod. Det følger
  `VedtakFattet`.

## Figma

Fil `lvEwrzOupYmavMI2QmsMPI` (Ekspertbistand). Lest med Figma MCP 2026-12-10.

### Trukket tilbake (kort 739)

| Node | Lenke | Viser |
|------|-------|-------|
| `1348:19670` | [meny](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1348-19670) | «Meny» åpen. Gruppen «Avslutt behandling» med chevron, med «Avvis søknad» og «Søknad trukket tilbake». Saken viser vilkårsvurderingen. |
| `1348:19793` | [fyll ut](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1348-19793) | Høyre kolonne byttet ut. Oransje varsel «Søknaden er trukket tilbake»: «Arbeidsgiver eller deltaker har tatt kontakt med Nav og ønsker å trekke søknaden.» To tekstfelt: «Deltaker - tilpass informasjonen» og «Arbeidsgiver - tilpass informasjonen», begge med «Teksten blir synlig i brevet til …». Knappene «Avbryt» og «Forhåndsvis brev». |
| `1348:19901` | [forhåndsvis](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1348-19901) | Samme varsel. Tekstfeltene er låst (hengelås). To brevminiatyrer med lenke til forhåndsvisning. Knappene «Forrige» og «Registrer søknaden som trukket tilbake». |
| `1348:20125` | [bekreftelse](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1348-20125) | Grønn hake, «Søknaden er trukket tilbake», «Arbeidsgiver og deltaker vil få varsel om registreringen». Tabell med «Beslutt», «Arbeidsgiver» og «Deltakere». «Tilbake til liste av saker». |
| `1348:21021` | [visning](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1348-21021) | Saken etterpå. Høyre kolonne: «Søknaden er registrert som trukket tilbake av <saksbehandler> <dato>», varselet, de låste tekstfeltene og de to brevene. Ingen vilkårsvurdering. |
| `1347:19257` | [arbeidsgiver](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1347-19257) | Arbeidsgiverens side. Oransje banner «Søknad trukket tilbake». Nøkkeldata (tiltaksperiode, deltaker, ekspert, arbeidsgiver, søkt beløp). Kortet «Nav har registrert at søknaden er trukket tilbake.» med dato og pilikon, og kortet «Søknad sendt inn». |

### Avvist (kort 740)

| Node | Lenke | Viser |
|------|-------|-------|
| `1339:12826` | [meny](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1339-12826) | Som `1348:19670`, men det andre valget heter «Søknad trukket». |
| `1339:13200` | [fyll ut](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1339-13200) | Rødt varsel «Avvis søknaden»: «Når søknaden ikke skulle vært sendt inn, for eksempel fordi nødvendige forutsetninger for søknad ikke er oppfylt. Arbeidsgiver får ikke klagerett.» Tekstfeltene «Deltaker - tilpass begrunnelse» og «Arbeidsgiver - tilpass begrunnelse». «Avbryt» og «Forhåndsvis brev». |
| `1339:14019` | [forhåndsvis](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1339-14019) | Låste tekstfelt, to brev, «Forrige» og «Avvis søknad». |
| `826:28315` | [bekreftelse](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=826-28315) | «Søknad avvist», «Arbeidsgiver og deltaker vil få varsel om beslutningen». Tabell med «Beslutt: Avvise søknad», arbeidsgiver og deltaker. |
| `1339:14370` | [visning](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1339-14370) | «Søknaden avvist av <saksbehandler> <dato>», varselet, låste tekstfelt og brevene. |
| `1346:18844` | [arbeidsgiver](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1346-18844) | Rødt banner «Søknad avvist». Kortet «Nav har avvist søknaden» med dato og pilikon, og «Søknad sendt inn». |

### Avvik i skissene

Disse følger vi ikke, eller tolker slik:

- **Navnet på menyvalget.** `1348:19670` sier «Søknad trukket tilbake», `1339:12826` sier «Søknad
  trukket». Vi bruker «Søknad trukket tilbake».
- **Bekreftelsen for trukket** viser «Beslutt: Avvise søknad». Det er kopiert fra avvisningen. Vi viser
  «Trekke søknad». Raden heter «Beslutning», ikke «Beslutt».
- **Bekreftelsessidene** har toppfeltet til en beslutter og en enhetsvelger. Det er gjenbrukte rammer.
  Vi bruker sidehodet saksbehandleren allerede har.
- **Begge brevlenkene** heter «Forhåndsvis Informasjonsbrev til - deltakere». Den andre gjelder
  arbeidsgiveren. Brevminiatyrene er plassholdere.
- **Tiltaksperioden hos arbeidsgiveren.** Den settes i vedtaket, og her er det ikke noe vedtak. Vi viser
  ikke raden. Se *Åpne spørsmål*.
- **Chevron på menygruppen.** Aksel `ActionMenu.Group` kan ikke legges sammen. Vi bruker en vanlig
  gruppe med etiketten «Avslutt behandling», som «Behandling» i dag.

## Avgrensning

- At arbeidsgiveren trekker søknaden selv (kort 739: «Vi venter med det»).
- Trekking eller avvisning etter vedtak, og omgjøring av en trukket eller avvist søknad.
- Arena-saker. Bare kilde `EKSPERTBISTAND`.
- Tiltaksgjennomføringen i Arena. Vedtak oppdaterer den ikke i dag, og det gjør ikke dette heller.
- Tiltakshistorikken og OeBS. Begge starter først ved innvilget vedtak, så det finnes ingenting å
  rydde.
- `SakProjection`. Den bygger ikke vedtak på nytt i dag, og bygger heller ikke dette på nytt.

## Tilnærming

🔴 Rød sone: saken avsluttes uten vedtak, og brev med begrunnelse går til deltakeren og
arbeidsgiveren. Hvem som får avslutte, i hvilken status, og at brevet går til riktig mottaker bare én
gang, må kontrolleres manuelt i review.

```
POST /api/saksbehandling/v1/saker/{sakId}/avslutt-uten-vedtak
  └─> SoknadAvsluttetUtenVedtak
        └─ LagreSoknadAvsluttetUtenVedtak ─> sak SOKNAD_TRUKKET/SOKNAD_AVVIST, soknad_avsluttet_uten_vedtak, søknad trukket/avvist, SakOppdatert
              └─> SoknadAvsluttetUtenVedtakLagret
                    ├─ JournalfoerAvsluttUtenVedtakBrevDeltaker ─> AvsluttUtenVedtakBrevDeltakerJournalfoert + SakOppdatert
                    │     └─ DistribuerAvsluttUtenVedtakBrevDeltaker ─> AvsluttUtenVedtakBrevDeltakerDistribuert ─> noop
                    ├─ JournalfoerAvsluttUtenVedtakBrevArbeidsgiver ─> AvsluttUtenVedtakBrevArbeidsgiverJournalfoert + SakOppdatert
                    │     └─ VarsleArbeidsgiverSoknadAvsluttet ─> ArbeidsgiverVarsletSoknadAvsluttet + SakOppdatert ─> noop
                    └─ (projeksjon) SaksbehandlingsstatistikkProjection

`LagreSoknadAvsluttetUtenVedtak` er eneste handler for `SoknadAvsluttetUtenVedtak`. Alle andre handlere lytter på
`SoknadAvsluttetUtenVedtakLagret`, som bare publiseres når lagringen godtok eventen. Ingen handler
sjekker hva en annen handler har gjort.
```

### 1. Statuser

- `Saksstatus` og `SakDomain.Status`: `SOKNAD_TRUKKET` og `SOKNAD_AVVIST`.
- `oppgavetype(...)`: `null` for begge, som `AVSLATT`.
- Andre `when` over `Saksstatus` behandler dem som `AVSLATT`: tildeling og overtakelse avvises,
  vilkår og foreløpig vedtak kan ikke endres, og sluttrapport og refusjon er ikke mulig.
- `SoknadStatus`: `trukket` og `avvist`.

### 2. Eventen

`event/Events.kt`:

```kotlin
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
    override val aggregateRootId: String get() = soknadId

    @Serializable
    enum class Arsak { SOKNAD_TRUKKET, SOKNAD_AVVIST }
}
```

```kotlin
@Serializable
@SerialName("soknadAvsluttetUtenVedtakLagret")
data class SoknadAvsluttetUtenVedtakLagret(
    // Samme felt som SoknadAvsluttetUtenVedtak. sak og soknad har statusene etter lagringen.
) : EventData {
    override val aggregateRootId: String get() = soknadId
}
```

KDoc: `SoknadAvsluttetUtenVedtak` publiseres av `AvsluttUtenVedtakApi` og konsumeres bare av
`LagreSoknadAvsluttetUtenVedtak`. `SoknadAvsluttetUtenVedtakLagret` publiseres av `LagreSoknadAvsluttetUtenVedtak` i samme
transaksjon som lagringen, som `TilsagnsdataLagret`, og konsumeres av brev- og varselhandlerne. Tekstene og søknaden kan ha helseopplysninger og skal ikke logges.

### 3. API for saksbehandleren

`saksbehandling/AvsluttUtenVedtakApi.kt`, med samme tilgangssjekker som `ForelopigVedtakApi`: rollen
`SAKSBEHANDLER`, enheten, Tilgangsmaskinen, kilde `EKSPERTBISTAND` og at innlogget er saksbehandler
på saken.

| Rute | Hva |
|------|-----|
| `POST /saker/{sakId}/avslutt-uten-vedtak` | Låser sakraden og sjekker at saken er `UNDER_BEHANDLING` eller `TIL_BESLUTNING`. Publiserer eventen og svarer 202. Ellers 409 `SAK_UGYLDIG_STATUS`. |
| `POST /saker/{sakId}/avslutt-uten-vedtak/forhandsvisning?mottaker=` | PDF av brevet med tekstene i kroppen, dato i dag. Krever `UNDER_BEHANDLING` eller `TIL_BESLUTNING`. |
| `GET /saker/{sakId}/avslutt-uten-vedtak/brev/{mottaker}` | PDF av det registrerte brevet, bygd fra `soknad_avsluttet_uten_vedtak`. 404 uten avslutning uten vedtak. Krever bare lesetilgang til saken, som `/forelopig-vedtak/brev`. |

Brevrutene ligger i `SakDokumentApi.kt` sammen med brevene på foreløpig vedtak, så de bruker de samme hjelperne for tilgang, mottaker og PDF-svar. Filnavnet er `soknad-trukket-{mottaker}.pdf` eller `soknad-avvist-{mottaker}.pdf`.

Kroppen: `{ arsak, tekstDeltaker, tekstArbeidsgiver }`. Begge tekstene trimmes og er påkrevd. Lengden
sjekkes med `valider` (`MAKS_TEKST_LENGDE`). Tekstene logges ikke.

`SakDetaljer` får `avsluttUtenVedtak: AvsluttUtenVedtakDTO?` med årsak, tekstene, navnet på saksbehandleren og
tidspunktet.

### 4. Lagring

Ny tabell, `V48__soknad_avsluttet_uten_vedtak.sql`:

```sql
CREATE TABLE soknad_avsluttet_uten_vedtak
(
    sak_id                UUID        PRIMARY KEY REFERENCES sak (sak_id) ON DELETE CASCADE,
    arsak                 TEXT        NOT NULL CHECK (arsak IN ('SOKNAD_TRUKKET', 'SOKNAD_AVVIST')),
    tekst_deltaker        TEXT        NOT NULL,
    tekst_arbeidsgiver    TEXT        NOT NULL,
    avsluttet_av_ident    TEXT        NOT NULL,
    avsluttet_av_navn     TEXT        NOT NULL,
    tidspunkt             TIMESTAMPTZ NOT NULL
);
```

`LagreSoknadAvsluttetUtenVedtak` lytter på eventen. I én transaksjon, med idempotensvakt:

1. Betinget `UPDATE sak SET status = SOKNAD_TRUKKET|SOKNAD_AVVIST WHERE status IN ('UNDER_BEHANDLING',
   'TIL_BESLUTNING')`. Ble ingen rad endret, er eventen avvist. Da logges det, vakten settes og ingenting annet skjer.
2. Raden med tekstene settes inn i `soknad_avsluttet_uten_vedtak`.
3. Søknaden settes til `trukket` eller `avvist` fra `innsendt`, med ny `arbeidsgiverTilgangTil`, som
   `SettSoknadStatusVedtakFattet`.
4. `SoknadAvsluttetUtenVedtakLagret`, med `sak` og `soknad` oppdatert til de nye statusene.
5. `SakOppdatert` med rollen `SAKSBEHANDLER`: «Søknaden er trukket tilbake» eller «Søknaden er avvist».

### 5. Brevene

`saksbehandling/AvsluttUtenVedtakBrev.kt`:

```kotlin
@Serializable
data class AvsluttUtenVedtakBrevData(
    val dato: String,
    val deltaker: VedtaksbrevData.Deltaker,
    val arbeidsgiver: VedtaksbrevData.Arbeidsgiver,
    val tekst: String,
)
```

- `avsluttUtenVedtakBrevMal(arsak, mottaker)`: `trukketDeltaker`, `trukketArbeidsgiver`, `avvistDeltaker`
  og `avvistArbeidsgiver`.
- `SoknadAvsluttetUtenVedtakLagret.avsluttUtenVedtakBrev(mottaker)`: bygd bare fra eventen som brevhandlerne lytter på, dato fra `tidspunkt`
  i Oslo-tid.
- `DokumentService.genererAvsluttUtenVedtakBrevPdf(arsak, mottaker, data)`.
- Sladdingen bruker samme regel som `sladdVedAdressebeskyttelse`.

Fire nye maler i `resources/dokumentmaler/templates/`, med felles topp og bunn som vedtaksbrevene.
Tekstene er Hannas tekster fra kort 739 og 740 (2026-11-27), godkjent (Anders, 2026-12-10).
Fritekstfeltet er `tekst`.

| Mal | Overskrift | Merknad |
|-----|------------|---------|
| `trukketArbeidsgiver` | «Søknaden er trukket tilbake» | Telefon 55 55 33 36, lenke til `nav.no/arbeidsgiver/ekspertbistand` |
| `trukketDeltaker` | «Søknaden er trukket tilbake» | Innledning om hvorfor deltakeren får brevet. Telefon 55 55 33 33, `nav.no/ekspertbistand` og `nav.no/kontakt` |
| `avvistArbeidsgiver` | «Søknad om tilskudd til ekspertbistand er avvist» | Fritekst under «Begrunnelse for avvisningen:». Ikke klagerett |
| `avvistDeltaker` | «Søknad om tilskudd til ekspertbistand er avvist» | Som over, med innledningen til deltakeren |

Ingen av utkastene har hilsen, så malene har ingen. Felles avsnitt ligger i `felles/avsluttUtenVedtak*.hbs`. Lenkene er skrevet som `https://www.nav.no/…`, som malreglene krever.

### 6. Journalføring og utsending til deltakeren

`JournalfoerAvsluttUtenVedtakBrevDeltaker` følger `JournalfoerVedtaksbrevDeltaker`:

1. Lytter på `SoknadAvsluttetUtenVedtakLagret`. Vakt på `avslutt_uten_vedtak_brev_deltaker_journalfoert`.
2. PDF og journalpost:

   | Felt | Verdi |
   |------|-------|
   | `journalposttype` | `UTGAAENDE` |
   | `bruker`, `avsenderMottaker` | Fødselsnummeret til deltakeren |
   | `tittel` | «Søknad om ekspertbistand er trukket tilbake» eller «Søknad om ekspertbistand er avvist» |
   | `sak` | Søknadens `FagSak` |
   | `eksternReferanseId` | `"<soknadId>-avslutt-uten-vedtak-brev-deltaker"` |

3. I én transaksjon: `AvsluttUtenVedtakBrevDeltakerJournalfoert`, `SakOppdatert` (`SYSTEM`, «Brev til
   deltaker journalført») og vakten.

`AvsluttUtenVedtakBrevDeltakerJournalfoert` har `sakId`, `soknadId`, `arsak`, `journalpostId`, `dokumentInfoId` og
`tidspunkt`. Brevet kan bygges på nytt fra `SoknadAvsluttetUtenVedtakLagret`, så eventen har ikke brevdataene.

`DistribuerAvsluttUtenVedtakBrevDeltaker` følger `DistribuerVedtaksbrevDeltaker`, med distribusjonstypen
`ANNET` og `KJERNETID`. 409 er suksess. Publiserer `AvsluttUtenVedtakBrevDeltakerDistribuert`, som får en
noop-handler. Ingen `SakOppdatert`.

### 7. Journalføring og varsling til arbeidsgiveren

`JournalfoerAvsluttUtenVedtakBrevArbeidsgiver` lytter på `SoknadAvsluttetUtenVedtakLagret` og følger `JournalfoerVedtaksbrevArbeidsgiver`: orgnr som
`bruker` og `avsenderMottaker`, sladdet navn ved kode 6 og 7, samme titler som over og
`eksternReferanseId = "<soknadId>-avslutt-uten-vedtak-brev-arbeidsgiver"`. Publiserer
`AvsluttUtenVedtakBrevArbeidsgiverJournalfoert` (sakId, soknadId, årsak, virksomhetsnummer, virksomhetsnavn, journalpostId,
dokumentInfoId, tidspunkt) og `SakOppdatert` («Brev til arbeidsgiver journalført»). Brevet til arbeidsgiveren har
ikke deltakers navn i dag, men sladdingen gjøres likevel, så den gjelder hvis malen endres.

`VarsleArbeidsgiverSoknadAvsluttet` følger `VarsleArbeidsgiverVedtakFattet`, med tre vakter:

| Felt | Trukket | Avvist |
|------|---------|--------|
| Beskjed, `eksternId` | `"<soknadId>-avsluttet"` | samme |
| Beskjed, tekst | «Søknaden om ekspertbistand er trukket tilbake.» | «Søknaden om ekspertbistand er avvist.» |
| Beskjed, lenke | `avsluttetLenke(soknadId)` | samme |
| Eksternt varsel | Tittel og tekst som ved vedtak | samme |
| Saksstatus | `FERDIG`, «Søknad trukket tilbake» | `FERDIG`, «Søknad avvist» |
| `nyLenkeTilSak` | `kvitteringsLenkeV2(soknadId)` | samme |

Publiserer `ArbeidsgiverVarsletSoknadAvsluttet` med varselet (`ArbeidsgiverVarselDomain`) og
`SakOppdatert` («Arbeidsgiver varslet»). Eventen får en noop-handler.

### 8. API for arbeidsgiveren

`soknad/AvsluttUtenVedtakArbeidsgiverApi.kt`, med samme tilgang som `VedtaksbrevApi`: søknaden (404), Altinn
(403), så avslutningen uten vedtak (404).

| Rute | Hva |
|------|-----|
| `GET /api/soknad/v1/{id}/avslutt-uten-vedtak` | `{ arsak, dato, deltakerNavn, virksomhetsnavn, soknadssum }` |
| `GET /api/soknad/v1/{id}/avslutt-uten-vedtak/brev-pdf` | Brevet til arbeidsgiveren, usladdet, som vedlegg |

`arsak` er `SOKNAD_TRUKKET` eller `SOKNAD_AVVIST`, som i saksbehandlernes API. `dato` er brevdatoen, og
`soknadssum` er formatert som i brevene. Brevet bygges fra `soknad_avsluttet_uten_vedtak` og søknaden med
`AvsluttUtenVedtakDTO.brev`, som også `SakDokumentApi` bruker, og heter `soknad-trukket-arbeidsgiver.pdf` eller
`soknad-avvist-arbeidsgiver.pdf`. Det publiseres ingen event om at brevet er vist. Som `VedtaksbrevApi` er rutene
bare slått på utenfor prod.

### 9. Saksbehandlingsløsningen

Aksel-versjon: `@navikt/ds-react` `^8.16.1`. Komponentene er slått opp med Aksel MCP 2026-12-10.

**Meny (`Tildeling.tsx`).** Ny `ActionMenu.Group` med `label="Avslutt behandling"` og to
`ActionMenu.Item`: «Avvis søknad» og «Søknad trukket tilbake». De vises bare når innlogget er
saksbehandler på saken, saken er `UNDER_BEHANDLING` eller `TIL_BESLUTNING` og kilden er
`EKSPERTBISTAND`. Valget setter
`avsluttUtenVedtak: { sakId, arsak }` i `SakPage`.

**Skjema (`components/avslutt-uten-vedtak/AvsluttUtenVedtakSkjema.tsx`).** Erstatter høyre kolonne (`kontroll`) mens
det er åpent.

- `LocalAlert` med `status="warning"` (trukket) eller `status="error"` (avvist),
  `LocalAlert.Header`/`Title`/`Content` med tekstene fra skissen.
- To `Textarea` med `label` og `description` fra skissen. Feilmelding når feltet er tomt.
- «Avbryt» (`Button variant="secondary"`) lukker skjemaet. «Forhåndsvis brev» (`Button`) låser
  feltene.
- Ved forhåndsvisning: `Textarea readOnly` (Aksel viser hengelås), to `PdfForhandsvisning` fra
  `POST …/avslutt-uten-vedtak/forhandsvisning`. Som for vedtaksbrevene er lenketeksten filnavnet:
  «Informasjonsbrev til deltaker.pdf» og «Informasjonsbrev til arbeidsgiver.pdf». «Forrige» åpner feltene igjen. «Registrer søknaden som trukket tilbake» eller
  «Avvis søknad» sender.
- Feil fra API-et vises i en `LocalAlert status="error"` over knappene. 409 sier at saken har endret
  status.

**Bekreftelse.** `Kvitteringsvisning` fra `ForelopigVedtakKvittering.tsx`:

| | Trukket | Avvist |
|---|---------|--------|
| Tittel | «Søknaden er trukket tilbake» | «Søknad avvist» |
| Tekst | «Arbeidsgiver og deltaker vil få varsel om registreringen» | «Arbeidsgiver og deltaker vil få varsel om beslutningen» |
| Rader | Beslutning: «Trekke søknad», Arbeidsgiver, Deltakere | Beslutning: «Avvise søknad», Arbeidsgiver, Deltakere |

**Visning etterpå.** Når `sak.avsluttUtenVedtak` finnes, viser høyre kolonne `AvsluttUtenVedtakVisning` i stedet
for fanene «Vilkårsvurdering» og «Vedtak»: `Heading` «Søknaden er registrert som trukket tilbake av
<navn> <dato>» eller «Søknaden avvist av <navn> <dato>», varselet, de låste tekstfeltene og brevene fra
`GET …/avslutt-uten-vedtak/brev/{mottaker}`.

**Oversikten.** `SOKNAD_TRUKKET` («Trukket tilbake») og `SOKNAD_AVVIST` («Avvist») i statusnavnene og i
`ferdigeSaksstatuser`.

**Mock.** `mocks/handlers.ts` får rutene, og en sak i hver status.

### 10. Arbeidsgiverens side

**Ny side `v2/pages/AvsluttetSoknadPage.tsx`** på `/v2/skjema/:id/avsluttet`. Den bygges som
`VedtakPage`:

- `Box` med `background="warning-moderate"` (trukket) eller `"danger-moderate"` (avvist), og
  `Heading` «Søknad trukket tilbake» eller «Søknad avvist».
- `Nokkeldata` med deltaker, ekspert, arbeidsgiver og søkt beløp.
- `ExpansionCard` lukket, med `ArrowRedoIcon`, tittelen «Nav har registrert at søknaden er trukket
  tilbake.» eller «Nav har avvist søknaden», og datoen. Innholdet er `PdfForhandsvisning` av brevet,
  hentet først når kortet åpnes.
- `SoknadSendtInnKort`.

`KvitteringPage` sender videre til siden når søknadsstatusen er `trukket` eller `avvist`, slik den
sender til vedtakssiden. `avsluttetLenke` i backend peker hit.

**Søknadslisten (`features/soknad/soknader.ts`).** `resolveStatusTag`:

- `trukket`: «Trukket tilbake», `variant: "warning"`
- `avvist`: «Avvist», `variant: "error"`

Tidspunktet i taggen er innsendingstidspunktet, som for de andre statusene (Anders, 2026-12-10).
Listen bruker de gamle `Tag`-variantene i dag. Å flytte den til `variant` + `data-color` er ikke en
del av denne jobben.

### 11. Saksstatistikk

`SaksbehandlingsstatistikkProjection` tar med `SoknadAvsluttetUtenVedtak`: status `AVSLUTTET`,
`ferdigbehandlet_tid` og nye `StatistikkResultat`, `TRUKKET` og `AVVIST`. Projeksjonen speiler vakten
i `LagreSoknadAvsluttetUtenVedtak`: saken må være `UNDER_BEHANDLING` eller `TIL_BESLUTNING`.

### 12. Oppsett og dokumentasjon

- `Events.kt`: de fem nye eventene med KDoc, registrering av handlerne og de to noop-handlerne.
- `event-flow.md`: genereres med `EventFlowDiagram`.
- `TestEventData.allEventSamples` og `EventDataAggregateRootIdTest`: de nye eventene.
- `LocalApplication`: ingen endring. Mockene for dokarkiv, dokdist og notifikasjonsplattformen finnes.

## Delproblemer

1. **Statuser, event og lagring (backend).** Statusene, `SoknadAvsluttetUtenVedtak`, `SoknadAvsluttetUtenVedtakLagret`,
   `soknad_avsluttet_uten_vedtak`, `LagreSoknadAvsluttetUtenVedtak`, `POST /avslutt-uten-vedtak`, `SakDetaljer.avsluttUtenVedtak` og tester.
2. **Brevene (backend).** Malene, `AvsluttUtenVedtakBrev.kt`, forhåndsvisning og registrert brev for
   saksbehandleren, og tester.
3. **Deltakeren (backend).** Journalføring, utsending og tester.
4. **Arbeidsgiveren (backend).** Journalføring, varsling, API for arbeidsgiveren og tester.
5. **Saksbehandlingsløsningen (frontend).** Meny, skjema, forhåndsvisning, bekreftelse, visning,
   oversikt, mock og tester.
6. **Arbeidsgiverens side (frontend).** Ny side, videresending, tag i listen og tester.
7. **Saksstatistikk.** Projeksjonen og tester.

`event-flow.md` genereres på nytt i hvert steg som endrer eventene.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `backend/.../event/domain/SakDomain.kt`, `saksbehandling/Db.kt`, `saksbehandling/Oppgavetype.kt` | Nye statuser |
| `backend/.../soknad/Api.kt` | `SoknadStatus`, `avsluttetLenke` |
| `backend/.../event/Events.kt` | Fem eventer, registrering |
| `backend/.../saksbehandling/AvsluttUtenVedtakApi.kt` | Ny |
| `backend/.../saksbehandling/AvsluttUtenVedtakBrev.kt` | Ny |
| `backend/.../saksbehandling/SakApi.kt` | `avsluttUtenVedtak` i `SakDetaljer` |
| `backend/.../event/handlers/LagreSoknadAvsluttetUtenVedtak.kt` | Ny |
| `backend/.../saksbehandling/AvsluttUtenVedtak.kt` | Ny: tabell og lagring |
| `backend/.../event/handlers/JournalfoerAvsluttUtenVedtakBrevDeltaker.kt`, `DistribuerAvsluttUtenVedtakBrevDeltaker.kt` | Nye |
| `backend/.../event/handlers/JournalfoerAvsluttUtenVedtakBrevArbeidsgiver.kt`, `VarsleArbeidsgiverSoknadAvsluttet.kt` | Nye |
| `backend/.../soknad/AvsluttUtenVedtakArbeidsgiverApi.kt` og ruting | Ny |
| `backend/.../dokument/DokumentService.kt` | `genererAvsluttUtenVedtakBrevPdf` |
| `backend/.../statistikk/SaksbehandlingsstatistikkProjection.kt` | Ny event og resultater |
| `backend/src/main/resources/db/migration/V48__soknad_avsluttet_uten_vedtak.sql` | Ny |
| `backend/src/main/resources/dokumentmaler/templates/{trukket,avvist}{Deltaker,Arbeidsgiver}/` | Nye maler |
| `backend/src/main/resources/dokumentmaler/templates/felles/avsluttUtenVedtak*.hbs` | Felles avsnitt |
| `backend/.../event/event-flow.md` | Generert |
| `frontend/saksbehandling/src/components/Tildeling.tsx` | Menygruppe |
| `frontend/saksbehandling/src/components/avslutt-uten-vedtak/` | Skjema, visning og kvittering |
| `frontend/saksbehandling/src/pages/SakPage.tsx`, `OversiktPage.tsx`, `hooks/` | Tilstand, statuser og kall |
| `frontend/saksbehandling/src/mocks/handlers.ts` | Ruter og saker |
| `frontend/client/src/v2/pages/AvsluttetSoknadPage.tsx` | Ny |
| `frontend/client/src/v2/pages/KvitteringPage.tsx`, rutene | Videresending |
| `frontend/client/src/v2/features/soknad/soknader.ts` | Tagger |
| Tester i backend og frontend | Nye og oppdaterte |

## Kanttilfeller og feilmodus

- **Saksbehandleren sender til beslutter og avslutter samtidig.** Begge låser sakraden. Den som kommer
  sist, får 409. Kommer begge eventene likevel gjennom, stopper den betingede `UPDATE`-en den ene.
- **Saksbehandleren avslutter mens beslutteren fatter vedtak eller returnerer.** Begge API-ene låser
  sakraden, så den som kommer sist, får 409. Kommer begge eventene likevel gjennom, stopper den
  betingede `UPDATE`-en i `LagreSoknadAvsluttetUtenVedtak` eller `vedtakKanFattes` den som kommer sist. Saken
  forsvinner fra oppgavelisten til beslutteren, fordi `SOKNAD_TRUKKET` og `SOKNAD_AVVIST` ikke har oppgavetype.
- **Beslutteren har saken åpen når den avsluttes.** «Fatt vedtak» og «Returner» gir 409 om at saken har
  endret status.
- **Saken er `OPPRETTET` eller har vedtak.** API-et svarer 409, og menyvalget vises ikke.
- **Lagringen avviser eventen.** Ingen brev, ingen varsler. Journalføringen gir `unrecoverableError`,
  som ved avvist vedtak.
- **Nytt forsøk etter journalføring.** Dokarkiv svarer med samme journalpost på `eksternReferanseId`.
- **Nytt forsøk etter utsending.** Dokdist svarer 409, og det regnes som suksess.
- **Dokdist svarer 400 eller 410.** `transientError`, og feilen følges opp manuelt, som for
  vedtaksbrevet.
- **Deltakeren har adressebeskyttelse.** Brevet til arbeidsgiveren sladdes. Brevet til deltakeren
  sladdes ikke, og dokdist henter adressen selv.
- **Tekst med helseopplysninger.** Tekstene og brevene logges ikke, bare `sakId` og `soknadId`.
- **Arbeidsgiveren åpner siden før lagringen er ferdig.** Søknaden er fortsatt `innsendt`, og
  kvitteringssiden vises. Varselet sendes først etter journalføringen, så det skjer bare om
  arbeidsgiveren åpner siden på egen hånd.

## Åpne spørsmål

1. **Tekst i beskjeden og i det eksterne varselet til arbeidsgiveren.** Kortene sier ikke noe. Spec-en
   bruker samme e-post og SMS som ved vedtak («… har fått svar på en søknad om ekspertbistand»). Passer
   det for trukket?
2. **Tiltaksperioden hos arbeidsgiveren.** Skissen viser den, men den finnes bare i vedtaket. Skal vi
   droppe raden, eller vise startdatoen fra søknaden?
3. **Kodeverdier i saksstatistikken.** Godtar datavarehuset `TRUKKET` og `AVVIST` som
   `behandling_resultat`, eller bruker de andre koder?

## Ferdig når

- [ ] Saksbehandleren kan trekke og avvise en søknad som er `UNDER_BEHANDLING` eller
      `TIL_BESLUTNING`, fra «Meny», med forhåndsvisning og bekreftelse som i skissene
- [ ] Saken får status `SOKNAD_TRUKKET` eller `SOKNAD_AVVIST`, forsvinner fra oppgavelisten og viser avslutningen uten vedtak
- [ ] Søknaden får status `trukket` eller `avvist`
- [ ] Brevet til deltakeren er journalført som utgående på personmappen og sendt med dokdist
- [ ] Brevet til arbeidsgiveren er journalført som utgående på arbeidsgivermappen, med sladdet navn
      ved kode 6 og 7
- [ ] Arbeidsgiveren har fått beskjed, og saken på notifikasjonsplattformen er ferdig med riktig
      statustekst
- [ ] Arbeidsgiveren ser banneret, brevet og taggen i listen
- [ ] Saksloggen viser avslutningen uten vedtak, journalføringene og varslingen
- [ ] Ingen dobbel journalpost, utsending eller beskjed ved nytt forsøk
- [ ] Avvist event gir ingen brev og ingen varsler
- [ ] Saksstatistikken får en melding med status `AVSLUTTET` og riktig resultat
- [ ] `event-flow.md` er generert, og `mvn -B package` og frontendtestene er grønne
