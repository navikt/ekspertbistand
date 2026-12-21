package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.SakDomain
import no.nav.ekspertbistand.infrastruktur.datoIOslo
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding
import no.nav.ekspertbistand.tiltakshistorikk.registrerDeltakelse
import no.nav.ekspertbistand.tiltakshistorikk.statusForStartDato
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

private const val tiltakshistorikkSubtask = "tiltakshistorikk_deltakelse"

/**
 * Registrerer deltakelsen i tiltakshistorikken til Team Valp når et innvilget vedtak er lagret. Se
 * `specifications/tiltakshistorikk_deltakelser.md` og kontrakten i `tiltakshistorikk/README.md`.
 *
 * Lytter på [EventData.VedtakLagret], så vedtak som [FattVedtak] avviste, gir ingen melding. Bare saker med kilde
 * [SakDomain.KildeTilBehandling.EKSPERTBISTAND] og utfall [Saksstatus.INNVILGET] sendes. Avslag og Arena-saker gir
 * ingen melding.
 *
 * Startstatusen regnes fra datoen vedtaket ble fattet, ikke dagens dato, så samme vedtak gir samme
 * startstatus hos Valp og i statistikken, også når registreringen prøves på nytt en annen dag.
 *
 * Deltakelsen og outbox-raden skrives i samme transaksjon som idempotensvakten.
 * [no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkStatusjobb] setter `GJENNOMFORES` på
 * startdatoen, og [AvsluttDeltakelseITiltakshistorikk] setter `AVSLUTTET`.
 *
 * Nye sluttilstander på saken (avbrutt, annullert, trukket o.l.) må ta stilling til om deltakelsen
 * skal få ny status i tiltakshistorikken. Valp utleder ingenting selv. Se sjekklisten i
 * `tiltakshistorikk/README.md`.
 */
@OptIn(ExperimentalTime::class)
class PubliserDeltakelseTilTiltakshistorikk(
    private val database: Database,
) : EventHandler<EventData.VedtakLagret> {
    override val id: String = "Publiser deltakelse til tiltakshistorikk"
    override val eventType: KClass<EventData.VedtakLagret> = EventData.VedtakLagret::class

    private val idempotencyGuard = idempotencyGuard(database)
    private val log = logger()

    override suspend fun handle(event: Event<EventData.VedtakLagret>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, tiltakshistorikkSubtask)) {
            return success()
        }

        val data = event.data
        if (data.sak.kildeTilBehandling != SakDomain.KildeTilBehandling.EKSPERTBISTAND ||
            data.utfall != Saksstatus.INNVILGET
        ) {
            idempotencyGuard.guard(event, tiltakshistorikkSubtask)
            return success()
        }

        val startDato = data.vedtak.tiltaksperiodeFra
        val sluttDato = data.vedtak.tiltaksperiodeTil
        if (startDato == null || sluttDato == null) {
            log.error("Innvilget vedtak for sak {} mangler tiltaksperiode", data.sakId)
            return unrecoverableError("Innvilget vedtak for sak ${data.sakId} mangler tiltaksperiode")
        }

        val melding = EkspertbistandDeltakelseMelding(
            deltakelseId = data.sakId,
            deltakerFnr = data.soknad.ansatt.fnr,
            virksomhetsnummer = data.soknad.virksomhet.virksomhetsnummer,
            startDato = startDato,
            sluttDato = sluttDato,
            status = statusForStartDato(startDato, datoIOslo(data.tidspunkt)),
            opprettetTidspunkt = data.tidspunkt,
            sistEndret = data.tidspunkt,
        )

        return transaction(database) {
            try {
                if (registrerDeltakelse(melding)) {
                    log.info("Deltakelse for sak {} lagt i outbox med status {}", data.sakId, melding.status)
                } else {
                    log.info("Sak {} har allerede en deltakelse i tiltakshistorikken", data.sakId)
                }
                idempotencyGuard.guard(event, tiltakshistorikkSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved registrering av deltakelse i tiltakshistorikken", e)
            }
        }
    }
}
