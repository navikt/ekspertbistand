package no.nav.ekspertbistand.statistikk

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.serializer
import no.nav.ekspertbistand.event.Event
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventLog
import no.nav.ekspertbistand.event.LoggedEvent.Companion.tilLoggedEvent
import no.nav.ekspertbistand.event.ProcessingStatus.COMPLETED
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import no.nav.ekspertbistand.event.projections.EventLogProjectionBuilder
import no.nav.ekspertbistand.infrastruktur.datoIOslo
import no.nav.ekspertbistand.norg.BehandlendeEnhetService
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.saksbehandling.SisteForelopigVedtakRef
import no.nav.ekspertbistand.saksbehandling.beslutningHindring
import no.nav.ekspertbistand.saksbehandling.saksstatus
import no.nav.ekspertbistand.tiltakshistorikk.EkspertbistandDeltakelseMelding
import no.nav.ekspertbistand.tiltakshistorikk.statusForStartDato
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.json.extract
import java.math.RoundingMode
import kotlin.reflect.KClass
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Bygger meldinger til felles saksbehandlingsstatistikk (Team Sak) og tiltaksdeltakelser (Team Oppfølging)
 * i datavarehuset fra event-loggen, og skriver dem til BigQuery. Se `README.md` i samme pakke,
 * `specifications/saksbehandlingsstatistikk.md` og `specifications/tiltaksgjennomforing_avsluttet_konsumenter.md`.
 *
 * Behandlingen er søknadsbehandlingen, med søknad-id som `behandling_id`. Bare saker opprettet av
 * [no.nav.ekspertbistand.event.handlers.OpprettSak] (kilde EKSPERTBISTAND) rapporteres. Arena-saker
 * vedtas i Arena og får ingen meldinger.
 *
 * Tilstanden lagres ikke. Den bygges for hver event fra tidligere eventer i loggen med samme
 * aggregatrot, som er søknad-id-en. Hver event som endrer meldingsinnholdet gir én ny rad.
 *
 * Deltakelsestabellen får én rad for innvilget [EventData.VedtakFattet] og én for
 * [EventData.TiltaksgjennomforingAvsluttet]. Startstatusen regnes fra vedtaksdatoen, ikke dagens dato, så
 * projeksjonen gir samme rader når den kjøres på nytt. `GJENNOMFORES` på startdatoen legges til i viewet.
 *
 * Adressebeskyttelse: før radene fra en hendelse skrives, slår vi opp gjeldende gradering i PDL én gang. Alle graderinger (kode 6 og 7)
 * teller, det samme gjør adressebeskyttelse ved saksopprettelse ([adressebeskyttetVedOpprettelse]). Behandlende
 * enhet brukes ikke som signal. En adressebeskyttet behandling registreres i [adressebeskyttede] før radene skrives,
 * slik at begge viewene vi deler holder hele behandlingen utenfor, også rader skrevet før personen fikk adressebeskyttelse.
 * [Adressebeskyttelseskontroll] fanger dem som får adressebeskyttelse etter siste hendelse.
 *
 * Resending: bump versjonen i [name]. Projeksjonen leser loggen på nytt fra start og skriver nye rader
 * med samme `hendelse_tid` og `sekvensnummer`, og ny `melding_tid` og `projeksjon`.
 */
