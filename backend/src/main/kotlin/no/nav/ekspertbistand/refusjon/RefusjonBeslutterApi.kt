package no.nav.ekspertbistand.refusjon

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.hentSakDomain
import no.nav.ekspertbistand.event.domain.tilDomain
import no.nav.ekspertbistand.event.domain.tilRefusjonsvedtaksbrevDomain
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.AZURE_AD_PROVIDER
import no.nav.ekspertbistand.infrastruktur.AzureAdPrincipal
import no.nav.ekspertbistand.infrastruktur.UgyldigInputException
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.infrastruktur.valider
import no.nav.ekspertbistand.saksbehandling.BESLUTTER_INHABIL
import no.nav.ekspertbistand.saksbehandling.IKKE_TILDELT_SAK
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.MAKS_FORKLARING_LENGDE
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.Role
import no.nav.ekspertbistand.saksbehandling.SAK_UGYLDIG_KILDE
import no.nav.ekspertbistand.saksbehandling.SAK_UGYLDIG_STATUS
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.SakTilgangsgrunnlag
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.enhetsnavn
import no.nav.ekspertbistand.saksbehandling.hentInnvilgetBelopKroner
import no.nav.ekspertbistand.saksbehandling.hentSakTilgangsgrunnlag
import no.nav.ekspertbistand.saksbehandling.principalMedRolle
import no.nav.ekspertbistand.saksbehandling.refusjonsvedtaksbrevData
import no.nav.ekspertbistand.saksbehandling.respondTilgangAvvist
import no.nav.ekspertbistand.saksbehandling.sakIdParameter
import no.nav.ekspertbistand.saksbehandling.sjekkErSaksbehandlerPåSak
import no.nav.ekspertbistand.saksbehandling.sjekkTilgangTilEnhet
import no.nav.ekspertbistand.saksbehandling.sjekkTilgangsmaskin
import no.nav.ekspertbistand.soknad.findSoknadById
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

const val REFUSJONSKRAV_ENDRET = "REFUSJONSKRAV_ENDRET"
const val REFUSJONSVURDERING_ENDRET = "REFUSJONSVURDERING_ENDRET"
const val SLUTTRAPPORT_IKKE_BEKREFTET = "SLUTTRAPPORT_IKKE_BEKREFTET"
const val BELOP_OVER_TILSKUDD = "BELOP_OVER_TILSKUDD"
const val IKKE_TILDELT_BESLUTTER = "IKKE_TILDELT_BESLUTTER"

@Serializable
data class ForelopigRefusjonsvurderingRequest(
    val utfall: Refusjonsutfall,
    val godkjentBelopKroner: Int? = null,
    val begrunnelseArbeidsgiver: String? = null,
    val forhandsvarselId: String? = null,
    val arbeidsgiverSvarId: String? = null,
)

const val MAKS_BEGRUNNELSE_REFUSJON = 4000

internal fun validerForelopigRefusjonsvurdering(
    request: ForelopigRefusjonsvurderingRequest,
): ForelopigRefusjonsvurderingRequest {
    val begrunnelse = request.begrunnelseArbeidsgiver?.trim()
    when (request.utfall) {
        Refusjonsutfall.GODKJENN -> {
            if (request.godkjentBelopKroner != null) {
                throw UgyldigInputException("godkjentBelopKroner", "skal ikke settes ved full godkjenning")
            }
            if (request.begrunnelseArbeidsgiver != null) {
                throw UgyldigInputException("begrunnelseArbeidsgiver", "skal ikke settes ved full godkjenning")
            }
        }
        Refusjonsutfall.GODKJENN_REDUSERT -> {
            val belop = request.godkjentBelopKroner
            if (belop == null || belop <= 0) {
                throw UgyldigInputException("godkjentBelopKroner", "må være et positivt heltall i kroner")
            }
            if (begrunnelse.isNullOrEmpty()) {
                throw UgyldigInputException("begrunnelseArbeidsgiver", "påkrevd")
            }
            if (begrunnelse.length > MAKS_BEGRUNNELSE_REFUSJON) {
                throw UgyldigInputException("begrunnelseArbeidsgiver", "for lang (over $MAKS_BEGRUNNELSE_REFUSJON tegn)")
            }
        }
        Refusjonsutfall.AVSLAA -> {
            if (request.godkjentBelopKroner != null) {
                throw UgyldigInputException("godkjentBelopKroner", "skal ikke settes ved avslag")
            }
            if (begrunnelse.isNullOrEmpty()) {
                throw UgyldigInputException("begrunnelseArbeidsgiver", "påkrevd")
            }
            if (begrunnelse.length > MAKS_BEGRUNNELSE_REFUSJON) {
                throw UgyldigInputException("begrunnelseArbeidsgiver", "for lang (over $MAKS_BEGRUNNELSE_REFUSJON tegn)")
            }
        }
    }
    return request.copy(begrunnelseArbeidsgiver = begrunnelse)
}

