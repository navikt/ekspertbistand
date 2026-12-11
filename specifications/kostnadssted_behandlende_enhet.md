# Kostnadssted settes automatisk til behandlende enhet

Trello: https://trello.com/c/ofToRUYT/772-kostnadssted-settes-automatisk-til-behandlende-enhet-koble-fra-velgeren
Kort-ID: `6b12a8c97ac3a76594cf553a`

Henger sammen med:

- Kort 728 og [kostnadssted_forelopig_vedtak.md](kostnadssted_forelopig_vedtak.md): la til velgeren,
  forslaget `foreslattKostnadssted` med regelen for Nav Vikafossen, feltet i requesten og eventen, og
  bruken i `BestillTilsagnIOebs`. Alt dette beholdes.
- Kort 727: lista over kostnadssteder (`KOSTNADSSTEDER`).

## Mål

Saksbehandler kan ikke lenger endre kostnadssted ved foreløpig vedtak. Skjemaet viser det foreslåtte
kostnadsstedet skrivebeskyttet og sender det som før. API-et avviser et kostnadssted som ikke er det
foreslåtte.

Forslaget er det samme som i dag:

- behandlende enhet, altså arbeidslivssenteret i fylket der arbeidsgiver hører til
- for saker hos Nav Vikafossen (2103): enheten saken hadde fått uten adressebeskyttelse, slått opp
  fra kommunen til virksomheten

Konstanten `KOSTNADSSTED_KAN_VELGES` styrer begge deler. Settes den til `true`, kan saksbehandler
velge igjen, uten andre endringer.

## Bakgrunn

- **Forslaget:** `foreslaKostnadssted` i `SakApi.kt` gir `foreslattKostnadssted` på
  `GET /saker/{sakId}`: behandlende enhet, eller for 2103 `BehandlendeEnhetUtleder.enhetForVirksomhet`
  (Ereg, så Norg). Null når enheten ikke står i `KOSTNADSSTEDER`, eller når oppslaget feiler
  (advarsel med sak-ID i loggen). Funksjonen er privat og tar `SakDetaljer`.
- **Skjemaet** (`ForelopigVedtakSkjema.tsx`) viser en `UNSAFE_Combobox` forhåndsutfylt med
  forslaget. `validerSkjema` krever kostnadssted ved innvilgelse. Etter retur starter skjemaet med
  kostnadsstedet fra innstillingen (`tilstandFraForelopigVedtak`).
- **API-et** (`ForelopigVedtakApi.kt`): `validerFelter` krever `kostnadssted` ved innvilgelse og
  sjekker det mot `KOSTNADSSTEDER`. Ved avslag skal det ikke settes. `publiserForelopigVedtak`
  legger `request.kostnadssted` i `ForelopigVedtakSendtTilBeslutter`.
- **Oppsettet** (`GET …/forelopig-vedtak/oppsett`) gir standardtekster, maks satser og
  kostnadssteder. Skjemaet laster det allerede.
- **Forhåndsvisningen av brevet** (`SakDokumentApi.kt`) bruker `validerFelter`. Brevet bruker ikke
  kostnadsstedet.
- **Testene** i `ForelopigVedtakApiTest` lager saker med behandlende enhet `1234`, som ikke står i
  `KOSTNADSSTEDER`, og sender `0491` og `5772`.

## Beslutninger

Kortet har ingen kommentarer, sjekklister, vedlegg eller Figma-lenker (lest 2026-12-11).

