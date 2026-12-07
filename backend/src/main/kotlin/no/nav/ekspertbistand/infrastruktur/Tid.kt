package no.nav.ekspertbistand.infrastruktur

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private val OSLO = TimeZone.of("Europe/Oslo")

@OptIn(ExperimentalTime::class)
fun datoIOslo(tidspunkt: Instant): LocalDate = tidspunkt.toLocalDateTime(OSLO).date

@OptIn(ExperimentalTime::class)
fun idag(clock: Clock): LocalDate = datoIOslo(clock.now())
