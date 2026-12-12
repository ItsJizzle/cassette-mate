package app.cassettemate.ui

import android.content.Context
import android.view.OrientationEventListener
import androidx.compose.runtime.mutableIntStateOf

/**
 * How the player is held, compared with how the screen is drawn. The menu screens stay in landscape whichever way the
 * player is turned, so icons and words are turned instead to read the right way up.
 * [turn] is the quarter-turn (0, 90, 180 or 270 degrees clockwise, on screen) that puts them upright.
 */
object Hold {
    val turn = mutableIntStateOf(0)

    /**
     * The screen rotation, in degrees (Surface.ROTATION_* × 90), that would draw the right way up for how the player is
     * held, whatever the screen is doing now. The library and the case come out that way round.
     */
    val held = mutableIntStateOf(90)

    /** The screen's own turn (Surface.ROTATION_* × 90), as Android last reported it. */
    val screen = mutableIntStateOf(0)

    /**
     * True on a device whose natural orientation is landscape (most tablets, some foldables and Chromebooks), where the
     * screen is wide at rotation 0 and tall at 90, the other way round from a phone. Worked out once at start-up by
     * [naturalLandscapeOf]; everything about "which turns are landscape" goes through [isLandscape] and [orientationFor].
     */
    @Volatile var naturalLandscape = false

    /** Whether the screen is wider than tall at [rotation] (Surface.ROTATION_* × 90). */
    fun isLandscape(rotation: Int, natural: Boolean = naturalLandscape): Boolean = (Math.floorMod(rotation, 360) % 180 == 0) == natural

    /** Whether the screen is naturally landscape, from its size now and the rotation it has now. */
    fun naturalLandscapeOf(widthPx: Int, heightPx: Int, rotation: Int): Boolean = (Math.floorMod(rotation, 360) % 180 == 0) == (widthPx > heightPx)

    /**
     * The orientation to ask Android for so the screen takes [rotation]. Android names its orientations from the
     * natural one, so on a naturally landscape device the names are a quarter turn on from a phone's. (Portrait is
     * rotation 270 there, which is Android's usual choice; a maker can reverse it, and then the library comes out upside down.)
     */
    fun orientationFor(rotation: Int, natural: Boolean = naturalLandscape): Int {
        val land = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val seaLand = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        val port = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val seaPort = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        return when (Math.floorMod(rotation, 360)) {
            0 -> if (natural) land else port
            90 -> if (natural) seaPort else land
            180 -> if (natural) seaLand else seaPort
            else -> if (natural) port else seaLand
        }
    }

    private var listener: OrientationEventListener? = null

    /** Follows the accelerometer while the app is on screen. [displayRotation] gives the screen's own turn in degrees. */
    fun start(ctx: Context, displayRotation: () -> Int) {
        if (listener != null) return
        held.intValue = displayRotation()                       // until the first reading (lying flat gives none)
        listener = object : OrientationEventListener(ctx) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return            // lying flat: keep what we had
                val q = ((o + 45) / 90 % 4) * 90
                val off = minOf(Math.floorMod(o - q, 360), Math.floorMod(q - o, 360))
                if (off > 30) return                            // between two ways round: wait until it settles
                held.intValue = Math.floorMod(-q, 360)
                val t = Math.floorMod(-(q + displayRotation()), 360)
                if (turn.intValue != t) turn.intValue = t
            }
        }.also { if (it.canDetectOrientation()) it.enable() }
    }

    fun stop() {
        listener?.disable(); listener = null
    }
}
