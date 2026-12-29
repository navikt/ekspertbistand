package no.nav.ekspertbistand

import io.ktor.client.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.cio.*
import io.ktor.server.config.*
import io.ktor.server.engine.*
import io.ktor.server.metrics.micrometer.*
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.compression.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.di.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics
import io.micrometer.core.instrument.binder.jvm.JvmThreadMetrics
import io.micrometer.core.instrument.binder.logging.LogbackMetrics
import io.micrometer.core.instrument.binder.system.FileDescriptorMetrics
import io.micrometer.core.instrument.binder.system.ProcessorMetrics
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig
import no.nav.ekspertbistand.aareg.AaregClient
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.arena.ArenaClient
import no.nav.ekspertbistand.arena.startKafkaConsumers
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.clamav.ClamAvClient
import no.nav.ekspertbistand.dokarkiv.DokArkivClient
import no.nav.ekspertbistand.dokarkiv.FagsakIdService
import no.nav.ekspertbistand.dokdist.DokDistClient
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.dokument.gotenberg.GotenbergClient
import no.nav.ekspertbistand.dokument.pdf.PdfKonverterer
import no.nav.ekspertbistand.entraproxy.EntraBerikelseCache
import no.nav.ekspertbistand.entraproxy.EntraProxyClient
import no.nav.ekspertbistand.entraproxy.EntraProxyUtilgjengeligException
import no.nav.ekspertbistand.ereg.EregClient
import no.nav.ekspertbistand.ereg.EregService
import no.nav.ekspertbistand.ereg.configureEregApiV1
import no.nav.ekspertbistand.event.configureEventHandlers
import no.nav.ekspertbistand.event.projections.configureProjectionBuilders
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.internal.configureInternal
import no.nav.ekspertbistand.norg.BehandlendeEnhetService
import no.nav.ekspertbistand.norg.BehandlendeEnhetUtleder
import no.nav.ekspertbistand.norg.KommunenavnCache
import no.nav.ekspertbistand.norg.NorgKlient
import no.nav.ekspertbistand.notifikasjon.ProdusentApiKlient
import no.nav.ekspertbistand.oebs.startOebsProsessering
import no.nav.ekspertbistand.pdl.GraderingOppslag
import no.nav.ekspertbistand.pdl.PdlApiKlient
import no.nav.ekspertbistand.pdl.PdlGraderingOppslag
import no.nav.ekspertbistand.skjerming.SkjermedePersonerPipKlient
import no.nav.ekspertbistand.tiltakshistorikk.startTiltakshistorikk
import no.nav.ekspertbistand.tiltaksgjennomforing.startTiltaksgjennomforingAvsluttetJobb
import no.nav.ekspertbistand.skjerming.SkjermingOppslag
import no.nav.ekspertbistand.refusjon.configureRefusjonApiV1
import no.nav.ekspertbistand.refusjon.configureRefusjonBeslutterApiV1
import no.nav.ekspertbistand.refusjon.configureRefusjonsforhandsvarselApiV1
import no.nav.ekspertbistand.refusjon.configureRefusjonsvedtakArbeidsgiverApiV1
import no.nav.ekspertbistand.saksbehandling.configureAvsluttUtenVedtakApiV1
import no.nav.ekspertbistand.saksbehandling.configureBeslutterApiV1
import no.nav.ekspertbistand.saksbehandling.configureForelopigVedtakApiV1
import no.nav.ekspertbistand.saksbehandling.configureSaksfilterApiV1
import no.nav.ekspertbistand.saksbehandling.configureSakDokumentApiV1
import no.nav.ekspertbistand.saksbehandling.configureSluttrapportVurderingApiV1
import no.nav.ekspertbistand.saksbehandling.configureRefusjonskravVurderingApiV1
import no.nav.ekspertbistand.saksbehandling.configureSaksbehandlerApiV1
import no.nav.ekspertbistand.saksbehandling.configureSaksnotatApiV1
import no.nav.ekspertbistand.saksbehandling.configureSaksbehandlingSakApiV1
import no.nav.ekspertbistand.saksbehandling.configureAndreTiltakApiV1
import no.nav.ekspertbistand.saksbehandling.configureVilkarsvurderingApiV1
import no.nav.ekspertbistand.soknad.AaregPdlDeltakerOppslag
import no.nav.ekspertbistand.soknad.DeltakerOppslag
import no.nav.ekspertbistand.soknad.configureSoknadApiV1
import no.nav.ekspertbistand.soknad.subjectToken
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.sokos.KontoregisterClient
import no.nav.ekspertbistand.statistikk.AdressebeskyttelseOppslag
import no.nav.ekspertbistand.statistikk.BigQuerySaksbehandlingsstatistikk
import no.nav.ekspertbistand.statistikk.PdlAdressebeskyttelseOppslag
import no.nav.ekspertbistand.statistikk.SaksbehandlingsstatistikkSkriver
import no.nav.ekspertbistand.sokos.configureKontoregisterApiV1
import no.nav.ekspertbistand.statistikk.AdressebeskyttedeBehandlinger
import no.nav.ekspertbistand.statistikk.configureAdressebeskyttelseskontroll
import no.nav.ekspertbistand.tilsagndata.configureTilsagnDataApiV1
import no.nav.ekspertbistand.tiltakshistorikk.TiltakshistorikkClient
import no.nav.ekspertbistand.vedlegg.configureVedleggApiV1
import no.nav.ekspertbistand.vedlegg.erForStorMultipartDel
import no.nav.ekspertbistand.vedtaksbrev.configureVedtaksbrevApiV1
import no.nav.ekspertbistand.soknad.configureAvsluttUtenVedtakArbeidsgiverApiV1
import org.jetbrains.exposed.v1.jdbc.Database
import org.slf4j.event.Level
import java.io.IOException
import java.util.*
import kotlin.time.ExperimentalTime


