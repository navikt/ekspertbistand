package no.nav.ekspertbistand.pdl

import com.expediagroup.graphql.client.serialization.types.KotlinxGraphQLError
import com.expediagroup.graphql.client.serialization.types.KotlinxGraphQLResponse
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.di.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.Json.Default.parseToJsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.pdl.graphql.generated.HentGeografiskTilknytning
import no.nav.ekspertbistand.pdl.graphql.generated.HentIdenter
import no.nav.ekspertbistand.pdl.graphql.generated.hentidenter.IdentInformasjon
import no.nav.ekspertbistand.pdl.graphql.generated.hentidenter.Identliste
import no.nav.ekspertbistand.statistikk.PdlAdressebeskyttelseOppslag
import no.nav.ekspertbistand.pdl.graphql.generated.HentPerson
import no.nav.ekspertbistand.pdl.graphql.generated.HentPersonNavn
import no.nav.ekspertbistand.pdl.graphql.generated.hentpersonnavn.Navn
import no.nav.ekspertbistand.pdl.graphql.generated.hentpersonnavn.Person as NavnPerson
import no.nav.ekspertbistand.pdl.graphql.generated.enums.AdressebeskyttelseGradering
import no.nav.ekspertbistand.pdl.graphql.generated.enums.GtType
import no.nav.ekspertbistand.pdl.graphql.generated.hentgeografisktilknytning.GeografiskTilknytning
import no.nav.ekspertbistand.pdl.graphql.generated.hentperson.Adressebeskyttelse
import no.nav.ekspertbistand.pdl.graphql.generated.hentperson.Folkeregistermetadata
import no.nav.ekspertbistand.pdl.graphql.generated.hentperson.Person
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation as ServerContentNegotiation
import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse as SaksAdressebeskyttelse

class PdlApiKlientTest {

