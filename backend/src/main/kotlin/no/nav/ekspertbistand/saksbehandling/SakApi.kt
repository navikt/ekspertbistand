package no.nav.ekspertbistand.saksbehandling

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.AZURE_AD_PROVIDER
import no.nav.ekspertbistand.infrastruktur.AzureAdPrincipal
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.norg.BehandlendeEnhetService
import no.nav.ekspertbistand.norg.BehandlendeEnhetUtleder
import no.nav.ekspertbistand.norg.KommunenavnCache
import no.nav.ekspertbistand.saksbehandling.SakTilgangsgrunnlag.Companion.tilTilgangsgrunnlag
import no.nav.ekspertbistand.soknad.DTO
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.soknad.tilSoknadDTO
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.util.*
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * GET /api/saksbehandling/v1/saker => saker på saksbehandlers enheter (uten fnr)
 * GET /api/saksbehandling/v1/saker/{sakId} => én sak med søknaden og personopplysninger
 * POST /api/saksbehandling/v1/saker/{sakId}/tildeling => innlogget tildeler seg saken (202)
 * DELETE /api/saksbehandling/v1/saker/{sakId}/tildeling => innlogget frigjør saken (202)
 * POST /api/saksbehandling/v1/saker/{sakId}/tildeling/beslutter => innlogget tildeler seg saken som beslutter (202)
 *
 * Krever rolle [Role.SAKSBEHANDLER] eller [Role.BESLUTTER], og at saken har en behandlende enhet
 * som saksbehandler har tilgang til (fra entra-proxy). Saker uten enhet er ikke synlige for noen.
 * Enkeltoppslag sjekkes i tillegg mot Tilgangsmaskinen og sporingslogges til ArcSight når saken
 * vises. Tilgangsmaskinen sjekker kun kjerneregler: geografisk tilgang styres av sakens
 * behandlende enhet, ikke av den ansattes geografiske tilknytning.
 * Alle eksterne tilgangssjekker på enkeltoppslag er fail-closed (503).
 * Listen sjekkes i bulk mot Tilgangsmaskinen. Rader uten tilgang mangler deltaker og arbeidsgiver.
 * Feiler sjekken, mangler alle rader dem, og svaret har `tilgangssjekkFeilet`.
 * Kommunenavn kommer fra [KommunenavnCache]. Rader uten tilgang mangler også kommune.
 * Enkeltoppslaget foreslår kostnadssted, se [foreslaKostnadssted].
 * Avvisninger sier om grunnen er skjerming, fortrolig eller strengt fortrolig adresse (K255.1). Kode 6 logges
 * med feil-ID i team logs, se [sjekkTilgangsmaskin] og `specifications/ruting_egne_ansatte_og_kommune.md`.
 * Listen sporingslogges ikke, jf. krav til oppslagslogg på sikkerhet.nav.no.
 *
 * Tildeling krever [Role.SAKSBEHANDLER] og de samme tilgangssjekkene som enkeltoppslaget. Rutene
 * publiserer bare en event. Handlerne gjør endringen, se `specifications/tildel_meg_sak.md`.
 * Tildeling som beslutter krever [Role.BESLUTTER], de samme tilgangssjekkene og at innlogget ikke
 * sendte det foreløpige vedtaket, se `specifications/listevisning.md`.
 */