@Serializable
data class RefusjonsvedtakRequest(val forelopigVurderingVersjon: Int)

@Serializable
data class RefusjonReturRequest(
    val forelopigVurderingVersjon: Int,
    val aarsaker: Set<ReturArsak>,
    val forklaring: String,
)

/**
 * Trimmer forklaringen og sjekker at årsaker og forklaring er fylt ut, som for søknaden. Kaster
 * [UgyldigInputException], som gir 400.
 */
internal fun validerRefusjonRetur(request: RefusjonReturRequest): RefusjonReturRequest {
    val forklaring = request.forklaring.trim()
    if (request.aarsaker.isEmpty()) throw UgyldigInputException("aarsaker", "påkrevd")
    if (forklaring.isEmpty()) throw UgyldigInputException("forklaring", "påkrevd")
    if (forklaring.length > MAKS_FORKLARING_LENGDE) {
        throw UgyldigInputException("forklaring", "for lang (over $MAKS_FORKLARING_LENGDE tegn)")
    }
    return request.copy(forklaring = forklaring)
}

data class RefusjonBeslutterResultat(
    val status: HttpStatusCode,
    val kode: String,
    val melding: String,
    val sendingId: Long? = null,
)

private const val REFUSJON_BESLUTTER_RUTE = "/api/saksbehandling/v1/saker/{sakId}/refusjon/{refusjonskravId}"
private const val VURDERINGSSENDING_RUTE = "/forelopig-vurdering/sendinger"

private suspend fun ApplicationCall.svarSendingProblem(status: HttpStatusCode, tittel: String) {
    val problem = buildJsonObject {
        put("title", tittel)
        put("status", status.value)
    }
    respondText(problem.toString(), ContentType.Application.ProblemJson, status)
}

/**
 * Saksbehandler sender refusjonskravet til beslutter, og beslutter tildeles, godkjenner eller returnerer.
 * Handlingene svarer 202, og handlerne lagrer. Se `specifications/godkjenn_refusjonskrav.md`.
 */
