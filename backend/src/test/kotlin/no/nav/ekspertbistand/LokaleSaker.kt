package no.nav.ekspertbistand

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import no.nav.ekspertbistand.arena.EKSPERTBISTAND_TILTAKSKODE
import no.nav.ekspertbistand.arena.TilsagnData
import no.nav.ekspertbistand.arena.TiltaksgjennomforingEndret
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.domain.VedtakDomain
import no.nav.ekspertbistand.event.domain.tilDomain
import no.nav.ekspertbistand.event.domain.tilRefusjonsvedtaksbrevDomain
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.TestDatabase
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.refusjon.Refusjonsutfall
import no.nav.ekspertbistand.refusjon.RefusjonsfilInput
import no.nav.ekspertbistand.refusjon.registrerRefusjonskrav
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.InnvilgetTilsagn
import no.nav.ekspertbistand.saksbehandling.VedtaksbrevData
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.Vilkar
import no.nav.ekspertbistand.saksbehandling.VilkarsvurderingRequest
import no.nav.ekspertbistand.saksbehandling.Virksomhetstype
import no.nav.ekspertbistand.saksbehandling.hentSakIdForSoknad
import no.nav.ekspertbistand.saksbehandling.hentSaksnummer
import no.nav.ekspertbistand.saksbehandling.refusjonsvurderingsbrevData
import no.nav.ekspertbistand.saksbehandling.saksstatus
import no.nav.ekspertbistand.soknad.DTO
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.soknad.encodeStringList
import no.nav.ekspertbistand.soknad.findSoknadById
import no.nav.ekspertbistand.soknad.findSoknadDomainV1ById
import no.nav.ekspertbistand.soknad.findSoknadDomainV2ById
import no.nav.ekspertbistand.soknad.tilSoknadDomainV1
import no.nav.ekspertbistand.mocks.enkelPdf
import no.nav.ekspertbistand.vedlegg.registrerSluttrapport
import org.jetbrains.exposed.v1.datetime.CurrentDate
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Fiktive virksomheter for lokal kjøring. Altinn-, Ereg-, Norg-, geografi- og Kontoregister-mockene i [main]
 * slår opp her.
 */
internal data class LokalVirksomhet(
    val orgnr: String,
    val navn: String,
    val adresse: String,
    val postnummer: String,
    val poststed: String,
    val kommunenummer: String,
    val kommunenavn: String,
    /** Sektorkoden til juridisk enhet over virksomheten. */
    val sektorkode: String,
    val enhet: LokalEnhet = LokalEnhet.OSLO,
    val harKontonummer: Boolean = true,
) {
    val kontonummer get() = if (harKontonummer) "1234${orgnr.drop(2)}" else null
}

internal enum class LokalEnhet(val nummer: String, val navn: String) {
    OSLO("0391", "Nav arbeidslivssenter Oslo"),
    VESTLAND("1291", "Nav arbeidslivssenter Vestland"),
    TROMS_OG_FINNMARK("1991", "Nav arbeidslivssenter Troms og Finnmark"),
    VIKAFOSSEN("2103", "Nav Vikafossen"),
}

/** Beskyttelse på deltakeren. PDL- og Tilgangsmaskin-mockene i [main] slår opp her på fnr. */
internal enum class LokalBeskyttelse(val gradering: String?, val avvisningskode: String, val begrunnelse: String) {
    STRENGT_FORTROLIG(
        "STRENGT_FORTROLIG",
        "AVVIST_STRENGT_FORTROLIG_ADRESSE",
        "Du har ikke tilgang til brukere med strengt fortrolig adresse",
    ),
    FORTROLIG("FORTROLIG", "AVVIST_FORTROLIG_ADRESSE", "Du har ikke tilgang til brukere med fortrolig adresse"),
    SKJERMET(null, "AVVIST_SKJERMING", "Du har ikke tilgang til Nav-ansatte og andre skjermede brukere"),
}

