# Datamodell: sak, saksvilkår, sakslogg, sluttrapport

Spesifikasjon for saksbehandlingsdomenet i ekspertbistand. Beskriver nye tabeller
(`sak`, `saksvilkar`, `sakslogg`, `sluttrapport`) og endringer i eksisterende tabeller
(`refusjonskrav`, `vedlegg`).

Målet er å skille **søknad** (det arbeidsgiver sender inn) fra **sak** (Navs behandling av
søknaden). Refusjon og sluttrapport flyttes fra søknad til sak, siden de hører til
behandlingen — ikke innsendingen.

## Beslutninger

| Tema | Valg | Begrunnelse |
|------|------|-------------|
| Kardinalitet sak ↔ søknad | **1:1** (`sak.soknad_id` UNIQUE) | Én sak per innvilget/behandlet søknad. |
| Refusjon | **1:N**, via `refusjonskrav.sak_id` | Hver innsending får en egen rad. Nyeste rad bestemmer gjeldende status. V44 fjerner unikhetsregelen per sak. |
| Sluttrapport | Ny tabell, **1:1** på sak (`sak.sluttrapport_id`) | Kan ha flere vedlegg; egen tabell samler metadata. |
| Saksvilkår | **1:N**, én rad per vilkår, PK `(sak_id, vilkar_id)` | Hvert vilkår har sin egen vurdering, sitt eget notat og sitt eget vurdert-av/tidspunkt. Nye vilkår krever ikke nye kolonner. |
| Sakslogg | **1:N** fra sak | Hendelseslogg / audit trail. |
| Enum-verdier | `TEXT` i DB, håndhevet i Kotlin | Nye verdier krever ingen DB-migrering (samme mønster som `soknad.status`). |
| Aktør i logg | `utfort_av_rolle` = `SAKSBEHANDLER`/`BESLUTTER`/`SYSTEM` | Saksbehandlere, besluttere og systemet skriver til loggen. `utfort_av_type` er fjernet i V17. |
| To-trinns kontroll | Egen `sak_retur`-tabell (1:N) + `foreslatt_utfall` på sak | Strukturert returårsak + full historikk. Habilitet gjelder vedtaket: beslutter kan ikke være den som sendte saken til `TIL_BESLUTNING`. |
| Omtildeling | Logges i `sakslogg` (ingen egen tabell) | Gjeldende saksbehandler ligger på `sak.saksbehandler_ident` og `sak.saksbehandler_navn`; historikk dekkes av loggen. Se [`tildel_meg_sak.md`](tildel_meg_sak.md). |

## Personvern

- Alle `*_ident`-kolonner inneholder **NAV-ident** (ansatt-ID), **aldri fødselsnummer**.
- Ansatt-fnr finnes kun i `soknad.ansatt_fnr` (uendret).
- Logg `sak_id` — aldri ident eller andre personopplysninger.

## Tabeller

### `sak`

