package app.cassettemate.cassette

import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A compact cassette, in millimetres (about 100.4 × 63.8). Everything is drawn in these units
 * and scaled to the screen, so it stays sharp at any size.
 */
object Tape {
    const val W = 100.4f
    const val H = 63.8f
    const val HUB_Y = 27.2f
    const val HUB_L = 28.95f
    const val HUB_R = 71.45f
    const val RH = 11f        // hub radius: an empty pack
    const val RF = 23.6f      // a full pack
    const val SPEED = 47.6f   // tape speed, mm per second
    const val ROLL_Y = 58.4f
    const val ROLL_LX = 17.4f
    const val ROLL_RX = 83f
    const val ROLL_R = 1.5f

    // the label sticker
    const val LX = 7f
    const val LY = 6.5f
    const val LW = 86.4f
    const val LH = 41.1f

    /** Screws: the second one (top right) is the track-list button. */
    val SCREWS = listOf(4.4f to 4.4f, 96f to 4.4f, 4.4f to 59.4f, 96f to 59.4f, 50.2f to 53.4f)
    const val LIST_SCREW = 1
    /** The top-left screw opens the library. */
    const val LIB_SCREW = 0
    const val LIST_HIT = 8.5f

    private const val A2 = RH * RH
    private const val B2 = RF * RF - RH * RH

    /** Pack radii for track progress p (0 to 1): the left pack empties while the right one fills. */
    fun rLeft(p: Float): Float = sqrt(A2 + (1 - p.coerceIn(0f, 1f)) * B2)
    fun rRight(p: Float): Float = sqrt(A2 + p.coerceIn(0f, 1f) * B2)

    /**
     * How far each reel has turned (radians, anticlockwise) after [posMs] of a [durMs] track.
     * Each reel turns at SPEED / its current radius, so integrating over the track gives a closed form:
     * left = 2·SPEED·D/B² · (RF − rLeft), right = 2·SPEED·D/B² · (rRight − RH), with D in seconds.
     * Worked out from the playback position, never from our own timer.
     */
    fun reelAngles(posMs: Long, durMs: Long): Pair<Float, Float> {
        if (durMs <= 0) return 0f to 0f
        val d = durMs / 1000f
        val p = (posMs.toFloat() / durMs).coerceIn(0f, 1f)
        val k = 2f * SPEED * d / B2
        return k * (RF - rLeft(p)) to k * (rRight(p) - RH)
    }

    /**
     * Pixels per millimetre so the cassette is the main thing on screen: it fills about 95% of the screen's short
     * side (the pocket's lip runs off the edges), leaving just enough room at the ends for the side plates.
     * [long] and [short] are the screen's sides in pixels, whichever way round it's held.
     */
    fun fitScale(long: Float, short: Float): Float = minOf(short * .955f / H, long / (W + 19f))

    data class Pt(val x: Float, val y: Float)

    /** The outer tangent from a pack to its guide roller (the straight run of tape). */
    fun tangent(c1: Pt, r1: Float, c2: Pt, r2: Float, pickLeftmost: Boolean): Pair<Pt, Pt> {
        val dx = c2.x - c1.x
        val dy = c2.y - c1.y
        val d = hypot(dx, dy)
        val th = atan2(dy, dx)
        val al = acos(((r1 - r2) / d).coerceIn(-1f, 1f))
        val cands = listOf(th + al, th - al).map { a ->
            Pt(c1.x + r1 * cos(a), c1.y + r1 * sin(a)) to Pt(c2.x + r2 * cos(a), c2.y + r2 * sin(a))
        }
        return if (pickLeftmost) cands.minBy { it.first.x } else cands.maxBy { it.first.x }
    }
}
