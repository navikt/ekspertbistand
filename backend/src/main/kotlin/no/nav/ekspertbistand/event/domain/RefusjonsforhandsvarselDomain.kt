package no.nav.ekspertbistand.event.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.saksbehandling.SLADDET_NAVN
import no.nav.ekspertbistand.saksbehandling.somBrevdato
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@Serializable
data class RefusjonsforhandsvarselDomain(
    val brev: Brev,
    val kravDato: String,
    val svarfrist: String,
    val svarfristDato: LocalDate,
    val malversjon: Int,
) {
    init {
        require(!brev.begrunnelse.isNullOrBlank() && brev.begrunnelse.length <= 4000)
        require(malversjon > 0)
    }

    // Beholder brevformatet i lagrede varselhendelser, uavhengig av modellen for vedtaksbrev.
    @Serializable
    data class Brev(
        val dato: String,
        val deltaker: Deltaker,
        val arbeidsgiver: Arbeidsgiver,
        val soknadssum: String?,
        val innvilgetBelop: String?,
        val tiltaksperiode: Periode?,
        val refusjonsfrist: String?,
        val begrunnelse: String?,
        val navEnhet: String?,
        val saksbehandler: String?,
    )

    @Serializable
    data class Deltaker(val navn: String)

    @Serializable
    data class Arbeidsgiver(val navn: String, val orgnr: String)

    @Serializable
    data class Periode(val fra: String, val til: String)

    @OptIn(ExperimentalTime::class)
    fun medSendetidspunkt(tidspunkt: Instant): RefusjonsforhandsvarselDomain {
        val dato = tidspunkt.toLocalDateTime(TimeZone.of("Europe/Oslo")).date
        val frist = dato.plus(21, DateTimeUnit.DAY)
        return copy(brev = brev.copy(dato = dato.somBrevdato()), svarfrist = frist.somBrevdato(), svarfristDato = frist)
    }

    fun arkivkopi(adressebeskyttelse: SakDomain.Adressebeskyttelse?) =
        when (adressebeskyttelse) {
            SakDomain.Adressebeskyttelse.FORTROLIG,
            SakDomain.Adressebeskyttelse.STRENGT_FORTROLIG -> copy(brev = brev.copy(deltaker = Deltaker(SLADDET_NAVN)))
            null -> this
        }
}
