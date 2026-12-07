package app.cassettemate.ui

import android.content.Context
import android.view.OrientationEventListener
import androidx.compose.runtime.mutableIntStateOf

/**
 * How the player is held, compared with how the screen is drawn. The deck stays in landscape whichever way the
 * player is turned, so the keys' icons and words are turned instead to read the right way up.
 * [turn] is the quarter-turn (0, 90, 180 or 270 degrees clockwise, on screen) that puts them upright.
 */
object Hold {
    val turn = mutableIntStateOf(0)

    /**
     * The screen rotation, in degrees (Surface.ROTATION_* × 90), that would draw the right way up for how the player is
     * held, whatever the screen is doing now. The library and the case come out that way round.
     */
    val held = mutableIntStateOf(90)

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