@OptIn(ExperimentalTime::class)
suspend fun Application.configureSaksbehandlingSakApiV1() {
    val database = dependencies.resolve<Database>()
    val tilgangsmaskinClient = dependencies.resolve<TilgangsmaskinClient>()
    val auditClient = dependencies.resolve<ArcSightAuditClient>()
    val kommunenavnCache = dependencies.resolve<KommunenavnCache>()
    val behandlendeEnhetUtleder = dependencies.resolve<BehandlendeEnhetUtleder>()

    routing {
        authenticate(AZURE_AD_PROVIDER) {
            route("/api/saksbehandling/v1/saker") {
                get {
                    val principal = call.principalMedRolle(Role.SAKSBEHANDLER, Role.BESLUTTER) ?: return@get
                    val enheter = principal.enheter.map { it.enhetnummer }.toSet()

                    val rader = transaction(database) { hentSakerForSaksbehandling(enheter, principal) }
                    val tilganger = if (rader.isEmpty()) {
                        emptyMap()
                    } else {
                        try {
                            tilgangsmaskinClient.deltakerTilganger(principal, rader.map { it.ansattFnr }.distinct())
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            log.error("Tilgangskontroll for sakslisten feilet, skjuler deltaker og arbeidsgiver", e)
                            null
                        }
                    }
                    val kommunenavn = if (rader.any { it.sak.kommunenummer != null }) kommunenavnCache.hent() else emptyMap()
                    call.respond(
                        SakerResponse(
                            saker = rader.map { rad ->
                                val sak = rad.sak.copy(kommunenavn = rad.sak.kommunenummer?.let(kommunenavn::get))
                                when {
                                    tilganger == null -> sak.utenDeltaker(deltakerTilgang = null)
                                    else -> tilganger.getValue(rad.ansattFnr)?.let { sak.utenDeltaker(it) } ?: sak
                                }
                            },
                            tilgangssjekkFeilet = tilganger == null,
                        )
                    )
                }

                get("/{sakId}") {
                    val principal = call.principalMedRolle(Role.SAKSBEHANDLER, Role.BESLUTTER) ?: return@get
                    val sakId = call.sakIdParameter() ?: return@get

                    val sak = transaction(database) { hentSakForSaksbehandling(sakId, principal) }
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))

                    val tilgangsgrunnlag = sak.tilTilgangsgrunnlag()
                    if (!call.sjekkTilgangTilEnhet(principal, tilgangsgrunnlag)) return@get
                    if (!call.sjekkTilgangsmaskin(principal, tilgangsgrunnlag, tilgangsmaskinClient)) return@get

                    auditClient.loggOppslag(
                        navIdent = principal.navIdent,
                        fnr = sak.soknad.ansatt.fnr,
                        tillatt = true,
                        melding = "Saksbehandler har sett sak om ekspertbistand",
                    )
                    call.respond(sak.copy(foreslattKostnadssted = foreslaKostnadssted(sak, behandlendeEnhetUtleder)))
                }

                route("/{sakId}/tildeling") {
                    post {
                        val principal = call.principalMedRolle(Role.SAKSBEHANDLER) ?: return@post
                        val sak = call.hentSakForTildeling(database, tilgangsmaskinClient, principal) ?: return@post

                        val innsendinger = transaction(database) {
                            hentMottatteInnsendinger(listOf(sak.sakId))[sak.sakId] ?: MottatteInnsendinger.INGEN
                        }
                        when (tildelingHindring(sak.status, sak.kildeTilBehandling, innsendinger, sak.saksbehandlerIdent, principal)) {
                            null -> {
                                transaction(database) {
                                    publishEventQueue(
                                        EventData.SakTildeltSaksbehandler(
                                            sakId = sak.sakId.toString(),
                                            soknadId = sak.soknadId.toString(),
                                            saksbehandlerIdent = principal.navIdent,
                                            saksbehandlerNavn = principal.navn,
                                            tidspunkt = Clock.System.now(),
                                        )
                                    )
                                }
                                log.info("Tildeling publisert for sakId={}", sak.sakId)
                                call.respond(HttpStatusCode.Accepted)
                            }

                            TildelingHindring.HAR_SAKEN_ALLEREDE -> {
                                log.info("Tildeling for sakId={}: innlogget har saken allerede", sak.sakId)
                                call.respond(HttpStatusCode.Accepted)
                            }

                            TildelingHindring.UGYLDIG_STATUS -> {
                                log.info("Tildeling for sakId={} avvist: ugyldig status", sak.sakId)
                                call.respond(
                                    HttpStatusCode.Conflict,
                                    mapOf(
                                        "kode" to SAK_UGYLDIG_STATUS,
                                        "message" to "Saken kan ikke tildeles med status ${sak.status}",
                                    ),
                                )
                            }

                            TildelingHindring.MANGLER_ROLLE ->
                                call.respond(HttpStatusCode.Forbidden, mapOf("message" to "krever rolle saksbehandler"))
                        }
                    }

                    delete {
                        val principal = call.principalMedRolle(Role.SAKSBEHANDLER) ?: return@delete
                        val sak = call.hentSakForTildeling(database, tilgangsmaskinClient, principal) ?: return@delete
                        if (!call.sjekkErSaksbehandlerPåSak(principal, sak)) return@delete

                        transaction(database) {
                            publishEventQueue(
                                EventData.SakFrigjort(
                                    sakId = sak.sakId.toString(),
                                    soknadId = sak.soknadId.toString(),
                                    saksbehandlerIdent = principal.navIdent,
                                    tidspunkt = Clock.System.now(),
                                )
                            )
                        }
                        log.info("Frigjøring publisert for sakId={}", sak.sakId)
                        call.respond(HttpStatusCode.Accepted)
                    }

                    post("/beslutter") {
                        val principal = call.principalMedRolle(Role.BESLUTTER) ?: return@post
                        val sak = call.hentSakForTildeling(database, tilgangsmaskinClient, principal) ?: return@post

                        when (beslutterTildelingHindring(sak.status, sak.beslutterIdent, sak.innstiltAvIdent, principal)) {
                            null -> {
                                transaction(database) {
                                    publishEventQueue(
                                        EventData.SakTildeltBeslutter(
                                            sakId = sak.sakId.toString(),
                                            soknadId = sak.soknadId.toString(),
                                            beslutterIdent = principal.navIdent,
                                            beslutterNavn = principal.navn,
                                            tidspunkt = Clock.System.now(),
                                        )
                                    )
                                }
                                log.info("Tildeling av beslutter publisert for sakId={}", sak.sakId)
                                call.respond(HttpStatusCode.Accepted)
                            }

                            BeslutterTildelingHindring.HAR_SAKEN_ALLEREDE -> {
                                log.info("Tildeling av beslutter for sakId={}: innlogget har saken allerede", sak.sakId)
                                call.respond(HttpStatusCode.Accepted)
                            }

                            BeslutterTildelingHindring.UGYLDIG_STATUS -> {
                                log.info("Tildeling av beslutter for sakId={} avvist: ugyldig status", sak.sakId)
                                call.respond(
                                    HttpStatusCode.Conflict,
                                    mapOf(
                                        "kode" to SAK_UGYLDIG_STATUS,
                                        "message" to "Saken kan ikke tildeles beslutter med status ${sak.status}",
                                    ),
                                )
                            }

                            BeslutterTildelingHindring.INHABIL -> {
                                log.info("Tildeling av beslutter for sakId={} avvist: inhabil", sak.sakId)
                                call.respondTilgangAvvist(
                                    kode = BESLUTTER_INHABIL,
                                    begrunnelse = "Du sendte det foreløpige vedtaket og kan ikke være beslutter på saken",
                                )
                            }

                            BeslutterTildelingHindring.MANGLER_ROLLE ->
                                call.respond(HttpStatusCode.Forbidden, mapOf("message" to "krever rolle beslutter"))
                        }
                    }
                }
            }
        }
    }
}