internal val lokaleVirksomheter = listOf(
    LokalVirksomhet(
        "123456780",
        "Eksempel Bedrift AS Avd. Oslo",
        "Testveien 1",
        "0557",
        "Oslo",
        "0301",
        "Oslo",
        "2100",
    ),
    LokalVirksomhet(
        "310000001",
        "Bryggen Bølgeblikk AS",
        "Bryggen 1",
        "5003",
        "Bergen",
        "4601",
        "Bergen",
        "2100",
        LokalEnhet.VESTLAND
    ),
    LokalVirksomhet("310000002", "Nidaros Nagleverk AS", "Munkegata 2", "7011", "Trondheim", "5001", "Trondheim", "2100"),
    LokalVirksomhet("310000003", "Stavanger Sveis AS", "Kirkegata 3", "4006", "Stavanger", "1103", "Stavanger", "2100"),
    LokalVirksomhet(
        "310000004",
        "Ishavsbyen Isolasjon AS",
        "Storgata 4",
        "9008",
        "Tromsø",
        "5501",
        "Tromsø",
        "2100",
        LokalEnhet.TROMS_OG_FINNMARK
    ),
    LokalVirksomhet("310000005", "Lillestrøm Lager AS", "Torget 5", "2000", "Lillestrøm", "3205", "Lillestrøm", "1520"),
    LokalVirksomhet("310000006", "Sandvika Snekkeri AS", "Rådhustorget 6", "1338", "Sandvika", "3201", "Bærum", "2100"),
    LokalVirksomhet(
        "310000007",
        "Sørlandet Seilmakeri AS",
        "Markens gate 7",
        "4611",
        "Kristiansand",
        "4204",
        "Kristiansand",
        "2100",
    ),
    LokalVirksomhet(
        "310000008",
        "Nav Lokalkontor Drammen",
        "Bragernes torg 8",
        "3017",
        "Drammen",
        "3301",
        "Drammen",
        "6100",
    ),
    LokalVirksomhet(
        "310000009",
        "Hamar Hovleri AS",
        "Strandgata 9",
        "2317",
        "Hamar",
        "3403",
        "Hamar",
        "2100",
        harKontonummer = false,
    ),
)

internal fun lokalVirksomhet(orgnr: String) =
    lokaleVirksomheter.find { it.orgnr == orgnr } ?: lokaleVirksomheter.first()

/**
 * Virksomhet som har opphørt i Ereg. Bare Ereg-mocken i [main] kjenner den, så den kan prøves som ekspert: søket
 * med `opphoert=false` gir den ikke, og oppslag på orgnr gir opphørsdato.
 */
internal val lokalOpphoertVirksomhet = LokalVirksomhet(
    "310000010",
    "Nedlagt Naustbyggeri AS",
    "Bryggekanten 10",
    "6003",
    "Ålesund",
    "1508",
    "Ålesund",
    "2100",
)
internal const val LOKAL_OPPHOERSDATO = "2010-06-30"

/** Orgnr til juridisk enhet over virksomheten i Ereg-mocken. */
internal val LokalVirksomhet.juridiskEnhetOrgnr get() = "9${orgnr.drop(1)}"

internal fun lokalVirksomhetForJuridiskEnhet(orgnr: String) =
    lokaleVirksomheter.find { it.juridiskEnhetOrgnr == orgnr }

/**
 * Feltene Ereg gir med `inkluderHierarki=true`. Statlige virksomheter ligger under to organisasjonsledd, som
 * Nav-kontor i Ereg, andre rett under juridisk enhet.
 */
internal fun LokalVirksomhet.eregHierarkiJson(): String {
    val juridiskEnhet = """"inngaarIJuridiskEnheter": [{ "organisasjonsnummer": "$juridiskEnhetOrgnr" }]"""
    if (Virksomhetstype.fraSektorkode(sektorkode) != Virksomhetstype.STATLIG) return juridiskEnhet
    return """
        "bestaarAvOrganisasjonsledd": [{
          "organisasjonsledd": {
            "organisasjonsnummer": "8${orgnr.drop(1)}",
            "type": "Organisasjonsledd",
            "organisasjonsleddOver": [{
              "organisasjonsledd": {
                "organisasjonsnummer": "7${orgnr.drop(1)}",
                "type": "Organisasjonsledd",
                $juridiskEnhet
              }
            }]
          }
        }]
    """.trimIndent()
}

internal fun lokalEnhetForKommune(kommunenummer: String?) =
    lokaleVirksomheter.find { it.kommunenummer == kommunenummer }?.enhet ?: LokalEnhet.OSLO

private enum class Beslutning { GODKJENN, RETURNER }

/** Hendelser fra Arena som [behandleLokaleSaker] publiserer slik Arena-konsumentene gjør. */
private enum class ArenaHendelse { AVLYST, TILSKUDDSBREV }

/**
 * Hvor langt refusjonskravet drives etter innsending. Begge bekrefter sluttrapporten og sender kravet til
 * beslutter. [GODKJENT] tildeler også beslutter og godkjenner kravet. Se `specifications/godkjenn_refusjonskrav.md`.
 */
private enum class LokalRefusjon { TIL_BESLUTNING, GODKJENT }

