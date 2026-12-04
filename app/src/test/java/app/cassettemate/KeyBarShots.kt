package app.cassettemate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.cassette.Fonts
import app.cassettemate.ui.Chiclet
import app.cassettemate.ui.drawBar
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The media-key bar over the top of a deck screenshot (given with -Pdeck), with each key pressed in turn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class KeyBarShots {
    @Test
    fun bar() {
        val deck = System.getProperty("deck")?.let { BitmapFactory.decodeFile(it) }
        val out = System.getProperty("renders")?.let(::File)?.apply { mkdirs() }
        assumeTrue(deck != null && out != null)
        Fonts.init(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        val w = deck!!.width; val u = minOf(w, deck.height) / 750f
        val cropH = (150 * u).toInt(); val label = 44
        class St(val name: String, val key: Chiclet?, val press: Float, val thunk: Float = 0f)
        val states = listOf(St("At rest", null, 0f), St("NEXT: snapping down (30 ms)", Chiclet.NEXT, 1.22f, 1f),
            St("NEXT: held down", Chiclet.NEXT, 1f), St("NEXT: let go, springing up past rest", Chiclet.NEXT, -.3f),
            St("PLAY held down", Chiclet.PLAY, 1f), St("PREVIOUS held down", Chiclet.PREVIOUS, 1f))
        val sheet = Bitmap.createBitmap(w, states.size * (cropH + label), Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet); sc.drawColor(0xFF1B1B1F.toInt())
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f; typeface = Fonts.cond(700) }
        states.forEachIndexed { i, st ->
            val frame = deck.copy(Bitmap.Config.ARGB_8888, true)
            drawBar(Canvas(frame), u, w.toFloat(), 1f, st.key, st.press, 0, st.thunk)
            val y = i * (cropH + label)
            sc.drawText(st.name, 24f, y + 32f, t)
            sc.drawBitmap(frame, Rect(0, 0, w, cropH), Rect(0, y + label, w, y + label + cropH), null)
        }
        File(out, "keybar.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