@OptIn(ExperimentalTime::class)
suspend fun Application.configureRefusjonBeslutterApiV1() {
    val database = dependencies.resolve<Database>()
    val tilgangsmaskinClient = dependencies.resolve<TilgangsmaskinClient>()
    val log = LoggerFactory.getLogger("RefusjonBeslutterApi")

    suspend fun ApplicationCall.svar(sakId: UUID, kravId: UUID, handling: String, resultat: RefusjonBeslutterResultat) {
        log.info("{} for refusjonskravId={} på sakId={} ga {}", handling, kravId, sakId, resultat.kode)
        if (resultat.status == HttpStatusCode.Forbidden) {
            respondTilgangAvvist(kode = resultat.kode, begrunnelse = resultat.melding)
        } else {
            val svar = mutableMapOf("kode" to resultat.kode, "message" to resultat.melding)
            resultat.sendingId?.let {
                svar["sendingId"] = it.toString()
                response.headers.append(
                    HttpHeaders.Location,
                    "/api/saksbehandling/v1/saker/$sakId/refusjon/$kravId$VURDERINGSSENDING_RUTE/$it",
                )
            }
            respond(resultat.status, svar)
        }
    }

    routing {
        authenticate(AZURE_AD_PROVIDER) {
            route(REFUSJON_BESLUTTER_RUTE) {
                post("/forelopig-vurdering") {
                    val kall = call.hentKall(database, tilgangsmaskinClient, Role.SAKSBEHANDLER) ?: return@post
                    if (!call.sjekkErSaksbehandlerPåSak(kall.principal, kall.sak)) return@post
                    val request = call.mottaGyldig<ForelopigRefusjonsvurderingRequest>("ugyldig vurdering")
                        ?: return@post
                    val resultat = transaction(database) {
                        publiserForelopigRefusjonsvurdering(
                            sakId = kall.sakId,
                            kravId = kall.kravId,
                            request = request,
                            navIdent = kall.principal.navIdent,
                            navn = kall.principal.navn,
                            tidspunkt = Clock.System.now(),
                        )
                    }
                    call.svar(kall.sakId, kall.kravId, "Foreløpig refusjonsvurdering", resultat)
                }

                get("$VURDERINGSSENDING_RUTE/{sendingId}") {
                    val kall = call.hentKall(database, tilgangsmaskinClient, Role.SAKSBEHANDLER) ?: return@get
                    if (!call.sjekkErSaksbehandlerPåSak(kall.principal, kall.sak)) return@get
                    val sendingId = call.parameters["sendingId"]?.toLongOrNull()?.takeIf { it > 0 }
                        ?: return@get call.svarSendingProblem(HttpStatusCode.BadRequest, "Ugyldig sendingId")
                    val status = transaction(database) {
                        hentRefusjonsvurderingSendingStatus(kall.sakId, kall.kravId, sendingId)
                    } ?: return@get call.svarSendingProblem(HttpStatusCode.NotFound, "Fant ikke vurderingssendingen")
                    call.response.headers.append(HttpHeaders.CacheControl, "no-store")
                    call.respond(mapOf("status" to status.name))
                }

                post("/beslutter-tildeling") {
                    val kall = call.hentKall(database, tilgangsmaskinClient, Role.BESLUTTER) ?: return@post
                    val resultat = transaction(database) {
                        publiserRefusjonBeslutterTildeling(
                            sakId = kall.sakId,
                            kravId = kall.kravId,
                            navIdent = kall.principal.navIdent,
                            navn = kall.principal.navn,
                            tidspunkt = Clock.System.now(),
                        )
                    }
                    call.svar(kall.sakId, kall.kravId, "Tildeling av refusjonsbeslutter", resultat)
                }

                post("/vedtak") {
                    val kall = call.hentKall(database, tilgangsmaskinClient, Role.BESLUTTER) ?: return@post
                    val request = call.mottaGyldig<RefusjonsvedtakRequest>("ugyldig vedtak") ?: return@post
                    val resultat = transaction(database) {
                        publiserRefusjonsvedtak(
                            sakId = kall.sakId,
                            kravId = kall.kravId,
                            versjon = request.forelopigVurderingVersjon,
                            navIdent = kall.principal.navIdent,
                            navn = kall.principal.navn,
                            behandlendeEnhetNavn = kall.principal.enhetsnavn(kall.sak.behandlendeEnhet),
                            tidspunkt = Clock.System.now(),
                        )
                    }
                    call.svar(kall.sakId, kall.kravId, "Refusjonsvedtak", resultat)
                }

                post("/retur") {
                    val kall = call.hentKall(database, tilgangsmaskinClient, Role.BESLUTTER) ?: return@post
                    val request = call.mottaGyldig<RefusjonReturRequest>("ugyldig retur")
                        ?.let(::validerRefusjonRetur)
                        ?: return@post
                    val resultat = transaction(database) {
                        publiserRefusjonRetur(
                            sakId = kall.sakId,
                            kravId = kall.kravId,
                            request = request,
                            navIdent = kall.principal.navIdent,
                            navn = kall.principal.navn,
                            tidspunkt = Clock.System.now(),
                        )
                    }
                    call.svar(kall.sakId, kall.kravId, "Retur av refusjonsvurdering", resultat)
                }
            }
        }
    }
}

