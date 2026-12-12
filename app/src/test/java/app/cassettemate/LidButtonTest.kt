package app.cassettemate

import app.cassettemate.cassette.DeckRenderer
import app.cassettemate.cassette.Tape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.ui.unit.dp
import app.cassettemate.ui.lidColumns
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The deck's eject and lid buttons are its two black guides, level with each other, and only where there are plates. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LidButtonTest {
    private fun deck(w: Float, h: Float): DeckRenderer {
        val s = Tape.fitScale(w, h)
        return DeckRenderer(w / s, h / s, s)
    }

    @Test fun theGuidesAreTheButtonsAndLineUpAcrossTheCassette() {
        val d = deck(1334f, 750f)
        val eject = d.ejectAt!!; val lid = d.lidAt!!
        assertTrue("eject at ${eject.first}", eject.first < 0f)
        assertTrue("lid at ${lid.first}", lid.first > Tape.W)
        assertEquals(-eject.first, lid.first - Tape.W, .01f)   // as far out on one side as the other
        assertEquals(eject.second, lid.second, 0f)             // and level
        // each answers on its own guide and not the other, and not on the cassette or the lettering above
        assertTrue(d.onEject(eject.first, eject.second)); assertFalse(d.onEject(lid.first, lid.second))
        assertTrue(d.onLid(lid.first, lid.second)); assertFalse(d.onLid(eject.first, eject.second))
        assertFalse(d.onEject(eject.first, 21f)); assertFalse(d.onLid(lid.first, 21f))
        assertFalse(d.onEject(Tape.W / 2, eject.second)); assertFalse(d.onLid(Tape.W / 2, lid.second))
        // the whole guide, top to bottom, is the button
        assertTrue(d.onEject(eject.first, 35f)); assertTrue(d.onLid(lid.first, 58.5f))
    }

    @Test fun aScreenWithNoPlatesHasNoButtons() {
        val d = DeckRenderer(Tape.W + 2f, Tape.H + 2f, 10f)   // a screen no wider than the cassette: no plates
        assertNull(d.ejectAt); assertFalse(d.onEject(-3f, 46f)); assertFalse(d.onLid(Tape.W + 3f, 46f))
    }

    @Test fun aWideScreenHasBoth() {
        val d = deck(2400f, 1080f)
        assertNotNull(d.lidAt); assertNotNull(d.ejectAt)
    }

    @Test fun theLidsMenuUsesFewestColumnsThatShowEveryLidAtOnce() {
        // the R4 sideways (about 667 x 300 dp): twelve tiles in two rows
        assertEquals(6, lidColumns(12, 667.dp, 300.dp, 1.78f, 4))
        // a phone held upright: three across
        assertEquals(3, lidColumns(12, 375.dp, 667.dp, 1.78f, 2))
        // far too small to fit them all: the fallback, and the grid scrolls
        assertEquals(4, lidColumns(12, 300.dp, 100.dp, 1.78f, 4))
    }
}
