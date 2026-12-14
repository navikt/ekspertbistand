package no.nav.ekspertbistand.tiltakshistorikk

import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL.ForUpdate
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL.MODE.SKIP_LOCKED
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.datetime.date
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.json.jsonb
import kotlinx.datetime.LocalDate
import java.util.UUID
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Det vi sist sendte til tiltakshistorikken per sak. Integrasjonens egen tilstand: bare
 * `tiltakshistorikk/` leser og skriver den, og den er ikke en projeksjon av saken.
 */
@OptIn(ExperimentalTime::class)
object TiltakshistorikkDeltakelse : Table("tiltakshistorikk_deltakelse") {
    val sakId = javaUUID("sak_id")
    val status = enumerationByName<Status>("status", 32)
    val startDato = date("start_dato")
    val sluttDato = date("slutt_dato")
    val meldingJson = jsonb<EkspertbistandDeltakelseMelding>("melding_json", EkspertbistandDeltakelseMelding.json)
    val oppdatert = timestamp("oppdatert")

    override val primaryKey = PrimaryKey(sakId)
}

/**
 * Utgående meldinger til [DELTAKELSER_TOPIC]. `null` i [meldingJson] er tombstone. Skriv bare via
 * [leggIOutbox], i samme transaksjon som endringen meldingen kommer fra.
 */
@OptIn(ExperimentalTime::class)
object TiltakshistorikkOutbox : Table("tiltakshistorikk_outbox") {
    val id = long("id").autoIncrement()
    val sakId = javaUUID("sak_id")
    val meldingJson = jsonb<EkspertbistandDeltakelseMelding>("melding_json", EkspertbistandDeltakelseMelding.json)
        .nullable()
    val status = enumerationByName<TiltakshistorikkOutboxStatus>("status", 32)
        .default(TiltakshistorikkOutboxStatus.PENDING)
    val attempts = integer("attempts").default(0)
    val createdAt = timestamp("created_at").defaultExpression(CurrentTimestamp)
    val updatedAt = timestamp("updated_at").defaultExpression(CurrentTimestamp)

    override val primaryKey = PrimaryKey(id)
}

enum class TiltakshistorikkOutboxStatus { PENDING, PUBLISHED }

/** `null` gir tombstone, som sletter deltakelsen hos Valp. */
fun JdbcTransaction.leggIOutbox(sakId: UUID, melding: EkspertbistandDeltakelseMelding?) {
    TiltakshistorikkOutbox.insert {
        it[TiltakshistorikkOutbox.sakId] = sakId
        it[meldingJson] = melding
    }
}

/**
 * Lagrer deltakelsen og legger meldingen i outboxen. Returnerer `false` uten å legge noe i outboxen
 * hvis saken allerede har en deltakelse.
 */
@OptIn(ExperimentalTime::class)
fun JdbcTransaction.registrerDeltakelse(melding: EkspertbistandDeltakelseMelding): Boolean {
    val sakId = UUID.fromString(melding.deltakelseId)
    val ny = TiltakshistorikkDeltakelse.insertIgnore {
        it[TiltakshistorikkDeltakelse.sakId] = sakId
        it[status] = melding.status
        it[startDato] = melding.startDato
        it[sluttDato] = melding.sluttDato
        it[meldingJson] = melding
        it[oppdatert] = melding.sistEndret
    }.insertedCount > 0
    if (ny) leggIOutbox(sakId, melding)
    return ny
}

/** Ny melding med [status] og [tidspunkt] som `sistEndret`, lagret på deltakelsen og lagt i outboxen. */
@OptIn(ExperimentalTime::class)
fun JdbcTransaction.oppdaterStatus(
    gjeldende: EkspertbistandDeltakelseMelding,
    status: Status,
    tidspunkt: Instant,
): EkspertbistandDeltakelseMelding {
    val sakId = UUID.fromString(gjeldende.deltakelseId)
    val ny = gjeldende.copy(status = status, sistEndret = tidspunkt)
    TiltakshistorikkDeltakelse.update({ TiltakshistorikkDeltakelse.sakId eq sakId }) {
        it[TiltakshistorikkDeltakelse.status] = status
        it[meldingJson] = ny
        it[oppdatert] = tidspunkt
    }
    leggIOutbox(sakId, ny)
    return ny
}

/** Deltakelsen for [sakId], låst med `FOR UPDATE`, eller `null` hvis saken ikke har en deltakelse. */
fun JdbcTransaction.hentDeltakelseForOppdatering(sakId: UUID): EkspertbistandDeltakelseMelding? =
    TiltakshistorikkDeltakelse
        .selectAll()
        .where { TiltakshistorikkDeltakelse.sakId eq sakId }
        .forUpdate()
        .map { it[TiltakshistorikkDeltakelse.meldingJson] }
        .singleOrNull()

/**
 * Deltakelser som er `KLAR_FOR_OPPSTART` og har nådd startdatoen per [idag], låst med
 * `FOR UPDATE SKIP LOCKED`. `AVSLUTTET` og sluttilstander fra saken er aldri med.
 */
fun JdbcTransaction.finnDeltakelserMedUtdatertStatus(idag: LocalDate): List<EkspertbistandDeltakelseMelding> =
    TiltakshistorikkDeltakelse
        .selectAll()
        .where {
            (TiltakshistorikkDeltakelse.status eq Status.KLAR_FOR_OPPSTART) and
                (TiltakshistorikkDeltakelse.startDato lessEq idag)
        }
        .orderBy(TiltakshistorikkDeltakelse.sakId)
        .forUpdate(ForUpdate(SKIP_LOCKED))
        .map { it[TiltakshistorikkDeltakelse.meldingJson] }