private data class RefusjonKall(
    val principal: AzureAdPrincipal,
    val sakId: UUID,
    val kravId: UUID,
    val sak: SakTilgangsgrunnlag,
)

/** Rolle, id-er, enhet og Tilgangsmaskinen. Svarer selv og returnerer null ved avslag. */
private suspend fun ApplicationCall.hentKall(
    database: Database,
    tilgangsmaskinClient: TilgangsmaskinClient,
    rolle: Role,
): RefusjonKall? {
    val principal = principalMedRolle(rolle) ?: return null
    val sakId = sakIdParameter() ?: return null
    val kravId = parameters["refusjonskravId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    if (kravId == null) {
        respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig refusjonskravId"))
        return null
    }
    val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
    if (sak == null) {
        respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))
        return null
    }
    if (!sjekkTilgangTilEnhet(principal, sak)) return null
    if (!sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return null
    return RefusjonKall(principal, sakId, kravId, sak)
}

private suspend inline fun <reified T : Any> ApplicationCall.mottaGyldig(feilmelding: String): T? {
    val request = try {
        receive<T>()
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        respond(HttpStatusCode.BadRequest, mapOf("message" to feilmelding))
        return null
    }
    valider(request)
    return request
}

private fun resultat(status: HttpStatusCode, kode: String, melding: String) = RefusjonBeslutterResultat(status, kode, melding)

private val sakIkkeFunnet = resultat(HttpStatusCode.NotFound, "SAK_IKKE_FUNNET", "Fant ikke sak")
private val kravIkkeFunnet = resultat(HttpStatusCode.NotFound, "REFUSJONSKRAV_IKKE_FUNNET", "Fant ikke refusjonskrav")
private val ugyldigKilde = resultat(HttpStatusCode.Conflict, SAK_UGYLDIG_KILDE, "Saken behandles i Arena")
private val ugyldigStatus = resultat(HttpStatusCode.Conflict, SAK_UGYLDIG_STATUS, "Saken er ikke innvilget")
private val kravEndret = resultat(
    HttpStatusCode.Conflict, REFUSJONSKRAV_ENDRET, "Refusjonskravet er endret eller ikke lenger nyeste",
)
private val vurderingEndret = resultat(
    HttpStatusCode.Conflict, REFUSJONSVURDERING_ENDRET, "Den foreløpige vurderingen er endret",
)
private val inhabil = resultat(
    HttpStatusCode.Forbidden, BESLUTTER_INHABIL, "Du kan ikke beslutte et refusjonskrav du selv har vurdert",
)
private val ikkeBeslutter = resultat(
    HttpStatusCode.Forbidden, IKKE_TILDELT_BESLUTTER, "Du er ikke beslutter på refusjonskravet",
)

/** Låser saken. Returnerer raden, eller et avslag når saken mangler, er fra Arena eller ikke er innvilget. */
private fun laasInnvilgetSak(sakId: UUID): Pair<ResultRow?, RefusjonBeslutterResultat?> {
    val sak = SakTable.select(SakTable.soknadId, SakTable.status, SakTable.kildeTilBehandling, SakTable.saksbehandlerIdent)
        .where { SakTable.sakId eq sakId }
        .forUpdate(ForUpdateOption.ForUpdate)
        .singleOrNull()
        ?: return null to sakIkkeFunnet
    if (sak[SakTable.kildeTilBehandling] != KildeTilBehandling.EKSPERTBISTAND.name) return null to ugyldigKilde
    if (sak[SakTable.status] != Saksstatus.INNVILGET.name) return null to ugyldigStatus
    return sak to null
}

/**
 * Låser saken og sjekker på nytt at kravet kan sendes til beslutter: nyeste krav med `KONTROLLERT`,
 * bekreftet sluttrapport og beløp innenfor innvilget tilskudd. Publiserer
 * [EventData.RefusjonskravSendtTilBeslutter] i kallerens transaksjon.
 */
