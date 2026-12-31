package no.nav.ekspertbistand.refusjon

import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import no.nav.ekspertbistand.vedlegg.SluttrapportTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/*
 * Lagring for beslutters godkjenning av refusjonskrav. Speiler V45. Statusen står i `refusjonskrav.status`,
 * og beslutteren lagres på kravet. Se `specifications/godkjenn_refusjonskrav.md`.
 */

private val log = LoggerFactory.getLogger("RefusjonBeslutterDb")

/** Saksbehandlers foreløpige vurdering av et refusjonskrav, én rad per innsending til beslutter. */
@OptIn(ExperimentalTime::class)
object ForelopigRefusjonsvurderingTable : Table("forelopig_refusjonsvurdering") {
    val id = long("id").autoIncrement()
    val refusjonskravId = javaUUID("refusjonskrav_id")
    val versjon = integer("versjon")
    val eventId = long("event_id")
    val utfall = text("utfall")
    val godkjentBelop = integer("godkjent_belop")
    val begrunnelseArbeidsgiver = text("begrunnelse_arbeidsgiver").nullable()
    val innstiltAvIdent = text("innstilt_av_ident")
    val innstiltAvNavn = text("innstilt_av_navn")
    val sendtTidspunkt = timestamp("sendt_tidspunkt")

    override val primaryKey = PrimaryKey(id)
}

/** Beslutters godkjenning av et refusjonskrav, én rad per krav. */
@OptIn(ExperimentalTime::class)
object RefusjonsvedtakTable : Table("refusjonsvedtak") {
    val id = long("id").autoIncrement()
    val refusjonskravId = javaUUID("refusjonskrav_id")
    val forelopigRefusjonsvurderingId = long("forelopig_refusjonsvurdering_id")
    val utfall = text("utfall")
    val godkjentBelop = integer("godkjent_belop")
    val fattetAvIdent = text("fattet_av_ident")
    val fattetAvNavn = text("fattet_av_navn")
    val fattetTidspunkt = timestamp("fattet_tidspunkt")
    val eventId = long("event_id")

    override val primaryKey = PrimaryKey(id)
}

/** Beslutters retur av en foreløpig vurdering, én rad per retur. */
@OptIn(ExperimentalTime::class)
object RefusjonReturTable : Table("refusjon_retur") {
    val id = long("id").autoIncrement()
    val refusjonskravId = javaUUID("refusjonskrav_id")
    val forelopigRefusjonsvurderingId = long("forelopig_refusjonsvurdering_id")
    val returnertAvIdent = text("returnert_av_ident")
    val returnertAvNavn = text("returnert_av_navn")
    val aarsaker = array<String>("aarsaker")
    val forklaring = text("forklaring")
    val eventId = long("event_id")
    val opprettet = timestamp("opprettet")

    override val primaryKey = PrimaryKey(id)
}

@OptIn(ExperimentalTime::class)
data class ForelopigRefusjonsvurdering(
    val id: Long,
    val versjon: Int,
    val utfall: Refusjonsutfall,
    val godkjentBelopKroner: Int,
    val begrunnelseArbeidsgiver: String?,
    val innstiltAvIdent: String,
    val innstiltAvNavn: String,
    val sendtTidspunkt: Instant,
)

@OptIn(ExperimentalTime::class)
data class RefusjonRetur(
    val forelopigVurderingVersjon: Int,
    val aarsaker: List<ReturArsak>,
    val forklaring: String,
    val returnertAvNavn: String,
    val tidspunkt: Instant,
)

@OptIn(ExperimentalTime::class)
data class Refusjonsvedtak(
    val forelopigVurderingVersjon: Int,
    val utfall: Refusjonsutfall,
    val godkjentBelopKroner: Int,
    val fattetAvNavn: String,
    val fattetTidspunkt: Instant,
    val begrunnelseArbeidsgiver: String?,
)

@OptIn(ExperimentalTime::class)
data class RefusjonsvedtakArbeidsgiver(
    val utfall: Refusjonsutfall,
    val godkjentBelopKroner: Int,
    val fattetTidspunkt: Instant,
    val kravBelopKroner: Int,
    val begrunnelseArbeidsgiver: String?,
    val saksbehandlerNavn: String,
)

/** Det beslutterhandlingene trenger å vite om et refusjonskrav. */
data class RefusjonskravBeslutning(
    val refusjonskravId: UUID,
    val sakId: UUID,
    val status: RefusjonskravStatuskode,
    val erNyeste: Boolean,
    val belopKroner: Int,
    val beslutterIdent: String?,
    val beslutterNavn: String?,
    val sisteVurdering: ForelopigRefusjonsvurdering?,
)

