package ch.cluf.vinarium.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageTest {

    @Test
    fun `missing or unknown stored values fall back to system`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguagePreferences.resolve(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguagePreferences.resolve(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguagePreferences.resolve("garbage"))
        assertEquals(AppLanguage.SYSTEM, AppLanguagePreferences.resolve("fr"))
    }

    @Test
    fun `all language names round trip`() {
        for (language in AppLanguage.entries) {
            assertEquals(language, AppLanguagePreferences.resolve(language.name))
        }
        assertEquals(AppLanguage.SYSTEM, AppLanguagePreferences.resolve("SYSTEM"))
    }

    @Test
    fun `language tags map to explicit languages`() {
        assertEquals(AppLanguage.FRENCH, AppLanguagePreferences.fromLanguageTag("fr"))
        assertEquals(AppLanguage.ENGLISH, AppLanguagePreferences.fromLanguageTag("en"))
        assertEquals(AppLanguage.GERMAN, AppLanguagePreferences.fromLanguageTag("de"))
        assertEquals(AppLanguage.ITALIAN, AppLanguagePreferences.fromLanguageTag("it"))
        assertEquals(AppLanguage.SPANISH, AppLanguagePreferences.fromLanguageTag("es"))
        assertEquals(AppLanguage.GERMAN, AppLanguagePreferences.fromLanguageTag("DE-at"))
        assertEquals(AppLanguage.SPANISH, AppLanguagePreferences.fromLanguageTag(" es "))
        assertNull(AppLanguagePreferences.fromLanguageTag(null))
        assertNull(AppLanguagePreferences.fromLanguageTag(""))
        assertNull(AppLanguagePreferences.fromLanguageTag("pt"))
    }

    @Test
    fun `system has no tag and explicit languages have distinct tags`() {
        assertNull(AppLanguage.SYSTEM.languageTag)
        val tags = AppLanguage.entries.mapNotNull { it.languageTag }
        assertEquals(5, tags.size)
        assertEquals(tags.size, tags.distinct().size)
        assertEquals(setOf("fr", "en", "de", "it", "es"), tags.toSet())
    }

    @Test
    fun `labels are distinct and defined`() {
        val labels = AppLanguage.entries.map { it.labelRes }
        assertEquals(labels.size, labels.distinct().size)
        assertTrue(labels.all { it != 0 })
        assertNotNull(AppLanguagePreferences.fromLanguageTag("fr"))
    }
}