@OptIn(ExperimentalTime::class)
internal fun JdbcTransaction.publiserForelopigRefusjonsvurdering(
    sakId: UUID,
    kravId: UUID,
    request: ForelopigRefusjonsvurderingRequest,
    navIdent: String,
    navn: String,
    tidspunkt: Instant,
): RefusjonBeslutterResultat {
    return when (val forberedt = forberedForelopigRefusjonsvurdering(sakId, kravId, request, navIdent, navn, tidspunkt)) {
        is ForberedtRefusjonsvurdering.Avvist -> forberedt.resultat
        is ForberedtRefusjonsvurdering.Klar -> {
            val event = publishEventQueue(forberedt.data)
            registrerRefusjonsvurderingSending(kravId, event.id, tidspunkt)
            RefusjonBeslutterResultat(
                HttpStatusCode.Accepted, "SENDT_TIL_BESLUTTER", "Vurderingen er mottatt", sendingId = event.id,
            )
        }
    }
}

internal sealed interface ForberedtRefusjonsvurdering {
    data class Avvist(val resultat: RefusjonBeslutterResultat) : ForberedtRefusjonsvurdering
    data class Klar(val data: EventData.RefusjonskravSendtTilBeslutter) : ForberedtRefusjonsvurdering
}

/** Felles kontroll for innsending og PDF-forhåndsvisning. Publiserer ingen event. */
@OptIn(ExperimentalTime::class)
internal fun JdbcTransaction.forberedForelopigRefusjonsvurdering(
    sakId: UUID,
    kravId: UUID,
    request: ForelopigRefusjonsvurderingRequest,
    navIdent: String,
    navn: String,
    tidspunkt: Instant,
): ForberedtRefusjonsvurdering {
    val gyldig = validerForelopigRefusjonsvurdering(request)
    val (sak, avslag) = laasInnvilgetSak(sakId)
    if (sak == null) return ForberedtRefusjonsvurdering.Avvist(checkNotNull(avslag))
    if (sak[SakTable.saksbehandlerIdent] != navIdent) {
        return ForberedtRefusjonsvurdering.Avvist(
            resultat(HttpStatusCode.Forbidden, IKKE_TILDELT_SAK, "Du er ikke tildelt saken"),
        )
    }
    val krav = hentRefusjonskravBeslutning(sakId, kravId)
        ?: return ForberedtRefusjonsvurdering.Avvist(kravIkkeFunnet)
    if (!krav.erNyeste || krav.status != RefusjonskravStatuskode.KONTROLLERT) {
        return ForberedtRefusjonsvurdering.Avvist(kravEndret)
    }
    if (hentNyesteSluttrapportStatus(sakId) != SluttrapportStatus.BEKREFTET) {
        return ForberedtRefusjonsvurdering.Avvist(resultat(
            HttpStatusCode.Conflict, SLUTTRAPPORT_IKKE_BEKREFTET,
            "Sluttrapporten må være bekreftet før refusjonskravet kan vurderes",
        ))
    }
    if (!kontrollerForhandsvarselGrunnlag(
            kravId, gyldig.forhandsvarselId, gyldig.arbeidsgiverSvarId,
            kreverVarsel = gyldig.utfall == Refusjonsutfall.AVSLAA,
        )
    ) {
        return ForberedtRefusjonsvurdering.Avvist(resultat(
            HttpStatusCode.Conflict,
            "FORHANDSVARSEL_GRUNNLAG_ENDRET",
            "Grunnlaget er endret eller forhåndsvarsel mangler. Hent saken på nytt og forhåndsvis vurderingen.",
        ))
    }
    val godkjentBelopKroner = when (gyldig.utfall) {
        Refusjonsutfall.GODKJENN -> krav.belopKroner
        Refusjonsutfall.GODKJENN_REDUSERT -> checkNotNull(gyldig.godkjentBelopKroner)
        Refusjonsutfall.AVSLAA -> 0
    }
    if (gyldig.utfall == Refusjonsutfall.GODKJENN_REDUSERT && godkjentBelopKroner >= krav.belopKroner) {
        throw UgyldigInputException("godkjentBelopKroner", "må være lavere enn beløpet i refusjonskravet")
    }
    val innvilgetBelopKroner = hentInnvilgetBelopKroner(sakId)
    if (innvilgetBelopKroner == null || godkjentBelopKroner > innvilgetBelopKroner) {
        return ForberedtRefusjonsvurdering.Avvist(
            resultat(HttpStatusCode.Conflict, BELOP_OVER_TILSKUDD, "Beløpet er høyere enn innvilget tilskudd"),
        )
    }
    return ForberedtRefusjonsvurdering.Klar(
        EventData.RefusjonskravSendtTilBeslutter(
            refusjonskravId = kravId.toString(),
            sakId = sakId.toString(),
            soknadId = sak[SakTable.soknadId].toString(),
            utfall = gyldig.utfall.tilDomain(),
            kravBelop = krav.belopKroner,
            godkjentBelop = godkjentBelopKroner,
            innvilgetBelop = innvilgetBelopKroner,
            begrunnelseArbeidsgiver = gyldig.begrunnelseArbeidsgiver,
            innstiltAvIdent = navIdent,
            innstiltAvNavn = navn,
            tidspunkt = tidspunkt,
            forhandsvarselId = gyldig.forhandsvarselId,
            arbeidsgiverSvarId = gyldig.arbeidsgiverSvarId,
        )
    )
}

