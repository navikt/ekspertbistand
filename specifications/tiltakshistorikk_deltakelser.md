# Ekspertbistand i tiltakshistorikken hos Team Valp

Trello: https://trello.com/c/eBs2DNWQ/743-legge-til-ekspertbistand-i-tiltakshistorikken-hos-team-valp
Kort-ID: `6b094d5ee32e42fed92856b8`

Kortet het først «Erstatte Arena i aktivitetsplan hos Team Valp». Funnet 2026-11-27 viste at Team
Valp ikke eier aktivitetsplanen, men tiltakshistorikken. Kortet fikk nytt navn.

Henger sammen med:

- Kort 744 (aktivitetskort hos Team DAB). Lagt bort 2026-11-27, se *Beslutninger*.
- [integrasjon_oebs_tiltaksokonomi_bestilling.md](integrasjon_oebs_tiltaksokonomi_bestilling.md).
  Topicet, produceren og outboxen her følger samme oppsett.
- [sletterutiner_10_ar_og_notifikasjon_455_dager.md](sletterutiner_10_ar_og_notifikasjon_455_dager.md).
  `AggregateRetention` må vente på og rydde etter den nye outboxen.

## Mål

Tiltakshistorikk (`mulighetsrommet-tiltakshistorikk`) samler deltakelser fra Arena, Team Komet og
Team Tiltak bak `POST /api/v1/historikk`. Veiledere i Modia, sykefraværsoppfølgingen
(syfoperson), tiltakspenger, dagpenger og veilarboppfolging leser derfra.

I dag får tiltakshistorikk ekspertbistand bare fra Arena, som `ArenaDeltakelse` med tiltakskode
`EKSPEBIST`. Saker i ny løsning (kilde `EKSPERTBISTAND`) får ingen tiltaksdeltaker i Arena. Når ny
saksbehandling går i prod, mangler de i historikken, og ingen av konsumentene ser at personen har
fått ekspertbistand.

Vi publiserer derfor én deltakelse per innvilget sak i ny løsning på et eget compacted Kafka-topic i
`fager`, og holder statusen oppdatert til deltakelsen er avsluttet. Team Valp lytter på topicet,
slik de gjør for Team Tiltak, og viser deltakelsen i historikken.

## Bakgrunn

Funn på kortet (Ken, 2026-11-27), verifisert mot navikt/mulighetsrommet `main` 2026-11-30:

- Tiltakshistorikk får Team Tiltak fra `arbeidsgiver.tiltak-avtale-hendelse-compact` og Team Komet
  fra `amt.deltaker-ekstern-v1`. Begge er compacted, nøklet på UUID, og en tombstone sletter raden.
  Arena kommer over REST fra arena-adapteren.
- `ReplikerTiltakAvtaleKafkaConsumer` leser `TiltakAvtaleHendelseDto`: `avtaleId`, `deltakerFnr`,
  `bedriftNr`, `tiltakstype`, `startDato`, `sluttDato`, `avtaleStatus`, `opprettetTidspunkt` og
  `sistEndret`. Den hopper over meldinger med eldre `sistEndret` enn den lagrede. Navnet på
  arbeidsgiveren slås opp i Brreg når historikken leses.
- `TiltakshistorikkV1Dto` er en sealed class med `type` som diskriminator: `ArenaDeltakelse`,
  `TeamKometDeltakelse` og `TeamTiltakAvtale`. `Opphav` har `ARENA`, `TEAM_KOMET` og `TEAM_TILTAK`.
  README-en lover bare at nye `tiltakskode`-verdier ikke gir ny API-versjon. En ny subtype eller
  ny `Opphav` er ikke dekket, og mulighetsrommet-api har en uttømmende `when` over subtypene.
- `Tiltakskode.EKSPERTBISTAND` (arenakode `EKSPEBIST`) finnes allerede i `common/domain` hos Valp.
- Tiltakshistorikk filtrerer ikke på adressebeskyttelse eller skjerming. Hver konsument gjør
  tilgangskontrollen før den spør.
