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
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.tilDomain
import no.nav.ekspertbistand.event.domain.tilForelopigUtfall
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.Mottaker
import no.nav.ekspertbistand.saksbehandling.hentVedtakUtfallForEvent
import no.nav.ekspertbistand.saksbehandling.vedtakKanFattes
import no.nav.ekspertbistand.saksbehandling.vedtaksbrev
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val journalfoertSubtask = "vedtaksbrev_deltaker_journalfoert"

/**
 * Tittelen på journalposten, for alle utfall. Dokdist setter den inn i varselet til deltakeren:
 * «Du har fått et vedtak som gjelder {tittel}».
 */
const val VEDTAKSBREV_DELTAKER_TITTEL = "Vedtak om tilskudd til ekspertbistand"

/**
 * Journalfører vedtaksbrevet til deltakeren på personmappen (fødselsnummer), som en utgående og ferdigstilt
 * journalpost, for alle utfall. Se `specifications/vedtaksbrev_deltaker.md`.
 *
 * Brevet bygges bare fra [EventData.VedtakFattet], som i [JournalfoerVedtaksbrevArbeidsgiver], og journalføres
 * bare når [FattVedtak] har lagret vedtaket for samme event. Brevet sladdes ikke, fordi det ligger på
 * personmappen og bare går til deltakeren. Journalposten distribueres ikke her. Innholdet i brevet logges ikke.
 */
class JournalfoerVedtaksbrevDeltaker @OptIn(ExperimentalTime::class) constructor(
    private val dokumentService: DokumentService,
    private val dokArkivClient: DokArkivClient,
    private val fagsakIdService: FagsakIdService,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.VedtakFattet> {
    override val id: String = "Journalfoer vedtaksbrev deltaker"
    override val eventType: KClass<EventData.VedtakFattet> = EventData.VedtakFattet::class

    private val idempotencyGuard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.VedtakFattet>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, journalfoertSubtask)) {
            return success()
        }

        val data = event.data
        val (lagretUtfall, kanFattes) = transaction(database) {
            hentVedtakUtfallForEvent(event.id) to vedtakKanFattes(data)
        }
        if (lagretUtfall == null) {
            return if (kanFattes) {
                transientError("Vedtaket for sak ${data.sakId} er ikke lagret ennå")
            } else {
                unrecoverableError("Vedtaket for sak ${data.sakId} ble avvist, ingen journalføring av vedtaksbrev til deltaker")
            }
        }

        val brevdata = data.vedtaksbrev(Mottaker.DELTAKER)
        val pdf = try {
            dokumentService.genererVedtaksbrevPdf(data.vedtak.utfall.tilForelopigUtfall(), Mottaker.DELTAKER, brevdata)
        } catch (e: Exception) {
            return transientError("Klarte ikke generere vedtaksbrev-PDF til deltaker for sak ${data.sakId}", e)
        }

        val fnr = data.soknad.ansatt.fnr
        val journalpost = try {
            dokArkivClient.opprettOgFerdigstillJournalpost(
                tittel = VEDTAKSBREV_DELTAKER_TITTEL,
                bruker = Bruker.fnr(fnr),
                sak = Sak.FagSak(fagsakIdService.opprettEllerHentFagsakId(soknadId = data.soknadId)),
                eksternReferanseId = "${data.soknadId}-vedtaksbrev-deltaker",
                dokumentPdfAsBytes = pdf,
                journalposttype = JournalpostType.UTGAAENDE,
                avsenderMottaker = AvsenderMottaker.fnr(fnr),
            )
        } catch (e: Exception) {
            return transientError("Feil ved journalføring av vedtaksbrev til deltaker for sak ${data.sakId}", e)
        }

        if (!journalpost.journalpostferdigstilt) {
            return transientError("Journalpost for vedtaksbrev til deltaker for sak ${data.sakId} ikke ferdigstilt")
        }
        val dokumentInfoId = journalpost.dokumenter.firstOrNull()?.dokumentInfoId
            ?: return unrecoverableError("DokArkiv mangler dokumentInfoId")

        return transaction(database) {
            try {
                publishEventQueue(
                    EventData.VedtaksbrevDeltakerJournalfoert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        utfall = data.vedtak.utfall,
                        vedtaksbrev = brevdata.tilDomain(),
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
                        notat = "Vedtaksbrev til deltaker journalført",
                        tidspunkt = clock.now(),
                    ),
                )
                idempotencyGuard.guard(event, journalfoertSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved publisering etter journalføring av vedtaksbrev til deltaker", e)
            }
        }
    }
}
