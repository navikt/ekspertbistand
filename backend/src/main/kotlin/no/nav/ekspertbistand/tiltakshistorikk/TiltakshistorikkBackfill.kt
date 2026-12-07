package no.nav.ekspertbistand.tiltakshistorikk

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.event.projections.EventLogProjectionBuilder
import no.nav.ekspertbistand.infrastruktur.idag
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Midlertidig. Registrerer deltakelse for saker som ble innvilget før
 * [no.nav.ekspertbistand.event.handlers.PubliserDeltakelseTilTiltakshistorikk] kom i dev. Filteret og
 * mappingen er kopiert fra handleren. Fjernes når den har gått gjennom `event_log` i dev, sammen med
 * raden i `projection_builder_state`. Se `specifications/tiltakshistorikk_backfill_deltakelser.md`.
 */
@OptIn(ExperimentalTime::class)
class TiltakshistorikkBackfill(
    database: Database,
    private val clock: Clock = Clock.System,
) : EventLogProjectionBuilder(database) {
    override val name = "TiltakshistorikkBackfill"

    override fun handle(event: Event<out EventData>, eventTimestamp: Instant) {
        val data = event.data
        if (data !is EventData.VedtakFattet ||
            data.sak.kildeTilBehandling != SakDomain.KildeTilBehandling.EKSPERTBISTAND ||
            data.utfall != Saksstatus.INNVILGET
        ) {
            return
        }

        val startDato = data.vedtak.tiltaksperiodeFra
        val sluttDato = data.vedtak.tiltaksperiodeTil
        if (startDato == null || sluttDato == null) {
            log.error("Innvilget vedtak for sak {} mangler tiltaksperiode, hopper over", data.sakId)
            return
        }

        val melding = EkspertbistandDeltakelseMelding(
            deltakelseId = data.sakId,
            deltakerFnr = data.soknad.ansatt.fnr,
            virksomhetsnummer = data.soknad.virksomhet.virksomhetsnummer,
            startDato = startDato,
            sluttDato = sluttDato,
            status = statusForPeriode(startDato, sluttDato, idag(clock)),
            opprettetTidspunkt = data.tidspunkt,
            sistEndret = data.tidspunkt,
        )

        transaction(database) {
            if (registrerDeltakelse(melding)) {
                log.info("Backfill: deltakelse for sak {} lagt i outbox med status {}", data.sakId, melding.status)
            }
        }
    }
}