/** Hvorfor beslutter ikke kan tildeles, godkjenne eller returnere kravet. Null betyr at det går. */
enum class RefusjonBeslutningHindring {
    UGYLDIG_STATUS,
    VURDERING_ENDRET,
    IKKE_BESLUTTER,
    INHABIL,
}

/**
 * Den ene regelen for om beslutteren kan godkjenne eller returnere [krav] for [versjon]. Brukes av API-et
 * og handlerne, så begge svarer likt. [fattetAvIdent] er null for retur, som ikke sjekker habilitet.
 */
fun refusjonBeslutningHindring(
    krav: RefusjonskravBeslutning,
    versjon: Int,
    beslutterIdent: String,
    fattetAvIdent: String?,
): RefusjonBeslutningHindring? = when {
    !krav.erNyeste || krav.status != RefusjonskravStatuskode.TIL_BESLUTNING -> RefusjonBeslutningHindring.UGYLDIG_STATUS
    krav.sisteVurdering == null || krav.sisteVurdering.versjon != versjon -> RefusjonBeslutningHindring.VURDERING_ENDRET
    krav.beslutterIdent != beslutterIdent -> RefusjonBeslutningHindring.IKKE_BESLUTTER
    fattetAvIdent != null && fattetAvIdent == krav.sisteVurdering.innstiltAvIdent -> RefusjonBeslutningHindring.INHABIL
    else -> null
}

enum class RefusjonBeslutterTildelingHindring {
    UGYLDIG_STATUS,
    INHABIL,
    HAR_KRAVET_ALLEREDE,
}

/**
 * Om [ident] kan tildeles [krav] som beslutter. Krever nyeste krav med `TIL_BESLUTNING`, og at [ident] ikke
 * sendte siste vurdering. Mangler vurderingen, avviser vi (fail-closed). Rollen sjekkes utenfor.
 */
fun refusjonBeslutterTildelingHindring(
    krav: RefusjonskravBeslutning,
    ident: String,
): RefusjonBeslutterTildelingHindring? = when {
    !krav.erNyeste || krav.status != RefusjonskravStatuskode.TIL_BESLUTNING ->
        RefusjonBeslutterTildelingHindring.UGYLDIG_STATUS
    krav.sisteVurdering == null || krav.sisteVurdering.innstiltAvIdent == ident -> RefusjonBeslutterTildelingHindring.INHABIL
    krav.beslutterIdent == ident -> RefusjonBeslutterTildelingHindring.HAR_KRAVET_ALLEREDE
    else -> null
}