/**
 * Søknad som drives fram med de samme eventene som saksbehandlingen publiserer. Uten [saksbehandler] blir
 * saken stående ledig, uten [forslag] under behandling, og uten [beslutning] til beslutning. [arena] publiseres
 * etter behandlingen.
 */
private data class LokalSak(
    val soknadId: UUID,
    val virksomhet: LokalVirksomhet,
    val ansattNavn: String,
    val ansattFnr: String,
    val estimertKostnad: Int,
    val saksbehandler: LokalAnsatt? = null,
    val forslag: ForelopigUtfall? = null,
    val beslutter: LokalAnsatt? = null,
    val beslutning: Beslutning? = null,
    val beskyttelse: LokalBeskyttelse? = null,
    val arena: ArenaHendelse? = null,
    val medInnsendinger: Boolean = false,
    val refusjon: LokalRefusjon? = null,
)

private val ola = lokaleAnsatte.single { it.navIdent == "A123456" }
private val kari = lokaleAnsatte.single { it.navIdent == "B654321" }
private val per = lokaleAnsatte.single { it.navIdent == "P123456" }

private val lokaleSaker = listOf(
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000001"),
        virksomhet = lokaleVirksomheter[1],
        ansattNavn = "Bjørg Bølge",
        ansattFnr = "01019012301",
        estimertKostnad = 18000,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000002"),
        virksomhet = lokaleVirksomheter[2],
        ansattNavn = "Nils Nagle",
        ansattFnr = "01019012302",
        estimertKostnad = 22000,
        saksbehandler = per,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000003"),
        virksomhet = lokaleVirksomheter[3],
        ansattNavn = "Siri Sveis",
        ansattFnr = "01019012303",
        estimertKostnad = 15000,
        saksbehandler = kari,
        forslag = ForelopigUtfall.INNVILGE,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000004"),
        virksomhet = lokaleVirksomheter[4],
        ansattNavn = "Isak Isolasjon",
        ansattFnr = "01019012304",
        estimertKostnad = 30000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.AVSLAA,
        beslutter = kari,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000005"),
        virksomhet = lokaleVirksomheter[5],
        ansattNavn = "Live Lager",
        ansattFnr = "01019012305",
        estimertKostnad = 12000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = kari,
        beslutning = Beslutning.GODKJENN,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000006"),
        virksomhet = lokaleVirksomheter[6],
        ansattNavn = "Snorre Snekker",
        ansattFnr = "01019012306",
        estimertKostnad = 40000,
        saksbehandler = kari,
        forslag = ForelopigUtfall.AVSLAA,
        beslutter = ola,
        beslutning = Beslutning.GODKJENN,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000007"),
        virksomhet = lokaleVirksomheter[2],
        ansattNavn = "Trine Tre",
        ansattFnr = "01019012307",
        estimertKostnad = 16000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = kari,
        beslutning = Beslutning.RETURNER,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000008"),
        virksomhet = lokaleVirksomheter[0],
        ansattNavn = "Oskar Oslo",
        ansattFnr = "01019012308",
        estimertKostnad = 9000,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000009"),
        virksomhet = lokaleVirksomheter[3],
        ansattNavn = "Stine Strengt",
        ansattFnr = "01019012309",
        estimertKostnad = 14000,
        beskyttelse = LokalBeskyttelse.STRENGT_FORTROLIG,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000010"),
        virksomhet = lokaleVirksomheter[7],
        ansattNavn = "Frode Fortrolig",
        ansattFnr = "01019012310",
        estimertKostnad = 19000,
        saksbehandler = kari,
        beskyttelse = LokalBeskyttelse.FORTROLIG,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000011"),
        virksomhet = lokaleVirksomheter[8],
        ansattNavn = "Sigrid Skjermet",
        ansattFnr = "01019012311",
        estimertKostnad = 11000,
        beskyttelse = LokalBeskyttelse.SKJERMET,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000012"),
        virksomhet = lokaleVirksomheter[9],
        ansattNavn = "Hanne Hovel",
        ansattFnr = "01019012312",
        estimertKostnad = 20000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = kari,
        beslutning = Beslutning.GODKJENN,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000013"),
        virksomhet = lokaleVirksomheter[0],
        ansattNavn = "Tor Tilskudd",
        ansattFnr = "01019012313",
        estimertKostnad = 24000,
        saksbehandler = kari,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = ola,
        beslutning = Beslutning.GODKJENN,
        arena = ArenaHendelse.TILSKUDDSBREV,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000014"),
        virksomhet = lokaleVirksomheter[1],
        ansattNavn = "Anne Avlyst",
        ansattFnr = "01019012314",
        estimertKostnad = 13000,
        arena = ArenaHendelse.AVLYST,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000015"),
        virksomhet = lokaleVirksomheter[6],
        ansattNavn = "Knut Kvalitet",
        ansattFnr = "01019012315",
        estimertKostnad = 21000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = kari,
        beslutning = Beslutning.GODKJENN,
        medInnsendinger = true,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000016"),
        virksomhet = lokaleVirksomheter[0],
        ansattNavn = "Rune Redusert",
        ansattFnr = "01019012316",
        estimertKostnad = 28000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE_REDUSERT,
        beslutter = kari,
        beslutning = Beslutning.GODKJENN,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000017"),
        virksomhet = lokaleVirksomheter[6],
        ansattNavn = "Torill Tilbeslutning",
        ansattFnr = "01019012317",
        estimertKostnad = 18000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = kari,
        beslutning = Beslutning.GODKJENN,
        medInnsendinger = true,
        refusjon = LokalRefusjon.TIL_BESLUTNING,
    ),
    LokalSak(
        soknadId = UUID.fromString("a1000000-0000-4000-8000-000000000018"),
        virksomhet = lokaleVirksomheter[0],
        ansattNavn = "Gunnar Godkjent",
        ansattFnr = "01019012318",
        estimertKostnad = 24000,
        saksbehandler = ola,
        forslag = ForelopigUtfall.INNVILGE,
        beslutter = kari,
        beslutning = Beslutning.GODKJENN,
        medInnsendinger = true,
        refusjon = LokalRefusjon.GODKJENT,
    ),
)

