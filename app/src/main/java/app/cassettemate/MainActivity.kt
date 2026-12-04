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
    companion object {
        /** Dev builds: an orientation forced with `--es orient port|land` wins over the app's own choice. */
        @Volatile var devOrient = false
    }

    /**
     * The deck and the menu screens stay landscape, locked the way round the player is held so they never flip.
     * The library and the case ([free]) turn with the device, but only if auto-rotate is on in Android's settings.
     */
    fun followRotation(free: Boolean) {
        if (devOrient) return
        requestedOrientation = if (free) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER else {
            @Suppress("DEPRECATION")
            when (windowManager.defaultDisplay.rotation) {
                android.view.Surface.ROTATION_270 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                android.view.Surface.ROTATION_90 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                // held upright (or the other landscape on a landscape-first device): the usual landscape
                else -> if (requestedOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE)
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        }
    }

    private lateinit var watcher: SessionWatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // full screen: the bars come back with a swipe from the edge and hide again
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        app.cassettemate.cassette.Fonts.init(assets)
        app.cassettemate.hunt.Finds.init(applicationContext)
        app.cassettemate.cassette.Lettering.init(applicationContext)
        devOrientation()
        devPlayer()
        watcher = SessionWatcher(applicationContext)
        setContent { AppRoot(watcher) }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        devOrientation()
        devPlayer()
    }

    /** Dev builds only: `am start ... --es orient port|land|auto` turns the app without touching the device's rotation setting. */
    private fun devOrientation() {
        if (!BuildConfig.APPLICATION_ID.endsWith(".dev")) return
        intent?.getStringExtra("orient")?.let { devOrient = it != "auto" }
        requestedOrientation = when (intent?.getStringExtra("orient")) {
            "port" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "land" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            "auto" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            else -> return
        }
    }

    /**
     * Dev builds only, for testing track changes without sitting through whole tracks:
     * `--es player play|pause|next` and `--ei seekEnd N` (jump to N seconds before the track ends).
     */
    private fun devPlayer() {
        if (!BuildConfig.APPLICATION_ID.endsWith(".dev")) return
        val cmd = intent?.getStringExtra("player")
        val end = intent?.getIntExtra("seekEnd", -1) ?: -1
        if (cmd == null && end < 0) return
        val f = app.cassettemate.playback.OwnPlayer.connect(this)
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            if (end >= 0 && c.duration > 0) c.seekTo(c.duration - end * 1000L)
            when (cmd) { "play" -> c.play(); "pause" -> c.pause(); "next" -> c.seekToNextMediaItem() }
            android.util.Log.i("CM.Dev", "player=$cmd seekEnd=$end → item ${c.currentMediaItemIndex} at ${c.currentPosition}/${c.duration}")
        }, mainExecutor)
        intent?.removeExtra("player"); intent?.removeExtra("seekEnd")
    }

    // follow other players only while we're on screen (no work in the background)
    override fun onStart() {
        super.onStart()
        watcher.start()
        @Suppress("DEPRECATION")
        app.cassettemate.ui.Hold.start(this) { windowManager.defaultDisplay.rotation * 90 }
    }

    override fun onStop() {
        watcher.stop()
        app.cassettemate.ui.Hold.stop()
        super.onStop()
    }
}
