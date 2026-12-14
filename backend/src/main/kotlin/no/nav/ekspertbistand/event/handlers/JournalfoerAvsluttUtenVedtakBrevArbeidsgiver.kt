package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.dokarkiv.AvsenderMottaker
import no.nav.ekspertbistand.dokarkiv.Bruker
import no.nav.ekspertbistand.dokarkiv.DokArkivClient
import no.nav.ekspertbistand.dokarkiv.FagsakIdService
import no.nav.ekspertbistand.dokarkiv.JournalpostType
import no.nav.ekspertbistand.dokarkiv.Sak
import no.nav.ekspertbistand.dokument.DokumentService
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.saksbehandling.Mottaker
import no.nav.ekspertbistand.saksbehandling.avsluttUtenVedtakBrev
import no.nav.ekspertbistand.saksbehandling.sladdVedAdressebeskyttelse
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val journalfoertSubtask = "avslutt_uten_vedtak_brev_arbeidsgiver_journalfoert"

/**
 * Journalfører brevet om søknad trukket tilbake eller avvist til arbeidsgiveren i arbeidsgivermappa (orgnr), som
 * en utgående og ferdigstilt journalpost. Se `specifications/soknad_trukket_og_avvist.md`.
 *
 * Lytter på [EventData.SoknadAvsluttetUtenVedtakLagret], som bare publiseres når avslutningen er lagret, og
 * bygger brevet bare fra den. Deltakers navn sladdes ved kode 6 og 7, fordi tilgangskontrollen på person ikke
 * gjelder i arbeidsgivermappa. Innholdet i brevet logges ikke.
 */
class JournalfoerAvsluttUtenVedtakBrevArbeidsgiver @OptIn(ExperimentalTime::class) constructor(
    private val dokumentService: DokumentService,
    private val dokArkivClient: DokArkivClient,
    private val fagsakIdService: FagsakIdService,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.SoknadAvsluttetUtenVedtakLagret> {
    override val id: String = "Journalfoer brev om avslutning uten vedtak til arbeidsgiver"
    override val eventType: KClass<EventData.SoknadAvsluttetUtenVedtakLagret> =
        EventData.SoknadAvsluttetUtenVedtakLagret::class

    private val idempotencyGuard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.SoknadAvsluttetUtenVedtakLagret>): EventHandledResult {
        if (idempotencyGuard.isGuarded(event.id, journalfoertSubtask)) {
            return success()
        }

        val data = event.data
        val pdf = try {
            dokumentService.genererAvsluttUtenVedtakBrevPdf(
                data.arsak,
                Mottaker.ARBEIDSGIVER,
                data.avsluttUtenVedtakBrev(Mottaker.ARBEIDSGIVER).sladdVedAdressebeskyttelse(data.sak.adressebeskyttelse),
            )
        } catch (e: Exception) {
            return transientError("Klarte ikke generere brev-PDF om avslutning uten vedtak til arbeidsgiver for sak ${data.sakId}", e)
        }

        val virksomhetsnummer = data.soknad.virksomhet.virksomhetsnummer
        val journalpost = try {
            dokArkivClient.opprettOgFerdigstillJournalpost(
                tittel = avsluttUtenVedtakBrevTittel(data.arsak),
                bruker = Bruker.orgnr(virksomhetsnummer),
                sak = Sak.FagSak(fagsakIdService.opprettEllerHentFagsakId(soknadId = data.soknadId)),
                eksternReferanseId = "${data.soknadId}-avslutt-uten-vedtak-brev-arbeidsgiver",
                dokumentPdfAsBytes = pdf,
                journalposttype = JournalpostType.UTGAAENDE,
                avsenderMottaker = AvsenderMottaker.orgnr(virksomhetsnummer),
            )
        } catch (e: Exception) {
            return transientError("Feil ved journalføring av brev om avslutning uten vedtak til arbeidsgiver for sak ${data.sakId}", e)
        }

        if (!journalpost.journalpostferdigstilt) {
            return transientError("Journalpost for brev om avslutning uten vedtak til arbeidsgiver for sak ${data.sakId} ikke ferdigstilt")
        }
        val dokumentInfoId = journalpost.dokumenter.firstOrNull()?.dokumentInfoId
            ?: return unrecoverableError("DokArkiv mangler dokumentInfoId")

        return transaction(database) {
            try {
                publishEventQueue(
                    EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        arsak = data.arsak,
                        virksomhetsnummer = virksomhetsnummer,
                        virksomhetsnavn = data.soknad.virksomhet.virksomhetsnavn,
                        journalpostId = journalpost.journalpostId,
                        dokumentInfoId = dokumentInfoId,
                        tidspunkt = clock.now(),
                    ),
                )
                publishEventQueue(
                    EventData.SakOppdatert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        utfortAvRolle = AktorRolle.SYSTEM,
                        utfortAvIdent = null,
                        notat = "Brev til arbeidsgiver journalført",
                        tidspunkt = clock.now(),
                    ),
                )
                idempotencyGuard.guard(event, journalfoertSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved publisering etter journalføring av brev om avslutning uten vedtak til arbeidsgiver", e)
            }
        }
    }
}
