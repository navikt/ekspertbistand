package no.nav.ekspertbistand.clamav

import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.infrastruktur.HttpClientMetricsFeature
import no.nav.ekspertbistand.infrastruktur.Metrics
import no.nav.ekspertbistand.infrastruktur.basedOnEnv
import no.nav.ekspertbistand.infrastruktur.defaultJson
import no.nav.ekspertbistand.infrastruktur.logger

class ClamAvClient(
    defaultHttpClient: HttpClient,
    private val endpoint: String?,
) {
    private val log = logger()

    private val httpClient = defaultHttpClient.config {
        expectSuccess = false
        followRedirects = false
        install(HttpRequestRetry) {
            noRetry()
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
        }
        install(HttpClientMetricsFeature) {
            registry = Metrics.meterRegistry
            clientName = "clamav.client"
        }
        install(ContentNegotiation) {
            json(defaultJson)
        }
    }

    companion object {
        val endpointUrl: String? = basedOnEnv(
            prod = "http://clamav.nais-system/api/v2/scan",
            dev = "http://clamav.nais-system/api/v2/scan",
            other = null,
        )
    }

    suspend fun scan(filnavn: String, innhold: ByteArray): ScanResultat {
        val url = endpoint ?: run {
            log.warn("ClamAV ikke konfigurert (lokalt miljø) — hopper over virusskanning")
            return ScanResultat(filnavn, ScanStatus.OK)
        }

        log.info("Virusscanner fil: størrelse={}B", innhold.size)

        val response = httpClient.submitFormWithBinaryData(
            url = url,
            formData = formData {
                append(
                    "file0",
                    innhold,
                    Headers.build {
                        append(HttpHeaders.ContentType, "application/pdf")
                        append(HttpHeaders.ContentDisposition, "filename=\"${filnavn.replace("\n", "")}\"")
                    }
                )
            }
        )

        if (response.status != HttpStatusCode.OK) {
            log.error("ClamAV returnerte HTTP {}", response.status.value)
            return ScanResultat(filnavn, ScanStatus.ERROR)
        }

        val resultater = try {
            response.body<List<ScanResultatDto>>()
        } catch (_: ContentConvertException) {
            // Deserialiseringsfeilen kan inneholde deler av svarteksten.
            error("ClamAV returnerte et ugyldig JSON-svar")
        } catch (_: NoTransformationFoundException) {
            error("ClamAV returnerte et svar uten støttet JSON-format")
        }
        val resultat = resultater.singleOrNull()
            ?: return ScanResultat(filnavn, ScanStatus.ERROR).also {
                log.error("ClamAV returnerte {} resultater for én fil", resultater.size)
            }

        return ScanResultat(
            filnavn = resultat.filename,
            status = when (resultat.result) {
                "OK" -> ScanStatus.OK
                "FOUND" -> ScanStatus.FOUND.also {
                    log.warn("Virus funnet i opplastet fil")
                }
                else -> ScanStatus.ERROR.also {
                    log.error("ClamAV returnerte en mislykket eller ukjent skannestatus")
                }
            }
        )
    }

    data class ScanResultat(val filnavn: String, val status: ScanStatus)

    enum class ScanStatus { OK, FOUND, ERROR }
}

@Serializable
private data class ScanResultatDto(
    val filename: String,
    val result: String,
)