| Kilde | Beslutning |
|-------|------------|
| Hanna, Ida og Ken, 2026-12-04 (kortbeskrivelsen) | Kostnadssted er behandlende enhet. |
| Endre, gjengitt i kortbeskrivelsen 2026-12-04 | Trøndelag bruker også arbeidslivssenteret. |
| Hanna, Ida og Ken, 2026-12-04 (kortbeskrivelsen) | Saker hos Vikafossen bruker enheten saken hadde fått uten adressebeskyttelse, slått opp fra kommunen til virksomheten. Vikafossen blir ikke eget kostnadssted. |
| Hanna, Ida og Ken, 2026-12-04 (kortbeskrivelsen) | Bestillingen til OeBS sier ingenting om deltaker, så kostnadsstedet avslører ikke hvor personer med adressebeskyttelse bor. |
| Kortbeskrivelsen | Velgeren kobles fra i GUI-et, men koden beholdes. Kostnadssted er synlig, men kan ikke endres. |
| Ken, 2026-12-11 (review) | Eventer og hvor i løypa kostnadssted settes, endres ikke. Ellers kan vi ikke koble velgeren til igjen. |
| Ken, 2026-12-11 (review) | Foreslått kostnadssted beholdes og vises, men kan ikke endres i GUI-et. |
| Ken, 2026-12-11 (review) | `kostnadssted` blir stående i requesten. Kortbeskrivelsen sier at backend ikke lenger krever det. Review-en gjelder. |
| Ken, 2026-12-11 (review) | API-et validerer at kostnadssted er det foreslåtte, med mindre `KOSTNADSSTED_KAN_VELGES` er `true`. |
| Ken, 2026-12-11 (review) | Avvik på kostnadssted og feilet oppslag logges på `error`. Ting som ikke skal skje, vil vi vite om. |
| Ken, 2026-12-11 (review) | Ekspertbistand skal ikke rute til andre enheter enn de tolv i `KOSTNADSSTEDER`. Skjer det i prod, skal det gi `log.error` med detaljer, så vi kan følge opp og rette det. |
| Ken, 2026-12-11 (review) | Står en sak fast uten forslag, er det feil i datagrunnlaget som en utvikler må analysere. Ingen reserve eller fast enhet. |

### Valg i spec-en

- **Én konstant i backend, sendt til frontend gjennom oppsettet.** `KOSTNADSSTED_KAN_VELGES` ligger
  i `Kostnadssted.kt`, og `ForelopigVedtakOppsett` får `kostnadsstedKanVelges`. Da kan ikke GUI-et
  og API-et komme i utakt. Forkastet: en egen konstant i frontend, som må endres samtidig.
- **Avvik gir 400 på feltet `kostnadssted`**, som de andre feltreglene:
  `UgyldigInputException("kostnadssted", "må være sakens kostnadssted")`. Saksbehandler kan ikke
  sende en annen verdi fra GUI-et, så avvik betyr at forslaget har endret seg, eller at noen kaller
  API-et direkte.
- **Mangler forslaget når saken sendes, avvises den.** Vi kan ikke sjekke verdien. Se *Kanttilfeller
  og feilmodus* for når det skjer.
- **Sjekken gjøres i ruten, ikke i `validerFelter`.** Den trenger saken og kan kalle Ereg og Norg.
  `validerFelter` er uten database og nettverk og brukes også av forhåndsvisningen av brevet, som
  ikke bryr seg om kostnadsstedet.
- **Etter retur viser skjemaet forslaget, ikke kostnadsstedet fra forrige innsending**, når
  kostnadssted ikke kan velges. Ellers kunne saksbehandler bli stående fast med en verdi API-et
  avviser og GUI-et ikke lar hen endre.

## Avgrensning

- Ingen endring i eventer, tabeller, `LagreForelopigVedtak`, `BestillTilsagnIOebs` eller rutingen.
- `ForelopigVedtakRequest` endres ikke.
- `KOSTNADSSTED_KAN_VELGES` er en konstant, ikke en feature toggle. Å skru på velgeren er en
  kodeendring i én linje.
- Forhåndsvisningen av brevet sjekker ikke kostnadsstedet mot forslaget.
- Arena-saker og avslag påvirkes ikke.
- Lista i `KOSTNADSSTEDER` hører fortsatt til kort 727.

## Tilnærming

🔴 Rød sone: steg 2 avgjør hvilken enhet som kan belastes i OeBS. Gå gjennom den nøye.

### 1. Backend: forslaget og konstanten

`saksbehandling/Kostnadssted.kt`:

