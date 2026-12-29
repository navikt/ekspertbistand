# Tiltakshistorikk

Ekspertbistand sender innvilgede deltakelser til tiltakshistorikken hos Team Valp
(`team-mulighetsrommet/tiltakshistorikk`). Arena gjorde dette før. Spec:
`specifications/tiltakshistorikk_deltakelser.md`.

## Kontrakten

| | |
|---|---|
| Topic | `fager.ekspertbistand.deltakelser-v1` (compact, ingen retention) |
| Nøkkel | Sak-ID (UUID) |
| Verdi | JSON, se under. `null` er tombstone |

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

- `deltakelseId` er sak-ID-en, den samme som nøkkelen.
- `sluttDato` er inklusiv.
- `opprettetTidspunkt` er når vedtaket ble fattet.
- `sistEndret` er når statusen sist endret seg hos oss. Den øker for hver melding på samme
  deltakelse, så en eldre melding kan forkastes.
- Feltnavnene følger `TiltakAvtaleHendelseDto` fra Team Tiltak der de betyr det samme. Vi sender
  ikke felt vi ikke har, som dager per uke og deltidsprosent.

### Hvilke deltakelser som sendes

- Bare saker behandlet i Ekspertbistand. Saker behandlet i Arena kommer fortsatt fra Arena.
- Bare innvilgede vedtak. Avslag sendes ikke.
- Første melding kommer når vedtaket er fattet, ikke ved søknad.
- Deltakere med kode 6, kode 7 eller skjerming sendes som andre. Valp tilgangsstyrer deltakeren.
- Saker innvilget før integrasjonen ble slått på, sendes ikke.

### Statuser

| Status | Når |
|---|---|
| `KLAR_FOR_OPPSTART` | Vedtaket er fattet, og `startDato` er ikke nådd |
| `GJENNOMFORES` | Fra og med `startDato` til og med `sluttDato` |
| `AVSLUTTET` | Dagen etter `sluttDato`, eller når sluttrapporten er bekreftet senest på `sluttDato` |
| `AVBRUTT` | Reservert. Settes ikke ennå |
| `ANNULLERT` | Reservert. Settes ikke ennå |

Datoene regnes i norsk tid. Jobbene som setter `GJENNOMFORES` og `AVSLUTTET`, sjekker hver time, så
en ny status kommer innen en time etter midnatt. Er vedtaket fattet etter at perioden startet, har
første melding `GJENNOMFORES`. Første melding er aldri `AVSLUTTET`, heller ikke når vedtaket er
fattet etter sluttdatoen. Da kommer `AVSLUTTET` som egen melding innen en time.

Nye statusverdier kan komme. Vi varsler Valp før vi tar dem i bruk.

### Sletting

Ekspertbistand sletter saken 10 år etter siste endring. Da sender vi tombstone på sak-ID-en, og Valp
sletter deltakelsen.

## Slik virker det

- `PubliserDeltakelseTilTiltakshistorikk` lytter på `VedtakLagret`. Den lagrer deltakelsen i
  `tiltakshistorikk_deltakelse` og legger meldingen i `tiltakshistorikk_outbox`, i samme transaksjon.
  Startstatusen regnes fra datoen vedtaket ble fattet, så et nytt forsøk dagen etter gir samme
  melding.
- `TiltakshistorikkStatusjobb` setter `GJENNOMFORES` når startdatoen er nådd. Den rører bare
  `KLAR_FOR_OPPSTART`.
- `AvsluttDeltakelseITiltakshistorikk` lytter på `TiltaksgjennomforingAvsluttet` og setter
  `AVSLUTTET` på deltakelser med `KLAR_FOR_OPPSTART` eller `GJENNOMFORES`. Andre statuser blir
  stående. Finnes ikke deltakelsen ennå, prøver handleren igjen senere.
- `TiltakshistorikkOutboxPoller` sender outbox-radene i rekkefølge. Feiler sendingen, blir raden
  liggende og sendes på nytt. Alle pods poller, men en rad sendes ikke så lenge en eldre rad for
  samme sak venter. Da havner aldri en eldre status sist på topicet.
- `AggregateRetention` legger tombstone i outboxen når saken slettes.

Polleren og jobben kjører bare i dev til Valp leser topicet.

## Sjekkliste for nye sluttilstander på saken

Valp utleder ingen status selv. Får saken en ny sluttilstand (avbrutt, annullert, trukket, endret
periode eller lignende), må endringen ta stilling til tiltakshistorikken:

- [ ] Skal deltakelsen få ny status? Bruk `oppdaterStatus` i samme transaksjon som endringen på
      saken.
- [ ] Er statusen ny i kontrakten, eller får `AVBRUTT` eller `ANNULLERT` en betydning? Avtal den med
      Valp før utrulling, og oppdater tabellen over.
- [ ] Endres perioden? Oppdater `startDato` og `sluttDato` på deltakelsen, så statusjobben regner
      riktig.
- [ ] Skal statusjobben la deltakelsen være? Jobben rører bare `KLAR_FOR_OPPSTART`.
- [ ] Gir sluttilstanden rad i deltakelsestabellen i statistikken? Legg til en ny årsak i
      `DeltakelseArsak` og i kodeverket i `statistikk/README.md`.

## Oppslag av andre tiltak

`GET /api/saksbehandling/v1/saker/{sakId}/andre-tiltak` gir `{ "antall": n }`, antall pågående og planlagte
tiltak deltakeren har utenom saken. Spec: `specifications/vise_andre_tiltak.md`.

- `PdlApiKlient` henter gjeldende og tidligere fødselsnummer, og `TiltakshistorikkClient` slår opp alle i
  `POST /api/v1/historikk`. Tilgangen krever rollen `tiltakshistorikk-read` hos Valp.
- Tellereglene ligger i `AndreTiltak.kt`. Ukjent type eller status telles og logges.
- Arena-saker gir 404 uten oppslag. Feiler PDL eller tiltakshistorikken, svarer ruten 503.
- Ingenting lagres. Ruten er ikke åpnet i prod ennå.
