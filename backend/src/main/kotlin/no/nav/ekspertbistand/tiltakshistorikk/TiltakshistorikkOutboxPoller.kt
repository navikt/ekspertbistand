package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import no.nav.ekspertbistand.infrastruktur.isActiveAndNotTerminating
import no.nav.ekspertbistand.infrastruktur.logger
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL.ForUpdate
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL.MODE.SKIP_LOCKED
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Publiserer [TiltakshistorikkOutbox] til [DELTAKELSER_TOPIC] i rekkefølge. Samme oppbygning som
 * `OebsOutboxPoller`: én rad per transaksjon, og raden blir PENDING hvis sendingen feiler.
 */
class TiltakshistorikkOutboxPoller(
    private val database: Database,
    private val producer: TiltakshistorikkProducer,
    private val pollInterval: Duration = 5.seconds,
    private val feilBackoff: Duration = 30.seconds,
) {
    private val log = logger()

    suspend fun startProcessing() = withContext(Dispatchers.IO) {
        while (isActiveAndNotTerminating) {
            val publiserte = try {
                drenerNestePending()
            } catch (e: Exception) {
                log.error("Publisering til tiltakshistorikk feilet; raden forblir PENDING og prøves igjen.", e)
                delay(feilBackoff)
                continue
            }

            if (!publiserte) {
                delay(pollInterval)
            }
        }
    }

    private fun drenerNestePending(): Boolean = transaction(database) {
        val eldre = TiltakshistorikkOutbox.alias("eldre")
        val rad = TiltakshistorikkOutbox
            .selectAll()
            .where {
                // Flere pods poller samtidig. Uten denne sjekken kan en pod hoppe over en låst eldre rad
                // og sende en nyere status for samme sak først, så compaction beholder feil status.
                (TiltakshistorikkOutbox.status eq TiltakshistorikkOutboxStatus.PENDING) and notExists(
                    eldre.select(eldre[TiltakshistorikkOutbox.id]).where {
                        (eldre[TiltakshistorikkOutbox.sakId] eq TiltakshistorikkOutbox.sakId) and
                            (eldre[TiltakshistorikkOutbox.status] eq TiltakshistorikkOutboxStatus.PENDING) and
                            (eldre[TiltakshistorikkOutbox.id] less TiltakshistorikkOutbox.id)
                    }
                )
            }
            .orderBy(TiltakshistorikkOutbox.id, SortOrder.ASC)
            .limit(1)
            .forUpdate(ForUpdate(SKIP_LOCKED))
            .firstOrNull()
            ?: return@transaction false

        val id = rad[TiltakshistorikkOutbox.id]
        val sakId = rad[TiltakshistorikkOutbox.sakId]
        val value = rad[TiltakshistorikkOutbox.meldingJson]?.let {
            EkspertbistandDeltakelseMelding.json.encodeToString(it)
        }

        // Kaster ved feil, så transaksjonen ruller tilbake og raden forblir PENDING.
        producer.send(sakId.toString(), value)

        log.info("Publiserte deltakelse for sak {} (outbox-id {}, tombstone={})", sakId, id, value == null)
        TiltakshistorikkOutbox.update({ TiltakshistorikkOutbox.id eq id }) {
            it[status] = TiltakshistorikkOutboxStatus.PUBLISHED
            it[attempts] = rad[attempts] + 1
            it[updatedAt] = CurrentTimestamp
        }
        true
    }
}
