package app.cassettemate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.session.PlaybackState
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.cassette.LevelMeter
import app.cassettemate.cassette.LidKind
import app.cassettemate.cassette.LidRenderer
import app.cassettemate.cassette.Tape
import app.cassettemate.library.Album
import app.cassettemate.library.LibraryStore
import app.cassettemate.media.SessionInfo
import app.cassettemate.media.SessionWatcher
import app.cassettemate.media.ViewerState
import app.cassettemate.playback.Levels
import app.cassettemate.ui.CaseScreen
import app.cassettemate.ui.LibraryScreen
import app.cassettemate.ui.PlayerScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.pow

/**
 * The moving pictures on the project page: the app's own screens, driven by touches with its clock stepped a frame at
 * a time, so every movement is the app's and none of it depends on how fast this computer draws. The music is the
 * made-up music of [ShowcaseShots]. `./gradlew testDebugUnitTest -Prenders --tests '*ShowcaseGifs*'` writes the frames to
 * app/build/renders/gifs/, and `tools/make-gifs.sh` turns them into the GIFs in docs/showcase.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w667dp-h375dp-land-xhdpi", instrumentedPackages = ["app.cassettemate.ui"])
class ShowcaseGifs {
    @get:Rule(order = 0) val host = object : ExternalResource() {
        override fun before() {
            val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
            val cn = ComponentName(ctx.packageName, ComponentActivity::class.java.name)
            Shadows.shadowOf(ctx.packageManager).apply {
                addOrUpdateActivity(ActivityInfo().apply { name = cn.className; packageName = cn.packageName })
                addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            }
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val music = ShowcaseShots()

    // ------------------------------------------------------------------------------------------------ the stage

    private var state by mutableStateOf(ViewerState())
    private var covered by mutableStateOf(false)
    private var rackUp by mutableStateOf(false)
    private var case by mutableStateOf<Pair<Album, Rect?>?>(null)
    private var caseUp by mutableStateOf(false)
    private var landing by mutableStateOf(false)
    private var narrow by mutableStateOf(0)
    private lateinit var watcher: SessionWatcher

    private fun session(album: Album, index: Int, playing: Boolean, at: Long = 60_000L) = album.tracks[index].let { t ->
        SessionInfo(
            ctx.packageName, "Cassette Mate", t.title, album.artist, album.title, album.artist, t.no.toLong(),
            album.tracks.size.toLong(), 1, (album.year ?: 0).toLong(), t.durationMs, null, "",
            if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
            at, SystemClock.elapsedRealtime(), 1f, 0L, mediaId = t.id.toString(), own = true,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun show(s: SessionInfo) {
        state = ViewerState(true, listOf(s), s)
        val f = SessionWatcher::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (f.get(watcher) as MutableStateFlow<ViewerState>).value = state
    }

    private fun play(playing: Boolean) {
        val s = state.active!!
        show(s.copy(stateCode = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
            positionMs = s.positionNow(), updateTime = SystemClock.elapsedRealtime()))
    }

    private fun stage(first: String, track: Int = 0) {
        music.build()
        watcher = SessionWatcher(ctx)
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("lidName", "").putInt("libTab", 0).putInt("org", 0).commit()
        show(session(album(first), track, true))
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (caseUp && !landing) 0f else 1f }) {
                    PlayerScreen(
                        state, watcher, music.library, covered = covered, hideTape = landing,
                        onSettings = {}, onLibrary = {},
                    )
                }
                if (rackUp && !caseUp) Box(Modifier.fillMaxSize().padding(end = narrow.dp)) {
                    LibraryScreen(music.library, LibraryStore.Status.READY, null, null, {}, {}, { a, r -> case = a to r }, {}, {})
                }
                case?.let { (a, from) ->
                    CaseScreen(
                        a, from, nowIndex = -1,
                        onShown = { caseUp = true },
                        onPrepare = { ti -> show(session(a, ti, false, 0L)) },
                        onFly = { landing = true; rackUp = false },
                        onDone = { play(true); landing = false; case = null; caseUp = false },
                        onLibrary = {},
                    )
                }
            }
        }
        settle()
        rule.mainClock.autoAdvance = false
    }

    private fun album(title: String) = music.library.albums.first { it.title == title }

    /** Lets the background work (covers, labels, lids) finish. */
    private fun settle() = repeat(30) {
        Thread.sleep(60)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!rule.mainClock.autoAdvance) rule.mainClock.advanceTimeByFrame() else rule.waitForIdle()
    }

    // ------------------------------------------------------------------------------------------------ filming

    private var reel = ""
    private var shot = 0
    private var beat = 0f

    private fun dir() = File(System.getProperty("renders"), "gifs/$reel")

    private fun action(name: String) { reel = name; shot = 0; dir().deleteRecursively(); dir().mkdirs() }

    /** A made-up signal with a beat in it, for the meter: the app's own measuring turns it into lamps. */
    private fun sound() {
        val t = beat
        fun amp(side: Float): Float {
            val kick = exp(-((t % .6f) / .16f))
            val snare = exp(-(((t + .3f) % 1.2f) / .1f))
            val wobble = .05f * sin(t * 7.3f + side * 2.1f) + .04f * sin(t * 17.9f + side)
            val lamps = (.52f + .34f * kick + .14f * snare + wobble + side * .025f * sin(t * 3.1f)).coerceIn(0f, 1f)
            return 10f.pow((-40f + lamps * 37f) / 20f)
        }
        val frames = 4800 * 3
        val b = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        val l = amp(-1f); val r = amp(1f)
        repeat(frames) { b.putFloat(l); b.putFloat(r) }
        b.flip()
        Levels.clear()
        Levels.measure(b, androidx.media3.common.C.ENCODING_PCM_FLOAT, 2, 48_000, 0L)
        Levels.position(0L)
    }

    /** One frame, [ms] on from the last. */
    private fun tick(ms: Long = 40, keep: Boolean = true) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        beat += ms / 1000f
        rule.mainClock.advanceTimeBy(ms)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!keep) return
        sound()
        lateinit var b: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
        }
        File(dir(), "%04d.png".format(shot++)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    private fun film(frames: Int) = repeat(frames) { tick() }

    private val w get() = ctx.resources.displayMetrics.widthPixels.toFloat()
    private val h get() = ctx.resources.displayMetrics.heightPixels.toFloat()
    private val s get() = Tape.fitScale(w, h)

    /** A point on the deck, in the cassette's millimetres, as a point on the screen. */
    private fun mm(x: Float, y: Float) = Offset(w / 2 + (x - Tape.W / 2) * s, h / 2 + (y - Tape.H / 2) * s)

    /** A tap that stays down long enough to be seen going in. */
    private fun press(at: Offset, held: Int = 3) {
        rule.onRoot().performTouchInput { down(at) }
        film(held)
        rule.onRoot().performTouchInput { up() }
    }

    private fun doubleTap(at: Offset) {
        rule.onRoot().performTouchInput { down(at); up() }
        rule.onRoot().performTouchInput { down(at); up() }
    }

    private val eject get() = mm(-1.8f - 11f * .31f, 46.8f)
    private val lids get() = mm(Tape.W + 1.8f + 11f * .31f, 46.8f)

    // ------------------------------------------------------------------------------------------------ the pictures

    @Test fun ejectAndBack() {
        stage("Night Frequencies", 2)
        action("eject")
        film(20)
        press(eject)
        play(false)
        film(36)
        // as when the library is shut with nothing picked: the same tape drops back in
        covered = true; tick(keep = false); covered = false
        film(34)
        play(true)
        film(24)
    }

    @Test fun labelStyles() {
        stage("Long Way Down the Dial", 1)
        action("labels")
        film(20)
        repeat(6) {
            doubleTap(mm(20f, 30f))
            tick()
            settle()       // the new label is made off the screen's thread
            film(27)
        }
    }

    @Test fun lidsMenu() {
        stage("Colour Bars", 3)
        action("lids")
        film(16)
        press(lids)
        film(6)
        settle()           // the little pictures of each lid
        film(40)
        rule.onNodeWithText(LidKind.CLEAR.title).performClick()
        film(40)
        // its latch opens it, and the tab along the bottom shuts it again
        val latch = LidRenderer(LidKind.CLEAR, w / s, h / s, s, ctx.assets).let { l -> l.latch.run { mm(centerX(), centerY()) }.also { l.release() } }
        press(latch, 2)
        film(34)
        press(Offset(w / 2, h - 14f), 2)
        film(30)
    }

    @Test fun albumToTape() {
        stage("Night Frequencies")
        play(false)
        rackUp = true
        narrow = 40; settle(); narrow = 0; settle()
        action("load")
        film(30)
        // a spine is tapped: the case comes out of the rack
        case = album("Long Way Down the Dial") to Rect(w * .02f, h * .80f, w * .49f, h * .90f)
        // filmed while it's built, so none of its way out goes by unseen
        var waited = 0
        while (!caseUp && waited++ < 60) { Thread.sleep(80); tick() }
        film(40)
        rule.onRoot().performTouchInput { down(Offset(w * .25f, h * .45f)); up() }
        repeat(150) { if (case != null) tick() }
        film(40)
    }

    @Test fun keysTray() {
        stage("Iron Oxide", 1)
        action("keys")
        film(16)
        rule.onRoot().performTouchInput { down(Offset(w - 20f, h * .4f)); moveTo(Offset(w * .72f, h * .4f), 120); up() }
        film(30)
        press(Offset(w * .908f, h * .747f))       // PAUSE
        play(false)
        film(30)
        press(Offset(w * .908f, h * .267f))       // PLAY
        play(true)
        film(24)
        rule.onRoot().performTouchInput { down(Offset(w * .3f, h * .4f)); up() }
        film(24)
    }

    @Config(qualifiers = "w914dp-h411dp-land-420dpi")
    @Test fun levelMeter() {
        stage("High Bias", 2)
        action("meter")
        val density = ctx.resources.displayMetrics.density
        val spot = LevelMeter.spot(w / s, h / s, s / density)!!
        val m = LevelMeter(spot, s)
        film(70)
        press(mm(m.buttonX, m.buttonY))
        film(26)
        press(mm(m.buttonX, m.buttonY))
        film(50)
    }
}
