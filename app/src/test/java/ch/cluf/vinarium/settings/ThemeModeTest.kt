package ch.cluf.vinarium.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {

    @Test
    fun `missing or unknown stored values fall back to system`() {
        assertEquals(ThemeMode.SYSTEM, ThemeModePreferences.resolve(null))
        assertEquals(ThemeMode.SYSTEM, ThemeModePreferences.resolve(""))
        assertEquals(ThemeMode.SYSTEM, ThemeModePreferences.resolve("garbage"))
        assertEquals(ThemeMode.SYSTEM, ThemeModePreferences.resolve("system"))
        assertEquals(ThemeMode.SYSTEM, ThemeModePreferences.resolve("dark"))
    }

    @Test
    fun `all theme names round trip`() {
        for (mode in ThemeMode.entries) {
            assertEquals(mode, ThemeModePreferences.resolve(mode.name))
        }
    }

    @Test
    fun `system follows the platform and explicit modes force their scheme`() {
        assertFalse(ThemeMode.SYSTEM.isDarkTheme(systemInDark = false))
        assertTrue(ThemeMode.SYSTEM.isDarkTheme(systemInDark = true))
        assertFalse(ThemeMode.LIGHT.isDarkTheme(systemInDark = false))
        assertFalse(ThemeMode.LIGHT.isDarkTheme(systemInDark = true))
        assertTrue(ThemeMode.DARK.isDarkTheme(systemInDark = false))
        assertTrue(ThemeMode.DARK.isDarkTheme(systemInDark = true))
        assertTrue(ThemeMode.OLED.isDarkTheme(systemInDark = false))
        assertTrue(ThemeMode.OLED.isDarkTheme(systemInDark = true))
    }

    @Test
    fun `oled mode is persisted by name`() {
        assertEquals(ThemeMode.OLED, ThemeModePreferences.resolve("OLED"))
    }

    @Test
    fun `mode names are distinct and stable`() {
        val names = ThemeMode.entries.map { it.name }
        assertEquals(listOf("SYSTEM", "LIGHT", "DARK", "OLED"), names)
        assertEquals(names.size, names.distinct().size)
    }
}
