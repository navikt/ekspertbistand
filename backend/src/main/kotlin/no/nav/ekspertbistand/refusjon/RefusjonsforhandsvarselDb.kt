package no.nav.ekspertbistand.refusjon

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.RefusjonsforhandsvarselDomain
import no.nav.ekspertbistand.event.domain.VedleggDomain
import no.nav.ekspertbistand.event.domain.tilDomain
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import no.nav.ekspertbistand.vedlegg.VedleggTable
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.datetime.date
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.*
import org.jetbrains.exposed.v1.json.jsonb
import java.util.UUID
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
object RefusjonsforhandsvarselTable : Table("refusjon_forhandsvarsel") {
    val id = javaUUID("id")
    val kravId = javaUUID("refusjonskrav_id")
    val bestillingEventId = long("bestilling_event_id")
    val status = text("status")
    val brev = jsonb<RefusjonsforhandsvarselDomain>("brev", Json)
    val pdf = binary("pdf").nullable()
    val sendtTidspunkt = timestamp("sendt_tidspunkt").nullable()
    val svarfrist = date("svarfrist").nullable()
    val stengtTidspunkt = timestamp("stengt_tidspunkt").nullable()
    val journalpostId = text("journalpost_id").nullable()
    val dokumentInfoId = text("dokument_info_id").nullable()
    val varslet = bool("varslet")
    override val primaryKey = PrimaryKey(id)
}

@OptIn(ExperimentalTime::class)
object RefusjonsforhandsvarselSvarTable : Table("refusjon_forhandsvarsel_svar") {
    val id = javaUUID("id")
    val varselId = javaUUID("forhandsvarsel_id")
    val tekst = text("tekst")
    val tidspunkt = timestamp("innsendt_tidspunkt")
    override val primaryKey = PrimaryKey(id)
}

@OptIn(ExperimentalTime::class)
object RefusjonsvurderingSendingTable : Table("refusjon_vurdering_sending") {
    val kravId = javaUUID("refusjonskrav_id")
    val eventId = long("event_id")
    val status = text("status")
    val tidspunkt = timestamp("tidspunkt")
    override val primaryKey = PrimaryKey(eventId)
}

enum class RefusjonsvurderingSendingStatus { VENTER, LAGRET, AVVIST }

@Serializable
data class RefusjonsforhandsvarselDto(
    val id: String?,
    val status: String,
    val begrunnelseArbeidsgiver: String?,
    val sendtTidspunkt: String?,
    val svarfrist: String?,
    val journalfoert: Boolean,
    val varslet: Boolean,
    val kanSvare: Boolean,
    val stengtArsak: String?,
    val svar: RefusjonsforhandsvarselSvarDto?,
) {
    fun tilArbeidsgiver(): RefusjonsforhandsvarselDto = if (status == "SENDT") this
    else RefusjonsforhandsvarselDto(null, "IKKE_SENDT", null, null, null, false, false, false, null, null)
}

@Serializable
data class RefusjonsforhandsvarselSvarDto(
    val id: String,
    val tekst: String,
    val innsendtTidspunkt: String,
    val vedlegg: List<ForhandsvarselVedleggDto>,
)

@Serializable
data class ForhandsvarselVedleggDto(val id: String, val filnavn: String)

fun harVentendeRefusjonsvurdering(kravId: UUID): Boolean =
    RefusjonsvurderingSendingTable.select(RefusjonsvurderingSendingTable.eventId).where {
        (RefusjonsvurderingSendingTable.kravId eq kravId) and
            (RefusjonsvurderingSendingTable.status eq RefusjonsvurderingSendingStatus.VENTER.name)
    }.limit(1).any()

fun hentRefusjonsvurderingSendingStatus(sakId: UUID, kravId: UUID, eventId: Long): RefusjonsvurderingSendingStatus? {
    val sending = RefusjonsvurderingSendingTable
    return sending.join(RefusjonskravTable, JoinType.INNER, sending.kravId, RefusjonskravTable.id)
        .select(sending.status)
        .where { (sending.eventId eq eventId) and (sending.kravId eq kravId) and (RefusjonskravTable.sakId eq sakId) }
        .singleOrNull()?.let { RefusjonsvurderingSendingStatus.valueOf(it[sending.status]) }
}

@OptIn(ExperimentalTime::class)
fun registrerRefusjonsvurderingSending(kravId: UUID, eventId: Long, tidspunkt: Instant) {
    check(!harVentendeRefusjonsvurdering(kravId)) { "Vurderingssending finnes allerede" }
    RefusjonsvurderingSendingTable.insert {
        it[RefusjonsvurderingSendingTable.kravId] = kravId
        it[RefusjonsvurderingSendingTable.eventId] = eventId
        it[status] = RefusjonsvurderingSendingStatus.VENTER.name
        it[RefusjonsvurderingSendingTable.tidspunkt] = tidspunkt
    }
}

