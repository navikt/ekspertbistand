package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.SakTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.Logger
import java.util.UUID
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Id-ene en refusjonsbeslutning gjelder. */
internal data class RefusjonsbeslutningIder(val sakId: UUID, val soknadId: UUID, val refusjonskravId: UUID)

/**
 * Felles gang for handlerne som lagrer beslutterflyten for refusjonskrav: låser saken, sjekker at sak,
 * søknad og krav henger sammen, kaller [lagre] og publiserer [sakslogg] når kravet ble endret.
 * Lagringen, saksloggen og idempotens-raden skrives i samme transaksjon. Logger bare id-er og resultat.
 * Se `specifications/godkjenn_refusjonskrav.md`.
 */
@OptIn(ExperimentalTime::class)
internal inline fun <reified H : EventHandler<T>, T : EventData> H.handterRefusjonsbeslutning(
    database: Database,
    guard: IdempotencyGuard,
    subtask: String,
    event: Event<T>,
    log: Logger,
    sakId: String,
    soknadId: String,
    refusjonskravId: String,
    tidspunkt: Instant,
    crossinline lagre: JdbcTransaction.(RefusjonsbeslutningIder) -> Boolean,
    crossinline sakslogg: () -> EventData.SakOppdatert,
): EventHandledResult {
    if (guard.isGuarded(event.id, subtask)) return success()
    val eventnavn = event.data::class.simpleName
    val ider = try {
        RefusjonsbeslutningIder(UUID.fromString(sakId), UUID.fromString(soknadId), UUID.fromString(refusjonskravId))
    } catch (_: IllegalArgumentException) {
        return unrecoverableError("Ugyldig id i $eventnavn")
    }
    return transaction(database) {
        try {
            val sak = SakTable.select(SakTable.soknadId).where { SakTable.sakId eq ider.sakId }
                .forUpdate(ForUpdateOption.ForUpdate).singleOrNull()
            if (sak == null || sak[SakTable.soknadId] != ider.soknadId) {
                return@transaction unrecoverableError("Sak eller søknad stemmer ikke i $eventnavn")
            }
            if (guard.isGuarded(event.id, subtask)) return@transaction success()
            if (lagre(ider)) {
                SakTable.update({ SakTable.sakId eq ider.sakId }) { it[sistEndret] = tidspunkt }
                publishEventQueue(sakslogg())
                log.info("{} lagret for refusjonskravId={} på sakId={}", eventnavn, ider.refusjonskravId, ider.sakId)
            } else {
                log.warn(
                    "{} for refusjonskravId={} på sakId={} ble ikke lagret: ikke lenger aktuell",
                    eventnavn, ider.refusjonskravId, ider.sakId,
                )
            }
            guard.guard(event, subtask)
            success()
        } catch (e: Exception) {
            rollback()
            transientError("Feil ved lagring av $eventnavn", e)
        }
    }
}