private val log = LoggerFactory.getLogger("SaksbehandlingSakApi")

/**
 * Kostnadsstedet skjemaet for foreløpig vedtak starter med: sakens behandlende enhet. For saker hos
 * [BehandlendeEnhetService.NAV_VIKAFOSSEN] er det enheten saken hadde fått uten adressebeskyttelse, slått opp i
 * Ereg og Norg ved hvert kall. Null når enheten ikke står i [KOSTNADSSTEDER] eller oppslaget feiler.
 * Se `specifications/kostnadssted_forelopig_vedtak.md`.
 */
private suspend fun foreslaKostnadssted(sak: SakDetaljer, utleder: BehandlendeEnhetUtleder): String? {
    val enhet = when (sak.behandlendeEnhet) {
        BehandlendeEnhetService.NAV_VIKAFOSSEN -> try {
            utleder.enhetForVirksomhet(sak.soknad.virksomhet.virksomhetsnummer)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            log.warn("Fant ikke forslag til kostnadssted for sakId={}", sak.sakId, e)
            null
        }

        else -> sak.behandlendeEnhet
    }
    return enhet?.takeIf { finnKostnadssted(it) != null }
}

const val SAK_UGYLDIG_STATUS = "SAK_UGYLDIG_STATUS"

enum class TildelingHindring {
    MANGLER_ROLLE,
    UGYLDIG_STATUS,
    HAR_SAKEN_ALLEREDE,
}

