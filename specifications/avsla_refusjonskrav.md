# Avslå refusjonskrav

Trello: https://trello.com/c/B0m15puw/750-avsl%C3%A5-refusjonskrav
Kort-ID: `6b0d3c0695b1ceb12c9d55be`
Branch: `trello/750-avsla-refusjonskrav`

Henger sammen med:

- [godkjenn_refusjonskrav.md](godkjenn_refusjonskrav.md) og
  [godkjenn_refusjonskrav_redusert.md](godkjenn_refusjonskrav_redusert.md).
  Vurdering, forhåndsvisning og versjonert topartskontroll videreføres.
- [ny_innsending_refusjonskrav.md](ny_innsending_refusjonskrav.md).
  Mangelfull dokumentasjon og krav om ny innsending er ikke avslag.
- [refusjonskrav_visning_arbeidsgiver.md](refusjonskrav_visning_arbeidsgiver.md).
  Arbeidsgiver bruker den isolerte v2-løsningen.
- [journalfor_vedtaksbrev_arbeidsgiver.md](journalfor_vedtaksbrev_arbeidsgiver.md).
  Mønster for utgående brev, sladding og idempotent journalføring.

## Mål

Saksbehandler skal kunne forhåndsvarsle arbeidsgiver om mulig avslag på et refusjonskrav.
Arbeidsgiver skal kunne lese brevet og sende nye opplysninger med valgfrie vedlegg.
Saksbehandler skal deretter kunne innstille på avslag, som en annen ansatt beslutter.

Forhåndsvarselet er et reelt brev som journalføres og gir en beskjed på
notifikasjonsplattformen. Endelig avslag får bare brevutkast og visning i dette kortet,
slik refusjonsgodkjenning har i dag.

## Bakgrunn

- Refusjonskrav har egen status og egen beslutter. Sakens status forblir `INNVILGET`.
- Dagens flyt er `MOTTATT → KONTROLLERT → TIL_BESLUTNING → GODKJENT`.
  Retur setter kravet tilbake til `KONTROLLERT` og beholder beslutteren.
- Full og redusert godkjenning krever nyeste kontrollerte krav, bekreftet sluttrapport,
  innvilget sak fra `EKSPERTBISTAND` og tildelt saksbehandler.
- Vurderings-API-et låser sakraden og publiserer en event. Handleren lagrer vurderingen
  og setter `TIL_BESLUTNING` senere. En statussjekk alene stenger derfor ikke svarmuligheten
  idet API-et aksepterer sendingen.
- Vurderinger er versjonert. Beslutter kan ikke være den som sendte vurderingen, og vedtak
  og retur gjelder en bestemt versjon.
- `Refusjonsutfall`, domain-enumen, eventene og databasens CHECK-regler støtter bare
  full og redusert godkjenning. Godkjent beløp må være positivt.
- Arbeidsgivers vedtaks-API filtrerer på `GODKJENT`. Både denne spørringen og visningen
  må utvides, ellers blir et endelig avslag usynlig.
- Nye refusjons- og saksbehandlingsruter er ikke montert i prod. Denne avgrensningen beholdes.

## Beslutninger

| Kilde | Beslutning |
|-------|------------|
| Kort 750 | Forhåndsvarsel sendes uten topartskontroll, journalføres utgående i arbeidsgivermappa og gir beskjed på notifikasjonsplattformen. |
| Kort 750 | Arbeidsgiver får tre uker til å sende opplysninger. Saksbehandler trenger ikke vente til fristen er ute før videre behandling. |
| Kort 750 og Figma | Etter forhåndsvarsel kan saksbehandler godkjenne fullt, godkjenne redusert eller avslå. Varselet og arbeidsgivers svar vises i egen fane. |
| Hanna Sofia Högberg, kommentar 2026-12-03 | Foreslår brevstruktur med henvisning til kravet, foreløpig vurdering, begrunnelse, svarfrist og informasjon om senere skriftlig vedtak. Dette er et tekstforslag, ikke dokumentert juridisk godkjenning. |
| Bruker, intervju for kort 750 | Bekreftet sluttrapport kreves både før forhåndsvarsel og før endelig avslag. |
| Bruker, intervju for kort 750 | Svar tillates etter treukersfristen så lenge svarmuligheten ikke er stengt. |
| Bruker, intervju for kort 750 | Svarmuligheten stenges ved sending til beslutter, ikke ved endelig vedtak. |
| Bruker, avklaring under planarbeidet | Retur fra beslutter åpner ikke svarmuligheten igjen. |
| Bruker, avklaring under planarbeidet | Treukersfristen starter når brevet er lagret og tilgjengelig for arbeidsgiver i appen. Den starter ikke ved klikk på «Send» eller ved kvittering fra notifikasjonsplattformen. |
| Bruker, intervju for kort 750 | Arbeidsgivers svar og vedlegg lagres og vises, men journalføres ikke. |
| Bruker, intervju for kort 750 | Endelig avslag får brevutkast og visning. Ingen journalføring eller varsling av det endelige avslaget i dette kortet. |
| Bruker, avklaring under planarbeidet | Journalførende enhet for forhåndsvarselet er `9999`, som i dagens løsning. Ingen endring i `DokArkivClient` er nødvendig. |
| Bruker, intervju for kort 750 | Rød sone implementeres av nav-pilot. Utvikleren gjennomgår koden. |

### Valg i spec-en

