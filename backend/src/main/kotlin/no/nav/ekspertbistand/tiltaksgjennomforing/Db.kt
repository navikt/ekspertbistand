package no.nav.ekspertbistand.tiltaksgjennomforing

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.saksbehandling.ForelopigVedtakTable
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.VedtakTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.select
import java.util.UUID
import kotlin.time.ExperimentalTime

/**
 * Saker der [EventData.TiltaksgjennomforingAvsluttet] er publisert. Primærnøkkelen gir én hendelse per
 * sak. Skriv bare via [avsluttTiltaksgjennomforing].
 */
@OptIn(ExperimentalTime::class)
object TiltaksgjennomforingAvsluttetTable : Table("tiltaksgjennomforing_avsluttet") {
    val sakId = javaUUID("sak_id")
    val arsak = enumerationByName<TiltaksgjennomforingAvsluttetArsakDomain>("arsak", 32)
    val tidspunkt = timestamp("tidspunkt")

    override val primaryKey = PrimaryKey(sakId)
}

/** Innvilget sak med tiltaksperioden fra beslutters vedtak. [tiltaksperiodeTil] er inklusiv. */
data class InnvilgetTiltaksperiode(
    val sakId: UUID,
    val soknadId: UUID,
    val tiltaksperiodeFra: LocalDate,
    val tiltaksperiodeTil: LocalDate,
)

private fun selectVedtattTiltaksperiode(): Query =
    SakTable
        .join(VedtakTable, JoinType.INNER, SakTable.sakId, VedtakTable.sakId)
        .join(ForelopigVedtakTable, JoinType.INNER, VedtakTable.forelopigVedtakId, ForelopigVedtakTable.id)
        .join(
            TiltaksgjennomforingAvsluttetTable,
            JoinType.LEFT,
            SakTable.sakId,
            TiltaksgjennomforingAvsluttetTable.sakId,
        )
        .select(
            SakTable.sakId,
            SakTable.soknadId,
            ForelopigVedtakTable.tiltaksperiodeFra,
            ForelopigVedtakTable.tiltaksperiodeTil,
        )

private fun erInnvilgetMedKildeEkspertbistand(): Op<Boolean> =
    (SakTable.kildeTilBehandling eq KildeTilBehandling.EKSPERTBISTAND.name) and
        (VedtakTable.utfall eq Saksstatus.INNVILGET.name) and
        ForelopigVedtakTable.tiltaksperiodeFra.isNotNull() and
        ForelopigVedtakTable.tiltaksperiodeTil.isNotNull()

private fun ResultRow.tilInnvilgetTiltaksperiode() = InnvilgetTiltaksperiode(
    sakId = this[SakTable.sakId],
    soknadId = this[SakTable.soknadId],
    tiltaksperiodeFra = this[ForelopigVedtakTable.tiltaksperiodeFra]!!,
    tiltaksperiodeTil = this[ForelopigVedtakTable.tiltaksperiodeTil]!!,
)

/**
 * Tiltaksperioden for saken, eller null hvis saken ikke har innvilget vedtak med kilde
 * `EKSPERTBISTAND`. Må kalles i en transaksjon.
 */
fun hentInnvilgetTiltaksperiode(sakId: UUID): InnvilgetTiltaksperiode? =
    selectVedtattTiltaksperiode()
        .where { (SakTable.sakId eq sakId) and erInnvilgetMedKildeEkspertbistand() }
        .singleOrNull()
        ?.tilInnvilgetTiltaksperiode()

/**
 * Innvilgede saker med kilde `EKSPERTBISTAND` der sluttdatoen er før [idag] og hendelsen ikke er
 * publisert. Må kalles i en transaksjon.
 */
fun finnSakerMedPassertSluttdato(idag: LocalDate): List<InnvilgetTiltaksperiode> =
    selectVedtattTiltaksperiode()
        .where {
            erInnvilgetMedKildeEkspertbistand() and
                (ForelopigVedtakTable.tiltaksperiodeTil less idag) and
                TiltaksgjennomforingAvsluttetTable.sakId.isNull()
        }
        .orderBy(ForelopigVedtakTable.tiltaksperiodeTil to SortOrder.ASC, SakTable.sakId to SortOrder.ASC)
        .map { it.tilInnvilgetTiltaksperiode() }
