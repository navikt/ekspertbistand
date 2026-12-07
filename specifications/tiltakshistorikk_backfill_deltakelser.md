# Midlertidig backfill av deltakelser til tiltakshistorikken i dev

Trello: https://trello.com/c/JuO5lNOa/773-midlertidig-backfill-av-deltakelser-til-tiltakshistorikken-i-dev
Kort-ID: `6b1698a1a8ff1b711004e16c`

Henger sammen med:

- Kort 743 og [tiltakshistorikk_deltakelser.md](tiltakshistorikk_deltakelser.md): handleren
  `PubliserDeltakelseTilTiltakshistorikk` registrerer deltakelser for nye vedtak. Denne spec-en er
  restarbeid fra 743.
- Kort 761 og [tiltaksgjennomforing_avsluttet_konsumenter.md](tiltaksgjennomforing_avsluttet_konsumenter.md):
  setter `AVSLUTTET` når `TiltaksgjennomforingAvsluttet` kommer, og gir transient feil når saken
  mangler deltakelse.

## Mål

Saker som ble innvilget før 743 kom i dev, har ingen deltakelse i tiltakshistorikken. Handleren
lytter bare på nye `VedtakFattet`, og hendelser som allerede er ferdigbehandlet, kjøres ikke på
nytt.

En midlertidig projeksjon leser `event_log` fra starten og registrerer deltakelse for de innvilgede
sakene som mangler den. Når den har gått gjennom loggen i dev, fjerner vi den igjen. Da slipper vi
manuelt arbeid når sakene får `TiltaksgjennomforingAvsluttet` ved årsskiftet, og 761 trenger ikke
egne regler for dem.

## Bakgrunn

- Per 2026-12-07 mangler 5 åpne saker i dev deltakelse. Alle har sluttdato 2026-12-31 (SQL fra Ken).
  Alle 5 har tiltaksperiode, og det finnes ingen andre innvilgede vedtak med kilde
  `EKSPERTBISTAND` i `event_log` i dev.
- `PubliserDeltakelseTilTiltakshistorikk` filtrerer på kilde `EKSPERTBISTAND` og utfall
  `INNVILGET`, bygger `EkspertbistandDeltakelseMelding` fra `VedtakFattet` og kaller
  `registrerDeltakelse`.
- `registrerDeltakelse` gjør `insertIgnore` i `tiltakshistorikk_deltakelse` og legger meldingen i
  outboxen bare når raden er ny. Den er idempotent.
- `EventLogProjectionBuilder.poll()` kaller `handle` inne i `transaction(database)`, så
  `JdbcTransaction`-funksjonene i `tiltakshistorikk/Db.kt` kan brukes direkte. En ny builder starter
  på posisjon 0.
- `EventQueue.finalize` skriver eventen til `event_log` først når alle handlere har lyktes. Når
  backfillen ser et nytt `VedtakFattet`, har handleren allerede registrert deltakelsen.
- `TiltakshistorikkOutboxPoller` og `TiltakshistorikkStatusjobb` kjører bare i dev. Statusjobben
  oppdaterer statusen etter at backfillen har registrert deltakelsen.
- `OpprettSak` kjører ikke i prod, så det finnes ingen saker med kilde `EKSPERTBISTAND` der.
- `ProjectionBuilderState.lagPerBuilder()` rapporterer etterslep per builder til `AppMetrics`. Ingen
  alarm bruker metrikken.

## Beslutninger

| Kilde | Beslutning |
|-------|------------|
| Ken, 2026-12-07 | Backfillen er en egen midlertidig oppgave, deployet i dev, som restarbeid fra 743. |
| Ken, 2026-12-07 | Logikken dupliseres fra handleren. Ingen felles funksjon, fordi koden skal fjernes. |
| Kort 743 | Bare innvilgede saker med kilde `EKSPERTBISTAND` sendes til tiltakshistorikken. |
| Memory (event sourcing) | Funksjonalitet for saker med kilde `EKSPERTBISTAND` legges ikke i `SakProjection`. |

### Valg i spec-en

- **Egen projeksjon, ikke jobb eller SQL.** `TiltakshistorikkBackfill` er en
  `EventLogProjectionBuilder`. Den leser hele `event_log` én gang og husker posisjonen. Forkastet:
  en engangsjobb som leser `vedtak` og `forelopig_vedtak`. Den ville trengt en ny mapping fra
  tabellene, mens projeksjonen bruker samme `VedtakFattet` som handleren. Manuell SQL mot dev
  forkastet, fordi outbox-meldingen må ha samme JSON som handleren lager.
- **Alle innvilgede saker, ikke bare åpne.** Backfillen følger samme regel som handleren. Saker der
  sluttdatoen har passert, får `AVSLUTTET` direkte, slik handleren ville gitt dem ved vedtak etter
  sluttdato. Ellers mangler de i tiltakshistorikken for godt. I dev er det testdata, så det koster
  lite å ta dem med.
- **Status fra dagens dato.** Statusen settes med `statusForPeriode(startDato, sluttDato,
  idag(clock))`, som i handleren i dag.
- **Manglende tiltaksperiode logges og hoppes over.** Innvilgelse krever periode, og SQL i dev
  2026-12-07 viser ingen innvilgede `VedtakFattet` med kilde `EKSPERTBISTAND` uten periode. Vi
  venter derfor ingen slike logglinjer. Feltene er likevel nullable, så koden må håndtere `null`.
  Handleren gir `unrecoverableError`. En projeksjon som kaster, stopper og prøver samme batch på
  nytt hvert minutt. Backfillen logger derfor `error` med `sakId` og går videre. `sakId` er ingen
  personopplysning, så det trengs ingen teamLog.
