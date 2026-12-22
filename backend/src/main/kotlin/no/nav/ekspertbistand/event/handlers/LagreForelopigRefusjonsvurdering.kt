package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.refusjon.lagreForelopigRefusjonsvurdering
import no.nav.ekspertbistand.refusjon.fullforRefusjonsvurderingSending
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

/**
 * Lagrer neste versjon av den foreløpige vurderingen og setter kravet til `TIL_BESLUTNING` hvis det er nyeste med `KONTROLLERT`.
 * Publiserer én [EventData.SakOppdatert] til saksloggen når kravet ble endret.
 * Se `specifications/godkjenn_refusjonskrav.md`.
 */
class LagreForelopigRefusjonsvurdering(private val database: Database) : EventHandler<EventData.RefusjonskravSendtTilBeslutter> {
    override val id = "Lagre foreløpig refusjonsvurdering"
    override val eventType: KClass<EventData.RefusjonskravSendtTilBeslutter> = EventData.RefusjonskravSendtTilBeslutter::class
    private val guard = idempotencyGuard(database)
    private val log = LoggerFactory.getLogger(javaClass)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonskravSendtTilBeslutter>): EventHandledResult {
        val data = event.data
        return handterRefusjonsbeslutning(
            database = database,
            guard = guard,
            subtask = "forelopig_refusjonsvurdering_lagret",
            event = event,
            log = log,
            sakId = data.sakId,
            soknadId = data.soknadId,
            refusjonskravId = data.refusjonskravId,
            tidspunkt = data.tidspunkt,
            lagre = { ider ->
                lagreForelopigRefusjonsvurdering(ider.sakId, data, event.id).also { lagret ->
                    fullforRefusjonsvurderingSending(ider.refusjonskravId, event.id, lagret, data.tidspunkt)
                }
            },
            sakslogg = {
                EventData.SakOppdatert(
                    sakId = data.sakId,
                    soknadId = data.soknadId,
                    utfortAvRolle = AktorRolle.SAKSBEHANDLER,
                    utfortAvIdent = data.innstiltAvIdent,
                    notat = when (data.utfall) {
                        RefusjonsutfallDomain.GODKJENN -> "Refusjonskrav sendt til beslutter"
                        RefusjonsutfallDomain.GODKJENN_REDUSERT -> "Refusjonskrav med redusert beløp sendt til beslutter"
                        RefusjonsutfallDomain.AVSLAA -> "Avslag på refusjonskrav sendt til beslutter"
                    },
                    tidspunkt = data.tidspunkt,
                )
            },
        )
    }
}
