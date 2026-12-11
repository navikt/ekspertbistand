package no.nav.ekspertbistand.saksbehandling

import no.nav.ekspertbistand.entraproxy.Enhet
import no.nav.ekspertbistand.infrastruktur.AzureAdPrincipal
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
internal fun principal(navIdent: String, vararg roller: Role) = AzureAdPrincipal(
    navIdent = navIdent,
    navn = "Navn $navIdent",
    epost = null,
    gjeldendeEnhet = Enhet("1234", "Nav Test"),
    groups = roller.map { it.groupId },
    enheter = listOf(Enhet("1234", "Nav Test")),
    berikelseUpdatedAt = Instant.parse("2026-01-01T00:00:00Z"),
    subjectToken = "token",
)

@OptIn(ExperimentalTime::class)
class OppgavetypeTest {

    @Test
    fun `oppgavetype per status`() {
        assertEquals(
            mapOf(
                Saksstatus.OPPRETTET to Oppgavetype.SOKNAD,
                Saksstatus.UNDER_BEHANDLING to Oppgavetype.SOKNAD,
                Saksstatus.TIL_BESLUTNING to Oppgavetype.SOKNAD_BESLUTTER,
                Saksstatus.INNVILGET to null,
                Saksstatus.AVSLATT to null,
                Saksstatus.AVSLUTTET to null,
                Saksstatus.SOKNAD_TRUKKET to null,
                Saksstatus.SOKNAD_AVVIST to null,
            ),
            Saksstatus.entries.associateWith { oppgavetype(it, harRetur = false) },
        )
    }

    @Test
    fun `retur gir SOKNAD_RETUR bare under behandling`() {
        assertEquals(
            mapOf(
                Saksstatus.OPPRETTET to Oppgavetype.SOKNAD,
                Saksstatus.UNDER_BEHANDLING to Oppgavetype.SOKNAD_RETUR,
                Saksstatus.TIL_BESLUTNING to Oppgavetype.SOKNAD_BESLUTTER,
                Saksstatus.INNVILGET to null,
                Saksstatus.AVSLATT to null,
                Saksstatus.AVSLUTTET to null,
                Saksstatus.SOKNAD_TRUKKET to null,
                Saksstatus.SOKNAD_AVVIST to null,
            ),
            Saksstatus.entries.associateWith { oppgavetype(it, harRetur = true) },
        )
    }

    @Test
    fun `rolle per oppgavetype`() {
        assertEquals(
            mapOf(
                Oppgavetype.SOKNAD to Role.SAKSBEHANDLER,
                Oppgavetype.SOKNAD_RETUR to Role.SAKSBEHANDLER,
                Oppgavetype.SOKNAD_BESLUTTER to Role.BESLUTTER,
                Oppgavetype.REFUSJON to Role.SAKSBEHANDLER,
                Oppgavetype.REFUSJON_RETUR to Role.SAKSBEHANDLER,
                Oppgavetype.REFUSJON_BESLUTTER to Role.BESLUTTER,
                Oppgavetype.SLUTTRAPPORT to Role.SAKSBEHANDLER,
            ),
            Oppgavetype.entries.associateWith { it.rolle },
        )
    }

    private val refusjonMottatt = Instant.parse("2026-11-01T10:00:00Z")
    private val sluttrapportMottatt = Instant.parse("2026-11-02T10:00:00Z")
    private val krav = Refusjonsinnsending(mottatt = refusjonMottatt, kontrollert = false, harRetur = false)
    private val innsendinger = MottatteInnsendinger(
        refusjonskrav = krav,
        sluttrapport = sluttrapportMottatt,
        sluttrapportBekreftet = false,
        refusjonTilBeslutning = null,
    )

    private fun oppgaverForInnsendinger(innsendinger: MottatteInnsendinger) =
        oppgaver(Saksstatus.INNVILGET, KildeTilBehandling.EKSPERTBISTAND, harRetur = false, innsendinger)

    @Test
    fun `bare én innsending gir én oppgave for den`() {
        assertEquals(
            listOf(Oppgave(Oppgavetype.REFUSJON, refusjonMottatt)),
            oppgaverForInnsendinger(innsendinger.copy(sluttrapport = null)),
        )
        assertEquals(
            listOf(Oppgave(Oppgavetype.SLUTTRAPPORT, sluttrapportMottatt)),
            oppgaverForInnsendinger(innsendinger.copy(refusjonskrav = null)),
        )
    }

    @Test
    fun `begge mottatt gir én oppgave for den som kom først`() {
        assertEquals(listOf(Oppgave(Oppgavetype.REFUSJON, refusjonMottatt)), oppgaverForInnsendinger(innsendinger))
        val kravSist = krav.copy(mottatt = Instant.parse("2026-11-03T10:00:00Z"))
        assertEquals(
            listOf(Oppgave(Oppgavetype.SLUTTRAPPORT, sluttrapportMottatt)),
            oppgaverForInnsendinger(innsendinger.copy(refusjonskrav = kravSist)),
        )
    }

    @Test
    fun `like tidspunkter gir sluttrapporten`() {
        assertEquals(
            listOf(Oppgave(Oppgavetype.SLUTTRAPPORT, sluttrapportMottatt)),
            oppgaverForInnsendinger(innsendinger.copy(refusjonskrav = krav.copy(mottatt = sluttrapportMottatt))),
        )
    }

