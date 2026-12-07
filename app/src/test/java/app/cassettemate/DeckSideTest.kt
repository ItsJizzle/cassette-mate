package app.cassettemate

import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE as LANDSCAPE
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT as PORTRAIT
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE as REVERSE
import app.cassettemate.ui.Hold
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which way round the screen is asked to be, as the player is turned and the library opened and shut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeckSideTest {
    private val activity = Robolectric.buildActivity(MainActivity::class.java).get()

    /** Held so that screen rotation [held] is the right way up, with the library [out] or not. */
    private fun turn(held: Int, out: Boolean = false): Int {
        Hold.held.intValue = held
        activity.followRotation(out)
        return activity.requestedOrientation
    }

    /** Once left upside down after the library had been out that way round, with no way back from the deck. */
    @Test fun deckTurnsEndForEndAndBack() {
        assertEquals(LANDSCAPE, turn(90))
        assertEquals(REVERSE, turn(270, out = true))
        assertEquals(REVERSE, turn(270))
        assertEquals(LANDSCAPE, turn(90))
    }

    @Test fun uprightKeepsTheDeckOnItsLastSide() {
        assertEquals(REVERSE, turn(270))
        assertEquals(REVERSE, turn(0))
        assertEquals(PORTRAIT, turn(0, out = true))
        assertEquals(REVERSE, turn(0))
        assertEquals(LANDSCAPE, turn(90))
    }

    /** The keys' icons are turned for the screen as it's asked to be, without waiting for the sensor. */
    @Test fun iconsMatchTheNewSide() {
        turn(270); assertEquals(0, Hold.turn.intValue)
        turn(0); assertEquals(90, Hold.turn.intValue)      // deck on 270, held upright
        turn(0, out = true); assertEquals(0, Hold.turn.intValue)
    }
}