const val altinn3Ressursid = "nav_tiltak_ekspertbistand"


@OptIn(ExperimentalTime::class)
fun main() {
    val dbConfig = DbConfig.nais()

    ktorServer {
        dependencies {
            provide<Database> {
                dbConfig.flywayAction {
                    migrate()
                }
                dbConfig.jdbcDatabase
            }
            provide<AuthConfig> { AuthConfig.nais }
            provide<HttpClient> { defaultHttpClient() }

            provide<TokenXTokenIntrospector>(TokenXAuthClient::class)
            provide<TokenXTokenExchanger>(TokenXAuthClient::class)
            provide<AzureAdTokenProvider>(AzureAdAuthClient::class)
            provide<AzureAdTokenIntrospector>(AzureAdAuthClient::class)
            provide<AzureAdTokenExchanger>(AzureAdAuthClient::class)

            provide(AltinnTilgangerClient::class)
            provide { ClamAvClient(defaultHttpClient = resolve(), endpoint = ClamAvClient.endpointUrl) }
            provide<PdfKonverterer>(GotenbergClient::class)
            provide<DokumentService> { DokumentService(resolve()) }
            provide(DokArkivClient::class)
            provide(DokDistClient::class)
            provide(EregClient::class)
            provide(EregService::class)
            provide(NorgKlient::class)
            provide(BehandlendeEnhetService::class)
            provide(BehandlendeEnhetUtleder::class)
            provide<KommunenavnCache> { KommunenavnCache(resolve()) }
            provide(PdlApiKlient::class)
            provide(ProdusentApiKlient::class)
            provide(ArenaClient::class)
            provide(AaregClient::class)
            provide(TiltakshistorikkClient::class)
            provide<DeltakerOppslag> { AaregPdlDeltakerOppslag(resolve(), resolve()) }
            provide(EntraProxyClient::class)
            provide<EntraBerikelseCache> { EntraBerikelseCache(resolve()) }
            provide(TilgangsmaskinClient::class)
            provide<ArcSightAuditClient> { ArcSightAuditClient() }
            provide(FagsakIdService::class)
            val statistikk by lazy { BigQuerySaksbehandlingsstatistikk.fraNaisMiljo() }
            provide<SaksbehandlingsstatistikkSkriver> { statistikk }
            provide<AdressebeskyttedeBehandlinger> { statistikk }
            provide<AdressebeskyttelseOppslag> { PdlAdressebeskyttelseOppslag(resolve()) }
            provide<GraderingOppslag> { PdlGraderingOppslag(resolve()) }
            provide<SkjermingOppslag> { SkjermedePersonerPipKlient(resolve(), resolve()) }
            basedOnEnv(
                dev = { provide(KontoregisterClient::class) },
                other = {},
            )
        }

        // configure standard server stuff
        configureServer()

        // configure authentication of clients
        configureAuthentication()

        // configure application modules and endpoints
        configureSoknadApiV1()
        // Sluttrapport, refusjonskrav og vedtak til arbeidsgiver er ikke åpnet i prod ennå.
        basedOnEnvSuspending(
            prod = {},
            other = {
                configureVedleggApiV1()
                configureVedtaksbrevApiV1()
                configureAvsluttUtenVedtakArbeidsgiverApiV1()
                configureRefusjonApiV1()
                configureRefusjonsvedtakArbeidsgiverApiV1()
                configureRefusjonsforhandsvarselApiV1()
            },
        )
        configureOrganisasjonerApiV1()
        configureTilsagnDataApiV1()
        configureEregApiV1()
        // Saksrutene for saksbehandling er ikke åpnet i prod ennå.
        basedOnEnvSuspending(
            prod = {},
            other = {
                configureSaksbehandlerApiV1()
                configureSaksbehandlingSakApiV1()
                configureAndreTiltakApiV1()
                configureSakDokumentApiV1()
                configureVilkarsvurderingApiV1()
                configureForelopigVedtakApiV1()
                configureSluttrapportVurderingApiV1()
                configureRefusjonskravVurderingApiV1()
                configureRefusjonBeslutterApiV1()
                configureSaksnotatApiV1()
                configureBeslutterApiV1()
                configureAvsluttUtenVedtakApiV1()
                configureSaksfilterApiV1()
                configureKontoregisterApiV1()
            },
        )
        // event manager and event handlers
        configureEventHandlers()

        configureProjectionBuilders()
        configureAdressebeskyttelseskontroll()

        configureAppMetrics()

        startKafkaConsumers(coroutineContext)

        // OeBS-integrasjonen testes manuelt i dev før den åpnes i prod, se specifications/test_oebs_integrasjon_dev.md.
        basedOnEnvSuspending(
            dev = { startOebsProsessering(coroutineContext) },
            other = {},
        )

        // Tiltakshistorikken åpnes i prod når Valp leser topicet, se specifications/tiltakshistorikk_deltakelser.md.
        basedOnEnvSuspending(
            dev = { startTiltakshistorikk(coroutineContext) },
            other = {},
        )

        // Domenelogikk, ikke integrasjon: kjører i alle miljøer. Se specifications/tiltaksgjennomforing_avsluttet.md.
        startTiltaksgjennomforingAvsluttetJobb(coroutineContext)

        // internal endpoints and lifecycle hooks
        configureInternal()
        registerShutdownListener()
    }
}
// ... existing code ...


