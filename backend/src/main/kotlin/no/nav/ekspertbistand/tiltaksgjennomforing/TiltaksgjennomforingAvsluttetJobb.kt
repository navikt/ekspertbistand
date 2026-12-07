package no.nav.ekspertbistand.tiltaksgjennomforing

import io.ktor.server.application.*
import io.ktor.server.plugins.di.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT
import no.nav.ekspertbistand.infrastruktur.idag
import no.nav.ekspertbistand.infrastruktur.isActiveAndNotTerminating
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime

/**
 * Publiserer [no.nav.ekspertbistand.event.EventData.TiltaksgjennomforingAvsluttet] for saker der
 * sluttdatoen er passert. Tar alle forfalte saker på hver kjøring, så den henter igjen etter nedetid.
 * Alle pods kjører jobben. [avsluttTiltaksgjennomforing] sørger for at bare én publiserer per sak.
 */
@OptIn(ExperimentalTime::class)
class TiltaksgjennomforingAvsluttetJobb(
    private val database: Database,
    private val clock: Clock,
) {
    private val log = logger()

    /** Returnerer antall saker som fikk hendelsen. */
    fun kjor(): Int {
        val saker = transaction(database) { finnSakerMedPassertSluttdato(idag(clock)) }
        var publisert = 0
        for (sak in saker) {
            try {
                val avsluttet = transaction(database) {
                    avsluttTiltaksgjennomforing(sak, SLUTTDATO_PASSERT, null, clock.now())
                }
                if (avsluttet) publisert++
            } catch (e: Exception) {
                log.error("Kunne ikke avslutte tiltaksgjennomføringen for sakId={}", sak.sakId, e)
            }
        }
        log.info("Tiltaksgjennomføring-jobben avsluttet {} av {} saker", publisert, saker.size)
        return publisert
    }

    companion object {
        val INTERVALL = 1.hours
    }
}

@OptIn(ExperimentalTime::class)
fun Application.startTiltaksgjennomforingAvsluttetJobb(parentContext: CoroutineContext) {
    // dependencies.resolve er suspend, så den må kalles i en coroutine (jf. startTiltakshistorikk).
    CoroutineScope(parentContext + Dispatchers.IO.limitedParallelism(1)).launch {
        val jobb = TiltaksgjennomforingAvsluttetJobb(dependencies.resolve<Database>(), Clock.System)
        while (isActiveAndNotTerminating) {
            try {
                jobb.kjor()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                logger().error("Tiltaksgjennomføring-jobben feilet", e)
            }
            delay(TiltaksgjennomforingAvsluttetJobb.INTERVALL)
        }
    }
}