/**
 * Den ene regelen for om innlogget kan tildele seg en sak. Brukes av `POST …/tildeling` og til
 * `kanTildeleMeg` i listen og detaljoppslaget, slik at knappen og API-et svarer likt.
 * Enhetstilgang og Tilgangsmaskinen sjekkes utenfor, fordi listen og oppslaget gjør det ulikt.
 * Saken må vente på en oppgave for saksbehandler. En innvilget sak gjør det bare med et mottatt
 * refusjonskrav eller en mottatt sluttrapport, se `specifications/oversikt_refusjon_sluttrapport.md`.
 * [innsendinger] må komme fra databasen. Retur påvirker ikke rollen, så den sjekkes ikke.
 * Returnerer null når innlogget kan tildele seg saken, ellers første hindring.
 */
fun tildelingHindring(
    status: Saksstatus,
    kilde: KildeTilBehandling,
    innsendinger: MottatteInnsendinger,
    saksbehandlerIdent: String?,
    principal: AzureAdPrincipal,
): TildelingHindring? = when {
    !principal.harRolle(Role.SAKSBEHANDLER) -> TildelingHindring.MANGLER_ROLLE
    oppgaver(status, kilde, harRetur = false, innsendinger).none { it.type.rolle == Role.SAKSBEHANDLER } ->
        TildelingHindring.UGYLDIG_STATUS
    saksbehandlerIdent == principal.navIdent -> TildelingHindring.HAR_SAKEN_ALLEREDE
    else -> null
}

enum class BeslutterTildelingHindring {
    MANGLER_ROLLE,
    UGYLDIG_STATUS,
    INHABIL,
    HAR_SAKEN_ALLEREDE,
}

/**
 * Den ene regelen for om innlogget kan tildele seg en sak som beslutter. Brukes av
 * `POST …/tildeling/beslutter` og til `kanTildeleMegSomBeslutter`, slik at knappen og API-et
 * svarer likt. [innstiltAvIdent] er fra siste foreløpige vedtak. Mangler den, avviser vi
 * (fail-closed). Returnerer null når innlogget kan tildele seg saken, ellers første hindring.
 */
fun beslutterTildelingHindring(
    status: Saksstatus,
    beslutterIdent: String?,
    innstiltAvIdent: String?,
    principal: AzureAdPrincipal,
): BeslutterTildelingHindring? = when {
    !principal.harRolle(Role.BESLUTTER) -> BeslutterTildelingHindring.MANGLER_ROLLE
    status != Saksstatus.TIL_BESLUTNING -> BeslutterTildelingHindring.UGYLDIG_STATUS
    innstiltAvIdent == null || innstiltAvIdent == principal.navIdent -> BeslutterTildelingHindring.INHABIL
    beslutterIdent == principal.navIdent -> BeslutterTildelingHindring.HAR_SAKEN_ALLEREDE
    else -> null
}

/** Samme tilgangssjekker som enkeltoppslaget. Svarer selv og returnerer null ved avslag. */
private suspend fun ApplicationCall.hentSakForTildeling(
    database: Database,
    tilgangsmaskinClient: TilgangsmaskinClient,
    principal: AzureAdPrincipal,
): SakTilgangsgrunnlag? {
    val sakId = sakIdParameter() ?: return null
    val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
    if (sak == null) {
        respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))
        return null
    }
    if (!sjekkTilgangTilEnhet(principal, sak)) return null
    if (!sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return null
    return sak
}

/** En rad i sakslisten. [ansattFnr] brukes til tilgangssjekken og sendes ikke til frontend. */
internal class SakListeRad(val ansattFnr: String, val sak: SakListeElement)

/** Raden slik den vises uten tilgang til deltakeren: uten navn, arbeidsgiver, kommune, virksomhetstype og tildeling. */
private fun SakListeElement.utenDeltaker(deltakerTilgang: DeltakerTilgang?) = copy(
    skjermet = false,
    adressebeskyttelse = null,
    deltakerTilgang = deltakerTilgang,
    kanTildeleMeg = false,
    kanTildeleMegSomBeslutter = false,
    kommunenummer = null,
    kommunenavn = null,
    virksomhetstype = null,
    soknad = soknad.copy(ansattNavn = null, virksomhet = null),
)

