package app.cassettemate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.cassettemate.media.SessionWatcher
import app.cassettemate.ui.AppRoot

class MainActivity : ComponentActivity() {
    private lateinit var watcher: SessionWatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // full screen: the bars come back with a swipe from the edge and hide again
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        devOrientation()
        watcher = SessionWatcher(applicationContext)
        setContent { AppRoot(watcher) }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        devOrientation()
    }

    /** Dev builds only: `am start ... --es orient port|land|auto` turns the app without touching the device's rotation setting. */
    private fun devOrientation() {
        if (!BuildConfig.APPLICATION_ID.endsWith(".dev")) return
        requestedOrientation = when (intent?.getStringExtra("orient")) {
            "port" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "land" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            "auto" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            else -> return
        }
    }

    // follow other players only while we're on screen (no work in the background)
    override fun onStart() {
        super.onStart()
        watcher.start()
    }

    override fun onStop() {
        watcher.stop()
        super.onStop()
    }
}
