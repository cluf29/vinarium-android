package ch.cluf.vinarium

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.cluf.vinarium.data.db.SyncDao
import ch.cluf.vinarium.data.db.VinariumDb
import ch.cluf.vinarium.data.net.OpenFoodFactsClient
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.data.repo.VinariumRepository
import ch.cluf.vinarium.data.sync.SyncEngine
import ch.cluf.vinarium.data.sync.SyncEngineImpl
import ch.cluf.vinarium.settings.AppPrefs
import ch.cluf.vinarium.settings.ThemeMode

/**
 * Process-wide singleton wiring the database, preferences, photo store and
 * repository. UI code calls `AppContainer.get(context).repository`; do the
 * same from an `Application` or `ViewModel` and keep blocking calls off the
 * main thread (Dispatchers.IO).
 */
class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext

    val db: VinariumDb = VinariumDb(appContext)
    val prefs: AppPrefs = AppPrefs(appContext)
    val photoStore: PhotoStore = PhotoStore(appContext)
    val syncDao: SyncDao = SyncDao(db)
    val repository: VinariumRepository = VinariumRepository(db, prefs, photoStore)
    val openFoodFacts: OpenFoodFactsClient = OpenFoodFactsClient()

    /** Sync facade backed by the real Nextcloud sync engine. */
    val syncEngine: SyncEngine = SyncEngineImpl(prefs, syncDao, repository, photoStore)

    /** Current theme, observable by Compose and persisted in [AppPrefs]. */
    var themeMode: ThemeMode by mutableStateOf(prefs.themeMode)
        private set

    fun updateThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        themeMode = mode
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
    }
}
