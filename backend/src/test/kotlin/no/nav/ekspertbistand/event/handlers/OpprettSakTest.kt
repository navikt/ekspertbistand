package no.nav.ekspertbistand.event.handlers

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import no.nav.ekspertbistand.ereg.EregClient
import no.nav.ekspertbistand.ereg.EregService
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.QueuedEvents
import no.nav.ekspertbistand.infrastruktur.testApplicationWithDatabase
import no.nav.ekspertbistand.pdl.GraderingOppslag
import no.nav.ekspertbistand.saksbehandling.*
import no.nav.ekspertbistand.skjerming.SkjermingOppslag
import no.nav.ekspertbistand.event.domain.SoknadDomainV1
import no.nav.ekspertbistand.soknad.SoknadStatus
import no.nav.ekspertbistand.soknad.SoknadTable
import no.nav.ekspertbistand.soknad.tilSoknadDomainV1
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.datetime.CurrentDate
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Year
import java.time.ZoneId
import java.util.*
import kotlin.test.*

class OpprettSakTest {

    @Test
    fun `oppretter sak med behandlende enhet og vilkår, og publiserer SakOppdatert og SakOpprettet`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)

        val result = opprettSak(database).handle(journalfoert(soknad, behandlendeEnhetId = "4242", kommunenummer = "4601"))

        assertIs<EventHandledResult.Success>(result)
        val sak = hentSak(database, soknad)
        assertEquals("4242", sak.behandlendeEnhet)
        assertEquals("4601", sak.kommunenummer)
        assertNull(sak.adressebeskyttelse)
        assertFalse(sak.skjermet)
        assertEquals("2100", sak.sektorkode)
        assertEquals(Saksstatus.OPPRETTET.name, sak.status)
        assertEquals(KildeTilBehandling.EKSPERTBISTAND.name, sak.kilde)
        assertEquals(
            Vilkar.entries.associateWith { if (it in automatiskOppfylteVilkar) true else null },
            hentVilkar(database, sak.sakId).mapValues { (_, rad) -> rad.godkjent },
        )
        assertTrue(hentVilkar(database, sak.sakId).values.all { it.vurdertAvIdent == null && it.vurdertTidspunkt == null })
        assertSaksnummer(sak.saksnummer)

        val events = hentEvents(database)
        assertEquals(2, events.size)

        val opprettet = events.filterIsInstance<EventData.SakOpprettet>().single()
        assertEquals(sak.sakId.toString(), opprettet.sakId)
        assertEquals(sak.saksnummer, opprettet.saksnummer)
        assertEquals(soknad, opprettet.soknad)
        assertNull(opprettet.adressebeskyttelse)
        assertFalse(opprettet.skjermet)
        assertEquals("2100", opprettet.sektorkode)

        val oppdatert = events.filterIsInstance<EventData.SakOppdatert>().single()
        assertEquals(sak.sakId.toString(), oppdatert.sakId)
        assertEquals(soknad.id, oppdatert.soknadId)
        assertEquals(AktorRolle.SYSTEM, oppdatert.utfortAvRolle)
        assertNull(oppdatert.utfortAvIdent)
        assertEquals("Sak opprettet", oppdatert.notat)
    }

    @Test
    fun `retry oppretter ikke ny sak eller nye events`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)
        val handler = opprettSak(database)
        val event = journalfoert(soknad, behandlendeEnhetId = "4242")

        assertIs<EventHandledResult.Success>(handler.handle(event))
        val saksnummer = hentSak(database, soknad).saksnummer
        assertIs<EventHandledResult.Success>(handler.handle(event))

        transaction(database) { assertEquals(1, SakTable.selectAll().count()) }
        assertEquals(saksnummer, hentSak(database, soknad).saksnummer)
        assertEquals(2, hentEvents(database).size)
    }

    @Test
    fun `opprettVilkarForSak skriver ikke over eksisterende vurderinger`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)
        opprettSak(database).handle(journalfoert(soknad, behandlendeEnhetId = "4242"))
        val sakId = hentSak(database, soknad).sakId
        transaction(database) {
            SaksvilkarTable.update({
                (SaksvilkarTable.sakId eq sakId) and (SaksvilkarTable.vilkarId eq Vilkar.DELTAKER_HAR_ARBEIDSFORHOLD.name)
            }) {
                it[godkjent] = false
                it[vurdertAvIdent] = "Z123456"
            }
        }

        transaction(database) { OpprettSak.opprettVilkarForSak(sakId) }

        val arbeidsforhold = hentVilkar(database, sakId).getValue(Vilkar.DELTAKER_HAR_ARBEIDSFORHOLD)
        assertEquals(false, arbeidsforhold.godkjent)
        assertEquals("Z123456", arbeidsforhold.vurdertAvIdent)
    }

    @Test
    fun `søknad som ikke finnes gir unrecoverable error uten sak eller events`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database).copy(id = UUID.randomUUID().toString())

        val result = opprettSak(database).handle(journalfoert(soknad, behandlendeEnhetId = "4242"))

        assertIs<EventHandledResult.UnrecoverableError>(result)
        transaction(database) { assertEquals(0, SakTable.selectAll().count()) }
        assertTrue(hentEvents(database).isEmpty())
    }

    @Test
    fun `lagrer adressebeskyttelse og skjerming på saken og SakOpprettet`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)
        val handler = opprettSak(
            database,
            graderingOppslag = { fnr -> Adressebeskyttelse.FORTROLIG.also { assertEquals(soknad.ansatt.fnr, fnr) } },
            skjermingOppslag = { fnr -> true.also { assertEquals(soknad.ansatt.fnr, fnr) } },
        )

        assertIs<EventHandledResult.Success>(handler.handle(journalfoert(soknad, behandlendeEnhetId = "4242")))

        val sak = hentSak(database, soknad)
        assertEquals(Adressebeskyttelse.FORTROLIG.name, sak.adressebeskyttelse)
        assertTrue(sak.skjermet)
        val opprettet = hentEvents(database).filterIsInstance<EventData.SakOpprettet>().single()
        assertEquals(Adressebeskyttelse.FORTROLIG, opprettet.adressebeskyttelse)
        assertTrue(opprettet.skjermet)
    }

    @Test
    fun `feil i oppslag gir transient error uten sak eller events`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)
        val event = journalfoert(soknad, behandlendeEnhetId = "4242")

        listOf(
            opprettSak(database, graderingOppslag = { throw RuntimeException("PDL er nede") }),
            opprettSak(database, skjermingOppslag = { throw RuntimeException("pip er nede") }),
            opprettSak(database, eregService = eregService(sektorkode = "2100", status = HttpStatusCode.InternalServerError)),
        ).forEach { handler ->
            assertIs<EventHandledResult.TransientError>(handler.handle(event))
        }

        transaction(database) { assertEquals(0, SakTable.selectAll().count()) }
        assertTrue(hentEvents(database).isEmpty())
    }

    @Test
    fun `sektorkode Ereg ikke har gir sak uten sektorkode`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)
        val handler = opprettSak(database, eregService = eregService(sektorkode = null))

        assertIs<EventHandledResult.Success>(handler.handle(journalfoert(soknad, behandlendeEnhetId = "4242")))

        assertNull(hentSak(database, soknad).sektorkode)
        assertNull(hentEvents(database).filterIsInstance<EventData.SakOpprettet>().single().sektorkode)
    }

    @Test
    fun `SakOpprettet fra før sektorkode fantes leses med null`() = testApplicationWithDatabase {
        val soknad = lagreSoknad(it.config.jdbcDatabase)
        val gammelJson = Json.Default.encodeToString<EventData>(
            EventData.SakOpprettet(sakId = "1", saksnummer = "2026/1000001", soknad = soknad)
        )
        assertTrue("sektorkode" !in gammelJson)

        val data = assertIs<EventData.SakOpprettet>(Json.Default.decodeFromString<EventData>(gammelJson))

        assertNull(data.sektorkode)
    }

    @Test
    fun `eksisterende sak uten saksnummer gir unrecoverable error uten events`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknad = lagreSoknad(database)
        transaction(database) {
            SakTable.insert {
                it[soknadId] = UUID.fromString(soknad.id)
                it[status] = Saksstatus.OPPRETTET.name
                it[kildeTilBehandling] = KildeTilBehandling.ARENA.name
            }
        }

        val result = opprettSak(database).handle(journalfoert(soknad, behandlendeEnhetId = "4242"))

        assertIs<EventHandledResult.UnrecoverableError>(result)
        assertNull(hentSak(database, soknad).behandlendeEnhet)
        assertTrue(hentEvents(database).isEmpty())
    }

    @Test
    fun `to saker får ulike saksnummer`() = testApplicationWithDatabase {
        val database = it.config.jdbcDatabase
        val soknadA = lagreSoknad(database)
        val soknadB = lagreSoknad(database)

        assertIs<EventHandledResult.Success>(opprettSak(database).handle(journalfoert(soknadA, behandlendeEnhetId = "4242")))
        assertIs<EventHandledResult.Success>(opprettSak(database).handle(journalfoert(soknadB, behandlendeEnhetId = "4242").copy(id = 2L)))

        val a = hentSak(database, soknadA).saksnummer
        val b = hentSak(database, soknadB).saksnummer
        assertSaksnummer(a)
        assertSaksnummer(b)
        assertNotEquals(a, b)
    }

    private fun assertSaksnummer(saksnummer: String?) {
        assertNotNull(saksnummer)
        val (aar, lopenummer) = saksnummer.split("/")
        assertEquals(Year.now(ZoneId.of("Europe/Oslo")).value, aar.toInt())
        assertTrue(lopenummer.toLong() >= 1_000_000, "løpenummer $lopenummer skal være minst 1000000")
    }

    private fun opprettSak(
        database: Database,
        graderingOppslag: GraderingOppslag = GraderingOppslag { null },
        skjermingOppslag: SkjermingOppslag = SkjermingOppslag { false },
        eregService: EregService = eregService(sektorkode = "2100"),
    ) = OpprettSak(database, graderingOppslag, skjermingOppslag, eregService)

    /** Ereg der virksomheten ligger rett under en juridisk enhet med [sektorkode]. Alle kall svarer [status]. */
    private fun eregService(sektorkode: String?, status: HttpStatusCode = HttpStatusCode.OK): EregService {
        val juridiskEnhet = "912345678"
        val engine = MockEngine { request ->
            val body = if (request.url.parameters["inkluderHierarki"] == "true") {
                """{"inngaarIJuridiskEnheter":[{"organisasjonsnummer":"$juridiskEnhet"}]}"""
            } else {
                val kode = sektorkode?.let { "\"$it\"" } ?: "null"
                """{"organisasjonsnummer":"$juridiskEnhet","juridiskEnhetDetaljer":{"sektorkode":$kode}}"""
            }
            respond(body, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        return EregService(EregClient(HttpClient(engine) { expectSuccess = true }))
    }

    private data class LagretSak(
        val sakId: UUID,
        val status: String,
        val kilde: String,
        val behandlendeEnhet: String?,
        val kommunenummer: String?,
        val adressebeskyttelse: String?,
        val skjermet: Boolean,
        val sektorkode: String?,
        val saksnummer: String?,
    )

    private fun journalfoert(soknad: SoknadDomainV1, behandlendeEnhetId: String, kommunenummer: String? = null) = Event(
        id = 1L,
        data = EventData.InnsendtSoknadJournalfoert(
            soknad = soknad,
            dokumentId = 9876,
            journaldpostId = 1234,
            behandlendeEnhetId = behandlendeEnhetId,
            virksomhetKommunenummer = kommunenummer,
        ),
    )

    private fun hentSak(database: Database, soknad: SoknadDomainV1): LagretSak = transaction(database) {
        SakTable.selectAll().where { SakTable.soknadId eq UUID.fromString(soknad.id) }.single().let {
            LagretSak(
                sakId = it[SakTable.sakId],
                status = it[SakTable.status],
                kilde = it[SakTable.kildeTilBehandling],
                behandlendeEnhet = it[SakTable.behandlendeEnhet],
                kommunenummer = it[SakTable.kommunenummer],
                adressebeskyttelse = it[SakTable.adressebeskyttelse],
                skjermet = it[SakTable.skjermet],
                sektorkode = it[SakTable.sektorkode],
                saksnummer = it[SakTable.saksnummer],
            )
        }
    }

    private data class VilkarRad(val godkjent: Boolean?, val vurdertAvIdent: String?, val vurdertTidspunkt: Any?)

    private fun hentVilkar(database: Database, sakId: UUID): Map<Vilkar, VilkarRad> = transaction(database) {
        SaksvilkarTable.selectAll().where { SaksvilkarTable.sakId eq sakId }.associate {
            Vilkar.valueOf(it[SaksvilkarTable.vilkarId]) to VilkarRad(
                godkjent = it[SaksvilkarTable.godkjent],
                vurdertAvIdent = it[SaksvilkarTable.vurdertAvIdent],
                vurdertTidspunkt = it[SaksvilkarTable.vurdertTidspunkt],
            )
        }
    }

    private fun hentEvents(database: Database): List<EventData> = transaction(database) {
        QueuedEvents.selectAll().map { it[QueuedEvents.eventData] }
    }

    private fun lagreSoknad(database: Database): SoknadDomainV1 = transaction(database) {
        SoknadTable.insertReturning {
            it[id] = UUID.randomUUID()
            it[virksomhetsnummer] = "987654321"
            it[virksomhetsnavn] = "Testbedrift AS"
            it[opprettetAv] = "42"
            it[behovForBistand] = "innsendt soknad"
            it[behovForBistandTilrettelegging] = ""
            it[behovForBistandBegrunnelse] = ""
            it[behovForBistandEstimertKostnad] = "42"
            it[behovForBistandTimer] = "9"
            it[behovForBistandStartdato] = CurrentDate
            it[kontaktpersonNavn] = ""
            it[kontaktpersonEpost] = ""
            it[kontaktpersonTelefon] = ""
            it[ansattFnr] = "12058512345"
            it[ansattNavn] = ""
            it[ekspertNavn] = ""
            it[ekspertVirksomhet] = ""
            it[ekspertKompetanse] = ""
            it[navKontaktPerson] = ""
            it[beliggenhetsadresse] = ""
            it[status] = SoknadStatus.innsendt.toString()
        }.single().tilSoknadDomainV1()
    }
}
