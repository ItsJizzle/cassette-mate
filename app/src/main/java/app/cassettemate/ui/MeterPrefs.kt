package app.cassettemate.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cassettemate.cassette.LevelMeter
import app.cassettemate.cassette.Tape
import kotlin.math.max
import kotlin.math.min

/** The level meter's two choices, both on until changed: whether it's on the deck at all, and whether it's lit. */
internal object MeterPrefs {
    var shown by mutableStateOf(true); private set
    var on by mutableStateOf(true); private set

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        shown = prefs(ctx).getBoolean("meterShown", true)
        on = prefs(ctx).getBoolean("meterOn", true)
    }

    fun setShown(ctx: Context, to: Boolean) { shown = to; prefs(ctx).edit().putBoolean("meterShown", to).apply() }
    fun setOn(ctx: Context, to: Boolean) { on = to; prefs(ctx).edit().putBoolean("meterOn", to).apply() }

    /** Whether this screen has room for a meter at all. */
    fun fits(ctx: Context): Boolean {
        // the real screen, bars and all, as the deck has it
        val m = android.util.DisplayMetrics().also {
            @Suppress("DEPRECATION")
            ctx.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
        val w = m.widthPixels.toFloat(); val h = m.heightPixels.toFloat()
        val s = Tape.fitScale(max(w, h), min(w, h))
        return LevelMeter.spot(max(w, h) / s, min(w, h) / s, s / m.density) != null
    }
}