- `const val KOSTNADSSTED_KAN_VELGES = false`, med KDoc som sier hva den styrer og peker til kort 772.
- `foreslaKostnadssted` flyttes hit fra `SakApi.kt`, blir `internal` og tar feltene den trenger:

  ```kotlin
  internal suspend fun foreslaKostnadssted(
      sakId: UUID,
      behandlendeEnhet: String?,
      virksomhetsnummer: String,
      utleder: BehandlendeEnhetUtleder,
  ): String?
  ```

  Logikken og KDoc-en er som i dag. `SakApi.kt` kaller den med feltene fra `SakDetaljer`, men bare
  for saker med kilde `EKSPERTBISTAND`. Arena-saker får `foreslattKostnadssted: null`. Skjemaet for
  foreløpig vedtak finnes bare for nye saker, og Arena-saker kan ha enheter som ikke står på lista.
  Uten denne grensen ville de gitt en `error` i loggen og et oppslag i Ereg hver gang de ble åpnet.
- Feilet oppslag logges på `error`, ikke `warn`, fordi vi vil vite om det. Unntaket fra Ereg kan
  inneholde organisasjonsnummeret, så vi følger det kjente mønsteret: `teamLog.error` med unntaket og
  `log.error` med sak-ID som slutter med «Detaljer i teamLogs.».
- Står enheten ikke i `KOSTNADSSTEDER`, logges `log.error` med sak-ID, behandlende enhet og enheten
  som ble funnet. For Vikafossen er det enheten for virksomhetens kommune, ikke deltakerens. Ingen av
  verdiene er personopplysninger, så de kan stå i vanlig logg. Funksjonen kalles ved hver henting av
  saken, så en slik sak gir en feil i loggen hver gang den åpnes, helt til dataene er rettet.
- KDoc på `KOSTNADSSTEDER`: lista er de gyldige kostnadsstedene. Saksbehandler kan bare velge fra den
  når `KOSTNADSSTED_KAN_VELGES` er `true`.

`ForelopigVedtakOppsett` får `kostnadsstedKanVelges: Boolean`, satt til `KOSTNADSSTED_KAN_VELGES`.

### 2. Backend: API-et

`configureForelopigVedtakApiV1` henter `BehandlendeEnhetUtleder` fra `dependencies`.

`POST …/forelopig-vedtak`, etter `validerFelter`:

- Ved `INNVILGE` og `INNVILGE_REDUSERT`, når `!KOSTNADSSTED_KAN_VELGES`: hent forslaget med
  `foreslaKostnadssted`. Behandlende enhet kommer fra tilgangsgrunnlaget. Virksomhetsnummeret leses
  i samme transaksjon som tilgangsgrunnlaget. Er `request.kostnadssted` ulik forslaget, også når
  forslaget er null, kastes `UgyldigInputException("kostnadssted", "må være sakens kostnadssted")`,
  som gir 400. Avviket skal ikke skje, så det logges på `error` med sak-ID, sendt kostnadssted og
  forslaget. Enhetsnumre og sak-ID er ikke personopplysninger, så de kan stå i vanlig logg. Når
  forslaget er null fordi oppslaget feilet, har `foreslaKostnadssted` i tillegg logget årsaken
  (steg 1).
- Ved `AVSLAA`: ingen sjekk og ingen oppslag. `validerFelter` krever allerede at feltet ikke er satt.
- Ellers som i dag. `publiserForelopigVedtak` endres ikke.

KDoc på `configureForelopigVedtakApiV1` får regelen med i lista over hva POST krever.

### 3. Frontend: skjemaet

- `ForelopigVedtakOppsett` (`useForelopigVedtakOppsett.ts`) får `kostnadsstedKanVelges: boolean`.
- `ForelopigVedtakSkjema.tsx`, når `harTiltaksperiode(utfall)`:
  - `kostnadsstedKanVelges`: comboboxen som i dag.
  - Ellers et skrivebeskyttet `TextField` på samme plass, som i `ForelopigVedtakOppsummering`:
    `id` som i dag, `label="Kostnadssted"`, `description="Enheten som skal belastes for
    tilskuddet."`, og `value` fra `formatKostnadssted`. Er verdien null, er feltet tomt.