- Duplikatkontrollen mot Arena er en cut-off-dato per tiltakskode. Den trengs når et team tar over
  deltakelser som også ligger i Arena. Det gjør ikke vi (se *Beslutninger*).

Hos oss:

- `VedtakFattet` har alt meldingen trenger: `sakId`, `utfall`, `tidspunkt`,
  `soknad.ansatt.fnr`, `soknad.virksomhet.virksomhetsnummer`, `sak.kildeTilBehandling` og
  `vedtak.tiltaksperiodeFra/Til`. Perioden er inklusiv og innenfor samme kalenderår, og påkrevd ved
  innvilgelse (`ForelopigVedtakApi.kt`).
- Det finnes ingen event for at saken avsluttes, at vedtaket omgjøres, at tilsagnet trekkes eller
  at saken er feilregistrert. Ingenting setter `Saksstatus.AVSLUTTET`. Sluttilstandene kommer i
  egne kort.
- Periodiske jobber kjører som `launch`-løkke med `delay` i `Application`, se
  `configureAdressebeskyttelseskontroll`.
- `TiltaksokonomiProducer` tar bare `String` som verdi og kan ikke sende tombstones.
  `kafkaProducerProperties()` ligger i `oebs/integration/`.
- Saker med kilde `EKSPERTBISTAND` finnes bare utenfor prod (`OpprettSak` registreres i `other`).
  OeBS-polleren startes bare i dev (`Application.kt`).

## Beslutninger

| Kilde | Beslutning |
|-------|------------|
| Ken, 2026-11-27 (kort 743) | Bare saker med kilde `EKSPERTBISTAND`. Arena-saker går til tiltakshistorikk via Arena som i dag, og forsvinner sammen med Arena. |
| Ken, 2026-11-27 (kort 743) | Ingen overlapp med Arena. Team Valp trenger ingen duplikatkontroll eller cut-off-dato for `EKSPEBIST`. Vi kan levere og teste i dev nå. |
| Ken, 2026-11-27 (kort 743) | Eget compacted Kafka-topic i `fager`, samme oppsett som bestillingstopicet mot tiltaksøkonomi. Nøkkel er sak-ID (UUID). En tombstone fjerner deltakelsen. |
| Ken, 2026-11-27 (kort 743) | En handler lytter på `VedtakFattet`. Eventen har dataene, så handleren leser ikke projeksjoner. |
| Ken, Ida og Hanna, 2026-11-27 (kort 744) | Ekspertbistand registreres ikke i aktivitetsplanen. Avsnittet «Felles med kort 744» i funnet på 743 gjelder ikke lenger: vi trenger ikke samme ID og samme start- og sluttpunkt som et aktivitetskort. |
| Sondre (Valp), via Ken | Deltakelser med kode 6 og 7 sendes. Valp tilgangsstyrer deltakeren mot tilgangsmaskinen. Besvarer spørsmål 6 i funnet. |
| Ken og Ida, 2026-11-30 | Ingenting sendes til tiltakshistorikk før vedtaket er fattet. Besvarer spørsmål 7 i funnet. |
| Ken, 2026-11-30 | Valp har ingen funksjonalitet for å utlede sluttilstand. Vi har ansvaret for statusen og må oppdatere den når saken avsluttes eller perioden utløper. Besvarer spørsmål 8 i funnet. |
| Ken, 2026-11-30 | Saken får sluttilstander i egne kort. For hver av dem må vi ta stilling til om tiltakshistorikken skal oppdateres. |
| Team Valp, via Ken, 2026-11-30 | Valp lytter på vårt nye topic. Read-ACL går til `team-mulighetsrommet/tiltakshistorikk`. |
| Team Valp, via Ken, 2026-11-30 | Felt vi ikke har, som dager per uke og deltidsprosent, utelates fra meldingen. |
| Team Valp, via Ken, 2026-11-30 | At bare innvilgede deltakelser sendes, er en intern detalj hos oss. Valp trenger ikke status på søknaden. |
| Team Valp, via Ken, 2026-11-30 | Statusene `KLAR_FOR_OPPSTART`, `GJENNOMFORES` og `AVSLUTTET` holder inntil videre. `AVBRUTT` og `ANNULLERT` tas med i enumen nå, så det ikke bryter noe å ta dem i bruk senere. |
| Ken, 2026-11-30 | Utleveringen viderefører det tiltakshistorikken får fra Arena i dag. Den krever ikke ny ROS eller ny behandling i behandlingskatalogen. |
| Ken, 2026-11-30 | Saker innvilget før utrullingen publiseres ikke. Det gjelder bare dev og lokalt. |
| Ken, 2026-11-30 | Hvordan Valp ruller ut ny subtype i `TiltakshistorikkV1Dto` og ny `Opphav` til sine konsumenter, er Valp sin sak og ikke del av vår endring. |
| Memory (event sourcing) | Eventen har nok data til at handlere ikke leser projeksjoner. Personopplysninger skal ikke i applogger. |

