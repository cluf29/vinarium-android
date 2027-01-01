package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.Cellar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellarRulesTest {

    private fun cellar(id: Long, uuid: String = "cellar-$id") = Cellar(
        id = id,
        uuid = uuid,
        serverId = null,
        version = 0,
        name = "Cave $id",
        currency = "EUR",
        location = null,
        createdAt = "2027-01-01T00:00:00+00:00",
    )

    @Test
    fun `active cellar resolves matching uuid else oldest`() {
        val cellars = listOf(cellar(1, "a"), cellar(2, "b"), cellar(3, "c"))
        assertEquals("a", CellarRules.activeCellar(cellars, "a") { it.uuid }?.uuid)
        assertEquals("b", CellarRules.activeCellar(cellars, "b") { it.uuid }?.uuid)
        assertEquals("a", CellarRules.activeCellar(cellars, null) { it.uuid }?.uuid)
        assertEquals("a", CellarRules.activeCellar(cellars, "missing") { it.uuid }?.uuid)
        assertNull(CellarRules.activeCellar(emptyList<Cellar>(), "a") { it.uuid })
    }

    @Test
    fun `cleanNewCellar trims name and location, normalizes currency and defaults it`() {
        val clean = CellarRules.cleanNewCellar("  Venthône  ", " chf ", "  Valais  ")
        assertEquals("Venthône", clean.name)
        assertEquals("CHF", clean.currency)
        assertEquals("Valais", clean.location)

        val defaults = CellarRules.cleanNewCellar("Vespella de Gaia", null, "   ")
        assertEquals("EUR", defaults.currency)
        assertNull(defaults.location)
    }

    @Test
    fun `cleanNewCellar rejects blank name, invalid currency and long location`() {
        assertThrowsValidation { CellarRules.cleanNewCellar("  ", "EUR", null) }
        assertThrowsValidation { CellarRules.cleanNewCellar("Cave", "EURO", null) }
        assertThrowsValidation { CellarRules.cleanNewCellar("Cave", "EUR", "x".repeat(256)) }
    }

    @Test
    fun `cleanUpdateCellar accepts partial updates and clearing location`() {
        val rename = CellarRules.cleanUpdateCellar(name = "  Nouvelle  ", currency = null, location = null)
        assertEquals("Nouvelle", rename.name)
        assertNull(rename.currency)
        assertFalse(rename.updateLocation)

        val currency = CellarRules.cleanUpdateCellar(name = null, currency = "usd", location = null)
        assertNull(currency.name)
        assertEquals("USD", currency.currency)

        val clearLocation = CellarRules.cleanUpdateCellar(
            name = null,
            currency = null,
            location = "",
            updateLocation = true,
        )
        assertTrue(clearLocation.updateLocation)
        assertNull(clearLocation.location)

        val setLocation = CellarRules.cleanUpdateCellar(
            name = null,
            currency = null,
            location = "  Espagne  ",
        )
        assertTrue(setLocation.updateLocation)
        assertEquals("Espagne", setLocation.location)
    }

    @Test
    fun `cleanUpdateCellar rejects empty update and invalid fields`() {
        assertThrowsValidation { CellarRules.cleanUpdateCellar(null, null, null, updateLocation = false) }
        assertThrowsValidation { CellarRules.cleanUpdateCellar("", null, null) }
        assertThrowsValidation { CellarRules.cleanUpdateCellar(null, "EURO", null) }
        assertThrowsValidation {
            CellarRules.cleanUpdateCellar(null, null, "x".repeat(256), updateLocation = true)
        }
    }

    @Test
    fun `last cellar cannot be deleted`() {
        assertThrowsValidation { CellarRules.requireDeletable(0) }
        assertThrowsValidation { CellarRules.requireDeletable(1) }
        CellarRules.requireDeletable(2)

        val one = listOf(cellar(1, "only"))
        assertThrowsValidation { CellarRules.requireDeletable(one, "only") }

        val two = listOf(cellar(1, "a"), cellar(2, "b"))
        assertEquals("b", CellarRules.requireDeletable(two, "b").uuid)
        try {
            CellarRules.requireDeletable(two, "missing")
            throw AssertionError("expected NotFoundException")
        } catch (_: NotFoundException) {
        }
    }

    private fun assertThrowsValidation(block: () -> Unit) {
        try {
            block()
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
        }
    }
}
