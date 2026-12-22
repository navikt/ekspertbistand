package no.nav.ekspertbistand.saksbehandling

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.dokument.svarMedPdf
import no.nav.ekspertbistand.dokument.utenMellomlagring
import no.nav.ekspertbistand.infrastruktur.AZURE_AD_PROVIDER
import no.nav.ekspertbistand.infrastruktur.AzureAdPrincipal
import no.nav.ekspertbistand.infrastruktur.Metrics
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.infrastruktur.valider
import no.nav.ekspertbistand.refusjon.RefusjonDb
import no.nav.ekspertbistand.refusjon.RefusjonRetur
import no.nav.ekspertbistand.refusjon.RefusjonVedleggDto
import no.nav.ekspertbistand.refusjon.RefusjonskravBeslutning
import no.nav.ekspertbistand.refusjon.RefusjonskravStatuskode
import no.nav.ekspertbistand.refusjon.Refusjonsvedtak
import no.nav.ekspertbistand.refusjon.Refusjonsutfall
import no.nav.ekspertbistand.refusjon.ForelopigRefusjonsvurderingRequest
import no.nav.ekspertbistand.refusjon.ForberedtRefusjonsvurdering
import no.nav.ekspertbistand.refusjon.forberedForelopigRefusjonsvurdering
import no.nav.ekspertbistand.refusjon.hentRefusjonskravBeslutning
import no.nav.ekspertbistand.refusjon.hentRefusjonsvedtak
import no.nav.ekspertbistand.refusjon.hentSisteRefusjonRetur
import no.nav.ekspertbistand.refusjon.refusjonBeslutterTildelingHindring
import no.nav.ekspertbistand.soknad.DTO
import no.nav.ekspertbistand.soknad.findSoknadById
import no.nav.ekspertbistand.tilgangsmaskin.TilgangsmaskinClient
import no.nav.ekspertbistand.vedlegg.VedleggDb
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private val log = LoggerFactory.getLogger("SakDokumentApi")

/**
 * Metadata og PDF-er for nyeste innsending per sak. Begge roller kan lese saker på sine enheter,
 * også når de ikke er tildelt saken. Filinnhold leses først etter tilgangssjekkene.
 *
 * GET /api/saksbehandling/v1/saker/{sakId}/sluttrapport og /refusjon gir metadata (204 uten innsending).
 * GET /api/saksbehandling/v1/saker/{sakId}/sluttrapport/fil og
 *     /refusjon/vedlegg/{vedleggId} gir PDF (404 uten vedlegg).
 * Filrutene laster ned som standard. `?visning=forhandsvisning` viser PDF i nettleseren.
 *
 * Vedtaksbrev på foreløpig vedtak (`specifications/forelopig_vedtak_brev.md`):
 * POST …/forelopig-vedtak/forhandsvisning?mottaker=deltaker|arbeidsgiver lager brevet fra et
 *     foreløpig vedtak som ikke er sendt. Samme tilgangskrav som innsendingen. Lagrer ingenting.
 * GET  …/forelopig-vedtak/brev/{mottaker} lager brevet fra siste lagrede foreløpige vedtak, for
 *     saksbehandler og beslutter (404 uten vedtak).
 *
 * Brev om søknad trukket tilbake eller avvist (`specifications/soknad_trukket_og_avvist.md`):
 * POST …/avslutt-uten-vedtak/forhandsvisning?mottaker=deltaker|arbeidsgiver lager brevet fra tekstene som
 *     ikke er sendt. Samme tilgangskrav som `POST …/avslutt-uten-vedtak`. Lagrer ingenting.
 * GET  …/avslutt-uten-vedtak/brev/{mottaker} lager brevet fra `soknad_avsluttet_uten_vedtak`, for
 *     saksbehandler og beslutter (404 når saken ikke er avsluttet uten vedtak).
 *
 * Brev på foreløpig vurdering av refusjonskrav (`specifications/godkjenn_refusjonskrav.md`):
 * GET  …/refusjon/{refusjonskravId}/forelopig-vurdering/brev lager et utkast til brevet for nyeste krav.
 *     Et `KONTROLLERT` krav gir brevet slik det blir når saksbehandler godkjenner. Ellers brukes siste
 *     lagrede vurdering. 404 for andre statuser.
 *     Før godkjenning er brevet merket «Foreløpig vurdering». Etter godkjenning får det vedtaksdato.
 */
