package no.nav.ekspertbistand.saksbehandling

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.di.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import no.nav.common.audit_log.cef.CefMessage
import no.nav.common.audit_log.log.AuditLogger
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.configureServer
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.dokument.pdf.PdfKonverterer
import no.nav.ekspertbistand.entraproxy.EntraBerikelseCache
import no.nav.ekspertbistand.entraproxy.EntraProxyClient
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.mockEntraProxyFull
import no.nav.ekspertbistand.refusjon.RefusjonDb
import no.nav.ekspertbistand.refusjon.RefusjonskravStatuskode
import no.nav.ekspertbistand.refusjon.RefusjonskravTable
import no.nav.ekspertbistand.refusjon.RefusjonsfilInput
import no.nav.ekspertbistand.refusjon.Refusjonsutfall
import no.nav.ekspertbistand.refusjon.configureRefusjonBeslutterApiV1
import no.nav.ekspertbistand.refusjon.hentSisteForelopigRefusjonsvurdering
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.handlers.LagreForelopigRefusjonsvurdering
import no.nav.ekspertbistand.event.handlers.GodkjennRefusjonskrav
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreFattetVedtak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import no.nav.ekspertbistand.vedlegg.SluttrapportTable
import no.nav.ekspertbistand.vedlegg.VedleggDb
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class SakDokumentApiTest {

    private val gyldigToken = "valid-azure-token"
    private val navIdent = "A123456"
    private val saksbehandlerGrupper = """[{ "rolle": "0000-CA-Ekspertbistand_Saksbehandler" }]"""
    private val beslutterGrupper = """[{ "rolle": "0000-CA-Ekspertbistand_Beslutter" }]"""
    private val ingenGrupper = "[]"
    private val egenEnhet = "1234"
    private val annenEnhet = "5678"
    private val egneEnheter = """[{ "enhetnummer": "$egenEnhet", "navn": "Nav Test" }]"""

    private val sluttrapportPdf = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2d, 0x31)
    private val refusjonPdf = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2d, 0x32)
    private val stubPdf = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2d, 0x33)
    private val fnr = "01017012345"
    private val brevHtml = mutableListOf<String>()
    private val avvistBody = """{"arsak":"SOKNAD_AVVIST","tekstDeltaker":" Til deltaker ","tekstArbeidsgiver":"Til arbeidsgiver"}"""
    private val redusertBody = """
        {
          "utfall": "INNVILGE_REDUSERT",
          "innvilgetBelop": 15000,
          "tiltaksperiodeFra": "2026-11-22",
          "tiltaksperiodeTil": "2026-12-31",
          "begrunnelseDeltaker": "Til deltaker",
          "begrunnelseArbeidsgiver": "Til arbeidsgiver",
          "kostnadssted": "0391"
        }
    """.trimIndent()

    private class RecordingAuditLogger : AuditLogger {
        override fun log(message: CefMessage) = Unit
        override fun log(message: String) = error("ikke i bruk")
    }

    @Test
    fun `saksbehandler kan lese metadata og filer for begge dokumenttypene`() =
        testApplicationWithDatabase { db ->
            assertDokumentruterTilgjengelige(db, saksbehandlerGrupper)
        }

    @Test
    fun `beslutter kan lese metadata og filer for begge dokumenttypene`() =
        testApplicationWithDatabase { db ->
            assertDokumentruterTilgjengelige(db, beslutterGrupper)
        }

    @Test
    fun `mangler token gir 401 og manglende rolle gir 403`() = testApplicationWithDatabase { db ->
        val sak = godkjentSak(db)
        val oppsett = oppsett(db, grupper = ingenGrupper)

        assertEquals(
            HttpStatusCode.Unauthorized,
            oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport").status,
        )

        val response = oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
            bearerAuth(gyldigToken)
        }
        assertEquals(HttpStatusCode.Forbidden, response.status)
    }

    @Test
    fun `ugyldig og ukjent sak gir feil og manglende dokumenter gir 204 eller 404`() =
        testApplicationWithDatabase { db ->
            val sak = godkjentSak(db)
            val oppsett = oppsett(db)

            val ugyldig = oppsett.client.get("/api/saksbehandling/v1/saker/ikke-en-uuid/sluttrapport") {
                bearerAuth(gyldigToken)
            }
            assertEquals(HttpStatusCode.BadRequest, ugyldig.status)

            val ukjent = oppsett.client.get(
                "/api/saksbehandling/v1/saker/${UUID.randomUUID()}/refusjon",
            ) {
                bearerAuth(gyldigToken)
            }
            assertEquals(HttpStatusCode.NotFound, ukjent.status)

            val sluttrapportMetadata =
                oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport") {
                    bearerAuth(gyldigToken)
                }
            assertEquals(HttpStatusCode.NoContent, sluttrapportMetadata.status)

            val refusjonMetadata =
                oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
                    bearerAuth(gyldigToken)
                }
            assertEquals(HttpStatusCode.NoContent, refusjonMetadata.status)

            val manglendeSluttrapport =
                oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport/fil") {
                    bearerAuth(gyldigToken)
                }
            assertEquals(HttpStatusCode.NotFound, manglendeSluttrapport.status)

            val manglendeRefusjonsvedlegg = oppsett.client.get(
                "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/vedlegg/${UUID.randomUUID()}",
            ) {
                bearerAuth(gyldigToken)
            }
            assertEquals(HttpStatusCode.NotFound, manglendeRefusjonsvedlegg.status)
        }

    @Test
    fun `andre og manglende enheter gir 403 for metadata og filer for begge dokumenttypene`() =
        testApplicationWithDatabase { db ->
            val annenEnhetSak = godkjentSak(db, behandlendeEnhet = annenEnhet)
            val utenEnhetSak = godkjentSak(db, behandlendeEnhet = null)
            val vedleggDb = VedleggDb(db.config.jdbcDatabase)
            val refusjonDb = RefusjonDb(db.config.jdbcDatabase)
            val vedleggPerSak = listOf(annenEnhetSak, utenEnhetSak).associate { sak ->
                vedleggDb.lagreSluttrapport(
                    soknadId = sak.soknadId,
                    virksomhetsnummer = "987654321",
                    innsendtAv = fnr,
                    filnavn = "sluttrapport.pdf",
                    innhold = sluttrapportPdf,
                )
                refusjonDb.lagreRefusjonskrav(
                    soknadId = sak.soknadId,
                    virksomhetsnummer = "987654321",
                    innsendtAv = fnr,
                    belopKroner = 100,
                    filer = listOf(RefusjonsfilInput("kvittering.pdf", refusjonPdf)),
                )
                sak.sakId to refusjonDb.finnRefusjonskravStatusForSak(sak.sakId)!!.vedlegg.single().id
            }
            val oppsett = oppsett(db)

            val ruter: (UUID) -> List<String> = { sakId ->
                listOf(
                    "/api/saksbehandling/v1/saker/$sakId/sluttrapport",
                    "/api/saksbehandling/v1/saker/$sakId/sluttrapport/fil",
                    "/api/saksbehandling/v1/saker/$sakId/refusjon",
                    "/api/saksbehandling/v1/saker/$sakId/refusjon/vedlegg/${vedleggPerSak.getValue(sakId)}",
                )
            }

            (ruter(annenEnhetSak.sakId) + ruter(utenEnhetSak.sakId)).forEach { path ->
                val response = oppsett.client.get(path) { bearerAuth(gyldigToken) }
                assertEquals(HttpStatusCode.Forbidden, response.status)
            }
        }

    @Test
    fun `metadata velger nyeste sluttrapport`() =
        testApplicationWithDatabase { db ->
            val sak = godkjentSak(db)
            val vedleggDb = VedleggDb(db.config.jdbcDatabase)

            vedleggDb.lagreSluttrapport(
                soknadId = sak.soknadId,
                virksomhetsnummer = "987654321",
                innsendtAv = fnr,
                filnavn = "eldre-sluttrapport.pdf",
                innhold = sluttrapportPdf,
            )
            krevNySluttrapport(db, sak.sakId)
            Thread.sleep(20)
            vedleggDb.lagreSluttrapport(
                soknadId = sak.soknadId,
                virksomhetsnummer = "987654321",
                innsendtAv = fnr,
                filnavn = "nyeste-sluttrapport.pdf",
                innhold = refusjonPdf,
            )

            val oppsett = oppsett(db)
            val sluttrapportMetadata =
                oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport") {
                    bearerAuth(gyldigToken)
                }
            assertEquals(HttpStatusCode.OK, sluttrapportMetadata.status)
            assertNoStoreAndNosniff(sluttrapportMetadata)
            val sluttrapportStatus = sluttrapportMetadata.body<SaksbehandlingSluttrapportDto>()
            assertEquals("nyeste-sluttrapport.pdf", sluttrapportStatus.filnavn)
            assertEquals(SluttrapportStatus.MOTTATT, sluttrapportStatus.status)
            assertNull(sluttrapportStatus.vurdertTidspunkt)
            assertNull(sluttrapportStatus.vurdertAvIdent)
            assertNull(sluttrapportStatus.vurdertAvNavn)
            assertNull(sluttrapportStatus.begrunnelse)
            assertEquals(refusjonPdf.size, sluttrapportStatus.storrelse)
            assertNotNull(sluttrapportStatus.opprettet)

            val nyesteSluttrapportFil =
                oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport/fil") {
                    bearerAuth(gyldigToken)
                }
            assertPdfResponse(nyesteSluttrapportFil, "attachment", "nyeste-sluttrapport.pdf", refusjonPdf)
        }

    @Test
    fun `refusjonsvedlegg fra annen sak blir ikke tilgjengelig`() =
        testApplicationWithDatabase { db ->
            val sak = godkjentSak(db)
            val annenSak = godkjentSak(db)
            val refusjonDb = RefusjonDb(db.config.jdbcDatabase)
            refusjonDb.lagreRefusjonskrav(
                soknadId = annenSak.soknadId,
                virksomhetsnummer = "987654321",
                innsendtAv = fnr,
                belopKroner = 123,
                filer = listOf(RefusjonsfilInput("annen-sak.pdf", refusjonPdf)),
            )
            val annenSaksVedleggId = refusjonDb.finnRefusjonskravStatusForSak(annenSak.sakId)!!.vedlegg.single().id
            val oppsett = oppsett(db)

            val refusjonMetadata =
                oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
                    bearerAuth(gyldigToken)
                }
            assertEquals(HttpStatusCode.NoContent, refusjonMetadata.status)

            val annenSaksVedlegg = oppsett.client.get(
                "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/vedlegg/$annenSaksVedleggId",
            ) {
                bearerAuth(gyldigToken)
            }
            assertEquals(HttpStatusCode.NotFound, annenSaksVedlegg.status)
        }

    @Test
    fun `tilgangsmaskin avslag gir 403`() = testApplicationWithDatabase { db ->
        val sak = godkjentSak(db)
        val oppsett = oppsett(db) { call ->
            call.respondText(
                """{"title":"AVVIST","status":403,"begrunnelse":"ikke tilgjengelig","kanOverstyres":false}""",
                ContentType.parse("application/problem+json"),
                HttpStatusCode.Forbidden,
            )
        }

        val response = oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport") {
            bearerAuth(gyldigToken)
        }
        assertEquals(HttpStatusCode.Forbidden, response.status)
    }

    @Test
    fun `tilgangsmaskin utilgjengelig gir 503`() = testApplicationWithDatabase { db ->
        val sak = godkjentSak(db)
        val oppsett = oppsett(db) { call -> call.respond(HttpStatusCode.InternalServerError) }

        val response = oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
            bearerAuth(gyldigToken)
        }
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
    }

    @Test
    fun `forhåndsvisning gir brev til hver mottaker med bare mottakerens begrunnelse, og lagrer ingenting`() =
        testApplicationWithDatabase { db ->
            val sakId = sakUnderBehandling(db)
            val oppsett = oppsett(db)

            val deltaker = oppsett.client.forhandsvisning(sakId, "deltaker", redusertBody)
            assertPdfResponse(deltaker, "inline", "forelopig-vedtak-deltaker.pdf", stubPdf)
            val deltakerHtml = brevHtml.single()
            assertTrue("Til deltaker" in deltakerHtml)
            assertTrue("Til arbeidsgiver" !in deltakerHtml)
            assertTrue("Ansatt NN" in deltakerHtml)
            assertTrue(fnr in deltakerHtml)

            val arbeidsgiver = oppsett.client.forhandsvisning(sakId, "ARBEIDSGIVER", redusertBody)
            assertPdfResponse(arbeidsgiver, "inline", "forelopig-vedtak-arbeidsgiver.pdf", stubPdf)
            val arbeidsgiverHtml = brevHtml.last()
            assertTrue("Til arbeidsgiver" in arbeidsgiverHtml)
            assertTrue("Til deltaker" !in arbeidsgiverHtml)
            assertTrue("Dere har fått innvilget et redusert tilskudd" in arbeidsgiverHtml)
            assertTrue("15\u00A0000" in arbeidsgiverHtml)
            assertTrue("30. juni 2027" in arbeidsgiverHtml)
            assertTrue("Nav Test" in arbeidsgiverHtml)
            assertTrue("Navn $navIdent" in arbeidsgiverHtml)

            transaction(db.config.jdbcDatabase) {
                val sak = SakTable.selectAll().where { SakTable.sakId eq sakId }.single()
                assertEquals(Saksstatus.UNDER_BEHANDLING.name, sak[SakTable.status])
                assertTrue(ForelopigVedtakTable.selectAll().where { ForelopigVedtakTable.sakId eq sakId }.empty())
                assertTrue(QueuedEvents.selectAll().empty())
            }
        }

    @Test
    fun `forhåndsvisning krever tilgang til enheten og at innlogget har saken`() =
        testApplicationWithDatabase { db ->
            val annenEnhetSak = sakUnderBehandling(db, behandlendeEnhet = annenEnhet)
            val utenEnhetSak = sakUnderBehandling(db, behandlendeEnhet = null)
            val annenSaksbehandlerSak = sakUnderBehandling(db, saksbehandlerIdent = "Z999999")
            val utildeltSak = sakUnderBehandling(db, saksbehandlerIdent = null)
            val oppsett = oppsett(db)

            listOf(annenEnhetSak, utenEnhetSak, annenSaksbehandlerSak, utildeltSak).forEach { sakId ->
                assertEquals(
                    HttpStatusCode.Forbidden,
                    oppsett.client.forhandsvisning(sakId, "deltaker", redusertBody).status,
                )
            }
            assertTrue(brevHtml.isEmpty())
        }

    @Test
    fun `forhåndsvisning krever saksbehandlerrolle`() = testApplicationWithDatabase { db ->
        val sakId = sakUnderBehandling(db)
        val oppsett = oppsett(db, grupper = beslutterGrupper)

        assertEquals(HttpStatusCode.Forbidden, oppsett.client.forhandsvisning(sakId, "deltaker", redusertBody).status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            oppsett.client.post("/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/forhandsvisning?mottaker=deltaker") {
                contentType(ContentType.Application.Json)
                setBody(redusertBody)
            }.status,
        )
    }

    @Test
    fun `forhåndsvisning og lagret brev gir 403 når tilgangsmaskinen avviser`() = testApplicationWithDatabase { db ->
        val sakId = sakUnderBehandling(db)
        lagreVedtak(db, sakId, versjon = 1, utfall = ForelopigUtfall.AVSLAA)
        val oppsett = oppsett(db) { call ->
            call.respondText(
                """{"title":"AVVIST","status":403,"begrunnelse":"ikke tilgjengelig","kanOverstyres":false}""",
                ContentType.parse("application/problem+json"),
                HttpStatusCode.Forbidden,
            )
        }

        assertEquals(HttpStatusCode.Forbidden, oppsett.client.forhandsvisning(sakId, "deltaker", redusertBody).status)
        assertEquals(
            HttpStatusCode.Forbidden,
            oppsett.client.get("/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/brev/deltaker") {
                bearerAuth(gyldigToken)
            }.status,
        )
        assertTrue(brevHtml.isEmpty())
    }

    @Test
    fun `forhåndsvisning avviser ugyldig mottaker, sak, kilde, status, innhold og søknadssum`() =
        testApplicationWithDatabase { db ->
            val sakId = sakUnderBehandling(db)
            val arenaSak = sakUnderBehandling(db, kilde = KildeTilBehandling.ARENA)
            val tilBeslutningSak = sakUnderBehandling(db, status = Saksstatus.TIL_BESLUTNING)
            val tekstsumSak = sakUnderBehandling(db, soknadssum = "ca. 20 000")
            val oppsett = oppsett(db)

            assertEquals(HttpStatusCode.BadRequest, oppsett.client.forhandsvisning(sakId, null, redusertBody).status)
            assertEquals(HttpStatusCode.BadRequest, oppsett.client.forhandsvisning(sakId, "ekspert", redusertBody).status)
            assertEquals(
                HttpStatusCode.NotFound,
                oppsett.client.forhandsvisning(UUID.randomUUID(), "deltaker", redusertBody).status,
            )

            val arena = oppsett.client.forhandsvisning(arenaSak, "deltaker", redusertBody)
            assertEquals(HttpStatusCode.Conflict, arena.status)
            assertTrue(SAK_UGYLDIG_KILDE in arena.bodyAsText())

            val tilBeslutning = oppsett.client.forhandsvisning(tilBeslutningSak, "deltaker", redusertBody)
            assertEquals(HttpStatusCode.Conflict, tilBeslutning.status)
            assertTrue(SAK_UGYLDIG_STATUS in tilBeslutning.bodyAsText())

            val tekstsum = oppsett.client.forhandsvisning(tekstsumSak, "deltaker", redusertBody)
            assertEquals(HttpStatusCode.Conflict, tekstsum.status)
            assertTrue(UGYLDIG_SOKNADSSUM in tekstsum.bodyAsText())

            assertEquals(HttpStatusCode.BadRequest, oppsett.client.forhandsvisning(sakId, "deltaker", "{").status)
            assertEquals(
                HttpStatusCode.BadRequest,
                oppsett.client.forhandsvisning(
                    sakId,
                    "deltaker",
                    """{"utfall":"AVSLAA","begrunnelseDeltaker":"Til deltaker"}""",
                ).status,
            )
            assertTrue(brevHtml.isEmpty())
        }

    @Test
    fun `forhåndsvisning gir 503 når PDF-en ikke kan lages`() = testApplicationWithDatabase { db ->
        val sakId = sakUnderBehandling(db)
        val oppsett = oppsett(
            db,
            dokumentService = DokumentService(
                object : PdfKonverterer {
                    override suspend fun tilPdfA(html: String): ByteArray = error("gotenberg nede")
                },
            ),
        )

        val response = oppsett.client.forhandsvisning(sakId, "deltaker", redusertBody)
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertTrue("Til deltaker" !in response.bodyAsText())
    }

    @Test
    fun `forhåndsvisning av avslutning uten vedtak gir brev til hver mottaker med bare mottakerens tekst, og lagrer ingenting`() =
        testApplicationWithDatabase { db ->
            val sakId = sakUnderBehandling(db)
            val tilBeslutning = sakUnderBehandling(db, status = Saksstatus.TIL_BESLUTNING)
            val oppsett = oppsett(db)

            val deltaker = oppsett.client.avsluttUtenVedtakForhandsvisning(sakId, "deltaker", avvistBody)
            assertPdfResponse(deltaker, "inline", "soknad-avvist-deltaker.pdf", stubPdf)
            val deltakerHtml = brevHtml.single()
            assertTrue("Søknad om tilskudd til ekspertbistand er avvist" in deltakerHtml)
            assertTrue("Til deltaker" in deltakerHtml)
            assertTrue("Til arbeidsgiver" !in deltakerHtml)
            assertTrue("Ansatt NN" in deltakerHtml)
            assertTrue(fnr in deltakerHtml)

            val arbeidsgiver = oppsett.client.avsluttUtenVedtakForhandsvisning(
                tilBeslutning,
                "ARBEIDSGIVER",
                avvistBody.replace("SOKNAD_AVVIST", "SOKNAD_TRUKKET"),
            )
            assertPdfResponse(arbeidsgiver, "inline", "soknad-trukket-arbeidsgiver.pdf", stubPdf)
            val arbeidsgiverHtml = brevHtml.last()
            assertTrue("Søknaden er trukket tilbake" in arbeidsgiverHtml)
            assertTrue("Til arbeidsgiver" in arbeidsgiverHtml)
            assertTrue("Til deltaker" !in arbeidsgiverHtml)

            transaction(db.config.jdbcDatabase) {
                assertEquals(
                    Saksstatus.UNDER_BEHANDLING.name,
                    SakTable.selectAll().where { SakTable.sakId eq sakId }.single()[SakTable.status],
                )
                assertTrue(SoknadAvsluttetUtenVedtakTable.selectAll().empty())
                assertTrue(QueuedEvents.selectAll().empty())
            }
        }

    @Test
    fun `forhåndsvisning av avslutning uten vedtak krever rolle, tilgang, tildeling, kilde, status og gyldig innhold`() =
        testApplicationWithDatabase { db ->
            val sakId = sakUnderBehandling(db)
            val annenEnhetSak = sakUnderBehandling(db, behandlendeEnhet = annenEnhet)
            val annenSaksbehandlerSak = sakUnderBehandling(db, saksbehandlerIdent = "Z999999")
            val arenaSak = sakUnderBehandling(db, kilde = KildeTilBehandling.ARENA)
            val opprettetSak = sakUnderBehandling(db, status = Saksstatus.OPPRETTET)
            val innvilgetSak = sakUnderBehandling(db, status = Saksstatus.INNVILGET)
            val oppsett = oppsett(db)

            listOf(annenEnhetSak, annenSaksbehandlerSak).forEach {
                assertEquals(
                    HttpStatusCode.Forbidden,
                    oppsett.client.avsluttUtenVedtakForhandsvisning(it, "deltaker", avvistBody).status,
                )
            }
            val arena = oppsett.client.avsluttUtenVedtakForhandsvisning(arenaSak, "deltaker", avvistBody)
            assertEquals(HttpStatusCode.Conflict, arena.status)
            assertTrue(SAK_UGYLDIG_KILDE in arena.bodyAsText())
            listOf(opprettetSak, innvilgetSak).forEach {
                val response = oppsett.client.avsluttUtenVedtakForhandsvisning(it, "deltaker", avvistBody)
                assertEquals(HttpStatusCode.Conflict, response.status)
                assertTrue(SAK_UGYLDIG_STATUS in response.bodyAsText())
            }
            assertEquals(
                HttpStatusCode.NotFound,
                oppsett.client.avsluttUtenVedtakForhandsvisning(UUID.randomUUID(), "deltaker", avvistBody).status,
            )
            assertEquals(
                HttpStatusCode.BadRequest,
                oppsett.client.avsluttUtenVedtakForhandsvisning(sakId, "ekspert", avvistBody).status,
            )
            listOf(
                "{",
                """{"arsak":"UKJENT","tekstDeltaker":"a","tekstArbeidsgiver":"b"}""",
                """{"arsak":"SOKNAD_AVVIST","tekstDeltaker":"  ","tekstArbeidsgiver":"b"}""",
            ).forEach {
                assertEquals(
                    HttpStatusCode.BadRequest,
                    oppsett.client.avsluttUtenVedtakForhandsvisning(sakId, "deltaker", it).status,
                )
            }
            assertTrue(brevHtml.isEmpty())
        }

    @Test
    fun `forhåndsvisning av avslutning uten vedtak krever saksbehandlerrolle`() = testApplicationWithDatabase { db ->
        val sakId = sakUnderBehandling(db)
        val oppsett = oppsett(db, grupper = beslutterGrupper)

        assertEquals(
            HttpStatusCode.Forbidden,
            oppsett.client.avsluttUtenVedtakForhandsvisning(sakId, "deltaker", avvistBody).status,
        )
        assertTrue(brevHtml.isEmpty())
    }

    @Test
    fun `beslutter henter registrert brev om avslutning uten vedtak, og saker uten avslutning gir 404`() =
        testApplicationWithDatabase { db ->
            val sakId = sakUnderBehandling(db, status = Saksstatus.SOKNAD_TRUKKET, saksbehandlerIdent = "Z999999")
            val utenAvslutning = sakUnderBehandling(db)
            val annenEnhetSak = sakUnderBehandling(db, status = Saksstatus.SOKNAD_TRUKKET, behandlendeEnhet = annenEnhet)
            lagreAvsluttetUtenVedtakRad(db, sakId)
            lagreAvsluttetUtenVedtakRad(db, annenEnhetSak)
            val oppsett = oppsett(db, grupper = beslutterGrupper)

            suspend fun hent(sakId: UUID, mottaker: String, visning: String? = null) =
                oppsett.client.get("/api/saksbehandling/v1/saker/$sakId/avslutt-uten-vedtak/brev/$mottaker") {
                    bearerAuth(gyldigToken)
                    visning?.let { parameter("visning", it) }
                }

            assertPdfResponse(hent(sakId, "arbeidsgiver"), "attachment", "soknad-trukket-arbeidsgiver.pdf", stubPdf)
            val html = brevHtml.single()
            assertTrue("Søknaden er trukket tilbake" in html)
            assertTrue("Lagret til arbeidsgiver" in html)
            assertTrue("Lagret til deltaker" !in html)
            assertTrue("1. desember 2026" in html)

            assertPdfResponse(hent(sakId, "deltaker", "forhandsvisning"), "inline", "soknad-trukket-deltaker.pdf", stubPdf)
            assertTrue("Lagret til deltaker" in brevHtml.last())

            assertEquals(HttpStatusCode.NotFound, hent(utenAvslutning, "deltaker").status)
            assertEquals(HttpStatusCode.BadRequest, hent(sakId, "ekspert").status)
            assertEquals(HttpStatusCode.Forbidden, hent(annenEnhetSak, "deltaker").status)
        }

    @Test
    fun `saksbehandler henter brev fra siste lagrede foreløpige vedtak`() = testApplicationWithDatabase { db ->
        val sakId = sakUnderBehandling(db, status = Saksstatus.TIL_BESLUTNING)
        lagreVedtak(db, sakId, versjon = 1, utfall = ForelopigUtfall.AVSLAA)
        lagreVedtak(db, sakId, versjon = 2, utfall = ForelopigUtfall.INNVILGE)
        val oppsett = oppsett(db)

        val nedlasting = oppsett.client.get("/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/brev/arbeidsgiver") {
            bearerAuth(gyldigToken)
        }
        assertPdfResponse(nedlasting, "attachment", "forelopig-vedtak-arbeidsgiver.pdf", stubPdf)
        val html = brevHtml.single()
        assertTrue("Dere har fått innvilget tilskudd" in html)
        assertTrue("Avslag på søknaden om tilskudd" !in html)
        assertTrue("Navn $navIdent" in html)
        assertTrue("1. desember 2026" in html)

        val visning = oppsett.client.get(
            "/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/brev/deltaker?visning=forhandsvisning",
        ) {
            bearerAuth(gyldigToken)
        }
        assertPdfResponse(visning, "inline", "forelopig-vedtak-deltaker.pdf", stubPdf)
        assertTrue("Til deltaker v2" in brevHtml.last())
    }

    @Test
    fun `beslutter henter lagret brev uten å være tildelt saken`() = testApplicationWithDatabase { db ->
        val sakId = sakUnderBehandling(db, status = Saksstatus.TIL_BESLUTNING, saksbehandlerIdent = "Z999999")
        lagreVedtak(db, sakId, versjon = 1, utfall = ForelopigUtfall.AVSLAA, innstiltAvIdent = "Z999999")
        val oppsett = oppsett(db, grupper = beslutterGrupper)

        val response = oppsett.client.get("/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/brev/arbeidsgiver") {
            bearerAuth(gyldigToken)
        }
        assertPdfResponse(response, "attachment", "forelopig-vedtak-arbeidsgiver.pdf", stubPdf)
        assertTrue("Avslag på søknaden om tilskudd" in brevHtml.single())
        assertTrue("Til arbeidsgiver v1" in brevHtml.single())
        assertTrue("Navn Z999999" in brevHtml.single())
    }

    @Test
    fun `lagret brev gir 404 uten vedtak, 400 for ukjent mottaker og 403 for annen enhet`() =
        testApplicationWithDatabase { db ->
            val utenVedtak = sakUnderBehandling(db)
            val annenEnhetSak = sakUnderBehandling(db, behandlendeEnhet = annenEnhet)
            lagreVedtak(db, annenEnhetSak, versjon = 1, utfall = ForelopigUtfall.AVSLAA)
            val oppsett = oppsett(db)

            suspend fun hent(sakId: UUID, mottaker: String) =
                oppsett.client.get("/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/brev/$mottaker") {
                    bearerAuth(gyldigToken)
                }.status

            assertEquals(HttpStatusCode.NotFound, hent(utenVedtak, "deltaker"))
            assertEquals(HttpStatusCode.BadRequest, hent(utenVedtak, "ekspert"))
            assertEquals(HttpStatusCode.Forbidden, hent(annenEnhetSak, "deltaker"))
            assertTrue(brevHtml.isEmpty())
        }

    @Test
    fun `brev på refusjonsvurdering lages for kontrollert krav og gir 404 for mottatt krav`() =
        testApplicationWithDatabase { db ->
            val sak = godkjentSak(db)
            val kravId = RefusjonDb(db.config.jdbcDatabase).lagreRefusjonskrav(
                soknadId = sak.soknadId,
                virksomhetsnummer = "987654321",
                innsendtAv = fnr,
                belopKroner = 18_400,
                filer = listOf(RefusjonsfilInput("kvittering.pdf", refusjonPdf)),
            )
            val oppsett = oppsett(db)
            suspend fun hent() = oppsett.client.get(
                "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/$kravId/forelopig-vurdering/brev?visning=forhandsvisning",
            ) { bearerAuth(gyldigToken) }

            assertEquals(HttpStatusCode.NotFound, hent().status)
            assertTrue(brevHtml.isEmpty())

            transaction(db.config.jdbcDatabase) {
                RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                    it[status] = RefusjonskravStatuskode.KONTROLLERT.name
                }
            }
            assertPdfResponse(hent(), "inline", "forelopig-vurdering-refusjon.pdf", stubPdf)
            val html = brevHtml.single()
            assertTrue("Foreløpig vurdering" in html)
            assertTrue("18\u00A0400" in html)
        }

    private fun kontrollertRefusjon(db: TestDatabase, enhet: String): Pair<LagretSak, UUID> {
        val sak = godkjentSak(db, enhet)
        val kravId = RefusjonDb(db.config.jdbcDatabase).lagreRefusjonskrav(
            sak.soknadId, "987654321", fnr, 18_400,
            listOf(RefusjonsfilInput("faktura.pdf", refusjonPdf)),
        )
        transaction(db.config.jdbcDatabase) {
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                it[status] = RefusjonskravStatuskode.KONTROLLERT.name
            }
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[status] = Saksstatus.INNVILGET.name
                it[saksbehandlerIdent] = navIdent
                it[saksbehandlerNavn] = "Saksbehandler"
            }
            SluttrapportTable.insert {
                it[sakId] = sak.sakId
                it[status] = SluttrapportStatus.BEKREFTET.name
            }
        }
        return sak to kravId
    }

    @Test
    fun `statusoppslaget følger den konkrete vurderingssendingen også etter et nytt forsøk`() =
        testApplicationWithDatabase { db ->
            val (sak, kravId) = kontrollertRefusjon(db, egenEnhet)
            val database = db.config.jdbcDatabase
            val oppsett = oppsett(db)
            val url = "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/$kravId/forelopig-vurdering"
            val handler = LagreForelopigRefusjonsvurdering(database)

            suspend fun send(): Pair<String, Event<EventData.RefusjonskravSendtTilBeslutter>> {
                val svar = oppsett.client.post(url) {
                    bearerAuth(gyldigToken)
                    contentType(ContentType.Application.Json)
                    setBody("""{"utfall":"GODKJENN"}""")
                }
                assertEquals(HttpStatusCode.Accepted, svar.status)
                val sendingId = assertNotNull(Json.parseToJsonElement(svar.bodyAsText()).jsonObject["sendingId"])
                    .jsonPrimitive.content
                val statusUrl = assertNotNull(svar.headers[HttpHeaders.Location])
                assertEquals("$url/sendinger/$sendingId", statusUrl)
                val event = transaction(database) {
                    QueuedEvents.selectAll().where { QueuedEvents.id eq sendingId.toLong() }
                        .single().tilQueuedEvent()
                }
                return statusUrl to Event(event.id, assertIs<EventData.RefusjonskravSendtTilBeslutter>(event.eventData))
            }

            suspend fun status(statusUrl: String): String {
                val svar = oppsett.client.get(statusUrl) { bearerAuth(gyldigToken) }
                assertEquals(HttpStatusCode.OK, svar.status)
                return assertNotNull(Json.parseToJsonElement(svar.bodyAsText()).jsonObject["status"])
                    .jsonPrimitive.content
            }

            val (forsteUrl, forsteEvent) = send()
            assertEquals("VENTER", status(forsteUrl))
            assertEquals(HttpStatusCode.Unauthorized, oppsett.client.get(forsteUrl).status)
            val feilKravUrl = forsteUrl.replace("/$kravId/", "/${UUID.randomUUID()}/")
            assertEquals(HttpStatusCode.NotFound, oppsett.client.get(feilKravUrl) { bearerAuth(gyldigToken) }.status)

            transaction(database) {
                RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                    it[status] = RefusjonskravStatuskode.NY_INNSENDING_KREVES.name
                }
            }
            handler.handle(forsteEvent)
            assertEquals("AVVIST", status(forsteUrl))

            transaction(database) {
                RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                    it[status] = RefusjonskravStatuskode.KONTROLLERT.name
                }
            }
            val (andreUrl, andreEvent) = send()
            assertEquals("VENTER", status(andreUrl))
            assertEquals("AVVIST", status(forsteUrl))
            handler.handle(andreEvent)
            assertEquals("LAGRET", status(andreUrl))
            assertEquals("AVVIST", status(forsteUrl))
        }

    @Test
    fun `redusert forhåndsvisning lager brev uten event og lagret brev bruker samme vurdering`() =
        testApplicationWithDatabase { db ->
            val (sak, kravId) = kontrollertRefusjon(db, egenEnhet)
            val antallEventer = transaction(db.config.jdbcDatabase) { QueuedEvents.selectAll().count() }
            val oppsett = oppsett(db)
            val url = "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/$kravId/forelopig-vurdering"
            val body = """{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":15000,"begrunnelseArbeidsgiver":"Dokumenterte utgifter."}"""
            val forhandsvisning = oppsett.client.post("$url/forhandsvisning") {
                bearerAuth(gyldigToken)
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            assertPdfResponse(forhandsvisning, "inline", "forelopig-vurdering-refusjon.pdf", stubPdf)
            assertTrue("Dokumenterte utgifter." in brevHtml.single())
            assertTrue("15\u00a0000" in brevHtml.single())
            assertTrue("Nav Test" !in brevHtml.single(), "brevet har ingen Nav-enhet, som hos arbeidsgiver")
            assertTrue("Tore Tang" in brevHtml.single(), "signert av innlogget saksbehandler")
            transaction(db.config.jdbcDatabase) {
                assertEquals(antallEventer, QueuedEvents.selectAll().count())
                assertNull(hentSisteForelopigRefusjonsvurdering(kravId))
            }
            assertEquals(HttpStatusCode.Accepted, oppsett.client.post(url) {
                bearerAuth(gyldigToken)
                contentType(ContentType.Application.Json)
                setBody(body)
            }.status)
            val event = transaction(db.config.jdbcDatabase) {
                QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
                    .filterIsInstance<EventData.RefusjonskravSendtTilBeslutter>().single()
            }
            LagreForelopigRefusjonsvurdering(db.config.jdbcDatabase).handle(Event(600L, event))
            val lagret = oppsett.client.get("$url/brev") { bearerAuth(gyldigToken) }
            assertPdfResponse(lagret, "attachment", "forelopig-vurdering-refusjon.pdf", stubPdf)
            assertTrue("Foreløpig vurdering" in brevHtml.last())
            assertTrue("Dokumenterte utgifter." in brevHtml.last())
            assertTrue("15\u00a0000" in brevHtml.last())
            assertTrue("Nav Test" !in brevHtml.last())
            assertTrue("Tore Tang" in brevHtml.last(), "signert av den som innstilte")
            assertTrue(
                Clock.System.todayIn(TimeZone.of("Europe/Oslo")).somBrevdato() in brevHtml.last(),
                "uten vedtak er brevet datert i dag",
            )
            val metadata = oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
                bearerAuth(gyldigToken)
            }.body<SaksbehandlingRefusjonDto>()
            assertEquals(15000, metadata.forelopigVurdering?.godkjentBelopKroner)
            assertEquals("Dokumenterte utgifter.", metadata.forelopigVurdering?.begrunnelseArbeidsgiver)

            transaction(db.config.jdbcDatabase) {
                RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                    it[beslutterIdent] = "B123456"
                    it[beslutterNavn] = "Beslutter"
                }
            }
            assertIs<EventHandledResult.Success>(
                GodkjennRefusjonskrav(db.config.jdbcDatabase).handle(Event(
                    601L,
                    EventData.RefusjonskravGodkjent(
                        refusjonskravId = kravId.toString(),
                        sakId = sak.sakId.toString(),
                        soknadId = sak.soknadId.toString(),
                        forelopigVurderingVersjon = 1,
                        utfall = event.utfall,
                        godkjentBelop = event.godkjentBelop,
                        fattetAvIdent = "B123456",
                        fattetAvNavn = "Beslutter",
                        tidspunkt = event.tidspunkt,
                        brev = TestEventData.sampleRefusjonsvedtaksbrev(event.utfall),
                        sak = TestEventData.sampleSakDomain.copy(sakId = sak.sakId.toString()),
                    ),
                )),
            )
            val godkjentMetadata = oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
                bearerAuth(gyldigToken)
            }.body<SaksbehandlingRefusjonDto>()
            val vedtak = assertNotNull(godkjentMetadata.vedtak)
            assertEquals(Refusjonsutfall.GODKJENN_REDUSERT, vedtak.utfall)
            assertEquals(15000, vedtak.godkjentBelopKroner)
            val godkjentBrev = oppsett.client.get("$url/brev") { bearerAuth(gyldigToken) }
            assertPdfResponse(godkjentBrev, "attachment", "vedtak-refusjon.pdf", stubPdf)
            assertTrue("Foreløpig vurdering" !in brevHtml.last())
            assertTrue("Dere har fått godkjent deler av refusjonskravet" in brevHtml.last())
            assertTrue("Dokumenterte utgifter." in brevHtml.last())
            assertTrue("15\u00a0000" in brevHtml.last())
        }

    @Test
    fun `forhåndsvisning og innsending avviser desimaltall, ugyldige beløp og blank begrunnelse`() =
        testApplicationWithDatabase { db ->
            val (sak, kravId) = kontrollertRefusjon(db, egenEnhet)
            val antallEventer = transaction(db.config.jdbcDatabase) { QueuedEvents.selectAll().count() }
            val oppsett = oppsett(db)
            val url = "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/$kravId/forelopig-vurdering"
            val ugyldige = listOf(
                """{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":1.5,"begrunnelseArbeidsgiver":"x"}""",
                """{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":18400,"begrunnelseArbeidsgiver":"x"}""",
                """{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":0,"begrunnelseArbeidsgiver":"x"}""",
                """{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":15000,"begrunnelseArbeidsgiver":" "}""",
            )
            for (suffix in listOf("", "/forhandsvisning")) {
                for (body in ugyldige) {
                    assertEquals(HttpStatusCode.BadRequest, oppsett.client.post("$url$suffix") {
                        bearerAuth(gyldigToken)
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }.status)
                }
            }
            assertTrue(brevHtml.isEmpty())
            transaction(db.config.jdbcDatabase) { assertEquals(antallEventer, QueuedEvents.selectAll().count()) }
        }

    @Test
    fun `refusjonsforhåndsvisning krever autentisering, tildeling, tilgang og bekreftet sluttrapport`() =
        testApplicationWithDatabase { db ->
            val (sak, kravId) = kontrollertRefusjon(db, egenEnhet)
            val (annenSak, annetKravId) = kontrollertRefusjon(db, annenEnhet)
            val oppsett = oppsett(db)
            val body = """{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":15000,"begrunnelseArbeidsgiver":"x"}"""
            fun url(sakId: UUID, id: UUID) = "/api/saksbehandling/v1/saker/$sakId/refusjon/$id/forelopig-vurdering/forhandsvisning"
            suspend fun hent(sakId: UUID, id: UUID) = oppsett.client.post(url(sakId, id)) {
                bearerAuth(gyldigToken); contentType(ContentType.Application.Json); setBody(body)
            }.status
            assertEquals(HttpStatusCode.Unauthorized, oppsett.client.post(url(sak.sakId, kravId)).status)
            assertEquals(HttpStatusCode.Forbidden, hent(annenSak.sakId, annetKravId))
            assertEquals(HttpStatusCode.NotFound, hent(sak.sakId, UUID.randomUUID()))
            transaction(db.config.jdbcDatabase) {
                SakTable.update({ SakTable.sakId eq sak.sakId }) {
                    it[saksbehandlerIdent] = "Z999999"; it[saksbehandlerNavn] = "Annen saksbehandler"
                }
            }
            assertEquals(HttpStatusCode.Forbidden, hent(sak.sakId, kravId))
            transaction(db.config.jdbcDatabase) {
                SakTable.update({ SakTable.sakId eq sak.sakId }) {
                    it[saksbehandlerIdent] = navIdent; it[saksbehandlerNavn] = "Saksbehandler"
                }
                SluttrapportTable.update({ SluttrapportTable.sakId eq sak.sakId }) {
                    it[status] = SluttrapportStatus.MOTTATT.name
                }
            }
            assertEquals(HttpStatusCode.Conflict, hent(sak.sakId, kravId))
            assertTrue(brevHtml.isEmpty())
        }

    @Test
    fun `redusert forhåndsvisning gir 503 ved feil i PDF-generering`() = testApplicationWithDatabase { db ->
        val (sak, kravId) = kontrollertRefusjon(db, egenEnhet)
        val antallEventer = transaction(db.config.jdbcDatabase) { QueuedEvents.selectAll().count() }
        val oppsett = oppsett(db, dokumentService = DokumentService(object : PdfKonverterer {
            override suspend fun tilPdfA(html: String): ByteArray = error("PDF-feil")
        }))
        val response = oppsett.client.post(
            "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/$kravId/forelopig-vurdering/forhandsvisning",
        ) {
            bearerAuth(gyldigToken); contentType(ContentType.Application.Json)
            setBody("""{"utfall":"GODKJENN_REDUSERT","godkjentBelopKroner":15000,"begrunnelseArbeidsgiver":"x"}""")
        }
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        transaction(db.config.jdbcDatabase) { assertEquals(antallEventer, QueuedEvents.selectAll().count()) }
    }

    private suspend fun ApplicationTestBuilder.assertDokumentruterTilgjengelige(
        db: TestDatabase,
        grupper: String,
    ) {
        val sak = godkjentSak(db)
        VedleggDb(db.config.jdbcDatabase).lagreSluttrapport(
            soknadId = sak.soknadId,
            virksomhetsnummer = "987654321",
            innsendtAv = fnr,
            filnavn = "sluttrapport.pdf",
            innhold = sluttrapportPdf,
        )
        val refusjonskravId = RefusjonDb(db.config.jdbcDatabase).lagreRefusjonskrav(
            soknadId = sak.soknadId,
            virksomhetsnummer = "987654321",
            innsendtAv = fnr,
            belopKroner = 543,
            filer = listOf(RefusjonsfilInput("kvittering.pdf", refusjonPdf)),
        )
        val oppsett = oppsett(db, grupper = grupper)

        val sluttrapportMetadata =
            oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport") {
                bearerAuth(gyldigToken)
            }
        assertEquals(HttpStatusCode.OK, sluttrapportMetadata.status)
        assertNoStoreAndNosniff(sluttrapportMetadata)
        with(sluttrapportMetadata.body<SaksbehandlingSluttrapportDto>()) {
            assertEquals("sluttrapport.pdf", filnavn)
            assertEquals(sluttrapportPdf.size, storrelse)
        }

        val sluttrapportFil =
            oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport/fil") {
                bearerAuth(gyldigToken)
            }
        assertPdfResponse(sluttrapportFil, "attachment", "sluttrapport.pdf", sluttrapportPdf)

        val refusjonMetadata =
            oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/refusjon") {
                bearerAuth(gyldigToken)
            }
        assertEquals(HttpStatusCode.OK, refusjonMetadata.status)
        assertNoStoreAndNosniff(refusjonMetadata)
        val refusjonStatus = refusjonMetadata.body<SaksbehandlingRefusjonDto>()
        assertEquals(refusjonskravId.toString(), refusjonStatus.refusjonskravId)
        assertEquals(RefusjonskravStatuskode.MOTTATT, refusjonStatus.status)
        assertEquals(543, refusjonStatus.belopKroner)
        assertEquals("kvittering.pdf", refusjonStatus.vedlegg.single().filnavn)

        val vedleggId = refusjonStatus.vedlegg.single().id
        assertNotNull(refusjonskravId)
        val refusjonFil = oppsett.client.get(
            "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/vedlegg/$vedleggId",
        ) {
            bearerAuth(gyldigToken)
        }
        assertPdfResponse(refusjonFil, "attachment", "kvittering.pdf", refusjonPdf)

        val forhandsvisning = oppsett.client.get(
            "/api/saksbehandling/v1/saker/${sak.sakId}/refusjon/vedlegg/$vedleggId?visning=forhandsvisning",
        ) {
            bearerAuth(gyldigToken)
        }
        assertPdfResponse(forhandsvisning, "inline", "kvittering.pdf", refusjonPdf)

        val sluttrapportForhandsvisning =
            oppsett.client.get("/api/saksbehandling/v1/saker/${sak.sakId}/sluttrapport/fil?visning=forhandsvisning") {
                bearerAuth(gyldigToken)
            }
        assertPdfResponse(sluttrapportForhandsvisning, "inline", "sluttrapport.pdf", sluttrapportPdf)
    }

    private fun godkjentSak(db: TestDatabase, behandlendeEnhet: String? = egenEnhet): LagretSak {
        val sak = lagreSoknadOgSak(db.config.jdbcDatabase)
        transaction(db.config.jdbcDatabase) {
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) {
                it[status] = "godkjent"
            }
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[SakTable.behandlendeEnhet] = behandlendeEnhet
            }
            lagreFattetVedtak(sak.sakId, ForelopigUtfall.INNVILGE, 24_900)
        }
        return sak
    }

    private fun ApplicationTestBuilder.oppsett(
        db: TestDatabase,
        grupper: String = saksbehandlerGrupper,
        dokumentService: DokumentService = DokumentService(
            StubPdfKonverterer(pdf = stubPdf, onConvert = { brevHtml.add(it) }),
        ),
        tilgangsmaskinSvar: suspend (ApplicationCall) -> Unit = {
            it.respond(HttpStatusCode.NoContent)
        },
    ): Oppsett {
        mockEntraProxyFull(
            enheterProvider = { egneEnheter },
            grupperProvider = { grupper },
        )
        externalServices {
            hosts(TilgangsmaskinClient.ingress) {
                routing {
                    post("/api/v1/kjerne") {
                        tilgangsmaskinSvar(call)
                    }
                }
            }
        }

        val client = createClient {
            install(ContentNegotiation) { json() }
        }
        val audit = RecordingAuditLogger()

        application {
            dependencies {
                provide<AzureAdTokenProvider> { successAzureAdTokenProvider }
                provide<AzureAdTokenExchanger> {
                    object : AzureAdTokenExchanger {
                        override suspend fun exchange(target: String, userToken: String): TokenResponse {
                            return TokenResponse.Success("obo-token", 3600)
                        }
                    }
                }
                provide<HttpClient> { client }
                provide<Database> { db.config.jdbcDatabase }
                provide(EntraProxyClient::class)
                provide<EntraBerikelseCache> { EntraBerikelseCache(resolve()) }
                provide(TilgangsmaskinClient::class)
                provide<ArcSightAuditClient> { ArcSightAuditClient(auditLogger = audit) }
                provide<DokumentService> { dokumentService }
                provide<AzureAdTokenIntrospector> {
                    MockAzureAdIntrospector {
                        if (it == gyldigToken) mockAzureAdIntrospectionResponse.withNavIdent(navIdent) else null
                    }
                }
            }

            configureAuthentication()
            configureSakDokumentApiV1()
            configureRefusjonBeslutterApiV1()
            configureServer()
        }
        return Oppsett(client)
    }

    private class Oppsett(val client: HttpClient)

    private suspend fun HttpClient.forhandsvisning(sakId: UUID, mottaker: String?, body: String): HttpResponse =
        post("/api/saksbehandling/v1/saker/$sakId/forelopig-vedtak/forhandsvisning") {
            bearerAuth(gyldigToken)
            mottaker?.let { parameter("mottaker", it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpClient.avsluttUtenVedtakForhandsvisning(sakId: UUID, mottaker: String?, body: String): HttpResponse =
        post("/api/saksbehandling/v1/saker/$sakId/avslutt-uten-vedtak/forhandsvisning") {
            bearerAuth(gyldigToken)
            mottaker?.let { parameter("mottaker", it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private fun lagreAvsluttetUtenVedtakRad(db: TestDatabase, sakId: UUID) = transaction(db.config.jdbcDatabase) {
        SoknadAvsluttetUtenVedtakTable.insert {
            it[SoknadAvsluttetUtenVedtakTable.sakId] = sakId
            it[arsak] = EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET.name
            it[tekstDeltaker] = "Lagret til deltaker"
            it[tekstArbeidsgiver] = "Lagret til arbeidsgiver"
            it[avsluttetAvIdent] = "Z999999"
            it[avsluttetAvNavn] = "Navn Z999999"
            it[tidspunkt] = Instant.parse("2026-12-01T10:00:00Z")
        }
    }

    /** Sak under behandling på egen enhet, tildelt innlogget. Søknaden har søknadssum [soknadssum]. */
    private fun sakUnderBehandling(
        db: TestDatabase,
        status: Saksstatus = Saksstatus.UNDER_BEHANDLING,
        kilde: KildeTilBehandling = KildeTilBehandling.EKSPERTBISTAND,
        behandlendeEnhet: String? = egenEnhet,
        saksbehandlerIdent: String? = navIdent,
        soknadssum: String = "22000",
    ): UUID {
        val sak = lagreSoknadOgSak(db.config.jdbcDatabase, ansattFnr = fnr)
        transaction(db.config.jdbcDatabase) {
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) {
                it[ansattNavn] = "Ansatt NN"
                it[behovForBistandEstimertKostnad] = soknadssum
            }
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[SakTable.status] = status.name
                it[kildeTilBehandling] = kilde.name
                it[SakTable.behandlendeEnhet] = behandlendeEnhet
                it[SakTable.saksbehandlerIdent] = saksbehandlerIdent
                it[saksbehandlerNavn] = saksbehandlerIdent?.let { ident -> "Navn $ident" }
            }
        }
        return sak.sakId
    }

    private fun lagreVedtak(
        db: TestDatabase,
        sakId: UUID,
        versjon: Int,
        utfall: ForelopigUtfall,
        innstiltAvIdent: String = navIdent,
    ) = transaction(db.config.jdbcDatabase) {
        val avslag = utfall == ForelopigUtfall.AVSLAA
        ForelopigVedtakTable.insert {
            it[ForelopigVedtakTable.sakId] = sakId
            it[ForelopigVedtakTable.versjon] = versjon
            it[eventId] = Random.nextLong(1, Long.MAX_VALUE)
            it[ForelopigVedtakTable.utfall] = utfall.name
            it[innvilgetBelop] = if (avslag) null else 22000
            it[tiltaksperiodeFra] = if (avslag) null else LocalDate(2026, 11, 22)
            it[tiltaksperiodeTil] = if (avslag) null else LocalDate(2026, 12, 31)
            it[begrunnelseDeltaker] = "Til deltaker v$versjon"
            it[begrunnelseArbeidsgiver] = if (utfall == ForelopigUtfall.INNVILGE) null else "Til arbeidsgiver v$versjon"
            it[ForelopigVedtakTable.innstiltAvIdent] = innstiltAvIdent
            it[sendtTidspunkt] = Instant.parse("2026-12-01T10:00:00Z")
        }
    }

    private fun assertNoStoreAndNosniff(response: HttpResponse) {
        assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
        assertEquals("nosniff", response.headers["X-Content-Type-Options"])
    }

    private suspend fun assertPdfResponse(
        response: HttpResponse,
        disposition: String,
        filnavn: String,
        forventetInnhold: ByteArray,
    ) {
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(ContentType.Application.Pdf.toString(), response.headers[HttpHeaders.ContentType])
        assertNoStoreAndNosniff(response)
        val contentDisposition = assertNotNull(response.headers[HttpHeaders.ContentDisposition])
        assertTrue(contentDisposition.startsWith("$disposition;", ignoreCase = true))
        assertTrue(contentDisposition.contains(filnavn))
        assertTrue(response.bodyAsBytes().contentEquals(forventetInnhold))
    }

    private fun krevNySluttrapport(db: TestDatabase, sakId: UUID) = transaction(db.config.jdbcDatabase) {
        SluttrapportTable.update({ SluttrapportTable.sakId eq sakId }) {
            it[status] = SluttrapportStatus.NY_INNSENDING_KREVES.name
        }
    }
}
