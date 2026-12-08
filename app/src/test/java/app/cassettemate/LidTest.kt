package app.cassettemate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.cassette.LidKind
import app.cassettemate.cassette.LidRenderer
import app.cassettemate.cassette.Tape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LidTest {
    @Test fun aLidSavedByNumberStaysTheSameLidOrTheNearest() {
        assertNull(LidKind.saved(null, 0))
        assertEquals(LidKind.SPLASH, LidKind.saved(null, 1))   // was Sport
        assertEquals(LidKind.SLIM, LidKind.saved(null, 2))
        assertEquals(LidKind.STRIPE, LidKind.saved(null, 3))
        assertEquals(LidKind.CLEAR, LidKind.saved(null, 4))
        assertEquals(LidKind.SLOT, LidKind.saved(null, 5))     // was Metal
    }

    @Test fun aLidSavedByNameWinsOverTheOldNumber() {
        assertEquals(LidKind.CURVE, LidKind.saved("CURVE", 2))
        assertNull(LidKind.saved("", 2))                       // turned off since
    }

    @Test fun everyLidLoadsWithItsLatchOnTheScreenAndAWindowOnTheTape() {
        val assets = ApplicationProvider.getApplicationContext<android.content.Context>().assets
        val s = Tape.fitScale(1334f, 750f)
        val screen = RectF(Tape.W / 2 - 1334 / s / 2, Tape.H / 2 - 750 / s / 2, Tape.W / 2 + 1334 / s / 2, Tape.H / 2 + 750 / s / 2)
        for (kind in LidKind.entries) {
            val lid = LidRenderer(kind, 1334 / s, 750 / s, s, assets)
            val room = RectF(screen).apply { inset(-1f, -1f) }
            assertTrue("$kind latch ${lid.latch}", room.contains(lid.latch))
            // the shut keys tray takes touches in the last 60 px on the right
            assertTrue("$kind latch is under the keys tray", (lid.latch.centerX() - screen.left) * s < 1334 - 60)
            val b = Bitmap.createBitmap(1334, 750, Bitmap.Config.ARGB_8888)
            lid.draw(Canvas(b).apply { scale(s, s); translate(-screen.left, -screen.top) }, 0f, 2600f / s)
            // the left reel can be seen through every one (sampled off its centre, where one has a dot printed)
            val x = ((32f - screen.left) * s).toInt(); val y = ((30f - screen.top) * s).toInt()
            assertTrue("$kind covers the reel", android.graphics.Color.alpha(b.getPixel(x, y)) < 200)
            lid.release()
        }
    }
}
