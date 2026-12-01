# Kontrollert refusjonskrav og én oppgave per sak

Trello: https://trello.com/c/TWTQhjad/747
Kort-ID: `6b0d39caf2e092f0b81c22e2`

## Mål

En sak med både mottatt sluttrapport og mottatt refusjonskrav står i dag på
to rader i oppgavelisten. Det er forvirrende. Saksbehandler skal se én
saksbehandleroppgave per sak, og alltid den som kan behandles nå.

Arbeidsgiver kan sende refusjonskravet før sluttrapporten. Da skal
saksbehandler kunne kontrollere vedleggene på kravet med en gang, og
kontrollen skal lagres. Refusjonskravet får derfor statusen `KONTROLLERT`.

## Bakgrunn

- `oppgaver()` i `saksbehandling/Oppgavetype.kt` gir én oppgave per mottatt
  innsending, med refusjon foran sluttrapport. Listen gir én rad per
  oppgave (`oversikt_refusjon_sluttrapport.md`).
- Steg 1 i `Refusjonskontroll` spør om refusjonskravet kan behandles med
  dokumentasjonen som er mottatt. «Nei» lagres som `NY_INNSENDING_KREVES`.
  «Ja» lagres ikke. «Neste» stopper når sluttrapporten ikke er
  `BEKREFTET` (`godkjenn_refusjonskrav.md`).
- `refusjonskrav.status` har `MOTTATT`, `NY_INNSENDING_KREVES`,
  `TIL_BESLUTNING` og `GODKJENT` (V45). Retur fra beslutter setter kravet
  tilbake til `MOTTATT`.
- Arbeidsgiver kan ikke sende ny sluttrapport etter `BEKREFTET`
  (`kanSendeInnSluttrapport`).

## Beslutninger

Kortet er lest 2026-11-30. Det har ingen kommentarer, sjekklister eller
vedlegg.

| Kilde | Beslutning |
|-------|------------|
| Avklaring i samtalen, 2026-11-30 | Kortbeskrivelsen («sluttrapport foran refusjon») følges ikke. Løsning B fra samtalen gjelder. |
| Avklaring i samtalen, 2026-11-30 | Saksbehandler ser én oppgave per sak, ikke én per innsending. |
| Avklaring i samtalen, 2026-11-30 | Kommer refusjonskravet først, kan saksbehandler kontrollere det først. |
| Avklaring i samtalen, 2026-11-30 | Kontrollen lagres som ny status `KONTROLLERT`. |
| Avklaring i samtalen, 2026-11-30 | Endringen bygges på branchen til kort 758. |

### Valg i spesifikasjonen

Disse forslagene skal gjennomgås før implementasjon:

- `KONTROLLERT` gjenbruker kolonnene `vurdert_av_ident`, `vurdert_av_navn`
  og `vurdert_tidspunkt`. De beskriver i dag hvem som gjorde
  dokumentkontrollen, og det gjør de fortsatt.
- Saksbehandler kan be om nytt krav også fra `KONTROLLERT`. Da kan en feil
  i kontrollen rettes uten beslutter.
- Retur fra beslutter setter kravet tilbake til `KONTROLLERT`. Vedleggene
  er allerede kontrollert, så saksbehandler starter på steg 2.
- Når både sluttrapport og refusjonskrav er `MOTTATT`, er den som kom
  først, oppgaven.
- Beslutteroppgaven (`REFUSJON_BESLUTTER`) er en egen rad, fordi den har en
  annen rolle. Den kan ikke stå samtidig med en sluttrapportoppgave, fordi
  godkjenning krever bekreftet sluttrapport.

## Tilstander

```text
                 ┌──── ny innsending ────┐
                 │                       ▼
MOTTATT ── ja ──▶ KONTROLLERT ── send ──▶ TIL_BESLUTNING ── godkjenn ──▶ GODKJENT
   │                  ▲                         │
   │                  └───────── retur ─────────┘
   └── nei ──▶ NY_INNSENDING_KREVES
```

`KONTROLLERT ── nei ──▶ NY_INNSENDING_KREVES` er også lov.

Sending til beslutter krever `KONTROLLERT` og bekreftet sluttrapport.

### Saksbehandleroppgave per sak

For en innvilget sak fra ny løsning, med nyeste sluttrapport og nyeste
refusjonskrav:

| Sluttrapport | Refusjonskrav | Oppgave |
|---|---|---|
| `MOTTATT` | ingen, `NY_INNSENDING_KREVES`, `KONTROLLERT` | `SLUTTRAPPORT` |
| `MOTTATT` | `MOTTATT` | den som kom først |
| ingen, `NY_INNSENDING_KREVES`, `BEKREFTET` | `MOTTATT` | `REFUSJON` |
| `BEKREFTET` | `KONTROLLERT` uten retur | `REFUSJON` |
| `BEKREFTET` | `KONTROLLERT` med retur | `REFUSJON_RETUR` |
| ingen, `NY_INNSENDING_KREVES` | `KONTROLLERT` | ingen, venter på sluttrapport |
| alle | `TIL_BESLUTNING` | `REFUSJON_BESLUTTER` (beslutter) |
| ellers | | ingen |

Raden har datoen da innsendingen i oppgaven kom inn.

## Krav

### Endepunkt: kontrollert

`POST /api/saksbehandling/v1/saker/{sakId}/refusjon/{refusjonskravId}/kontrollert`
uten body. Samme tilgangssjekker som `…/vurdering`: rollen
`SAKSBEHANDLER`, enhet, tilgangsmaskinen og tildelt sak.

| Svar | Kode | Når |
|------|------|-----|
| 202 | `KONTROLL_MOTTATT` | Eventen er publisert. |
| 403 | `IKKE_TILDELT_SAK` | Innlogget er ikke saksbehandler på saken. |
| 404 | `SAK_IKKE_FUNNET`, `REFUSJONSKRAV_IKKE_FUNNET` | |
| 409 | `SAK_UGYLDIG_KILDE`, `SAK_UGYLDIG_STATUS` | Arena-sak, eller saken er ikke `INNVILGET`. |
| 409 | `REFUSJONSKRAV_IKKE_NYESTE` | Det finnes et nyere krav. |
| 409 | `REFUSJONSKRAV_ALLEREDE_VURDERT` | Kravet er ikke `MOTTATT`. |

Sluttrapporten kreves ikke.

### Endringer i eksisterende endepunkter

- `…/vurdering` (ny innsending) godtar `MOTTATT` og `KONTROLLERT`.
- `…/forelopig-vurdering` krever `KONTROLLERT` i stedet for `MOTTATT`.
  Ellers 409 `REFUSJONSKRAV_ENDRET`, som i dag.

### Hendelse

`EventData.RefusjonskravKontrollert` med `refusjonskravId`, `sakId`,
`soknadId`, `kontrollertAvIdent`, `kontrollertAvNavn` og `tidspunkt`.
Handleren `LagreRefusjonskravKontrollert` låser saken og setter nyeste krav
fra `MOTTATT` til `KONTROLLERT` med `vurdert_*`. Saksloggen får
«Refusjonskrav kontrollert». `event-flow.md` regenereres.

`LagreRefusjonskravNyInnsendingKrevd` godtar `MOTTATT` og `KONTROLLERT`.
Retur-handleren setter `KONTROLLERT`.

### Lagring (V45)

V45 oppretter `chk_refusjonskrav_status` med `KONTROLLERT` sammen med
besluttermodellen. Dokumentkontrollen trenger ingen nye kolonner.
Migreringen bruker `lock_timeout = '3s'`.

### Oppgaver

- `hentMottatteInnsendinger` henter status på nyeste sluttrapport, ikke bare
  `MOTTATT`, og tar med krav med `KONTROLLERT`. Fortsatt én spørring per
  tabell.
- `oppgaver()` følger tabellen over. Den gir høyst én saksbehandleroppgave,
  pluss `REFUSJON_BESLUTTER`.
- Detaljvisningen bruker samme regel, så oppgavetypen peker på riktig fane.
- `tildelingHindring` er uendret. En sak som venter på sluttrapport, har
  ingen saksbehandleroppgave og kan ikke tildeles fra listen.

### Saksbehandler

- Steg 1, «Ja» og «Neste»: er kravet `MOTTATT`, sendes kontrollen.
  Hooken venter til kravet er `KONTROLLERT`, som andre handlinger.