- `validerSkjema` får `kostnadsstedKanVelges`. Mangler kostnadssted ved innvilgelse, er feilen «Du må
  velge kostnadssted.» når det kan velges, ellers «Fant ikke kostnadssted for saken. Prøv igjen
  senere.»
- `tilstandFraForelopigVedtak` får `foreslattKostnadssted` og `kostnadsstedKanVelges`. Kan det ikke
  velges, bruker den forslaget. `nyttSkjema` i `SakPage.tsx` sender dem videre.

Ingen endring i `useForelopigVedtak.ts` eller oppsummeringen.

`SakPage.tsx` lager starttilstanden før oppsettet er lastet. Derfor tar `startTilstand` alltid
forslaget, som i dag, og `tilstandFraForelopigVedtak` velger først når oppsettet er der. Er oppsettet
ikke lastet, viser skjemaet det ikke heller, så tilstanden brukes ikke før det er klart.

### 4. MSW-mock

`mocks/handlers.ts`:

- Oppsettet får `kostnadsstedKanVelges: false`.
- `POST …/forelopig-vedtak` ved innvilgelse: `body.kostnadssted` må være
  `foreslattKostnadssted(sak.behandlendeEnhet)`, ellers `ugyldig()`.

### 5. Dokumentasjon

- `oebs/README.md`, punktet *Kostnadssteder*: kostnadsstedet er det foreslåtte, og saksbehandler kan
  ikke endre det så lenge `KOSTNADSSTED_KAN_VELGES` er `false`.
- `kostnadssted_forelopig_vedtak.md`: én linje under tittelen om at kort 772 har låst valget, med
  lenke hit.
- KDoc på `BestillTilsagnIOebs`: «det saksbehandler valgte» blir «det som ble satt ved foreløpig
  vedtak».

Ingen nye eventer eller handlere, så `event-flow.md` regenereres ikke.

### 6. Tester

- `ForelopigVedtakApiTest`:
  - Testsakene får en behandlende enhet som står på lista, og den innloggede får tilgang til den.
    Testene som sender `5772`, bruker en sak med 5772 som behandlende enhet.
  - Innvilgelse med et annet kostnadssted enn forslaget gir 400 på `kostnadssted`, og ingen event.
  - Sak hos 2103 med enheten for virksomhetens kommune gir 202. Testoppsettet gir
    `BehandlendeEnhetUtleder` med Ereg og Norg mocket, som i `SaksbehandlingSakApiTest`.
  - Sak hos 2103 der oppslaget feiler, gir 400 på `kostnadssted`.
  - Sak med behandlende enhet utenfor lista gir 400 på `kostnadssted`.
- `ForelopigVedtakOppsettTest`: `kostnadsstedKanVelges` er `KOSTNADSSTED_KAN_VELGES`.
- `SaksbehandlingSakApiTest`: testene for `foreslattKostnadssted` skal bestå uendret.

Grenen med `KOSTNADSSTED_KAN_VELGES = true` testes ikke automatisk, fordi konstanten ikke kan endres i
test. Den sjekkes manuelt lokalt før merge: sett `true`, velg et annet kostnadssted, og se at det går
gjennom.