Brukeren godkjente løsningen og avgrensningen 2026-12-08 med «implementer».
Brukeren godkjente også presiseringene fra planreviewet 2026-12-08.

- Ett forhåndsvarsel per konkret refusjonskrav. Et nytt krav arver ikke varselet fra en
  tidligere innsending. Nye forsøk på samme sending skal ikke lage nye brev eller beskjeder.
- Én svarinnsending per varsel, uten redigering etter innsending. Dette følger skissen
  som viser mottatt svar uten ny innsendingsknapp.
- Begrunnelser og arbeidsgivers svar trimmes, er påkrevd og har maks 4 000 tegn.
  Vedlegg er valgfrie. Vi gjenbruker refusjonens grenser på fem PDF-er, 10 MiB per fil.
- Nytt utfall `AVSLAA` og ny kravstatus `AVSLATT`. Endelig avslag får egen event
  `RefusjonskravAvslatt`, ikke en `RefusjonskravGodkjent` med nullbeløp.
- Forhåndsvarsel har eget livsløp og endrer ikke kravstatusen `KONTROLLERT`.
  Da kan godkjenning fortsatt bruke dagens flyt etter at varselet er sendt.
- Sending til beslutter stenger svarmuligheten ved alle tre utfall. En reservasjon
  på kravet, knyttet til køeventen, gjør stengingen atomisk med API-ets aksept.
  Reservasjonen opprettes også når det ennå ikke finnes et forhåndsvarsel.
- Vurderingen binder seg til varselet og eventuelt svar som saksbehandler har sett.
  Nye opplysninger etter forhåndsvisning krever ny innlasting og forhåndsvisning.
- Den ferdige, usladdede varsel-PDF-en lagres sammen med brevdataene. Da får arbeidsgiver
  samme dokument etter en malendring, uten å hente PDF fra Joark. Eventer inneholder
  brevdata og malversjon, ikke PDF-bytes.
- Det opprettes beskjed uten ekstern SMS eller e-post. Kortet bestiller ikke ekstern
  varsling, og dagens vedtaksvarsel skal ikke kopieres med slike tillegg.

## Avgrensning

Ikke i dette kortet:

- Journalføring eller distribusjon av det endelige avslagsbrevet. Journalføringen
  er beskrevet i `journalfor_vedtaksbrev_refusjon.md` (kort 778).
- Journalføring av arbeidsgivers nye opplysninger eller vedlegg.
- Påminnelser, automatisk avgjørelse ved utløpt frist eller en jobb som stenger svar etter tre uker.
- Flere svar, endring av innsendt svar eller korrigering av et allerede sendt forhåndsvarsel.
- Utbetaling, omgjøring, klagebehandling eller avslutning av selve saken.
- Arena-flyten, arbeidsgivers v1-løsning eller produksjonsåpning av ny saksbehandling.
- Nye avhengigheter, Kafka-topics, GCP-ressurser, CI-workflows eller endret authkonfigurasjon.

Endelig brevtekst må gjennomgås av fag før produksjonsbruk. Vi bruker Hannas forslag
som grunnlag, men kopierer ikke den tilfeldige PDF-en som ligger i Figma.
Teksten må gjengi at svar kan bli stengt før den viste fristen når kravet sendes til
beslutter. Den må ikke love en ubetinget treukers svarmulighet.

## Tilnærming

```text
Saksbehandler: begrunnelse → forhåndsvisning → bestill sending
  → handler lagrer brev og frist, gjør varselet tilgjengelig
  → RefusjonskravForhandsvarslet
      → journalføring → RefusjonskravForhandsvarselJournalfoert
          → beskjed → RefusjonskravForhandsvarselVarslet

Arbeidsgiver: les varsel → send tekst og valgfrie PDF-er
  → lagre svar og vedlegg atomisk + RefusjonskravForhandsvarselBesvart

Saksbehandler: se grunnlag → velg utfall → forhåndsvis → send til beslutter
  → sperr svar + publiser vurdering i samme transaksjon
  → handler lagrer versjonert vurdering, status TIL_BESLUTNING
      → beslutter returnerer → KONTROLLERT, svar fortsatt stengt
      → beslutter godkjenner innstilling om avslag → AVSLATT + brevutkast
```

### 1. Forhåndsvarselets livsløp

Saksbehandler kan bestille sending når kravet er nyeste innsending og `KONTROLLERT`,
nyeste sluttrapport er `BEKREFTET`, saken er innvilget i ny løsning og saksbehandleren
er tildelt saken. De samme kontrollene gjelder forhåndsvisning.

API-et tar saklåsen og registrerer en sendebestilling sammen med
`RefusjonskravForhandsvarselBestilt` via `publishEventQueue`. Unikhet per krav hindrer
parallelle bestillinger. `202` betyr bestilt, ikke at brevet er tilgjengelig eller journalført.
En bestilling under arbeid hindrer at vurdering til beslutter løper forbi utsendingen.
En definitivt avvist bestilling får registrert feilstatus og frigir sperren mot videre
behandling. UI-et må vise feilen og tillate nytt forsøk når vilkårene igjen er oppfylt.
Bestillings-API-et og handleren avviser også når en vurderingssending på kravet venter
i køen, selv om kravet ennå står som `KONTROLLERT`. Dermed kan ikke en bestilling
av forhåndsvarsel løpe forbi en allerede akseptert godkjenningsvurdering.

