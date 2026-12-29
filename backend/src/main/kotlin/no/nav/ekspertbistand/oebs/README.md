# OeBS / tiltaksøkonomi-integrasjon

Integrasjon mot OeBS (Oracle e-Business Suite) for å **sette av penger (bestille), utbetale
(fakturere), annullere og gjøre opp** tilskudd for ekspertbistand.

Ekspertbistand er et **eget kildesystem** i OeBS med **egen nummerserie**, men snakker ikke direkte
med OeBS. All kommunikasjon går via Team VALP sin tiltaksøkonomi-tjeneste
([`mulighetsrommet-tiltaksokonomi`](https://github.com/navikt/mulighetsrommet/tree/main/mulighetsrommet-tiltaksokonomi)),
som eier kontrakten mot OeBS.

> Se den fulle spesifikasjonen i
> [`specifications/integrasjon_oebs_tiltaksokonomi_bestilling.md`](../../../../../../../../specifications/integrasjon_oebs_tiltaksokonomi_bestilling.md).

## Kontekst

Vi publiserer bestillinger på **vår egen** topic. VALP abonnerer (read-ACL), oversetter til OeBS, og
sender status tilbake på **sine** status-topics som vi lytter på.

```mermaid
flowchart LR
    subgraph fager["fager (oss)"]
        klient["OebsKlient"]
        outbox[("oebs_outbox")]
        poller["OebsOutboxPoller"]
        status["TiltaksokonomiConsumer"]
        statusdb[("oebs_bestilling_status")]
        referanse[("oebs_bestilling_referanse")]
        logg[("meldingslogg 📚")]
    end

    subgraph valp["team-mulighetsrommet"]
        tokonomi["tiltaksokonomi"]
    end

    oebs["OeBS"]

    klient -- "leggIOutbox (samme txn)" --> outbox
    poller -- "poll" --> outbox
    poller -- "loggSendtMelding (samme txn)" --> logg
    poller -- "publiser" --> topic["fager.ekspertbistand.bestillinger-v1"]
    topic -- "read-ACL" --> tokonomi
    tokonomi <--> oebs
    tokonomi -- "bestilling-status-v1 / faktura-status-v1" --> status
    status -- "loggMottattStatus" --> logg
    status --> statusdb
    klient -- "lagreBestillingReferanse (samme txn)" --> referanse
    status -- "hentBestillingReferanse" --> referanse
    status -- "publishEventQueue (samme txn)" --> eventq["EventQueue"]
```

## Hvorfor outbox-mønster?

Kafka-produsenten er innkapslet i et **outbox-mønster** (jf. spec-beslutning 11): kallere skriver
meldingen til `oebs_outbox` i **samme databasetransaksjon** som sin egen forretningsendring, og en
bakgrunnspoller publiserer radene til Kafka etterpå.

Konsekvensen er at vi ikke har en hard avhengighet til Kafka-oppetid, og at publiseringsfeil ikke
blør innover i forretningslogikken — en feilet publisering blir liggende i outbox-en og prøves igjen.
Dette speiler mønsteret i [`event`-pakken](../event/README.md) (`FOR UPDATE SKIP LOCKED`).

### Skriveflyt (bestilling → OeBS)

```mermaid
sequenceDiagram
    participant K as Kaller (forretningslogikk)
    participant C as OebsKlient
    participant N as Nummerserie
    participant O as oebs_outbox (DB)
    participant P as OebsOutboxPoller
    participant T as Kafka-topic
    participant V as Team VALP

    K->>C: transaction { opprettBestilling(sakId, soknadId, saksnummer) { nr -> ... } }
    C->>N: nesteBestillingsnummer(saksnummer)
    N-->>C: E-<saksnummer>-<løpenr>
    C->>C: lagreBestillingReferanse(nr, sakId, soknadId) — samme txn
    C->>O: leggIOutbox(Bestilling) — samme txn som kaller
    Note over O: rad {status: PENDING}

    P->>O: poll (FOR UPDATE SKIP LOCKED)
    O-->>P: neste PENDING-rad
    P->>T: send(key=bestillingsnummer, value=JSON), acks=all
    T-->>P: ack (RecordMetadata: topic/partition/offset)
    P->>O: loggSendtMelding + marker PUBLISHED (samme txn)
    T-->>V: konsumerer bestilling
```

### Hvem bestiller

`BestillTilsagnIOebs` lytter på `VedtakLagret` og bestiller tilsagnet når vedtaket er innvilget. Den
kaller `opprettBestilling(sakId, soknadId, sak.saksnummer)` og lagrer bestillingen i `sak_bestilling` i
samme transaksjon som outbox-raden. `opprettBestilling` lagrer koblingen fra bestillingsnummer til sak
og søknad i `oebs_bestilling_referanse`, så status fra VALP kan publiseres på søknaden. Se
[`specifications/sette_av_penger_oebs_vedtak.md`](../../../../../../../../specifications/sette_av_penger_oebs_vedtak.md).

Lokalt og i mock-backenden svarer `LokalOebs` (i `src/test/.../mocks`) i stedet for VALP og OeBS:
den ekte polleren publiserer til en `MockProducer`, og hver publiserte rad får status gjennom den
ekte `TiltaksokonomiConsumer`. Loggen viser «OeBS-mock».

### Statusflyt (OeBS → oss)

```mermaid
sequenceDiagram
    participant V as Team VALP
    participant S as TiltaksokonomiConsumer
    participant L as oebs_mottatt_status (DB 📚)
    participant D as oebs_bestilling_status (DB)
    participant R as oebs_bestilling_referanse (DB)
    participant E as EventQueue
    participant T as team-logs

    V->>S: status-melding (alle fagsystemer på topicen)
    S->>S: gjelderOss(record)? (fagsystem-header = EKSPERTBISTAND)
    alt ikke vårt fagsystem
        S-->>S: hopp over (ingen tolkning)
    else vår bestilling
        Note over S,E: én transaksjon
        S->>L: loggMottattStatus (append-only, idempotent på Kafka-koordinat)
        S->>S: tolkStatus(melding: OebsStatusMelding)
        S->>D: upsert status + trenger_manuell_oppfolging
        opt første gang vi ser meldingen
            S->>R: hentBestillingReferanse(bestillingsnummer)
            alt referanse finnes
                S->>E: OebsBestillingStatusMottatt / OebsFakturaStatusMottatt
            else testnummer (løpenummer under 1 000 000)
                S-->>S: ingen event
            else ingen referanse
                S->>T: teamLog.error + log.error, kast (rulles tilbake, prøves på nytt)
            end
        end
        opt status FEILET
            S->>T: log.error (PII-fri alarm med feilKode) + teamLog.error (detaljer)
        end
    end
```

> Status-topicene deles av alle fagsystemer i tiltaksøkonomi. VALP setter en `fagsystem`-header på
> hver status-melding, og consumeren filtrerer tidlig på den (`fagsystem = EKSPERTBISTAND`) og
> ignorerer andres meldinger før tolkningen kjører.

### Status til saksgangen

Consumeren publiserer statusen som event på søknaden bestillingen hører til. Eventene har egne
domeneklasser i `event/domain/OebsStatusDomain.kt`, så saksgangen ikke avhenger av VALP-DTO-ene.
Se [`specifications/oebs_status_til_saksgang.md`](../../../../../../../../specifications/oebs_status_til_saksgang.md).

| Event | Handler | Virkning |
|-------|---------|----------|
| `OebsBestillingStatusMottatt` | `SkrivSaksloggForOebsBestillingStatus` | Sakslogg for `SENDT`, `AKTIV`, `FEILET` og `OPPGJORT`. Annullering gir `transientError` til den er implementert |
| `OebsFakturaStatusMottatt` | `SkrivSaksloggForOebsFakturaStatus` | Sakslogg for hver fakturastatus, `FEILET` med feilkode |

### Faktura fra saksgangen

`GodkjennRefusjonskrav` publiserer `RefusjonsvedtakLagret` når et refusjonskrav er godkjent.
`FakturerRefusjonIOebs` lager fakturaen når bestillingen er `AKTIV`, beløpet er innenfor det
som er bestilt og arbeidsgiver har kontonummer i Kontoregisteret. Fakturaen gjør opp bestillingen.
Løpenummeret, outbox-raden og `sak_faktura` skrives i samme transaksjon. Handleren er registrert
utenfor prod. Se
[`specifications/fakturere_oebs_refusjon_godkjent.md`](../../../../../../../../specifications/fakturere_oebs_refusjon_godkjent.md).

VALP sender feilen som `feil: { kode, melding }` (navikt/mulighetsrommet#8631, til review). Begge
feltene kan være null. Domeneklassene har dem som de flate feltene `feilKode` og `feilMelding`.

## Etterlevelse (varig revisjonsspor)

Vi må kunne **svare for hva vi har bestilt og hvilke svar vi fikk** — dette er et etterlevelseskrav.
Kafka-topicene har 90 dagers retention, så vi kan ikke lene oss på dem for dette, og selv om OeBS
har rapporter må vi kunne dokumentere vår egen side av kommunikasjonen.

Derfor logges både utgående meldinger og innkommende svar **append-only** i egen database, atskilt
fra arbeidsdataene:

- **Utgående** (`oebs_sendt_melding`): polleren skriver den nøyaktig serialiserte meldingen i **samme
  transaksjon** som den markerer outbox-raden `PUBLISHED`, med Kafka-koordinatene fra `RecordMetadata`.
  Da stemmer revisjonssporet alltid med det som faktisk ble publisert.
- **Innkommende** (`oebs_mottatt_status`): consumeren skriver **hele** råmeldingen for hvert svar som
  gjelder oss, *før* rød-sone-tolkningen — så vi fanger alt vi mottok selv om tolkningen ikke er ferdig.
  Idempotent på Kafka-koordinatene (`topic`/`partition`/`offset`) så reprosessering ikke gir duplikater.

Dette skiller **revisjonsspor** (`oebs_sendt_melding`, `oebs_mottatt_status` — aldri overskrevet) fra
**arbeidsdata** (`oebs_outbox` som dreneres, `oebs_bestilling_status` som holder siste tilstand).

## Struktur

Pakken har tre lag. Start i `Oebs.kt` (inngangen) og følg tråden derfra.

**Inngang — `oebs/` (det du forholder deg til):**

| Fil | Ansvar | Sone |
|-----|--------|------|
| [`Oebs.kt`](Oebs.kt) | `OebsKlient` (skrive-API), `OebsProcessor` + `Application.startOebsProsessering()` (oppstart) | 🟢 (startes bare i dev) |

**Kafka-integrasjon + wire-kontrakter — `oebs/integration/`:**

| Fil | Ansvar | Sone |
|-----|--------|------|
| [`OebsBestillingMelding.kt`](integration/OebsBestillingMelding.kt) | Lokalt speilet utgående meldingsmodell + verdityper + `Json`-instans | 🟢 (wire-parity ✅) |
| [`OebsStatusMelding.kt`](integration/OebsStatusMelding.kt) | Lokalt speilte status-DTO-er fra VALP (`BestillingStatus`/`FakturaStatus` + enums, `OebsStatusMelding`) | 🟢 (wire-parity ✅) |
| [`TiltaksokonomiProducer.kt`](integration/TiltaksokonomiProducer.kt) | Idempotent Kafka-produsent (`acks=all`, SSL fra `KAFKA_*`) | 🟢 |
| [`TiltaksokonomiConsumer.kt`](integration/TiltaksokonomiConsumer.kt) | Lytter på VALP sine status-topics, deserialiserer til typet modell, tolker status, lagrer siste status og publiserer event på søknaden | 🔴 |

**Persistens (Exposed-tabeller + hjelpere) — `oebs/model/`:**

| Fil | Ansvar | Sone |
|-----|--------|------|
| [`Outbox.kt`](model/Outbox.kt) | `oebs_outbox`-tabell + `JdbcTransaction.leggIOutbox` (skriveside) + `OebsOutboxPoller` (drenering til Kafka) | 🟢 |
| [`Nummerserie.kt`](model/Nummerserie.kt) | `oebs_lopenummer`- + `oebs_faktura_lopenummer`-tabeller + `FAGSYSTEM_KILDE` + nummergeneratorer (bestilling + faktura) | 🟢 |
| [`Meldingslogg.kt`](model/Meldingslogg.kt) | Varig revisjonsspor: `loggSendtMelding` / `loggMottattStatus` (etterlevelse) | 🟢 |
| [`BestillingStatusTabell.kt`](model/BestillingStatusTabell.kt) | `oebs_bestilling_status`-tabell (siste status per bestilling) | 🟢 |
| [`BestillingReferanse.kt`](model/BestillingReferanse.kt) | `oebs_bestilling_referanse`-tabell: bestillingsnummer til sak og søknad | 🟢 |

**Migreringer / plattform:**

| Fil | Ansvar | Sone |
|-----|--------|------|
| [`V13__oebs_tiltaksokonomi.sql`](../../../../../resources/db/migration/V13__oebs_tiltaksokonomi.sql) | Flyway: outbox-, løpenummer- og statustabeller | 🟢 |
| [`V14__oebs_meldingslogg.sql`](../../../../../resources/db/migration/V14__oebs_meldingslogg.sql) | Flyway: revisjonsspor (sendt/mottatt melding) | 🟢 |
| [`V15__oebs_faktura_lopenummer.sql`](../../../../../resources/db/migration/V15__oebs_faktura_lopenummer.sql) | Flyway: løpenummer-serie for fakturaer (per bestilling) | 🟢 |
| [`V39__oebs_bestilling_referanse.sql`](../../../../../resources/db/migration/V39__oebs_bestilling_referanse.sql) | Flyway: referansetabell, fylt fra `sak_bestilling` | 🟢 |
| [`nais/{dev,prod}-gcp-topic-bestillinger.yaml`](../../../../../../../../nais) | Topic-manifest + ACL | 🟢 |

## Datamodell

| Tabell | Rolle |
|--------|-------|
| `oebs_outbox` | Utgående meldinger, drenert til Kafka av polleren (arbeidsdata) |
| `oebs_lopenummer` | Neste ledige løpenummer per saksnummer (én rad per sak, nøkkel `saksnummer`) |
| `sak_bestilling` | Bestillingen per innvilget vedtak (`saksbehandling/Bestilling.kt`), slettes med saken |
| `oebs_bestilling_status` | Siste status per bestilling, med flagg for manuell oppfølging (arbeidsdata) |
| `oebs_bestilling_referanse` | Hvilken sak og søknad bestillingen hører til, slettes med saken |
| `oebs_sendt_melding` | 📚 Revisjonsspor: hver melding vi publiserte, med Kafka-koordinater (append-only) |
| `oebs_mottatt_status` | 📚 Revisjonsspor: hvert svar vi mottok, rått og komplett (append-only) |

## Meldingsmodell og kontrakt

`OebsBestillingMelding` er en `sealed class` med diskriminatorene `BESTILLING`, `ANNULLERING`,
`FAKTURA` og `GJOR_OPP_BESTILLING`. Modellen er **speilet lokalt** (ikke tatt inn som avhengighet,
jf. spec-beslutning 8) med samme `@SerialName` og feltnavn som VALP.

> ✅ **Kontrakt-parity:** Wire-formatet (feltnavn, `type`-diskriminator og serialisering av
> verdityper som `Periode` og `Organisasjonsnummer`) er verifisert mot faktiske VALP-eksempelmeldinger
> i `OebsBestillingMeldingContractTest`. Nestede sealed classes bruker VALP sine **navngitte**
> diskriminatorer (`NAV_ANSATT`, `NORSK`, `BBAN` osv.), og `NavAnsatt` har kun `navIdent` på wire
> (det tidligere `part`-feltet er fjernet av VALP).

## 🔴 Rød sone — økonomikritisk logikk (nå implementert)

Disse delene er økonomikritiske og ble skrevet og forstått av teamet, ikke blindt generert:

- **Nummerserie-generering, bestilling** (`nesteBestillingsnummer`) — ✅ implementert:
  transaksjonssikker les-og-inkrementer under `FOR UPDATE`, med lengdevalidering (≤ 20 tegn).
- **Nummerserie-generering, faktura** (`nesteFakturanummer`) — ✅ implementert: løpenummer per
  faktura per bestilling, format `<bestillingsnummer>-<faktura-løpenr>`, lengdevalidering (≤ 50 tegn).
- **Outbox-poller** (`OebsOutboxPoller.startProcessing`) — ✅ implementert: `SKIP_LOCKED`-poll →
  publiser → `loggSendtMelding` + marker `PUBLISHED` i én transaksjon (radlåsen holdes gjennom
  publiseringen), med backoff ved feil. At-least-once: raden markeres aldri `PUBLISHED` før meldingen
  faktisk er ute, og et duplikat ved retry er ufarlig (idempotent produsent + OeBS-dedup).
- **Tolkning av avviste operasjoner** (`TiltaksokonomiConsumer.tolkStatus`) — ✅ implementert: kun
  `FEILET` (jf. enum-doc) trigger manuell oppfølging; status nøkles på `referanse`
  (bestillings-/fakturanummer) så en vellykket faktura ikke nullstiller et oppfølgingsflagg på en
  feilet bestilling.

`NummerserieTest` (sekvens per sak/bestilling, samtidighet og lengdegrense), `OutboxTest`
(publisering + `PUBLISHED` i én transaksjon, og at publiseringsfeil lar raden ligge `PENDING`) og
`TiltaksokonomiConsumerTest` (tolkning, fagsystem-header-filtrering og at flagg ikke nullstilles) er
skrevet og aktive, sammen med kontraktstestene for meldingene i
[`src/test/.../oebs`](../../../../../../test/kotlin/no/nav/ekspertbistand/oebs).

> `Application.main()` starter `startOebsProsessering` (i `Oebs.kt`) bare i dev. Der testes
> integrasjonen via saksgangen. I prod blir bestillingene liggende som `PENDING` til prod åpnes.

## Status på integrasjonen

OeBS og VALP er klare i dev. Bestilling, faktura og oppgjør er testet manuelt i dev i runde 1 og 2,
og avvisning i OeBS kommer tilbake som `FEILET`. Fagsystembokstaven `E` og nummerserien er godtatt
(OEBS-2283, 2026-10-28). Den manuelle testen ble avsluttet 2026-11-20, og testdataene
(`E-2026/900001` til `E-2026/900009`) ligger igjen i dev. Videre testing skjer via saksgangen i dev. Se
[`specifications/test_oebs_integrasjon_dev.md`](../../../../../../../../specifications/test_oebs_integrasjon_dev.md).

Gjenstår:

- **Feil fra VALP.** `feil` er speilet fra navikt/mulighetsrommet#8631. Verifiser mot
  `common/tiltaksokonomi-client` når PR-en er merget.
- **Sakslogg for annullering.** `SkrivSaksloggForOebsBestillingStatus` gir
  `transientError` for `ANNULLERING_SENDT` og `ANNULLERT` til de er implementert.
- **Oppgjør ved avslag.** Et avslått refusjonskrav gjør ikke opp bestillingen ennå
  ([753](https://trello.com/c/QaGL2k56)).
- **Kostnadssteder.** Det foreløpige vedtaket setter kostnadssted
  ([728](https://trello.com/c/gVCEUEry/728-kostnadssted-velger)), og `BestillTilsagnIOebs`
  bruker det. Kostnadsstedet er sakens behandlende enhet, eller for Nav Vikafossen enheten for
  virksomhetens kommune. Saksbehandler kan ikke endre det så lenge `KOSTNADSSTED_KAN_VELGES` er
  `false`, og API-et avviser et annet kostnadssted
  ([772](https://trello.com/c/ofToRUYT/772-kostnadssted-settes-automatisk-til-behandlende-enhet-koble-fra-velgeren)).
  Vedtak uten kostnadssted faller tilbake til `sak.behandlende_enhet`. Listen i
  `saksbehandling/Kostnadssted.kt` er foreløpig og byttes når
  [727](https://trello.com/c/6K5Czv2I/727-skaffe-liste-over-alle-koststed-som-skal-brukes-i-ekspertbistand)
  har avklart hvilke kostnadssteder som finnes i OeBS.
- **Feilhåndtering mot OeBS**, inkludert ny sending etter `FEILET`
  ([724](https://trello.com/c/jgHBBvu3/724-feilh%C3%A5ndtering-mot-oebs-bestilling-faktura-og-oppgj%C3%B8r)).
- **Prod.** Polleren og consumeren startes bare i dev.
