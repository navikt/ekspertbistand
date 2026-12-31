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
import no.nav.ekspertbistand.event.IdempotencyGuard
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.event.domain.RefusjonsvedtaksbrevDomain
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.domain.tilRefusjonsvurderingsbrevData
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.Metrics
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val refusjonsvedtaksbrevJournalfoertSubtask = "refusjonsvedtaksbrev_journalfoert"

/**
 * Journalfører vedtaksbrevet om godkjent refusjon i arbeidsgivermappa. Se
 * `specifications/journalfor_vedtaksbrev_refusjon.md`.
 */
class JournalfoerRefusjonsvedtaksbrev @OptIn(ExperimentalTime::class) constructor(
    private val dokumentService: DokumentService,
    private val dokArkivClient: DokArkivClient,
    private val fagsakIdService: FagsakIdService,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.RefusjonsvedtakLagret> {
    override val id = "JournalfoerRefusjonsvedtaksbrev"
    override val eventType = EventData.RefusjonsvedtakLagret::class
    private val guard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonsvedtakLagret>): EventHandledResult {
        val data = event.data
        return journalfoerRefusjonsvedtaksbrev(
            event, guard, dokumentService, dokArkivClient, fagsakIdService, database, clock,
            RefusjonsvedtaksbrevKilde(data.refusjonsvedtakId, data.refusjonskravId, data.sakId, data.soknadId, data.brev, data.sak),
        )
    }
}

/**
 * Journalfører avslaget på refusjonskravet i arbeidsgivermappa. Se
 * `specifications/journalfor_vedtaksbrev_refusjon.md`.
 */
class JournalfoerRefusjonsavslagsbrev @OptIn(ExperimentalTime::class) constructor(
    private val dokumentService: DokumentService,
    private val dokArkivClient: DokArkivClient,
    private val fagsakIdService: FagsakIdService,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.RefusjonsavslagLagret> {
    override val id = "JournalfoerRefusjonsavslagsbrev"
    override val eventType = EventData.RefusjonsavslagLagret::class
    private val guard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonsavslagLagret>): EventHandledResult {
        val data = event.data
        return journalfoerRefusjonsvedtaksbrev(
            event, guard, dokumentService, dokArkivClient, fagsakIdService, database, clock,
            RefusjonsvedtaksbrevKilde(data.refusjonsvedtakId, data.refusjonskravId, data.sakId, data.soknadId, data.brev, data.sak),
        )
    }
}

private class RefusjonsvedtaksbrevKilde(
    val refusjonsvedtakId: Long,
    val refusjonskravId: String,
    val sakId: String,
    val soknadId: String,
    val brev: RefusjonsvedtaksbrevDomain,
    val sak: SakDomain,
)

/**
 * Lager arkivkopien bare fra eventen, journalfører den og publiserer [EventData.RefusjonsvedtaksbrevJournalfoert]
 * med det usladdede brevet. Navn og fnr sladdes ved kode 6 og 7, fordi tilgangskontrollen på person ikke gjelder
 * i arbeidsgivermappa. Logger bare id-er.
 */
@OptIn(ExperimentalTime::class)
private suspend inline fun <reified H : EventHandler<T>, T : EventData> H.journalfoerRefusjonsvedtaksbrev(
    event: Event<T>,
    guard: IdempotencyGuard,
    dokumentService: DokumentService,
    dokArkivClient: DokArkivClient,
    fagsakIdService: FagsakIdService,
    database: Database,
    clock: Clock,
    kilde: RefusjonsvedtaksbrevKilde,
): EventHandledResult {
    if (guard.isGuarded(event.id, refusjonsvedtaksbrevJournalfoertSubtask)) return success()
    val orgnr = kilde.brev.arbeidsgiver.orgnr
    val journalpost = try {
        val pdf = dokumentService.genererRefusjonsvurderingsbrevPdf(
            kilde.brev.arkivkopi(kilde.sak.adressebeskyttelse).tilRefusjonsvurderingsbrevData(),
        )
        dokArkivClient.opprettOgFerdigstillJournalpost(
            tittel = when (kilde.brev.utfall) {
                RefusjonsutfallDomain.GODKJENN,
                RefusjonsutfallDomain.GODKJENN_REDUSERT -> "Vedtak om refusjon av tilskudd til ekspertbistand"
                RefusjonsutfallDomain.AVSLAA -> "Avslag på refusjonskrav for tilskudd til ekspertbistand"
            },
            bruker = Bruker.orgnr(orgnr),
            sak = Sak.FagSak(fagsakIdService.opprettEllerHentFagsakId(soknadId = kilde.soknadId)),
            eksternReferanseId = "${kilde.soknadId}-refusjonsvedtak-${kilde.refusjonsvedtakId}",
            dokumentPdfAsBytes = pdf,
            journalposttype = JournalpostType.UTGAAENDE,
            avsenderMottaker = AvsenderMottaker.orgnr(orgnr),
        )
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        return transientError("Kunne ikke journalføre vedtaksbrev om refusjon for sak ${kilde.sakId}", e)
    }
    if (!journalpost.journalpostferdigstilt) {
        return transientError("Journalpost for vedtaksbrev om refusjon til sak ${kilde.sakId} ikke ferdigstilt")
    }
    val dokumentInfoId = journalpost.dokumenter.firstOrNull()?.dokumentInfoId
        ?: return unrecoverableError("Journalpost for vedtaksbrev om refusjon mangler dokumentInfoId")

    return transaction(database) {
        try {
            if (!guard.isGuarded(event.id, refusjonsvedtaksbrevJournalfoertSubtask)) {
                val tidspunkt = clock.now()
                publishEventQueue(
                    EventData.RefusjonsvedtaksbrevJournalfoert(
                        refusjonsvedtakId = kilde.refusjonsvedtakId,
                        refusjonskravId = kilde.refusjonskravId,
                        sakId = kilde.sakId,
                        soknadId = kilde.soknadId,
                        brev = kilde.brev,
                        sak = kilde.sak,
                        journalpostId = journalpost.journalpostId,
                        dokumentInfoId = dokumentInfoId,
                        tidspunkt = tidspunkt,
                    )
                )
                publishEventQueue(
                    EventData.SakOppdatert(
                        sakId = kilde.sakId,
                        soknadId = kilde.soknadId,
                        utfortAvRolle = AktorRolle.SYSTEM,
                        utfortAvIdent = null,
                        notat = "Vedtaksbrev om refusjon journalført",
                        tidspunkt = tidspunkt,
                    )
                )
                guard.guard(event, refusjonsvedtaksbrevJournalfoertSubtask)
                Metrics.meterRegistry.counter("refusjon_vedtaksbrev_journalfoert_total").increment()
            }
            success()
        } catch (e: Exception) {
            rollback()
            transientError("Feil ved publisering etter journalføring av vedtaksbrev om refusjon", e)
        }
    }
}