Saksbehandlingsdomenet for en behandlet søknad. Saken opprettes av handleren `OpprettSak` når søknaden er
journalført (`InnsendtSoknadJournalfoert`), sammen med alle vilkår.
`SakProjection` backfiller saker for eldre søknader.

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `sak_id` | UUID | PK, default `gen_random_uuid()` | Intern, teknisk identifikator for saken. |
| `soknad_id` | UUID | NOT NULL, UNIQUE, FK → `soknad(id)` | Søknaden saken behandler. UNIQUE håndhever én sak per søknad. |
| `status` | TEXT | NOT NULL, default `OPPRETTET` | Sakens tilstand i livsløpet. Se `Saksstatus`. |
| `kilde_til_behandling` | TEXT | NOT NULL | Hva som utløste behandlingen. Se `KildeTilBehandling`. Default ARENA |
| `behandlende_enhet` | TEXT | NULL | NAV-enheten som behandler saken — NORG-enhetsnummer (4 siffer, ledende nuller bevart). Null til enhet er satt. Settes av `OpprettSak` når saken opprettes. |
| `saksbehandler_ident` | TEXT | NULL | NAV-ident til saksbehandler som utreder. Null før tildeling. |
| `behandlende_enhet` | TEXT | NULL | NAV-enheten som behandler saken — NORG-enhetsnummer (4 siffer, ledende nuller bevart). Null til enhet er satt. |
| `saksbehandler_ident` | TEXT | NULL | NAV-ident til saksbehandler som utreder. Null før tildeling og etter frigjøring. |
| `saksbehandler_navn` | TEXT | NULL | Navnet til saksbehandleren fra entra-proxy da saken ble tildelt. Satt når og bare når `saksbehandler_ident` er satt (CHECK `chk_saksbehandler_navn_med_ident`). |
| `beslutter_ident` | TEXT | NULL | NAV-ident til beslutter (to-trinns kontroll). Null til en beslutter tildeler seg saken. |
| `beslutter_navn` | TEXT | NULL | Navnet til beslutteren fra entra-proxy da hen tildelte seg saken (V23). Satt når og bare når `beslutter_ident` er satt (CHECK `chk_beslutter_navn_med_ident`). |
| `foreslatt_utfall` | TEXT | NULL | Saksbehandlers foreløpige vedtak sendt til beslutning (`INNVILGET`/`AVSLATT`). Se `Saksstatus`. Null før innsending. Detaljene ligger i `forelopig_vedtak`. |
| `arena_sak_id` | TEXT | NULL | Saksnummer i Arena når saken er speilet dit. Null hvis ikke i Arena. |
| `saksnummer` | TEXT | UNIQUE, NULL | Saksnummeret `ÅÅÅÅ/løpenummer` (V29), fra `neste_saksnummer()`. Brukes i bestillingsnummeret mot OeBS (`E-<saksnummer>-<n>`). Påkrevd når `kilde_til_behandling = EKSPERTBISTAND` (CHECK `sak_saksnummer_ekspertbistand`), null for Arena-saker. Endres aldri. |
| `sektorkode` | TEXT | NULL | SSBs institusjonelle sektorkode til juridisk enhet over virksomheten, fra Ereg (V41). Settes av `OpprettSak`. Null for Arena-saker og når Ereg mangler koden. Mappes til `Virksomhetstype` ved lesing. Se [`kategorisering_virksomhetstype.md`](kategorisering_virksomhetstype.md). |
| `sluttrapport_id` | UUID | UNIQUE, FK → `sluttrapport(sluttrapport_id)` | Sluttrapporten for saken (1:1). Null til rapport mottas. |
| `tildeling_event_id` | BIGINT | NULL | Id-en til eventen som sist tildelte eller frigjorde saken. En eldre event skriver aldri over en nyere. Null før første tildeling. |
| `beslutter_tildeling_event_id` | BIGINT | NULL | Id-en til eventen som sist tildelte beslutter (V23). Egen kolonne, fordi tildeling av saksbehandler og beslutter er uavhengige. Null før første beslutter-tildeling. |
| `opprettet` | TIMESTAMPTZ | NOT NULL, default `now()` | Når saken ble opprettet. |
| `sist_endret` | TIMESTAMPTZ | NOT NULL, default `now()` | Sist endret. Oppdateres av applikasjonen ved skriv. |

Indekser: `idx_sak_status(status)`, `idx_sak_saksbehandler_ident(saksbehandler_ident)`,
`idx_sak_behandlende_enhet(behandlende_enhet)` (saker listes per enhet).

Constraint — en tildelt sak har alltid navn (V20):

```sql
ALTER TABLE sak ADD CONSTRAINT chk_saksbehandler_navn_med_ident
  CHECK ((saksbehandler_ident IS NULL) = (saksbehandler_navn IS NULL));
```

Tilsvarende for beslutter (V23):

```sql
ALTER TABLE sak ADD CONSTRAINT chk_beslutter_navn_med_ident
  CHECK ((beslutter_ident IS NULL) = (beslutter_navn IS NULL));
```

`chk_saksbehandler_ulik_beslutter` fantes fra V12, men er fjernet i V20. En beslutter kan tildele
seg saken. Habiliteten sjekkes ved vedtak, se `sakslogg` under.

### `saksvilkar`

Vilkårsvurderingen for en sak (1:N, én rad per vilkår). Alle vilkår opprettes når saken opprettes
(`opprettVilkarForSak`). «Arbeidsforhold» og «Deltaker er enig» (`automatiskOppfylteVilkar`) opprettes
som oppfylt uten ident og tidspunkt, de andre som ikke vurdert. V38 fylte ut de to for eksisterende
saker der vilkåret var urørt. Frontend viser taggen «Automatisk» til saksbehandler lagrer en vurdering,
se `automatisk_vilkarsvurdering.md`. Tabellen hadde én kolonne per vilkår i V12, og ble bygget om til én
rad per vilkår i V19.

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `sak_id` | UUID | PK, FK → `sak(sak_id)` ON DELETE CASCADE | Saken vilkåret gjelder. Slettes med saken. |
| `vilkar_id` | TEXT | PK | Vilkåret, se `Vilkar`. |
| `godkjent` | BOOLEAN | NULL | Om vilkåret er oppfylt. `NULL` betyr «ikke vurdert ennå». |
| `notat` | TEXT | NULL | Saksbehandlers begrunnelse for vurderingen. |
| `vurdert_tidspunkt` | TIMESTAMPTZ | NULL | Når vilkåret sist ble vurdert. |
| `vurdert_av_ident` | TEXT | NULL | NAV-identen til den som vurderte vilkåret. Null når systemet vurderte det eller vilkåret ikke er vurdert. |

### `sakslogg`

