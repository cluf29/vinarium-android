package ch.cluf.vinarium.settings

import android.content.Context

/**
 * App preferences stored in SharedPreferences:
 * `nextcloudUrl`, `login`, `appPassword`, `linked`, `syncCursor`, `lastSyncAt`,
 * `themeMode`, `language`.
 * No secret is ever logged or exported.
 */
class AppPrefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var nextcloudUrl: String?
        get() = prefs.getString(KEY_NEXTCLOUD_URL, null)
        set(value) {
            val normalized = value?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
            prefs.edit().putNullableString(KEY_NEXTCLOUD_URL, normalized).apply()
        }

    var login: String?
        get() = prefs.getString(KEY_LOGIN, null)
        set(value) {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
            prefs.edit().putNullableString(KEY_LOGIN, normalized).apply()
        }

    /** Nextcloud app password, encrypted at rest with an Android Keystore key. */
    var appPassword: String?
        get() = prefs.getString(KEY_APP_PASSWORD, null)?.let { SecretCipher.decrypt(it) }
        set(value) {
            val normalized = value?.takeIf { it.isNotEmpty() }?.let { SecretCipher.encrypt(it) }
            prefs.edit().putNullableString(KEY_APP_PASSWORD, normalized).apply()
        }

    var linked: Boolean
        get() = prefs.getBoolean(KEY_LINKED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LINKED, value).apply()
        }

    /** User-selected appearance theme (default: follow system). */
    var themeMode: ThemeMode
        get() = ThemeModePreferences.resolve(prefs.getString(KEY_THEME_MODE, null))
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.name).apply()
        }

    /** User-selected interface language (default: follow system). */
    var language: AppLanguage
        get() = AppLanguagePreferences.resolve(prefs.getString(KEY_LANGUAGE, null))
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value.name).apply()
        }

    /** Last sync sequence number applied from the server (0 = none yet). */
    var syncCursor: Long
        get() = prefs.getLong(KEY_SYNC_CURSOR, 0L)
        set(value) {
            prefs.edit().putLong(KEY_SYNC_CURSOR, value).commit()
        }

    /** ISO-8601 timestamp of the last successful sync, or null. */
    var lastSyncAt: String?
        get() = prefs.getString(KEY_LAST_SYNC_AT, null)
        set(value) {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
            prefs.edit().putNullableString(KEY_LAST_SYNC_AT, normalized).apply()
        }

    /** UUID of the cellar currently selected in the UI (null = oldest cellar). */
    var activeCellarUuid: String?
        get() = prefs.getString(KEY_ACTIVE_CELLAR_UUID, null)
        set(value) {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
            prefs.edit().putNullableString(KEY_ACTIVE_CELLAR_UUID, normalized).apply()
        }

    val isConfigured: Boolean
        get() = !nextcloudUrl.isNullOrBlank() && !login.isNullOrBlank() && !appPassword.isNullOrBlank()

    /** Clears credentials, link state, cursor and last sync timestamp. */
    fun clearLink() {
        prefs.edit()
            .remove(KEY_NEXTCLOUD_URL)
            .remove(KEY_LOGIN)
            .remove(KEY_APP_PASSWORD)
            .remove(KEY_LINKED)
            .remove(KEY_SYNC_CURSOR)
            .remove(KEY_LAST_SYNC_AT)
            .commit()
    }

    private fun android.content.SharedPreferences.Editor.putNullableString(
        key: String,
        value: String?,
    ): android.content.SharedPreferences.Editor =
        if (value == null) remove(key) else putString(key, value)

    companion object {
        const val PREFS_NAME = "vinarium_prefs"
        const val KEY_NEXTCLOUD_URL = "nextcloud_url"
        const val KEY_LOGIN = "nextcloud_login"
        const val KEY_APP_PASSWORD = "nextcloud_app_password"
        const val KEY_LINKED = "linked"
        const val KEY_SYNC_CURSOR = "sync_cursor"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_ACTIVE_CELLAR_UUID = "active_cellar_uuid"
    }
}