@OptIn(ExperimentalTime::class)
class SaksbehandlingsstatistikkProjection(
    database: Database,
    private val skriver: SaksbehandlingsstatistikkSkriver,
    private val adressebeskyttelse: AdressebeskyttelseOppslag,
    private val adressebeskyttede: AdressebeskyttedeBehandlinger,
) : EventLogProjectionBuilder(database) {
    override val name = "Saksbehandlingsstatistikk-v2"

    private val versjon = System.getenv("NAIS_APP_IMAGE")?.substringAfterLast(':') ?: "lokal"

    override fun handle(event: Event<out EventData>, eventTimestamp: Instant) {
        if (!erRelevant(event.data)) return
        val behandlingId = event.aggregateRootId

        val forrige = tilstandFor(behandlingId, event.id)
        val overgang = nesteTilstand(forrige, event.id, event.data, eventTimestamp)

        val melding = overgang?.tilstand?.meldingsinnhold()?.takeIf { it != forrige?.meldingsinnhold() }
        val deltakelse = deltakelsesinnhold(forrige, overgang, event.data)
        if (melding == null && deltakelse == null) return

        val tilstand = overgang?.tilstand ?: checkNotNull(forrige)
        val fnr = checkNotNull(tilstand.fnr) { "Behandling $behandlingId mangler fnr" }
        val adressebeskyttet = tilstand.adressebeskyttetVedOpprettelse ||
            runBlocking { adressebeskyttelse.harAdressebeskyttelse(fnr) }
        if (adressebeskyttet) adressebeskyttede.registrer(listOf(behandlingId))

        if (melding != null) {
            val utgaende = if (adressebeskyttet) melding.maskert() else melding
            skriver.skriv(rad(behandlingId, utgaende, checkNotNull(overgang).hendelseTid, event.id))
        }
        if (deltakelse != null) {
            val utgaende = if (adressebeskyttet) deltakelse.maskert() else deltakelse
            skriver.skriv(deltakelsesrad(behandlingId, utgaende, event.id))
        }
    }

    /**
     * Innholdet i deltakelsesraden for hendelsen, eller null når hendelsen ikke endrer deltakelsen. Bare innvilgede
     * vedtak gir deltakelse. [EventData.TiltaksgjennomforingAvsluttet] kommer bare for innvilgede saker, så mangler
     * vedtaket, er dataene i ustand, og projeksjonen stopper til feilen er rettet.
     */
    private fun deltakelsesinnhold(
        forrige: BehandlingTilstand?,
        overgang: Overgang?,
        data: EventData,
    ): Deltakelsesinnhold? = when (data) {
        is EventData.VedtakFattet -> overgang?.tilstand
            ?.takeIf { it.saksstatus == Saksstatus.INNVILGET }
            ?.let { t ->
                t.deltakelsesinnhold(
                    status = statusForStartDato(t.startdato(), datoIOslo(data.tidspunkt)),
                    arsak = DeltakelseArsak.VEDTAK_FATTET,
                    hendelseTid = data.tidspunkt,
                )
            }

        is EventData.TiltaksgjennomforingAvsluttet -> checkNotNull(
            forrige?.takeIf { it.saksstatus == Saksstatus.INNVILGET }
        ) { "Sak ${data.sakId} er avsluttet uten innvilget vedtak i statistikken" }
            .deltakelsesinnhold(
                status = EkspertbistandDeltakelseMelding.Status.AVSLUTTET,
                arsak = data.arsak.tilArsak(),
                hendelseTid = data.tidspunkt,
            )

        else -> null
    }

    /** Tilstanden etter alle fullførte eventer for behandlingen med lavere id enn [eventId]. */
    private fun tilstandFor(behandlingId: String, eventId: Long): BehandlingTilstand? =
        EventLog.selectAll()
            .where {
                (EventLog.aggregateRootId eq behandlingId) and (EventLog.id less eventId) and
                    (EventLog.status eq COMPLETED) and
                    (EventLog.eventData.extract<String>("type") inList relevanteTyper)
            }
            .orderBy(EventLog.id)
            .map { it.tilLoggedEvent() }
            .fold(null as BehandlingTilstand?) { tilstand, logget ->
                nesteTilstand(tilstand, logget.id, logget.eventData, logget.createdAt)?.tilstand ?: tilstand
            }

    private fun rad(behandlingId: String, melding: Meldingsinnhold, hendelseTid: Instant, eventId: Long) =
        SaksbehandlingsstatistikkRad(
            sekvensnummer = eventId,
            sakId = melding.sakId,
            sakNummer = melding.saksnummer,
            behandlingId = behandlingId,
            fnr = melding.fnr,
            hendelseTid = hendelseTid,
            meldingTid = Clock.System.now(),
            mottattTid = melding.mottattTid,
            registrertTid = melding.registrertTid,
            ferdigbehandletTid = melding.ferdigbehandletTid,
            forventetOppstartTid = melding.forventetOppstartTid,
            sakYtelse = SAK_YTELSE,
            sakUtland = SAK_UTLAND,
            behandlingType = BEHANDLING_TYPE,
            behandlingStatus = melding.status.name,
            behandlingResultat = melding.resultat?.name,
            resultatBegrunnelse = melding.resultatBegrunnelse,
            behandlingMetode = melding.metode.name,
            opprettetAv = melding.opprettetAv,
            saksbehandler = melding.saksbehandler,
            ansvarligBeslutter = melding.ansvarligBeslutter,
            ansvarligEnhet = melding.ansvarligEnhet,
            vedtaksloesningNavn = VEDTAKSLOESNING_NAVN,
            vedtaksloesningVersjon = versjon,
            projeksjon = name,
        )

    private fun deltakelsesrad(behandlingId: String, deltakelse: Deltakelsesinnhold, eventId: Long) =
        TiltaksdeltakelseRad(
            sekvensnummer = eventId,
            deltakelseId = deltakelse.sakId,
            saksnummer = deltakelse.saksnummer,
            behandlingId = behandlingId,
            fnr = deltakelse.fnr,
            tiltakskode = TILTAKSKODE,
            arrangorOrgnr = deltakelse.arrangorOrgnr,
            startdato = deltakelse.startdato,
            sluttdato = deltakelse.sluttdato,
            status = deltakelse.status.name,
            arsak = deltakelse.arsak.name,
            opprettetTid = deltakelse.opprettetTid,
            hendelseTid = deltakelse.hendelseTid,
            meldingTid = Clock.System.now(),
            innvilgetBelop = deltakelse.innvilgetBelop,
            estimertAntallTimer = deltakelse.estimertAntallTimer,
            estimertKostnad = deltakelse.estimertKostnad,
            ekspertVirksomhetOrgnr = deltakelse.ekspertVirksomhetOrgnr,
            ekspertUtdanning = deltakelse.ekspertUtdanning,
            ekspertKompetanse = deltakelse.ekspertKompetanse,
            projeksjon = name,
        )

    companion object {
        const val VEDTAKSLOESNING_NAVN = "EKSPERTBISTAND"
        const val SAK_YTELSE = "EKSPERTBISTAND"
        const val SAK_UTLAND = "NASJONAL"
        const val BEHANDLING_TYPE = "SOKNAD"
        const val TILTAKSKODE = "EKSPERTBISTAND"

        /** Verdien i geo-lokaliserende felter når søker har adressebeskyttelse (kode 6 eller 7). */
        const val MASKERT = "-5"

        /**
         * Eventene projeksjonen bygger tilstand av, med serialnavnet (`type` i `event_json`). [tilstandFor]
         * filtrerer på typen før deserialisering. Andre eventer for søknaden leses da ikke, også når eldre rader
         * av dem ikke kan deserialiseres med dagens klasse.
         */
        private val relevanteEventer: Map<KClass<out EventData>, String> = mapOf(
            relevant<EventData.SoknadInnsendt>(),
            relevant<EventData.InnsendtSoknadJournalfoert>(),
            relevant<EventData.SakOpprettet>(),
            relevant<EventData.SakTildeltSaksbehandler>(),
            relevant<EventData.SakFrigjort>(),
            relevant<EventData.SakTildeltBeslutter>(),
            relevant<EventData.ForelopigVedtakSendtTilBeslutter>(),
            relevant<EventData.ForelopigVedtakReturnert>(),
            relevant<EventData.VedtakFattet>(),
            relevant<EventData.SoknadAvsluttetUtenVedtak>(),
            relevant<EventData.TiltaksgjennomforingAvsluttet>(),
        )

        private val relevanteTyper = relevanteEventer.values.toList()

        private inline fun <reified T : EventData> relevant() = T::class to serializer<T>().descriptor.serialName

        private fun erRelevant(data: EventData) = data::class in relevanteEventer
    }
}