@OptIn(ExperimentalTime::class)
suspend fun Application.configureSakDokumentApiV1() {
    val database = dependencies.resolve<Database>()
    val tilgangsmaskinClient = dependencies.resolve<TilgangsmaskinClient>()
    val dokumentService = dependencies.resolve<DokumentService>()
    val vedleggDb = VedleggDb(database)
    val refusjonDb = RefusjonDb(database)

    suspend fun ApplicationCall.svarMedRefusjonsvurderingsbrev(
        data: RefusjonsvurderingsbrevData,
        sakId: UUID,
        inline: Boolean,
    ) {
        val pdf = try {
            dokumentService.genererRefusjonsvurderingsbrevPdf(data)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            log.warn("Kunne ikke lage brev på refusjonsvurdering for sakId={}: {}", sakId, e.javaClass.simpleName)
            respond(HttpStatusCode.ServiceUnavailable, mapOf("message" to "kunne ikke lage brev"))
            return
        }
        val filnavn = if (data.fattet) "vedtak-refusjon.pdf" else "forelopig-vurdering-refusjon.pdf"
        svarMedPdf(filnavn, pdf, inline)
        dokumentHentet("forelopig_refusjonsvurdering", if (inline) "forhandsvisning" else "nedlasting")
    }

    routing {
        authenticate(AZURE_AD_PROVIDER) {
            route("/api/saksbehandling/v1/saker/{sakId}") {
                get("/sluttrapport") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val metadata = vedleggDb.finnSluttrapportMetadataForSak(sak.sakId)
                        ?: return@get call.respond(HttpStatusCode.NoContent)

                    call.utenMellomlagring()
                    dokumentHentet("sluttrapport", "metadata")
                    call.respond(
                        SaksbehandlingSluttrapportDto(
                            sluttrapportId = metadata.sluttrapportId.toString(),
                            filnavn = metadata.filnavn,
                            opprettet = metadata.lastetOpp,
                            storrelse = metadata.storrelse,
                            status = metadata.status,
                            vurdertAvIdent = metadata.vurdertAvIdent,
                            vurdertAvNavn = metadata.vurdertAvNavn,
                            vurdertTidspunkt = metadata.vurdertTidspunkt,
                            begrunnelse = metadata.begrunnelse,
                        )
                    )
                }

                get("/sluttrapport/fil") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val inline = call.inlineVisning() ?: return@get
                    val fil = vedleggDb.hentNyesteSluttrapportForSak(sak.sakId)
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sluttrapport"))

                    call.svarMedPdf(fil.filnavn, fil.innhold, inline)
                    dokumentHentet("sluttrapport", if (inline) "forhandsvisning" else "nedlasting")
                }

                get("/refusjon") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val principal = call.principal<AzureAdPrincipal>() ?: return@get
                    val status = refusjonDb.finnRefusjonskravStatusForSak(sak.sakId)
                        ?: return@get call.respond(HttpStatusCode.NoContent)
                    val (krav, sisteRetur, vedtak, innvilgetBelopKroner) = transaction(database) {
                        RefusjonsbeslutningVisning(
                            krav = hentRefusjonskravBeslutning(sak.sakId, status.refusjonskravId),
                            sisteRetur = hentSisteRefusjonRetur(status.refusjonskravId),
                            vedtak = hentRefusjonsvedtak(status.refusjonskravId),
                            innvilgetBelopKroner = hentInnvilgetBelopKroner(sak.sakId),
                        )
                    }

                    call.utenMellomlagring()
                    dokumentHentet("refusjon", "metadata")
                    call.respond(
                        SaksbehandlingRefusjonDto(
                            refusjonskravId = status.refusjonskravId.toString(),
                            status = status.status,
                            arsaker = status.arsaker,
                            begrunnelse = status.begrunnelse,
                            vurdertAvIdent = status.vurdertAvIdent,
                            vurdertAvNavn = status.vurdertAvNavn,
                            vurdertTidspunkt = status.vurdertTidspunkt,
                            belopKroner = status.belopKroner,
                            opprettet = status.opprettet,
                            kontonummer = status.kontonummer,
                            vedlegg = status.vedlegg.map {
                                RefusjonVedleggDto(it.id, it.filnavn, it.storrelse)
                            },
                            innvilgetBelopKroner = innvilgetBelopKroner,
                            beslutterIdent = krav?.beslutterIdent,
                            beslutterNavn = krav?.beslutterNavn,
                            kanTildeleMegSomBeslutter = krav != null && principal.harRolle(Role.BESLUTTER) &&
                                refusjonBeslutterTildelingHindring(krav, principal.navIdent) == null,
                            forelopigVurdering = krav?.sisteVurdering?.let {
                                ForelopigRefusjonsvurderingDto(
                                    versjon = it.versjon,
                                    utfall = it.utfall,
                                    godkjentBelopKroner = it.godkjentBelopOre / 100,
                                    begrunnelseArbeidsgiver = it.begrunnelseArbeidsgiver,
                                    innstiltAvIdent = it.innstiltAvIdent,
                                    innstiltAvNavn = it.innstiltAvNavn,
                                    sendtTidspunkt = it.sendtTidspunkt,
                                )
                            },
                            sisteRetur = sisteRetur?.let {
                                RefusjonReturDto(
                                    forelopigVurderingVersjon = it.forelopigVurderingVersjon,
                                    aarsaker = it.aarsaker,
                                    forklaring = it.forklaring,
                                    returnertAvNavn = it.returnertAvNavn,
                                    tidspunkt = it.tidspunkt,
                                )
                            },
                            vedtak = vedtak?.let {
                                RefusjonsvedtakDto(
                                    forelopigVurderingVersjon = it.forelopigVurderingVersjon,
                                    utfall = it.utfall,
                                    godkjentBelopKroner = it.godkjentBelopOre / 100,
                                    fattetAvNavn = it.fattetAvNavn,
                                    fattetTidspunkt = it.fattetTidspunkt,
                                    begrunnelseArbeidsgiver = it.begrunnelseArbeidsgiver,
                                )
                            },
                        )
                    )
                }

                get("/refusjon/vedlegg/{vedleggId}") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val vedleggId = call.parameters["vedleggId"]?.let {
                        runCatching { UUID.fromString(it) }.getOrNull()
                    } ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig vedleggId"))
                    val inline = call.inlineVisning() ?: return@get
                    val fil = refusjonDb.hentNyesteRefusjonsvedleggForSak(sak.sakId, vedleggId)
                        ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke vedlegg"))

                    call.svarMedPdf(fil.filnavn, fil.innhold, inline)
                    dokumentHentet("refusjon", if (inline) "forhandsvisning" else "nedlasting")
                }

                get("/refusjon/{refusjonskravId}/forelopig-vurdering/brev") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val principal = call.principal<AzureAdPrincipal>() ?: return@get
                    val kravId = call.parameters["refusjonskravId"]?.let {
                        runCatching { UUID.fromString(it) }.getOrNull()
                    } ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig refusjonskravId"))
                    val inline = call.inlineVisning() ?: return@get

                    val data = transaction(database) {
                        if (sak.kildeTilBehandling != KildeTilBehandling.EKSPERTBISTAND) return@transaction null
                        val krav = hentRefusjonskravBeslutning(sak.sakId, kravId)?.takeIf { it.erNyeste }
                            ?: return@transaction null
                        val vurdering = when (krav.status) {
                            RefusjonskravStatuskode.KONTROLLERT -> null
                            RefusjonskravStatuskode.TIL_BESLUTNING,
                            RefusjonskravStatuskode.GODKJENT, RefusjonskravStatuskode.AVSLATT ->
                                krav.sisteVurdering ?: return@transaction null
                            RefusjonskravStatuskode.MOTTATT, RefusjonskravStatuskode.NY_INNSENDING_KREVES ->
                                return@transaction null
                        }
                        val vedtak = if (krav.status in setOf(RefusjonskravStatuskode.GODKJENT, RefusjonskravStatuskode.AVSLATT)) {
                            hentRefusjonsvedtak(kravId) ?: return@transaction null
                        } else null
                        hentRefusjonsvurderingsbrevData(
                            sak = sak,
                            principal = principal,
                            kravBelopOre = krav.belopOre,
                            godkjentBelopOre = vedtak?.godkjentBelopOre ?: vurdering?.godkjentBelopOre ?: krav.belopOre,
                            utfall = vedtak?.utfall ?: vurdering?.utfall ?: Refusjonsutfall.GODKJENN,
                            begrunnelseArbeidsgiver = vurdering?.begrunnelseArbeidsgiver,
                            innstiltAvIdent = vurdering?.innstiltAvIdent ?: principal.navIdent,
                            tidspunkt = vedtak?.fattetTidspunkt ?: vurdering?.sendtTidspunkt ?: Clock.System.now(),
                            fattet = vedtak != null,
                        )
                    } ?: return@get call.respond(
                        HttpStatusCode.NotFound,
                        mapOf("message" to "fant ikke refusjonskrav med vurdering"),
                    )

                    call.svarMedRefusjonsvurderingsbrev(data, sak.sakId, inline)
                }

                post("/refusjon/{refusjonskravId}/forelopig-vurdering/forhandsvisning") {
                    val principal = call.principalMedRolle(Role.SAKSBEHANDLER) ?: return@post
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@post
                    if (!call.sjekkErSaksbehandlerPåSak(principal, sak)) return@post
                    val kravId = call.parameters["refusjonskravId"]?.let {
                        runCatching { UUID.fromString(it) }.getOrNull()
                    } ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig refusjonskravId"))
                    val request = try {
                        call.receive<ForelopigRefusjonsvurderingRequest>()
                    } catch (e: Exception) {
                        e.rethrowIfCancellation()
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig vurdering"))
                    }
                    valider(request)
                    val forberedt = transaction(database) {
                        forberedForelopigRefusjonsvurdering(
                            sak.sakId, kravId, request, principal.navIdent, principal.navn, Clock.System.now(),
                        )
                    }
                    val vurdering = when (forberedt) {
                        is ForberedtRefusjonsvurdering.Avvist -> {
                            val resultat = forberedt.resultat
                            log.info("Forhåndsvisning av refusjonsvurdering på sakId={} ga {}", sak.sakId, resultat.kode)
                            if (resultat.status == HttpStatusCode.Forbidden) {
                                call.respondTilgangAvvist(kode = resultat.kode, begrunnelse = resultat.melding)
                            } else {
                                call.respond(resultat.status, mapOf("kode" to resultat.kode, "message" to resultat.melding))
                            }
                            return@post
                        }
                        is ForberedtRefusjonsvurdering.Klar -> forberedt.data
                    }
                    val data = transaction(database) {
                        hentRefusjonsvurderingsbrevData(
                            sak = sak,
                            principal = principal,
                            kravBelopOre = vurdering.kravBelop,
                            godkjentBelopOre = vurdering.godkjentBelop,
                            utfall = request.utfall,
                            begrunnelseArbeidsgiver = vurdering.begrunnelseArbeidsgiver,
                            innstiltAvIdent = principal.navIdent,
                            tidspunkt = vurdering.tidspunkt,
                            fattet = false,
                        )
                    } ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke søknad"))
                    call.svarMedRefusjonsvurderingsbrev(data, sak.sakId, inline = true)
                }

                post("/forelopig-vedtak/forhandsvisning") {
                    val principal = call.principalMedRolle(Role.SAKSBEHANDLER) ?: return@post
                    val sakId = call.sakIdParameter() ?: return@post
                    val mottaker = call.mottakerParameter(call.request.queryParameters["mottaker"]) ?: return@post

                    val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))
                    if (!call.sjekkTilgangTilEnhet(principal, sak)) return@post
                    if (!call.sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return@post
                    if (sak.kildeTilBehandling != KildeTilBehandling.EKSPERTBISTAND) {
                        return@post call.respond(
                            HttpStatusCode.Conflict,
                            mapOf("kode" to SAK_UGYLDIG_KILDE, "message" to "Saken behandles i Arena"),
                        )
                    }
                    if (!call.sjekkErSaksbehandlerPåSak(principal, sak)) return@post
                    if (sak.status != Saksstatus.UNDER_BEHANDLING) {
                        return@post call.respond(
                            HttpStatusCode.Conflict,
                            mapOf("kode" to SAK_UGYLDIG_STATUS, "message" to "Saken er ikke under behandling"),
                        )
                    }

                    val request = try {
                        call.receive<ForelopigVedtakRequest>()
                    } catch (e: Exception) {
                        e.rethrowIfCancellation()
                        return@post call.respond(
                            HttpStatusCode.BadRequest,
                            mapOf("message" to "ugyldig foreløpig vedtak"),
                        )
                    }
                    valider(request)
                    val vedtak = validerFelter(request)

                    val (soknad, saksbehandlerNavn, saksnummer) = transaction(database) {
                        Triple(
                            findSoknadById(sak.soknadId, filterForArbeidsgiver = false),
                            hentSaksbehandlerNavn(sakId, principal.navIdent),
                            hentSaksnummer(sakId),
                        )
                    }
                    if (soknad == null) {
                        return@post call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke søknad"))
                    }
                    if (tolkSoknadssum(soknad.behovForBistand.estimertKostnad) == null) {
                        return@post call.respond(
                            HttpStatusCode.Conflict,
                            mapOf("kode" to UGYLDIG_SOKNADSSUM, "message" to "Søknadssummen kan ikke tolkes som et beløp"),
                        )
                    }

                    val data = vedtaksbrevData(
                        saksnummer = saksnummer,
                        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
                        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                            navn = soknad.virksomhet.virksomhetsnavn,
                            orgnr = soknad.virksomhet.virksomhetsnummer,
                        ),
                        ekspert = VedtaksbrevData.Ekspert(
                            navn = soknad.ekspert.navn,
                            virksomhet = soknad.ekspert.virksomhet,
                        ),
                        soknadssum = tolkSoknadssum(soknad.behovForBistand.estimertKostnad),
                        utfall = vedtak.utfall,
                        belop = vedtak.innvilgetBelop,
                        begrunnelseDeltaker = vedtak.begrunnelseDeltaker,
                        begrunnelseArbeidsgiver = vedtak.begrunnelseArbeidsgiver,
                        tiltaksperiodeFra = vedtak.tiltaksperiodeFra,
                        tiltaksperiodeTil = vedtak.tiltaksperiodeTil,
                        mottaker = mottaker,
                        navEnhet = principal.enhetsnavn(sak.behandlendeEnhet),
                        saksbehandler = saksbehandlerNavn,
                        dato = Clock.System.now().toLocalDateTime(OSLO).date,
                    )
                    val pdf = call.genererBrev(sakId, mottaker) {
                        dokumentService.genererVedtaksbrevPdf(vedtak.utfall, mottaker, data)
                    }
                        ?: return@post

                    call.svarMedPdf(mottaker.filnavn, pdf, inline = true)
                    dokumentHentet("forelopig_vedtak", "forhandsvisning")
                }

                get("/forelopig-vedtak/brev/{mottaker}") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val mottaker = call.mottakerParameter(call.parameters["mottaker"]) ?: return@get
                    val inline = call.inlineVisning() ?: return@get
                    val principal = call.principal<AzureAdPrincipal>() ?: return@get

                    val lagret = transaction(database) {
                        val vedtak = hentSisteForelopigVedtak(sak.sakId) ?: return@transaction null
                        val soknad = findSoknadById(sak.soknadId, filterForArbeidsgiver = false) ?: return@transaction null
                        LagretForelopigVedtak(
                            vedtak = vedtak,
                            soknad = soknad,
                            saksbehandlerNavn = hentSaksbehandlerNavn(sak.sakId, vedtak.innstiltAvIdent),
                            saksnummer = hentSaksnummer(sak.sakId),
                        )
                    } ?: return@get call.respond(
                        HttpStatusCode.NotFound,
                        mapOf("message" to "fant ikke foreløpig vedtak"),
                    )
                    val (vedtak, soknad, saksbehandlerNavn, saksnummer) = lagret

                    val data = vedtaksbrevData(
                        saksnummer = saksnummer,
                        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
                        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                            navn = soknad.virksomhet.virksomhetsnavn,
                            orgnr = soknad.virksomhet.virksomhetsnummer,
                        ),
                        ekspert = VedtaksbrevData.Ekspert(
                            navn = soknad.ekspert.navn,
                            virksomhet = soknad.ekspert.virksomhet,
                        ),
                        soknadssum = tolkSoknadssum(soknad.behovForBistand.estimertKostnad),
                        utfall = vedtak.utfall,
                        belop = vedtak.innvilgetBelop,
                        begrunnelseDeltaker = vedtak.begrunnelseDeltaker,
                        begrunnelseArbeidsgiver = vedtak.begrunnelseArbeidsgiver,
                        tiltaksperiodeFra = vedtak.tiltaksperiodeFra,
                        tiltaksperiodeTil = vedtak.tiltaksperiodeTil,
                        mottaker = mottaker,
                        navEnhet = principal.enhetsnavn(sak.behandlendeEnhet),
                        saksbehandler = saksbehandlerNavn,
                        dato = vedtak.sendtTidspunkt.toLocalDateTime(OSLO).date,
                    )
                    val pdf = call.genererBrev(sak.sakId, mottaker) {
                        dokumentService.genererVedtaksbrevPdf(vedtak.utfall, mottaker, data)
                    }
                        ?: return@get

                    call.svarMedPdf(mottaker.filnavn, pdf, inline)
                    dokumentHentet("forelopig_vedtak", if (inline) "forhandsvisning" else "nedlasting")
                }

                post("/avslutt-uten-vedtak/forhandsvisning") {
                    val principal = call.principalMedRolle(Role.SAKSBEHANDLER) ?: return@post
                    val sakId = call.sakIdParameter() ?: return@post
                    val mottaker = call.mottakerParameter(call.request.queryParameters["mottaker"]) ?: return@post

                    val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))
                    if (!call.sjekkTilgangTilEnhet(principal, sak)) return@post
                    if (!call.sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return@post
                    if (sak.kildeTilBehandling != KildeTilBehandling.EKSPERTBISTAND) {
                        return@post call.respond(
                            HttpStatusCode.Conflict,
                            mapOf("kode" to SAK_UGYLDIG_KILDE, "message" to "Saken behandles i Arena"),
                        )
                    }
                    if (!call.sjekkErSaksbehandlerPåSak(principal, sak)) return@post
                    if (sak.status !in STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK) {
                        return@post call.respond(
                            HttpStatusCode.Conflict,
                            mapOf("kode" to SAK_UGYLDIG_STATUS, "message" to "Saken kan ikke avsluttes i denne statusen"),
                        )
                    }

                    val request = try {
                        call.receive<AvsluttUtenVedtakRequest>()
                    } catch (e: Exception) {
                        e.rethrowIfCancellation()
                        return@post call.respond(
                            HttpStatusCode.BadRequest,
                            mapOf("message" to "ugyldig avslutning uten vedtak"),
                        )
                    }
                    valider(request)
                    val gyldig = validerAvsluttUtenVedtak(request)

                    val (soknad, saksnummer) = transaction(database) {
                        findSoknadById(sak.soknadId, filterForArbeidsgiver = false) to hentSaksnummer(sakId)
                    }
                    if (soknad == null) {
                        return@post call.respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke søknad"))
                    }

                    val data = avsluttUtenVedtakBrevData(
                        saksnummer = saksnummer,
                        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
                        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                            navn = soknad.virksomhet.virksomhetsnavn,
                            orgnr = soknad.virksomhet.virksomhetsnummer,
                        ),
                        tekstDeltaker = gyldig.tekstDeltaker,
                        tekstArbeidsgiver = gyldig.tekstArbeidsgiver,
                        mottaker = mottaker,
                        dato = Clock.System.now().toLocalDateTime(OSLO).date,
                    )
                    val pdf = call.genererBrev(sakId, mottaker) {
                        dokumentService.genererAvsluttUtenVedtakBrevPdf(gyldig.arsak, mottaker, data)
                    } ?: return@post

                    call.svarMedPdf(avsluttUtenVedtakBrevFilnavn(gyldig.arsak, mottaker), pdf, inline = true)
                    dokumentHentet("avslutt_uten_vedtak", "forhandsvisning")
                }

                get("/avslutt-uten-vedtak/brev/{mottaker}") {
                    val sak = call.hentTilgjengeligSak(database, tilgangsmaskinClient) ?: return@get
                    val mottaker = call.mottakerParameter(call.parameters["mottaker"]) ?: return@get
                    val inline = call.inlineVisning() ?: return@get

                    val lagret = transaction(database) {
                        val avsluttet = hentAvsluttUtenVedtak(sak.sakId) ?: return@transaction null
                        val soknad = findSoknadById(sak.soknadId, filterForArbeidsgiver = false) ?: return@transaction null
                        Triple(avsluttet, soknad, hentSaksnummer(sak.sakId))
                    } ?: return@get call.respond(
                        HttpStatusCode.NotFound,
                        mapOf("message" to "fant ikke avslutning uten vedtak"),
                    )
                    val (avsluttet, soknad, saksnummer) = lagret

                    val data = avsluttet.brev(soknad, saksnummer, mottaker)
                    val pdf = call.genererBrev(sak.sakId, mottaker) {
                        dokumentService.genererAvsluttUtenVedtakBrevPdf(avsluttet.arsak, mottaker, data)
                    } ?: return@get

                    call.svarMedPdf(avsluttUtenVedtakBrevFilnavn(avsluttet.arsak, mottaker), pdf, inline)
                    dokumentHentet("avslutt_uten_vedtak", if (inline) "forhandsvisning" else "nedlasting")
                }
            }
        }
    }
}

