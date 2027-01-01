package ch.cluf.vinarium

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.cluf.vinarium.core.DefaultLabels
import ch.cluf.vinarium.data.backup.BackupService
import ch.cluf.vinarium.data.db.SyncDao
import ch.cluf.vinarium.data.db.VinariumDb
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.net.OpenFoodFactsClient
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.data.repo.VinariumRepository
import ch.cluf.vinarium.data.sync.SyncEngine
import ch.cluf.vinarium.data.sync.SyncEngineImpl
import ch.cluf.vinarium.settings.AppLocale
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

    /** Localized default names, resolved at call time in the current app language. */
    private val defaultLabels: DefaultLabels = object : DefaultLabels {
        override val cellarName: String
            get() = localizedContext().getString(R.string.default_cellar_name)

        override fun shelfName(kind: ShelfKind, indexOneBased: Int): String {
            val res = when (kind) {
                ShelfKind.FRIDGE -> R.string.default_fridge_name
                ShelfKind.SHELF -> R.string.default_shelf_name
                ShelfKind.OTHER -> R.string.default_other_shelf_name
            }
            return localizedContext().getString(res, indexOneBased)
        }

        override fun compartmentLabel(indexOneBased: Int): String =
            localizedContext().getString(R.string.default_compartment_label, indexOneBased)

        private fun localizedContext() = AppLocale.localizedContext(appContext)
    }

    val repository: VinariumRepository = VinariumRepository(db, prefs, photoStore, defaultLabels)
    val openFoodFacts: OpenFoodFactsClient = OpenFoodFactsClient()

    /** Local backup export/restore orchestration. */
    val backupService: BackupService = BackupService(appContext, db, prefs, photoStore, BuildConfig.VERSION_NAME)

    /** Sync facade backed by the real Nextcloud sync engine. */
    val syncEngine: SyncEngine = SyncEngineImpl(prefs, syncDao, repository, photoStore, defaultLabels)

    /** Current theme, observable by Compose and persisted in [AppPrefs]. */
    var themeMode: ThemeMode by mutableStateOf(prefs.themeMode)
        private set

    /** Incremented after a full data replacement so every screen reloads. */
    var dataRevision: Int by mutableIntStateOf(0)
        private set

    fun updateThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        themeMode = mode
    }

    fun notifyDataReplaced() {
        dataRevision++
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
