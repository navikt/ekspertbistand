# Rekkefølgen på handlerne etter vedtak: ny event `VedtakLagret`

Trello: https://trello.com/c/dMd413TA/768-ta-en-runde-p%C3%A5-rekkef%C3%B8lgen-p%C3%A5-events-se-om-noe-burde-endres
Kort-ID: `6b0fe0a98bd5ce1b4e9695cd`

Henger sammen med:

- [beslutter_vedtak.md](beslutter_vedtak.md). `VedtakFattet`, `FattVedtak` og
  `SettSoknadStatusVedtakFattet`.
- [sette_av_penger_oebs_vedtak.md](sette_av_penger_oebs_vedtak.md).
  `BestillTilsagnIOebs`.
- [journalfor_vedtaksbrev_arbeidsgiver.md](journalfor_vedtaksbrev_arbeidsgiver.md)
  og [vedtaksbrev_deltaker.md](vedtaksbrev_deltaker.md). Journalføringen av
  vedtaksbrevene.
- [tiltakshistorikk_deltakelser.md](tiltakshistorikk_deltakelser.md).
  `PubliserDeltakelseTilTiltakshistorikk`.

## Mål

Handlerne som skal reagere på et vedtak, kjører bare når vedtaket faktisk er
lagret. De trenger ikke lenger vente på `FattVedtak` ved å returnere
`TransientError`, og de slår ikke opp i databasen for å finne ut om vedtaket ble
lagret.

`FattVedtak` blir eneste handler på `VedtakFattet`. Når den lagrer vedtaket,
publiserer den `VedtakLagret` i samme transaksjon. Avviser den vedtaket, kommer
ingen `VedtakLagret`, og ingen av de andre handlerne kjører.

## Bakgrunn

- **`EventManager`** (`event/EventManager.kt`) kjører handlerne på en event én
  etter én, i den rekkefølgen de er registrert i `Events.kt`. Hver handler har
  sin egen transaksjon. Ingenting garanterer at én handler er ferdig før neste
  starter: feiler `FattVedtak` midlertidig, kjører de andre likevel. Gir én
  handler `UnrecoverableError`, finaliseres eventen med feil, og handlere som
  hadde `TransientError`, prøves ikke igjen.
- **`VedtakFattet`** publiseres av `BeslutterApi` og har seks handlere i dag,
  registrert i denne rekkefølgen:
  1. `FattVedtak` lagrer vedtaket med `fattVedtak` (`saksbehandling/Db.kt`).
     Den låser saken og sjekker `beslutningHindring` på nytt. Avvises vedtaket,
     lagres ingenting, og handleren gir `Success`.
  2. `BestillTilsagnIOebs` henter `BestillingGrunnlag` med
     `hentBestillingGrunnlagForEvent(event.id)`, som slår opp
     `vedtak.event_id`. Mangler vedtaket, gir den `TransientError` hvis
     `vedtakKanFattes` er sann, ellers `Success`. Ved avslag avslutter den først
     etter oppslaget.
  3. `PubliserDeltakelseTilTiltakshistorikk` sjekker bare `data.utfall` og
     kilden. Den sjekker ikke om vedtaket ble lagret, og registrerer deltakelse
     også når `FattVedtak` avviste vedtaket.
  4. `SettSoknadStatusVedtakFattet` slår opp utfallet med
     `hentVedtakUtfallForEvent(event.id)` og venter med `TransientError` eller
     avslutter med `Success` som `BestillTilsagnIOebs`.
  5. `JournalfoerVedtaksbrevArbeidsgiver` og
  6. `JournalfoerVedtaksbrevDeltaker` gjør samme oppslag. Er vedtaket avvist,
     gir de `UnrecoverableError`. Da finaliseres hele `VedtakFattet` med feil,
     selv om avvisningen er en forventet utgang.
- **Statistikkprojeksjonen** (`SaksbehandlingsstatistikkProjection`) leser
  `VedtakFattet` fra `event_log` og sjekker `beslutningHindring` selv.
- **Ny saksbehandling er bare i dev.** `OpprettSak` registreres bare utenfor
  prod (`Events.kt`, `basedOnEnvSuspending`), så `VedtakFattet` finnes bare i
  dev.
- **`vedtak.event_id`** er id-en til `VedtakFattet`-eventen. Med en ny event kan
  handlerne ikke lenger slå opp på sin egen `event.id`, så de trenger
  `vedtakId`.

## Beslutninger

Kortet hadde ingen kommentarer, sjekklister eller vedlegg da spec-en ble skrevet
(2026-12-18). Beslutningene kommer fra kortbeskrivelsen, som har en kartlegging
og et forslag.

