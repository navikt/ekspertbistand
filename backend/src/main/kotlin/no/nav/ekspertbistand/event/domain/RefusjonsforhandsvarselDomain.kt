package no.nav.ekspertbistand.event.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.saksbehandling.sladdVedAdressebeskyttelse
import no.nav.ekspertbistand.saksbehandling.somBrevdato
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@Serializable
data class RefusjonsforhandsvarselDomain(
    val brev: VedtaksbrevDomain,
    val kravDato: String,
    val svarfrist: String,
    val svarfristDato: LocalDate,
    val malversjon: Int,
) {
    init {
        require(!brev.begrunnelse.isNullOrBlank() && brev.begrunnelse.length <= 4000)
        require(malversjon > 0)
    }
    @OptIn(ExperimentalTime::class)
    fun medSendetidspunkt(tidspunkt: Instant): RefusjonsforhandsvarselDomain {
        val dato = tidspunkt.toLocalDateTime(TimeZone.of("Europe/Oslo")).date
        val frist = dato.plus(21, DateTimeUnit.DAY)
        return copy(brev = brev.copy(dato = dato.somBrevdato()), svarfrist = frist.somBrevdato(), svarfristDato = frist)
    }

    fun arkivkopi(adressebeskyttelse: SakDomain.Adressebeskyttelse?) =
        copy(brev = brev.tilVedtaksbrevData().sladdVedAdressebeskyttelse(adressebeskyttelse).tilDomain())
}
