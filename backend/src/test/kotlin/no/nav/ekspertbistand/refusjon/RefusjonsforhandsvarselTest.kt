package no.nav.ekspertbistand.refusjon

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import com.expediagroup.graphql.client.serialization.types.KotlinxGraphQLResponse
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import no.nav.ekspertbistand.dokarkiv.*
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.event.*
import no.nav.ekspertbistand.event.QueuedEvent.Companion.tilQueuedEvent
import no.nav.ekspertbistand.event.domain.*
import no.nav.ekspertbistand.event.handlers.*
import no.nav.ekspertbistand.infrastruktur.UgyldigInputException
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.infrastruktur.successAzureAdTokenProvider
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.mocks.OpprettJournalpostRequest
import no.nav.ekspertbistand.mocks.mockDokArkiv
import no.nav.ekspertbistand.notifikasjon.ProdusentApiKlient
import no.nav.ekspertbistand.notifikasjon.graphql.generated.OpprettNyBeskjed
import no.nav.ekspertbistand.notifikasjon.graphql.generated.opprettnybeskjed.NyBeskjedResultat
import no.nav.ekspertbistand.notifikasjon.graphql.generated.opprettnybeskjed.NyBeskjedVellykket
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreFattetVedtak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.saksbehandling.*
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.vedlegg.SluttrapportStatus
import no.nav.ekspertbistand.vedlegg.SluttrapportTable
import no.nav.ekspertbistand.vedlegg.VedleggTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.*
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation as ServerContentNegotiation