Handleren klargjør ferdig PDF uten å holde saklåsen under Gotenberg-kallet. Før lagring
tar den låsen og kontrollerer eierskap, tilstand og at samme bestilling fortsatt står
som `BESTILT`. Hvis PDF-genereringen feiler, setter handleren bestillingen til
`FEILET`. Køen prøver ikke den bestillingen på nytt. Saksbehandler kan bestille et
nytt varsel når vilkårene er oppfylt. Ved vellykket klargjøring fryser handleren
`sendtTidspunkt` og `svarfrist`, lagrer PDF og brevdata og publiserer
`RefusjonskravForhandsvarslet` i samme transaksjon. Først ved commit er varselet sendt
i denne løsningens betydning og tilgjengelig i arbeidsgivers API.
Statusoppslag henter ikke PDF-en. Den leses fra databasen når brukeren åpner brevet.

Svarfristen er datoen i `Europe/Oslo` for `sendtTidspunkt` pluss 21 kalenderdager.
Brevdato og frist i PDF-en må stemme med datoene som lagres. Krysser klargjøringen
midnatt slik at datoene endres, må handleren klargjøre brevet på nytt før publisering.
En køforsinkelse skal ikke spise av de tre ukene før brevet blir tilgjengelig.

API-et skiller mellom sending bestilt, brev tilgjengelig, journalført og beskjed opprettet.
UI-et viser ventetilstand og mulighet for å hente status på nytt. En feil skal ikke gi
en kvittering som påstår at et utilgjengelig brev er sendt.

### 2. Journalføring og beskjed

Journalføringshandleren lytter på `RefusjonskravForhandsvarslet`. Eventen har frosne
brevdata med malversjon, krav, partene, enhet, begrunnelse, brevdato og svarfrist.
Den har også `SakDomain.Adressebeskyttelse`, lest under saklåsen når varselet publiseres.
Ingen handler rekonstruerer beslutningsgrunnlaget fra en senere saksprojeksjon.
Den kontrollerer at varselet for samme event faktisk ble lagret før eksterne kall.

Brevet journalføres med `UTGAAENDE`, orgnr som bruker og mottaker, eksisterende
fagsak, kanal `NAV_NO` og journalførende enhet `9999`.
`eksternReferanseId` inneholder varsel-ID, så to krav på samme sak ikke kolliderer.

Arkivkopien følger dagens sladding av deltakers navn ved kode 6 og 7.
Arbeidsgivers lagrede PDF er usladdet. Begrunnelsen sladdes ikke automatisk.
Dette følger avklaringen i ROS 2106 - 28079 for arbeidsgivermappa.
Arkivkopien rendres fra eventens frosne brevdata og adressebeskyttelse med
`RefusjonsforhandsvarselDomain.arkivkopi`. Forhåndsvarselet lagrer deltakerens navn,
men ikke fødselsnummeret. Den lagrede, usladdede arbeidsgiver-PDF-en sendes aldri til Joark.

Først etter ferdigstilt journalpost publiseres journalføringskvitteringen og deretter
beskjeden. Beskjeden bruker stabil ekstern ID per varsel, eksisterende Altinn-ressurs
og lenke til riktig sak i v2. Den inneholder ikke deltakerdata eller begrunnelsen.
Forhåndsvarselet skal ikke sette saken til `FERDIG` i notifikasjonsplattformen.

Begge integrasjonene bruker eksisterende idempotensvakter og retry.
Kvitteringseventer og tilhørende vakt lagres atomisk. Et krasj etter et eksternt kall
skal gjenbruke samme eksterne referanse, ikke opprette et nytt dokument eller en ny beskjed.
Sen journalføring eller varsling endrer ikke det tilgjengelige brevet eller fristen.
Feilene må være synlige for drift, siden arbeidsgiver ellers kan mangle beskjed.

### 3. Arbeidsgivers svar

Arbeidsgiver kan svare når varselet er tilgjengelig, gjelder nyeste krav, ikke har
mottatt svar og ikke er stengt av sending til beslutter. Dato etter svarfristen er
ikke et avvisningsgrunnlag. API-et returnerer `kanSvare` og årsak når det er stengt,
slik at frontend ikke utleder reglene fra dato eller kravstatus alene.

Innsendingen er multipart med tekst og valgfrie PDF-er. Filene størrelsesbegrenses,
PDF-valideres og skannes med ClamAV før lagringstransaksjonen, som ved refusjonsinnsending.
Et utilgjengelig skanningssystem skal ikke føre til lagring av uskannede filer.

Etter skanningen tar API-et samme saklås som vurderings-API-et og kontrollerer tilgang,
nyeste krav, varsel og svarmulighet på nytt. Svar, vedlegg og event lagres atomisk,
etter mønsteret for dagens refusjonsinnsending. Et avvist svar etterlater ingen filer.
Unik svarrad per varsel hindrer dobbeltinnsending.

Svaret er lesbart for autorisert arbeidsgiver og saksbehandler. Vedleggsnedlasting
kontrollerer hele kjeden søknad, sak, krav, varsel, svar og vedlegg.
Ingen rute må behandle disse filene som fakturavedlegg eller tillate oppslag på løs vedleggs-ID.
Verken svar-eventen eller en generell vedleggshandler skal starte journalføring.

### 4. Atomisk stenging og utdatert vurderingsgrunnlag

Vurderingsrequesten utvides med referanse til forhåndsvarselet og svaret som var lastet
i UI-et. Manglende svar representeres eksplisitt med `null`. Krav uten forhåndsvarsel
kan fortsatt følge dagens godkjenningsflyt uten slike referanser.

