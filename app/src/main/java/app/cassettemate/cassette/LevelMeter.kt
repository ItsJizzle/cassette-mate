package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The level meter: two rows of lamps, left and right, green into amber into red, in a black moulded strip set into
 * the deck where the screen has plain metal to spare, with a button that puts it out. On a long screen the strip
 * stands upright at one end; on a squarer one it lies under the cassette. Everything is in the cassette's millimetres.
 */
class LevelMeter(val spot: Spot, private val pxPerMm: Float) {
    enum class Place { LEFT, RIGHT, BOTTOM }

    /** Where the strip goes: its middle, and its size against the full one. */
    data class Spot(val place: Place, val cx: Float, val cy: Float, val scale: Float)

    companion object {
        /** The plain metal needed before a meter is fitted, in dp: with less it would crowd the deck. */
        const val ROOM_DP = 56f
        const val DOTS = 14
        private const val AMBER_FROM = 9
        private const val RED_FROM = 12
        /** How much of the plain metal's width the strip takes: the rest is space round it. */
        private const val FILL = .64f
        private const val LONG = 49.5f
        private const val WIDE = 8f
        private const val DOT = .95f
        private const val PITCH = 2.75f
        private const val FIRST = 10.6f           // the first lamp, along from the button's end
        private const val BUTTON_AT = 3.9f
        private const val BUTTON = 2.25f
        private const val ROW = 1.75f             // each row's distance from the middle

        /**
         * The spot for a meter on a screen [vw] by [vh] mm of cassette (landscape), [dpPerMm] dp to the mm, with a
         * camera cutout reaching [cutLeft] and [cutRight] mm in from the ends. Null where there is no room for one.
         */
        fun spot(vw: Float, vh: Float, dpPerMm: Float, cutLeft: Float = 0f, cutRight: Float = 0f): Spot? {
            val margin = (vw - Tape.W) / 2                       // beyond the cassette, each end
            val side = (margin - 1.8f).coerceAtMost(11f)         // the deck's side plates, as it draws them
            val beyond = margin - 1.8f - side * .62f - 1f        // past the guides
            val scale = { across: Float, along: Float -> minOf(1f, across * FILL / WIDE, along * .94f / LONG) }
            for ((place, cut) in listOf(Place.LEFT to cutLeft, Place.RIGHT to cutRight)) {
                val room = beyond - cut
                if (room * dpPerMm < ROOM_DP) continue
                val from = -margin + cut + room / 2
                return Spot(place, if (place == Place.LEFT) from else Tape.W - from, Tape.H / 2, scale(room, vh))
            }
            val below = (vh - Tape.H) / 2 - 2.2f                 // under the pocket's lip
            // centred between the pocket's lit edge, which ends a little above that, and the screen's
            if (below * dpPerMm >= ROOM_DP) return Spot(Place.BOTTOM, Tape.W / 2, (Tape.H + 1.9f + (Tape.H + vh) / 2) / 2, scale(below, vw))
            return null
        }

        /** How many lamps a level (0 to 1) lights. */
        fun lit(level: Float) = if (level <= .001f) 0 else ceil(level * DOTS - .35f).toInt().coerceIn(0, DOTS)
    }

    private val upright = spot.place != Place.BOTTOM
    private val k = spot.scale

    /** A point [along] the strip from its button's end and [across] it (left or upper negative), on the deck. */
    private fun x(along: Float, across: Float) = spot.cx + k * if (upright) across else along - LONG / 2
    private fun y(along: Float, across: Float) = spot.cy + k * if (upright) LONG / 2 - along else across

    val bounds: RectF = RectF(
        min(x(0f, -WIDE / 2), x(LONG, WIDE / 2)), min(y(0f, -WIDE / 2), y(LONG, WIDE / 2)),
        max(x(0f, -WIDE / 2), x(LONG, WIDE / 2)), max(y(0f, -WIDE / 2), y(LONG, WIDE / 2)),
    )
    val buttonX = x(BUTTON_AT, 0f)
    val buttonY = y(BUTTON_AT, 0f)

    /** Whether a touch (mm) is on the button, with room for a fingertip round it. */
    fun onButton(px: Float, py: Float) = hypot(px - buttonX, py - buttonY) < BUTTON * k + 2.2f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val plate = RectF(bounds).apply { inset(-2f, -2f) }
    private var strip: Bitmap? = null
    private val glows = HashMap<Int, Paint>()

    private fun colour(dot: Int) = when {
        dot >= RED_FROM -> 0xFFFF3B2F.toInt()
        dot >= AMBER_FROM -> 0xFFFFB52E.toInt()
        else -> 0xFF3BE36B.toInt()
    }

