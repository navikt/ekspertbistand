# Hendelse når tiltaksgjennomføringen er avsluttet

Trello: https://trello.com/c/NX6zvUtS/759-hendelse-når-tiltaksgjennomføringen-er-avsluttet-sluttdato-passert-eller-sluttrapport-mottatt
Kort-ID: `6b0e9d5ee3809fb903d04cb6`

Henger sammen med:

- Kort 760 (https://trello.com/c/pnmicyKL): oppgave til arbeidsgiver om sluttrapport. Lytter på
  hendelsen.
- Kort 761 (https://trello.com/c/P5Xf7oqT): tiltakshistorikk og saksstatistikk. Lytter på
  hendelsen.
- Kort 715 og [vurdering_sluttrapport.md](vurdering_sluttrapport.md): `SluttrapportBekreftet`.
- Kort 743 og [tiltakshistorikk_deltakelser.md](tiltakshistorikk_deltakelser.md):
  `TiltakshistorikkStatusjobb` setter `AVSLUTTET` ut fra sluttdatoen i dag.
- Kort 741 (avbrudd gir ny sluttdato) og kort 753 (saken avsluttes). Ikke bygd ennå.

## Mål

Flere ting skal skje når tiltaksgjennomføringen er over: arbeidsgiver får oppgave om sluttrapport
(760), og tiltakshistorikken og statistikken får vite at deltakelsen er avsluttet (761). I dag
finnes det ingen hendelse de kan lytte på.

Vi publiserer derfor `TiltaksgjennomforingAvsluttet` én gang per sak, når det første av dette
skjer:

- Sluttdatoen i tiltaksperioden er passert (dato i `Europe/Oslo`).
- Saksbehandler bekrefter sluttrapporten før sluttdatoen er passert.

Hendelsen gir en post i saksloggen. Denne spec-en lager hendelsen og registrerer den med en
noop-handler. Konsumentene kommer i 760 og 761.

## Bakgrunn

- `SluttrapportBekreftet` publiseres av vurderingsendepunktet (`SluttrapportVurderingApi.kt`) når
  sluttrapporten er nyeste innsending og har status `MOTTATT`. Saken må være `INNVILGET`.
- `LagreSluttrapportBekreftet` setter `sluttrapport.status = BEKREFTET` med en betinget `UPDATE`
  (`WHERE status = 'MOTTATT'`). Bare når én rad ble endret, oppdateres `sak.sist_endret` og
  publiseres `SakOppdatert` (`LagreSluttrapportVurdering.kt`). En vurdering som taper et kappløp,
  lagres ikke.
- `BEKREFTET` er en sluttilstand for sluttrapporten. `NY_INNSENDING_KREVES` (717) kan bare settes
  på en sluttrapport med status `MOTTATT`.
- Tiltaksperioden står i `forelopig_vedtak.tiltaksperiode_fra/til`. `vedtak` peker på den godkjente
  versjonen med `forelopig_vedtak_id`, som i `hentInnvilgetBelopKroner` (`saksbehandling/Db.kt`).
  Perioden er inklusiv og innenfor samme kalenderår.
- `tiltakshistorikk_deltakelse` har også perioden, men tabellen eies av integrasjonen og finnes
  bare for saker innvilget etter 743. Den brukes ikke her.
- Saksloggen skrives bare via `SakOppdatert`. Handleren som endrer tilstand, publiserer den selv,
  som `FattVedtak` og `LagreSluttrapportVurdering`.
- Ingen jobb publiserer til EventQueue i dag, men `publishEventQueue` kan kalles i hvilken som helst
  transaksjon og committes sammen med den.
- Det finnes ingen leader election. Alle pods kjører alle jobber, og databasen hindrer dobbeltarbeid.
- Spec-en for 743 forkastet en tidsbasert domain-event fordi den bare hadde én konsument, og sa at
  jobben kan lytte på en slik event når den finnes. Nå har den to konsumenter.

## Beslutninger

| Kilde | Beslutning |
|-------|------------|
| Kort 759 | Bare innvilgede saker med kilde `EKSPERTBISTAND`. |
| Kort 759 | Én hendelse per sak. Jobben kan kjøre flere ganger uten at det gir ny hendelse. |
| Kort 759 | Hendelsen har sak-ID, tiltaksperioden, årsak og tidspunkt, så handlerne ikke leser projeksjoner. |
| Kort 759 | Hendelsen gir en post i saksloggen. |
| Kort 759 | Å avslutte gjennomføringen er noe annet enn å avslutte saken (753). Saken avsluttes etter utbetaling eller avslag. |
| Ken, 2026-12-02 (kort 759) | Hendelsen kommer først når sluttrapporten er bekreftet mottatt (715), ikke når arbeidsgiver sender den inn. |
| Ken, 2026-12-02 (kort 759) | Ny sluttrapport (717) påvirker ikke hendelsen. Saksbehandler ber om ny sluttrapport før den er bekreftet, og da har hendelsen ikke kommet ennå. |
| Memory (event sourcing) | Nye eventfelt bruker domain-typer i `event/domain/` med egne enums. |

### Valg i spec-en

Foreslått av Copilot, godkjent av Ken i review 2026-12-03.

- **Årsaken heter `SLUTTRAPPORT_BEKREFTET`, ikke «sluttrapport mottatt».** Kortet bruker «mottatt»,
  men `SluttrapportMottatt` er eventen for innsending. Navnet `SLUTTRAPPORT_BEKREFTET` skiller dem.
  Den andre verdien er `SLUTTDATO_PASSERT`.
- **Egen tabell gir «én per sak».** `tiltaksgjennomforing_avsluttet` har `sak_id` som primærnøkkel.
  Begge kildene gjør `insertIgnore` og publiserer bare hvis raden ble satt inn, i samme transaksjon.
  Det hindrer duplikater ved kappløp mellom jobben og bekreftelsen, og mellom pods. Tabellen viser
  også hvilke saker som har fått hendelsen, uten å lese `event_log`.
- **Bekreftelsen publiserer fra `LagreSluttrapportBekreftet`.** Når den betingede `UPDATE`-en
  endret én rad, publiseres hendelsen i samme transaksjon. Forkastet: en egen handler på
  `SluttrapportBekreftet`. Den ville vært avhengig av registreringsrekkefølgen og av at
  lagringen lyktes i samme runde. Feiler lagringen og prøves på nytt, kjører den egne handleren
  før bekreftelsen er lagret. Den kan heller ikke se forskjell på en lagret bekreftelse og en som
  tapte et kappløp.
- **«Før sluttdatoen» måles på tidspunktet for bekreftelsen.** `LagreSluttrapportBekreftet`
  publiserer bare hvis datoen for `SluttrapportBekreftet.tidspunkt` i `Europe/Oslo` er til og med
  `tiltaksperiodeTil`. Ellers var sluttdatoen passert først, og jobben publiserer med
  `SLUTTDATO_PASSERT`, også om den ikke har kjørt ennå.
- **Jobben finner saker selv.** `TiltaksgjennomforingAvsluttetJobb` kjører hver time og finner
  saker med kilde `EKSPERTBISTAND`, innvilget vedtak, `tiltaksperiode_til` før i dag og ingen rad i
  `tiltaksgjennomforing_avsluttet`. Én transaksjon per sak. Spørringen tar alle forfalte saker, så
  en jobb som har stått, tar igjen det den har gått glipp av.
- **Sakslogg som `SYSTEM`.** Begge kildene publiserer `SakOppdatert` i samme transaksjon som
  hendelsen, med rollen `SYSTEM`. Notatet er «Tiltaksgjennomføringen er avsluttet: sluttdato
  passert» eller «Tiltaksgjennomføringen er avsluttet: sluttrapport bekreftet». Ved bekreftelse
  kommer posten i tillegg til «Sluttrapport bekreftet», som står på saksbehandleren.
- **Jobben kjører i alle miljøer.** Den er domenelogikk, ikke en integrasjon. Saker med kilde
  `EKSPERTBISTAND` finnes bare utenfor prod, så i prod finner den ingenting før ny saksbehandling
  rulles ut. Forkastet: bare dev, som polleren i 743. Da må noen huske å slå den på i prod.
- **Saker innvilget før utrullingen får hendelsen.** Første kjøring publiserer for alle innvilgede
  saker der sluttdatoen er passert. Det gjelder bare dev og lokalt, og konsumentene er noop til 760
  og 761 er på plass. Handlere som kommer senere, ser ikke hendelser som allerede er ferdigbehandlet.
- **`sluttrapportId` er med når årsaken er bekreftelse.** Feltet er `null` ved `SLUTTDATO_PASSERT`.
  Da kan konsumentene og saksloggen spores tilbake til sluttrapporten.

## Avgrensning

Ikke i denne spec-en:

- Konsumentene: oppgave til arbeidsgiver (760), og status `AVSLUTTET` i tiltakshistorikken og ny rad
  i statistikken (761). `TiltakshistorikkStatusjobb` er uendret, og setter fortsatt `AVSLUTTET`
  dagen etter sluttdatoen.
- Å avslutte saken (753). `Saksstatus` endres ikke.
- Avbrudd og ny sluttdato (741). Se *Kanttilfeller*.
- Visning i saksbehandlingsløsningen utover saksloggen.

## Tilnærming

```
SluttrapportBekreftet
  └─ LagreSluttrapportBekreftet ─ (BEKREFTET lagret, dato ≤ sluttdato)
       └─> tiltaksgjennomforing_avsluttet + TiltaksgjennomforingAvsluttet + SakOppdatert
TiltaksgjennomforingAvsluttetJobb (hver time, sluttdato passert)
  └─> tiltaksgjennomforing_avsluttet + TiltaksgjennomforingAvsluttet + SakOppdatert
TiltaksgjennomforingAvsluttet ─> noop (760 og 761 bytter den ut)
```

### 1. Hendelsen

`event/domain/TiltaksgjennomforingDomain.kt`:

```kotlin
@Serializable
enum class TiltaksgjennomforingAvsluttetArsakDomain { SLUTTDATO_PASSERT, SLUTTRAPPORT_BEKREFTET }
```

`event/Events.kt`:

```kotlin
@Serializable
@SerialName("tiltaksgjennomforingAvsluttet")
data class TiltaksgjennomforingAvsluttet(
    val sakId: String,
    val soknadId: String,
    val tiltaksperiodeFra: LocalDate,
    val tiltaksperiodeTil: LocalDate,      // inklusiv
    val arsak: TiltaksgjennomforingAvsluttetArsakDomain,
    val sluttrapportId: String?,           // satt når arsak er SLUTTRAPPORT_BEKREFTET
    val tidspunkt: Instant,
) : EventData {
    init {
        require((arsak == SLUTTRAPPORT_BEKREFTET) == (sluttrapportId != null))
    }
    override val aggregateRootId: String get() = soknadId
}
```

Ingen personopplysninger. KDoc-en sier hvem som publiserer, at den kommer én gang per sak, og at
den ikke betyr at saken er avsluttet.

### 2. Tabell og migrering

`V47__tiltaksgjennomforing_avsluttet.sql`:

```sql
CREATE TABLE tiltaksgjennomforing_avsluttet
(
    sak_id    UUID        PRIMARY KEY REFERENCES sak (sak_id) ON DELETE CASCADE,
    arsak     TEXT        NOT NULL,
    tidspunkt TIMESTAMPTZ NOT NULL
);
```

`ON DELETE CASCADE` gjør at `AggregateRetention` rydder raden når saken slettes.

### 3. Felles funksjon

`tiltaksgjennomforing/Db.kt` (ny pakke):

- `TiltaksgjennomforingAvsluttetTable`.
- `hentInnvilgetTiltaksperiode(sakId): Tiltaksperiode?`: `vedtak` join `forelopig_vedtak`, bare
  utfall `INNVILGET` og kilde `EKSPERTBISTAND`.
- `finnSakerMedPassertSluttdato(idag)`: sak-ID, søknad-ID og periode for saker uten rad i tabellen.

`tiltaksgjennomforing/AvsluttTiltaksgjennomforing.kt` (egen fil, så event-flow-diagrammet viser
kilden med navn):

- `JdbcTransaction.avsluttTiltaksgjennomforing(sak, periode, arsak, sluttrapportId, tidspunkt):
  Boolean`: `insertIgnore` i tabellen. Ble raden satt inn, publiseres
  `TiltaksgjennomforingAvsluttet` og `SakOppdatert`, og funksjonen returnerer `true`. Begge kildene
  bruker den, så hendelsen og saksloggposten alltid kommer sammen.

Dato i `Europe/Oslo` hentes med `idag(clock)` fra `tiltakshistorikk/Status.kt`. Funksjonen flyttes
til `infrastruktur/`, siden to pakker bruker den.

### 4. Bekreftet sluttrapport

`LagreSluttrapportBekreftet` får et steg etter lagringen. Når `oppdatert == 1`:

1. Hent perioden med `hentInnvilgetTiltaksperiode`. Mangler den, kast. Vurderingsendepunktet tar
   bare imot saker med kilde `EKSPERTBISTAND` og status `INNVILGET`, og statusen skrives i samme
   transaksjon som vedtaket, som krever periode ved innvilgelse. Uten periode er dataene i ustand.
   Vurderingen rulles da tilbake og prøves på nytt, i stedet for å bli lagret uten hendelsen (Ken i
   PR-review 2026-12-05).
2. Er datoen for `tidspunkt` etter `tiltaksperiodeTil`, hopp over. Jobben tar saken.
3. Ellers `avsluttTiltaksgjennomforing(..., SLUTTRAPPORT_BEKREFTET, sluttrapportId, tidspunkt)`.

Alt skjer i samme transaksjon som lagringen og idempotensvakten. `LagreSluttrapportNyInnsendingKrevd`
er uendret. Den felles funksjonen `lagreSluttrapportVurdering` får en parameter for steget etter
lagringen, slik at bare bekreftelsen bruker det.

### 5. Jobben

`tiltaksgjennomforing/TiltaksgjennomforingAvsluttetJobb.kt`:

- `class TiltaksgjennomforingAvsluttetJobb(database, clock)` med `kjor(): Int`.
- Finner saker med `finnSakerMedPassertSluttdato(idag(clock))`. For hver sak, i egen transaksjon:
  `avsluttTiltaksgjennomforing(..., SLUTTDATO_PASSERT, null, clock.now())`.
- Feil på én sak logges med `sakId` og stopper ikke de andre.
- Logger antall publiserte per kjøring.
- `Application.startTiltaksgjennomforingAvsluttetJobb(parentContext)` kjører hver time med samme
  løkke som `startTiltakshistorikk` (`rethrowIfCancellation`). Startes i alle miljøer.

### 6. Registrering og dokumentasjon

- `configureEventHandlers`: noop-handler `TiltaksgjennomforingAvsluttetNoop` til 760 og 761 kommer.
- KDoc for `SluttrapportBekreftet` og `LagreSluttrapportBekreftet` nevner at bekreftelsen kan gi
  `TiltaksgjennomforingAvsluttet`.
- `TestEventData.allEventSamples` og `EventDataAggregateRootIdTest` får eksempel og forventning.
- `event-flow.md` genereres på nytt. Jobben vises som kilde.
- `tiltakshistorikk/README.md`: sjekklisten for sluttilstander peker på hendelsen, og sier at 761
  bytter sluttdatologikken i statusjobben med den.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `event/domain/TiltaksgjennomforingDomain.kt` (ny) | Årsak-enum |
| `event/Events.kt` | Ny event, noop-registrering, KDoc |
| `tiltaksgjennomforing/Db.kt` (ny) | Tabellen, periodeoppslag, utvalg |
| `tiltaksgjennomforing/AvsluttTiltaksgjennomforing.kt` (ny) | `avsluttTiltaksgjennomforing` |
| `tiltaksgjennomforing/TiltaksgjennomforingAvsluttetJobb.kt` (ny) | Jobben og oppstart |
| `event/handlers/LagreSluttrapportVurdering.kt` | Publisering ved bekreftelse |
| `infrastruktur/` og `tiltakshistorikk/Status.kt` | `idag(clock)` flyttes |
| `Application.kt` | Start jobben |
| `resources/db/migration/V47__tiltaksgjennomforing_avsluttet.sql` (ny) | Tabellen |
| `tiltakshistorikk/README.md` | Peker på hendelsen |
| `event/event-flow.md` | Generert |
| `TiltaksgjennomforingAvsluttetJobbTest.kt` (ny), `LagreSluttrapportVurderingTest.kt`, `TestEventData.kt`, `EventDataAggregateRootIdTest.kt` | Tester |

## Kanttilfeller og feilmodus

- **Jobben og bekreftelsen samtidig**: primærnøkkelen slipper bare én gjennom. Den andre
  publiserer ingenting.
- **Flere pods**: samme mekanisme. To pods kan finne samme sak, men bare én setter inn raden.
- **Bekreftet på sluttdatoen**: datoen er til og med sluttdatoen, så årsaken blir
  `SLUTTRAPPORT_BEKREFTET`.
- **Bekreftet etter sluttdatoen, før jobben har kjørt**: bekreftelsen publiserer ikke. Jobben
  publiserer `SLUTTDATO_PASSERT` innen en time.
- **Bekreftet etter at hendelsen er publisert**: raden finnes, ingenting skjer.
- **Ny sluttrapport kreves (717)**: gir ingen hendelse. Bekreftes en senere innsending før
  sluttdatoen, kommer hendelsen da.
- **Sluttrapport sendt inn, men ikke bekreftet ved sluttdatoen**: jobben publiserer
  `SLUTTDATO_PASSERT`. Om arbeidsgiver da skal få oppgave, avgjøres i 760.
- **Samme `SluttrapportBekreftet` behandlet på nytt**: idempotensvakten og den betingede `UPDATE`-en
  stopper det før hendelsen.
- **Sluttdato passert ved vedtak**: jobben publiserer ved neste kjøring.
- **Avslag og Arena-saker**: ingen hendelse. Utvalget krever innvilget vedtak og kilde
  `EKSPERTBISTAND`.
- **Bekreftet sluttrapport uten innvilget periode**: skal ikke kunne skje. Handleren kaster, og
  `EventManager` logger `error` og prøver på nytt til dataene er rettet. Sluttrapporten forblir
  `MOTTATT`.
- **Avbrudd (741)**: når sluttdatoen kan endres, må jobben lese den nye. Hendelsen kan da ha kommet
  med den gamle perioden ved bekreftelse. 741 må ta stilling til om hendelsen skal kunne komme på
  nytt med ny periode.
- **Saken avsluttes (753)**: refusjon krever bekreftet sluttrapport, så hendelsen har kommet før
  saken kan avsluttes.
- **Jobben feiler**: neste kjøring tar saken. Hendelsen kommer senere, men ikke flere ganger.
- **Overgang rett etter midnatt**: hendelsen kommer innen en time etter midnatt norsk tid.
- **Sletting etter 10 år**: raden slettes med saken.

## Åpne spørsmål

Ingen. Kort 760 sa at hendelsen kommer når sluttrapporten er *sendt inn*. Ken ba 2026-12-03 om at
kortet oppdateres til *bekreftet mottatt*, og det er gjort. Om arbeidsgiver skal få oppgave når
sluttrapporten er sendt inn, men ikke bekreftet ved sluttdato, står som åpent spørsmål på 760.

## 🔴 Rød sone

Når gjennomføringen regnes som avsluttet. Kjernelogikk som oppgaver, tiltakshistorikk og
statistikk bygger på.

- [ ] Utvalget i jobben: kilde, innvilget vedtak, sluttdato før i dag i `Europe/Oslo`.
- [ ] Datosjekken ved bekreftelse: til og med sluttdatoen.
- [ ] «Én per sak»: `insertIgnore` og publisering i samme transaksjon.

## Ferdig når

- [ ] Jobben publiserer `TiltaksgjennomforingAvsluttet` med `SLUTTDATO_PASSERT` dagen etter
      sluttdatoen, med riktig periode og en post i saksloggen.
- [ ] Bekreftet sluttrapport til og med sluttdatoen publiserer med `SLUTTRAPPORT_BEKREFTET` og
      `sluttrapportId`, i samme transaksjon som bekreftelsen.
- [ ] Bekreftet sluttrapport etter sluttdatoen publiserer ikke. Jobben gjør det.
- [ ] Hendelsen kommer én gang per sak: jobben to ganger, jobben etter bekreftelse og bekreftelse
      etter jobben gir én hendelse og én saksloggpost.
- [ ] Ny innsending kreves, avslag og Arena-saker gir ingen hendelse.
- [ ] Noop-handler er registrert, `EventHandlerDekningTest` og `EventDataAggregateRootIdTest`
      passerer, og `event-flow.md` er generert.
- [ ] Testet i dev: en sak med passert sluttdato og en sak med bekreftet sluttrapport får hver sin
      post i saksloggen.
