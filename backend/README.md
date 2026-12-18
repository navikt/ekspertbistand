# Ekspertbistand Backend API

Denne applikasjonen er en del av migrering ut av altinn 2 skjema. 
I ny løsning er hele løsningen eid og forvaltet av Nav, og skjemaet er ikke lenger et altinn skjema.

## Beskrivelse av applikasjonen

Ekspertbistand backend er en applikasjon som håndterer søknader om ekspertbistand fra arbeidsgivere. 
Den mottar søknader fra web/frontend via et REST endepunkt, validerer og lagrer dem i en database, og håndterer videre prosessering av søknadene, inkludert opprettelse av saker i arena og kommunikasjon med produsent-api / Min side arbeidsgiver for å opprette beskjeder og statusoppdateringer.
Backend applikasjonen består av et rest endepunkt, en database for lagring av søknader og tilhørende data, og integrasjoner med eksterne systemer som arena og produsent-api.
Løsningen er utviklet i kotlin med ktor og bruker postgresql for datalagring. Forretningslogikk er frakoblet fra rest endepunktet via en Event sourcing arkitektur, hvor rest endepunktet kun er ansvarlig for å motta og validere søknader, og deretter trigge hendelser som håndteres av separate event handlers som inneholder all forretningslogikk.
se [egen README.md](src/main/kotlin/no/nav/ekspertbistand/event/README.md) for mer informasjon om denne arkitekturen.

## Dokumentgenerering (PDF)

Søknads-PDF, tilskuddsbrev og arena-notat rendres fra Handlebars-maler til HTML og konverteres til PDF/A-2b av `ekspertbistand-gotenberg9` (Gotenberg/Chromium). `DokumentService` er domeneadapteren, `DokumentRenderer` er den domeneuavhengige templating-kjernen, og `GotenbergClient` gjør HTML → PDF.

- Maler og regler for dem: [`dokumentmaler/templates/README.md`](src/main/resources/dokumentmaler/templates/README.md).
- Templating-kjernen: [`dokument/pdf/README.md`](src/main/kotlin/no/nav/ekspertbistand/dokument/pdf/README.md).

### Lokal kjøring og tester

Start Postgres og Gotenberg før `mvn verify`, på samme måte som Postgres-testene:

```bash
docker compose -f backend/docker-compose.yml up -d
mvn -f backend/pom.xml verify
```

Testene når Gotenberg på `http://localhost:3003`. I CI kjører Gotenberg som service-container i `cicd-backend.yaml`. Testcontainers brukes ikke.

`LocalApplication` lager PDF-er med Gotenberg på samme port når den svarer på `/health`. Ellers svarer den med en PDF som sier at Gotenberg ikke kjører, så forhåndsvisningene i frontend fortsatt vises.

Hver DB-test får sin egen database (`eb_test_*`) via `TestDatabase.isolert()` eller `testApplicationWithDatabase`. Skjemaet migreres én gang per JVM til en maldatabase, og hver test kopierer den med `CREATE DATABASE ... TEMPLATE`. Databasene slettes når testen og JVM-en avslutter. Databaser etter drepte kjøringer slettes ved neste kjøring når de er eldre enn 24 timer. `LocalApplication` bruker fortsatt den faste databasen `ekspertbistand`.

### Mock i dev-gcp

