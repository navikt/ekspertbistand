package no.nav.ekspertbistand.saksbehandling

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.hentSakDomain
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.AZURE_AD_PROVIDER
import no.nav.ekspertbistand.infrastruktur.AzureAdPrincipal
import no.nav.ekspertbistand.infrastruktur.UgyldigInputException
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.infrastruktur.valider
import no.nav.ekspertbistand.soknad.findSoknadDomainV2ById
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.util.*
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private val log = LoggerFactory.getLogger("AvsluttUtenVedtakApi")

/**
 * POST /api/saksbehandling/v1/saker/{sakId}/avslutt-uten-vedtak => saksbehandler trekker eller avviser søknaden
 *
 * Krever:
 * - rollen [Role.SAKSBEHANDLER]
 * - tilgang til sakens behandlende enhet og i Tilgangsmaskinen (kjerneregler)
 * - at saken har kilde [KildeTilBehandling.EKSPERTBISTAND]
 * - at innlogget bruker er saksbehandler på saken ([sjekkErSaksbehandlerPåSak]). Saken beholder
 *   saksbehandleren mens den ligger hos beslutteren.
 * - at begge tekstene er fylt ut, se [validerAvsluttUtenVedtak]
 * - at saken er i [STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK]. Dette sjekkes på den låste sakraden.
 *
 * Svarer 202 Accepted: lagringen gjøres asynkront av
 * [no.nav.ekspertbistand.event.handlers.LagreSoknadAvsluttetUtenVedtak]. Tekstene logges ikke.
 * Se `specifications/soknad_trukket_og_avvist.md`.
 */
@OptIn(ExperimentalTime::class)
suspend fun Application.configureAvsluttUtenVedtakApiV1() {
    val database = dependencies.resolve<Database>()
    val tilgangsmaskinClient = dependencies.resolve<TilgangsmaskinClient>()

    routing {
        authenticate(AZURE_AD_PROVIDER) {
            post("/api/saksbehandling/v1/saker/{sakId}/avslutt-uten-vedtak") {
                val principal = call.principalMedRolle(Role.SAKSBEHANDLER) ?: return@post
                val sakId = call.sakIdParameter() ?: return@post

                val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))

                if (!call.sjekkTilgangTilEnhet(principal, sak)) return@post
                if (!call.sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return@post
                if (sak.kildeTilBehandling != KildeTilBehandling.EKSPERTBISTAND) {
                    return@post call.respond(
                        HttpStatusCode.Conflict,
                        mapOf("kode" to SAK_UGYLDIG_KILDE, "message" to "Saken behandles i Arena"),
                    )
                }
                if (!call.sjekkErSaksbehandlerPåSak(principal, sak)) return@post

                val request = try {
                    call.receive<AvsluttUtenVedtakRequest>()
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig avslutning uten vedtak"))
                }
                valider(request)
                val gyldig = validerAvsluttUtenVedtak(request)
                val behandlendeEnhetNavn = principal.enhetsnavn(sak.behandlendeEnhet)

                val resultat = transaction(database) {
                    publiserAvsluttUtenVedtak(
                        sakId = sakId,
                        request = gyldig,
                        principal = principal,
                        behandlendeEnhetNavn = behandlendeEnhetNavn,
                        tidspunkt = Clock.System.now(),
                    )
                }

                when (resultat) {
                    PubliserAvsluttUtenVedtakResultat.Publisert -> {
                        log.info("Avslutning uten vedtak ({}) publisert for sakId={}", gyldig.arsak, sakId)
                        call.respond(HttpStatusCode.Accepted)
                    }

                    PubliserAvsluttUtenVedtakResultat.SakIkkeFunnet ->
                        call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))

                    PubliserAvsluttUtenVedtakResultat.UgyldigStatus -> {
                        log.info("Avslutning uten vedtak for sakId={} avvist: ugyldig status", sakId)
                        call.respond(
                            HttpStatusCode.Conflict,
                            mapOf("kode" to SAK_UGYLDIG_STATUS, "message" to "Saken kan ikke avsluttes i denne statusen"),
                        )
                    }
                }
            }
        }
    }
}

/** Trimmer tekstene og sjekker at begge er fylt ut. Kaster [UgyldigInputException], som gir 400. */
internal fun validerAvsluttUtenVedtak(request: AvsluttUtenVedtakRequest): AvsluttUtenVedtakRequest {
    val tekstDeltaker = request.tekstDeltaker.trim()
    val tekstArbeidsgiver = request.tekstArbeidsgiver.trim()
    if (tekstDeltaker.isEmpty()) throw UgyldigInputException("tekstDeltaker", "påkrevd")
    if (tekstArbeidsgiver.isEmpty()) throw UgyldigInputException("tekstArbeidsgiver", "påkrevd")
    return request.copy(tekstDeltaker = tekstDeltaker, tekstArbeidsgiver = tekstArbeidsgiver)
}

sealed interface PubliserAvsluttUtenVedtakResultat {
    data object Publisert : PubliserAvsluttUtenVedtakResultat
    data object SakIkkeFunnet : PubliserAvsluttUtenVedtakResultat
    data object UgyldigStatus : PubliserAvsluttUtenVedtakResultat
}

/**
 * Låser saken, sjekker at den er i [STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK] og publiserer
 * [EventData.SoknadAvsluttetUtenVedtak] i kallerens transaksjon. Søknaden og saken leses under samme
 * lås. [request] må være validert med [validerAvsluttUtenVedtak].
 */
@OptIn(ExperimentalTime::class)
fun JdbcTransaction.publiserAvsluttUtenVedtak(
    sakId: UUID,
    request: AvsluttUtenVedtakRequest,
    principal: AzureAdPrincipal,
    behandlendeEnhetNavn: String?,
    tidspunkt: Instant,
): PubliserAvsluttUtenVedtakResultat {
    val sak = SakTable
        .select(SakTable.soknadId, SakTable.status)
        .where { SakTable.sakId eq sakId }
        .forUpdate(ForUpdateOption.ForUpdate)
        .singleOrNull()
        ?: return PubliserAvsluttUtenVedtakResultat.SakIkkeFunnet

    if (Saksstatus.valueOf(sak[SakTable.status]) !in STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK) {
        return PubliserAvsluttUtenVedtakResultat.UgyldigStatus
    }

    val soknadId = sak[SakTable.soknadId]
    val sakDomain = hentSakDomain(sakId, behandlendeEnhetNavn) ?: return PubliserAvsluttUtenVedtakResultat.SakIkkeFunnet
    val soknad = findSoknadDomainV2ById(soknadId, filterForArbeidsgiver = false)
        ?: return PubliserAvsluttUtenVedtakResultat.SakIkkeFunnet

    publishEventQueue(
        EventData.SoknadAvsluttetUtenVedtak(
            sakId = sakId.toString(),
            soknadId = soknadId.toString(),
            arsak = request.arsak,
            tekstDeltaker = request.tekstDeltaker,
            tekstArbeidsgiver = request.tekstArbeidsgiver,
            avsluttetAvIdent = principal.navIdent,
            avsluttetAvNavn = principal.navn,
            tidspunkt = tidspunkt,
            soknad = soknad,
            sak = sakDomain,
        )
    )
    return PubliserAvsluttUtenVedtakResultat.Publisert
}

@Serializable
data class AvsluttUtenVedtakRequest(
    val arsak: EventData.SoknadAvsluttetUtenVedtak.Arsak,
    val tekstDeltaker: String,
    val tekstArbeidsgiver: String,
)