/** Kravet med siste vurdering, eller null hvis det ikke finnes på [sakId]. Må kalles i en pågående transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentRefusjonskravBeslutning(sakId: UUID, kravId: UUID): RefusjonskravBeslutning? {
    val krav = RefusjonskravTable
        .select(
            RefusjonskravTable.sakId,
            RefusjonskravTable.status,
            RefusjonskravTable.belop,
            RefusjonskravTable.beslutterIdent,
            RefusjonskravTable.beslutterNavn,
        )
        .where { (RefusjonskravTable.id eq kravId) and (RefusjonskravTable.sakId eq sakId) }
        .singleOrNull()
        ?: return null
    return RefusjonskravBeslutning(
        refusjonskravId = kravId,
        sakId = sakId,
        status = RefusjonskravStatuskode.valueOf(krav[RefusjonskravTable.status]),
        erNyeste = hentNyesteRefusjonskrav(sakId)?.get(RefusjonskravTable.id)?.value == kravId,
        belopKroner = krav[RefusjonskravTable.belop],
        beslutterIdent = krav[RefusjonskravTable.beslutterIdent],
        beslutterNavn = krav[RefusjonskravTable.beslutterNavn],
        sisteVurdering = hentSisteForelopigRefusjonsvurdering(kravId),
    )
}

/** Siste versjon av den foreløpige vurderingen av kravet, eller null. Må kalles i en pågående transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentSisteForelopigRefusjonsvurdering(kravId: UUID): ForelopigRefusjonsvurdering? =
    hentSisteForelopigRefusjonsvurderinger(listOf(kravId))[kravId]

/** Siste vurdering per krav i [kravIder], med én spørring. Må kalles i en pågående transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentSisteForelopigRefusjonsvurderinger(kravIder: Collection<UUID>): Map<UUID, ForelopigRefusjonsvurdering> {
    if (kravIder.isEmpty()) return emptyMap()
    return ForelopigRefusjonsvurderingTable.selectAll()
        .where { ForelopigRefusjonsvurderingTable.refusjonskravId inList kravIder }
        .orderBy(ForelopigRefusjonsvurderingTable.versjon, SortOrder.DESC)
        .groupBy { it[ForelopigRefusjonsvurderingTable.refusjonskravId] }
        .mapValues { (_, rader) ->
            val rad = rader.first()
            ForelopigRefusjonsvurdering(
                id = rad[ForelopigRefusjonsvurderingTable.id],
                versjon = rad[ForelopigRefusjonsvurderingTable.versjon],
                utfall = Refusjonsutfall.valueOf(rad[ForelopigRefusjonsvurderingTable.utfall]),
                godkjentBelopKroner = rad[ForelopigRefusjonsvurderingTable.godkjentBelop],
                begrunnelseArbeidsgiver = rad[ForelopigRefusjonsvurderingTable.begrunnelseArbeidsgiver],
                innstiltAvIdent = rad[ForelopigRefusjonsvurderingTable.innstiltAvIdent],
                innstiltAvNavn = rad[ForelopigRefusjonsvurderingTable.innstiltAvNavn],
                sendtTidspunkt = rad[ForelopigRefusjonsvurderingTable.sendtTidspunkt],
            )
        }
}

/** Kravene blant [kravIder] som har minst én retur. Må kalles i en pågående transaksjon. */
fun hentRefusjonskravMedRetur(kravIder: Collection<UUID>): Set<UUID> {
    if (kravIder.isEmpty()) return emptySet()
    return RefusjonReturTable.select(RefusjonReturTable.refusjonskravId)
        .where { RefusjonReturTable.refusjonskravId inList kravIder }
        .withDistinct()
        .map { it[RefusjonReturTable.refusjonskravId] }
        .toSet()
}

