package no.nav.ekspertbistand.refusjon

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BelopTest {

    @Test
    fun `heltall kroner tolkes som kroner`() {
        assertEquals(12_500, tolkBelopKroner("12500"))
    }

    @Test
    fun `whitespace trimmes`() {
        assertEquals(12_500, tolkBelopKroner("  12500 "))
    }

    @Test
    fun `null og negative belop er ugyldig`() {
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("0") }
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("-100") }
    }

    @Test
    fun `desimaler er ugyldig`() {
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("12500,50") }
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("12500.50") }
    }

    @Test
    fun `ugyldig format er ugyldig`() {
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("tolv tusen") }
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("") }
    }

    @Test
    fun `belop over maksgrense er ugyldig`() {
        assertFailsWith<UgyldigBelopException> { tolkBelopKroner("1000001") }
    }
}
