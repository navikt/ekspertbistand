package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.refusjon.godkjennRefusjonskrav
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

/**
 * Sjekker status, versjon, beslutter og habilitet på nytt, lagrer vedtaket og setter kravet til `GODKJENT`.
 * Publiserer [EventData.RefusjonsvedtakLagret] med brevet og saken fra beslutningen og én [EventData.SakOppdatert]
 * til saksloggen når kravet ble endret, i samme transaksjon som vedtaket. Se `specifications/godkjenn_refusjonskrav.md`.
 */
class GodkjennRefusjonskrav(private val database: Database) : EventHandler<EventData.RefusjonskravGodkjent> {
    override val id = "Godkjenn refusjonskrav"
    override val eventType: KClass<EventData.RefusjonskravGodkjent> = EventData.RefusjonskravGodkjent::class
    private val guard = idempotencyGuard(database)
    private val log = LoggerFactory.getLogger(javaClass)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonskravGodkjent>): EventHandledResult {
        val data = event.data
        return handterRefusjonsbeslutning(
            database = database,
            guard = guard,
            subtask = "refusjonskrav_godkjent",
            event = event,
            log = log,
            sakId = data.sakId,
            soknadId = data.soknadId,
            refusjonskravId = data.refusjonskravId,
            tidspunkt = data.tidspunkt,
            lagre = { ider ->
                val vedtak = godkjennRefusjonskrav(ider.sakId, data, event.id)
                if (vedtak != null) {
                    publishEventQueue(
                        EventData.RefusjonsvedtakLagret(
                            refusjonsvedtakId = vedtak.id,
                            refusjonskravId = data.refusjonskravId,
                            sakId = data.sakId,
                            soknadId = data.soknadId,
                            utfall = data.utfall,
                            godkjentBelop = data.godkjentBelop,
                            innstiltAvIdent = vedtak.vurdering.innstiltAvIdent,
                            innstiltAvNavn = vedtak.vurdering.innstiltAvNavn,
                            innstiltTidspunkt = vedtak.vurdering.sendtTidspunkt,
                            fattetAvIdent = data.fattetAvIdent,
                            fattetAvNavn = data.fattetAvNavn,
                            tidspunkt = data.tidspunkt,
                            brev = data.brev,
                            sak = data.sak,
                        )
                    )
                }
                vedtak != null
            },
            sakslogg = {
                EventData.SakOppdatert(
                    sakId = data.sakId,
                    soknadId = data.soknadId,
                    utfortAvRolle = AktorRolle.BESLUTTER,
                    utfortAvIdent = data.fattetAvIdent,
                    notat = when (data.utfall) {
                        RefusjonsutfallDomain.GODKJENN -> "Refusjonskrav godkjent"
                        RefusjonsutfallDomain.GODKJENN_REDUSERT -> "Refusjonskrav godkjent med redusert beløp"
                        RefusjonsutfallDomain.AVSLAA -> error("Avslag skal bruke RefusjonskravAvslatt")
                    },
                    tidspunkt = data.tidspunkt,
                )
            },
        )
    }
}