/** Nyeste retur for kravet, eller null. Må kalles i en pågående transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentSisteRefusjonRetur(kravId: UUID): RefusjonRetur? =
    RefusjonReturTable
        .join(
            ForelopigRefusjonsvurderingTable,
            JoinType.INNER,
            RefusjonReturTable.forelopigRefusjonsvurderingId,
            ForelopigRefusjonsvurderingTable.id,
        )
        .select(
            ForelopigRefusjonsvurderingTable.versjon,
            RefusjonReturTable.aarsaker,
            RefusjonReturTable.forklaring,
            RefusjonReturTable.returnertAvNavn,
            RefusjonReturTable.opprettet,
        )
        .where { RefusjonReturTable.refusjonskravId eq kravId }
        .orderBy(RefusjonReturTable.opprettet to SortOrder.DESC, RefusjonReturTable.id to SortOrder.DESC)
        .limit(1)
        .singleOrNull()
        ?.let {
            RefusjonRetur(
                forelopigVurderingVersjon = it[ForelopigRefusjonsvurderingTable.versjon],
                aarsaker = it[RefusjonReturTable.aarsaker].map(ReturArsak::valueOf),
                forklaring = it[RefusjonReturTable.forklaring],
                returnertAvNavn = it[RefusjonReturTable.returnertAvNavn],
                tidspunkt = it[RefusjonReturTable.opprettet],
            )
        }

/** Vedtaket for kravet, eller null. Må kalles i en pågående transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentRefusjonsvedtak(kravId: UUID): Refusjonsvedtak? =
    RefusjonsvedtakTable
        .join(
            ForelopigRefusjonsvurderingTable,
            JoinType.INNER,
            RefusjonsvedtakTable.forelopigRefusjonsvurderingId,
            ForelopigRefusjonsvurderingTable.id,
        )
        .select(
            ForelopigRefusjonsvurderingTable.versjon,
            RefusjonsvedtakTable.utfall,
            RefusjonsvedtakTable.godkjentBelop,
            RefusjonsvedtakTable.fattetAvNavn,
            RefusjonsvedtakTable.fattetTidspunkt,
            ForelopigRefusjonsvurderingTable.begrunnelseArbeidsgiver,
        )
        .where { RefusjonsvedtakTable.refusjonskravId eq kravId }
        .singleOrNull()
        ?.let {
            Refusjonsvedtak(
                forelopigVurderingVersjon = it[ForelopigRefusjonsvurderingTable.versjon],
                utfall = Refusjonsutfall.valueOf(it[RefusjonsvedtakTable.utfall]),
                godkjentBelopKroner = it[RefusjonsvedtakTable.godkjentBelop],
                fattetAvNavn = it[RefusjonsvedtakTable.fattetAvNavn],
                fattetTidspunkt = it[RefusjonsvedtakTable.fattetTidspunkt],
                begrunnelseArbeidsgiver = it[ForelopigRefusjonsvurderingTable.begrunnelseArbeidsgiver],
            )
        }

/** Leser bare endelig vedtak og den vurderingen vedtaket peker på. Må kalles i en transaksjon. */
@OptIn(ExperimentalTime::class)
fun hentRefusjonsvedtakForArbeidsgiver(soknadId: UUID): RefusjonsvedtakArbeidsgiver? {
    val sak = SakTable.select(SakTable.sakId, SakTable.kildeTilBehandling)
        .where { SakTable.soknadId eq soknadId }
        .singleOrNull()
        ?: return null
    if (sak[SakTable.kildeTilBehandling] != KildeTilBehandling.EKSPERTBISTAND.name) return null
    val krav = hentNyesteRefusjonskrav(sak[SakTable.sakId]) ?: return null
    if (krav[RefusjonskravTable.status] !in setOf(
            RefusjonskravStatuskode.GODKJENT.name, RefusjonskravStatuskode.AVSLATT.name,
        )
    ) return null
    val kravId = krav[RefusjonskravTable.id].value
    return RefusjonsvedtakTable
        .join(
            ForelopigRefusjonsvurderingTable,
            JoinType.INNER,
            RefusjonsvedtakTable.forelopigRefusjonsvurderingId,
            ForelopigRefusjonsvurderingTable.id,
        )
        .select(
            RefusjonsvedtakTable.utfall,
            RefusjonsvedtakTable.godkjentBelop,
            RefusjonsvedtakTable.fattetTidspunkt,
            ForelopigRefusjonsvurderingTable.begrunnelseArbeidsgiver,
            ForelopigRefusjonsvurderingTable.innstiltAvNavn,
        )
        .where {
            (RefusjonsvedtakTable.refusjonskravId eq kravId) and
                (ForelopigRefusjonsvurderingTable.refusjonskravId eq kravId)
        }
        .singleOrNull()
        ?.let {
            RefusjonsvedtakArbeidsgiver(
                utfall = Refusjonsutfall.valueOf(it[RefusjonsvedtakTable.utfall]),
                godkjentBelopKroner = it[RefusjonsvedtakTable.godkjentBelop],
                fattetTidspunkt = it[RefusjonsvedtakTable.fattetTidspunkt],
                kravBelopKroner = krav[RefusjonskravTable.belop],
                begrunnelseArbeidsgiver = it[ForelopigRefusjonsvurderingTable.begrunnelseArbeidsgiver],
                saksbehandlerNavn = it[ForelopigRefusjonsvurderingTable.innstiltAvNavn],
            )
        }
}

/** Status på nyeste sluttrapport for saken, eller null uten sluttrapport. Må kalles i en pågående transaksjon. */
fun hentNyesteSluttrapportStatus(sakId: UUID): SluttrapportStatus? =
    SluttrapportTable
        .select(SluttrapportTable.status)
        .where { SluttrapportTable.sakId eq sakId }
        .orderBy(SluttrapportTable.opprettet to SortOrder.DESC, SluttrapportTable.id to SortOrder.DESC)
        .limit(1)
        .singleOrNull()
        ?.let { SluttrapportStatus.valueOf(it[SluttrapportTable.status]) }

/**
 * Lagrer neste versjon av vurderingen og setter kravet til `TIL_BESLUTNING`. Gjør ingenting hvis kravet
 * ikke lenger er nyeste med `KONTROLLERT`. Beslutteren på kravet beholdes etter retur, som for søknaden.
 * Brukes bare av [no.nav.ekspertbistand.event.handlers.LagreForelopigRefusjonsvurdering]. Saken må
 * være låst. Returnerer true når kravet ble oppdatert.
 */
