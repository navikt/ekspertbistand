# Projeksjoner venter på neste hendelse

Trello: <https://trello.com/c/3HVBRiKQ> (kort 776). Kortet har ingen kommentarer,
sjekklister eller vedlegg per 2026-12-28.

## Mål

Ingen projeksjon skal hoppe over en hendelse fordi den ble logget senere enn en
hendelse med høyere id.

## Bakgrunn

- En hendelse får id fra sekvensen til `event_queue` når den publiseres, men
  havner i `event_log` først når `finalize` kjører.
- Gir en handler transient feil, blir hendelsen liggende i køen. Senere
  hendelser kan bli ferdige og logget før den.
- `EventLogProjectionBuilder.poll` leser `event_log` med `id > position` og
  lagrer den høyeste id-en den har lest. Hendelsen som kommer senere, blir da
  aldri lest.
- Dette gjelder alle projeksjoner: `SakProjection`,
  `SaksbehandlingsstatistikkProjection`, `TilskuddsbrevVistProjection` og
  `SoknadBehandletForsinkelseProjection`.

## Løsning

### Hvor langt en projeksjon kan lese

Køen er fasiten på hva som kommer senere. En projeksjon leser aldri forbi den
laveste id-en i `event_queue`:

```sql
SELECT COALESCE(
    (SELECT min(id) - 1 FROM event_queue),
    (SELECT max(id) FROM event_log),
    0
)
```

Spørringen er én setning, så `finalize` kan ikke flytte en rad mellom de to
oppslagene.

| Neste id | Betydning | Projeksjonen |
|---|---|---|
| I `event_log` | Ferdig | Behandler den |
| I `event_queue` | Kommer senere | Stopper foran den |
| Ingen av delene | Kommer aldri (rollback, sletterutine) | Går videre |

`COMPLETED_WITH_ERRORS` hoppes over som i dag.

### Publiseringer som ikke er committet

En transaksjon kan ha fått id N uten å ha committet. Da er N usynlig, mens N+1
kan bli publisert, behandlet og logget. For å dekke dette:

- `publishEventQueue` tar en delt advisory lock
  (`pg_advisory_xact_lock_shared(776, 0)`) før insert. Den slippes ved commit
  eller rollback.
- Projeksjonen regner ut grensen i en egen, kort transaksjon som først tar
  `pg_try_advisory_xact_lock(776, 0)`. Får den ikke låsen, prøver den igjen ved
  neste poll.

Når projeksjonen har låsen, er alle utdelte id-er committet eller rullet
tilbake. Publisering etterpå får høyere id-er. Projeksjonen venter aldri på
låsen, så den kan verken blokkere publisering eller gi deadlock.

### Varsling

Utsatt til senere, besluttet av Anders 2026-12-28. Vi lager ingen ny metrikk
eller varselregel nå. `projectionbuilder.lag` viser hvor langt hver projeksjon
ligger etter.

## Konsekvenser

- En hendelse som feiler transient i det uendelige, stopper alle projeksjoner
  til den er rettet. Det gjelder også en hendelsestype uten handler. Kortet
  velger dette framfor å miste hendelser.
- I prod bygger `SakProjection` `sak`-radene for nye søknader. En hendelse som
  henger, forsinker derfor også disse.
- Under utrulling publiserer gamle pods uten lås. Vinduet er kort og godtas.
- Hendelser som allerede er hoppet over, blir ikke lest på nytt av denne
  endringen. Det krever at `name` bumpes, og er utenfor dette kortet.

## Berørte filer

| Fil | Endring |
|---|---|
| `event/EventQueue.kt` | Delt lås i `publishEventQueue`, funksjon for lesegrensen |
| `event/projections/EventLogProjections.kt` | `poll` leser bare til og med grensen |
| `event/projections/README.md` | Beskriv venteregelen |

Ingen migrering.

## Tester og akseptansekriterier

- [ ] Ligger N i køen og N+1 i loggen, behandles ingen av dem, og posisjonen
      står foran N.
- [ ] Når N er logget, behandles N og N+1 i id-rekkefølge.
- [ ] Et hull i id-ene uten rad i køen stopper ikke projeksjonen.
- [ ] En åpen publiseringstransaksjon gjør at projeksjonen ikke går forbi
      id-en, selv om en høyere id er logget.
- [ ] `COMPLETED_WITH_ERRORS` hoppes fortsatt over.

## Delproblemer

1. Lesegrensen mot køen, med tester og README.
2. Lås mot publiseringer som ikke er committet, med test.

## Forslag som må bekreftes i review

- Løsningen ser etter id-en i køen i stedet for å stoppe ved ethvert hull, slik
  kortet ordlegger det. Da trengs ingen tidsgrense for å gi opp en id.
