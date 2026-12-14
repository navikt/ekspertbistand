package no.nav.ekspertbistand.saksbehandling

import kotlinx.serialization.Serializable
import no.nav.ekspertbistand.infrastruktur.AzureAdPrincipal
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Oppgaven saken venter på. Utledes av status og innsendinger, se `specifications/listevisning.md`
 * og `specifications/oversikt_refusjon_sluttrapport.md`.
 */
@Serializable
enum class Oppgavetype {
    SOKNAD,
    SOKNAD_RETUR,
    SOKNAD_BESLUTTER,
    REFUSJON,
    REFUSJON_RETUR,
    REFUSJON_BESLUTTER,
    SLUTTRAPPORT,
}

/**
 * Rollen som utfører oppgaven. Styrer hvem som kan tildeles saken, og hvem saksdetaljen viser.
 * Speiles av `rolleForOppgave` i frontend.
 */
val Oppgavetype.rolle: Role
    get() = when (this) {
        Oppgavetype.SOKNAD,
        Oppgavetype.SOKNAD_RETUR,
        Oppgavetype.REFUSJON,
        Oppgavetype.REFUSJON_RETUR,
        Oppgavetype.SLUTTRAPPORT -> Role.SAKSBEHANDLER
        Oppgavetype.SOKNAD_BESLUTTER, Oppgavetype.REFUSJON_BESLUTTER -> Role.BESLUTTER
    }

/**
 * Om oppgaven gjelder søknaden. Da viser listen beslutteren på saken. Refusjonskravet har sin egen
 * beslutter, som listen viser på [Oppgavetype.REFUSJON_BESLUTTER]-rader. Sluttrapport har ingen beslutter.
 */
val Oppgavetype.gjelderSoknad: Boolean
    get() = when (this) {
        Oppgavetype.SOKNAD, Oppgavetype.SOKNAD_RETUR, Oppgavetype.SOKNAD_BESLUTTER -> true
        Oppgavetype.REFUSJON,
        Oppgavetype.REFUSJON_RETUR,
        Oppgavetype.REFUSJON_BESLUTTER,
        Oppgavetype.SLUTTRAPPORT -> false
    }

/**
 * Null betyr at saken ikke har noen oppgave. [harRetur] er om saken har en rad i `sak_retur`.
 * En sak er bare `UNDER_BEHANDLING` med retur etter at beslutter har sendt den tilbake.
 */
fun oppgavetype(status: Saksstatus, harRetur: Boolean): Oppgavetype? = when (status) {
    Saksstatus.OPPRETTET -> Oppgavetype.SOKNAD
    Saksstatus.UNDER_BEHANDLING -> if (harRetur) Oppgavetype.SOKNAD_RETUR else Oppgavetype.SOKNAD
    Saksstatus.TIL_BESLUTNING -> Oppgavetype.SOKNAD_BESLUTTER
    Saksstatus.INNVILGET, Saksstatus.AVSLATT, Saksstatus.AVSLUTTET, Saksstatus.SOKNAD_TRUKKET, Saksstatus.SOKNAD_AVVIST -> null
}

/**
 * Innsendingene saken venter på. [refusjonskrav] er nyeste krav når det har status `MOTTATT` eller
 * `KONTROLLERT`. [sluttrapport] er når nyeste sluttrapport kom, hvis den har status `MOTTATT`.
 * [sluttrapportBekreftet] er om nyeste sluttrapport har status `BEKREFTET`.
 * [refusjonTilBeslutning] er nyeste refusjonskrav når det har status `TIL_BESLUTNING`.
 */
@OptIn(ExperimentalTime::class)
data class MottatteInnsendinger(
    val refusjonskrav: Refusjonsinnsending?,
    val sluttrapport: Instant?,
    val sluttrapportBekreftet: Boolean,
    val refusjonTilBeslutning: RefusjonTilBeslutning?,
) {
    companion object {
        val INGEN = MottatteInnsendinger(
            refusjonskrav = null,
            sluttrapport = null,
            sluttrapportBekreftet = false,
            refusjonTilBeslutning = null,
        )
    }
}

