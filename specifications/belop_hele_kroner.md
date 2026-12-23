# Refusjonsbeløp i hele kroner

Trello: eget kort lages ikke. Endringen må være på plass før eller sammen med
kort 679, «Fakturere i OeBS når refusjonssøknad er godkjent»
(<https://trello.com/c/Cue4nB5k>).

Henger sammen med:

- [fakturere_oebs_refusjon_godkjent.md](fakturere_oebs_refusjon_godkjent.md)
  (kort 679). Fakturaen til VALP tar `belop: Int` i hele kroner. Spec-en
  oppdateres til å bruke kroner direkte.
- Kort 750, «Avslå refusjonskrav» (#320, merget 2026-12-22). La til avslag
  med `godkjentBelop == 0L` og forhåndsvarsel som regner om fra øre, og
  migreringene V49 og V50. Ingen ny event med beløp. Denne spec-en er
  oppdatert mot `main` etter mergen (`f45831f`).
- [godkjenn_refusjonskrav.md](godkjenn_refusjonskrav.md),
  [godkjenn_refusjonskrav_redusert.md](godkjenn_refusjonskrav_redusert.md),
  [refusjon_maks_innvilget.md](refusjon_maks_innvilget.md) og
  [hendelser_refusjon_sluttrapport.md](hendelser_refusjon_sluttrapport.md).
  Spec-ene som innførte øre. De beskriver hva som ble bygget den gangen, og
  skrives ikke om.

## Mål

Alle beløp i ekspertbistand er i hele kroner: i API, eventer, database,
brev, statistikk og mot OeBS. Ingen kode ganger eller deler med 100 for å bytte
enhet.

I dag lagres refusjonskravet og det godkjente refusjonsbeløpet i øre, mens alt
annet er i kroner. Teamet vurderer det som stor risiko for feil beløp å ha
kroner noen steder og øre andre, og vil ha det rettet før vi sender fakturaer
til OeBS.

## Bakgrunn

- **Ingen oppgir øre.** Arbeidsgiver sender hele kroner (`/^\d+$/` i
  `SokRefusjonPage.tsx`, `toIntOrNull()` i `refusjon/Belop.kt`). Saksbehandler
  sender `godkjentBelopKroner`. Backend ganger med 100 på vei inn og deler på 100
  på vei ut. Alle lagrede øre-beløp er derfor delelige med 100.
- **Øre finnes bare i backend.** Alle API-er til frontend bruker kroner
  (`belopKroner`, `godkjentBelopKroner`, `maksBelopKroner`). Frontend trenger
  ingen endring.
- **Øre i backend i dag:**
  - `refusjon/Belop.kt`: `belopKronerTilOre(input): Long`.
  - Eventer: `RefusjonskravMottatt.belopOre`,
    `RefusjonskravSendtTilBeslutter.kravBelop`, `.godkjentBelop` og
    `.innvilgetBelop`, og `RefusjonskravGodkjent.godkjentBelop`. Alle er `Long`
    øre. Bare `belopOre` har enheten i navnet.
  - Database: `refusjonskrav.belop_ore`,
    `forelopig_refusjonsvurdering.godkjent_belop` og
    `refusjonsvedtak.godkjent_belop`, alle `BIGINT` øre.
  - Kotlin: `belopOre`, `kravBelopOre` og `godkjentBelopOre` i `RefusjonDb.kt`,
    `RefusjonBeslutterDb.kt`, `RefusjonApi.kt`, `RefusjonBeslutterApi.kt`,
    `RefusjonsvedtakArbeidsgiverApi.kt`, `RefusjonsforhandsvarselApi.kt` og
    `SakDokumentApi.kt`.
- **Refusjon er ikke åpnet i prod** (`Application.kt`, `prod = {}` for
  refusjonsrutene). Tabellene er tomme i prod, og eventene finnes bare i dev.
- **`event_log` leses med `Json.Default`** (`EventLog.kt`). Et felt som mangler
  eller er ukjent, gjør at eventen ikke kan leses. Har feltet samme navn med ny
  enhet, leses gamle eventer uten feil, men med 100 ganger for høyt beløp.
- **Alle projeksjoner deserialiserer refusjonseventene, også de som ikke bruker
  dem.** `EventLogProjectionBuilder.poll` leser hver nye rad i `event_log`, og
  `SaksbehandlingsstatistikkProjection` leser alle tidligere eventer for
  søknaden. Én event som ikke kan leses, stopper projeksjonen.
- **Tre handlere bruker beløpene i eventene:** `LagreForelopigRefusjonsvurdering`,
  `GodkjennRefusjonskrav` og `SkrivSaksloggForRefusjonskrav`.
- **Resten av domenet bruker `Int` kroner:** `innvilget_belop INT`,
  `sak_bestilling.belop INT`, `VedtakDomain.innvilgetBelop: Int?` og
  `OpprettFaktura.belop: Int` mot VALP. VALP dokumenterer hele kroner på
  `OebsBestillingMelding.totalSum` (navikt/mulighetsrommet,
  `mulighetsrommet-tiltaksokonomi/.../oebs/OebsBestilling.kt`).
- **`MAKS_BELOP_KRONER` er 1 000 000.** Det får god plass i `Int`.

## Beslutninger

| Kilde | Beslutning |
|-------|-----------|
| Teamet, 2026-12-22 | Én enhet i hele domenet, hele kroner. Alle steder endres. |
| Teamet, 2026-12-22 | Rettes før eller sammen med at vi kobler oss på OeBS (kort 679), ikke etter. Kroner noen steder og øre andre gir stor risiko for feil beløp. |
| Ken, 2026-12-22 | `Int` kroner. Eventfeltene beholder navnene, uten enhet som suffiks. Feil i dev fra gamle eventer er ikke farlig. |
| Ken, 2026-12-22 | Ikke eget Trello-kort. Vi sjekker om det finnes refusjonseventer i dev. |
| Ken, 2026-12-22 | Refusjonseventene i dev slettes ikke. Vi oppdaterer de eventene som endres, til hele kroner. |
| Anders, 2026-12-18 (review av `vedtak_lagret_event.md`) | Data i ny saksbehandling finnes bare i dev, og databasen der skal slettes. Vi håndterer ikke gamle eventer i dev. |
| Ken, 2026-10-09 (`forelopig_vedtak.md`) | Saksbehandlingsdata finnes bare i dev. Vi skriver ikke migreringstester for dem. |

### Valg i spec-en

- **`Int`, ikke `Long`.** Samme type som `innvilgetBelop`, `sak_bestilling.belop`
  og `OpprettFaktura.belop`. Ingen konvertering mellom `Long` og `Int` mot
  vedtak og OeBS. Grensen på 1 000 000 kroner gir god margin.
- **Eventfeltene beholder navnene, uten enhet som suffiks.** `kravBelop`,
  `godkjentBelop` og `innvilgetBelop` heter det samme og blir `Int` kroner.
  - Unntaket er `RefusjonskravMottatt.belopOre`, som blir `belop`. Et felt som
    heter `Ore` og inneholder kroner, er den blandingen vi vil bort fra.
  - `RefusjonskravMottatt.innvilgetBelopKroner` finnes allerede og beholder
    navnet.
  - KDoc på eventene sier at alle beløp er i hele kroner.
  - Lagrede eventer i dev oppdateres til nytt format før deploy, se *Oppdatere
    eventer i dev*. Ellers leses de med 100 ganger for høye beløp, og gamle
    `RefusjonskravMottatt` kan ikke leses.
  - Forkastet: nye navn med `Kroner` på alle feltene. Det gir lange navn og
    endrer flere felt, bare for å beskytte data i dev.
  - Forkastet: nye eventversjoner (`refusjonskravMottattV2` og så videre). Det
    er unødvendig når dataene bare finnes i dev.
  - `event/README.md` advarer mot å endre feltnavn i lagrede eventer. Vi endrer
    ett, `belopOre`, med vilje. Det er trygt bare fordi refusjonseventene ikke
    finnes i prod, og fordi radene i dev oppdateres. `@SerialName` er
    uendret.
- **Kolonnene får ikke enhet i navnet.** `refusjonskrav.belop_ore` blir
  `refusjonskrav.belop`. `godkjent_belop` beholder navnet. Begge blir `INT` i
  hele kroner, som `innvilget_belop` og `sak_bestilling.belop`. Migreringen
  regner om verdiene, så ingen rad blir stående med gammel enhet.
- **Kotlin-feltene utenfor eventene får `Kroner` der de i dag har `Ore`.** `belopOre` blir
  `belopKroner`, `kravBelopOre` blir `kravBelopKroner` og `godkjentBelopOre`
  blir `godkjentBelopKroner`. Da kan API-ene sette feltene direkte uten
  omregning. Exposed-kolonnene heter `belop` og `godkjentBelop`, som kolonnene.
- **API-kontraktene er uendret.** Feltnavn og JSON-verdier er de samme.
  `Long`-felt i DTO-ene (`belopKroner`, `godkjentBelopKroner`) blir `Int`.
  JSON-tallet er det samme.
- **Migreringen feiler hvis et beløp ikke er delelig med 100.** Det skal ikke
  skje. Vi vil heller stoppe enn å runde av et beløp.
- **Egen PR, merget før implementasjonen av 679.** Den holder 679-PR-en mindre,
  og fakturaen bygges på kroner fra start. Migreringen for 679
  (`sak_faktura`) får nummeret etter denne.

## Avgrensning

- Ingen endring i frontend. API-ene er allerede i kroner.
- Ingen endring i søknadssummen (`estimertKostnad`), som er tekst. Den er i
  kroner, og typen er en egen sak.
- Ingen endring i beløp som allerede er i kroner (vedtak, bestilling, sats,
  Arena, statistikk).
- Gamle spec-er skrives ikke om. `sak-datamodell.md` er levende dokumentasjon
  og oppdateres.
- Ingen eventer endres i prod, og ingen migrering rører `event_log`. I dev
  oppdaterer vi tre eventtyper manuelt, se *Oppdatere eventer i dev*.

## Tilnærming

### 1. `refusjon/Belop.kt`

`belopKronerTilOre(input: String): Long` blir `tolkBelopKroner(input: String): Int`.
Samme validering: heltall, større enn 0 og høyst `MAKS_BELOP_KRONER`. Returnerer
kroner. KDoc sier at alle beløp i ekspertbistand er i hele kroner, og viser til
denne spec-en.

### 2. Eventer (`event/Events.kt`)

| Event | Før | Etter |
|-------|-----|-------|
| `RefusjonskravMottatt` | `belopOre: Long` | `belop: Int` |
| `RefusjonskravSendtTilBeslutter` | `kravBelop: Long` | `kravBelop: Int` |
| | `godkjentBelop: Long` | `godkjentBelop: Int` |
| | `innvilgetBelop: Long` | `innvilgetBelop: Int` |
| `RefusjonskravGodkjent` | `godkjentBelop: Long` | `godkjentBelop: Int` |

`RefusjonskravSendtTilBeslutter` har fått utfallet `AVSLAA` med
`require(godkjentBelop == 0L)`. Det blir `== 0`. `RefusjonskravAvslatt` har
ikke beløp og endres ikke. `init`-sjekkene er ellers de samme. KDoc-ene som sier
at beløpene er i øre (på `RefusjonskravSendtTilBeslutter` og
`RefusjonskravGodkjent`), endres til hele kroner.

### 3. Migrering `V51__refusjon_belop_kroner.sql`

V49 og V50 kom med #320. Kommer en annen migrering først, tar denne neste ledige
nummer.

```sql
SET LOCAL lock_timeout = '3s';

-- Refusjonsbeløp lagres i hele kroner, som resten av domenet.
-- Se specifications/belop_hele_kroner.md. Data finnes bare i dev.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM refusjonskrav WHERE belop_ore % 100 <> 0)
        OR EXISTS (SELECT 1 FROM forelopig_refusjonsvurdering WHERE godkjent_belop % 100 <> 0)
        OR EXISTS (SELECT 1 FROM refusjonsvedtak WHERE godkjent_belop % 100 <> 0) THEN
        RAISE EXCEPTION 'Refusjonsbeløp med øre kan ikke gjøres om til hele kroner';
    END IF;
END $$;

ALTER TABLE refusjonskrav RENAME COLUMN belop_ore TO belop;
ALTER TABLE refusjonskrav
    ALTER COLUMN belop TYPE INT USING (belop / 100)::INT;
ALTER TABLE forelopig_refusjonsvurdering
    ALTER COLUMN godkjent_belop TYPE INT USING (godkjent_belop / 100)::INT;
ALTER TABLE refusjonsvedtak
    ALTER COLUMN godkjent_belop TYPE INT USING (godkjent_belop / 100)::INT;
```

Sjekk-reglene fra V49 (`godkjent_belop > 0` ved godkjenning, `= 0` ved
`AVSLAA`) gjelder også i kroner og beholdes. 0 er delelig med 100, så avslag
stopper ikke migreringen.

### 4. Databaselag

- `RefusjonDb.kt`: `RefusjonskravTable.belopOre` blir `belop = integer("belop")`.
  Sjekken mot innvilget beløp sammenligner kroner med kroner
  (`belopKroner > maksBelopKroner`). `belopKroner = krav[...] / 100` blir en
  direkte lesing.
- `RefusjonBeslutterDb.kt`: `godkjentBelop = integer("godkjent_belop")` i begge
  tabellene. KDoc «I øre» fjernes. Data-klassene bytter `...Ore: Long` til
  `...Kroner: Int`. Sammenligningen med `godkjentBelop` før vedtaket lagres
  (`vurdering.godkjentBelopOre != godkjentBelop`) blir kroner mot kroner.

### 5. API og handlere

- `RefusjonApi.kt`: bruker `tolkBelopKroner`. `avvisOverInnvilget` sammenligner
  kroner. Loggnøklene `belopOre` og `maksOre` blir `belopKroner` og
  `maksBelopKroner`.
- `RefusjonBeslutterApi.kt`:
  - `godkjentBelopKroner: Long?` blir `Int?`.
  - Overflytsjekken `belop > Long.MAX_VALUE / 100` fjernes. Sjekken mot
    innvilget beløp er nok.
  - `godkjentBelopOre`, `innvilgetBelopOre` og `* 100` fjernes.
    `hentInnvilgetBelopKroner` brukes direkte.
- `RefusjonsvedtakArbeidsgiverApi.kt`, `SakDokumentApi.kt` og
  `RefusjonskravVurderingApi.kt`: `/ 100` og `.toInt()` fjernes. DTO-felt av
  typen `Long` blir `Int`.
- `RefusjonsforhandsvarselApi.kt`: `soknadssum = (krav.belopOre / 100).toInt()`
  blir `krav.belopKroner`. Brevet lagrer beløpet som formatert tekst i kroner,
  så `RefusjonsforhandsvarselDomain` og eventen er uendret.

### 6. Dokumentasjon

- `sak-datamodell.md`: `godkjent_belop` (øre) blir hele kroner, og
  `refusjonskrav.belop` beskrives.
- `event-flow.md` har ingen feltnavn og trenger ikke regenereres.

### 7. Tester

Testene endres til kroner. Testdata som i dag er i øre
(`1_250_000L` og liknende, `estimertKostnad.toLong() * 100` i `LokaleSaker.kt`),
blir kroner.

- `BelopTest`: `"12500"` gir `12500`. Desimaler, tegn, 0 og over maks avvises
  som før.
- `RefusjonBeslutterTest`: et redusert beløp sendt som `godkjentBelopKroner`
  havner uendret i `RefusjonskravSendtTilBeslutter.godkjentBelop`,
  `RefusjonskravGodkjent.godkjentBelop` og `refusjonsvedtak.godkjent_belop`.
  Testen feiler hvis noe ganger eller deler med 100 underveis.
- `InnsendingHendelserTest`: `RefusjonskravMottatt.belop` er lik beløpet
  arbeidsgiver sendte.
- `RefusjonsforhandsvarselTest`: kravet lages med `500` i stedet for `50_000`,
  og brevet har fortsatt `soknadssum` «500». Avslag lagrer
  `refusjonsvedtak.godkjent_belop = 0`, som før.
- `RefusjonStatusApiTest`, `RefusjonsvedtakArbeidsgiverApiTest`,
  `SakDokumentApiTest` og `RefusjonskravVurderingTest`: API-svarene er de samme
  som før. Bare testdataene endres.

Ingen migreringstest, etter beslutningen fra 2026-10-09.

### 8. Oppdatere eventer i dev

Tre eventtyper endres: `RefusjonskravMottatt`, `RefusjonskravSendtTilBeslutter`
og `RefusjonskravGodkjent`. De andre refusjonseventene har ingen beløp i øre og
røres ikke.

SQL-en kjøres én gang mot databasen til `ekspertbistand-backend` i dev, rett før
deploy. Fra da av og til den nye versjonen kjører, sender ingen inn eller
behandler refusjonskrav i dev. Den gamle versjonen skriver fortsatt øre, og kan
ikke lese en oppdatert `RefusjonskravMottatt`. Mocken trenger ingen oppdatering,
fordi databasen der tømmes ved hver oppstart.

1. List eventene som endres. Gir spørringen ingen treff, er det ikke mer å gjøre.

   ```sql
   SELECT tabell, id, event_json ->> 'type' AS type,
          event_json ->> 'belopOre' AS belop_ore,
          event_json ->> 'belop' AS belop,
          event_json ->> 'kravBelop' AS krav_belop,
          event_json ->> 'godkjentBelop' AS godkjent_belop,
          event_json ->> 'innvilgetBelop' AS innvilget_belop
   FROM (
       SELECT 'event_log' AS tabell, id, event_json FROM event_log
       UNION ALL
       SELECT 'event_queue', id, event_json FROM event_queue
   ) eventer
   WHERE event_json ->> 'type' IN
       ('refusjonskravMottatt', 'refusjonskravSendtTilBeslutter', 'refusjonskravGodkjent')
   ORDER BY id;
   ```

2. Oppdater dem:

   ```sql
   BEGIN;

   CREATE OR REPLACE FUNCTION pg_temp.til_kroner(event json) RETURNS json LANGUAGE plpgsql AS $$
   DECLARE
       resultat jsonb := event::jsonb;
       felter text[] := CASE event ->> 'type'
           WHEN 'refusjonskravMottatt' THEN ARRAY['belopOre']
           WHEN 'refusjonskravSendtTilBeslutter' THEN ARRAY['kravBelop', 'godkjentBelop', 'innvilgetBelop']
           WHEN 'refusjonskravGodkjent' THEN ARRAY['godkjentBelop']
       END;
       felt text;
       ore bigint;
   BEGIN
       FOREACH felt IN ARRAY felter LOOP
           ore := (event ->> felt)::bigint;
           IF ore IS NULL OR ore % 100 <> 0 THEN
               RAISE EXCEPTION '% kan ikke gjøres om til kroner: % = %', event ->> 'type', felt, ore;
           END IF;
           resultat := (resultat - felt)
               || jsonb_build_object(CASE felt WHEN 'belopOre' THEN 'belop' ELSE felt END, ore / 100);
       END LOOP;
       RETURN resultat::json;
   END $$;

   UPDATE event_queue SET event_json = pg_temp.til_kroner(event_json)
   WHERE event_json ->> 'type' IN
       ('refusjonskravMottatt', 'refusjonskravSendtTilBeslutter', 'refusjonskravGodkjent');

   UPDATE event_log SET event_json = pg_temp.til_kroner(event_json)
   WHERE event_json ->> 'type' IN
       ('refusjonskravMottatt', 'refusjonskravSendtTilBeslutter', 'refusjonskravGodkjent');

   COMMIT;
   ```

3. Kjør spørringen i steg 1 på nytt. `belop_ore` skal være tom på alle radene,
   og de andre beløpene skal være delt på 100. Deploy deretter.

Mangler et felt, eller er et beløp ikke delelig med 100, stopper SQL-en uten å
endre noe. Det stopper også en ny kjøring, så lenge det finnes minst én
`RefusjonskravMottatt`. Uten en slik event kan en ny kjøring dele beløpene på 100
en gang til.

Radene beholder `id`, status og tidspunkter, så ingen handler eller projeksjon
kjører på nytt. Det trengs heller ikke: ingen projeksjon bruker beløpene, og
migreringen regner om radene i `refusjonskrav`, `forelopig_refusjonsvurdering` og
`refusjonsvedtak`.

Dette er et bevisst avvik fra `event/README.md`, som sier at manuell SQL aldri
endrer rader i `event_log`. Avviket gjelder denne ene gangen, bare i dev, der
eventene er testdata. README-en endres ikke. SQL-en legges ikke i en
Flyway-migrering.

## Berørte filer

- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/Belop.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/RefusjonApi.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/RefusjonDb.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/RefusjonBeslutterApi.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/RefusjonBeslutterDb.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/RefusjonsvedtakArbeidsgiverApi.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/refusjon/RefusjonsforhandsvarselApi.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/SakDokumentApi.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/saksbehandling/RefusjonskravVurderingApi.kt`
- `backend/src/main/kotlin/no/nav/ekspertbistand/event/Events.kt`
- `backend/src/main/resources/db/migration/V51__refusjon_belop_kroner.sql` (ny)
- Tester: `BelopTest`, `RefusjonBeslutterTest`, `InnsendingHendelserTest`,
  `RefusjonsforhandsvarselTest`, `RefusjonStatusApiTest`,
  `RefusjonsvedtakArbeidsgiverApiTest`, `SakDokumentApiTest`,
  `RefusjonskravVurderingTest`, `SaksbehandlingSakApiTest`, `TestEventData.kt`,
  `LokaleSaker.kt`
- `specifications/sak-datamodell.md`,
  `specifications/fakturere_oebs_refusjon_godkjent.md`

## Kanttilfeller og feilmodus

- **Refusjonseventer i dev som ikke ble oppdatert.** En `RefusjonskravMottatt` i
  `event_queue` stopper hele køen: `EventQueue.poll` feiler, transaksjonen rulles
  tilbake, og den samme eventen velges på nytt. I `event_log` stopper den
  `SaksbehandlingsstatistikkProjection` når søknaden får en ny relevant event, og
  alle projeksjoner som ikke har passert den. De to andre eventene leses med 100
  ganger for høyt beløp. Er den nye versjonen alt i bruk, kan ikke SQL-en kjøres
  uendret, fordi nye eventer allerede er i kroner. Da må den avgrenses til
  radene som ble skrevet før deploy.
- **Et lagret beløp er ikke delelig med 100.** Migreringen stopper med
  `RAISE EXCEPTION`, og appen starter ikke. Det skal ikke kunne skje, fordi
  begge API-ene tar imot hele kroner.
- **Prod.** Tabellene er tomme. Migreringen endrer bare typer og ett
  kolonnenavn. Ingen endring i oppførsel.
- **Beløp over `Int.MAX_VALUE` i en forespørsel.** JSON-deserialiseringen
  avviser det med 400, før valideringen mot innvilget beløp.
- **Mocken (`LokalApplication`).** Testdataene skrives på nytt ved oppstart, så
  de følger med uten egne tiltak.

## Åpne spørsmål

Ingen.

## Rød og grønn sone

🟢 Gjør · høy risiko: migreringen som gjør om `BIGINT` øre til `INT` kroner.
🟢 Gjør · høy risiko: ny enhet og type i refusjonseventene.
🟢 Gjør · høy risiko: manuell oppdatering av refusjonseventer i dev.
🟢 Gjør · høy risiko: omregningen fjernes i API, databaselag og brev
(økonomikritiske beløp).
🟢 Gjør: testdata, KDoc og dokumentasjon.

🔴 Rød sone: ingen for denne oppgaven. Endringen er en refaktorering med kjent
mål.

Krever menneskelig review før merge.

## Ferdig når

- [ ] Ingen treff i `backend/src/main` på refusjonsbeløp i øre:
      `grep -rnE "Ore\b|belop_ore|\* 100\b|/ 100\b|times\(100\)" backend/src/main`
      gir bare treff som ikke gjelder beløp (som prosentregningen i
      `TilskuddsbrevVistProjection`).
- [ ] Refusjonseventene har feltene `belop`, `kravBelop`, `godkjentBelop` og
      `innvilgetBelop` av typen `Int` i hele kroner, og KDoc sier det.
- [ ] `refusjonskrav.belop`, `forelopig_refusjonsvurdering.godkjent_belop` og
      `refusjonsvedtak.godkjent_belop` er `INT` i hele kroner.
- [ ] API-svarene til frontend er uendret.
- [ ] `RefusjonBeslutterTest` viser at et redusert beløp går uendret i kroner
      fra forespørsel til event og vedtak.
- [ ] `mvn -B package` er grønn.
- [ ] `fakturere_oebs_refusjon_godkjent.md` bruker `godkjentBelop: Int` i
      kroner uten omregning.
- [ ] Refusjonseventene i dev er i hele kroner før deploy, kontrollert med
      spørringen i *Oppdatere eventer i dev*.