- **Bare utenfor prod.** Registreres i `other`-grenen i `configureProjectionBuilders`. Lokalt gjør
  den ingenting, fordi handleren allerede har registrert alle deltakelser.
- **Fjernes i en egen PR.** Når den har gått gjennom loggen i dev, sletter vi klassen og
  registreringen. Raden i `projection_builder_state` slettes manuelt i dev, ellers viser
  lag-metrikken et voksende etterslep for en builder som ikke finnes. Forkastet: en
  Flyway-migrering, som ville blitt liggende for alltid for en midlertidig builder.

## Avgrensning

Ikke i denne spec-en:

- Endringer i handleren, `registrerDeltakelse` eller statusjobben.
- Statistikken. `SaksbehandlingsstatistikkProjection` leser `event_log` selv og trenger ingen
  backfill.
- Prod.

## Tilnærming

```
event_log (fra posisjon 0)
  └─ TiltakshistorikkBackfill ─ (VedtakFattet, EKSPERTBISTAND, INNVILGET)
       └─> registrerDeltakelse ─> tiltakshistorikk_deltakelse + outbox (bare når ny)
```

### 1. Projeksjonen

`tiltakshistorikk/TiltakshistorikkBackfill.kt` (ny):

- `class TiltakshistorikkBackfill(database, clock = Clock.System) : EventLogProjectionBuilder(database)`
  med `name = "TiltakshistorikkBackfill"`.
- `handle` ignorerer alt som ikke er `VedtakFattet`, med kilde `EKSPERTBISTAND` og utfall
  `INNVILGET`.
- Mangler `tiltaksperiodeFra` eller `tiltaksperiodeTil`: `log.error` med `sakId`, og returner.
- Bygger `EkspertbistandDeltakelseMelding` med samme felt som handleren, kopiert inn.
- Kaller `registrerDeltakelse(melding)`. Ny deltakelse logges på `info` med `sakId` og status.
  Finnes den fra før, logges ingenting, siden det gjelder nesten alle vedtak.
- KDoc sier at klassen er midlertidig, hvorfor den finnes, og at den fjernes etter kjøring i dev.

Ingen fnr i loggen.

### 2. Registrering

`configureProjectionBuilders`, `other`-grenen: `dependencies.create(TiltakshistorikkBackfill::class)`.
`clock` har standardverdi `Clock.System`, som i handleren, som registreres på samme måte.

### 3. Fjerning

Egen PR etter at backfillen har gått gjennom loggen i dev:

- Slett `TiltakshistorikkBackfill.kt`, testen og registreringen.
- Ken kjører i dev:
  `DELETE FROM projection_builder_state WHERE builder_name = 'TiltakshistorikkBackfill';`

## Berørte filer

| Fil | Endring |
|-----|---------|
| `tiltakshistorikk/TiltakshistorikkBackfill.kt` (ny) | Projeksjonen |
| `event/projections/EventLogProjections.kt` | Registrering utenfor prod |
| `TiltakshistorikkBackfillTest.kt` (ny) | Test |

## Kanttilfeller og feilmodus

- **Deltakelsen finnes fra før**: `insertIgnore` setter ikke inn noe, og outboxen får ingen ny
  melding. Gjelder alle vedtak etter 743.
- **Kappløp med handleren**: kan ikke skje for samme event, fordi eventen havner i `event_log` først
  når handleren har lyktes. Skjer det likevel, slipper primærnøkkelen bare én gjennom.
- **Flere pods**: `FOR UPDATE SKIP LOCKED` på posisjonsraden gjør at bare én pod kjører builderen om
  gangen.
- **Flere innvilgede vedtak på samme sak**: det første vinner, som i handleren.
- **Avslag og Arena-saker**: ingenting skjer.
- **Hendelser fra 761 som venter på deltakelsen**: går gjennom ved neste forsøk etter at backfillen
  har registrert den. Rekkefølgen på deploy av 761 og 773 spiller ingen rolle.
- **761 endrer `statusForPeriode`**: 761 bytter funksjonen med `statusForStartDato`. Fjernes
  backfillen før 761 merges, berøres den ikke. Ellers bytter 761 kallet her også.
- **Feil i registreringen**: transaksjonen rulles tilbake, posisjonen flyttes ikke, og batchen
  prøves på nytt etter ett minutt.

## Åpne spørsmål

Ingen.

## 🔴 Rød sone

Ingen ny logikk. Filteret og mappingen er kopiert fra handleren, som ble gjennomgått i 743. Les
likevel filteret, fordi det avgjør hvem som sendes til Team Valp.

- [ ] Filteret: `VedtakFattet`, kilde `EKSPERTBISTAND`, utfall `INNVILGET`.

## Ferdig når

- [ ] Test: innvilget sak uten deltakelse får deltakelse og én outbox-melding med samme innhold som
      handleren lager.
- [ ] Test: sak med deltakelse fra før får ingen ny outbox-melding.
- [ ] Test: avslag, Arena-sak og vedtak uten tiltaksperiode gir ingen deltakelse, og
      `handle` kaster ikke.
- [ ] Deployet i dev. De 5 sakene har deltakelse, og outbox-meldingene er `PUBLISHED`.
- [ ] Backfillen er fjernet, og raden i `projection_builder_state` er slettet i dev.