Under saklåsen sammenligner API-et grunnlaget med lagret varsel og svar.
Har et svar kommet etter at saksbehandler lastet eller forhåndsviste vurderingen,
returneres `409` med egen feilkode for endret grunnlag. Ingen vurdering publiseres og
ingen svarmulighet stenges. Saksbehandler må laste de nye opplysningene og forhåndsvise på nytt.

Når vurderingen aksepteres, registrerer API-et en aktiv reservasjon på refusjonskravet
med returnert køevent-ID i samme transaksjon som `RefusjonskravSendtTilBeslutter`.
Det gjelder også krav uten forhåndsvarsel. Reservasjonen sperrer svar og nye
varselbestillinger også mens statusen fremdeles er `KONTROLLERT`.
Nytt klikk eller retry må ikke publisere en ekstra vurdering mens samme sending venter.

Vurderingshandleren kontrollerer og bekrefter sin egen sperre når vurderingen lagres.
Midlertidig handlerfeil beholder sperren for retry. En definitivt avvist, ikke lagret
vurdering frigir bare sperren som tilhører den aktuelle eventen, med registrert
feilstatus og tydelig feil i UI-et. `202` returnerer en `sendingId` og en `Location`
til `/forelopig-vurdering/sendinger/{sendingId}` under det aktuelle kravet.
Klienten følger `VENTER`, `LAGRET` eller `AVVIST` for den konkrete sendingen, ikke
statusen til kravet. «Hent status på nytt» slår opp den mottatte innsendingen,
også hvis skjemaet ikke lenger kan sendes inn. Knappen sender ikke vurderingen på nytt.
Ved `AVVIST` henter klienten oppdatert grunnlag og opphever
ventelåsen. Statusen til den gamle sendingen beholdes ved et nytt forsøk.

En bekreftet stenging er permanent for varselet. Retur eller ny vurderingsversjon
åpner ikke igjen. En forsinket avvisning fra en eldre event må ikke oppheve stenging
fra en nyere sending.
Reservasjonen på kravet ferdigbehandles atomisk med vurderingen og statusendringen.
Deretter hindrer `TIL_BESLUTNING` eller sluttilstand en ny varselbestilling.
Hvis kravet aldri har hatt forhåndsvarsel og senere returneres, kan saksbehandler
bestille det etter de vanlige vilkårene. Dette åpner ikke et tidligere stengt varsel.

Kappløpene får følgende utfall:

- Svaret får låsen først. Svaret lagres, og sending med gammelt grunnlag avvises.
- Sendingen får låsen først. Sperren lagres, og svaret avvises selv om skanning
  startet tidligere eller vurderingshandleren ennå ikke har kjørt.
- Godkjenning uten forhåndsvarsel aksepteres først. En varselbestilling avvises
  mens vurderingen venter i køen, slik at et nytt varsel ikke får åpen svarmulighet
  etter at kravet er sendt til beslutter.

### 5. Avslag og topartskontroll

`AVSLAA` krever et tilgjengelig forhåndsvarsel for samme krav, bekreftet sluttrapport
og en trimmet begrunnelse på 1–4 000 tegn. Fristutløp eller mottatt svar er ikke vilkår.
Backend setter godkjent beløp til null ved avslag. Klienten skal ikke sende et beløp.

Vurderingen bruker samme versjonering, tildeling, habilitet og retur som godkjenning.
Ved endelig beslutning velger API-et riktig event ut fra den lagrede vurderingen.
`RefusjonskravAvslatt` lagrer vedtaket og setter kravet til `AVSLATT`.
`RefusjonskravGodkjent` beholder kravet om positivt beløp.

Database- og eventregler skiller uttrykkelig mellom avslag med nullbeløp og godkjenning
med positivt beløp. Null eller negativt beløp skal ikke bli lovlig for godkjenning.
Ingen avslags-event starter utbetaling, journalføring av endelig brev eller varsling.
Sakens status, tilsagn og innvilget tilskudd endres ikke.

Brevutkastet får egen avslagsmal. Det skal ikke presenteres som en godkjenning med
utbetaling på null kroner. Saksbehandler og arbeidsgiver kan lese endelig utfall,
begrunnelse og utkast, med samme avgrensning som dagens refusjonsvedtak.

### 6. Datamodell og eventer

Ny Flyway-migrering, med neste ledige versjon ved implementasjon, legger til:

- Bestillingsrad per krav med eventreferanse og behandlingsresultat for varselutsending.
- `refusjon_forhandsvarsel` med unik kravreferanse, kildeevent, frosne brevdata,
  malversjon, PDF, sendt-tidspunkt, svarfrist og kvitteringer for journalføring og beskjed.
- `refusjon_forhandsvarsel_svar` med unik varselreferanse, tekst og innsendt-tidspunkt.
- Reservasjon per krav med eventreferanse for ventende vurderingssending, også uten varsel,
  og eget tidspunkt for permanent stenging av et eksisterende varsel.
- Egen eierkolonne for svarvedlegg i `vedlegg`, tilhørende type og oppdatert `chk_vedlegg_eier`.
- Oppdaterte CHECK-regler for `AVSLATT`, `AVSLAA`, begrunnelse og beløp i
  `refusjonskrav`, `forelopig_refusjonsvurdering` og `refusjonsvedtak`.

