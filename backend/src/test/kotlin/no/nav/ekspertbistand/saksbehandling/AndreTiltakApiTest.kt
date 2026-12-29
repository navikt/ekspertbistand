package no.nav.ekspertbistand.saksbehandling

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.mock.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.content.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.plugins.di.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import no.nav.common.audit_log.cef.CefMessage
import no.nav.common.audit_log.log.AuditLogger
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.configureServer
import no.nav.ekspertbistand.entraproxy.EntraBerikelseCache
import no.nav.ekspertbistand.entraproxy.EntraProxyClient
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.mocks.mockEntraProxyFull
import no.nav.ekspertbistand.pdl.PdlApiKlient
import no.nav.ekspertbistand.sak.LagretSak
import no.nav.ekspertbistand.sak.lagreSoknadOgSak
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkClient
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.Test
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndreTiltakApiTest {

    private val navIdent = "A123456"
    private val gyldigToken = "valid-azure-token"
    private val egenEnhet = "1234"
    private val historiskFnr = "41010112345"

    private fun url(sakId: Any) = "/api/saksbehandling/v1/saker/$sakId/andre-tiltak"

    @Test
    fun `gir antall andre tiltak, slår opp alle identer og sporingslogger`() = testApplicationWithDatabase { db ->
        val sak = lagreSak(db)
        val oppsett = oppsett(db, historikk = historikk(deltar(UUID.randomUUID()), deltar(sak.sakId)))

        val response = oppsett.client.get(url(sak.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(AndreTiltakResponse(1), response.body())
        assertTrue(historiskFnr in oppsett.historikkKall.single())
        assertEquals(1, oppsett.auditlogg.size)
    }

    @Test
    fun `Arena-sak gir 404 uten oppslag`() = testApplicationWithDatabase { db ->
        val sak = lagreSak(db, kilde = KildeTilBehandling.ARENA)
        val oppsett = oppsett(db)

        val response = oppsett.client.get(url(sak.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.NotFound, response.status)
        oppsett.assertIngenOppslag()
    }

    @Test
    fun `ukjent sak gir 404`() = testApplicationWithDatabase { db ->
        val oppsett = oppsett(db)

        val response = oppsett.client.get(url(UUID.randomUUID())) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.NotFound, response.status)
        oppsett.assertIngenOppslag()
    }

    @Test
    fun `sak på annen enhet gir 403 uten oppslag`() = testApplicationWithDatabase { db ->
        val sakPåAnnenEnhet = lagreSak(db, behandlendeEnhet = "5678")
        val oppsett = oppsett(db)

        val response = oppsett.client.get(url(sakPåAnnenEnhet.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.Forbidden, response.status)
        oppsett.assertIngenOppslag()
    }

    @Test
    fun `uten rolle gir 403 uten oppslag`() = testApplicationWithDatabase { db ->
        val sak = lagreSak(db)
        val oppsett = oppsett(db, grupper = "[]")

        val response = oppsett.client.get(url(sak.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.Forbidden, response.status)
        oppsett.assertIngenOppslag()
    }

    @Test
    fun `avvist i tilgangsmaskinen gir 403 uten oppslag`() = testApplicationWithDatabase { db ->
        val sak = lagreSak(db)
        val oppsett = oppsett(db, tilgangsmaskinStatus = HttpStatusCode.Forbidden)

        val response = oppsett.client.get(url(sak.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.Forbidden, response.status)
        oppsett.assertIngenOppslag()
    }

    @Test
    fun `feil mot tiltakshistorikken gir 503`() = testApplicationWithDatabase { db ->
        val sak = lagreSak(db)
        val oppsett = oppsett(db, historikkStatus = HttpStatusCode.InternalServerError)

        val response = oppsett.client.get(url(sak.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertTrue(oppsett.auditlogg.isEmpty())
    }

    @Test
    fun `feil mot PDL gir 503 uten kall til tiltakshistorikken`() = testApplicationWithDatabase { db ->
        val sak = lagreSak(db)
        val oppsett = oppsett(db, pdlSvar = """{ "data": null, "errors": [{ "message": "feil" }] }""")

        val response = oppsett.client.get(url(sak.sakId)) { bearerAuth(gyldigToken) }

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertTrue(oppsett.historikkKall.isEmpty())
    }

    private fun deltar(id: UUID) =
        """{ "type": "TeamKometDeltakelse", "id": "$id", "status": { "type": "DELTAR" } }"""

    private fun historikk(vararg deltakelser: String) = """{ "historikk": [${deltakelser.joinToString()}] }"""

    private class Oppsett(
        val client: HttpClient,
        val pdlKall: List<String>,
        val historikkKall: List<String>,
        val auditlogg: List<CefMessage>,
    ) {
        fun assertIngenOppslag() {
            assertTrue(pdlKall.isEmpty())
            assertTrue(historikkKall.isEmpty())
            assertTrue(auditlogg.isEmpty())
        }
    }

    private fun ApplicationTestBuilder.oppsett(
        db: TestDatabase,
        grupper: String = """[{ "rolle": "${Role.SAKSBEHANDLER.groupId}" }]""",
        tilgangsmaskinStatus: HttpStatusCode = HttpStatusCode.NoContent,
        pdlSvar: String = """
            { "data": { "hentIdenter": { "identer": [{ "ident": "01010112345" }, { "ident": "$historiskFnr" }] } } }
        """,
        historikk: String = """{ "historikk": [] }""",
        historikkStatus: HttpStatusCode = HttpStatusCode.OK,
    ): Oppsett {
        val pdlKall = mutableListOf<String>()
        val historikkKall = mutableListOf<String>()
        val auditlogg = mutableListOf<CefMessage>()

        mockEntraProxyFull(
            enheterProvider = { """[{ "enhetnummer": "$egenEnhet", "navn": "Nav Test" }]""" },
            grupperProvider = { grupper },
        )
        externalServices {
            hosts(TilgangsmaskinClient.ingress) {
                routing {
                    post("/api/v1/kjerne") {
                        if (tilgangsmaskinStatus == HttpStatusCode.NoContent) {
                            call.respond(HttpStatusCode.NoContent)
                        } else {
                            call.respondText(
                                """{ "title": "AVVIST", "status": 403, "brukerIdent": "01010112345",
                                    "navIdent": "$navIdent", "begrunnelse": "Avvist", "kanOverstyres": false }""",
                                ContentType.parse("application/problem+json"),
                                tilgangsmaskinStatus,
                            )
                        }
                    }
                }
            }
        }

        val client = createClient {
            install(ContentNegotiation) { json() }
        }

        application {
            dependencies {
                provide<AzureAdTokenProvider> { successAzureAdTokenProvider }
                provide<AzureAdTokenExchanger> {
                    object : AzureAdTokenExchanger {
                        override suspend fun exchange(target: String, userToken: String) =
                            TokenResponse.Success("obo-token", 3600)
                    }
                }
                provide<HttpClient> { client }
                provide<Database> { db.config.jdbcDatabase }
                provide(EntraProxyClient::class)
                provide<EntraBerikelseCache> { EntraBerikelseCache(resolve()) }
                provide(TilgangsmaskinClient::class)
                provide<PdlApiKlient> {
                    PdlApiKlient(successAzureAdTokenProvider, mockClient(pdlKall, HttpStatusCode.OK, pdlSvar))
                }
                provide<TiltakshistorikkClient> {
                    TiltakshistorikkClient(
                        successAzureAdTokenProvider,
                        mockClient(historikkKall, historikkStatus, historikk),
                    )
                }
                provide<ArcSightAuditClient> {
                    ArcSightAuditClient(
                        auditLogger = object : AuditLogger {
                            override fun log(message: CefMessage) {
                                auditlogg.add(message)
                            }

                            override fun log(message: String) = Unit
                        }
                    )
                }
                provide<AzureAdTokenIntrospector> {
                    MockAzureAdIntrospector {
                        if (it == gyldigToken) mockAzureAdIntrospectionResponse.withNavIdent(navIdent) else null
                    }
                }
            }

            configureAuthentication()
            configureAndreTiltakApiV1()
            configureServer()
        }

        return Oppsett(client, pdlKall, historikkKall, auditlogg)
    }

    private fun mockClient(kall: MutableList<String>, status: HttpStatusCode, svar: String) =
        HttpClient(MockEngine { request ->
            kall.add((request.body as TextContent).text)
            respond(svar, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }) { expectSuccess = true }

    private fun lagreSak(
        db: TestDatabase,
        behandlendeEnhet: String = egenEnhet,
        kilde: KildeTilBehandling = KildeTilBehandling.EKSPERTBISTAND,
    ): LagretSak {
        val sak = lagreSoknadOgSak(db.config.jdbcDatabase, behandlendeEnhet = behandlendeEnhet)
        transaction(db.config.jdbcDatabase) {
            SakTable.update({ SakTable.sakId eq sak.sakId }) {
                it[kildeTilBehandling] = kilde.name
            }
        }
        return sak
    }
}