@OptIn(ExperimentalTime::class)
fun lagreForelopigRefusjonsvurdering(
    sakId: UUID,
    data: EventData.RefusjonskravSendtTilBeslutter,
    eventId: Long,
): Boolean {
    val kravId = UUID.fromString(data.refusjonskravId)
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return false
    if (!krav.erNyeste || krav.status != RefusjonskravStatuskode.KONTROLLERT) return false
    if (data.utfall == no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain.AVSLAA &&
        hentNyesteSluttrapportStatus(sakId) != SluttrapportStatus.BEKREFTET
    ) return false

    val lagret = ForelopigRefusjonsvurderingTable.insertIgnore {
        it[refusjonskravId] = kravId
        it[versjon] = (krav.sisteVurdering?.versjon ?: 0) + 1
        it[ForelopigRefusjonsvurderingTable.eventId] = eventId
        it[utfall] = data.utfall.name
        it[godkjentBelop] = data.godkjentBelop
        it[begrunnelseArbeidsgiver] = data.begrunnelseArbeidsgiver
        it[innstiltAvIdent] = data.innstiltAvIdent
        it[innstiltAvNavn] = data.innstiltAvNavn
        it[sendtTidspunkt] = data.tidspunkt
    }.insertedCount > 0
    if (!lagret) return false

    RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
        it[status] = RefusjonskravStatuskode.TIL_BESLUTNING.name
    }
    return true
}

/**
 * Setter beslutter på kravet når det er nyeste med `TIL_BESLUTNING`, eventen er nyere enn
 * `beslutter_tildeling_event_id` og beslutteren ikke sendte siste vurdering. Brukes bare av
 * [no.nav.ekspertbistand.event.handlers.TildelRefusjonBeslutter]. Saken må være låst.
 * Returnerer true når kravet ble oppdatert.
 */
@OptIn(ExperimentalTime::class)
fun tildelRefusjonBeslutter(
    sakId: UUID,
    data: EventData.RefusjonskravTildeltBeslutter,
    eventId: Long,
): Boolean {
    val kravId = UUID.fromString(data.refusjonskravId)
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return false
    when (refusjonBeslutterTildelingHindring(krav, data.beslutterIdent)) {
        null -> Unit
        RefusjonBeslutterTildelingHindring.INHABIL -> {
            log.error("Beslutter ble ikke tildelt refusjonskravId={}: beslutter er inhabil", kravId)
            return false
        }
        RefusjonBeslutterTildelingHindring.UGYLDIG_STATUS,
        RefusjonBeslutterTildelingHindring.HAR_KRAVET_ALLEREDE -> return false
    }
    return RefusjonskravTable.update(
        where = {
            (RefusjonskravTable.id eq kravId) and
                (RefusjonskravTable.beslutterTildelingEventId.isNull() or
                    (RefusjonskravTable.beslutterTildelingEventId less eventId))
        }
    ) {
        it[beslutterIdent] = data.beslutterIdent
        it[beslutterNavn] = data.beslutterNavn
        it[beslutterTildelingEventId] = eventId
    } > 0
}

/** Et vedtak som nettopp ble lagret, med vurderingen det bygger på. */
data class LagretRefusjonsvedtak(
    val id: Long,
    val vurdering: ForelopigRefusjonsvurdering,
)

/**
 * Lagrer vedtaket og setter kravet til `GODKJENT`. Sjekker status, versjon, beslutter og habilitet på nytt,
 * fordi en ny vurdering kan ha kommet etter at API-et sjekket. Brukes bare av
 * [no.nav.ekspertbistand.event.handlers.GodkjennRefusjonskrav]. Saken må være låst.
 * Returnerer det lagrede vedtaket, eller null når det ikke ble lagret.
 */
@OptIn(ExperimentalTime::class)
fun godkjennRefusjonskrav(sakId: UUID, data: EventData.RefusjonskravGodkjent, eventId: Long): LagretRefusjonsvedtak? {
    return lagreEndeligRefusjonsvedtak(
        sakId, UUID.fromString(data.refusjonskravId), data.forelopigVurderingVersjon,
        data.fattetAvIdent, data.fattetAvNavn, data.tidspunkt, eventId,
        when (data.utfall) {
            RefusjonsutfallDomain.GODKJENN -> Refusjonsutfall.GODKJENN
            RefusjonsutfallDomain.GODKJENN_REDUSERT -> Refusjonsutfall.GODKJENN_REDUSERT
            RefusjonsutfallDomain.AVSLAA -> Refusjonsutfall.AVSLAA
        }, data.godkjentBelop,
    )
}

/**
 * Lagrer avslaget og setter kravet til `AVSLATT`, med samme kontroller som [godkjennRefusjonskrav] og bekreftet
 * sluttrapport. Brukes bare av [no.nav.ekspertbistand.event.handlers.AvslaRefusjonskrav]. Saken må være låst.
 * Returnerer det lagrede avslaget, eller null når det ikke ble lagret.
 */
