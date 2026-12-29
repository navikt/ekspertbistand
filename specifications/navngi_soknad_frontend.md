# Navngi søknadsfrontenden eksplisitt

Trello: <https://trello.com/c/wAfv2ZmE/626-navngi-s%C3%B8knad-frontend-eksplisitt> (kort 626).
Kort-ID: `6ac6380d94355f01a81e6d3d`. Kortet har ingen kommentarer, sjekklister eller vedlegg.

## Mål

Det skal være tydelig hvilke frontendmapper som tilhører søknad, og hvilke som
tilhører saksbehandling. README-ene skal peke til riktige mapper og vise
kommandoer som virker etter flyttingen.

## Bakgrunn

Arbeidsgiverfrontenden ligger i `frontend/client` og `frontend/server`.
Saksbehandling har allerede navn som viser hvilken app mappene tilhører:
`frontend/saksbehandling` og `frontend/saksbehandling-server`.

## Løsning

| Fra | Til |
|---|---|
| `frontend/client` | `frontend/soknad` |
| `frontend/server` | `frontend/soknad-server` |

Bruk også `soknad` og `soknad-server` som pakkenavn, slik at mappenavn og
pnpm-filtre følger samme mønster som saksbehandling. Behold filstrukturen i
begge pakkene. Oppdater workspace og lockfil uten å endre avhengigheter.

Flytt mappene og oppdater alle stier som brukes til bygg, tester og deploy i én
endring. BFF-en skal lokalt lete etter `../../soknad/dist` når `STATIC_DIR`
ikke er satt. I Docker-imaget beholder vi `STATIC_DIR=/app/client/dist` og den
tilhørende kopieringen dit. Det er en intern sti i imaget, ikke en mappe i repoet.

Saksbehandling, brukergrensesnitt, API-er, innlogging og dataflyt er uendret.
Behold Nais-appnavn, image-navn, CDN-adresser, porter og offentlige ruter.
Ingen databasemigrering eller nye logger og metrikker. I dev bekrefter vi at
eksisterende workflow lykkes og at nettleseren laster JS og CSS fra dagens
CDN-adresse.

## Berørte filer

| Fil | Endring |
|---|---|
| `frontend/soknad/package.json`, `frontend/soknad-server/package.json` | Oppdater pakkenavn og lint-stier |
| `package.json`, `pnpm-workspace.yaml`, `pnpm-lock.yaml`, `eslint.config.js` | Oppdater pnpm-filtre, workspace, lockfilens importer-stier og ESLint-konfigurasjon |
| `frontend/soknad-server/src/index.ts` | Oppdater lokal reservebane til bygget klient |
| `Dockerfile`, `.dockerignore` | Oppdater stiene som henter pakkene og byggefilene fra repoet |
| `.github/workflows/cicd-frontend.yml`, `deploy-dev-manual-frontend.yml`, `deploy-dev-manual-frontend-mock.yml`, `deploy-dev-mock.yml`, `playwright.yml` | Oppdater pnpm-filtre, CDN-kilde, stifiltre for mock-workflowen og Playwright-kommandoer |
| `README.md`, `frontend/README.md` | Lenke til de nye mappene, vise skillet mellom søknad og saksbehandling og oppdatere lokale kommandoer og filreferanser |
| `EkspertStatistikkoder.kt`, `VarsleArbeidsgiverVedtakFattet.kt` | Rett stiene til frontendfiler i KDoc |

## Kanttilfeller og feilmodus

- Hvis Docker bygger klienten selv, må det virke uten en `dist`-mappe fra før.
  Når CI har bygget klienten for CDN, må `.dockerignore` slippe akkurat den
  mappen inn i Docker-byggkonteksten, slik at imaget bruker samme bygg.
- Hvis stifilteret for mock-workflowen fortsatt bruker de gamle mappenavnene,
  utløser senere endringer i søknadsfrontenden ikke lenger workflowen.
- Byggestiene endres samlet. Ved behov kan vi reversere endringen i én commit
  uten å migrere data eller oppdatere lenker som arbeidsgivere bruker.

## Tester og akseptansekriterier

- [ ] `pnpm install --frozen-lockfile` virker fra en ren checkout uten endrede
      avhengighetsversjoner. `pnpm lint`, `pnpm typecheck`, `pnpm test` og
      `pnpm build` kjører fra rotmappen.
- [ ] `pnpm dev` starter klient og BFF på de samme portene som før. `pnpm serve`
      serverer den bygde klienten via BFF uten å sette `STATIC_DIR` lokalt.
- [ ] Playwright-testene for søknad og saksbehandling kjører som før.
- [ ] Søknadsimaget bygges både med og uten ferdigbygde klientfiler. CI laster
      opp filer fra `frontend/soknad/dist`, og søknadsfrontenden i dev laster
      dem fra uendret CDN-adresse.
- [ ] Ingen aktive stier, pnpm-filtre eller README-lenker peker til de gamle
      mappene. Historiske stihenvisninger i spesifikasjoner står som før.

## Delproblemer

🟢 Gjør · høy risiko: Flytt pakkene, oppdater lokal kjøring, Docker og CI, og verifiser at appene fortsatt bygger og kjører.

🟢 Gjør: Oppdater lenker, kommandoer og filreferanser i dokumentasjonen.

🔴 Rød sone: ingen for denne oppgaven.