`ekspertbistand-backend-mock` kjører samme oppsett som `LocalApplication` (mockede eksterne tjenester og testdata) via `MockApplication`, mot en egen Cloud SQL-database. Databasen tømmes og fylles med testdata ved hver oppstart, også ved pod-restart. Den brukes av `ekspertbistand-saksbehandling-mock` (https://ekspertbistand-saksbehandling-mock.ansatt.dev.nav.no), som har brukervelger for testbrukerne i `lokaleAnsatte`, og av `ekspertbistand-frontend-e2e-mock` (https://ekspertbistand-arbeidsgiver-e2e-mock.ansatt.dev.nav.no/ekspertbistand), som er innlogget som arbeidsgiver med tilgang til alle `lokaleVirksomheter`.

Imaget bygges fra test-classpath, så prod-jaren endres ikke:

```bash
mvn -f backend/pom.xml -Pmock -DskipTests package   # target/ekspertbistand-backend-mock/
docker build -f backend/Dockerfile.mock backend
```

Deployes av `.github/workflows/deploy-dev-mock.yml`. Se `specifications/saksbehandling_mock_mot_mocka_backend.md`.

### Tømme dev-databasen

Når eventformatet endres uten bakoverkompatibilitet, må dataene i `ekspertbistand-backend` i dev-gcp slettes. Saksnummeret inngår i bestillings- og fakturanummer mot OeBS. Derfor må `saksnummer_seq` fortsette der den var. Begynner sekvensen på nytt, får nye saker saksnummer som OeBS allerede har bestillinger på.

Slett derfor aldri Cloud SQL-instansen eller databasen, og kjør aldri `flyway clean` mot dev. Tøm tabellene med [`scripts/tom-dev-database.sql`](scripts/tom-dev-database.sql). Skriptet beholder alle sekvenser og `flyway_schema_history`, og det avbryter hvis `saksnummer_seq` har gått tilbake. `TomDevDatabaseTest` tester skriptet.

Statistikken i BigQuery påvirkes ikke. Skriptet tømmer bare Postgres, så radene som allerede er skrevet til datasettet `ekspertbistand_statistikk`, blir liggende, også `adressebeskyttede_behandlinger`. De gamle sakene får ingen nye rader. Nye rader kolliderer ikke med de gamle: `behandling_id` er en ny sak-ID, og `sekvensnummer` fortsetter fordi skriptet beholder sekvensen til `event_queue`.

Tiltakshistorikken må du vurdere selv. Topicet `fager.ekspertbistand.deltakelser-v1` er compact og uten retention, så deltakelsene som er sendt før tømmingen, blir liggende hos Valp. Etter tømmingen får de aldri ny status eller tombstone, og usendte meldinger i `tiltakshistorikk_outbox` blir aldri sendt. Leser noen topicet i dev, bør du sende tombstone for alle deltakelsene før du stopper backend (steg 2).

1. Gi deg selv tilgang. `--all-privileges` trengs for `INSERT` og `TRUNCATE`:

   ```bash
   nais cloudsql grant ekspertbistand-backend -e dev-gcp -t fager
   nais cloudsql prepare ekspertbistand-backend --all-privileges -e dev-gcp -t fager
   ```

2. Valgfritt: tøm tiltakshistorikken. Backend må kjøre, fordi det er `TiltakshistorikkOutboxPoller` som sender tombstonene. Tombstonene får høyere outbox-id enn eventuelle ventende meldinger for samme sak, så de havner sist på topicet:

   ```bash
   nais cloudsql psql ekspertbistand-backend -e dev-gcp -t fager -r "Sender tombstone til tiltakshistorikken før tømming av dev"
   ```

   ```sql
   INSERT INTO tiltakshistorikk_outbox (sak_id, melding_json)
   SELECT sak_id, NULL FROM tiltakshistorikk_deltakelse;

   -- Gjenta til den gir 0. Da er alle meldingene sendt.
   SELECT count(*) FROM tiltakshistorikk_outbox WHERE status = 'PENDING';
   ```

3. Stopp backend, så ingen handlere skriver mens tabellene tømmes:

   ```bash
   nais app stop ekspertbistand-backend -e dev-gcp -t fager
   ```

4. Kjør skriptet fra rota av repoet. Noter verdien av `saksnummer_seq` før og etter:

   ```bash
   nais cloudsql psql ekspertbistand-backend -e dev-gcp -t fager -r "Tømmer dev-databasen etter endret eventformat"
   ```

   ```sql
   SELECT last_value FROM saksnummer_seq;
   \i backend/scripts/tom-dev-database.sql
   SELECT last_value FROM saksnummer_seq;
   ```

5. Deploy backend. Deployen starter appen igjen:

   ```bash
   gh workflow run deploy-dev-manual-backend.yml --ref <branch>
   ```

6. Fjern tilgangen: `nais cloudsql revoke ekspertbistand-backend -e dev-gcp -t fager`.

Er databasen likevel slettet, må sekvensen settes før første sak opprettes. Bruk den høyeste verdien du kjenner, for eksempel fra loggene eller fra OeBS: `SELECT setval('saksnummer_seq', <høyeste løpenummer>);`.

### Visuell sammenligning

`no.nav.ekspertbistand.executables.RenderDokumentmaler` rendrer alle `testdata/*.json` via lokal Gotenberg til `backend/target/dokumentmaler-preview/gotenberg/`. `RenderDokumentmalerDokgenLokal` henter de samme malene fra lokal dokgen (port 9000) til `backend/target/dokumentmaler-preview/dokgen/`. Filnavnene er like i begge mappene, så PDF-ene kan legges side om side eller diffes.

```bash
docker compose -f backend/docker-compose.yml up -d gotenberg dokgen
mvn -f backend/pom.xml -q exec:java -Dexec.mainClass=no.nav.ekspertbistand.executables.RenderDokumentmalerKt -Dexec.classpathScope=test
mvn -f backend/pom.xml -q exec:java -Dexec.mainClass=no.nav.ekspertbistand.executables.RenderDokumentmalerDokgenLokalKt -Dexec.classpathScope=test
```



## Ny løsning for Ekspertbistand

Når en søknad mottas starter følgende prosess i applikasjonen:

1. Søknaden valideres og lagres i databasen og prosess trigges for videre behandling. (SoknadInnsendt hendelse)
2. Avgjør behandlende enhet:
   - Sjekk Adressebeskyttelse i pdl for arbeidstaker
     - Hvis kode 6 aka. SPSF (Sperret adresse, strengt fortrolig) (PDL: STRENGT_FORTROLIG, STRENGT_FORTROLIG_UTLAND)
       - hent geotilknytning for arbeidstaker fra pdl, default NAV_VIKAFOSSEN:2103 dersom mangler
       - slå opp behandlende enhet i norg for geotilknytning og diskresjonskode SPSF
     - Hvis kode 7 aka. SPFO (Sperret adresse, fortrolig) (PDL: FORTROLIG)
       - rutes som normalt *
     - hvis ingen adressebeskyttelse
       - rutes som normalt *
     - normalt *:
       - slå opp kommunenr for virksomhet og slå opp behandlende enhet i norg for kommunenr
     - Untak: dersom behandlende enhet er NAV_ARBEIDSLIVSSENTER_NORDLAND:1891 må denne mappes om til 1899 som er NAV_ARBEIDSLIVSSENTER_NORDLAND_ARENA
3. opprett og ferdigstill journalpost
4. opprett sak i arena og ta vare på saksnummer
6. send bekreftelse til arbeidsgiver via notifikasjonsplattformen
7. Når vedtak blir gjort i arena får denne applikasjonen vite det via en melding på kafka topic i arena. Dette håndteres i dag av tiltak-tilsagnsbrev applikasjonen.
   Siden tilsagnsbrev håndteres av to applikasjoner sørger vi for at det ikke blir dobbelthåndtering av vedtak ved at vi har en dato toggle i denne applikasjonen og i tiltak-tilsagnsbrev som styrer hvilken applikasjon som håndterer vedtak. Toggle skrur av behandling av vedtak i tiltak-tilsagnsbrev når denne applikasjonen er klar til å håndtere vedtak.
   Dersom vedtaket er gjort på en søknad som er sendt inn i gammel løsning, gir vi fortsatt beskjed til arbeidsgiver, men lenker til en egen side som kun inneholder tilskuddsbrevet og informasjon om at søknaden er godkjent. 
   Dersom vedtaket er gjort på en søknad som er sendt inn i ny løsning, oppdaterer vi status i vår database og gir beskjed til arbeidsgiver med lenke til ekspertbistand appen hvor de kan se at søknaden er godkjent og få informasjon om hva de skal gjøre videre.
   Dersom det er et avslag så håndteres dette kun for søknader sendt inn i ny løsning.

## Fremtidig løsning, Søknad om Refusjon (ikke i scope nå)

Når en arbeidsgiver har gjennomført et tiltak med ekspertbistand, kan de søke om refusjon av kostnadene. Dette skal typisk gjøres innen 6 måneder etter at tiltaket er gjennomført.
I dag er dette en manuell prosess som gjøres på papirskjema og sendes til Nav. Dette skal vi nå digitalisere.

Ny løsning for søknad om refusjon vil gjøre følgende:
* motta søknad via et REST endepunkt
* lagre søknaden i ekspertbistand sin database
* Opprette sak og beskjer i produsent-api / Min side arbeidsgiver med lenke til ekspertbistand appen
  * Her kan vi også ta i bruk fremtidig status, påminnelser og andre muligheter som ligger i produsent-api
  * "Vi har mottatt din søknad om refusjon, normalt vil pengene være på konto innen X uker"
* Sende søknaden til saksbehandling i Nav
* Lytte på utbetalingstatus fra Nav via kafka topic og oppdatere status i ekspertbistand sin database
* Opprette beskjed i produsent-api / Min side arbeidsgiver med lenke til ekspertbistand appen
  * "Din søknad om refusjon er godkjent, pengene er på vei til din konto"


## Gammel løsning som denne applikasjonen erstatter

### mottak av ekspertbistand skjema i altinn 2

I dagens løsning er ekspertbistand et skjema i altinn 2.
Skjemaet har tjenestekode og version: (5384:1 Søknad om tilskudd til ekspertbistand)
Skjemaet fylles ut i altinn og mottas av Nav via kanalmottak https://confluence.adeo.no/spaces/TAD/pages/90553562/Verdikjeder og plukkes opp av appen https://github.com/navikt/dokumentfordeling.
dokumentfordeling integrerer med gosys og arena for opprettelse av sak og oppgave. 
Denne flyten erstattes i sin helhet i første versjon av denne applikasjonen.
Det betyr at vi kun trenger å slå av altinn 2 skjema for å skru av den gamle løsningen for ekspertbistand.

Ny løsning for mottak vil da oppsummert gjøre følgende:
* motta søknad via et REST endepunkt
* opprette sak/oppgave tilsvarende det dokumentfordeling gjør i dag
* Opprette sak og beskjer i produsent-api / Min side arbeidsgiver med lenke til ekspertbistand appen
  * Her kan vi også ta i bruk fremtidig status, påminnelser og andre muligheter som ligger i produsent-api
  * "Vi har mottatt din søknad, typisk svartid er ca 1 uke"

### Godkjent søknad (tildligere kalt tilsagnsbrev) 

Når en søker får godkjent sin søknad om ekspertbistand, kalles det i dag et tilsagn, og det sendes et tilsagnsbrev til søker.
Dette trigges i dag ved at saksbehandler i arena oppretter et tilsagn, og det sendes en melding til altinn 2 innboks. I dag er dette tilgangsstyrt på 
en annen tjenestekode (5278:1 Tilskuddsbrev NAV-tiltak) noe som gjør det vanskelig for arbeidsgiver.
Dette skjer ved at applikasjonen https://github.com/navikt/tiltak-tilsagnsbrev lytter på kafka topic som arena skriver til (`aapen-arena-tilsagnsbrevgodkjent-v1`).
Deretter sendes tilsagnsbrevet til altinn 2 innboks for arbeidsgiver. 









