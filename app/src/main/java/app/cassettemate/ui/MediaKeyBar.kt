package app.cassettemate.ui

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import app.cassettemate.playback.KEY_HOLD_MS
import app.cassettemate.playback.windKey
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/**
 * The player's own media buttons (play/pause, next, previous on the side, or on headphones). The activity sees them
 * before Android hands them on to whichever player is playing, and passes them here without using them up.
 */
object MediaKeys {
    enum class Hw { PREVIOUS, PLAY_PAUSE, PLAY, PAUSE, NEXT }
    class Press(val key: Hw, val down: Boolean)

    private val flow = MutableSharedFlow<Press>(extraBufferCapacity = 16)
    val presses: SharedFlow<Press> = flow

    /** The deck on screen, for next and previous to work: it can skip, and wind while one is held. */
    interface Deck {
        val ready: Boolean
        fun skip(dir: Int)
        /** 1 winds forwards, -1 back, 0 lets go. */
        fun wind(dir: Int)
    }

    var deck: Deck? = null
        set(d) { if (d == null) letGo(); field = d }

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var held = 0            // the next or previous key that's down, or 0
    private var winding = false
    private var begin: Runnable? = null

    /**
     * Next and previous, with the deck on screen: a press skips (as it comes up), held they wind the tape. True when
     * the key is dealt with, so it mustn't go on to the player, which would skip as it goes down.
     */
    fun hold(e: KeyEvent): Boolean {
        val dir = windKey(e.keyCode)
        if (dir == 0) return false
        if (e.action == KeyEvent.ACTION_DOWN) {
            if (e.repeatCount > 0) return held == e.keyCode
            letGo()
            val d = deck?.takeIf { it.ready } ?: return false
            held = e.keyCode
            begin = Runnable { winding = true; d.wind(dir) }.also { handler.postDelayed(it, KEY_HOLD_MS) }
            return true
        }
        if (held != e.keyCode) return false
        if (!winding && !e.isCanceled) deck?.skip(dir)
        letGo()
        return true
    }

    /** Stops waiting for, or following, a held key (the app left the screen: its release may never come). */
    fun letGo() {
        begin?.let { handler.removeCallbacks(it) }; begin = null
        held = 0
        if (winding) { winding = false; deck?.wind(0) }
    }

    /** Called for every key the activity sees; never consumes it. */
    fun see(e: KeyEvent) {
        val k = when (e.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> Hw.PLAY_PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY -> Hw.PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE -> Hw.PAUSE
            KeyEvent.KEYCODE_MEDIA_NEXT -> Hw.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Hw.PREVIOUS
            else -> return
        }
        when (e.action) {
            KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) flow.tryEmit(Press(k, true))
            KeyEvent.ACTION_UP -> flow.tryEmit(Press(k, false))
        }
    }
}

/** The chiclets on the bar, left to right. */
enum class Chiclet { PREVIOUS, PLAY, PAUSE, NEXT }

private const val SHOW_MS = 150
private const val HIDE_AFTER_MS = 2600L
private const val MIN_PRESS_MS = 170L
private const val LAND_MS = 110L      // when the bar has to drop in first, the key goes down as it lands

/**
 * A slim bar of chiclet keys that drops from the top of the deck when one of the player's own media buttons is
 * pressed, shows that key going down, and slides away again after a moment. It only shows, never takes touches.
 * [isPlaying] says which way PLAY/PAUSE goes when that button is pressed; [turn] is [Hold.turn].
 *
 * The press is meant to feel like a Walkman key: it snaps down, bottoms out with a little bounce (and the bar gives
 * a touch under it), then springs back up past its rest and settles. The player's haptics, if it has any, click with it.
 */
