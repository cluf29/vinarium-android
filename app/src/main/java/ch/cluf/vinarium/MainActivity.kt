package ch.cluf.vinarium

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import ch.cluf.vinarium.data.sync.SyncScheduler
import ch.cluf.vinarium.settings.AppLocale
import ch.cluf.vinarium.settings.ThemeMode
import ch.cluf.vinarium.settings.isDarkTheme
import ch.cluf.vinarium.ui.VinariumAppRoot
import ch.cluf.vinarium.ui.theme.VinariumTheme

class MainActivity : ComponentActivity() {
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var networkWasLost = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = AppContainer.get(this)
        setContent {
            val themeMode = container.themeMode
            VinariumTheme(
                darkTheme = themeMode.isDarkTheme(isSystemInDarkTheme()),
                oledBlack = themeMode == ThemeMode.OLED,
            ) {
                VinariumAppRoot(container)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val prefs = AppContainer.get(this).prefs
        if (prefs.linked && SyncScheduler.shouldSyncOnForeground(prefs.lastSyncAt)) {
            SyncScheduler.syncSoon(this)
        }
        registerNetworkCallback()
    }

    override fun onStop() {
        unregisterNetworkCallback()
        super.onStop()
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (networkWasLost) {
                    networkWasLost = false
                    if (AppContainer.get(applicationContext).prefs.linked) {
                        SyncScheduler.syncSoon(applicationContext)
                    }
                }
            }

            override fun onLost(network: Network) {
                networkWasLost = true
            }
        }
        try {
            connectivity.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (_: Throwable) {
            // Missing permission or platform restriction: other triggers still apply.
        }
    }

    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        networkCallback = null
        try {
            val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            connectivity?.unregisterNetworkCallback(callback)
        } catch (_: Throwable) {
            // Best effort.
        }
    }
}
