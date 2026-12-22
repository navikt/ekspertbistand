package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.refusjon.avslaRefusjonskrav
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.slf4j.LoggerFactory
import kotlin.time.ExperimentalTime

class AvslaRefusjonskrav(private val database: Database) : EventHandler<EventData.RefusjonskravAvslatt> {
    override val id = "Avslå refusjonskrav"
    override val eventType = EventData.RefusjonskravAvslatt::class
    private val guard = idempotencyGuard(database)
    private val log = LoggerFactory.getLogger(javaClass)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonskravAvslatt>): EventHandledResult {
        val data = event.data
        return handterRefusjonsbeslutning(
            database = database,
            guard = guard,
            subtask = "refusjonskrav_avslatt",
            event = event,
            log = log,
            sakId = data.sakId,
            soknadId = data.soknadId,
            refusjonskravId = data.refusjonskravId,
            tidspunkt = data.tidspunkt,
            lagre = { ider -> avslaRefusjonskrav(ider.sakId, data, event.id) },
            sakslogg = {
                EventData.SakOppdatert(
                    sakId = data.sakId,
                    soknadId = data.soknadId,
                    utfortAvRolle = AktorRolle.BESLUTTER,
                    utfortAvIdent = data.fattetAvIdent,
                    notat = "Refusjonskrav avslått",
                    tidspunkt = data.tidspunkt,
                )
            },
        )
    }
}