Frontend: `pnpm typecheck` og `pnpm lint` i `frontend/saksbehandling`, og manuell sjekk mot MSW for
innvilgelse, redusert beløp, avslag, retur og beslutters visning.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/Kostnadssted.kt` | Konstanten, `foreslaKostnadssted`, KDoc |
| `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/SakApi.kt` | Kaller `foreslaKostnadssted` i `Kostnadssted.kt` |
| `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/ForelopigVedtakApi.kt` | Sjekk mot forslaget, felt i oppsettet |
| `backend/src/main/kotlin/no/nav/ekspertbistand/event/handlers/BestillTilsagnIOebs.kt` | KDoc |
| `backend/src/main/kotlin/no/nav/ekspertbistand/oebs/README.md` | Punktet om kostnadssteder |
| `backend/src/test/kotlin/no/nav/ekspertbistand/saksbehandling/ForelopigVedtakApiTest.kt` | Testene i steg 6 |
| `backend/src/test/kotlin/no/nav/ekspertbistand/saksbehandling/ForelopigVedtakOppsettTest.kt` | Nytt felt |
| `frontend/saksbehandling/src/hooks/useForelopigVedtakOppsett.ts` | `kostnadsstedKanVelges` |
| `frontend/saksbehandling/src/components/forelopigVedtak/forelopigVedtak.ts` | Validering, retur |
| `frontend/saksbehandling/src/components/forelopigVedtak/ForelopigVedtakSkjema.tsx` | Skrivebeskyttet felt |
| `frontend/saksbehandling/src/pages/SakPage.tsx` | `nyttSkjema` |
| `frontend/saksbehandling/src/mocks/handlers.ts` | Oppsett og sjekk |
| `specifications/kostnadssted_forelopig_vedtak.md` | Henvisning hit |

## Kanttilfeller og feilmodus

- **Vanlig sak:** skjemaet viser og sender behandlende enhet, og API-et godtar den.
- **Sak hos Vikafossen:** skjemaet viser og sender enheten for virksomhetens kommune. API-et slår den
  opp på nytt og sammenligner.
- **Oppslaget for Vikafossen er forbigående nede:** Ereg eller Norg er nede, svarer 5xx eller får
  tidsavbrudd etter tre forsøk. Når saken hentes, er feltet tomt, og skjemaet viser «Fant ikke
  kostnadssted for saken. Prøv igjen senere.» Når saken sendes, gir API-et 400 på `kostnadssted`.
  Saksbehandler prøver igjen.
- **Oppslaget for Vikafossen feiler varig:** Ereg svarer 404 for virksomheten, eller virksomheten har
  ingen forretningsadresse med kommunenummer. Andre saker kan ikke få dette, fordi de ble rutet på
  virksomhetens kommune da de ble opprettet. Forslaget er alltid null, og saken kan ikke innvilges.
  Det er feil i datagrunnlaget, som en utvikler må analysere ut fra `error`-loggen.
- **Norg finner ingen enhet for kommunen:** `BehandlendeEnhetService` faller tilbake til 0391. Det
  gir et forslag, ikke en feil.
- **Behandlende enhet, eller Norg-enheten for Vikafossen, står ikke på lista:** skal ikke skje.
  `foreslaKostnadssted` logger `error` med enhetene, forslaget er null, og saken kan ikke innvilges
  før en utvikler har rettet dataene.
- **Retur fra beslutter:** skjemaet viser forslaget. Har Norg endret seg siden forrige innsending,
  kan det være et annet enn det beslutter så.
- **Frontend og backend deployes hver for seg:** requesten er uendret. En gammel frontend sender
  forslaget fra comboboxen og godtas, med mindre saksbehandler har endret det.
- **Arena-sak:** ingen forslag, ingen oppslag og ingen logg. Saken har ikke skjemaet.
- **Gamle innstillinger i dev uten kostnadssted:** uendret. `BestillTilsagnIOebs` bruker behandlende
  enhet.

## Åpne spørsmål

Ingen.

## 🔴 Rød sone

- [ ] Sjekken i API-et: at innvilgelse bare godtas når kostnadsstedet er det foreslåtte, også når
      forslaget er null.

## Ferdig når

- [ ] Saksbehandler ser kostnadsstedet i skjemaet og forhåndsvisningen, men kan ikke endre det.
- [ ] API-et avviser et annet kostnadssted enn det foreslåtte.
- [ ] Med `KOSTNADSSTED_KAN_VELGES = true` kan saksbehandler velge igjen, sjekket manuelt lokalt.
- [ ] Testene i steg 6 er grønne, og frontend har bestått typecheck og lint.
- [ ] Verifisert i dev med en innvilgelse, og bestillingen har riktig kostnadssted.
