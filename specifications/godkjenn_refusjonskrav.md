# Godkjenn refusjonskrav

> **Endret i kort 747:** Se [`kontroll_refusjonskrav_oppgaver.md`](kontroll_refusjonskrav_oppgaver.md).
> Kontrollen gir status `KONTROLLERT`. Godkjenning krever `KONTROLLERT`, og retur fra beslutter setter kravet tilbake til `KONTROLLERT`, ikke `MOTTATT`.

Godkjenning med redusert beløp er beskrevet i
[`godkjenn_refusjonskrav_redusert.md`](godkjenn_refusjonskrav_redusert.md).
Full og redusert godkjenning viser samme kvitteringsside etter sending til beslutter.

Trello: https://trello.com/c/VpYG6n6E/758
Kort-ID: `6b0d694a213c59181ccade47`

## Mål

Saksbehandler skal kunne godkjenne et mottatt refusjonskrav etter
dokumentkontrollen. Godkjenningen blir en foreløpig vurdering som går til
beslutter, slik som foreløpig vedtak på søknaden. Beslutter godkjenner
vurderingen eller returnerer den til saksbehandler.

Dette beskriver full godkjenning i kort 758. Redusert beløp er en egen utvidelse.
Avslag kommer senere.

## Bakgrunn

- `refusjonskrav` har én rad per innsending. Nyeste rad er gjeldende krav.
  `RefusjonskravStatuskode` har `MOTTATT` og `NY_INNSENDING_KREVES`.
- `Refusjonskontroll` har steg 1, «Kan refusjonskravet behandles med
  dokumentasjonen som er mottatt?». «Ja» viser i dag bare en tekst om at
  videre behandling ikke er tilgjengelig.
- Topartskontrollen for søknaden er knyttet til `sak.status`:
  `TIL_BESLUTNING` gir oppgavetypen `SOKNAD_BESLUTTER`, og
  `sak.beslutter_ident` er søknadens beslutter. Saken er `INNVILGET` når
  refusjonen behandles, så refusjonen trenger egen tilstand og egen
  beslutter.
- `Oppgavetype` har `REFUSJON`, men ikke «Refusjon - beslutter».
  `listevisning.md`, `tildeling_detaljvisning.md` og
  `oversikt_refusjon_sluttrapport.md` har utsatt den til nå.
- `sluttrapport.status` kan være `MOTTATT`, `BEKREFTET` eller
  `NY_INNSENDING_KREVES`.

## Beslutninger

Kortet er lest 2026-11-30. Det har ingen kommentarer, sjekklister eller
vedlegg.

| Kilde | Beslutning |
|-------|------------|
| Kort 758 | Saksbehandler velger utfall og sender til beslutter. Beslutter godkjenner eller returnerer. Saksbehandler og beslutter kan ikke være samme person. |
| Kort 758 | Utbetaling til OEBS, vedtaksbrev, varsel og klage er utenfor scope. |
| Avklaring i samtalen, 2026-11-30 | Bare godkjent-løpet bygges nå. |
| Avklaring i samtalen, 2026-11-30 | «Neste» i steg 1 går til steg 2. Saksbehandler kan gå tilbake og endre svaret i steg 1. |
| Avklaring i samtalen, 2026-11-30 | Godkjenning krever bekreftet sluttrapport. |
| Avklaring i samtalen, 2026-11-30 | Godkjenning lager en foreløpig vurdering som sendes til beslutter, som for søknaden. |
| `ny_innsending_refusjonskrav.md`, 2026-11-30 | Dokumentkontrollen krever ikke sluttrapport. Bekreftet sluttrapport kreves først for refusjonsbehandlingen. |
| Avklaring i samtalen, 2026-11-30 | Beslutterdelen (tildeling, godkjenning og retur) bygges i samme omgang. |
| Avklaring i samtalen, 2026-11-30 | Beslutningen skal se ut og virke som for søknaden. |
| Avklaring i samtalen, 2026-11-30 | Steg 2 viser alle tre valgene. «Godkjenn med redusert beløp» og «Avslå» er deaktivert til de er bygd. |
| Oppdatert avklaring i samtalen | Arbeidsgiver ser et eget kort «Dere har fått godkjent refusjonskrav» med beløp, vedtaksdato og tydelig merket brevutkast. |

