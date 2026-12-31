package ch.cluf.vinarium

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ch.cluf.vinarium.ui.VinariumAppRoot
import ch.cluf.vinarium.ui.theme.VinariumTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = AppContainer.get(this)
        setContent {
            VinariumTheme {
                VinariumAppRoot(container)
            }
        }
    }
}
