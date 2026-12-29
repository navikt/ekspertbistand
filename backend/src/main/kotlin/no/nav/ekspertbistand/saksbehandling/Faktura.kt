package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.soknad.SoknadTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.datetime.date
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import java.util.UUID
import kotlin.time.ExperimentalTime

/**
 * Fakturaen til OeBS for et godkjent refusjonsvedtak, én rad per vedtak. Speiler `sak_faktura` fra V52.
 * [periodeTil] er inklusiv, som tiltaksperioden. Se `specifications/fakturere_oebs_refusjon_godkjent.md`.
 */
@OptIn(ExperimentalTime::class)
object SakFakturaTable : Table("sak_faktura") {
    val id = long("id").autoIncrement()
    val sakId = javaUUID("sak_id")
    val refusjonsvedtakId = long("refusjonsvedtak_id")
    val bestillingsnummer = text("bestillingsnummer")
    val fakturanummer = text("fakturanummer")
    val belop = integer("belop")
    val periodeFra = date("periode_fra")
    val periodeTil = date("periode_til")
    val gjorOppBestilling = bool("gjor_opp_bestilling")
    val eventId = long("event_id")
    val opprettet = timestamp("opprettet").defaultExpression(CurrentTimestamp)

    override val primaryKey = PrimaryKey(id)
}

/** Bestillingen fakturaen gjelder, og det vi trenger fra sak og søknad for å fakturere. */
data class FakturaGrunnlag(
    val soknadId: UUID,
    val virksomhetsnummer: String,
    val bestillinger: List<Bestilling>,
) {
    data class Bestilling(
        val bestillingsnummer: String,
        val belop: Int,
        val periodeFra: LocalDate,
        val periodeTil: LocalDate,
    )
}

/** Grunnlaget for å fakturere på saken med [sakId], eller null når saken ikke finnes. Må kalles i en transaksjon. */
fun hentFakturaGrunnlag(sakId: UUID): FakturaGrunnlag? {
    val sak = SakTable
        .join(SoknadTable, JoinType.INNER, SakTable.soknadId, SoknadTable.id)
        .select(SakTable.soknadId, SoknadTable.virksomhetsnummer)
        .where { SakTable.sakId eq sakId }
        .singleOrNull()
        ?: return null
    val bestillinger = SakBestillingTable
        .select(
            SakBestillingTable.bestillingsnummer,
            SakBestillingTable.belop,
            SakBestillingTable.periodeFra,
            SakBestillingTable.periodeTil,
        )
        .where { SakBestillingTable.sakId eq sakId }
        .map {
            FakturaGrunnlag.Bestilling(
                bestillingsnummer = it[SakBestillingTable.bestillingsnummer],
                belop = it[SakBestillingTable.belop],
                periodeFra = it[SakBestillingTable.periodeFra],
                periodeTil = it[SakBestillingTable.periodeTil],
            )
        }
    return FakturaGrunnlag(
        soknadId = sak[SakTable.soknadId],
        virksomhetsnummer = sak[SoknadTable.virksomhetsnummer],
        bestillinger = bestillinger,
    )
}

/** Om refusjonsvedtaket allerede har en faktura. Må kalles i en pågående transaksjon. */
fun fakturaFinnesForRefusjonsvedtak(refusjonsvedtakId: Long): Boolean =
    !SakFakturaTable.select(SakFakturaTable.id)
        .where { SakFakturaTable.refusjonsvedtakId eq refusjonsvedtakId }
        .empty()

/**
 * Lagrer fakturaen for refusjonsvedtaket. `refusjonsvedtak_id UNIQUE` stopper en ny faktura for samme vedtak.
 * Må kalles i en pågående transaksjon.
 */
fun lagreFaktura(
    sakId: UUID,
    refusjonsvedtakId: Long,
    bestilling: FakturaGrunnlag.Bestilling,
    fakturanummer: String,
    belop: Int,
    gjorOppBestilling: Boolean,
    eventId: Long,
) {
    SakFakturaTable.insert {
        it[SakFakturaTable.sakId] = sakId
        it[SakFakturaTable.refusjonsvedtakId] = refusjonsvedtakId
        it[bestillingsnummer] = bestilling.bestillingsnummer
        it[SakFakturaTable.fakturanummer] = fakturanummer
        it[SakFakturaTable.belop] = belop
        it[periodeFra] = bestilling.periodeFra
        it[periodeTil] = bestilling.periodeTil
        it[SakFakturaTable.gjorOppBestilling] = gjorOppBestilling
        it[SakFakturaTable.eventId] = eventId
    }
}
