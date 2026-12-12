package app.cassettemate.ui

import app.cassettemate.cassette.Design
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import app.cassettemate.cassette.Fonts
import app.cassettemate.cassette.TEXT_FLAGS
import app.cassettemate.cassette.black
import app.cassettemate.cassette.blur
import app.cassettemate.cassette.fill
import app.cassettemate.cassette.hex
import app.cassettemate.cassette.lin
import app.cassettemate.cassette.rad
import app.cassettemate.cassette.rr
import app.cassettemate.cassette.stroke
import app.cassettemate.cassette.white
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The piano keys, left to right. */
enum class Key(val label: String) { REW("REW"), PLAY("PLAY"), FF("FF"), STOP("STOP"), PAUSE("PAUSE"), EJECT("EJECT") }

/**
 * The five key styles from the mock-up. Sizes are the mock-up's pixels on the R4's 750-pixel short side
 * (scaled for other screens). [top] is where the keys start, measured in from the shelf's outer edge.
 */
enum class KeyStyle(
    val title: String, val thick: Float, val kw: Float, val kh: Float, val top: Float, val gap: Float,
    val radius: Float, val squareOuter: Boolean, val side: Float, val press: Float,
    val iconW: Float, val iconTop: Float, val labelSize: Float, val labelLs: Float, val labelGap: Float,
    val iy: Float, val dotTop: Float,
) {
    DECK("Desktop deck", 322f, 112f, 186f, 0f, 6f, 9f, true, 12f, 10f, 52f, 86f, 15f, .18f, 8f, .64f, 60f),
    WM("Personal player", 270f, 108f, 120f, 31f, 6f, 18f, false, 6f, 5f, 44f, 24f, 13f, .26f, 6f, .5f, 10f),
    SPORT("Sport player", 270f, 108f, 122f, 30f, 6f, 30f, false, 7f, 6f, 46f, 26f, 14f, .18f, 4f, .5f, 10f),
    BOOM("Boombox", 322f, 112f, 196f, 0f, 6f, 9f, true, 10f, 9f, 40f, 140f, 14f, .18f, 0f, .82f, 112f),
    SLIM("Slim portable", 222f, 112f, 60f, 34f, 4f, 5f, false, 3f, 2f, 30f, 9f, 10f, .32f, 2f, .5f, 5f);

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** The tray's LID ⇄ choices: off, then each lid. */
val LIDS = listOf("Off") + app.cassettemate.cassette.LidKind.entries.map { it.title }

private const val SHELF_LEN = Design.SHORT   // along the short side of the screen
private const val RAIL = 76f         // the rail strip at the shelf's inner end
private const val PEEK = 20f         // how much shows while it's shut
private const val SHADOW = 40f       // room for the shelf's shadow
private const val SLIDE_MS = 280
const val KEYS_HIDE_MS = 6000L

private fun keyIcon(k: Key) = Path().apply {
    when (k) {
        Key.REW -> { moveTo(26f, 8f); lineTo(6f, 20f); lineTo(26f, 32f); close(); moveTo(46f, 8f); lineTo(26f, 20f); lineTo(46f, 32f); close() }
        Key.PLAY -> { moveTo(16f, 6f); lineTo(40f, 20f); lineTo(16f, 34f); close() }
        Key.FF -> { moveTo(6f, 8f); lineTo(26f, 20f); lineTo(6f, 32f); close(); moveTo(26f, 8f); lineTo(46f, 20f); lineTo(26f, 32f); close() }
        Key.STOP -> addRect(14f, 8f, 38f, 32f, Path.Direction.CW)
        Key.PAUSE -> { addRect(15f, 7f, 23f, 33f, Path.Direction.CW); addRect(29f, 7f, 37f, 33f, Path.Direction.CW) }
        Key.EJECT -> { moveTo(26f, 5f); lineTo(44f, 23f); lineTo(8f, 23f); close(); addRect(8f, 28f, 44f, 34f, Path.Direction.CW) }
    }
}

/** What the shelf shows: which key is held down, which are latched, which rail button is pressed. [turn] is [Hold.turn]. */
private data class ShelfLook(
    val style: KeyStyle, val upright: Boolean, val down: Key?, val playLatched: Boolean, val pauseLatched: Boolean,
    val railDown: Int, val lid: String, val turn: Int,
)

/** Held so the keys run right to left along the shelf: they're laid out the other way, so REW stays on the left. */
private fun reversed(upright: Boolean, turn: Int) = !upright && (turn == 180 || turn == 270)

/** The keys in the order they sit along the shelf. */
private fun keysAlong(upright: Boolean, turn: Int) = if (reversed(upright, turn)) Key.entries.reversed() else Key.entries

/** Draws the whole shelf once into a bitmap (in shelf units: x along the shelf, y in from its outer edge). */
private fun bakeShelf(l: ShelfLook, u: Float): Bitmap {
    val st = l.style
    val b = Bitmap.createBitmap((SHELF_LEN * u).roundToInt(), ((st.thick + SHADOW) * u).roundToInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    c.scale(u, u)
    val t = st.thick
    // the shelf's own shadow on the player
    c.drawRect(0f, t - 30f, SHELF_LEN, t + 6f, fill(black(.6f)).blur(14f))
    shelfBody(c, st, t)
    val total = Key.entries.size * st.kw + (Key.entries.size - 1) * st.gap
    var x = (SHELF_LEN - total) / 2
    for (k in keysAlong(l.upright, l.turn)) {
        val latched = (k == Key.PLAY && l.playLatched) || (k == Key.PAUSE && l.pauseLatched)
        drawKey(c, st, k, x, st.top, l.down == k || latched, k == Key.PLAY && l.playLatched, l.upright, l.turn)
        x += st.kw + st.gap
    }
    railButtons(c, t, l)
    return b
}

private fun shelfBody(c: Canvas, st: KeyStyle, t: Float) {
    val r = t - RAIL
    when (st) {
        KeyStyle.DECK -> {
            c.drawRect(0f, 0f, SHELF_LEN, t, fill(lin(0f, 0f, 0f, t, 0f to hex("#1d1e22"), .7f to hex("#141518"), 1f to hex("#0d0e10"))))
            val a = fill(hex("#26272c")); val bb = fill(hex("#1c1d21"))
            var x = 0f
            while (x < SHELF_LEN) { c.drawRect(x, r, x + 2, t, a); c.drawRect(x + 2, r, x + 4, t, bb); x += 4 }
            c.drawRect(0f, r, SHELF_LEN, r + 1, fill(hex("#34353b")))
        }
        KeyStyle.WM, KeyStyle.SLIM -> {
            val (a, m, z) = if (st == KeyStyle.WM) Triple("#e2e4e7", "#b8bbbf", "#8f9296") else Triple("#e4e6e9", "#b9bdc2", "#8e9297")
            c.drawRect(0f, 0f, SHELF_LEN, t, fill(lin(0f, 0f, 0f, t, 0f to hex(a), .55f to hex(m), 1f to hex(z))))
            val line = fill(white(.07f)); val step = if (st == KeyStyle.WM) 3f else 2f
            var x = 0f
            while (x < SHELF_LEN) { c.drawRect(x, 0f, x + 1, r, line); x += step }
            if (st == KeyStyle.WM) {
                c.drawRect(0f, r, SHELF_LEN, t, fill(lin(0f, r, 0f, t, 0f to hex("#7c7f83"), 1f to hex("#55575b"))))
                c.drawRect(0f, r, SHELF_LEN, r + 1, fill(hex("#f2f3f4")))
            } else {
                c.drawRect(0f, r, SHELF_LEN, t, fill(lin(0f, r, 0f, t, 0f to hex("#2b2d31"), 1f to hex("#121315"))))
                c.drawRect(0f, r, SHELF_LEN, r + 1, fill(hex("#f4f5f6")))
            }
        }
        KeyStyle.SPORT -> {
            c.drawRect(0f, 0f, SHELF_LEN, t, fill(hex("#f1c40f")))
            c.drawRect(0f, 0f, SHELF_LEN, t, fill(rad(SHELF_LEN * .3f, 0f, SHELF_LEN * .6f, 0f to white(.28f), 1f to white(0f))))
            val dot = fill(black(.09f))
            var y = 3f
            while (y < r) { var x = 3f; while (x < SHELF_LEN) { c.drawCircle(x, y, 1f, dot); x += 6f }; y += 6f }
            c.drawRect(0f, r, SHELF_LEN, t, fill(lin(0f, r, 0f, t, 0f to hex("#caa10a"), 1f to hex("#9e7d05"))))
            c.drawRect(0f, r, SHELF_LEN, r + 1, fill(hex("#fff3b0")))
        }
        KeyStyle.BOOM -> {
            c.drawRect(0f, 0f, SHELF_LEN, t, fill(lin(0f, 0f, 0f, t, 0f to hex("#1b1c1f"), 1f to hex("#0c0d0f"))))
            c.drawRect(0f, r, SHELF_LEN, t, fill(lin(0f, r, 0f, t, 0f to hex("#f0f2f4"), .6f to hex("#a4a6aa"), 1f to hex("#7b7d81"))))
            c.drawRect(0f, r, SHELF_LEN, r + 1, fill(hex("#ffffff")))
        }
    }
}

private fun keyShape(x: Float, y: Float, w: Float, h: Float, r: Float, squareOuter: Boolean): Path =
    if (!squareOuter) rr(x, y, w, h, r) else Path().apply {
        addRoundRect(RectF(x, y, x + w, y + h), floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r), Path.Direction.CW)
    }

private fun drawKey(c: Canvas, st: KeyStyle, k: Key, x: Float, y0: Float, down: Boolean, lit: Boolean, upright: Boolean, turn: Int) {
    val w = st.kw; val h = st.kh
    val y = y0 + if (down) st.press else 0f
    val shape = keyShape(x, y, w, h, st.radius, st.squareOuter)
    // soft shadow, then the key's side (a solid ledge below it), then the face
    val (sy, sr, sa) = when (st) {
        KeyStyle.DECK -> Triple(16f, 20f, .75f); KeyStyle.WM -> Triple(9f, 14f, .45f); KeyStyle.SPORT -> Triple(10f, 16f, .4f)
        KeyStyle.BOOM -> Triple(14f, 18f, .8f); KeyStyle.SLIM -> Triple(6f, 10f, .4f)
    }
    val k1 = if (down) .3f else 1f
    c.save(); c.translate(0f, sy * k1); c.drawPath(shape, fill(black(sa)).blur(sr * k1 / 2)); c.restore()
    val sideCol = hex(when (st) { KeyStyle.DECK -> "#4b4c50"; KeyStyle.WM -> "#707276"; KeyStyle.SPORT -> "#17181a"; KeyStyle.BOOM -> "#3c3d40"; KeyStyle.SLIM -> "#17181b" })
    val ledge = if (down) minOf(2f, st.side) else st.side
    c.save(); c.translate(0f, ledge); c.drawPath(shape, fill(sideCol)); c.restore()
    if (st == KeyStyle.SLIM) c.drawPath(keyShape(x - 2, y - 2, w + 4, h + 4 + ledge, st.radius + 2, false), fill(sideCol))
    val face = when (st) {
        KeyStyle.DECK -> if (down) lin(0f, y, 0f, y + h, 0f to hex("#77786f"), .22f to hex("#c8c8c2"), 1f to hex("#babbb5"))
            else lin(0f, y, 0f, y + h, 0f to hex("#8b8c88"), .18f to hex("#d8d8d3"), .6f to hex("#c9cac5"), 1f to hex("#b3b4af"))
        KeyStyle.WM -> if (down) lin(0f, y, 0f, y + h, 0f to hex("#e2e3e5"), 1f to hex("#bfc1c4"))
            else lin(0f, y, 0f, y + h, 0f to hex("#fbfbfc"), .55f to hex("#d3d5d8"), 1f to hex("#aeb0b4"))
        KeyStyle.SPORT -> if (down) rad(x + w / 2, y + h * .2f, h * .9f, 0f to hex("#505357"), .7f to hex("#2a2c30"), 1f to hex("#2a2c30"))
            else rad(x + w / 2, y + h * .2f, h * .9f, 0f to hex("#5b5e63"), .7f to hex("#2f3135"), 1f to hex("#2f3135"))
        KeyStyle.BOOM -> if (down) lin(0f, y, 0f, y + h, 0f to hex("#0f1012"), .64f to hex("#2a2b2f"), .645f to hex("#c3c5c8"), .7f to hex("#dfe0e2"), 1f to hex("#95979b"))
            else lin(0f, y, 0f, y + h, 0f to hex("#0f1012"), .64f to hex("#2a2b2f"), .645f to hex("#d9dbde"), .7f to hex("#f4f5f7"), 1f to hex("#a9abaf"))
        KeyStyle.SLIM -> if (down) lin(0f, y, 0f, y + h, 0f to hex("#dfe1e4"), 1f to hex("#b9bcc0"))
            else lin(0f, y, 0f, y + h, 0f to hex("#fafbfc"), .48f to hex("#cfd2d6"), 1f to hex("#a5a9ae"))
    }
    c.drawPath(shape, fill(face))
    // edge light along the top, a little shade along the bottom
    c.save(); c.clipPath(shape)
    if (!down) c.drawRect(x, y, x + w, y + 2, fill(white(if (st == KeyStyle.SPORT) .18f else .7f)))
    c.drawRect(x, y + h - 2, x + w, y + h, fill(black(.18f)))
    if (st == KeyStyle.WM || st == KeyStyle.SLIM) { var lx = x; while (lx < x + w) { c.drawRect(lx, y, lx + 1, y + h, fill(white(.1f))); lx += 2f } }
    c.restore()

    // the latched PLAY key shows a red light
    if (lit) {
        val cx = x + w / 2
        if (st == KeyStyle.SLIM) {
            c.drawRoundRect(cx - 8, y + st.dotTop, cx + 8, y + st.dotTop + 3, 1.5f, 1.5f, fill(hex("#ff4a2e")))
        } else {
            c.drawCircle(cx, y + st.dotTop + 5, 9f, fill(rad(cx, y + st.dotTop + 5, 12f, 0f to hex("#ff4a2e"), 1f to rgbaHex(0xff4a2e, 0f))))
            c.drawCircle(cx, y + st.dotTop + 5, 5f, fill(hex("#ff4a2e")))
        }
    }

    // The screen may be turned from how the player is held (the deck stays in landscape): [turn] says how far the
    // icon and word must turn to read upright. A quarter turn either way lays them out down the key, as upright;
    // half-way round (and the other quarter) the whole layout turns over.
    val t = if (upright) 0 else turn
    val across = upright || t == 90 || t == 270
    val over = t == 180 || t == 270
    // the boombox's word sits on the dark top of the key and its icon on the bright part: those turn where they are
    val inPlace = over && across && st == KeyStyle.BOOM
    val iconCol = hex(when (st) {
        KeyStyle.DECK -> "#1f2023"; KeyStyle.WM -> if (k == Key.PLAY) "#f2600c" else "#2c2d31"
        KeyStyle.SPORT -> "#f1c40f"; KeyStyle.BOOM -> if (k == Key.PLAY) "#d8261b" else "#16171a"
        KeyStyle.SLIM -> if (k == Key.PLAY) "#e0461c" else "#26282c"
    })
    val labelCol = when (st) {
        KeyStyle.DECK -> hex("#3c3d41"); KeyStyle.WM -> hex("#5d5f63"); KeyStyle.SPORT -> rgbaHex(0xf1c40f, .85f)
        KeyStyle.BOOM -> if (across) hex("#e9e9e9") else hex("#222222"); KeyStyle.SLIM -> hex("#55585d")
    }
    val iw = st.iconW; val ih = iw * 40f / 52f
    val label = Paint(TEXT_FLAGS).apply {
        typeface = Fonts.cond(700); textSize = st.labelSize; letterSpacing = st.labelLs; color = labelCol; textAlign = Paint.Align.CENTER
    }
    val icon = fill(iconCol)
    if (over && !inPlace) { c.save(); c.rotate(180f, x + w / 2, y + h / 2) }
    if (across) {
        // icon and word stacked down the key, as on the mock-up's upright shelf
        c.save(); c.translate(x + (w - iw) / 2, y + st.iconTop)
        if (inPlace) c.rotate(180f, iw / 2, ih / 2)
        c.scale(iw / 52f, ih / 40f); c.drawPath(keyIcon(k), icon); c.restore()
        val ly = if (st == KeyStyle.BOOM) y + 92f + st.labelSize else y + st.iconTop + ih + st.labelGap + st.labelSize * .8f
        c.save(); if (inPlace) c.rotate(180f, x + w / 2, ly - st.labelSize * .35f)
        c.drawText(k.label, x + w / 2, ly, label); c.restore()
    } else {
        // the shelf is turned on its side, so the icon and word are turned back to read upright
        val cy = y + st.iy * h
        c.save(); c.translate(x + .34f * w, cy); c.rotate(-90f); c.translate(-iw / 2, -ih / 2); c.scale(iw / 52f, ih / 40f); c.drawPath(keyIcon(k), icon); c.restore()
        c.save(); c.translate(x + .76f * w, cy); c.rotate(-90f); c.drawText(k.label, 0f, st.labelSize * .35f, label); c.restore()
    }
    if (over && !inPlace) c.restore()
}

private fun rgbaHex(rgb: Int, a: Float) = ((a * 255).roundToInt() shl 24) or (rgb and 0xFFFFFF)

/** Rail buttons: KEYS ⇄ (style), LID ⇄ (lid), and ⋯ (the other screens). Returns their boxes in shelf units. */
private fun railBoxes(t: Float, back: Boolean = false): List<RectF> {
    val y = t - 12f - 52f
    val x0 = (SHELF_LEN - (200f + 14f + 200f + 14f + 52f)) / 2
    val boxes = listOf(RectF(x0, y, x0 + 200, y + 52), RectF(x0 + 214, y, x0 + 414, y + 52), RectF(x0 + 428, y, x0 + 480, y + 52))
    // laid out the other way along the shelf (with the keys), so KEYS ⇄ still comes first as you read them
    return if (!back) boxes else boxes.map { RectF(SHELF_LEN - it.right, it.top, SHELF_LEN - it.left, it.bottom) }
}

private fun railButtons(c: Canvas, t: Float, l: ShelfLook) {
    val boxes = railBoxes(t, reversed(l.upright, l.turn))
    val captions = listOf("KEYS ⇄" to l.style.title, "LID ⇄" to l.lid, "" to "⋯")
    val cap = Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(700); textSize = 12f; letterSpacing = .24f; color = white(.6f); textAlign = Paint.Align.CENTER }
    val value = Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(600); textSize = 19f; letterSpacing = .06f; color = hex("#f1f2f4"); textAlign = Paint.Align.CENTER }
    boxes.forEachIndexed { i, b0 ->
        val down = l.railDown == i
        val b = RectF(b0).apply { offset(0f, if (down) 2f else 0f) }
        c.save(); c.translate(0f, if (down) 2f else 5f); c.drawRoundRect(b, 10f, 10f, fill(black(.5f)).blur(if (down) 2f else 5f)); c.restore()
        c.save(); c.translate(0f, if (down) 1f else 3f); c.drawRoundRect(b, 10f, 10f, fill(hex("#0b0c0d"))); c.restore()
        c.drawRoundRect(b, 10f, 10f, fill(lin(0f, b.top, 0f, b.bottom, 0f to hex("#3a3c41"), 1f to hex("#232428"))))
        c.drawLine(b.left + 8, b.top + .5f, b.right - 8, b.top + .5f, stroke(white(.16f), 1f))
        val (k, v) = captions[i]
        // their words run along the shelf: turned over when the player is, so they never read upside down
        c.save(); if (reversed(l.upright, l.turn)) c.rotate(180f, b.centerX(), b.centerY())
        if (k.isEmpty()) {
            c.drawText(v, b.centerX(), b.centerY() + 8f, Paint(value).apply { textSize = 26f })
        } else {
            c.drawText(k, b.centerX(), b.top + 18f, cap)
            c.drawText(v, b.centerX(), b.top + 41f, value)
        }
        c.restore()
    }
}

