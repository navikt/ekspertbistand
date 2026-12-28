package no.nav.ekspertbistand.event.handlers

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventHandledResult
import no.nav.ekspertbistand.event.EventHandledResult.Companion.success
import no.nav.ekspertbistand.event.EventHandledResult.Companion.transientError
import no.nav.ekspertbistand.event.EventHandledResult.Companion.unrecoverableError
import no.nav.ekspertbistand.event.EventHandler
import no.nav.ekspertbistand.event.IdempotencyGuard.Companion.idempotencyGuard
import no.nav.ekspertbistand.event.domain.RefusjonsutfallDomain
import no.nav.ekspertbistand.infrastruktur.logger
import no.nav.ekspertbistand.infrastruktur.teamLogger
import no.nav.ekspertbistand.oebs.OebsKlient
import no.nav.ekspertbistand.oebs.integration.BestillingStatusType
import no.nav.ekspertbistand.oebs.integration.Kontonummer
import no.nav.ekspertbistand.oebs.integration.OkonomiPart
import no.nav.ekspertbistand.oebs.integration.OpprettFaktura
import no.nav.ekspertbistand.oebs.integration.Periode
import no.nav.ekspertbistand.oebs.integration.Valuta
import no.nav.ekspertbistand.saksbehandling.FakturaGrunnlag
import no.nav.ekspertbistand.saksbehandling.SakTable
import no.nav.ekspertbistand.saksbehandling.fakturaFinnesForRefusjonsvedtak
import no.nav.ekspertbistand.saksbehandling.hentFakturaGrunnlag
import no.nav.ekspertbistand.saksbehandling.lagreFaktura
import no.nav.ekspertbistand.sokos.KontoregisterClient
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.reflect.KClass
import kotlin.time.ExperimentalTime

private const val fakturaSubtask = "faktura"

private val datoformat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/**
 * Fakturerer i OeBS når et refusjonsvedtak er lagret, så arbeidsgiver får utbetalt det godkjente beløpet. Se
 * `specifications/fakturere_oebs_refusjon_godkjent.md`, 5.
 *
 * Økonomikritisk: en feil her betaler ut feil beløp, til feil konto eller to ganger. Fakturaen lages bare når
 * bestillingen er `AKTIV` i OeBS, beløpet er innenfor det som er bestilt, og arbeidsgiver har kontonummer i
 * Kontoregisteret. Fakturaen gjør opp bestillingen, så det som ikke er brukt frigjøres.
 *
 * Løpenummeret, outbox-raden, `sak_faktura` og idempotens-raden skrives i samme transaksjon, med saken låst. En ny
 * kjøring etter feil bruker derfor samme fakturanummer, og `sak_faktura.refusjonsvedtak_id UNIQUE` stopper en
 * faktura nummer to for samme vedtak.
 *
 * Saksloggen skrives av [SkrivSaksloggForOebsFakturaStatus] og [SkrivSaksloggForOebsBestillingStatus] når VALP
 * melder status.
 */
