package app.cassettemate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.cassette.DeckRenderer
import app.cassettemate.cassette.Fonts
import app.cassettemate.cassette.Tape
import app.cassettemate.library.Library
import app.cassettemate.media.SessionWatcher
import app.cassettemate.media.ViewerState
import app.cassettemate.playback.SLEEP_FADE_MS
import app.cassettemate.playback.Sleep
import app.cassettemate.playback.SleepTimer
import app.cassettemate.playback.minutesLeft
import app.cassettemate.playback.sleepVolume
import app.cassettemate.ui.PlayerScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The sleep timer and settings buttons at the top of the deck's plates: they're where they're drawn, and they work. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w667dp-h375dp-land-xhdpi")
class DeckButtonsTest {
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

    private val out = System.getProperty("renders")?.let { File(it, "buttons").apply { mkdirs() } }
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @After fun off() = SleepTimer.cancel()

    private var settings = 0
    private var libraries = 0

    private fun show() {
        Fonts.init(ctx.assets)
        rule.setContent {
            PlayerScreen(ViewerState(), SessionWatcher(ctx), Library(emptyList()), onSettings = { settings++ }, onLibrary = { libraries++ })
        }
        settle()
    }

    private fun settle() {
        repeat(8) { rule.waitForIdle(); Thread.sleep(60); Shadows.shadowOf(Looper.getMainLooper()).idle() }
        rule.waitForIdle()
    }

    private fun save(name: String) {
        val dir = out ?: return
        lateinit var b: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
        }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val w get() = ctx.resources.displayMetrics.widthPixels.toFloat()
    private val h get() = ctx.resources.displayMetrics.heightPixels.toFloat()

    /** Where a point on the deck (mm) is on a landscape screen. */
    private fun onScreen(mm: Pair<Float, Float>): Offset {
        val s = Tape.fitScale(w, h)
        return Offset(w / 2 + (mm.first - Tape.W / 2) * s, h / 2 + (mm.second - Tape.H / 2) * s)
    }

    private fun deck(): DeckRenderer {
        val s = Tape.fitScale(w, h)
        return DeckRenderer(w / s, h / s, s)
    }

    private fun tap(at: Offset) {
        rule.onRoot().performTouchInput { click(at) }
        settle()
    }

    @Test fun theCogOpensSettings() {
        show(); save("idle")
        tap(onScreen(deck().settingsAt!!))
        assertEquals(1, settings)
        assertEquals("not the library", 0, libraries)
    }

    @Test fun theMoonOpensTheTimer_andAChoiceSetsIt() {
        show()
        tap(onScreen(deck().sleepAt!!))
        assertEquals("not the library, though its screw is close by", 0, libraries)
        rule.onNodeWithTag("sleepMenu").assertExists()
        save("menu")
        rule.onNodeWithText("30").performClick(); settle()
        rule.onNodeWithTag("sleepMenu").assertDoesNotExist()
        assertEquals(30, (SleepTimer.state.value as Sleep.Until).minutes)
        Thread.sleep(700); settle()   // the "Sleep in 30 min" badge goes
        save("armed")
    }

    @Test fun theLibraryScrewStillOpensTheLibrary() {
        show()
        tap(onScreen(Tape.SCREWS[Tape.LIB_SCREW]))
        assertEquals(1, libraries); assertEquals(0, settings)
    }

    @Test fun theFourButtonsDontAnswerForEachOther() {
        val d = deck()
        val (sx, sy) = d.sleepAt!!; val (cx, cy) = d.settingsAt!!
        assertTrue(d.onSleep(sx, sy)); assertTrue(d.onSettings(cx, cy))
        assertFalse(d.onSleep(cx, cy)); assertFalse(d.onSettings(sx, sy))
        for ((x, y) in listOf(sx to sy, cx to cy)) { assertFalse(d.onEject(x, y)); assertFalse(d.onLid(x, y)) }
        for ((x, y) in listOf(d.ejectAt!!, d.lidAt!!)) { assertFalse(d.onSleep(x, y)); assertFalse(d.onSettings(x, y)) }
        // nothing on the cassette, and not the lettering between the blocks
        assertFalse(d.onSleep(5f, 8f)); assertFalse(d.onSettings(95f, 8f))
        assertFalse(d.onSleep(sx, 24f)); assertFalse(d.onSettings(cx, 24f))
    }

    @Config(qualifiers = "w914dp-h411dp-land-420dpi") @Test fun onALongPhone() { show(); save("phone-20x9"); tap(onScreen(deck().settingsAt!!)); assertEquals(1, settings) }
    @Config(qualifiers = "w1024dp-h768dp-land-xhdpi") @Test fun onASquarishTablet() { show(); save("tablet-4x3"); tap(onScreen(deck().settingsAt!!)); assertEquals(1, settings) }
    @Config(qualifiers = "w375dp-h667dp-port-xhdpi") @Test fun upright() {
        show(); save("upright")
        SleepTimer.start(ctx, 45); settle(); save("upright-armed")
    }

    @Test fun aTimeOfYourOwnIsMadeAndKept() {
        show()
        tap(onScreen(deck().sleepAt!!))
        rule.onNodeWithText("my own time").performClick(); settle()
        rule.onNodeWithTag("sleepPicker", useUnmergedTree = true).assertExists(); save("picker")
        rule.onNodeWithText("+1").performClick(); rule.onNodeWithText("+1").performClick(); settle()
        rule.onNodeWithText("Start").performClick(); settle()
        assertEquals(22, (SleepTimer.state.value as Sleep.Until).minutes)
        assertEquals(22, SleepTimer.custom(ctx))
        rule.onNodeWithTag("sleepMenu").assertDoesNotExist()

        // next time it's a choice like the others, one tap; and it can be changed
        SleepTimer.cancel(); Thread.sleep(700); settle()
        tap(onScreen(deck().sleepAt!!)); save("menu-own")
        rule.onNodeWithText("22").performClick(); settle()
        assertEquals(22, (SleepTimer.state.value as Sleep.Until).minutes)
        Thread.sleep(700); settle()
        tap(onScreen(deck().sleepAt!!))
        rule.onNodeWithTag("sleepChange").performClick(); settle()
        rule.onNodeWithText("−10").performClick(); settle()
        rule.onNodeWithText("Start").performClick(); settle()
        assertEquals(12, SleepTimer.custom(ctx))
    }

    @Test fun theTimersSums() {
        assertEquals(30, minutesLeft(1_800_000, 0)); assertEquals(1, minutesLeft(1_800_000, 1_799_999)); assertEquals(0, minutesLeft(1_800_000, 1_800_000))
        assertEquals(1f, sleepVolume(SLEEP_FADE_MS * 3), 0f); assertEquals(.5f, sleepVolume(SLEEP_FADE_MS / 2), .001f); assertEquals(0f, sleepVolume(-100), 0f)
    }
}
