package app.cassettemate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.LabelText
import app.cassettemate.cassette.Tape
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** A solid shell's tape is only drawn where its holes can show it: that must change nothing you could see. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TapeTrimTest {
    private fun picture(r: CassetteRenderer, scale: Float, p: Float, turned: Boolean, trim: Boolean): IntArray {
        val w = (Tape.W * scale).toInt(); val h = (Tape.H * scale).toInt()
        val b = Bitmap.createBitmap(if (turned) h else w, if (turned) w else h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (turned) { c.translate(h.toFloat(), 0f); c.rotate(90f) }
        c.scale(scale, scale)
        r.draw(c, (p * 200_000).toLong(), 200_000L, 0L, trim = trim)
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }

    @Test fun trimmingChangesNothing() {
        // a strong colour on its own gives a solid shell, two give a two-tone one
        for (colours in listOf(listOf(Color.rgb(20, 170, 175)), listOf(Color.rgb(200, 40, 30), Color.rgb(30, 70, 200)))) {
            val art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val c = Canvas(art)
            colours.forEachIndexed { i, col ->
                c.save(); c.clipRect(0, i * 64 / colours.size, 64, (i + 1) * 64 / colours.size); c.drawColor(col); c.restore()
            }
            val scale = 11.2f
            val r = CassetteRenderer(CassetteLook.from(art, LabelText("Song", "Band", "Album"), LabelLayout.ART_SMART), scale)
            assertTrue("expected a solid shell for $colours", r.opaque)
            for (p in listOf(0f, .37f, 1f)) for (turned in listOf(false, true)) {
                val whole = picture(r, scale, p, turned, trim = false)
                val trimmed = picture(r, scale, p, turned, trim = true)
                // a curve cut by the strip's edge can be smoothed a shade differently, and that's all that may differ
                val worst = whole.indices.maxOf { i ->
                    intArrayOf(0, 8, 16, 24).maxOf { sh -> abs((whole[i] ushr sh and 255) - (trimmed[i] ushr sh and 255)) }
                }
                val differing = whole.indices.count { whole[it] != trimmed[it] }
                assertTrue("at $p, turned $turned: $differing pixels differ, by up to $worst", worst <= 20 && differing < 100)
            }
        }
    }
}