- Er kravet `KONTROLLERT` og sluttrapporten `BEKREFTET`, åpnes steg 2.
- Er kravet `KONTROLLERT` uten bekreftet sluttrapport, vises `LocalAlert`
  med status `warning` (komponenten har ingen `info`-variant): «Refusjonskravet
  er kontrollert. Det kan godkjennes når sluttrapporten er bekreftet.» «Neste»
  vises ikke.
- Et `KONTROLLERT` krav åpner på steg 2 når sluttrapporten er bekreftet.
  «Forrige» går til steg 1, der «Ja» er valgt. Velger saksbehandler «Nei»,
  sendes ny innsending som før.
- Ingen nye Aksel-komponenter. `LocalAlert`, `Select`, `Button` og
  `RadioGroup` brukes allerede i `Refusjonskontroll`.

### Arbeidsgiver

- `tilArbeidsgiverstatus` gir `MOTTATT` for `KONTROLLERT`.
- `vurdertTidspunkt` sendes til arbeidsgiver bare ved
  `NY_INNSENDING_KREVES`. Ellers ville kortet vist datoen for en intern
  kontroll.

## Berørte filer

- Backend
  - `db/migration/V45__refusjon_beslutter.sql`
  - `refusjon/RefusjonskravVurdering.kt`, `refusjon/RefusjonApi.kt`
  - `refusjon/RefusjonBeslutterApi.kt`, `refusjon/RefusjonBeslutterDb.kt`
  - `saksbehandling/RefusjonskravVurderingApi.kt`
  - `saksbehandling/Oppgavetype.kt`, `saksbehandling/Db.kt`,
    `saksbehandling/SakApi.kt`
  - `event/Events.kt`, ny handler `event/handlers/LagreRefusjonskravKontrollert.kt`,
    `event/handlers/LagreRefusjonskravNyInnsendingKrevd.kt`, `event/event-flow.md`
  - Tester: `OppgavetypeTest`, `RefusjonskravVurderingTest`,
    `RefusjonBeslutterTest`, `SaksbehandlingSakApiTest`,
    `RefusjonStatusApiTest`, `TestEventData`, `LokaleSaker`
- Frontend saksbehandling
  - `hooks/useRefusjon.ts`, `components/Refusjonskontroll.tsx`,
    `utils/constants.ts`, `mocks/handlers.ts`, `e2e/refusjonskrav.spec.ts`
- Frontend client: `v2/hooks/useRefusjonStatus.ts` hvis typen trenger det.
- Spesifikasjoner: `sak-datamodell.md`, `godkjenn_refusjonskrav.md`
  (retur til `KONTROLLERT`), `oversikt_refusjon_sluttrapport.md` (én rad
  per sak).

## Kanttilfeller og feilmodus

- Sluttrapporten blir bekreftet mens kravet er `KONTROLLERT`. Oppgaven går
  fra ingen til `REFUSJON` uten ny hendelse på kravet.
- Sluttrapporten krever ny innsending etter at kravet er `KONTROLLERT`.
  Kravet beholder statusen. Oppgaven forsvinner til ny sluttrapport kommer.
- Arbeidsgiver sender nytt refusjonskrav. Det nye kravet er `MOTTATT` og
  må kontrolleres på nytt.
- Like tidspunkter for sluttrapport og krav: sluttrapporten vinner.
- To faner sender kontrollen samtidig. API-et låser saken. Den andre får 409
  `REFUSJONSKRAV_ALLEREDE_VURDERT`, og frontend henter status på nytt.
- Prod: ruten for kontroll monteres der 758-rutene monteres, utenfor prod.
  Ingen krav i prod blir `KONTROLLERT`. Oppgaveregelen kjører i prod, og
  saker med begge innsendinger går fra to rader til én.

## Utenfor scope

- Redusert beløp, avslag, vedtaksbrev og utbetaling.
- Egen visning av «venter på sluttrapport» i oppgavelisten.

## Ferdig når

- En sak gir høyst én saksbehandlerrad i listen, etter tabellen over.
- Saksbehandler kan kontrollere et refusjonskrav før sluttrapporten finnes,
  og kontrollen står etter ny innlasting.
- Godkjenning krever `KONTROLLERT` og bekreftet sluttrapport i API-et.
- Retur gir `KONTROLLERT` og `REFUSJON_RETUR`.
- Arbeidsgiver ser `KONTROLLERT` som mottatt, uten intern dato.
- Målrettede backendtester, tsc, eslint og e2e for refusjonskrav er grønne.