### Valg i spesifikasjonen

Disse forslagene skal gjennomgås før implementasjon:

- Statusen ligger i `refusjonskrav.status`, ikke i `sak.status`. Saken
  forblir `INNVILGET`. `sak.status` beskriver søknadsbehandlingen, og et
  nytt krav etter ny innsending får egen rad og egen status.
- Retur fra beslutter setter kravet tilbake til `MOTTATT`, ikke
  `UNDER_BEHANDLING` som kortet sier. Søknaden bruker
  `OPPRETTET → UNDER_BEHANDLING` når saksbehandler tildeles. Refusjonen
  bruker sakens tildeling og har ingen slik overgang, så
  `UNDER_BEHANDLING` ville betydd det samme som `MOTTATT`. Et mottatt krav
  med rad i `refusjon_retur` gir oppgavetypen `REFUSJON_RETUR`, slik
  søknaden har `SOKNAD_RETUR`. Typen lagres ikke, men utledes. Returen vises
  fra `refusjon_retur`.
- Beslutter tildeles kravet, ikke saken. `sak.beslutter_ident` er fortsatt
  søknadens beslutter.
- Godkjent beløp er alltid kravets beløp i dette kortet. Saksbehandler
  skriver ikke inn et beløp.
- Den som sendte vurderingen kan ikke godkjenne den. Søknadens
  saksbehandler eller beslutter er ikke utelukket, som for søknaden.

## Skisser og Aksel

| Figma-lenke | Innhold |
|-------------|---------|
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1245-16374 | Steg 1. «Ja → refusjonskravet kan behandles.» er valgt, og knappen «Neste» vises. |
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=506-27627 | Steg 2. Radioknapper under «Vurdering», grønt kort «Vurdering - godkjenn refusjonskrav», forhåndsvisning av brev og knappene «Forrige» og «Send til beslutter». |
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=452-23832 | Etter innsending. Overskriften «Foreløpig vurdering sendt til beslutter», samme grønne kort uten skjema, forhåndsvisning av brev og lenken «Forhåndsvis foreløpig vurdering - refusjon». |

Kortet har radene Tilskudd, Refusjon å utbetale, Kontonummer, Deltaker og
Arbeidsgiver. Skissene viser også en forhåndsvisning av brevet og lenken
«Forhåndsvis foreløpig vurdering - refusjon».

### Utkast til brev

Brevet finnes som et tynt utkast, slik at visningen har noe å vise. Teksten
er plassholder og skal skrives om senere.

- Mal: `dokumentmaler/templates/refusjonsvurderingArbeidsgiverGodkjent/`.
  Brevet er til arbeidsgiver og viser tiltaket, deltakeren, kravet og
  godkjent beløp.
- Rute: `GET /api/saksbehandling/v1/saker/{sakId}/refusjon/{kravId}/forelopig-vurdering/brev`,
  med `?visning=forhandsvisning` for inline visning. Saksbehandler og
  beslutter med tilgang til saken kan hente brevet.
- `KONTROLLERT`: forhåndsvisning med godkjent beløp lik kravet, dagens dato
  og innlogget saksbehandler.
- `TIL_BESLUTNING` og `GODKJENT`: bygges fra siste lagrede foreløpige
  vurdering.
- Andre statuser, eldre krav og Arena-saker gir 404.
- Frontend viser brevet i steg 2 når «Godkjenn refusjonskrav» er valgt, og
  etter innsending og godkjenning.
- Brevet lagres ikke, journalføres ikke og sendes ikke. Journalføring av det
  endelige brevet kom senere, se `journalfor_vedtaksbrev_refusjon.md` (kort 778).

Ingen skisse viser beslutterpanelet for refusjon. Det følger søknadens
beslutterpanel: samme kort, «Godkjenn» og «Returner» med `ReturModal`.

