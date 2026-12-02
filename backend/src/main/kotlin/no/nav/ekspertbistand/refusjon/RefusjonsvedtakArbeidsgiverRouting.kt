package no.nav.ekspertbistand.refusjon

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.infrastruktur.TOKENX_PROVIDER
import no.nav.ekspertbistand.soknad.getRequired
import org.jetbrains.exposed.v1.jdbc.Database
import java.util.UUID

suspend fun Application.configureRefusjonsvedtakArbeidsgiverApiV1() {
    val api = RefusjonsvedtakArbeidsgiverApi(
        database = dependencies.resolve<Database>(),
        altinnTilgangerClient = dependencies.resolve<AltinnTilgangerClient>(),
        dokumentService = dependencies.resolve<DokumentService>(),
    )
    routing {
        authenticate(TOKENX_PROVIDER) {
            route("/api/soknad/v1/{id}/refusjon/vedtak") {
                with(api) {
                    get {
                        val soknadId = call.pathParameters.getRequired(name = "id", transform = UUID::fromString) {
                            call.respond(HttpStatusCode.BadRequest, "ugyldig id")
                            return@get
                        }
                        hentVedtak(soknadId)
                    }
                    get("/brevutkast-pdf") {
                        val soknadId = call.pathParameters.getRequired(name = "id", transform = UUID::fromString) {
                            call.respond(HttpStatusCode.BadRequest, "ugyldig id")
                            return@get
                        }
                        hentBrevutkastPdf(soknadId)
                    }
                }
            }
        }
    }
}
