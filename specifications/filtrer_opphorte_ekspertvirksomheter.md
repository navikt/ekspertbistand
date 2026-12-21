# Bare aktive virksomheter kan velges som ekspert

Trello: https://trello.com/c/HJ2fDxVd/780-vi-setter-ikke-filter-opph%C3%B8rt-n%C3%A5r-vi-henter-virksomheter-som-ekspert
Kort-ID: `6b226236480e758dfa47ca00`

Henger sammen med:

- [innsending_fra_utkast.md](innsending_fra_utkast.md) (5). Backend slår opp
  navnet på ekspertens virksomhet i Ereg ved PATCH.

## Mål

Arbeidsgiver kan bare velge en aktiv virksomhet som ekspert. Virksomheter som
har opphørt i Enhetsregisteret, vises ikke i søket og kan ikke lagres på
utkastet.

## Bakgrunn

En søknad ble sendt inn med en underenhet av Nav som ekspert. Underenheten ble
lagt ned i 2010. Ekspertens virksomhet slås opp i Ereg tre steder, og ingen av
dem filtrerer bort opphørte virksomheter:

1. **Søk på navn**, `GET /api/ereg/organisasjoner?navn=`
   (`EregService.finnOrganisasjonerForNavn`). Kaller Ereg
   `GET /v2/organisasjon/finn` uten `opphoert`. Svaret har feltet `opphoert`
   per treff (`OrganisasjonSammendrag.opphoert`), men vi ser ikke på det.
2. **Oppslag på orgnr**, `GET /api/ereg/organisasjoner/{orgnr}`
   (`EregService.finnOrganisasjonForOrgnr`). Frontend bruker det når
   søkeordet er ni siffer (`useEkspertVirksomhetSok`). Gir treff uansett status.
3. **PATCH av utkastet** (`ekspertVirksomhet` i `soknad/Api.kt`, via
   `EregService.hentVirksomhetsnavn`). Slår opp navnet og lagrer orgnr uten å
   sjekke status.

Ereg `GET /v2/organisasjon/finn` tar `opphoert=false`. Andre team i Nav bruker
den (`arbeid-og-inntekt`, `pam-ad-api`, `institusjon`), og den står i
`ereg-services/.httprequests/organisasjon-v2.http`. I `ereg-services` blir
`opphoert=false` til `aktiv = 'true'` (`OrganisasjonControllerV2.finnOrganisasjonsammendrag`
og `EregAvansertSokV2Repository`). En organisasjon er aktiv når den ikke har
opphørsdato, uansett hvilken dato (`database/eregAvansertSok.sql`:
`CASE WHEN det.opphoersdato IS NOT NULL THEN 'false' ELSE 'true' END`).

`GET /v2/organisasjon/{orgnr}` tar bare `inkluderHistorikk` og
`inkluderHierarki`, og har ikke noe filter for opphør. Opphørsdatoen står i
svaret som `organisasjonDetaljer.opphoersdato`, som allerede er modellert i
`EregClient.kt`.

## Beslutninger

| Kilde | Innhold |
|-------|---------|
| Kort 780, beskrivelse | Bare aktive virksomheter skal kunne velges som eksperter. Opphørte virksomheter skal filtreres bort. |
| Anders, 2026-12-21 | Utkast som allerede har en opphørt virksomhet som ekspert, får være. Ingen ny sjekk ved innsending. |
| Anders, 2026-12-21 | Opphørte virksomheter skal ikke vises i nedtrekkslisten i det hele tatt. Frontend får ingen egen feiltekst for opphørt virksomhet. |
| Anders, 2026-12-21 | Vi følger regelen i Ereg, både i søket og ved oppslag på orgnr: en virksomhet er opphørt når den har `opphoersdato`. Dette erstatter den tidligere beslutningen om at en dato fram i tid regnes som aktiv. |

Kortet har ingen kommentarer, sjekklister eller vedlegg.

## Avgrensning

- Søknader som allerede er sendt inn, endres ikke.
- Utkast som allerede har en opphørt virksomhet som ekspert, endres ikke. PATCH
  sjekker bare når orgnr endres, og innsendingen kopierer fra utkastet uten nytt
  oppslag i Ereg, som i dag.
- Frontend endres ikke. Opphørte virksomheter vises ikke i nedtrekkslisten,
  fordi backend ikke returnerer dem.
- Arbeidsgivers egen virksomhet (steg 1) endres ikke. Den kommer fra
  Altinn-tilgangene, ikke fra Ereg-søket.
- Saksbehandlingsløsningen endres ikke.

## Tilnærming

### 1. Definisjon av opphørt

Samme regel som i Ereg. Ny egenskap i `EregService` (privat, eller på
`OrganisasjonResponse`):

```kotlin
val OrganisasjonResponse.erOpphoert: Boolean
    get() = !organisasjonDetaljer?.opphoersdato.isNullOrBlank()
```