### Valg i spec-en

Disse er mine forslag og må bekreftes i review.

- **Bare innvilget vedtak sendes.** Vedtaket er tidligste punkt (Ken og Ida), og Valp trenger ikke
  status på søknaden. Avslag sendes ikke, selv om Arena tar med alle deltakerstatuser. Det er færre
  personopplysninger ut, og konsumentene spør om tiltak personen har eller har hatt.
- **Statusene til Team Tiltak.** `KLAR_FOR_OPPSTART`, `GJENNOMFORES`, `AVSLUTTET`, `AVBRUTT` og
  `ANNULLERT`, med samme betydning som i `TiltakAvtaleHendelseDto`. Valp kan da mappe dem som Team
  Tiltak sine. Denne spec-en setter bare de tre første. `AVBRUTT` og `ANNULLERT` står i enumen og
  i kontrakten fra start, så Valp håndterer dem før en sluttilstand tar dem i bruk.
- **Ved vedtak: status ut fra dagens dato.** Før `startDato` gir `KLAR_FOR_OPPSTART`, fra
  `startDato` til og med `sluttDato` gir `GJENNOMFORES`, etter `sluttDato` gir `AVSLUTTET`. Dato i
  `Europe/Oslo`. Samme rene funksjon brukes ved vedtak og i jobben.
- **Periodestatus i egen jobb og egen tabell.** `TiltakshistorikkStatusjobb` kjører hver time og
  oppdaterer deltakelser der statusen etter dagens dato er en annen enn den sist sendte. Den
  leser `tiltakshistorikk_deltakelse`, som bare integrasjonen eier, og legger ny melding i outboxen
  i samme transaksjon. Overgangen til `GJENNOMFORES` er med selv om den ikke ble nevnt: uten den
  står deltakelsen som `KLAR_FOR_OPPSTART` til den avsluttes, fordi Valp ikke utleder noe.
  Forkastet: en domain-event som `TiltaksperiodeUtlopt` på EventQueue. At tiden går, er ikke en
  beslutning noen tar, og eventen ville bare hatt én konsument. Lages den senere for andre behov
  (sluttrapport, refusjonsfrist), kan jobben lytte på den i stedet.
- **Sluttilstand vinner over perioden.** Jobben rører bare deltakelser med status
  `KLAR_FOR_OPPSTART` eller `GJENNOMFORES`. En sluttilstand fra saken blir ikke overskrevet av
  datoene.