| Kilde | Beslutning |
|-------|-----------|
| Kortbeskrivelsen | Handlere på samme event skal ikke være avhengige av hverandre. |
| Kortbeskrivelsen | `BestillTilsagnIOebs` skal ikke gjøre unødvendige sjekker når vedtaket ikke er godkjent. |
| Kortbeskrivelsen, kartlegging | Disse svake avhengighetene kan vi leve med: `VedtaksbrevArbeidsgiverJournalfoert`, `TilskuddsbrevJournalfoertKildeAltinn`, `SoknadAvlystIArena`, `TilskuddsbrevJournalfoert` og `VedtakFattet` (varsler fra senere eventer kan gå ut før søknadsstatusen er oppdatert). |
| Kortbeskrivelsen, kartlegging | Må løses på `VedtakFattet`: tiltakshistorikken sjekker ikke om vedtaket er lagret, journalføringen markerer avviste vedtak som feil som ikke kan rettes, og de andre handlerne venter på `FattVedtak` med `TransientError`. |
| Kortbeskrivelsen, forslag | `FattVedtak` blir eneste handler på `VedtakFattet` og publiserer `VedtakLagret` i samme transaksjon, bare når vedtaket faktisk er lagret. |
| Kortbeskrivelsen, forslag | `BestillTilsagnIOebs`, `SettSoknadStatusVedtakFattet`, `PubliserDeltakelseTilTiltakshistorikk` og de to journalføringshandlerne lytter på `VedtakLagret`. Sjekkene av om vedtaket er lagret fjernes. |
| Kortbeskrivelsen, forslag | `BestillTilsagnIOebs` avslutter med en gang ved avslag. |
| Kortbeskrivelsen, forslag | `VedtakLagret` har de samme feltene som `VedtakFattet`, pluss `vedtakId`. |
| Kortbeskrivelsen, forslag | Statistikkprojeksjonen kan fortsatt lese `VedtakFattet`. |
| Kortbeskrivelsen, forslag | ~~`VedtakFattet` i køen med uferdige handlere må håndteres ved deploy.~~ Erstattet 2026-12-18. |
| Anders, 2026-12-18 (review) | Deploy-scenarioet trenger vi ikke håndtere. Dataene finnes bare i dev, og databasen der skal slettes. |
| Anders, 2026-12-18 (review) | Én event, `VedtakLagret`, ikke `InnvilgetVedtakLagret` og `AvslattVedtakLagret`. Tre av fem konsumenter behandler begge utfall likt, og to eventer ville gitt dobbel registrering av dem. |
| README: `event_log` endres aldri | Vi lager ikke `VedtakLagret` for gamle vedtak ved å skrive i `event_log`. |
| README: navngiving | Eventen heter `VedtakLagret` i fortid, med `@SerialName("vedtakLagret")`. |

### Valg i spec-en

Disse står ikke i kortet:

- **`VedtakLagret` har feltene flate, ikke `VedtakFattet` som et felt.** Det
  følger kortet («de samme feltene») og gjør eventen lesbar uten å kjenne
  `VedtakFattet`. `init`-sjekkene fra `VedtakFattet` kopieres.
- **`vedtakId` er `Long`**, som `vedtak.id`.
- **`fattVedtak` returnerer `Long?`**, id-en til vedtaket som ble lagret, i stedet
  for `Boolean`.
- **Sjekken av `beslutningHindring` flyttes fra `fattVedtak` til `FattVedtak`**
  (Anders, review 2026-12-18). `fattVedtak` bare lagrer.
- **Handlerne beholder navnene sine**, også `SettSoknadStatusVedtakFattet`.
  Navnet beskriver hva som har skjedd i domenet, og handler-id-ene er lagret i
  handlerstatusen for eventer i køen.
- **Handler-id-ene og idempotens-subtaskene endres ikke.** De gjelder per event,
  og `VedtakLagret` får nye event-id-er.
- **`vedtaksbrev(mottaker)` flyttes fra `VedtakFattet` til `VedtakLagret`.** Bare
  journalføringshandlerne bruker den.
- **`hentVedtakUtfallForEvent`, `vedtakKanFattes` og
  `hentBestillingGrunnlagForEvent` fjernes.** De blir ubrukte.
  `hentBestillingGrunnlagForEvent` erstattes av `hentBestillingGrunnlag(vedtakId)`.
- **`SettSoknadStatusVedtakFattet` bruker `utfall` fra eventen**, ikke fra
  databasen. Utfallet i `VedtakLagret` er det som ble lagret.

## Avgrensning

- De svake avhengighetene i kartleggingen endres ikke.
- Statistikkprojeksjonen, `BeslutterApi` og `VedtakFattet` endres ikke.
- `VarsleArbeidsgiverVedtakFattet` lytter fortsatt på
  `VedtaksbrevArbeidsgiverJournalfoert` og endres ikke.
