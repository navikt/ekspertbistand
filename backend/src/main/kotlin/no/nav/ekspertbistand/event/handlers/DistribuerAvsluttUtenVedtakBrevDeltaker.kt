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

private const val distribuertSubtask = "avslutt_uten_vedtak_brev_deltaker_distribuert"

/**
 * Sender brevet om søknad trukket tilbake eller avvist til deltakeren med dokdist, når det er journalført av
 * [JournalfoerAvsluttUtenVedtakBrevDeltaker]. Se `specifications/soknad_trukket_og_avvist.md`.
 *
 * Distribusjonstypen er `ANNET`, fordi brevet ikke er et vedtak (Anders, 2026-12-10). Ellers som
 * [DistribuerVedtaksbrevDeltaker]: distribusjonen holdes tilbake til kjernetid, og svarer dokdist 409, er
 * journalposten allerede distribuert, så et nytt forsøk gir ikke dobbel utsending.
 *
 * Utsendingen skrives ikke i saksloggen. [EventData.AvsluttUtenVedtakBrevDeltakerDistribuert] kvitterer den i
 * eventloggen.
 */
class DistribuerAvsluttUtenVedtakBrevDeltaker @OptIn(ExperimentalTime::class) constructor(
    private val dokDistClient: DokDistClient,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.AvsluttUtenVedtakBrevDeltakerJournalfoert> {
    override val id: String = "Distribuer brev om avslutning uten vedtak til deltaker"
    override val eventType: KClass<EventData.AvsluttUtenVedtakBrevDeltakerJournalfoert> =
        EventData.AvsluttUtenVedtakBrevDeltakerJournalfoert::class

    private val idempotencyGuard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.AvsluttUtenVedtakBrevDeltakerJournalfoert>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, distribuertSubtask)) {
            return success()
        }

        val data = event.data
        val response = try {
            dokDistClient.distribuerJournalpost(
                journalpostId = data.journalpostId,
                distribusjonstype = Distribusjonstype.ANNET,
                distribusjonstidspunkt = Distribusjonstidspunkt.KJERNETID,
            )
        } catch (e: Exception) {
            return transientError("Feil ved distribusjon av brev om avslutning uten vedtak til deltaker for sak ${data.sakId}", e)
        }

        return transaction(database) {
            try {
                publishEventQueue(
                    EventData.AvsluttUtenVedtakBrevDeltakerDistribuert(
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
                transientError("Feil ved publisering etter distribusjon av brev om avslutning uten vedtak til deltaker", e)
            }
        }
    }
}