/** Ny tilstand, og tidspunktet for hendelsen som ga den. */
@OptIn(ExperimentalTime::class)
data class Overgang(val tilstand: BehandlingTilstand, val hendelseTid: Instant)

/**
 * Anvender eventen på tilstanden. Returnerer null når eventen ikke endrer behandlingen, enten fordi
 * den gjelder en sak vi ikke rapporterer, eller fordi handleren ville avvist den. Vaktene speiler
 * handlerne, slik at en event som ikke endret saken heller ikke gir melding.
 */
@OptIn(ExperimentalTime::class)
fun nesteTilstand(
    forrige: BehandlingTilstand?,
    eventId: Long,
    data: EventData,
    eventTimestamp: Instant,
): Overgang? {
    if (data is EventData.SoknadInnsendt) {
        return Overgang(BehandlingTilstand(mottattTid = eventTimestamp), eventTimestamp)
    }
    val t = forrige ?: return null

    if (data is EventData.InnsendtSoknadJournalfoert) {
        val enhet = BehandlendeEnhetService.arenaTilNorgEnhetNr(data.behandlendeEnhetId)
        return Overgang(t.copy(ansvarligEnhet = enhet), eventTimestamp)
    }
    if (data is EventData.SakOpprettet) {
        if (t.sakId != null) return null
        return Overgang(
            t.copy(
                sakId = data.sakId,
                saksnummer = data.saksnummer,
                fnr = data.soknad.ansatt.fnr,
                registrertTid = eventTimestamp,
                forventetOppstartTid = data.soknad.behovForBistand.startdato,
                status = StatistikkStatus.REGISTRERT,
                arrangorOrgnr = data.soknad.virksomhet.virksomhetsnummer,
                estimertAntallTimer = data.soknad.behovForBistand.timer.trim().toIntOrNull(),
                estimertKostnad = heleKroner(data.soknad.behovForBistand.estimertKostnad),
                ekspertVirksomhetOrgnr = data.soknad.ekspert.virksomhetOrgnr,
                ekspertUtdanning = data.soknad.ekspert.utdanningKoder,
                ekspertKompetanse = data.soknad.ekspert.kompetanseKoder,
                adressebeskyttetVedOpprettelse = data.adressebeskyttetVedOpprettelse(),
            ),
            eventTimestamp,
        )
    }

    if (t.sakId == null || t.status == StatistikkStatus.AVSLUTTET) return null

    return when (data) {
        is EventData.SakTildeltSaksbehandler -> {
            if (!t.erNyereTildeling(eventId)) return null
            Overgang(
                t.copy(
                    saksbehandler = data.saksbehandlerIdent,
                    tildelingEventId = eventId,
                    status = if (t.status == StatistikkStatus.REGISTRERT) StatistikkStatus.UNDER_BEHANDLING else t.status,
                    manuell = true,
                ),
                data.tidspunkt,
            )
        }

        is EventData.SakFrigjort -> {
            if (!t.erNyereTildeling(eventId) || t.saksbehandler != data.saksbehandlerIdent) return null
            Overgang(t.copy(saksbehandler = null, tildelingEventId = eventId, manuell = true), data.tidspunkt)
        }

        is EventData.SakTildeltBeslutter -> {
            val nyere = t.beslutterTildelingEventId == null || t.beslutterTildelingEventId < eventId
            val habil = t.innstiltAvIdent != null && t.innstiltAvIdent != data.beslutterIdent
            if (t.status != StatistikkStatus.TIL_BESLUTNING || !nyere || !habil) return null
            Overgang(
                t.copy(beslutter = data.beslutterIdent, beslutterTildelingEventId = eventId, manuell = true),
                data.tidspunkt,
            )
        }

        is EventData.ForelopigVedtakSendtTilBeslutter -> {
            if (t.saksstatus != Saksstatus.UNDER_BEHANDLING) return null
            Overgang(
                t.copy(
                    status = StatistikkStatus.TIL_BESLUTNING,
                    forelopigVedtakVersjon = t.forelopigVedtakVersjon + 1,
                    forelopigUtfall = data.utfall,
                    innstiltAvIdent = data.innstiltAvIdent,
                    resultat = data.utfall.statistikkResultat,
                    resultatBegrunnelse = null,
                    innvilgetBelop = data.innvilgetBelop,
                    tiltaksperiodeFra = data.tiltaksperiodeFra,
                    tiltaksperiodeTil = data.tiltaksperiodeTil,
                    manuell = true,
                ),
                data.tidspunkt,
            )
        }

        is EventData.ForelopigVedtakReturnert -> {
            if (t.beslutningHindring(data.forelopigVedtakVersjon, fattetAvIdent = null) != null) return null
            Overgang(
                t.copy(
                    status = StatistikkStatus.UNDERKJENT_BESLUTTER,
                    resultat = null,
                    resultatBegrunnelse = data.aarsaker.map { it.statistikkBegrunnelse }.sorted().joinToString(","),
                    innvilgetBelop = null,
                    tiltaksperiodeFra = null,
                    tiltaksperiodeTil = null,
                    manuell = true,
                ),
                data.tidspunkt,
            )
        }

        is EventData.VedtakFattet -> {
            if (t.beslutningHindring(data.forelopigVedtakVersjon, data.fattetAvIdent) != null) return null
            val resultat = t.forelopigUtfall
                ?.takeIf { it.saksstatus == data.utfall }
                ?.statistikkResultat
                ?: StatistikkResultat.valueOf(data.utfall.name)
            Overgang(
                t.copy(
                    status = StatistikkStatus.AVSLUTTET,
                    resultat = resultat,
                    resultatBegrunnelse = null,
                    beslutter = data.fattetAvIdent,
                    ferdigbehandletTid = data.tidspunkt,
                    manuell = true,
                ),
                data.tidspunkt,
            )
        }

        is EventData.SoknadAvsluttetUtenVedtak -> {
            if (t.saksstatus !in STATUSER_SOM_KAN_AVSLUTTES_UTEN_VEDTAK) return null
            Overgang(
                t.copy(
                    status = StatistikkStatus.AVSLUTTET,
                    resultat = data.arsak.statistikkResultat,
                    resultatBegrunnelse = null,
                    innvilgetBelop = null,
                    tiltaksperiodeFra = null,
                    tiltaksperiodeTil = null,
                    ferdigbehandletTid = data.tidspunkt,
                    manuell = true,
                ),
                data.tidspunkt,
            )
        }

        else -> null
    }
}

