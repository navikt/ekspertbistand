package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.domain.tilDomain
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.lagreAvsluttUtenVedtak
import no.nav.ekspertbistand.saksbehandling.saksstatus
import no.nav.ekspertbistand.saksbehandling.soknadStatus
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.soknad.arbeidsgiverTilgangVarighet
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.util.*
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val lagreSoknadAvsluttetSubtask = "soknad_avsluttet_lagret"

/**
 * Setter saken til `SOKNAD_TRUKKET` eller `SOKNAD_AVVIST`, lagrer tekstene i `soknad_avsluttet_uten_vedtak`,
 * setter søknaden til `trukket` eller `avvist`, og publiserer [EventData.SoknadAvsluttetUtenVedtakLagret]
 * og [EventData.SakOppdatert] til saksloggen. Dette er eneste handler for
 * [EventData.SoknadAvsluttetUtenVedtak]. Brev og varsler lytter på
 * [EventData.SoknadAvsluttetUtenVedtakLagret], så de bare kjører når avslutningen uten vedtak ble lagret. Se `specifications/soknad_trukket_og_avvist.md`.
 *
 * Alt skjer i én transaksjon, så saken og søknaden ikke kan bli uenige. Saken må fortsatt være
 * `UNDER_BEHANDLING` eller `TIL_BESLUTNING`, se [lagreAvsluttUtenVedtak]. Ellers avvises eventen: ingenting
 * lagres, og ingen eventer publiseres. Søknaden oppdateres bare fra `innsendt`.
 */
class LagreSoknadAvsluttetUtenVedtak @OptIn(ExperimentalTime::class) constructor(
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.SoknadAvsluttetUtenVedtak> {
    override val id: String = "Lagre søknad avsluttet uten vedtak"
    override val eventType: KClass<EventData.SoknadAvsluttetUtenVedtak> = EventData.SoknadAvsluttetUtenVedtak::class

    private val idempotencyGuard = idempotencyGuard(database)
    private val log = logger()

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.SoknadAvsluttetUtenVedtak>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, lagreSoknadAvsluttetSubtask)) {
            return success()
        }

        val data = event.data
        val soknadId = try {
            UUID.fromString(data.sakId)
            UUID.fromString(data.soknadId)
        } catch (_: IllegalArgumentException) {
            return unrecoverableError("Ugyldig sakId eller soknadId i SoknadAvsluttetUtenVedtak")
        }
        val arsak = data.arsak

        return transaction(database) {
            try {
                if (lagreAvsluttUtenVedtak(data)) {
                    val oppdatert = SoknadTable.update(
                        where = { (SoknadTable.id eq soknadId) and (SoknadTable.status eq SoknadStatus.innsendt.name) }
                    ) {
                        it[status] = arsak.soknadStatus.name
                        it[arbeidsgiverTilgangTil] = clock.now().plus(arbeidsgiverTilgangVarighet)
                    }
                    if (oppdatert == 0) {
                        log.warn("Søknad {} var ikke innsendt, søknadsstatus endres ikke", soknadId)
                    }
                    publishEventQueue(
                        EventData.SoknadAvsluttetUtenVedtakLagret(
                            sakId = data.sakId,
                            soknadId = data.soknadId,
                            arsak = arsak,
                            tekstDeltaker = data.tekstDeltaker,
                            tekstArbeidsgiver = data.tekstArbeidsgiver,
                            avsluttetAvIdent = data.avsluttetAvIdent,
                            avsluttetAvNavn = data.avsluttetAvNavn,
                            tidspunkt = data.tidspunkt,
                            soknad = if (oppdatert > 0) data.soknad.copy(status = arsak.soknadStatus.tilDomain()) else data.soknad,
                            sak = data.sak.copy(status = arsak.saksstatus.tilDomain()),
                        )
                    )
                    publishEventQueue(
                        EventData.SakOppdatert(
                            sakId = data.sakId,
                            soknadId = data.soknadId,
                            utfortAvRolle = AktorRolle.SAKSBEHANDLER,
                            utfortAvIdent = data.avsluttetAvIdent,
                            notat = arsak.saksloggNotat(),
                            tidspunkt = data.tidspunkt,
                        )
                    )
                } else {
                    log.warn("Sak {} ble ikke avsluttet: saken kan ikke lenger avsluttes", data.sakId)
                }
                idempotencyGuard.guard(event, lagreSoknadAvsluttetSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved lagring av avsluttet søknad", e)
            }
        }
    }

    private fun EventData.SoknadAvsluttetUtenVedtak.Arsak.saksloggNotat(): String = when (this) {
        EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET -> "Søknaden er trukket tilbake"
        EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST -> "Søknaden er avvist"
    }
}
