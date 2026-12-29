package no.nav.ekspertbistand.clamav

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import no.nav.ekspertbistand.clamav.ClamAvClient.ScanStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ClamAvClientTest {
    private val endpoint = "http://clamav.test/api/v2/scan"
    private val filnavn = "vedlegg.pdf"
    private val renFil = """{"filename":"vedlegg.pdf","result":"OK","virus":"","error":""}"""
    private val pdf = "%PDF-1.7\n%%EOF".toByteArray()

    @Test
    fun `tolker OK og FOUND fra HTTP 200 med v2-felter`() = runTest {
        assertEquals(ScanStatus.OK, skann(HttpStatusCode.OK, "[$renFil]").status)
        assertEquals(
            ScanStatus.FOUND,
            skann(HttpStatusCode.OK, """[{"filename":"vedlegg.pdf","result":"FOUND","virus":"testfunn","error":""}]""").status,
        )
    }

    @Test
    fun `avviser HTTP 503 uten å tolke svaret eller prøve på nytt`() = runTest {
        for (svar in listOf(
            """[{"filename":"vedlegg.pdf","result":"ERROR","virus":"","error":"Scan failure"}]""",
            "",
            "Service unavailable",
            "[$renFil]",
        )) {
            assertEquals(ScanStatus.ERROR, skann(HttpStatusCode.ServiceUnavailable, svar).status)
        }
    }

    @Test
    fun `avviser andre HTTP-statuser selv om svarlisten inneholder OK`() = runTest {
        for (status in listOf(HttpStatusCode.Accepted, HttpStatusCode.TemporaryRedirect, HttpStatusCode.InternalServerError)) {
            assertEquals(ScanStatus.ERROR, skann(status, "[$renFil]").status)
        }
    }

    @Test
    fun `avviser HTTP 200 uten nøyaktig ett kjent resultat`() = runTest {
        assertEquals(ScanStatus.ERROR, skann(HttpStatusCode.OK, "[]").status)
        assertEquals(ScanStatus.ERROR, skann(HttpStatusCode.OK, "[$renFil,$renFil]").status)
        assertEquals(
            ScanStatus.ERROR,
            skann(HttpStatusCode.OK, """[{"filename":"vedlegg.pdf","result":"ERROR"}]""").status,
        )
    }

    @Test
    fun `uleselig JSON gir en klientfeil uten råsvar`() = runTest {
        val feil = assertFailsWith<IllegalStateException> {
            skann(HttpStatusCode.OK, "ugyldig JSON")
        }
        assertEquals("ClamAV returnerte et ugyldig JSON-svar", feil.message)
        assertNull(feil.cause)
    }

    private suspend fun skann(status: HttpStatusCode, svar: String): ClamAvClient.ScanResultat {
        val engine = MockEngine { request ->
            assertEquals("/api/v2/scan", request.url.encodedPath)
            assertEquals(HttpMethod.Post, request.method)
            respond(
                svar,
                status,
                headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    HttpHeaders.Location to listOf("/annen-rute"),
                ),
            )
        }
        HttpClient(engine) {
            install(HttpRequestRetry) { retryOnServerErrors(3) }
        }.use { http ->
            val resultat = ClamAvClient(http, endpoint).scan(filnavn, pdf)
            assertEquals(1, engine.requestHistory.size)
            return resultat
        }
    }
}