Datoen tolkes ikke. Er den satt, er organisasjonen opphørt, også når datoen er
fram i tid. `virksomhetDetaljer.nedleggelsesdato` brukes ikke, fordi Ereg ikke
bruker den i filteret.

### 2. Søk på navn

`EregClient.finnOrganisasjon` sender `opphoert=false` til Ereg. Vi filtrerer
ikke treffene selv.

### 3. Oppslag på orgnr

`EregService.finnOrganisasjonForOrgnr` gir tom liste når organisasjonen er
opphørt. Nedtrekkslisten viser da ingen treff, som når orgnr ikke finnes.

### 4. PATCH av utkastet

`EregService.hentVirksomhetsnavn` byttes med en funksjon som skiller utfallene:

```kotlin
sealed interface EkspertOppslag {
    data class Aktiv(val navn: String) : EkspertOppslag
    data object Opphoert : EkspertOppslag
    data object FinnesIkke : EkspertOppslag
}
```

`ekspertVirksomhet` i `soknad/Api.kt` gir `UgyldigInputException("ekspert.virksomhetOrgnr", "har opphørt")`
for `Opphoert`. Feltet er det samme som for «finnes ikke i Enhetsregisteret».
Ereg-feil gir 503 som før.

Sjekken er et vern i backend. Siden opphørte virksomheter ikke vises i
nedtrekkslisten, skjer dette bare om noen sender orgnr direkte, eller om
virksomheten opphører mellom søket og lagringen. Frontend viser da dagens
feiltekst for feltet. Det er ingen egen tekst for opphørt virksomhet.

Sjekken gjøres bare når orgnr er endret (`EkspertVirksomhet.Ny`), som i dag.

### 5. Lokal kjøring

`LocalApplication` sin Ereg-mock respekterer `opphoert=false` og har minst én
opphørt virksomhet.

## Berørte filer

| Fil | Endring |
|-----|---------|
| `backend/.../ereg/EregClient.kt` | `opphoert=false` i `finnOrganisasjon` |
| `backend/.../ereg/EregService.kt` | `erOpphoert`, filtrering i søk og orgnr-oppslag, nytt oppslag for PATCH |
| `backend/.../soknad/Api.kt` | `ekspertVirksomhet` avviser opphørt virksomhet |
| `backend/src/test/.../ereg/EregClientTest.kt` | `opphoert=false` sendes |
| `backend/src/test/.../ereg/EregServiceTest.kt` | Opphørt når `opphoersdato` er satt, også fram i tid. Aktiv uten `opphoersdato`. |
| `backend/src/test/.../ereg/EregApiTest.kt` | Opphørte treff vises ikke i søk og orgnr-oppslag |
| `backend/src/test/.../soknad/EkspertVirksomhetPatchTest.kt` | PATCH med opphørt virksomhet gir 400 på `ekspert.virksomhetOrgnr` |
| `backend/src/test/.../LocalApplication.kt` | Opphørt virksomhet i mocken |

## Kanttilfeller og feilmodus

- **Underenhet lagt ned, juridisk enhet aktiv.** Det er tilfellet på kortet
  (974627213). Vi antar at Ereg setter `opphoersdato` på underenheten når den
  legges ned. Det sjekkes i dev før kortet er ferdig. Mangler datoen, filtrerer
  heller ikke Ereg bort underenheten i søket, og vi må ta opp saken på nytt.
- **Juridisk enhet opphørt, underenheten har ingen dato.** Vi slår ikke opp
  enheten over, og det gjør heller ikke Ereg i søket.
- **Opphørsdato fram i tid.** Virksomheten regnes som opphørt med en gang, som
  i Ereg.
- **Søkeindeksen i Ereg henger etter.** Søket bruker et materialisert view. En
  virksomhet som nettopp har opphørt, kan vises i søket, men stoppes ved PATCH.
- **Ereg nede ved PATCH.** 503 som i dag. Utkastet lagres ikke.
- **Ereg nede ved søk.** Tom liste som i dag.
- **Utkast med opphørt ekspert fra før.** Kan sendes inn som i dag.

## Åpne spørsmål

Ingen.

## Ferdig når

- [ ] Søk på navn sender `opphoert=false` og viser ikke opphørte virksomheter
- [ ] Oppslag på orgnr gir ingen treff for en opphørt virksomhet
- [ ] Søk og orgnr-oppslag bruker samme regel som Ereg: `opphoersdato` satt betyr opphørt
- [ ] Det er sjekket i dev at 974627213 ikke vises i søket og ikke gir treff på orgnr
- [ ] PATCH med opphørt virksomhet gir 400 på `ekspert.virksomhetOrgnr`, og utkastet endres ikke
- [ ] Lokal mock i backend har en opphørt virksomhet
- [ ] Backend-testene er grønne
