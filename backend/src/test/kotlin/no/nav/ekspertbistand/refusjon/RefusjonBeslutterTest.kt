package no.nav.ekspertbistand.refusjon

import io.ktor.http.HttpStatusCode
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.event.handlers.GodkjennRefusjonskrav
import no.nav.ekspertbistand.event.handlers.LagreForelopigRefusjonsvurdering
import no.nav.ekspertbistand.event.handlers.ReturnerRefusjonsvurdering
import no.nav.ekspertbistand.event.handlers.TildelRefusjonBeslutter
import no.nav.ekspertbistand.infrastruktur.UgyldigInputException
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreFattetVedtak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.BESLUTTER_INHABIL
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.SAK_UGYLDIG_KILDE
import no.nav.ekspertbistand.saksbehandling.KildeTilBehandling
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.hentMottatteInnsendinger
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import no.nav.ekspertbistand.vedlegg.SluttrapportTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class RefusjonBeslutterTest {
    private val saksbehandler = "A123456"
    private val beslutter = "B123456"

    private fun opprett(
        database: Database,
        sluttrapport: SluttrapportStatus?,
        belopOre: Long,
        kravStatus: RefusjonskravStatuskode,
    ): Pair<LagretSak, UUID> {
        val sak = lagreSoknadOgSak(database, behandlendeEnhet = "1234")
        transaction(database) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[status] = Saksstatus.INNVILGET.name
                it[saksbehandlerIdent] = saksbehandler
                it[saksbehandlerNavn] = "Saksbehandler"
            }
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) { it[status] = SoknadStatus.godkjent.name }
            lagreFattetVedtak(sak.sakId, ForelopigUtfall.INNVILGE, 1000)
            if (sluttrapport != null) SluttrapportTable.insert {
                it[sakId] = sak.sakId
                it[status] = sluttrapport.name
            }
        }
        val kravId = RefusjonDb(database).lagreRefusjonskrav(
            sak.soknadId, "987654321", "42", belopOre, listOf(RefusjonsfilInput("faktura.pdf", byteArrayOf(1))),
        )
        transaction(database) {
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) { it[status] = kravStatus.name }
        }
        return sak to kravId
    }

    private inline fun <reified T : EventData> sisteEvent(database: Database): T = transaction(database) {
        QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }.filterIsInstance<T>().last()
    }

    private fun sendTilBeslutter(database: Database, sak: LagretSak, kravId: UUID, ident: String) =
        transaction(database) {
            publiserForelopigRefusjonsvurdering(
                sakId = sak.sakId,
                kravId = kravId,
                utfall = Refusjonsutfall.GODKJENN,
                navIdent = ident,
                navn = "Saksbehandler",
                tidspunkt = Clock.System.now(),
            )
        }

    private fun tildel(database: Database, sak: LagretSak, kravId: UUID, ident: String) = transaction(database) {
        publiserRefusjonBeslutterTildeling(sak.sakId, kravId, ident, "Beslutter", Clock.System.now())
    }

    private fun godkjenn(database: Database, sak: LagretSak, kravId: UUID, versjon: Int, ident: String) =
        transaction(database) {
            publiserRefusjonsvedtak(sak.sakId, kravId, versjon, ident, "Beslutter", Clock.System.now())
        }

    private fun returner(database: Database, sak: LagretSak, kravId: UUID, versjon: Int, ident: String) =
        transaction(database) {
            publiserRefusjonRetur(
                sakId = sak.sakId,
                kravId = kravId,
                request = RefusjonReturRequest(versjon, setOf(ReturArsak.FEIL_FAKTA), "Sjekk beløpet"),
                navIdent = ident,
                navn = "Beslutter",
                tidspunkt = Clock.System.now(),
            )
        }

    private fun status(database: Database, kravId: UUID): RefusjonskravStatuskode = transaction(database) {
        RefusjonskravStatuskode.valueOf(
            RefusjonskravTable.selectAll().where { RefusjonskravTable.id eq kravId }.single()[RefusjonskravTable.status]
        )
    }

    private suspend fun sendOgTildel(database: Database, sak: LagretSak, kravId: UUID, eventId: Long) {
        assertEquals(HttpStatusCode.Accepted, sendTilBeslutter(database, sak, kravId, saksbehandler).status)
        assertIs<EventHandledResult.Success>(
            LagreForelopigRefusjonsvurdering(database).handle(Event(eventId, sisteEvent<EventData.RefusjonskravSendtTilBeslutter>(database)))
        )
        assertEquals(HttpStatusCode.Accepted, tildel(database, sak, kravId, beslutter).status)
        assertIs<EventHandledResult.Success>(
            TildelRefusjonBeslutter(database).handle(Event(eventId + 1, sisteEvent<EventData.RefusjonskravTildeltBeslutter>(database)))
        )
    }

    @Test
    fun `godkjenning går via beslutter til GODKJENT`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database, SluttrapportStatus.BEKREFTET, 50_000, RefusjonskravStatuskode.KONTROLLERT)
        sendOgTildel(database, sak, kravId, 100L)
        assertEquals(RefusjonskravStatuskode.TIL_BESLUTNING, status(database, kravId))

        assertEquals(BESLUTTER_INHABIL, tildel(database, sak, kravId, saksbehandler).kode)
        assertEquals(IKKE_TILDELT_BESLUTTER, godkjenn(database, sak, kravId, 1, "C123456").kode)
        assertEquals(REFUSJONSVURDERING_ENDRET, godkjenn(database, sak, kravId, 2, beslutter).kode)

        assertEquals(HttpStatusCode.Accepted, godkjenn(database, sak, kravId, 1, beslutter).status)
        val event = sisteEvent<EventData.RefusjonskravGodkjent>(database)
        assertEquals(50_000, event.godkjentBelop)
        val handler = GodkjennRefusjonskrav(database)
        assertIs<EventHandledResult.Success>(handler.handle(Event(200L, event)))
        assertIs<EventHandledResult.Success>(handler.handle(Event(200L, event)))
        assertEquals(RefusjonskravStatuskode.GODKJENT, status(database, kravId))
        transaction(database) {
            val vedtak = assertNotNull(hentRefusjonsvedtak(kravId))
            assertEquals(1, vedtak.forelopigVurderingVersjon)
            assertEquals(50_000, vedtak.godkjentBelopOre)
        }
        assertEquals(REFUSJONSKRAV_ENDRET, godkjenn(database, sak, kravId, 1, beslutter).kode)
    }

    @Test
    fun `retur setter kravet tilbake til KONTROLLERT og gir ny versjon`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database, SluttrapportStatus.BEKREFTET, 50_000, RefusjonskravStatuskode.KONTROLLERT)
        sendOgTildel(database, sak, kravId, 100L)

        assertEquals(HttpStatusCode.Accepted, returner(database, sak, kravId, 1, beslutter).status)
        assertIs<EventHandledResult.Success>(
            ReturnerRefusjonsvurdering(database).handle(Event(300L, sisteEvent<EventData.RefusjonskravReturnert>(database)))
        )
        assertEquals(RefusjonskravStatuskode.KONTROLLERT, status(database, kravId))
        transaction(database) {
            assertEquals(true, hentMottatteInnsendinger(listOf(sak.sakId))[sak.sakId]?.refusjonskrav?.harRetur)
            val retur = assertNotNull(hentSisteRefusjonRetur(kravId))
            assertEquals(listOf(ReturArsak.FEIL_FAKTA), retur.aarsaker)
            assertEquals(1, retur.forelopigVurderingVersjon)
        }

        assertEquals(HttpStatusCode.Accepted, sendTilBeslutter(database, sak, kravId, saksbehandler).status)
        assertIs<EventHandledResult.Success>(
            LagreForelopigRefusjonsvurdering(database).handle(Event(400L, sisteEvent<EventData.RefusjonskravSendtTilBeslutter>(database)))
        )
        transaction(database) {
            assertEquals(2, hentSisteForelopigRefusjonsvurdering(kravId)?.versjon)
            assertEquals(beslutter, hentRefusjonskravBeslutning(sak.sakId, kravId)?.beslutterIdent)
        }
        assertEquals(REFUSJONSVURDERING_ENDRET, godkjenn(database, sak, kravId, 1, beslutter).kode)
    }

    @Test
    fun `sending til beslutter krever bekreftet sluttrapport`() {
        (listOf(null) + SluttrapportStatus.entries.filter { it != SluttrapportStatus.BEKREFTET }).forEach { status ->
            testApplicationWithDatabase { db ->
                val database = db.config.jdbcDatabase
                val (sak, kravId) = opprett(database, status, 50_000, RefusjonskravStatuskode.KONTROLLERT)
                assertEquals(SLUTTRAPPORT_IKKE_BEKREFTET, sendTilBeslutter(database, sak, kravId, saksbehandler).kode)
            }
        }
    }

    @Test
    fun `sending til beslutter krever kontrollert krav`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database, SluttrapportStatus.BEKREFTET, 50_000, RefusjonskravStatuskode.MOTTATT)
        assertEquals(REFUSJONSKRAV_ENDRET, sendTilBeslutter(database, sak, kravId, saksbehandler).kode)
    }

    @Test
    fun `sending til beslutter avvises ved for høyt beløp, feil saksbehandler og Arena-sak`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database, SluttrapportStatus.BEKREFTET, 50_000, RefusjonskravStatuskode.KONTROLLERT)
        // Innsendingen stopper for høye beløp, så vakten testes ved at kravet endres etterpå.
        transaction(database) {
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) { it[belopOre] = 100_001 }
        }
        assertEquals(BELOP_OVER_TILSKUDD, sendTilBeslutter(database, sak, kravId, saksbehandler).kode)
        assertEquals(HttpStatusCode.Forbidden, sendTilBeslutter(database, sak, kravId, "Z999999").status)
        transaction(database) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) { it[kildeTilBehandling] = KildeTilBehandling.ARENA.name }
        }
        assertEquals(SAK_UGYLDIG_KILDE, sendTilBeslutter(database, sak, kravId, saksbehandler).kode)
    }

    @Test
    fun `retur valideres som for søknaden`() {
        assertFailsWith<UgyldigInputException> { validerRefusjonRetur(RefusjonReturRequest(1, emptySet(), "x")) }
        assertFailsWith<UgyldigInputException> {
            validerRefusjonRetur(RefusjonReturRequest(1, setOf(ReturArsak.ANNET), "   "))
        }
        assertFailsWith<UgyldigInputException> {
            validerRefusjonRetur(RefusjonReturRequest(1, setOf(ReturArsak.ANNET), "x".repeat(1001)))
        }
        assertEquals("ok", validerRefusjonRetur(RefusjonReturRequest(1, setOf(ReturArsak.ANNET), " ok ")).forklaring)
    }
}