enum class StatistikkStatus {
    REGISTRERT,
    UNDER_BEHANDLING,
    TIL_BESLUTNING,
    UNDERKJENT_BESLUTTER,
    AVSLUTTET,
}

enum class StatistikkResultat {
    INNVILGET,
    DELVIS_INNVILGET,
    AVSLATT,
    TRUKKET,
    AVVIST,
}

enum class BehandlingMetode {
    AUTOMATISK,
    MANUELL,
}

/** Hvorfor deltakelsen fikk statusen sin. Kodeverket står i `README.md` i samme pakke. */
enum class DeltakelseArsak {
    VEDTAK_FATTET,
    PERIODE_STARTET,
    SLUTTDATO_PASSERT,
    SLUTTRAPPORT_BEKREFTET,
}

fun TiltaksgjennomforingAvsluttetArsakDomain.tilArsak(): DeltakelseArsak = when (this) {
    TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT -> DeltakelseArsak.SLUTTDATO_PASSERT
    TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET -> DeltakelseArsak.SLUTTRAPPORT_BEKREFTET
}

private val ForelopigUtfall.statistikkResultat: StatistikkResultat
    get() = when (this) {
        ForelopigUtfall.INNVILGE -> StatistikkResultat.INNVILGET
        ForelopigUtfall.INNVILGE_REDUSERT -> StatistikkResultat.DELVIS_INNVILGET
        ForelopigUtfall.AVSLAA -> StatistikkResultat.AVSLATT
    }