internal fun lokalBeskyttelse(fnr: String?) = lokaleSaker.find { it.ansattFnr == fnr }?.beskyttelse

internal fun lagreLokaleSoknader(database: Database) {
    transaction(database) {
        lokaleSaker.forEach { sak ->
            SoknadTable.insertReturning {
                it[id] = sak.soknadId
                it[virksomhetsnummer] = sak.virksomhet.orgnr
                it[virksomhetsnavn] = sak.virksomhet.navn
                it[beliggenhetsadresse] = with(sak.virksomhet) { "$adresse, $postnummer $poststed" }
                it[opprettetAv] = "42"

                it[kontaktpersonNavn] = "Kontaktperson NN"
                it[kontaktpersonEpost] = "kontaktperson@bedrift.no"
                it[kontaktpersonTelefon] = "415199999"
                it[ansattFnr] = sak.ansattFnr
                it[ansattNavn] = sak.ansattNavn
                it[ekspertNavn] = "Ekspert NN"
                it[ekspertVirksomhet] = "ErgoConsult AS"
                it[ekspertKompetanse] = "Ergoterapeut, autorisasjon HPR 1337"
                it[ekspertGodkjentUtdanningEllerAutorisasjon] = encodeStringList(listOf("Ergoterapeut, autorisasjon HPR 1337"))
                it[ekspertRelevantKompetanse] = encodeStringList(listOf("Arbeidsplassvurdering", "Ergonomi"))
                it[behovForBistand] = "Arbeidsplassvurdering og ergonomisk veiledning"
                it[behovForBistandBegrunnelse] = "Langvarig skulderplage med 50% sykefravær"
                it[behovForBistandEstimertKostnad] = sak.estimertKostnad.toString()
                it[behovForBistandTimer] = "16"
                it[behovForBistandTilrettelegging] = "Høydejustert bord testet, noe bedring"
                it[behovForBistandStartdato] = CurrentDate

                it[navKontaktPerson] = "Navkontaktperson NN"
                it[status] = "innsendt"
            }.single().tilSoknadDomainV1().also {
                publishEventQueue(EventData.SoknadInnsendt(it))
            }
        }
    }
}

/**
 * Venter til saken er opprettet av eventkjeden fra [lagreLokaleSoknader], og publiserer så eventene som
 * fører den fram. Køen behandles i rekkefølge, så eventene for én sak kan publiseres samlet.
 */
@OptIn(ExperimentalTime::class)
internal fun CoroutineScope.behandleLokaleSaker(database: Database) = launch {
    val log = logger()
    lokaleSaker.filter { it.saksbehandler != null || it.arena != null }.forEach { sak ->
        val sakId = withTimeoutOrNull(60.seconds) {
            var sakId: UUID? = null
            while (sakId == null) {
                sakId = transaction(database) { hentSakIdForSoknad(sak.soknadId) }
                if (sakId == null) delay(200)
            }
            sakId
        }
        if (sakId == null) {
            log.warn("Fant ikke sak for lokal søknad {}, behandles ikke", sak.soknadId)
            return@forEach
        }
        transaction(database) {
            behandlingseventer(sak, sakId.toString()).forEach { publishEventQueue(it) }
            arenaeventer(sak).forEach { publishEventQueue(it) }
            if (sak.medInnsendinger) {
                lagreLokaleInnsendinger(
                    sak = sak,
                    sakId = sakId,
                    belopKroner = sak.estimertKostnad,
                    innvilgetBelopKroner = sak.estimertKostnad,
                )
            }
        }
    }
}