- Ingen databasemigrering. `vedtak.event_id` beholdes og peker fortsatt på
  `VedtakFattet`.
- Vi endrer ikke hvordan `EventManager` kjører handlerne.
- Eldre spesifikasjoner som beskriver flyten slik den var, oppdateres ikke.

## Tilnærming

🔴 Rød sone: bestillingen til OeBS (økonomi), søknadsstatusen som åpner for
refusjon, og hvilke vedtak som sendes til tiltakshistorikken. Gå gjennom steg 3
nøye.

### 1. Ny event `VedtakLagret`

I `Events.kt`, rett etter `VedtakFattet`:

```kotlin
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
    init { /* samme require-er som VedtakFattet */ }
    override val aggregateRootId: String get() = soknadId
}
```

- KDoc sier at eventen publiseres av `FattVedtak` når vedtaket er lagret, at den
  har de samme personopplysningene som `VedtakFattet`, og lister konsumentene.
- KDoc på `VedtakFattet` lister bare `FattVedtak` som konsument, og peker til
  `VedtakLagret`.
- `FattVedtak` bygger `VedtakLagret` med et eksplisitt `EventData.VedtakLagret(...)`-kall,
  slik at `EventFlowDiagram` finner publiseringen. Testene har en
  `tilVedtakLagret(vedtakId)`-extension i `TestEventData.kt`.

### 2. `FattVedtak` publiserer `VedtakLagret`

- `FattVedtak` låser saken med `lastSakForSoknad`, henter siste foreløpige vedtak
  og sjekker `beslutningHindring`. Er vedtaket hindret, logges det (inhabil som
  feil), idempotens-raden skrives, og handleren gir `Success` uten å lagre.
- `fattVedtak(data, eventId, forelopigVedtakId)` bare lagrer og returnerer
  `Long?`. Id-en hentes fra `insertIgnore` når raden ble satt inn, ellers null.
- `FattVedtak` publiserer `VedtakLagret` med `vedtakId` og `SakOppdatert` i
  samme transaksjon som lagringen og idempotens-raden. Når vedtaket er hindret
  eller `fattVedtak` gir null, publiseres ingenting, som i dag.

### 3. Handlerne flytter til `VedtakLagret`

Alle fem får `EventHandler<EventData.VedtakLagret>` og
`eventType = EventData.VedtakLagret::class`.

- **`BestillTilsagnIOebs`**:
  1. Avslutter med `Success` når `event.data.utfall` er `AVSLATT`, før
     idempotens-sjekken og noe annet databaseoppslag. Det er ingenting å vokte.
  2. Henter grunnlaget med `hentBestillingGrunnlag(event.data.vedtakId)`.
     Mangler det, gir den `UnrecoverableError`: vedtaket skal finnes når eventen
     er publisert.
  3. Resten er som i dag: sjekk av eksisterende bestilling, kostnadssted fra
     `event.data.vedtak`, løpenummer, outbox og `sak_bestilling` i én
     transaksjon.
- **`PubliserDeltakelseTilTiltakshistorikk`**: bare typen endres. Filteret på
  kilde og `utfall` blir. Avviste vedtak kommer ikke lenger fram til handleren.
- **`SettSoknadStatusVedtakFattet`**: bruker `event.data.utfall`. Oppslaget og
  ventingen fjernes. Oppdateringen bare fra `innsendt` blir.
- **`JournalfoerVedtaksbrevArbeidsgiver`** og
  **`JournalfoerVedtaksbrevDeltaker`**: oppslaget og grenene med
  `TransientError` og `UnrecoverableError` for avviste vedtak fjernes. Resten er
  uendret.

KDoc på handlerne beskriver ikke lenger ventingen på `FattVedtak`.

### 4. Databasefunksjoner

- `saksbehandling/Bestilling.kt`: `hentBestillingGrunnlagForEvent(eventId)`
  erstattes av `hentBestillingGrunnlag(vedtakId)`, med `VedtakTable.id eq
  vedtakId`.
- `saksbehandling/Db.kt`: `hentVedtakUtfallForEvent` og `vedtakKanFattes`
  fjernes. KDoc på `beslutningHindring` nevner ikke lenger
  `SettSoknadStatusVedtakFattet`.
- `saksbehandling/Vedtaksbrev.kt`: `vedtaksbrev(mottaker)` blir en extension på
  `VedtakLagret`.

### 5. Registrering

Registreringen i `Events.kt` beholder rekkefølgen. Ingen nye handlere.

### 6. Dokumentasjon

- `event/README.md`: `VedtakLagret` i tabellen over `aggregateRootId`.
- `event/event-flow.md`: regenereres med `main` i
  `executables/EventFlowDiagram.kt`.
- `oebs/README.md` og `tiltakshistorikk/README.md`: handlerne lytter på
  `VedtakLagret`.

