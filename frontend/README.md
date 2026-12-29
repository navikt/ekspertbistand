# Frontend

Slik kjører du søknadsfrontenden lokalt. React-appen ligger i
[`soknad/`](soknad/), og Express-BFF-en ligger i [`soknad-server/`](soknad-server/).
Saksbehandlingsfrontenden har et eget [lokalt oppsett](saksbehandling/README.md).
BFF-en for saksbehandling ligger i [`saksbehandling-server/`](saksbehandling-server/).

## Forutsetninger

- Node 18+ og `pnpm` installert.

## Komme i gang

Registeradressene er samlet i `pnpm-workspace.yaml`.
GitHub CLI må være logget inn med et token som har `read:packages` og tilgang til pakkene.
Installer avhengigheter fra rotmappen:

```bash
NODE_AUTH_TOKEN="$(gh auth token)" \
pnpm_config__auth='{"https://npm.pkg.github.com":{"@navikt":{"authToken":"${NODE_AUTH_TOKEN}"}}}' \
pnpm install
```

Tokenet gis bare til installasjonskommandoen. Oppsettet krever ingen tokenreferanse i `~/.npmrc`.
Ikke eksporter `NODE_AUTH_TOKEN` for hele terminaløkten eller legg tokenet i `.env` eller `.zshrc`.
Hvis variabelen allerede er eksportert, fjern den med `unset NODE_AUTH_TOKEN`.

- Start utviklingsmiljø (kjører klient og BFF samtidig): `pnpm dev`

## Porter

- Klient (Vite/React): `http://localhost:5173`
- BFF/Server (Express): `http://localhost:4000`
- Klienten proxyer kall til `/ekspertbistand-backend` og `/oauth2` videre til BFF på port 4000.

## Bygg og kjør

- Bygg alle pakkene: `pnpm build`
- For å forhåndsvise bygget klient: gå til [`frontend/soknad`](soknad/) og kjør `pnpm preview` (starter på port 4173 som standard).

## Nyttige kommandoer

- Lint: `pnpm lint`
- Format: `pnpm format`
- Typecheck: `pnpm typecheck`

## Parallell arbeidsgiverflyt (v2)

[`frontend/soknad/src/v2/`](soknad/src/v2/) inneholder egne visninger for oversikt, søknad, kvittering,
tilskuddsbrev, sluttrapport og refusjon. Åpne `/v2/soknader`, eller bruk «Prøv ny løsning (v2)»
fra dagens oversikt. Ved `BASE_PATH=/ekspertbistand` er adressen `/ekspertbistand/v2/soknader`.

`EKSPERTBISTAND_V2` i [`featureFlags.ts`](soknad/src/utils/featureFlags.ts) styrer inngangen og alle v2-rutene.
Flagget er på lokalt og i dev, og av i prod og i ukjente miljøer. De interne sidene
for refusjon og sluttrapport krever også `EKSPERTBISTAND_SAKSBEHANDLING_BETA`.
Dagens eksterne lenker til refusjon og sluttrapport er uendret.

V2 er en selvstendig kopi. Endringer i v2 skal ikke røre v1-filene. V2 deler bare
`utils/api`, `utils/http` og `utils/env` med v1, og `src/v2/isolation.test.ts` feiler hvis v2
importerer noe annet utenfor `src/v2/`. Trenger du å endre en delt modul for v2, kopierer du den
inn i `src/v2/` først.

V1 og v2 bruker samme backend, utkastformat og data. Nye felt i v2 krever derfor støtte i
backend, og v1 må tåle utkast som v2 har lagret. Oversikten i hver versjon åpner søknader i
sin egen rutefamilie. Innloggingen er felles. Du deaktiverer v2 ved å sette `enabledIn` for
`EKSPERTBISTAND_V2` til `[]`.

Kjør nettlesertestene for begge flytene fra repo-roten:
`pnpm --dir frontend/soknad exec playwright test e2e/v2.spec.ts e2e/routes.smoke.spec.ts`.

## Lokalt med Docker Compose

- Kopier miljøvariabler: `cp .env.example .env` (rediger ved behov)
- Bygg: `NODE_AUTH_TOKEN="$(gh auth token)" docker compose build`
- Start: `docker compose up --no-build`
- Kjør i bakgrunnen: `docker compose up -d --no-build`
- Stopp og rydd: `docker compose down`

### Miljøvariabler

- `PORT`: standard `4000` (eksponeres som `http://localhost:PORT`)
- `BASE_PATH`: standard `/` (bruk f.eks. `/ekspertbistand` for sub-path, uten trailing slash)
- `VITE_APP_BASE_PATH`: settes lik `BASE_PATH`, må starte med `/` og kan ikke ha trailing slash; brukes av `BrowserRouter` og API-paths.
- `VITE_BASE_PATH`: **kun** nødvendig når bygget lastes til CDN – sett til full URL (f.eks. `https://cdn.nav.no/fager/ekspertbistand/<sha>`).
- `NODE_AUTH_TOKEN`: GitHub Packages-token som hentes fra GitHub CLI for byggekommandoen

