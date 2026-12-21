package no.nav.ekspertbistand.tiltakshistorikk

import io.ktor.server.application.*
import io.ktor.server.plugins.di.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.nav.ekspertbistand.infrastruktur.idag
import no.nav.ekspertbistand.infrastruktur.isActiveAndNotTerminating
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime

/**
 * Flytter deltakelser fra `KLAR_FOR_OPPSTART` til `GJENNOMFORES` når tiltaksperioden starter.
 * Startdatoen er ingen hendelse i saken, og Valp utleder ingenting selv, så uten denne jobben blir
 * deltakelsen stående som `KLAR_FOR_OPPSTART`.
 *
 * `AVSLUTTET` settes ikke her, men av
 * [no.nav.ekspertbistand.event.handlers.AvsluttDeltakelseITiltakshistorikk] på
 * `TiltaksgjennomforingAvsluttet`.
 */
@OptIn(ExperimentalTime::class)
class TiltakshistorikkStatusjobb(
    private val database: Database,
    private val clock: Clock,
) {
    private val log = logger()

    /** Returnerer antall deltakelser som fikk ny status. */
    fun kjor(): Int = transaction(database) {
        val idag = idag(clock)
        val tidspunkt = clock.now()
        var endret = 0
        for (gjeldende in finnDeltakelserMedUtdatertStatus(idag)) {
            oppdaterStatus(gjeldende, Status.GJENNOMFORES, tidspunkt)
            endret++
        }
        log.info("Tiltakshistorikk-statusjobben oppdaterte {} deltakelser", endret)
        endret
    }

    companion object {
        val INTERVALL = 1.hours
    }
}

/**
 * Starter outbox-polleren og statusjobben. [no.nav.ekspertbistand.main] kaller denne bare i dev til
 * Valp har tatt i bruk topicet.
 */
@OptIn(ExperimentalTime::class)
fun Application.startTiltakshistorikk(parentContext: CoroutineContext) {
    // dependencies.resolve er suspend, så den må kalles i en coroutine (jf. startOebsProsessering).
    CoroutineScope(parentContext + Dispatchers.IO.limitedParallelism(1)).launch {
        val database = dependencies.resolve<Database>()
        val poller = TiltakshistorikkOutboxPoller(database, TiltakshistorikkProducer())
        val statusjobb = TiltakshistorikkStatusjobb(database, Clock.System)

        CoroutineScope(parentContext + Dispatchers.IO.limitedParallelism(1)).launch {
            poller.startProcessing()
        }

        CoroutineScope(parentContext + Dispatchers.IO.limitedParallelism(1)).launch {
            while (isActiveAndNotTerminating) {
                try {
                    statusjobb.kjor()
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    logger().error("Tiltakshistorikk-statusjobben feilet", e)
                }
                delay(TiltakshistorikkStatusjobb.INTERVALL)
            }
        }
    }
}