private val EventData.SoknadAvsluttetUtenVedtak.Arsak.statistikkResultat: StatistikkResultat
    get() = when (this) {
        EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET -> StatistikkResultat.TRUKKET
        EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST -> StatistikkResultat.AVVIST
    }

private val ReturArsak.statistikkBegrunnelse: String
    get() = when (this) {
        ReturArsak.FEIL_REGELFORSTAELSE -> "FEIL_LOVANVENDELSE"
        ReturArsak.FEIL_FAKTA -> "FEIL_FAKTUM"
        ReturArsak.ANNET -> "ANNET"
    }

/**
 * Det projeksjonen vet om én behandling. Tildelings-event-id-ene, versjonen og innstilt-av finnes
 * bare for å speile vaktene i handlerne.
 */
@OptIn(ExperimentalTime::class)
data class BehandlingTilstand(
    val mottattTid: Instant,
    val ansvarligEnhet: String? = null,
    val sakId: String? = null,
    val saksnummer: String? = null,
    val fnr: String? = null,
    val registrertTid: Instant? = null,
    val forventetOppstartTid: LocalDate? = null,
    val ferdigbehandletTid: Instant? = null,
    val status: StatistikkStatus? = null,
    val resultat: StatistikkResultat? = null,
    val resultatBegrunnelse: String? = null,
    val manuell: Boolean = false,
    val saksbehandler: String? = null,
    val tildelingEventId: Long? = null,
    val beslutter: String? = null,
    val beslutterTildelingEventId: Long? = null,
    val forelopigVedtakVersjon: Int = 0,
    val forelopigUtfall: ForelopigUtfall? = null,
    val innstiltAvIdent: String? = null,
    val arrangorOrgnr: String? = null,
    val estimertAntallTimer: Int? = null,
    val estimertKostnad: Int? = null,
    val ekspertVirksomhetOrgnr: String? = null,
    val ekspertUtdanning: String? = null,
    val ekspertKompetanse: String? = null,
    val innvilgetBelop: Int? = null,
    val tiltaksperiodeFra: LocalDate? = null,
    val tiltaksperiodeTil: LocalDate? = null,
    val adressebeskyttetVedOpprettelse: Boolean = false,
) {
    /** Statusen på `sak.status` som handlerne ser. */
    val saksstatus: Saksstatus?
        get() = when (status) {
            null -> null
            StatistikkStatus.REGISTRERT -> Saksstatus.OPPRETTET
            StatistikkStatus.UNDER_BEHANDLING, StatistikkStatus.UNDERKJENT_BESLUTTER -> Saksstatus.UNDER_BEHANDLING
            StatistikkStatus.TIL_BESLUTNING -> Saksstatus.TIL_BESLUTNING
            StatistikkStatus.AVSLUTTET -> when (resultat) {
                null -> null
                StatistikkResultat.INNVILGET, StatistikkResultat.DELVIS_INNVILGET -> Saksstatus.INNVILGET
                StatistikkResultat.AVSLATT -> Saksstatus.AVSLATT
                StatistikkResultat.TRUKKET -> Saksstatus.SOKNAD_TRUKKET
                StatistikkResultat.AVVIST -> Saksstatus.SOKNAD_AVVIST
            }
        }

    fun erNyereTildeling(eventId: Long) = tildelingEventId == null || tildelingEventId < eventId

    fun beslutningHindring(forelopigVedtakVersjon: Int, fattetAvIdent: String?) = beslutningHindring(
        status = saksstatus ?: Saksstatus.OPPRETTET,
        siste = if (this.forelopigVedtakVersjon > 0 && forelopigUtfall != null && innstiltAvIdent != null) {
            SisteForelopigVedtakRef(
                id = this.forelopigVedtakVersjon.toLong(),
                versjon = this.forelopigVedtakVersjon,
                utfall = forelopigUtfall,
                innstiltAvIdent = innstiltAvIdent,
            )
        } else null,
        forelopigVedtakVersjon = forelopigVedtakVersjon,
        fattetAvIdent = fattetAvIdent,
    )

    /** Feltene i meldingen som avgjør om hendelsen er relevant, før maskering. Null før saken er registrert. */
    fun meldingsinnhold(): Meldingsinnhold? {
        val sakId = sakId ?: return null
        val saksnummer = saksnummer ?: return null
        val fnr = fnr ?: return null
        val registrertTid = registrertTid ?: return null
        val status = status ?: return null

        return Meldingsinnhold(
            sakId = sakId,
            saksnummer = saksnummer,
            fnr = fnr,
            mottattTid = mottattTid,
            registrertTid = registrertTid,
            ferdigbehandletTid = ferdigbehandletTid,
            forventetOppstartTid = forventetOppstartTid,
            status = status,
            resultat = resultat,
            resultatBegrunnelse = resultatBegrunnelse,
            metode = if (manuell) BehandlingMetode.MANUELL else BehandlingMetode.AUTOMATISK,
            opprettetAv = SaksbehandlingsstatistikkProjection.VEDTAKSLOESNING_NAVN,
            saksbehandler = saksbehandler,
            ansvarligBeslutter = beslutter,
            ansvarligEnhet = ansvarligEnhet,
        )
    }

    fun startdato(): LocalDate = checkNotNull(tiltaksperiodeFra) { "Sak $sakId er innvilget uten tiltaksperiode" }

    /** Deltakelsen etter et innvilget vedtak. */
    fun deltakelsesinnhold(
        status: EkspertbistandDeltakelseMelding.Status,
        arsak: DeltakelseArsak,
        hendelseTid: Instant,
    ): Deltakelsesinnhold =
        Deltakelsesinnhold(
            sakId = checkNotNull(sakId),
            saksnummer = checkNotNull(saksnummer),
            fnr = checkNotNull(fnr),
            arrangorOrgnr = checkNotNull(arrangorOrgnr),
            startdato = startdato(),
            sluttdato = checkNotNull(tiltaksperiodeTil) { "Sak $sakId er innvilget uten tiltaksperiode" },
            status = status,
            arsak = arsak,
            opprettetTid = checkNotNull(ferdigbehandletTid),
            hendelseTid = hendelseTid,
            innvilgetBelop = innvilgetBelop,
            estimertAntallTimer = estimertAntallTimer,
            estimertKostnad = estimertKostnad,
            ekspertVirksomhetOrgnr = ekspertVirksomhetOrgnr,
            ekspertUtdanning = ekspertUtdanning,
            ekspertKompetanse = ekspertKompetanse,
        )
}

