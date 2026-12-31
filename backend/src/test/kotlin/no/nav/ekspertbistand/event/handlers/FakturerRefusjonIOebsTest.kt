package no.nav.ekspertbistand.event.handlers

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.infrastruktur.successAzureAdTokenProvider
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.oebs.integration.BestillingStatusType
import no.nav.ekspertbistand.oebs.integration.Kontonummer
import no.nav.ekspertbistand.oebs.integration.OebsBestillingMelding
import no.nav.ekspertbistand.oebs.integration.OkonomiPart
import no.nav.ekspertbistand.oebs.integration.OpprettFaktura
import no.nav.ekspertbistand.oebs.integration.Periode
import no.nav.ekspertbistand.oebs.integration.Valuta
import no.nav.ekspertbistand.oebs.model.OebsBestillingStatus
import no.nav.ekspertbistand.oebs.model.OebsFakturaLopenummer
import no.nav.ekspertbistand.oebs.model.OebsOutbox
import no.nav.ekspertbistand.refusjon.ForelopigRefusjonsvurderingTable
import no.nav.ekspertbistand.refusjon.RefusjonDb
import no.nav.ekspertbistand.refusjon.RefusjonsfilInput
import no.nav.ekspertbistand.refusjon.RefusjonskravStatuskode
import no.nav.ekspertbistand.refusjon.RefusjonskravTable
import no.nav.ekspertbistand.refusjon.RefusjonsvedtakTable
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.SakBestillingTable
import no.nav.ekspertbistand.saksbehandling.SakFakturaTable
import no.nav.ekspertbistand.sokos.KontoregisterClient
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class FakturerRefusjonIOebsTest {
    private val kontonr = "12345678901"
    private val innstiltTidspunkt = Instant.parse("2027-01-10T08:00:00Z")
    private val fattetTidspunkt = Instant.parse("2027-01-11T09:00:00Z")

    private data class Grunnlag(
        val sak: LagretSak,
        val kravId: UUID,
        val vedtakId: Long,
        val bestillingsnummer: String,
    )

    private fun kontoregister(status: HttpStatusCode = HttpStatusCode.OK): KontoregisterClient {
        val engine = MockEngine { request ->
            val orgnr = request.url.rawSegments.last()
            when (status) {
                HttpStatusCode.OK -> respond(
                    content = """{"mottaker": "$orgnr", "kontonr": "$kontonr"}""",
                    status = status,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respondError(status)
            }
        }
        return KontoregisterClient(
            defaultHttpClient = HttpClient(engine) { install(ContentNegotiation) { json() } },
            tokenProvider = successAzureAdTokenProvider,
        )
    }

    private fun handler(database: Database, kontoregister: KontoregisterClient = kontoregister()) =
        FakturerRefusjonIOebs(database, kontoregister)

    /**
     * Innvilget sak med bestilling i OeBS (9999 kr, 22.11.2026–31.12.2026) og et lagret refusjonsvedtak på
     * [godkjentBelop].
     */
    private suspend fun godkjentRefusjon(
        database: Database,
        godkjentBelop: Int = 9999,
        status: BestillingStatusType? = BestillingStatusType.AKTIV,
    ): Grunnlag {
        val sak = tilBeslutning(database, sak = lagreSoknadOgSak(database, behandlendeEnhet = "4242"))
        assertIs<EventHandledResult.Success>(BestillTilsagnIOebs(database).handle(lagreVedtak(database, vedtakFattet(sak))))
        val bestillingsnummer = transaction(database) {
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) { it[SoknadTable.status] = SoknadStatus.godkjent.name }
            SakBestillingTable.select(SakBestillingTable.bestillingsnummer)
                .where { SakBestillingTable.sakId eq sak.sakId }
                .single()[SakBestillingTable.bestillingsnummer]
        }
        if (status != null) settBestillingStatus(database, bestillingsnummer, status)

        val kravId = RefusjonDb(database).lagreRefusjonskrav(
            sak.soknadId, "987654321", "42", 9999, listOf(RefusjonsfilInput("faktura.pdf", byteArrayOf(1))),
        )
        val utfall = if (godkjentBelop == 9999) "GODKJENN" else "GODKJENN_REDUSERT"
        val vedtakId = transaction(database) {
            val vurderingId = ForelopigRefusjonsvurderingTable.insert {
                it[refusjonskravId] = kravId
                it[versjon] = 1
                it[eventId] = 300
                it[ForelopigRefusjonsvurderingTable.utfall] = utfall
                it[ForelopigRefusjonsvurderingTable.godkjentBelop] = godkjentBelop
                it[begrunnelseArbeidsgiver] = if (utfall == "GODKJENN") null else "Redusert"
                it[innstiltAvIdent] = SAKSBEHANDLER_IDENT
                it[innstiltAvNavn] = "Saksbehandler"
                it[sendtTidspunkt] = this@FakturerRefusjonIOebsTest.innstiltTidspunkt
            }[ForelopigRefusjonsvurderingTable.id]
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                it[RefusjonskravTable.status] = RefusjonskravStatuskode.GODKJENT.name
            }
            RefusjonsvedtakTable.insert {
                it[refusjonskravId] = kravId
                it[forelopigRefusjonsvurderingId] = vurderingId
                it[RefusjonsvedtakTable.utfall] = utfall
                it[RefusjonsvedtakTable.godkjentBelop] = godkjentBelop
                it[fattetAvIdent] = BESLUTTER_IDENT
                it[fattetAvNavn] = "Beslutter"
                it[fattetTidspunkt] = this@FakturerRefusjonIOebsTest.fattetTidspunkt
                it[eventId] = 301
            }[RefusjonsvedtakTable.id]
        }
        return Grunnlag(sak, kravId, vedtakId, bestillingsnummer)
    }

    private fun settBestillingStatus(database: Database, bestillingsnummer: String, status: BestillingStatusType) =
        transaction(database) {
            OebsBestillingStatus.upsert {
                it[OebsBestillingStatus.bestillingsnummer] = bestillingsnummer
                it[OebsBestillingStatus.status] = status.name
                it[rawJson] = JsonObject(emptyMap())
            }
        }

    private fun vedtakLagret(grunnlag: Grunnlag, godkjentBelop: Int = 9999, eventId: Long = 500L) = Event(
        eventId,
        EventData.RefusjonsvedtakLagret(
            refusjonsvedtakId = grunnlag.vedtakId,
            refusjonskravId = grunnlag.kravId.toString(),
            sakId = grunnlag.sak.sakId.toString(),
            soknadId = grunnlag.sak.soknadId.toString(),
            utfall = if (godkjentBelop == 9999) RefusjonsutfallDomain.GODKJENN else RefusjonsutfallDomain.GODKJENN_REDUSERT,
            godkjentBelop = godkjentBelop,
            innstiltAvIdent = SAKSBEHANDLER_IDENT,
            innstiltAvNavn = "Saksbehandler",
            innstiltTidspunkt = innstiltTidspunkt,
            fattetAvIdent = BESLUTTER_IDENT,
            fattetAvNavn = "Beslutter",
            tidspunkt = fattetTidspunkt,
            brev = TestEventData.sampleRefusjonsvedtaksbrev(
                if (godkjentBelop == 9999) RefusjonsutfallDomain.GODKJENN else RefusjonsutfallDomain.GODKJENN_REDUSERT,
            ),
            sak = TestEventData.sampleSakDomain.copy(sakId = grunnlag.sak.sakId.toString()),
        ),
    )

    private fun fakturaer(database: Database): List<ResultRow> = transaction(database) {
        OebsOutbox.selectAll().where { OebsOutbox.meldingstype eq "FAKTURA" }.orderBy(OebsOutbox.id).toList()
    }

    private fun sakFakturaer(database: Database): List<ResultRow> = transaction(database) {
        SakFakturaTable.selectAll().toList()
    }

    private fun ingenFaktura(database: Database) {
        assertEquals(emptyList(), fakturaer(database))
        assertEquals(emptyList(), sakFakturaer(database))
    }

    @Test
    fun `godkjent refusjonskrav på aktiv bestilling gir faktura i outbox og sak_faktura`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val grunnlag = godkjentRefusjon(database)

        assertIs<EventHandledResult.Success>(handler(database).handle(vedtakLagret(grunnlag)))

        val fakturanummer = "${grunnlag.bestillingsnummer}-1"
        val beskrivelse = "Tiltakstype: Ekspertbistand\n" +
            "Periode: 22.11.2026 - 31.12.2026\n" +
            "Tilsagnsnummer: ${grunnlag.bestillingsnummer}"
        val rad = fakturaer(database).single()
        assertEquals(grunnlag.bestillingsnummer, rad[OebsOutbox.bestillingsnummer])
        assertEquals(
            OebsBestillingMelding.Faktura(
                OpprettFaktura(
                    fakturanummer = fakturanummer,
                    bestillingsnummer = grunnlag.bestillingsnummer,
                    betalingsinformasjon = OpprettFaktura.Betalingsinformasjon.BBan(
                        kontonummer = Kontonummer(kontonr),
                        referanse = OpprettFaktura.Betalingsreferanse.MeldingTilMottaker(beskrivelse),
                    ),
                    belop = 9999,
                    periode = Periode(start = LocalDate(2026, 11, 22), slutt = LocalDate(2027, 1, 1)),
                    behandletAv = OkonomiPart.NavAnsatt(SAKSBEHANDLER_IDENT),
                    behandletTidspunkt = innstiltTidspunkt,
                    besluttetAv = OkonomiPart.NavAnsatt(BESLUTTER_IDENT),
                    besluttetTidspunkt = fattetTidspunkt,
                    gjorOppBestilling = true,
                    beskrivelse = beskrivelse,
                    valuta = Valuta.NOK,
                )
            ),
            rad[OebsOutbox.meldingJson],
        )

        val sakFaktura = sakFakturaer(database).single()
        assertEquals(grunnlag.sak.sakId, sakFaktura[SakFakturaTable.sakId])
        assertEquals(grunnlag.vedtakId, sakFaktura[SakFakturaTable.refusjonsvedtakId])
        assertEquals(grunnlag.bestillingsnummer, sakFaktura[SakFakturaTable.bestillingsnummer])
        assertEquals(fakturanummer, sakFaktura[SakFakturaTable.fakturanummer])
        assertEquals(9999, sakFaktura[SakFakturaTable.belop])
        assertEquals(LocalDate(2026, 11, 22), sakFaktura[SakFakturaTable.periodeFra])
        assertEquals(LocalDate(2026, 12, 31), sakFaktura[SakFakturaTable.periodeTil])
        assertEquals(true, sakFaktura[SakFakturaTable.gjorOppBestilling])
        assertEquals(500L, sakFaktura[SakFakturaTable.eventId])
    }

    @Test
    fun `redusert beløp faktureres med godkjent beløp og gjør opp bestillingen`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val grunnlag = godkjentRefusjon(database, godkjentBelop = 4000)

        assertIs<EventHandledResult.Success>(handler(database).handle(vedtakLagret(grunnlag, godkjentBelop = 4000)))

        val melding = assertIs<OebsBestillingMelding.Faktura>(fakturaer(database).single()[OebsOutbox.meldingJson])
        assertEquals(4000, melding.payload.belop)
        assertEquals(true, melding.payload.gjorOppBestilling)
        assertEquals(4000, sakFakturaer(database).single()[SakFakturaTable.belop])
    }

    @Test
    fun `bestilling som ikke er aktiv gir transientError, og fakturaen lages når den blir aktiv`() {
        listOf(null, BestillingStatusType.SENDT, BestillingStatusType.FEILET).forEach { status ->
            testApplicationWithDatabase {
                val database = it.config.jdbcDatabase
                val grunnlag = godkjentRefusjon(database, status = status)
                val event = vedtakLagret(grunnlag)

                assertIs<EventHandledResult.TransientError>(handler(database).handle(event), "status $status")
                ingenFaktura(database)

                settBestillingStatus(database, grunnlag.bestillingsnummer, BestillingStatusType.AKTIV)
                assertIs<EventHandledResult.Success>(handler(database).handle(event))
                assertEquals(1, fakturaer(database).size)
                assertEquals("${grunnlag.bestillingsnummer}-1", sakFakturaer(database).single()[SakFakturaTable.fakturanummer])
            }
        }
    }

    @Test
    fun `annullert eller oppgjort bestilling gir unrecoverableError`() {
        listOf(BestillingStatusType.ANNULLERING_SENDT, BestillingStatusType.ANNULLERT, BestillingStatusType.OPPGJORT)
            .forEach { status ->
                testApplicationWithDatabase {
                    val database = it.config.jdbcDatabase
                    val grunnlag = godkjentRefusjon(database, status = status)

                    assertIs<EventHandledResult.UnrecoverableError>(
                        handler(database).handle(vedtakLagret(grunnlag)),
                        "status $status",
                    )
                    ingenFaktura(database)
                }
            }
    }

    @Test
    fun `manglende kontonummer eller feil i Kontoregisteret gir transientError`() {
        listOf(HttpStatusCode.NotFound, HttpStatusCode.InternalServerError).forEach { status ->
            testApplicationWithDatabase {
                val database = it.config.jdbcDatabase
                val grunnlag = godkjentRefusjon(database)

                val resultat = handler(database, kontoregister(status)).handle(vedtakLagret(grunnlag))

                val feil = assertIs<EventHandledResult.TransientError>(resultat, "Kontoregisteret svarer $status")
                assertTrue("987654321" !in feil.message, "orgnr skal bare til teamLog")
                assertEquals(null, feil.details)
                ingenFaktura(database)

                assertIs<EventHandledResult.Success>(handler(database).handle(vedtakLagret(grunnlag)))
                assertEquals(1, fakturaer(database).size)
            }
        }
    }

    @Test
    fun `beløp over bestilt gir unrecoverableError`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val grunnlag = godkjentRefusjon(database)

        assertIs<EventHandledResult.UnrecoverableError>(handler(database).handle(vedtakLagret(grunnlag, godkjentBelop = 10_000)))
        ingenFaktura(database)
    }

    @Test
    fun `samme vedtak to ganger gir én faktura`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val grunnlag = godkjentRefusjon(database)
        val handler = handler(database)

        assertIs<EventHandledResult.Success>(handler.handle(vedtakLagret(grunnlag)))
        assertIs<EventHandledResult.Success>(handler.handle(vedtakLagret(grunnlag)))
        assertIs<EventHandledResult.Success>(handler.handle(vedtakLagret(grunnlag, eventId = 501L)))

        assertEquals(1, fakturaer(database).size)
        assertEquals(1, sakFakturaer(database).size)
        val nesteLopenr = transaction(database) {
            OebsFakturaLopenummer.selectAll()
                .where { OebsFakturaLopenummer.bestillingsnummer eq grunnlag.bestillingsnummer }
                .single()[OebsFakturaLopenummer.nesteLopenr]
        }
        assertEquals(2, nesteLopenr)
    }
}
