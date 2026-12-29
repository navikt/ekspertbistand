# Lanseringsplan ekspertbistand: frist 1. april 2027

Status per 29.12.2026. Grunnlaget er Trello-tavla «Team FAGER» (listene
`Ekspertbistand`, `DOING`, `Weekly commits`, `Huskeliste ekspertbistand`,
`etter release` og `Backlog`), åpne PR-er og koden på `main`.

Ferdige kort flyttes automatisk til
[Team FAGER Archive](https://trello.com/b/zguSI5CE/team-fager-archive) etter én uke.

Planen gir oversikt. Detaljer i hver oppgave tar vi i teamet, kort for kort.

## Innhold

- [Statusoversikt](#statusoversikt)
- [Hva må være med i første release](#hva-må-være-med-i-første-release)
- [Tidslinje](#tidslinje)
  - [Frister](#frister)
- [Rekkefølge og samarbeid](#rekkefølge-og-samarbeid)
- [Mangler på Trello](#mangler-på-trello)
- [Avklart](#avklart)
- [Åpne spørsmål](#åpne-spørsmål)
- [Endringslogg](#endringslogg)

## Statusoversikt

🟢 ferdig · 🟡 pågår eller delvis ferdig · 🔴 ikke startet. Fargen viser om
oppgaven er ferdig bygget, ikke om den er i prod. Det som er i prod, står i
teksten. Resten går i prod samlet ved go-live (🚦).
«Mangler kort» betyr at oppgaven ikke finnes på Trello, se
[Mangler på Trello](#mangler-på-trello). Ferdige kort som er arkivert, lenkes
via specen som viser til dem. «Frist» viser når oppgaven må være ferdig, se
[Frister](#frister). «Etter» betyr at den kan vente til etter lansering.

[Aktører og tilstander](README.md) viser det samme fra
aktørenes side: hva arbeidsgiver, deltaker, saksbehandler og beslutter gjør
fra innsending til utbetalt refusjon, og hvilke tilstander saken går gjennom.

Størrelse er et grovt anslag for gjenstående utviklertid, ikke ventetid på
andre. Antall blokker viser størrelsen:

| Størrelse | Tid |
|-----------|-----|
| `XS ▪` | 1 time |
| `S  ■` | 1 dag |
| `M  ■■` | 2–3 dager |
| `L  ■■■` | 1 uke |
| `XL ■■■■` | 2 uker eller mer |

For 🟡 gjelder anslaget det som gjenstår. Summene regner M som 2,5 dager
og XL som 10 dager.

**Totalt cirka 60 utviklerdager** (12 utvikleruker). Omgjøring av vedtak
og forlengelse av tiltaksperioden er ikke med. Kapasiteten er cirka 120
dager: 10 uker fra uke 1 × 3 utviklere, uten vinterferie, ganger 80 %. Det
gir rom for at anslagene sprekker med rundt 100 %, men ikke for mye ny scope.

### Søknad (arbeidsgiver)

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | Søknadsskjema, innsending og journalføring (i prod) | – |
| 🟢 | – | – | Varsle arbeidsgiver ved mottatt søknad | [475](https://trello.com/c/GC5c2wJi) |
| 🟢 | – | – | Kall mot aareg-services i stedet for arbeidsgiver-innsyn-aareg | [478](https://trello.com/c/nhonb0wT) |
| 🟢 | – | – | 🧹 Makssats per startdato | [651](https://trello.com/c/3zvmjKiu) |
| 🟢 | – | – | 🧹 Fjerne utgiftsbeskrivelse ([#234](https://github.com/navikt/ekspertbistand/pull/234)) | [620](https://trello.com/c/NoJhv4wi) |
| 🟢 | – | – | 🛤️ Ny rute bak feature toggle (`EKSPERTBISTAND_V2`) for søknaden og funksjonene i ny løsning ([#238](https://github.com/navikt/ekspertbistand/pull/238)). Dagens sider beholdes uendret. | [682](https://trello.com/c/cEJ38zjf) |
| 🟢 | – | – | 🛤️ Kvitteringen i ekspansjonskort på ny rute, før og etter vedtak ([#250](https://github.com/navikt/ekspertbistand/pull/250), [#253](https://github.com/navikt/ekspertbistand/pull/253), [#257](https://github.com/navikt/ekspertbistand/pull/257)) | [680](https://trello.com/c/RZqSZ8p3), [707](https://trello.com/c/Fo4qNluC) |
| 🟢 | – | – | 🛤️ Tilskuddsbrevet (vedtaksbrevet i nye saker) i ekspansjonskort på ny rute, med tittel per utfall ([#250](https://github.com/navikt/ekspertbistand/pull/250)) | [681](https://trello.com/c/H7jYzwos) |
| 🟢 | – | – | 🪪 Aa-reg-sjekk av deltaker i søknaden, i v1 og v2 ([#230](https://github.com/navikt/ekspertbistand/pull/230), i prod) | [601](https://trello.com/c/3Oq7KiFc) |
| 🟢 | – | – | 📨 Kopi av søknaden til deltaker: journalført som utgående på personmappa og distribuert med dokdist ([#251](https://github.com/navikt/ekspertbistand/pull/251), i prod) | [676](https://trello.com/c/khxsoU0N), [675](https://trello.com/c/2QCwaAJX), [692](https://trello.com/c/LU0D56cu) |
| 🟢 | – | – | 📨 Arbeidsgiver får beskjed i søknadsskjemaet om at deltaker får kopi, og infoskriv til deltaker (i prod) | [675](https://trello.com/c/2QCwaAJX), [695](https://trello.com/c/lPVEHuKB) |
| 🟢 | – | – | Behandlingskatalog for tilgang til Aa-reg | [534](https://trello.com/c/MWtJNaH0) |
| 🟢 | – | – | Lagre adressebeskyttelse og skjerming ved opprettelse | [661](https://trello.com/c/6L5KVmvN) |
| 🟢 | – | – | Sletterutiner, 10 år og 1 år for arbeidsgiver | [583](https://trello.com/c/gzIhkeip) |
| 🟢 | – | – | Informere arbeidsgiver om at søknader fjernes etter 1 år | [595](https://trello.com/c/9pex2Tgp) |
| 🟢 | – | – | 🧹 Sikkerhetsfunn H1 og H2 | [664](https://trello.com/c/3qjMQJdw) |
| 🟢 | – | – | 🐛 Utkastet lagres ikke når navnet på ekspertens virksomhet inneholder kontrolltegn ([#269](https://github.com/navikt/ekspertbistand/pull/269)) | [714](https://trello.com/c/P7i4SLgv) |
| 🟢 | – | – | Ikke opprette utkast før deltaker er bekreftet. Hele utkastet valideres før innsending ([#269](https://github.com/navikt/ekspertbistand/pull/269)) | [708](https://trello.com/c/O1CTFxEB) |
| 🟢 | – | – | Opphørte virksomheter kan ikke velges som ekspert. De filtreres bort i søket i Ereg og avvises når utkastet lagres ([#334](https://github.com/navikt/ekspertbistand/pull/334)) | [780](https://trello.com/c/HJ2fDxVd) |

Gjenstår: ingenting.

### Saksbehandling fram til vedtak

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | Roller via entra-proxy | [445](https://trello.com/c/HY9i8MkL) |
| 🟢 | – | – | Tilgangsmaskinen med KJERNE-regelsett | [458](https://trello.com/c/6RJ8pn4X) |
| 🟢 | – | – | Ruting av egne ansatte og kode 6/7 | [484](https://trello.com/c/SNQ9LgWb), [485](https://trello.com/c/BAJeTZsi) |
| 🟢 | – | – | Listevisning | [471](https://trello.com/c/5Yw04ZwB), [482](https://trello.com/c/3JeC5mSq) |
| 🟢 | – | – | Tildeling og detaljvisning | [457](https://trello.com/c/wu5GnoXw), [469](https://trello.com/c/qNWp34z2) |
| 🟢 | – | – | Oppdatert tekst på vilkårsvurdering | [474](https://trello.com/c/AR3hzcce) |
| 🟢 | – | – | Foreløpig vedtak med forhåndsvisning av brev | [473](https://trello.com/c/M6Ei4UAR), [468](https://trello.com/c/gh8l45zx) |
| 🟢 | – | – | Beslutter fatter vedtak eller sender i retur | [476](https://trello.com/c/4kkrg41a) |
| 🟢 | – | – | 📝 Brevmaler for vedtak med tekster fra fag ([#327](https://github.com/navikt/ekspertbistand/pull/327)). Brevene har saksnummer, deltakers fødselsnummer og ansvarlig ekspert. Ved kode 6/7 sladdes både navn og fødselsnummer. Brevene til deltaker viser ikke tilskuddsbeløpet. Tekst til avbrudd og avslag på refusjonskrav kommer med 741 og 778. | [563](https://trello.com/c/3moZGD2U), [678](https://trello.com/c/EXPjdaDS) |
| 🟢 | – | – | 📜 Kvitteringshendelser for varsler til arbeidsgiver: søknad mottatt, godkjent og avlyst. Ingen backfill ([#266](https://github.com/navikt/ekspertbistand/pull/266)) | [598](https://trello.com/c/2HQeHav3) |
| 🟢 | – | – | Entra-grupper og tilgangsrutine i prod (STS-56018) | [506](https://trello.com/c/9wiRRC1M), [532](https://trello.com/c/WB9G2Pxx) |
| 🟢 | – | – | ⚖️ «Automatisk»-tag og oppfylt som standard på «Deltaker er enig» og «Arbeidsforhold» (fra Aa-reg). Saksbehandler kan overstyre. ([#267](https://github.com/navikt/ekspertbistand/pull/267)) | [655](https://trello.com/c/WCMkpira) |
| 🟢 | – | – | ⚖️ Tre nye vilkår ([#292](https://github.com/navikt/ekspertbistand/pull/292)) | [656](https://trello.com/c/hLd2jDAj) |
| 🟢 | – | – | Beslutter kan ikke endre vilkår. Vilkårene er låst fram til beslutningen ([#292](https://github.com/navikt/ekspertbistand/pull/292)) | [636](https://trello.com/c/eUsR2C7t) |
| 🟢 | – | – | 🧹 Småfiks: «Beløp», ingen handlingskolonne i sakslista, vedtaksfanen er aktiv når saken har vedtak ([#258](https://github.com/navikt/ekspertbistand/pull/258)) | [652](https://trello.com/c/fQeOJnTi), [709](https://trello.com/c/BPcP6uqr), [713](https://trello.com/c/SqJMcrA6) |
| 🟢 | – | – | Breadcrumb (sakshode) med arbeidsgiver og deltaker ([#265](https://github.com/navikt/ekspertbistand/pull/265)) | [653](https://trello.com/c/ulp1r0W4) |
| 🟢 | – | – | Notat i saken, i egne paneler for logg og notat. Bare den som skrev notatet, kan endre eller slette det. Arena-saker får ikke notater ([#302](https://github.com/navikt/ekspertbistand/pull/302)) | [736](https://trello.com/c/XhuWiTdx) |
| 🟢 | – | – | Virksomhetstype (statlig, kommunal eller privat) fra sektorkoden i Ereg, som kolonne og filter i sakslista ([#296](https://github.com/navikt/ekspertbistand/pull/296)) | [737](https://trello.com/c/Yq3L6At8) |
| 🟢 | – | – | 🧹 Småfiks: enhetene sortert på navn, «Last ned» som sekundærknapp i PDF-visningen, og brevet heter «Vedtak - …» når vedtaket er fattet ([#300](https://github.com/navikt/ekspertbistand/pull/300)) | [731](https://trello.com/c/ERj6CXEb), [732](https://trello.com/c/FOtLCu5f), [733](https://trello.com/c/je2uPePD) |
| 🔴 | Etter | `S  ■` | Vise KRR-reservasjon for deltaker i saksbildet. Skilt ut fra 653. Oppslagsfeil skal ikke vises som «ikke reservert». Flyttet til «etter release». | [719](https://trello.com/c/rVqtatv5) |
| 🔴 | uke 7 | `S  ■` | Lenker fra deltaker til andre systemer: Aa-reg, Modia og Gosys | [710](https://trello.com/c/O7T6n36x) |
| 🔴 | uke 7 | `M  ■■` | Idempotens og samtidighet i saksbehandlings-API-ene: to raske kall får begge 202, men bare det ene får effekt | [694](https://trello.com/c/kVXWdoeJ) |
| 🟡 | uke 7 | `M  ■■` | Vise om deltaker er på andre tiltak, også planlagte, fra tiltakshistorikken. Hanna har laget skisse, og kortet er i DOING. | [746](https://trello.com/c/OCOuTVFt) |
| 🔴 | uke 7 | `S  ■` | Arena-saker i sakslista: vise dem under «Alle saker», merke dem, eller holde dem ute? Uavklart. | [734](https://trello.com/c/dkgJJt8N) |
| 🟢 | – | – | Permalenker til saker: en saks-URL åpner saken, også etter innlogging og når sida lastes på nytt ([#335](https://github.com/navikt/ekspertbistand/pull/335)) | [764](https://trello.com/c/vaZwbGnr) |
| 🟢 | – | – | 🧹 Småfiks: antall oppfylte vilkår står i overskriften «Vurdering», og panelene for notat og logg kan endre størrelse som de andre ([#328](https://github.com/navikt/ekspertbistand/pull/328)) | [765](https://trello.com/c/TWgCTCHu), [766](https://trello.com/c/lhw99ZGK) |

Gjenstår: cirka 7 dager. Frigjøring av beslutter (648) er lukket 27.11.: trengs
den senere, må den gjelde både saksbehandler og beslutter.

### Etter vedtak: brev, journalføring og varsel

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | 🗄️📝 Lage og journalføre vedtaksbrevet til arbeidsgiver (tilsagnsbrevet i nye saker) for innvilget, redusert beløp og avslått, med sladding ved kode 6/7 på arbeidsgivermappa ([#237](https://github.com/navikt/ekspertbistand/pull/237), bare dev) | [691](https://trello.com/c/is5SjNKk) |
| 🟢 | – | – | 🛤️ Arbeidsgiver ser vedtaket og brevet på ny rute, rendret usladdet med Gotenberg ([#250](https://github.com/navikt/ekspertbistand/pull/250), bare dev) | [693](https://trello.com/c/mmcwqp5V) |
| 🟢 | – | – | 🔔 Varsle arbeidsgiver om vedtak, med lenke til vedtaket på ny rute ([#252](https://github.com/navikt/ekspertbistand/pull/252), bare dev) | [645](https://trello.com/c/XZvrwKjG) |
| 🟢 | – | – | 🗄️ Journalføre vedtaksbrevet til deltaker på personmappa ([#311](https://github.com/navikt/ekspertbistand/pull/311), bare dev) | [646](https://trello.com/c/4qcIiWBB) |
| 🟢 | – | – | 📬 Distribuere vedtaksbrevet til deltaker med dokdist ([#311](https://github.com/navikt/ekspertbistand/pull/311), bare dev). Dokdist lager en oppgave på Min side og sender brevet i posten hvis deltaker ikke åpner det. | [599](https://trello.com/c/QA5bXVrf) |
| 🟢 | – | – | 🗄️ Sladde deltaker ved kode 6/7 i søknaden som journalføres på arbeidsgivermappa ([#261](https://github.com/navikt/ekspertbistand/pull/261)) | [703](https://trello.com/c/NBU7M75w) |
| 🟢 | – | – | 📝 Saksnummer i alle brev ([#327](https://github.com/navikt/ekspertbistand/pull/327)) | [774](https://trello.com/c/iabWf1cu) |

Gjenstår: ingenting. Kortet «Send ut vedtaksbrev og tilsagnsbrev»
([647](https://trello.com/c/6l4XA2H5)) dekkes av egne kort (Hanna, 30.10.).

### Økonomi (OeBS)

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | 🏦 OeBS-klient via tiltaksøkonomi (OEBS-2283 løst) | [565](https://trello.com/c/m53Ud4QY) |
| 🟢 | – | – | 🏦 Sette av penger når vedtaket er innvilget | [650](https://trello.com/c/abzeX7gO) |
| 🟢 | – | – | 🔢 Sak-ID som løpenummer | [627](https://trello.com/c/NxvZl7bH) |
| 🟢 | – | – | 🏦 Avklare startdato og sluttdato med OeBS | [625](https://trello.com/c/znIGenFd) |
| 🟢 | – | – | 🏦 Skru på OeBS-integrasjonen hos oss og Valp i dev. Valp har gitt oss lesetilgang i dev (Valp [#8572](https://github.com/navikt/mulighetsrommet/pull/8572)). | [704](https://trello.com/c/zUU0nQvu) |
| 🟢 | – | – | 🏦 Teste bestilling og kvittering mot OeBS i T1 (runde 1, godkjent 13.11.) | [705](https://trello.com/c/HShDcuFH) |
| 🟢 | – | – | 🏦 Teste annullering mot OeBS i T1 (runde 1). Testet teknisk med rader lagt rett i `oebs_outbox`, fordi ingen flyt annullerer ennå. | [706](https://trello.com/c/qnJXAfzO) |
| 🟢 | – | – | 🏦 Status fra OeBS til saksgangen: hendelser for status på bestilling og faktura. Saksloggen viser `SENDT`, `AKTIV` og `FEILET` med feilkode og feilmelding fra Valp. Prosesseringen kjører i dev ([#259](https://github.com/navikt/ekspertbistand/pull/259), 20.11.) | [726](https://trello.com/c/u2XIE5PJ) |
| 🟢 | – | – | 🏦 Manuell test mot OeBS er avsluttet (30.11.). Testdataene blir liggende, og videre testing skjer via saksgangen i dev. | – (sjekkliste i specen `test_oebs_integrasjon_dev.md`) |
| 🟢 | – | – | 🏦 Saksbehandler velger kostnadssted ved foreløpig vedtak. Velgeren starter på behandlende enhet og kan overstyres. Ligger saken hos Vikafossen, starter den på enheten saken ville fått uten adressebeskyttelse ([#291](https://github.com/navikt/ekspertbistand/pull/291)). Velgeren er koblet fra i GUI (772). | [728](https://trello.com/c/gVCEUEry) |
| 🟢 | – | – | 🏦 Kostnadssted er behandlende enhet, altså arbeidslivssenteret i fylket der arbeidsgiver hører til. Trøndelag bruker også arbeidslivssenteret (Endre, 4.12.). Alle 12 står allerede i listen fra 728. | [727](https://trello.com/c/6K5Czv2I) |
| 🟢 | – | – | 🏦 Kostnadsstedvelgeren er koblet fra i GUI. Backend setter kostnadssted til behandlende enhet. Ligger saken hos Vikafossen, brukes enheten saken ville fått uten adressebeskyttelse. Arena-saker får ikke forslag. Koden til velgeren er beholdt, så den kan kobles til igjen ([#321](https://github.com/navikt/ekspertbistand/pull/321)). | [772](https://trello.com/c/ofToRUYT) |
| 🟢 | – | – | 💸 Fakturere i OeBS når beslutter har godkjent refusjonskravet, og gjøre opp bestillingen i samme melding, så resten av beløpet frigjøres. Fakturaen krever kontonummer fra Kontoregisteret. Saksloggen viser `OPPGJORT` og status på fakturaen. Avslag gir ingen faktura ([#339](https://github.com/navikt/ekspertbistand/pull/339)). | [679](https://trello.com/c/Cue4nB5k) |
| 🔴 | uke 7 | `M  ■■` | 🏦 Teste faktura og oppgjør mot OeBS i T1 (runde 2). Venter på at OeBS er klare. | [756](https://trello.com/c/yTcjjKf4) |
| 🟢 | – | – | 🏦 Ingen egen feilhåndtering mot OeBS: vi flagger eller låser ikke saken. OeBS retter feilen og sender ny kvittering, og saksloggen viser både feilen og rettingen. Unntak håndterer vi når de skjer (Ken og Sondre, 3.12.). | [724](https://trello.com/c/jgHBBvu3) |
| 🔴 | uke 9 | `S  ■` | 🏦 Registrere ekspertbistand som økonomisystem (blant annet i Ardoq) | [690](https://trello.com/c/c6qNIdJK) |
| 🔴 | uke 9 | `S  ■` | 🏦 Skru på OeBS i prod: start prosesseringen i prod og få lesetilgang i prod (Valp [#8573](https://github.com/navikt/mulighetsrommet/pull/8573), [769](https://trello.com/c/qomZYoib)) | [757](https://trello.com/c/08gGKpzb) |

Gjenstår: cirka 5 dager.

### Refusjon og sluttrapport

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | Sluttrapport vises i saksbehandling | [477](https://trello.com/c/YJI9Yf9G) |
| 🟢 | – | – | 📤 Refusjonskrav og sluttrapport knyttet bare til saken, ett krav per sak ([#247](https://github.com/navikt/ekspertbistand/pull/247)) | [620](https://trello.com/c/NoJhv4wi) |
| 🟢 | – | – | 🧾 Refusjon og sluttrapport som oppgaver i oversikten for saksbehandler ([#248](https://github.com/navikt/ekspertbistand/pull/248), bare dev) | – |
| 🟢 | – | – | 📤 Refusjonskravet kan ikke overstige innvilget beløp, og Arena-saker avvises | [620](https://trello.com/c/NoJhv4wi) |
| 🟢 | – | – | 📤 Sikkerhetsfunn M4: minne ved opplasting | [664](https://trello.com/c/3qjMQJdw) |
| 🟢 | – | – | 📤 Justere refusjonskravet etter Figma: vis avsatt beløp og fristen | [685](https://trello.com/c/ZY79MovZ) |
| 🟢 | – | – | 📤 Justere innsending av sluttrapport ([#286](https://github.com/navikt/ekspertbistand/pull/286)) | [686](https://trello.com/c/W4cdyLLf) |
| 🟢 | – | – | 📤 Saksbehandler bekrefter sluttrapporten eller ber om ny innsending, med begrunnelse. Ved ny innsending slettes fila, men raden beholdes ([#297](https://github.com/navikt/ekspertbistand/pull/297)) | [717](https://trello.com/c/icSAEClC) |
| 🟢 | – | – | 🛤️ Arbeidsgiver ser innsendt sluttrapport (bare filnavn) og refusjonskrav i ekspansjonskort på ny rute ([#268](https://github.com/navikt/ekspertbistand/pull/268), [#270](https://github.com/navikt/ekspertbistand/pull/270)) | [683](https://trello.com/c/omYxyPPP), [684](https://trello.com/c/hxzNc8Z4) |
| 🟢 | – | – | 🧾 Hendelser når refusjonskravet og sluttrapporten er mottatt ([#249](https://github.com/navikt/ekspertbistand/pull/249)) | [702](https://trello.com/c/TK7W0dt3) |
| 🟢 | – | – | 🧾 Hendelser når sluttrapporten er bekreftet eller må sendes inn på nytt, med post i saksloggen ([#297](https://github.com/navikt/ekspertbistand/pull/297)) | [715](https://trello.com/c/KBHePFbQ) |
| 🟢 | – | – | 📤 Saksbehandler ber om nytt refusjonskrav med én til fire faste årsaker, og arbeidsgiver sender inn på nytt. Én rad per innsending ([#299](https://github.com/navikt/ekspertbistand/pull/299)). Varsel og påminnelse etter én uke er ikke med. | [729](https://trello.com/c/7KPgxb8o) |
| 🟢 | – | – | 🧾 Godkjenne refusjonskrav i to trinn, helt eller med redusert beløp. Saksbehandler innstiller, og beslutter med budsjettdisponeringsmyndighet godkjenner eller returnerer. De kan ikke være samme person. Godkjenning krever bekreftet sluttrapport ([#308](https://github.com/navikt/ekspertbistand/pull/308)). | [758](https://trello.com/c/VpYG6n6E) |
| 🟢 | – | – | 🧾 Én oppgave per sak i sakslista. Saksbehandler kan kontrollere vedleggene i refusjonskravet før sluttrapporten er kommet, og kontrollen lagres som `KONTROLLERT` ([#308](https://github.com/navikt/ekspertbistand/pull/308)) | [747](https://trello.com/c/TWTQhjad) |
| 🟢 | – | – | 🛤️ Arbeidsgiver ser godkjent refusjonskrav på ny rute, med beløp, vedtaksdato og brevutkast ([#308](https://github.com/navikt/ekspertbistand/pull/308)) | [758](https://trello.com/c/VpYG6n6E) |
| 🟢 | – | – | 🧾 Hendelser når refusjonskravet er godkjent eller avslått, med post i saksloggen: `RefusjonskravGodkjent` med beløp ([#308](https://github.com/navikt/ekspertbistand/pull/308)) og `RefusjonskravAvslatt` ([#320](https://github.com/navikt/ekspertbistand/pull/320)) | [716](https://trello.com/c/BvM7Dir9) |
| 🔴 | uke 7 | `XS ▪` | 📤 UU: «Send inn» for sluttrapport er aktiv uten fil og viser valideringsfeil, som for refusjonskravet | [745](https://trello.com/c/TAuOtd4F) |
| 🟢 | – | – | 🧾 Avslå refusjonskrav i to trinn: saksbehandler innstiller avslag, og beslutter avslår eller returnerer. Avslag krever bekreftet sluttrapport. Arbeidsgiver ser avslaget og brevutkastet på ny rute ([#320](https://github.com/navikt/ekspertbistand/pull/320)). | [750](https://trello.com/c/B0m15puw) |
| 🟢 | – | – | 📣 Forhåndsvarsle arbeidsgiver før avslag på refusjonskravet, med begrunnelse og tre ukers frist for å svare. Arbeidsgiver kan svare med vedlegg, og svaret lagres. Svaret lukkes når saken sendes til beslutter. Forhåndsvarselet journalføres, sladdet ved kode 6/7 ([#320](https://github.com/navikt/ekspertbistand/pull/320)). Journalføring av det endelige avslaget er i 778, og varselet i 752. | [750](https://trello.com/c/B0m15puw) |
| 🟡 | uke 7 | `M  ■■` | 📝🗄️ Journalføre vedtaksbrevet om refusjonen på arbeidsgivermappa, sladdet ved kode 6/7, nøyaktig én gang og med hendelse. Gjelder også avslag. Teksten ved godkjent krav er fra fag ([#327](https://github.com/navikt/ekspertbistand/pull/327)). Teksten ved avslag mangler. | [778](https://trello.com/c/leqZ3pIE) |
| 🔴 | uke 7 | `S  ■` | 🧾 Kvitteringsside etter at saksbehandler eller beslutter har behandlet refusjonskravet. I dag blir de stående på saken. | [767](https://trello.com/c/wW6qJUbI) |
| 🔴 | uke 7 | `M  ■■` | 🗄️ Journalføre sluttrapporten på personmappa når den er mottatt | [701](https://trello.com/c/fHjZ4Yue) |
| 🔴 | uke 7 | `S  ■` | 📣 Varsle arbeidsgiver når refusjonskravet er godkjent eller avslått. Deltaker varsles ikke. | [752](https://trello.com/c/yPKPEVcv) |
| 🔴 | uke 7 | `M  ■■` | 📣 Påminnelser til arbeidsgiver før refusjonsfristen, når sluttrapporten eller refusjonskravet ikke er sendt inn. Om det blir én eller to, er uavklart. 751 er slått sammen med 760 (17.12.). | [760](https://trello.com/c/pnmicyKL) |
| 🔴 | uke 7 | `M  ■■` | 💸 Fristen går ut uten sluttrapport og refusjonskrav: forhåndsvarsle arbeidsgiver, avslutt saken og frigjør beløpet ved å annullere bestillingen i OeBS. Mangler sluttrapporten, avslås ikke kravet. Tilsagnet annulleres når fristen går ut (Hanna og Ida, 9.12.). | [760](https://trello.com/c/pnmicyKL) |
| 🔴 | uke 7 | `M  ■■` | 💸 Avslutte saken etter utbetaling og sluttrapport. Statusen `AVSLUTTET` finnes, men ingen hendelse setter den ennå. Ikke det samme som at tiltaksgjennomføringen er avsluttet (759). | [753](https://trello.com/c/QaGL2k56) |
| 🔴 | uke 7 | `S  ■` | 📣 Oppgave til arbeidsgiver om å sende inn sluttrapport og refusjonskrav når tiltaksgjennomføringen er avsluttet. Oppgaven sier at begge må være registrert hos Nav innen fristen for at kravet om refusjon skal gjelde (Ken, 17.12.). | [760](https://trello.com/c/pnmicyKL) |
| 🔴 | uke 7 | `S  ■` | 📣 Varsle arbeidsgiver om å sende inn sluttrapporten på nytt når saksbehandler har bedt om ny innsending (717) | [782](https://trello.com/c/7qfd4pdu) |
| 🔴 | uke 11 | `S  ■` | 📤 Åpne innsending av refusjon og sluttrapport for arbeidsgiver i prod (i dag bare utenfor prod) | – |

Gjenstår: cirka 18 dager.

### Trekke, avvise og avbryte

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | 🚫 Saksbehandler trekker eller avviser søknaden før vedtak, med årsak. Saken og søknaden får egen sluttstatus. En godkjent søknad kan ikke trekkes ([#325](https://github.com/navikt/ekspertbistand/pull/325), 14.12.). | [739](https://trello.com/c/SyXB58aF), [740](https://trello.com/c/QPzCH0td) |
| 🟢 | – | – | 🚫 Informasjon til arbeidsgiver og deltaker når søknaden er trukket eller avvist: varsel og visning på ny rute for arbeidsgiver, brev med dokdist til deltaker, og brevet journalføres på både arbeidsgivermappa og personmappa. Ved trekk står det at arbeidsgiver mister klageretten. Med statistikken ([#325](https://github.com/navikt/ekspertbistand/pull/325), 14.12.). Brevtekstene gås gjennom sammen med de andre brevene (678). | [739](https://trello.com/c/SyXB58aF), [740](https://trello.com/c/QPzCH0td) |
| 🔴 | uke 7 | `L  ■■■` | 🚫 Avbryte tiltaket: saksbehandler legger inn ny sluttdato i et notatfelt, og arbeidsgiver og deltaker får vedtak. Tilsagnet annulleres ikke, og arbeidsgiver kan fortsatt sende sluttrapport og refusjonskrav. Sluttdatoen på tilsagnet må endres (økonomiregelverket). Om det betyr ny bestilling i OeBS, er uavklart. | [741](https://trello.com/c/KNcxovZp) |
| 🔴 | Uavklart | – | Omgjøring av vedtak: nytt vedtak til arbeidsgiver og deltaker, og det gamle tilsagnet annulleres. Ikke regnet med. Grovt anslag: 2 uker eller mer. | [689](https://trello.com/c/KwIMHZP9) |
| 🔴 | Uavklart | – | Forlenge tiltaksperioden. Kortet har ingen beskrivelse. I demoen ble 3 måneder nevnt, ved å annullere tilsagnet og lage et nytt uten at saksbehandler ser det. Ikke regnet med, se spørsmål 22. | [779](https://trello.com/c/UXgItTyr) |

Gjenstår: cirka 5 dager, uten omgjøring og forlengelse. Teksten til
avbrudd må komme fra fag.

### Prodsetting og overgang fra Arena

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | Automatisk deploy av saksbehandling til dev | [481](https://trello.com/c/4VdvOjsW) |
| 🔴 | uke 9 og 11 | `L  ■■■` | 🚦 Prod-manifest for saksbehandling og overgang fra Arena-flyten | [754](https://trello.com/c/IpHIBOAK) |
| 🔴 | uke 9 | `M  ■■` | 📡 Salesforce får arbeidsgiveraktivitet for nye saker fra go-live (i dag Kafka fra Arena) | [552](https://trello.com/c/6mVfQgod) |
| 🟢 | – | – | 📡 Modia viser tiltaket for nye saker fra go-live (i dag fra Arena). Vi publiserer innvilgede deltakelser på et compacted topic, og Team Valp viser dem i tiltakshistorikken ([#309](https://github.com/navikt/ekspertbistand/pull/309), bare dev). Valp tester mottaket før uke 9. Aktivitetsplanen får ikke aktivitetskort (744). | [596](https://trello.com/c/bgtBcIzk), [743](https://trello.com/c/eBs2DNWQ) |
| 🟢 | – | – | 📡 Hendelsen `TiltaksgjennomforingAvsluttet` når sluttdatoen har passert eller sluttrapporten er mottatt, det som skjer først. Én hendelse per innvilget sak, med post i saksloggen ([#312](https://github.com/navikt/ekspertbistand/pull/312)). | [759](https://trello.com/c/NX6zvUtS) |
| 🟢 | – | – | 📡 Når tiltaksgjennomføringen er avsluttet (759), får tiltakshistorikken hos Team Valp `AVSLUTTET`, og saksstatistikken i datavarehuset (BigQuery) får en egen deltakelsestabell med viewet `tiltaksdeltakelse_delt` til Team Oppfølging. `sak_nummer` i statistikken er det korte saksnummeret Team Sak ba om ([#326](https://github.com/navikt/ekspertbistand/pull/326), 14.12.). | [761](https://trello.com/c/P5Xf7oqT) |
| 🟢 | – | – | 🧾 Projeksjonene venter på neste hendelse i stedet for å hoppe over den. Gjelder alle projeksjonene, også statistikken ([#340](https://github.com/navikt/ekspertbistand/pull/340)). | [776](https://trello.com/c/3HVBRiKQ) |
| 🔴 | uke 7 | `S  ■` | 🧾 Gå gjennom rekkefølgen på hendelsene før prod, og endre det som bør endres | [768](https://trello.com/c/dMd413TA) |
| 🔴 | uke 9 | `L  ■■■` | 🧪 Akseptansetest og opplæring med saksbehandlere | [755](https://trello.com/c/FnxpyBFS) |
| 🔴 | uke 9 | `XS ▪` | 🚦 Gjøre Entra-gruppene synlige i prod og bestille visning i Mine tilganger | [687](https://trello.com/c/zAfM9svq) |
| 🔴 | uke 9 | `XS ▪` | 📡 Avklare hvor saksbehandlingsløsningen åpnes fra, for eksempel Modia | [711](https://trello.com/c/MfEIrQO6) |

Gjenstår: cirka 14 dager. Salesforce er et grovt anslag til vi vet hvordan
de tar imot data.

### Etterlevelse, sikkerhet og drift

| Status | Frist | Størrelse | Leveranse | Trello |
|:------:|---------|-----------|-----------|--------|
| 🟢 | – | – | Statistikk til datavarehus (BigQuery) | [480](https://trello.com/c/AH74rdE8) |
| 🟡 | uke 9 | `XS ▪` | Trusselmodell, verdivurdering, livsløp og ROS er ferdige, også at arbeidsgiver ser navnet på deltaker med fortrolig adresse. ROS venter på godkjenning (30.11.). | [582](https://trello.com/c/80W3GhIB) |
| 🟢 | – | – | Juridisk logg (ikke-benekt): kravet er dekket av vår egen arkitektur, der hendelsesloggen viser hva som er besluttet og varslet. Vi kobler oss ikke på den felles løsningen (30.11.). | [555](https://trello.com/c/94yFdkSX) |
| 🟢 | – | – | Begrense hver frontend til sin del av backend-API-et: løst med sjekk av claims i backend ([#254](https://github.com/navikt/ekspertbistand/pull/254), 633). Kortet er lukket som duplikat. | [603](https://trello.com/c/XED3wgnm) |
| 🟢 | – | – | Validere klient i token i backend: TokenX `client_id` og Entra `azp_name` ([#254](https://github.com/navikt/ekspertbistand/pull/254)) | [633](https://trello.com/c/jdsNoa2n) |
| 🟡 | uke 11 | `S  ■` | 📜 Oppslagslogg og ArcSight (sikkerhetsfunn M2, M3): teknisk ferdig. Gjenstår en siste gjennomgang ved lansering. | [553](https://trello.com/c/s5v5Occl), [664](https://trello.com/c/3qjMQJdw) |
| 🔴 | uke 9 | `M  ■■` | Auditlogging av databaseendringer: gjelder oss og må skrus på før lansering | [554](https://trello.com/c/y5GXvQ7x) |
| 🔴 | Etter | `L  ■■■` | 🛡️ Stanse behandling og slette. Manuell prosess i første release, uten systemstøtte (14.12.). | [584](https://trello.com/c/ft1q5B6v) |
| 🔴 | Etter | `M  ■■` | 🛡️ Slette søknad når deltaker trekker seg. Manuell prosess i første release (14.12.). | [607](https://trello.com/c/aegaxk5R) |
| 🔴 | uke 9 | `S  ■` | Ekspertbistand i behandlingskatalogen | [665](https://trello.com/c/LAZXAYcx) |
| 🔴 | uke 9 | `M  ■■` | Disaster recovery-plan, testet | [591](https://trello.com/c/4xGXShb5) |
| 🔴 | uke 9 | `S  ■` | Alerts som `PrometheusRule` | [619](https://trello.com/c/VBAPFZPH) |
| 🔴 | uke 9 | `M  ■■` | UU-tester i bygg for saksbehandling | [593](https://trello.com/c/Flaq2NEE) |
| 🟡 | uke 9 | `S  ■` | 📤 ClamAV API/v2: HTTP 503 betyr at skanningen ikke ble utført, og skal håndteres som mislykket skanning. Kortet er i DOING. | [762](https://trello.com/c/a3tWU8oj) |
| 🟢 | – | – | Vise tydelig i saksbehandling at deltaker har adressebeskyttelse (krav 255), i sakslista og i saken ([#211](https://github.com/navikt/ekspertbistand/pull/211)) | [592](https://trello.com/c/jRixpurm) |
| 🔴 | Etter | `S  ■` | Trivy-skanning i alle repoene til Team FAGER | [723](https://trello.com/c/OdwpRBtJ) |

Gjenstår: cirka 12 dager. Etterlevelse ble nedjustert 30.11., og stans og sletting er en
manuell prosess i første release (14.12.). Se [Avklart](#avklart).

## Hva må være med i første release

Klagebehandling er utenfor scope. Det løses trolig felles, utenfor teamet.
Tilbakekreving er også utenfor scope. Økonomi gjør det manuelt.

### 1. Søknad (arbeidsgiver)

| Hva | Status |
|-----|--------|
| Søknadsskjema, innsending, journalføring | 🟢 Ferdig, i prod |
| 🧹 Makssats per startdato (24 900 kr) | 🟢 Ferdig |
| 🧹 Fjerne «Hvilke utgifter skal tilskuddet dekke?» | 🟢 Ferdig ([#234](https://github.com/navikt/ekspertbistand/pull/234)) |
| 🪪 **Aa-reg: deltaker må ha arbeidsforhold hos valgt virksomhet.** Arbeidsgiver taster fnr, vi slår opp i Aa-reg og viser navn fra PDL. Uten arbeidsforhold kan søknaden ikke sendes inn. Backend validerer på nytt ved innsending. Arbeidsgiver ser navnet også når deltaker har fortrolig adresse, og det må stå i ROS og etterlevelse. | 🟢 I prod fra 9.11. ([#230](https://github.com/navikt/ekspertbistand/pull/230)), i både v1 og v2 av skjemaet. Arbeidsgiver kan legge inn seg selv, men må bekrefte det. |
| 🛤️ **Ny rute bak feature toggle.** Søknaden og alt arbeidsgiver ser i ny løsning, lages som nye sider på en egen rute. Dagens sider beholdes uendret for Arena-saker. Det er enklere å lage nye visninger på en rute med feature toggle enn å toggle funksjoner i sider som er i prod. | 🟢 Ruta finnes ([#238](https://github.com/navikt/ekspertbistand/pull/238)), bak `EKSPERTBISTAND_V2`, bare utenfor prod. Kvitteringen og tilskuddsbrevet i ekspansjonskort er ferdige (680, 681, 707). |
| Lagre adressebeskyttelse og skjerming ved opprettelse | 🟢 Ferdig |
| 📨 **Varsle deltaker når søknaden er sendt inn, med kopi av søknaden.** Kopien journalføres som utgående på personmappa og distribueres med dokdist. | 🟢 I prod fra 11.11. ([#251](https://github.com/navikt/ekspertbistand/pull/251)), i dagens Arena-flyt. |
| 📨 **Arbeidsgiver får beskjed i søknadsskjemaet** om at deltaker får kopi av søknaden, før søknaden sendes inn. | 🟢 I prod, i v1 og v2 |
| 🧹 Sikkerhetsfunn H1 (andres utkast kan leses/endres) og H2 (sletting stopper ved vedtak) | 🟢 Ferdig |
| 📤 Sikkerhetsfunn M4: minnebruk ved opplasting av sluttrapport og refusjon | 🟢 Ferdig |
| 🐛 Utkastet lagres ikke når virksomheten til eksperten inneholder kontrolltegn | 🟢 Ferdig ([#269](https://github.com/navikt/ekspertbistand/pull/269), 714) |
| Ikke opprette utkast før deltaker er bekreftet | 🟢 Ferdig ([#269](https://github.com/navikt/ekspertbistand/pull/269), 708) |
| Opphørte virksomheter kan ikke velges som ekspert | 🟢 Ferdig ([#334](https://github.com/navikt/ekspertbistand/pull/334), 780) |

### 2. Saksbehandling fram til vedtak

| Hva | Status |
|-----|--------|
| Innlogging, roller, enheter, Tilgangsmaskinen (KJERNE) | 🟢 Ferdig i dev |
| Ruting via Norg, egne ansatte og kode 6/7 | 🟢 Ferdig |
| Listevisning, tildeling, sakslogg, foreløpig vedtak, beslutter, retur | 🟢 Ferdig i dev |
| 📝 Brevmaler for vedtak (seks maler) | 🟢 Fag har godkjent tekstene (678, [#327](https://github.com/navikt/ekspertbistand/pull/327)). Alle brev har saksnummer (774). Brevene til deltaker viser ikke tilskuddsbeløpet. |
| ⚖️ Vilkårene «Deltaker er enig» og «Arbeidsforhold» settes **automatisk oppfylt**, med taggen «Automatisk». Saksbehandler kan overstyre, og da forsvinner taggen. | 🟢 Ferdig i dev ([#267](https://github.com/navikt/ekspertbistand/pull/267), 655) |
| ⚖️ Tre nye vilkår | 🟢 Ferdig ([#292](https://github.com/navikt/ekspertbistand/pull/292), 656) |
| Småfiks i GUI: «Beløp», handlingskolonnen i sakslista og aktiv vedtaksfane | 🟢 Ferdig ([#258](https://github.com/navikt/ekspertbistand/pull/258)) |
| Småfiks i GUI: beslutter kan ikke endre vilkår, breadcrumb med arbeidsgiver og deltaker | 🟢 Ferdig ([#265](https://github.com/navikt/ekspertbistand/pull/265), [#292](https://github.com/navikt/ekspertbistand/pull/292); 653, 636) |
| Notat i saken og virksomhetstype i sakslista | 🟢 Ferdig ([#302](https://github.com/navikt/ekspertbistand/pull/302), [#296](https://github.com/navikt/ekspertbistand/pull/296); 736, 737) |
| Permalenker til saker og småfiks i GUI | 🟢 Ferdig ([#335](https://github.com/navikt/ekspertbistand/pull/335), [#328](https://github.com/navikt/ekspertbistand/pull/328); 764, 765, 766) |
| Vise om deltaker er på andre tiltak, fra tiltakshistorikken | 🟡 I DOING (746). Hanna har laget skisse. |
| Arena-saker i sakslista | 🔴 Kort finnes (734). Uavklart om de skal vises. |
| Saksbehandler ser om deltaker har reservert seg i KRR | Etter lansering (719). Dokdist velger kanal etter KRR, så deltaker får brevet uansett. |
| Lenker fra deltaker til Aa-reg, Modia og Gosys | 🔴 Kort finnes (710) |
| Idempotens og samtidighet: to raske kall mot samme sak får begge 202, men bare det ene får effekt | 🔴 Kort finnes (694). Oppdaget i arbeidet med 691. |
| 📜 Hendelser som viser hva arbeidsgiver ble varslet om (ikke-benekt), der de mangler i dag | 🟢 Ferdig ([#266](https://github.com/navikt/ekspertbistand/pull/266), 598) |

### 3. Etter vedtak: brev, journalføring og varsel

Når beslutter fatter vedtaket i dev, lages og journalføres brevet til
arbeidsgiver, pengene settes av i OeBS, og arbeidsgiver får varsel og ser
vedtaket på ny rute. Brevet til deltaker er under arbeid.

| Hva | Status |
|-----|--------|
| 🗄️📝 Lage og journalføre vedtaksbrevet til arbeidsgiver på arbeidsgivermappa. I nye saker er dette tilsagnsbrevet, med beløp og refusjonsfrist. | 🟢 Ferdig i dev ([#237](https://github.com/navikt/ekspertbistand/pull/237)) |
| 🗄️ Sladde deltaker ved kode 6/7 i vedtaksbrevet som journalføres på arbeidsgivermappa | 🟢 Ferdig i dev ([#237](https://github.com/navikt/ekspertbistand/pull/237)), som Team Tiltak. Arbeidsgiver ser brevet usladdet. |
| 🗄️ Sladde deltaker ved kode 6/7 i søknaden som journalføres på arbeidsgivermappa | 🟢 Ferdig ([#261](https://github.com/navikt/ekspertbistand/pull/261)) |
| 🗄️ Journalføre vedtaksbrevet til deltaker på personmappa | 🟢 Ferdig i dev (646, [#311](https://github.com/navikt/ekspertbistand/pull/311)). |
| 🔔 **Varsle arbeidsgiver om vedtak** (innvilget og avslag) via notifikasjonsplattformen | 🟢 Ferdig i dev ([#252](https://github.com/navikt/ekspertbistand/pull/252)). Varselet lenker til vedtaket på ny rute. |
| 🛤️ **Arbeidsgiver ser vedtaket på ny rute:** innvilget, innvilget med redusert beløp eller avslått, med brevet. Dagens visning av tilsagnsbrevet beholdes for Arena-saker. | 🟢 Ferdig i dev ([#250](https://github.com/navikt/ekspertbistand/pull/250)) |
| 📬 **Varsle deltaker om vedtak.** Vedtaksbrevet distribueres med dokdist og vises under «Dine saker» på nav.no. | 🟢 Ferdig i dev (599, [#311](https://github.com/navikt/ekspertbistand/pull/311)). Dokdist lager en oppgave på Min side og sender brevet i posten hvis deltaker ikke åpner det. Det dekker etterlevelseskrav 204. |

Arbeidsgiver får vedtaksbrevet i vår løsning, rendret usladdet med Gotenberg.
Vi henter aldri PDF fra Joark til arbeidsgiver. Beskjeden på
notifikasjonsplattformen lenker til vedtaket på ny rute. Dagens visning
beholdes for Arena-saker.

Deltaker får kopi av søknaden og vedtaksbrevet med dokdist, slik Team Tiltak
sender vedtak til deltaker. Kopien av søknaden er i prod, og vedtaksbrevet
gjenbruker det samme:

- Brevet journalføres som **utgående** journalpost med deltaker som bruker og
  mottaker. Da vises det under «Dine saker» på nav.no. Dokarkiv henter navnet
  på mottakeren fra PDL.
- `DokDistClient` sender den ferdigstilte journalposten til
  [dokdistfordeling](https://github.com/navikt/dokdistfordeling) med
  `distribusjonstidspunkt = KJERNETID`. `bestillendeFagsystem` og
  `dokumentProdApp` er `EKSPERTBISTAND`.
- `distribusjonstype` er `ANNET` for kopien av søknaden og `VEDTAK` for
  vedtaksbrevet.
- Dokdist velger kanal etter KRR, også papirbrev. Svarer dokdist 409, er
  journalposten allerede distribuert, og handleren regner det som suksess.

### 4. Økonomi (OeBS via tiltaksøkonomi)

| Hva | Status |
|-----|--------|
| 🏦 Klient, outbox, producer, status-consumer, topic-manifester | 🟢 Ferdig. Kjører i dev fra 20.11. ([#259](https://github.com/navikt/ekspertbistand/pull/259)). Ikke startet i prod. |
| 🔢 Egen nummerserie og kildesystem hos OeBS (OEBS-2283) | 🟢 Godkjent |
| 🏦 Valp leser bestillingene våre (ACL på topicet vårt, consumer hos Valp) | 🟢 Ferdig |
| 🏦 Lesetilgang for oss til status-topicene hos Valp | 🟢 Dev (Valp [#8572](https://github.com/navikt/mulighetsrommet/pull/8572)). 🟡 Prod venter på Valp [#8573](https://github.com/navikt/mulighetsrommet/pull/8573) (769). |
| 🏦 Teste bestilling og kvittering mot OeBS i T1 | 🟢 Runde 1 godkjent 13.11. (705). Bestillingen går fra `SENDT` til `AKTIV`, og samme melding to ganger gir ingen dobbel bestilling. |
| 🏦 Teste annullering mot OeBS i T1 | 🟢 Testet teknisk 13.11. (706). Ingen flyt annullerer ennå, se spørsmål 3 og 4. |
| 🏦 Status fra OeBS til saksgangen, med sakslogg for `SENDT`, `AKTIV` og `FEILET` | 🟢 Ferdig ([#259](https://github.com/navikt/ekspertbistand/pull/259), 726) |
| 🏦 **Kostnadssted er behandlende enhet**, uten velger. Ved Vikafossen brukes enheten saken ville fått uten adressebeskyttelse. Alle kostnadsstedene må finnes i OeBS, både i T1 og prod. | 🟢 Ferdig (772, [#321](https://github.com/navikt/ekspertbistand/pull/321)). Velgeren fra [#291](https://github.com/navikt/ekspertbistand/pull/291) (728) er koblet fra i GUI, og koden er beholdt. Arena-saker får ikke forslag. |
| 🏦 Skru på OeBS i prod | 🔴 Kort finnes (757) |
| 🔢 Sak-ID som løpenummer som matcher OeBS | 🟢 Ferdig |
| 🏦 Sette av penger (bestilling) når vedtaket er innvilget | 🟢 Ferdig |
| 💸 Utbetale (faktura) når refusjonskravet er godkjent, og gjøre opp bestillingen i samme melding | 🟢 Ferdig i dev (679, [#339](https://github.com/navikt/ekspertbistand/pull/339)). Oppgjøret frigjør resten av beløpet. Runde 2 mot T1 (756) venter på OeBS. |
| 🏦 Feil fra OeBS: teamet får alert og ser feilkoden i saksloggen. OeBS retter og sender ny kvittering. Tiltaksøkonomi sender ikke faktura før bestillingen er aktiv. | 🟢 Ferdig (726). Mer trengs ikke: vi flagger eller låser ikke saken (724, 3.12.). |
| 🏦 Registrere ekspertbistand som økonomisystem (blant annet i Ardoq) | 🔴 Kort finnes (690) |
| Tiltakskode og konto registrert hos Team VALP | 🟡 Virker i T1 (runde 1). Bekreft at det er på plass i prod. |

#### Kjente feil fra OeBS

Valp sender feilkode og feilmelding sammen med `FEILET`
([mulighetsrommet#8631](https://github.com/navikt/mulighetsrommet/pull/8631)),
og saksloggen viser dem. Begge feltene kan mangle: bestillinger har som regel
både kode og melding, fakturaer bare melding. Vi bruker dem bare som
metadata. I prod har OeBS rettet alle feil Valp har sett, og sendt ny
kvittering med `AKTIV`. Hilde-Mari har delt et utvalg av kjente feil, og
Valp har dokumentert feil de har sett i prod
([Feilkoder fra OeBS](https://github.com/navikt/mulighetsrommet/tree/main/mulighetsrommet-tiltaksokonomi#feilkoder-fra-oebs-og-indikasjoner-p%C3%A5-hva-det-kan-bety)). Vi fyller på der når vi får forklaring
fra OeBS på nye feil. Ifølge Sondre skjer flere av feilene trolig bare i dev.

| Feilkode | Feilmelding | Område | Hva vi gjør |
|----------|-------------|--------|----------------|
| `PO_PDOI_ZERO_QTY` | Feil: Mengden må være større enn 0. | Antall | Feil i meldingen vår. Rett og send ny bestilling. |
| `PO_PDOI_INVALID_PROJ_INFO` | Feil: Prosjektopplysninger for konteringen er ikke gyldig. Valideringsfeil for prosjekt-/aktivitet. Kontakt Oracle Norge. | Prosjektopplysning | Feilkonfigurasjon hos OeBS, for eksempel tilsagnsår for langt fram i tid (Valp). Meld til OeBS. Send ny bestilling når det er rettet. |
| `PO_PDOI_INVALID_CHG_ACCOUNT` | Feil: Kostnadskonto (verdi = 0) er ikke en gyldig kostnadskonto. | Kontering | Trolig feil kostnadssted. E-2026/1000008-1 feilet slik i dev før vi hadde kostnadssted (20.11.). Valp sender firesifret enhet, som OeBS mapper til sekssifret kostnadssted, så kostnadsstedet må finnes i OeBS. Kostnadssted er behandlende enhet (727). |
| `PO_PDOI_CHARGE_FAILED` | Feil: Generering av Kostnadskonto mislyktes. | Kontering | Oppsett hos OeBS eller Valp, ifølge Hilde-Mari en annen konteringsfeil enn over. |
| `PO_PDOI_INVALID_ACTION` | Feil: Handling (VERDI= ) er ugyldig. | | Feil i meldingen vår. |
| `PO_PDOI_DOC_NUM_UNIQUE` | Feil: Dokumentnummeret må være unikt. ................. eksisterer allerede. | Tilsagnsnummer må være unikt | Nummeret er brukt før. Bekrefter at en ny bestilling må ha nytt nummer. |
| `PO_PDOI_INVALID_VENDOR` | Feil: Den angitte leverandøren (VERDI = 26643091) er ugyldig eller inaktiv. Velg en annen leverandør. (COLUMN_NAME=VENDOR_ID) | Leverandør | Meld til OeBS. Vi sender bare organisasjonsnummeret, så vi kan ikke rette dette selv. |
| `PO_PDOI_DERV_ERROR` | Feil: Avledningsfeil: Angitt VENDOR_NAME (VERDI= .................) er ugyldig. | Leverandør | Som over. |
| `PO_PDOI_COLUMN_NOT_NULL` | Feil: Kolonnen VENDOR_SITE_ID skal ikke være NULL. (VALUE=) | Leverandørsted | Som over. |
| `PO_PDOI_DERV_ERROR` | Feil: Avledningsfeil: Angitt VENDOR_SITE_CODE (VERDI= 987138130) er ugyldig. | Leverandørsted | Som over. |
| `DUPLICATE INVOICE NUMBER` | (faktura) | Duplikat | Tiltaksøkonomi sender på nytt når et HTTP-kall feiler, og kan da lage duplikat. Løser seg selv når OeBS har utbetalt den første (Valp). Ingen handling. |

### 5. Refusjon og sluttrapport

| Hva | Status |
|-----|--------|
| 📤 Arbeidsgiver sender inn refusjonskrav og sluttrapport | 🟢 Bygget, bare utenfor prod. Justering etter Figma og åpning i prod har egne rader. Ett krav per sak, knyttet bare til saken ([#247](https://github.com/navikt/ekspertbistand/pull/247)). |
| 📤 Beløp i refusjonskravet kan ikke overstige innvilget beløp | 🟢 Ferdig |
| 📤 Justere refusjonskravet og sluttrapporten etter Figma: vis avsatt beløp og fristen | 🟢 Ferdig (685, 686, [#286](https://github.com/navikt/ekspertbistand/pull/286)) |
| 📤 Saksbehandler bekrefter sluttrapporten eller ber om ny innsending når feil dokument er sendt inn | 🟢 Ferdig ([#297](https://github.com/navikt/ekspertbistand/pull/297), 715, 717) |
| 📤 Saksbehandler ber om nytt refusjonskrav, og arbeidsgiver sender inn på nytt | 🟢 Ferdig i dev ([#299](https://github.com/navikt/ekspertbistand/pull/299), 729). Varsel og påminnelse er ikke med. |
| 🧾 Én oppgave per sak i sakslista, og kontroll av refusjonskravet før sluttrapporten er kommet | 🟢 Ferdig i dev (747, [#308](https://github.com/navikt/ekspertbistand/pull/308)) |
| 🛤️ Arbeidsgiver ser godkjent og avslått refusjonskrav på ny rute | 🟢 Ferdig i dev ([#308](https://github.com/navikt/ekspertbistand/pull/308), [#320](https://github.com/navikt/ekspertbistand/pull/320)). Utbetalt mangler. |
| 🛤️ Arbeidsgiver ser innsendt sluttrapport og refusjonskrav i ekspansjonskort på ny rute. Sluttrapporten vises bare med filnavn, fordi den kan inneholde sensitive personopplysninger. | 🟢 Ferdig i dev ([#268](https://github.com/navikt/ekspertbistand/pull/268), [#270](https://github.com/navikt/ekspertbistand/pull/270)) |
| Saksbehandler ser refusjonskrav, sluttrapport og vedlegg | 🟢 Ferdig i dev |
| 🧾 Refusjon og sluttrapport som egne oppgaver i oversikten | 🟢 Ferdig i dev ([#248](https://github.com/navikt/ekspertbistand/pull/248)) |
| 🧾 Hendelser for refusjonskrav og sluttrapport | 🟢 Mottatt ([#249](https://github.com/navikt/ekspertbistand/pull/249), 702), bekreftet sluttrapport (715), godkjent krav ([#308](https://github.com/navikt/ekspertbistand/pull/308)) og avslått krav (716, [#320](https://github.com/navikt/ekspertbistand/pull/320)) er ferdige. |
| 🧾 **Behandle refusjonskrav** i to trinn: saksbehandler innstiller godkjenning (helt eller med redusert beløp) eller avslag. Beslutter med budsjettdisponeringsmyndighet godkjenner og sender til utbetaling, avslår eller returnerer. Én sak har ett refusjonskrav, som kan ha flere vedlegg. Sluttrapporten må være mottatt før kravet kan godkjennes (dobbeltsjekkes). | 🟢 Ferdig i dev. Godkjenning i to trinn (758, [#308](https://github.com/navikt/ekspertbistand/pull/308)) og avslag i to trinn (750, [#320](https://github.com/navikt/ekspertbistand/pull/320)). |
| 📝🗄️ Vedtaksbrev om refusjonen til arbeidsgiver, journalført på arbeidsgivermappa | 🟡 Kort finnes (778). Teksten ved godkjent krav er fra fag ([#327](https://github.com/navikt/ekspertbistand/pull/327)). Journalføring og teksten ved avslag gjenstår. |
| 🗄️ Journalføre sluttrapporten på personmappa | 🔴 Kort finnes (701) |
| 📣 Forhåndsvarsle arbeidsgiver før avslag på refusjonskravet | 🟢 Ferdig i dev (750, [#320](https://github.com/navikt/ekspertbistand/pull/320)): begrunnelse, svar fra arbeidsgiver med vedlegg og tre ukers svarfrist. Forhåndsvarselet journalføres. Svaret lagres, men journalføres ikke (spørsmål 21). |
| 📣 Varsle arbeidsgiver når refusjonskravet er godkjent eller avslått. Deltaker varsles ikke. | 🔴 Kort finnes (752). Ved avslag får arbeidsgiver også vedtaksbrev (778). |
| 📣 Påminnelser til arbeidsgiver før refusjonsfristen, når sluttrapporten eller refusjonskravet ikke er sendt inn | 🔴 Kort finnes (760, som 751 er slått sammen med 17.12.). Én eller to påminnelser er uavklart. |
| 💸 Fristen går ut uten krav: avslutte saken og frigjøre beløpet (annullere bestillingen i OeBS) | 🔴 Kort finnes (760), med forhåndsvarsel før beløpet frigjøres. Mangler sluttrapporten, avslås ikke kravet. Tilsagnet annulleres når fristen går ut (Hanna og Ida, 9.12.). Om det skjer automatisk, er et åpent spørsmål (3). |
| 💸 Avslutte saken når utbetalingen er gjort (`AVSLUTTET`) | 🔴 Kort finnes (753). Statusen finnes, men ingen hendelse setter den. |
| 📡 Hendelse når tiltaksgjennomføringen er avsluttet: sluttdatoen har passert, eller sluttrapporten er mottatt | 🟢 Ferdig (759, [#312](https://github.com/navikt/ekspertbistand/pull/312)) |
| 📣 Oppgave til arbeidsgiver om å sende inn sluttrapport og refusjonskrav når tiltaksgjennomføringen er avsluttet | 🔴 Kort finnes (760). Begge må være registrert hos Nav innen fristen (Ken, 17.12.). |
| 📣 Varsle arbeidsgiver om å sende inn sluttrapporten på nytt når saksbehandler har bedt om det | 🔴 Kort finnes (782) |
| 📤 Åpne innsending av refusjon og sluttrapport i prod | 🔴 Rutene er stengt i prod i dag |

Refusjon har naturlig slakk. Første refusjonskrav på en ny sak kommer først
når ekspertbistanden er gjennomført, altså uker til måneder etter første
vedtak. Hvis tida blir knapp, kan vi lansere søknad og vedtak først og
refusjonsbehandling noen uker etter. Det er en nødplan, ikke målet.

### 6. Prodsetting og overgang fra Arena

| Hva | Status |
|-----|--------|
| 🚦 Saksbehandlingsappen i prod | 🔴 Ingen `prod-gcp-saksbehandling.yaml` ennå |
| 🚦 Bytte prod fra Arena-flyten til `OpprettSak` (`basedOnEnvSuspending` i `configureEventHandlers`). Søknader sendt inn etter go-live går til oss, eldre saker blir i Arena. Ingen synk. | 🔴 Kort finnes (754) |
| Entra-grupper i prod og rutine for å be om tilgang (STS-56018, Mine tilganger) | 🟢 Ferdig |
| 📡 **Salesforce og Modia får data om nye saker fra go-live.** Salesforce leser i dag arbeidsgiveraktivitet fra et Kafka-topic i Arena, og Modia viser tiltaket fra Arena. | 🟡 Krav for overgangen. Modia: 🟢 innvilgede deltakelser publiseres på et compacted topic til tiltakshistorikken hos Team Valp (743, [#309](https://github.com/navikt/ekspertbistand/pull/309), bare dev). Avsluttet gjennomføring oppdateres også (761, [#326](https://github.com/navikt/ekspertbistand/pull/326)). Ingen aktivitetskort (744). Salesforce: mottaket er ikke avklart (552). |
| 🚦 Gjøre Entra-gruppene synlige i prod og bestille visning i Mine tilganger | 🔴 Kort finnes (687). Må være klart i uke 9, så saksbehandlerne rekker å be om tilgang før go-live. |
| 🧪 Akseptansetest og opplæring med saksbehandlere | 🔴 Kort finnes (755) |
| 📡 Hvor saksbehandlingsløsningen åpnes fra, for eksempel Modia | 🔴 Kort finnes (711), uten beskrivelse |

### 7. Etterlevelse, sikkerhet og drift (krav før prod)

| Hva | Status |
|-----|--------|
| Sletterutiner (10 år, 1 år for arbeidsgiver) | 🟢 Ferdig |
| 📜 Sikkerhetsfunn M2 og M3: sakslogg og oppslagslogg til ArcSight | 🟡 Teknisk ferdig. En siste gjennomgang før saksbehandling åpnes i prod, cirka én dag. |
| Juridisk logg (ikke-benekt) | 🟢 Dekket av vår egen arkitektur (30.11.) |
| Auditlogging av databaseendringer | 🔴 Gjelder oss. Må skrus på før lansering. |
| 🛡️ Stanse behandling og slette (personvern, krav 262), sletting når deltaker trekker seg | 🔴 Etter lansering. Manuell prosess i første release, uten systemstøtte. Kortene står (584, 607, 14.12.). |
| ROS, behandlingskatalog (også for Aa-reg), PVK. ROS må dekke at arbeidsgiver ser navnet på deltaker med fortrolig eller strengt fortrolig adresse. | 🟡 ROS er ferdig og venter på godkjenning. Behandlingskatalogen har eget kort (665). |
| Disaster recovery-plan, testet | 🔴 Ikke startet |
| Alerts som `PrometheusRule` i stedet for Grafana | 🔴 Ikke startet |
| UU-tester i bygg for saksbehandling | 🔴 Ikke startet |
| Validere klient i token i backend (hindre kryssing mellom apper) | 🟢 Ferdig ([#254](https://github.com/navikt/ekspertbistand/pull/254)) |
| Vise tydelig i saksbehandling at deltaker har adressebeskyttelse (krav 255) | 🟢 Ferdig ([#211](https://github.com/navikt/ekspertbistand/pull/211), 592) |

### 8. Trekke, avvise, avbryte og omgjøre

Fra Hanna (e-post 16.11.). Klage er fortsatt utenfor scope.

| Situasjon | Når | Vedtak | Hvem får beskjed | Status |
|-----------|-----|:------:|------------------|--------|
| 🚫 **Trekke søknaden.** Arbeidsgiver vil trekke en søknad som ikke er behandlet, og mister da klageretten. I første omgang registrerer saksbehandler trekket. Arbeidsgiver kan ikke trekke søknaden selv. | Før vedtak. En godkjent søknad kan ikke trekkes. | Nei | Arbeidsgiver får varsel, deltaker brev med dokdist. Brevet journalføres på begge mappene. | 🟢 Ferdig (739, [#325](https://github.com/navikt/ekspertbistand/pull/325)) |
| 🚫 **Avvise søknaden.** Søknaden er kommet inn på feil grunnlag, for eksempel fordi deltaker ikke var informert. Vilkårene før søknad er ikke oppfylt, så saksbehandler behandler den ikke ordinært. | Før vedtak | Nei | Arbeidsgiver får varsel, deltaker brev med dokdist. Brevet journalføres på begge mappene. | 🟢 Ferdig (740, [#325](https://github.com/navikt/ekspertbistand/pull/325)) |
| 🚫 **Avbryte tiltaket.** Tiltaket er godkjent, og arbeidsgiver eller deltaker vil avslutte før planlagt slutt. Saksbehandler legger inn ny sluttdato i et notatfelt. Tilsagnet annulleres ikke, så arbeidsgiver kan fortsatt sende sluttrapport og refusjonskrav for påløpte utgifter. Deltaker skal ikke lenger stå på tiltak i Modia. Sluttdatoen på tilsagnet må endres. | Etter innvilget vedtak. Startdatoen spiller ingen rolle. | Ja | Arbeidsgiver og deltaker får vedtak | 🔴 Kort finnes (741) |
| **Omgjøre vedtaket.** Et vedtak må endres eller oppheves, etter klage eller fordi Nav finner en feil selv, for eksempel for lavt tilskudd eller feil ekspert. Gjelder retting og omgjøring etter forvaltningsloven kapittel 9 (§ 70 og § 71). Det gamle tilsagnet annulleres når nytt vedtak fattes. | Etter innvilget eller avslått vedtak | Ja | Arbeidsgiver og deltaker får vedtak | 🔴 Kort finnes (689). Ikke regnet med. |
| **Forlenge tiltaksperioden.** Arbeidsgiver trenger mer tid til å gjennomføre tiltaket. I demoen ble 3 måneder nevnt, ved å annullere tilsagnet og lage et nytt uten at saksbehandler ser kompleksiteten. | Etter innvilget vedtak | Uavklart | Uavklart | 🔴 Kort finnes (779), uten beskrivelse. Ikke regnet med, se spørsmål 22. |

Trekk og avvisning skjer før vedtak, så det finnes ingen bestilling i OeBS å
annullere. Ved avbrudd står bestillingen, fordi arbeidsgiver skal få dekket
påløpte utgifter, men sluttdatoen må endres. Om det krever annullering og ny
bestilling, er spørsmål 9. Omgjøring er den eneste av de fire som annullerer et
tilsagn.

Trekk og avvisning er ikke det samme som at deltaker trekker seg
([607](https://trello.com/c/aegaxk5R)). Da skal behandlingen stanses og søknaden slettes av
personvernhensyn (🛡️). I første release gjøres det manuelt, uten
systemstøtte (14.12.). Se spørsmål 9–13 under [Åpne spørsmål](#åpne-spørsmål).

### Kan vente til etter lansering

Utkast til prioritering. Rekkefølgen styres av tre spørsmål:

1. Stopper det saksbehandlingen?
2. Hvor fort etter lansering trenger vi det?
3. Mister vi data hvis vi venter?

Bruk ledig tid på det som står øverst.

| # | Hva | Størrelse | Hvorfor denne plassen | Trello |
|:-:|-----|-----------|------------------------|--------|
| 1 | Oversikt over saker og refusjonsstatus (erstatter skyggeregnskap) | `L  ■■■` | Fag fører egne Excel-lister i dag, og Arena ber om refusjonsstatus (ARENA-11719). Fag har bekreftet at det ikke er et krav. Det er lavthengende frukt, og behovet vokser når de første refusjonskravene kommer inn. | [609](https://trello.com/c/ymoKGEi1) |
| 2 | Playwright: fiks eller fjern | `XS ▪` å fjerne, `M  ■■` å fikse | Ustabile tester i bygget koster tid hver uke fram mot lansering. Avgjør det nå, selv om resten av lista venter. | [618](https://trello.com/c/jy6tu0ys) |
| 3 | Vis at deltaker bor i en annen region enn arbeidsgiver | `S  ■` | Vi ruter på arbeidsgivers kommune, så saksbehandler kan mangle tilgang til deltaker i andre systemer. Fag har en omvei (flytter deltaker midlertidig), men vi bør ikke bygge på den. | [668](https://trello.com/c/z9vYoiqe) |
| 4 | 🛡️ Stanse behandling og slette, også når deltaker trekker seg | `L  ■■■` + `M  ■■` | Personvern (krav 262). I første release er det en manuell prosess uten systemstøtte (14.12.). Bygg det når manuell sletting blir en belastning. | [584](https://trello.com/c/ft1q5B6v), [607](https://trello.com/c/aegaxk5R) |
| 5 | «Fullverdig» mock med mocket backend og testbrukere | `L  ■■■` | Gjør demo, akseptansetest og opplæring enklere. Har størst verdi hvis den er klar før akseptansetesten i uke 8. | [654](https://trello.com/c/sUrtiwWE) |
| 6 | Statistikk over antall returer | `S  ■` | Returer og årsaker lagres allerede, så tallene kan lages i etterkant uten at data går tapt. Avklar først hvem som trenger dem. | [649](https://trello.com/c/NojzDsa9) |
| 7 | Måle effekt på sykefravær med Team Sykefravær | `M  ■■`, mest avklaring | Målingen sammenligner sykefravær 6 måneder før og etter. Dataene ligger i datavarehuset, så ingenting går tapt ved å vente. Hanna mener selv at det kan vente. | [658](https://trello.com/c/B9xGKaTM) |
| 8 | Navneopprydding i koden, nais/apm | `XS ▪` – `S  ■` per endring | Ingen brukereffekt. Ta det når vi likevel jobber i koden. | [626](https://trello.com/c/wAfv2ZmE) |
| 9 | Trivy-skanning i alle repoene til Team FAGER | `S  ■` | Gjelder hele teamet, ikke bare ekspertbistand. Nais Console viser sårbarheter allerede. | [723](https://trello.com/c/OdwpRBtJ) |
| 10 | Vise KRR-reservasjon for deltaker i saksbildet | `S  ■` | Flyttet til «etter release». Dokdist velger kanal etter KRR, så deltaker får brevet uansett. | [719](https://trello.com/c/rVqtatv5) |
| 11 | Varsle veileder når sluttrapporten er mottatt | Ikke anslått | Lagt i «etter release» på Trello. Avklar behovet med veilederne. | [742](https://trello.com/c/y0fxDNDm) |
| 12 | Avklare hvilke rapporter og KPI-er saksbehandlerne trenger i løsningen | Avklaring | Henger sammen med oversikten (1) og returstatistikken (6). | [738](https://trello.com/c/61L9mswd) |
| 13 | Tilbakekreving | Avklaring | Økonomi gjør det manuelt. Se spørsmål 20. | [777](https://trello.com/c/NM9wQTTP) |

Frigjøring av beslutter (648) er tatt ut. Kortet ble lukket 27.11.: trengs
det senere, må det gjelde både saksbehandler og beslutter.

Refusjonsbehandling står ikke på denne lista. Den skal med i første
release, og å skyve den noen uker er bare en nødplan (se avsnitt 5).

## Tidslinje

Tidslinjen ligger som Gantt-diagram i
[lanseringsplan_2027-04-01.html](https://htmlpreview.github.io/?https://github.com/navikt/ekspertbistand/blob/lanseringsplan/planning/lanseringsplan_2027-04-01.html),
med én rad per område og uke for uke fram til 1. april. Grønt er ferdig, gult
pågår, og rødt gjenstår. Det røde står i en mulig rekkefølge før fristen og er
ikke fordelt på personer. Loddrette linjer viser fristene.

Lenken går via htmlpreview.github.io, fordi GitHub bare viser kildekoden. Den
viser versjonen på branchen `lanseringsplan`. Hvert steg har samme emoji i
diagrammet som i statusoversikten og i
[Hva må være med i første release](#hva-må-være-med-i-første-release).
Endrer vi planen, må vi oppdatere `OMRADER` i HTML-fila også.

### Frister

Kolonnen «Frist» i statusoversikten viser når hver oppgave må være ferdig.
Fristen kommer av det som skjer etterpå: akseptansetest, prodsetting og
go-live.

| Frist | Hva må være på plass | Hvorfor |
|-------|----------------------|---------|
| **Uke 7 (fredag 19.2.): klart til akseptansetest** | Alt saksbehandler og arbeidsgiver skal bruke ved go-live, er ferdig i dev: avslag på refusjonskrav med forhåndsvarsel, vedtaksbrevet om refusjonen, utbetaling testet mot OeBS i T1, avslutning av saken, varsler og påminnelser til arbeidsgiver, trekk, avvisning og avbrudd, og hendelsen når tiltaksgjennomføringen er avsluttet. Rekkefølgen på hendelsene er gått gjennom (768). | Akseptansetest og opplæring går i uke 8 og 9. Det vi endrer etterpå, må testes på nytt. Vinterferien er i uke 8 eller 9. |
| **Uke 9 (fredag 5.3.): prodklar** | ROS er godkjent, og ekspertbistand står i behandlingskatalogen. Auditlogging, alerts og UU-tester er på plass, og DR er testet. Saksbehandling er deployet i prod bak tilgangsgruppene, og gruppene er synlige i Mine tilganger. OeBS er skrudd på i prod, og ekspertbistand er registrert som økonomisystem. Salesforce og Team Valp har testet mottaket av data om nye saker. Akseptansetesten er ferdig, og vi har hatt generalprøve på overgangen i dev. | Vi trenger to uker til å rette feil fra akseptansetesten og gjøre overgangen. Saksbehandlerne må rekke å be om tilgang. |
| **Uke 11 (fredag 19.3.): go-live** | Arena stenger for nye ekspertbistand-saker, og søknader sendt inn etter go-live behandles hos oss. Arena behandler ferdig sakene som ligger der. Refusjon og sluttrapport er åpnet for arbeidsgiver i prod. Siste gjennomgang av oppslagsloggen og ArcSight er gjort. | Fristen er 1. april. Påsken er i uke 12 og 13, og vi prodsetter ikke i påskeuka. |

De største blokkene med frist i uke 7 er refusjonen (cirka 18 dager) og
avbrudd av tiltaket (5 dager). Fakturaen mot OeBS ([#339](https://github.com/navikt/ekspertbistand/pull/339)), avslag med
forhåndsvarsel ([#320](https://github.com/navikt/ekspertbistand/pull/320)) og trekk og avvisning ([#325](https://github.com/navikt/ekspertbistand/pull/325)) er ferdige.

Fram til uke 7 har vi 7 arbeidsuker (uke 1–7) for tre utviklere, minus
ferie. Det holder hvis refusjonen og avbruddet starter i uke 1.

### Siste dato for eksterne svar

| Avhengighet | Trengs innen | Hvis ikke |
|-------------|--------------|-----------|
| 📡 Hvordan Salesforce vil ta imot data om nye saker. Team Valp svarte 30.11. om tiltakshistorikken (743). | Uke 49 (passert) | Vi rekker ikke å bygge det til uke 9. Uten data kan vi ikke gå live, fordi Salesforce skal ha nye saker fra go-live. |
| 💸 OeBS er klare for runde 2: faktura og oppgjør av bestillingen i T1 | Uke 2 | Fakturaen er bygget mot kontrakten ([#339](https://github.com/navikt/ekspertbistand/pull/339)), men vi rekker kanskje ikke å teste mot T1 før uke 7. Da flyttes risikoen til uke 9. Eskaler i #samarbeid-valp-oebs. |
| 🏦 Lesetilgang i prod for `ekspertbistand-backend` til status-topicene (Valp [#8573](https://github.com/navikt/mulighetsrommet/pull/8573), [769](https://trello.com/c/qomZYoib)) | Uke 6 | Vi får ikke kvitteringer fra OeBS i prod og kan ikke skru på OeBS der. |

Hanna og Ida driver avklaringene, men en utvikler bør ha teknisk eierskap til
hver av dem.

## Rekkefølge og samarbeid

Vi deler ikke arbeidet i faste spor. Neste kort velges ut fra fristen og
rekkefølgen under. Ukas mål står i `Weekly commits` på Trello.

### Dette må skje i rekkefølge

```
Aa-reg i søknad (i prod) ──> automatisk vilkår

VedtakFattet ──> vedtaksbrev til arbeidsgiver (ferdig) ──> varsle arbeidsgiver
           ├──> vedtaksbrev til deltaker ──> distribuer med dokdist
           └──> OeBS-bestilling (ferdig) ──> refusjon godkjent ──> utbetaling ──> sak avsluttet

OeBS T1 klart (11.11.) ──> bestilling, kvittering og annullering testet (13.11.)
faktura (💸, 679, ferdig) ──> OeBS klare for runde 2 ──> faktura testet i T1 ──┐
Valp prod-ACL (#8573, 769) ────────────────────────────────────────────────────┴──> OeBS i prod

Brevtekster fra fag ──> 🚫 brev ved trukket, avvist og avbrutt
📡 tiltakshistorikk hos Valp (743) ──> 🚫 deltaker står ikke på tiltak etter avbrudd

sluttdato passert eller sluttrapport mottatt ──> TiltaksgjennomforingAvsluttet (759, ferdig) ──┬──> oppgave om sluttrapport og refusjonskrav (760)
tiltakshistorikk hos Valp (743) ───────────────────────────────────────────────────────────────┴──> tiltakshistorikk og saksstatistikk (761, ferdig)

Salesforce og Valp har svart ──> data om nye saker ────┐
klart i uke 7 + akseptansetest ─────────────────────────┴──> saksbehandling i prod ──> go-live
```

### Dette kan skje samtidig

- Brev og varsel til deltaker og visningene på ny rute for arbeidsgiver.
  Kontrakten er vedtaket og brevet som finnes i dag ([#237](https://github.com/navikt/ekspertbistand/pull/237), [#250](https://github.com/navikt/ekspertbistand/pull/250)).
- Refusjonsbehandlingen hos saksbehandler og visningen av refusjonen for
  arbeidsgiver. Kontrakten er tabellene, API-et og hendelsene ([#249](https://github.com/navikt/ekspertbistand/pull/249), [#308](https://github.com/navikt/ekspertbistand/pull/308)).
- Etterlevelse og drift (alerts, DR, UU-tester, auditlogging) tar den som
  blir ledig. Ikke start slike oppgaver midt i en leveranse.

### Unngå kollisjoner i koden

- `event/Events.kt` er felles. Mange kort legger til `EventData` og
  registrerer handlere i `configureEventHandlers`. Hold PR-ene små og merge
  ofte. Husk eksempel i `TestEventData.allEventSamples`.
- Flyway-versjoner kolliderer når to PR-er lager `V<n>` samtidig. Ta neste
  ledige nummer rett før merge, ikke når branchen lages.
- `saksbehandling/Db.kt` (`Vilkar`, `Saksstatus`, `RefusjonskravStatuskode`)
  og `SakPage.tsx` endres av mange kort. Avbrudd (741) og avslutning av
  saken (753) endrer statusene på saken, og 760 og 782 lager oppgaver til
  arbeidsgiver. Avtal hvem som endrer hva i samme uke.
- Kjør `EventFlowDiagram` etter nye events, ikke rediger `event-flow.md`.
- Én spec per kort i `specifications/`, som i dag. Specen er kontrakten når
  to kort berører samme kode.
- Vurder å la bygget på branchen finne logiske konflikter i migreringer og
  `EventData` automatisk, så vi slipper å rydde opp etter merge.

## Mangler på Trello

Alle oppgavene i planen har kort. Vedtaksbrevet om refusjonen har fått
kort (778).

Kort laget fra 30.11.:

1. 📣 Varsle arbeidsgiver når refusjonskravet er godkjent eller avslått: [752](https://trello.com/c/yPKPEVcv)
2. 💸 Avslutte saken etter utbetaling eller avslag: [753](https://trello.com/c/QaGL2k56)
3. 🚦 Saksbehandlingsløsningen i prod og overgang fra Arena: [754](https://trello.com/c/IpHIBOAK)
4. 🧪 Akseptansetest og opplæring med saksbehandlere: [755](https://trello.com/c/FnxpyBFS)
5. 🏦 Teste faktura og oppgjør mot OeBS i T1, runde 2: [756](https://trello.com/c/yTcjjKf4)
6. 🏦 Skru på OeBS-integrasjonen i prod: [757](https://trello.com/c/08gGKpzb)
7. 📣 💸 Påminnelser før fristen, og frigjøre beløpet når kravet ikke kommer: [751](https://trello.com/c/s2tmFDwg), slått sammen med 760 (17.12.)
8. 📡 Hendelse når tiltaksgjennomføringen er avsluttet: [759](https://trello.com/c/NX6zvUtS)
9. 📣 Oppgave til arbeidsgiver om sluttrapport og refusjonskrav: [760](https://trello.com/c/pnmicyKL)
10. 📡 Tiltakshistorikk og saksstatistikk når tiltaksgjennomføringen er avsluttet: [761](https://trello.com/c/P5Xf7oqT)
11. 🏦 Kostnadssted settes automatisk til behandlende enhet, og velgeren kobles fra: [772](https://trello.com/c/ofToRUYT)
12. 🧾📣 Avslå refusjonskrav med forhåndsvarsel: [750](https://trello.com/c/B0m15puw)
13. 📝 Saksnummer i alle brev: [774](https://trello.com/c/iabWf1cu)
14. 🧾 Projeksjonene venter på neste hendelse i stedet for å hoppe over den: [776](https://trello.com/c/3HVBRiKQ)
15. Tilbakekreving, må vi gjøre noe? [777](https://trello.com/c/NM9wQTTP) (spørsmål 20, i «etter release»)
16. 📝🗄️ Journalføre vedtaksbrevet om refusjonen: [778](https://trello.com/c/leqZ3pIE)
17. 📣 Varsle arbeidsgiver om å sende inn sluttrapporten på nytt: [782](https://trello.com/c/7qfd4pdu)
18. Forlenge tiltaksperioden: [779](https://trello.com/c/UXgItTyr) (spørsmål 22)
19. 🏦 Lesetilgang til OeBS-status i prod (Valp #8573): [769](https://trello.com/c/qomZYoib)
20. Notater fra demoen: [783](https://trello.com/c/OV3PfiEO)

748 og 749 er ikke lenger på boardet, og 758 dekker godkjenning. 750 gjelder
avslag med forhåndsvarsel. Kortet 752 viser fortsatt til de gamle kortene.

## Avklart

- **Go-live:** All saksbehandling av søknader som sendes inn etter go-live,
  skjer i ny løsning. Saker opprettet i Arena behandles ferdig der. Ingen
  synk mellom oss og Arena.
- **Varsel til deltaker:** Aa-reg-sjekken og 📨 kopi av søknaden gikk i prod
  før go-live (9.–11.11.). 📬 Vedtaksbrevet til deltaker kommer først når den nye
  saksbehandlingsløsningen er live, fordi vedtak i Arena-saker ikke går via
  oss. Kanalen er dokdist, som Team Tiltak bruker for vedtak til deltaker.
- **Dokdist (Anders, 10.11.):** Vi har tilgang i dev og prod.
  `bestillendeFagsystem` er `EKSPERTBISTAND`, og kopien av søknaden har
  `distribusjonstype` `ANNET`. Handleren kjører i alle miljøer uten toggle.
- **Revarsling (16.11.):** Dokdist varsler deltaker på nytt automatisk når
  brevet ikke er åpnet. Det dekker etterlevelseskrav 204, så vi lager ikke
  revarsling selv.
- **Feil fra OeBS (18.11.):** Teamet følger opp avviste bestillinger og
  fakturaer, ikke saksbehandler. Feil må uansett rettes manuelt mot OeBS.
  `FEILET` gir allerede `log.error` som trigger alert i Slack, testet i dev.
  Saksloggen viser `SENDT`, `AKTIV` og `FEILET` med feilkode fra 20.11.
  (726).
- **Ingen egen feilhåndtering mot OeBS (Ken og Sondre, 20.11. og 3.12.):** I prod retter
  OeBS feilen og sender ny kvittering, så bestillingen går fra `FEILET` til
  `AKTIV` uten ny bestilling. Koden vår tar alltid siste status. Valp har
  ingenting som står permanent feilet, og låser ikke saken.
  Tiltaksøkonomi sender ikke annullering, oppgjør eller faktura videre før
  bestillingen er aktiv, så utbetaling er sperret der. Alle feil Valp har
  sett i prod, har OeBS rettet på sin side. Vi flagger eller låser derfor ikke
  saken (724, 3.12.). Saksloggen viser når feilen kommer, og når den er
  rettet. Må noe likevel gjøres hos oss, tar vi det når det skjer. Vi bygger ikke egen retting per feilkode. Feil om
  leverandør kan vi ikke rette: vi sender bare organisasjonsnummeret,
  tiltaksøkonomi slår det opp i Brreg, og OeBS oppretter eller oppdaterer
  leverandøren selv. Det trengs ingen registrering før vi bestiller. Slike
  feil meldes til OeBS. Valp har ikke sett problemer med nye leverandører i
  prod.
- **Kostnadssted er behandlende enhet (Hanna, Ida og Ken, 4.12.):**
  Kostnadssted er arbeidslivssenteret i fylket der arbeidsgiver hører til.
  Ligger saken hos Vikafossen, brukes enheten saken ville fått uten
  adressebeskyttelse, slått opp fra kommunen til virksomheten. Vikafossen blir
  ikke eget kostnadssted. Team Tiltakspenger gjør det samme, men med
  enheten bruker hører til. Bestillingen til OeBS sier ingenting om deltaker,
  så kostnadsstedet avslører ikke hvor personer med adressebeskyttelse bor.
  Trøndelag brukte fylket, men Endre har bekreftet at arbeidslivssenteret
  kan brukes. Saksbehandler trenger derfor ikke velge, og velgeren fra 728
  ([#291](https://github.com/navikt/ekspertbistand/pull/291)) kobles fra i GUI (772). Koden beholdes, så
  vi kan koble den til igjen hvis saksbehandler skal kunne endre kostnadssted. Det
  erstatter avklaringen fra 20.11. og 23.11. om at saksbehandler velger. Alle
  kostnadsstedene må finnes i OeBS, både i T1 og prod, og OeBS bestemmer
  hvilke som finnes. Feil kostnadssted godtas ofte av OeBS og må føres om i
  regnskapet etterpå (Sondre).
- **Manuell OeBS-test avsluttet (Ken, 20.11., ferdig 30.11.):** Testdataene blir liggende i
  dev, hos Valp og i OeBS T1. Videre testing skjer via saksgangen i dev. Ny
  manuell test bare hvis OeBS ber om det.
- **Trekke, avvise og avbryte (Hanna, 16.11.):** I første omgang kan bare
  saksbehandler trekke en søknad, og bare før vedtak. Trekk og avvisning er
  ikke vedtak. Arbeidsgiver og deltaker får informasjon. Avbrudd av tiltaket
  er vedtak til begge, og tilsagnet annulleres ikke.
- **Omgjøring (Hanna, 16.11.):** Gjelder både etter klage og når Nav finner
  feil selv. Det gamle tilsagnet annulleres når nytt vedtak fattes.
- **Vedtaksbrev til deltaker (Hanna, 4.11.):** Deltaker skal ikke se
  tilskuddsbeløpet. Brevene til deltaker endres i QA-runden med fag.
- **Vedtaksbrev til arbeidsgiver:** I nye saker er vedtaksbrevet
  tilsagnsbrevet. Arbeidsgiver ser det i vår løsning, rendret usladdet med
  Gotenberg. Vi journalfører det sladdet på arbeidsgivermappa ved kode 6/7.
  Vi henter aldri PDF fra Joark til arbeidsgiver.
- **«Send ut vedtaksbrev og tilsagnsbrev» (Hanna, 30.10.):** Dekkes av egne
  kort ([647](https://trello.com/c/6l4XA2H5)).
- **Refusjon:** Én sak har ett refusjonskrav, som kan ha flere vedlegg.
  Sluttrapporten må være mottatt før kravet godkjennes. Det siste skal
  dobbeltsjekkes.
- **Refusjonsbehandling (møte 18.11., Ida, Espen, Ole Peter, Ken og Hanna):**
  Godkjenn, eller godkjenn med redusert beløp. **Endret etter møtet
  (Ken, 20.11.):** Etterlevelse krever at en med budsjettdisponeringsmyndighet
  er med i to-partssigneringen også ved utbetaling. Både godkjenning og
  avslag går derfor i to trinn: saksbehandler innstiller, beslutter avgjør.
  Beslutter må ha budsjettdisponeringsmyndighet, og rollebeskrivelsen i Mine
  tilganger er oppdatert. Første kontroll, der arbeidsgiver kan bes sende
  inn vedlegg på nytt, regnes ikke som forhåndsvarsel.
- **Varsel og frist for refusjon (Jonas, 18.11.):** Bare arbeidsgiver
  varsles når refusjonskravet er godkjent eller avslått. Arbeidsgiver får to
  påminnelser før refusjonsfristen. Kommer ikke kravet, kan beløpet
  fristilles, altså frigjøres ved at bestillingen i OeBS annulleres.
- **Forhåndsvarsel ved avslag på refusjonskrav (30.11.):** Arbeidsgiver
  skal forhåndsvarsles før refusjonskravet avslås. Hanna lager design.
  Jonas lager kort for avslag med forhåndsvarsel (1.12.).
- **Refusjonskrav uten sluttrapport (Hanna og Ida, 9.12.):** Kravet avslås
  ikke fordi sluttrapporten mangler. Kommer ikke sluttrapporten innen fristen,
  annulleres tilsagnet og beløpet frigjøres (760).
- **Én oppgave om sluttrapport og refusjonskrav (Ken, 17.12.):** 751 er
  slått sammen med 760. Oppgaven til arbeidsgiver ber om både sluttrapport
  og refusjonskrav, og sier at begge må være registrert hos Nav innen
  fristen for at kravet om refusjon skal gjelde. Ny innsending etter at
  saksbehandler har avvist sluttrapporten, har eget kort (782).
- **Faktura og oppgjør ([#339](https://github.com/navikt/ekspertbistand/pull/339), 29.12.):** Når beslutter godkjenner
  refusjonskravet, sender vi faktura til OeBS som gjør opp bestillingen.
  Resten av beløpet frigjøres, også ved redusert beløp. Fakturaen krever
  kontonummer fra Kontoregisteret, og arbeidsgiver kan ikke sende inn
  refusjonskrav før kontonummeret er registrert.
- **Hele kroner ([#336](https://github.com/navikt/ekspertbistand/pull/336)):** Alle beløp i refusjonen er hele kroner.
- **Etterlevelse (30.11.):** ROS er ferdig og venter på godkjenning.
  Juridisk logg (ikke-benekt, 555) er dekket av vår egen arkitektur, og vi
  kobler oss ikke på den felles løsningen. Hver frontend er begrenset til
  sin del av API-et med sjekk av claims i backend, og 603 er lukket som
  duplikat. Oppslagslogg og ArcSight er teknisk ferdig, og gjenstår bare en
  gjennomgang ved lansering. Auditlogging av databaseendringer (554) gjelder
  oss og må skrus på før lansering.
- **Stanse og slette (Ken, 14.12.):** Stans av behandlingen og sletting, også
  når deltaker trekker seg, er en manuell prosess i første release. Vi bygger
  ingen systemstøtte nå. Kortene (584, 607) står.
- **Kapasitet:** Teamet har fullt fokus på ekspertbistand. 80 % er et godt
  anslag.
- **Fortrolig adresse:** Arbeidsgiver får se navnet på deltaker etter
  Aa-reg-oppslaget, også ved fortrolig eller strengt fortrolig adresse. Det
  må beskrives i ROS og etterlevelse.
- **Arena, Salesforce og Modia:** Arena stenger for nye saker når vi går
  live, senest 1. april. Salesforce og Modia må få data fra samme dag.
- **Oversikt over refusjonsstatus:** Ikke et krav. Fag fører egne Excel-lister.
  Lavthengende frukt hvis vi har tid.
- **Aa-reg (31.10.):** Hjemmelen er avklart, og oppslaget er i prod fra 9.11.
- **OeBS (11.11.):** Nummerserien og kildesystemet er godkjent (OEBS-2283).
  EKSPBIST er installert i T1.
- **OeBS runde 1 (13.11.):** Godkjent. Fra dev mot T1 gikk bestillingen fra
  `SENDT` til `AKTIV`, og samme melding to ganger ga ingen dobbel bestilling.
  Annulleringen gikk fra `ANNULLERING_SENDT` til `ANNULLERT`, med rader lagt
  rett i `oebs_outbox`. Feilet bestilling ble ikke testet. Tiltaksøkonomi i
  dev går mot T1. Runde 2, faktura og oppgjør, venter på at OeBS er klare.
  Valp har byttet `kid` med `referanse` i fakturakontrakten (Valp [#8527](https://github.com/navikt/mulighetsrommet/pull/8527)).
- **Ingen aktivitetskort (Ida, Hanna og Ken, 27.11.):** Nye saker får ikke
  aktivitetskort i aktivitetsplanen (744). Arena-saker får det fortsatt via
  aktivitet-arena-acl.
- **Tiltakshistorikk (Ken, 27.11.):** Modia viser tiltaket via
  tiltakshistorikken hos Team Valp (743, erstatter 596). Forslaget er et
  compacted topic i vårt namespace med sak-ID som nøkkel og fnr, orgnr,
  periode og status, publisert ved vedtak og bare for saker med kilde
  `EKSPERTBISTAND`. Ingen overlapp med Arena. Saker med kode 6/7 sendes
  også, fordi Valp styrer tilgangen til deltaker mot Tilgangsmaskinen
  (Sondre). Valp svarte 30.11.: statusene holder, `AVBRUTT` og
  `ANNULLERT` finnes i enumen, og Valp utleder ikke sluttilstanden selv.
  PR [#309](https://github.com/navikt/ekspertbistand/pull/309) (merget 2.12.) publiserer på
  `fager.ekspertbistand.deltakelser-v1` ved `VedtakFattet`. Utsendingen
  starter bare i dev foreløpig.
- **Tiltaksgjennomføringen avsluttes (Ken, 1.12.):** Vi lytter på
  sluttdatoen og lager hendelsen `TiltaksgjennomforingAvsluttet`. Mottatt
  sluttrapport utløser samme hendelse, og det som skjer først, gjelder
  (759). Mangler sluttrapporten, får arbeidsgiver en oppgave om å sende den
  inn (760). Handlere på hendelsen oppdaterer tiltakshistorikken og
  saksstatistikken i datavarehuset (761). Hendelsen er ikke det samme som at
  saken avsluttes etter utbetaling (753).
- **Godkjent refusjonskrav ([#308](https://github.com/navikt/ekspertbistand/pull/308), 1.12.):** Refusjonen har egne statuser
  på refusjonskravet: `MOTTATT`, `KONTROLLERT`, `NY_INNSENDING_KREVES`,
  `TIL_BESLUTNING` og `GODKJENT`. Saken står som `INNVILGET`.
  Saksbehandler og beslutter kan ikke være samme person, og retur fra
  beslutter setter kravet tilbake til `KONTROLLERT`. Godkjenning krever
  bekreftet sluttrapport. Ved redusert beløp skriver saksbehandler en
  begrunnelse som står i brevet til arbeidsgiver. Brevet er et utkast som
  ikke journalføres eller sendes.
- **Frigjøre beslutter (27.11.):** Kortet (648) er lukket. Trengs det
  senere, må det gjelde både saksbehandler og beslutter.
- **Vilkår ([#292](https://github.com/navikt/ekspertbistand/pull/292)):** Beslutter kan ikke endre vilkårene. De er låst
  fram til beslutningen.
- **`AVSLUTTET` i statistikken ([#301](https://github.com/navikt/ekspertbistand/pull/301)):** Betyr at
  søknadsbehandlingen er ferdig, ikke at saken er lukket. Avsluttet
  gjennomføring vises i en egen deltakelsestabell med viewet
  `tiltaksdeltakelse_delt` til Team Oppfølging (761, [#326](https://github.com/navikt/ekspertbistand/pull/326)).
- **Entra-grupper (31.10.):** På plass i prod (STS-56018). Gruppene må gjøres
  synlige og bestilles i Mine tilganger før go-live (687).

## Åpne spørsmål

1. Hvordan vil Salesforce ta imot data om nye saker? Kan vi publisere samme
   kontrakt som Arena-topicet for arbeidsgiveraktivitet? Modia er spørsmål
   18. Trengte svar i uke 49.
2. Avklart 9.12.: refusjonskravet godkjennes ikke uten sluttrapport, og
   avslås heller ikke av den grunn. Se [Avklart](#avklart).
3. Når fristen går ut uten krav, skal beløpet frigjøres automatisk, eller
   av saksbehandler? I demoen (783) ønsket saksbehandlerne både automatisk
   fristilling og å kunne frigjøre beløpet selv. Blir det én eller to
   påminnelser, og når sendes de (760)? Se [funn 4](README.md#funn).
4. Skal bestillingen annulleres når refusjonskravet avslås? Avslag gir
   ingen faktura, så beløpet står holdt av til noe annullerer det.
   Arbeidsgiver får vedtaksbrev (778) og varsel (752). Se
   [funn 5](README.md#funn).
5. Skal omgjøring av vedtak ([689](https://trello.com/c/KwIMHZP9)) være med
   i første release? Den er ikke regnet med. Grovt anslag er 2 uker eller
   mer, fordi den krever nytt vedtak, annullering og ny bestilling i OeBS.
   Hanna spør også om vi må forhåndsvarsle ved omgjøring.
6. Skal deltaker få beskjed når sluttrapporten er mottatt
   ([688](https://trello.com/c/TobxmCHI))? Ved godkjent og avslått refusjon
   varsles bare arbeidsgiver (18.11.). Ved trukket og avvist søknad får
   deltaker informasjon (16.11.).
7. Hvor skal saksbehandlingsløsningen åpnes fra, Modia eller noe annet
   ([711](https://trello.com/c/MfEIrQO6))? Kortet har ingen beskrivelse.
8. Hvilken flyt skal annullere bestillingen i prod? Annullering er testet
   teknisk, men ingen flyt kaller den. Omgjøring annullerer det gamle
   tilsagnet, og avbrudd gjør det ikke (Hanna, 16.11.). Utløpt frist uten
   krav frigjør beløpet (18.11.). Ellers henger svaret på spørsmål 4 og på
   sletting når deltaker trekker seg (607), som er manuell i første
   release.
9. Skal refusjonsfristen flyttes når tiltaket avbrytes og får ny sluttdato?
   Sluttdatoen på tilsagnet må endres etter økonomiregelverket (741). Betyr
   det at bestillingen annulleres og en ny sendes, eller kan sluttdatoen
   endres på en aktiv bestilling?
10. Skal avbrudd av tiltaket gå via beslutter, slik andre vedtak gjør?
11. Er avvisning et vedtak? Etter forvaltningsloven av 1967 § 2 tredje ledd
    regnes avvisning av en sak som enkeltvedtak, med klagerett. Sjekk med
    jurist, også hva ny forvaltningslov sier, før vi lager avvisning uten
    vedtak.
12. Skal saksbehandler trekke eller avvise søknaden når deltaker trekker seg
    før vedtak, før søknaden slettes ([607](https://trello.com/c/aegaxk5R))?
    Slettingen er manuell i første release (14.12.).
13. Hvordan får arbeidsgiver informasjonen ved trekk og avvisning: varsel og
    visning på ny rute, eller også brev?
14. Forhåndsvarsel før avslag er ferdig ([#320](https://github.com/navikt/ekspertbistand/pull/320)), med tre ukers svarfrist.
    Gjelder det også redusert beløp? Første kontroll, der arbeidsgiver kan bes sende
    vedlegg på nytt, regnes ikke som forhåndsvarsel (18.11.).
15. Skal arbeidsgiver få varsel og påminnelse etter én uke når
    saksbehandler ber om nytt refusjonskrav (729)? Kortet nevner det, men
    [#299](https://github.com/navikt/ekspertbistand/pull/299), merget 30.11., tok det ikke med.
16. Avklart 29.12.: oppgjøret av bestillingen frigjør resten av beløpet,
    også ved redusert beløp ([#339](https://github.com/navikt/ekspertbistand/pull/339)). Se [Avklart](#avklart).
17. Trenger vi alert når kvitteringen fra OeBS uteblir helt? I dag merker
    vi bare `FEILET`, ikke en bestilling som aldri får svar.
18. Avklart 17.12.: oppgaven ber om både sluttrapport og refusjonskrav
    (760), og ny innsending av sluttrapport har eget kort (782). Hendelsen
    utløses når sluttrapporten er mottatt (759, [#312](https://github.com/navikt/ekspertbistand/pull/312)).
19. Skal Arena-saker vises i sakslista for saksbehandling, for eksempel
    under «Alle saker» med egen merking ([734](https://trello.com/c/dkgJJt8N))?
20. Må vi gjøre noe for tilbakekreving ([777](https://trello.com/c/NM9wQTTP))? Økonomi gjør det manuelt,
    og kortet lenker til rutinene. Kortet er flyttet til «etter release».
    Avklar om rutinen trenger noe fra løsningen.
21. Skal svaret fra arbeidsgiver på forhåndsvarselet journalføres?
    [#320](https://github.com/navikt/ekspertbistand/pull/320) lagrer svaret og vedleggene, men journalfører dem ikke.
22. Skal forlengelse av tiltaksperioden ([779](https://trello.com/c/UXgItTyr)) være med i første release?
    Kortet har ingen beskrivelse. I demoen (783) ble 3 måneder nevnt, ved å
    annullere tilsagnet og lage et nytt. Det krever annullering og ny
    bestilling i OeBS, som omgjøring.

## Endringslogg

```mermaid
---
config:
  xyChart:
    width: 900
    height: 420
  themeVariables:
    xyChart:
      plotColorPalette: "#f0a35e, #c30000, #a0a0a0, #06893a"
---
xychart-beta
    title "Nedbrenning fram til go-live (dager)"
    x-axis "Uke" ["43", "44", "45", "46", "47", "48", "49", "50", "51", "52", "53", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"]
    y-axis "Dager" 0 --> 220
    bar "Ny scope" [0, 9, 6.5, 11.9, 21.1, 12.1, 13.6, 3.5, 0, 0, 1]
    line "Gjenstår" [138, 120, 108.5, 99, 112, 100, 95, 73, 69.9, 68.5, 59.5]
    line "Ideell nedbrenning" [138, 130.3, 122.7, 115, 107.3, 99.7, 92, 84.3, 76.7, 76.7, 76.7, 69, 61.3, 53.7, 46, 38.3, 30.7, 23, 23, 15.3, 7.7, 0]
    line "Kapasitet igjen" [216, 204, 192, 180, 168, 156, 144, 132, 120, 120, 120, 108, 96, 84, 72, 60, 48, 36, 36, 24, 12, 0]
```

Én rad per uke, skrevet fredag. «Gjenstår» er summen fra statusoversikten.
«Kapasitet igjen» er ukene som er igjen fram til uke 11, × 3 utviklere × 80 %,
minus vinterferie. Vi er i rute når «Gjenstår» er lavere enn «Kapasitet igjen»
og avstanden øker uke for uke.

«Status» er «Gjenstår» delt på «Kapasitet igjen»: 🟢 under 70 %, 🟡 70–90 %,
🔴 over 90 %.

| Uke | Dato | Gjenstår | Ferdig eller nedjustert | Ny scope | Kapasitet igjen | Status | Hva skjedde |
|----:|------|---------:|------------------------:|---------:|----------------:|--------|-------------|
| 43 | 25.10. | 138 | – | – | 215 | 🟢 64 % | Første plan. |
| 44 | 31.10. | 120 | −27 | +9 | 204 | 🟢 59 % | Ferdig: makssats, adressebeskyttelse, sletterutiner, H1 og H2, Entra-grupper i prod, OeBS-klient og bestilling, sak-ID, M4 og beløpsgrense på refusjonskrav. Brevmalene venter bare på fag. Ny: 🛤️ nye ruter og visninger for arbeidsgiver, 🏦 test mot OeBS i T1. |
| 46 | 11.11. | 97 | −36 | +13 | 180 | 🟢 54 % | Gjelder uke 45 og 46. **P1 er i prod**, fem uker før planen: Aa-reg-sjekk og kopi av søknaden til deltaker med dokdist. Ferdig i dev: utgiftsbeskrivelsen fjernet, 🛤️ ny rute, vedtaksbrevet til arbeidsgiver journalført med sladding og vist på ny rute, refusjon knyttet bare til saken og som oppgave i oversikten. Vedtakssida ([#250](https://github.com/navikt/ekspertbistand/pull/250)) løste også tilskuddsbrevet i ekspansjonskort (681), og [#253](https://github.com/navikt/ekspertbistand/pull/253) gjorde ferdig kvitteringssida (680). 598 er avgrenset til hendelser for varsler til arbeidsgiver og starter på nytt. Validering av klient i token er i PR [#254](https://github.com/navikt/ekspertbistand/pull/254). M1 flyttes fra uke 5 til uke 3. Ny: 685, 686, 694, 701, 703, 690, 687, 592 og QA av brevene til deltaker (678). Omgjøring av vedtak (689) er ikke regnet med. OeBS T1 er klart 11.11., og ballen ligger hos oss: vi mangler lesetilgang til status-topicene hos Valp og har ikke skrudd på OeBS-integrasjonen. Nye kort: skru på (704), test bestilling (705) og test annullering (706). 🏦 flyttes fra uke 3 til uke 47. |
| 46 | 15.11. | 99 | −3,6 | +5,4 | 180 | 🟢 55 % | Resten av uke 46. **OeBS runde 1 er godkjent**: bestilling, kvittering og annullering virker mot T1 fra dev (704, 705, 706). Runde 2 (faktura) venter på OeBS. Ferdig i dev: 🔔 varsel til arbeidsgiver om vedtak (645), 🧾 hendelser for mottatt refusjonskrav og sluttrapport (702), 🗄️ sladding av søknaden på arbeidsgivermappa (703), validering av klient i token (633), visning av innsendt søknad (707) og småfiks (652, 709, 713). Ny: 🐛 714, 708, 710, 711, 715, 716, rydding etter runde 1 og å skru på OeBS i prod. DOING er tom ved starten av uke 47. |
| 47 | 20.11. | 112 | −8,5 | +21,1 | 168 | 🟢 66 % | **OeBS-prosesseringen kjører i dev** ([#259](https://github.com/navikt/ekspertbistand/pull/259)), og saksloggen viser `SENDT`, `AKTIV` og `FEILET` med feilkode fra Valp (726). Den manuelle testen er avsluttet, og testdataene blir liggende. Ferdig i dev: vilkåret om arbeidsforhold oppfylles fra Aa-reg (655), refusjonskrav på ny rute (683, 684), 🐛 kontrolltegn i utkastet og utkast først når deltaker er bekreftet (714, 708, [#269](https://github.com/navikt/ekspertbistand/pull/269)), 📜 hendelser for varsler til arbeidsgiver (598, [#266](https://github.com/navikt/ekspertbistand/pull/266)) og breadcrumb (653, [#265](https://github.com/navikt/ekspertbistand/pull/265)). Gotenberg 9 med PDF/A ([#275](https://github.com/navikt/ekspertbistand/pull/275)–[#277](https://github.com/navikt/ekspertbistand/pull/277)). Ny: trekke, avvise og avbryte (10 dager), påminnelser og frist for refusjonskrav (5), kostnadssted (728, 727), ny innsending av sluttrapport (717) og KRR-merking av deltaker (719). Kostnadssted er ikke behandlende enhet. Feilhåndtering mot OeBS (724) venter til etter lansering: OeBS retter feil og sender ny kvittering, og tiltaksøkonomi sender ikke faktura før bestillingen er aktiv. Leverandørfeil meldes til OeBS. Godkjenning av refusjonskrav går i to trinn, som avslag. I DOING: 656, 636, 685, 686 og 728. |
| 48 | 30.11. | 100 | −24 | +12,1 | 156 | 🟢 64 % | Ferdig i dev: ⚖️ tre nye vilkår og låste vilkår for beslutter (656, 636, [#292](https://github.com/navikt/ekspertbistand/pull/292)), 🏦 kostnadssted ved foreløpig vedtak (728, [#291](https://github.com/navikt/ekspertbistand/pull/291)), 📤 refusjonskrav og sluttrapport etter Figma (685, 686, [#286](https://github.com/navikt/ekspertbistand/pull/286)), vurdering og ny innsending av sluttrapport (715, 717, [#297](https://github.com/navikt/ekspertbistand/pull/297)), notat i saken (736, [#302](https://github.com/navikt/ekspertbistand/pull/302)), virksomhetstype (737, [#296](https://github.com/navikt/ekspertbistand/pull/296)) og småfiks (731, 732, 733). Adressebeskyttelse i saksbehandling (592) var ferdig allerede i [#211](https://github.com/navikt/ekspertbistand/pull/211). 648 er lukket, og 744 ble «wont fix»: ingen aktivitetskort. Ny: tiltakshistorikk hos Team Valp i stedet for Modia-kortet (743), andre tiltak for deltaker (746), nytt refusjonskrav (729), oppgaven i sakslista (747), UU-fiks (745), Arena-saker i sakslista (734) og journalføring ved trekk og avvisning. Kort for trekk, avvisning og avbrudd (739, 740, 741) og for to trinn i refusjonsbehandlingen (748, 749, 750). Etterlevelse nedjustert: ROS er ferdig og venter på godkjenning, juridisk logg er dekket av egen arkitektur, 603 er lukket, og oppslagslogg og ArcSight er teknisk ferdig. Auditlogging av databaseendringer gjelder oss. Ny: forhåndsvarsel før avslag på refusjonskrav (750). Manuell OeBS-test avsluttet. Nye kort 751–757 for oppgaver som manglet kort. I DOING: 646, 599, 716, 729 og 727. |
| 49 | 4.12. | 95 | −18,1 | +13,6 | 156 | 🟢 61 % | **Kostnadssted er behandlende enhet** (727, 4.12.), og kostnadsstedvelgeren kobles fra i GUI (ny: 772). Salesforce (552) er nedjustert fra L til M. Hendelsen `TiltaksgjennomforingAvsluttet` (759) er flyttet til prodsetting i uke 50, sammen med 761 som bruker den. Vi lager ingen egen feilhåndtering mot OeBS (724): OeBS har rettet alle feil Valp har sett i prod, og saksloggen viser feilen og rettingen. **Tiltakshistorikken er merget** (743, [#309](https://github.com/navikt/ekspertbistand/pull/309), 2.12.): innvilgede deltakelser publiseres til Team Valp, bare i dev. **Vedtaksbrevet til deltaker er merget** (646, 599, [#311](https://github.com/navikt/ekspertbistand/pull/311), 2.12.): journalført på personmappa og sendt med dokdist. **Godkjenning av refusjonskrav i to trinn er merget** ([#308](https://github.com/navikt/ekspertbistand/pull/308), 1.12.): helt eller med redusert beløp, med beslutter og retur (758), én oppgave per sak og kontroll før sluttrapporten (747), og godkjent krav på ny rute for arbeidsgiver. Brevet er et utkast. Nytt refusjonskrav (729, [#299](https://github.com/navikt/ekspertbistand/pull/299)) er merget. 758 erstatter 748 og 749. Avslag med forhåndsvarsel får eget kort fra Jonas. Team Valp svarte 30.11. om tiltakshistorikken, og PR [#309](https://github.com/navikt/ekspertbistand/pull/309) er åpen (743, nedjustert til M). Ny: hendelsen `TiltaksgjennomforingAvsluttet` (759), oppgave til arbeidsgiver om sluttrapporten (760), oppdatering av tiltakshistorikken og saksstatistikken (761), vedtaksbrevet om refusjonen (mangler kort), kvitteringsside for refusjon (767), returkoder fra ClamAV (762), permalenker (764), gjennomgang av hendelsene (768) og to småfiks (765, 766). I DOING: 743, 599, 646, 727 og 716, og 758 og 747, som er ferdige. Tre faste spor fungerte ikke i praksis og er fjernet, sammen med milepælene. Planen har i stedet tre frister: klart til akseptansetest (uke 7), prodklar (uke 9) og go-live (uke 11). Tidslinjen viser ferdig, pågående og gjenstående arbeid per område. «Kort fortalt» er fjernet, fordi alt der også står i statusoversikten, fristene, «Avklart» eller endringsloggen. Innholdsfortegnelse er lagt til øverst. Informasjon til arbeidsgiver om at søknader slettes etter 1 år er ferdig (595). |
| 50 | 14.12. | 73 | −25,7 | +3,5 | 132 | 🟢 55 % | **Hendelsen `TiltaksgjennomforingAvsluttet` er merget** (759, [#312](https://github.com/navikt/ekspertbistand/pull/312), 7.12.). **Kostnadssted settes til behandlende enhet**, og velgeren er koblet fra i GUI (772, [#321](https://github.com/navikt/ekspertbistand/pull/321), 14.12.). Arena-saker får ikke forslag. Tiltakshistorikken fikk en midlertidig backfill i dev (773, [#317](https://github.com/navikt/ekspertbistand/pull/317), [#318](https://github.com/navikt/ekspertbistand/pull/318)). **Trekk og avvisning er merget** med brev, journalføring, dokdist og varsel (739, 740, [#325](https://github.com/navikt/ekspertbistand/pull/325), 14.12.). Brevtekstene gås gjennom sammen med de andre brevene (678). **Tiltakshistorikken og saksstatistikken oppdateres når tiltaksgjennomføringen er avsluttet** (761, [#326](https://github.com/navikt/ekspertbistand/pull/326), 14.12.), og statistikken får det korte saksnummeret. I PR: avslag på refusjonskrav med forhåndsvarsel og tre ukers svarfrist (750, 716, [#320](https://github.com/navikt/ekspertbistand/pull/320)). **Stans av behandlingen og sletting er en manuell prosess i første release** (584, 607), uten systemstøtte. Kortene står. Et refusjonskrav uten sluttrapport avslås ikke, og tilsagnet annulleres når fristen går ut (Hanna og Ida, 9.12.). Ny: saksnummer i alle brev (774) og projeksjoner som venter på neste hendelse (776). Tilbakekreving er åpent spørsmål (777). Boardet har to nye lister, «Huskeliste ekspertbistand» og «etter release». Planen er ikke sjekket mot dem ennå. |
| 51–53 | 29.12. | 59,5 | −14,5 | +1 | 120 | 🟢 50 % | Gjelder uke 51, 52 og 53. **Fakturaen til OeBS er merget** (679, [#339](https://github.com/navikt/ekspertbistand/pull/339), 29.12.): når beslutter godkjenner refusjonskravet, gjør fakturaen opp bestillingen, og resten av beløpet frigjøres. Det svarer på spørsmål 16. Runde 2 mot T1 (756) er skilt ut som eget M. **Avslag på refusjonskrav med forhåndsvarsel er merget** (750, 716, [#320](https://github.com/navikt/ekspertbistand/pull/320)). **Brevtekstene fra fag er merget** (678, 774, [#327](https://github.com/navikt/ekspertbistand/pull/327)), med saksnummer, fødselsnummer og ansvarlig ekspert i brevene. Ferdig også: permalenker (764, [#335](https://github.com/navikt/ekspertbistand/pull/335)), småfiks (765, 766, [#328](https://github.com/navikt/ekspertbistand/pull/328)), projeksjonene venter på neste hendelse (776, [#340](https://github.com/navikt/ekspertbistand/pull/340)), opphørte virksomheter kan ikke velges som ekspert (780, [#334](https://github.com/navikt/ekspertbistand/pull/334)) og hele kroner i refusjonen ([#336](https://github.com/navikt/ekspertbistand/pull/336)). KRR-reservasjon (719) er flyttet til «etter release». 751 er slått sammen med 760, så én oppgave ber om både sluttrapport og refusjonskrav (Ken, 17.12.). Nye kort: journalføring av vedtaksbrevet om refusjonen (778, erstatter «mangler kort»), ny innsending av sluttrapport (782, +1), forlengelse av tiltaksperioden (779, uavklart, ikke regnet med) og lesetilgang til OeBS-status i prod (769). Demoen (783) ga positive tilbakemeldinger på refusjonen og ønsker om fordeling av saker, manuell og automatisk fristilling og visning av tiltak nær fristen. Listene `Huskeliste ekspertbistand` og `etter release` er nye i planen. I DOING: 746 og 762. |
