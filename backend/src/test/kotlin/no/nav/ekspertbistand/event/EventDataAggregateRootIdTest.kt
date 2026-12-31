package no.nav.ekspertbistand.event

import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse
import no.nav.ekspertbistand.soknad.aggregateRootId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * P3-modelltestene: `EventData.aggregateRootId` er implementert for hver subklasse, gir forventet
 * verdi, og er aldri blank.
 */
class EventDataAggregateRootIdTest {

    private val soknadRoot = TestEventData.sampleSoknad.aggregateRootId
    private val tilsagnRoot = "1337:42:43"

    @Test
    fun `hver subklasse deriverer forventet aggregateRootId og aldri blank`() {
        val forventet: Map<EventData, String> = mapOf(
            EventData.SoknadInnsendt(TestEventData.sampleSoknad) to soknadRoot,
            TestEventData.innsendtSoknadJournalfoert to soknadRoot,
            TestEventData.soknadKopiDeltakerJournalfoert to soknadRoot,
            TestEventData.soknadKopiDeltakerDistribuert to soknadRoot,
            EventData.SakOpprettet(
                "11111111-1111-1111-1111-111111111111",
                "2026/1000001",
                TestEventData.sampleSoknad,
                Adressebeskyttelse.FORTROLIG,
                skjermet = true,
            ) to soknadRoot,
            EventData.TiltaksgjennomforingOpprettet(TestEventData.sampleSoknad, "2026202", 1) to soknadRoot,
            EventData.TilskuddsbrevMottatt(TestEventData.sampleSoknad, 1, TestEventData.sampleTilsagnData) to soknadRoot,
            EventData.TilskuddsbrevMottattKildeAltinn(1, TestEventData.sampleTilsagnData) to tilsagnRoot,
            EventData.TilskuddsbrevJournalfoert(TestEventData.sampleSoknad, 1, 2, TestEventData.sampleTilsagnData) to soknadRoot,
            EventData.TilskuddsbrevJournalfoertKildeAltinn(1, 2, TestEventData.sampleTilsagnData) to tilsagnRoot,
            EventData.SoknadAvlystIArena(TestEventData.sampleSoknad, TestEventData.sampleTiltaksgjennomforingEndret) to soknadRoot,
            EventData.SaksbehandlingStartetIArena(TestEventData.sampleSoknad, TestEventData.sampleTiltakssakEndret) to soknadRoot,
            EventData.TilsagnsdataLagret(TestEventData.sampleSoknad, TestEventData.sampleTilsagnData) to soknadRoot,
            EventData.TilskuddsbrevVist("1337:42:43", TestEventData.sampleSoknad) to soknadRoot,
            EventData.TilskuddsbrevVist("1337:42:43", null) to tilsagnRoot,
            TestEventData.sakOppdatert to soknadRoot,
            TestEventData.refusjonskravMottatt to soknadRoot,
            TestEventData.refusjonskravNyInnsendingKrevd to soknadRoot,
            TestEventData.refusjonskravKontrollert to soknadRoot,
            TestEventData.refusjonskravSendtTilBeslutter to soknadRoot,
            TestEventData.refusjonskravTildeltBeslutter to soknadRoot,
            TestEventData.refusjonskravGodkjent to soknadRoot,
            TestEventData.refusjonsvedtakLagret to soknadRoot,
            TestEventData.refusjonskravAvslatt to soknadRoot,
            TestEventData.refusjonsavslagLagret to soknadRoot,
            TestEventData.refusjonsvedtaksbrevJournalfoert to soknadRoot,
            TestEventData.refusjonskravForhandsvarselBestilt to soknadRoot,
            TestEventData.refusjonskravForhandsvarslet to soknadRoot,
            TestEventData.refusjonskravForhandsvarselJournalfoert to soknadRoot,
            TestEventData.refusjonskravForhandsvarselVarslet to soknadRoot,
            TestEventData.refusjonskravForhandsvarselBesvart to soknadRoot,
            TestEventData.refusjonskravReturnert to soknadRoot,
            TestEventData.sluttrapportMottatt to soknadRoot,
            TestEventData.sluttrapportBekreftet to soknadRoot,
            TestEventData.sluttrapportNyInnsendingKrevd to soknadRoot,
            TestEventData.tiltaksgjennomforingAvsluttet to soknadRoot,
            TestEventData.oebsBestillingStatusMottatt to soknadRoot,
            TestEventData.oebsFakturaStatusMottatt to soknadRoot,
            TestEventData.sakTildeltSaksbehandler to soknadRoot,
            TestEventData.sakFrigjort to soknadRoot,
            TestEventData.saksnotatOpprettet to soknadRoot,
            TestEventData.saksnotatEndret to soknadRoot,
            TestEventData.saksnotatSlettet to soknadRoot,
            TestEventData.sakTildeltBeslutter to soknadRoot,
            TestEventData.vilkarsvurderingOppdatert to soknadRoot,
            TestEventData.forelopigVedtakSendtTilBeslutter to soknadRoot,
            TestEventData.vedtakFattet to soknadRoot,
            TestEventData.vedtakLagret to soknadRoot,
            TestEventData.forelopigVedtakReturnert to soknadRoot,
            TestEventData.soknadAvsluttetUtenVedtak to soknadRoot,
            TestEventData.soknadAvsluttetUtenVedtakLagret to soknadRoot,
            TestEventData.avsluttUtenVedtakBrevDeltakerJournalfoert to soknadRoot,
            TestEventData.avsluttUtenVedtakBrevDeltakerDistribuert to soknadRoot,
            TestEventData.avsluttUtenVedtakBrevArbeidsgiverJournalfoert to soknadRoot,
            TestEventData.arbeidsgiverVarsletSoknadAvsluttet to soknadRoot,
            TestEventData.vedtaksbrevArbeidsgiverJournalfoert to soknadRoot,
            TestEventData.vedtaksbrevDeltakerJournalfoert to soknadRoot,
            TestEventData.vedtaksbrevDeltakerDistribuert to soknadRoot,
            TestEventData.arbeidsgiverVarsletVedtakFattet to soknadRoot,
            TestEventData.arbeidsgiverVarsletSoknadMottatt to soknadRoot,
            TestEventData.arbeidsgiverVarsletSoknadGodkjent to soknadRoot,
            TestEventData.arbeidsgiverVarsletSoknadAvlyst to soknadRoot,
            TestEventData.vedtaksbrevVist to soknadRoot,
        )

        forventet.forEach { (event, expected) ->
            assertEquals(expected, event.aggregateRootId, "feil aggregateRootId for ${event::class.simpleName}")
            assertTrue(event.aggregateRootId.isNotBlank(), "aggregateRootId er blank for ${event::class.simpleName}")
        }
    }

    @Test
    fun `alle sealedSubclasses er dekket og gir aldri blank aggregateRootId`() {
        val dekkede = TestEventData.allEventSamples.map { it::class }.toSet()
        val alle = EventData::class.sealedSubclasses.toSet()

        assertEquals(
            alle,
            dekkede,
            "Alle EventData-subklasser må ha et testeksempel. Mangler: ${alle - dekkede}"
        )

        TestEventData.allEventSamples.forEach { event ->
            assertTrue(
                event.aggregateRootId.isNotBlank(),
                "aggregateRootId er blank for ${event::class.simpleName}"
            )
        }
    }
}