@OptIn(ExperimentalTime::class)
fun fullforRefusjonsvurderingSending(kravId: UUID, eventId: Long, lagret: Boolean, tidspunkt: Instant) {
    val endret = RefusjonsvurderingSendingTable.update({
        (RefusjonsvurderingSendingTable.kravId eq kravId) and
            (RefusjonsvurderingSendingTable.eventId eq eventId) and
            (RefusjonsvurderingSendingTable.status eq RefusjonsvurderingSendingStatus.VENTER.name)
    }) {
        it[status] = (if (lagret) RefusjonsvurderingSendingStatus.LAGRET else RefusjonsvurderingSendingStatus.AVVIST).name
    }
    if (lagret && endret > 0) RefusjonsforhandsvarselTable.update({
        (RefusjonsforhandsvarselTable.kravId eq kravId) and RefusjonsforhandsvarselTable.stengtTidspunkt.isNull()
    }) { it[stengtTidspunkt] = tidspunkt }
}

fun hentForhandsvarselRad(kravId: UUID): ResultRow? =
    with(RefusjonsforhandsvarselTable) {
        select(id, bestillingEventId, status, brev, sendtTidspunkt, svarfrist, stengtTidspunkt, journalpostId, varslet)
            .where { this@with.kravId eq kravId }.singleOrNull()
    }

fun hentForhandsvarselPdf(kravId: UUID): ByteArray? =
    with(RefusjonsforhandsvarselTable) {
        select(pdf).where { (this@with.kravId eq kravId) and (status eq "SENDT") }.singleOrNull()?.get(pdf)
    }

fun hentForhandsvarselSvar(varselId: UUID): ResultRow? =
    RefusjonsforhandsvarselSvarTable.selectAll()
        .where { RefusjonsforhandsvarselSvarTable.varselId eq varselId }.singleOrNull()

fun kontrollerForhandsvarselGrunnlag(
    kravId: UUID,
    forhandsvarselId: String?,
    arbeidsgiverSvarId: String?,
    kreverVarsel: Boolean,
): Boolean {
    if (harVentendeRefusjonsvurdering(kravId)) return false
    val varsel = hentForhandsvarselRad(kravId)
    if (varsel == null || varsel[RefusjonsforhandsvarselTable.status] == "FEILET") {
        return !kreverVarsel && forhandsvarselId == null && arbeidsgiverSvarId == null
    }
    if (varsel[RefusjonsforhandsvarselTable.status] != "SENDT") return false
    val id = varsel[RefusjonsforhandsvarselTable.id]
    return forhandsvarselId == id.toString() &&
        arbeidsgiverSvarId == hentForhandsvarselSvar(id)?.get(RefusjonsforhandsvarselSvarTable.id)?.toString()
}

@OptIn(ExperimentalTime::class)
fun hentRefusjonsforhandsvarselDto(sakId: UUID, kravId: UUID): RefusjonsforhandsvarselDto? {
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return null
    val varsel = hentForhandsvarselRad(kravId)
        ?: return RefusjonsforhandsvarselDto(null, "IKKE_SENDT", null, null, null, false, false, false, null, null)
    val svar = hentForhandsvarselSvar(varsel[RefusjonsforhandsvarselTable.id])
    val svarDto = svar?.let {
        val id = it[RefusjonsforhandsvarselSvarTable.id]
        RefusjonsforhandsvarselSvarDto(
            id.toString(), it[RefusjonsforhandsvarselSvarTable.tekst],
            it[RefusjonsforhandsvarselSvarTable.tidspunkt].toString(),
            VedleggTable.select(VedleggTable.id, VedleggTable.filnavn).where {
                (VedleggTable.forhandsvarselSvarId eq id) and (VedleggTable.type eq "FORHANDSVARSEL_SVAR")
            }.map { rad -> ForhandsvarselVedleggDto(rad[VedleggTable.id].value.toString(), rad[VedleggTable.filnavn]) },
        )
    }
    val sendt = varsel[RefusjonsforhandsvarselTable.status] == "SENDT"
    val stengt = varsel[RefusjonsforhandsvarselTable.stengtTidspunkt] != null ||
        harVentendeRefusjonsvurdering(kravId) ||
        krav.status != RefusjonskravStatuskode.KONTROLLERT || !krav.erNyeste
    val arsak = when {
        !sendt -> null
        svar != null -> "Svar er allerede sendt inn."
        stengt -> "Kravet er sendt til videre behandling. Du kan ikke lenger sende nye opplysninger her."
        else -> null
    }
    return RefusjonsforhandsvarselDto(
        varsel[RefusjonsforhandsvarselTable.id].toString(), varsel[RefusjonsforhandsvarselTable.status],
        varsel[RefusjonsforhandsvarselTable.brev].brev.begrunnelse,
        varsel[RefusjonsforhandsvarselTable.sendtTidspunkt]?.toString(),
        varsel[RefusjonsforhandsvarselTable.svarfrist]?.toString(),
        varsel[RefusjonsforhandsvarselTable.journalpostId] != null,
        varsel[RefusjonsforhandsvarselTable.varslet], sendt && !stengt && svar == null, arsak, svarDto,
    )
}

