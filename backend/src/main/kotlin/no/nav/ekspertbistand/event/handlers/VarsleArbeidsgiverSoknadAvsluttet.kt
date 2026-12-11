package no.nav.ekspertbistand.event.handlers

import no.nav.ekspertbistand.altinn3Ressursid
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak.Arsak
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.ArbeidsgiverVarselDomain
import no.nav.ekspertbistand.event.domain.tilDomain
import no.nav.ekspertbistand.event.domain.tilSaksStatus
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.notifikasjon.EksterntVarsel
import no.nav.ekspertbistand.notifikasjon.ProdusentApiKlient
import no.nav.ekspertbistand.notifikasjon.merkelapp
import no.nav.ekspertbistand.notifikasjon.sendevindu
import no.nav.ekspertbistand.saksbehandling.AktorRolle
import no.nav.ekspertbistand.soknad.avsluttetLenke
import no.nav.ekspertbistand.soknad.kvitteringsLenkeV2
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private const val nyBeskjedSubtask = "notifikasjonsplatform_ny_beskjed"
private const val nyStatusSakSubtask = "notifikasjonsplatform_ny_status_sak"
private const val kvittertSubtask = "arbeidsgiver_varslet_kvittert"

/**
 * Varsler arbeidsgiver om at søknaden er trukket tilbake eller avvist, når brevet er journalført i
 * arbeidsgivermappa. Se `specifications/soknad_trukket_og_avvist.md`.
 *
 * Sender beskjed med eksternt varsel og setter saken til ferdig i notifikasjonsplattformen. Når begge kallene har
 * lyktes, publiseres [EventData.ArbeidsgiverVarsletSoknadAvsluttet] med det som ble sendt. Varselet bygges bare fra
 * eventen, så et nytt forsøk sender det samme.
 */
class VarsleArbeidsgiverSoknadAvsluttet @OptIn(ExperimentalTime::class) constructor(
    private val produsentApiKlient: ProdusentApiKlient,
    private val database: Database,
    private val clock: Clock = Clock.System,
) : EventHandler<EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert> {
    override val id: String = "VarsleArbeidsgiverSoknadAvsluttet"
    override val eventType: KClass<EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert> =
        EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert::class

    private val idempotencyGuard = idempotencyGuard(database)

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert>): EventHandledResult {
        val data = event.data
        val varsel = arbeidsgiverVarsel(data)
        val saksstatus = varsel.saksstatus ?: return unrecoverableError("Varselet om avsluttet søknad mangler saksstatus")

        if (!idempotencyGuard.isGuarded(event.id, nyBeskjedSubtask)) {
            try {
                produsentApiKlient.opprettNyBeskjed(
                    grupperingsid = varsel.grupperingsid,
                    eksternId = varsel.beskjed.eksternId,
                    virksomhetsnummer = varsel.virksomhetsnummer,
                    tekst = varsel.beskjed.tekst,
                    lenke = varsel.beskjed.lenke,
                    eksternVarsel = varsel.beskjed.eksterntVarsel?.let {
                        EksterntVarsel(
                            epostTittel = it.epostTittel,
                            epostHtmlBody = it.epostHtmlBody,
                            smsTekst = it.smsTekst,
                        )
                    },
                )
            } catch (e: Exception) {
                return transientError("Klarte ikke opprette beskjed om avsluttet søknad for sak ${data.sakId}", e)
            }
            idempotencyGuard.guard(event, nyBeskjedSubtask)
        }

        if (!idempotencyGuard.isGuarded(event.id, nyStatusSakSubtask)) {
            try {
                produsentApiKlient.nyStatusSak(
                    grupperingsid = varsel.grupperingsid,
                    status = saksstatus.status.tilSaksStatus(),
                    statusTekst = saksstatus.statusTekst,
                    nyLenkeTilSak = saksstatus.nyLenkeTilSak,
                )
            } catch (e: Exception) {
                return transientError("Klarte ikke oppdatere saksstatus om avsluttet søknad for sak ${data.sakId}", e)
            }
            idempotencyGuard.guard(event, nyStatusSakSubtask)
        }

        if (idempotencyGuard.isGuarded(event.id, kvittertSubtask)) {
            return success()
        }

        return transaction(database) {
            try {
                publishEventQueue(
                    EventData.ArbeidsgiverVarsletSoknadAvsluttet(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        arsak = data.arsak,
                        journalpostId = data.journalpostId,
                        varsel = varsel,
                        tidspunkt = clock.now(),
                    ),
                )
                publishEventQueue(
                    EventData.SakOppdatert(
                        sakId = data.sakId,
                        soknadId = data.soknadId,
                        utfortAvRolle = AktorRolle.SYSTEM,
                        utfortAvIdent = null,
                        notat = "Arbeidsgiver varslet",
                        tidspunkt = clock.now(),
                    ),
                )
                idempotencyGuard.guard(event, kvittertSubtask)
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved publisering etter varsling av arbeidsgiver om avsluttet søknad", e)
            }
        }
    }
}

private fun beskjedTekst(arsak: Arsak) = when (arsak) {
    Arsak.SOKNAD_TRUKKET -> "Søknaden om ekspertbistand er trukket tilbake."
    Arsak.SOKNAD_AVVIST -> "Søknaden om ekspertbistand er avvist."
}

private fun statusTekst(arsak: Arsak) = when (arsak) {
    Arsak.SOKNAD_TRUKKET -> "Søknad trukket tilbake"
    Arsak.SOKNAD_AVVIST -> "Søknad avvist"
}

internal fun arbeidsgiverVarsel(data: EventData.AvsluttUtenVedtakBrevArbeidsgiverJournalfoert) = ArbeidsgiverVarselDomain(
    merkelapp = merkelapp,
    mottaker = ArbeidsgiverVarselDomain.Mottaker(altinnRessursId = altinn3Ressursid),
    virksomhetsnummer = data.virksomhetsnummer,
    grupperingsid = data.soknadId,
    sak = null,
    beskjed = ArbeidsgiverVarselDomain.Beskjed(
        eksternId = "${data.soknadId}-avsluttet",
        tekst = beskjedTekst(data.arsak),
        lenke = avsluttetLenke(data.soknadId),
        eksterntVarsel = ArbeidsgiverVarselDomain.EksterntVarsel(
            epostTittel = epostTittel,
            epostHtmlBody = eksterntVarselTekst(data.virksomhetsnavn),
            smsTekst = eksterntVarselTekst(data.virksomhetsnavn),
            sendevindu = sendevindu.tilDomain(),
        ),
    ),
    saksstatus = ArbeidsgiverVarselDomain.Saksstatus(
        status = ArbeidsgiverVarselDomain.Status.FERDIG,
        statusTekst = statusTekst(data.arsak),
        nyLenkeTilSak = kvitteringsLenkeV2(data.soknadId),
    ),
)