private val OSLO = TimeZone.of("Europe/Oslo")

private data class LagretForelopigVedtak(
    val vedtak: ForelopigVedtakDTO,
    val soknad: DTO.Soknad,
    val saksbehandlerNavn: String?,
    val saksnummer: String?,
)

@OptIn(ExperimentalTime::class)
private fun JdbcTransaction.hentRefusjonsvurderingsbrevData(
    sak: SakTilgangsgrunnlag,
    principal: AzureAdPrincipal,
    kravBelopOre: Long,
    godkjentBelopOre: Long,
    utfall: Refusjonsutfall,
    begrunnelseArbeidsgiver: String?,
    innstiltAvIdent: String,
    tidspunkt: Instant,
    fattet: Boolean,
): RefusjonsvurderingsbrevData? {
    val soknad = findSoknadById(sak.soknadId, filterForArbeidsgiver = false) ?: return null
    val tilsagn = hentInnvilgetTilsagn(sak.sakId) ?: return null
    return refusjonsvurderingsbrevData(
        saksnummer = hentSaksnummer(sak.sakId),
        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
            navn = soknad.virksomhet.virksomhetsnavn,
            orgnr = soknad.virksomhet.virksomhetsnummer,
        ),
        ekspert = VedtaksbrevData.Ekspert(navn = soknad.ekspert.navn, virksomhet = soknad.ekspert.virksomhet),
        tilsagn = tilsagn,
        kravBelopKroner = (kravBelopOre / 100).toInt(),
        godkjentBelopKroner = (godkjentBelopOre / 100).toInt(),
        utfall = utfall,
        begrunnelseArbeidsgiver = begrunnelseArbeidsgiver,
        navEnhet = principal.enhetsnavn(sak.behandlendeEnhet),
        saksbehandler = hentSaksbehandlerNavn(sak.sakId, innstiltAvIdent),
        dato = tidspunkt.toLocalDateTime(OSLO).date,
        fattet = fattet,
    )
}

