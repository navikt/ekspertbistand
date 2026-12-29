package no.nav.ekspertbistand.tiltakshistorikk

import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class AndreTiltakTest {
    private val idag = LocalDate(2026, 12, 29)
    private val sakId = "0b6f0c9e-8a1d-4a5e-9c55-2f1e2d3c4b5a"

    @Test
    fun `teller pågående og planlagte tiltak fra alle kildene`() {
        mapOf(
            "ArenaDeltakelse" to listOf(
                "AKTUELL", "INFORMASJONSMOTE", "TAKKET_JA_TIL_TILBUD", "TILBUD", "VENTELISTE", "GJENNOMFORES",
            ),
            "TeamKometDeltakelse" to listOf(
                "UTKAST_TIL_PAMELDING", "SOKT_INN", "VURDERES", "VENTELISTE", "VENTER_PA_OPPSTART", "DELTAR",
            ),
            "TeamTiltakAvtale" to listOf("PAABEGYNT", "MANGLER_GODKJENNING", "KLAR_FOR_OPPSTART", "GJENNOMFORES"),
        ).forEach { (type, statuser) ->
            statuser.forEach { assertEquals(1, antall(deltakelse(type, it)), "$type $it") }
        }
    }

    @Test
    fun `teller ikke avsluttede, avbrutte og uferdige deltakelser`() {
        mapOf(
            "ArenaDeltakelse" to listOf(
                "AVSLAG", "DELTAKELSE_AVBRUTT", "FEILREGISTRERT", "FULLFORT", "GJENNOMFORING_AVBRUTT",
                "GJENNOMFORING_AVLYST", "IKKE_AKTUELL", "IKKE_MOTT", "TAKKET_NEI_TIL_TILBUD",
            ),
            "TeamKometDeltakelse" to listOf(
                "AVBRUTT", "AVBRUTT_UTKAST", "FEILREGISTRERT", "FULLFORT", "HAR_SLUTTET", "IKKE_AKTUELL",
                "KLADD", "PABEGYNT_REGISTRERING",
            ),
            "TeamTiltakAvtale" to listOf("AVSLUTTET", "AVBRUTT", "ANNULLERT"),
        ).forEach { (type, statuser) ->
            statuser.forEach { assertEquals(0, antall(deltakelse(type, it)), "$type $it") }
        }
    }

    @Test
    fun `sluttdato før i dag telles ikke`() {
        val deltar = deltakelse("TeamKometDeltakelse", "DELTAR")

        assertEquals(0, antall(deltar.copy(sluttDato = LocalDate(2026, 12, 28))))
        assertEquals(1, antall(deltar.copy(sluttDato = idag)))
        assertEquals(1, antall(deltar.copy(sluttDato = null)))
    }

    @Test
    fun `saken man står på telles ikke`() {
        val egen = deltakelse("TeamTiltakAvtale", "GJENNOMFORES", id = sakId.uppercase())
        val annen = deltakelse("TeamTiltakAvtale", "GJENNOMFORES")

        assertEquals(1, antall(egen, annen))
    }

    @Test
    fun `ukjent type og status telles`() {
        assertEquals(1, antall(deltakelse("NyType", "AVSLUTTET")))
        assertEquals(1, antall(deltakelse("ArenaDeltakelse", "NY_STATUS")))
    }

    @Test
    fun `tom historikk gir 0`() {
        assertEquals(0, antall())
    }

    private fun antall(vararg deltakelser: Tiltaksdeltakelse) =
        antallAndreTiltak(deltakelser.toList(), sakId, idag)

    private fun deltakelse(type: String, status: String, id: String = "11111111-1111-1111-1111-111111111111") =
        Tiltaksdeltakelse(type, id, status)
}
