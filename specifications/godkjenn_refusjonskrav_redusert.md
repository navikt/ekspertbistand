# Godkjenn refusjonskrav med redusert beløp

## Mål

Saksbehandler skal kunne foreslå et lavere beløp enn arbeidsgiver krever,
begrunne reduksjonen og forhåndsvise brevet før vurderingen sendes til
beslutter. Beslutter godkjenner eller returnerer vurderingen i samme flyt
som ved full godkjenning.

Dette utvider [`godkjenn_refusjonskrav.md`](godkjenn_refusjonskrav.md).
Dokumentkontrollen og oppgavene følger fortsatt
[`kontroll_refusjonskrav_oppgaver.md`](kontroll_refusjonskrav_oppgaver.md).

## Bakgrunn

- `Refusjonsutfall` og `RefusjonsutfallDomain` har bare `GODKJENN`.
- Den foreløpige vurderingen og refusjonsvedtaket lagrer allerede godkjent
  beløp i øre. API-et setter i dag beløpet lik kravets beløp.
- Vurderingen har ikke begrunnelse til arbeidsgiver.
- `Refusjonskontroll` viser redusert beløp som et deaktivert valg.
- Brevets GET-rute bruker kravets beløp før innsending og den lagrede
  vurderingen etter innsending. Den kan ikke forhåndsvise et korrigert
  beløp eller en begrunnelse som ikke er lagret.

## Beslutninger

| Kilde | Beslutning |
|-------|------------|
| Bruker, 2026-12-01 | Utvid flyten med godkjenning av refusjonskrav med redusert beløp etter de fire lenkede skissene. |
| Skisse 943-36215 | Saksbehandler fyller ut «Korrigert beløp» og «Arbeidsgiver - tilpass begrunnelse». Hjelpeteksten sier at begrunnelsen blir synlig i brevet til arbeidsgiver. |
| Skisse 1357-21548 | Før sending vises feltene låst, korrigert beløp i vurderingskortet og brevforhåndsvisning. Saksbehandler kan gå tilbake eller sende til beslutter. |
| Skisse 1358-22587 | Etter sending vises en kvittering med valgt vurdering og lenke tilbake til listen. |
| Skisse 1358-22074 | Ved senere åpning av saken vises den sendte vurderingen med låste felt og brevforhåndsvisning. |

### Godkjente valg

Bruker godkjente spesifikasjonen 2026-12-01.

- Behold `GODKJENT` som status etter beslutning. Bruk
  `GODKJENN_REDUSERT` som utfall på vurderingen og vedtaket, ikke en ny
  status. Oppgave- og returreglene trenger da ingen nye tilstander.
- Korrigert beløp oppgis i hele kroner, som dagens beløpsfelter. Det må
  være større enn null, strengt lavere enn kravet og høyst innvilget
  tilskudd. Null hører til avslag og er ikke med her.
- Begrunnelsen er påkrevd etter trimming, med maks 4000 tegn. Ingen
  standardtekst legges inn nå.
- Et krav over innvilget tilskudd kan reduseres til et beløp innenfor
  tilskuddet. Ved redusert godkjenning kontrolleres derfor det korrigerte
  beløpet mot tilskuddet, ikke det opprinnelige kravet.
- Bruk «foreløpig vurdering» konsekvent, som i eksisterende løsning.
  Skissene veksler mellom «foreløpig vedtak» og «foreløpig vurdering».
- Kvitteringen lover ikke at arbeidsgiver blir varslet. Varsling er
  fortsatt utenfor denne endringen, selv om skisse 1358-22587 omtaler det.
- Full og redusert godkjenning viser samme kvitteringsside etter sending
  til beslutter, med vurderingsteksten som hører til valgt utfall.

## Skisser og Aksel

Alle fire skissene er lest gjennom Figma MCP 2026-12-01.

| Figma-lenke | Innhold |
|-------------|---------|
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=943-36215 | Redusert godkjenning valgt. Vurderingskort, kravets beløp, tomt korrigert beløp og begrunnelse. Knapp for forhåndsvisning. |
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1357-21548 | Utfylte, låste felt og brevforhåndsvisning før sending. |
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1358-22587 | Kvittering etter at vurderingen er sendt til beslutter. |
| https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/Ekspertbistand?node-id=1358-22074 | Lesevisning av vurderingen etter sending. |

Prosjektet bruker Aksel 8 (`@navikt/ds-react` `^8.16.1`).
`TextField`, `Textarea` og `InfoCard` er slått opp gjennom Aksel MCP.

- Aktiver «Godkjenn med redusert beløp» i eksisterende radiogruppe.
  Avslag forblir deaktivert.
- Bruk `TextField` til korrigert beløp og `Textarea` til begrunnelse.
  Feil knyttes til feltene med `error`. Telleren i `Textarea` erstatter
  ikke validering av lengden.
- Låste felt bruker `readOnly`, ikke `disabled`, slik at teksten kan
  leses og kopieres.