@OptIn(ExperimentalTime::class)
data class Meldingsinnhold(
    val sakId: String,
    val saksnummer: String,
    val fnr: String,
    val mottattTid: Instant,
    val registrertTid: Instant,
    val ferdigbehandletTid: Instant?,
    val forventetOppstartTid: LocalDate?,
    val status: StatistikkStatus,
    val resultat: StatistikkResultat?,
    val resultatBegrunnelse: String?,
    val metode: BehandlingMetode,
    val opprettetAv: String,
    val saksbehandler: String?,
    val ansvarligBeslutter: String?,
    val ansvarligEnhet: String?,
) {
    /**
     * Meldingen ved adressebeskyttelse (kode 6 eller 7): felt som kan avsløre hvor personen bor, blir `-5`.
     * Viewet viser aldri adressebeskyttede behandlinger, så dette er et ekstra vern i rådatatabellen.
     */
    fun maskert(): Meldingsinnhold {
        fun masker(verdi: String?) = verdi?.let { SaksbehandlingsstatistikkProjection.MASKERT }
        return copy(
            opprettetAv = SaksbehandlingsstatistikkProjection.MASKERT,
            saksbehandler = masker(saksbehandler),
            ansvarligBeslutter = masker(ansvarligBeslutter),
            ansvarligEnhet = masker(ansvarligEnhet),
        )
    }
}

