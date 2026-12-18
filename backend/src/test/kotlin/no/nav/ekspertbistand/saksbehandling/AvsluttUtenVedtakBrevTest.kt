package no.nav.ekspertbistand.saksbehandling

import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.SakDomain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class AvsluttUtenVedtakBrevTest {

    private fun data(mottaker: Mottaker) = avsluttUtenVedtakBrevData(
        saksnummer = "2026/1000001",
        deltaker = VedtaksbrevData.Deltaker(navn = "Ansatt NN", fnr = "12345678910"),
        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(navn = "Eksempel Bedrift AS", orgnr = "123456780"),
        tekstDeltaker = "Til deltaker",
        tekstArbeidsgiver = "Til arbeidsgiver",
        mottaker = mottaker,
        dato = LocalDate(2026, 12, 11),
    )

    @Test
    fun `hver kombinasjon av årsak og mottaker har sin egen mal og sitt eget filnavn`() {
        val kombinasjoner = Arsak.entries.flatMap { arsak -> Mottaker.entries.map { arsak to it } }

        assertEquals(
            listOf("trukketDeltaker", "trukketArbeidsgiver", "avvistDeltaker", "avvistArbeidsgiver"),
            kombinasjoner.map { (arsak, mottaker) -> avsluttUtenVedtakBrevMal(arsak, mottaker) },
        )
        assertEquals(
            listOf(
                "soknad-trukket-deltaker.pdf",
                "soknad-trukket-arbeidsgiver.pdf",
                "soknad-avvist-deltaker.pdf",
                "soknad-avvist-arbeidsgiver.pdf",
            ),
            kombinasjoner.map { (arsak, mottaker) -> avsluttUtenVedtakBrevFilnavn(arsak, mottaker) },
        )
    }

    @Test
    fun `brevet har bare teksten til mottakeren og formatert dato`() {
        assertEquals("Til deltaker", data(Mottaker.DELTAKER).tekst)
        assertEquals("Til arbeidsgiver", data(Mottaker.ARBEIDSGIVER).tekst)
        assertEquals("11. desember 2026", data(Mottaker.DELTAKER).dato)
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun `brevet fra eventen bruker søknaden i eventen og tidspunktet i Oslo-tid`() {
        val event = TestEventData.soknadAvsluttetUtenVedtakLagret.copy(
            tidspunkt = Instant.parse("2026-12-10T23:30:00Z"),
        )

        val brev = event.avsluttUtenVedtakBrev(Mottaker.ARBEIDSGIVER)

        assertEquals("11. desember 2026", brev.dato)
        assertEquals(event.tekstArbeidsgiver, brev.tekst)
        assertEquals(event.soknad.ansatt.navn, brev.deltaker.navn)
        assertEquals(event.soknad.ansatt.fnr, brev.deltaker.fnr)
        assertEquals(event.soknad.virksomhet.virksomhetsnavn, brev.arbeidsgiver.navn)
        assertEquals(event.soknad.virksomhet.virksomhetsnummer, brev.arbeidsgiver.orgnr)
        assertEquals(event.tekstDeltaker, event.avsluttUtenVedtakBrev(Mottaker.DELTAKER).tekst)
    }

    @Test
    fun `deltakers navn og fødselsnummer sladdes ved kode 6 og 7, ellers ikke`() {
        val brev = data(Mottaker.ARBEIDSGIVER)

        assertEquals(brev, brev.sladdVedAdressebeskyttelse(null))
        SakDomain.Adressebeskyttelse.entries.forEach {
            assertEquals(brev.copy(deltaker = SLADDET_DELTAKER), brev.sladdVedAdressebeskyttelse(it), "$it")
        }
    }
}
