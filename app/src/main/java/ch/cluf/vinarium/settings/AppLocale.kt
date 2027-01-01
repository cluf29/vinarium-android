package ch.cluf.vinarium.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import java.util.Locale

/**
 * Applies the interface language:
 * - Android 13+ (API 33): `LocaleManager.setApplicationLocales` (platform
 *   per-app locale; SYSTEM = empty list);
 * - API 26–32: context wrapper (`createConfigurationContext`) in
 *   `MainActivity.attachBaseContext`, plus activity recreation, re-reading the
 *   preference from SharedPreferences.
 */
object AppLocale {

    fun localeFor(language: AppLanguage): Locale? =
        language.languageTag?.let { Locale.forLanguageTag(it) }

    /** Currently active language: LocaleManager on API 33+, stored preference otherwise. */
    fun currentLanguage(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            currentLanguageFromPlatform(context)?.let { return it }
        }
        return AppPrefs(context).language
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun currentLanguageFromPlatform(context: Context): AppLanguage? {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            ?: return null
        if (locales.isEmpty) return AppLanguage.SYSTEM
        return AppLanguagePreferences.fromLanguageTag(locales[0].language)
    }

    /** Persists the choice and applies it immediately. */
    fun apply(context: Context, language: AppLanguage) {
        AppPrefs(context).language = language
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            applyPlatformLocales(context, language)
        } else {
            context.findActivity()?.recreate()
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applyPlatformLocales(context: Context, language: AppLanguage) {
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        val locales = language.languageTag
            ?.let { LocaleList.forLanguageTags(it) }
            ?: LocaleList.getEmptyLocaleList()
        manager.setApplicationLocales(locales)
    }

    /** Fallback for API 26–32 in `Activity.attachBaseContext`; on 33+ the framework applies locales. */
    fun wrapContext(base: Context): Context =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            base
        } else {
            localizedContext(base)
        }

    /** Returns a context configured for the current app language (or [context] itself). */
    fun localizedContext(context: Context): Context {
        val locale = localeFor(currentLanguage(context)) ?: return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        return context.createConfigurationContext(configuration)
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