- Gjenbruk `VurderingKort`, som allerede støtter redusert innvilgelse
  med `InfoCard data-color="warning"`. Refusjonskortet viser både
  opprinnelig krav og korrigert beløp.
- Gjenbruk `PdfForhandsvisning` og eksisterende beslutterhandlinger.

## Tilstander

```text
KONTROLLERT → TIL_BESLUTNING → GODKJENT
     ↑              |
     └── retur ─────┘
```

Full og redusert godkjenning bruker samme statuser. Saken forblir
`INNVILGET`. Redigering og forhåndsvisning er lokale UI-steg og lagrer
ingen vurdering eller event.

## Krav

### Saksbehandler

- Kontrollert krav og bekreftet sluttrapport kreves fortsatt.
- Ved redusert godkjenning vises kravets beløp, korrigert beløp og
  begrunnelse. «Forhåndsvis foreløpig vurdering» validerer feltene og
  henter PDF-en uten å sende til beslutter.
- Forhåndsvisningssteget viser feltene som skrivebeskyttet og bruker
  nøyaktig samme beløp og begrunnelse som senere sendes til beslutter.
- «Forrige» åpner redigering uten å miste verdiene. Endringer gjør den
  gamle PDF-en ugyldig. Saksbehandler må forhåndsvise på nytt før sending.
- Feil ved PDF-generering vises med mulighet til å prøve igjen.
  Vurderingen sendes ikke ved feil på forhåndsvisningen.
- Etter 202 bekreftes lagringen før kvitteringen vises. Venting og
  «Hent status på nytt» følger eksisterende asynkrone flyt.
- Etter retur fra beslutter fylles siste beløp og begrunnelse inn igjen,
  men de kan endres før ny forhåndsvisning og innsending.
- Full godkjenning bruker samme kvitteringsside som redusert godkjenning.
  Resten av oppførselen beholdes.
- Ved full godkjenning av et krav over tilskuddet vises en forklaring som
  peker til redusert godkjenning. Vurderingskortet og brevet vises ikke,
  og sending er deaktivert. Manglende tilskuddsbeløp stopper også full
  godkjenning med en forklaring.

### API og validering

Utvid eksisterende `POST …/refusjon/{refusjonskravId}/forelopig-vurdering`:

```json
{
  "utfall": "GODKJENN_REDUSERT",
  "godkjentBelopKroner": 15000,
  "begrunnelseArbeidsgiver": "Begrunnelse for reduksjonen."
}
```

- Full godkjenning kan fortsatt sendes som `{ "utfall": "GODKJENN" }`.
  Backend utleder da beløpet fra kravet og avviser reduksjonsfelter.
- Backend validerer heltall, beløpsgrenser og begrunnelse. Ugyldige
  felter gir 400 med feltinformasjon etter eksisterende mønster.
- Manglende tilskuddsbeløp eller beløp over tilskuddet gir fortsatt 409
  `BELOP_OVER_TILSKUDD`.
- Rolle, enhet, Tilgangsmaskinen, tildeling, kilde, siste krav,
  `KONTROLLERT` og bekreftet sluttrapport sjekkes som før.
- Saken låses før gjeldende beløpsgrenser og tilstand sjekkes.
  Klienten får ikke bestemme kravets beløp eller tilskuddet.
- Legg til `POST …/refusjon/{refusjonskravId}/forelopig-vurdering/forhandsvisning`
  med samme input og validering som innsendingen. Endepunktet returnerer
  PDF og endrer ingen tilstand.
- Begrunnelse sendes i request-body, aldri i URL eller applikasjonslogger.
- Dagens GET-rute for brev beholdes. For en sendt vurdering bruker den
  lagret beløp, utfall og begrunnelse, ikke et nytt forslag fra klienten.
- Rutene beholder eksisterende avgrensning mot prod.

### Eventer og lagring

- Utvid API-enum og egen domain-enum med `GODKJENN_REDUSERT`.
  Konverteringen mellom dem skal være uttømmende.
- `RefusjonskravSendtTilBeslutter` bærer korrigert beløp, opprinnelig
  krav, tilskudd og begrunnelse. Beløp i eventer og database er i øre.
- Eventfeltene er eksplisitte. Begrunnelsen er null ved full godkjenning
  og påkrevd ved redusert godkjenning. Bruker avklarte 2026-12-01 at
  branchen ikke er deployet og ikke trenger bakoverkompatibilitet.
- Legg til nullable `begrunnelse_arbeidsgiver` i
  `forelopig_refusjonsvurdering` gjennom en ny migrering.
  Ikke endre tidligere migreringer.
- Handleren lagrer begrunnelsen sammen med den versjonerte vurderingen.
  API-er leser projeksjonen, ikke `event_log`.
- Beslutter godkjenner fortsatt en bestemt versjon. Det godkjente
  beløpet tas fra denne vurderingen, ikke fra requesten eller kravet.
- Vedtaket beholder redusert utfall og korrigert beløp.
  `RefusjonskravGodkjent` inneholder fortsatt beløpet som skal utbetales.
- Saksloggen skiller redusert godkjenning fra full godkjenning, uten
  begrunnelsen i applikasjonslogger.