- **Handler og outbox, ikke projeksjon.** `PubliserDeltakelseTilTiltakshistorikk` skriver
  deltakelsen til `tiltakshistorikk_deltakelse` og meldingen til `tiltakshistorikk_outbox` i samme
  transaksjon som idempotensvakten. En poller sender, som
  `OebsOutboxPoller`. Forkastet: `EventLogProjectionBuilder` som sender rett til Kafka, slik
  statistikken skriver til BigQuery. Den gir ny publisering ved versjonsbump, men Kafka er utenfor
  transaksjonen, og teamet kjenner outbox-mønsteret fra OeBS.
- **Tombstone ved sletting etter 10 år.** Compacted topic beholder siste melding for alltid. Når
  `AggregateRetention` sletter søknaden, legger den en tombstone for saken i outboxen og sletter
  radene med meldingsinnhold. Uten den ligger fødselsnummeret på topicet etter at vi har slettet
  saken. Outboxen tillater derfor `null` som melding nå.
- **Ingen Valp-avhengighet i koden.** Meldingen er vår kontrakt, med egen klasse i
  `tiltakshistorikk/`. Feltnavnene følger `TiltakAvtaleHendelseDto` der de betyr det samme, så Valp
  kan gjenbruke consumeren sin.

## Avgrensning

Ikke i denne spec-en:

- Sluttilstander på saken (avsluttet sak, omgjort vedtak, trukket tilsagn). Eventene finnes ikke.
  Spec-en for hver sluttilstand skal ha et avsnitt om tiltakshistorikken: om statusen endres, til
  hva, og om `tiltakshistorikk_deltakelse` skal låses mot jobben. `tiltakshistorikk/README.md` og
  KDoc-en til `PubliserDeltakelseTilTiltakshistorikk` sier det samme.
- Tombstone ved feilregistrering. Det finnes ingen feilregistrering av vedtak.
- Endringer hos Team Valp: consumer, tabell, ny subtype i `TiltakshistorikkV1Dto`, ny `Opphav`,
  utrulling til konsumentene deres og
  visning i Modia.
- Å bruke tiltakshistorikken i vilkårsvurderingen («deltar ikke i andre arbeidsmarkedstiltak»,
  «har ikke mottatt ekspertbistand»).
- Å starte polleren og statusjobben i prod. Det skjer sammen med ny saksbehandling i prod.
- Publisering av saker innvilget før utrullingen. Gjelder bare dev og lokalt.

## Tilnærming

```
VedtakFattet (INNVILGET, kilde EKSPERTBISTAND)
  └─ PubliserDeltakelseTilTiltakshistorikk ─> tiltakshistorikk_deltakelse + tiltakshistorikk_outbox
TiltakshistorikkStatusjobb (hver time) ─> tiltakshistorikk_deltakelse + tiltakshistorikk_outbox
TiltakshistorikkOutboxPoller ─> fager.ekspertbistand.deltakelser-v1 ─> tiltakshistorikk (Valp)
AggregateRetention ─> tombstone i tiltakshistorikk_outbox
```

### 1. Meldingen

`tiltakshistorikk/EkspertbistandDeltakelseMelding.kt`:

```kotlin
@Serializable
data class EkspertbistandDeltakelseMelding(
    val deltakelseId: String,        // sakId (UUID), også Kafka-nøkkel
    val deltakerFnr: String,
    val virksomhetsnummer: String,
    val startDato: LocalDate,
    val sluttDato: LocalDate,        // inklusiv
    val status: Status,
    val opprettetTidspunkt: Instant, // VedtakFattet.tidspunkt
    val sistEndret: Instant,         // når statusen sist ble endret hos oss
) {
    enum class Status { KLAR_FOR_OPPSTART, GJENNOMFORES, AVSLUTTET, AVBRUTT, ANNULLERT }

    override fun toString() = "EkspertbistandDeltakelseMelding(deltakelseId=$deltakelseId, status=$status)"
}
```

Eksempel på wire:

```json
{
  "deltakelseId": "0b6f0c9e-8a1d-4a5e-9c55-2f1e2d3c4b5a",
  "deltakerFnr": "<11 siffer>",
  "virksomhetsnummer": "<9 siffer>",
  "startDato": "2026-12-01",
  "sluttDato": "2026-12-31",
  "status": "KLAR_FOR_OPPSTART",
  "opprettetTidspunkt": "2026-11-30T12:00:00Z",
  "sistEndret": "2026-11-30T12:00:00Z"
}
```

- Ved vedtak er `sistEndret` lik `VedtakFattet.tidspunkt`. Fra jobben er den tidspunktet jobben
  endret statusen. Den øker for hver melding på samme sak, så Valp sin sjekk mot eldre meldinger
  virker.
- `sluttDato` er inklusiv, som `TiltakAvtaleHendelseDto`. OeBS-meldingen bruker dagen etter, denne
  gjør det ikke.
- `toString` tar ikke med fødselsnummer.
- Serialiseres med `Json { encodeDefaults = true }`.

### 2. Topic

`nais/dev-gcp-topic-deltakelser.yaml` og `nais/prod-gcp-topic-deltakelser.yaml`, kopiert fra
bestillingstopicet:

```yaml
metadata:
  name: ekspertbistand.deltakelser-v1
  namespace: fager
spec:
  pool: nav-dev            # nav-prod i prod
  config:
    cleanupPolicy: compact
    minimumInSyncReplicas: 2
    partitions: 1
    replication: 3
    retentionHours: -1     # som arbeidsgiver.tiltak-avtale-hendelse-compact
  acl:
    - team: fager
      application: ekspertbistand-backend
      access: write
    - team: team-mulighetsrommet
      application: tiltakshistorikk
      access: read
```

`cicd-backend.yaml` får filene i `RESOURCE` for dev og prod. Topicet opprettes i prod nå, men ingen
melding sendes der før polleren startes.

### 3. Tabeller og migrering

`V46__tiltakshistorikk.sql`:

```sql
CREATE TABLE tiltakshistorikk_deltakelse (
    sak_id       UUID        PRIMARY KEY REFERENCES sak (sak_id) ON DELETE CASCADE,
    status       TEXT        NOT NULL,
    start_dato   DATE        NOT NULL,
    slutt_dato   DATE        NOT NULL,             -- inklusiv
    melding_json JSONB       NOT NULL,             -- siste melding lagt i outboxen
    oppdatert    TIMESTAMPTZ NOT NULL
);
CREATE INDEX tiltakshistorikk_deltakelse_aktiv ON tiltakshistorikk_deltakelse (status)
    WHERE status IN ('KLAR_FOR_OPPSTART', 'GJENNOMFORES');

CREATE TABLE tiltakshistorikk_outbox (
    id           BIGSERIAL   PRIMARY KEY,
    sak_id       UUID        NOT NULL,
    melding_json JSONB,                            -- NULL er tombstone
    status       TEXT        NOT NULL DEFAULT 'PENDING',
    attempts     INT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX tiltakshistorikk_outbox_status_id ON tiltakshistorikk_outbox (status, id);
CREATE INDEX tiltakshistorikk_outbox_sak_id ON tiltakshistorikk_outbox (sak_id);
```

- `tiltakshistorikk_deltakelse` er det vi sist sendte per sak. Bare `tiltakshistorikk/` skriver og
  leser den. Den er ikke en projeksjon av saken, og ingen API leser den.
- `tiltakshistorikk_outbox` har ingen fremmednøkkel til `sak`. Tombstonen må overleve at saken
  slettes.

`tiltakshistorikk/Db.kt`:

- `object TiltakshistorikkDeltakelse : Table` og `object TiltakshistorikkOutbox : Table`.
- `fun JdbcTransaction.leggIOutbox(sakId, melding: EkspertbistandDeltakelseMelding?)`, som
  `oebs/model/Outbox.kt`.
