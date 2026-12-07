package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF

/**
 * The tape on its way out of the deck when it's ejected: it lifts, tips back and leaves off the top of the screen,
 * showing the thickness of its shell, with its shadow dropping away on the deck. Run backwards, it drops back in.
 * It's the deck's own cassette drawn through a tilt, so the only picture of its own is a small soft shadow.
 *
 * [s] is pixels per mm and the screen is [fh] pixels tall (its short side). Everything is measured from the middle
 * of the deck, in landscape.
 */
internal class EjectFlight(private val s: Float, fh: Float) {
    private val u = fh / 750f
    private val cam = Camera(2400f * u, 0f, 0f)
    private val matrix = Matrix()
    private val src = floatArrayOf(0f, 0f, Tape.W, 0f, Tape.W, Tape.H, 0f, Tape.H)
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** The cassette's soft shadow, made once, small (it's all blur), with [PAD] mm round it for the blur to fade in. */
    private val shadowMade = lazy {
        Bitmap.createBitmap(((Tape.W + PAD * 2) * SHADOW_PX).toInt(), ((Tape.H + PAD * 2) * SHADOW_PX).toInt(), Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                scale(SHADOW_PX, SHADOW_PX)
                drawRoundRect(RectF(PAD, PAD, PAD + Tape.W, PAD + Tape.H), 3.4f, 3.4f, fill(black(1f)).blur(1.6f))
            }
        }
    }
    private val shadow by shadowMade

    /** Where the cassette is [way] (0 seated, 1 gone) through the move. */
    fun place(way: Float): M4 {
        val w = way.coerceIn(0f, 1f)
        fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val lift = ease(w / .45f)        // up off the spindles first
        val tip = ease(w / .75f)         // tipping back as it goes
        val away = w * w * (.35f + .65f * w)   // and gathering speed off the top
        return M4.translate(-80f * away * u, -1000f * away * u, 200f * lift * u) *
            M4.rotX(52f * tip) * M4.rotY(-13f * tip) * M4.rotZ(-8f * tip)
    }

    /** The cassette face's corners on screen (x, y pairs), or null if it can't be seen at all. */
    fun corners(way: Float): FloatArray? = cam.quad(place(way), Tape.W * s, Tape.H * s)

    /** Draws it [way] through, on a canvas whose origin is the middle of the deck. */
    fun draw(c: Canvas, tape: CassetteRenderer, way: Float, posMs: Long, durMs: Long, timeMs: Long) {
        val q = corners(way) ?: return
        // the shadow starts where the seated cassette's is, then falls away below it and thins
        val up = (way / .45f).coerceIn(0f, 1f)
        val sx = (.5f + 2f * up) * s; val sy = (1.2f + 12f * up) * s
        shadowPaint.alpha = (150 * (1f - way * .75f)).toInt()
        c.save()
        c.translate(sx, sy)
        matrix.setPolyToPoly(src, 0, q, 0, 4)
        c.concat(matrix)
        c.drawBitmap(shadow, null, RectF(-PAD, -PAD, Tape.W + PAD, Tape.H + PAD), shadowPaint)
        c.restore()
        // its sides, then its face over them
        tape.edges.draw(c, cam, place(way), s)
        c.save()
        c.concat(matrix)
        tape.draw(c, posMs, durMs, timeMs)
        c.restore()
    }

    fun release() { if (shadowMade.isInitialized()) shadow.recycle() }

    private companion object {
        const val PAD = 5f
        const val SHADOW_PX = 2f
    }
}
