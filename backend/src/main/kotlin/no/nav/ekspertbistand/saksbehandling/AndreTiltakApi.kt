package no.nav.ekspertbistand.saksbehandling

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.infrastruktur.AZURE_AD_PROVIDER
import no.nav.ekspertbistand.infrastruktur.idag
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.infrastruktur.teamLogger
import no.nav.ekspertbistand.pdl.PdlApiKlient
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkClient
import no.nav.ekspertbistand.tiltakshistorikk.antallAndreTiltak
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private object AndreTiltakApi

private val log = LoggerFactory.getLogger("AndreTiltakApi")
private val teamLog = AndreTiltakApi.teamLogger()

@Serializable
data class AndreTiltakResponse(val antall: Int)

/**
 * `GET /api/saksbehandling/v1/saker/{sakId}/andre-tiltak` => antall andre pågående og planlagte tiltak
 * deltakeren har, se `specifications/vise_andre_tiltak.md`.
 *
 * Samme tilgangssjekker som enkeltoppslaget på saken, og sporingslogges til ArcSight. Arena-saker gir 404
 * uten oppslag. Feiler PDL eller tiltakshistorikken, svarer ruten 503, aldri 0.
 */
@OptIn(ExperimentalTime::class)
suspend fun Application.configureAndreTiltakApiV1() {
    val database = dependencies.resolve<Database>()
    val tilgangsmaskinClient = dependencies.resolve<TilgangsmaskinClient>()
    val auditClient = dependencies.resolve<ArcSightAuditClient>()
    val pdlApiKlient = dependencies.resolve<PdlApiKlient>()
    val tiltakshistorikkClient = dependencies.resolve<TiltakshistorikkClient>()

    routing {
        authenticate(AZURE_AD_PROVIDER) {
            get("/api/saksbehandling/v1/saker/{sakId}/andre-tiltak") {
                val principal = call.principalMedRolle(Role.SAKSBEHANDLER, Role.BESLUTTER) ?: return@get
                val sakId = call.sakIdParameter() ?: return@get
                val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
                    ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))
                if (!call.sjekkTilgangTilEnhet(principal, sak)) return@get
                if (!call.sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return@get
                if (sak.kildeTilBehandling == KildeTilBehandling.ARENA) {
                    return@get call.respond(HttpStatusCode.NotFound, mapOf("message" to "saken behandles i Arena"))
                }

                val antall = try {
                    val identer = pdlApiKlient.hentFolkeregisteridenter(sak.ansattFnr).getOrThrow()
                    antallAndreTiltak(
                        deltakelser = tiltakshistorikkClient.hentHistorikk(identer),
                        sakId = sakId.toString(),
                        idag = idag(Clock.System),
                    )
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    // Feilmeldinger fra klientene kan inneholde deler av svaret, så detaljene går til team logs.
                    log.error("Oppslag av andre tiltak feilet for sakId={}: {}", sakId, e.javaClass.simpleName)
                    teamLog.error("Oppslag av andre tiltak feilet for sakId={}", sakId, e)
                    return@get call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        mapOf("message" to "tiltakshistorikken er ikke tilgjengelig"),
                    )
                }

                auditClient.loggOppslag(
                    navIdent = principal.navIdent,
                    fnr = sak.ansattFnr,
                    tillatt = true,
                    melding = "Saksbehandler har sett om deltakeren har andre tiltak",
                )
                call.respond(AndreTiltakResponse(antall))
            }
        }
    }
}