private fun ResultRow.skjermetVedOpprettelse(): Boolean = this[SakTable.skjermet]

/** Lagret gradering. Arena-saker og saker opprettet før V28 har ingen, så der kjennes bare kode 6 igjen via Vikafossen. */
private fun ResultRow.adressebeskyttelseVedOpprettelse(): Adressebeskyttelse? =
    this[SakTable.adressebeskyttelse]?.let(Adressebeskyttelse::valueOf)
        ?: if (this[SakTable.behandlendeEnhet] == BehandlendeEnhetService.NAV_VIKAFOSSEN) Adressebeskyttelse.STRENGT_FORTROLIG else null

@OptIn(ExperimentalTime::class)
internal fun hentSakerForSaksbehandling(enheter: Set<String>, principal: AzureAdPrincipal): List<SakListeRad> {
    if (enheter.isEmpty()) return emptyList()
    val rader = SakTable
        .join(SoknadTable, JoinType.INNER, SakTable.soknadId, SoknadTable.id)
        .select(
            SoknadTable.id,
            SoknadTable.status,
            SoknadTable.opprettetTidspunkt,
            SoknadTable.virksomhetsnummer,
            SoknadTable.virksomhetsnavn,
            SoknadTable.ansattFnr,
            SoknadTable.ansattNavn,
            SoknadTable.behovForBistandStartdato,
            *SakTable.columns.toTypedArray(),
        )
        .where { SakTable.behandlendeEnhet inList enheter }
        .orderBy(SoknadTable.opprettetTidspunkt, SortOrder.DESC)
        .toList()
    val sakIder = rader.map { it[SakTable.sakId] }
    val vedtak = hentSisteForelopigVedtakSammendrag(sakIder)
    val sakerMedRetur = hentSakerMedRetur(sakIder)
    val innsendinger = hentMottatteInnsendinger(sakIder)

    return rader.flatMap { row ->
        val sakId = row[SakTable.sakId]
        val status = Saksstatus.valueOf(row[SakTable.status])
        val kilde = KildeTilBehandling.valueOf(row[SakTable.kildeTilBehandling])
        val saksbehandlerIdent = row[SakTable.saksbehandlerIdent]
        val beslutterIdent = row[SakTable.beslutterIdent]
        val sisteVedtak = vedtak[sakId]
        val sakensInnsendinger = innsendinger[sakId] ?: MottatteInnsendinger.INGEN
        val soknadMottatt = row[SoknadTable.opprettetTidspunkt]
        // Én rad per oppgave. Saker uten oppgave får én rad, der frontend viser saksstatusen.
        val oppgaver = oppgaver(status, kilde, harRetur = sakId in sakerMedRetur, sakensInnsendinger)
            .ifEmpty { listOf(null) }
        oppgaver.map { oppgave ->
            val mottatt = oppgave?.mottatt ?: soknadMottatt
            // Beslutteren på saken er søknadens. Refusjonskravet har sin egen beslutter. Sluttrapport har ingen.
            val refusjonTilBeslutning = sakensInnsendinger.refusjonTilBeslutning
                .takeIf { oppgave?.type == Oppgavetype.REFUSJON_BESLUTTER }
            val radensBeslutterIdent = refusjonTilBeslutning?.beslutterIdent
                ?: beslutterIdent.takeIf { oppgave?.type?.gjelderSoknad ?: true }
            val radensBeslutterNavn = refusjonTilBeslutning?.beslutterNavn
                ?: row[SakTable.beslutterNavn].takeIf { oppgave?.type?.gjelderSoknad ?: true }
            mottatt to SakListeRad(ansattFnr = row[SoknadTable.ansattFnr], sak = SakListeElement(
                sakId = row[SakTable.sakId].toString(),
                status = status,
                kildeTilBehandling = kilde,
                behandlendeEnhet = row[SakTable.behandlendeEnhet],
                saksbehandlerIdent = saksbehandlerIdent,
                saksbehandlerNavn = row[SakTable.saksbehandlerNavn],
                beslutterIdent = radensBeslutterIdent,
                beslutterNavn = radensBeslutterNavn.takeIf { radensBeslutterIdent != null },
                arenaSakId = row[SakTable.arenaSakId],
                oppgavetype = oppgave?.type,
                harOppgaveForMeg = harOppgaveFor(oppgave?.type, principal),
                // Listen viser ikke «Tildel meg» på saker tildelt en annen. Overtakelse gjøres fra saksdetaljen.
                kanTildeleMeg = saksbehandlerIdent == null &&
                        tildelingHindring(status, kilde, sakensInnsendinger, saksbehandlerIdent, principal) == null,
                // Unntaket er en beslutter som selv har sendt siste foreløpige vedtak, og dermed er inhabil.
                kanTildeleMegSomBeslutter = if (refusjonTilBeslutning != null) {
                    kanTildeleMegSomRefusjonsbeslutterIListen(refusjonTilBeslutning, principal)
                } else {
                    (beslutterIdent == null || beslutterIdent == sisteVedtak?.innstiltAvIdent) &&
                        beslutterTildelingHindring(status, beslutterIdent, sisteVedtak?.innstiltAvIdent, principal) == null
                },
                tiltaksperiodeFra = sisteVedtak?.tiltaksperiodeFra,
                tiltaksperiodeTil = sisteVedtak?.tiltaksperiodeTil,
                skjermet = row.skjermetVedOpprettelse(),
                adressebeskyttelse = row.adressebeskyttelseVedOpprettelse(),
                deltakerTilgang = null,
                kommunenummer = row[SakTable.kommunenummer],
                kommunenavn = null,
                virksomhetstype = Virksomhetstype.fraSektorkode(row[SakTable.sektorkode]),
                mottatt = mottatt.toString(),
                soknad = SakListeElement.Soknad(
                    soknadId = row[SoknadTable.id].toString(),
                    status = SoknadStatus.valueOf(row[SoknadTable.status]),
                    innsendtTidspunkt = soknadMottatt.toString(),
                    virksomhet = SakListeElement.Virksomhet(
                        virksomhetsnummer = row[SoknadTable.virksomhetsnummer],
                        virksomhetsnavn = row[SoknadTable.virksomhetsnavn],
                    ),
                    ansattNavn = row[SoknadTable.ansattNavn],
                    startdato = row[SoknadTable.behovForBistandStartdato],
                ),
            ))
        }
    }
        .sortedByDescending { (mottatt, _) -> mottatt }
        .map { (_, rad) -> rad }
}

