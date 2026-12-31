package ch.cluf.vinarium

import android.app.Application
import ch.cluf.vinarium.data.sync.SyncScheduler

class VinariumApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val container = AppContainer.get(this)
        if (container.prefs.linked) {
            SyncScheduler.schedulePeriodic(this)
        }
    }
}