Compose sender `NODE_AUTH_TOKEN` som en BuildKit-secret til installasjon og `pnpm deploy`, ikke som et buildargument.

### Test Docker-bygg

Kjør fra rotmappen. Tokenet settes bare for den enkelte byggekommandoen.
Begge byggene krever tilgang til Navs baseimage-register.
Bruk `--no-cache` for å kjøre installasjonen på nytt og teste registertilgangen.

```bash
NODE_AUTH_TOKEN="$(gh auth token)" \
docker build --no-cache --progress=plain \
  --secret id=NODE_AUTH_TOKEN,env=NODE_AUTH_TOKEN \
  --file Dockerfile --tag ekspertbistand:pnpm12 .

NODE_AUTH_TOKEN="$(gh auth token)" \
docker build --no-cache --progress=plain \
  --secret id=NODE_AUTH_TOKEN,env=NODE_AUTH_TOKEN \
  --file frontend/saksbehandling-server/Dockerfile \
  --tag ekspertbistand-saksbehandling:pnpm12 .
```

### Verifisering

- App: `http://localhost:4000/` (eller `http://localhost:4000/ekspertbistand/` hvis `BASE_PATH` settes)
- Logger: `docker compose logs -f`

### Kjøre frontend og backend

`pnpm dev` alene bruker MSW-mockene. Mot `LocalApplication`:

1. Start database: `docker-compose -f backend/docker-compose.yml up`
2. Start backend: `pnpm serve:backend`, eller kjør LocalApplication.kt fra IDE-en
3. Start frontend på en av to måter:
   - Bygget klient servert av BFF-en: `pnpm serve:e2e`, og åpne http://localhost:4000
   - Med hot reload: `EKSPERTBISTAND_API_BASEURL=http://localhost:8080 pnpm --filter soknad-server dev` og
     `VITE_ENABLE_MOCKS=false pnpm --filter soknad dev`, og åpne http://localhost:5173

Testbrukeren har tilgang til alle virksomhetene i `LokaleSaker.kt`. `pnpm serve:all:e2e` starter `LocalApplication`, arbeidsgiverfrontenden (http://localhost:4000) og saksbehandling (http://localhost:4001). Databasen må kjøre først. Testflyt:

1. Send inn en søknad som arbeidsgiver.
2. Behandle saken i saksbehandling (http://localhost:4001): vilkårsvurdering, foreløpig vedtak og godkjenning.
3. Send refusjonskrav og sluttrapport som arbeidsgiver fra kvitteringssiden til søknaden.

Testdataene har allerede tre godkjente søknader (én uten kontonummer, én med tilskuddsbrev), én avslått og én avlyst. «Se som arbeidsgiver» i saksbehandling åpner søknaden i arbeidsgiverfrontenden.

### Mock-miljøet i dev-gcp

`deploy-dev-mock.yml` bygger og deployer tre mock-apper mot `ekspertbistand-backend-mock` (samme oppsett som `LocalApplication`). Alle deler de samme dataene, og de nullstilles hver gang backend-mocken starter.

- https://ekspertbistand-saksbehandling-mock.ansatt.dev.nav.no kjører saksbehandling uten innlogging. Velg testbruker i headeren. Imaget bygges med `VITE_LOKAL_BRUKERBYTTE=true` og uten `VITE_ENABLE_MOCKS`, så MSW starter ikke, og BFF-en kjører med `LOKAL_BRUKERBYTTE=true`.
- https://ekspertbistand-arbeidsgiver-e2e-mock.ansatt.dev.nav.no/ekspertbistand (`ekspertbistand-frontend-e2e-mock`) kjører arbeidsgiverfrontenden uten ID-porten, innlogget som testbrukeren. Imaget bygges med `VITE_LOKAL_INNLOGGING=true`, og BFF-en kjører med `LOKAL_INNLOGGING=true`. BFF-en avslutter ved oppstart hvis både `LOKAL_INNLOGGING` og `TOKEN_X_ISSUER` er satt.

https://arbeidsgiver-dev.ansatt.dev.nav.no/ekspertbistand (`ekspertbistand-frontend-mock`) kjører arbeidsgiverfrontenden med MSW og uten backend. NKS bruker den. Den deployes av `deploy-dev-manual-frontend-mock.yml`.

## Teknologier

- Bygg/verktøy: `pnpm` workspaces, Vite, TypeScript, `tsx`
- Klient: React (med `@vitejs/plugin-react-swc`)
- Server (BFF): Express (TypeScript)
- Testing: Vitest, Testing Library, Playwright (e2e), MSW
- Kodekvalitet: ESLint og Prettier (husky + lint-staged)

## Ressurser

- NAVs «Golden Path» for frontend: https://aksel.nav.no/god-praksis/artikler/golden-path-frontend