/**
 * Samme regel som [no.nav.ekspertbistand.refusjon.refusjonBeslutterTildelingHindring], med data fra listen.
 * Som for søknaden viser listen ikke knappen på krav tildelt en annen, med mindre beslutteren er inhabil.
 */
private fun kanTildeleMegSomRefusjonsbeslutterIListen(
    krav: RefusjonTilBeslutning,
    principal: AzureAdPrincipal,
): Boolean {
    val innstiltAv = krav.innstiltAvIdent ?: return false
    return principal.harRolle(Role.BESLUTTER) &&
        innstiltAv != principal.navIdent &&
        krav.beslutterIdent != principal.navIdent &&
        (krav.beslutterIdent == null || krav.beslutterIdent == innstiltAv)
}

fun hentSakForSaksbehandling(sakId: UUID, principal: AzureAdPrincipal): SakDetaljer? =
    SakTable
        .join(SoknadTable, JoinType.INNER, SakTable.soknadId, SoknadTable.id)
        .selectAll()
        .where { SakTable.sakId eq sakId }
        .singleOrNull()
        ?.let { row ->
            val soknad = row.tilSoknadDTO()
            val status = Saksstatus.valueOf(row[SakTable.status])
            val saksbehandlerIdent = row[SakTable.saksbehandlerIdent]
            val beslutterIdent = row[SakTable.beslutterIdent]
            val forelopigVedtak = hentSisteForelopigVedtak(sakId)
            val sisteRetur = hentSisteRetur(sakId)
            val kilde = KildeTilBehandling.valueOf(row[SakTable.kildeTilBehandling])
            val innsendinger = hentMottatteInnsendinger(listOf(sakId))[sakId] ?: MottatteInnsendinger.INGEN
            SakDetaljer(
                sakId = sakId.toString(),
                status = status,
                kildeTilBehandling = kilde,
                behandlendeEnhet = row[SakTable.behandlendeEnhet],
                saksbehandlerIdent = saksbehandlerIdent,
                saksbehandlerNavn = row[SakTable.saksbehandlerNavn],
                beslutterIdent = beslutterIdent,
                beslutterNavn = row[SakTable.beslutterNavn],
                arenaSakId = row[SakTable.arenaSakId],
                // Saksbehandleroppgaven for innsendingene, ellers beslutteroppgaven eller søknadsoppgaven.
                oppgavetype = oppgaver(status, kilde, harRetur = sisteRetur != null, innsendinger).firstOrNull()?.type,
                innsendinger = SakDetaljer.Innsendinger(
                    refusjonskrav = innsendinger.refusjonskrav?.takeUnless { it.kontrollert }?.mottatt?.toString(),
                    sluttrapport = innsendinger.sluttrapport?.toString(),
                ),
                harSluttrapport = harSluttrapport(sakId),
                harRefusjonskrav = harRefusjonskrav(sakId),
                adressebeskyttelse = row.adressebeskyttelseVedOpprettelse(),
                skjermet = row.skjermetVedOpprettelse(),
                kanTildeleMeg = tildelingHindring(status, kilde, innsendinger, saksbehandlerIdent, principal) == null,
                kanTildeleMegSomBeslutter = beslutterTildelingHindring(
                    status, beslutterIdent, forelopigVedtak?.innstiltAvIdent, principal,
                ) == null,
                soknad = SakDetaljer.Soknad(
                    soknadId = row[SoknadTable.id].toString(),
                    status = soknad.status,
                    innsendtTidspunkt = soknad.opprettetTidspunkt!!,
                    virksomhet = soknad.virksomhet,
                    ansatt = soknad.ansatt,
                    ekspert = soknad.ekspert,
                    behovForBistand = soknad.behovForBistand,
                    nav = soknad.nav,
                ),
                forelopigVedtak = forelopigVedtak,
                sisteRetur = sisteRetur,
                vedtak = hentVedtak(sakId),
                avsluttUtenVedtak = hentAvsluttUtenVedtak(sakId),
                foreslattKostnadssted = null,
            )
        }