    @Test
    fun `HentAdressebeskyttelse fra PDL returnerer tom liste`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { Person(adressebeskyttelse = listOf()) },
            hentGeografiskTilknytning = { GeografiskTilknytning() }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val person = pdlKlient.hentAdressebeskyttelse("42").getOrThrow()
        assertTrue { person.adressebeskyttelse.isEmpty() }
    }

    @Test
    fun `HentAdressebeskyttelse fra PDL returnerer Kode 7`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = {
                Person(
                    adressebeskyttelse = listOf(
                        Adressebeskyttelse(
                            gradering = AdressebeskyttelseGradering.FORTROLIG,
                            folkeregistermetadata = Folkeregistermetadata(
                                gyldighetstidspunkt = "01.01.2020",
                                opphoerstidspunkt = "01.01.2030"
                            )
                        )
                    )
                )
            },
            hentGeografiskTilknytning = { GeografiskTilknytning() }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val person = pdlKlient.hentAdressebeskyttelse("42").getOrThrow()
        assertEquals(person.adressebeskyttelse.size, 1)
        assertEquals(AdressebeskyttelseGradering.FORTROLIG, person.adressebeskyttelse.first().gradering)
    }

    @Test
    fun `HentGeografiskTilknytning fra PDL returnerer korrekt`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { Person(adressebeskyttelse = listOf()) },
            hentGeografiskTilknytning = {
                GeografiskTilknytning(
                    gtType = GtType.KOMMUNE,
                    gtLand = "Norge",
                    gtKommune = "Oslo",
                    gtBydel = "Sagene"
                )
            },
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val tilknytning = pdlKlient.hentGeografiskTilknytning("42").getOrThrow()
        assertTrue { tilknytning.gtLand == "Norge" }
        assertTrue { tilknytning.gtKommune == "Oslo" }
        assertTrue { tilknytning.gtBydel == "Sagene" }
        assertTrue { tilknytning.gtType == GtType.KOMMUNE }
    }

    @Test
    fun `Kall mot PDL returnerer not_found`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "not_found" }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val result = pdlKlient.hentGeografiskTilknytning("42")
        assertTrue(result.isFailure)

        result.getOrElse {
            assertIs<NotFound>(it)
        }
    }

    @Test
    fun `Kall mot PDL returnerer unauthenticated`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "unauthenticated" }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val result = pdlKlient.hentGeografiskTilknytning("42")
        assertTrue(result.isFailure)

        result.getOrElse {
            assertIs<Unauthenticated>(it)
        }
    }

    @Test
    fun `Kall mot PDL returnerer unauthorized`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "unauthorized" }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val result = pdlKlient.hentGeografiskTilknytning("42")
        assertTrue(result.isFailure)

        result.getOrElse {
            assertIs<Unauthorized>(it)
        }
    }

    @Test
    fun `Kall mot PDL returnerer bad_request`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "bad_request" }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val result = pdlKlient.hentGeografiskTilknytning("42")
        assertTrue(result.isFailure)

        result.getOrElse {
            assertIs<BadRequest>(it)
        }
    }

    @Test
    fun `Kall mot PDL returnerer server_error`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "server_error" }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val result = pdlKlient.hentGeografiskTilknytning("42")
        assertTrue(result.isFailure)

        result.getOrElse {
            assertIs<ServerError>(it)
        }
    }

    @Test
    fun `Kall mot PDL returnerer noe vi ikke klarer å håndtere`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "feilkode som ikke finnes" }
        )
        startApplication()

        val pdlKlient = PdlApiKlient(
            azureAdTokenProvider = application.dependencies.resolve(),
            defaultHttpClient = client
        )

        val result = pdlKlient.hentGeografiskTilknytning("42")
        assertTrue(result.isFailure)

        result.getOrElse {
            assertIs<UnknownError>(it)
        }
    }

    @Test
    fun `hentFolkeregisteridenter gir gjeldende og historiske identer`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            hentIdenter = { Identliste(listOf(IdentInformasjon("01010112345"), IdentInformasjon("41010112345"))) },
        )
        startApplication()
        val pdlKlient = PdlApiKlient(application.dependencies.resolve(), client)

        assertEquals(listOf("01010112345", "41010112345"), pdlKlient.hentFolkeregisteridenter("01010112345").getOrThrow())
    }

    @Test
    fun `hentFolkeregisteridenter feiler for ukjent person og tom identliste`() = testApplication {
        var feilkode: String? = null
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { feilkode },
            hentIdenter = { if (feilkode == null) Identliste(emptyList()) else null },
        )
        startApplication()
        val pdlKlient = PdlApiKlient(application.dependencies.resolve(), client)

        assertIs<NotFound>(pdlKlient.hentFolkeregisteridenter("42").exceptionOrNull())

        feilkode = "server_error"
        assertIs<ServerError>(pdlKlient.hentFolkeregisteridenter("42").exceptionOrNull())
    }

    @Test
    fun `hentNavn setter sammen fornavn, mellomnavn og etternavn`() = testApplication {
        var navn = listOf(Navn(fornavn = "Mona", mellomnavn = "Lisa", etternavn = "Moonlight"))
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            hentPersonNavn = { NavnPerson(navn = navn) },
        )
        startApplication()
        val pdlKlient = PdlApiKlient(application.dependencies.resolve(), client)

        assertEquals("Mona Lisa Moonlight", pdlKlient.hentNavn("42").getOrThrow())

        navn = listOf(Navn(fornavn = "Mona", mellomnavn = null, etternavn = "Moonlight"))
        assertEquals("Mona Moonlight", pdlKlient.hentNavn("42").getOrThrow())

        navn = listOf(Navn(fornavn = "Mona", mellomnavn = " ", etternavn = "Moonlight"))
        assertEquals("Mona Moonlight", pdlKlient.hentNavn("42").getOrThrow())
    }

    @Test
    fun `hentNavn gir NotFound for tom navneliste og ukjent person`() = testApplication {
        var feilkode: String? = null
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { feilkode },
            hentPersonNavn = { if (feilkode == null) NavnPerson(navn = emptyList()) else null },
        )
        startApplication()
        val pdlKlient = PdlApiKlient(application.dependencies.resolve(), client)

        assertIs<NotFound>(pdlKlient.hentNavn("42").exceptionOrNull())

        feilkode = "not_found"
        assertIs<NotFound>(pdlKlient.hentNavn("42").exceptionOrNull())
    }

    @Test
    fun `hentNavn gir ServerError ved serverfeil`() = testApplication {
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = { null },
            hentGeografiskTilknytning = { null },
            errorCode = { "server_error" },
        )
        startApplication()
        val pdlKlient = PdlApiKlient(application.dependencies.resolve(), client)

        assertIs<ServerError>(pdlKlient.hentNavn("42").exceptionOrNull())
    }

    @Test
    fun `graderingoppslag gir strengeste gradering og null for ugradert og ukjent person`() = testApplication {
        val gradering = mutableListOf<AdressebeskyttelseGradering>()
        var feilkode: String? = null
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = {
                if (feilkode != null) null
                else Person(adressebeskyttelse = gradering.map { Adressebeskyttelse(gradering = it, folkeregistermetadata = null) })
            },
            hentGeografiskTilknytning = { null },
            errorCode = { feilkode },
        )
        startApplication()
        val oppslag = PdlGraderingOppslag(PdlApiKlient(application.dependencies.resolve(), client))

        mapOf(
            listOf(AdressebeskyttelseGradering.FORTROLIG) to SaksAdressebeskyttelse.FORTROLIG,
            listOf(AdressebeskyttelseGradering.STRENGT_FORTROLIG) to SaksAdressebeskyttelse.STRENGT_FORTROLIG,
            listOf(AdressebeskyttelseGradering.STRENGT_FORTROLIG_UTLAND) to SaksAdressebeskyttelse.STRENGT_FORTROLIG,
            listOf(AdressebeskyttelseGradering.FORTROLIG, AdressebeskyttelseGradering.STRENGT_FORTROLIG_UTLAND) to
                    SaksAdressebeskyttelse.STRENGT_FORTROLIG,
            listOf(AdressebeskyttelseGradering.UGRADERT) to null,
            emptyList<AdressebeskyttelseGradering>() to null,
        ).forEach { (graderinger, forventet) ->
            gradering.clear()
            gradering += graderinger
            assertEquals(forventet, oppslag.hentAdressebeskyttelse("42"), "$graderinger")
        }

        feilkode = "not_found"
        assertNull(oppslag.hentAdressebeskyttelse("42"))

        feilkode = "server_error"
        assertFailsWith<ServerError> { oppslag.hentAdressebeskyttelse("42") }
    }
}