Hendelseslogg / audit trail for en sak (1:N). Både saksbehandlere, besluttere og systemet skriver
til loggen. Se også [`sakslogg.md`](sakslogg.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `sakslogg_id` | UUID | PK, default `gen_random_uuid()` | Teknisk id for loggposten. |
| `sak_id` | UUID | NOT NULL, FK → `sak(sak_id)` ON DELETE CASCADE | Saken hendelsen gjelder. |
| `utfort_av_rolle` | TEXT | NOT NULL | Rollen til den som utførte handlingen (`SAKSBEHANDLER` / `BESLUTTER` / `SYSTEM`). Se `AktorRolle`. |
| `utfort_av_ident` | TEXT | NULL | NAV-ident til den som utførte handlingen. Null når `utfort_av_rolle = SYSTEM`. |
| `notat` | TEXT | NULL | Teksten som vises i saksloggen, eventuelt med fritekst. |
| `utfort_at` | TIMESTAMPTZ | NOT NULL, default `now()` | Tidspunkt for hendelsen. |

`utfort_av_type` fantes i V12, men er fjernet i V17. Rollen `SYSTEM` erstatter den.

Indeks: `idx_sakslogg_sak_id(sak_id)`, `idx_sakslogg_sak_ident(sak_id, utfort_av_ident)`.

**Habilitet — beslutter kan ikke fatte vedtak på et foreløpig vedtak hen selv sendte til
beslutning.** Regelen gjelder vedtaket, ikke saken. Den som sendte saken til `TIL_BESLUTNING`, kan
ikke beslutte den. Andre som har vært saksbehandler på saken, kan. Slik blir ikke en sak stående
fordi den eneste beslutteren på jobb har vært innom den, og ingen kan omgå topartskontrollen ved å
få saken tildelt fram og tilbake. Regelen bygges sammen med vedtak, og implementeres i Kotlin
(sikkerhetskritisk).

**Alle saksbehandler-handlinger skal logges** med `utfort_av_rolle='SAKSBEHANDLER'` og
`utfort_av_ident`, fordi loggen er sporet for saken og viser hvem som sendte saken til beslutning.

### `saksnotat`

Interne arbeidsnotater på en sak (1:N), skrevet av saksbehandler eller beslutter. Bare forfatteren kan
endre eller slette et notat, og sletting fjerner raden. Arena-saker har ingen notater. Raden skrives
av handlerne for `SaksnotatOpprettet`, `SaksnotatEndret` og `SaksnotatSlettet`. Se
[`notat_i_saken.md`](notat_i_saken.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `notat_id` | UUID | PK | Lages av API-et og ligger i eventene. |
| `sak_id` | UUID | NOT NULL, FK → `sak(sak_id)` ON DELETE CASCADE | Saken notatet gjelder. |
| `tekst` | TEXT | NOT NULL | Fritekst, maks 1000 tegn. Kan ha personopplysninger og logges ikke. |
| `skrevet_av_ident` | TEXT | NOT NULL | Nav-ident til forfatteren. Brukes i eierskapssjekken. |
| `skrevet_av_navn` | TEXT | NOT NULL | Navnet til forfatteren da notatet ble skrevet. |
| `skrevet_av_rolle` | TEXT | NOT NULL | `SAKSBEHANDLER` eller `BESLUTTER`. Se `AktorRolle`. |
| `opprettet_at` | TIMESTAMPTZ | NOT NULL | Da notatet ble skrevet. |
| `endret_at` | TIMESTAMPTZ | NULL | Siste endring, null når notatet ikke er endret. |

Indeks: `idx_saksnotat_sak_id(sak_id, opprettet_at DESC)`.

### `sluttrapport`

Sluttrapportering for en sak (1:1 fra sak). Selve dokumentene ligger i `vedlegg` og kobles via
`vedlegg.sluttrapport_id` — det kan være flere vedlegg per rapport.

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `sluttrapport_id` | UUID | PK, default `gen_random_uuid()` | Teknisk id. Refereres av `sak.sluttrapport_id` og `vedlegg.sluttrapport_id`. |
| `status` | TEXT | NOT NULL, default `MOTTATT` | Rapportens status. |
| `opprettet` | TIMESTAMPTZ | NOT NULL, default `now()` | Når rapporten ble registrert. |

### `sak_retur`

Retur fra beslutter til saksbehandler i to-trinns kontroll (1:N). En sak kan returneres flere
ganger — hver retur er en egen rad, slik at hele historikken bevares. Skrives bare av handleren
`ReturnerForelopigVedtak`. Endret i V24, se [`beslutter_vedtak.md`](beslutter_vedtak.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `retur_id` | UUID | PK, default `gen_random_uuid()` | Teknisk id for returen. |
| `sak_id` | UUID | NOT NULL, FK → `sak(sak_id)` ON DELETE CASCADE | Saken som ble returnert. |
| `forelopig_vedtak_id` | BIGINT | NOT NULL, FK → `forelopig_vedtak(id)` | Versjonen av det foreløpige vedtaket som ble returnert. |
| `returnert_av_ident` | TEXT | NOT NULL | NAV-ident til beslutter som returnerte. |
| `returnert_av_navn` | TEXT | NOT NULL | Navnet til beslutteren, for visning. |
| `til_saksbehandler_ident` | TEXT | NULL | Saksbehandler saken gikk tilbake til. Null hvis usatt. |
| `aarsaker` | TEXT[] | NOT NULL, CHECK minst én, bare gyldige verdier | Returårsaker. Se `ReturArsak`. |
| `forklaring` | TEXT | NOT NULL, CHECK `char_length(forklaring) <= 1000` | Beslutters begrunnelse. Maks 1000 tegn. |
| `event_id` | BIGINT | NOT NULL, UNIQUE | Eventet som skrev raden. Gjør handleren idempotent. |
| `opprettet` | TIMESTAMPTZ | NOT NULL, default `now()` | Tidspunkt for returen, fra eventet. |

Indeks: `idx_sak_retur_sak_id(sak_id)`.

### `forelopig_vedtak`

Saksbehandlers foreløpige vedtak (innstilling) til beslutter (1:N). Hver innsending gir en ny
versjon, slik at innstillingen før en retur bevares. Skrives bare av handleren
`LagreForelopigVedtak`. Se [`forelopig_vedtak.md`](forelopig_vedtak.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `id` | BIGSERIAL | PK | Teknisk id. |
| `sak_id` | UUID | NOT NULL, FK → `sak(sak_id)` | Saken innstillingen gjelder. |
| `versjon` | INT | NOT NULL, UNIQUE med `sak_id` | 1 for første innsending, +1 per ny innsending etter retur. |
| `event_id` | BIGINT | NOT NULL, UNIQUE | Eventet som skrev raden. Gjør handleren idempotent. |
| `utfall` | TEXT | NOT NULL, CHECK | Se `ForelopigUtfall`. |
| `innvilget_belop` | INT | NULL, CHECK | Beløp i kroner. Påkrevd og > 0 ved innvilgelse, null ved avslag. |
| `tiltaksperiode_fra` | DATE | NULL, CHECK | Påkrevd ved innvilgelse, null ved avslag. |
| `tiltaksperiode_til` | DATE | NULL, CHECK | Påkrevd ved innvilgelse. Samme år som `tiltaksperiode_fra`, ikke før den. |
| `begrunnelse_deltaker` | TEXT | NOT NULL | Begrunnelse til deltaker. |
| `begrunnelse_arbeidsgiver` | TEXT | NULL, CHECK | Påkrevd ved `INNVILGE_REDUSERT` og `AVSLAA`. |
| `innstilt_av_ident` | TEXT | NOT NULL | NAV-ident til saksbehandler som sendte til beslutter. |
| `sendt_tidspunkt` | TIMESTAMPTZ | NOT NULL | Tidspunktet fra eventet. |
| `kostnadssted` | TEXT | NULL | Enhetsnummeret OeBS belaster ved innvilgelse, valgt av saksbehandler. Null ved avslag og for innstillinger fra før feltet fantes. Se [`kostnadssted_forelopig_vedtak.md`](kostnadssted_forelopig_vedtak.md). |

Indeks: `idx_forelopig_vedtak_sak_id(sak_id)`. Siste versjon er gjeldende innstilling.

### `vedtak`

Beslutters vedtak på søknaden (1:1). Skrives bare av handleren `FattVedtak`. Se
[`beslutter_vedtak.md`](beslutter_vedtak.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `id` | BIGSERIAL | PK | Teknisk id. |
| `sak_id` | UUID | NOT NULL, UNIQUE, FK → `sak(sak_id)` | Saken vedtaket gjelder. |
| `forelopig_vedtak_id` | BIGINT | NOT NULL, UNIQUE, FK → `forelopig_vedtak(id)` | Versjonen av det foreløpige vedtaket som ble godkjent. |
| `utfall` | TEXT | NOT NULL, CHECK `INNVILGET` eller `AVSLATT` | Vedtakets utfall, samme verdi som `sak.status`. |
| `fattet_av_ident` | TEXT | NOT NULL | NAV-ident til beslutter. Aldri lik `forelopig_vedtak.innstilt_av_ident`. |
| `fattet_av_navn` | TEXT | NOT NULL | Navnet til beslutteren, for visning. |
| `fattet_tidspunkt` | TIMESTAMPTZ | NOT NULL | Tidspunktet fra eventet. |
| `event_id` | BIGINT | NOT NULL, UNIQUE | Eventet som skrev raden. Gjør handleren idempotent. |

### `sak_bestilling`

Bestillingen til OeBS for et innvilget vedtak (V30), én rad per vedtak. Skrives bare av handleren
`BestillTilsagnIOebs`, i samme transaksjon som outbox-raden. Se
[`sette_av_penger_oebs_vedtak.md`](sette_av_penger_oebs_vedtak.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `id` | BIGSERIAL | PK | Teknisk id. |
| `sak_id` | UUID | NOT NULL, FK → `sak(sak_id)` ON DELETE CASCADE | Saken bestillingen gjelder. |
| `vedtak_id` | BIGINT | NOT NULL, UNIQUE, FK → `vedtak(id)` ON DELETE CASCADE | Vedtaket som utløste bestillingen. Hindrer dobbel bestilling. |
| `bestillingsnummer` | TEXT | NOT NULL, UNIQUE | `E-<saksnummer>-<løpenr>`, som sendt til OeBS. |
| `belop` | INT | NOT NULL, CHECK > 0 | Innvilget beløp fra `forelopig_vedtak`. |
| `periode_fra` | DATE | NOT NULL | Tiltaksperiodens start. |
| `periode_til` | DATE | NOT NULL, CHECK ≥ `periode_fra` | Tiltaksperiodens slutt, inklusiv. Meldingen til VALP bruker dagen etter. |
| `opprettet` | TIMESTAMPTZ | NOT NULL | Satt fra `vedtak.fattet_tidspunkt`. |

Indeks: `sak_bestilling_sak_id_idx(sak_id)`.

### `sak_faktura`

Fakturaen til OeBS for et godkjent refusjonsvedtak (V52), én rad per vedtak. Skrives bare av handleren
`FakturerRefusjonIOebs`, i samme transaksjon som outbox-raden og løpenummeret. Se
[`fakturere_oebs_refusjon_godkjent.md`](fakturere_oebs_refusjon_godkjent.md).

| Kolonne | Type | Constraints | Beskrivelse |
|---------|------|-------------|-------------|
| `id` | BIGSERIAL | PK | Teknisk id. |
| `sak_id` | UUID | NOT NULL, FK → `sak(sak_id)` ON DELETE CASCADE | Saken fakturaen gjelder. |
| `refusjonsvedtak_id` | BIGINT | NOT NULL, UNIQUE, FK → `refusjonsvedtak(id)` ON DELETE CASCADE | Vedtaket som utløste fakturaen. Hindrer dobbel utbetaling. |
| `bestillingsnummer` | TEXT | NOT NULL | Bestillingen fakturaen gjelder, fra `sak_bestilling`. |
| `fakturanummer` | TEXT | NOT NULL, UNIQUE | `<bestillingsnummer>-<løpenr>`, som sendt til OeBS. |
| `belop` | INT | NOT NULL, CHECK > 0 | Godkjent beløp i hele kroner. |
| `periode_fra` | DATE | NOT NULL | Fra bestillingen. |
| `periode_til` | DATE | NOT NULL | Fra bestillingen, inklusiv. Meldingen til VALP bruker dagen etter. |
| `gjor_opp_bestilling` | BOOLEAN | NOT NULL | Om fakturaen gjør opp bestillingen. Alltid `true` i dag. |
| `event_id` | BIGINT | NOT NULL | Eventet som skrev raden. |
| `opprettet` | TIMESTAMPTZ | NOT NULL DEFAULT now() | Når raden ble skrevet. |

Indeks: `idx_sak_faktura_sak(sak_id)`.

## Endringer i eksisterende tabeller

### `refusjonskrav`

- `sak_id` er påkrevd og peker på `sak`, med sletting via saken.
  `soknad_id` ble fjernet i V33.
- V44 fjerner unikhetsregelen på `sak_id` og legger til indeksen
  `idx_refusjonskrav_nyeste(sak_id, opprettet DESC, id DESC)`.
- Hver innsending får en egen rad. Nyeste rad etter `opprettet DESC, id DESC`
  er gjeldende krav. Tidligere krav og beløp beholdes. Filene til avviste krav
  slettes ved ny innsending.
- Vurderingen lagres i nullable felter: `arsaker TEXT[]`, `begrunnelse TEXT`,
  `vurdert_av_ident TEXT`, `vurdert_av_navn TEXT` og
  `vurdert_tidspunkt TIMESTAMPTZ`. Beskjeden er forhåndsdefinert, ikke fritekst.
  Se [`ny_innsending_refusjonskrav.md`](ny_innsending_refusjonskrav.md).
- V45 legger til `beslutter_ident`, `beslutter_navn` og `beslutter_tildeling_event_id`. Beslutteren
  lagres på kravet, ikke på saken. Se [`godkjenn_refusjonskrav.md`](godkjenn_refusjonskrav.md).
- V51 døper `belop_ore` om til `belop` og gjør om refusjonsbeløpene fra øre til hele kroner.
  Kolonnen er `INT`, som `godkjent_belop`. Se [`belop_hele_kroner.md`](belop_hele_kroner.md).
- Tabellnavnet beholdes (`refusjonskrav`) for å unngå kodeendringer i `RefusjonskravTable`.

### `forelopig_refusjonsvurdering`, `refusjonsvedtak` og `refusjon_retur` (V45)

- `forelopig_refusjonsvurdering`: én rad per innsending til beslutter, med `versjon` per krav,
  `utfall`, `godkjent_belop` (hele kroner) og hvem som sendte.
- V45 inkluderer `begrunnelse_arbeidsgiver TEXT`. Den er null ved `GODKJENN` og påkrevd
  med 1 til 4000 tegn etter trimming ved `GODKJENN_REDUSERT`. Migreringen åpner også
  for `GODKJENN_REDUSERT` i utfallsreglene på vurderingen og vedtaket.
- `refusjonsvedtak`: beslutters godkjenning, én rad per krav. Peker på vurderingsversjonen som ble
  godkjent, og beholder utfall og godkjent beløp fra denne.
  Lesemodellen og API-et eksponerer vedtakets eget utfall. Godkjentvisningen og brevet bruker
  vedtakets utfall og beløp, ikke utfallet fra den foreløpige vurderingen.
- `refusjon_retur`: én rad per retur, med `aarsaker` (`ReturArsak`) og `forklaring`.
- Alle tre peker på `refusjonskrav` og skrives av eventhandlere. Se
  [`godkjenn_refusjonskrav.md`](godkjenn_refusjonskrav.md) og
  [`godkjenn_refusjonskrav_redusert.md`](godkjenn_refusjonskrav_redusert.md).
- `RefusjonskravSendtTilBeslutter` inneholder beløpsgrunnlaget, utfallet og begrunnelsen.
  `RefusjonskravGodkjent` inneholder godkjent beløp og utfall, slik at handlerne ikke
  trenger å slå opp utfallet i projeksjoner.
- `GodkjennRefusjonskrav` publiserer `RefusjonsvedtakLagret` med `refusjonsvedtak.id` når vedtaket
  er lagret. Den fakturerer i OeBS og skriver `sak_faktura`.

### `vedlegg`

- **Legges til:** `sluttrapport_id UUID` (FK → `sluttrapport(sluttrapport_id)` ON DELETE
  CASCADE), med indeks `idx_vedlegg_sluttrapport_id`.

## Enums

Alle lagres som `TEXT` i databasen og valideres i Kotlin.

### `Saksstatus` (`sak.status`)

| Verdi | Betydning |
|-------|-----------|
| `OPPRETTET` | Sak dannet fra innvilget søknad. |
| `UNDER_BEHANDLING` | Saksbehandler jobber med saken. |
| `TIL_BESLUTNING` | Sendt til beslutter for godkjenning (foreløpig vedtak i `foreslatt_utfall`). |
| `INNVILGET` | Vedtak: bistand innvilget (godkjent av beslutter). |
| `AVSLATT` | Vedtak: avslag (godkjent av beslutter). |
| `AVSLUTTET` | Sluttrapport mottatt / refusjon utbetalt — saken lukket. |

Flyt: `OPPRETTET` → (saksbehandler tilordner seg) `UNDER_BEHANDLING` → (sender til godkjenning)
`TIL_BESLUTNING` → beslutter godkjenner → `INNVILGET`/`AVSLATT`, **eller** beslutter returnerer →
`UNDER_BEHANDLING` (+ rad i `sak_retur`). `INNVILGET`/`AVSLATT` → `AVSLUTTET`.

Bygd: `UNDER_BEHANDLING` → `TIL_BESLUTNING` (foreløpig vedtak, se
[`forelopig_vedtak.md`](forelopig_vedtak.md)), og `TIL_BESLUTNING` → `INNVILGET`/`AVSLATT` eller
tilbake til `UNDER_BEHANDLING` (se [`beslutter_vedtak.md`](beslutter_vedtak.md)). `AVSLUTTET` er
ikke bygd ennå.

### Oppgavetype

Oppgavetypen lagres ikke. Backend utleder den av `sak.status` og om saken har en rad i
`sak_retur` (`oppgavetype` i `saksbehandling/Oppgavetype.kt`). Rollen er den som kan ta oppgaven
(`Oppgavetype.rolle`, speilet i `rolleForOppgave` i frontend):

| Status | Oppgavetype | Rolle |
|--------|-------------|-------|
| `OPPRETTET`, `UNDER_BEHANDLING` uten retur | `SOKNAD` | `SAKSBEHANDLER` |
| `UNDER_BEHANDLING` med retur | `SOKNAD_RETUR` | `SAKSBEHANDLER` |
| `TIL_BESLUTNING` | `SOKNAD_BESLUTTER` | `BESLUTTER` |
| `INNVILGET`, `AVSLATT`, `AVSLUTTET` | Ingen | Ingen |
| `INNVILGET` med ventende sluttrapport eller refusjonskrav | `SLUTTRAPPORT`, `REFUSJON` eller `REFUSJON_RETUR` (se under) | `SAKSBEHANDLER` |
| `INNVILGET` med nyeste refusjonskrav `TIL_BESLUTNING` | `REFUSJON_BESLUTTER` | `BESLUTTER` |

En innvilget sak har høyst én saksbehandleroppgave
(`saksbehandleroppgaveForInnsendinger`). Nyeste sluttrapport og nyeste krav avgjør:

| Sluttrapport | Refusjonskrav | Oppgave |
|---|---|---|
| `MOTTATT` | ingen, `NY_INNSENDING_KREVES` eller `KONTROLLERT` | `SLUTTRAPPORT` |
| `MOTTATT` | `MOTTATT` | den som kom først, sluttrapporten ved likt tidspunkt |
| ingen, `NY_INNSENDING_KREVES` eller `BEKREFTET` | `MOTTATT` | `REFUSJON` |
| `BEKREFTET` | `KONTROLLERT` | `REFUSJON`, eller `REFUSJON_RETUR` med rad i `refusjon_retur` |
| ingen eller `NY_INNSENDING_KREVES` | `KONTROLLERT` | ingen |

Se [`kontroll_refusjonskrav_oppgaver.md`](kontroll_refusjonskrav_oppgaver.md).

Saksbehandler kan bare tildeles saker med oppgavetype som har rollen
`SAKSBEHANDLER`. Andre statuser gir 409 `SAK_UGYLDIG_STATUS`.

Se [`listevisning.md`](listevisning.md) og
[`tildeling_detaljvisning.md`](tildeling_detaljvisning.md).

### `ForelopigUtfall` (`forelopig_vedtak.utfall`)

| Verdi | Betydning | `foreslatt_utfall` |
|-------|-----------|--------------------|
| `INNVILGE` | Innvilge søknadssummen. | `INNVILGET` |
| `INNVILGE_REDUSERT` | Innvilge et lavere beløp enn søknadssummen. | `INNVILGET` |
| `AVSLAA` | Avslå søknaden. | `AVSLATT` |

### `KildeTilBehandling` (`sak.kilde_til_behandling`)

| Verdi | Betydning |
|-------|-----------|
| `EKSPERTBISTAND` | Vårt saksbehandlingssystem |
| `ARENA` | Opprettet fra Arena-integrasjon. |

### `AktorRolle` (`sakslogg.utfort_av_rolle`)

Rollen aktøren hadde ved handlingen. Alltid satt.

| Verdi | Betydning |
|-------|-----------|
| `SAKSBEHANDLER` | Saksbehandler som utreder saken. |
| `BESLUTTER` | Beslutter som fatter/godkjenner vedtak. |
| `SYSTEM` | Handling utført automatisk av systemet (`utfort_av_ident` er null). |

### `Vilkar` (`saksvilkar.vilkar_id`)

`OpprettSak` lager én rad per vilkår når en sak med kilde `EKSPERTBISTAND` opprettes. Saker med kilde `ARENA` har ingen vilkårsrader (vilkårene vurderes i Arena). Nye verdier krever ingen migrering, men eksisterende `EKSPERTBISTAND`-saker får ikke rader for dem. Manglende rader vises som ikke vurdert og kan ikke vurderes (404), så slike saker kan ikke sendes til beslutning. Se `nye_vilkar_og_lasing_ved_beslutning.md`.

| Verdi | Betydning |
|-------|-----------|
| `DELTAKER_HAR_ARBEIDSFORHOLD` | Den ansatte har aktivt arbeidsforhold hos arbeidsgiveren. |
| `FYLLES_UT_I_SAMRAD_GODKJENT` | Søknaden er fylt ut i samråd med den ansatte. |
| `ARBEIDSGIVER_HAR_PROVD_TILRETTELEGGING` | Ordinær tilrettelegging er prøvd før ekspertbistand. |
| `DELTAKER_HAR_SYKEFRAVAERSHISTORIKK` | Det finnes relevant sykefraværshistorikk. |
| `EKSPERT_HAR_KOMPETANSE` | Eksperten har nødvendig og relevant kompetanse. |
| `DELTAKER_DELTAR_IKKE_I_ANDRE_ARBEIDSMARKEDSTILTAK` | Deltakeren deltar ikke i andre arbeidsmarkedstiltak. |
| `DELTAKER_HAR_IKKE_MOTTATT_EKSPERTBISTAND` | Deltakeren har ikke tidligere fått tilskudd til ekspertbistand for samme problemstilling. |
| `EKSPERTBISTAND_FOLGER_FORSKRIFTEN` | Innholdet i ekspertbistanden følger §§ 3 og 4 i forskriften. |

### `ReturArsak` (`sak_retur.aarsaker`)

| Verdi | Betydning |
|-------|-----------|
| `FEIL_REGELFORSTAELSE` | Feil i regelforståelsen. |
| `FEIL_FAKTA` | Feil i faktagrunnlaget. |
| `ANNET` | Annen årsak — se `forklaring`. |

### `Refusjonsstatus` (`refusjonskrav.status`)

`RefusjonskravStatuskode` har `MOTTATT`, `KONTROLLERT`, `NY_INNSENDING_KREVES`, `TIL_BESLUTNING`
og `GODKJENT`.
Ingen rad betyr at kravet ikke er mottatt. Dokumentkontroll og godkjenning endrer ikke sakens
status, som blir stående `INNVILGET`.

Flyt: `MOTTATT` → (dokumentkontroll, «Ja») `KONTROLLERT` → (saksbehandler godkjenner, krever
bekreftet sluttrapport) `TIL_BESLUTNING` → beslutter godkjenner → `GODKJENT`, **eller** beslutter
returnerer → `KONTROLLERT` (+ rad i `refusjon_retur`). `MOTTATT` eller `KONTROLLERT` →
`NY_INNSENDING_KREVES` ved dokumentkontroll. Arbeidsgiver ser `KONTROLLERT` og `TIL_BESLUTNING`
som `MOTTATT`.

### `Sluttrapportstatus` (`sluttrapport.status`)

Default `MOTTATT`.

## ER-oversikt

```
soknad 1 ──── 1 sak 1 ──── N saksvilkar
                 │ 1
                 ├──── N sakslogg
                 │ 1
                 ├──── N saksnotat
                 │ 1
                 ├──── N sak_retur              (via sak_retur.sak_id)
                 │ 1
                 ├──── N forelopig_vedtak       (via forelopig_vedtak.sak_id)
                 │ 1
                 ├──── 0..1 vedtak              (via vedtak.sak_id)
                 │ 1
                 ├──── N refusjonskrav        (via refusjonskrav.sak_id)
                 │ 1
                 ├──── N sak_faktura          (via sak_faktura.sak_id, én per refusjonsvedtak)
                 │ 1
                 └──── 0..1 sluttrapport        (via sak.sluttrapport_id)
                                │ 1
                                └──── N vedlegg (via vedlegg.sluttrapport_id)
```

## Migrasjon

- Implementeres som Flyway-migrasjon `V12__legg_til_sak.sql` (neste ledige versjon etter `V11`).
- **Additiv (expand-steg):** oppretter kun nye, tomme tabeller (`sluttrapport`, `sak`,
  `saksvilkar`, `sakslogg`, `sak_retur`) og legger til nullbar `vedlegg.sluttrapport_id`. Ingen
  eksisterende data endres eller slettes, ingen kolonner droppes — trygt i prod.
- **Utsatt (contract-steg):** `refusjonskrav.soknad_id` droppes IKKE i `V12` (se `refusjonskrav`
  over). Krever kodeomlegging i `RefusjonDb` først, deretter egen contract-migrasjon.
- `V19__saksvilkar_rad_per_vilkar.sql` sletter `saksvilkar` og oppretter den på nytt med én rad
  per vilkår. Tabellen var tom fordi ingen kode skrev til den. Vilkårsradene opprettes av
  `OpprettSak` for nye saker og av `SakProjection` (`Sak-v3`), som kjøres på nytt og også gir vilkår
  til eksisterende saker.

### Rollback

Trygt fordi de **nye** tabellene (`sak`, `saksvilkar`, `sakslogg`, `sak_retur`, `sluttrapport`)
er tomme ved rollback, og endringene på eksisterende tabeller berører kun nye/tomme kolonner:

- `vedlegg.sluttrapport_id` — kolonnen ble innført i denne migrasjonen, så `DROP COLUMN` fjerner
  bare nye data. Øvrige `vedlegg`-kolonner er urørt.
- `refusjonskrav.soknad_id` — gjenopprettes som tom kolonne. Trygt kun fordi `refusjonskrav`
  ikke har produksjonsdata (jf. Migrasjon over); ved eksisterende data ville de gamle
  `soknad_id`-koblingene gått tapt.

⚠️ `soknad` og andre eksisterende tabeller røres ikke av denne rollbacken.

```sql
DROP TABLE IF EXISTS sakslogg, saksvilkar, sak_retur CASCADE;
ALTER TABLE sak DROP CONSTRAINT IF EXISTS fk_sak_sluttrapport;
DROP TABLE IF EXISTS sak CASCADE;
DROP TABLE IF EXISTS sluttrapport CASCADE;
ALTER TABLE vedlegg DROP COLUMN IF EXISTS sluttrapport_id;
ALTER TABLE refusjonskrav ADD COLUMN soknad_id UUID;
```
