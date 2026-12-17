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

    /** The way the player was last held sideways (Surface rotation in degrees: 90 or 270 on a phone, 0 or 180 on a naturally landscape tablet). */
    private var lastLand = 90

    /** The screen's own turn now, in degrees (Surface.ROTATION_* × 90). */
    @Suppress("DEPRECATION")
    fun displayTurn(): Int = windowManager.defaultDisplay.rotation * 90

    /**
     * Which landscape the deck is in (90 or 270): the way the player is held, if that's sideways; held upright, the
     * side it was last on. It goes by the hand, never by what the screen last did, so the deck can't be left the wrong
     * way round. [followRotation] locks to it, and the tape flying in from the case lands turned to match.
     */
    fun deckLandscape(): Int {
        app.cassettemate.ui.Hold.held.intValue.let { if (app.cassettemate.ui.Hold.isLandscape(it)) lastLand = it }
        return lastLand
    }

    /** How far the deck is turned from the screen as it's drawn now (0 in landscape), clockwise in degrees. */
    fun deckTurn(): Int {
        app.cassettemate.ui.Hold.screen.intValue   // read so the deck is redrawn when the screen turns end for end
        return Math.floorMod(deckLandscape() - displayTurn(), 360)
    }

    /**
     * The deck, the library and the case ([free]) take the way the player is held ([Hold.held]), whether or not Android's
     * auto-rotate is on: with it off, following Android swung them to portrait however the player was being held. So
     * Android's swipes (home, open apps, screenshot) are along the real bottom; held upright, the deck draws itself on
     * its side in the upright screen. The menu screens stay landscape, turning end for end.
     */
    fun followRotation(free: Boolean) {
        if (devOrient) return
        val held = app.cassettemate.ui.Hold.held.intValue
        val deck = deckLandscape()
        val to = if (free) held else deck
        // the icons' quarter-turn for the screen as it's about to be (the sensor only says again when it's moved)
        app.cassettemate.ui.Hold.turn.intValue = Math.floorMod(held - to, 360)
        requestedOrientation = app.cassettemate.ui.Hold.orientationFor(to)
    }

    private lateinit var watcher: SessionWatcher

    // a half turn changes no size, so nothing else would say the screen had turned
    private val screenTurned = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) { app.cassettemate.ui.Hold.screen.intValue = displayTurn() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // which way round this device is naturally (a phone's screen is tall at rotation 0, a tablet's usually wide)
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.let { d ->
            val m = android.util.DisplayMetrics().also { d.getRealMetrics(it) }
            app.cassettemate.ui.Hold.naturalLandscape = app.cassettemate.ui.Hold.naturalLandscapeOf(m.widthPixels, m.heightPixels, d.rotation * 90)
            lastLand = if (app.cassettemate.ui.Hold.naturalLandscape) 0 else 90
        }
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
        app.cassettemate.library.SavedPictures.init(applicationContext)
        resources.displayMetrics.let { app.cassettemate.ui.Spines.sizeFor(minOf(it.widthPixels, it.heightPixels)) }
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
        if (app.cassettemate.ui.MediaKeys.hold(event)) return true   // next / previous: the deck skips or winds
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
        getSystemService(android.hardware.display.DisplayManager::class.java).registerDisplayListener(screenTurned, null)
    }

    override fun onStop() {
        app.cassettemate.ui.MediaKeys.letGo()
        watcher.stop()
        app.cassettemate.ui.Hold.stop()
        getSystemService(android.hardware.display.DisplayManager::class.java).unregisterDisplayListener(screenTurned)
        super.onStop()
    }
}
