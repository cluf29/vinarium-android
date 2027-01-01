package ch.cluf.vinarium.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrenciesTest {

    @Test
    fun `suggested codes include the four default choices`() {
        assertEquals(listOf("CHF", "EUR", "USD", "GBP"), Currencies.SUGGESTED)
        assertEquals("EUR", Currencies.DEFAULT)
    }

    @Test
    fun `normalize trims and uppercases, blank becomes null`() {
        assertEquals("CHF", Currencies.normalize(" chf "))
        assertEquals("EUR", Currencies.normalize("eur"))
        assertNull(Currencies.normalize("   "))
        assertNull(Currencies.normalize(null))
    }

    @Test
    fun `valid codes are three uppercase letters after normalization`() {
        assertTrue(Currencies.isValid("EUR"))
        assertTrue(Currencies.isValid(" chf "))
        assertFalse(Currencies.isValid("EURO"))
        assertFalse(Currencies.isValid("EU"))
        assertFalse(Currencies.isValid("E1R"))
        assertFalse(Currencies.isValid("   "))
        assertFalse(Currencies.isValid(null))
    }

    @Test
    fun `requireValid normalizes or rejects`() {
        assertEquals("GBP", Currencies.requireValid(" gbp "))
        try {
            Currencies.requireValid("pounds")
            throw AssertionError("expected ValidationException")
        } catch (e: ValidationException) {
            assertTrue(e.message!!.contains("currency"))
        }
        try {
            Currencies.requireValid(null)
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
        }
    }

    @Test
    fun `resolveOrDefault defaults blank to EUR and rejects invalid explicit code`() {
        assertEquals("EUR", Currencies.resolveOrDefault(null))
        assertEquals("EUR", Currencies.resolveOrDefault(" "))
        assertEquals("CHF", Currencies.resolveOrDefault("chf"))
        try {
            Currencies.resolveOrDefault("EURO")
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
        }
    }

    @Test
    fun `sanitize tolerates missing or invalid server values`() {
        assertEquals("EUR", Currencies.sanitize(null))
        assertEquals("EUR", Currencies.sanitize(""))
        assertEquals("EUR", Currencies.sanitize("EURO"))
        assertEquals("CHF", Currencies.sanitize(" chf "))
        assertEquals("USD", Currencies.sanitize("USD"))
    }
}