/**
 * The keys shelf. Upright it hangs from the top edge, in landscape it slides out of the right edge;
 * shut, only a 20-pixel strip peeks in. Swiping it back toward its edge shuts it, and it hides itself
 * after [KEYS_HIDE_MS] without a touch. FF/REW: tap skips, hold winds.
 */
@Composable
fun BoxScope.KeysShelf(
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    upright: Boolean,
    shortPx: Float,
    style: KeyStyle,
    lid: String,
    playing: Boolean,
    paused: Boolean,
    onKey: (Key) -> Unit,
    onWind: (Int) -> Unit,
    onStyle: () -> Unit,
    onLid: () -> Unit,
    onMenu: () -> Unit,
    turn: Int = 0,
) {
    val u = shortPx / SHELF_LEN
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf<Key?>(null) }
    var railDown by remember { mutableIntStateOf(-1) }
    var touched by remember { mutableIntStateOf(0) }
    val slide = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) { slide.animateTo(if (open) 1f else 0f, tween(SLIDE_MS, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    // hide again after a while without a touch (not while a key is held)
    LaunchedEffect(open, touched, down) { if (open && down == null) { delay(KEYS_HIDE_MS); onOpen(false) } }

    val look = ShelfLook(style, upright, down, playing, paused && !playing, railDown, lid, turn)
    val bmp = remember(look, u) { bakeShelf(look, u) }
    DisposableEffect(bmp) { onDispose { bmp.recycle() } }

    val t = style.thick
    val hidden = (t - PEEK) * u * (1f - slide.value)
    val lenDp = with(density) { (SHELF_LEN * u).toDp() }
    val thickDp = with(density) { ((t + SHADOW) * u).toDp() }
    val onKeyNow by rememberUpdatedState(onKey)
    val onWindNow by rememberUpdatedState(onWind)
    val openNow by rememberUpdatedState(open)
    val turnNow by rememberUpdatedState(turn)

    val mod = if (upright) Modifier.align(Alignment.TopCenter).offset { IntOffset(0, -hidden.roundToInt()) }.size(lenDp, thickDp)
    else Modifier.align(Alignment.CenterEnd).offset { IntOffset(hidden.roundToInt(), 0) }.size(thickDp, lenDp)

    Box(mod) {
        ComposeCanvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { c ->
                val n = c.nativeCanvas
                if (!upright) { n.translate((t + SHADOW) * u, 0f); n.rotate(90f) }
                n.drawBitmap(bmp, 0f, 0f, null)
            }
        }
        // Only the shelf itself answers touches, not the room round it left for its shadow: that is on top of the deck's
        // right-hand plate, whose lid button would otherwise be out of reach under it.
        Box(
            Modifier.fillMaxSize()
                .padding(start = if (upright) 0.dp else with(density) { (SHADOW * u).toDp() }, bottom = if (upright) with(density) { (SHADOW * u).toDp() } else 0.dp)
                .pointerInput(style, upright, u) {
                fun toShelf(x: Float, y: Float): Pair<Float, Float> =
                    if (upright) x / u to y / u else y / u to t - x / u
                awaitEachGesture {
                    val d = awaitFirstDown()
                    val (sx0, sy0) = toShelf(d.position.x, d.position.y)
                    if (sy0 > t) return@awaitEachGesture          // the shadow, not the shelf
                    d.consume()
                    touched++
                    if (!openNow) { onOpen(true); view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); return@awaitEachGesture }
                    // which key (by column, so even the slim keys are easy to hit) or rail button
                    val inRail = sy0 > t - RAIL
                    val total = Key.entries.size * style.kw + (Key.entries.size - 1) * style.gap
                    val start = (SHELF_LEN - total) / 2
                    val key = if (inRail) null else keysAlong(upright, turnNow).getOrNull(((sx0 - start + style.gap / 2) / (style.kw + style.gap)).toInt().takeIf { sx0 >= start - style.gap } ?: -1)
                    val rail = if (inRail) railBoxes(t, reversed(upright, turnNow)).indexOfFirst { sx0 >= it.left - 7 && sx0 <= it.right + 7 } else -1
                    var hold: Job? = null
                    var held = false
                    if (key != null) {
                        down = key
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        if (key == Key.FF || key == Key.REW) hold = scope.launch {
                            delay(320); held = true; onWindNow(if (key == Key.FF) 1 else -1)
                        }
                    } else if (rail >= 0) { railDown = rail; view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                    var closed = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == d.id } ?: break
                        ch.consume()
                        val (_, sy) = toShelf(ch.position.x, ch.position.y)
                        // swiping back toward the shelf's own edge shuts it
                        if (!closed && sy0 - sy > 40f) {
                            closed = true; hold?.cancel(); if (held) onWindNow(0); held = false
                            down = null; railDown = -1; onOpen(false)
                        }
                        if (!ch.pressed) break
                    }
                    hold?.cancel()
                    if (closed) return@awaitEachGesture
                    if (key != null) {
                        down = null
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
                        if (held) onWindNow(0) else onKeyNow(key)
                    } else if (rail >= 0) {
                        railDown = -1
                        when (rail) { 0 -> onStyle(); 1 -> onLid(); else -> onMenu() }
                    }
                    touched++
                }
        },
        )
    }
}
