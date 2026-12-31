package ch.cluf.vinarium

import android.app.Application

class VinariumApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.get(this)
    }
}
