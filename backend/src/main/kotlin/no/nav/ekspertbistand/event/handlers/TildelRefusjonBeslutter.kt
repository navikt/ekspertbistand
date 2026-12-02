package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.refusjon.tildelRefusjonBeslutter
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

/**
 * Setter beslutter på kravet hvis det er nyeste med `TIL_BESLUTNING`, eventen er nyere og beslutteren er habil.
 * Publiserer én [EventData.SakOppdatert] til saksloggen når kravet ble endret.
 * Se `specifications/godkjenn_refusjonskrav.md`.
 */
class TildelRefusjonBeslutter(private val database: Database) : EventHandler<EventData.RefusjonskravTildeltBeslutter> {
    override val id = "Tildel refusjon beslutter"
    override val eventType: KClass<EventData.RefusjonskravTildeltBeslutter> = EventData.RefusjonskravTildeltBeslutter::class
    private val guard = idempotencyGuard(database)
    private val log = LoggerFactory.getLogger(javaClass)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonskravTildeltBeslutter>): EventHandledResult {
        val data = event.data
        return handterRefusjonsbeslutning(
            database = database,
            guard = guard,
            subtask = "refusjon_beslutter_tildelt",
            event = event,
            log = log,
            sakId = data.sakId,
            soknadId = data.soknadId,
            refusjonskravId = data.refusjonskravId,
            tidspunkt = data.tidspunkt,
            lagre = { ider -> tildelRefusjonBeslutter(ider.sakId, data, event.id) },
            sakslogg = {
                EventData.SakOppdatert(
                    sakId = data.sakId,
                    soknadId = data.soknadId,
                    utfortAvRolle = AktorRolle.BESLUTTER,
                    utfortAvIdent = data.beslutterIdent,
                    notat = "Beslutter tildelt refusjonskrav",
                    tidspunkt = data.tidspunkt,
                )
            },
        )
    }
}
