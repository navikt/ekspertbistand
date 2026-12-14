# Tiltakshistorikk og saksstatistikk når tiltaksgjennomføringen er avsluttet

Trello: https://trello.com/c/P5Xf7oqT/761-oppdatere-tiltakshistorikk-og-saksstatistikk-når-tiltaksgjennomføringen-er-avsluttet
Kort-ID: `6b0e9d6ab0ef15eb93267b28`

Henger sammen med:

- Kort 759 og [tiltaksgjennomforing_avsluttet.md](tiltaksgjennomforing_avsluttet.md):
  `TiltaksgjennomforingAvsluttet`, som denne spec-en lytter på.
- Kort 743 og [tiltakshistorikk_deltakelser.md](tiltakshistorikk_deltakelser.md): deltakelser til
  tiltakshistorikken hos Team Valp, og `TiltakshistorikkStatusjobb`.
- Kort 480 og [saksbehandlingsstatistikk.md](saksbehandlingsstatistikk.md): saksstatistikk i
  BigQuery.
- Kort 760 (https://trello.com/c/pnmicyKL): oppgave til arbeidsgiver. Lytter også på hendelsen.
- Kort 753 (https://trello.com/c/QaGL2k56): saken avsluttes etter utbetaling eller avslag på
  refusjonskravet. Sluttilstandene derfra må også til tiltakshistorikken og statistikken.
- Kort 773 (https://trello.com/c/JuO5lNOa): midlertidig backfill av deltakelser i dev, for saker
  innvilget før 743.
- Kort 776 (https://trello.com/c/3HVBRiKQ): projeksjoner skal vente på neste hendelse i stedet for
  å hoppe over den. Se *Kanttilfeller og feilmodus*.

## Mål

Når tiltaksgjennomføringen er avsluttet, skal to mottakere få vite det:

- Tiltakshistorikken hos Team Valp: deltakelsen får status `AVSLUTTET` på topicet vårt.
- Statistikken i BigQuery: et nytt view for deltakelser får én rad per statusendring, med de samme
  statusene som tiltakshistorikken. Team Oppfølging slipper å utlede deltakerstatus selv.

Begge bygger på hendelser som har skjedd i saken: `VedtakFattet` og
`TiltaksgjennomforingAvsluttet`. `TiltaksgjennomforingAvsluttet` blir eneste kilde til `AVSLUTTET`.
Statusjobben slutter å sette `AVSLUTTET` ut fra sluttdatoen. Da avslutter også en sluttrapport som
er bekreftet før sluttdatoen, deltakelsen.

Saksbehandlingsstatistikken dekker etter dette bare søknadsbehandlingen. Feltene som bare gjelder
Team Oppfølging, flyttes til det nye viewet.

## Bakgrunn

- `TiltaksgjennomforingAvsluttet` publiseres én gang per sak, bare for innvilgede saker med kilde
  `EKSPERTBISTAND`. Den har `sakId`, `soknadId`, tiltaksperioden, `arsak` (`SLUTTDATO_PASSERT` eller
  `SLUTTRAPPORT_BEKREFTET`), `sluttrapportId` og `tidspunkt`. `aggregateRootId` er `soknadId`.
- I dag tar `TiltaksgjennomforingAvsluttetNoop` imot hendelsen. Hendelser publisert før denne
  endringen er ferdigbehandlet og når ikke nye handlere. Projeksjoner leser dem fra `event_log`.
- `VedtakFattet` har søknaden, saken og vedtaket: fnr, virksomhetsnummer, tiltaksperioden,
  ekspertens opplysninger og tidspunktet vedtaket ble fattet.
- `tiltakshistorikk_deltakelse` har én rad per sak, med status og siste melding. `registrerDeltakelse`
  og `oppdaterStatus` lagrer status og legger meldingen i outboxen i samme transaksjon.
- `TiltakshistorikkStatusjobb` velger deltakelser med `FOR UPDATE SKIP LOCKED` og rører bare
  `KLAR_FOR_OPPSTART` og `GJENNOMFORES`. I dag flytter den til `GJENNOMFORES` på startdatoen og til
  `AVSLUTTET` dagen etter sluttdatoen. Startdatoen er ingen hendelse i saken, bare en dato.
- `PubliserDeltakelseTilTiltakshistorikk` registrerer deltakelsen på `VedtakFattet`, med status ut
  fra perioden og dagens dato (`statusForPeriode`). Den er registrert i alle miljøer. Statusjobben og
  outbox-polleren kjører bare i dev.
- `PubliserDeltakelseTilTiltakshistorikk` og hendelsen krever det samme: innvilget vedtak og kilde
  `EKSPERTBISTAND`. Hver sak som får hendelsen, skal derfor ha en deltakelse.
- EventQueue garanterer ikke rekkefølge mellom hendelser. En hendelse med transient feil prøves på
  nytt, mens senere hendelser behandles. `TiltaksgjennomforingAvsluttet` kan derfor bli behandlet
  før deltakelsen er registrert, hvis `PubliserDeltakelseTilTiltakshistorikk` feiler. Det er et
  kappløp, ikke en tilstand som blir stående.
- `EventManager` har ingen grense for antall forsøk. En hendelse med transient feil blir liggende i
  køen og prøves på nytt til den lykkes, med `error` i loggen for hvert forsøk.
- `SaksbehandlingsstatistikkProjection` er en projeksjon av `event_log`, ikke en handler. Den bygger
  tilstanden for behandlingen (`BehandlingTilstand`) fra tidligere hendelser med samme aggregatrot,
  og skriver en rad når meldingsinnholdet endrer seg. Etter `VedtakFattet` skriver den ingen flere
  rader. Den kjører ikke i prod ennå, og heller ikke `Adressebeskyttelseskontroll`.
- `BehandlingTilstand` har allerede feltene Team Oppfølging har bedt om: arrangør, estimert antall
  timer og kostnad, ekspertens virksomhet, utdanning og kompetanse, innvilget beløp og
  tiltaksperioden.
- `statistikk/README.md` sier at deltakerstatus «mangler», og ber Team Oppfølging utlede deltakelsen
  fra datoene. Feltene fra `tiltakskode_arena` til `tiltaksperiode_til` er tillegg for Team
  Oppfølging, og Team Sak kan se bort fra dem.
- `BigQuerySaksbehandlingsstatistikk` oppretter tabeller og view, og legger til nye valgfrie
  kolonner. Den fjerner aldri kolonner. `tiltakskode_arena` og `estimert_kostnad` er påkrevde, så
  rader uten dem blir avvist så lenge kolonnene finnes.
- Er et view autorisert av Datamarkedsplassen, mangler appen rettighet til å endre det. Da logger
  den en feil, og viewet må oppdateres manuelt med `bq update`.

## Beslutninger

| Kilde | Beslutning |
|-------|------------|
| Kort 761 | Tiltakshistorikken: deltakelsen får status `AVSLUTTET`. |
| Kort 761 | Hendelsen erstatter sluttdatologikken i `TiltakshistorikkStatusjobb`. Sluttrapport bekreftet før sluttdatoen avslutter også deltakelsen. Jobben beholder overgangen fra `KLAR_FOR_OPPSTART` til `GJENNOMFORES`. |
| Kort 761 | Saksstatistikken skal vise at deltakelsen er avsluttet. |
| Kort 761 | Begge konsumentene tåler at samme hendelse behandles flere ganger. |
| Kort 761 | Bare saker med kilde `EKSPERTBISTAND`. |
| Ken (743) | Valp utleder ingen status selv. Vi har ansvar for å sette status når saken avsluttes eller perioden utløper. |
| Ken (759) | Hendelsen kommer først når sluttrapporten er bekreftet, ikke når den er sendt inn. |
| Ken 2026-12-07 | Statistikken følger alternativ B: eget view for deltakelser med én rad per statusendring, samme statuser som tiltakshistorikken, og feltene som bare gjelder Team Oppfølging flyttes ut av saksbehandlingsstatistikken. Integrasjonen finnes bare i dev, så endringen kan bryte med dagens format. |
| Rigmor (Team Oppfølging), via Ken 2026-12-07 | Alternativ B fungerer. Koblingen deltakerID = `behandling_id` og gjennomføringsID = `sak_id` var uklar. Se *Id-en til deltakelsen* under *Statistikken*. |
| Kristin (Team Sak), 2026-12-07 | Team Sak trenger ingen egen sak-id hvis den ikke finnes hos oss, men `behandling_id` må være unik. Saksbehandlingsstatistikken beholder `sak_id` og `behandling_id`, se *Id-ene i saksbehandlingsstatistikken*. |
| Rigmor og Kristin, via Ken 2026-12-08 | Godtok i Slack at feltene til Team Oppfølging flyttes til `tiltaksdeltakelse_delt`, at perioden heter `startdato` og `sluttdato`, at `tiltakskode_arena` fjernes, og at `deltakelse_id` brukes som DeltakerID og GjennomføringsID. |
| Anna Kipping, via Ken 2026-12-09 | Spurte om et kort saksnummer til feilsøking og restanseoversikten. I dag er `sak_id` og `sak_nummer` like UUID-er. Se *`sak_nummer` blir saksnummeret*. |
| Ken 2026-12-09 | Saksnummeret på `SakOpprettet` er påkrevd, uten standardverdi. Vi tar ikke med et felt som bare kan mangle i dev, til prod. Datasettet i BigQuery tømmes, og appen oppretter tabeller og view på nytt. Vi noterer hvem som har tilgang til viewet før sletting, og gir dem tilgangen på nytt etterpå. |
| Ken 2026-12-14 | Erstatter tømmingen fra 2026-12-09: hele databasen i dev tømmes ikke nå, men senere, når hendelsene endres igjen. Som et unntak beriker vi de gamle `sakOpprettet`-hendelsene i dev med saksnummeret fra `sak`. v2 er en ny projeksjon som leser `event_log` fra start. Vi kopierer ikke posisjonen fra v1. |
| Ken 2026-12-09 | Raden for `GJENNOMFORES` på startdatoen trenger ingen egen avklaring med Team Oppfølging. At projeksjoner hopper over hendelser som blir ferdige sent, løses i kort 776. |
| Ken 2026-12-07 | Ingen ny hendelse for statusendringer. En status utledet fra tilstand er ikke noe som har skjedd i saken. `VedtakFattet` og `TiltaksgjennomforingAvsluttet` er grunnlaget for både tiltakshistorikken og statistikken. |

Kortet har ingen kommentarer.

### Valg i spec-en

Foreslått av Copilot, godkjent av Ken i review 2026-12-14.

#### Tiltakshistorikken

- **Tiltakshistorikken får en egen handler.** `AvsluttDeltakelseITiltakshistorikk` lytter på
  `TiltaksgjennomforingAvsluttet` og bruker `oppdaterStatus`, som sjekklisten i
  `tiltakshistorikk/README.md` sier. Hendelsen gjelder bare saker med kilde `EKSPERTBISTAND`, så
  handleren trenger ingen egen kildesjekk.
- **Bare `KLAR_FOR_OPPSTART` og `GJENNOMFORES` kan bli `AVSLUTTET`.** Står deltakelsen allerede som
  `AVSLUTTET`, `AVBRUTT` eller `ANNULLERT`, skjer ingenting. Det gjør handleren idempotent også uten
  idempotensvakten, og en sluttilstand fra 753 blir aldri overskrevet. `KLAR_FOR_OPPSTART` går rett
  til `AVSLUTTET`, for eksempel når sluttrapporten er bekreftet før statusjobben har satt
  `GJENNOMFORES`.
- **Manglende deltakelse gir transient feil.** Deltakelsen skal finnes (Ken i review 2026-12-07).
  Mangler den, er registreringen ikke kjørt ennå. Handleren returnerer `transientError` og prøves på
  nytt til `PubliserDeltakelseTilTiltakshistorikk` har registrert deltakelsen. Da settes
  `AVSLUTTET`. Feiler registreringen for godt, blir hendelsen stående med `error` i loggen, og det
  er riktig: dataene er i ustand. `PubliserDeltakelseTilTiltakshistorikk` får ingen ny logikk for
  `AVSLUTTET`. Forkastet: å logge `info` og lykkes, og la registreringen sjekke
  `tiltaksgjennomforing_avsluttet`. Det skjuler en tilstand som ikke skal finnes, og gir logikk for
  `AVSLUTTET` to steder.
- **Startstatusen regnes fra datoen vedtaket ble fattet.** `statusForPeriode` blir
  `statusForStartDato(startDato, dato)` og gir aldri `AVSLUTTET`. Registreringen sender datoen for
  `VedtakFattet.tidspunkt` i Oslo-tid, ikke dagens dato. Da gir samme vedtak samme startstatus hos
  Valp og i statistikken, også når registreringen prøves på nytt en annen dag. Har startdatoen
  passert i mellomtiden, setter statusjobben `GJENNOMFORES` innen en time.
- **Vedtak fattet etter sluttdatoen** registreres som `GJENNOMFORES`, og jobben fra 759 publiserer
  hendelsen innen en time. Da sender vi `GJENNOMFORES` og så `AVSLUTTET`, i stedet for `AVSLUTTET`
  direkte. Prisen er én melding til, mot at `AVSLUTTET` bare kommer fra hendelsen.
- **Deltakelser i dev som ble avsluttet før deploy.** Før 761 ble `TiltaksgjennomforingAvsluttet`
  behandlet av noop-handleren, og hendelsen behandles ikke på nytt. Hvis sluttrapporten ble
  bekreftet før deploy og sluttdatoen ikke hadde passert, blir deltakelsen stående som
  `GJENNOMFORES` på topicet. Statusjobben setter ikke lenger `AVSLUTTET` på sluttdatoen. v2 leser
  hendelsen og viser `AVSLUTTET` i statistikken. Vi godtar avviket, fordi Valp ikke leser topicet
  ennå og bare testdata er berørt.

#### Statistikken

- **`SaksbehandlingsstatistikkProjection` skriver også deltakelsene** (Ken 2026-12-07). Det er samme
  behov og samme kilde. Én projeksjon gir én versjon å bygge på nytt, ett PDL-oppslag per hendelse,
  og ingen fare for at de to tabellene kommer i utakt. Feiler skrivingen til én av tabellene,
  stopper begge til feilen er rettet. Forkastet: en egen `DeltakelsesstatistikkProjection`. Den gir
  egen versjon og egen feilhåndtering, men de to tabellene kan da vise ulike ting om samme
  behandling.
- **Id-en til deltakelsen er sak-id-en.** I ekspertbistand gir én søknad én sak (`sak.soknad_id` er
  unik). Søknaden gjelder én arbeidstaker, og et innvilget vedtak gir én tiltaksperiode. Sak,
  deltakelse og gjennomføring er derfor det samme, og har ikke egne id-er. Arena laget én
  tiltaksgjennomføring med én deltaker per søknad, fordi Arena krever en gjennomføring.
  - Det nye viewet har kolonnen `deltakelse_id`, med samme verdi som `deltakelseId` på topicet til
    Valp og `sak_id` i saksbehandlingsstatistikken.
  - Viewet har ingen egen gjennomføringsid. Trenger Team Oppfølging en, er det `deltakelse_id`.
  - `behandling_id` (søknadens id) står bare i rådatatabellen, fordi
    `adressebeskyttede_behandlinger` er nøklet på den. Viewet viser den ikke.

  Forkastet: deltakerID = `behandling_id` og gjennomføringsID = `sak_id`, som README-en sier i dag.
  Det gir to id-er for samme deltakelse, og en annen id enn den Valp får. Forkastet: å kalle
  kolonnen `sak_id`. Navnet sier ikke at det er deltakelsen, og det var det Team Oppfølging lurte på.
- **Id-ene i saksbehandlingsstatistikken endres ikke.** `sak_id` og `behandling_id` er to ulike
  UUID-er: sakens id og søknadens id. I dag har hver sak nøyaktig én behandling, søknadsbehandlingen,
  så de følger hverandre 1:1, men verdiene er ikke like. `behandling_id` er unik: den er
  primærnøkkelen til søknaden, og én søknad gir én sak. Viewet har flere rader per behandling, én
  per hendelse, og raden er unik på `behandling_id` og `sekvensnummer`. Vi beholder `sak_id`, fordi
  saken finnes hos oss og kan få flere behandlinger senere, som sluttrapport og refusjon med
  `relatert_behandling_id`, når og hvis de skal legges til i statistikken. Forkastet: å fjerne `sak_id` fra
  saksbehandlingsstatistikken. Det sparer ingenting, og vi må legge den til igjen hvis saken får
  flere behandlinger.
- **Deltakelsestabellen får én rad per hendelse:**
  - `VedtakFattet`, innvilget og med kilde `EKSPERTBISTAND`: `KLAR_FOR_OPPSTART` eller
    `GJENNOMFORES` fra `statusForStartDato` med vedtaksdatoen, årsak `VEDTAK_FATTET`.
  - `TiltaksgjennomforingAvsluttet`: `AVSLUTTET`, med årsaken fra hendelsen.

  Projeksjonen bruker ikke dagens dato, så den gir samme rader når den kjøres på nytt.
  Forkastet: en ny hendelse `DeltakelseStatusEndret` publisert ved hver statusendring i
  tiltakshistorikken. Den beskriver tilstand vi har utledet, ikke noe som har skjedd i saken (Ken
  2026-12-07). Forkastet: å skrive outbox-meldingene til tiltakshistorikken rett til BigQuery.
  Radene kan da ikke skrives på nytt med ny versjon av projeksjonen.
- **`GJENNOMFORES` på startdatoen lages i viewet.** Startdatoen er ingen hendelse, så projeksjonen
  kan ikke skrive raden. `tiltaksdeltakelse_delt` legger til en rad med `GJENNOMFORES` og årsak
  `PERIODE_STARTET` for deltakelser som startet som `KLAR_FOR_OPPSTART`, når startdatoen er nådd og
  deltakelsen ikke ble avsluttet før startdatoen. `hendelse_tid` er midnatt på startdatoen i
  Oslo-tid. Regelen er den samme som i statusjobben. Team Oppfølging får da de samme statusene som
  Valp, uten å regne dem ut. Forkastet: ingen rad, og la Team Oppfølging lese overgangen ut fra
  `startdato`. Det er enklere for oss, men bryter med det vi lovet dem.
- **Feltene kommer fra `BehandlingTilstand`.** Projeksjonen har allerede tilstanden for søknaden.
  Raden for `TiltaksgjennomforingAvsluttet` får fnr, arrangør, perioden og feltene om
  ekspertbistanden fra tilstanden etter vedtaket.
- **Feltene som bare gjelder Team Oppfølging, flyttes til det nye viewet**:
  `arrangor_orgnr`, `estimert_antall_timer`, `estimert_kostnad`, `ekspert_virksomhet_orgnr`,
  `ekspert_utdanning`, `ekspert_kompetanse`, `innvilget_belop`, `tiltaksperiode_fra` og
  `tiltaksperiode_til`. Perioden heter `startdato` og `sluttdato` i det nye viewet, som i
  tiltakshistorikken. `statistikk/README.md` sier at Team Sak kan se bort fra feltene, så endringen
  bryter ikke for dem. Forkastet: å la feltene om ekspertbistanden stå i
  saksbehandlingsstatistikken og la Team Oppfølging koble på `sak_id`. Da må de lese to view
  for én deltakelse.
- **`tiltakskode_arena` fjernes.** Den er alltid `EKSPEBIST`, og hører til tiltakstypen hos Team
  Oppfølging, ikke til gjennomføringen eller deltakelsen. README-en dokumenterer verdien, som for
  tiltaksnavnet. `tiltakskode` (`EKSPERTBISTAND`) blir stående, fordi den kobler deltakelsen til
  tiltakstypen. Forkastet: å flytte kolonnen til det nye viewet. Den gir samme verdi på hver rad.
- **Adressebeskyttelse som i saksbehandlingsstatistikken.** Projeksjonen slår opp i PDL én gang per
  hendelse, registrerer behandlingen i `adressebeskyttede_behandlinger` før den skriver noen rad, og
  maskerer `arrangor_orgnr` og `ekspert_virksomhet_orgnr` med `-5`. Begge radene fra samme hendelse
  får da samme vurdering. Det nye viewet holder de samme behandlingene utenfor.
  `Adressebeskyttelseskontroll` trenger ingen endring: hver deltakelse har en behandling i
  saksbehandlingsstatistikken, og kontrollen sjekker alle behandlinger der.
- **Saksbehandlingsstatistikken går til `Saksbehandlingsstatistikk-v2`.** Kolonnene som flyttes eller fjernes, kan
  ikke bli stående, fordi to av dem er påkrevde. Hele datasettet i BigQuery tømmes før deploy, og
  appen oppretter tabeller og view på nytt. v2 er en ny projeksjon som leser `event_log` fra start,
  så rådatatabellen får rader for alle sakene i dev. I prod er datasettet tomt. Forkastet: å fjerne
  kolonnene med `ALTER TABLE DROP COLUMN` og beholde v1-radene. De er testdata, og en ny tabell gir
  samme resultat uten blanding av versjoner. Forkastet: å beholde viewet og
  `adressebeskyttede_behandlinger`. Viewet må endres uansett, og da slipper vi manuell `bq update`.
  Registeret bygges opp igjen når v2 leser fra start. Forkastet: å kopiere posisjonen fra v1 til v2.
  v2 får da ingen rader for eldre saker, og `tilstandFor` leser uansett de gamle hendelsene når en
  eldre sak får en ny hendelse.
- **`sak_nummer` blir saksnummeret** (Anna Kipping 2026-12-09). Saken har allerede et saksnummer
  på formen `<år>/<løpenummer>`, for eksempel `2026/1000001`, i `sak.saksnummer` (V29). Det er unikt,
  og OeBS bruker det. I dag sender vi `sak_id` i `sak_nummer`.
  - `SakOpprettet` får det påkrevde feltet `saksnummer: String`, uten standardverdi (Ken
    2026-12-09). `OpprettSak` setter det i samme transaksjon som saken opprettes, og
    `opprettSakForSoknad` returnerer saksnummeret sammen med `sakId`. Mangler saken saksnummer, er
    det en følgefeil som kan rette seg ved et nytt forsøk. Handleren gir da `transientError`, som for
    andre feil i transaksjonen (Ken 2026-12-14).
  - Projeksjonen tar saksnummeret fra `SakOpprettet` inn i `BehandlingTilstand`, og skriver det i
    `sak_nummer`. Projeksjonen skriver bare rader etter `SakOpprettet`, så `sak_nummer` er fortsatt
    påkrevd. Deltakelsestabellen får den påkrevde kolonnen `saksnummer`.
  - Prod har ingen `SakOpprettet`, fordi `OpprettSak` bare kjører utenfor prod. Hendelsene i dev
    mangler feltet og kan ikke leses etter endringen. Som et unntak (Ken 2026-12-14) beriker vi dem
    med saksnummeret fra `sak` etter deploy, se *Utrulling i dev*. Alle saker med kilde
    `EKSPERTBISTAND` har saksnummer fra V29. Sletterutinen sletter `event_log` sammen med saken, så
    ingen `sakOpprettet` står igjen uten sak. Hele databasen i dev tømmes senere, når hendelsene
    endres igjen. Forkastet: å tømme databasen nå. Den skal tømmes senere uansett, og det holder å
    gjøre det én gang.

  Vi gjør det i 761, fordi rådatatabellen uansett bygges på nytt. Gjøres det senere, må
  projeksjonen få en ny versjon, og tabellen bygges på nytt en gang til. Forkastet: å la
  projeksjonen slå opp saksnummeret i `sak`. Projeksjonen bygger bare på hendelser, så den gir
  samme rader når den kjøres på nytt. Forkastet: å bruke `sak_id` når saksnummeret mangler. Da får
  kolonnen to formater. Forkastet: et valgfritt felt med standardverdi. Da følger et felt som bare
  kan mangle i dev, med til prod.

## Avgrensning

Ikke i denne spec-en:

- Oppgave til arbeidsgiver (760).
- Sluttilstander fra saken, som avbrutt og annullert (753, 741). De må både oppdatere
  tiltakshistorikken og gi rad i deltakelsestabellen. Projeksjonen må da også la være
  å skrive `AVSLUTTET` etter en annen sluttilstand, som handleren.
- Å slå på polleren, statusjobben og statistikken i prod. De kjører fortsatt bare i dev.
- Endringer i kontrakten med Valp.
- Sletting av rader i BigQuery når saken slettes. Det gjelder også saksbehandlingsstatistikken i dag.

## Tilnærming

```
VedtakFattet ─> PubliserDeltakelseTilTiltakshistorikk ─> registrerDeltakelse ┐
TiltakshistorikkStatusjobb (startdato) ─────────────────> oppdaterStatus      ├─> tiltakshistorikk_deltakelse + outbox (Valp)
TiltaksgjennomforingAvsluttet ─> AvsluttDeltakelseITiltakshistorikk ─> oppdaterStatus ┘

event_log ─> SaksbehandlingsstatistikkProjection ┬─> saksbehandlingsstatistikk (uten feltene til Team Oppfølging)
                                                 └─> tiltaksdeltakelse (VedtakFattet, TiltaksgjennomforingAvsluttet)
tiltaksdeltakelse ─> tiltaksdeltakelse_delt (legger til GJENNOMFORES på startdatoen)
```

### 1. Handler for tiltakshistorikken

`event/handlers/AvsluttDeltakelseITiltakshistorikk.kt`:

- `EventHandler<EventData.TiltaksgjennomforingAvsluttet>` med `IdempotencyGuard`.
- I én transaksjon:
  1. Hent deltakelsen for `sakId` med `FOR UPDATE` (ny `hentDeltakelseForOppdatering(sakId)` i
     `tiltakshistorikk/Db.kt`). Låsen hindrer at statusjobben og handleren skriver samme rad
     samtidig.
  2. Ingen deltakelse: rollback og `transientError` med `sakId`. Idempotensvakten settes ikke.
  3. Status `KLAR_FOR_OPPSTART` eller `GJENNOMFORES`: `oppdaterStatus` med `AVSLUTTET` og
     `event.data.tidspunkt`.
  4. Annen status: logg `info` med `sakId` og statusen.
  5. Sett idempotensvakten.
- Feil gir rollback og `transientError`, som i `PubliserDeltakelseTilTiltakshistorikk`.
- `sistEndret` blir hendelsens `tidspunkt`. Den er senere enn forrige melding, fordi hendelsen
  krever et fattet vedtak.

`configureEventHandlers` registrerer handleren og fjerner `TiltaksgjennomforingAvsluttetNoop`.
760 registrerer sin egen handler. KDoc på `TiltaksgjennomforingAvsluttet` lister konsumentene.

### 2. Registreringen og statusjobben

- `statusForPeriode(startDato, sluttDato, idag)` blir `statusForStartDato(startDato, dato)`, som gir
  `KLAR_FOR_OPPSTART` eller `GJENNOMFORES`.
- `PubliserDeltakelseTilTiltakshistorikk` sender datoen for `VedtakFattet.tidspunkt` i Oslo-tid.
  `clock` fjernes fra handleren hvis den ikke brukes til noe annet.
- `finnDeltakelserMedUtdatertStatus` velger bare `KLAR_FOR_OPPSTART` med `startDato <= idag`.
- Jobben kaller `oppdaterStatus` med `GJENNOMFORES`.
- KDoc på jobben og i `Status.kt` sier at `AVSLUTTET` kommer fra hendelsen.

### 3. Statistikkprojeksjonen

`SaksbehandlingsstatistikkProjection`:

- `name` blir `Saksbehandlingsstatistikk-v2`.
- `erRelevant` slipper gjennom `TiltaksgjennomforingAvsluttet`. `nesteTilstand` gir ingen ny
  tilstand for den, så den gir ingen rad i saksbehandlingsstatistikken.
- `handle` gjør dette for hver hendelse:
  1. Bygger tilstanden og meldingsinnholdet som i dag.
  2. Finner raden til deltakelsestabellen: for innvilget `VedtakFattet` med kilde `EKSPERTBISTAND`
     og for `TiltaksgjennomforingAvsluttet`. Mangler tilstanden et innvilget vedtak ved
     `TiltaksgjennomforingAvsluttet`, kaster den.
  3. Har hendelsen minst én rad, slår den opp adressebeskyttelse én gang og registrerer
     behandlingen før skriving.
  4. Skriver raden til saksbehandlingsstatistikken først, så raden til deltakelsestabellen. Begge
     maskeres ved adressebeskyttelse.
- Feltene som flyttes, fjernes fra `Meldingsinnhold`, `maskert()`, `SaksbehandlingsstatistikkRad`
  og `kolonner`. `BehandlingTilstand` beholder dem, fordi deltakelsesraden bruker dem.
- `BehandlingTilstand` får `saksnummer` fra `SakOpprettet`. `sak_nummer` får saksnummeret og er
  fortsatt påkrevd.

Status og årsak i deltakelsesraden:

| Hendelse | `status` | `arsak` | `hendelse_tid` |
|----------|----------|---------|----------------|
| `VedtakFattet` | `statusForStartDato(startdato, vedtaksdato)` | `VEDTAK_FATTET` | `VedtakFattet.tidspunkt` |
| `TiltaksgjennomforingAvsluttet` | `AVSLUTTET` | `SLUTTDATO_PASSERT` eller `SLUTTRAPPORT_BEKREFTET` | hendelsens `tidspunkt` |

- Årsakene er en enum i statistikkpakken, `DeltakelseArsak`, med `tilArsak()` fra
  `TiltaksgjennomforingAvsluttetArsakDomain`. `when` er uttømmende uten `else`.
- `insertId` er `projeksjon-sekvensnummer`, som i saksbehandlingsstatistikken.

Ny tabell `tiltaksdeltakelse` og nytt view `tiltaksdeltakelse_delt` i datasettet
`ekspertbistand_statistikk`. `BigQuerySaksbehandlingsstatistikk` eier begge.
`SaksbehandlingsstatistikkSkriver` får en metode til for deltakelsesrader, og er da ikke lenger et
`fun interface`.

| Kolonne | Type | Påkrevd | Innhold |
|---------|------|---------|---------|
| `sekvensnummer` | INT64 | ja | Id-en til hendelsen |
| `deltakelse_id` | STRING | ja | Sakens id. DeltakerID og GjennomføringsID hos Team Oppfølging |
| `saksnummer` | STRING | ja | Saksnummeret, for eksempel `2026/1000001` |
| `behandling_id` | STRING | ja | Søknadens id. Bare for filteret på adressebeskyttelse, ikke i viewet |
| `fnr` | STRING | ja | Deltakeren |
| `tiltakskode` | STRING | ja | Alltid `EKSPERTBISTAND` |
| `arrangor_orgnr` | STRING | ja | Virksomhetsnummeret. `-5` ved adressebeskyttelse |
| `startdato` | DATE | ja | Første dag i tiltaksperioden |
| `sluttdato` | DATE | ja | Siste dag i tiltaksperioden |
| `status` | STRING | ja | Som i tiltakshistorikken |
| `arsak` | STRING | ja | Hvorfor statusen endret seg |
| `opprettet_tid` | TIMESTAMP | ja | Når vedtaket ble fattet |
| `hendelse_tid` | TIMESTAMP | ja | Når statusen endret seg |
| `melding_tid` | TIMESTAMP | ja | Når raden ble skrevet |
| `innvilget_belop` | INT64 | nei | Innvilget beløp i kroner |
| `estimert_antall_timer` | INT64 | nei | Fra søknaden |
| `estimert_kostnad` | INT64 | nei | Fra søknaden |
| `ekspert_virksomhet_orgnr` | STRING | nei | `-5` ved adressebeskyttelse |
| `ekspert_utdanning` | STRING | nei | Kodeverket fra saksbehandlingsstatistikken |
| `ekspert_kompetanse` | STRING | nei | Som over |
| `projeksjon` | STRING | ja | Versjonen av projeksjonen |

`tiltaksdeltakelse_delt`:

- Holder behandlinger i `adressebeskyttede_behandlinger` utenfor, som `saksbehandlingsstatistikk_delt`.
- Har alle radene fra tabellen, med alle kolonnene unntatt `behandling_id`.
- Legger til én rad per deltakelse med `GJENNOMFORES` og `PERIODE_STARTET` når:
  - raden fra `VedtakFattet` har `KLAR_FOR_OPPSTART`
  - `startdato <= CURRENT_DATE('Europe/Oslo')`
  - ingen rad med `AVSLUTTET` har `hendelse_tid` før startdatoen

  Raden får de samme feltene som raden fra `VedtakFattet`, med `hendelse_tid` midnatt på startdatoen
  i Oslo-tid.

Gjeldende status for en deltakelse er raden med senest `hendelse_tid` for `deltakelse_id`.
Duplikater fjernes på `projeksjon`, `sekvensnummer` og `status`, fordi raden fra startdatoen deler
`sekvensnummer` med raden fra `VedtakFattet`.

### 4. Dokumentasjon

- `tiltakshistorikk/README.md`:
  - statustabellen sier at `AVSLUTTET` kommer når sluttdatoen har passert eller sluttrapporten er
    bekreftet
  - *Slik virker det* nevner den nye handleren, at startstatusen regnes fra vedtaksdatoen, og at
    statusjobben bare setter `GJENNOMFORES`
  - sjekklisten sier at nye sluttilstander også må gi rad i deltakelsestabellen, med
    ny årsak i `DeltakelseArsak` og i kodeverket i `statistikk/README.md`
  - avsnittet om 761 under sjekklisten fjernes
- `statistikk/README.md`:
  - innledningen og *Tilgang* sier at det er to view
  - *Begreper*: deltakelsen har sak-id-en som id, og sak, gjennomføring og deltakelse er det samme i
    ekspertbistand. `sak_id` og `behandling_id` er ulike UUID-er som følger hverandre 1:1 i dag, og
    `behandling_id` er unik. Setningen «Behandlingen og deltakelsen deler id» fjernes
  - *Feltene i viewet* mister feltene til Team Oppfølging, og `sak_nummer` beskrives som
    saksnummeret
  - nytt avsnitt for `tiltaksdeltakelse_delt` med feltene, raden fra startdatoen, duplikater og
    eksempel på gjeldende status per `deltakelse_id`
  - *Felt til Team Oppfølging* peker på det nye viewet. *Tiltakstype* sier at `EKSPEBIST` ikke
    sendes som kolonne. *Tiltaksgjennomføring* og
    *Tiltaksdeltakelse* bruker `deltakelse_id` for både DeltakerID og GjennomføringsID. Tabellen for
    å utlede deltakelsen og setningen «Vi vet ikke om bistanden ble fullført eller avbrutt» fjernes
  - nytt kodeverk for `status` og `arsak`
  - *Personvern* nevner begge view, og listen over maskerte felt følger kolonnene
  - *For utviklere* sier at projeksjonen skriver begge tabellene, og at et nytt view må legges til i dataproduktet
- `event-flow.md` genereres på nytt.

### 5. Utrulling i dev

Før deploy:

1. Noter hvem som har tilgang til `saksbehandlingsstatistikk_delt` i dag, både under *Tilganger*
   i dataproduktet på Datamarkedsplassen i dev og i BigQuery:
   `bq get-iam-policy --format=prettyjson fager-dev-24f2:ekspertbistand_statistikk.saksbehandlingsstatistikk_delt`.
   Tilgangene ligger på viewet og forsvinner med det.
2. Tøm hele datasettet i BigQuery, så appen oppretter tabeller og view på nytt:

   ```sh
   bq rm -f -t fager-dev-24f2:ekspertbistand_statistikk.saksbehandlingsstatistikk_delt
   bq rm -f -t fager-dev-24f2:ekspertbistand_statistikk.saksbehandlingsstatistikk
   bq rm -f -t fager-dev-24f2:ekspertbistand_statistikk.adressebeskyttede_behandlinger
   ```

   Datasettet beholdes, fordi Nais eier det. Når viewet slettes, forsvinner autorisasjonen og
   lesetilgangene Datamarkedsplassen har gitt på det. Sjekk med `bq ls` at datasettet er tomt.

Etter deploy:

1. Berik de gamle `sakOpprettet`-hendelsene med saksnummeret, i både `event_log` og `event_queue`,
   når den nye versjonen har rullet ut:

   ```sql
   UPDATE event_log e
   SET event_json = (e.event_json::jsonb || jsonb_build_object('saksnummer', s.saksnummer))::json
   FROM sak s
   WHERE e.event_json ->> 'type' = 'sakOpprettet'
     AND NOT (e.event_json::jsonb ? 'saksnummer')
     AND s.sak_id = (e.event_json ->> 'sakId')::uuid;
   ```

   Kjør samme `UPDATE` med `event_queue` i stedet for `event_log`. Sjekk at denne gir 0 for begge
   tabellene:

   ```sql
   SELECT count(*) FROM event_log
   WHERE event_json ->> 'type' = 'sakOpprettet' AND NOT (event_json::jsonb ? 'saksnummer');
   ```

   Ikke kjør patchen før deploy. Den gamle versjonen avviser ukjente felt og kan ikke lese
   berikede hendelser, og en sak den oppretter etter patchen, får en `sakOpprettet` uten
   saksnummer. Frem til patchen er kjørt, feiler v2 på den første gamle `sakOpprettet`. Den logger
   `error` med id-en til hendelsen, prøver igjen hvert minutt og mister ingen rader.
2. Sjekk at appen har opprettet begge tabellene, `adressebeskyttede_behandlinger` og begge view.
   Appen oppretter dem første gang den bruker datasettet, senest når projeksjonen skriver den første
   raden. Viewene er ikke autorisert ennå, så appen lager dem uten manuelle steg.
3. Sjekk at v2 har lest hele `event_log`: `projectionbuilder.lag` for
   `Saksbehandlingsstatistikk-v2` skal gå mot 0. Stopper den, finner du id-en til hendelsen som
   feiler, i `error` i loggen.
4. Fjern `saksbehandlingsstatistikk_delt` fra dataproduktet på Datamarkedsplassen i dev, og legg
   det til på nytt, så autorisasjonen gjelder det nye viewet. Legg også til `tiltaksdeltakelse_delt`.
5. Gi tilgangene du noterte i steg 1 før deploy, på nytt til `saksbehandlingsstatistikk_delt` på Datamarkedsplassen, og
   sjekk med `bq get-iam-policy` at listen er lik den fra før. Teamene trenger da ikke søke på nytt.
6. Si fra til Team Sak og Team Oppfølging at v2 og det nye viewet er klare. Begge view har alle
   sakene i dev, og `sak_nummer` har saksnummeret. Team Oppfølging søker om tilgang til
   `tiltaksdeltakelse_delt`.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `event/handlers/AvsluttDeltakelseITiltakshistorikk.kt` (ny) | Handleren |
| `event/handlers/PubliserDeltakelseTilTiltakshistorikk.kt` | `statusForStartDato` med vedtaksdatoen |
| `event/Events.kt` | Registrering, noop for `TiltaksgjennomforingAvsluttet` fjernes, `saksnummer` på `SakOpprettet`, KDoc |
| `event/handlers/OpprettSak.kt` | Saksnummeret på `SakOpprettet` |
| `tiltakshistorikk/Db.kt` | `hentDeltakelseForOppdatering`, utvalget i jobben |
| `tiltakshistorikk/Status.kt` | `statusForStartDato` |
| `tiltakshistorikk/TiltakshistorikkStatusjobb.kt` | Bare `GJENNOMFORES`, KDoc |
| `statistikk/SaksbehandlingsstatistikkProjection.kt` | v2, færre felt, deltakelsesrader, `DeltakelseArsak` |
| `statistikk/SaksbehandlingsstatistikkSkriver.kt` | Ny tabell, nytt view, færre kolonner |
| `tiltakshistorikk/README.md`, `statistikk/README.md` | Dokumentasjon |
| `event/event-flow.md` | Generert |
| `AvsluttDeltakelseITiltakshistorikkTest.kt` (ny), `PubliserDeltakelseTilTiltakshistorikkTest.kt`, `TiltakshistorikkStatusjobbTest.kt`, `StatusTest.kt`, `SaksbehandlingsstatistikkProjectionTest.kt`, `SaksbehandlingsstatistikkSkriverTest.kt`, `OpprettSakTest.kt` | Tester |

Ingen ny hendelse og ingen migrering i Postgres. `SakOpprettet` får et nytt påkrevd felt, og de
gamle hendelsene i dev berikes med SQL etter deploy.

## Kanttilfeller og feilmodus

- **Samme hendelse to ganger i handleren**: idempotensvakten stopper den. Kommer den forbi, er
  statusen allerede `AVSLUTTET`, og ingenting skjer.
- **Statusjobben og handleren samtidig**: handleren låser raden. Jobben hopper over låste rader, og
  rører uansett ikke `AVSLUTTET`.
- **Avslutning før registrering**: handleren gir transient feil og prøves på nytt. Når deltakelsen
  er registrert, settes `AVSLUTTET`. Valp får først startstatusen og så `AVSLUTTET`. For
  statistikken, se de to neste punktene.
- **`VedtakFattet` havner sent i `event_log`**: en hendelse skrives til `event_log` først når alle
  handlerne er ferdige, men med id-en fra køen. Har projeksjonen passert id-en i mellomtiden, hopper
  den over hendelsen, og raden med `VEDTAK_FATTET` mangler. Det skjer når en handler på
  `VedtakFattet` gir transient feil mens andre hendelser blir ferdige. Problemet gjelder alle
  projeksjoner i dag, også saksbehandlingsstatistikken, og løses ikke her, men i kort 776
  (https://trello.com/c/3HVBRiKQ).
- **Registreringen prøves på nytt etter startdatoen**: Valp får `KLAR_FOR_OPPSTART` fra
  vedtaksdatoen, og `GJENNOMFORES` fra statusjobben innen en time. Statistikken viser det samme.
- **Sluttrapport bekreftet før startdatoen**: `KLAR_FOR_OPPSTART` går rett til `AVSLUTTET`. Viewet
  legger ikke til `GJENNOMFORES`.
- **Avsluttet på startdatoen**: viewet legger til `GJENNOMFORES` på startdatoen. Hos Valp avhenger
  det av om statusjobben rakk å kjøre før hendelsen. Gjeldende status er `AVSLUTTET` begge steder.
- **Sluttrapport bekreftet før sluttdatoen**: deltakelsen blir `AVSLUTTET` samme dag. Perioden på
  meldingen og i raden endres ikke.
- **Vedtak fattet etter sluttdatoen**: `GJENNOMFORES`, og `AVSLUTTET` når jobben fra 759 har kjørt.
- **Registreringen feiler for godt**: hendelsen prøves på nytt og logger `error` til dataene er
  rettet. Statistikken har likevel radene, fordi den ikke bygger på tiltakshistorikken.
- **Deltakelsen er `AVBRUTT` eller `ANNULLERT`** (når 753 er bygd): handleren endrer ingenting.
  Projeksjonen må få samme regel i 753.
- **Projeksjonen leser samme hendelse to ganger**: samme `insertId`, og BigQuery fjerner de fleste
  duplikatene. Resten fjernes av mottakeren, se *Statistikkprojeksjonen*.
- **Adressebeskyttelse**: raden maskeres, behandlingen registreres, og begge view holder den utenfor.
  Feiler oppslaget i PDL, skriver projeksjonen ingen rad og prøver igjen.
- **`TiltaksgjennomforingAvsluttet` før `VedtakFattet` i `event_log`**: kan skje i punktet over.
  Projeksjonen feiler på `TiltaksgjennomforingAvsluttet` og prøver igjen ved neste poll. Folden leser
  tidligere hendelser for søknaden uansett posisjon, så projeksjonen fortsetter når `VedtakFattet`
  er ferdig. Mangler `VedtakFattet` for godt, stopper projeksjonen til feilen er rettet, som
  saksbehandlingsstatistikken.
- **Færre felt i saksbehandlingsstatistikken**: en hendelse som bare endret de flyttede feltene, gir
  ikke lenger rad. Testene for projeksjonen viser om noen hendelse gjør det.
- **Viewet kan ikke oppdateres**: appen logger en feil og skriver videre. Vi oppdaterer viewet med
  `bq update`.
- **Feil i handleren eller jobben**: rollback og nytt forsøk. Statusen og outbox-raden skrives
  sammen.

## Åpne spørsmål

Ingen.

## 🔴 Rød sone

Når deltakelsen regnes som avsluttet hos Valp og i statistikken, og hvem som ser den. Andre team
bygger på statusen, og viewet har fnr.

- [ ] Hvilke statuser handleren kan overskrive (bare `KLAR_FOR_OPPSTART` og `GJENNOMFORES`).
- [ ] At manglende deltakelse gir transient feil, ikke suksess.
- [ ] At startstatusen regnes fra vedtaksdatoen, likt hos Valp og i statistikken.
- [ ] Regelen for raden med `GJENNOMFORES` i `tiltaksdeltakelse_delt`, som må stemme med
      statusjobben.
- [ ] Adressebeskyttelse for deltakelsesradene: én vurdering per hendelse, registrering før
      skriving, maskering, og filteret i `tiltaksdeltakelse_delt`.

## Ferdig når

- [ ] `TiltaksgjennomforingAvsluttet` setter `AVSLUTTET` på deltakelsen og legger meldingen i
      outboxen, for begge årsakene.
- [ ] Samme hendelse to ganger gir én melding.
- [ ] `AVSLUTTET`, `AVBRUTT` og `ANNULLERT` overskrives ikke.
- [ ] Hendelse før registrering gir transient feil, og `AVSLUTTET` når deltakelsen finnes.
- [ ] Registreringen regner startstatusen fra vedtaksdatoen.
- [ ] Statusjobben setter `GJENNOMFORES` på startdatoen, og aldri `AVSLUTTET`.
- [ ] `SaksbehandlingsstatistikkProjection` skriver én deltakelsesrad for innvilget `VedtakFattet`
      og én for `TiltaksgjennomforingAvsluttet`, med felt fra behandlingen. Avslag og Arena-saker gir ingen rad.
- [ ] `tiltaksdeltakelse_delt` viser `GJENNOMFORES` fra startdatoen etter regelen over.
- [ ] `deltakelse_id` i viewet er lik `deltakelseId` på topicet, og viewet har ikke `behandling_id`.
- [ ] Adressebeskyttede deltakelser er maskert i rådata og mangler i `tiltaksdeltakelse_delt`.
- [ ] Saksbehandlingsstatistikken er v2 og har ikke feltene til Team Oppfølging.
- [ ] `SakOpprettet` har det påkrevde feltet `saksnummer`. `sak_nummer` og `saksnummer` i
      deltakelsestabellen er saksnummeret.
- [ ] Noop-handleren for `TiltaksgjennomforingAvsluttet` er fjernet, `EventHandlerDekningTest`
      passerer, og `event-flow.md` er generert.
- [ ] Begge README-ene er oppdatert.
- [ ] Utrullingen i dev er gjort som beskrevet.
- [ ] Testet i dev: en sak med bekreftet sluttrapport før sluttdatoen får `AVSLUTTET` på topicet, og
      `tiltaksdeltakelse_delt` viser `VEDTAK_FATTET`, eventuelt `PERIODE_STARTET`, og
      `SLUTTRAPPORT_BEKREFTET`.
