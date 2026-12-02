package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.dokdist.Distribusjonstidspunkt
import no.nav.ekspertbistand.dokdist.Distribusjonstype
import no.nav.ekspertbistand.dokdist.DokDistClient
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.publishEventQueue
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val distribuertSubtask = "vedtaksbrev_deltaker_distribuert"

/**
 * Sender vedtaksbrevet til deltakeren med dokdist, når det er journalført av [JournalfoerVedtaksbrevDeltaker].
 * Se `specifications/vedtaksbrev_deltaker.md`.
 *
 * Distribusjonstypen er `VEDTAK`. Dokdist velger kanal ut fra KRR (digitalt eller papirbrev), og lager en
 * oppgave på Min side med eksternt varsel som sier at brevet sendes i posten hvis det ikke blir åpnet.
 * Distribusjonen holdes tilbake til kjernetid. Svarer dokdist 409, er journalposten allerede distribuert, og
 * [DokDistClient] gir bestillingsId fra svaret. Et nytt forsøk gir derfor ikke dobbel utsending.
 *
 * Utsendingen skrives ikke i saksloggen. [EventData.VedtaksbrevDeltakerDistribuert] kvitterer den i eventloggen.
 */
class DistribuerVedtaksbrevDeltaker @OptIn(ExperimentalTime::class) constructor(
    private val dokDistClient: DokDistClient,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.VedtaksbrevDeltakerJournalfoert> {
    override val id: String = "Distribuer vedtaksbrev deltaker"
    override val eventType: KClass<EventData.VedtaksbrevDeltakerJournalfoert> =
        EventData.VedtaksbrevDeltakerJournalfoert::class

    private val idempotencyGuard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.VedtaksbrevDeltakerJournalfoert>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, distribuertSubtask)) {
            return success()
        }

        val data = event.data
        val response = try {
            dokDistClient.distribuerJournalpost(
                journalpostId = data.journalpostId,
                distribusjonstype = Distribusjonstype.VEDTAK,
                distribusjonstidspunkt = Distribusjonstidspunkt.KJERNETID,
            )
        } catch (e: Exception) {
            return transientError("Feil ved distribusjon av vedtaksbrev til deltaker for sak ${data.sakId}", e)
        }

        return transaction(database) {
            try {
                publishEventQueue(
                    EventData.VedtaksbrevDeltakerDistribuert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        journalpostId = data.journalpostId,
                        bestillingsId = response.bestillingsId,
                        tidspunkt = clock.now(),
                    ),
                )
                idempotencyGuard.guard(event, distribuertSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved publisering etter distribusjon av vedtaksbrev til deltaker", e)
            }
        }
    }
}
