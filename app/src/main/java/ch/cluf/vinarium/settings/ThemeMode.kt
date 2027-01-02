package ch.cluf.vinarium.settings

/**
 * Theme chosen in the app. [SYSTEM] follows the Android light/dark setting;
 * [LIGHT] and [DARK] force the theme; [OLED] forces the dark theme with a
 * pure black background.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    OLED,
}

/**
 * Pure resolution of the stored theme preference, testable on the JVM.
 * Stored values are enum names; a missing or unknown value falls back to
 * [ThemeMode.SYSTEM].
 */
object ThemeModePreferences {

    fun resolve(raw: String?): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
}

/** Whether the app should use the dark colour scheme. */
fun ThemeMode.isDarkTheme(systemInDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemInDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.OLED -> true
}