/**
 * Som en ekte innsending: bruker de samme transaksjonshjelperne som API-et, slik at lokale data også får
 * hendelser og sakslogg.
 */
@OptIn(ExperimentalTime::class)
private fun JdbcTransaction.lagreLokaleInnsendinger(
    sak: LokalSak,
    sakId: UUID,
    belopKroner: Int,
    innvilgetBelopKroner: Int,
) {
    val soknadId = sak.soknadId
    val soknad = checkNotNull(findSoknadById(soknadId, filterForArbeidsgiver = false)) {
        "Fant ikke søknad for lokal innsending"
    }
    val innsendtAv = checkNotNull(soknad.opprettetAv) { "Søknaden mangler opprettetAv" }
    val virksomhetsnummer = soknad.virksomhet.virksomhetsnummer

    val refusjonskravId = registrerRefusjonskrav(
        sakId = sakId,
        soknadId = soknadId,
        virksomhetsnummer = virksomhetsnummer,
        innsendtAv = innsendtAv,
        belopKroner = belopKroner,
        innvilgetBelopKroner = innvilgetBelopKroner,
        filer = listOf(
            RefusjonsfilInput(
                filnavn = "kvittering-ekspert.pdf",
                innhold = enkelPdf("Lokalt testvedlegg: kvittering-ekspert.pdf"),
            )
        ),
    )

    val sluttrapportId = registrerSluttrapport(
        sakId = sakId,
        soknadId = soknadId,
        virksomhetsnummer = virksomhetsnummer,
        innsendtAv = innsendtAv,
        filnavn = "sluttrapport.pdf",
        innhold = enkelPdf("Lokalt testvedlegg: sluttrapport.pdf"),
    )

    refusjonsbeslutningseventer(sak, soknad, sakId.toString(), refusjonskravId.toString(), sluttrapportId.toString(), belopKroner)
        .forEach { publishEventQueue(it) }
}

