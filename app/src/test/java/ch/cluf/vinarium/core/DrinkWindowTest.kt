package ch.cluf.vinarium.core

import ch.cluf.vinarium.testVintage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrinkWindowTest {

    @Test
    fun `no window returns null`() {
        assertNull(DrinkWindow.status(null, null, 2026))
        assertNull(DrinkWindow.status(testVintage(), 2026))
    }

    @Test
    fun `before drink from is too young`() {
        assertEquals(DrinkStatus.TOO_YOUNG, DrinkWindow.status(2028, 2035, 2026))
    }

    @Test
    fun `inside window far from end is drink now`() {
        assertEquals(DrinkStatus.DRINK_NOW, DrinkWindow.status(2024, 2035, 2026))
    }

    @Test
    fun `last year of window is drink soon`() {
        assertEquals(DrinkStatus.DRINK_SOON, DrinkWindow.status(2020, 2027, 2026))
        assertEquals(DrinkStatus.DRINK_SOON, DrinkWindow.status(2020, 2026, 2026))
    }

    @Test
    fun `after until is past window`() {
        assertEquals(DrinkStatus.PAST_WINDOW, DrinkWindow.status(2020, 2025, 2026))
    }

    @Test
    fun `only until year still transitions through phases`() {
        assertEquals(DrinkStatus.DRINK_NOW, DrinkWindow.status(null, 2030, 2026))
        assertEquals(DrinkStatus.DRINK_SOON, DrinkWindow.status(null, 2027, 2026))
        assertEquals(DrinkStatus.PAST_WINDOW, DrinkWindow.status(null, 2025, 2026))
    }

    @Test
    fun `needsAttention and pastWindow helpers`() {
        val soon = testVintage(drinkUntilYear = 2027)
        val later = testVintage(drinkUntilYear = 2035)
        val unknown = testVintage()
        assertTrue(DrinkWindow.needsAttention(soon, 2026))
        assertFalse(DrinkWindow.needsAttention(later, 2026))
        assertFalse(DrinkWindow.needsAttention(unknown, 2026))
        assertFalse(DrinkWindow.isPastWindow(soon, 2026))
        assertTrue(DrinkWindow.isPastWindow(testVintage(drinkUntilYear = 2025), 2026))
    }

    @Test
    fun `isToDrinkBefore compares until year inclusively`() {
        assertTrue(DrinkWindow.isToDrinkBefore(testVintage(drinkUntilYear = 2028), 2028))
        assertTrue(DrinkWindow.isToDrinkBefore(testVintage(drinkUntilYear = 2027), 2028))
        assertFalse(DrinkWindow.isToDrinkBefore(testVintage(drinkUntilYear = 2029), 2028))
        assertFalse(DrinkWindow.isToDrinkBefore(testVintage(drinkUntilYear = null), 2028))
    }
}
