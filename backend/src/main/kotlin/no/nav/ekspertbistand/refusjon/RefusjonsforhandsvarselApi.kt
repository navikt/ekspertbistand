package no.nav.ekspertbistand.refusjon

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.request.receive
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.altinn.AltinnTilgangerClient
import no.nav.ekspertbistand.audit.ArcSightAuditClient
import no.nav.ekspertbistand.clamav.ClamAvClient
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.dokument.svarMedPdf
import no.nav.ekspertbistand.dokument.utenMellomlagring
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.domain.*
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.infrastruktur.*
import no.nav.ekspertbistand.saksbehandling.*
import no.nav.ekspertbistand.soknad.findSoknadById
import no.nav.ekspertbistand.soknad.subjectToken
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.vedlegg.*
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.*
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@Serializable
data class RefusjonsforhandsvarselRequest(val begrunnelseArbeidsgiver: String)

fun validerForhandsvarselTekst(tekst: String): String = tekst.trim().also {
    if (it.isEmpty() || it.length > 4000) {
        throw UgyldigInputException("tekst", "må inneholde mellom 1 og 4000 tegn")
    }
}

private suspend fun ApplicationCall.uuidParameter(navn: String): UUID? {
    val id = parameters[navn]?.let {
        try { UUID.fromString(it) } catch (_: IllegalArgumentException) { null }
    }
    if (id == null) respond(HttpStatusCode.BadRequest, mapOf("message" to "Ugyldig $navn"))
    return id
}

private suspend fun ApplicationCall.svarKonflikt() = respond(
    HttpStatusCode.Conflict,
    mapOf("kode" to "FORHANDSVARSEL_ENDRET", "message" to "Kravet eller svarmuligheten er endret. Hent siden på nytt."),
)