@OptIn(ExperimentalTime::class)
fun avslaRefusjonskrav(sakId: UUID, data: EventData.RefusjonskravAvslatt, eventId: Long): LagretRefusjonsvedtak? {
    if (hentNyesteSluttrapportStatus(sakId) != SluttrapportStatus.BEKREFTET) return null
    return lagreEndeligRefusjonsvedtak(
        sakId, UUID.fromString(data.refusjonskravId), data.forelopigVurderingVersjon,
        data.fattetAvIdent, data.fattetAvNavn, data.tidspunkt, eventId,
        Refusjonsutfall.AVSLAA, 0,
    )
}

@OptIn(ExperimentalTime::class)
private fun lagreEndeligRefusjonsvedtak(
    sakId: UUID,
    kravId: UUID,
    versjon: Int,
    fattetAvIdent: String,
    fattetAvNavn: String,
    tidspunkt: Instant,
    eventId: Long,
    utfall: Refusjonsutfall,
    godkjentBelop: Int,
): LagretRefusjonsvedtak? {
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return null
    when (refusjonBeslutningHindring(krav, versjon, fattetAvIdent, fattetAvIdent)) {
        null -> Unit
        RefusjonBeslutningHindring.INHABIL -> {
            log.error("Refusjonsvedtak for refusjonskravId={} ble ikke lagret: beslutter er inhabil", kravId)
            return null
        }
        RefusjonBeslutningHindring.UGYLDIG_STATUS,
        RefusjonBeslutningHindring.VURDERING_ENDRET,
        RefusjonBeslutningHindring.IKKE_BESLUTTER -> return null
    }
    val vurdering = krav.sisteVurdering ?: return null
    if (vurdering.utfall != utfall || vurdering.godkjentBelopKroner != godkjentBelop) return null

    val insert = RefusjonsvedtakTable.insertIgnore {
        it[refusjonskravId] = kravId
        it[forelopigRefusjonsvurderingId] = vurdering.id
        it[RefusjonsvedtakTable.utfall] = vurdering.utfall.name
        it[RefusjonsvedtakTable.godkjentBelop] = godkjentBelop
        it[RefusjonsvedtakTable.fattetAvIdent] = fattetAvIdent
        it[RefusjonsvedtakTable.fattetAvNavn] = fattetAvNavn
        it[fattetTidspunkt] = tidspunkt
        it[RefusjonsvedtakTable.eventId] = eventId
    }
    if (insert.insertedCount == 0) return null

    RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
        it[status] = if (utfall == Refusjonsutfall.AVSLAA) RefusjonskravStatuskode.AVSLATT.name
        else RefusjonskravStatuskode.GODKJENT.name
    }
    return LagretRefusjonsvedtak(insert[RefusjonsvedtakTable.id], vurdering)
}

/**
 * Lagrer returen og setter kravet tilbake til `KONTROLLERT`. Beslutteren beholdes. Sjekker status, versjon og
 * beslutter på nytt, men ikke habilitet. Brukes bare av
 * [no.nav.ekspertbistand.event.handlers.ReturnerRefusjonsvurdering]. Saken må være låst.
 * Returnerer true når returen ble lagret.
 */
@OptIn(ExperimentalTime::class)
fun returnerRefusjonsvurdering(sakId: UUID, data: EventData.RefusjonskravReturnert, eventId: Long): Boolean {
    val kravId = UUID.fromString(data.refusjonskravId)
    val krav = hentRefusjonskravBeslutning(sakId, kravId) ?: return false
    if (refusjonBeslutningHindring(krav, data.forelopigVurderingVersjon, data.returnertAvIdent, null) != null) {
        return false
    }
    val vurdering = krav.sisteVurdering ?: return false

    val lagret = RefusjonReturTable.insertIgnore {
        it[refusjonskravId] = kravId
        it[forelopigRefusjonsvurderingId] = vurdering.id
        it[returnertAvIdent] = data.returnertAvIdent
        it[returnertAvNavn] = data.returnertAvNavn
        it[aarsaker] = data.aarsaker.sorted().map { arsak -> arsak.name }
        it[forklaring] = data.forklaring
        it[RefusjonReturTable.eventId] = eventId
        it[opprettet] = data.tidspunkt
    }.insertedCount > 0
    if (!lagret) return false

    RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
        it[status] = RefusjonskravStatuskode.KONTROLLERT.name
    }
    return true
}