@OptIn(ExperimentalTime::class)
data class Deltakelsesinnhold(
    val sakId: String,
    val saksnummer: String,
    val fnr: String,
    val arrangorOrgnr: String,
    val startdato: LocalDate,
    val sluttdato: LocalDate,
    val status: EkspertbistandDeltakelseMelding.Status,
    val arsak: DeltakelseArsak,
    val opprettetTid: Instant,
    val hendelseTid: Instant,
    val innvilgetBelop: Int?,
    val estimertAntallTimer: Int?,
    val estimertKostnad: Int?,
    val ekspertVirksomhetOrgnr: String?,
    val ekspertUtdanning: String?,
    val ekspertKompetanse: String?,
) {
    /** Som [Meldingsinnhold.maskert]: orgnumrene kan avsløre hvor personen bor. Viewet viser dem aldri. */
    fun maskert() = copy(
        arrangorOrgnr = SaksbehandlingsstatistikkProjection.MASKERT,
        ekspertVirksomhetOrgnr = ekspertVirksomhetOrgnr?.let { SaksbehandlingsstatistikkProjection.MASKERT },
    )
}

/**
 * Om deltakeren hadde adressebeskyttelse da saken ble opprettet. Holder hele behandlingen utenfor viewet, uansett hva
 * PDL sier senere.
 */
internal fun EventData.SakOpprettet.adressebeskyttetVedOpprettelse(): Boolean = adressebeskyttelse != null

/** Søknaden lagrer beløpet som tekst. Frontend godtar desimaler, så beløpet rundes av til hele kroner. */
private fun heleKroner(estimertKostnad: String): Int =
    checkNotNull(estimertKostnad.trim().toBigDecimalOrNull()) { "estimertKostnad i søknaden er ikke et tall" }
        .setScale(0, RoundingMode.HALF_UP)
        .intValueExact()