/**
 * Nyeste refusjonskrav som saksbehandler skal kontrollere eller vurdere. [mottatt] er når arbeidsgiver
 * sendte kravet. [kontrollert] er om status er `KONTROLLERT`. [harRetur] er om kravet har vært i retur.
 */
@OptIn(ExperimentalTime::class)
data class Refusjonsinnsending(
    val mottatt: Instant,
    val kontrollert: Boolean,
    val harRetur: Boolean,
)

/**
 * Nyeste refusjonskrav som venter på beslutter. [mottatt] er når arbeidsgiver sendte kravet.
 * [innstiltAvIdent] er fra siste foreløpige vurdering, og null hvis den mangler.
 * Se `specifications/godkjenn_refusjonskrav.md`.
 */
@OptIn(ExperimentalTime::class)
data class RefusjonTilBeslutning(
    val mottatt: Instant,
    val beslutterIdent: String?,
    val beslutterNavn: String?,
    val innstiltAvIdent: String?,
)

/** [mottatt] er når innsendingen kom. Null for søknadsoppgaver, der søknaden gir datoen. */
@OptIn(ExperimentalTime::class)
data class Oppgave(val type: Oppgavetype, val mottatt: Instant?)

/**
 * Oppgavene saken venter på. En innvilget sak fra ny løsning får høyst én saksbehandleroppgave for
 * innsendingene, og [Oppgavetype.REFUSJON_BESLUTTER] når nyeste refusjonskrav er til beslutning.
 * Arena-saker behandles i Arena og får ikke disse oppgavene. Ellers er det søknadsoppgaven fra
 * [oppgavetype], eller ingen. Se `specifications/kontroll_refusjonskrav_oppgaver.md`.
 */
@OptIn(ExperimentalTime::class)
fun oppgaver(
    status: Saksstatus,
    kilde: KildeTilBehandling,
    harRetur: Boolean,
    innsendinger: MottatteInnsendinger,
): List<Oppgave> {
    val fraInnsendinger = when (kilde) {
        KildeTilBehandling.ARENA -> emptyList()
        KildeTilBehandling.EKSPERTBISTAND ->
            if (status != Saksstatus.INNVILGET) emptyList()
            else listOfNotNull(
                saksbehandleroppgaveForInnsendinger(innsendinger),
                innsendinger.refusjonTilBeslutning?.let { Oppgave(Oppgavetype.REFUSJON_BESLUTTER, it.mottatt) },
            )
    }
    if (fraInnsendinger.isNotEmpty()) return fraInnsendinger
    return listOfNotNull(oppgavetype(status, harRetur)?.let { Oppgave(it, mottatt = null) })
}

/**
 * Den ene innsendingen saksbehandler kan behandle nå. Et kontrollert krav venter på bekreftet
 * sluttrapport. Er både sluttrapport og krav mottatt, er den som kom først oppgaven. Ved likt
 * tidspunkt vinner sluttrapporten.
 */
@OptIn(ExperimentalTime::class)
private fun saksbehandleroppgaveForInnsendinger(innsendinger: MottatteInnsendinger): Oppgave? {
    val sluttrapport = innsendinger.sluttrapport
    val krav = innsendinger.refusjonskrav
        ?.takeIf { !it.kontrollert || innsendinger.sluttrapportBekreftet }
    val refusjon = krav?.let {
        Oppgave(if (it.harRetur) Oppgavetype.REFUSJON_RETUR else Oppgavetype.REFUSJON, it.mottatt)
    }
    return when {
        sluttrapport == null -> refusjon
        krav != null && krav.mottatt < sluttrapport -> refusjon
        else -> Oppgave(Oppgavetype.SLUTTRAPPORT, sluttrapport)
    }
}

/**
 * Om saken har en oppgave for en rolle [principal] har, uansett hvem som er tildelt saken.
 * Kolleger skal kunne se og overta hverandres saker.
 */
fun harOppgaveFor(oppgavetype: Oppgavetype?, principal: AzureAdPrincipal): Boolean =
    oppgavetype != null && principal.harRolle(oppgavetype.rolle)
