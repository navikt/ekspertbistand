package no.nav.ekspertbistand.event.domain

import kotlinx.serialization.Serializable

/** Utfallet saksbehandler sender til beslutter for et refusjonskrav. */
@Serializable
enum class RefusjonsutfallDomain {
    GODKJENN,
    GODKJENN_REDUSERT,
    AVSLAA,
}

/** Beslutters årsak til å returnere en foreløpig vurdering. */
@Serializable
enum class ReturArsakDomain {
    FEIL_REGELFORSTAELSE,
    FEIL_FAKTA,
    ANNET,
}