    /** The strip with every lamp dark: drawn once and kept. */
    private fun dark(): Bitmap = strip ?: Bitmap.createBitmap(
        (plate.width() * pxPerMm).roundToInt().coerceAtLeast(1), (plate.height() * pxPerMm).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    ).also { b ->
        val c = Canvas(b)
        c.scale(pxPerMm, pxPerMm); c.translate(-plate.left, -plate.top)
        val round = 2.1f * k
        val body = Path().apply { addRoundRect(bounds, round, round, Path.Direction.CW) }
        // its shadow on the metal, and the light catching the edge of the cut below it
        c.save(); c.translate(.25f, .45f); c.drawPath(body, fill(black(.5f)).blur(.8f)); c.restore()
        c.save(); c.translate(0f, .28f); c.drawPath(body, stroke(white(.55f), .3f)); c.restore()
        c.drawPath(body, fill(linBox(bounds.left, bounds.top, bounds.width(), bounds.height(), 0f, 0f, 1f, 1f,
            0f to hex("#3a3936"), .45f to hex("#1b1a18"), 1f to hex("#0f0f0e"))))
        c.drawPath(body, stroke(white(.16f), .18f))
        for (row in 0..1) for (i in 0 until DOTS) {
            val across = if (row == 0) -ROW else ROW
            val dx = x(FIRST + i * PITCH, across); val dy = y(FIRST + i * PITCH, across)
            paint.shader = null
            paint.color = 0xFF070706.toInt(); c.drawCircle(dx, dy, (DOT + .25f) * k, paint)
            paint.color = colour(i) and 0x00FFFFFF or (0x3A shl 24); c.drawCircle(dx, dy, DOT * k, paint)
            paint.color = 0x2AFFFFFF; c.drawCircle(dx - .35f * k, dy - .35f * k, .32f * k, paint)
        }
        val letters = Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(700); textSize = 2.1f * k; textAlign = Paint.Align.CENTER; color = white(.55f) }
        c.drawText("L", x(7.9f, -ROW), y(7.9f, -ROW) + .75f * k, letters)
        c.drawText("R", x(7.9f, ROW), y(7.9f, ROW) + .75f * k, letters)
        // the button: a round black key standing in its own well
        paint.shader = null
        paint.color = 0xFF060605.toInt(); c.drawCircle(buttonX, buttonY, (BUTTON + .45f) * k, paint)
        c.drawCircle(buttonX, buttonY, BUTTON * k, fill(radBox(buttonX, buttonY, BUTTON * k, .35f, .25f, .9f,
            0f to hex("#57554f"), .6f to hex("#2b2a27"), 1f to hex("#171715"))))
        line.color = white(.2f); line.strokeWidth = .18f * k; c.drawCircle(buttonX, buttonY, BUTTON * k, line)
        strip = b
    }

    private fun glow(colour: Int) = glows.getOrPut(colour) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(0f, 0f, DOT * 2.1f * k,
                intArrayOf(colour, colour and 0x00FFFFFF or (0x66 shl 24), colour and 0x00FFFFFF), floatArrayOf(.3f, .55f, 1f),
                android.graphics.Shader.TileMode.CLAMP)
            blendMode = BlendMode.SCREEN
        }
    }

    private fun Canvas.lamp(row: Int, dot: Int) {
        val across = if (row == 0) -ROW else ROW
        save(); translate(x(FIRST + dot * PITCH, across), y(FIRST + dot * PITCH, across))
        drawCircle(0f, 0f, DOT * 2.1f * k, glow(colour(dot)))
        paint.shader = null
        paint.color = colour(dot); drawCircle(0f, 0f, DOT * k, paint)
        paint.color = 0x70FFFFFF; drawCircle(-.3f * k, -.3f * k, .45f * k, paint)
        restore()
    }

    /**
     * The strip as it is now. [left] and [right] are the levels to light and [peakLeft] and [peakRight] the lamps left
     * standing above them, all 0 to 1. [on] is the button; [down] is how far it's pushed in under a finger.
     */
    fun draw(c: Canvas, on: Boolean, left: Float, right: Float, peakLeft: Float, peakRight: Float, down: Float) {
        c.drawBitmap(dark(), null, plate, smooth)
        if (on) for ((row, pair) in listOf(left to peakLeft, right to peakRight).withIndex()) {
            val n = lit(pair.first)
            for (i in 0 until n) c.lamp(row, i)
            val peak = lit(pair.second) - 1
            if (peak >= n) c.lamp(row, peak)
        }
        val d = down.coerceIn(0f, 1f)
        if (d > 0f) { paint.shader = null; paint.color = black(.35f * d); c.drawCircle(buttonX, buttonY, BUTTON * k, paint) }
        // the power sign: lit amber when the meter is on, a dull mark when it's off
        val r = .95f * k
        val px = buttonX + .08f * d; val py = buttonY + .12f * d
        line.strokeWidth = .36f * k
        line.color = if (on) 0xFFFFB52E.toInt() else white(.28f)
        c.drawArc(px - r, py - r, px + r, py + r, -60f, 300f, false, line)
        c.drawLine(px, py - r * 1.25f, px, py - r * .15f, line)
    }

    fun release() { strip?.recycle(); strip = null }
}

/** How the lamps move: up at once, down at a steady fall, with the highest one held a moment before it drops. */
class Ballistics {
    var level = 0f; private set
    var peak = 0f; private set
    private var held = 0f

    fun step(to: Float, seconds: Float) {
        val dt = seconds.coerceIn(0f, .1f)
        level = max(to, level - FALL * dt)
        if (level >= peak) { peak = level; held = HOLD }
        else if (held > 0f) held -= dt
        else peak = max(level, peak - DROP * dt)
    }

    val still get() = level == 0f && peak == 0f

    private companion object {
        const val FALL = 2.2f       // of full scale, a second
        const val DROP = 1.1f
        const val HOLD = .7f        // seconds
    }
}