Frontend bruker `@navikt/ds-react` `^8.16.1`, installert 8.23.2. Aksel MCP er
brukt til å lese API-ene for `Radio`, `RadioGroup` og `InfoCard`.

- Steg 1 beholder dagens `Select`. Valget «Ja» viser `Button` «Neste».
- Steg 2 bruker `RadioGroup` med legend «Vurdering» og tre `Radio`:
  «Godkjenn refusjonskrav», «Godkjenn med redusert beløp» og «Avslå
  refusjonskrav». De to siste har `disabled`. Aksel fraråder deaktiverte
  radioknapper fordi de er vanskelige å oppdage. Ledeteksten til hver av
  dem slutter derfor med «(kommer senere)», slik at skjermlesere og seende
  brukere får vite hvorfor valget ikke kan velges. Teksten står i
  ledeteksten og ikke i `description`: axe unntar ledeteksten til et
  deaktivert felt fra kontrastkravet, men ikke beskrivelsen.
- Kortet er `InfoCard` med `data-color="success"` og `size="small"`, som
  `VurderingKort` for søknaden. `VurderingKort` er i samme app og
  gjenbrukes eller utvides.
- «Forrige» er `Button variant="secondary"`, «Send til beslutter» er
  primær `Button`.
- Beslutters panel gjenbruker `Beslutterhandlinger`, `ReturModal` og
  `ReturInfoKort` fra søknaden. Teksten og endepunktene tilpasses
  refusjon.

## Tilstander

```text
MOTTATT ── godkjenn ──▶ TIL_BESLUTNING ── beslutter godkjenner ──▶ GODKJENT
   ▲                          │
   └──────── retur ───────────┘
```

`NY_INNSENDING_KREVES` virker som før. Bare nyeste krav kan vurderes.
`GODKJENT` er sluttstatus i dette kortet. Utbetaling er neste steg.

Oppgavetype for en innvilget sak fra ny løsning:

| Nyeste krav | Oppgavetype | Rolle |
|-------------|-------------|-------|
| `MOTTATT` uten retur | `REFUSJON` | `SAKSBEHANDLER` |
| `MOTTATT` med retur | `REFUSJON_RETUR` | `SAKSBEHANDLER` |
| `TIL_BESLUTNING` | `REFUSJON_BESLUTTER` | `BESLUTTER` |
| `NY_INNSENDING_KREVES`, `GODKJENT` | Ingen | Ingen |

## Krav

### Saksbehandler: steg 1 og 2

- Steg 1: «Ja» viser «Neste». «Nei» virker som før.
- «Neste» går til steg 2 bare når sluttrapporten er `BEKREFTET`. Ellers
  vises en `LocalAlert` med status `warning`: «Sluttrapporten må være
  bekreftet før refusjonskravet kan godkjennes.»
- Steg 2 viser valget, `InfoCard` og knappene «Forrige» og «Send til
  beslutter».
- «Forrige» går til steg 1 med «Ja» valgt. Ingenting lagres før
  «Send til beslutter».
- Etter 202 venter panelet på at kravet blir `TIL_BESLUTNING`, som
  dokumentkontrollen gjør i dag.
- Når kravet er `TIL_BESLUTNING`, ser saksbehandler overskriften
  «Foreløpig vurdering sendt til beslutter» og kortet uten skjema, som i
  skisse 452-23832.
- Etter retur viser panelet `ReturInfoKort` over steg 1.

### Endepunkt: send til beslutter

`POST /api/saksbehandling/v1/saker/{sakId}/refusjon/{refusjonskravId}/forelopig-vurdering`

```json
{ "utfall": "GODKJENN" }
```

- Rollen `SAKSBEHANDLER`, tilgang til enhet og Tilgangsmaskinen, kilde
  `EKSPERTBISTAND` og tildelt saksbehandler, som for dokumentkontrollen.