@Serializable
data class SakerResponse(
    val saker: List<SakListeElement>,
    /** Tilgangsmaskinen svarte ikke. Ingen rader har da deltaker eller arbeidsgiver. */
    val tilgangssjekkFeilet: Boolean,
)

/**
 * Null når innlogget har tilgang til deltakeren. [kode] er [AVVIST_SKJERMING], [AVVIST_FORTROLIG_ADRESSE],
 * [AVVIST_STRENGT_FORTROLIG_ADRESSE] eller [IKKE_TILGANG].
 */
@Serializable
data class DeltakerTilgang(
    val avvist: Boolean,
    val kode: String,
)

/** Listeelement uten fødselsnummer. Uten tilgang til deltakeren mangler navn og arbeidsgiver. */
@Serializable
data class SakListeElement(
    val sakId: String,
    val status: Saksstatus,
    val kildeTilBehandling: KildeTilBehandling,
    val behandlendeEnhet: String?,
    val saksbehandlerIdent: String?,
    val saksbehandlerNavn: String?,
    val beslutterIdent: String?,
    val beslutterNavn: String?,
    val arenaSakId: String?,
    /** Null når saken ikke har noen oppgave. Frontend viser da saksstatusen. */
    val oppgavetype: Oppgavetype?,
    val harOppgaveForMeg: Boolean,
    val kanTildeleMeg: Boolean,
    val kanTildeleMegSomBeslutter: Boolean,
    /** Fra siste foreløpige vedtak. Null uten vedtak og ved avslag. */
    val tiltaksperiodeFra: LocalDate?,
    val tiltaksperiodeTil: LocalDate?,
    /** Deltakeren var skjermet da saken ble opprettet. Usann uten tilgang til deltakeren. */
    val skjermet: Boolean,
    /** Adressebeskyttelsen til deltakeren, slik at den kan merkes (K255.1). Null uten tilgang til deltakeren. */
    val adressebeskyttelse: Adressebeskyttelse?,
    val deltakerTilgang: DeltakerTilgang?,
    /** Kommunen saken ble rutet på. Null for kode 6, eldre saker og uten tilgang til deltakeren. */
    val kommunenummer: String?,
    /** Fra kodeverket i Norg. Null når navnet ikke er kjent. */
    val kommunenavn: String?,
    /**
     * Arbeidsgivers virksomhetstype, mappet fra sektorkoden på saken. [Virksomhetstype.UKJENT] for eldre saker og
     * Arena-saker. Null uten tilgang til deltakeren.
     */
    val virksomhetstype: Virksomhetstype?,
    /** Når innsendingen bak oppgaven kom, ellers når søknaden kom. Listen sorteres på denne. */
    val mottatt: String,
    val soknad: Soknad,
) {
    @Serializable
    data class Soknad(
        val soknadId: String,
        val status: SoknadStatus,
        val innsendtTidspunkt: String,
        val virksomhet: Virksomhet?,
        val ansattNavn: String?,
        val startdato: LocalDate,
    )

    @Serializable
    data class Virksomhet(
        val virksomhetsnummer: String,
        val virksomhetsnavn: String,
    )
}