/** Låser saken, sjekker [refusjonBeslutterTildelingHindring] og publiserer tildelingen. */
@OptIn(ExperimentalTime::class)
internal fun JdbcTransaction.publiserRefusjonBeslutterTildeling(
    sakId: UUID,
    kravId: UUID,
    navIdent: String,
    navn: String,
    tidspunkt: Instant,
): RefusjonBeslutterResultat {
    val (sak, avslag) = laasInnvilgetSak(sakId)
    if (sak == null) return checkNotNull(avslag)
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return kravIkkeFunnet
    return when (refusjonBeslutterTildelingHindring(krav, navIdent)) {
        RefusjonBeslutterTildelingHindring.UGYLDIG_STATUS -> kravEndret
        RefusjonBeslutterTildelingHindring.INHABIL -> inhabil
        RefusjonBeslutterTildelingHindring.HAR_KRAVET_ALLEREDE ->
            resultat(HttpStatusCode.Accepted, "HAR_KRAVET_ALLEREDE", "Du er allerede beslutter på refusjonskravet")
        null -> {
            publishEventQueue(
                EventData.RefusjonskravTildeltBeslutter(
                    refusjonskravId = kravId.toString(),
                    sakId = sakId.toString(),
                    soknadId = sak[SakTable.soknadId].toString(),
                    beslutterIdent = navIdent,
                    beslutterNavn = navn,
                    tidspunkt = tidspunkt,
                )
            )
            resultat(HttpStatusCode.Accepted, "TILDELING_MOTTATT", "Tildelingen er mottatt")
        }
    }
}

private fun RefusjonBeslutningHindring.tilResultat(): RefusjonBeslutterResultat = when (this) {
    RefusjonBeslutningHindring.UGYLDIG_STATUS -> kravEndret
    RefusjonBeslutningHindring.VURDERING_ENDRET -> vurderingEndret
    RefusjonBeslutningHindring.IKKE_BESLUTTER -> ikkeBeslutter
    RefusjonBeslutningHindring.INHABIL -> inhabil
}

/**
 * Låser saken, sjekker [refusjonBeslutningHindring] med habilitet og publiserer godkjenningen eller avslaget.
 * Eventen får vedtaksbrevet slik arbeidsgiver ser det og saken lest under samme lås. Mangler søknaden, det
 * innvilgede tilsagnet eller saken med behandlende enhet, publiseres ingen event.
 * [behandlendeEnhetNavn] kommer fra tokenet til beslutter. Se `specifications/journalfor_vedtaksbrev_refusjon.md`.
 */