- Låser saken og sjekker på nytt:
  - Saken er `INNVILGET`, ellers 409 `SAK_UGYLDIG_STATUS`.
  - Kravet er nyeste krav med `MOTTATT`, ellers 409
    `REFUSJONSKRAV_ENDRET`.
  - Sluttrapporten er `BEKREFTET`, ellers 409
    `SLUTTRAPPORT_IKKE_BEKREFTET`.
  - Kravets beløp er ikke over innvilget beløp, ellers 409
    `BELOP_OVER_TILSKUDD`.
- Publiserer `RefusjonskravSendtTilBeslutter` og svarer 202.
- `utfall` er en enum med bare `GODKJENN` nå. Andre verdier gir 400.
- Monteres bare utenfor prod, som vurderingsruten fra kort 729.

### Endepunkt: beslutter

- `POST …/refusjon/{refusjonskravId}/beslutter-tildeling` tildeler
  innlogget beslutter kravet.
- `POST …/refusjon/{refusjonskravId}/vedtak` med
  `{ "forelopigVurderingVersjon": n }` godkjenner.
- `POST …/refusjon/{refusjonskravId}/retur` med
  `{ "forelopigVurderingVersjon": n, "aarsaker": [...], "forklaring": "…" }`
  returnerer. Årsaker og lengdegrense er som `ReturArsak` og
  `MAKS_FORKLARING_LENGDE` for søknaden.
- Krever rollen `BESLUTTER`, tilgang til enhet og Tilgangsmaskinen og kilde
  `EKSPERTBISTAND`. Vedtak og retur krever at innlogget er beslutter på
  kravet.
- Kravet må være nyeste og `TIL_BESLUTNING`, og versjonen må være siste.
  Ellers 409 som `BeslutterApi`.
- Habilitet: den som sendte siste vurdering kan ikke tildeles eller
  godkjenne. Gir 403 `BESLUTTER_INHABIL`. Retur sjekker ikke habilitet.
- Alle svarer 202. Lagringen gjøres av handlere.

### Hendelser

Nye felt bruker domain-typer i `event/domain/`, med egne enums og
uttømmende `tilDomain()` uten `else`.

| Event | Innhold |
|-------|---------|
| `RefusjonskravSendtTilBeslutter` | `refusjonskravId`, `sakId`, `soknadId`, `utfall` (`RefusjonsutfallDomain.GODKJENN`), `kravBelop`, `godkjentBelop`, `innvilgetBelop`, `innstiltAvIdent`, `innstiltAvNavn`, `tidspunkt` |
| `RefusjonskravTildeltBeslutter` | `refusjonskravId`, `sakId`, `soknadId`, `beslutterIdent`, `beslutterNavn`, `tidspunkt` |
| `RefusjonskravGodkjent` | `refusjonskravId`, `sakId`, `soknadId`, `forelopigVurderingVersjon`, `godkjentBelop`, `fattetAvIdent`, `fattetAvNavn`, `tidspunkt` |
| `RefusjonsvedtakLagret` | `refusjonsvedtakId`, `refusjonskravId`, `sakId`, `soknadId`, `utfall`, `godkjentBelop`, `innstiltAvIdent`, `innstiltAvNavn`, `innstiltTidspunkt`, `fattetAvIdent`, `fattetAvNavn`, `tidspunkt` |
| `RefusjonskravReturnert` | `refusjonskravId`, `sakId`, `soknadId`, `forelopigVurderingVersjon`, `aarsaker` (`ReturArsakDomain`), `forklaring`, `returnertAvIdent`, `returnertAvNavn`, `tidspunkt` |

`aggregateRootId` er `soknadId`, som for de andre sakseventene.
`RefusjonskravGodkjent` har beløpet, slik at utbetalingen (kort 679) ikke
trenger å lese projeksjoner.

`GodkjennRefusjonskrav` publiserer `RefusjonsvedtakLagret` i samme transaksjon
som vedtaket, og bare når vedtaket ble lagret. Konsumenten er
`FakturerRefusjonIOebs`, som fakturerer i OeBS. Se
[`fakturere_oebs_refusjon_godkjent.md`](fakturere_oebs_refusjon_godkjent.md).

Handlere:

- `LagreForelopigRefusjonsvurdering`: setter kravet til `TIL_BESLUTNING`
  og lagrer neste versjon. Gjør ingenting hvis kravet ikke er nyeste
  `MOTTATT`.
- `TildelRefusjonBeslutter`: setter beslutter på kravet hvis det er
  `TIL_BESLUTNING`, eventen er nyere og beslutteren er habil.
- `GodkjennRefusjonskrav`: sjekker status, versjon og habilitet på nytt,
  lagrer vedtaket og setter kravet til `GODKJENT`.
- `ReturnerRefusjonsvurdering`: lagrer returen og setter kravet til
  `MOTTATT`.
- Hver event gir én saksloggpost, også ved reprosessering.
  `event_id UNIQUE` stopper duplikater.

### Lagring (V45)

- `refusjonskrav`: nye nullable kolonner `beslutter_ident`,
  `beslutter_navn` og `beslutter_tildeling_event_id`, med CHECK på at
  ident og navn er satt sammen.
- `forelopig_refusjonsvurdering`: `id`, `refusjonskrav_id` (FK), `versjon`,
  `event_id UNIQUE`, `utfall`, `godkjent_belop`, `innstilt_av_ident`,
  `innstilt_av_navn`, `sendt_tidspunkt`. UNIQUE
  `(refusjonskrav_id, versjon)`.
- `refusjonsvedtak`: `id`, `refusjonskrav_id` (FK, UNIQUE),
  `forelopig_refusjonsvurdering_id` (FK), `utfall`, `godkjent_belop`,
  `fattet_av_ident`, `fattet_av_navn`, `fattet_tidspunkt`,
  `event_id UNIQUE`.
- `refusjon_retur`: `id`, `refusjonskrav_id` (FK),
  `forelopig_refusjonsvurdering_id` (FK), `returnert_av_ident`,
  `returnert_av_navn`, `aarsaker TEXT[]`, `forklaring` (maks 1000 tegn),
  `event_id UNIQUE`, `opprettet`.
- `RefusjonskravStatuskode` får `TIL_BESLUTNING` og `GODKJENT`.

### Visning og liste

- `RefusjonStatusDto` får `forelopigVurdering`, `retur` og `vedtak` for
  saksbehandling. Identer og navn går ikke til arbeidsgiver.
- `Oppgavetype` får `REFUSJON_BESLUTTER` med rollen `BESLUTTER` og
  `REFUSJON_RETUR` med rollen `SAKSBEHANDLER`. Listen viser
  «Refusjon - retur» for krav som er sendt i retur.
  `hentMottatteInnsendinger` og `oppgaver` tar med krav med
  `TIL_BESLUTNING`. Listen viser «Refusjon - beslutter» og beslutteren på
  kravet.
- Saksdetaljen viser beslutterpanelet i refusjonsfanen når innlogget er
  beslutter på kravet.

### Arbeidsgiver

- `TIL_BESLUTNING` vises som `MOTTATT`.
- `GODKJENT` gir sidestatus «Refusjonskrav godkjent» og et eget kort
  «Dere har fått godkjent refusjonskrav» over innsendingskortet.
- Godkjenningskortet viser vedtaksdato, endelig beløp og dagens brevutkast.
  Brevet hentes ved åpning og er tydelig merket som utkast.
  PDF-lenken heter «Vedtak - refusjon.pdf», og brevoverskriften er
  «Vedtak - refusjon». Det samme gjelder i saksbehandling etter godkjenning.
  Se `godkjenn_refusjonskrav_redusert.md` for API og tilgang.
- «Refusjonskrav sendt inn» beholder opprinnelig beløp og vedlegg,
  uten Godkjent-tag.
- Ingen varsel. Det kommer med kort 752.

### Observerbarhet

- Logg `sakId`, `refusjonskravId` og resultatkode. Ikke logg beløp,
  forklaring, navn eller orgnr.

## Berørte filer