V45 og V35 endres ikke. Nye fremmednøkler følger eierkjeden med `ON DELETE CASCADE`.
Eksisterende tiårsretention skal rydde også nye rader og PDF-bytes. Ingen separat slettejobb.
Indekser og unike regler dekker kravoppslag, svar per varsel og idempotens per kildeevent.

De nye eventene bruker `soknadId` som aggregatrot og egne typer i `event/domain/`.
De har nødvendige snapshots og egne domain-enums, ikke API-DTO-er.
Konverteringene er uttømmende. Gamle godkjennings-eventer skal fortsatt kunne deserialiseres.
Svar-eventen har tekst og vedleggsmetadata, aldri filbytes.
API-ene leser lagrede tabeller, ikke `event_log`.

Handlerne registreres i `event/Events.kt`. Saksloggen skrives med `SakOppdatert`
etter vellykket lagring, uten friteksten fra brev eller svar. Eventdiagrammet regenereres
når implementasjonen er ferdig.

### 7. API og tilgang

Rutene under er foreslåtte tillegg. Saksbehandling bruker prefikset
`/api/saksbehandling/v1/saker/{sakId}/refusjon/{refusjonskravId}`.
Arbeidsgiver bruker `/api/soknad/v1/{id}/refusjon/{refusjonskravId}`.

| API | Metode og sti etter prefikset | Innhold |
|-----|------------------------------|---------|
| Saksbehandling | GET/POST `/forhandsvarsel` | Hent varsel eller bestill sending. |
| Saksbehandling | POST `/forhandsvarsel/forhandsvisning` | Forhåndsvis uten lagring, journalføring, varsling eller stenging. |
| Saksbehandling | GET `/forhandsvarsel/brev` | Les lagret varsel-PDF. |
| Saksbehandling | GET `/forhandsvarsel/svar/vedlegg/{vedleggId}` | Les svarvedlegg med sakstilgang. |
| Arbeidsgiver | GET `/forhandsvarsel` | Hent varsel, svar, frist og svarmulighet. |
| Arbeidsgiver | GET `/forhandsvarsel/brev` | Les varsel-PDF. |
| Arbeidsgiver | POST `/forhandsvarsel/svar` | Send nye opplysninger. |
| Arbeidsgiver | GET `/forhandsvarsel/svar/vedlegg/{vedleggId}` | Les eget svarvedlegg. |

Eksisterende vurderings-, vedtaks- og brevutkast-ruter utvides med `AVSLAA`,
`AVSLATT` og referanser til vurderingsgrunnlaget der det er relevant.

Saksbehandling gjenbruker Entra ID, roller, enhetstilgang og Tilgangsmaskinen.
Skrivehandlinger krever tildelt saksbehandler. Beslutning krever riktig tildelt beslutter.
Arbeidsgiver gjenbruker TokenX og Altinn-tilgang til virksomheten som eier søknaden.
En identifikator i URL-en gir aldri tilgang alene.

Arbeidsgivers DTO-er skal ikke inneholde ansattidenter eller interne behandlingsnotater.
Nye PDF- og vedleggsruter følger eksisterende sikre responsheadere og tilgangskontroll.
BFF/proxy og frontendklienter må støtte de nye rutene uten nye tillatelser.
Saksbehandlerrutenes GET av varsel med svartekst, varselbrev og svarvedlegg skal kalle
`ArcSightAuditClient.loggOppslag`, etter mønsteret i `SakApi`.
Det gjelder tillatt og avvist oppslag der deltakeren kan identifiseres.
Auditkallet bruker deltakeridentifikator i den eksisterende, særskilte auditkanalen,
aldri i applikasjonsloggen. Vanlig logging av dokumentnedlasting erstatter ikke dette.

Feil følger repoets eksisterende feltfeil og `kode`/`message`, med `409` ved endret
grunnlag eller stengt svarmulighet. Vi innfører ikke en separat ProblemDetail-kontrakt
bare for denne flyten. Ved nettverksfeil beholdes lokal tekst og filvalg så langt
nettleseren tillater det. UI-et viser hvordan status hentes før et nytt sendeforsøk.

### 8. Skisser og Aksel

Figma-fil: `lvEwrzOupYmavMI2QmsMPI`. Designkontekst og tilhørende skjermbilder er lest.

