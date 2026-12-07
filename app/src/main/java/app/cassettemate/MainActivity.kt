package app.cassettemate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.cassettemate.media.SessionWatcher
import app.cassettemate.ui.AppRoot
import app.cassettemate.ui.HomeHandle
import app.cassettemate.ui.VolumeBar

class MainActivity : ComponentActivity() {
    companion object {
        /** Dev builds: an orientation forced with `--es orient port|land` wins over the app's own choice. */
        @Volatile var devOrient = false
    }

    /** The landscape the deck last used (Surface rotation in degrees, 90 or 270), to go back to when held upright. */
    private var lastLand = 90

    /** The screen's own turn now, in degrees (Surface.ROTATION_* × 90). */
    @Suppress("DEPRECATION")
    fun displayTurn(): Int = windowManager.defaultDisplay.rotation * 90

    /**
     * Which landscape the deck will come back in (90 or 270): the screen's own, if it's landscape now; else, held
     * upright, the one it was in before. [followRotation] locks to it, and the tape flying in from the case lands
     * turned to match, so the hand-over is seamless.
     */
    fun deckLandscape(): Int = displayTurn().let { r -> if (r == 90 || r == 270) r else lastLand }

    /** How far the deck will be turned from the screen as it's drawn now (0 in landscape), clockwise in degrees. */
    fun deckTurn(): Int = Math.floorMod(deckLandscape() - displayTurn(), 360)

    /**
     * The deck and the menu screens stay landscape, locked the way round the player is held so they never flip.
     * The library and the case ([free]) come out the way the player is held ([Hold.held]), whether or not Android's
     * auto-rotate is on: with it off, following Android swung them to portrait however the player was being held.
     */
    fun followRotation(free: Boolean) {
        if (devOrient) return
        if (free) { displayTurn().takeIf { it == 90 || it == 270 }?.let { lastLand = it } }
        requestedOrientation = when (if (free) app.cassettemate.ui.Hold.held.intValue else deckLandscape()) {
            0 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            180 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            270 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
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
        // turning between the deck and the library or case: switch at once rather than spin a snapshot of the old
        // screen round (the deck is drawn so it looks the same either side of the turn, so a cut doesn't show)
        window.attributes = window.attributes.also { it.rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT }
        app.cassettemate.cassette.Fonts.init(assets)
        app.cassettemate.cassette.Finish.load(applicationContext)
        app.cassettemate.cassette.DeckMotion.load(applicationContext)
        app.cassettemate.hunt.Finds.init(applicationContext)
        app.cassettemate.cassette.Lettering.init(applicationContext)
        devOrientation()
        devPlayer()
        watcher = SessionWatcher(applicationContext)
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                AppRoot(watcher)
                HomeHandle()   // a home bar on the player's real bottom edge when held upright
                VolumeBar()    // and the volume bar there too (Android's would lie along a side)
            }
        }
    }

    // the player's own media buttons: shown on the deck's key bar, then passed on untouched to whichever player is playing
    // (the volume buttons are ours while it's held upright, see Volume)
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (app.cassettemate.ui.Volume.key(this, event)) return true
        app.cassettemate.ui.MediaKeys.see(event)
        return super.dispatchKeyEvent(event)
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
        // `--ei turn 0|90|180|270` acts as if the player were held that way round (until it's next moved)
        intent?.getIntExtra("turn", -1)?.takeIf { it >= 0 }?.let {
            app.cassettemate.ui.Hold.turn.intValue = it
            app.cassettemate.ui.Hold.held.intValue = (displayTurn() + it) % 360
            intent?.removeExtra("turn")
        }
        // `--es mkey next|prev|play` shows that media key pressed on the key bar, without sending it to any player
        intent?.getStringExtra("mkey")?.let { k ->
            val code = when (k) { "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT; "prev" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS; else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
            android.util.Log.i("CM.Dev", "mkey $k")
            // a moment later, so the deck is on screen to show it
            window.decorView.postDelayed({ app.cassettemate.ui.MediaKeys.see(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code)) }, 600)
            window.decorView.postDelayed({ app.cassettemate.ui.MediaKeys.see(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code)) }, 820)
            intent?.removeExtra("mkey")
        }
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
