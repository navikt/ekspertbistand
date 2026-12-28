package no.nav.ekspertbistand.event

import kotlinx.serialization.json.Json
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL.ForUpdate
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL.MODE.SKIP_LOCKED
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.*
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.json.json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime


/**
 * EventQueue is a simple event queue and log implementation using Exposed.
 *
 * Responsibilities:
 * - publish: Add new events to the queue.
 * - poll: Fetch the next pending event for processing (non-blocking, returns null if none).
 * - finalize: Mark an event as completed or failed, move it to the event log, and remove from the queue.
 *
 * Event lifecycle:
 * 1. publishEventQueue(ev) -> Event is stored in the queue (Events table).
 * 2. poll() -> Fetches the next PENDING (or abandoned) event and marks it PROCESSING.
 * 3. finalize(id, success) -> Moves event to EventLog table as COMPLETED or FAILED, deletes from queue.
 *
 * Concurrency:
 * - poll uses SKIP LOCKED to avoid race conditions when multiple workers fetch events.
 * - finalize is idempotent: if event is already moved to log, does nothing.
 *
 * Usage:
 *   // Publisering krever en transaksjon:
 *   transaction { publishEventQueue(event) }
 *   val event = EventQueue.poll()
 *   EventQueue.finalize(event.id, success)
 *
 * Publisering skjer via [publishEventQueue] — dette er eneste vei inn i køen.
 * Skriv aldri til [QueuedEvents] direkte.
 */
object EventQueue {
    val abandonedTimeout = 1.minutes

    /**
     * Polls the next pending event for processing.
     * Marks the event as PROCESSING and increments attempt count.
     * Uses SKIP LOCKED to avoid contention with other pollers.
     */
    @OptIn(ExperimentalTime::class)
    fun poll(clock: Clock = Clock.System): QueuedEvent? {
        return transaction {
            val row = QueuedEvents
                .selectAll()
                .where {
                    QueuedEvents.status eq ProcessingStatus.PENDING
                }
                .orWhere {
                    QueuedEvents.status eq ProcessingStatus.PROCESSING and QueuedEvents.updatedAt.less(
                        clock.now().minus(abandonedTimeout)
                    )
                }
                .orderBy(QueuedEvents.id, SortOrder.ASC)
                .limit(1)
                .forUpdate(ForUpdate(SKIP_LOCKED))
                .firstOrNull()


            row?.let { r ->
                QueuedEvents.update({ QueuedEvents.id eq r[QueuedEvents.id] }) { up ->
                    up[status] = ProcessingStatus.PROCESSING
                    up[updatedAt] = CurrentTimestamp
                    up[attempts] = r[attempts] + 1
                }
                r.tilQueuedEvent()
            }
        }
    }

    /**
     * Finalizes processing of an event.
     * Moves the event from the queue to the event log with the given status.
     * If the event is not found in the queue, it checks if it's already in the log (idempotent).
     */
    @OptIn(ExperimentalTime::class)
    fun finalize(
        id: Long,
        errorResults: List<EventHandledResult.UnrecoverableError> = emptyList()
    ) = transaction {
        val event = QueuedEvents
            .selectAll()
            .where {
                QueuedEvents.id eq id
            }.firstOrNull()

        if (event == null) {
            // Already processed? Do nothing (idempotent)
            val alreadyMoved = EventLog
                .selectAll()
                .where {
                    EventLog.id eq id
                }.firstOrNull() != null
            if (alreadyMoved) {
                return@transaction
            } else {
                error("Event with id $id not found")
            }
        }

        EventLog.insert {
            it[EventLog.id] = event[QueuedEvents.id]
            it[eventData] = event[QueuedEvents.eventData]
            it[EventLog.aggregateRootId] = event[QueuedEvents.aggregateRootId]
            if (errorResults.isEmpty()) {
                it[status] = ProcessingStatus.COMPLETED
            } else {
                it[status] = ProcessingStatus.COMPLETED_WITH_ERRORS
                it[errors] = errorResults
            }
            it[attempts] = event[QueuedEvents.attempts]
            it[createdAt] = event[QueuedEvents.createdAt]
            it[updatedAt] = CurrentTimestamp
        }

        QueuedEvents.deleteWhere { QueuedEvents.id eq id }
    }
}


