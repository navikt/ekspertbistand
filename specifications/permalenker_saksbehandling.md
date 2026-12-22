# Permalenker til saker i saksbehandlingssystemet

Trello: https://trello.com/c/vaZwbGnr/764-st%C3%B8tte-for-permalenker-til-saker-i-saksbehandlingsystemet
Kort-ID: `6b0ec646ec3c417af11c17aa`

## Mål

Saksbehandlere og besluttere kan dele eller bokmerke den eksisterende
sakslenken `/oversikt/<sakId>`. Lenken åpner samme sak direkte, etter innlogging
eller ved oppdatering. En lenke til en fane, for eksempel `?fane=refusjon`,
beholder fanevalget så lenge fanen er tilgjengelig på saken.

Lenken gir ingen tilgang i seg selv. Hvis saken ikke kan åpnes, viser appen
en feilmelding i stedet for å sende brukeren til saksoversikten.

## Bakgrunn

- `App.tsx` har allerede ruten `/oversikt/:sakId`. BFF-en serverer
  `index.html` ved direkte oppslag på ruten, så vi trenger ingen ny rute.
- `LoginGate` bruker `LOGIN_URL` både ved manglende sesjon og i lenken «Prøv
  innlogging» hvis sesjonssjekken feiler. `utils/api.ts` bruker samme konstant
  ved `401`. Den er hardkodet til `/oversikt`, så brukeren mister sakslenken
  ved innlogging.
- `SakPage.tsx` leser saks-ID fra ruten og fanen fra `fane` i URL-en. Siden
  viser allerede feilmeldinger for `403`, `404` og `503`. Ugyldig saks-ID gir
  `400` fra `sakIdParameter`, men siden viser den generelle feilmeldingen.
- `GET /api/saksbehandling/v1/saker/{sakId}` sjekker rolle, enhet og tilgang
  til deltakeren før den returnerer saksdata. Vi endrer ikke disse sjekkene.

## Beslutninger

Kortet hadde ingen kommentarer, sjekklister eller vedlegg da spesifikasjonen
ble skrevet (2026-12-22).

| Kilde | Beslutning |
|-------|------------|
| Kort 764 | Direkte oppslag, innlogging og oppdatering skal åpne den samme saken. |
| Kort 764 | Manglende tilgang og ugyldig saks-ID skal gi en egnet feilmelding. |

## Løsning

1. Erstatt den faste `LOGIN_URL` med én felles funksjon for saksbehandlingsfrontenden.
   Funksjonen bygger `redirect` fra nettleserens gjeldende appsti, med
   spørringsstreng og eventuelt fragment. Den sender verdien som én URL-kodet
   parameter til `/oauth2/login`, slik
   [Nais dokumenterer](https://docs.nais.io/auth/reference/#login-endpoint).
   Godta bare interne appstier som returmål, ellers bruk `/oversikt`. Ikke
   hent returmålet fra en egen brukerangitt parameter.
2. Bruk funksjonen i `LoginGate` for automatisk videresending og for «Prøv
   innlogging», og i `utils/api.ts` ved `401`. Ved `401` bruker vi siden
   brukeren står på, ikke URL-en til API-kallet. Behold sperren mot flere
   samtidige videresendinger. Etter innlogging åpner vi siden på nytt, uten
   å gjenta handlingen som ga `401`.
3. Utvid feilhåndteringen i `SakPage.tsx` for `400` fra saksoppslaget: «Lenken
   har en ugyldig saks-ID. Sjekk at du har kopiert hele lenken.» Behold
   eksisterende meldinger for `403`, `404` og `503`. Gjenbruk sidens
   eksisterende Aksel `Alert`; ingen nye komponenter, tokens eller ikoner.
   Aksel MCP beskriver `Alert` som utfaset i v8.24.0, men en migrering av
   eksisterende varsler er utenfor oppgaven. Prosjektet bruker `^8.16.1`.

Dette endrer ikke saksrutene, Wonderwall-oppsettet, tilgangsreglene eller
innloggingen i arbeidsgiverfrontenden. Det trengs ingen ny knapp for å kopiere
lenken: nettleserens adressefelt har allerede saks-URL-en.

## Kanttilfeller og feilmodus

| Situasjon | Resultat |
|-----------|----------|
| Innlogget med tilgang | Sakslenken åpner riktig sak uten en tur innom oversikten. |
| Ikke innlogget, eller API-et svarer `401` mens saken er åpen | Innloggingen tar brukeren tilbake til samme sakslenke. |
| Sesjonssjekken feiler | «Prøv innlogging» bruker den samme sakslenken som returmål. |
| Ugyldig saks-ID (`400`) eller ukjent sak (`404`) | Brukeren blir på saks-URL-en og får en melding om hva som gikk galt. |
| Manglende tilgang (`403`) | Appen viser eksisterende tilgangsfeil uten å vise saksdata eller starte ny innlogging. Den eksisterende siden for brukere uten approlle beholdes. |
| Tilgangssjekken er midlertidig utilgjengelig (`503`) | Appen viser eksisterende feilmelding og ber brukeren prøve igjen. |

## Tester og akseptansekriterier

- Legg til Playwright-tester i `frontend/saksbehandling/e2e/` som åpner en sak
  direkte og oppdaterer siden. Sjekk både URL-en og at riktig sak og valgt
  fane vises.
- Simuler manglende sesjon, feil ved sesjonssjekken og `401` fra et API-kall.
  Sjekk at alle tre flytene sender riktig sakslenke til `/oauth2/login`, og
  at et returmål utenfor appen ikke brukes.
- Test `400`, `403` og `404` på sakslenken. Verifiser at riktig feilmelding
  vises, og at brukeren ikke sendes til oversikten eller til ny innlogging.
- Bekreft i dev med Wonderwall og Entra ID at en sakslenke åpnet uten sesjon
  kommer tilbake med samme sti og spørringsstreng, og at et eventuelt
  fragment beholdes. Playwright med mocket innlogging verifiserer hva appen
  sender til Wonderwall, ikke hva Wonderwall returnerer.
