# Statistikk fra ekspertbistand

Ekspertbistand deler ett view i BigQuery som dekker to behov:

- felles saksbehandlingsstatistikk hos Team Sak («Teknisk beskrivelse av behov til felles saksbehandlingsstatistikk»)
- tiltaksstatistikk hos Team Oppfølging (datavarehus), som i dag får ekspertbistand fra Arena (tiltakskode `EKSPEBIST`)

Dokumentet beskriver hva vi sender, hvilket felt som svarer til hvilket behov, og hva som mangler og hvorfor.
Feltnavnene er våre egne. Tabellene under viser hvilket av feltene våre som dekker feltene Team Sak og
Team Oppfølging har bedt om.

## Status

| Tema | Status |
|------|--------|
| Skriving til BigQuery | Ferdig i dev |
| Prod | Datasettet finnes, men er tomt. Tabellen kommer når ekspertbistand fatter vedtak selv i prod. Til da behandles alle saker i Arena |
| Adressebeskyttelse | Behandlinger for personer med adressebeskyttelse er ikke med i viewet. Se «Personvern» |

## Tilgang

| | |
|-|-|
| Datasett | `ekspertbistand_statistikk` i GCP-prosjektet til teamet vårt |
| View som deles | `saksbehandlingsstatistikk_delt` |
| Tabeller som ikke deles | `saksbehandlingsstatistikk` (rådata) og `adressebeskyttede_behandlinger` |

Vi eier datasettet. Nais oppretter det fra `spec.gcp.bigQueryDatasets` i manifestet til `ekspertbistand-backend`,
og appen oppretter tabellene og viewet. Team Sak og Team Oppfølging leser viewet direkte i BigQuery. Vi leverer ingen
kopi eller fil.

Viewet viser alle rader i rådatatabellen, bortsett fra behandlinger i `adressebeskyttede_behandlinger`. Se «Personvern».

### Tilgang via Datamarkedsplassen