private fun ApplicationTestBuilder.setupTestApplication() {
    application {
        dependencies {
            provide<AzureAdTokenProvider> {
                mockAzureAdTokenProvider
            }
        }
    }

    @Test
    fun `adressebeskyttelseoppslag gir adressebeskyttelse for alle graderinger unntatt UGRADERT`() = testApplication {
        val gradering = mutableListOf<AdressebeskyttelseGradering>()
        setupTestApplication()
        setPdlApiRespons(
            hentPerson = {
                Person(adressebeskyttelse = gradering.map { Adressebeskyttelse(gradering = it, folkeregistermetadata = null) })
            },
            hentGeografiskTilknytning = { null },
        )
        startApplication()
        val oppslag = PdlAdressebeskyttelseOppslag(PdlApiKlient(application.dependencies.resolve(), client))

        mapOf(
            listOf(AdressebeskyttelseGradering.STRENGT_FORTROLIG) to true,
            listOf(AdressebeskyttelseGradering.UGRADERT, AdressebeskyttelseGradering.STRENGT_FORTROLIG_UTLAND) to true,
            listOf(AdressebeskyttelseGradering.FORTROLIG) to true,
            listOf(AdressebeskyttelseGradering.UGRADERT) to false,
            emptyList<AdressebeskyttelseGradering>() to false,
        ).forEach { (graderinger, forventet) ->
            gradering.clear()
            gradering += graderinger
            assertEquals(forventet, oppslag.harAdressebeskyttelse("42"), "$graderinger")
        }
    }

    @Test
    fun `adressebeskyttelseoppslag behandler ukjent person som ugradert og kaster ved andre feil`() = testApplication {
        var feilkode = "not_found"
        setupTestApplication()
        setPdlApiRespons(hentPerson = { null }, hentGeografiskTilknytning = { null }, errorCode = { feilkode })
        startApplication()
        val oppslag = PdlAdressebeskyttelseOppslag(PdlApiKlient(application.dependencies.resolve(), client))

        assertFalse(oppslag.harAdressebeskyttelse("42"))

        feilkode = "server_error"
        assertFailsWith<ServerError> { oppslag.harAdressebeskyttelse("42") }
    }
}

private fun ApplicationTestBuilder.setPdlApiRespons(
    hentPerson: () -> Person?,
    hentGeografiskTilknytning: () -> GeografiskTilknytning?,
    errorCode: () -> String? = { null },
    hentPersonNavn: () -> NavnPerson? = { null },
    hentIdenter: () -> Identliste? = { null },
) {
    externalServices {
        hosts(PdlApiKlient.baseUrl) {
            install(ServerContentNegotiation) {
                json()
            }
            routing {
                post("/graphql") {
                    val json = parseToJsonElement(call.receiveText()) as JsonObject
                    when (val operation = json["operationName"]!!.jsonPrimitive.content) {
                        "HentPerson" -> {
                            call.respond(
                                KotlinxGraphQLResponse(
                                    HentPerson.Result(
                                        hentPerson.invoke()
                                    ),
                                    errors = listOf(
                                        KotlinxGraphQLError(
                                            message = "",
                                            extensions = mapOf("code" to errorCode())
                                        )
                                    )
                                )
                            )
                        }

                        "HentGeografiskTilknytning" -> {
                            call.respond(
                                KotlinxGraphQLResponse(
                                    HentGeografiskTilknytning.Result(
                                        hentGeografiskTilknytning.invoke()
                                    ),
                                    errors = listOf(
                                        KotlinxGraphQLError(
                                            message = "",
                                            extensions = mapOf("code" to errorCode())
                                        )
                                    )
                                )
                            )
                        }

                        "HentPersonNavn" -> {
                            call.respond(
                                KotlinxGraphQLResponse(
                                    HentPersonNavn.Result(
                                        hentPersonNavn.invoke()
                                    ),
                                    errors = listOf(
                                        KotlinxGraphQLError(
                                            message = "",
                                            extensions = mapOf("code" to errorCode())
                                        )
                                    )
                                )
                            )
                        }

                        "HentIdenter" -> {
                            call.respond(
                                KotlinxGraphQLResponse(
                                    HentIdenter.Result(
                                        hentIdenter.invoke()
                                    ),
                                    errors = listOf(
                                        KotlinxGraphQLError(
                                            message = "",
                                            extensions = mapOf("code" to errorCode())
                                        )
                                    )
                                )
                            )
                        }

                        else -> error("Ukjent query: $operation")
                    }
                }
            }
        }
    }
}

private val mockAzureAdTokenProvider = object : AzureAdTokenProvider {
    override suspend fun token(target: String, additionalParameters: Map<String, String>): TokenResponse {
        assertEquals(PdlApiKlient.targetAudience, target)
        return TokenResponse.Success("access_token", 3600)
    }
}