- `fun JdbcTransaction.registrerDeltakelse(melding): Boolean`: `insertIgnore` i
  `tiltakshistorikk_deltakelse` og `leggIOutbox` bare hvis raden var ny.
- `fun JdbcTransaction.oppdaterStatus(sakId, status, tidspunkt)`: ny melding med ny status og
  `sistEndret`, oppdaterer raden og legger meldingen i outboxen.

`TiltakshistorikkOutboxPoller`: samme løkke som `OebsOutboxPoller`. Én rad per transaksjon med
`FOR UPDATE SKIP LOCKED`, sender, setter `PUBLISHED`. 5 sekunder mellom runder og 30 sekunder etter
feil. Logger `sakId` og rad-id, aldri meldingen.

### 4. Status

`tiltakshistorikk/Status.kt`:

```kotlin
fun statusForPeriode(startDato: LocalDate, sluttDato: LocalDate, idag: LocalDate): Status = when {
    idag < startDato -> Status.KLAR_FOR_OPPSTART
    idag <= sluttDato -> Status.GJENNOMFORES
    else -> Status.AVSLUTTET
}
```

`idag` er `clock.now()` i `Europe/Oslo`. Funksjonen brukes av handleren og jobben.

### 5. Producer og oppstart

- `kafkaProducerProperties()` flyttes fra `oebs/integration/TiltaksokonomiProducer.kt` til
  `infrastruktur/Kafka.kt`, så `tiltakshistorikk/` ikke avhenger av `oebs/`.
- `tiltakshistorikk/TiltakshistorikkProducer.kt`: `send(key: String, value: String?)`, blokkerer
  på `.get()` og kaster ved feil. `null` gir tombstone.
- `startTiltakshistorikk(coroutineContext)` i `Application.kt` starter polleren og statusjobben,
  bare i dev (`basedOnEnvSuspending(dev = …, other = {})`), som OeBS.
- `LocalApplication` starter ingen av dem. Radene blir liggende som `PENDING` lokalt.

### 6. Handler

`event/handlers/PubliserDeltakelseTilTiltakshistorikk.kt`, `EventHandler<EventData.VedtakFattet>`,
registrert i alle miljøer som `BestillTilsagnIOebs`. Tar `clock: Clock = Clock.System`.

1. Idempotensvakt er satt → `Success`.
2. `sak.kildeTilBehandling != EKSPERTBISTAND` eller `utfall != INNVILGET` → vakt og `Success`.
3. `vedtak.tiltaksperiodeFra` eller `tiltaksperiodeTil` mangler → `unrecoverableError`.
   `log.error` med `sakId`, ingen personopplysninger.
4. I én transaksjon: `registrerDeltakelse(melding)` med status fra `statusForPeriode`, og
   idempotensvakten.
5. Unntak → rollback og `transientError`.

Handleren venter ikke på `FattVedtak`, fordi `tiltakshistorikk_deltakelse` peker på `sak`, som
finnes før vedtaket. Den leser ingen projeksjoner.

KDoc-en sier at nye sluttilstander på saken må ta stilling til tiltakshistorikken, og peker på
`tiltakshistorikk/README.md`.

### 7. Statusjobb

`tiltakshistorikk/TiltakshistorikkStatusjobb.kt`, kjører hver time som
`configureAdressebeskyttelseskontroll`:

1. `idag` fra klokka i `Europe/Oslo`.
2. I én transaksjon: velg rader med `FOR UPDATE SKIP LOCKED` der
   - `status = 'KLAR_FOR_OPPSTART' AND start_dato <= idag`, eller
   - `status IN ('KLAR_FOR_OPPSTART', 'GJENNOMFORES') AND slutt_dato < idag`.
3. For hver rad: `oppdaterStatus(sakId, statusForPeriode(...), clock.now())`.
4. Logger antall endrede rader. Feil logges, og neste runde prøver igjen.

Rader med annen status røres ikke. Det er sluttilstandene fra saken.

