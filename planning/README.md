# Aktører og tilstander: fra søknad til utbetalt refusjon

Dette dokumentet viser hva arbeidsgiver, deltaker, saksbehandler og beslutter
gjør med løsningen, fra søknaden sendes inn til refusjonen er utbetalt. Hvert
steg er merket med status, så vi ser hva vi har og hva som mangler.

Gjelder saker i ny saksbehandling (kilde `EKSPERTBISTAND`). Arena-saker
behandles ferdig i Arena og er ikke med. Klage og tilbakekreving er utenfor
løsningen.

Arbeidsgiver ser nye saker på nye sider under en egen rute bak feature toggle
(🛤️). Dagens sider beholdes uendret for Arena-saker.

Andre dokumenter i mappa:

- [Lanseringsplan](lanseringsplan_2027-04-01.md): status, frister, rekkefølge og
  endringslogg fram til 1. april 2027
- [Tidslinje](https://htmlpreview.github.io/?https://github.com/navikt/ekspertbistand/blob/lanseringsplan/planning/lanseringsplan_2027-04-01.html):
  Gantt-diagram per område uke for uke: det som er ferdig, pågår og gjenstår

## Interaksjoner

Hvert steg er merket med status:

- 🟢 ferdig bygget, i prod eller i dev
- 🟡 delvis: noe gjenstår å bygge eller koble inn i `main`
- 🔴 mangler

Fargen sier ikke om steget er i prod. Det som er i prod i dag, står i
teksten. Resten av ny saksbehandling går i prod samlet ved go-live (🚦, uke 11).

Emojien etter statusen er steget i [lanseringsplanen](lanseringsplan_2027-04-01.md),
for eksempel 🧾 for refusjonsbehandling. Statusene er fra 29.12.2026.

```mermaid
sequenceDiagram
    autonumber
    actor AG as Arbeidsgiver
    actor DT as Deltaker
    actor SB as Saksbehandler
    actor BE as Beslutter
    participant EB as Ekspertbistand

    rect rgba(0, 103, 197, 0.08)
    Note over AG,EB: 1. Søknad 🟢🟢🟢🟢🟢🟢
    AG->>EB: 🟢 🪪 Oppgir deltaker, sjekkes mot Aa-reg
    EB-->>AG: 🟢 📨 Informerer om at deltaker får kopi
    AG->>EB: 🟢 Sender inn søknaden
    EB->>EB: 🟢 Journalfører søknaden og oppretter sak
    Note over EB: Søknad innsendt · Sak OPPRETTET
    EB-->>AG: 🟢 Varsel om mottatt søknad
    EB-->>DT: 🟢 📨 Kopi av søknaden (dokdist)
    end

    rect rgba(6, 137, 58, 0.08)
    Note over AG,EB: 2. Saksbehandling 🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢
    SB->>EB: 🟢 Tildeler seg saken
    Note over EB: Sak UNDER_BEHANDLING
    EB->>EB: 🟢 ⚖️ Vilkåret om arbeidsforhold oppfylt fra Aa-reg
    SB->>EB: 🟢 ⚖️ Vurderer vilkårene
    opt Deltaker er uenig i arbeidsforholdet
        DT->>SB: Tar kontakt med Nav (utenfor løsningen)
        SB->>EB: 🟢 Overstyrer vilkåret
    end
    opt Deltaker trekker seg
        DT->>SB: Ber om at søknaden slettes (utenfor løsningen)
        SB->>EB: 🛡️ Stanser behandlingen og sletter, manuelt i første release
    end
    opt Arbeidsgiver trekker søknaden, eller søknaden avvises
        AG->>SB: Ber om å trekke søknaden (utenfor løsningen)
        SB->>EB: 🟢 🚫 Registrerer trukket eller avvist søknad med årsak
        Note over EB: Sak SOKNAD_TRUKKET eller SOKNAD_AVVIST. Saken er ferdig.
        EB-->>AG: 🟢 🚫 Informasjon om trukket eller avvist søknad
        EB-->>DT: 🟢 🚫 Informasjon om trukket eller avvist søknad (dokdist)
    end
    EB->>EB: 🟢 🏦 Setter kostnadssted til behandlende enhet
    SB->>EB: 🟢 Sender foreløpig vedtak med brev
    Note over EB: Sak TIL_BESLUTNING
    BE->>EB: 🟢 Tildeler seg saken
    alt Retur
        BE->>EB: 🟢 Returnerer med årsak
        Note over EB: Sak UNDER_BEHANDLING, oppgave SOKNAD_RETUR
    else Vedtak
        BE->>EB: 🟢 Fatter vedtak
        Note over EB: Sak INNVILGET eller AVSLATT
    end
    end

    rect rgba(255, 145, 0, 0.10)
    Note over AG,EB: 3. Etter vedtak 🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢
    EB->>EB: 🟢 🗄️📝 Journalfører vedtaksbrevet på arbeidsgivermappa, sladdet ved kode 6/7
    EB->>EB: 🟢 🗄️ Journalfører vedtaksbrevet på personmappa
    EB-->>DT: 🟢 📬 Vedtaksbrevet (dokdist)
    alt Innvilget
        EB->>EB: 🟢 🏦 Bestiller hos OeBS, setter av penger (kjører i dev)
        EB->>EB: 🟢 🏦 OeBS kvitterer, bestilling AKTIV, saksloggen viser status
        opt OeBS svarer FEILET
            EB->>EB: 🟢 🏦 Alert til teamet, OeBS retter og kvitterer AKTIV på nytt
        end
        EB->>EB: 🟢 📡 Publiserer deltakelsen til tiltakshistorikken hos Team Valp
        EB-->>AG: 🟢 🔔 Varsel om innvilget, lenke til vedtaket
        AG->>EB: 🟢 🛤️ Åpner vedtaket på ny rute
        EB-->>AG: 🟢 🛤️ Viser innvilget beløp og vedtaksbrevet
        Note over AG,EB: Søknad godkjent
    else Avslått
        EB-->>AG: 🟢 🔔 Varsel om avslag
        AG->>EB: 🟢 🛤️ Åpner vedtaket på ny rute
        EB-->>AG: 🟢 🛤️ Viser avslaget og avslagsbrevet
        Note over AG,EB: Søknad avslatt. Saken er ferdig.
    end
    end

    rect rgba(102, 52, 176, 0.08)
    Note over AG,EB: 4. Gjennomføring og refusjonskrav 🟢🟢🟢🟢🟢🟢🔴🔴🔴🔴🔴🔴
    Note over AG: Eksperten gjennomfører bistanden (utenfor løsningen)
    opt Tiltaket avbrytes før planlagt slutt
        AG->>SB: Melder at tiltaket avsluttes tidlig, eller deltaker gjør det (utenfor løsningen)
        SB->>EB: 🔴 🚫 Legger inn ny sluttdato med notat
        EB-->>AG: 🔴 🚫 Vedtak om avbrutt tiltak
        EB-->>DT: 🔴 🚫 Vedtak om avbrutt tiltak (dokdist)
        Note over EB: Sak INNVILGET med ny sluttdato. Bestillingen annulleres ikke.
    end
    Note over EB: Sluttdatoen har passert, eller sluttrapporten er mottatt
    EB->>EB: 🟢 📡 Publiserer TiltaksgjennomforingAvsluttet
    EB->>EB: 🟢 📡 Oppdaterer tiltakshistorikken og saksstatistikken
    opt Sluttrapporten mangler
        EB-->>AG: 🔴 📣 Oppgave om å sende inn sluttrapport og refusjonskrav
    end
    AG->>EB: 🟢 📤 Sender sluttrapport
    AG->>EB: 🟢 📤 Sender refusjonskrav med vedlegg
    EB->>EB: 🟢 📤 Avviser krav over innvilget beløp
    EB->>EB: 🟢 🧾 Publiserer event og lager oppgave til saksbehandler
    Note over EB: Refusjonskrav MOTTATT · Sak INNVILGET
    opt Refusjonskravet er ikke sendt inn
        EB-->>AG: 🔴 📣 Påminnelser før refusjonsfristen
        opt Fristen går ut uten krav
            EB->>EB: 🔴 💸 Avslutter saken og frigjør beløpet (annullerer bestillingen)
        end
    end
    end

    rect rgba(195, 0, 0, 0.07)
    Note over AG,EB: 5. Refusjonsbehandling og utbetaling 🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟡🔴🔴🔴
    SB->>EB: 🟢 🧾 Tildeler seg refusjonsoppgaven
    SB->>EB: 🟢 📤 Ser refusjonskravet og sluttrapporten
    SB->>EB: 🟢 🧾 Kontrollerer vedleggene, også før sluttrapporten (KONTROLLERT)
    SB->>EB: 🟢 📤 Bekrefter sluttrapporten eller ber om ny innsending
    SB->>EB: 🟢 📤 Ber om nytt refusjonskrav, arbeidsgiver sender på nytt
    Note over SB,BE: To trinn: saksbehandler innstiller, beslutter med BDM avgjør.
    alt Godkjent
        SB->>EB: 🟢 🧾 Innstiller godkjenning, helt eller med redusert beløp (krever sluttrapport)
        BE->>EB: 🟢 🧾 Godkjenner eller returnerer
        Note over EB: Refusjonskrav GODKJENT · Sak INNVILGET
        EB->>EB: 🟡 📝🗄️ Lager og journalfører vedtaksbrevet om refusjonen
        EB-->>AG: 🟢 🛤️ Viser godkjent refusjonskrav på ny rute (brevet journalføres ikke ennå)
        EB-->>AG: 🔴 📣 Varsel om godkjent refusjon
        EB->>EB: 🟢 💸 Sender faktura til OeBS og gjør opp bestillingen
        EB->>EB: 🟢 💸 OeBS melder FULLT_BETALT
        EB->>EB: 🔴 💸 Avslutter saken
        Note over EB: Sak AVSLUTTET · bestilling OPPGJORT
    else Avslag
        EB-->>AG: 🟢 📣 Forhåndsvarsel om avslag, med frist for å uttale seg
        SB->>EB: 🟢 🧾 Innstiller avslag
        BE->>EB: 🟢 🧾 Avslår eller returnerer
        EB-->>AG: 🔴 📣 Varsel og vedtaksbrev om avslag
        Note over EB: Refusjonskrav avslått · Sak AVSLUTTET
    end
    end
```

🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟢🟡🔴🔴🔴🔴🔴🔴🔴🔴🔴

🟢 50 ferdig · 🟡 1 delvis · 🔴 9 mangler, av 60 steg i diagrammet. OeBS er ikke egen deltaker i
diagrammet. Kall til og svar fra OeBS vises som steg i Ekspertbistand.

Deltaker får ikke varsel om refusjonen. Bare arbeidsgiver varsles når
refusjonskravet er godkjent eller avslått (18.11.).

### Lenker per steg

Nummeret er nummeret på steget i diagrammet over. GitHub viser ikke lenker
inne i Mermaid-diagrammer, så lenkene til Trello og PR-ene står her.

| # | Steg | Trello \| PR |
|--:|------|--------------|
| 1 | 🟢 🪪 Oppgir deltaker, sjekkes mot Aa-reg | Trello [601](https://trello.com/c/3Oq7KiFc) \| PR [#230](https://github.com/navikt/ekspertbistand/pull/230) |
| 2 | 🟢 📨 Informerer om at deltaker får kopi | Trello [675](https://trello.com/c/2QCwaAJX), [695](https://trello.com/c/lPVEHuKB) |
| 3 | 🟢 Sender inn søknaden | i prod |
| 4 | 🟢 Journalfører søknaden og oppretter sak | Journalføringen er i prod. Saken opprettes i prod ved go-live 🚦 ([754](https://trello.com/c/IpHIBOAK)). |
| 5 | 🟢 Varsel om mottatt søknad | Trello [475](https://trello.com/c/GC5c2wJi) |
| 6 | 🟢 📨 Kopi av søknaden (dokdist) | Trello [676](https://trello.com/c/khxsoU0N), [692](https://trello.com/c/LU0D56cu) \| PR [#251](https://github.com/navikt/ekspertbistand/pull/251) |
| 7 | 🟢 Tildeler seg saken | Trello [457](https://trello.com/c/wu5GnoXw) |
| 8 | 🟢 ⚖️ Vilkåret om arbeidsforhold oppfylt fra Aa-reg | Trello [655](https://trello.com/c/WCMkpira) \| PR [#267](https://github.com/navikt/ekspertbistand/pull/267) |
| 9 | 🟢 ⚖️ Vurderer vilkårene | Trello [474](https://trello.com/c/AR3hzcce), [656](https://trello.com/c/hLd2jDAj), [636](https://trello.com/c/eUsR2C7t) \| PR [#292](https://github.com/navikt/ekspertbistand/pull/292) |
| 10 | Tar kontakt med Nav (utenfor løsningen) | utenfor løsningen |
| 11 | 🟢 Overstyrer vilkåret | Trello [655](https://trello.com/c/WCMkpira) |
| 12 | Ber om at søknaden slettes (utenfor løsningen) | utenfor løsningen |
| 13 | 🛡️ Stanser behandlingen og sletter, manuelt i første release | Manuell prosess, uten systemstøtte i første release (14.12.). Trello [584](https://trello.com/c/ft1q5B6v), [607](https://trello.com/c/aegaxk5R) |
| 14 | Ber om å trekke søknaden (utenfor løsningen) | utenfor løsningen |
| 15 | 🟢 🚫 Registrerer trukket eller avvist søknad med årsak | Trello [739](https://trello.com/c/SyXB58aF), [740](https://trello.com/c/QPzCH0td) \| PR [#325](https://github.com/navikt/ekspertbistand/pull/325) |
| 16 | 🟢 🚫 Informasjon om trukket eller avvist søknad | Trello [739](https://trello.com/c/SyXB58aF), [740](https://trello.com/c/QPzCH0td) \| PR [#325](https://github.com/navikt/ekspertbistand/pull/325) |
| 17 | 🟢 🚫 Informasjon om trukket eller avvist søknad (dokdist) | Trello [739](https://trello.com/c/SyXB58aF), [740](https://trello.com/c/QPzCH0td) \| PR [#325](https://github.com/navikt/ekspertbistand/pull/325) |
| 18 | 🟢 🏦 Setter kostnadssted til behandlende enhet. Velgeren fra 728 er koblet fra. | Trello [772](https://trello.com/c/ofToRUYT), [727](https://trello.com/c/6K5Czv2I), [728](https://trello.com/c/gVCEUEry) \| PR [#291](https://github.com/navikt/ekspertbistand/pull/291), [#321](https://github.com/navikt/ekspertbistand/pull/321) |
| 19 | 🟢 Sender foreløpig vedtak med brev | Trello [473](https://trello.com/c/M6Ei4UAR), [468](https://trello.com/c/gh8l45zx) |
| 20 | 🟢 Tildeler seg saken | Trello [476](https://trello.com/c/4kkrg41a) \| PR [#200](https://github.com/navikt/ekspertbistand/pull/200) |
| 21 | 🟢 Returnerer med årsak | Trello [476](https://trello.com/c/4kkrg41a) \| PR [#200](https://github.com/navikt/ekspertbistand/pull/200) |
| 22 | 🟢 Fatter vedtak | Trello [476](https://trello.com/c/4kkrg41a) \| PR [#200](https://github.com/navikt/ekspertbistand/pull/200) |
| 23 | 🟢 🗄️📝 Journalfører vedtaksbrevet på arbeidsgivermappa, sladdet ved kode 6/7 | Trello [691](https://trello.com/c/is5SjNKk) \| PR [#237](https://github.com/navikt/ekspertbistand/pull/237) |
| 24 | 🟢 🗄️ Journalfører vedtaksbrevet på personmappa | Trello [646](https://trello.com/c/4qcIiWBB) \| PR [#311](https://github.com/navikt/ekspertbistand/pull/311) |
| 25 | 🟢 📬 Vedtaksbrevet (dokdist) | Trello [599](https://trello.com/c/QA5bXVrf) \| PR [#311](https://github.com/navikt/ekspertbistand/pull/311) |
| 26 | 🟢 🏦 Bestiller hos OeBS, setter av penger (kjører i dev) | Trello [650](https://trello.com/c/abzeX7gO), [704](https://trello.com/c/zUU0nQvu) \| PR [#224](https://github.com/navikt/ekspertbistand/pull/224), [#259](https://github.com/navikt/ekspertbistand/pull/259) |
| 27 | 🟢 🏦 OeBS kvitterer, bestilling AKTIV, saksloggen viser status | Trello [705](https://trello.com/c/HShDcuFH), [726](https://trello.com/c/u2XIE5PJ) \| PR [#259](https://github.com/navikt/ekspertbistand/pull/259) |
| 28 | 🟢 🏦 Alert til teamet, OeBS retter og kvitterer AKTIV på nytt | Trello [726](https://trello.com/c/u2XIE5PJ) \| PR [#259](https://github.com/navikt/ekspertbistand/pull/259). Ingen flagging av saken: [724](https://trello.com/c/jgHBBvu3) |
| 29 | 🟢 📡 Publiserer deltakelsen til tiltakshistorikken hos Team Valp | Trello [743](https://trello.com/c/eBs2DNWQ) \| PR [#309](https://github.com/navikt/ekspertbistand/pull/309) |
| 30 | 🟢 🔔 Varsel om innvilget, lenke til vedtaket | Trello [645](https://trello.com/c/XZvrwKjG) \| PR [#252](https://github.com/navikt/ekspertbistand/pull/252) |
| 31 | 🟢 🛤️ Åpner vedtaket på ny rute | Trello [693](https://trello.com/c/mmcwqp5V) \| PR [#250](https://github.com/navikt/ekspertbistand/pull/250) |
| 32 | 🟢 🛤️ Viser innvilget beløp og vedtaksbrevet | Trello [693](https://trello.com/c/mmcwqp5V), [681](https://trello.com/c/H7jYzwos) \| PR [#250](https://github.com/navikt/ekspertbistand/pull/250) |
| 33 | 🟢 🔔 Varsel om avslag | Trello [645](https://trello.com/c/XZvrwKjG) \| PR [#252](https://github.com/navikt/ekspertbistand/pull/252) |
| 34 | 🟢 🛤️ Åpner vedtaket på ny rute | Trello [693](https://trello.com/c/mmcwqp5V) \| PR [#250](https://github.com/navikt/ekspertbistand/pull/250) |
| 35 | 🟢 🛤️ Viser avslaget og avslagsbrevet | Trello [693](https://trello.com/c/mmcwqp5V) \| PR [#250](https://github.com/navikt/ekspertbistand/pull/250) |
| 36 | Melder at tiltaket avsluttes tidlig, eller deltaker gjør det (utenfor løsningen) | utenfor løsningen |
| 37 | 🔴 🚫 Legger inn ny sluttdato med notat | Trello [741](https://trello.com/c/KNcxovZp) |
| 38 | 🔴 🚫 Vedtak om avbrutt tiltak | Trello [741](https://trello.com/c/KNcxovZp) |
| 39 | 🔴 🚫 Vedtak om avbrutt tiltak (dokdist) | Trello [741](https://trello.com/c/KNcxovZp) |
| 40 | 🟢 📡 Publiserer TiltaksgjennomforingAvsluttet | Trello [759](https://trello.com/c/NX6zvUtS) \| PR [#312](https://github.com/navikt/ekspertbistand/pull/312) |
| 41 | 🟢 📡 Oppdaterer tiltakshistorikken og saksstatistikken | Trello [761](https://trello.com/c/P5Xf7oqT) \| PR [#326](https://github.com/navikt/ekspertbistand/pull/326) |
| 42 | 🔴 📣 Oppgave om å sende inn sluttrapport og refusjonskrav | Trello [760](https://trello.com/c/pnmicyKL) |
| 43 | 🟢 📤 Sender sluttrapport | Trello [686](https://trello.com/c/W4cdyLLf), [683](https://trello.com/c/omYxyPPP) \| PR [#247](https://github.com/navikt/ekspertbistand/pull/247), [#268](https://github.com/navikt/ekspertbistand/pull/268), [#286](https://github.com/navikt/ekspertbistand/pull/286) |
| 44 | 🟢 📤 Sender refusjonskrav med vedlegg | Trello [685](https://trello.com/c/ZY79MovZ), [684](https://trello.com/c/hxzNc8Z4) \| PR [#247](https://github.com/navikt/ekspertbistand/pull/247), [#270](https://github.com/navikt/ekspertbistand/pull/270) |
| 45 | 🟢 📤 Avviser krav over innvilget beløp | Trello [620](https://trello.com/c/NoJhv4wi) \| PR [#247](https://github.com/navikt/ekspertbistand/pull/247) |
| 46 | 🟢 🧾 Publiserer event og lager oppgave til saksbehandler | Trello [702](https://trello.com/c/TK7W0dt3) \| PR [#248](https://github.com/navikt/ekspertbistand/pull/248), [#249](https://github.com/navikt/ekspertbistand/pull/249) |
| 47 | 🔴 📣 Påminnelser før refusjonsfristen | Trello [760](https://trello.com/c/pnmicyKL) (751 er slått sammen med 760) |
| 48 | 🔴 💸 Avslutter saken og frigjør beløpet (annullerer bestillingen) | Trello [760](https://trello.com/c/pnmicyKL) |
| 49 | 🟢 🧾 Tildeler seg refusjonsoppgaven | PR [#248](https://github.com/navikt/ekspertbistand/pull/248) |
| 50 | 🟢 📤 Ser refusjonskravet og sluttrapporten | Trello [477](https://trello.com/c/YJI9Yf9G) |
| 51 | 🟢 🧾 Kontrollerer vedleggene, også før sluttrapporten (KONTROLLERT) | Trello [747](https://trello.com/c/TWTQhjad) \| PR [#308](https://github.com/navikt/ekspertbistand/pull/308) |
| 52 | 🟢 📤 Bekrefter sluttrapporten eller ber om ny innsending | Trello [715](https://trello.com/c/KBHePFbQ), [717](https://trello.com/c/icSAEClC) \| PR [#297](https://github.com/navikt/ekspertbistand/pull/297). Varsel om ny innsending: [782](https://trello.com/c/7qfd4pdu) (🔴) |
| 53 | 🟢 📤 Ber om nytt refusjonskrav, arbeidsgiver sender på nytt | Trello [729](https://trello.com/c/7KPgxb8o) \| PR [#299](https://github.com/navikt/ekspertbistand/pull/299) |
| 54 | 🟢 🧾 Innstiller godkjenning, helt eller med redusert beløp (krever sluttrapport) | Trello [758](https://trello.com/c/VpYG6n6E) \| PR [#308](https://github.com/navikt/ekspertbistand/pull/308) |
| 55 | 🟢 🧾 Godkjenner eller returnerer | Trello [758](https://trello.com/c/VpYG6n6E), [716](https://trello.com/c/BvM7Dir9) \| PR [#308](https://github.com/navikt/ekspertbistand/pull/308) |
| 56 | 🟡 📝🗄️ Lager og journalfører vedtaksbrevet om refusjonen | Trello [778](https://trello.com/c/leqZ3pIE). Teksten ved godkjent krav er fra fag (PR [#327](https://github.com/navikt/ekspertbistand/pull/327)). |
| 57 | 🟢 🛤️ Viser godkjent refusjonskrav på ny rute (brevet journalføres ikke ennå) | Trello [758](https://trello.com/c/VpYG6n6E) \| PR [#308](https://github.com/navikt/ekspertbistand/pull/308) |
| 58 | 🔴 📣 Varsel om godkjent refusjon | Trello [752](https://trello.com/c/yPKPEVcv) |
| 59 | 🟢 💸 Sender faktura til OeBS og gjør opp bestillingen | Trello [679](https://trello.com/c/Cue4nB5k) \| PR [#339](https://github.com/navikt/ekspertbistand/pull/339). Test mot T1: [756](https://trello.com/c/yTcjjKf4) (🔴) |
| 60 | 🟢 💸 OeBS melder FULLT_BETALT | Trello [679](https://trello.com/c/Cue4nB5k) \| PR [#339](https://github.com/navikt/ekspertbistand/pull/339) |
| 61 | 🔴 💸 Avslutter saken | Trello [753](https://trello.com/c/QaGL2k56) |
| 62 | 🟢 📣 Forhåndsvarsel om avslag, med frist for å uttale seg | Trello [750](https://trello.com/c/B0m15puw) \| PR [#320](https://github.com/navikt/ekspertbistand/pull/320) |
| 63 | 🟢 🧾 Innstiller avslag | Trello [750](https://trello.com/c/B0m15puw) \| PR [#320](https://github.com/navikt/ekspertbistand/pull/320) |
| 64 | 🟢 🧾 Avslår eller returnerer | Trello [750](https://trello.com/c/B0m15puw), [716](https://trello.com/c/BvM7Dir9) \| PR [#320](https://github.com/navikt/ekspertbistand/pull/320) |
| 65 | 🔴 📣 Varsel og vedtaksbrev om avslag | Trello [752](https://trello.com/c/yPKPEVcv), [778](https://trello.com/c/leqZ3pIE) |

## Tilstander for saken

Grønn finnes i koden. Gul finnes i enumen, men ingenting setter den. Rød er
forslag. Refusjonen har egne statuser på refusjonskravet ([#308](https://github.com/navikt/ekspertbistand/pull/308)), og saken
står som `INNVILGET` til den avsluttes.

```mermaid
stateDiagram-v2
    classDef finnes fill:#06893a,stroke:#00341a,color:#fff
    classDef delvis fill:#ffb703,stroke:#7a5800,color:#000
    classDef mangler fill:#c30000,stroke:#5c0000,color:#fff

    [*] --> OPPRETTET: Arbeidsgiver sender inn
    OPPRETTET --> UNDER_BEHANDLING: Saksbehandler tildeler seg
    UNDER_BEHANDLING --> TIL_BESLUTNING: Saksbehandler sender foreløpig vedtak
    TIL_BESLUTNING --> UNDER_BEHANDLING: Beslutter returnerer
    TIL_BESLUTNING --> AVSLATT: Beslutter avslår
    TIL_BESLUTNING --> INNVILGET: Beslutter innvilger
    AVSLATT --> [*]
    UNDER_BEHANDLING --> SOKNAD_TRUKKET: Saksbehandler registrerer trekk
    UNDER_BEHANDLING --> SOKNAD_AVVIST: Saksbehandler avviser
    SOKNAD_TRUKKET --> [*]
    SOKNAD_AVVIST --> [*]
    INNVILGET --> AVSLUTTET: Refusjonen er utbetalt eller avslått, eller fristen går ut uten krav
    AVSLUTTET --> [*]

    class OPPRETTET,UNDER_BEHANDLING,TIL_BESLUTNING,INNVILGET,AVSLATT,SOKNAD_TRUKKET,SOKNAD_AVVIST finnes
    class AVSLUTTET delvis
```

## Tilstander for refusjonskravet

Grønn finnes i `RefusjonskravStatuskode`. Rød er forslag. Arbeidsgiver ser
`MOTTATT` til kravet er godkjent eller avslått, eller til saksbehandler ber om nytt krav.

```mermaid
stateDiagram-v2
    classDef finnes fill:#06893a,stroke:#00341a,color:#fff
    classDef mangler fill:#c30000,stroke:#5c0000,color:#fff

    [*] --> MOTTATT: Arbeidsgiver sender refusjonskrav
    MOTTATT --> KONTROLLERT: Saksbehandler kontrollerer vedleggene
    MOTTATT --> NY_INNSENDING_KREVES: Saksbehandler ber om nytt krav
    KONTROLLERT --> NY_INNSENDING_KREVES: Saksbehandler ber om nytt krav
    NY_INNSENDING_KREVES --> [*]: Arbeidsgiver sender nytt krav, som får egen rad
    KONTROLLERT --> TIL_BESLUTNING: Saksbehandler innstiller godkjenning, eller avslag etter forhåndsvarsel
    TIL_BESLUTNING --> KONTROLLERT: Beslutter returnerer
    TIL_BESLUTNING --> GODKJENT: Beslutter godkjenner, helt eller redusert
    TIL_BESLUTNING --> AVSLATT: Beslutter avslår
    GODKJENT --> UTBETALT: OeBS melder fullt betalt
    AVSLATT --> [*]
    UTBETALT --> [*]

    class MOTTATT,KONTROLLERT,NY_INNSENDING_KREVES,TIL_BESLUTNING,GODKJENT,AVSLATT finnes
    class UTBETALT mangler
```

Avbrudd av tiltaket endrer sluttdatoen, ikke statusen. Saken står som
`INNVILGET`, fordi arbeidsgiver fortsatt skal kunne sende refusjonskrav.
Omgjøring av vedtak er ikke med i diagrammene, fordi det ikke er avklart om
den skal med i første release. Se [avsnitt 8](lanseringsplan_2027-04-01.md#8-trekke-avvise-avbryte-og-omgjøre) i planen.

## Tilstander på tvers

Hver aktør ser sin egen status. Tabellen viser hvordan de henger sammen.

| Fase | Søknad (arbeidsgiver ser) | Sak (saksbehandling) | Refusjonskrav (arbeidsgiver ser) | OeBS |
|------|---------------------------|----------------------|----------------------------------|------|
| Utkast | 🟢 `utkast` | – | – | – |
| Sendt inn | 🟢 `innsendt` | 🟢 `OPPRETTET` | – | – |
| Under behandling | 🟢 `innsendt` | 🟢 `UNDER_BEHANDLING` | – | – |
| Til beslutning | 🟢 `innsendt` | 🟢 `TIL_BESLUTNING` | – | – |
| Avslått | 🟢 `avslatt` | 🟢 `AVSLATT` | – | – |
| Trukket | 🟢 `trukket` | 🟢 `SOKNAD_TRUKKET` | – | – |
| Avvist | 🟢 `avvist` | 🟢 `SOKNAD_AVVIST` | – | – |
| Innvilget | 🟢 `godkjent` | 🟢 `INNVILGET` | – | 🟢 bestilling `SENDT`, så `AKTIV` |
| Tiltak avbrutt | 🟢 `godkjent` | 🟢 `INNVILGET`, 🔴 ny sluttdato | – | 🟢 `AKTIV`, annulleres ikke |
| Krav sendt | 🟢 `godkjent` | 🟢 `INNVILGET`, kravet `MOTTATT` | 🟢 `MOTTATT` | 🟢 `AKTIV` |
| Krav under behandling | 🟢 `godkjent` | 🟢 `INNVILGET`, kravet `KONTROLLERT` eller `TIL_BESLUTNING` | 🟢 `MOTTATT` | 🟢 `AKTIV` |
| Krav godkjent | 🟢 `godkjent` | 🟢 `INNVILGET`, kravet `GODKJENT` | 🟢 `GODKJENT` | 🟢 faktura `SENDT` |
| Utbetalt | 🟢 `godkjent` | 🟡 `AVSLUTTET` | 🔴 utbetalt | 🟢 faktura `FULLT_BETALT`, bestilling `OPPGJORT` |
| Krav avslått | 🟢 `godkjent` | 🟡 `AVSLUTTET` | 🟢 `AVSLATT` | 🔴 bestilling `ANNULLERT`? |
| Frist utløpt uten krav | 🟢 `godkjent` | 🟡 `AVSLUTTET` | – | 🔴 bestilling `ANNULLERT`, beløpet frigjort |

## Funn

Kartleggingen viser disse hullene i tillegg til det som står i
lanseringsplanen:

1. **Hendelsene for refusjonskrav og sluttrapport er komplette.** Vi
   publiserer hendelser når kravet og rapporten er mottatt ([#249](https://github.com/navikt/ekspertbistand/pull/249)), og
   oppgavelista utleder oppgavene fra tabellene ([#248](https://github.com/navikt/ekspertbistand/pull/248)). Hendelser for
   bekreftet sluttrapport og ny innsending er ferdige ([715](https://trello.com/c/KBHePFbQ), [#297](https://github.com/navikt/ekspertbistand/pull/297)).
   Godkjent krav publiserer `RefusjonskravGodkjent` med beløp og post i
   saksloggen ([#308](https://github.com/navikt/ekspertbistand/pull/308)). Avslått krav publiserer `RefusjonskravAvslatt`
   ([716](https://trello.com/c/BvM7Dir9), [#320](https://github.com/navikt/ekspertbistand/pull/320)).
2. **Refusjonen har statuser på refusjonskravet, ikke på saken.** [#308](https://github.com/navikt/ekspertbistand/pull/308)
   la til `KONTROLLERT`, `TIL_BESLUTNING` og `GODKJENT` på kravet, og
   `Oppgavetype` har fått `REFUSJON_RETUR` og `REFUSJON_BESLUTTER`. Saken står
   som `INNVILGET`. `AVSLUTTET` finnes, men ingenting setter den (753).
3. **Arbeidsgiver ser `MOTTATT`, godkjent og avslått på refusjonskravet.** Godkjent
   krav vises på ny rute med beløp, vedtaksdato og et brevutkast ([#308](https://github.com/navikt/ekspertbistand/pull/308)).
   Avslått krav vises også ([#320](https://github.com/navikt/ekspertbistand/pull/320)). Utbetalt mangler, og brevet
   journalføres ikke ennå (778).
4. **Fristen går ut uten refusjonskrav.** Avklart 18.11.: arbeidsgiver får
   to påminnelser før fristen. Kommer ikke kravet, frigjøres beløpet ved at
   bestillingen annulleres, og saken avsluttes. Arbeidsgiver forhåndsvarsles
   først. Én oppgave ber om både sluttrapport og refusjonskrav (760, som
   751 er slått sammen med 17.12.). Mangler sluttrapporten, avslås ikke kravet, og tilsagnet
   annulleres når fristen går ut (Hanna og Ida, 9.12.). Vi må avklare om det
   skjer automatisk, og når påminnelsene sendes.
5. **Avslag på refusjonskravet.** Avklart 18.11. og 20.11.: både godkjenning og avslag krever to trinn,
   og bare arbeidsgiver varsles. Et avslag er også et vedtak, og
   arbeidsgiver skal forhåndsvarsles før avslag (30.11.). PR [#320](https://github.com/navikt/ekspertbistand/pull/320) (750)
   er merget og gir arbeidsgiver tre uker til å svare, også med vedlegg.
   Arbeidsgiver får vedtaksbrev ved avslag (778). Vi må avklare om
   bestillingen skal annulleres, fordi avslag ikke gir faktura. Første kontroll, der arbeidsgiver bes sende
   vedlegg på nytt, regnes ikke som forhåndsvarsel.
6. **`AVSLUTTET` dekker tre utfall:** utbetalt, avslått krav og utløpt frist.
   Trenger fag eller statistikken å skille dem? I statistikken betyr
   `AVSLUTTET` at søknadsbehandlingen er ferdig, ikke at saken er lukket
   ([#301](https://github.com/navikt/ekspertbistand/pull/301)). Tiltakshistorikken hos Team Valp (743) får
   `AVSLUTTET` fra hendelsen når tiltaksgjennomføringen er avsluttet (759, 761, [#326](https://github.com/navikt/ekspertbistand/pull/326)).
7. **OeBS-integrasjonen kjører i dev, men ikke i prod.** Runde 1 mot T1 ble
   godkjent 13.11. ([704](https://trello.com/c/zUU0nQvu), [705](https://trello.com/c/HShDcuFH),
   [706](https://trello.com/c/qnJXAfzO)). [#259](https://github.com/navikt/ekspertbistand/pull/259) ble merget 20.11.: prosesseringen
   kjører i dev, og saksloggen viser status fra OeBS (726). Prod er ikke skrudd
   på, og lesetilgangen i prod venter på Valp ([#8573](https://github.com/navikt/mulighetsrommet/pull/8573)). Ingen flyt annullerer
   ennå. Fakturaen gjør opp bestillingen og frigjør resten av beløpet
   (679, [#339](https://github.com/navikt/ekspertbistand/pull/339)). Testen mot T1 (runde 2, 756) venter på OeBS. Kostnadssted er
   behandlende enhet (727, 4.12.), så velgeren fra 728 ([#291](https://github.com/navikt/ekspertbistand/pull/291)) er koblet fra i GUI (772, [#321](https://github.com/navikt/ekspertbistand/pull/321)).
8. **En feilet bestilling retter seg via OeBS.** `FEILET` gir alert i Slack
   og vises med feilkode i saksloggen. Teamet melder feilen til OeBS, og OeBS
   sender ny kvittering med `AKTIV` når feilen er rettet. Koden tar alltid
   siste status. Tiltaksøkonomi sender ikke faktura før bestillingen er
   aktiv. Vi flagger eller låser ikke saken (724). Må noe likevel gjøres hos
   oss, tar vi det når det skjer.