Vi deler viewet som et dataprodukt på [Datamarkedsplassen](https://data.ansatt.nav.no), slik
[Nav-dokumentasjonen for dataprodukter](https://docs.knada.io/dataprodukter/dele/dataprodukt/) beskriver.
Datamarkedsplassen gir tilgangen i BigQuery, så vi gir ikke tilgang direkte i GCP.

Slik gjør vi det:

1. Vi registrerer dataproduktet på Datamarkedsplassen med team, beskrivelse og kontaktpunkt.
2. Vi legger viewet `saksbehandlingsstatistikk_delt` til som datasett i dataproduktet. Datamarkedsplassen
   autoriserer viewet mot tabellene i samme BigQuery-datasett. Tabellene deles aldri. Viewet må finnes først. I prod
   finnes det når projeksjonen begynner å skrive.
3. Team Sak og Team Oppfølging søker om tilgang til datasettet på Datamarkedsplassen. Søknaden gjelder en bruker, en
   gruppe eller en servicebruker, og må vise til en behandling i
   [Behandlingskatalogen](https://behandlingskatalog.nais.adeo.no/).
4. Vi godkjenner søknaden når behandlingen finnes. Datamarkedsplassen gir da lesetilgang til viewet.

Viewet inneholder `fnr` i klartekst. Vi pseudonymiserer ikke, fordi Team Sak og Team Oppfølging bruker
fødselsnummeret til å koble mot andre datasett. Se
[tilgangsstyring](https://docs.knada.io/dataprodukter/tilgangsstyring/) for detaljer om tilgang.

Den som registrerer dataproduktet eller godkjenner søknader, må ha lagt til Google Cloud Platform i
[myapps.microsoft.com](https://myapps.microsoft.com) og være medlem av teamet vårt.

### Teste i dev

I dev registrerer vi dataproduktet på [Datamarkedsplassen i dev](https://data.ansatt.dev.nav.no/), med viewet i
dev-prosjektet vårt. Der kan Team Sak og Team Oppfølging teste den tekniske integrasjonen før prod. Viewet i dev
inneholder bare fiktive testdata, så tilgang krever ingen behandling i Behandlingskatalogen.

Datamarkedsplassen i dev er utviklingsmiljøet til Team Nada. Dataprodukter der kan forsvinne uten varsel, så de
egner seg bare til testing. Vi registrerer dataproduktet på nytt hvis det blir borte.

### Innsiden og utsiden

[Kom i gang med dataprodukter](https://docs.knada.io/dataprodukter/) skiller mellom data på innsiden og data på
utsiden. Hos oss er hendelsesloggen i Postgres og tabellene i BigQuery innsiden. Viewet er utsiden: en stabil
modell for statistikk uten adressebeskyttede behandlinger.

Endrer vi tabellen på en måte som bryter for mottakerne, eller vil vi skjule duplikater og eldre versjoner av
projeksjonen, gjør vi det i viewet. Appen oppdaterer viewet ved oppstart når spørringen eller kolonnene er endret.

## Slik fungerer det

1. Alt som skjer i en sak, lagres som hendelser i en hendelseslogg i ekspertbistand.
2. `SaksbehandlingsstatistikkProjection` leser loggen i rekkefølge. For hver hendelse som endrer noe i meldingen,
   skriver den én ny rad i BigQuery.
3. Radene i rådatatabellen endres eller slettes aldri. En ny rad for samme behandling erstatter den forrige.
4. Viewet holder adressebeskyttede behandlinger utenfor. Får en deltaker adressebeskyttelse, forsvinner alle radene
   for behandlingen fra viewet, også de som ble skrevet før.

Bare saker som behandles i ekspertbistand kommer med. Saker som behandles ferdig i Arena, rapporteres fortsatt
fra Arena.

Hos oss mottas søknaden og opprettes saken i samme operasjon. Derfor sender vi ingen egen melding for mottatt
søknad. Første rad kommer når saken er opprettet, og `mottatt_tid` står på alle rader.

### Begreper

| Begrep | Hos Team Sak | Hos Team Oppfølging | I ekspertbistand |
|--------|--------------|-------------------|------------------|
| Sak | Sak | Tiltaksgjennomføring | Saken som opprettes når søknaden er journalført (`sak_id`) |
| Behandling | Behandling | | Behandlingen av søknaden (`behandling_id`, lik søknadens id). Slutter når vedtaket er fattet |
| Deltakelse | | Tiltaksdeltakelse | Bistanden arbeidstakeren får i innvilget tiltaksperiode (`tiltaksperiode_fra` til `tiltaksperiode_til`). Har `behandling_id` som id |
| Hendelse | Hendelse | Endring | Tildeling, foreløpig vedtak, retur fra beslutter, vedtak |
| Melding | Rad i BigQuery | Rad i leveransen | Rad i `saksbehandlingsstatistikk_delt` |

Ekspertbistand er et individuelt tiltak. Hver søknad gjelder én arbeidstaker hos én arbeidsgiver, så det er én
gjennomføring per deltakelse.

Behandlingen og deltakelsen deler id, men ikke livsløp. `behandling_status` er status for søknadsbehandlingen.
Den sier ikke noe om deltakelsen, utover at en deltakelse bare finnes når vedtaket er en innvilgelse.

### Livsløpet til en sak

Viewet dekker bare søknadsbehandlingen, som er første del av saken:

1. Arbeidsgiver sender søknaden, og vi oppretter saken (`REGISTRERT`).
2. Saksbehandler vurderer søknaden og sender et foreløpig vedtak til beslutter (`UNDER_BEHANDLING`,
   `TIL_BESLUTNING`, og `UNDERKJENT_BESLUTTER` ved retur).
3. Beslutter fatter vedtak. Søknadsbehandlingen er ferdig (`AVSLUTTET`), og vi skriver ingen flere rader for
   behandlingen.

   Saksbehandler kan også avslutte behandlingen uten vedtak, fordi arbeidsgiver har trukket søknaden eller Nav
   avviser den. Det kan skje i steg 2, både før og etter at saken er sendt til beslutter. Da blir status `AVSLUTTET`
   med resultat `TRUKKET` eller `AVVIST`, uten beløp og tiltaksperiode, og saken går ikke videre.

Ved innvilgelse fortsetter saken etter vedtaket, uten rader i viewet:

4. Vi setter av det innvilgede beløpet i OeBS.
5. Eksperten gir bistand i tiltaksperioden. Det er deltakelsen.
6. Arbeidsgiver sender sluttrapport og refusjonskrav. Saksbehandler vurderer sluttrapporten før refusjonskravet.
7. Nav utbetaler refusjonen. Deretter lukkes saken, men det er ikke bygd ennå.

`behandling_status = 'AVSLUTTET'` betyr altså at vedtaket er fattet, eller at søknaden er trukket eller avvist. Det
betyr ikke at saken eller deltakelsen er avsluttet. Deltakelsen varer fra `tiltaksperiode_fra` til
`tiltaksperiode_til`, uavhengig av når behandlingen ble avsluttet. Perioden begynner ofte etter vedtaket, men kan
også ha begynt før, fordi saksbehandler kan sette startdatoen tilbake i tid. Perioden går aldri over et årsskifte.

Søknaden er den eneste behandlingen vi rapporterer. Refusjon og sluttrapport er ikke med. Trengs de senere, kan de
legges til som egne behandlinger med søknadens id i `relatert_behandling_id`.

### Lese viewet

- `sekvensnummer` er id-en til hendelsen i hendelsesloggen vår. Den øker, men har hull.
- Gjeldende tilstand for en behandling er raden med høyest `sekvensnummer` for `behandling_id`.
- BigQuery fjerner de fleste duplikater, men ikke alle. Får vi feil etter at en rad er skrevet, skriver vi den på
  nytt. Den nye raden har samme `sekvensnummer` og `projeksjon` og ny `melding_tid`. Behold én rad per
  `projeksjon` og `sekvensnummer`.
- Vi kan sende alle meldinger på nytt, for eksempel etter en feilretting. De nye radene har samme `hendelse_tid` og
  `sekvensnummer`, ny `melding_tid` og ny verdi i `projeksjon`. Bruk den nyeste `projeksjon` hvis dere bare vil ha
  én versjon av historikken.
- Les inkrementelt på `melding_tid`. Hent rader med `melding_tid` etter forrige lesing minus en overlapp, for
  eksempel én time, og fjern duplikater som beskrevet over. Ikke les på `sekvensnummer`: rader vi sender på nytt,
  har samme `sekvensnummer` som før.
- En behandling kan forsvinne fra viewet når deltakeren får adressebeskyttelse. Viewet sier ikke fra om det. Se
  «Personvern».

Eksempel på gjeldende tilstand per behandling:

```sql
SELECT *
FROM `<prosjekt>.ekspertbistand_statistikk.saksbehandlingsstatistikk_delt`
WHERE projeksjon = 'Saksbehandlingsstatistikk-v1'
QUALIFY ROW_NUMBER() OVER (PARTITION BY behandling_id ORDER BY sekvensnummer DESC, melding_tid) = 1
```

## Feltene i viewet

| Felt | Type | Innhold |
|------|------|---------|
| `sekvensnummer` | INT64 | Id-en til hendelsen i hendelsesloggen vår |
| `sak_id` | STRING | Sakens id i ekspertbistand |
| `sak_nummer` | STRING | Samme som `sak_id` |
| `behandling_id` | STRING | Søknadens id |
| `fnr` | STRING | Fødselsnummeret til arbeidstakeren som skal ha ekspertbistand |
| `hendelse_tid` | TIMESTAMP | Når hendelsen skjedde |
| `melding_tid` | TIMESTAMP | Når raden ble skrevet |
| `mottatt_tid` | TIMESTAMP | Når arbeidsgiver sendte inn søknaden |
| `registrert_tid` | TIMESTAMP | Når saken ble opprettet |
| `ferdigbehandlet_tid` | TIMESTAMP | Når vedtaket ble fattet, eller når søknaden ble trukket eller avvist |
| `forventet_oppstart_tid` | DATE | Ønsket oppstart fra søknaden |
| `sak_ytelse` | STRING | Alltid `EKSPERTBISTAND` |
| `sak_utland` | STRING | Alltid `NASJONAL` |
| `behandling_type` | STRING | Alltid `SOKNAD` |
| `behandling_status` | STRING | Se «Kodeverk» |
| `behandling_resultat` | STRING | Se «Kodeverk». Midlertidig når saken ligger hos beslutter, endelig når status er `AVSLUTTET` |
| `resultat_begrunnelse` | STRING | Årsaker til retur fra beslutter, se «Kodeverk» |
| `behandling_metode` | STRING | `AUTOMATISK` til første manuelle hendelse, deretter `MANUELL` |
| `opprettet_av` | STRING | Alltid `EKSPERTBISTAND`, fordi systemet oppretter saken |
| `saksbehandler` | STRING | Nav-ident til saksbehandler. Kan være tom, se under |
| `ansvarlig_beslutter` | STRING | Nav-ident til beslutter |
| `ansvarlig_enhet` | STRING | Enhetsnummeret til behandlende Nav-enhet, for eksempel `0315` |
| `vedtaksloesning_navn` | STRING | Alltid `EKSPERTBISTAND` |
| `vedtaksloesning_versjon` | STRING | Versjonen av appen som skrev raden |
| `tiltakskode_arena` | STRING | Alltid `EKSPEBIST` |
| `arrangor_orgnr` | STRING | Virksomhetsnummeret til arbeidsgiveren som søkte. Arena bruker samme nummer som arrangør |
| `estimert_antall_timer` | INT64 | Antall timer med ekspertbistand arbeidsgiver har anslått i søknaden, for hele perioden |
| `estimert_kostnad` | INT64 | Kostnaden arbeidsgiver har anslått i søknaden, for hele perioden, i hele kroner |
| `ekspert_virksomhet_orgnr` | STRING | Organisasjonsnummeret til virksomheten eksperten kommer fra. Tom for eldre søknader |
| `ekspert_utdanning` | STRING | Ekspertens offentlig godkjente utdanning eller autorisasjon, se «Kodeverk» |
| `ekspert_kompetanse` | STRING | Ekspertens relevante kompetanse for saken, se «Kodeverk» |
| `innvilget_belop` | INT64 | Innvilget beløp i kroner |
| `tiltaksperiode_fra` | DATE | Første dag i innvilget periode |
| `tiltaksperiode_til` | DATE | Siste dag i innvilget periode |
| `projeksjon` | STRING | Versjonen av projeksjonen som skrev raden |

Feltene fra `tiltakskode_arena` til `tiltaksperiode_til` er tillegg for Team Oppfølging. Team Sak kan se bort fra dem.

`saksbehandler` er tom fra saken er opprettet til en saksbehandler tar den, og etter at saksbehandleren har
frigjort den. Saken ligger da i en felles kø uten ansvarlig saksbehandler, så vi har ingen ident å sende.

`innvilget_belop` og tiltaksperioden kommer fra saksbehandlers foreløpige vedtak. De vises mens saken ligger hos
beslutter, blir tomme hvis beslutter sender saken i retur, og står fast når vedtaket er fattet (`AVSLUTTET`). Bruk
dem som endelige verdier bare når `behandling_status = 'AVSLUTTET'`. Tiltaksperioden er perioden deltakelsen varer,
og den kan ligge både før og etter `ferdigbehandlet_tid`.

## Felt til Team Sak

| Felt hos Team Sak | Vårt felt | Merknad |
|-------------------|-----------|---------|
| `sak_id` | `sak_id` | |
| `sak_nummer` | `sak_nummer` | |
| `behandling_id` | `behandling_id` | |
| `behandling_nummer` | mangler | Vi har ikke behandlingsnummer |
| `relatert_behandling_id` | mangler | Søknaden er den eneste behandlingen vi rapporterer |
| `relatert_vedtaksloesning` | mangler | Som over |
| `aktor_id` eller `fnr` | `fnr` | |
| `hendelse_tid` | `hendelse_tid` | |
| `melding_tid` | `melding_tid` | |
| `mottatt_tid` | `mottatt_tid` | |
| `registrert_tid` | `registrert_tid` | |
| `ferdigbehandlet_tid` | `ferdigbehandlet_tid` | |
| `utbetalt_tid` | mangler | Utbetaling skjer etter refusjon, som vi ikke rapporterer |
| `forventet_oppstart_tid` | `forventet_oppstart_tid` | |
| `sak_ytelse` | `sak_ytelse` | Alltid `EKSPERTBISTAND` |
| `sak_utland` | `sak_utland` | Alltid `NASJONAL` |
| `behandling_type` | `behandling_type` | Alltid `SOKNAD` |
| `behandling_status` | `behandling_status` | |
| `behandling_resultat` | `behandling_resultat` | |
| `resultat_begrunnelse` | `resultat_begrunnelse` | Bare ved retur fra beslutter. Avslagsgrunn er ikke med, se under |
| `behandling_metode` | `behandling_metode` | |
| `behandling_aarsak` | mangler | Alle behandlinger er søknader. Vi har ingen årsakskoder |
| `opprettet_av` | `opprettet_av` | Alltid `EKSPERTBISTAND`. Viewet har ingen adressebeskyttede saker, så `-5` forekommer ikke |
| `saksbehandler` | `saksbehandler` | Påkrevd hos Team Sak, men kan være tom hos oss. Se «Feltene i viewet» |
| `ansvarlig_beslutter` | `ansvarlig_beslutter` | |
| `ansvarlig_enhet` | `ansvarlig_enhet` | Team Sak ber om organisasjons-id. Vi sender enhetsnummeret |
| `funksjonell_periode_fom`, `funksjonell_periode_tom`, `tilbakekrevingsbeløp` | mangler | Gjelder bare tilbakekreving |
| `vedtaksløsning_navn` | `vedtaksloesning_navn` | Alltid `EKSPERTBISTAND` |
| `vedtaksløsning_versjon` | `vedtaksloesning_versjon` | |
| `sekvensnummer` | `sekvensnummer` | |

Saksbehandler skriver begrunnelsen for avslag som fritekst. Vi har ingen koder for avslagsgrunn, og fritekst kan
inneholde helseopplysninger. Derfor er avslagsgrunn ikke med i statistikken.

## Felt til Team Oppfølging

### Tiltakstype

Tiltakstypen er fast og ligger ikke som egne rader i viewet.

| Felt hos Team Oppfølging | Verdi | Merknad |
|------------------------|-------|---------|
| Tiltakskode | `EKSPERTBISTAND` | Alltid `EKSPERTBISTAND` i `sak_ytelse` |
| Tiltakskode_Arena | `EKSPEBIST` | Alltid `EKSPEBIST` i `tiltakskode_arena` |
| Tiltaksnavn | Ekspertbistand | |
| Startdato | sendes ikke | Samme verdi for alle rader. Team Oppfølging kan legge den til selv |
| Sluttdato | sendes ikke | Ingen planlagt slutt |
| Opprettet_dato, Endret_dato | sendes ikke | Tiltakstypen er ikke registrert som data hos oss |

### Tiltaksgjennomføring

| Felt hos Team Oppfølging | Vårt felt | Merknad |
|------------------------|-----------|---------|
| GjennomføringsID | `sak_id` | |
| Tiltakskode | `sak_ytelse` | Alltid `EKSPERTBISTAND` |
| Startdato | `tiltaksperiode_fra` | Endelig når vedtaket er fattet (`AVSLUTTET`) med innvilgelse. Kan ligge før eller etter vedtaket |
| Sluttdato | `tiltaksperiode_til` | Som over |
| Arrangør | `arrangor_orgnr` | Arbeidsgiveren, som i Arena |
| Avtale | mangler | Ekspertbistand har ingen avtaler |
| Ekstern_id | mangler | Sakene våre finnes ikke i Arena |
| Opprettet_dato | `registrert_tid` | |
| Endret_dato | `hendelse_tid` | På siste rad for behandlingen. Endres ikke etter vedtaket, se «Livsløpet til en sak» |

### Tiltaksdeltakelse

| Felt hos Team Oppfølging | Vårt felt | Merknad |
|------------------------|-----------|---------|
| DeltakerID | `behandling_id` | |
| GjennomføringsID | `sak_id` | |
| PersonIdent | `fnr` | |
| Startdato | `tiltaksperiode_fra` | Endelig når vedtaket er fattet med innvilgelse. Kan ligge før eller etter vedtaket |
| Sluttdato | `tiltaksperiode_til` | Som over |
| Status | mangler | Se under |
| Ekstern_id | mangler | Sakene våre finnes ikke i Arena |
| Opprettet_dato | `registrert_tid` | |
| Endret_dato | `hendelse_tid` | På siste rad for behandlingen. Endres ikke etter vedtaket, se «Livsløpet til en sak» |

Vi har ikke deltakerstatus i løsningen vår, og sender den derfor ikke. Ikke bruk `behandling_status` som
deltakerstatus. `AVSLUTTET` betyr at vedtaket er fattet, ikke at deltakelsen er over.

Dere kan utlede deltakelsen fra siste rad for behandlingen og dagens dato. «Innvilget» betyr at
`behandling_resultat` er `INNVILGET` eller `DELVIS_INNVILGET`.

| Siste rad | Deltakelsen |
|-----------|-------------|
| `behandling_status` er ikke `AVSLUTTET` | Søknaden er under behandling. Ingen deltakelse ennå |
| `AVSLUTTET` og `AVSLATT` | Avslag. Ingen deltakelse |
| `AVSLUTTET` og `TRUKKET` eller `AVVIST` | Søknaden er trukket eller avvist. Ingen deltakelse |
| `AVSLUTTET`, innvilget, dagens dato før `tiltaksperiode_fra` | Innvilget. Tiltaksperioden har ikke begynt |
| `AVSLUTTET`, innvilget, dagens dato fra og med `tiltaksperiode_fra` til og med `tiltaksperiode_til` | Innvilget. I tiltaksperioden |
| `AVSLUTTET`, innvilget, dagens dato etter `tiltaksperiode_til` | Innvilget. Tiltaksperioden er over |

Vi vet ikke om bistanden ble fullført eller avbrutt, fordi sluttrapport og refusjon ikke er med.

### Felt som gjelder ekspertbistand

| Spørsmål fra Team Oppfølging | Vårt felt | Merknad |
|----------------------------|-----------|---------|
| Hva slags ekspertbistand blir gitt? | `ekspert_utdanning`, `ekspert_kompetanse` | Se «Kodeverk» |
| Hvor mange timer per uke eller måned? | `estimert_antall_timer` | Se under |
| Andre nyttige felt | `estimert_kostnad`, `innvilget_belop`, `ekspert_virksomhet_orgnr`, `ansvarlig_enhet` | |

`estimert_antall_timer` er arbeidsgiverens svar på «Hvor mange timer skal eksperten hjelpe dere?» i søknaden,
altså totalt for hele bistanden. Saksbehandler kontrollerer ikke tallet og vedtar beløp, ikke timer. Et omtrentlig
snitt per måned kan regnes ut med antall måneder fra `tiltaksperiode_fra` til `tiltaksperiode_til`.

## Kodeverk

Kodene under er våre egne. Team Sak og Team Oppfølging må kontrollere at de passer med kodeverkene deres, særlig
`TIL_BESLUTNING`, `UNDERKJENT_BESLUTTER`, `AVSLATT` og `EKSPERTBISTAND`.

### `behandling_status`

| Kode | Når |
|------|-----|
| `REGISTRERT` | Saken er opprettet |
| `UNDER_BEHANDLING` | Første gang en saksbehandler tar saken |
| `TIL_BESLUTNING` | Saksbehandler har sendt foreløpig vedtak til beslutter |
| `UNDERKJENT_BESLUTTER` | Beslutter har sendt saken tilbake. Står til saksbehandler sender på nytt |
| `AVSLUTTET` | Beslutter har fattet vedtak, og søknadsbehandlingen er ferdig. Eller saksbehandler har avsluttet behandlingen uten vedtak fordi søknaden er trukket eller avvist. Siste melding for behandlingen. Ved innvilgelse fortsetter saken og deltakelsen, se «Livsløpet til en sak» |

### `behandling_resultat`

| Kode | Betyr |
|------|-------|
| `INNVILGET` | Innvilget som søkt |
| `DELVIS_INNVILGET` | Innvilget, men redusert i forhold til søknaden |
| `AVSLATT` | Avslått |
| `TRUKKET` | Arbeidsgiver har trukket søknaden. Avsluttet uten vedtak |
| `AVVIST` | Nav har avvist søknaden, for eksempel fordi den ikke kan behandles. Avsluttet uten vedtak |

### `resultat_begrunnelse`

Brukes når beslutter sender saken i retur. Flere årsaker skilles med komma, sortert alfabetisk.

| Kode | Årsak i ekspertbistand |
|------|------------------------|
| `FEIL_LOVANVENDELSE` | Feil regelforståelse |
| `FEIL_FAKTUM` | Feil i faktagrunnlaget |
| `ANNET` | Annet |

### `ekspert_utdanning` og `ekspert_kompetanse`

Arbeidsgiver velger fra en liste i søknaden og kan også skrive inn egne verdier. Egne verdier blir `ANNET`,
fordi fritekst ikke kan grupperes og kan inneholde personopplysninger. Flere valg skilles med komma, sortert
alfabetisk, og hver kode kommer bare én gang. Eksempel: `ANNET,PSYKOLOG`.

| `ekspert_utdanning` | Valg i søknaden |
|---------------------|-----------------|
| `ERGOTERAPEUT` | Ergoterapeut |
| `FYSIOTERAPEUT` | Fysioterapeut |
| `KARRIEREVEILEDER` | Karriereveileder |
| `PSYKOLOG` | Psykolog |
| `SYKEPLEIER` | Sykepleier |
| `ANNET` | Egen verdi, eller fritekst fra eldre søknader |

| `ekspert_kompetanse` | Valg i søknaden |
|----------------------|-----------------|
| `RELASJONER_OG_KOMMUNIKASJON` | Relasjoner og kommunikasjon på arbeidsplassen |
| `TILRETTELEGGING` | Tilrettelegging på arbeidsplassen |
| `KONFLIKTHANDTERING` | Konflikthåndtering |
| `OMSTILLINGSARBEID` | Omstillingsarbeid (endring i arbeidslivet) |
| `ARBEIDSPLASSVURDERING` | Arbeidsplassvurdering |
| `OFFENTLIGE_VIRKEMIDLER` | God kjennskap til offentlige virkemidler |
| `KARRIEREVEILEDNING` | Karriereveiledning |
| `ANNET` | Egen verdi |

Nye valg i søknaden gir `ANNET` til vi har lagt dem inn i kodeverket.

## Personvern

### Adressebeskyttelse (kode 6 og 7)

Behandlinger for deltakere med adressebeskyttelse er ikke med i viewet. Hele behandlingen holdes utenfor, også rader
skrevet før deltakeren fikk adressebeskyttelse. Viewet viser derfor verken hvem som har adressebeskyttelse eller hvor
de jobber.

Adressebeskyttelse betyr en annen gradering i PDL enn `UGRADERT`: `FORTROLIG`, `STRENGT_FORTROLIG` eller
`STRENGT_FORTROLIG_UTLAND`. En ukjent gradering regnes også som adressebeskyttelse. Vi tar med fortrolig adresse
(kode 7), fordi arbeidsgiver og ekspert kan avsløre hvor personen bor uansett gradering.

En behandling holdes utenfor hvis deltakeren

- hadde adressebeskyttelse da saken ble opprettet (`SakOpprettet.adressebeskyttelse`, lagret fra PDL),
- har adressebeskyttelse i PDL når projeksjonen skriver en rad, eller
- får adressebeskyttelse senere. En kontrolljobb sjekker alle deltakere i rådatatabellen mot PDL hver time, også i
  avsluttede saker.

En behandling som er holdt utenfor, blir aldri vist igjen, selv om adressebeskyttelsen i PDL opphører. Vi bruker ikke
behandlende enhet, for eksempel Nav Vikafossen (`2103`), som tegn på adressebeskyttelse. Graderingen er kilden.

Skjerming av egne ansatte er noe annet enn adressebeskyttelse og påvirker ikke statistikken.

Følgene for dere som mottar data:

- Statistikken mangler saker for personer med adressebeskyttelse. Det gjelder få saker, men dere kan ikke telle dem
  fra viewet.
- Feltverdien `-5` som Team Sak bruker for kode 6, forekommer ikke.
- Får en deltaker adressebeskyttelse, forsvinner behandlingen fra viewet innen en time. Rader dere har lest før det, kan vi
  ikke fjerne. Dere håndterer adressebeskyttelse i egne data, slik dere gjør for andre kilder, for eksempel med
  sjekk mot PDL ved innlesing og når en deltaker får adressebeskyttelse underveis.
- Alle med tilgang til viewet kan se metadata for tabellene i datasettet, også antall rader i
  `adressebeskyttede_behandlinger`. Selve innholdet i tabellene er ikke tilgjengelig.

Feiler oppslaget i PDL når projeksjonen skal skrive, skriver vi ingen rad. Projeksjonen prøver igjen til oppslaget
lykkes. Feiler oppslaget i kontrolljobben, prøver den igjen neste time. Personer som ikke finnes i PDL, behandles som
ugradert.

I rådatatabellen setter vi i tillegg `-5` i felt som kan avsløre hvor personen bor, for rader skrevet mens
deltakeren hadde adressebeskyttelse: `opprettet_av`, `saksbehandler`, `ansvarlig_beslutter`, `ansvarlig_enhet`,
`arrangor_orgnr` og `ekspert_virksomhet_orgnr`.

### Det vi ikke sender

| Opplysning | Hvorfor |
|------------|---------|
| Ekspertens navn | Personopplysning om eksperten. Ikke nødvendig for statistikk |
| Arbeidstakerens navn | `fnr` er nok til å koble mot andre data |
| Kontaktperson hos arbeidsgiver og i Nav | Personopplysninger. Ikke nødvendig for statistikk |
| Fritekst fra søknad og vedtak (behov, begrunnelse, avslagsgrunn, tilrettelegging) | Kan inneholde helseopplysninger |
| Egne verdier for utdanning og kompetanse | Sendes som `ANNET`, se «Kodeverk» |

`fnr` skal bare brukes til statistikk og må ikke logges.

## For utviklere

- Koden ligger i denne pakken. `SaksbehandlingsstatistikkProjection` lager radene, og
  `BigQuerySaksbehandlingsstatistikk` skriver dem og eier tabellene og viewet. `PdlAdressebeskyttelseOppslag`
  avgjør om deltakeren har adressebeskyttelse, og `Adressebeskyttelseskontroll` sjekker alle behandlinger på nytt
  hver time.
- Behandlinger fjernes aldri fra `adressebeskyttede_behandlinger`. Rader i BigQuery kan ikke slettes trygt, fordi
  `insertAll` hindrer DML de første minuttene og time travel beholder data i flere dager. Derfor filtrerer viewet.
- Projeksjonen lagrer ingen tilstand. For hver hendelse bygger den tilstanden fra tidligere hendelser i loggen med
  samme aggregatrot (søknad-id). Indeksen `event_log_aggregate_root_id_idx` gjør oppslaget raskt.
- `behandling_status = AVSLUTTET` er ikke `Saksstatus.AVSLUTTET`. Statistikken setter den når vedtaket er fattet
  (`VedtakFattet`) eller søknaden avsluttes uten vedtak (`SoknadAvsluttetUtenVedtak`). I saken betyr `Saksstatus.AVSLUTTET` at saken er lukket etter refusjon, og den er ikke bygd ennå.
- Bump versjonen i `name` for å sende alle meldinger på nytt.
- Første gang appen bruker datasettet etter oppstart, legger den til nye kolonner i tabellen og oppdaterer viewet.
  Nye kolonner må være valgfrie, fordi BigQuery ikke tillater å legge til påkrevde kolonner. Eldre rader får `NULL`.
- Når Datamarkedsplassen har autorisert viewet, krever BigQuery `bigquery.datasets.update` for å endre det. Den
  rettigheten gir ikke Nais appen. Appen endrer derfor viewet bare når noe er annerledes. Feiler en endret spørring,
  stopper skrivingen. Mangler viewet bare nye kolonner, logger appen en feil og skriver videre, fordi `r.*` henter
  alle kolonnene når noen spør. Skjemaet som vises, må da oppdateres ved å lagre viewet på nytt med en bruker som
  har tilgang.
- Slik oppdaterer du viewet manuelt, med spørringen fra feilmeldingen (bytt prosjekt i prod):

  ```shell
  bq update --use_legacy_sql=false --view "$(cat <<'SQL'
  SELECT r.*
  FROM `fager-dev-24f2.ekspertbistand_statistikk.saksbehandlingsstatistikk` r
  WHERE r.behandling_id NOT IN (
    SELECT behandling_id FROM `fager-dev-24f2.ekspertbistand_statistikk.adressebeskyttede_behandlinger`
  )
  SQL
  )" fager-dev-24f2:ekspertbistand_statistikk.saksbehandlingsstatistikk_delt
  ```

  Autorisasjonen fra Datamarkedsplassen gjelder fortsatt etterpå. Appen godtar avvik i innrykk og linjeskift.
- Kolonnebeskrivelser legges inn i BigQuery-konsollet. Datamarkedsplassen henter skjema og beskrivelser fra
  BigQuery én gang i timen.
- Lokalt og i tester skriver projeksjonen ikke til BigQuery.
- Planen og beslutningene står i `specifications/saksbehandlingsstatistikk.md`.