### 8. Sletting

`AggregateRetention.slettAggregat`:

- Har saken en rad i `tiltakshistorikk_outbox` med status `PENDING`, slettes ikke aggregatet i
  denne runden, som for OeBS.
- Har saken en rad i `tiltakshistorikk_deltakelse`, slettes outbox-radene med melding, og en
  tombstone-rad (`melding_json = NULL`) legges inn før søknaden slettes. Raden i
  `tiltakshistorikk_deltakelse` går med kaskaden fra `sak`. Tombstone-radene beholdes. De har bare
  sak-ID.

### 9. Registrering og dokumentasjon

- Handleren i `configureEventHandlers`, og i KDoc-en til `VedtakFattet` under konsumenter.
- `event/event-flow.md` genereres på nytt.
- `tiltakshistorikk/README.md`: kontrakten for Team Valp (topic, nøkkel, felt, statuser og når de
  endres, tombstone, at bare kilde `EKSPERTBISTAND` er med, og at kode 6 og 7 og skjermede er med),
  og en sjekkliste for nye sluttilstander på saken.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `tiltakshistorikk/EkspertbistandDeltakelseMelding.kt` (ny) | Meldingen |
| `tiltakshistorikk/Status.kt` (ny) | `statusForPeriode` |
| `tiltakshistorikk/Db.kt` (ny) | Tabellene, `registrerDeltakelse`, `oppdaterStatus`, `leggIOutbox` |
| `tiltakshistorikk/TiltakshistorikkOutboxPoller.kt` (ny) | Polleren |
| `tiltakshistorikk/TiltakshistorikkStatusjobb.kt` (ny) | Jobben |
| `tiltakshistorikk/TiltakshistorikkProducer.kt` (ny) | Producer med tombstone |
| `tiltakshistorikk/README.md` (ny) | Kontrakten for Valp og sjekkliste for sluttilstander |
| `infrastruktur/Kafka.kt`, `oebs/integration/TiltaksokonomiProducer.kt` | `kafkaProducerProperties()` flyttes |
| `event/handlers/PubliserDeltakelseTilTiltakshistorikk.kt` (ny) | Handleren |
| `event/Events.kt` | Registrering og KDoc |
| `soknad/AggregateRetention.kt` | Vent på `PENDING`, tombstone, sletting |
| `Application.kt` | Start poller og jobb i dev |
| `resources/db/migration/V46__tiltakshistorikk.sql` (ny) | Tabellene |
| `nais/{dev,prod}-gcp-topic-deltakelser.yaml` (ny), `.github/workflows/cicd-backend.yaml` | Topic og deploy |
| `event/event-flow.md` | Generert |
| `PubliserDeltakelseTilTiltakshistorikkTest.kt`, `StatusTest.kt`, `TiltakshistorikkStatusjobbTest.kt`, `TiltakshistorikkOutboxPollerTest.kt`, `EkspertbistandDeltakelseMeldingTest.kt`, `AggregateRetentionTest.kt` | Tester |

## Kanttilfeller og feilmodus

- **Samme event behandlet på nytt**: idempotensvakten hindrer det. Slipper den likevel gjennom,
  finnes raden i `tiltakshistorikk_deltakelse`, og ingenting legges i outboxen.
- **Tiltaksperiode som allerede er passert ved vedtak**: første melding har `AVSLUTTET`. Jobben
  rører den ikke.
- **Start og slutt samme dag**: `GJENNOMFORES` den dagen, `AVSLUTTET` dagen etter.
- **Jobben står** (pod nede, feil): statusen henger etter til neste vellykkede runde. Ingen
  overgang hoppes over, fordi spørringen tar alle rader som er forfalt, også gamle.
- **Flere pods**: `FOR UPDATE SKIP LOCKED` hindrer at to pods oppdaterer samme rad.
- **Overgang rett etter midnatt**: jobben går hver time, så statusen endres innen en time etter
  midnatt norsk tid.
