package no.nav.ekspertbistand.event.domain

import kotlinx.serialization.Serializable

@Serializable
enum class TiltaksgjennomforingAvsluttetArsakDomain {
    SLUTTDATO_PASSERT,
    SLUTTRAPPORT_BEKREFTET,
}
