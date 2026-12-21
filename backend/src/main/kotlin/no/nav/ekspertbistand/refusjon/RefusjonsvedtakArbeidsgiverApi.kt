package no.nav.ekspertbistand.refusjon

import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.dokument.svarMedPdf
import no.nav.ekspertbistand.dokument.utenMellomlagring
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.saksbehandling.VedtaksbrevData
import no.nav.ekspertbistand.saksbehandling.hentInnvilgetTilsagn
import no.nav.ekspertbistand.saksbehandling.hentSakIdForSoknad
import no.nav.ekspertbistand.saksbehandling.hentSaksnummer
import no.nav.ekspertbistand.saksbehandling.refusjonsvurderingsbrevData
import no.nav.ekspertbistand.soknad.DTO
import no.nav.ekspertbistand.soknad.findSoknadById
import no.nav.ekspertbistand.soknad.subjectToken
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class RefusjonsvedtakArbeidsgiverApi(
    private val database: Database,
    private val altinnTilgangerClient: AltinnTilgangerClient,
    private val dokumentService: DokumentService,
) {
    private val log = logger()

    suspend fun RoutingContext.hentVedtak(soknadId: UUID) {
        val (_, vedtak) = hentMedTilgang(soknadId) ?: return
        call.utenMellomlagring()
        call.respond(
            RefusjonsvedtakArbeidsgiverDto(
                utfall = vedtak.utfall,
                godkjentBelopKroner = vedtak.godkjentBelopOre / 100,
                vedtaksdato = vedtak.fattetTidspunkt.toLocalDateTime(TimeZone.of("Europe/Oslo")).date.toString(),
                begrunnelseArbeidsgiver = vedtak.begrunnelseArbeidsgiver,
            )
        )
    }

    suspend fun RoutingContext.hentBrevutkastPdf(soknadId: UUID) {
        val (soknad, vedtak) = hentMedTilgang(soknadId) ?: return
        val sak = transaction(database) {
            hentSakIdForSoknad(soknadId)?.let { sakId ->
                hentInnvilgetTilsagn(sakId)?.let { tilsagn -> hentSaksnummer(sakId) to tilsagn }
            }
        }
        if (sak == null) {
            call.respond(HttpStatusCode.NotFound, "tilsagn ikke funnet")
            return
        }
        val (saksnummer, tilsagn) = sak
        val data = refusjonsvurderingsbrevData(
            saksnummer = saksnummer,
            deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
            arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                navn = soknad.virksomhet.virksomhetsnavn,
                orgnr = soknad.virksomhet.virksomhetsnummer,
            ),
            ekspert = VedtaksbrevData.Ekspert(navn = soknad.ekspert.navn, virksomhet = soknad.ekspert.virksomhet),
            tilsagn = tilsagn,
            kravBelopKroner = (vedtak.kravBelopOre / 100).toInt(),
            godkjentBelopKroner = (vedtak.godkjentBelopOre / 100).toInt(),
            utfall = vedtak.utfall,
            begrunnelseArbeidsgiver = vedtak.begrunnelseArbeidsgiver,
            navEnhet = null,
            saksbehandler = vedtak.saksbehandlerNavn,
            dato = vedtak.fattetTidspunkt.toLocalDateTime(TimeZone.of("Europe/Oslo")).date,
            fattet = true,
        )
        val pdf = try {
            dokumentService.genererRefusjonsvurderingsbrevPdf(data)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            log.warn("Kunne ikke lage refusjonsbrevutkast for soknadId={}: {}", soknadId, e.javaClass.simpleName)
            call.respond(HttpStatusCode.ServiceUnavailable, "kunne ikke lage brevutkast")
            return
        }
        call.svarMedPdf("vedtak-refusjon.pdf", pdf, inline = false)
    }

    private suspend fun RoutingContext.hentMedTilgang(
        soknadId: UUID,
    ): Pair<DTO.Soknad, RefusjonsvedtakArbeidsgiver>? {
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
        val vedtak = transaction(database) { hentRefusjonsvedtakForArbeidsgiver(soknadId) }
        if (vedtak == null) {
            call.respond(HttpStatusCode.NotFound, "refusjonsvedtak ikke funnet")
            return null
        }
        return soknad to vedtak
    }
}

@Serializable
data class RefusjonsvedtakArbeidsgiverDto(
    val utfall: Refusjonsutfall,
    val godkjentBelopKroner: Long,
    val vedtaksdato: String,
    val begrunnelseArbeidsgiver: String?,
)
