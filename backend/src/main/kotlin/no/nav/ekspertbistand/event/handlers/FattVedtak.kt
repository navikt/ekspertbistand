package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.*
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.saksbehandling.*
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.*
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

private const val fattVedtakSubtask = "vedtak_fattet"

/**
 * Lagrer vedtaket, setter saken til `INNVILGET` eller `AVSLATT` og publiserer [EventData.VedtakLagret] og
 * [EventData.SakOppdatert] til saksloggen. Se `specifications/beslutter_vedtak.md` og
 * `specifications/vedtak_lagret_event.md`.
 *
 * Status, versjon og habilitet sjekkes på nytt på den låste saken, se
 * [no.nav.ekspertbistand.saksbehandling.beslutningHindring]. Avvises eventen, lagres ingenting, og verken
 * [EventData.VedtakLagret] eller saksloggen får noe. Lagringen, eventene og idempotens-raden skrives i samme
 * transaksjon.
 */
class FattVedtak(
    private val database: Database,
) : EventHandler<EventData.VedtakFattet> {
    override val id: String = "Fatt vedtak"
    override val eventType: KClass<EventData.VedtakFattet> = EventData.VedtakFattet::class

    private val idempotencyGuard = idempotencyGuard(database)
    private val log = logger()

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.VedtakFattet>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, fattVedtakSubtask)) {
            return success()
        }

        val data = event.data
        val soknadId = try {
            UUID.fromString(data.soknadId)
        } catch (_: IllegalArgumentException) {
            return unrecoverableError("Ugyldig soknadId i VedtakFattet")
        }

        return transaction(database) {
            try {
                val sak = lastSakForSoknad(soknadId)
                    ?: return@transaction unrecoverableError("Fant ikke sak for søknad $soknadId ved vedtak")

                val forelopig = hentSisteForelopigVedtakRef(sak.sakId)
                val hindring = beslutningHindring(sak.status, forelopig, data.forelopigVedtakVersjon, data.fattetAvIdent)
                if (hindring != null || forelopig == null) {
                    when (hindring) {
                        BeslutningHindring.INHABIL ->
                            log.error("Vedtak for sak {} ble ikke lagret: beslutter er inhabil", sak.sakId)

                        BeslutningHindring.UGYLDIG_STATUS,
                        BeslutningHindring.FORELOPIG_VEDTAK_ENDRET,
                        null ->
                            log.error("Vedtak for sak {} ble ikke lagret: saken kan ikke lenger besluttes", sak.sakId)
                    }
                    idempotencyGuard.guard(event, fattVedtakSubtask)
                    return@transaction success()
                }

                val vedtakId = fattVedtak(data, event.id, forelopig.id)
                if (vedtakId != null) {
                    publishEventQueue(
                        EventData.VedtakLagret(
                            vedtakId = vedtakId,
                            sakId = data.sakId,
                            soknadId = data.soknadId,
                            forelopigVedtakVersjon = data.forelopigVedtakVersjon,
                            utfall = data.utfall,
                            fattetAvIdent = data.fattetAvIdent,
                            fattetAvNavn = data.fattetAvNavn,
                            tidspunkt = data.tidspunkt,
                            soknad = data.soknad,
                            sak = data.sak,
                            vedtak = data.vedtak,
                        ),
                    )
                    publishEventQueue(
                        EventData.SakOppdatert(
                            sakId = sak.sakId.toString(),
                            soknadId = data.soknadId,
                            utfortAvRolle = AktorRolle.BESLUTTER,
                            utfortAvIdent = data.fattetAvIdent,
                            notat = "Vedtak fattet: ${data.utfall.visningsnavn()}",
                            tidspunkt = data.tidspunkt,
                        )
                    )
                } else {
                    log.error(
                        "Vedtak for sak {} ble ikke lagret: vedtak finnes allerede for saken, det foreløpige vedtaket eller eventen",
                        sak.sakId,
                    )
                }
                idempotencyGuard.guard(event, fattVedtakSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved lagring av vedtak", e)
            }
        }
    }

    private fun Saksstatus.visningsnavn(): String = when (this) {
        Saksstatus.AVSLATT -> "avslått"
        else -> "innvilget"
    }
}