@OptIn(ExperimentalTime::class)
class RefusjonsforhandsvarselTest {
    private val now = Instant.parse("2026-11-30T23:30:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val ident = "A123456"
    private val beslutter = "B123456"
    private val brev = RefusjonsforhandsvarselDomain(
        brev = RefusjonsforhandsvarselDomain.Brev(
            dato = "1. desember 2026",
            deltaker = RefusjonsforhandsvarselDomain.Deltaker("Testdeltaker"),
            arbeidsgiver = RefusjonsforhandsvarselDomain.Arbeidsgiver("Eksempel AS", "987654321"),
            soknadssum = "500",
            innvilgetBelop = null,
            tiltaksperiode = null,
            refusjonsfrist = null,
            begrunnelse = "Utgiftene oppfyller ikke vilkårene.",
            navEnhet = "Nav Test",
            saksbehandler = "Saksbehandler",
        ),
        kravDato = "30. november 2026",
        svarfrist = "22. desember 2026",
        svarfristDato = LocalDate(2026, 12, 22),
        malversjon = 1,
    )

    private fun opprett(database: Database): Pair<LagretSak, UUID> {
        val sak = lagreSoknadOgSak(database, behandlendeEnhet = "1234")
        transaction(database) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[status] = Saksstatus.INNVILGET.name
                it[saksbehandlerIdent] = ident
                it[saksbehandlerNavn] = "Saksbehandler"
            }
            SoknadTable.update({ SoknadTable.id eq sak.soknadId }) { it[status] = SoknadStatus.godkjent.name }
            lagreFattetVedtak(sak.sakId, ForelopigUtfall.INNVILGE, 1000)
            SluttrapportTable.insert {
                it[sakId] = sak.sakId
                it[status] = SluttrapportStatus.BEKREFTET.name
            }
        }
        val kravId = RefusjonDb(database).lagreRefusjonskrav(
            sak.soknadId, "987654321", "42", 500, listOf(RefusjonsfilInput("faktura.pdf", byteArrayOf(1))),
        )
        transaction(database) {
            RefusjonskravTable.update({ RefusjonskravTable.id eq kravId }) {
                it[status] = RefusjonskravStatuskode.KONTROLLERT.name
            }
        }
        return sak to kravId
    }

    private inline fun <reified T : EventData> sisteEvent(database: Database): Event<T> = transaction(database) {
        val event = QueuedEvents.selectAll().orderBy(QueuedEvents.id).map { it.tilQueuedEvent() }
            .last { it.eventData is T }
        Event(event.id, assertIs<T>(event.eventData))
    }

    private fun bestill(database: Database, sak: LagretSak, kravId: UUID) = transaction(database) {
        bestillRefusjonsforhandsvarsel(sak.sakId, kravId, ident, "Saksbehandler", brev, now)
    }

    private suspend fun send(database: Database, sak: LagretSak, kravId: UUID) {
        assertTrue(bestill(database, sak, kravId))
        assertIs<EventHandledResult.Success>(
            SendRefusjonsforhandsvarsel(DokumentService(StubPdfKonverterer()), database, clock)
                .handle(sisteEvent(database)),
        )
    }

    private fun vurdering(
        database: Database, sak: LagretSak, kravId: UUID,
        utfall: Refusjonsutfall = Refusjonsutfall.AVSLAA,
        svarId: String? = null,
    ) = transaction(database) {
        val varselId = hentForhandsvarselRad(kravId)?.get(RefusjonsforhandsvarselTable.id)?.toString()
        publiserForelopigRefusjonsvurdering(
            sak.sakId, kravId,
            ForelopigRefusjonsvurderingRequest(
                utfall, begrunnelseArbeidsgiver = if (utfall == Refusjonsutfall.AVSLAA) "Avslag etter vurdering av opplysningene." else null,
                forhandsvarselId = varselId, arbeidsgiverSvarId = svarId,
            ),
            ident, "Saksbehandler", now,
        )
    }

    @Test
    fun `begrunnelse og svar valideres ved 1 4000 og 4001 tegn`() {
        assertEquals("x", validerForhandsvarselTekst(" x "))
        assertEquals(4000, validerForhandsvarselTekst("x".repeat(4000)).length)
        listOf("", " ", "x".repeat(4001)).forEach {
            assertFailsWith<UgyldigInputException> { validerForhandsvarselTekst(it) }
        }
        val input = ForelopigRefusjonsvurderingRequest(Refusjonsutfall.AVSLAA, begrunnelseArbeidsgiver = " Avslag ")
        assertEquals("Avslag", validerForelopigRefusjonsvurdering(input).begrunnelseArbeidsgiver)
        assertFailsWith<UgyldigInputException> { validerForelopigRefusjonsvurdering(input.copy(godkjentBelopKroner = 0)) }
    }

    @Test
    fun `svarfrist er 21 kalenderdager fra dato i Oslo og malversjonen serialiseres`() {
        val levert = brev.medSendetidspunkt(now)
        assertEquals("1. desember 2026", levert.brev.dato)
        assertEquals(LocalDate(2026, 12, 22), levert.svarfristDato)
        assertEquals(LocalDate(2026, 4, 19), brev.medSendetidspunkt(Instant.parse("2026-03-28T23:30:00Z")).svarfristDato)
        val json = kotlinx.serialization.json.Json.encodeToString(levert)
        assertContains(json, "\"malversjon\":1")
        assertEquals(levert, kotlinx.serialization.json.Json.decodeFromString<RefusjonsforhandsvarselDomain>(json))
        SakDomain.Adressebeskyttelse.entries.forEach {
            assertEquals(SLADDET_NAVN, levert.arkivkopi(it).brev.deltaker.navn)
            assertEquals("Testdeltaker", levert.brev.deltaker.navn)
        }
    }

    @Test
    fun `forhandsvarsel beholder lagret brevformat uten nye personopplysninger`() {
        val lagret = """
            {
                "brev": {
                    "dato": "1. desember 2026",
                    "deltaker": { "navn": "Testdeltaker" },
                    "arbeidsgiver": { "navn": "Eksempel AS", "orgnr": "987654321" },
                    "soknadssum": "500",
                    "innvilgetBelop": null,
                    "tiltaksperiode": null,
                    "refusjonsfrist": null,
                    "begrunnelse": "Utgiftene oppfyller ikke vilkårene.",
                    "navEnhet": "Nav Test",
                    "saksbehandler": "Saksbehandler"
                },
                "kravDato": "30. november 2026",
                "svarfrist": "22. desember 2026",
                "svarfristDato": "2026-12-22",
                "malversjon": 1
            }
        """
        assertEquals(brev, Json.decodeFromString<RefusjonsforhandsvarselDomain>(lagret))
        assertEquals(Json.parseToJsonElement(lagret), Json.encodeToJsonElement(brev))
        assertEquals(brev, brev.arkivkopi(null))
    }

    @Test
    fun `bare ferdig PDF publiserer varsel og idempotent levering beholder fristen`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        assertTrue(bestill(database, sak, kravId))
        transaction(database) {
            val dto = assertNotNull(hentRefusjonsforhandsvarselDto(sak.sakId, kravId))
            assertEquals("BESTILT", dto.status)
            assertNull(dto.tilArbeidsgiver().id)
            assertNull(dto.tilArbeidsgiver().begrunnelseArbeidsgiver)
            assertNull(hentForhandsvarselPdf(kravId))
        }
        val event = sisteEvent<EventData.RefusjonskravForhandsvarselBestilt>(database)
        val handler = SendRefusjonsforhandsvarsel(DokumentService(StubPdfKonverterer()), database, clock)
        assertIs<EventHandledResult.Success>(handler.handle(event))
        assertIs<EventHandledResult.Success>(handler.handle(event))
        transaction(database) {
            val dto = assertNotNull(hentRefusjonsforhandsvarselDto(sak.sakId, kravId))
            assertEquals("SENDT", dto.status)
            assertEquals("2026-12-22", dto.svarfrist)
            assertTrue(dto.kanSvare)
            assertNotNull(hentForhandsvarselPdf(kravId))
            assertEquals(1, QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
                .filterIsInstance<EventData.RefusjonskravForhandsvarslet>().size)
        }
        assertFalse(bestill(database, sak, kravId))
    }

    @Test
    fun `PDF-feil gir ingen frist eller tilgjengelig varsel og kan prøves på nytt`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        assertTrue(bestill(database, sak, kravId))
        val gammel = sisteEvent<EventData.RefusjonskravForhandsvarselBestilt>(database)
        val feilende = SendRefusjonsforhandsvarsel(
            DokumentService(StubPdfKonverterer(onConvert = { error("PDF utilgjengelig") })), database, clock,
        )
        assertIs<EventHandledResult.UnrecoverableError>(feilende.handle(gammel))
        val fungerende = SendRefusjonsforhandsvarsel(DokumentService(StubPdfKonverterer()), database, clock)
        assertIs<EventHandledResult.Success>(fungerende.handle(gammel))
        transaction(database) {
            val dto = assertNotNull(hentRefusjonsforhandsvarselDto(sak.sakId, kravId))
            assertEquals("FEILET", dto.status)
            assertNull(dto.svarfrist)
            assertFalse(dto.kanSvare)
            assertNull(hentForhandsvarselPdf(kravId))
        }
        assertTrue(bestill(database, sak, kravId))
        assertIs<EventHandledResult.Success>(fungerende.handle(gammel))
        val ny = sisteEvent<EventData.RefusjonskravForhandsvarselBestilt>(database)
        assertIs<EventHandledResult.Success>(
            fungerende.handle(ny),
        )
    }

    @Test
    fun `svar etter fristen lagres atomisk med filer og bare en gang`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        send(database, sak, kravId)
        transaction(database) {
            val svarId = assertNotNull(lagreForhandsvarselSvar(
                sak.sakId, sak.soknadId, kravId, "Nye opplysninger", listOf(RefusjonsfilInput("svar.pdf", byteArrayOf(1))), now + 30.days,
            ))
            val dto = assertNotNull(hentRefusjonsforhandsvarselDto(sak.sakId, kravId))
            assertEquals(svarId.toString(), dto.svar?.id)
            assertEquals("svar.pdf", dto.svar?.vedlegg?.single()?.filnavn)
            assertFalse(dto.kanSvare)
            assertNull(lagreForhandsvarselSvar(sak.sakId, sak.soknadId, kravId, "Igjen", emptyList(), now))
            assertFalse(kontrollerForhandsvarselGrunnlag(kravId, dto.id, null, true))
            assertTrue(kontrollerForhandsvarselGrunnlag(kravId, dto.id, svarId.toString(), true))
        }
    }

    @Test
    fun `avslag krever forhåndsvarsel og går via habil beslutter uten godkjenningsevent`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        assertEquals(HttpStatusCode.Conflict, vurdering(database, sak, kravId).status)
        send(database, sak, kravId)
        assertEquals(HttpStatusCode.Accepted, vurdering(database, sak, kravId).status)
        assertIs<EventHandledResult.Success>(LagreForelopigRefusjonsvurdering(database).handle(sisteEvent(database)))
        transaction(database) {
            assertEquals(BESLUTTER_INHABIL,
                publiserRefusjonBeslutterTildeling(sak.sakId, kravId, ident, "Saksbehandler", now).kode)
            assertEquals(HttpStatusCode.Accepted,
                publiserRefusjonBeslutterTildeling(sak.sakId, kravId, beslutter, "Beslutter", now).status)
        }
        TildelRefusjonBeslutter(database).handle(sisteEvent(database))
        transaction(database) {
            assertEquals(HttpStatusCode.Accepted,
                publiserRefusjonsvedtak(sak.sakId, kravId, 1, beslutter, "Beslutter", "Nav arbeidslivssenter Test", now).status)
        }
        val vedtak = sisteEvent<EventData.RefusjonskravAvslatt>(database)
        assertEquals(RefusjonsutfallDomain.AVSLAA, vedtak.data.brev.utfall)
        assertEquals("0", vedtak.data.brev.godkjentBelop)
        assertEquals("Nav arbeidslivssenter Test", vedtak.data.sak.behandlendeEnhetNavn)
        assertEquals(transaction(database) { hentSakDomain(sak.sakId, "Nav arbeidslivssenter Test") }, vedtak.data.sak)
        assertIs<EventHandledResult.Success>(AvslaRefusjonskrav(database).handle(vedtak))
        assertIs<EventHandledResult.Success>(AvslaRefusjonskrav(database).handle(vedtak))
        val avslag = transaction(database) {
            QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }.filterIsInstance<EventData.RefusjonsavslagLagret>()
        }.single()
        assertEquals(vedtak.data.brev, avslag.brev)
        assertEquals(vedtak.data.sak, avslag.sak)
        assertEquals(vedtak.data.fattetAvIdent, avslag.fattetAvIdent)
        assertEquals(transaction(database) { RefusjonsvedtakTable.selectAll().single()[RefusjonsvedtakTable.id] }, avslag.refusjonsvedtakId)
        transaction(database) {
            assertEquals("AVSLATT", RefusjonskravTable.selectAll().where { RefusjonskravTable.id eq kravId }.single()[RefusjonskravTable.status])
            assertEquals(0, hentRefusjonsvedtak(kravId)?.godkjentBelopKroner)
            assertEquals(Refusjonsutfall.AVSLAA, hentRefusjonsvedtakForArbeidsgiver(sak.soknadId)?.utfall)
            assertTrue(QueuedEvents.selectAll().none { it.tilQueuedEvent().eventData is EventData.RefusjonskravGodkjent })
            assertTrue(QueuedEvents.selectAll().none { it.tilQueuedEvent().eventData is EventData.RefusjonsvedtakLagret })
            assertTrue(hentMottatteInnsendinger(listOf(sak.sakId))[sak.sakId]?.refusjonskrav == null)
        }
    }

    @Test
    fun `retur åpner aldri et eksisterende forhåndsvarsel igjen`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        send(database, sak, kravId)
        assertEquals(HttpStatusCode.Accepted, vurdering(database, sak, kravId).status)
        transaction(database) { assertFalse(assertNotNull(hentRefusjonsforhandsvarselDto(sak.sakId, kravId)).kanSvare) }
        LagreForelopigRefusjonsvurdering(database).handle(sisteEvent(database))
        transaction(database) { publiserRefusjonBeslutterTildeling(sak.sakId, kravId, beslutter, "Beslutter", now) }
        TildelRefusjonBeslutter(database).handle(sisteEvent(database))
        transaction(database) {
            publiserRefusjonRetur(sak.sakId, kravId,
                RefusjonReturRequest(1, setOf(ReturArsak.FEIL_FAKTA), "Vurder begrunnelsen"), beslutter, "Beslutter", now)
        }
        ReturnerRefusjonsvurdering(database).handle(sisteEvent(database))
        transaction(database) {
            assertEquals(RefusjonskravStatuskode.KONTROLLERT, hentRefusjonskravBeslutning(sak.sakId, kravId)?.status)
            assertFalse(assertNotNull(hentRefusjonsforhandsvarselDto(sak.sakId, kravId)).kanSvare)
            assertNull(lagreForhandsvarselSvar(sak.sakId, sak.soknadId, kravId, "For sent i flyten", emptyList(), now))
        }
        assertFalse(bestill(database, sak, kravId))
    }

    @Test
    fun `svar og vurdering konkurrerer om samme saklås uten å miste grunnlaget`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        send(database, sak, kravId)
        val start = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { pool ->
            val svar = pool.submit<UUID?> {
                check(start.await(10, TimeUnit.SECONDS))
                transaction(database) { lagreForhandsvarselSvar(sak.sakId, sak.soknadId, kravId, "Nytt grunnlag", emptyList(), now) }
            }
            val sending = pool.submit<RefusjonBeslutterResultat> {
                check(start.await(10, TimeUnit.SECONDS))
                vurdering(database, sak, kravId)
            }
            start.countDown()
            val svarId = svar.get(15, TimeUnit.SECONDS)
            val resultat = sending.get(15, TimeUnit.SECONDS)
            if (svarId == null) assertEquals(HttpStatusCode.Accepted, resultat.status)
            else {
                assertEquals(HttpStatusCode.Conflict, resultat.status)
                assertEquals("FORHANDSVARSEL_GRUNNLAG_ENDRET", resultat.kode)
                assertEquals(HttpStatusCode.Accepted, vurdering(database, sak, kravId, svarId = svarId.toString()).status)
            }
        }
    }

    @Test
    fun `godkjenning uten varsel sperrer ny varselbestilling fra akseptert sending`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        val start = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { pool ->
            val sending = pool.submit<RefusjonBeslutterResultat> {
                check(start.await(10, TimeUnit.SECONDS))
                vurdering(database, sak, kravId, Refusjonsutfall.GODKJENN)
            }
            val bestilling = pool.submit<Boolean> {
                check(start.await(10, TimeUnit.SECONDS))
                bestill(database, sak, kravId)
            }
            start.countDown()
            val sendt = sending.get(15, TimeUnit.SECONDS).status == HttpStatusCode.Accepted
            val bestilt = bestilling.get(15, TimeUnit.SECONDS)
            assertNotEquals(sendt, bestilt)
        }
    }

    @Test
    fun `gammel avvisning frigir ikke nyere reservasjon og sletting kaskaderer svarfiler`() = testApplicationWithDatabase { db ->
        val database = db.config.jdbcDatabase
        val (sak, kravId) = opprett(database)
        send(database, sak, kravId)
        transaction(database) {
            val svarId = assertNotNull(lagreForhandsvarselSvar(sak.sakId, sak.soknadId, kravId, "Svar",
                listOf(RefusjonsfilInput("svar.pdf", byteArrayOf(1))), now))
            registrerRefusjonsvurderingSending(kravId, 900, now)
            fullforRefusjonsvurderingSending(kravId, 900, false, now)
            registrerRefusjonsvurderingSending(kravId, 901, now)
            fullforRefusjonsvurderingSending(kravId, 900, false, now)
            assertTrue(harVentendeRefusjonsvurdering(kravId))
            RefusjonskravTable.deleteWhere { RefusjonskravTable.id eq kravId }
            assertTrue(RefusjonsforhandsvarselTable.selectAll().empty())
            assertTrue(RefusjonsforhandsvarselSvarTable.selectAll().empty())
            assertTrue(VedleggTable.selectAll().where { VedleggTable.forhandsvarselSvarId eq svarId }.empty())
            assertFalse(harVentendeRefusjonsvurdering(kravId))
        }
    }

    @Test
    fun `journalføring bruker frosset beskyttelsesgrad og ikke den lagrede arbeidsgiverkopien`() {
        (listOf<SakDomain.Adressebeskyttelse?>(null) + SakDomain.Adressebeskyttelse.entries).forEach { beskyttelse ->
            testApplicationWithDatabase { db ->
                val database = db.config.jdbcDatabase
                val (sak, kravId) = opprett(database)
                send(database, sak, kravId)
                val sendt = sisteEvent<EventData.RefusjonskravForhandsvarslet>(database)
                val event = sendt.copy(data = sendt.data.copy(adressebeskyttelse = beskyttelse))
                val requests = mutableListOf<OpprettJournalpostRequest>()
                val html = mutableListOf<String>()
                val arkivPdf = "%PDF-arkivkopi".toByteArray()
                mockDokArkiv { request ->
                    requests += request
                    OpprettJournalpostResponse(listOf(OpprettJournalpostDokument("9876")), "1234", true)
                }
                val handler = JournalfoerRefusjonsforhandsvarsel(
                    DokumentService(StubPdfKonverterer(arkivPdf) { html += it }),
                    DokArkivClient(successAzureAdTokenProvider, createClient {}),
                    FagsakIdService(database), database,
                )
                assertIs<EventHandledResult.Success>(handler.handle(event))
                assertIs<EventHandledResult.Success>(handler.handle(event))
                val request = requests.single()
                assertEquals("UTGAAENDE", request.journalposttype)
                assertEquals(OpprettJournalpostRequest.Ident("987654321", "ORGNR"), request.bruker)
                assertEquals(request.bruker, request.avsenderMottaker)
                assertEquals("9999", request.journalfoerendeEnhet)
                assertIs<Sak.FagSak>(request.sak)
                assertEquals("${sak.soknadId}-refusjonsforhandsvarsel-${event.data.varselId}", request.eksternReferanseId)
                assertContentEquals(arkivPdf, Base64.getDecoder().decode(
                    request.dokumenter.single().dokumentvarianter.single().fysiskDokument,
                ))
                assertContains(html.single(), if (beskyttelse == null) "Testdeltaker" else SLADDET_NAVN)
                if (beskyttelse != null) assertFalse(html.single().contains("Testdeltaker"))
                transaction(database) {
                    val rad = assertNotNull(hentForhandsvarselRad(kravId))
                    assertEquals("Testdeltaker", rad[RefusjonsforhandsvarselTable.brev].brev.deltaker.navn)
                    assertContentEquals("%PDF-mock".toByteArray(), hentForhandsvarselPdf(kravId))
                    assertEquals("1234", rad[RefusjonsforhandsvarselTable.journalpostId])
                    assertFalse(rad[RefusjonsforhandsvarselTable.varslet])
                    assertEquals(1, QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
                        .filterIsInstance<EventData.RefusjonskravForhandsvarselJournalfoert>().size)
                }
            }
        }
    }

    @Test
    fun `beskjed venter på ferdigstilt journalpost og retry sender ikke eksternt varsel eller ferdigstatus`() =
        testApplicationWithDatabase { db ->
            val database = db.config.jdbcDatabase
            val (sak, kravId) = opprett(database)
            send(database, sak, kravId)
            var ferdigstilt = false
            val requests = mutableListOf<OpprettJournalpostRequest>()
            mockDokArkiv { request ->
                requests += request
                OpprettJournalpostResponse(listOf(OpprettJournalpostDokument("9876")), "1234", ferdigstilt)
            }
            var plattformFeiler = true
            val beskjeder = mutableListOf<JsonObject>()
            externalServices {
                hosts("http://notifikasjon-produsent-api.fager") {
                    install(ServerContentNegotiation) {
                        json(Json {
                            serializersModule = SerializersModule {
                                classDiscriminator = "__typename"
                                polymorphic(NyBeskjedResultat::class) { subclass(NyBeskjedVellykket::class) }
                            }
                        })
                    }
                    routing {
                        post("/api/graphql") {
                            val payload = Json.parseToJsonElement(call.receiveText()).jsonObject
                            assertEquals("OpprettNyBeskjed", payload.getValue("operationName").jsonPrimitive.content)
                            beskjeder += payload.getValue("variables").jsonObject
                            if (plattformFeiler) call.respond(HttpStatusCode.ServiceUnavailable)
                            else call.respond(KotlinxGraphQLResponse(OpprettNyBeskjed.Result(NyBeskjedVellykket("b-1"))))
                        }
                    }
                }
            }
            val journalfoerer = JournalfoerRefusjonsforhandsvarsel(
                DokumentService(StubPdfKonverterer()), DokArkivClient(successAzureAdTokenProvider, createClient {}),
                FagsakIdService(database), database,
            )
            val sendt = sisteEvent<EventData.RefusjonskravForhandsvarslet>(database)
            assertIs<EventHandledResult.TransientError>(journalfoerer.handle(sendt))
            transaction(database) {
                assertTrue(QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
                    .none { it is EventData.RefusjonskravForhandsvarselJournalfoert })
            }
            assertTrue(beskjeder.isEmpty())
            ferdigstilt = true
            assertIs<EventHandledResult.Success>(journalfoerer.handle(sendt))
            assertIs<EventHandledResult.Success>(journalfoerer.handle(sendt))
            assertEquals(2, requests.size)
            assertEquals(1, requests.map { it.eksternReferanseId }.distinct().size)
            val varsler = VarsleRefusjonsforhandsvarsel(
                ProdusentApiKlient(successAzureAdTokenProvider, createClient {}), database,
            )
            val journalfoert = sisteEvent<EventData.RefusjonskravForhandsvarselJournalfoert>(database)
            assertIs<EventHandledResult.TransientError>(varsler.handle(journalfoert))
            transaction(database) {
                assertFalse(assertNotNull(hentForhandsvarselRad(kravId))[RefusjonsforhandsvarselTable.varslet])
            }
            plattformFeiler = false
            assertIs<EventHandledResult.Success>(varsler.handle(journalfoert))
            val antall = beskjeder.size
            assertIs<EventHandledResult.Success>(varsler.handle(journalfoert))
            assertEquals(antall, beskjeder.size)
            beskjeder.forEach {
                assertEquals("refusjonsforhandsvarsel-${sendt.data.varselId}", it.getValue("eksternId").jsonPrimitive.content)
                assertTrue(it["eksterneVarsler"].let { varsler ->
                    varsler == null || varsler == JsonNull || varsler.jsonArray.isEmpty()
                })
            }
            transaction(database) {
                assertTrue(assertNotNull(hentForhandsvarselRad(kravId))[RefusjonsforhandsvarselTable.varslet])
                assertEquals(1, QueuedEvents.selectAll().map { it.tilQueuedEvent().eventData }
                    .filterIsInstance<EventData.RefusjonskravForhandsvarselVarslet>().size)
            }
        }
}