/** Driver refusjonskravet fram til [LokalSak.refusjon] med de samme eventene som API-ene publiserer. */
@OptIn(ExperimentalTime::class)
private fun refusjonsbeslutningseventer(
    sak: LokalSak,
    soknad: DTO.Soknad,
    sakId: String,
    refusjonskravId: String,
    sluttrapportId: String,
    belopKroner: Int,
): List<EventData> {
    val refusjon = sak.refusjon ?: return emptyList()
    val saksbehandler = checkNotNull(sak.saksbehandler) { "Lokal refusjon krever saksbehandler" }
    val beslutter = checkNotNull(sak.beslutter) { "Lokal refusjon krever beslutter" }
    val soknadId = sak.soknadId.toString()
    var tidspunkt: Instant = Clock.System.now() + 1.seconds
    fun neste() = tidspunkt.also { tidspunkt += 1.seconds }

    val eventer = mutableListOf<EventData>(
        EventData.RefusjonskravKontrollert(
            refusjonskravId = refusjonskravId,
            sakId = sakId,
            soknadId = soknadId,
            kontrollertAvIdent = saksbehandler.navIdent,
            kontrollertAvNavn = saksbehandler.navn,
            tidspunkt = neste(),
        ),
        EventData.SluttrapportBekreftet(
            sluttrapportId = sluttrapportId,
            sakId = sakId,
            soknadId = soknadId,
            vurdertAvIdent = saksbehandler.navIdent,
            vurdertAvNavn = saksbehandler.navn,
            tidspunkt = neste(),
        ),
        EventData.RefusjonskravSendtTilBeslutter(
            refusjonskravId = refusjonskravId,
            sakId = sakId,
            soknadId = soknadId,
            utfall = RefusjonsutfallDomain.GODKJENN,
            kravBelop = belopKroner,
            godkjentBelop = belopKroner,
            innvilgetBelop = belopKroner,
            begrunnelseArbeidsgiver = null,
            innstiltAvIdent = saksbehandler.navIdent,
            innstiltAvNavn = saksbehandler.navn,
            tidspunkt = neste(),
        ),
    )
    when (refusjon) {
        LokalRefusjon.TIL_BESLUTNING -> Unit
        LokalRefusjon.GODKJENT -> {
            eventer += EventData.RefusjonskravTildeltBeslutter(
                refusjonskravId = refusjonskravId,
                sakId = sakId,
                soknadId = soknadId,
                beslutterIdent = beslutter.navIdent,
                beslutterNavn = beslutter.navn,
                tidspunkt = neste(),
            )
            val fattet = neste()
            // Vedtaket på søknaden er ikke lagret ennå, så brevet bygges fra de samme verdiene som behandlingseventene.
            val idag = Clock.System.todayIn(TimeZone.currentSystemDefault())
            val tilsagn = InnvilgetTilsagn(
                tiltaksperiodeFra = idag,
                tiltaksperiodeTil = LocalDate(idag.year, 12, 31),
                innvilgetBelopKroner = when (sak.forslag) {
                    ForelopigUtfall.INNVILGE_REDUSERT -> sak.estimertKostnad / 2
                    else -> sak.estimertKostnad
                },
                fattetTidspunkt = fattet,
            )
            val brev = refusjonsvurderingsbrevData(
                saksnummer = hentSaksnummer(UUID.fromString(sakId)),
                deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
                arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                    navn = soknad.virksomhet.virksomhetsnavn,
                    orgnr = soknad.virksomhet.virksomhetsnummer,
                ),
                ekspert = VedtaksbrevData.Ekspert(navn = soknad.ekspert.navn, virksomhet = soknad.ekspert.virksomhet),
                tilsagn = tilsagn,
                kravBelopKroner = belopKroner,
                godkjentBelopKroner = belopKroner,
                utfall = Refusjonsutfall.GODKJENN,
                begrunnelseArbeidsgiver = null,
                navEnhet = null,
                saksbehandler = saksbehandler.navn,
                dato = idag,
                fattet = true,
            ).tilRefusjonsvedtaksbrevDomain(RefusjonsutfallDomain.GODKJENN)
            eventer += EventData.RefusjonskravGodkjent(
                refusjonskravId = refusjonskravId,
                sakId = sakId,
                soknadId = soknadId,
                forelopigVurderingVersjon = 1,
                godkjentBelop = belopKroner,
                utfall = RefusjonsutfallDomain.GODKJENN,
                fattetAvIdent = beslutter.navIdent,
                fattetAvNavn = beslutter.navn,
                tidspunkt = neste(),
                brev = brev,
                sak = lokalSakDomain(
                    sak = sak,
                    sakId = sakId,
                    status = SakDomain.Status.INNVILGET,
                    vilkarsvurderinger = Vilkar.entries.map { vilkar ->
                        SakDomain.Vilkarsvurdering(
                            vilkar = vilkar.tilDomain(),
                            godkjent = true,
                            notat = null,
                            vurdertAvIdent = saksbehandler.navIdent,
                            vurdertTidspunkt = fattet,
                        )
                    },
                ),
            )
        }
    }
    return eventer
}

private fun arenaeventer(sak: LokalSak): List<EventData> {
    val hendelse = sak.arena ?: return emptyList()
    val soknad = findSoknadDomainV1ById(sak.soknadId, filterForArbeidsgiver = false) ?: return emptyList()
    val lopenummer = sak.soknadId.toString().takeLast(4).toInt()
    return listOf(
        when (hendelse) {
            ArenaHendelse.AVLYST -> EventData.SoknadAvlystIArena(
                soknad = soknad,
                tiltaksgjennomforingEndret = TiltaksgjennomforingEndret(
                    tiltaksgjennomfoeringId = lopenummer,
                    tiltakKode = EKSPERTBISTAND_TILTAKSKODE,
                    tiltakStatusKode = TiltaksgjennomforingEndret.TiltakStatusKode.AVLYST,
                ),
            )

            ArenaHendelse.TILSKUDDSBREV -> EventData.TilskuddsbrevMottatt(
                soknad = soknad,
                tilsagnbrevId = lopenummer,
                tilsagnData = lokalTilsagnData(sak, lopenummer),
            )
        }
    )
}