/**
 * Publiserer eventet i kallerens pågående transaksjon — commiter og rulles tilbake med den.
 *
 * Receiveren er ikke dekorasjon, den er håndhevelsen: funksjonen finnes ikke utenfor en
 * `transaction { }`-blokk, så publisering uten transaksjon er en kompileringsfeil. Kallere som
 * ikke har en transaksjon åpner en selv — da står skrivingen synlig på kallstedet i stedet for
 * å være skjult inne i køen.
 *
 * Skriv aldri til [QueuedEvents] direkte; denne funksjonen er eneste vei inn i køen.
 */
fun JdbcTransaction.publishEventQueue(ev: EventData): QueuedEvent {
    // Må tas før insert deler ut id-en, se lesegrenseForProjeksjoner.
    exec("SELECT pg_advisory_xact_lock_shared($PUBLISERINGSLAAS)")
    return QueuedEvents.insertReturning {
        it[eventData] = ev
        it[aggregateRootId] = ev.aggregateRootId
    }.first().tilQueuedEvent()
}


private const val PUBLISERINGSLAAS = "776, 0"

/**
 * Høyeste id en projeksjon kan lese til og med. Projeksjoner skal ikke forbi den eldste hendelsen i køen,
 * fordi den havner i [EventLog] senere. Hull i id-ene uten rad i køen blir aldri fylt.
 *
 * En publisering som ikke er committet har fått en id, men synes ikke i køen. Derfor kreves publiseringslåsen
 * eksklusivt, og funksjonen gir `null` når en publisering er underveis. Låsen holdes ut transaksjonen, så kall
 * funksjonen i en egen, kort transaksjon.
 *
 * Grensen må leses i én setning, så [EventQueue.finalize] ikke kan flytte en rad mellom de to oppslagene.
 */
fun JdbcTransaction.lesegrenseForProjeksjoner(): Long? {
    val fikkLaas = exec("SELECT pg_try_advisory_xact_lock($PUBLISERINGSLAAS)") { rs ->
        rs.next()
        rs.getBoolean(1)
    }!!
    if (!fikkLaas) return null

    return exec(
        """
        SELECT COALESCE(
            (SELECT min(id) - 1 FROM event_queue),
            (SELECT max(id) FROM event_log),
            0
        )
        """.trimIndent()
    ) { rs ->
        rs.next()
        rs.getLong(1)
    }!!
}


/**
 * Underliggende tabell for [EventQueue].
 *
 * Skriv aldri til denne tabellen direkte — bruk [publishEventQueue].
 * Tabellen er offentlig fordi lesere som `AppMetrics` og `EventManager.cleanupFinalizedEvents` trenger
 * tilgang, men enhver innsetting skal gå gjennom [publishEventQueue] slik at køens invarianter
 * håndheves ett sted.
 */
@OptIn(ExperimentalTime::class)
object QueuedEvents : Table("event_queue") {
    val id = long("id").autoIncrement()
    val eventData = json<EventData>("event_json", Json)
    val aggregateRootId = text("aggregate_root_id")
    val status = enumeration<ProcessingStatus>("status").default(ProcessingStatus.PENDING)
    val attempts = integer("attempts").default(0)
    val createdAt = timestamp("created_at").defaultExpression(CurrentTimestamp)
    val updatedAt = timestamp("updated_at").defaultExpression(CurrentTimestamp)

    override val primaryKey = PrimaryKey(id)

    init {
        index("statusOppdatert", isUnique = false, status, updatedAt, id)
    }
}

@OptIn(ExperimentalTime::class)
data class QueuedEvent(
    val id: Long,
    val eventData: EventData,
    val aggregateRootId: String,
    val status: ProcessingStatus,
    val attempts: Int,
    val createdAt: kotlin.time.Instant,
    val updatedAt: kotlin.time.Instant
) {
    val event
        get() = Event(
            id = id,
            data = eventData
        )

    companion object {
        fun ResultRow.tilQueuedEvent() = QueuedEvent(
            id = this[QueuedEvents.id],
            eventData = this[QueuedEvents.eventData],
            aggregateRootId = this[QueuedEvents.aggregateRootId],
            status = this[QueuedEvents.status],
            attempts = this[QueuedEvents.attempts],
            createdAt = this[QueuedEvents.createdAt],
            updatedAt = this[QueuedEvents.updatedAt]
        )
    }
}

enum class ProcessingStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    COMPLETED_WITH_ERRORS
}