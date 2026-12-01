package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.refusjon.returnerRefusjonsvurdering
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

/**
 * Lagrer returen og setter kravet tilbake til `KONTROLLERT`. Saksloggen får ikke forklaringen.
 * Publiserer én [EventData.SakOppdatert] til saksloggen når kravet ble endret.
 * Se `specifications/godkjenn_refusjonskrav.md`.
 */
class ReturnerRefusjonsvurdering(private val database: Database) : EventHandler<EventData.RefusjonskravReturnert> {
    override val id = "Returner refusjonsvurdering"
    override val eventType: KClass<EventData.RefusjonskravReturnert> = EventData.RefusjonskravReturnert::class
    private val guard = idempotencyGuard(database)
    private val log = LoggerFactory.getLogger(javaClass)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonskravReturnert>): EventHandledResult {
        val data = event.data
        return handterRefusjonsbeslutning(
            database = database,
            guard = guard,
            subtask = "refusjonsvurdering_returnert",
            event = event,
            log = log,
            sakId = data.sakId,
            soknadId = data.soknadId,
            refusjonskravId = data.refusjonskravId,
            tidspunkt = data.tidspunkt,
            lagre = { ider -> returnerRefusjonsvurdering(ider.sakId, data, event.id) },
            sakslogg = {
                EventData.SakOppdatert(
                    sakId = data.sakId,
                    soknadId = data.soknadId,
                    utfortAvRolle = AktorRolle.BESLUTTER,
                    utfortAvIdent = data.returnertAvIdent,
                    notat = "Refusjonskrav returnert til saksbehandler",
                    tidspunkt = data.tidspunkt,
                )
            },
        )
    }
}