@OptIn(ExperimentalTime::class)
suspend fun Application.configureRefusjonsforhandsvarselApiV1() {
    val database = dependencies.resolve<Database>()
    val dokumentService = dependencies.resolve<DokumentService>()
    val tilgangsmaskin = dependencies.resolve<TilgangsmaskinClient>()
    val audit = dependencies.resolve<ArcSightAuditClient>()
    val altinn = dependencies.resolve<AltinnTilgangerClient>()
    val clamav = dependencies.resolve<ClamAvClient>()
    val log = logger()

    suspend fun ApplicationCall.staffSak(skrive: Boolean): SakTilgangsgrunnlag? {
        utenMellomlagring()
        val principal = if (skrive) principalMedRolle(Role.SAKSBEHANDLER)
            else principalMedRolle(Role.SAKSBEHANDLER, Role.BESLUTTER)
        if (principal == null) return null
        val sakId = sakIdParameter() ?: return null
        val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
        if (sak == null) {
            respond(HttpStatusCode.NotFound, mapOf("message" to "Fant ikke sak"))
            return null
        }
        if (!sjekkTilgangTilEnhet(principal, sak)) {
            audit.loggOppslag(principal.navIdent, sak.ansattFnr, false, "Avvist oppslag av forhåndsvarsel om refusjonskrav")
            return null
        }
        if (!sjekkTilgangsmaskin(principal, sak, tilgangsmaskin)) {
            if (response.status() == HttpStatusCode.Forbidden) {
                audit.loggOppslag(principal.navIdent, sak.ansattFnr, false, "Avvist oppslag av forhåndsvarsel om refusjonskrav")
            }
            return null
        }
        if (skrive && !sjekkErSaksbehandlerPåSak(principal, sak)) return null
        audit.loggOppslag(principal.navIdent, sak.ansattFnr, true, "Oppslag av forhåndsvarsel om refusjonskrav")
        return sak
    }

    suspend fun RoutingContext.arbeidsgiverSak(): SakTilgangsgrunnlag? {
        call.utenMellomlagring()
        val id = call.uuidParameter("id") ?: return null
        val soknad = transaction(database) { findSoknadById(id) }
        if (soknad == null) {
            call.respond(HttpStatusCode.NotFound, mapOf("message" to "Fant ikke søknad"))
            return null
        }
        if (!altinn.hentTilganger(subjectToken).harTilgang(soknad.virksomhet.virksomhetsnummer)) {
            call.respond(HttpStatusCode.Forbidden, mapOf("message" to "Ingen tilgang til virksomheten"))
            return null
        }
        val sak = transaction(database) {
            SakTable.select(SakTable.sakId).where { SakTable.soknadId eq id }.singleOrNull()
                ?.get(SakTable.sakId)?.let { hentSakTilgangsgrunnlag(it) }
        }
        if (sak == null) call.respond(HttpStatusCode.NotFound, mapOf("message" to "Fant ikke sak"))
        return sak
    }

    fun byggBrev(sak: SakTilgangsgrunnlag, kravId: UUID, tekst: String, principal: AzureAdPrincipal):
        RefusjonsforhandsvarselDomain? = transaction(database) {
        val krav = hentRefusjonskravBeslutning(sak.sakId, kravId) ?: return@transaction null
        val soknad = findSoknadById(sak.soknadId, filterForArbeidsgiver = false) ?: return@transaction null
        val dato = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Oslo")).date
        RefusjonsforhandsvarselDomain(
            brev = RefusjonsforhandsvarselDomain.Brev(
                dato = dato.somBrevdato(),
                deltaker = RefusjonsforhandsvarselDomain.Deltaker(soknad.ansatt.navn),
                arbeidsgiver = RefusjonsforhandsvarselDomain.Arbeidsgiver(
                    soknad.virksomhet.virksomhetsnavn, soknad.virksomhet.virksomhetsnummer,
                ),
                soknadssum = (krav.belopOre / 100).toInt().somBelop(),
                innvilgetBelop = null,
                tiltaksperiode = null,
                refusjonsfrist = null,
                begrunnelse = tekst,
                navEnhet = principal.enhetsnavn(sak.behandlendeEnhet),
                saksbehandler = principal.navn,
            ),
            kravDato = RefusjonskravTable.select(RefusjonskravTable.opprettet)
                .where { RefusjonskravTable.id eq kravId }.single()[RefusjonskravTable.opprettet]
                .toLocalDateTime(TimeZone.of("Europe/Oslo")).date.somBrevdato(),
            svarfrist = "", svarfristDato = dato, malversjon = 1,
        ).medSendetidspunkt(Clock.System.now())
    }

    suspend fun ApplicationCall.hentInnhold(sak: SakTilgangsgrunnlag, kravId: UUID, vedlegg: Boolean) {
        val innhold = transaction(database) {
            if (hentRefusjonskravBeslutning(sak.sakId, kravId) == null) return@transaction null
            val varsel = hentForhandsvarselRad(kravId) ?: return@transaction null
            if (vedlegg) {
                val svar = hentForhandsvarselSvar(varsel[RefusjonsforhandsvarselTable.id]) ?: return@transaction null
                val id = parameters["vedleggId"]?.let {
                    try { UUID.fromString(it) } catch (_: IllegalArgumentException) { null }
                } ?: return@transaction null
                VedleggTable.selectAll().where {
                    (VedleggTable.id eq id) and
                        (VedleggTable.forhandsvarselSvarId eq svar[RefusjonsforhandsvarselSvarTable.id]) and
                        (VedleggTable.type eq VedleggType.FORHANDSVARSEL_SVAR.name)
                }.singleOrNull()?.let { it[VedleggTable.filnavn] to it[VedleggTable.innhold] }
            } else varsel[RefusjonsforhandsvarselTable.pdf]?.let { "forhandsvarsel.pdf" to it }
        }
        if (innhold == null) {
            respond(HttpStatusCode.NotFound, mapOf("message" to "Fant ikke dokument"))
        } else {
            svarMedPdf(innhold.first, innhold.second, inline = true)
        }
    }

    routing {
        authenticate(AZURE_AD_PROVIDER) {
            route("/api/saksbehandling/v1/saker/{sakId}/refusjon/{refusjonskravId}/forhandsvarsel") {
                get {
                    val sak = call.staffSak(false) ?: return@get
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@get
                    val dto = transaction(database) { hentRefusjonsforhandsvarselDto(sak.sakId, kravId) }
                    if (dto == null) call.respond(HttpStatusCode.NotFound) else call.respond(dto)
                }
                get("/brev") {
                    val sak = call.staffSak(false) ?: return@get
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@get
                    call.hentInnhold(sak, kravId, false)
                }
                get("/svar/vedlegg/{vedleggId}") {
                    val sak = call.staffSak(false) ?: return@get
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@get
                    call.hentInnhold(sak, kravId, true)
                }
                post("/forhandsvisning") {
                    val sak = call.staffSak(true) ?: return@post
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@post
                    val request = call.receive<RefusjonsforhandsvarselRequest>()
                    val tekst = validerForhandsvarselTekst(request.begrunnelseArbeidsgiver)
                    val principal = checkNotNull(call.principalMedRolle(Role.SAKSBEHANDLER))
                    if (!transaction(database) { kanBestilleForhandsvarsel(sak.sakId, kravId, principal.navIdent) }) {
                        return@post call.svarKonflikt()
                    }
                    val brev = byggBrev(sak, kravId, tekst, principal) ?: return@post call.svarKonflikt()
                    val pdf = try {
                        dokumentService.genererRefusjonsforhandsvarselPdf(brev)
                    } catch (e: Exception) {
                        e.rethrowIfCancellation()
                        log.error("Forhåndsvisning av forhåndsvarsel feilet for sakId={}", sak.sakId)
                        return@post call.respond(HttpStatusCode.ServiceUnavailable,
                            mapOf("message" to "Kunne ikke lage forhåndsvisningen. Prøv igjen."))
                    }
                    call.svarMedPdf("forhandsvarsel.pdf", pdf, inline = true)
                }
                post {
                    val sak = call.staffSak(true) ?: return@post
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@post
                    val tekst = validerForhandsvarselTekst(call.receive<RefusjonsforhandsvarselRequest>().begrunnelseArbeidsgiver)
                    val principal = checkNotNull(call.principalMedRolle(Role.SAKSBEHANDLER))
                    val brev = byggBrev(sak, kravId, tekst, principal) ?: return@post call.svarKonflikt()
                    val bestilt = transaction(database) {
                        bestillRefusjonsforhandsvarsel(
                            sak.sakId, kravId, principal.navIdent, principal.navn, brev, Clock.System.now(),
                        )
                    }
                    if (bestilt) call.respond(HttpStatusCode.Accepted) else call.svarKonflikt()
                }
            }
        }
        authenticate(TOKENX_PROVIDER) {
            route("/api/soknad/v1/{id}/refusjon/{refusjonskravId}/forhandsvarsel") {
                get {
                    val sak = arbeidsgiverSak() ?: return@get
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@get
                    val dto = transaction(database) { hentRefusjonsforhandsvarselDto(sak.sakId, kravId) }
                    if (dto == null) call.respond(HttpStatusCode.NotFound) else call.respond(dto.tilArbeidsgiver())
                }
                get("/brev") {
                    val sak = arbeidsgiverSak() ?: return@get
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@get
                    call.hentInnhold(sak, kravId, false)
                }
                get("/svar/vedlegg/{vedleggId}") {
                    val sak = arbeidsgiverSak() ?: return@get
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@get
                    call.hentInnhold(sak, kravId, true)
                }
                post("/svar") {
                    val sak = arbeidsgiverSak() ?: return@post
                    val kravId = call.uuidParameter("refusjonskravId") ?: return@post
                    if (transaction(database) { hentRefusjonsforhandsvarselDto(sak.sakId, kravId)?.kanSvare } != true) {
                        return@post call.svarKonflikt()
                    }
                    val opplasting = call.lesOpplasting(5, 10 * 1024 * 1024, setOf("tekst"))
                    if (opplasting is Opplasting.ForStorFil) return@post call.respond(HttpStatusCode.PayloadTooLarge,
                        mapOf("message" to forStorFilMelding(opplasting.filnavn)))
                    if (opplasting is Opplasting.ForMangeFiler) return@post call.respond(HttpStatusCode.BadRequest,
                        mapOf("message" to "Du kan laste opp maks fem PDF-filer."))
                    check(opplasting is Opplasting.Ok)
                    val tekst = validerForhandsvarselTekst(opplasting.felter["tekst"] ?: "")
                    for (fil in opplasting.filer) {
                        if (!erGyldigPdf(fil.innhold)) return@post call.respond(HttpStatusCode.BadRequest,
                            mapOf("message" to "Vedlegg må være gyldige PDF-filer"))
                        val resultat = try {
                            clamav.scan(fil.filnavn, fil.innhold)
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            log.error("Virusskanning av svarvedlegg utilgjengelig for sakId={}", sak.sakId)
                            return@post call.respond(HttpStatusCode.ServiceUnavailable,
                                mapOf("message" to "Kunne ikke virusskanne vedleggene. Prøv igjen senere."))
                        }
                        if (resultat.status == ClamAvClient.ScanStatus.FOUND) {
                            return@post call.respond(HttpStatusCode.UnprocessableEntity,
                                mapOf("message" to "Vi fant virus i et vedlegg. Fjern filen og prøv igjen."))
                        }
                        if (resultat.status != ClamAvClient.ScanStatus.OK) {
                            return@post call.respond(HttpStatusCode.ServiceUnavailable,
                                mapOf("message" to "Virusskanning feilet. Prøv igjen."))
                        }
                    }
                    val svarId = transaction(database) {
                        lagreForhandsvarselSvar(sak.sakId, sak.soknadId, kravId, tekst,
                            opplasting.filer.map { RefusjonsfilInput(it.filnavn, it.innhold) }, Clock.System.now())
                    }
                    if (svarId == null) call.svarKonflikt()
                    else call.respond(HttpStatusCode.Created, mapOf("id" to svarId.toString()))
                }
            }
        }
    }
}
