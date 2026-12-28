package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.OebsFakturaStatusDomain
import no.nav.ekspertbistand.event.domain.OebsFakturaStatusDomain.Status
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

/**
 * Skriver saksloggen når VALP melder status på en faktura. Se
 * `specifications/fakturere_oebs_refusjon_godkjent.md`, 2.
 *
 * `FULLT_BETALT` betyr at hele beløpet er sendt til banken, ikke at pengene er på konto hos
 * arbeidsgiver.
 */
class SkrivSaksloggForOebsFakturaStatus(
    private val database: Database,
) : EventHandler<EventData.OebsFakturaStatusMottatt> {
    override val id: String = "Skriv sakslogg for fakturastatus fra OeBS"
    override val eventType: KClass<EventData.OebsFakturaStatusMottatt> =
        EventData.OebsFakturaStatusMottatt::class

    private val idempotencyGuard = idempotencyGuard(database)
    private val subtask = "sakslogg"

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.OebsFakturaStatusMottatt>): EventHandledResult {
        val faktura = event.data.faktura
        return try {
            transaction(database) {
                if (idempotencyGuard.isGuarded(event.id, subtask)) {
                    return@transaction success()
                }
                publishEventQueue(
                    EventData.SakOppdatert(
                        sakId = event.data.sakId,
                        soknadId = event.data.soknadId,
                        utfortAvRolle = AktorRolle.SYSTEM,
                        utfortAvIdent = null,
                        notat = saksloggNotat(faktura),
                        tidspunkt = faktura.statusSistOppdatert,
                    )
                )
                idempotencyGuard.guard(event, subtask)
                success()
            }
        } catch (e: Exception) {
            transientError("Feil ved publisering av sakslogg for fakturastatus fra OeBS", e)
        }
    }
}

internal fun saksloggNotat(faktura: OebsFakturaStatusDomain): String {
    val nr = faktura.fakturanummer
    return when (faktura.status) {
        Status.SENDT -> "Utbetaling til OeBS sendt: $nr"
        Status.IKKE_BETALT -> "Utbetaling til OeBS opprettet: $nr"
        Status.DELVIS_BETALT -> "Utbetaling delvis sendt til banken: $nr"
        Status.FULLT_BETALT -> "Utbetaling sendt til banken: $nr"
        Status.FEILET -> buildString {
            append("Utbetaling til OeBS feilet: $nr")
            faktura.feilMelding?.let { append(". $it") }
            faktura.feilKode?.let { append(" ($it)") }
        }
    }
}
