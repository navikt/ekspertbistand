# Vise om deltakeren har andre tiltak

Trello: <https://trello.com/c/OCOuTVFt/746-vise-om-en-person-er-p%C3%A5-tiltak>
(kort 746, kort-ID `6b0974dde281e7217076a087`)

## Mål

Saksbehandler skal se om deltakeren har andre pågående eller planlagte tiltak.
Backend slår opp i tiltakshistorikken hos Team Valp og gir antallet. Saken man
står på, telles ikke med.

## Figma

Fil `lvEwrzOupYmavMI2QmsMPI` (Ekspertbistand). Taggen står under lenken
«Personoversikt - Modia» i boksen «Deltakere».

| Node | Viser |
|------|-------|
| [`1452:30051`](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1452-30051) | Grønn tag «Ingen andre tiltak» |
| [`1452:30423`](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1452-30423) | Oransje tag «1 annet tiltak planlagt/pågår» |

## Beslutninger og innspill

| Kilde | Innhold |
|-------|---------|
| Kort 746, beskrivelse | Saksbehandler må vite om det finnes pågående eller planlagte tiltak. Tiltakshistorikken kan brukes. |
| Kort 746, beskrivelse | Søknaden man står på, må ignoreres. |
| Ken, kommentar 2026-11-27 | Bilde av tiltakshistorikken i Modia, der brukeren er søkt inn på noen tiltak og venter på oppstart i andre (gjengitt av Anders 2026-12-29). |
| Anders, 2026-12-29 | Dette kortet tar bare backend. Frontend kommer senere. |
| Anders, 2026-12-29 | Arena-saker får ingen tagg. De behandles utelukkende i Arena. |

## Avgrensning

- Ingen endringer i `frontend/`.
- Ingen oppslag for saker med kilde `ARENA`.
- Ingen liste med detaljer om tiltakene, bare antallet.
- Ingenting lagres. Oppslaget gjøres hver gang.

## Tilnærming

### 1. Klient mot tiltakshistorikken

`TiltakshistorikkClient` kaller `POST /api/v1/historikk` med
`{"identer": [...]}` og M2M-token fra Entra ID.

| | |
|---|---|
| URL | `http://tiltakshistorikk.team-mulighetsrommet` |
| Scope | `api://{dev,prod}-gcp.team-mulighetsrommet.tiltakshistorikk/.default` |

Svaret leses tolerant: bare `type`, `id`, `status` og `sluttDato` leses, `type` og
`status` som tekst, og andre felt ignoreres. Nye verdier hos Valp skal ikke gi feil.

### 2. Historiske fødselsnummer

Historikken er lagret per fødselsnummer. `PdlApiKlient` får `hentIdenter`
(`grupper = FOLKEREGISTERIDENT`, `historikk = true`), og alle identene sendes i
samme kall.

### 3. Hva som telles

| Type | Statuser som telles |
|------|---------------------|
| `ArenaDeltakelse` | `AKTUELL`, `INFORMASJONSMOTE`, `TAKKET_JA_TIL_TILBUD`, `TILBUD`, `VENTELISTE`, `GJENNOMFORES` |
| `TeamKometDeltakelse` (`status.type`) | `UTKAST_TIL_PAMELDING`, `SOKT_INN`, `VURDERES`, `VENTELISTE`, `VENTER_PA_OPPSTART`, `DELTAR` |
| `TeamTiltakAvtale` | `PAABEGYNT`, `MANGLER_GODKJENNING`, `KLAR_FOR_OPPSTART`, `GJENNOMFORES` |

- En deltakelse med `sluttDato` før i dag telles ikke, uansett status.
- En ukjent status eller type telles, og logges. Feil oransje er bedre enn feil
  grønn.

### 4. Saken man står på

Saker med kilde `EKSPERTBISTAND` har ingen deltaker i Arena. Valp leser ennå
ikke topicet vårt. Når de gjør det, er id-en sak-ID-en, så deltakelser med
`id == sakId` telles ikke.

### 5. Endepunkt

`GET /api/saksbehandling/v1/saker/{sakId}/andre-tiltak`

```json
{ "antall": 1 }
```

- Saker med kilde `ARENA` gir 404 etter tilgangskontrollen, uten oppslag.
- Eget endepunkt, så saken kan vises selv om tiltakshistorikken er nede.
- Samme tilgangskontroll som `GET /saker/{sakId}`: rolle `SAKSBEHANDLER` eller
  `BESLUTTER`, behandlende enhet og Tilgangsmaskinen.
- Sporingslogges til ArcSight.
- Feiler PDL eller tiltakshistorikken, svarer vi 503. Vi gir aldri `0` når vi
  ikke vet.
- Åpnes bare utenfor prod, som de andre saksrutene.

### 6. Tilgang

- Vi legger til utgående regel i `nais/dev-gcp-backend.yaml` og
  `prod-gcp-backend.yaml`.
- Team Valp må gi `ekspertbistand-backend` innkommende tilgang med rollen
  `tiltakshistorikk-read` (PR i `navikt/mulighetsrommet`). Uten den virker ikke
  oppslaget i dev.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `tiltakshistorikk/TiltakshistorikkClient.kt` (ny) | Klient og DTO-er |
| `tiltakshistorikk/AndreTiltak.kt` (ny) | Tellereglene |
| `pdl/PdlApiKlient.kt`, `graphql/pdl/HentIdenter.graphql` | Historiske identer |
| `saksbehandling/AndreTiltakApi.kt` (ny) | Endepunktet |
| `Application.kt` | DI og rute |
| `nais/*-gcp-backend.yaml` | Utgående regel |
| `test/.../mocks/`, `LocalApplication.kt` | Mock av tiltakshistorikken |
| `tiltakshistorikk/README.md` | Beskriv oppslaget |

## Kanttilfeller og feilmodus

| Tilfelle | Utfall |
|----------|--------|
| Tom historikk | `0` |
| Personen har byttet fødselsnummer | Alle identer tas med |
| Annen ekspertbistand fra Arena som fortsatt pågår | Telles |
| Annen ekspertbistand fra ny løsning | Telles først når Valp leser topicet vårt |
| Saken har kilde `ARENA` | 404, ingen oppslag |
| Manglende tilgang til personen | 403, ingen oppslag |

## Åpne spørsmål

1. Skal `PAABEGYNT` (Team Tiltak) og `UTKAST_TIL_PAMELDING` (Komet) telle som
   planlagt? Spec-en teller dem. Hanna bør bekrefte.
2. Innhenting av tiltakshistorikk og historiske identer er en ny behandling hos
   oss. Må behandlingskatalogen (B591) og ROS oppdateres før prod?

## Delproblemer

1. Klient mot tiltakshistorikken, mock og nais-regel.
2. Historiske identer fra PDL.
3. Tellereglene, inkludert saken man står på.
4. Endepunkt med tilgangskontroll, sporingslogg og README.

## Ferdig når

- [ ] Endepunktet gir riktig antall for pågående og planlagte tiltak.
- [ ] Saken man står på, telles ikke.
- [ ] Saker med kilde `ARENA` gir ingen oppslag.
- [ ] Avsluttede og avbrutte deltakelser telles ikke.
- [ ] Feil mot PDL eller tiltakshistorikken gir 503.
- [ ] Uten tilgang til saken gjøres det ingen oppslag.
