package no.nav.ekspertbistand.tiltaksgjennomforing

import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Registrerer at tiltaksgjennomføringen er avsluttet og publiserer
 * [EventData.TiltaksgjennomforingAvsluttet] og [EventData.SakOppdatert], i transaksjonen til kalleren.
 * Returnerer `false` uten å publisere hvis saken allerede er registrert. Ved samtidige kall venter
 * `ON CONFLICT DO NOTHING` på den andre transaksjonen, så bare én publiserer.
 */
@OptIn(ExperimentalTime::class)
fun JdbcTransaction.avsluttTiltaksgjennomforing(
    sak: InnvilgetTiltaksperiode,
    arsak: TiltaksgjennomforingAvsluttetArsakDomain,
    sluttrapportId: String?,
    tidspunkt: Instant,
): Boolean {
    val sattInn = TiltaksgjennomforingAvsluttetTable.insertIgnore {
        it[TiltaksgjennomforingAvsluttetTable.sakId] = sak.sakId
        it[TiltaksgjennomforingAvsluttetTable.arsak] = arsak
        it[TiltaksgjennomforingAvsluttetTable.tidspunkt] = tidspunkt
    }.insertedCount > 0
    if (!sattInn) return false

    publishEventQueue(
        EventData.TiltaksgjennomforingAvsluttet(
            sakId = sak.sakId.toString(),
            soknadId = sak.soknadId.toString(),
            tiltaksperiodeFra = sak.tiltaksperiodeFra,
            tiltaksperiodeTil = sak.tiltaksperiodeTil,
            arsak = arsak,
            sluttrapportId = sluttrapportId,
            tidspunkt = tidspunkt,
        )
    )
    publishEventQueue(
        EventData.SakOppdatert(
            sakId = sak.sakId.toString(),
            soknadId = sak.soknadId.toString(),
            utfortAvRolle = AktorRolle.SYSTEM,
            utfortAvIdent = null,
            notat = saksloggNotat(arsak),
            tidspunkt = tidspunkt,
        )
    )
    return true
}

private fun saksloggNotat(arsak: TiltaksgjennomforingAvsluttetArsakDomain): String = when (arsak) {
    SLUTTDATO_PASSERT -> "Tiltaksgjennomføringen er avsluttet: sluttdato passert"
    SLUTTRAPPORT_BEKREFTET -> "Tiltaksgjennomføringen er avsluttet: sluttrapport bekreftet"
}
