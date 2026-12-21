package no.nav.ekspertbistand.soknad

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.dokument.svarMedPdf
import no.nav.ekspertbistand.dokument.utenMellomlagring
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.infrastruktur.TOKENX_PROVIDER
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.saksbehandling.AvsluttUtenVedtakDTO
import no.nav.ekspertbistand.saksbehandling.Mottaker
import no.nav.ekspertbistand.saksbehandling.avsluttUtenVedtakBrevFilnavn
import no.nav.ekspertbistand.saksbehandling.brev
import no.nav.ekspertbistand.saksbehandling.brevdato
import no.nav.ekspertbistand.saksbehandling.hentAvsluttUtenVedtak
import no.nav.ekspertbistand.saksbehandling.hentSakIdForSoknad
import no.nav.ekspertbistand.saksbehandling.hentSaksnummer
import no.nav.ekspertbistand.saksbehandling.somBelop
import no.nav.ekspertbistand.saksbehandling.somBrevdato
import no.nav.ekspertbistand.saksbehandling.tolkSoknadssum
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID

/**
 * Søknaden trukket tilbake eller avvist, og brevet til arbeidsgiver, fra `soknad_avsluttet_uten_vedtak` og
 * søknaden. Slår aldri opp i `event_log` eller Joark. Tilgang som [no.nav.ekspertbistand.vedtaksbrev.VedtaksbrevApi]:
 * søknaden (404), så Altinn (403), så avslutningen uten vedtak (404). Se `specifications/soknad_trukket_og_avvist.md`.
 *
 * Brevet har deltakers navn og fødselsnummer og teksten til arbeidsgiver, så bare soknadId logges.
 */
class AvsluttUtenVedtakArbeidsgiverApi(
    private val database: Database,
    private val altinnTilgangerClient: AltinnTilgangerClient,
    private val dokumentService: DokumentService,
) {
    private val log = logger()

    suspend fun RoutingContext.hentAvsluttet(soknadId: UUID) {
        val (soknad, avsluttet) = hentMedTilgang(soknadId) ?: return
        call.utenMellomlagring()
        call.respond(
            AvsluttUtenVedtakArbeidsgiverDto(
                arsak = avsluttet.arsak,
                dato = avsluttet.brevdato().somBrevdato(),
                deltakerNavn = soknad.ansatt.navn,
                virksomhetsnavn = soknad.virksomhet.virksomhetsnavn,
                soknadssum = tolkSoknadssum(soknad.behovForBistand.estimertKostnad)?.somBelop(),
            )
        )
    }

    suspend fun RoutingContext.hentBrevPdf(soknadId: UUID) {
        val (soknad, avsluttet) = hentMedTilgang(soknadId) ?: return
        val saksnummer = transaction(database) { hentSakIdForSoknad(soknadId)?.let(::hentSaksnummer) }

        val pdf = dokumentService.genererAvsluttUtenVedtakBrevPdf(
            avsluttet.arsak,
            Mottaker.ARBEIDSGIVER,
            avsluttet.brev(soknad, saksnummer, Mottaker.ARBEIDSGIVER),
        )
        log.info("Brev om avslutning uten vedtak vist til arbeidsgiver: soknadId={}", soknadId)

        call.svarMedPdf(avsluttUtenVedtakBrevFilnavn(avsluttet.arsak, Mottaker.ARBEIDSGIVER), pdf, inline = false)
    }

    private suspend fun RoutingContext.hentMedTilgang(soknadId: UUID): Pair<DTO.Soknad, AvsluttUtenVedtakDTO>? {
        val soknad = transaction(database) { findSoknadById(soknadId, filterForArbeidsgiver = true) }
        if (soknad == null) {
            call.respond(HttpStatusCode.NotFound, "søknad ikke funnet")
            return null
        }

        val tilganger = altinnTilgangerClient.hentTilganger(subjectToken)
        if (!tilganger.harTilgang(soknad.virksomhet.virksomhetsnummer)) {
            call.respond(HttpStatusCode.Forbidden, "bruker har ikke tilgang til organisasjon")
            return null
        }

        val avsluttet = transaction(database) { hentSakIdForSoknad(soknadId)?.let(::hentAvsluttUtenVedtak) }
        if (avsluttet == null) {
            call.respond(HttpStatusCode.NotFound, "avslutning uten vedtak ikke funnet")
            return null
        }
        return soknad to avsluttet
    }
}

/** [dato] er brevdatoen. [soknadssum] er beløpet arbeidsgiveren søkte om, formatert som i brevene. */
@Serializable
data class AvsluttUtenVedtakArbeidsgiverDto(
    val arsak: Arsak,
    val dato: String,
    val deltakerNavn: String,
    val virksomhetsnavn: String,
    val soknadssum: String?,
)

suspend fun Application.configureAvsluttUtenVedtakArbeidsgiverApiV1() {
    val api = AvsluttUtenVedtakArbeidsgiverApi(
        database = dependencies.resolve<Database>(),
        altinnTilgangerClient = dependencies.resolve<AltinnTilgangerClient>(),
        dokumentService = dependencies.resolve<DokumentService>(),
    )

    routing {
        authenticate(TOKENX_PROVIDER) {
            route("/api/soknad/v1/{id}/avslutt-uten-vedtak") {
                with(api) {
                    get {
                        val soknadId: UUID = call.pathParameters.getRequired(
                            name = "id",
                            transform = UUID::fromString,
                        ) {
                            call.respond(HttpStatusCode.BadRequest, "ugyldig id")
                            return@get
                        }
                        hentAvsluttet(soknadId)
                    }
                    get("/brev-pdf") {
                        val soknadId: UUID = call.pathParameters.getRequired(
                            name = "id",
                            transform = UUID::fromString,
                        ) {
                            call.respond(HttpStatusCode.BadRequest, "ugyldig id")
                            return@get
                        }
                        hentBrevPdf(soknadId)
                    }
                }
            }
        }
    }
}
