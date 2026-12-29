# Håndter skanningsfeil fra ClamAV API v2

Trello: <https://trello.com/c/a3tWU8oj/762-tilpass-h%C3%A5ndtering-av-nye-returkoder-fra-clamav-api-v2> (kort 762).
Kort-ID: `6b0ebd6f11a51d3b0f1e8935`. Kortet har ingen kommentarer, sjekklister eller vedlegg.

## Mål

Ekspertbistand godtar et dokument først når ClamAV har fullført skanningen
uten funn. HTTP 503 fra ClamAV skal stoppe innsendingen før noe lagres.

## Bakgrunn

`ClamAvClient` bruker `/scan` i dev og prod. Klienten leser svarlisten uten
først å sjekke HTTP-statusen. Sluttrapport, refusjonskrav og svar på
forhåndsvarsel bruker samme klient og sjekker skanningsresultatet før lagring.

[Nais dokumenterer](https://doc.nais.io/services/antivirus/) at `/api/v2/scan`
returnerer HTTP 200 ved fullført skanning og HTTP 503 ved skanningsfeil.
[Svarformatet for v2](https://github.com/nais/clamav-rest#usage) bruker
`filename` og `result` med små bokstaver og kan inneholde `virus` og `error`.

## Løsning

Bruk `POST /api/v2/scan` i dev og prod. Behold multipart og send én fil per
kall som i dag. Sjekk HTTP-statusen før klienten leser svarlisten.

| Svar fra ClamAV | Klientens resultat | Ekspertbistands API |
|---|---|---|
| HTTP 200, ett gyldig resultat med `result: "OK"` | `ScanStatus.OK` | Går videre med øvrige filer eller lagring |
| HTTP 200, ett gyldig resultat med `result: "FOUND"` | `ScanStatus.FOUND` | Avviser innsendingen med HTTP 422 |
| HTTP 503 | `ScanStatus.ERROR`, uavhengig av svarinnholdet | Avviser innsendingen med HTTP 503 |

Bruk den eksisterende feilhåndteringen i de tre opplastingsrutene. Behold
feilmeldingene og målingene som hører til `ERROR` og `FOUND`. Ikke logg
filnavn, filinnhold eller råsvar fra ClamAV. Behold klientens tidsgrense
på 30 sekunder og dagens lokale oppsett. Ingen nye forsøk automatisk og
ingen fallback til v1.

## Berørte filer

| Fil | Endring |
|---|---|
| `clamav/ClamAvClient.kt` | Bytt endpoint og svarformat. Sjekk HTTP-status før tolkning av svarlisten. |
| `clamav/ClamAvClientTest.kt` | Test HTTP-status og v2-svar med Ktors `MockEngine`. |
| `LocalApplication.kt` | Oppdater den lokale ClamAV-mocken til v2-formatet. |
| `SluttrapportStatusApiTest.kt`, `RefusjonStatusApiTest.kt`, `RefusjonsforhandsvarselApiTest.kt` | Test at HTTP 503 fra ClamAV stopper innsendingen uten lagring. Bruk v2 i forhåndsvarseltesten. |

## Kanttilfeller og feilmodus

- Ingen annen HTTP-status enn 200 kan gi `OK` eller `FOUND`. Et 503-svar
  skal avvises også når kroppen mangler, er uleselig eller inneholder `OK`.
- Ved HTTP 200 skal klienten bare godta én gyldig resultatpost, siden den
  sender én fil. Tom eller flertydig resultatliste og ukjent resultatstatus
  gir `ERROR`. Uleselig JSON, tidsavbrudd og nettverksfeil går via dagens
  håndtering av klientfeil og stopper innsendingen med HTTP 503.
- Når én av flere filer ikke består skanningen, lagres ingen av filene og
  ingen del av innsendingen.

## Tester og akseptansekriterier

- [ ] HTTP 200 med v2-feltene gir `OK` eller `FOUND` som før. Klienten bruker
      `POST /api/v2/scan`.
- [ ] HTTP 503 gir `ERROR` med både et dokumentert v2-feilsvar og uten en
      lesbar svarliste. HTTP 503 med `OK` i svarlisten gir også `ERROR`.
- [ ] HTTP 200 uten ett gyldig resultat og andre HTTP-feil godkjenner
      aldri filen.
- [ ] Alle tre opplastingsrutene svarer HTTP 503 uten å lagre dokument eller
      innsending. Et refusjonskrav med én ren fil og én skanningsfeil
      lagres heller ikke delvis. Et svar på forhåndsvarsel publiserer ingen
      svarevent ved skanningsfeil.
- [ ] Rene filer går videre som før. Virusfunn gir fortsatt HTTP 422 uten
      lagring. Før produksjonsdeploy bekrefter vi at v2 virker i dev.

## Delproblemer

🟢 Gjør · høy risiko: Bytt ClamAV-klienten til v2 og test at en mislykket
skanning stopper innsendingen.

🔴 Rød sone: ingen for denne oppgaven.
