@file:OptIn(ExperimentalTime::class)

package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding.Status
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Kontrakten mot Team Valp. Endringer her må avtales med dem, se `tiltakshistorikk/README.md`. */
class EkspertbistandDeltakelseMeldingTest {

    private val fnr = "12345678910"

    private val melding = EkspertbistandDeltakelseMelding(
        deltakelseId = "0b6f0c9e-8a1d-4a5e-9c55-2f1e2d3c4b5a",
        deltakerFnr = fnr,
        virksomhetsnummer = "987654321",
        startDato = LocalDate(2026, 12, 1),
        sluttDato = LocalDate(2026, 12, 31),
        status = Status.KLAR_FOR_OPPSTART,
        opprettetTidspunkt = Instant.parse("2026-11-30T12:00:00Z"),
        sistEndret = Instant.parse("2026-11-30T12:00:00Z"),
    )

    @Test
    fun `serialiseres til JSON-en i kontrakten`() {
        val forventet = """
            {
              "deltakelseId": "0b6f0c9e-8a1d-4a5e-9c55-2f1e2d3c4b5a",
              "deltakerFnr": "12345678910",
              "virksomhetsnummer": "987654321",
              "startDato": "2026-12-01",
              "sluttDato": "2026-12-31",
              "status": "KLAR_FOR_OPPSTART",
              "opprettetTidspunkt": "2026-11-30T12:00:00Z",
              "sistEndret": "2026-11-30T12:00:00Z"
            }
        """.trimIndent()

        assertEquals(
            Json.parseToJsonElement(forventet),
            Json.parseToJsonElement(EkspertbistandDeltakelseMelding.json.encodeToString(melding)),
        )
    }

    @Test
    fun `statusverdiene har navnene i kontrakten`() {
        val navn = Status.entries.map {
            val json = EkspertbistandDeltakelseMelding.json.encodeToString(melding.copy(status = it))
            Json.parseToJsonElement(json).jsonObject["status"]
        }
        assertEquals(
            listOf("KLAR_FOR_OPPSTART", "GJENNOMFORES", "AVSLUTTET", "AVBRUTT", "ANNULLERT").map(::JsonPrimitive),
            navn,
        )
    }

    @Test
    fun `toString har ikke fodselsnummer`() {
        assertFalse(melding.toString().contains(fnr))
    }
}