class FakturerRefusjonIOebs(
    private val database: Database,
    private val kontoregisterClient: KontoregisterClient,
    private val oebsKlient: OebsKlient = OebsKlient(),
) : EventHandler<EventData.RefusjonsvedtakLagret> {
    override val id: String = "Fakturer refusjon i OeBS"
    override val eventType: KClass<EventData.RefusjonsvedtakLagret> = EventData.RefusjonsvedtakLagret::class

    private val idempotencyGuard = idempotencyGuard(database)
    private val log = logger()
    private val teamLog = teamLogger()

    @OptIn(ExperimentalTime::class)
    override suspend fun handle(event: Event<EventData.RefusjonsvedtakLagret>): EventHandledResult {
        val data = event.data
        when (data.utfall) {
            RefusjonsutfallDomain.GODKJENN, RefusjonsutfallDomain.GODKJENN_REDUSERT -> Unit
            RefusjonsutfallDomain.AVSLAA -> return success()
        }
        if (idempotencyGuard.isGuarded(event.id, fakturaSubtask)) {
            return success()
        }
        val sakId = try {
            UUID.fromString(data.sakId)
        } catch (_: IllegalArgumentException) {
            return unrecoverableError("Ugyldig sakId i RefusjonsvedtakLagret")
        }

        val forberedt = try {
            transaction(database) { forbered(data, sakId) }
        } catch (e: Exception) {
            return transientError("Feil ved klargjøring av faktura til OeBS", e)
        }
        val bestilling = when (forberedt) {
            is Forberedt.Ferdig -> return forberedt.resultat
            is Forberedt.Klar -> forberedt.bestilling
        }

        // EventManager logger transientError med log.error. Meldingen og unntaket kan inneholde orgnr (det står i
        // URL-en til Kontoregisteret), så unntaket går bare til teamLog.
        val kontonummer = try {
            kontoregisterClient.hentKontonummer(forberedt.virksomhetsnummer)?.kontonr
        } catch (e: Exception) {
            teamLog.error(
                "Oppslag i Kontoregisteret feilet for sak {}, virksomhetsnummer {}",
                sakId,
                forberedt.virksomhetsnummer,
                e,
            )
            return transientError("Oppslag i Kontoregisteret feilet for sak $sakId. Detaljer i teamLogs.")
        }
        if (kontonummer.isNullOrBlank()) {
            teamLog.error(
                "Arbeidsgiver mangler kontonummer i Kontoregisteret for sak {}, virksomhetsnummer {}",
                sakId,
                forberedt.virksomhetsnummer,
            )
            return transientError("Arbeidsgiver mangler kontonummer i Kontoregisteret for sak $sakId. Detaljer i teamLogs.")
        }

        return transaction(database) {
            try {
                SakTable.select(SakTable.sakId)
                    .where { SakTable.sakId eq sakId }
                    .forUpdate(ForUpdateOption.ForUpdate)
                    .singleOrNull()
                    ?: return@transaction unrecoverableError("Fant ikke sak $sakId ved faktura")

                if (fakturaFinnesForRefusjonsvedtak(data.refusjonsvedtakId)) {
                    log.info("Refusjonsvedtaket for sak {} har allerede en faktura", sakId)
                    idempotencyGuard.guard(event, fakturaSubtask)
                    return@transaction success()
                }

                val beskrivelse = beskrivelse(bestilling)
                val fakturanummer = with(oebsKlient) {
                    opprettFaktura(bestilling.bestillingsnummer) { nr ->
                        OpprettFaktura(
                            fakturanummer = nr,
                            bestillingsnummer = bestilling.bestillingsnummer,
                            betalingsinformasjon = OpprettFaktura.Betalingsinformasjon.BBan(
                                kontonummer = Kontonummer(kontonummer),
                                referanse = OpprettFaktura.Betalingsreferanse.MeldingTilMottaker(beskrivelse),
                            ),
                            belop = data.godkjentBelop,
                            periode = Periode(
                                start = bestilling.periodeFra,
                                slutt = bestilling.periodeTil.plus(1, DateTimeUnit.DAY),
                            ),
                            behandletAv = OkonomiPart.NavAnsatt(data.innstiltAvIdent),
                            behandletTidspunkt = data.innstiltTidspunkt,
                            besluttetAv = OkonomiPart.NavAnsatt(data.fattetAvIdent),
                            besluttetTidspunkt = data.tidspunkt,
                            gjorOppBestilling = true,
                            beskrivelse = beskrivelse,
                            valuta = Valuta.NOK,
                        )
                    }
                }
                lagreFaktura(
                    sakId = sakId,
                    refusjonsvedtakId = data.refusjonsvedtakId,
                    bestilling = bestilling,
                    fakturanummer = fakturanummer,
                    belop = data.godkjentBelop,
                    gjorOppBestilling = true,
                    eventId = event.id,
                )
                idempotencyGuard.guard(event, fakturaSubtask)
                log.info(
                    "Faktura {} til OeBS lagt i outbox for refusjonskrav {} på sak {}",
                    fakturanummer,
                    data.refusjonskravId,
                    sakId,
                )
                success()
            } catch (e: Exception) {
                rollback()
                transientError("Feil ved faktura til OeBS etter godkjent refusjonskrav", e)
            }
        }
    }

    private sealed interface Forberedt {
        data class Ferdig(val resultat: EventHandledResult) : Forberedt
        data class Klar(val bestilling: FakturaGrunnlag.Bestilling, val virksomhetsnummer: String) : Forberedt
    }

    /** Sjekkene som må holde før vi slår opp kontonummeret. */
    private fun JdbcTransaction.forbered(data: EventData.RefusjonsvedtakLagret, sakId: UUID): Forberedt {
        if (fakturaFinnesForRefusjonsvedtak(data.refusjonsvedtakId)) {
            return Forberedt.Ferdig(success())
        }
        val grunnlag = hentFakturaGrunnlag(sakId)
            ?: return Forberedt.Ferdig(unrecoverableError("Fant ikke sak $sakId ved faktura"))
        if (grunnlag.soknadId.toString() != data.soknadId) {
            return Forberedt.Ferdig(unrecoverableError("Sak $sakId hører ikke til søknaden i eventen"))
        }
        val bestilling = grunnlag.bestillinger.singleOrNull()
            ?: return Forberedt.Ferdig(
                unrecoverableError("Sak $sakId har ${grunnlag.bestillinger.size} bestillinger, forventet én")
            )
        if (data.godkjentBelop > bestilling.belop) {
            return Forberedt.Ferdig(
                unrecoverableError(
                    "Godkjent beløp ${data.godkjentBelop} er større enn bestilt beløp ${bestilling.belop} " +
                        "på bestilling ${bestilling.bestillingsnummer}"
                )
            )
        }

        val status = with(oebsKlient) { bestillingStatus(bestilling.bestillingsnummer) }
        return when (status) {
            BestillingStatusType.AKTIV -> Forberedt.Klar(bestilling, grunnlag.virksomhetsnummer)
            null, BestillingStatusType.SENDT, BestillingStatusType.FEILET -> Forberedt.Ferdig(
                transientError("Bestilling ${bestilling.bestillingsnummer} er ikke aktiv i OeBS, status $status")
            )
            BestillingStatusType.ANNULLERING_SENDT,
            BestillingStatusType.ANNULLERT,
            BestillingStatusType.OPPGJORT -> Forberedt.Ferdig(
                unrecoverableError(
                    "Bestilling ${bestilling.bestillingsnummer} har status $status og kan ikke faktureres"
                )
            )
        }
    }

    private fun beskrivelse(bestilling: FakturaGrunnlag.Bestilling): String =
        listOf(
            "Tiltakstype: Ekspertbistand",
            "Periode: ${bestilling.periodeFra.formater()} - ${bestilling.periodeTil.formater()}",
            "Tilsagnsnummer: ${bestilling.bestillingsnummer}",
        ).joinToString("\n")

    private fun LocalDate.formater(): String = toJavaLocalDate().format(datoformat)
}