- **Kafka nede**: raden blir `PENDING`, polleren prøver igjen etter 30 sekunder. Vedtaket påvirkes
  ikke.
- **Valp leser ikke ennå**: meldingene blir liggende på topicet og leses når consumeren starter.
  Compaction beholder siste melding per sak.
- **Avslag**: ingen melding.
- **Arena-sak**: ingen `VedtakFattet` i dag, fordi beslutter-API-et krever kilde
  `EKSPERTBISTAND`. Kommer det en, stopper kildesjekken den.
- **Kode 6, kode 7 og skjermet**: sendes som andre. Konsumentene tilgangsstyrer.
- **`AVBRUTT` og `ANNULLERT`**: finnes i kontrakten, men ingen kode setter dem i denne spec-en.
  Jobben rører dem ikke. Sluttilstanden som tar dem i bruk, avtaler betydningen med Valp.
- **Andre statuser senere**: README-en sier at nye verdier kan komme, og vi varsler Valp før
  utrulling.
- **Sletting før tombstonen er sendt**: tombstonen har ingen fremmednøkkel og sendes selv om saken
  er borte.
- **Fødselsnummer i logger**: `toString` utelater det. Poller, jobb og handler logger bare `sakId`
  og antall.

## Åpne spørsmål

Ingen. Svarene står i *Beslutninger*.

## 🔴 Rød sone

Utlevering av personopplysninger til et annet team, og statusen konsumentene stoler på.

- [ ] Utvalget i handleren: bare kilde `EKSPERTBISTAND` og utfall `INNVILGET`.
- [ ] Feltene i meldingen: ingen flere personopplysninger enn de som står i *Meldingen*.
- [ ] `statusForPeriode` og utvalget i statusjobben.
- [ ] Tombstone ved sletting i `AggregateRetention`.

## Ferdig når

- [ ] Innvilget vedtak på sak med kilde `EKSPERTBISTAND` gir én rad i `tiltakshistorikk_deltakelse`
      og én i `tiltakshistorikk_outbox`, i samme transaksjon som idempotensvakten.
- [ ] Første status følger `statusForPeriode`: før, under og etter perioden, og start lik slutt.
- [ ] Avslag og Arena-saker gir ingen rad.
- [ ] Samme event to ganger gir én rad.
- [ ] Statusjobben flytter `KLAR_FOR_OPPSTART` til `GJENNOMFORES` når `startDato` er nådd, og til
      `AVSLUTTET` dagen etter `sluttDato`, med ny outbox-rad og ny `sistEndret` per overgang.
- [ ] Statusjobben tar igjen overganger den har gått glipp av, og rører ikke andre statuser.
- [ ] Polleren sender med sak-ID som nøkkel og setter `PUBLISHED`. Feil gir ny runde.
- [ ] `null` som melding gir tombstone på topicet.
- [ ] `AggregateRetention` venter på `PENDING`-rader, sletter meldingsradene, legger tombstone, og
      `tiltakshistorikk_deltakelse` er tom for saken etterpå.
- [ ] Kontrakttest: meldingen serialiseres til JSON-en i *Meldingen*, og alle fem statusverdiene
      serialiseres til navnene i kontrakten.
- [ ] Fødselsnummer finnes ikke i `toString` eller logglinjer.
- [ ] Topicet er deployet i dev og prod med read-ACL til tiltakshistorikk.
- [ ] Handleren er registrert, `event-flow.md` er generert, og `tiltakshistorikk/README.md` finnes
      med kontrakten og sjekklisten for sluttilstander.
- [ ] Testet i dev: innvilget vedtak gir melding på `fager.ekspertbistand.deltakelser-v1`, og
      statusjobben sender ny melding når perioden starter.
- [ ] Team Valp har fått kontrakten i `tiltakshistorikk/README.md`.
