package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.LevelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultsTest {

    @Test
    fun `default layout matches Vinarium defaults`() {
        assertEquals(4, Defaults.DEFAULT_COMPARTMENTS)
        assertEquals(3, Defaults.DEFAULT_LEVELS_CONFIG.size)
        assertTrue(Defaults.DEFAULT_LEVELS_CONFIG.all { it.columnsFront == 6 && it.columnsBack == 7 })
        assertEquals(39, Defaults.slotsPerCompartment(Defaults.DEFAULT_LEVELS_CONFIG))
    }

    @Test
    fun `default compartment labels are recognized in every supported language`() {
        for (prefix in listOf("Casier", "Compartiment", "Compartment", "Fach", "Scomparto", "Compartimento")) {
            assertTrue(Defaults.isDefaultCompartmentLabel("$prefix 1"))
            assertEquals(12, Defaults.defaultCompartmentNumber("$prefix 12"))
        }
        assertFalse(Defaults.isDefaultCompartmentLabel("Réserve"))
        assertFalse(Defaults.isDefaultCompartmentLabel("Casier"))
        assertFalse(Defaults.isDefaultCompartmentLabel("Casier 1a"))
        assertFalse(Defaults.isDefaultCompartmentLabel("Mon casier 1"))
        assertFalse(Defaults.isDefaultCompartmentLabel("Fach"))
    }

    @Test
    fun `validateLevelsConfig rejects empty or too many levels`() {
        try {
            Defaults.validateLevelsConfig(emptyList())
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
        try {
            Defaults.validateLevelsConfig(List(Defaults.MAX_LEVELS + 1) { LevelConfig(1) })
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `validateLevelsConfig enforces column and slot limits`() {
        try {
            Defaults.validateLevelsConfig(listOf(LevelConfig(Defaults.MAX_COLUMNS + 1)))
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
        try {
            Defaults.validateLevelsConfig(listOf(LevelConfig(0, -1)))
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
        try {
            Defaults.validateLevelsConfig(List(10) { LevelConfig(30, 30) })
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `validateLevelsConfig accepts zero front columns with back columns`() {
        val normalized = Defaults.validateLevelsConfig(listOf(LevelConfig(0, 7), LevelConfig(6, null)))
        assertEquals(2, normalized.size)
        assertEquals(13, Defaults.slotsPerCompartment(normalized))
    }
}
