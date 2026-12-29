package no.nav.ekspertbistand.tiltakshistorikk

import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.http.content.*
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.infrastruktur.AzureAdTokenProvider
import no.nav.ekspertbistand.infrastruktur.TokenResponse
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class TiltakshistorikkClientTest {

    private val fakeTokenProvider = object : AzureAdTokenProvider {
        override suspend fun token(target: String, additionalParameters: Map<String, String>): TokenResponse =
            TokenResponse.Success(accessToken = "fake-token", expiresInSeconds = 3600)
    }

    @Test
    fun `leser deltakelser fra alle kildene`() = runTest {
        var request: HttpRequestData? = null
        val client = client(
            """
            {
              "historikk": [
                {
                  "type": "ArenaDeltakelse",
                  "id": "11111111-1111-1111-1111-111111111111",
                  "status": "GJENNOMFORES",
                  "sluttDato": "2026-12-31",
                  "tittel": "ignoreres",
                  "tiltakstype": { "tiltakskode": "EKSPEBIST" }
                },
                {
                  "type": "TeamKometDeltakelse",
                  "id": "22222222-2222-2222-2222-222222222222",
                  "status": { "type": "SOKT_INN", "aarsak": null },
                  "sluttDato": null
                },
                {
                  "type": "TeamTiltakAvtale",
                  "id": "33333333-3333-3333-3333-333333333333",
                  "status": "PAABEGYNT"
                },
                {
                  "type": "NyType",
                  "id": "44444444-4444-4444-4444-444444444444",
                  "status": "NY_STATUS"
                }
              ]
            }
            """
        ) { request = it }

        val historikk = client.hentHistorikk(listOf("01010112345", "02020212345"))

        assertEquals(
            listOf(
                Tiltaksdeltakelse("ArenaDeltakelse", "11111111-1111-1111-1111-111111111111", "GJENNOMFORES", LocalDate(2026, 12, 31)),
                Tiltaksdeltakelse("TeamKometDeltakelse", "22222222-2222-2222-2222-222222222222", "SOKT_INN"),
                Tiltaksdeltakelse("TeamTiltakAvtale", "33333333-3333-3333-3333-333333333333", "PAABEGYNT"),
                Tiltaksdeltakelse("NyType", "44444444-4444-4444-4444-444444444444", "NY_STATUS"),
            ),
            historikk,
        )
        val sendt = assertNotNull(request)
        assertEquals(HttpMethod.Post, sendt.method)
        assertEquals(TiltakshistorikkClient.API_PATH, sendt.url.encodedPath)
        assertEquals("Bearer fake-token", sendt.headers[HttpHeaders.Authorization])
        assertEquals("""{"identer":["01010112345","02020212345"]}""", (sendt.body as TextContent).text)
    }

    @Test
    fun `kaster ved HTTP-feil`() = runTest {
        val client = client("""{"historikk":[]}""", HttpStatusCode.Forbidden)

        assertFailsWith<Exception> { client.hentHistorikk(listOf("01010112345")) }
    }

    @Test
    fun `kaster når svaret mangler historikk`() = runTest {
        val client = client("{}")

        assertFailsWith<Exception> { client.hentHistorikk(listOf("01010112345")) }
    }

    private fun client(
        responseJson: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        capture: (HttpRequestData) -> Unit = {},
    ) = TiltakshistorikkClient(
        tokenProvider = fakeTokenProvider,
        defaultHttpClient = HttpClient(MockEngine { request ->
            capture(request)
            respond(
                content = responseJson,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }) { expectSuccess = true },
    )
}
