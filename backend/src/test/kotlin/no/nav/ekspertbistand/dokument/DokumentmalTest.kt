package no.nav.ekspertbistand.dokument

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import no.nav.ekspertbistand.arena.TilsagnData
import no.nav.ekspertbistand.dokument.pdf.DokumentRenderer
import no.nav.ekspertbistand.dokument.pdf.Format
import no.nav.ekspertbistand.event.EventData
import no.nav.ekspertbistand.dokument.pdf.HandlebarsConfig
import no.nav.ekspertbistand.mocks.StubPdfKonverterer
import no.nav.ekspertbistand.saksbehandling.ForelopigUtfall
import no.nav.ekspertbistand.saksbehandling.InnvilgetTilsagn
import no.nav.ekspertbistand.saksbehandling.Mottaker
import no.nav.ekspertbistand.saksbehandling.VedtaksbrevData
import no.nav.ekspertbistand.saksbehandling.avsluttUtenVedtakBrevData
import no.nav.ekspertbistand.saksbehandling.refusjonsvurderingsbrevData
import no.nav.ekspertbistand.saksbehandling.tolkSoknadssum
import no.nav.ekspertbistand.saksbehandling.vedtaksbrevData
import no.nav.ekspertbistand.event.domain.SoknadDomainV1
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.TextNode
import org.xml.sax.SAXParseException
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.fail
import kotlin.time.Instant

/**
 * Enhetstest av alle maler (§7.1). Kaller ikke Gotenberg; validerer HTML-en fra
 * [DokumentRenderer.renderHtml] i strict mode: velformet XHTML, ingen uløste referanser,
 * kun tillatte ressurser og ingen rester av Handlebars-syntaks.
 */
class DokumentmalTest {

    private val templatesDir = File("src/main/resources/dokumentmaler/templates")
    private val strictRenderer = DokumentRenderer(handlebars = HandlebarsConfig("dokumentmaler", strict = true))

    private fun maler(): List<File> =
        templatesDir.listFiles { f -> f.isDirectory && File(f, "template.hbs").exists() }
            ?.sortedBy { it.name }
            ?: emptyList()

    @Test
    fun `finner maler under templates`() {
        val navn = maler().map { it.name }
        assertTrue(navn.isNotEmpty(), "skal finne minst én mal")
        assertTrue("README" !in navn, "README skal ikke tolkes som en mal")
    }

    @Test
    fun `hver mal har minst en testdata-fil`() {
        maler().forEach { mal ->
            val testdata = File(mal, "testdata").listFiles { f -> f.extension == "json" } ?: emptyArray()
            assertTrue(testdata.isNotEmpty(), "malen ${mal.name} mangler testdata/*.json")
        }
    }

    @TestFactory
    fun `alle maler rendrer gyldig HTML fra testdata`(): List<DynamicTest> =
        maler().flatMap { mal ->
            val testdata = File(mal, "testdata").listFiles { f -> f.extension == "json" }?.sortedBy { it.name }
                ?: emptyList()
            testdata.map { fil ->
                DynamicTest.dynamicTest("${mal.name} / ${fil.name}") {
                    val data = Json.parseToJsonElement(fil.readText()) as JsonObject
                    val html = strictRenderer.renderHtml(mal.name, data, Format.PDF)
                    validerHtml(html, medHeaderFooter = true)
                    if (mal.name == "tilskuddsbrev") {
                        validerHtml(strictRenderer.renderHtml(mal.name, data, Format.HTML), medHeaderFooter = false)
                    }
                }
            }
        }

    @Test
    fun `rendrer gyldig HTML fra ekte payload via DokumentService`() {
        var soknadHtml: String? = null
        var tilskuddPdfHtml: String? = null
        var arenaHtml: String? = null

        val soknadService = DokumentService(StubPdfKonverterer(onConvert = { h -> soknadHtml = h }), strictRenderer)
        val tilskuddService = DokumentService(StubPdfKonverterer(onConvert = { h -> tilskuddPdfHtml = h }), strictRenderer)
        val arenaService = DokumentService(StubPdfKonverterer(onConvert = { h -> arenaHtml = h }), strictRenderer)

        kotlinx.coroutines.runBlocking {
            soknadService.genererSoknadPdf(sampleSoknad())
            tilskuddService.genererTilskuddsbrevPdf(sampleTilskuddsbrev())
            arenaService.genererArenaNotatPdf("SAK-1", "GJENNOM-2")
            val tilskuddHtml = tilskuddService.genererTilskuddsbrevHtml(sampleTilskuddsbrev())
            validerHtml(tilskuddHtml, medHeaderFooter = false)
        }

        validerHtml(requireNotNull(soknadHtml), medHeaderFooter = true)
        validerHtml(requireNotNull(tilskuddPdfHtml), medHeaderFooter = true)
        validerHtml(requireNotNull(arenaHtml), medHeaderFooter = true)
    }