@Composable
fun BoxScope.MediaKeyBar(u: Float, wPx: Float, isPlaying: () -> Boolean, turn: Int) {
    val shown = remember { Animatable(0f) }
    val press = remember { Animatable(0f) }
    val thunk = remember { Animatable(0f) }          // the bar giving a little as a key bottoms out
    var key by remember { mutableStateOf<Chiclet?>(null) }
    var downAt by remember { mutableStateOf(0L) }
    val scope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }
    var pressJob by remember { mutableStateOf<Job?>(null) }
    val playingNow by rememberUpdatedState(isPlaying)
    val view = LocalView.current

    LaunchedEffect(Unit) {
        MediaKeys.presses.collect { p ->
            val c = when (p.key) {
                MediaKeys.Hw.PREVIOUS -> Chiclet.PREVIOUS
                MediaKeys.Hw.NEXT -> Chiclet.NEXT
                MediaKeys.Hw.PLAY -> Chiclet.PLAY
                MediaKeys.Hw.PAUSE -> Chiclet.PAUSE
                // the one button: it pauses what's playing, else plays (read at the press, before it acts)
                MediaKeys.Hw.PLAY_PAUSE -> if (p.down) { if (playingNow()) Chiclet.PAUSE else Chiclet.PLAY } else key ?: Chiclet.PLAY
            }
            hideJob?.cancel()
            if (p.down) {
                val wait = if (shown.value > .9f) 0L else LAND_MS
                if (key != c) { pressJob?.cancel(); scope.launch { press.snapTo(0f) } }
                key = c; downAt = android.os.SystemClock.uptimeMillis() + wait
                scope.launch { shown.animateTo(1f, tween(SHOW_MS, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
                pressJob = scope.launch {
                    delay(wait)
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    launch { thunk.animateTo(1f, tween(35)); thunk.animateTo(0f, spring(dampingRatio = .5f, stiffness = 900f)) }
                    // snaps down, slightly past the bottom, and settles there
                    press.animateTo(1f, keyframes { durationMillis = 95; 1.22f at 32 using FastOutLinearInEasing; .93f at 62 })
                }
            } else {
                hideJob = scope.launch {
                    pressJob?.join()
                    // a quick tap still shows the key going down
                    delay((MIN_PRESS_MS - (android.os.SystemClock.uptimeMillis() - downAt)).coerceAtLeast(0))
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
                    // and springs back up, a little past where it rests
                    press.animateTo(0f, spring(dampingRatio = .36f, stiffness = 1300f))
                    delay(HIDE_AFTER_MS)
                    shown.animateTo(0f, tween(260))
                    key = null
                }
            }
        }
    }

    if (shown.value <= 0f) return
    Canvas(Modifier.fillMaxSize()) {
        drawIntoCanvas { cv -> drawBar(cv.nativeCanvas, u, wPx, shown.value, key, press.value, turn, thunk.value) }
    }
}

// ---- drawing (in the mock-up's pixels, scaled by u) ----

private const val KEY_W = 118f
private const val KEY_H = 30f
private const val GAP = 12f
private const val PAD_X = 18f
private const val PAD_Y = 11f
private const val LEDGE = 4f
private const val TRAVEL = 3f

internal fun drawBar(c: android.graphics.Canvas, u: Float, wPx: Float, shown: Float, down: Chiclet?, press: Float, turn: Int, thunk: Float = 0f) {
    val n = Chiclet.entries.size
    val barW = (n * KEY_W + (n - 1) * GAP + 2 * PAD_X) * u
    val barH = (KEY_H + LEDGE + 2 * PAD_Y) * u
    val x0 = (wPx - barW) / 2
    val y0 = -barH * (1f - shown) - 6 * u * (1f - shown) + 1.5f * u * thunk
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // the housing: a dark strip hanging from the top edge, rounded below, with a soft shadow
    c.save(); c.translate(0f, 5 * u)
    p.color = 0x66000000; p.maskFilter = android.graphics.BlurMaskFilter(9 * u, android.graphics.BlurMaskFilter.Blur.NORMAL)
    c.drawRoundRect(RectF(x0 + 6 * u, y0 - 20 * u, x0 + barW - 6 * u, y0 + barH), 12 * u, 12 * u, p)
    c.restore(); p.maskFilter = null
    val body = RectF(x0, y0 - 20 * u, x0 + barW, y0 + barH)
    p.color = 0xFF000000.toInt()   // opaque, so the shadow's alpha doesn't carry into the gradient
    p.shader = LinearGradient(0f, y0, 0f, y0 + barH, intArrayOf(0xFF26272B.toInt(), 0xFF1A1B1E.toInt()), null, Shader.TileMode.CLAMP)
    c.drawRoundRect(body, 12 * u, 12 * u, p); p.shader = null
    p.style = Paint.Style.STROKE; p.strokeWidth = u; p.color = 0x1FFFFFFF
    c.drawRoundRect(RectF(body.left + .5f * u, body.top, body.right - .5f * u, body.bottom - .5f * u), 12 * u, 12 * u, p)
    p.style = Paint.Style.FILL

    // the keys: reversed when the player is held so they'd read backwards, so PREVIOUS stays first
    val order = if (turn == 90 || turn == 180) Chiclet.entries.reversed() else Chiclet.entries
    order.forEachIndexed { i, k ->
        val kx = x0 + (PAD_X + i * (KEY_W + GAP)) * u
        val ky = y0 + PAD_Y * u
        chiclet(c, p, k, kx, ky, u, if (k == down) press else 0f, turn)
    }
}

private fun chiclet(c: android.graphics.Canvas, p: Paint, k: Chiclet, x: Float, y0: Float, u: Float, press: Float, turn: Int) {
    val w = KEY_W * u; val h = KEY_H * u; val r = 5 * u
    val green = k == Chiclet.PLAY
    val y = y0 + TRAVEL * u * press
    val ledge = (LEDGE - (LEDGE - 1f) * press) * u
    val d = press.coerceIn(0f, 1f)                 // how far down, for the shading (the bounce only moves it)
    // the well it sits in, then its side (a ledge below it), then its face
    p.color = 0xFF08080A.toInt()
    c.drawRoundRect(RectF(x - 1.5f * u, y0 - 1.5f * u, x + w + 1.5f * u, y0 + h + LEDGE * u + 1.5f * u), r + 1.5f * u, r + 1.5f * u, p)
    p.color = if (green) 0xFF1A5E2E.toInt() else 0xFF1C1D20.toInt()
    c.drawRoundRect(RectF(x, y + ledge, x + w, y + h + ledge), r, r, p)
    // the face: the play key green, the rest a dark grey; both darken as they go down
    val (top, bottom) = if (green) mix(0xFF4FD173.toInt(), 0xFF33A052.toInt(), d) to mix(0xFF31A653.toInt(), 0xFF27853F.toInt(), d)
        else mix(0xFF54575D.toInt(), 0xFF3B3D42.toInt(), d) to mix(0xFF3A3C41.toInt(), 0xFF2A2C30.toInt(), d)
    val face = RectF(x, y, x + w, y + h)
    p.shader = LinearGradient(0f, y, 0f, y + h, top, bottom, Shader.TileMode.CLAMP)
    c.drawRoundRect(face, r, r, p); p.shader = null
    // a light catch along the top edge that fades as it goes down, and a little shade inside that grows
    p.color = mix(if (green) 0x66FFFFFF else 0x4DFFFFFF, 0x00FFFFFF, d); c.drawRect(x + r, y + .8f * u, x + w - r, y + 1.8f * u, p)
    p.color = mix(0x00000000, 0x38000000, d); c.drawRoundRect(RectF(x, y, x + w, y + 3.5f * u), r, r, p)

    // the symbol, turned to read upright however the player is held
    c.save(); c.rotate(turn.toFloat(), x + w / 2, y + h / 2)
    p.color = if (green) 0xFFF4FFF6.toInt() else mix(0xFFE4E6E9.toInt(), 0xFFB4B7BC.toInt(), d)
    c.translate(x + w / 2, y + h / 2); c.scale(u, u)
    c.drawPath(symbol(k), p)
    c.restore()
}

/** Between colours [a] and [b] by [t] (0 to 1), alpha included. */
private fun mix(a: Int, b: Int, t: Float): Int {
    fun ch(s: Int) = (((a ushr s) and 255) + (((b ushr s) and 255) - ((a ushr s) and 255)) * t).toInt().coerceIn(0, 255) shl s
    return ch(24) or ch(16) or ch(8) or ch(0)
}

/** The key's symbol, centred on 0,0, about 22 × 13. */
private fun symbol(k: Chiclet) = Path().apply {
    when (k) {
        Chiclet.PREVIOUS -> { addRect(-10f, -6.5f, -7.5f, 6.5f, Path.Direction.CW); moveTo(1f, -6.5f); lineTo(-7f, 0f); lineTo(1f, 6.5f); close(); moveTo(10f, -6.5f); lineTo(2f, 0f); lineTo(10f, 6.5f); close() }
        Chiclet.PLAY -> { moveTo(-5f, -7f); lineTo(7f, 0f); lineTo(-5f, 7f); close() }
        Chiclet.PAUSE -> { addRect(-6f, -6.5f, -2f, 6.5f, Path.Direction.CW); addRect(2f, -6.5f, 6f, 6.5f, Path.Direction.CW) }
        Chiclet.NEXT -> { moveTo(-10f, -6.5f); lineTo(-2f, 0f); lineTo(-10f, 6.5f); close(); moveTo(-1f, -6.5f); lineTo(7f, 0f); lineTo(-1f, 6.5f); close(); addRect(7.5f, -6.5f, 10f, 6.5f, Path.Direction.CW) }
    }
}