private fun lokalTilsagnData(sak: LokalSak, lopenummer: Int): TilsagnData {
    val idag = Clock.System.todayIn(TimeZone.currentSystemDefault())
    val virksomhet = sak.virksomhet
    val (fornavn, etternavn) = sak.ansattNavn.split(" ", limit = 2)
    return TilsagnData(
        tilsagnNummer = TilsagnData.TilsagnNummer(aar = idag.year, loepenrSak = lopenummer, loepenrTilsagn = 1),
        tilsagnDato = idag.toString(),
        periode = TilsagnData.Periode(fraDato = idag.toString(), tilDato = LocalDate(idag.year, 12, 31).toString()),
        tiltakKode = EKSPERTBISTAND_TILTAKSKODE,
        tiltakNavn = "Ekspertbistand",
        administrasjonKode = "IND",
        refusjonfristDato = LocalDate(idag.year + 1, 2, 28).toString(),
        tiltakArrangor = TilsagnData.TiltakArrangor(
            arbgiverNavn = virksomhet.navn,
            landKode = "NO",
            postAdresse = virksomhet.adresse,
            postNummer = virksomhet.postnummer,
            postSted = virksomhet.poststed,
            orgNummerMorselskap = 123456789,
            orgNummer = virksomhet.orgnr.toLong(),
            kontoNummer = virksomhet.kontonummer.orEmpty(),
            maalform = "NB",
        ),
        totaltTilskuddbelop = sak.estimertKostnad,
        valutaKode = "NOK",
        tilskuddListe = listOf(
            TilsagnData.Tilskudd(
                tilskuddType = "Ekspertbistand",
                tilskuddBelop = sak.estimertKostnad,
                visTilskuddProsent = false,
                tilskuddProsent = null,
            )
        ),
        deltaker = TilsagnData.Deltaker(fodselsnr = sak.ansattFnr, fornavn = fornavn, etternavn = etternavn),
        antallDeltakere = 1,
        antallTimeverk = 16,
        navEnhet = TilsagnData.NavEnhet(
            navKontor = virksomhet.enhet.nummer,
            navKontorNavn = virksomhet.enhet.navn,
            postAdresse = "Postboks 1",
            postNummer = "0001",
            postSted = "Oslo",
            telefon = "55553333",
            faks = null,
        ),
        beslutter = TilsagnData.Person(fornavn = "Beslutter", etternavn = "NN"),
        saksbehandler = TilsagnData.Person(fornavn = "Saksbehandler", etternavn = "NN"),
    )
}

