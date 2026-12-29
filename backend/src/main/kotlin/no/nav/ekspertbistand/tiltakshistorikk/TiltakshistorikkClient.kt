package no.nav.ekspertbistand.tiltakshistorikk

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import no.nav.ekspertbistand.infrastruktur.AzureAdTokenProvider
import no.nav.ekspertbistand.infrastruktur.HttpClientMetricsFeature
import no.nav.ekspertbistand.infrastruktur.Metrics
import no.nav.ekspertbistand.infrastruktur.basedOnEnv
import no.nav.ekspertbistand.infrastruktur.defaultJson

/** Leser deltakelser fra tiltakshistorikken hos Team Valp. */
class TiltakshistorikkClient(
    val tokenProvider: AzureAdTokenProvider,
    defaultHttpClient: HttpClient,
) {
    companion object {
        val targetAudience = basedOnEnv(
            prod = "api://prod-gcp.team-mulighetsrommet.tiltakshistorikk/.default",
            dev = "api://dev-gcp.team-mulighetsrommet.tiltakshistorikk/.default",
            other = "api://mock.tiltakshistorikk/.default",
        )

        val ingress = basedOnEnv(
            prod = "http://tiltakshistorikk.team-mulighetsrommet",
            dev = "http://tiltakshistorikk.team-mulighetsrommet",
            other = "http://tiltakshistorikk.mock.svc.cluster.local",
        )

        const val API_PATH = "/api/v1/historikk"
    }

    private val httpClient = defaultHttpClient.config {
        install(ContentNegotiation) {
            json(defaultJson)
        }
        install(HttpClientMetricsFeature) {
            registry = Metrics.meterRegistry
            clientName = "tiltakshistorikk.client"
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
        }
    }

    suspend fun hentHistorikk(identer: List<String>): List<Tiltaksdeltakelse> =
        httpClient.post {
            url {
                takeFrom(ingress)
                path(API_PATH)
            }
            accept(ContentType.Application.Json)
            contentType(ContentType.Application.Json)
            setBody(HistorikkRequest(identer))
            bearerAuth(
                tokenProvider.token(targetAudience)
                    .fold(
                        { it.accessToken },
                        { throw Exception("Failed to get token: ${it.error}") }
                    )
            )
        }.body<HistorikkResponse>().historikk
}

@Serializable
private data class HistorikkRequest(val identer: List<String>)

@Serializable
private data class HistorikkResponse(val historikk: List<Tiltaksdeltakelse>)

/** Bare feltene vi bruker. Type og status er tekst, så nye verdier hos Valp ikke gir feil. */
@Serializable
data class Tiltaksdeltakelse(
    val type: String,
    val id: String,
    @Serializable(with = StatusSerializer::class)
    val status: String,
    val sluttDato: LocalDate? = null,
)

/** Komet sender status som et objekt med `type`, de andre kildene sender tekst. */
private object StatusSerializer : JsonTransformingSerializer<String>(String.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonObject) element.getValue("type") else element
}
