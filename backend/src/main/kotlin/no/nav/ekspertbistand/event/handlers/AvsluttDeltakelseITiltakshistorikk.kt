package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import no.nav.ekspertbistand.tiltakshistorikk.hentDeltakelseForOppdatering
import no.nav.ekspertbistand.tiltakshistorikk.oppdaterStatus
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

private const val avsluttDeltakelseSubtask = "tiltakshistorikk_avslutt_deltakelse"

/**
 * Setter deltakelsen i tiltakshistorikken til `AVSLUTTET` når tiltaksgjennomføringen er avsluttet. Se
 * `specifications/tiltaksgjennomforing_avsluttet_konsumenter.md`.
 *
 * Bare `KLAR_FOR_OPPSTART` og `GJENNOMFORES` blir `AVSLUTTET`. En deltakelse som allerede har en
 * sluttilstand, endres ikke.
 *
 * Mangler deltakelsen, har [PubliserDeltakelseTilTiltakshistorikk] ikke registrert den ennå. Hendelsen
 * gjelder bare innvilgede saker med kilde `EKSPERTBISTAND`, og de skal alltid ha en deltakelse. Derfor
 * transient feil og nytt forsøk, ikke suksess.
 */
@OptIn(ExperimentalTime::class)
class AvsluttDeltakelseITiltakshistorikk(
    private val database: Database,
) : EventHandler<EventData.TiltaksgjennomforingAvsluttet> {
    override val id: String = "Avslutt deltakelse i tiltakshistorikk"
    override val eventType: KClass<EventData.TiltaksgjennomforingAvsluttet> =
        EventData.TiltaksgjennomforingAvsluttet::class

    private val idempotencyGuard = idempotencyGuard(database)
    private val log = logger()

    override suspend fun handle(event: Event<EventData.TiltaksgjennomforingAvsluttet>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, avsluttDeltakelseSubtask)) {
            return success()
        }

        val data = event.data
        return transaction(database) {
            try {
                val gjeldende = hentDeltakelseForOppdatering(UUID.fromString(data.sakId))
                if (gjeldende == null) {
                    rollback()
                    return@transaction transientError("Sak ${data.sakId} har ingen deltakelse i tiltakshistorikken ennå")
                }

                if (gjeldende.status in setOf(Status.KLAR_FOR_OPPSTART, Status.GJENNOMFORES)) {
                    oppdaterStatus(gjeldende, Status.AVSLUTTET, data.tidspunkt)
                    log.info("Deltakelse for sak {} avsluttet i tiltakshistorikken ({})", data.sakId, data.arsak)
                } else {
                    log.info("Deltakelse for sak {} har status {} og avsluttes ikke", data.sakId, gjeldende.status)
                }
                idempotencyGuard.guard(event, avsluttDeltakelseSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved avslutning av deltakelse i tiltakshistorikken", e)
            }
        }
    }
}
