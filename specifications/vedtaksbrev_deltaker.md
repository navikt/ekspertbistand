# Journalfør og send vedtaksbrevet til deltakeren

Trello:

- Kort 599, [Varsle deltaker om vedtak i ny løsning](https://trello.com/c/QA5bXVrf/599-varsle-deltaker-om-vedtak-i-ny-l%C3%B8sning)
  (kort-ID `6aab96635bae2266d1c1396f`)
- Kort 646, [Journalfør vedtaksbrev til deltaker](https://trello.com/c/4qcIiWBB/646-journalf%C3%B8r-vedtaksbrev-til-deltaker)
  (kort-ID `6acf883ddd0f8aa5b04e488c`)

Henger sammen med:

- [journalfor_vedtaksbrev_arbeidsgiver.md](journalfor_vedtaksbrev_arbeidsgiver.md).
  Vedtaksbrevet til arbeidsgiveren journalføres på `VedtakFattet` i
  `JournalfoerVedtaksbrevArbeidsgiver`. Det er mønsteret for journalføringen her.
- [journalforing_soknad_deltaker.md](journalforing_soknad_deltaker.md) og
  [varsle_deltaker_soknad_innsendt.md](varsle_deltaker_soknad_innsendt.md).
  Kopien av søknaden journalføres på personmappen og sendes med dokdist. Det er
  mønsteret for distribusjonen her. `DokDistClient`, `Bruker.fnr` og
  `AvsenderMottaker.fnr` finnes fra før.
- [forelopig_vedtak_brev.md](forelopig_vedtak_brev.md). Malene for deltakeren
  (`vedtakDeltakerInnvilget`, `vedtakDeltakerInnvilgetRedusert` og
  `vedtakDeltakerAvslag`) finnes fra før og brukes i forhåndsvisningen.

## Mål

Når beslutteren har fattet vedtaket i ny saksbehandling, skal deltakeren få
vedtaksbrevet:

1. **Journalføring (kort 646).** Backend lager vedtaksbrevet til deltakeren som
   PDF og journalfører det som utgående og ferdigstilt på personmappen til
   deltakeren. Det gjelder alle tre utfall: innvilget, innvilget med redusert
   beløp og avslått.
2. **Utsending (kort 599).** Journalposten sendes med dokdist med
   distribusjonstype `VEDTAK`. Dokdist velger kanal ut fra KRR (digitalt eller
   papirbrev), og brevet vises under «Dine saker» på nav.no.

Journalføringen vises i saksloggen. Utsendingen kvitteres bare i eventloggen
(Anders, 2026-12-02).

## Beslutninger og innspill

| Kilde | Innhold |
|-------|---------|
| Kort 599, kommentar fra Ken, 2026-10-25 | Vi varsler deltakeren med dokdist (`distribuerJournalpost`), slik Team Tiltak gjør for vedtak. Vi bruker ikke brukervarsler på Min side. Dokdist velger kanal etter KRR, også papirbrev. |
| Kort 599, kommentar fra Ken, 2026-10-25 | Ved vedtak (først når ny saksbehandling er live): vedtaksbrevet journalføres som utgående til deltakeren og sendes med dokdist, med distribusjonstype `VEDTAK`. |
| Kort 599, kommentar fra Ken, 2026-10-25 | Handleren sender når journalposten er ferdigstilt, med distribusjonstidspunkt `KJERNETID`, og lagrer bestillingsId. Svarer dokdist 409, er journalposten allerede sendt. Det regnes som suksess, så et nytt forsøk gir ikke dobbel utsending. |
| Kort 599, sjekkliste | Avklart: deltakere som har reservert seg mot digital kommunikasjon, får brevet i posten. Dokdist håndterer det. |
| Kort 599, beskrivelse | Etterlevelse (EL_KOM, krav 204): deltakeren skal varsles, og varsles på nytt hvis meldingen ikke er åpnet. |
| Kort 646, beskrivelse | Vedtaksbrevet til deltakeren skal journalføres når vedtaket er fattet. Henger sammen med kort 563 (`3moZGD2U`), og er skilt ut fra kort 476 (`4kkrg41a`). |
| Anders, 2026-11-30 | Kopien av søknaden til deltakeren er løst (kort 675 og 676). Denne spec-en gjelder bare vedtaket. |
| Anders, 2026-11-10 (`varsle_deltaker_soknad_innsendt.md`) | `bestillendeFagsystem` og `dokumentProdApp` er `EKSPERTBISTAND`. Ekspertbistand har tilgang til dokdistfordeling i dev og prod. Vi sender ikke navnet på mottakeren, fordi dokarkiv henter det fra PDL når `idType` er `FNR`. |
| `navikt/dokdistdittnav`, [`OppgaveMapper`](https://github.com/navikt/dokdistdittnav/blob/master/qdist010/src/main/java/no/nav/dokdistdittnav/qdist010/minsidevarsling/OppgaveMapper.java), lest 2026-11-30 | For `VEDTAK` (og `VIKTIG`) lager dokdist en oppgave på Min side med eksternt varsel på e-post eller SMS. Teksten er: «Du har fått et vedtak som gjelder {tittel}. Les vedtaket i dokumentarkivet. Hvis du ikke åpner og leser dokumentet, vil vi sende det til deg i posten.» Tittelen på journalposten havner altså i varselet. `ANNET` gir ikke en oppgave. |
| Anders, 2026-11-30 | Dokdist dekker kravet om nytt varsel godt nok for oss (etterlevelse, EL_KOM krav 204). Vi lager ikke egen revarsling. |
| Anders, 2026-11-30 | Journalposten til deltakeren har tittelen «Vedtak om tilskudd til ekspertbistand» for alle utfall. Tittelen skal være lett å endre senere. |
| Anders, 2026-11-30 | 400 og 410 fra dokdist gir `transientError`, som for kopien av søknaden. |
| Anders, 2026-12-02 | `DistribuerVedtaksbrevDeltaker` publiserer ikke `SakOppdatert`. Utsendingen skrives ikke i saksloggen. |

Kort 646 har ingen kommentarer, sjekklister eller vedlegg. Kort 599 har ingen
vedlegg. Ingen av kortene har Figma-skisser, og det er ikke UI-arbeid.

### Valg i spec-en

Disse er ikke avklart på kortene. De er valgt her og kan endres ved review:

- **To handlere og to eventer, som for kopien av søknaden.**
  `JournalfoerVedtaksbrevDeltaker` lytter på `VedtakFattet` og publiserer
  `VedtaksbrevDeltakerJournalfoert`. `DistribuerVedtaksbrevDeltaker` lytter på
  den og publiserer `VedtaksbrevDeltakerDistribuert`. Da prøves journalføring og
  utsending på nytt hver for seg, og en feil hos dokdist gir ikke en ny PDF.
- **Journalføringen følger `JournalfoerVedtaksbrevArbeidsgiver`.** Brevet bygges
  bare fra `VedtakFattet`, med `vedtaksbrevData(..., mottaker = DELTAKER)`.
  Handleren sjekker med `hentVedtakUtfallForEvent` og `vedtakKanFattes` at
  `FattVedtak` godtok eventen. Et vedtak som ble avvist, gir ikke et brev.
- **Brevet sladdes ikke.** Det går til personmappen og til deltakeren selv.
  Tilgangskontrollen på person gjelder der. Det samme gjelder kopien av
  søknaden.
- **Tittel «Vedtak om tilskudd til ekspertbistand» for alle utfall** (Anders,
  2026-11-30). Tittelen vises i varselet fra dokdist: «Du har fått et vedtak som
  gjelder Vedtak om tilskudd til ekspertbistand». Den ligger i én konstant,
  `VEDTAKSBREV_DELTAKER_TITTEL` i `JournalfoerVedtaksbrevDeltaker.kt`, så den er
  lett å endre. Brevet til arbeidsgiveren beholder sine titler.
- **`eksternReferanseId = "<soknadId>-vedtaksbrev-deltaker"`.** Det er ett
  vedtak per søknad, og verdien er ulik journalposten til arbeidsgiveren.
- **`VedtaksbrevDeltakerJournalfoert` har brevet som `VedtaksbrevDomain`**, slik
  `VedtaksbrevArbeidsgiverJournalfoert` har. Da står det i eventloggen hva
  deltakeren fikk, og brevet kan bygges på nytt uten oppslag.
- **Eventen har ikke fødselsnummeret.** Distribusjonen trenger bare
  `journalpostId`. Dokdist finner mottakeren på journalposten.
- **Saksloggen via `SakOppdatert`** (`SYSTEM`), publisert i samme transaksjon
  som eventen: «Vedtaksbrev til deltaker journalført». Utsendingen får ingen
  post i saksloggen (Anders, 2026-12-02).
- **Guarden settes i samme transaksjon som eventene**, som i
  `JournalfoerVedtaksbrevArbeidsgiver`. `DistribuerSoknadKopiDeltaker` setter
  den etter transaksjonen. Det endres ikke her.
- **Registreres i alle miljøer, uten feature toggle.** `VedtakFattet`
  publiseres bare fra `BeslutterApi`, og saksrutene er ikke åpnet i prod. Det
  følger `JournalfoerVedtaksbrevArbeidsgiver`.

## Avgrensning

- Kopien av søknaden til deltakeren. Den er løst (kort 675 og 676).
- Varsler om andre hendelser i saken enn vedtaket (kort 599: «Andre hendelser i
  saken kommer senere»).
- Endelig ordlyd i malene for deltakeren. Fag kvalitetssikrer
  (`forelopig_vedtak_brev.md`).
- Vedtak i Arena-saker. `VedtakFattet` publiseres bare for kilde
  `EKSPERTBISTAND`.
- Vedtak som er fattet før dette er i prod. Vi sender ikke bakover i tid.
- Å endre `DistribuerSoknadKopiDeltaker`.

## Tilnærming

🔴 Rød sone: personopplysninger og vedtak. At brevet går til riktig person, med
riktig utfall og bare én gang, må kontrolleres manuelt i review.

### 1. `JournalfoerVedtaksbrevDeltaker` (kort 646)

Lytter på `VedtakFattet`. Registreres etter `JournalfoerVedtaksbrevArbeidsgiver`.
`id = "Journalfoer vedtaksbrev deltaker"`.

1. Guard på `vedtaksbrev_deltaker_journalfoert`. Er den satt, `success()`.
2. I transaksjon: `hentVedtakUtfallForEvent(event.id)`. Er den null, gir det
   `transientError` når `vedtakKanFattes(data)`, ellers `unrecoverableError` uten
   journalføring.
3. Utenfor transaksjon, bare med data fra eventen:
   - `vedtaksbrevData(..., mottaker = DELTAKER, dato = tidspunkt)`, med de samme
     verdiene som brevet til arbeidsgiveren. Begrunnelsen blir
     `vedtak.begrunnelseDeltaker`.
   - `dokumentService.genererVedtaksbrevPdf(utfall, Mottaker.DELTAKER, brevdata)`.
     Feil gir `transientError`.
   - `dokArkivClient.opprettOgFerdigstillJournalpost(...)`:

     | Felt | Verdi |
     |------|-------|
     | `journalposttype` | `UTGAAENDE` |
     | `bruker` | `Bruker.fnr(soknad.ansatt.fnr)` |
     | `avsenderMottaker` | `AvsenderMottaker.fnr(soknad.ansatt.fnr)` |
     | `tittel` | `VEDTAKSBREV_DELTAKER_TITTEL` |
     | `sak` | Søknadens `FagSak` (`FagsakIdService`) |
     | `eksternReferanseId` | `"<soknadId>-vedtaksbrev-deltaker"` |
     | `tema`, `behandlingstema`, `journalfoerendeEnhet`, `brevkode`, `kanal` | Som i dag (`TIL`, `ab0423`, `9999`, `nav_tiltak_ekspertbistand`, `NAV_NO`) |

     Feil eller ikke ferdigstilt gir `transientError`.
4. I én transaksjon: publiser `VedtaksbrevDeltakerJournalfoert` og
   `SakOppdatert`, og sett guarden. Feil gir `rollback()` og `transientError`.

Ingen suspend-kall inne i `transaction {}`. Innholdet i brevet logges ikke.

Duplikatkoden mot `JournalfoerVedtaksbrevArbeidsgiver` (byggingen av
`vedtaksbrevData` fra `VedtakFattet`) trekkes ut i en felles funksjon i
`Vedtaksbrev.kt`, med mottaker som parameter.

### 2. `VedtaksbrevDeltakerJournalfoert`

```kotlin
@Serializable
@SerialName("vedtaksbrevDeltakerJournalfoert")
data class VedtaksbrevDeltakerJournalfoert(
    val sakId: String,
    val soknadId: String,
    val utfall: VedtakDomain.Utfall,
    val vedtaksbrev: VedtaksbrevDomain,
    val journalpostId: String,
    val dokumentInfoId: String,
    val tidspunkt: Instant,
) : EventData {
    override val aggregateRootId: String get() = soknadId
}
```

- `journalpostId` og `dokumentInfoId` er `String`, som i
  `VedtaksbrevArbeidsgiverJournalfoert`.
- KDoc: publisert av `JournalfoerVedtaksbrevDeltaker`, konsument
  `DistribuerVedtaksbrevDeltaker`. Deltakerens navn og begrunnelsen kan ha
  helseopplysninger og skal ikke logges utenfor teamLog.

### 3. `DistribuerVedtaksbrevDeltaker` (kort 599)

Lytter på `VedtaksbrevDeltakerJournalfoert`.
`id = "Distribuer vedtaksbrev deltaker"`.

1. Guard på `vedtaksbrev_deltaker_distribuert`. Er den satt, `success()`.
2. `dokDistClient.distribuerJournalpost(...)`:

   | Felt | Verdi |
   |------|-------|
   | `journalpostId` | `event.data.journalpostId` |
   | `distribusjonstype` | `VEDTAK` |
   | `distribusjonstidspunkt` | `KJERNETID` |
   | `bestillendeFagsystem`, `dokumentProdApp` | `EKSPERTBISTAND` (som i klienten i dag) |

   409 gir suksess med bestillingsId fra svaret (`DokDistClient`). Andre feil
   gir `transientError`.
3. I én transaksjon: publiser `VedtaksbrevDeltakerDistribuert` og sett guarden.
   Ingen `SakOppdatert`.

```kotlin
@Serializable
@SerialName("vedtaksbrevDeltakerDistribuert")
data class VedtaksbrevDeltakerDistribuert(
    val sakId: String,
    val soknadId: String,
    val journalpostId: String,
    val bestillingsId: String,
    val tidspunkt: Instant,
) : EventData {
    override val aggregateRootId: String get() = soknadId
}
```

Ingen handler lytter på den. Den får en no-op-handler,
`VedtaksbrevDeltakerDistribuertNoop`, som `SoknadKopiDeltakerDistribuertNoop`.

### 4. Oppsett og dokumentasjon

- `Events.kt`: de to nye eventene med KDoc, registrere handlerne og no-op-handleren,
  og legge `JournalfoerVedtaksbrevDeltaker` til i konsumentlisten på
  `VedtakFattet`.
- `event/event-flow.md`: genereres på nytt med `EventFlowDiagram`.
- `LocalApplication`: ingen endring. Mockene for `DokArkivClient` og
  `DokDistClient` finnes fra før.
- `beslutter_vedtak.md` peker på kort 599 for varsling av deltakeren. Ingen
  endring.

### 5. Tester

Med `testApplicationWithDatabase` og mønsteret fra
`JournalfoerVedtaksbrevArbeidsgiverTest` og `DistribuerSoknadKopiDeltakerTest`.

**`JournalfoerVedtaksbrevDeltakerTest`:**

- Hvert av de tre utfallene gir riktig mal for deltakeren, riktig tittel,
  `UTGAAENDE`, `bruker` og `avsenderMottaker` med fødselsnummeret til
  deltakeren, og `eksternReferanseId` med `-vedtaksbrev-deltaker`. Malene til
  deltakeren har ingen hilsen, så enhet og saksbehandler vises ikke.
- Begrunnelsen i brevet er `begrunnelseDeltaker`, ikke
  `begrunnelseArbeidsgiver`.
- Kode 6 og 7: navnet er ikke sladdet.
- Brevdato er `VedtakFattet.tidspunkt`.
- Én `VedtaksbrevDeltakerJournalfoert` og én `SakOppdatert` i køen.
- Vedtak ikke lagret, men kan fattes: `transientError`. Kan ikke fattes:
  `unrecoverableError` uten journalføring.
- Feil fra Gotenberg eller dokarkiv, eller journalpost som ikke er ferdigstilt:
  `transientError`, ingen eventer.
- Nytt forsøk etter suksess: ingen nye kall og ingen nye eventer.

**`DistribuerVedtaksbrevDeltakerTest`:**

- Riktige felt mot dokdist (`VEDTAK`, `KJERNETID`, journalpostId).
- `VedtaksbrevDeltakerDistribuert` med bestillingsId, og ingen andre eventer i
  køen.
- 409 fra dokdist gir suksess.
- Andre feil fra dokdist gir `transientError` og ingen eventer.
- Nytt forsøk etter suksess: ingen nye kall.

**Ellers:**

- `JournalfoerVedtaksbrevArbeidsgiverTest` er grønn etter uttrekket i
  `Vedtaksbrev.kt`.
- `TestEventData.allEventSamples` og `EventDataAggregateRootIdTest`: de nye
  eventene.

## Delproblemer

1. **Journalføring (kort 646):** felles brevbygging i `Vedtaksbrev.kt`,
   `JournalfoerVedtaksbrevDeltaker`, `VedtaksbrevDeltakerJournalfoert` med en
   midlertidig no-op-handler, og tester.
2. **Utsending (kort 599):** `DistribuerVedtaksbrevDeltaker`,
   `VedtaksbrevDeltakerDistribuert` med no-op-handler, fjerne den midlertidige
   no-op-handleren fra steg 1, `event-flow.md` og tester.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `backend/.../event/handlers/JournalfoerVedtaksbrevDeltaker.kt` | Ny |
| `backend/.../event/handlers/DistribuerVedtaksbrevDeltaker.kt` | Ny |
| `backend/.../event/handlers/JournalfoerVedtaksbrevArbeidsgiver.kt` | Bruker den felles brevbyggingen |
| `backend/.../saksbehandling/Vedtaksbrev.kt` | Felles brevbygging og tittel fra `VedtakFattet` |
| `backend/.../event/Events.kt` | To nye eventer, KDoc, registrering og no-op-handler |
| `backend/.../event/event-flow.md` | Generert |
| `backend/src/test/.../JournalfoerVedtaksbrevDeltakerTest.kt` | Ny |
| `backend/src/test/.../DistribuerVedtaksbrevDeltakerTest.kt` | Ny |
| `backend/src/test/.../TestEventData.kt`, `EventDataAggregateRootIdTest.kt` | Nye eventer |

## Kanttilfeller og feilmodus

- **Nytt forsøk etter journalføring, før eventen er publisert.** Dokarkiv svarer
  409 med samme journalpost på `eksternReferanseId`. Eventen publiseres én gang.
- **Nytt forsøk etter at dokdist har tatt imot bestillingen.** Dokdist svarer
  409 med bestillingsId. Det regnes som suksess, og deltakeren får ikke brevet to
  ganger.
- **Gotenberg, dokarkiv eller dokdist er nede.** `transientError` og nytt forsøk.
  Brevet blir forsinket, men sendes ikke uten journalpost.
- **Deltakeren er død eller har ukjent adresse.** Dokdist svarer 410 eller 400.
  Handleren gir `transientError`, og feilen må følges opp manuelt (Anders,
  2026-11-30).
- **Deltakeren har adressebeskyttelse.** Brevet sladdes ikke, fordi det ligger på
  personmappen. Dokdist henter adressen selv og håndterer adressebeskyttelse. Vi
  sender ingen adresse.
- **Deltakeren har reservert seg mot digital kommunikasjon.** Dokdist sender
  papirbrev (sjekklisten på kort 599).
- **Deltakeren åpner ikke brevet digitalt.** For `VEDTAK` sier varselet fra
  dokdist at brevet sendes i posten hvis det ikke blir åpnet. Det dekker kravet
  om nytt varsel (Anders, 2026-11-30).
- **Saken eller søknaden endres etter vedtaket.** Brevet bygges fra eventen og
  viser det som gjaldt da vedtaket ble fattet.
- **Personopplysninger i logger.** Eventene har navn og begrunnelse. De skrives
  ikke til applikasjonslogger eller saksloggen.

## Åpne spørsmål

Ingen.

## Ferdig når

- [ ] Vedtak gir et journalført brev til deltakeren for alle tre utfall, med riktig mal, dato og begrunnelse
- [ ] Journalposten er `UTGAAENDE`, ferdigstilt, på personmappen til deltakeren og på søknadens fagsak
- [ ] Brevet til deltakeren er ikke sladdet
- [ ] Journalposten sendes med dokdist med `VEDTAK` og `KJERNETID`, og bestillingsId lagres i `VedtaksbrevDeltakerDistribuert`
- [ ] Journalføringen står i saksloggen
- [ ] Ingen dobbel journalpost, dobbel utsending eller dobbel event ved nytt forsøk
- [ ] `event-flow.md` er generert, og KDoc på `VedtakFattet` er oppdatert
- [ ] `mvn -B package` er grønn
