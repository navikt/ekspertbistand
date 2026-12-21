package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.dokarkiv.*
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.event.*
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.infrastruktur.Metrics
import no.nav.ekspertbistand.infrastruktur.rethrowIfCancellation
import no.nav.ekspertbistand.notifikasjon.ProdusentApiKlient
import no.nav.ekspertbistand.refusjon.*
import no.nav.ekspertbistand.soknad.vedtakLenke
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val forhandsvarselSendtSubtask = "sendt"
private const val forhandsvarselJournalfoertSubtask = "journalfoert"
private const val forhandsvarselVarsletSubtask = "varslet"

@OptIn(ExperimentalTime::class)
class SendRefusjonsforhandsvarsel(
    private val dokumentService: DokumentService,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.RefusjonskravForhandsvarselBestilt> {
    override val id = "SendRefusjonsforhandsvarsel"
    override val eventType = EventData.RefusjonskravForhandsvarselBestilt::class
    private val guard = idempotencyGuard(database)

    override suspend fun handle(event: Event<EventData.RefusjonskravForhandsvarselBestilt>): EventHandledResult {
        if (guard.isGuarded(event.id, forhandsvarselSendtSubtask)) return success()
        val data = event.data
        val kravId = UUID.fromString(data.refusjonskravId)
        val sakId = UUID.fromString(data.sakId)
        val gjeldende = transaction(database) {
            hentForhandsvarselRad(kravId)?.let {
                it[RefusjonsforhandsvarselTable.bestillingEventId] == event.id &&
                    it[RefusjonsforhandsvarselTable.status] == "BESTILT"
            } == true
        }
        if (!gjeldende) return success()

        repeat(3) {
            val brev = data.brev.medSendetidspunkt(clock.now())
            val pdf = try {
                dokumentService.genererRefusjonsforhandsvarselPdf(brev)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                val feilet = transaction(database) {
                    laasForhandsvarselSak(sakId) ?: return@transaction false
                    RefusjonsforhandsvarselTable.update({
                        (RefusjonsforhandsvarselTable.kravId eq kravId) and
                            (RefusjonsforhandsvarselTable.bestillingEventId eq event.id) and
                            (RefusjonsforhandsvarselTable.status eq "BESTILT")
                    }) { it[status] = "FEILET" } == 1
                }
                if (!feilet) return success()
                Metrics.meterRegistry.counter("refusjon_forhandsvarsel_feilet_total", "steg", "pdf").increment()
                return unrecoverableError("Kunne ikke generere forhåndsvarsel for sak ${data.sakId}")
            }
            val resultat = transaction(database) {
                laasForhandsvarselSak(sakId) ?: return@transaction 0
                val rad = hentForhandsvarselRad(kravId) ?: return@transaction 0
                if (guard.isGuarded(event.id, forhandsvarselSendtSubtask) ||
                    rad[RefusjonsforhandsvarselTable.bestillingEventId] != event.id ||
                    rad[RefusjonsforhandsvarselTable.status] != "BESTILT"
                ) {
                    return@transaction 1
                }
                if (!kanBestilleForhandsvarsel(sakId, kravId, data.bestiltAvIdent)) {
                    RefusjonsforhandsvarselTable.update({ RefusjonsforhandsvarselTable.kravId eq kravId }) {
                        it[status] = "FEILET"
                    }
                    return@transaction 0
                }
                val tidspunkt = clock.now()
                if (brev.brev.dato != data.brev.medSendetidspunkt(tidspunkt).brev.dato) return@transaction 2
                RefusjonsforhandsvarselTable.update({ RefusjonsforhandsvarselTable.kravId eq kravId }) {
                    it[status] = "SENDT"
                    it[RefusjonsforhandsvarselTable.brev] = brev
                    it[RefusjonsforhandsvarselTable.pdf] = pdf
                    it[sendtTidspunkt] = tidspunkt
                    it[svarfrist] = brev.svarfristDato
                }
                publishEventQueue(EventData.RefusjonskravForhandsvarslet(
                    data.varselId, data.refusjonskravId, data.sakId, data.soknadId,
                    brev, data.adressebeskyttelse, tidspunkt,
                ))
                publishEventQueue(EventData.SakOppdatert(
                    data.sakId, data.soknadId, no.nav.ekspertbistand.saksbehandling.AktorRolle.SYSTEM,
                    null, "Forhåndsvarsel om avslag på refusjonskrav sendt", tidspunkt,
                ))
                guard.guard(event, forhandsvarselSendtSubtask)
                Metrics.meterRegistry.counter("refusjon_forhandsvarsel_sendt_total").increment()
                1
            }
            when (resultat) {
                0 -> return unrecoverableError("Forhåndsvarselet er ikke lenger gyldig for sak ${data.sakId}")
                1 -> return success()
            }
        }
        return transientError("Datoen endret seg under klargjøring av forhåndsvarsel for sak ${data.sakId}")
    }
}

@OptIn(ExperimentalTime::class)
class JournalfoerRefusjonsforhandsvarsel(
    private val dokumentService: DokumentService,
    private val dokArkivClient: DokArkivClient,
    private val fagsakIdService: FagsakIdService,
    private val database: Database,
) : EventHandler<EventData.RefusjonskravForhandsvarslet> {
    override val id = "JournalfoerRefusjonsforhandsvarsel"
    override val eventType = EventData.RefusjonskravForhandsvarslet::class
    private val guard = idempotencyGuard(database)

    override suspend fun handle(event: Event<EventData.RefusjonskravForhandsvarslet>): EventHandledResult {
        if (guard.isGuarded(event.id, forhandsvarselJournalfoertSubtask)) return success()
        val data = event.data
        val journalpost = try {
            val pdf = dokumentService.genererRefusjonsforhandsvarselPdf(data.brev.arkivkopi(data.adressebeskyttelse))
            val orgnr = data.brev.brev.arbeidsgiver.orgnr
            dokArkivClient.opprettOgFerdigstillJournalpost(
                tittel = "Forhåndsvarsel om avslag på refusjonskrav for ekspertbistand",
                bruker = Bruker.orgnr(orgnr),
                sak = Sak.FagSak(fagsakIdService.opprettEllerHentFagsakId(soknadId = data.soknadId)),
                eksternReferanseId = "${data.soknadId}-refusjonsforhandsvarsel-${data.varselId}",
                dokumentPdfAsBytes = pdf,
                journalposttype = JournalpostType.UTGAAENDE,
                avsenderMottaker = AvsenderMottaker.orgnr(orgnr),
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            return transientError("Kunne ikke journalføre forhåndsvarsel for sak ${data.sakId}")
        }
        if (!journalpost.journalpostferdigstilt) return transientError("Journalpost for forhåndsvarsel ikke ferdigstilt")
        val dokumentInfoId = journalpost.dokumenter.firstOrNull()?.dokumentInfoId
            ?: return unrecoverableError("Journalpost for forhåndsvarsel mangler dokumentInfoId")
        return transaction(database) {
            if (!guard.isGuarded(event.id, forhandsvarselJournalfoertSubtask)) {
                RefusjonsforhandsvarselTable.update({ RefusjonsforhandsvarselTable.id eq UUID.fromString(data.varselId) }) {
                    it[journalpostId] = journalpost.journalpostId
                    it[RefusjonsforhandsvarselTable.dokumentInfoId] = dokumentInfoId
                }
                publishEventQueue(EventData.RefusjonskravForhandsvarselJournalfoert(
                    data.varselId, data.refusjonskravId, data.sakId, data.soknadId, data.brev,
                    journalpost.journalpostId, dokumentInfoId, Clock.System.now(),
                ))
                guard.guard(event, forhandsvarselJournalfoertSubtask)
                Metrics.meterRegistry.counter("refusjon_forhandsvarsel_journalfoert_total").increment()
            }
            success()
        }
    }
}

@OptIn(ExperimentalTime::class)
class VarsleRefusjonsforhandsvarsel(
    private val produsentApiKlient: ProdusentApiKlient,
    private val database: Database,
) : EventHandler<EventData.RefusjonskravForhandsvarselJournalfoert> {
    override val id = "VarsleRefusjonsforhandsvarsel"
    override val eventType = EventData.RefusjonskravForhandsvarselJournalfoert::class
    private val guard = idempotencyGuard(database)

    override suspend fun handle(event: Event<EventData.RefusjonskravForhandsvarselJournalfoert>): EventHandledResult {
        if (guard.isGuarded(event.id, forhandsvarselVarsletSubtask)) return success()
        val data = event.data
        try {
            produsentApiKlient.opprettNyBeskjed(
                grupperingsid = data.soknadId,
                eksternId = "refusjonsforhandsvarsel-${data.varselId}",
                virksomhetsnummer = data.brev.brev.arbeidsgiver.orgnr,
                tekst = "Dere har fått et forhåndsvarsel om et refusjonskrav for ekspertbistand.",
                lenke = vedtakLenke(data.soknadId),
                eksternVarsel = null,
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            return transientError("Kunne ikke varsle om forhåndsvarsel for sak ${data.sakId}")
        }
        return transaction(database) {
            if (!guard.isGuarded(event.id, forhandsvarselVarsletSubtask)) {
                RefusjonsforhandsvarselTable.update({ RefusjonsforhandsvarselTable.id eq UUID.fromString(data.varselId) }) {
                    it[varslet] = true
                }
                publishEventQueue(EventData.RefusjonskravForhandsvarselVarslet(
                    data.varselId, data.refusjonskravId, data.sakId, data.soknadId, Clock.System.now(),
                ))
                guard.guard(event, forhandsvarselVarsletSubtask)
                Metrics.meterRegistry.counter("refusjon_forhandsvarsel_varslet_total").increment()
            }
            success()
        }
    }
}