### 7. Tester

Backend følger eksisterende oppsett.

- `FattVedtakTest`:
  - Lagret vedtak gir `VedtakLagret` med riktig `vedtakId` og feltene fra
    `VedtakFattet`, i tillegg til `SakOppdatert`.
  - Avvist vedtak (feil status, ny versjon, inhabil) gir ingen `VedtakLagret`.
  - Ny kjøring av samme event gir ikke en ny `VedtakLagret`.
- `BestillTilsagnIOebsTest`: bygger `VedtakLagret`. Avslag gir ingen bestilling
  og ingen databaseoppslag. Mangler vedtaket, gir det `UnrecoverableError`.
  Testene for «ikke lagret ennå» og «avvist» fjernes.
- `SettSoknadStatusVedtakFattetTest`, `JournalfoerVedtaksbrevArbeidsgiverTest`,
  `JournalfoerVedtaksbrevDeltakerTest` og
  `PubliserDeltakelseTilTiltakshistorikkTest`: bygger `VedtakLagret`. Testene
  for venting og avvisning fjernes.
- `EventDataAggregateRootIdTest`: `VedtakLagret` gir `soknadId`.
- `TestEventData.kt`: en `vedtakLagret`-fabrikk.
- `BeslutterApiTest` og `LokaleSaker.kt`: endres bare hvis de forventer
  handlerne direkte på `VedtakFattet`.

Kjør `mvn test` i `backend`.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/Events.kt` | Ny `VedtakLagret`, KDoc på `VedtakFattet` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/FattVedtak.kt` | Publiserer `VedtakLagret` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/BestillTilsagnIOebs.kt` | `VedtakLagret`, tidlig retur ved avslag, oppslag på `vedtakId` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/PubliserDeltakelseTilTiltakshistorikk.kt` | `VedtakLagret` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/SettSoknadStatusVedtakFattet.kt` | `VedtakLagret`, utfall fra eventen |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/JournalfoerVedtaksbrevArbeidsgiver.kt` | `VedtakLagret`, uten oppslag |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/JournalfoerVedtaksbrevDeltaker.kt` | `VedtakLagret`, uten oppslag |
| `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/Db.kt` | `fattVedtak` gir `Long?`, to funksjoner fjernes |
| `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/Bestilling.kt` | `hentBestillingGrunnlag(vedtakId)` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/Vedtaksbrev.kt` | `vedtaksbrev` på `VedtakLagret` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/README.md` | `aggregateRootId`-tabellen |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/event-flow.md` | Regenerert |
| `backend/src/main/kotlin/no/nav/ekspertbistand/oebs/README.md` | `VedtakLagret` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/tiltakshistorikk/README.md` | `VedtakLagret` |
| `backend/src/test/kotlin/…` | Testene i steg 7, `TestEventData.kt` |

## Kanttilfeller og feilmodus

- **`FattVedtak` avviser vedtaket** (ny innstilling, feil status, inhabil):
  ingen `VedtakLagret`, `VedtakFattet` finaliseres med `Success`. I dag
  finaliseres den med `UnrecoverableError` fra journalføringen.
- **`FattVedtak` feiler midlertidig:** transaksjonen rulles tilbake, og verken
  vedtaket eller `VedtakLagret` lagres. `VedtakFattet` prøves igjen.
- **`FattVedtak` kjører på nytt etter at den har lyktes:** idempotens-raden
  stopper den før lagringen, så det kommer ikke en ny `VedtakLagret`.
- **`BestillTilsagnIOebs` finner ikke vedtaket for `vedtakId`:** skal ikke skje,
  fordi `VedtakLagret` publiseres i samme transaksjon som vedtaket. Gir
  `UnrecoverableError`, så vi ser det.
- **En handler på `VedtakLagret` feiler midlertidig:** bare den prøves igjen, som
  i dag. De andre er uavhengige av den.
- **`VedtakFattet` i køen ved deploy:** håndteres ikke. Dataene finnes bare i
  dev, og databasen der slettes.

## Ferdig når

- `FattVedtak` er eneste handler på `VedtakFattet` og publiserer `VedtakLagret`
  i samme transaksjon som vedtaket, bare når vedtaket er lagret.
- De fem andre handlerne lytter på `VedtakLagret` og slår ikke opp om vedtaket
  er lagret.
- `BestillTilsagnIOebs` avslutter ved avslag uten databaseoppslag.
- Et avvist vedtak gir ingen journalføring, deltakelse, bestilling eller ny
  søknadsstatus, og `VedtakFattet` ender uten feil.
- `hentVedtakUtfallForEvent`, `vedtakKanFattes` og
  `hentBestillingGrunnlagForEvent` er borte.
- `event-flow.md` og README-ene er oppdatert.
- Testene i steg 7 er grønne.