    @Test
    fun `kontrollert krav venter på bekreftet sluttrapport`() {
        val kontrollert = krav.copy(kontrollert = true)
        assertEquals(
            emptyList(),
            oppgaverForInnsendinger(innsendinger.copy(refusjonskrav = kontrollert, sluttrapport = null)),
        )
        assertEquals(
            listOf(Oppgave(Oppgavetype.SLUTTRAPPORT, sluttrapportMottatt)),
            oppgaverForInnsendinger(innsendinger.copy(refusjonskrav = kontrollert)),
        )
        assertEquals(
            listOf(Oppgave(Oppgavetype.REFUSJON, refusjonMottatt)),
            oppgaverForInnsendinger(
                innsendinger.copy(refusjonskrav = kontrollert, sluttrapport = null, sluttrapportBekreftet = true),
            ),
        )
    }

    @Test
    fun `kontrollert krav med retur og bekreftet sluttrapport gir REFUSJON_RETUR`() {
        assertEquals(
            listOf(Oppgave(Oppgavetype.REFUSJON_RETUR, refusjonMottatt)),
            oppgaverForInnsendinger(
                innsendinger.copy(
                    refusjonskrav = krav.copy(kontrollert = true, harRetur = true),
                    sluttrapport = null,
                    sluttrapportBekreftet = true,
                ),
            ),
        )
    }

    @Test
    fun `retur på søknaden påvirker ikke refusjonsoppgaven`() {
        assertEquals(
            listOf(Oppgave(Oppgavetype.REFUSJON, refusjonMottatt)),
            oppgaver(Saksstatus.INNVILGET, KildeTilBehandling.EKSPERTBISTAND, harRetur = true, innsendinger.copy(sluttrapport = null)),
        )
    }

    @Test
    fun `refusjonskrav til beslutning gir REFUSJON_BESLUTTER, ikke REFUSJON`() {
        val tilBeslutning = RefusjonTilBeslutning(
            mottatt = refusjonMottatt,
            beslutterIdent = null,
            beslutterNavn = null,
            innstiltAvIdent = "A1",
        )
        assertEquals(
            listOf(Oppgave(Oppgavetype.SLUTTRAPPORT, sluttrapportMottatt), Oppgave(Oppgavetype.REFUSJON_BESLUTTER, refusjonMottatt)),
            oppgaver(
                Saksstatus.INNVILGET, KildeTilBehandling.EKSPERTBISTAND, harRetur = false,
                innsendinger.copy(refusjonskrav = null, refusjonTilBeslutning = tilBeslutning),
            ),
        )
        assertEquals(
            emptyList(),
            oppgaver(
                Saksstatus.INNVILGET, KildeTilBehandling.ARENA, harRetur = false,
                MottatteInnsendinger(
                    refusjonskrav = null,
                    sluttrapport = null,
                    sluttrapportBekreftet = true,
                    refusjonTilBeslutning = tilBeslutning,
                ),
            ),
        )
    }

    @Test
    fun `refusjon til beslutning gjelder ikke søknaden`() {
        assertFalse(Oppgavetype.REFUSJON_BESLUTTER.gjelderSoknad)
    }

    @Test
    fun `uten innsending, utenfor innvilget eller fra Arena gir søknadsoppgaven som før`() {
        KildeTilBehandling.entries.forEach { kilde ->
            listOf(true, false).forEach { harRetur ->
                Saksstatus.entries.forEach { status ->
                    val forventet = listOfNotNull(oppgavetype(status, harRetur)?.let { Oppgave(it, mottatt = null) })
                    assertEquals(
                        forventet,
                        oppgaver(status, kilde, harRetur, MottatteInnsendinger.INGEN),
                        "kilde=$kilde status=$status harRetur=$harRetur",
                    )
                    if (kilde == KildeTilBehandling.ARENA || status != Saksstatus.INNVILGET) {
                        assertEquals(
                            forventet,
                            oppgaver(status, kilde, harRetur, innsendinger),
                            "med innsendinger: kilde=$kilde status=$status harRetur=$harRetur",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `harOppgaveFor følger rollen`() {
        val saksbehandler = principal("A1", Role.SAKSBEHANDLER)
        val beslutter = principal("A2", Role.BESLUTTER)
        val begge = principal("A3", Role.SAKSBEHANDLER, Role.BESLUTTER)

        assertTrue(harOppgaveFor(Oppgavetype.SOKNAD, saksbehandler))
        assertFalse(harOppgaveFor(Oppgavetype.SOKNAD_BESLUTTER, saksbehandler))
        assertFalse(harOppgaveFor(Oppgavetype.SOKNAD, beslutter))
        assertTrue(harOppgaveFor(Oppgavetype.SOKNAD_BESLUTTER, beslutter))
        assertTrue(harOppgaveFor(Oppgavetype.SOKNAD, begge))
        assertTrue(harOppgaveFor(Oppgavetype.SOKNAD_BESLUTTER, begge))
        assertFalse(harOppgaveFor(null, begge))
        assertTrue(harOppgaveFor(Oppgavetype.REFUSJON, saksbehandler))
        assertFalse(harOppgaveFor(Oppgavetype.SLUTTRAPPORT, beslutter))
        assertTrue(harOppgaveFor(Oppgavetype.REFUSJON_BESLUTTER, beslutter))
        assertFalse(harOppgaveFor(Oppgavetype.REFUSJON_BESLUTTER, saksbehandler))
    }
}