    @TestFactory
    fun `vedtaksbrev rendrer gyldig HTML fra ekte payload for alle utfall og mottakere`(): List<DynamicTest> =
        ForelopigUtfall.entries.flatMap { utfall ->
            Mottaker.entries.flatMap { mottaker ->
                listOf("Nav Test" to "Saksbehandler NN", null to null).map { (enhet, saksbehandler) ->
                    DynamicTest.dynamicTest("$utfall/$mottaker/enhet=$enhet") {
                        var html: String? = null
                        val service = DokumentService(StubPdfKonverterer(onConvert = { h -> html = h }), strictRenderer)
                        val avslag = utfall == ForelopigUtfall.AVSLAA
                        val soknad = sampleSoknad()
                        val data = vedtaksbrevData(
                            saksnummer = "2026/1000001",
                            deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
                            arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                                navn = soknad.virksomhet.virksomhetsnavn,
                                orgnr = soknad.virksomhet.virksomhetsnummer,
                            ),
                            soknadssum = tolkSoknadssum(soknad.behovForBistand.estimertKostnad),
                            utfall = utfall,
                            belop = if (utfall == ForelopigUtfall.INNVILGE_REDUSERT) 7000 else null,
                            begrunnelseDeltaker = "Begrunnelse til deltaker",
                            begrunnelseArbeidsgiver = if (utfall == ForelopigUtfall.INNVILGE) null else "Begrunnelse til arbeidsgiver",
                            tiltaksperiodeFra = if (avslag) null else LocalDate(2024, 12, 1),
                            tiltaksperiodeTil = if (avslag) null else LocalDate(2025, 3, 31),
                            mottaker = mottaker,
                            ekspert = VedtaksbrevData.Ekspert(navn = soknad.ekspert.navn, virksomhet = soknad.ekspert.virksomhet),
                            navEnhet = enhet,
                            saksbehandler = saksbehandler,
                            dato = LocalDate(2024, 11, 20),
                        )

                        kotlinx.coroutines.runBlocking { service.genererVedtaksbrevPdf(utfall, mottaker, data) }

                        val rendret = requireNotNull(html)
                        validerHtml(rendret, medHeaderFooter = true)
                        assertTrue(soknad.ansatt.fnr in rendret, "brevet mangler fødselsnummeret")
                        assertTrue("Saksnummer: 2026/1000001" in Jsoup.parse(rendret).text(), "brevet mangler saksnummeret")
                        if (mottaker == Mottaker.ARBEIDSGIVER) {
                            assertTrue("Ekspert Navn, Ekspertselskap" in rendret, "arbeidsgiverbrevet mangler eksperten")
                        }
                        assertTrue(data.begrunnelse == null || data.begrunnelse!! in rendret, "brevet mangler begrunnelsen")
                        if (!avslag && mottaker == Mottaker.ARBEIDSGIVER) {
                            assertTrue(requireNotNull(data.innvilgetBelop) in rendret, "brevet mangler beløpet")
                        }
                        if (mottaker == Mottaker.DELTAKER && utfall == ForelopigUtfall.INNVILGE_REDUSERT) {
                            assertFalse(requireNotNull(data.soknadssum) in rendret, "deltakerbrevet skal ikke vise søknadsbeløpet")
                            assertFalse(requireNotNull(data.innvilgetBelop) in rendret, "deltakerbrevet skal ikke vise innvilget beløp")
                        }
                        if (!avslag && mottaker == Mottaker.ARBEIDSGIVER) {
                            assertTrue("30. september 2025" in rendret, "arbeidsgiverbrevet mangler refusjonsfristen")
                        }
                    }
                }
            }
        }

    @TestFactory
    fun `brev om trukket og avvist søknad rendrer gyldig HTML fra ekte payload`(): List<DynamicTest> =
        EventData.SoknadAvsluttetUtenVedtak.Arsak.entries.flatMap { arsak ->
            Mottaker.entries.map { mottaker ->
                DynamicTest.dynamicTest("$arsak/$mottaker") {
                    var html: String? = null
                    val service = DokumentService(StubPdfKonverterer(onConvert = { h -> html = h }), strictRenderer)
                    val soknad = sampleSoknad()
                    val data = avsluttUtenVedtakBrevData(
                        saksnummer = null,
                        deltaker = VedtaksbrevData.Deltaker(navn = soknad.ansatt.navn, fnr = soknad.ansatt.fnr),
                        arbeidsgiver = VedtaksbrevData.Arbeidsgiver(
                            navn = soknad.virksomhet.virksomhetsnavn,
                            orgnr = soknad.virksomhet.virksomhetsnummer,
                        ),
                        tekstDeltaker = "Tekst <b>til</b> deltaker & mer",
                        tekstArbeidsgiver = "Tekst <b>til</b> arbeidsgiver & mer",
                        mottaker = mottaker,
                        dato = LocalDate(2026, 12, 11),
                    )

                    kotlinx.coroutines.runBlocking { service.genererAvsluttUtenVedtakBrevPdf(arsak, mottaker, data) }

                    val rendret = requireNotNull(html)
                    validerHtml(rendret, medHeaderFooter = true)
                    val doc = Jsoup.parse(rendret)
                    val forventetTittel = when (arsak) {
                        EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_TRUKKET -> "Søknaden er trukket tilbake"
                        EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST -> "Søknad om tilskudd til ekspertbistand er avvist"
                    }
                    assertEquals(forventetTittel, doc.select("h1").text())
                    assertTrue(doc.select("b").isEmpty(), "fritekst skal escapes")
                    assertTrue(doc.text().contains(data.tekst), "brevet mangler teksten")
                    assertTrue("11. desember 2026" in rendret)
                    assertTrue("Saksnummer" !in rendret, "brevet uten saksnummer skal ikke ha raden")
                    val telefon = if (mottaker == Mottaker.DELTAKER) "55 55 33 33" else "55 55 33 36"
                    assertTrue(telefon in rendret, "brevet mangler riktig telefonnummer")
                    val mottakerlinje = if (mottaker == Mottaker.DELTAKER) {
                        "Navn: ${soknad.ansatt.navn} "
                    } else {
                        "Mottaker: ${soknad.virksomhet.virksomhetsnavn} "
                    }
                    assertTrue(mottakerlinje in doc.text(), "brevet mangler mottakeren")
                    if (mottaker == Mottaker.DELTAKER) {
                        assertTrue("Fødselsnummer: ${soknad.ansatt.fnr}" in doc.text(), "deltakerbrevet mangler fødselsnummeret")
                    }
                    assertEquals(
                        arsak == EventData.SoknadAvsluttetUtenVedtak.Arsak.SOKNAD_AVVIST,
                        "ikke rett til å klage" in rendret,
                    )
                }
            }
        }

    @Test
    fun `brev på refusjonsvurdering rendrer gyldig HTML fra ekte payload`() {
        listOf("Nav Test" to "Saksbehandler NN", null to null).forEach { (enhet, saksbehandler) ->
            var html: String? = null
            val service = DokumentService(StubPdfKonverterer(onConvert = { h -> html = h }), strictRenderer)
            val data = refusjonsvurderingsbrevData(
                saksnummer = "2026/1000001",
                deltaker = VedtaksbrevData.Deltaker(navn = "Ola Testdeltaker", fnr = "12345678910"),
                arbeidsgiver = VedtaksbrevData.Arbeidsgiver(navn = "Eksempel Bedrift AS", orgnr = "123456780"),
                ekspert = VedtaksbrevData.Ekspert(navn = "Eva Ekspert", virksomhet = "Ekspertene AS"),
                tilsagn = InnvilgetTilsagn(
                    tiltaksperiodeFra = LocalDate(2026, 4, 1),
                    tiltaksperiodeTil = LocalDate(2026, 9, 30),
                    innvilgetBelopKroner = 20_000,
                    fattetTidspunkt = Instant.parse("2026-03-02T10:00:00Z"),
                ),
                kravBelopKroner = 18_400,
                godkjentBelopKroner = 18_400,
                utfall = no.nav.ekspertbistand.refusjon.Refusjonsutfall.GODKJENN,
                begrunnelseArbeidsgiver = null,
                navEnhet = enhet,
                saksbehandler = saksbehandler,
                dato = LocalDate(2026, 11, 30),
                fattet = false,
            )

            listOf(false, true).forEach { fattet ->
                kotlinx.coroutines.runBlocking { service.genererRefusjonsvurderingsbrevPdf(data.copy(fattet = fattet)) }
                val rendret = requireNotNull(html)
                validerHtml(rendret, medHeaderFooter = true)
                assertEquals("Dere har fått godkjent refusjonskravet for tilskudd til ekspertbistand", Jsoup.parse(rendret).select("h1").text())
                assertEquals(!fattet, "Foreløpig vurdering" in rendret)
                assertTrue(data.godkjentBelop in rendret, "brevet mangler beløpet")
                assertTrue("vedtaket av 2. mars 2026" in rendret, "brevet mangler tilsagnsdatoen")
                assertTrue("1. april 2026 til 30. september 2026" in rendret, "brevet mangler tiltaksperioden")
                assertTrue("Opptil ${data.innvilgetBelop} kroner" in rendret, "brevet mangler tilskuddet")
                assertTrue("30. mars 2027" in rendret, "brevet mangler refusjonsfristen")
            }
        }
    }

    @Test
    fun `redusert refusjonsbrev viser begge beløp og escaper begrunnelsen`() {
        var html: String? = null
        val service = DokumentService(StubPdfKonverterer(onConvert = { html = it }), strictRenderer)
        val data = refusjonsvurderingsbrevData(
            saksnummer = "2026/1000001",
            deltaker = VedtaksbrevData.Deltaker(navn = "Testdeltaker", fnr = "12345678910"),
            arbeidsgiver = VedtaksbrevData.Arbeidsgiver("Eksempel AS", "123456780"),
            ekspert = VedtaksbrevData.Ekspert(navn = "Eva Ekspert", virksomhet = "Ekspertene AS"),
            tilsagn = InnvilgetTilsagn(
                tiltaksperiodeFra = LocalDate(2026, 4, 1),
                tiltaksperiodeTil = LocalDate(2026, 9, 30),
                innvilgetBelopKroner = 20_000,
                fattetTidspunkt = Instant.parse("2026-03-02T10:00:00Z"),
            ),
            kravBelopKroner = 18_400,
            godkjentBelopKroner = 15_000,
            utfall = no.nav.ekspertbistand.refusjon.Refusjonsutfall.GODKJENN_REDUSERT,
            begrunnelseArbeidsgiver = "Faktura <script>alert('x')</script> & utgifter.\nNy linje.",
            navEnhet = "Nav Test",
            saksbehandler = "Saksbehandler",
            dato = LocalDate(2026, 12, 1),
            fattet = false,
        )
        kotlinx.coroutines.runBlocking { service.genererRefusjonsvurderingsbrevPdf(data) }
        val rendret = requireNotNull(html)
        validerHtml(rendret, medHeaderFooter = true)
        assertTrue(data.kravBelop in rendret)
        assertTrue(data.godkjentBelop in rendret)
        assertTrue("Dere har fått godkjent deler av refusjonskravet" in rendret)
        assertTrue(Jsoup.parse(rendret).select("script").isEmpty())
        assertTrue(Jsoup.parse(rendret).text().contains("Faktura <script>alert('x')</script> & utgifter."))
    }

    @Test
    fun `tilskuddsbrev uten deltaker rendrer gyldig HTML uten deltakerrad`() {
        var pdfHtml: String? = null
        val service = DokumentService(StubPdfKonverterer(onConvert = { h -> pdfHtml = h }), strictRenderer)
        val tilsagnUtenDeltaker = sampleTilskuddsbrev().copy(deltaker = null)

        val html = kotlinx.coroutines.runBlocking {
            service.genererTilskuddsbrevPdf(tilsagnUtenDeltaker)
            service.genererTilskuddsbrevHtml(tilsagnUtenDeltaker)
        }

        validerHtml(requireNotNull(pdfHtml), medHeaderFooter = true)
        validerHtml(html, medHeaderFooter = false)
        assertTrue("Deltakeren:" !in html)
    }

    @Test
    fun `kopi av soknad til deltaker har infoskriv, navn og hele soknaden fra ekte payload`() {
        var kopiHtml: String? = null
        var soknadHtml: String? = null
        val kopiService = DokumentService(StubPdfKonverterer(onConvert = { h -> kopiHtml = h }), strictRenderer)
        val soknadService = DokumentService(StubPdfKonverterer(onConvert = { h -> soknadHtml = h }), strictRenderer)

        kotlinx.coroutines.runBlocking {
            kopiService.genererSoknadKopiDeltakerPdf(sampleSoknad(), dato = LocalDate(2026, 11, 10))
            soknadService.genererSoknadPdf(sampleSoknad())
        }

        val kopi = requireNotNull(kopiHtml)
        validerHtml(kopi, medHeaderFooter = true)
        assertTrue("Kopi av søknad om tilskudd til ekspertbistand" in kopi, "mangler infoskrivet")
        assertTrue("Til Ansatt Navn" in kopi, "mangler deltakerens navn i brevhodet")
        assertTrue("10. november 2026" in kopi, "mangler dato i brevhodet")
        assertTrue("<h2>Hva er tilskudd til ekspertbistand?</h2>" in kopi, "infoskrivet skal bruke H2 for seksjoner")
        assertTrue("1. desember 2024" in kopi, "startdato skal skrives som dato i brødtekst")
        assertTrue("2024-12-01" !in kopi, "startdato skal ikke vises i ISO-format")

        val soknadTekst = Jsoup.parse(requireNotNull(soknadHtml)).body().text()
        val kopiTekst = Jsoup.parse(kopi).body().text()
        assertTrue(soknadTekst in kopiTekst, "kopien skal inneholde hele søknaden uendret")
    }

    @Test
    fun `ingen hbs bruker markdown eller triple-stash`() {
        val hbsFiler = templatesDir.walkTopDown().filter { it.isFile && it.extension == "hbs" }.toList()
        assertTrue(hbsFiler.isNotEmpty())
        val markdownOverskrift = Regex("(?m)^\\s*#{1,6}\\s")
        val markdownLenke = Regex("]\\(")
        hbsFiler.forEach { fil ->
            val innhold = fil.readText()
            assertTrue(!innhold.contains("{{{"), "${fil.path} bruker triple-stash {{{")
            assertTrue(!markdownOverskrift.containsMatchIn(innhold), "${fil.path} bruker markdown-overskrift")
            assertTrue(!markdownLenke.containsMatchIn(innhold), "${fil.path} bruker markdown-lenke")
        }
    }

    private fun validerHtml(html: String, medHeaderFooter: Boolean) {
        assertTrue(!html.contains("{{") && !html.contains("}}"), "HTML har rester av Handlebars-syntaks")

        parseXhtml(html)

        val doc = Jsoup.parse(html)
        forbudteTagsFinnesIkke(doc)
        lenkerErAbsolutteHttps(doc)
        ressurserErTillatt(doc)
        cssRefererKunTillatteRessurser(doc)
        ingenTekstErNull(doc)

        if (medHeaderFooter) {
            assertTrue(doc.selectFirst("svg#nav_logo") != null, "PDF-varianten skal ha NAV-logoen")
        }
    }

    private fun parseXhtml(html: String) {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        try {
            factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
            }.parse(html.byteInputStream())
        } catch (e: SAXParseException) {
            fail("HTML er ikke velformet XHTML (linje ${e.lineNumber}, kolonne ${e.columnNumber}): ${e.message}")
        }
    }

    private fun forbudteTagsFinnesIkke(doc: Document) {
        listOf("script", "iframe", "object", "embed", "frame").forEach { tag ->
            assertTrue(doc.select(tag).isEmpty(), "<$tag> skal ikke finnes")
        }
        assertTrue(doc.select("link[rel=stylesheet]").isEmpty(), "<link rel=stylesheet> skal ikke finnes")
    }

    private fun lenkerErAbsolutteHttps(doc: Document) {
        doc.select("a[href]").forEach { a ->
            val href = a.attr("href")
            assertTrue(href.startsWith("https://"), "lenke '$href' må være absolutt https")
        }
    }

    private fun ressurserErTillatt(doc: Document) {
        val tags = listOf("img", "source", "video", "audio", "input", "use", "embed", "object", "frame")
        tags.forEach { tag ->
            doc.select(tag).forEach { el ->
                listOf("src", "href", "xlink:href").forEach { attr ->
                    val v = el.attr(attr)
                    if (v.isNotBlank() && !v.startsWith("#")) {
                        assertTrue(v.startsWith("data:"), "<$tag $attr='$v'> er ikke tillatt")
                    }
                }
            }
        }
    }

    private fun cssRefererKunTillatteRessurser(doc: Document) {
        val css = buildString {
            doc.select("style").forEach { append(it.data()).append('\n') }
            doc.select("[style]").forEach { append(it.attr("style")).append('\n') }
        }
        assertTrue(!css.contains("@import"), "CSS skal ikke bruke @import")
        Regex("url\\(\\s*['\"]?([^'\")]+)['\"]?\\s*\\)").findAll(css).forEach { m ->
            val ref = m.groupValues[1].trim()
            assertTrue(ref.startsWith("data:"), "CSS url('$ref') må være en data:-URI")
        }
    }

    private fun ingenTekstErNull(doc: Document) {
        val harNull = doc.body().select("*").any { el ->
            el.textNodes().any { (it as TextNode).text().trim() == "null" }
        }
        assertTrue(!harNull, "ingen tekstnode skal være bokstavelig 'null'")
    }

    private fun sampleSoknad() = SoknadDomainV1(
        id = "42",
        virksomhet = SoknadDomainV1.Virksomhet(
            virksomhetsnummer = "987654321",
            virksomhetsnavn = "Testbedrift AS",
            kontaktperson = SoknadDomainV1.Kontaktperson("Kontakt Person", "kontakt@testbedrift.no", "12345678"),
        ),
        ansatt = SoknadDomainV1.Ansatt(fnr = "01010112345", navn = "Ansatt Navn"),
        ekspert = SoknadDomainV1.Ekspert(
            navn = "Ekspert Navn",
            virksomhet = "Ekspertselskap",
            godkjentUtdanningEllerAutorisasjon = listOf("Psykolog"),
            relevantKompetanse = listOf("Tilrettelegging"),
        ),
        behovForBistand = SoknadDomainV1.BehovForBistand(
            begrunnelse = "Behov begrunnelse",
            behov = "Behov",
            estimertKostnad = "9000",
            timer = "12",
            tilrettelegging = "Tilrettelegging tekst",
            startdato = LocalDate(2024, 12, 1),
        ),
        nav = SoknadDomainV1.Nav(kontaktperson = "Veileder Navn"),
        opprettetTidspunkt = "2025-11-01",
    )

    private fun sampleTilskuddsbrev() = TilsagnData(
        tilsagnNummer = TilsagnData.TilsagnNummer(1337, 42, 43),
        tilsagnDato = "01.01.2021",
        periode = TilsagnData.Periode(fraDato = "01.01.2021", tilDato = "01.02.2021"),
        tiltakKode = "42",
        tiltakNavn = "Ekspertbistand",
        administrasjonKode = "etellerannet",
        refusjonfristDato = "10.01.2021",
        tiltakArrangor = TilsagnData.TiltakArrangor(
            arbgiverNavn = "Arrangøren",
            landKode = "1337",
            postAdresse = "et sted",
            postNummer = "1337",
            postSted = "hos naboen",
            orgNummerMorselskap = 43,
            orgNummer = 42,
            kontoNummer = "1234.12.12345",
            maalform = "norsk"
        ),
        totaltTilskuddbelop = 24000,
        valutaKode = "NOK",
        tilskuddListe = listOf(
            TilsagnData.Tilskudd("ekspertbistand", 24000, false, null)
        ),
        deltaker = TilsagnData.Deltaker(
            fodselsnr = "42",
            fornavn = "navn",
            etternavn = "navnesen",
            landKode = "NO",
            postAdresse = "et sted",
            postNummer = "1234",
            postSted = "hos den andre naboen",
        ),
        antallDeltakere = 1,
        antallTimeverk = 100,
        navEnhet = TilsagnData.NavEnhet(
            navKontorNavn = "kontor1",
            navKontor = "Kontor1",
            postAdresse = "hos den tredje",
            postNummer = "1234",
            postSted = "hos den tredje",
            telefon = "12341234",
            faks = null
        ),
        beslutter = TilsagnData.Person(fornavn = "Ole", etternavn = "Brum"),
        saksbehandler = TilsagnData.Person(fornavn = "Nasse", etternavn = "Nøff"),
        kommentar = "Dette var unødvendig mye testdata å skrive"
    )
}
