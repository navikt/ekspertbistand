package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.dokarkiv.AvsenderMottaker
import no.nav.ekspertbistand.dokarkiv.Bruker
import no.nav.ekspertbistand.dokarkiv.DokArkivClient
import no.nav.ekspertbistand.dokarkiv.FagsakIdService
import no.nav.ekspertbistand.dokarkiv.JournalpostType
import no.nav.ekspertbistand.dokarkiv.Sak
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.Mottaker
import no.nav.ekspertbistand.saksbehandling.avsluttUtenVedtakBrev
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val journalfoertSubtask = "avslutt_uten_vedtak_brev_deltaker_journalfoert"

/** Tittelen på journalposten. Den samme brukes for brevet til arbeidsgiveren. */
fun avsluttUtenVedtakBrevTittel(arsak: Arsak): String = when (arsak) {
    Arsak.SOKNAD_TRUKKET -> "Søknad om ekspertbistand er trukket tilbake"
    Arsak.SOKNAD_AVVIST -> "Søknad om ekspertbistand er avvist"
}

/**
 * Journalfører brevet om søknad trukket tilbake eller avvist til deltakeren på personmappen (fødselsnummer), som
 * en utgående og ferdigstilt journalpost. Se `specifications/soknad_trukket_og_avvist.md`.
 *
 * Lytter på [EventData.SoknadAvsluttetUtenVedtakLagret], som bare publiseres når avslutningen er lagret, og
 * bygger brevet bare fra den. Brevet sladdes ikke, fordi det ligger på personmappen og bare går til deltakeren.
 * Journalposten distribueres ikke her. Innholdet i brevet logges ikke.
 */
class JournalfoerAvsluttUtenVedtakBrevDeltaker @OptIn(ExperimentalTime::class) constructor(
    private val dokumentService: DokumentService,
    private val dokArkivClient: DokArkivClient,
    private val fagsakIdService: FagsakIdService,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.SoknadAvsluttetUtenVedtakLagret> {
    override val id: String = "Journalfoer brev om avslutning uten vedtak til deltaker"
    override val eventType: KClass<EventData.SoknadAvsluttetUtenVedtakLagret> =
        EventData.SoknadAvsluttetUtenVedtakLagret::class

    private val idempotencyGuard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.SoknadAvsluttetUtenVedtakLagret>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, journalfoertSubtask)) {
            return success()
        }

        val data = event.data
        val pdf = try {
            dokumentService.genererAvsluttUtenVedtakBrevPdf(
                data.arsak,
                Mottaker.DELTAKER,
                data.avsluttUtenVedtakBrev(Mottaker.DELTAKER),
            )
        } catch (e: Exception) {
            return transientError("Klarte ikke generere brev-PDF om avslutning uten vedtak til deltaker for sak ${data.sakId}", e)
        }

        val fnr = data.soknad.ansatt.fnr
        val journalpost = try {
            dokArkivClient.opprettOgFerdigstillJournalpost(
                tittel = avsluttUtenVedtakBrevTittel(data.arsak),
                bruker = Bruker.fnr(fnr),
                sak = Sak.FagSak(fagsakIdService.opprettEllerHentFagsakId(soknadId = data.soknadId)),
                eksternReferanseId = "${data.soknadId}-avslutt-uten-vedtak-brev-deltaker",
                dokumentPdfAsBytes = pdf,
                journalposttype = JournalpostType.UTGAAENDE,
                avsenderMottaker = AvsenderMottaker.fnr(fnr),
            )
        } catch (e: Exception) {
            return transientError("Feil ved journalføring av brev om avslutning uten vedtak til deltaker for sak ${data.sakId}", e)
        }

        if (!journalpost.journalpostferdigstilt) {
            return transientError("Journalpost for brev om avslutning uten vedtak til deltaker for sak ${data.sakId} ikke ferdigstilt")
        }
        val dokumentInfoId = journalpost.dokumenter.firstOrNull()?.dokumentInfoId
            ?: return unrecoverableError("DokArkiv mangler dokumentInfoId")

        return transaction(database) {
            try {
                publishEventQueue(
                    EventData.AvsluttUtenVedtakBrevDeltakerJournalfoert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        arsak = data.arsak,
                        journalpostId = journalpost.journalpostId,
                        dokumentInfoId = dokumentInfoId,
                        tidspunkt = clock.now(),
                    ),
                )
                publishEventQueue(
                    EventData.SakOppdatert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        utfortAvRolle = AktorRolle.SYSTEM,
                        utfortAvIdent = null,
                        notat = "Brev til deltaker journalført",
                        tidspunkt = clock.now(),
                    ),
                )
                idempotencyGuard.guard(event, journalfoertSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved publisering etter journalføring av brev om avslutning uten vedtak til deltaker", e)
            }
        }
    }
}