### Brev og visning etter sending

- Utvid brevdata med utfall og begrunnelse. Redusert godkjenning viser
  kravets beløp, godkjent beløp og saksbehandlers begrunnelse.
- Behold utkastpreget i dagens mal. Endelig brevtekst er ikke del av
  denne endringen. Fritekst HTML-escapes som annen tekst i malen.
- Saksbehandler og beslutter ser samme lagrede vurdering og brev.
  Beslutter kan ikke redigere beløp eller begrunnelse, bare godkjenne
  eller returnere.
- Status-DTO-en må eksponere redusert utfall og begrunnelse på den
  foreløpige vurderingen. Etter godkjenning skal visningen fortsatt
  vise det korrigerte beløpet og den godkjente vurderingen. Vedtaks-DTO-en
  eksponerer vedtakets eget utfall, som godkjentvisningen og brevet
  bruker sammen med vedtakets beløp.
- Arbeidsgivers v2-visning viser «Refusjonskrav godkjent» etter beslutters
  godkjenning, med endelig godkjent beløp i stedet for reservert tilskudd.
- Et eget kort, «Dere har fått godkjent refusjonskrav», ligger over
  «Refusjonskrav sendt inn». Godkjenningskortet viser vedtaksdato, godkjent
  beløp og dagens brevutkast. Redusert godkjenning forklares i kortet.
  Innsendingskortet beholder opprinnelig beløp og vedlegg, uten Godkjent-tag.
- Brevet lastes først når kortet åpnes. Etter godkjenning heter PDF-lenken
  «Vedtak - refusjon.pdf», både i saksbehandling og hos arbeidsgiver.
  Overskriften i brevet er da «Vedtak - refusjon». Før godkjenning brukes
  «Foreløpig vurdering - refusjon». Kortet og PDF-en beholder utkastmerkingen
  siden brevteksten ikke er ferdig. Ingen løfter om utbetalingstidspunkt.
- `GET /api/soknad/v1/{id}/refusjon/vedtak` henter endelig utfall, beløp
  og vedtaksdato. `GET …/refusjon/vedtak/brevutkast-pdf` rendrer utkastet
  fra vedtaket og vurderingen vedtaket peker på. Begge krever innlogging,
  gyldig arbeidsgivertilgang til søknaden og Altinn-tilgang til virksomheten.
  Bare godkjent, nyeste refusjonskrav fra ny løsning vises. Rutene er av i prod.

## Berørte filer

- Backend: `RefusjonskravVurdering.kt`, `RefusjonBeslutterApi.kt`,
  `RefusjonBeslutterDb.kt`, `RefusjonskravVurderingApi.kt`,
  `Events.kt`, `event/domain/RefusjonsvurderingDomain.kt` og tilhørende
  konverteringer og handlere.
- Brev: `SakDokumentApi.kt`, `Refusjonsvurderingsbrev.kt`,
  `DokumentService.kt` og dokumentmal med schema og testdata.
- Database: ny migrering for begrunnelsen på foreløpig vurdering.
- Frontend: `Refusjonskontroll.tsx`, `RefusjonVurderingKort.tsx`,
  `RefusjonVurderingsbrev.tsx`, `RefusjonBeslutning.tsx`,
  `useRefusjon.ts`, URL-konstanter og mockhandlere.
- Dokumentasjon: lenke fra `godkjenn_refusjonskrav.md` til denne
  utvidelsen og oppdatert datamodell ved implementasjon.

## Tester

- Beløpsgrenser: null, negativt, desimaltall, likt kravet, over kravet,
  over tilskuddet og gyldig reduksjon. Krav over tilskuddet kan reduseres
  til et gyldig beløp.
- Begrunnelse: manglende, blank, 4000 tegn og 4001 tegn.
- Eventer krever eksplisitte felt. Reduserte eventer krever gyldig
  begrunnelse og beløp.
- Full godkjenning, dokumentkontroll, oppgaveprioritet og retur virker
  som før. Ingen nye oppgavetyper eller statuser.
- Hendelser og projeksjoner bevarer beløp og begrunnelse gjennom sending,
  retur, ny innsending og godkjenning. Gamle versjoner kan ikke godkjennes.
- Brevtest med ekte payload sjekker begge beløp, begrunnelse og
  HTML-escaping. PDF-feil gir tydelig feil uten innsending.
- API-testene dekker tilgang for forhåndsvisning og innsending,
  manglende sluttrapport og eldre krav. Forhåndsvisning publiserer ingen event.
- Playwright dekker redigering, valideringsfeil, tilbake fra
  forhåndsvisning, sending, kvittering, lesevisning, retur og godkjenning.
  Axe kjøres med redigerbare og skrivebeskyttede felt.
- Mocken bruker samme input, beløpsregler og lagrede data som backend.

## Utenfor scope

- Avslag, nullutbetaling og utbetaling til OEBS.
- Journalføring, utsending, varsling og endelig brevtekst.
- Klage og avslutning av saken.
- Endringer i Arena-flyten og aktivering i prod.
