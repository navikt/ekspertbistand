package no.nav.ekspertbistand.statistikk

import com.google.cloud.bigquery.Field
import com.google.cloud.bigquery.Schema
import kotlinx.datetime.LocalDate
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.event.EventData.SoknadAvsluttetUtenVedtak
import no.nav.ekspertbistand.event.EventQueue
import no.nav.ekspertbistand.event.TestEventData
import no.nav.ekspertbistand.event.domain.VedtakDomain
import no.nav.ekspertbistand.event.publishEventQueue
import no.nav.ekspertbistand.event.projections.ProjectionBuilderState
import no.nav.ekspertbistand.infrastruktur.TestDatabase
import no.nav.ekspertbistand.saksbehandling.Adressebeskyttelse
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.ReturArsak
import no.nav.ekspertbistand.saksbehandling.Saksstatus
import no.nav.ekspertbistand.event.domain.SoknadDomainV1
import no.nav.ekspertbistand.event.domain.TiltaksgjennomforingAvsluttetArsakDomain
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.util.*
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class SaksbehandlingsstatistikkProjectionTest {

    private lateinit var testDb: TestDatabase
    private lateinit var projection: SaksbehandlingsstatistikkProjection
    private val rader = mutableListOf<SaksbehandlingsstatistikkRad>()
    private val deltakelser = mutableListOf<TiltaksdeltakelseRad>()
    private val adressebeskyttede = mutableSetOf<String>()
    private val registrerte = mutableListOf<String>()
    private var pdlFeil: Exception? = null
    private val start = Instant.fromEpochSeconds(Clock.System.now().epochSeconds)
    private val saksbehandler = "Z111111"
    private val beslutter = "Z222222"
    private val periodeFra = LocalDate(2026, 11, 1)
    private val periodeTil = LocalDate(2027, 1, 31)

    @BeforeTest
    fun setup() {
        testDb = TestDatabase.isolert()
        projection = SaksbehandlingsstatistikkProjection(
            database = testDb.config.jdbcDatabase,
            skriver = object : SaksbehandlingsstatistikkSkriver {
                override fun skriv(rad: SaksbehandlingsstatistikkRad) {
                    rader += rad
                }

                override fun skriv(rad: TiltaksdeltakelseRad) {
                    deltakelser += rad
                }
            },
            adressebeskyttelse = { fnr ->
                pdlFeil?.let { throw it }
                fnr in adressebeskyttede
            },
            adressebeskyttede = object : AdressebeskyttedeBehandlinger {
                override fun registrer(behandlingIder: Collection<String>) {
                    registrerte += behandlingIder
                }

                override fun utenAdressebeskyttelse() = emptyMap<String, String>()
            },
        )
    }

    @AfterTest
    fun teardown() {
        testDb.close()
    }

    @Test
    fun `livslop med retur fra beslutter gir en melding per relevant hendelse`() = medDb {
        val soknad = soknad()
        val sak = registrer(soknad, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        publishAndFinalize(forelopigVedtak(soknad, ForelopigUtfall.INNVILGE_REDUSERT, tid(2), belop = 5000))
        publishAndFinalize(tildeltBeslutter(soknad, beslutter, tid(3)))
        publishAndFinalize(retur(soknad, versjon = 1, tid(4)))
        publishAndFinalize(forelopigVedtak(soknad, ForelopigUtfall.INNVILGE_REDUSERT, tid(5), belop = 6000))
        publishAndFinalize(vedtak(soknad, versjon = 2, Saksstatus.INNVILGET, beslutter, tid(6)))
        pollAlt()

        val meldinger = meldinger(soknad)
        assertEquals(
            listOf(
                listOf("REGISTRERT", null, null, "AUTOMATISK", null, null),
                listOf("UNDER_BEHANDLING", null, null, "MANUELL", saksbehandler, null),
                listOf("TIL_BESLUTNING", "DELVIS_INNVILGET", null, "MANUELL", saksbehandler, null),
                listOf("TIL_BESLUTNING", "DELVIS_INNVILGET", null, "MANUELL", saksbehandler, beslutter),
                listOf("UNDERKJENT_BESLUTTER", null, "FEIL_FAKTUM,FEIL_LOVANVENDELSE", "MANUELL", saksbehandler, beslutter),
                listOf("TIL_BESLUTNING", "DELVIS_INNVILGET", null, "MANUELL", saksbehandler, beslutter),
                listOf("AVSLUTTET", "DELVIS_INNVILGET", null, "MANUELL", saksbehandler, beslutter),
            ),
            meldinger.map {
                listOf(
                    it.behandlingStatus, it.behandlingResultat, it.resultatBegrunnelse,
                    it.behandlingMetode, it.saksbehandler, it.ansvarligBeslutter,
                )
            },
        )

        val forste = meldinger.first()
        assertEquals(soknad.id, forste.behandlingId)
        assertEquals(soknad.ansatt.fnr, forste.fnr)
        assertEquals("0315", forste.ansvarligEnhet)
        assertEquals(soknad.behovForBistand.startdato, forste.forventetOppstartTid)
        assertTrue(forste.mottattTid <= forste.registrertTid)
        assertEquals(forste.registrertTid, forste.hendelseTid)
        assertEquals(tid(6), meldinger.last().ferdigbehandletTid)
        assertEquals(meldinger.map { it.sekvensnummer }.sorted(), meldinger.map { it.sekvensnummer })
        assertEquals(listOf(sak.sakId), meldinger.map { it.sakId }.distinct())
        assertEquals(listOf(sak.saksnummer), meldinger.map { it.sakNummer }.distinct())

        val deltakelse = deltakelser(soknad).single()
        assertEquals(sak.sakId, deltakelse.deltakelseId)
        assertEquals(sak.saksnummer, deltakelse.saksnummer)
        assertEquals(soknad.id, deltakelse.behandlingId)
        assertEquals("EKSPERTBISTAND", deltakelse.tiltakskode)
        assertEquals(soknad.virksomhet.virksomhetsnummer, deltakelse.arrangorOrgnr)
        assertEquals(periodeFra, deltakelse.startdato)
        assertEquals(periodeTil, deltakelse.sluttdato)
        assertEquals("VEDTAK_FATTET", deltakelse.arsak)
        assertEquals(tid(6), deltakelse.opprettetTid)
        assertEquals(tid(6), deltakelse.hendelseTid)
        assertEquals(6000, deltakelse.innvilgetBelop)
        assertEquals(12, deltakelse.estimertAntallTimer)
        assertEquals(9000, deltakelse.estimertKostnad)
        assertEquals(meldinger.last().sekvensnummer, deltakelse.sekvensnummer)
        assertEquals(emptyList(), registrerte)
    }

    @Test
    fun `startstatus for deltakelsen regnes fra vedtaksdatoen i norsk tid`() = medDb {
        listOf(
            Instant.parse("2026-10-31T22:59:00Z") to "KLAR_FOR_OPPSTART",
            Instant.parse("2026-10-31T23:00:00Z") to "GJENNOMFORES",
        ).forEach { (vedtakstidspunkt, forventet) ->
            val soknad = soknad()
            registrer(soknad, enhet = "0315")
            innvilg(soknad, vedtakstidspunkt)
            pollAlt()

            assertEquals(listOf(forventet), deltakelser(soknad).map { it.status }, vedtakstidspunkt.toString())
        }
    }

    @Test
    fun `avslag gir ingen deltakelse`() = medDb {
        val soknad = soknad()
        registrer(soknad, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        publishAndFinalize(forelopigVedtak(soknad, ForelopigUtfall.AVSLAA, tid(2)))
        publishAndFinalize(tildeltBeslutter(soknad, beslutter, tid(3)))
        publishAndFinalize(vedtak(soknad, versjon = 1, Saksstatus.AVSLATT, beslutter, tid(4)))
        pollAlt()

        assertEquals("AVSLUTTET", meldinger(soknad).last().behandlingStatus)
        assertEquals(emptyList(), deltakelser(soknad))
    }

    @Test
    fun `avsluttet tiltaksgjennomforing gir AVSLUTTET med aarsak og ingen ny saksbehandlingsrad`() = medDb {
        TiltaksgjennomforingAvsluttetArsakDomain.entries.forEach { arsak ->
            val soknad = soknad()
            val sak = registrer(soknad, enhet = "0315")
            innvilg(soknad, Instant.parse("2026-10-15T09:00:00Z"))
            pollAlt()
            val saksbehandlingsrader = meldinger(soknad).size

            publishAndFinalize(avsluttet(soknad, sak, arsak, Instant.parse("2027-02-01T06:00:00Z")))
            pollAlt()

            assertEquals(saksbehandlingsrader, meldinger(soknad).size)
            val (vedtatt, avsluttet) = deltakelser(soknad)
            assertEquals("AVSLUTTET", avsluttet.status)
            assertEquals(arsak.name, avsluttet.arsak)
            assertEquals(Instant.parse("2027-02-01T06:00:00Z"), avsluttet.hendelseTid)
            assertEquals(vedtatt.copy(status = "", arsak = "", hendelseTid = start, sekvensnummer = 0, meldingTid = start),
                avsluttet.copy(status = "", arsak = "", hendelseTid = start, sekvensnummer = 0, meldingTid = start))
        }
    }

    @Test
    fun `avsluttet tiltaksgjennomforing uten innvilget vedtak stopper projeksjonen`() {
        val soknad = soknad()
        medDb {
            val sak = registrer(soknad, enhet = "0315")
            publishAndFinalize(avsluttet(soknad, sak, TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT, tid(1)))
        }

        val feil = assertFailsWith<Exception> { pollAlt() }
        assertIs<IllegalStateException>(feil.cause)
        assertEquals(emptyList(), deltakelser(soknad))
    }

    @Test
    fun `tidligere eventer projeksjonen ikke bruker leses ikke, selv om de ikke kan deserialiseres lenger`() = medDb {
        val soknad = soknad()
        val sak = registrer(soknad, enhet = "0315")
        innvilg(soknad, Instant.parse("2026-10-15T09:00:00Z"))
        val refusjon = TestEventData.refusjonskravGodkjent.let {
            it.copy(sakId = sak.sakId, soknadId = soknad.id!!, sak = it.sak.copy(sakId = sak.sakId))
        }
        val refusjonId = publishAndFinalize(refusjon).id
        pollAlt()
        // Som en rad skrevet før eventen fikk påkrevde felt.
        exec("UPDATE event_log SET event_json = (event_json::jsonb - 'brev' - 'sak')::json WHERE id = $refusjonId")

        publishAndFinalize(avsluttet(soknad, sak, TiltaksgjennomforingAvsluttetArsakDomain.SLUTTDATO_PASSERT, tid(10)))
        pollAlt()

        assertEquals(2, deltakelser(soknad).size)
        assertEquals("AVSLUTTET", deltakelser(soknad).last().status)
    }

    @Test
    fun `rader til BigQuery passer med skjemaene`() = medDb {
        val soknad = soknad()
        registrer(soknad, enhet = "0315")
        innvilg(soknad, tid(5))
        pollAlt()

        fun assertPasser(verdier: Map<String, Any>, skjema: Schema) {
            val felt = skjema.fields.associateBy { it.name }
            assertEquals(emptySet(), verdier.keys - felt.keys)
            assertEquals(
                emptyList(),
                felt.values.filter { it.mode == Field.Mode.REQUIRED && it.name !in verdier }.map { it.name },
            )
            assertTrue((verdier["hendelse_tid"] as String).endsWith("Z"))
        }

        val verdier = meldinger(soknad).first().tilBigQuery()
        assertPasser(verdier, skjema)
        assertEquals(soknad.behovForBistand.startdato.toString(), verdier["forventet_oppstart_tid"])
        assertNull(verdier["saksbehandler"])

        val deltakelse = deltakelser(soknad).single().tilBigQuery()
        assertPasser(deltakelse, deltakelseSkjema)
        assertEquals(periodeFra.toString(), deltakelse["startdato"])
    }

    @Test
    fun `estimert kostnad med desimaler rundes av til hele kroner`() = medDb {
        val soknad = soknad().let { it.copy(behovForBistand = it.behovForBistand.copy(estimertKostnad = " 1500.5 ")) }
        registrer(soknad, enhet = "0315")
        innvilg(soknad, tid(5))
        pollAlt()

        assertEquals(1501, deltakelser(soknad).single().estimertKostnad)
    }

    @Test
    fun `ekspertens kompetanse blir koder, og fritekst blir ANNET`() {
        val ekspert = TestEventData.sampleSoknad.ekspert.copy(
            godkjentUtdanningEllerAutorisasjon = listOf("Psykolog", "Egen fritekst", " psykolog ", "Mer fritekst"),
            relevantKompetanse = listOf("Konflikthåndtering", "Omstillingsarbeid (endring i arbeidslivet)"),
        )
        assertEquals("ANNET,PSYKOLOG", ekspert.utdanningKoder)
        assertEquals("KONFLIKTHANDTERING,OMSTILLINGSARBEID", ekspert.kompetanseKoder)

        val eldre = TestEventData.sampleSoknad.ekspert.copy(
            kompetanse = "Ekspertise",
            godkjentUtdanningEllerAutorisasjon = emptyList(),
            relevantKompetanse = emptyList(),
        )
        assertEquals("ANNET", eldre.utdanningKoder)
        assertNull(eldre.kompetanseKoder)
    }

    @Test
    fun `sak uten SakOpprettet, altsaa Arena-sak, gir ingen meldinger`() = medDb {
        val soknad = soknad()
        publishAndFinalize(EventData.SoknadInnsendt(soknad))
        publishAndFinalize(journalfoert(soknad, enhet = "0315"))
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        pollAlt()

        assertEquals(0, meldinger(soknad).size)
    }

    @Test
    fun `hendelser handleren avviser gir ingen melding`() = medDb {
        val soknad = soknad()
        registrer(soknad, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(2)))
        publishAndFinalize(frigjort(soknad, "Z999999", tid(3)))
        publishAndFinalize(forelopigVedtak(soknad, ForelopigUtfall.INNVILGE, tid(4)))
        publishAndFinalize(tildeltBeslutter(soknad, saksbehandler, tid(5)))
        publishAndFinalize(vedtak(soknad, versjon = 1, Saksstatus.INNVILGET, saksbehandler, tid(6)))
        publishAndFinalize(vedtak(soknad, versjon = 2, Saksstatus.INNVILGET, beslutter, tid(7)))
        pollAlt()

        assertEquals(
            listOf("REGISTRERT", "UNDER_BEHANDLING", "TIL_BESLUTNING"),
            meldinger(soknad).map { it.behandlingStatus },
        )
    }

    @Test
    fun `trukket soknad under behandling avslutter behandlingen med resultat TRUKKET`() = medDb {
        val soknad = soknad()
        registrer(soknad, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        publishAndFinalize(avsluttetUtenVedtak(soknad, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET, tid(2)))
        pollAlt()

        val siste = meldinger(soknad).last()
        assertEquals(
            listOf("REGISTRERT", "UNDER_BEHANDLING", "AVSLUTTET"),
            meldinger(soknad).map { it.behandlingStatus },
        )
        assertEquals("TRUKKET", siste.behandlingResultat)
        assertNull(siste.resultatBegrunnelse)
        assertEquals("MANUELL", siste.behandlingMetode)
        assertEquals(saksbehandler, siste.saksbehandler)
        assertEquals(tid(2), siste.ferdigbehandletTid)
        assertEquals(tid(2), siste.hendelseTid)
    }

    @Test
    fun `avvist soknad hos beslutter nuller resultatet fra det forelopige vedtaket`() = medDb {
        val soknad = soknad()
        registrer(soknad, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        publishAndFinalize(forelopigVedtak(soknad, ForelopigUtfall.INNVILGE, tid(2), belop = 5000))
        publishAndFinalize(tildeltBeslutter(soknad, beslutter, tid(3)))
        publishAndFinalize(avsluttetUtenVedtak(soknad, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST, tid(4)))
        pollAlt()

        val siste = meldinger(soknad).last()
        assertEquals("AVSLUTTET", siste.behandlingStatus)
        assertEquals("AVVIST", siste.behandlingResultat)
        assertEquals(beslutter, siste.ansvarligBeslutter)
        assertEquals(tid(4), siste.ferdigbehandletTid)
        assertEquals(emptyList(), deltakelser(soknad))
    }

    @Test
    fun `avslutning uten vedtak som handleren avviser gir ingen melding`() = medDb {
        val registrert = soknad()
        registrer(registrert, enhet = "0315")
        publishAndFinalize(avsluttetUtenVedtak(registrert, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET, tid(1)))

        val vedtatt = soknad()
        registrer(vedtatt, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(vedtatt, saksbehandler, tid(1)))
        publishAndFinalize(forelopigVedtak(vedtatt, ForelopigUtfall.AVSLAA, tid(2)))
        publishAndFinalize(tildeltBeslutter(vedtatt, beslutter, tid(3)))
        publishAndFinalize(vedtak(vedtatt, versjon = 1, Saksstatus.AVSLATT, beslutter, tid(4)))
        publishAndFinalize(avsluttetUtenVedtak(vedtatt, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST, tid(5)))

        val trukket = soknad()
        registrer(trukket, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(trukket, saksbehandler, tid(1)))
        publishAndFinalize(avsluttetUtenVedtak(trukket, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET, tid(2)))
        publishAndFinalize(avsluttetUtenVedtak(trukket, SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST, tid(3)))
        pollAlt()

        assertEquals(listOf("REGISTRERT"), meldinger(registrert).map { it.behandlingStatus })
        assertEquals("AVSLATT", meldinger(vedtatt).last().behandlingResultat)
        assertEquals(tid(4), meldinger(vedtatt).last().ferdigbehandletTid)
        assertEquals(listOf(null, null, "TRUKKET"), meldinger(trukket).map { it.behandlingResultat })
    }

    @Test
    fun `adressebeskyttelse i PDL maskerer geo-lokaliserende felter uansett enhet`() = medDb {
        val soknad = soknad(fnr = "02020254321").let { it.copy(ekspert = it.ekspert.copy(virksomhetOrgnr = "912345678")) }
        adressebeskyttede += soknad.ansatt.fnr
        registrer(soknad, enhet = "0315")
        innvilg(soknad, tid(5))
        pollAlt()

        val siste = meldinger(soknad).last()
        assertEquals(SaksbehandlingsstatistikkProjection.MASKERT, siste.ansvarligEnhet)
        assertEquals(SaksbehandlingsstatistikkProjection.MASKERT, siste.saksbehandler)
        assertEquals(SaksbehandlingsstatistikkProjection.MASKERT, siste.opprettetAv)
        assertEquals(SaksbehandlingsstatistikkProjection.MASKERT, siste.ansvarligBeslutter)
        assertEquals(soknad.ansatt.fnr, siste.fnr)
        val deltakelse = deltakelser(soknad).single()
        assertEquals(SaksbehandlingsstatistikkProjection.MASKERT, deltakelse.arrangorOrgnr)
        assertEquals(SaksbehandlingsstatistikkProjection.MASKERT, deltakelse.ekspertVirksomhetOrgnr)
        assertEquals(soknad.ansatt.fnr, deltakelse.fnr)
        assertEquals(setOf(soknad.id), registrerte.toSet())
    }

    @Test
    fun `adressebeskyttelse etter innsending registrerer behandlingen som adressebeskyttet`() = medDb {
        val soknad = soknad(fnr = "03030354321")
        registrer(soknad, enhet = "0315")
        pollAlt()
        adressebeskyttede += soknad.ansatt.fnr
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        pollAlt()

        assertEquals(
            listOf("0315", SaksbehandlingsstatistikkProjection.MASKERT),
            meldinger(soknad).map { it.ansvarligEnhet },
        )
        assertEquals(listOf(soknad.id), registrerte)
    }

    @Test
    fun `adressebeskyttelse ved opprettelse registrerer behandlingen selv om PDL sier ugradert`() = medDb {
        val soknad = soknad(fnr = "04040454321")
        registrer(soknad, enhet = "0315", adressebeskyttelse = Adressebeskyttelse.FORTROLIG)
        pollAlt()

        assertEquals(listOf(SaksbehandlingsstatistikkProjection.MASKERT), meldinger(soknad).map { it.ansvarligEnhet })
        assertEquals(listOf(soknad.id), registrerte)
    }

    @Test
    fun `feil mot PDL gir ingen rad foer oppslaget lykkes`() {
        val soknad = soknad()
        medDb { registrer(soknad, enhet = "0315") }
        pdlFeil = IllegalStateException("PDL er nede")

        assertFailsWith<Exception> { projection.poll() }
        assertEquals(0, meldinger(soknad).size)

        pdlFeil = null
        pollAlt()
        assertEquals(1, meldinger(soknad).size)
    }

    @Test
    fun `ny levering gir samme rader med samme insertId`() = medDb {
        val soknad = soknad()
        registrer(soknad, enhet = "0315")
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        pollAlt()
        val forste = meldinger(soknad)

        ProjectionBuilderState.update({ ProjectionBuilderState.builderName eq projection.name }) {
            it[position] = 0
        }
        pollAlt()
        val andre = meldinger(soknad).drop(forste.size)

        assertEquals(2, forste.size)
        assertEquals(forste.map { it.insertId }, andre.map { it.insertId })
        assertEquals(forste.map { it.copy(meldingTid = start) }, andre.map { it.copy(meldingTid = start) })
    }

    private fun JdbcTransaction.registrer(
        soknad: SoknadDomainV1,
        enhet: String,
        adressebeskyttelse: Adressebeskyttelse? = null,
    ): EventData.SakOpprettet {
        publishAndFinalize(EventData.SoknadInnsendt(soknad))
        publishAndFinalize(journalfoert(soknad, enhet))
        val sak = EventData.SakOpprettet(
            sakId = UUID.randomUUID().toString(),
            saksnummer = (100_000..999_999).random().toString(),
            soknad = soknad,
            adressebeskyttelse = adressebeskyttelse,
        )
        publishAndFinalize(sak)
        return sak
    }

    private fun JdbcTransaction.innvilg(soknad: SoknadDomainV1, vedtakstidspunkt: Instant) {
        publishAndFinalize(tildeltSaksbehandler(soknad, saksbehandler, tid(1)))
        publishAndFinalize(forelopigVedtak(soknad, ForelopigUtfall.INNVILGE, tid(2), belop = 5000))
        publishAndFinalize(tildeltBeslutter(soknad, beslutter, tid(3)))
        publishAndFinalize(vedtak(soknad, versjon = 1, Saksstatus.INNVILGET, beslutter, vedtakstidspunkt))
    }

    private fun avsluttet(
        soknad: SoknadDomainV1,
        sak: EventData.SakOpprettet,
        arsak: TiltaksgjennomforingAvsluttetArsakDomain,
        tidspunkt: Instant,
    ) = EventData.TiltaksgjennomforingAvsluttet(
        sakId = sak.sakId,
        soknadId = soknad.id!!,
        tiltaksperiodeFra = periodeFra,
        tiltaksperiodeTil = periodeTil,
        arsak = arsak,
        sluttrapportId = if (arsak == TiltaksgjennomforingAvsluttetArsakDomain.SLUTTRAPPORT_BEKREFTET) "1" else null,
        tidspunkt = tidspunkt,
    )

    private fun medDb(block: JdbcTransaction.() -> Unit) {
        transaction(testDb.config.jdbcDatabase) { block() }
    }

    private fun pollAlt() {
        while (projection.poll()) Unit
    }

    private fun meldinger(soknad: SoknadDomainV1) = rader.filter { it.behandlingId == soknad.id }

    private fun deltakelser(soknad: SoknadDomainV1) = deltakelser.filter { it.behandlingId == soknad.id }

    private fun tid(minutter: Int): Instant = start + minutter.minutes

    private fun soknad(fnr: String = TestEventData.sampleSoknad.ansatt.fnr) = TestEventData.sampleSoknad.copy(
        id = UUID.randomUUID().toString(),
        ansatt = TestEventData.sampleSoknad.ansatt.copy(fnr = fnr),
    )

    private fun journalfoert(soknad: SoknadDomainV1, enhet: String) = EventData.InnsendtSoknadJournalfoert(
        soknad = soknad,
        dokumentId = 1,
        journaldpostId = 2,
        behandlendeEnhetId = enhet,
    )

    private fun tildeltSaksbehandler(soknad: SoknadDomainV1, ident: String, tidspunkt: Instant) =
        EventData.SakTildeltSaksbehandler(
            sakId = UUID.randomUUID().toString(),
            soknadId = soknad.id!!,
            saksbehandlerIdent = ident,
            saksbehandlerNavn = "Navn $ident",
            tidspunkt = tidspunkt,
        )

    private fun frigjort(soknad: SoknadDomainV1, ident: String, tidspunkt: Instant) = EventData.SakFrigjort(
        sakId = UUID.randomUUID().toString(),
        soknadId = soknad.id!!,
        saksbehandlerIdent = ident,
        tidspunkt = tidspunkt,
    )

    private fun tildeltBeslutter(soknad: SoknadDomainV1, ident: String, tidspunkt: Instant) =
        EventData.SakTildeltBeslutter(
            sakId = UUID.randomUUID().toString(),
            soknadId = soknad.id!!,
            beslutterIdent = ident,
            beslutterNavn = "Navn $ident",
            tidspunkt = tidspunkt,
        )

    private fun forelopigVedtak(
        soknad: SoknadDomainV1,
        utfall: ForelopigUtfall,
        tidspunkt: Instant,
        belop: Int? = null,
    ) =
        EventData.ForelopigVedtakSendtTilBeslutter(
            sakId = UUID.randomUUID().toString(),
            soknadId = soknad.id!!,
            utfall = utfall,
            innvilgetBelop = belop,
            tiltaksperiodeFra = belop?.let { periodeFra },
            tiltaksperiodeTil = belop?.let { periodeTil },
            begrunnelseDeltaker = "begrunnelse",
            begrunnelseArbeidsgiver = null,
            innstiltAvIdent = saksbehandler,
            tidspunkt = tidspunkt,
        )

    private fun retur(soknad: SoknadDomainV1, versjon: Int, tidspunkt: Instant) = EventData.ForelopigVedtakReturnert(
        sakId = UUID.randomUUID().toString(),
        soknadId = soknad.id!!,
        forelopigVedtakVersjon = versjon,
        aarsaker = setOf(ReturArsak.FEIL_REGELFORSTAELSE, ReturArsak.FEIL_FAKTA),
        forklaring = "forklaring",
        returnertAvIdent = beslutter,
        returnertAvNavn = "Navn $beslutter",
        tidspunkt = tidspunkt,
    )

    private fun avsluttetUtenVedtak(soknad: SoknadDomainV1, arsak: SoknadAvsluttetUtenVedtak.Arsak, tidspunkt: Instant) =
        TestEventData.soknadAvsluttetUtenVedtak(
            sakId = UUID.randomUUID().toString(),
            soknadId = soknad.id!!,
            arsak = arsak,
            avsluttetAvIdent = saksbehandler,
            tidspunkt = tidspunkt,
        )

    private fun vedtak(soknad: SoknadDomainV1, versjon: Int, utfall: Saksstatus, ident: String, tidspunkt: Instant) =
        TestEventData.vedtakFattet(
            sakId = UUID.randomUUID().toString(),
            soknadId = soknad.id!!,
            utfall = if (utfall == Saksstatus.AVSLATT) VedtakDomain.Utfall.AVSLAA else VedtakDomain.Utfall.INNVILGE,
            versjon = versjon,
            fattetAvIdent = ident,
            tidspunkt = tidspunkt,
        )
}

private fun JdbcTransaction.publishAndFinalize(event: EventData) =
    publishEventQueue(event).also {
        EventQueue.finalize(it.id)
    }