| Skisse | Innhold |
|--------|---------|
| [1404:24986](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1404-24986) | Valg av forhåndsvarsel, treukersinformasjon og begrunnelse. |
| [1404:25339](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1404-25339) | Låst begrunnelse, PDF-forhåndsvisning og sending. Forelder `1404:25338` er også lest. |
| [1423:38107](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1423-38107) | Sendt varsel, svarfrist, ny fane og avslagsvalg. |
| [1403:24619](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1403-24619) | Avslagsvurdering og begrunnelse til avslagsbrevet. |
| [507:28445](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=507-28445) | Forhåndsvisning av avslag og sending til beslutter, under forelder `507:28444`. |
| [1411:25874](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1411-25874) | Saksbehandler ser arbeidsgivers svar, vedlegg og opprinnelig varsel. |
| [1414:26281](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1414-26281) | Samme fane uten mottatt svar. |
| [1423:38569](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1423-38569) | Arbeidsgivers varselkort og «Send nye opplysninger». |
| [1425:39053](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1425-39053) | Arbeidsgivers svarskjema med valgfrie vedlegg. |
| [1430:39883](https://www.figma.com/design/lvEwrzOupYmavMI2QmsMPI/?node-id=1430-39883) | Kvittering og visning etter innsendt svar. |

Treukersregelen gjelder fremfor eksempeldatoene i Figma. Vi retter gjenbrukte labels
som kaller avslagsbegrunnelsen en forhåndsvarselbegrunnelse. Tidligere utelatte løfter
om én ukes behandlingstid eller e-post gjeninnføres ikke fra skissene.

Aksel er oppgitt som `^8.16.1` i manifestene og låst til `8.24.0` i rotens låsfil.
Følgende API-er er slått opp i Aksel MCP for planarbeidet:

| Del av flyten | Komponent eller token |
|---------------|-----------------------|
| Tre utfall og betinget avslagsvalg | `RadioGroup` og `Radio`, med legend og feil knyttet til gruppen. |
| Begrunnelser og nye opplysninger | `Textarea` med label, feil og tegnteller. `maxLength` er visuell teller, ikke validering. |
| Treukersinformasjon og utfall | `InfoCard`, med passende info-, warning- eller danger-variant og riktig overskriftsnivå. |
| Egen saksbehandlerfane | `Tabs`, koblet til `SakPage` og `?fane=forhandsvarsel`. |
| Arbeidsgivers brev og svar | `ExpansionCard` og appens eksisterende `PdfForhandsvisning`. |
| Valgfrie PDF-er | `FileUpload.Dropzone` og `FileUpload.Item`, med eksplisitte fil- og størrelsesgrenser. |
| Avstand | Eksisterende layoutmønster og verifisert `space-16` (`1rem`, `var(--ax-space-16)`) der denne avstanden trengs. |
| Dokument og videre behandling | Verifiserte `FileTextIcon` og `ArrowRedoIcon` når eksisterende mønster bruker ikon. |

Saksbehandler får først oppgaven, vurderingsgrunnlaget og neste handling, ikke teknisk
sendestatus som hovedinnhold. Fanen viser «Svar ikke mottatt» eller svaret med dato og vedlegg.
Etter avslag viser alle utfallskort en eksplisitt avslagsgren, aldri en standardgren for godkjenning.

Arbeidsgiver får handlingen på vedtakssiden, et eget svarskjema og kvittering.
Ved stenging mens skjemaet er åpent skal innsending gi en forklarende feil uten å påstå
at svaret er lagret. Synlig svarfrist alene skal ikke avgjøre om knappen vises.

Begge appene trenger tastaturnavigasjon, riktig overskriftshierarki, fokus etter feil
og kvittering, og tekst som forklarer status uten bare farge.
PDF har også en beskrivende nedlastingslenke.
Komponenter holdes i hver app. V2 importerer ikke fra v1 utover de tre tillatte utils-modulene.

## Berørte filer

Backendstier er relative til `backend/src/main/kotlin/no/nav/ekspertbistand/`.
Nye filnavn kan tilpasses eksisterende pakkeinndeling uten å endre ansvaret.

| Område | Filer og endring |
|--------|------------------|
| Krav og vurdering | `refusjon/RefusjonskravVurdering.kt`, `RefusjonBeslutterApi.kt` og `RefusjonBeslutterDb.kt`: nytt utfall, status, grunnlagsreferanser og atomisk sperre. |
| Forhåndsvarsel og svar | Nye API-, DB- og routingfiler i `refusjon/`: bestilling, brev, svar og eierkontroll. |
| Eventmodell | `event/Events.kt`, `event/domain/RefusjonsvurderingDomain.kt` og nye varsel-/svartyper med egne snapshots. |
| Handlere | Nye handlere for tilgjengeliggjøring, journalføring, beskjed og avslag. Oppdater `LagreForelopigRefusjonsvurdering.kt` og berørte fellesfunksjoner for sperrens livsløp. |
| Saksbehandlerdata | `saksbehandling/RefusjonskravVurderingApi.kt`, `SakDokumentApi.kt`, `Refusjonsvurderingsbrev.kt`, `Oppgavetype.kt` og relevante spørringer i `Db.kt`. |
| Arbeidsgivervedtak | `refusjon/RefusjonsvedtakArbeidsgiverApi.kt` og tilhørende routing og spørringer: avslagsvisning uten intern ansattinformasjon. |
| Vedlegg og database | `vedlegg/VedleggDb.kt`, vedleggstype og ny migrering i `backend/src/main/resources/db/migration/`. |
| Brev | Egne maler og schemaer i `backend/src/main/resources/dokumentmaler/templates/`, med registrering i dokumenttjenesten. |
| Saksbehandlerfrontend | `frontend/saksbehandling/src/pages/SakPage.tsx`, `hooks/useRefusjon.ts`, `components/Refusjonskontroll.tsx` og `components/refusjon/`. |
| Arbeidsgiverfrontend | `frontend/client/src/v2/pages/VedtakPage.tsx`, ny svarside, v2-ruting, egne kort og API-klient. |
| Tester og mockdata | Backendtester i `refusjon/` og `event/handlers/`, saksbehandlingens `e2e/refusjonskrav.spec.ts`, relevante v2-tester og `LokaleSaker.kt`. |
| Eventdokumentasjon | Regenerert `event/event-flow.md`. |

## Kanttilfeller

- Varselet gjelder en eldre innsending. Det blir historikk, ikke grunnlag for avslag på nytt krav.
- Saksbehandler byttes eller sluttrapport/krav endres mellom forhåndsvisning og sending.
  Kontroller under lås og i handler hindrer sending på feil grunnlag.
- Svar kommer før, på eller etter fristdatoen. Alle tillates så lenge svarmuligheten er åpen.
- Svar konkurrerer med full godkjenning, redusert godkjenning eller avslag til beslutter.
  Begge låserekkefølger skal ha entydig resultat, også før eventen er håndtert.
- Retur kommer etter stenging. Arbeidsgiver kan fremdeles lese, men ikke sende et nytt svar.
- PDF-rendering, journalføring eller varsling feiler. Ingen duplikater, falsk kvittering
  eller flytting av en allerede fastsatt svarfrist.
- Handleren behandler en definitivt uaktuell sending. Ingen varig, uforklart reservesperre.
- To faner sender samme varsel eller svar. Unike regler og idempotens hindrer duplikater.
- Filskanning lykkes, men svarmuligheten stenges før lagring. Ingen filer eller event lagres.
- En gammel nettleser mangler grunnlagsreferanser etter at et varsel finnes.
  Den må laste på nytt, ikke kunne sende vurdering uten kontrollen.
- Brevmalen endres. Det sendte brevet beholdes, og retry bruker den frosne malversjonen.

## Tester

Backendtester skal dekke:

- Tilstandsregler og tilgang for forhåndsvisning, sending, svar, PDF og vedlegg.
  Ta med feil virksomhet, feil sak/krav, manglende rolle, manglende tildeling og nektet persontilgang.
- Påkrevd begrunnelse/svar, whitespace, 4 000 og 4 001 tegn, og nullbeløp bare ved avslag.
- Svar uten vedlegg, fem og seks filer, 10 MiB og én byte over, ugyldig PDF,
  infisert fil og skanningsfeil. Hele innsendingen skal feile uten delvis lagring.
- Fast klokke for 21 kalenderdager i `Europe/Oslo`, sommertidskifte, midnatt
  og køforsinkelse før tilgjengeliggjøring.
- Konkurrerende transaksjoner for svar mot sending, ikke bare sekvensielle statustester.
  Ta med svar under skanning og sending mens vurderingshandleren ikke har kjørt.
  Test også godkjenning uten varsel mot ny varselbestilling, og første varsel etter
  retur av en vurdering som ikke hadde forhåndsvarsel.
- Endret svargrunnlag, duplikater, retry, definitivt avvist event, retur
  og gammel avvisning som ikke skal oppheve en nyere sperre.
- Fullt løp for avslag med habilitet, eksakt vurderingsversjon og endelig status.
  Full og redusert godkjenning skal fortsatt virke med og uten forhåndsvarsel.
- Journalføring som utgående, orgnr/fagsak, enhet `9999`, stabil referanse,
  kode 6/7-sladding og beskjed først etter ferdigstilt journalpost.
  Test at beskyttelsesgraden kommer fra eventen, og at lagret usladdet PDF aldri brukes som arkivkopi.
- Auditoppslag for varsel med svar, varselbrev og svarvedlegg ved tillatt og avvist
  tilgang. Auditdata skal ikke forekomme i den vanlige applikasjonsloggen.
- Ingen journalføring av svar og ingen journalføring, varsling eller utbetaling
  fra endelig avslag. Arbeidsgiver får aldri PDF fra Joark.
- Gamle eventers deserialisering, nye events med domain-typer, migreringens CHECK-regler
  og kaskadesletting av bestilling, brev, svar, sperrer og vedlegg.

Frontendtester og gjennomgang skal dekke hele reisen for begge roller:
begrunnelse, forhåndsvisning, sending, lesing, svar med vedlegg, ny vurdering og beslutning.
Ta med «svar ikke mottatt», sent svar, endret grunnlag, tidlig stenging, retur,
nettverksfeil og treg behandling. Beslutter ser både varselet og det lagrede svaret.
Kontroller at redigering nullstiller forhåndsvisningen og at avslag ikke vises som godkjenning.

Bruk eksisterende Maven-tester, v2-Vitest og Playwright med axe.
Kjør relevante tester først, deretter typecheck og lint for begge appene.
Behold `v2/isolation.test.ts`. Oppgaven skal også prøves i rendret UI med tastatur
og smalt viewport. Automatiske tilgjengelighetstester erstatter ikke denne gjennomgangen.

## Personvern og observability

Svar og begrunnelser kan inneholde personopplysninger. De lagres i fagdata og eventer,
men skal ikke i applikasjonslogger, metrikklabler eller notifikasjonstekst.
Svarskjemaet bruker eksisterende veiledning om å unngå unødvendige sensitive opplysninger.
Det innføres ingen nye mottakere utover dagens arbeidsgiver, autoriserte Nav-ansatte,
Dokarkiv for varselet og notifikasjonsplattformen for beskjeden.

Saksloggen viser handling, tidspunkt og utfører etter eksisterende mønster.
Teknisk logging bruker interne sak-, krav-, varsel- og event-ID-er og resultatkode.
Fritekst, filinnhold og filnavn logges ikke.
De nye saksbehandlerrutene kobles eksplisitt til eksisterende auditklient.
Dagens dokumentoppslag gir ikke grunnlag for å anta at slik auditlogging skjer automatisk.

Bruk dagens kø-, handler- og klientmetrikker. Drift må kunne skille mellom varsel
under klargjøring, tilgjengelig varsel uten journalføringskvittering og journalført
varsel uten beskjedkvittering. Reservesperrer uten ferdig vurdering må også kunne finnes.
Eventuelle nye metrikker bruker faste tilstands-/resultatverdier, aldri sak-ID-er.
En ferdigbehandlet event med feil skal ikke etterlate en usynlig operasjon som venter evig i UI-et.

## Deployment og rollback

Ingen manifest- eller CI-endringer er planlagt. Dev-manifestet har allerede inbound-regler
for begge BFF-ene og outbound-tilgang til Gotenberg, Dokarkiv, ClamAV,
Altinn-tilgang og notifikasjonsplattformen. Eksisterende auth og tilgangspolicy beholdes.

Spesifikasjonen gjennomgås og committes alene før kodearbeidet. Backend med migrering,
eventtyper og handlere deployes før frontendene tas i bruk. Nye ruter beholder
dagens miljøavgrensning utenfor prod. Testdata bruker nye events, ikke Arena-tilskuddsbrev
på saker i ny løsning.

Etter deployment verifiseres ett komplett løp med svar og avslag, og ett uten svar
med retur og fortsatt stengt svarmulighet. Kontroller riktig brev/frister, faktisk
journalpost, én beskjed og at endelig avslag ikke starter eksterne effekter.

Migreringen skal ikke slette eller omskrive gamle eventer. Før nye events er publisert
kan en kompatibel frontend/backend rulles tilbake. Etter at nye eventtyper eller
`AVSLAA` er lagret, er rollback til gammel backend ikke trygg: den kan mangle støtte
for eventene og enumverdiene. Stans da nye handlinger og bruk en rettelse eller en
kompatibilitetsrelease som beholder lesing og købehandling.
Journalførte brev og sendte beskjeder kan ikke gjøres om ved å rulle tilbake et image.
Ingen automatisk nedmigrering eller sletting av slike spor.

## Planreview

Gjennomført 2026-12-08. Sikkerhetsperspektivet er vurdert av `security-champion-agent`.
Dette er review av planen, ikke en bekreftelse på at implementasjonen er sikker eller fungerer.

| Perspektiv | Vurdering | Grunnlag |
|------------|-----------|----------|
| Sikkerhet | Godkjent med presiseringer | Reservasjon må gjelde krav uten varsel, nye dokumentoppslag må auditeres eksplisitt, og adressebeskyttelse må følge eventen. Kravene er tatt inn ovenfor. |
| Plattform | Godkjent | Eksisterende klienter, kø, database og tilgangspolicy dekker integrasjonene. Miljøavgrensningen i `Application.kt` beholdes. |
| Arkitektur | Godkjent | Eksisterende versjonerte beslutterflyt gjenbrukes. Kravreservasjonen dekker køvinduet uten å bruke `event_log` som lesemodell. |
| Endringssikkerhet | Godkjent med forbehold | Samtidighet, idempotens, migrering og regresjon er konkrete testkrav. Rollback etter nye eventtyper krever kompatibel backend. Dette må bevises under implementasjon. |
| Brukeropplevelse | Godkjent med forbehold | Planen dekker skissereisene, kvitteringer og gjenoppretting ved feil. Tekst om tidlig stenging krever faglig gjennomgang før prod. Rendret UI og tastaturflyt er ikke kontrollert før implementasjon. |

Presiseringene endrer ikke brukerens valg. En ventende reservasjon følger kravet
for å dekke kappløpet uten forhåndsvarsel. Permanent stenging gjelder det varselet
som faktisk fantes ved sending, slik at retur ikke utilsiktet åpner det igjen.

Konklusjon: Godkjent med endringer. Brukeren godkjente presiseringene før fase 4.

## Rød sone

🔴 Rød sone: implementeres av nav-pilot, utvikleren reviewer.
Tillatelsen gjelder også kjernelogikk,
tilgangskontroll og validering i denne oppgaven.

- Tilstandsregler for forhåndsvarsel og avslag, fristberegning og skillet mellom
  positiv godkjenning og avslag med nullbeløp.
- Eierskap, roller, persontilgang og filvalidering for alle nye lese- og skrivehandlinger.
- Saklås, svargrunnlag og sperrens livsløp gjennom køforsinkelse, feil og retur.
- Event-snapshots, idempotens og riktig sladding før journalføring og varsling.

Gjennomgangen skal særlig følge testene for begge låserekkefølger, utdatert grunnlag,
retur, kryssakstilgang, kode 6/7 og fravær av utbetaling ved avslag.

## Ferdig når

- Saksbehandler kan sende et forhåndsvarsel uten beslutter, med bekreftet sluttrapport.
- Arbeidsgiver kan lese samme lagrede brev og sende ett svar med valgfrie PDF-er,
  også etter fristen når svarmuligheten fremdeles er åpen.
- Sending til beslutter stenger svar atomisk. Retur åpner ikke igjen.
- Saksbehandler kan ikke sende en vurdering som overser et nylig mottatt svar.
- En habil beslutter kan fatte avslag på riktig vurderingsversjon.
- Begge løsningene viser varsel, svar og endelig avslag med riktig kontekst og brevutkast.
- Forhåndsvarselet journalføres og gir én beskjed. Svar og endelig avslag har ikke
  de eksterne effektene som er avgrenset bort.
- Full og redusert godkjenning er bevart. Nye data følger eksisterende tilgang og retention.
- Relevante tester, typecheck og lint består, og de kritiske reisene er prøvd i rendret UI.