/** Saken slik saksbehandler ser den. Innsenders ident (`opprettetAv`) er bevisst utelatt. */
@Serializable
data class SakDetaljer(
    val sakId: String,
    val status: Saksstatus,
    val kildeTilBehandling: KildeTilBehandling,
    val behandlendeEnhet: String?,
    val saksbehandlerIdent: String?,
    val saksbehandlerNavn: String?,
    val beslutterIdent: String?,
    val beslutterNavn: String?,
    val arenaSakId: String?,
    /** Sakens første oppgave. En sak kan ha både refusjon og sluttrapport; da er dette refusjon. */
    val oppgavetype: Oppgavetype?,
    /** Når refusjonskrav og sluttrapport ble mottatt. Null når ingenting er mottatt. */
    val innsendinger: Innsendinger,
    /** Saken har minst én sluttrapport, uansett status. Styrer om sluttrapportfanen vises. */
    val harSluttrapport: Boolean,
    val harRefusjonskrav: Boolean,
    val adressebeskyttelse: Adressebeskyttelse?,
    val skjermet: Boolean,
    val kanTildeleMeg: Boolean,
    val kanTildeleMegSomBeslutter: Boolean,
    val soknad: Soknad,
    val forelopigVedtak: ForelopigVedtakDTO?,
    /** Nyeste retur fra beslutter. Eldre returer ligger i saksloggen. */
    val sisteRetur: ReturDTO?,
    /** Null til beslutter har fattet vedtaket. */
    val vedtak: VedtakDTO?,
    /** Null til saksbehandler har trukket eller avvist søknaden. */
    val avsluttUtenVedtak: AvsluttUtenVedtakDTO?,
    /** Kostnadsstedet skjemaet for foreløpig vedtak starter med, se [foreslaKostnadssted]. */
    val foreslattKostnadssted: String?,
) {
    @Serializable
    data class Innsendinger(val refusjonskrav: String?, val sluttrapport: String?)

    @Serializable
    data class Soknad(
        val soknadId: String,
        val status: SoknadStatus,
        val innsendtTidspunkt: String,
        val virksomhet: DTO.Virksomhet,
        val ansatt: DTO.Ansatt,
        val ekspert: DTO.Ekspert,
        val behovForBistand: DTO.BehovForBistand,
        val nav: DTO.Nav,
    )
}

/** Deltakerens adressebeskyttelse. Kode 6 i utlandet regnes som [STRENGT_FORTROLIG]. */
@Serializable
enum class Adressebeskyttelse { FORTROLIG, STRENGT_FORTROLIG }

/**
 * Svar ved avvist tilgang. Tilgangsmaskinens detaljer (inkl. brukerIdent) videresendes ikke. [feilId] er
 * correlation-ID-en til kallet, som saksbehandleren kan oppgi til brukerstøtte.
 */
@Serializable
data class TilgangAvvistResponse(
    val kode: String?,
    val begrunnelse: String?,
    val feilId: String?,
)
