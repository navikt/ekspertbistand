# Fakturere i OeBS når refusjonskravet er godkjent

Trello: https://trello.com/c/Cue4nB5k/679-fakturere-i-oebs-n%C3%A5r-refusjonss%C3%B8knad-er-godkjent
(kort-ID `6ae3b18320fd30e364e368c7`)

Henger sammen med:

- Kort 650, «Sette av penger i OeBS når vedtak er fattet»
  (<https://trello.com/c/abzeX7gO>): bestillingen vi fakturerer mot. Se
  `sette_av_penger_oebs_vedtak.md`.
- Kort 500, «Integrere med OEBS for å sette av penger og utbetale»
  (<https://trello.com/c/m53Ud4QY>): topic, kildesystem og nummerserie. Se
  `integrasjon_oebs_tiltaksokonomi_bestilling.md`.
- Kort 512, godkjenning av refusjon (<https://trello.com/c/NoJhv4wi>): eventen
  som starter fakturaen. Se `godkjenn_refusjonskrav.md` og
  `godkjenn_refusjonskrav_redusert.md`.
- Kort 750, «Avslå refusjonskrav» (<https://trello.com/c/B0m15puw>, #320, merget):
  utfallet `AVSLAA` og den egne eventen `RefusjonskravAvslatt`, som ikke starter
  utbetaling. Godkjenning og avslag deler kode for lagring av vedtaket. Se
  `avsla_refusjonskrav.md`.
- Kort 724, «Feilhåndtering mot OeBS» (<https://trello.com/c/jgHBBvu3>): avklart
  2026-12-03. Vi bygger ingen egen feilhåndtering. OeBS retter feilen og sender
  ny kvittering.
- [belop_hele_kroner.md](belop_hele_kroner.md): alle refusjonsbeløp er i hele
  kroner (`godkjentBelop: Int`), slik teamet bestemte 2026-12-22. Merget i #336.

## Mål

Når beslutter godkjenner et refusjonskrav, betaler vi ut det godkjente beløpet
til arbeidsgiver. Vi legger en faktura til OeBS i outboxen, mot bestillingen
fra vedtaket. Fakturaen gjør samtidig opp bestillingen
(`gjorOppBestilling = true`), også når beløpet er lavere enn det som ble satt
av. Da står ingen penger igjen som reservert, og alt går i én melding.

`GodkjennRefusjonskrav` publiserer en ny event, `RefusjonsvedtakLagret`, i
samme transaksjon som den lagrer vedtaket. En ny handler, `FakturerRefusjonIOebs`,
lytter på den. Handleren sjekker at bestillingen er `AKTIV` hos VALP, henter
kontonummeret til arbeidsgiver fra Kontoregister og kaller
`OebsKlient.opprettFaktura` i samme transaksjon som den lagrer fakturaen i
`sak_faktura`.

Speilingen av VALP-kontrakten oppdateres til ny `Betalingsreferanse`, og
saksloggen tar imot `OPPGJORT` fra VALP. Begge må på plass før fakturaen kan
sendes. Saksloggen viser også status på fakturaen, blant annet `FULLT_BETALT` og
`FEILET`.

Prod endres ikke. Godkjenning av refusjon finnes bare utenfor prod.

## Bakgrunn

Fra før:

- `OebsKlient.opprettFaktura(bestillingsnummer) { fakturanummer -> OpprettFaktura }`
  finnes, men ingen kaller den. Den lager fakturanummeret med
  `nesteFakturanummer` (`<bestillingsnummer>-<løpenr>`, maks 50 tegn) og legger
  meldingen i `oebs_outbox` i kallerens transaksjon.
- `OpprettFaktura` har `fakturanummer`, `bestillingsnummer`,
  `betalingsinformasjon`, `belop` (`Int`, hele kroner), `periode`,
  `behandletAv`, `behandletTidspunkt`, `besluttetAv`, `besluttetTidspunkt`,
  `gjorOppBestilling`, `beskrivelse` og `valuta`.
- `TiltaksokonomiConsumer` finner saken for en fakturastatus med
  `bestillingsnummerForFaktura(fakturanummer)` og referansen til bestillingen.
  Fakturaen trenger derfor ingen egen rad i `oebs_bestilling_referanse`.
- `sak_bestilling` har én rad per vedtak (`vedtak_id UNIQUE`), med
  bestillingsnummer, beløp i hele kroner og tiltaksperioden (`periode_fra` og
  `periode_til`, begge inklusive). `vedtak.sak_id` er unik, så i praksis har en
  sak én bestilling.
- `oebs_bestilling_status` holder siste status fra VALP per bestillingsnummer
  (og per fakturanummer for fakturaer).
- `RefusjonskravGodkjent` publiseres av `RefusjonBeslutterApi`. Feltene er
  `refusjonskravId`, `sakId`, `soknadId`, `forelopigVurderingVersjon`,
  `godkjentBelop` (hele kroner, større enn 0), `fattetAvIdent`,
  `fattetAvNavn`, `tidspunkt` og `utfall`. `init` godtar bare `GODKJENN` og
  `GODKJENN_REDUSERT`. Avslag har sin egen event, `RefusjonskravAvslatt`, og
  handleren `AvslaRefusjonskrav`.
- `GodkjennRefusjonskrav` sjekker status, versjon, beslutter og habilitet på
  nytt i `godkjennRefusjonskrav` og kan avvise. Da lagres ingen rad i
  `refusjonsvedtak`. Den foreløpige vurderingen har `innstiltAvIdent`,
  `innstiltAvNavn` og `sendtTidspunkt`, som fakturaen trenger som
  `behandletAv`.
- `godkjennRefusjonskrav` og `avslaRefusjonskrav` bruker begge
  `lagreEndeligRefusjonsvedtak`, som returnerer `Boolean`. Fem handlere, blant dem
  `GodkjennRefusjonskrav` og `AvslaRefusjonskrav`, går gjennom
  `handterRefusjonsbeslutning` i `RefusjonsbeslutningHandler.kt`. Den åpner
  transaksjonen, låser saken, kaller `lagre` og publiserer saksloggen.
- Alle beløp er i hele kroner: refusjonsvedtaket,
  bestillingen og VALP (`OpprettFaktura.belop: Int`).
- `KontoregisterClient.hentKontonummer(virksomhetsnummer)` slår opp
  kontonummeret i SOKOS Kontoregister og gir `null` når det mangler. Klienten
  er registrert i dev og i `LocalApplication`, ikke i prod.
  `RefusjonDb.kt` har en TODO om å hente kontonummeret til visning.
- `SkrivSaksloggForOebsBestillingStatus` gir `transientError` for
  `ANNULLERING_SENDT`, `ANNULLERT` og `OPPGJORT`, fordi saksloggen for dem ikke
  var bestemt (`oebs_status_til_saksgang.md`, *6*). Når vi gjør opp bestillingen,
  melder VALP `OPPGJORT`, og eventen ville blitt prøvd på nytt for alltid.
- `OebsFakturaStatusMottatt` har bare en noop-handler.
- `EventManager` prøver en event på nytt etter ett minutt når en handler gir
  `transientError`, og logger `log.error` hver gang.
- OeBS kvitterer i faste intervaller på 10 minutter. Det er målt i T1
  (`test_oebs_integrasjon_dev.md`, *Runde 1*), ikke i prod.
- `LokalOebs` svarer `FULLT_BETALT` på en faktura, men melder ikke `OPPGJORT` på
  bestillingen når fakturaen har `gjorOppBestilling = true`.
- `VedtakLagret` (`vedtak_lagret_event.md`) løste samme problem for vedtak:
  handlerne kjører bare når vedtaket faktisk er lagret.

### Hva VALP gjør med fakturaen

Lest i `navikt/mulighetsrommet`, commit `427bdafa` (2026-12-23).

- `TiltaksokonomiService.opprettFaktura` godtar fakturaen bare når bestillingen
  er `AKTIV`, og bare når ingen tidligere faktura på bestillingen venter på
  kvittering. Ellers kaster `BestillingMeldingHandler`, og VALP sin consumer
  prøver meldingen på nytt. Det holder igjen partisjonen hos VALP.
- Samme fakturanummer på nytt gir ok uten endring.
- `gjorOppBestilling = true` sendes til OeBS som `erSisteFaktura`. VALP setter
  bestillingen til `OPPGJORT` og publiserer bestillingsstatusen. Det kommer ingen
  egen oppgjørsfaktura, slik det gjør for `GJOR_OPP_BESTILLING`.
- `BBan` har nå `referanse: Betalingsreferanse` i stedet for `kid: Kid?`
  (mulighetsrommet#8527). `Betalingsreferanse` er `KidNummer(kid)` eller
  `MeldingTilMottaker(melding)`. `OkonomiBestillingMeldingCompat` oversetter
  fortsatt det gamle formatet, med en TODO om å fjerne det.
- `MeldingTilMottaker` blir `meldingTilLeverandor` hos OeBS, og skal beskrive
  hva innbetalingen gjelder. `beskrivelse` blir med til OeBS for feilsøking.
  VALP bygger selv teksten slik:

  ```text
  Tiltakstype: <navn>
  Periode: <dd.MM.yyyy - dd.MM.yyyy>
  Tilsagnsnummer: <bestillingsnummer>
  ```

- Fakturaen fordeles på bestillingens månedslinjer etter periode, så perioden
  må ligge innenfor bestillingens måneder (`sette_av_penger_oebs_vedtak.md`,
  *Hva perioden brukes til i tiltaksøkonomi*).

## Skisser

Kortet har ingen Figma-lenke. Endringen er bare i backend.

## Beslutninger

Kortet har ingen kommentarer, sjekklister eller vedlegg (sjekket 2026-12-23).
Beslutningene står i beskrivelsen.

| Kilde | Beslutning |
|-------|------------|
| Kort 679, beskrivelsen | Godkjent refusjon gir en faktura til OeBS mot bestillingen fra kort 650, med beløpet som er godkjent. Avslag gir ingen faktura. |
| Kort 679, beskrivelsen | Bestillingen gjøres opp samtidig, også når beløpet er lavere enn bestilt. Ingen penger skal stå igjen som reservert. Det skjer i én melding med `gjorOppBestilling`. |
| Kort 679, beskrivelsen, og OeBS (Kjersti), 2026-10-28 | Fakturaen kan komme året etter bestillingen. OeBS godtar faktura mot fjorårets `tilsagnsAar` så lenge perioden overlapper bestillingens. |
| Kort 500 og OEBS-2283 | Fakturanummeret er `<bestillingsnummer>-<løpenr per bestilling>`, maks 50 tegn. |
| Kort 512, kommentar 2026-10-13 | Refusjonen kan ikke overstige det som er reservert. API-et sjekker det, og `godkjenn_refusjonskrav_redusert.md` kontrollerer korrigert beløp mot tilskuddet. |
| Kort 724, avklart 2026-12-03 (Ken og Sondre) | Vi bygger ingen egen feilhåndtering mot OeBS, og vi flagger eller låser ikke saken. OeBS retter feilen og sender ny kvittering. `FEILET` gir alert i Slack. |
| Kort 724, kommentar 2026-11-23 | Etterlevelse krever to-partssignering med BDM også ved utbetaling. Fakturaen har derfor både `behandletAv` og `besluttetAv`. |
| Kort 760, 2026-12-09 (Hanna og Ida) | Refusjonskravet avslås ikke fordi sluttrapporten mangler. Kommer den ikke innen fristen, annulleres tilsagnet. |
| `test_oebs_integrasjon_dev.md`, *Kontraktsavvik* | Speilingen av `OebsBestillingMelding` og kontrakttesten oppdateres før faktura kobles til saksgangen. |
| Ken, review 2026-12-23 | Er bestillingen ikke `AKTIV`, gir handleren `transientError`, som logges som feil. Det går som regel lang tid mellom godkjent søknad og godkjent refusjonskrav, så treghet i OeBS er ikke et reelt scenario. Ingen terskel og ingen endring i `EventManager`. |
| Ken, review 2026-12-23 | Oppgjør ved avslag tas i et eget eller eksisterende Trello-kort, ikke her. |
| Ken, review 2026-12-23 | Mangler kontonummeret, holder det at handleren gir `transientError` og logger. Varsling vurderes når løsningen er i drift. |
| Ken, review 2026-12-23 | Meldingen til mottaker er kort, som hos VALP, og har tilsagnsnummeret. Arbeidsgiver kjenner igjen saksnummeret i det. |
| Ken, review 2026-12-23 | Fakturastatus vises i saksloggen i dette kortet. |
| Ken, review 2026-12-23 | nav-pilot skriver `FakturerRefusjonIOebs`. Ken går nøye gjennom den på PR-en. |
| Ken (minne) | Eventer har nok data til at handlerne ikke leser projeksjoner. Saksloggen skrives via `SakOppdatert`. Identer og orgnr logges bare i teamLog. |

### Valg i spec-en

Disse er ikke avklart i kortet. De er valgt her og kan endres ved review.
Punkter merket (Ken) er avklart 2026-12-23:

- **Ny event `RefusjonsvedtakLagret`, ikke handler på `RefusjonskravGodkjent`.**
  `GodkjennRefusjonskrav` kan avvise beslutningen. En faktura-handler på
  `RefusjonskravGodkjent` måtte da slå opp om vedtaket ble lagret og vente med
  `transientError`, som kort 768 fjernet for vedtak. Den nye eventen bærer også
  innstillingen (`innstiltAvIdent`, `innstiltTidspunkt`), slik at fakturaen ikke
  leser den foreløpige vurderingen. Å utvide `RefusjonskravGodkjent` med
  innstillingen ble forkastet: API-et ville da lagt inn data som handleren
  sjekker på nytt.
- **Er bestillingen ikke `AKTIV`, gir handleren `transientError`** (Ken). Den leser
  siste status i `oebs_bestilling_status` via `OebsKlient`. Eventen prøves på nytt
  hvert minutt og logges som feil til statusen er `AKTIV`. OeBS kvitterer normalt
  lenge før refusjonskravet er godkjent, så en bestilling som ikke er `AKTIV` da,
  er et avvik vi vil se i loggen. Uten sjekken ville VALP avvist fakturaen og
  prøvd på nytt i sin consumer, som holder igjen partisjonen deres. Å stole på
  rekkefølgen i topicen ble forkastet: VALP setter `AKTIV` først når OeBS har
  kvittert.
- **Kontonummeret hentes fra Kontoregister når fakturaen lages.** Det er
  kontonummeret arbeidsgiver har registrert da utbetalingen skjer. Kallet går
  før transaksjonen. Det lagres ikke i `sak_faktura`. Meldingen med
  kontonummeret ligger i `oebs_outbox` og `oebs_sendt_melding`, som er
  revisjonssporet. Å ta et øyeblikksbilde ved godkjenning ble forkastet: da
  må `RefusjonBeslutterApi` kalle Kontoregister, og et kontonummer som rettes
  etter godkjenning, ville ikke blitt brukt.
- **Mangler kontonummeret, gir handleren `transientError`** (Ken). Orgnr logges i
  teamLog, og `EventManager` logger feilen uten identifikatorer. Eventen prøves på
  nytt til arbeidsgiver har registrert kontonummer.
- **Egen tabell `sak_faktura`**, som `sak_bestilling`. Den knytter
  refusjonsvedtaket til fakturanummeret, med beløp og periode.
  `refusjonsvedtak_id` er unik, så ett vedtak gir én faktura.
  Fremmednøklene har `ON DELETE CASCADE`, så `AggregateRetention` kan slette
  søknaden etter 10 år.
- **Beløpet er `godkjentBelop` i hele kroner, uten omregning.** Handleren krever at
  beløpet er høyst `sak_bestilling.belop`. Det er sjekket i API-et fra før.
  Brudd gir `unrecoverableError`, fordi en ny kjøring gir samme svar.
- **Perioden er tiltaksperioden** fra `sak_bestilling`, med eksklusiv slutt.
  Den ligger da innenfor bestillingens måneder, også når fakturaen kommer året
  etter.
- **`behandletAv` er saksbehandler som innstilte, `besluttetAv` er beslutter.**
  Samme topartskontroll som på bestillingen.
- **`MeldingTilMottaker` med VALP sitt format** (Ken). Teksten er
  `Tiltakstype: Ekspertbistand`, perioden og tilsagnsnummeret, uten
  personopplysninger. Vi har ikke KID.
- **Saksloggen for fakturaen skrives når VALP melder status**, ikke når fakturaen
  legges i outboxen. Bestillingen fungerer slik i dag
  (`oebs_status_til_saksgang.md`, *6*). VALP melder `SENDT` når de har tatt imot
  fakturaen, så ellers ville saksloggen fått to notater om det samme.
  `FakturerRefusjonIOebs` publiserer derfor ikke `SakOppdatert`.
- **Alle fem fakturastatusene får notat**, ikke bare `FULLT_BETALT` og `FEILET`.
  Har OeBS rettet en feil, kan `IKKE_BETALT` være det første tegnet på det.
  Tekstene står i *2* under *Tilnærming*.
- **Registreres bare utenfor prod.** `KontoregisterClient` finnes ikke i prod.
  `GodkjennRefusjonskrav` er registrert i alle miljøer, men API-et som publiserer
  `RefusjonskravGodkjent`, er stengt i prod. Handleren må registreres i prod før
  det åpnes. Ellers blir `RefusjonsvedtakLagret` liggende i køen uten handler og
  prøves på nytt.

## Avgrensning

Ikke i dette arbeidet:

- Oppgjør av bestillingen ved avslag på refusjon. Avslag gir ingen faktura
  (kort 679) og ingen utbetaling (kort 750). Foreslått lagt til kort 753,
  «Avslutte saken etter utbetaling eller avslag på refusjonskravet»
  (<https://trello.com/c/QaGL2k56>). En bestilling som er `OPPGJORT`, tar ikke
  imot faktura. Blir avslaget omgjort etter klage, trengs da en ny bestilling.
  Det taler for å gjøre opp når klagefristen er ute eller saken avsluttes, ikke
  når avslaget fattes.
- Frigjøring av beløpet når refusjonskravet eller sluttrapporten ikke kommer
  innen fristen (kort 760).
- Feilhåndtering og ny sending når bestillingen eller fakturaen feiler. Det skal
  ikke bygges (kort 724). `TiltaksokonomiConsumer` setter
  `trenger_manuell_oppfolging` som i dag.
- Visning av fakturastatus andre steder enn i saksloggen.
- Varsel til saksbehandler eller arbeidsgiver når kontonummeret mangler.
- Varsel til arbeidsgiver om utbetaling (kort 752) og avslutning av saken
  (kort 753).
- Visning av kontonummeret i saksbehandling (TODO i `RefusjonDb.kt`).
- Flere bestillinger per sak, for eksempel ved omgjøring. Handleren krever én.
- Utbetaling til utenlandsk konto (`IBan`). Kontoregister gir bare norsk
  kontonummer.
- Annullering og sakslogg for `ANNULLERING_SENDT` og `ANNULLERT`. De gir fortsatt
  `transientError`.

## Tilnærming

```
RefusjonskravGodkjent ──> GodkjennRefusjonskrav
                           └─ i én transaksjon, når vedtaket ble lagret:
                                ├─ INSERT refusjonsvedtak, UPDATE refusjonskrav
                                ├─ publishEventQueue(SakOppdatert, BESLUTTER)
                                └─ publishEventQueue(RefusjonsvedtakLagret)   (ny)

RefusjonsvedtakLagret ──> FakturerRefusjonIOebs (ny)
                           ├─ guard satt / sak_faktura finnes ────────────── success
                           ├─ utfall AVSLAA ──────────────────────────────── success, ingen faktura
                           ├─ ikke én sak_bestilling / beløp ugyldig ──────── unrecoverableError
                           ├─ bestilling ikke AKTIV (null, SENDT, FEILET) ─── transientError
                           ├─ bestilling ANNULLERT, OPPGJORT o.l. ─────────── unrecoverableError
                           ├─ Kontoregister: mangler eller feiler ─────────── transientError
                           └─ i én transaksjon, saken låst:
                                ├─ OebsKlient.opprettFaktura(bestillingsnummer)
                                │     └─ nesteFakturanummer + oebs_outbox (FAKTURA, gjorOppBestilling = true)
                                └─ INSERT sak_faktura

oebs_outbox ──> fager.ekspertbistand.bestillinger-v1 ──> VALP ──> OeBS
VALP ──> faktura-status   ──> OebsFakturaStatusMottatt   ──> SkrivSaksloggForOebsFakturaStatus (ny)
VALP ──> bestilling-status (OPPGJORT) ──> OebsBestillingStatusMottatt ──> SkrivSaksloggForOebsBestillingStatus
```

Implementeres i tre commits etter spec-commiten: kontrakten (*1*), saksloggen
(*2*), så eventen og fakturaen (*3* til *6*).

### 1. Kontrakt mot VALP

`OpprettFaktura` i `OebsBestillingMelding.kt` speiler VALP sin `BBan`. I dag
har den `kid: Kid?`:

```kotlin
@Serializable
sealed class Betalingsreferanse {
    @Serializable
    @SerialName("KidNummer")
    data class KidNummer(val kid: Kid) : Betalingsreferanse()

    @Serializable
    @SerialName("MeldingTilMottaker")
    data class MeldingTilMottaker(val melding: String) : Betalingsreferanse()
}

@Serializable
@SerialName("BBAN")
data class BBan(
    val kontonummer: Kontonummer,
    val referanse: Betalingsreferanse,
) : Betalingsinformasjon()
```

Diskriminatoren følger samme oppsett som resten av speilingen.
`OebsBestillingMeldingContractTest` oppdateres med begge variantene, og
`test_oebs_integrasjon_dev.md` får avviket markert som løst. Ingen kode lager
`FAKTURA` i dag, så outboxen har ingen upubliserte rader i gammelt format fra
appen. Rader lagt inn for hånd i dev-testen oversettes av VALP sin compat så
lenge den finnes.

### 2. Sakslogg for oppgjort bestilling og fakturastatus

`saksloggNotat` gir «Bestilling i OeBS gjort opp: <bestillingsnummer>» for
`OPPGJORT`. KDoc og `oebs_status_til_saksgang.md` oppdateres.

`SkrivSaksloggForOebsFakturaStatus` lytter på `OebsFakturaStatusMottatt` og
erstatter noop-handleren. Den er bygget som `SkrivSaksloggForOebsBestillingStatus`:
rolle `SYSTEM`, tidspunktet fra `statusSistOppdatert`, og guard og `SakOppdatert`
i samme transaksjon.

| Status | Notat |
|--------|-------|
| `SENDT` | «Utbetaling til OeBS sendt: <fakturanummer>» |
| `IKKE_BETALT` | «Utbetaling til OeBS opprettet: <fakturanummer>» |
| `DELVIS_BETALT` | «Utbetaling delvis sendt til banken: <fakturanummer>» |
| `FULLT_BETALT` | «Utbetaling sendt til banken: <fakturanummer>» |
| `FEILET` | «Utbetaling til OeBS feilet: <fakturanummer>. <feilmelding> (<feilkode>)» |

Feilmelding og feilkode er med når vi har dem, som for bestillingen.
`FULLT_BETALT` betyr at hele beløpet er sendt til banken, ikke at pengene er på
konto hos arbeidsgiver. `when` på statusen er uttømmende uten `else`.

### 3. `RefusjonsvedtakLagret`

```kotlin
@Serializable
@SerialName("refusjonsvedtakLagret")
data class RefusjonsvedtakLagret(
    val refusjonsvedtakId: Long,
    val refusjonskravId: String,
    val sakId: String,
    val soknadId: String,
    val utfall: RefusjonsutfallDomain,
    val godkjentBelop: Int,
    val innstiltAvIdent: String,
    val innstiltAvNavn: String,
    val innstiltTidspunkt: Instant,
    val fattetAvIdent: String,
    val fattetAvNavn: String,
    val tidspunkt: Instant,
) : EventData {
    override val aggregateRootId: String get() = soknadId
}
```

`lagreEndeligRefusjonsvedtak` returnerer det lagrede vedtaket med vurderingen,
eller `null` når det ikke ble lagret. `godkjennRefusjonskrav` gir det videre.
`avslaRefusjonskrav` returnerer fortsatt `Boolean`.

`GodkjennRefusjonskrav` publiserer `RefusjonsvedtakLagret` i `lagre`, i samme
transaksjon som vedtaket og saksloggen. `publishEventQueue` krever en
`JdbcTransaction`, som `lagre` ikke har i dag. Typen i
`handterRefusjonsbeslutning` endres derfor:

```kotlin
crossinline lagre: JdbcTransaction.(RefusjonsbeslutningIder) -> Boolean,
```

De fire andre handlerne trenger ingen endring.

`init` krever `godkjentBelop > 0`, utfall `GODKJENN` eller
`GODKJENN_REDUSERT` og ikke-tomme identer, som `RefusjonskravGodkjent`.
Navnet er generelt, som `VedtakLagret`. `AvslaRefusjonskrav` publiserer den ikke
i dette kortet. Et senere kort om oppgjør ved avslag kan ta den i bruk med
`AVSLAA` og løse opp `init`-kravene. `FakturerRefusjonIOebs` har derfor en
uttømmende `when` på utfallet uten `else`, der `AVSLAA` gir `success` uten
faktura. Da kan et avslag aldri føre til utbetaling, heller ikke om `init`
endres.

Eventen har Nav-identer og navn, ingen personopplysninger om deltaker.
`TestEventData` og `EventDataAggregateRootIdTest` får eventen.

### 4. `sak_faktura`

`V52__sak_faktura.sql`. Siste migrering på `main` er V51. Tar en annen branch
V52 først, får denne neste ledige nummer.

```sql
SET LOCAL lock_timeout = '3s';

CREATE TABLE sak_faktura
(
    id                  BIGSERIAL PRIMARY KEY,
    sak_id              UUID        NOT NULL REFERENCES sak (sak_id) ON DELETE CASCADE,
    refusjonsvedtak_id  BIGINT      NOT NULL UNIQUE REFERENCES refusjonsvedtak (id) ON DELETE CASCADE,
    bestillingsnummer   TEXT        NOT NULL,
    fakturanummer       TEXT        NOT NULL UNIQUE,
    belop               INTEGER     NOT NULL CHECK (belop > 0),
    periode_fra         DATE        NOT NULL,
    periode_til         DATE        NOT NULL,
    gjor_opp_bestilling BOOLEAN     NOT NULL,
    event_id            BIGINT      NOT NULL,
    opprettet           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_sak_faktura_sak ON sak_faktura (sak_id);
```

`saksbehandling/Faktura.kt` får `SakFakturaTable`, oppslag på
`refusjonsvedtak_id` og lagring.

### 5. `FakturerRefusjonIOebs`

Økonomikritisk. En feil her betaler ut feil beløp, til feil konto eller to
ganger. Ken går nøye gjennom handleren på PR-en.

Samme oppsett som `BestillTilsagnIOebs`: `IdempotencyGuard` med subtask
`faktura`, og `rollback()` og `transientError` ved unntak i transaksjonen.

1. Guard satt eller `sak_faktura` finnes for `refusjonsvedtakId`: `success`.
   Utfallet er `AVSLAA`: `success` uten faktura.
2. Les grunnlaget: bestillingen i `sak_bestilling` for saken og
   `soknad.virksomhetsnummer`. Ikke nøyaktig én bestilling: `unrecoverableError`.
3. Sjekk beløpet: `godkjentBelop <= sak_bestilling.belop`. Ellers
   `unrecoverableError`.
4. Sjekk bestillingsstatus med ny `OebsKlient.bestillingStatus(bestillingsnummer)`:

   | Status | Resultat |
   |--------|----------|
   | `AKTIV` | Fortsett |
   | ingen, `SENDT` | `transientError` |
   | `FEILET` | `transientError`. OeBS retter feilen og sender ny kvittering (kort 724) |
   | `ANNULLERING_SENDT`, `ANNULLERT`, `OPPGJORT` | `unrecoverableError`, manuell oppfølging |

5. Hent kontonummeret med `KontoregisterClient.hentKontonummer(virksomhetsnummer)`
   utenfor transaksjonen. `null` eller unntak: `transientError`. Unntaket må
   fanges i handleren. `EventManager` fanger ikke unntak fra `handle`, så
   event-løkka ville stoppet.
6. I én transaksjon, med saken låst `FOR UPDATE`:
   - sjekk guard og `sak_faktura` på nytt
   - `OebsKlient.opprettFaktura(bestillingsnummer) { fakturanummer -> ... }`
     med feltene under
   - `INSERT sak_faktura`
   - `guard.guard(event, "faktura")`

| Felt | Verdi |
|------|-------|
| `fakturanummer` | fra `nesteFakturanummer`, for eksempel `E-2026/1000000-1-1` |
| `bestillingsnummer` | `sak_bestilling.bestillingsnummer` |
| `betalingsinformasjon` | `BBan(kontonr, MeldingTilMottaker(beskrivelse))` |
| `belop` | `godkjentBelop` |
| `periode` | `[periode_fra, periode_til + 1 dag)` |
| `behandletAv` / `behandletTidspunkt` | `NavAnsatt(innstiltAvIdent)` / `innstiltTidspunkt` |
| `besluttetAv` / `besluttetTidspunkt` | `NavAnsatt(fattetAvIdent)` / `tidspunkt` |
| `gjorOppBestilling` | `true` |
| `beskrivelse` | `Tiltakstype: Ekspertbistand`, `Periode: dd.MM.yyyy - dd.MM.yyyy`, `Tilsagnsnummer: <bestillingsnummer>` på hver sin linje |
| `valuta` | `NOK` |

Logging: `log.info` med `refusjonskravId`, `sakId` og fakturanummeret.
Kontonummer, orgnr og identer bare i teamLog.

Registreres i `configureEventHandlers` med
`basedOnEnvSuspending(prod = {}, other = { ... })`, rett etter
`GodkjennRefusjonskrav` og `AvslaRefusjonskrav`.

### 6. Mock

`LokalOebs.simulertSvar` gir en liste. En faktura med
`gjorOppBestilling = true` gir både `FULLT_BETALT` på fakturaen og `OPPGJORT` på
bestillingen, slik VALP gjør. `LocalApplication` har allerede
`KontoregisterClient` mot mocken.

### 7. Dokumentasjon

- `oebs/README.md`: fakturaen er koblet til saksgangen, «Gjenstår» oppdateres.
- `event/README.md`: de nye handlerne. `event-flow.md` genereres med
  `EventFlowDiagram.kt`.
- `specifications/sak-datamodell.md`: `sak_faktura`.
- `godkjenn_refusjonskrav.md`: `RefusjonsvedtakLagret` og konsumenten.
- KDoc på `RefusjonskravGodkjent`, `RefusjonsvedtakLagret`,
  `OebsBestillingStatusMottatt` og `OebsFakturaStatusMottatt`, og kommentaren om kaskadesletting i
  `AggregateRetention.kt`.

### 8. Tester

`kotlin.test` og `testApplicationWithDatabase`, som `BestillTilsagnIOebsTest`.
`KontoregisterClient` med `MockEngine`, som `KontoregisterApiTest`.

`FakturerRefusjonIOebsTest.kt`:

- godkjent krav med `AKTIV` bestilling gir én `FAKTURA` i `oebs_outbox` med
  feltene i tabellen og én rad i `sak_faktura`
- redusert beløp gir `belop` lik godkjent beløp, og `gjorOppBestilling = true`
- fakturanummeret er `<bestillingsnummer>-1`
- `periode.slutt` er dagen etter `periode_til`
- bestilling uten status, med `SENDT` eller med `FEILET`: `TransientError`, ingen
  outbox-rad. Etter `AKTIV` gir ny kjøring fakturaen
- bestilling `OPPGJORT` eller `ANNULLERT`: `UnrecoverableError`, ingen outbox-rad
- Kontoregister gir 404 eller 500: `TransientError`, ingen outbox-rad
- beløp over bestilt: `UnrecoverableError`
- samme event to ganger gir én outbox-rad, og
  `oebs_faktura_lopenummer.neste_lopenr` er 2

Andre tester:

- `SkrivSaksloggForOebsFakturaStatusTest`: notat for hver status, `FEILET` med og
  uten feilkode, og samme event to ganger gir én `SakOppdatert`.
- `RefusjonBeslutterTest`: `RefusjonsvedtakLagret` publiseres når vedtaket
  lagres, ikke når det avvises og ikke ved avslag.
- `SkrivSaksloggForOebsBestillingStatusTest`: `OPPGJORT` gir notatet, og tas ut av
  testen for statuser som gir `transientError`.
- `OebsBestillingMeldingContractTest`: `BBan` med `MeldingTilMottaker` og
  `KidNummer` gir samme JSON som VALP. Testen bruker `kid = null` i dag.
- `RetentionTest`: sletting av en søknad med `sak_faktura` går gjennom.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `backend/src/main/resources/db/migration/V52__sak_faktura.sql` | Ny |
| `backend/.../oebs/integration/OebsBestillingMelding.kt` | `Betalingsreferanse`, `BBan.referanse` |
| `backend/.../oebs/Oebs.kt` | `bestillingStatus(bestillingsnummer)` |
| `backend/.../event/handlers/SkrivSaksloggForOebsBestillingStatus.kt` | Notat for `OPPGJORT` |
| `backend/.../event/handlers/SkrivSaksloggForOebsFakturaStatus.kt` | Ny |
| `backend/.../event/Events.kt` | `RefusjonsvedtakLagret`, registrering, KDoc |
| `backend/.../event/handlers/GodkjennRefusjonskrav.kt` | Publiserer `RefusjonsvedtakLagret` |
| `backend/.../event/handlers/RefusjonsbeslutningHandler.kt` | `lagre` får `JdbcTransaction` som receiver |
| `backend/.../refusjon/RefusjonBeslutterDb.kt` | `lagreEndeligRefusjonsvedtak` og `godkjennRefusjonskrav` returnerer vedtaket |
| `backend/.../soknad/AggregateRetention.kt` | Kommentar om kaskadesletting |
| `backend/.../saksbehandling/Faktura.kt` | Ny: `SakFakturaTable`, oppslag og lagring |
| `backend/.../event/handlers/FakturerRefusjonIOebs.kt` | Ny |
| `backend/.../oebs/README.md`, `event/README.md`, `event-flow.md` | Oppdatert / generert |
| `backend/src/test/.../mocks/LokalOebs.kt` | `OPPGJORT` ved `gjorOppBestilling` |
| `backend/src/test/.../event/handlers/FakturerRefusjonIOebsTest.kt` | Ny |
| `backend/src/test/.../event/handlers/SkrivSaksloggForOebsFakturaStatusTest.kt` | Ny |
| `backend/src/test/.../refusjon/RefusjonBeslutterTest.kt` | Ny event |
| `backend/src/test/.../event/handlers/SkrivSaksloggForOebsBestillingStatusTest.kt` | `OPPGJORT` |
| `backend/src/test/.../oebs/OebsBestillingMeldingContractTest.kt` | Ny `BBan` |
| `backend/src/test/.../event/TestEventData.kt`, `EventDataAggregateRootIdTest.kt` | Ny event |
| `backend/src/test/.../soknad/RetentionTest.kt` | `sak_faktura` |
| `specifications/sak-datamodell.md`, `godkjenn_refusjonskrav.md`, `oebs_status_til_saksgang.md`, `test_oebs_integrasjon_dev.md` | Oppdatert |

## Kanttilfeller og feilmodus

- **Dobbel utbetaling.** Guarden, `sak_faktura.refusjonsvedtak_id UNIQUE` og
  sjekken i transaksjonen med saken låst hindrer to fakturaer for samme vedtak.
  `refusjonsvedtak.refusjonskrav_id` er unik, så et krav gir ett vedtak. Sender
  outbox-polleren samme melding to ganger, svarer VALP ok uten ny faktura.
- **Handleren krasjer etter `opprettFaktura`.** Transaksjonen ruller tilbake.
  Løpenummeret, outbox-raden og `sak_faktura` forsvinner sammen, og neste
  kjøring bruker samme fakturanummer.
- **Bestillingen er ikke kvittert.** Handleren gir `transientError`, og en feil
  logges hvert minutt til kvitteringen kommer. Det ventes ikke i prod. I dev kan
  det vare i opptil 10 minutter når refusjonen godkjennes rett etter vedtaket.
- **Bestillingen feilet.** `TiltaksokonomiConsumer` har allerede logget feilen.
  Handleren gir `transientError` til OeBS har rettet den og ny kvittering gir
  `AKTIV`. Vi sender ikke bestillingen på nytt (kort 724).
- **Arbeidsgiver har ikke kontonummer.** Handleren gir `transientError`, som
  logges hvert minutt til kontonummeret er registrert. Ingen får beskjed utenom
  loggen.
- **Meldingen til mottaker er for lang.** Vi vet ikke om OeBS eller banken har en
  lengdegrense. VALP bruker samme format. Sjekkes i testen mot T1 (kort 756,
  <https://trello.com/c/yTcjjKf4>).
- **Kontonummeret endres mellom godkjenning og faktura.** Fakturaen får
  kontonummeret som gjelder når den lages.
- **Fakturaen kommer neste år.** Perioden er tiltaksperioden, som overlapper
  bestillingen. Bekreftet av OeBS 2026-10-28.
- **Beløpet er lavere enn bestilt.** `gjorOppBestilling = true` frigjør resten.
  VALP melder `OPPGJORT`, og saksloggen viser det.
- **Fakturaen feiler i OeBS.** `TiltaksokonomiConsumer` setter
  `trenger_manuell_oppfolging`, og `FEILET` gir alert i Slack. OeBS retter feilen
  og sender ny kvittering, som nullstiller flagget. Vi lager ikke en ny faktura
  (kort 724).
- **Status `OPPGJORT` kommer før fakturastatusen.** Ingen avhengighet mellom
  dem. Begge skrives uavhengig.
- **Refusjonskravet godkjennes på en Arena-sak.** Kan ikke skje: refusjon
  krever kilde `EKSPERTBISTAND`, og Arena-saker har ikke `sak_bestilling`.
  Skulle det skje, gir handleren `unrecoverableError`.
- **Retensjon.** `sak_faktura` slettes med saken. OeBS-radene for fakturaen har
  bestillingsnummeret som prefiks og slettes med bestillingen, men bare når alle
  meldingene er publisert.
- **Prod.** Ingen endring i oppførsel. Migreringen kjører, men
  `RefusjonskravGodkjent` oppstår ikke, og handleren er ikke registrert.
- **Personopplysninger.** Fakturaen har orgnr, kontonummer og Nav-identer, ikke
  fnr eller deltakers navn. Kontonummeret til et enkeltpersonforetak kan være
  en personopplysning, så det logges bare i teamLog. Beskrivelsen har ingen
  personopplysninger.

## Åpne spørsmål

Ingen. Ken avklarte dem 2026-12-23, se *Beslutninger*.

## Rød og grønn sone

🟢 Gjør · høy risiko: `FakturerRefusjonIOebs`, kontrakten mot VALP,
`RefusjonsvedtakLagret`, `sak_faktura`-migreringen og saksloggen. Ken har bestemt at nav-pilot skriver `FakturerRefusjonIOebs`.

🟢 Gjør: mock, dokumentasjon og tester.

🔴 Rød sone: ingen for denne oppgaven.

Krever menneskelig review før merge.

## Ferdig når

- [ ] Godkjent refusjonskrav gir én `FAKTURA` i `oebs_outbox` og én rad i `sak_faktura`, i samme transaksjon, idempotent
- [ ] Fakturaen har godkjent beløp i hele kroner, tiltaksperioden med eksklusiv slutt og `gjorOppBestilling = true`
- [ ] Avvist godkjenning og avslag gir ingen `RefusjonsvedtakLagret` og ingen faktura
- [ ] Er bestillingen ikke `AKTIV`, lages ingen faktura. Den lages når statusen blir `AKTIV`
- [ ] Manglende kontonummer gir `transientError`, og fakturaen lages når det er registrert
- [ ] `BBan` følger VALP sin kontrakt med `Betalingsreferanse`, og kontrakttesten er grønn
- [ ] Saksloggen viser status på fakturaen, også `FULLT_BETALT` og `FEILET`, og «Bestilling i OeBS gjort opp»
- [ ] Kontonummer, orgnr og identer logges ikke utenfor teamLog
- [ ] Lokalt gir godkjenning en `PUBLISHED` faktura, `FULLT_BETALT` på fakturaen og `OPPGJORT` på bestillingen fra `LokalOebs`
- [ ] `oebs/README.md`, `sak-datamodell.md`, `event/README.md`, `event-flow.md` og de berørte specene er oppdatert
- [ ] `mvn -B package` er grønn
