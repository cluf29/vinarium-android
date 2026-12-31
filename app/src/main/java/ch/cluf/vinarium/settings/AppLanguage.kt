package ch.cluf.vinarium.settings

import androidx.annotation.StringRes
import ch.cluf.vinarium.R

/**
 * Language of the interface chosen in the app. [SYSTEM] follows the Android
 * system language (or the per-app language on Android 13+); the other values
 * force a locale. Language names are autonyms ("Français", "English"…).
 */
enum class AppLanguage(
    val languageTag: String?,
    @StringRes val labelRes: Int,
) {
    SYSTEM(null, R.string.settings_language_system),
    FRENCH("fr", R.string.settings_language_french),
    ENGLISH("en", R.string.settings_language_english),
    GERMAN("de", R.string.settings_language_german),
    ITALIAN("it", R.string.settings_language_italian),
    SPANISH("es", R.string.settings_language_spanish),
}

/**
 * Pure resolution of the stored language preference, testable on the JVM.
 * Stored values are enum names; a missing or unknown value falls back to
 * [AppLanguage.SYSTEM].
 */
object AppLanguagePreferences {

    fun resolve(raw: String?): AppLanguage =
        AppLanguage.entries.firstOrNull { it.name == raw } ?: AppLanguage.SYSTEM

    /** Maps a language tag ("fr", "de-DE", "FR") to an explicit language. */
    fun fromLanguageTag(tag: String?): AppLanguage? {
        val normalized = tag?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val language = normalized.substringBefore('-')
        return AppLanguage.entries.firstOrNull { it.languageTag == language }
    }
}
