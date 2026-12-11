package no.nav.ekspertbistand.event.handlers

/** E-post og SMS til arbeidsgiver når Nav har svart på søknaden, med vedtak eller uten. */
internal const val epostTittel = "Nav – angående søknad om ekspertbistand"

internal fun eksterntVarselTekst(virksomhetsnavn: String) =
    "$virksomhetsnavn har fått svar på en søknad om ekspertbistand. Logg inn på Min side – arbeidsgiver på Nav sine sider for å se det."