private suspend fun ApplicationCall.mottakerParameter(verdi: String?): Mottaker? {
    val mottaker = Mottaker.fra(verdi)
    if (mottaker == null) respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig mottaker"))
    return mottaker
}

/** Navnet til saksbehandler på saken, bare når det er [ident] som har saken. */
private fun hentSaksbehandlerNavn(sakId: UUID, ident: String): String? =
    SakTable.select(SakTable.saksbehandlerIdent, SakTable.saksbehandlerNavn)
        .where { SakTable.sakId eq sakId }
        .singleOrNull()
        ?.let { saksbehandlerForBrev(it[SakTable.saksbehandlerIdent], it[SakTable.saksbehandlerNavn], ident) }

/** Svarer 503 og returnerer null når PDF-en ikke kan lages. Innholdet i brevet logges ikke. */
private suspend fun ApplicationCall.genererBrev(
    sakId: UUID,
    mottaker: Mottaker,
    lag: suspend () -> ByteArray,
): ByteArray? = try {
    lag()
} catch (e: Exception) {
    e.rethrowIfCancellation()
    log.warn("Kunne ikke lage brev til {} for sakId={}: {}", mottaker, sakId, e.javaClass.simpleName)
    respond(HttpStatusCode.ServiceUnavailable, mapOf("message" to "kunne ikke lage brev"))
    null
}

