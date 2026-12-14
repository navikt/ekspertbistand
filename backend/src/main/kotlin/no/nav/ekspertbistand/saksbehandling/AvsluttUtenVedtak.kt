package no.nav.ekspertbistand.saksbehandling

import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak
import no.nav.ekspertbistand.soknad.SoknadStatus
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.util.*
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Saksbehandleren kan avslutte saken mens den er hos saksbehandleren eller hos beslutteren. */
val STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK: Set<Saksstatus> = setOf(Saksstatus.UNDER_BEHANDLING, Saksstatus.TIL_BESLUTNING)

val SoknadAvsluttetUtenVedtak.Arsak.saksstatus: Saksstatus
    get() = when (this) {
        SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET -> Saksstatus.SOKNAD_TRUKKET
        SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST -> Saksstatus.SOKNAD_AVVIST
    }

val SoknadAvsluttetUtenVedtak.Arsak.soknadStatus: SoknadStatus
    get() = when (this) {
        SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET -> SoknadStatus.trukket
        SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST -> SoknadStatus.avvist
    }

/**
 * Søknader saksbehandleren har trukket eller avvist før vedtak, én rad per sak. Speiler
 * `soknad_avsluttet_uten_vedtak` fra V48. Tekstene kan ha helseopplysninger og skal ikke logges.
 */
@OptIn(ExperimentalTime::class)
object SoknadAvsluttetUtenVedtakTable : Table("soknad_avsluttet_uten_vedtak") {
    val sakId = javaUUID("sak_id")
    val arsak = text("arsak")
    val tekstDeltaker = text("tekst_deltaker")
    val tekstArbeidsgiver = text("tekst_arbeidsgiver")
    val avsluttetAvIdent = text("avsluttet_av_ident")
    val avsluttetAvNavn = text("avsluttet_av_navn")
    val tidspunkt = timestamp("tidspunkt")

    override val primaryKey = PrimaryKey(sakId)
}

/**
 * Setter saken til [SoknadAvsluttetUtenVedtak.Arsak.saksstatus] og lagrer tekstene i
 * `soknad_avsluttet_uten_vedtak`, hvis saken fortsatt er i [STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK]. Den betingede
 * oppdateringen låser sakraden, så et vedtak eller en retur som kommer samtidig, venter og avvises
 * etterpå. Brukes bare av [no.nav.ekspertbistand.event.handlers.LagreSoknadAvsluttetUtenVedtak]. Må kalles i en
 * pågående transaksjon. Returnerer true når saken ble avsluttet.
 */
@OptIn(ExperimentalTime::class)
fun lagreAvsluttUtenVedtak(data: SoknadAvsluttetUtenVedtak): Boolean {
    val sakId = UUID.fromString(data.sakId)
    val oppdatert = SakTable.update(
        where = {
            (SakTable.sakId eq sakId) and
                    (SakTable.soknadId eq UUID.fromString(data.soknadId)) and
                    (SakTable.status inList STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK.map { it.name })
        }
    ) {
        it[status] = data.arsak.saksstatus.name
        it[sistEndret] = data.tidspunkt
    }
    if (oppdatert == 0) return false

    SoknadAvsluttetUtenVedtakTable.insert {
        it[SoknadAvsluttetUtenVedtakTable.sakId] = sakId
        it[arsak] = data.arsak.name
        it[tekstDeltaker] = data.tekstDeltaker
        it[tekstArbeidsgiver] = data.tekstArbeidsgiver
        it[avsluttetAvIdent] = data.avsluttetAvIdent
        it[avsluttetAvNavn] = data.avsluttetAvNavn
        it[tidspunkt] = data.tidspunkt
    }
    return true
}

/** Null når saken ikke er avsluttet uten vedtak. Må kalles i en pågående transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentAvsluttUtenVedtak(sakId: UUID): AvsluttUtenVedtakDTO? =
    SoknadAvsluttetUtenVedtakTable.selectAll()
        .where { SoknadAvsluttetUtenVedtakTable.sakId eq sakId }
        .singleOrNull()
        ?.let {
            AvsluttUtenVedtakDTO(
                arsak = SoknadAvsluttetUtenVedtak.Arsak.valueOf(it[SoknadAvsluttetUtenVedtakTable.arsak]),
                tekstDeltaker = it[SoknadAvsluttetUtenVedtakTable.tekstDeltaker],
                tekstArbeidsgiver = it[SoknadAvsluttetUtenVedtakTable.tekstArbeidsgiver],
                avsluttetAvNavn = it[SoknadAvsluttetUtenVedtakTable.avsluttetAvNavn],
                tidspunkt = it[SoknadAvsluttetUtenVedtakTable.tidspunkt],
            )
        }

/** Avslutningen uten vedtak slik saksbehandleren ser den. Tekstene kan ha helseopplysninger og skal ikke logges. */
@OptIn(ExperimentalTime::class)
@Serializable
data class AvsluttUtenVedtakDTO(
    val arsak: SoknadAvsluttetUtenVedtak.Arsak,
    val tekstDeltaker: String,
    val tekstArbeidsgiver: String,
    val avsluttetAvNavn: String,
    val tidspunkt: Instant,
)