- Backend:
  - `refusjon/RefusjonskravVurdering.kt`
  - `refusjon/RefusjonDb.kt`
  - ny `refusjon/RefusjonBeslutterApi.kt`
  - `refusjon/RefusjonRouting.kt`
  - `saksbehandling/Oppgavetype.kt`
  - `saksbehandling/SakApi.kt` (liste)
  - `event/Events.kt`
  - `event/domain/`
  - fire nye handlere i `event/handlers/`
  - sakslogg
  - `db/migration/V45__refusjon_beslutter.sql`
  - `event-flow.md` (generert)
- Saksbehandling:
  - `components/Refusjonskontroll.tsx`
  - `components/forelopigVedtak/VurderingKort.tsx`
  - nytt beslutterpanel for refusjon
  - `hooks/useRefusjon.ts`
  - `pages/SakPage.tsx`
  - liste og `rolleForOppgave`
  - `mocks/handlers.ts`
  - `e2e/refusjonskrav.spec.ts`
- Arbeidsgiver:
  - `v2/components/RefusjonskravSendtInnKort.tsx` og `useRefusjonStatus`
    i `frontend/client`
- Testdata: `LokaleSaker` får et krav til beslutning og et godkjent krav.
- Spesifikasjoner: `sak-datamodell.md` og `ny_innsending_refusjonskrav.md`.

## Kanttilfeller og feilmodus

- Arbeidsgiver sender nytt krav mens et krav er `TIL_BESLUTNING`:
  innsending avvises som i dag, fordi bare `NY_INNSENDING_KREVES` åpner
  skjemaet.
- To saksbehandlere sender samtidig: låsen på saken og nyeste-sjekken i
  handleren gjør at bare én vurdering lagres.
- Beslutter godkjenner en gammel versjon: 409 `REFUSJONSVURDERING_ENDRET`.
- Sluttrapporten får krav om ny innsending etter at refusjonen er sendt til
  beslutter: beslutter kan fortsatt godkjenne. Sluttrapporten sjekkes bare
  ved innsending til beslutter.
- Rullerende deploy: gamle podder kan ikke lese `TIL_BESLUTNING` og
  `GODKJENT` i `valueOf`. Ruten finnes ikke i prod, så prod har ingen slike
  rader.
- Innvilget beløp mangler: 409 `BELOP_OVER_TILSKUDD` heller enn å godkjenne
  uten grense.

## Utenfor scope

- Godkjenning med redusert beløp og avslag.
- Endelig brevtekst, brev til deltaker, journalføring og utsending av brev.
  Journalføringen er beskrevet i `journalfor_vedtaksbrev_refusjon.md` (kort 778).
- Utbetaling til OEBS (kort 679), varsel til arbeidsgiver (kort 752) og
  avslutning av saken (kort 753).
- Påminnelser og klage.
- Statistikk for refusjon.

## Ferdig når

- [ ] «Ja» og «Neste» går til steg 2, og «Forrige» går tilbake med svaret bevart.
- [ ] Steg 2 viser tre valg. Bare «Godkjenn refusjonskrav» kan velges.
- [ ] Steg 2 stopper med melding når sluttrapporten ikke er bekreftet, både i frontend og backend.
- [ ] «Send til beslutter» gir `TIL_BESLUTNING`, versjon 1 og én saksloggpost.
- [ ] Listen viser «Refusjon - beslutter», og beslutter kan tildele seg kravet.
- [ ] Beslutter kan godkjenne. Kravet blir `GODKJENT` med godkjent beløp.
- [ ] Beslutter kan returnere. Kravet blir `MOTTATT`, og saksbehandler ser returen.
- [ ] Den som sendte vurderingen kan ikke tildeles eller godkjenne.
- [ ] Arbeidsgiver ser eget godkjenningskort med vedtaksdato, endelig beløp og tydelig merket brevutkast. JSON-responsen inneholder ikke Nav-ansattes navn eller ident.
- [ ] Tester dekker tilgang, statuser, sluttrapportsjekk, beløpsgrense, versjon, habilitet, retur og reprosessering.
- [ ] Ingen utbetaling, journalføring eller varsel utløses. Brevutkastet rendres på forespørsel.
