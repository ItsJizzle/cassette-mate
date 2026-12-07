package app.cassettemate.ui

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.cassettemate.cassette.Fonts
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** How long the bar stays after the last press or touch. */
private const val SHOWN_MS = 1800L

/**
 * Android draws its volume bar along the bottom of the screen as drawn, which is a side edge when the player is held
 * upright over the landscape deck. So while the two bottoms differ ([Hold.turn] isn't 0) the app takes the volume keys
 * itself, sets the music volume one step at a time, and shows its own bar along the player's real bottom edge.
 * Held the way the screen is drawn, the keys are left to Android.
 */
object Volume {
    var shown by mutableStateOf(false)
    var level by mutableIntStateOf(0)
    var max by mutableIntStateOf(1)
    /** Goes up at every press or touch, to restart the hide timer. */
    var touched by mutableIntStateOf(0)

    private val taken = HashSet<Int>()   // keys whose press we took, so their release is ours too

    /** True when the app has dealt with [e] and Android mustn't. */
    fun key(ctx: Context, e: KeyEvent): Boolean {
        val dir = when (e.keyCode) { KeyEvent.KEYCODE_VOLUME_UP -> 1; KeyEvent.KEYCODE_VOLUME_DOWN -> -1; else -> return false }
        if (e.action != KeyEvent.ACTION_DOWN) return taken.remove(e.keyCode)
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // upright, no call going on, and the player's own volume lock (HiBy has one) off
        if (Hold.turn.intValue == 0 || am.mode != AudioManager.MODE_NORMAL ||
            Settings.System.getInt(ctx.contentResolver, "volume_lock", 0) != 0
        ) { shown = false; return false }
        val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(am, now + dir)
        // refused (Android's loud-volume warning): hand the key back, so Android can show its warning
        if (level == now && dir > 0 && now < max) { shown = false; return false }
        taken += e.keyCode
        return true
    }

    fun set(am: AudioManager, to: Int) {
        max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, to.coerceIn(0, max), 0) }
        level = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        shown = true
        touched++
    }
}

/** The bar, upright for however the player is held. Drag along it to set the volume. */
@Composable
fun BoxScope.VolumeBar() {
    val turn = Hold.turn.intValue
    if (turn == 0) { Volume.shown = false; return }
    if (!Volume.shown) return
    LaunchedEffect(Volume.touched) { delay(SHOWN_MS); Volume.shown = false }
    val ctx = LocalContext.current
    val side = turn != 180
    val align = when (turn) { 90 -> Alignment.CenterStart; 270 -> Alignment.CenterEnd; else -> Alignment.TopCenter }
    val long = 300.dp; val deep = 52.dp; val gap = 34.dp   // clear of the home bar below it
    val edge = when (turn) { 90 -> Modifier.padding(start = gap); 270 -> Modifier.padding(end = gap); else -> Modifier.padding(top = gap) }
    Box(
        Modifier.align(align).then(edge).size(if (side) deep else long, if (side) long else deep)
            .pointerInput(turn) {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                awaitEachGesture {
                    var c = awaitFirstDown()
                    while (true) {
                        // how far along the bar, from the holder's left to right
                        val f = when (turn) {
                            90 -> c.position.y / size.height
                            270 -> 1f - c.position.y / size.height
                            else -> 1f - c.position.x / size.width
                        }
                        val lp = long.toPx()
                        val along = ((f * lp - 52.dp.toPx()) / (lp - 112.dp.toPx())).coerceIn(0f, 1f)
                        Volume.set(am, (along * Volume.max).roundToInt())
                        c.consume()
                        c = awaitPointerEvent().changes.firstOrNull { it.id == c.id && it.pressed } ?: break
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = long.toPx(); val h = deep.toPx()
            rotate(turn.toFloat()) {
                val l = center.x - w / 2; val t = center.y - h / 2; val mid = center.y
                drawRoundRect(Color(0xF21A1B1F), Offset(l, t), Size(w, h), CornerRadius(h / 2))
                drawRoundRect(Color(0x33FFFFFF), Offset(l, t), Size(w, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
                // the speaker
                val d = 1.dp.toPx(); val sx = l + 20 * d
                drawPath(Path().apply {
                    moveTo(sx, mid - 4 * d); lineTo(sx + 5 * d, mid - 4 * d); lineTo(sx + 12 * d, mid - 10 * d)
                    lineTo(sx + 12 * d, mid + 10 * d); lineTo(sx + 5 * d, mid + 4 * d); lineTo(sx, mid + 4 * d); close()
                }, Color(0xFFF1F2F4))
                if (Volume.level > 0) drawArc(Color(0xFFF1F2F4), -50f, 100f, false, Offset(sx + 8 * d, mid - 8 * d), Size(16 * d, 16 * d), style = Stroke(2 * d))
                // the track and how much of it is full
                val x0 = l + 52 * d; val x1 = l + w - 60 * d
                val f = Volume.level.toFloat() / Volume.max
                val th = 8 * d; val r = CornerRadius(th / 2)
                drawRoundRect(Color(0xFF3A3C42), Offset(x0, mid - th / 2), Size(x1 - x0, th), r)
                if (f > 0f) drawRoundRect(Accent, Offset(x0, mid - th / 2), Size((x1 - x0) * f, th), r)
                drawCircle(Color(0xFFF1F2F4), 9 * d, Offset(x0 + (x1 - x0) * f, mid))
                drawIntoCanvas {
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFF1F2F4.toInt(); typeface = Fonts.cond(700); textSize = 20 * d; textAlign = android.graphics.Paint.Align.CENTER
                    }
                    it.nativeCanvas.drawText(Volume.level.toString(), l + w - 30 * d, mid + 7 * d, p)
                }
            }
        }
    }
}
