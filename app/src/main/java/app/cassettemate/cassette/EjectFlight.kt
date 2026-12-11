package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF

/**
 * The tape on its way out of the deck when it's ejected: its top edge lifts out towards you, hinged on the bottom edge,
 * then it slides up off the screen. Run backwards it's a tape going in: down into the deck, and the top edge pressed
 * home. It's the deck's own cassette drawn through a tilt, so the only picture of its own is a small soft shadow.
 *
 * [s] is pixels per mm and the screen is [fh] pixels tall (its short side). Everything is measured from the middle
 * of the deck, in landscape.
 */
internal class EjectFlight(private val s: Float, fh: Float) {
    private val u = fh / Design.SHORT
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

    /** How far the top edge is up, 0 to 1: it springs up quickly and settles (backwards, it's pressed home with a snap). */
    private fun lift(way: Float) = (way / LIFT).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) }

    /** How far it has slid, 0 to 1: away from rest slowly, gathering speed (backwards, it arrives and slows). */
    private fun slid(way: Float) = ((way - LIFT) / (1f - LIFT)).coerceIn(0f, 1f).let { it * it }

    /** Where the cassette is [way] (0 seated, 1 gone) through the move. */
    fun place(way: Float): M4 {
        val hinge = Tape.H * s / 2   // the bottom edge, below the middle
        return M4.translate(0f, hinge - slid(way) * SLIDE * u) * M4.rotX(-TILT * lift(way)) * M4.translate(0f, -hinge)
    }

    /** The cassette face's corners on screen (x, y pairs), or null if it can't be seen at all. */
    fun corners(way: Float): FloatArray? = cam.quad(place(way), Tape.W * s, Tape.H * s)

    /** Draws it [way] through, on a canvas whose origin is the middle of the deck. */
    fun draw(c: Canvas, tape: CassetteRenderer, way: Float, posMs: Long, durMs: Long, timeMs: Long) {
        val q = corners(way) ?: return
        // the shadow starts where the seated cassette's is, drops further below as the top lifts, and thins as it leaves
        val up = lift(way)
        val sx = (.5f + 1.5f * up) * s; val sy = (1.2f + 6f * up) * s
        shadowPaint.alpha = (150 * (1f - slid(way))).toInt()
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
        /** The share of the move spent lifting the top edge, before it slides. */
        const val LIFT = .36f
        /** How far the top edge tips up towards you, degrees. */
        const val TILT = 24f
        /** How far it slides, in pixels of a 750-pixel-high screen: enough to be right off the top. */
        const val SLIDE = 840f
        const val SHADOW_PX = 2f
    }
}