@OptIn(ExperimentalTime::class)
internal fun JdbcTransaction.publiserRefusjonsvedtak(
    sakId: UUID,
    kravId: UUID,
    versjon: Int,
    navIdent: String,
    navn: String,
    behandlendeEnhetNavn: String?,
    tidspunkt: Instant,
): RefusjonBeslutterResultat {
    val (sakRad, avslag) = laasInnvilgetSak(sakId)
    if (sakRad == null) return checkNotNull(avslag)
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return kravIkkeFunnet
    refusjonBeslutningHindring(krav, versjon, navIdent, navIdent)?.let { return it.tilResultat() }
    val vurdering = krav.sisteVurdering ?: return vurderingEndret
    if (vurdering.utfall == Refusjonsutfall.AVSLAA &&
        hentNyesteSluttrapportStatus(sakId) != SluttrapportStatus.BEKREFTET
    ) {
        return resultat(HttpStatusCode.Conflict, SLUTTRAPPORT_IKKE_BEKREFTET, "Sluttrapporten må være bekreftet")
    }
    val soknadId = sakRad[SakTable.soknadId]
    val soknad = findSoknadById(soknadId, filterForArbeidsgiver = false) ?: return kravEndret
    val brev = refusjonsvedtaksbrevData(
        sakId = sakId,
        soknad = soknad,
        kravBelopKroner = krav.belopKroner,
        godkjentBelopKroner = vurdering.godkjentBelopKroner,
        utfall = vurdering.utfall,
        begrunnelseArbeidsgiver = vurdering.begrunnelseArbeidsgiver,
        innstiltAvNavn = vurdering.innstiltAvNavn,
        tidspunkt = tidspunkt,
        fattet = true,
    )?.tilRefusjonsvedtaksbrevDomain(vurdering.utfall.tilDomain()) ?: return kravEndret
    val sak = hentSakDomain(sakId, behandlendeEnhetNavn) ?: return kravEndret
    if (vurdering.utfall == Refusjonsutfall.AVSLAA) {
        publishEventQueue(
            EventData.RefusjonskravAvslatt(
                refusjonskravId = kravId.toString(),
                sakId = sakId.toString(),
                soknadId = soknadId.toString(),
                forelopigVurderingVersjon = vurdering.versjon,
                fattetAvIdent = navIdent,
                fattetAvNavn = navn,
                tidspunkt = tidspunkt,
                brev = brev,
                sak = sak,
            )
        )
        return resultat(HttpStatusCode.Accepted, "VEDTAK_MOTTATT", "Vedtaket er mottatt")
    }
    publishEventQueue(
        EventData.RefusjonskravGodkjent(
            refusjonskravId = kravId.toString(),
            sakId = sakId.toString(),
            soknadId = soknadId.toString(),
            forelopigVurderingVersjon = vurdering.versjon,
            godkjentBelop = vurdering.godkjentBelopKroner,
            utfall = vurdering.utfall.tilDomain(),
            fattetAvIdent = navIdent,
            fattetAvNavn = navn,
            tidspunkt = tidspunkt,
            brev = brev,
            sak = sak,
        )
    )
    return resultat(HttpStatusCode.Accepted, "VEDTAK_MOTTATT", "Vedtaket er mottatt")
}

/** Låser saken, sjekker [refusjonBeslutningHindring] uten habilitet og publiserer returen. */
@OptIn(ExperimentalTime::class)
internal fun JdbcTransaction.publiserRefusjonRetur(
    sakId: UUID,
    kravId: UUID,
    request: RefusjonReturRequest,
    navIdent: String,
    navn: String,
    tidspunkt: Instant,
): RefusjonBeslutterResultat {
    val (sak, avslag) = laasInnvilgetSak(sakId)
    if (sak == null) return checkNotNull(avslag)
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return kravIkkeFunnet
    refusjonBeslutningHindring(krav, request.forelopigVurderingVersjon, navIdent, null)?.let { return it.tilResultat() }
    publishEventQueue(
        EventData.RefusjonskravReturnert(
            refusjonskravId = kravId.toString(),
            sakId = sakId.toString(),
            soknadId = sak[SakTable.soknadId].toString(),
            forelopigVurderingVersjon = request.forelopigVurderingVersjon,
            aarsaker = request.aarsaker.map { it.tilDomain() }.toSet(),
            forklaring = request.forklaring,
            returnertAvIdent = navIdent,
            returnertAvNavn = navn,
            tidspunkt = tidspunkt,
        )
    )
    return resultat(HttpStatusCode.Accepted, "RETUR_MOTTATT", "Returen er mottatt")
}
