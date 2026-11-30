package no.nav.ekspertbistand.event.domain

import kotlinx.serialization.Serializable

/** Utfallet saksbehandler sender til beslutter for et refusjonskrav. Bare godkjenning finnes nå. */
@Serializable
enum class RefusjonsutfallDomain {
    GODKJENN,
}

/** Beslutters årsak til å returnere en foreløpig vurdering. */
@Serializable
enum class ReturArsakDomain {
    FEIL_REGELFORSTAELSE,
    FEIL_FAKTA,
    ANNET,
}