fun ktorServer(
    initialConfig: suspend Application.() -> Unit,
) = embeddedServer(
    CIO,
    // Ktor avbryter modul-lasting etter 10 s som standard. Database-provideren (Hikari + Flyway) bruker
    // alene ~10 s i dev-gcp (db-f1-micro), så oppstarten krasjet og poden ble restartet i loop.
    environment = applicationEnvironment {
        config = MapApplicationConfig("ktor.application.startupTimeoutMillis" to "60000")
    },
    configure = {
        connector {
            port = 8080
            host = "0.0.0.0"
        }
        shutdownGracePeriod = 20_000
        shutdownTimeout = 30_000
    }
) {
    initialConfig()
}.start(wait = true)

suspend fun Application.configureOrganisasjonerApiV1() {
    val altinnTilgangerClient = dependencies.resolve<AltinnTilgangerClient>()
    routing {
        authenticate(TOKENX_PROVIDER) {
            with(altinnTilgangerClient) {
                get("api/organisasjoner/v1") {
                    call.respond(hentTilganger(subjectToken))
                }
            }
        }
    }
}

fun Application.configureServer() {
    val log = logger()

    install(Compression) {
        gzip {
            priority = 1.0
        }
        deflate {
            priority = 10.0
            minimumSize(1024) // condition
        }
    }

    install(StatusPages) {
        exception<Throwable> { call, cause ->
            when (cause) {
                is ClosedWriteChannelException -> {
                    log.warn("Client closed connection before response was sent", cause)
                    // no response, channel already closed
                }

                is IOException if cause.erForStorMultipartDel() -> {
                    log.warn("Avviste multipart-opplasting med for stor del")
                    call.respond(HttpStatusCode.PayloadTooLarge, "Filen overskrider maks 10 MB")
                }

                is UgyldigInputException -> {
                    log.warn("Avviste ugyldig input i felt '{}': {}", cause.feltsti, cause.aarsak)
                    call.respond(
                        HttpStatusCode.BadRequest,
                        mapOf(
                            "kode" to UGYLDIG_INPUT,
                            "message" to "Ugyldig verdi i felt '${cause.feltsti}': ${cause.aarsak}",
                            "felt" to cause.feltsti,
                        ),
                    )
                }

                is EntraProxyUtilgjengeligException -> {
                    // Logget i AZURE_AD_PROVIDER, med ident bare i teamLog.
                    call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        mapOf("message" to "tilgangskontroll er ikke tilgjengelig"),
                    )
                }

                else -> {
                    log.error("Unexpected exception at ktor-toplevel: {}", cause.javaClass.canonicalName, cause)
                    call.response.status(HttpStatusCode.InternalServerError)
                }
            }
        }
    }

    install(CallLogging) {
        level = Level.INFO
        filter { call -> !call.request.path().startsWith("/internal/") }
        disableDefaultColors()

        mdc("method") { call ->
            call.request.httpMethod.value
        }
        mdc("host") { call ->
            call.request.header("host")
        }
        mdc("path") { call ->
            call.request.path()
        }
        mdc("clientId") { call ->
            call.principal<TokenXPrincipal>()?.clientId
        }

        callIdMdc("x_correlation_id")
    }

    install(CallId) {
        retrieveFromHeader(HttpHeaders.XCorrelationId)

        generate {
            UUID.randomUUID().toString()
        }

        replyToHeader(HttpHeaders.XCorrelationId)
    }

    install(MicrometerMetrics) {
        registry = Metrics.meterRegistry
        distributionStatisticConfig = DistributionStatisticConfig.Builder()
            .percentilesHistogram(true)
            .build()
        meterBinders = listOf(
            ClassLoaderMetrics(),
            JvmMemoryMetrics(),
            JvmGcMetrics(),
            ProcessorMetrics(),
            JvmThreadMetrics(),
            FileDescriptorMetrics(),
            LogbackMetrics()
        )
    }

    install(ContentNegotiation) {
        json()
    }
}
