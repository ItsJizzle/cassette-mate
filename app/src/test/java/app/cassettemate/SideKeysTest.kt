package app.cassettemate

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import app.cassettemate.playback.KEY_HOLD_MS
import app.cassettemate.ui.MediaKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration

/** Next and previous with the deck on screen: a press skips, held they wind. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SideKeysTest {
    private val did = mutableListOf<String>()
    private var playing = true
    private val deck = object : MediaKeys.Deck {
        override val ready get() = playing
        override fun skip(dir: Int) { did += "skip $dir" }
        override fun wind(dir: Int) { did += "wind $dir" }
    }

    @After fun gone() { MediaKeys.deck = null }

    private fun key(action: Int, code: Int, repeat: Int = 0): Boolean {
        val now = SystemClock.uptimeMillis()
        return MediaKeys.hold(KeyEvent(now, now, action, code, repeat))
    }
    private fun pass(ms: Long) = Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun aPressSkipsAsItComesUp() {
        MediaKeys.deck = deck
        assertTrue(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT))
        pass(100)
        assertEquals(emptyList<String>(), did)
        assertTrue(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT))
        pass(KEY_HOLD_MS * 2)
        assertEquals(listOf("skip 1"), did)
    }

    @Test fun heldItWinds_andDoesNotSkip() {
        MediaKeys.deck = deck
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        pass(KEY_HOLD_MS + 50)
        assertTrue("its repeats are ours too", key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS, repeat = 3))
        assertEquals(listOf("wind -1"), did)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        assertEquals(listOf("wind -1", "wind 0"), did)
    }

    @Test fun leavingTheScreenMidWindLetsGo() {
        MediaKeys.deck = deck
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT)
        pass(KEY_HOLD_MS + 50)
        MediaKeys.deck = null
        assertEquals(listOf("wind 1", "wind 0"), did)
    }

    @Test fun withoutADeckOrAPlayerTheKeysAreLeftAlone() {
        assertFalse(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT))
        MediaKeys.deck = deck; playing = false
        assertFalse(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse("play/pause is never ours", key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }
}