/** Beslutterdelen av refusjonsvisningen, lest i én transaksjon. */
@OptIn(ExperimentalTime::class)
private data class RefusjonsbeslutningVisning(
    val krav: RefusjonskravBeslutning?,
    val sisteRetur: RefusjonRetur?,
    val vedtak: Refusjonsvedtak?,
    val innvilgetBelopKroner: Int?,
)

private suspend fun ApplicationCall.hentTilgjengeligSak(
    database: Database,
    tilgangsmaskinClient: TilgangsmaskinClient,
): SakTilgangsgrunnlag? {
    val principal = principalMedRolle(Role.SAKSBEHANDLER, Role.BESLUTTER) ?: return null
    val sakId = sakIdParameter() ?: return null
    val sak = transaction(database) { hentSakTilgangsgrunnlag(sakId) }
    if (sak == null) {
        respond(HttpStatusCode.NotFound, mapOf("message" to "fant ikke sak"))
        return null
    }
    if (!sjekkTilgangTilEnhet(principal, sak)) return null
    if (!sjekkTilgangsmaskin(principal, sak, tilgangsmaskinClient)) return null
    return sak
}

private suspend fun ApplicationCall.inlineVisning(): Boolean? = when (request.queryParameters["visning"]) {
    null, "nedlasting" -> false
    "forhandsvisning" -> true
    else -> {
        respond(HttpStatusCode.BadRequest, mapOf("message" to "ugyldig visning"))
        null
    }
}

private fun dokumentHentet(type: String, handling: String) {
    Metrics.meterRegistry.counter(
        "saksbehandling_dokument_hentet_total",
        "type", type,
        "handling", handling,
    ).increment()
}