@OptIn(ExperimentalTime::class)
private fun behandlingseventer(sak: LokalSak, sakId: String): List<EventData> {
    val saksbehandler = sak.saksbehandler ?: return emptyList()
    val soknadId = sak.soknadId.toString()
    // Saken er alt opprettet med Clock.System.now(), så eventene må komme etter for at saksloggen skal stå i rekkefølge.
    var tidspunkt: Instant = Clock.System.now()
    fun neste() = tidspunkt.also { tidspunkt += 1.seconds }

    val eventer = mutableListOf<EventData>(
        EventData.SakTildeltSaksbehandler(sakId, soknadId, saksbehandler.navIdent, saksbehandler.navn, neste()),
    )
    val forslag = sak.forslag ?: return eventer

    val vurderinger = Vilkar.entries.map { vilkar ->
        val godkjent = forslag != ForelopigUtfall.AVSLAA || vilkar != Vilkar.ARBEIDSGIVER_HAR_PROVD_TILRETTELEGGING
        EventData.VilkarsvurderingOppdatert(
            sakId = sakId,
            soknadId = soknadId,
            vurdering = VilkarsvurderingRequest(
                vilkar,
                godkjent,
                if (godkjent) null else "Ingen tilrettelegging er prøvd"
            ),
            vurdertAvIdent = saksbehandler.navIdent,
            tidspunkt = neste(),
        )
    }
    eventer += vurderinger
    val idag = Clock.System.todayIn(TimeZone.currentSystemDefault())
    val innvilget = forslag != ForelopigUtfall.AVSLAA
    val forelopigVedtak = EventData.ForelopigVedtakSendtTilBeslutter(
        sakId = sakId,
        soknadId = soknadId,
        utfall = forslag,
        innvilgetBelop = when (forslag) {
            ForelopigUtfall.INNVILGE -> sak.estimertKostnad
            ForelopigUtfall.INNVILGE_REDUSERT -> sak.estimertKostnad / 2
            ForelopigUtfall.AVSLAA -> null
        },
        tiltaksperiodeFra = idag.takeIf { innvilget },
        tiltaksperiodeTil = LocalDate(idag.year, 12, 31).takeIf { innvilget },
        begrunnelseDeltaker = if (innvilget) "Vilkårene er oppfylt" else "Arbeidsgiver har ikke prøvd tilrettelegging",
        begrunnelseArbeidsgiver = when (forslag) {
            ForelopigUtfall.INNVILGE -> null
            ForelopigUtfall.INNVILGE_REDUSERT -> "Vi dekker halvparten av timene, som er nok til å kartlegge behovet"
            ForelopigUtfall.AVSLAA -> "Prøv tilrettelegging først, og søk på nytt om behovet består"
        },
        innstiltAvIdent = saksbehandler.navIdent,
        tidspunkt = neste(),
        kostnadssted = sak.virksomhet.enhet.nummer.takeIf { innvilget },
    )
    eventer += forelopigVedtak
    val beslutter = sak.beslutter ?: return eventer

    eventer += EventData.SakTildeltBeslutter(sakId, soknadId, beslutter.navIdent, beslutter.navn, neste())
    eventer += when (sak.beslutning ?: return eventer) {
        Beslutning.GODKJENN -> EventData.VedtakFattet(
            sakId = sakId,
            soknadId = soknadId,
            forelopigVedtakVersjon = 1,
            utfall = forslag.saksstatus,
            fattetAvIdent = beslutter.navIdent,
            fattetAvNavn = beslutter.navn,
            tidspunkt = neste(),
            soknad = checkNotNull(findSoknadDomainV2ById(sak.soknadId, filterForArbeidsgiver = false)),
            sak = lokalSakDomain(
                sak = sak,
                sakId = sakId,
                status = SakDomain.Status.TIL_BESLUTNING,
                vilkarsvurderinger = vurderinger.map {
                    SakDomain.Vilkarsvurdering(
                        vilkar = it.vurdering.vilkar.tilDomain(),
                        godkjent = it.vurdering.godkjent,
                        notat = it.vurdering.notat,
                        vurdertAvIdent = it.vurdertAvIdent,
                        vurdertTidspunkt = it.tidspunkt,
                    )
                },
            ),
            vedtak = VedtakDomain(
                versjon = 1,
                utfall = forslag.tilDomain(),
                innvilgetBelop = forelopigVedtak.innvilgetBelop,
                tiltaksperiodeFra = forelopigVedtak.tiltaksperiodeFra,
                tiltaksperiodeTil = forelopigVedtak.tiltaksperiodeTil,
                begrunnelseDeltaker = forelopigVedtak.begrunnelseDeltaker,
                begrunnelseArbeidsgiver = forelopigVedtak.begrunnelseArbeidsgiver,
                innstiltAvIdent = forelopigVedtak.innstiltAvIdent,
                sendtTidspunkt = forelopigVedtak.tidspunkt,
                kostnadssted = forelopigVedtak.kostnadssted,
            ),
        )

        Beslutning.RETURNER -> EventData.ForelopigVedtakReturnert(
            sakId = sakId,
            soknadId = soknadId,
            forelopigVedtakVersjon = 1,
            aarsaker = setOf(ReturArsak.FEIL_FAKTA),
            forklaring = "Tiltaksperioden stemmer ikke med søknaden",
            returnertAvIdent = beslutter.navIdent,
            returnertAvNavn = beslutter.navn,
            tidspunkt = neste(),
        )
    }
    return eventer
}

/** Saken slik API-et leser den med `hentSakDomain`. Enhetsnavnet er det beslutter har i tokenet. */
@OptIn(ExperimentalTime::class)
private fun lokalSakDomain(
    sak: LokalSak,
    sakId: String,
    status: SakDomain.Status,
    vilkarsvurderinger: List<SakDomain.Vilkarsvurdering>,
): SakDomain {
    val saksbehandler = checkNotNull(sak.saksbehandler)
    val beslutter = checkNotNull(sak.beslutter)
    return SakDomain(
        sakId = sakId,
        saksnummer = hentSaksnummer(UUID.fromString(sakId)),
        status = status,
        kildeTilBehandling = SakDomain.KildeTilBehandling.EKSPERTBISTAND,
        behandlendeEnhet = sak.virksomhet.enhet.nummer,
        behandlendeEnhetNavn = sak.virksomhet.enhet.navn,
        saksbehandlerIdent = saksbehandler.navIdent,
        saksbehandlerNavn = saksbehandler.navn,
        beslutterIdent = beslutter.navIdent,
        beslutterNavn = beslutter.navn,
        adressebeskyttelse = when (sak.beskyttelse) {
            LokalBeskyttelse.FORTROLIG -> SakDomain.Adressebeskyttelse.FORTROLIG
            LokalBeskyttelse.STRENGT_FORTROLIG -> SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG
            LokalBeskyttelse.SKJERMET, null -> null
        },
        skjermet = sak.beskyttelse == LokalBeskyttelse.SKJERMET,
        vilkarsvurderinger = vilkarsvurderinger,
    )
}