fun laasForhandsvarselSak(sakId: UUID): ResultRow? =
    SakTable.selectAll().where { SakTable.sakId eq sakId }
        .forUpdate(org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.ForUpdate).singleOrNull()

fun kanBestilleForhandsvarsel(sakId: UUID, kravId: UUID, ident: String): Boolean {
    val sak = SakTable.selectAll().where { SakTable.sakId eq sakId }.singleOrNull() ?: return false
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return false
    return sak[SakTable.status] == Saksstatus.INNVILGET.name &&
        sak[SakTable.kildeTilBehandling] == KildeTilBehandling.EKSPERTBISTAND.name &&
        sak[SakTable.saksbehandlerIdent] == ident &&
        krav.erNyeste && krav.status == RefusjonskravStatuskode.KONTROLLERT &&
        hentNyesteSluttrapportStatus(sakId) == SluttrapportStatus.BEKREFTET &&
        !harVentendeRefusjonsvurdering(kravId)
}

@OptIn(ExperimentalTime::class)
internal fun JdbcTransaction.bestillRefusjonsforhandsvarsel(
    sakId: UUID,
    kravId: UUID,
    ident: String,
    navn: String,
    brev: RefusjonsforhandsvarselDomain,
    tidspunkt: Instant,
): Boolean {
    val sak = laasForhandsvarselSak(sakId) ?: return false
    if (!kanBestilleForhandsvarsel(sakId, kravId, ident)) return false
    val eksisterende = hentForhandsvarselRad(kravId)
    if (eksisterende != null && eksisterende[RefusjonsforhandsvarselTable.status] != "FEILET") return false
    val id = eksisterende?.get(RefusjonsforhandsvarselTable.id) ?: UUID.randomUUID()
    val adressebeskyttelse = sak[SakTable.adressebeskyttelse]?.let { Adressebeskyttelse.valueOf(it).tilDomain() }
    val event = publishEventQueue(EventData.RefusjonskravForhandsvarselBestilt(
        id.toString(), kravId.toString(), sakId.toString(), sak[SakTable.soknadId].toString(),
        brev, adressebeskyttelse, ident, navn, tidspunkt,
    ))
    if (eksisterende == null) RefusjonsforhandsvarselTable.insert {
        it[RefusjonsforhandsvarselTable.id] = id
        it[RefusjonsforhandsvarselTable.kravId] = kravId
        it[bestillingEventId] = event.id
        it[status] = "BESTILT"
        it[RefusjonsforhandsvarselTable.brev] = brev
        it[varslet] = false
    } else RefusjonsforhandsvarselTable.update({ RefusjonsforhandsvarselTable.id eq id }) {
        it[bestillingEventId] = event.id
        it[status] = "BESTILT"
        it[RefusjonsforhandsvarselTable.brev] = brev
    }
    return true
}

@OptIn(ExperimentalTime::class)
fun JdbcTransaction.lagreForhandsvarselSvar(
    sakId: UUID,
    soknadId: UUID,
    kravId: UUID,
    tekst: String,
    filer: List<RefusjonsfilInput>,
    tidspunkt: Instant,
): UUID? {
    val sak = laasForhandsvarselSak(sakId) ?: return null
    if (sak[SakTable.soknadId] != soknadId || sak[SakTable.status] != Saksstatus.INNVILGET.name ||
        sak[SakTable.kildeTilBehandling] != KildeTilBehandling.EKSPERTBISTAND.name
    ) return null
    if (hentRefusjonsforhandsvarselDto(sakId, kravId)?.kanSvare != true) return null
    val varselId = checkNotNull(hentForhandsvarselRad(kravId))[RefusjonsforhandsvarselTable.id]
    val svarId = UUID.randomUUID()
    RefusjonsforhandsvarselSvarTable.insert {
        it[id] = svarId
        it[RefusjonsforhandsvarselSvarTable.varselId] = varselId
        it[RefusjonsforhandsvarselSvarTable.tekst] = tekst
        it[RefusjonsforhandsvarselSvarTable.tidspunkt] = tidspunkt
    }
    val metadata = filer.map { fil ->
        val vedleggId = VedleggTable.insertReturning(listOf(VedleggTable.id)) {
            it[type] = "FORHANDSVARSEL_SVAR"
            it[filnavn] = fil.filnavn
            it[innhold] = fil.innhold
            it[storrelse] = fil.innhold.size
            it[forhandsvarselSvarId] = svarId
        }.single()[VedleggTable.id].value
        VedleggDomain(vedleggId.toString(), fil.filnavn, fil.innhold.size)
    }
    publishEventQueue(EventData.RefusjonskravForhandsvarselBesvart(
        varselId.toString(), svarId.toString(), kravId.toString(), sakId.toString(), soknadId.toString(),
        tekst, metadata, tidspunkt,
    ))
    publishEventQueue(EventData.SakOppdatert(
        sakId.toString(), soknadId.toString(), no.nav.ekspertbistand.saksbehandling.AktorRolle.SYSTEM,
        null, "Arbeidsgiver svarte på forhåndsvarsel om refusjonskrav", tidspunkt,
    ))
    return svarId
}
