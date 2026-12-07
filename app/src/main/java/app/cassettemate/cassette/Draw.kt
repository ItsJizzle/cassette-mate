package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.roundToInt

/* Small drawing helpers so the Canvas code reads like the mock-up's SVG (everything in millimetres). */

internal fun rr(x: Float, y: Float, w: Float, h: Float, r: Float) =
    Path().apply { addRoundRect(RectF(x, y, x + w, y + h), r, r, Path.Direction.CW) }

/** A pill from x1 to x2 (centres of its round ends) — the label's cut-out round the hubs. */
internal fun stadium(x1: Float, x2: Float, cy: Float, r: Float) =
    Path().apply { addRoundRect(RectF(x1 - r, cy - r, x2 + r, cy + r), r, r, Path.Direction.CW) }

internal fun rgba(r: Int, g: Int, b: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).roundToInt(), r, g, b)
internal fun white(a: Float) = rgba(255, 255, 255, a)
internal fun black(a: Float) = rgba(0, 0, 0, a)
internal fun hex(s: String) = Color.parseColor(s)
internal fun Hsl.c(alpha: Float = 1f) = argb(alpha)

/** Text is laid out in millimetres (a few units tall), so letter widths must not be rounded to whole pixels. */
internal const val TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG

internal fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
internal fun fill(s: Shader) = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = s }
internal fun stroke(c: Int, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = c; strokeWidth = w }
internal fun stroke(s: Shader, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; shader = s; strokeWidth = w }
internal fun Paint.blur(sigma: Float) = apply { maskFilter = BlurMaskFilter(sigma * 1.75f, BlurMaskFilter.Blur.NORMAL) }
internal fun Paint.alpha(a: Float) = apply { alpha = (a * 255).roundToInt() }
internal fun Paint.round() = apply { strokeCap = Paint.Cap.ROUND }

internal fun lin(x1: Float, y1: Float, x2: Float, y2: Float, vararg stops: Pair<Float, Int>): Shader =
    LinearGradient(x1, y1, x2, y2, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)

/** An SVG gradient in "objectBoundingBox" units, laid over the box l,t,w,h. */
internal fun linBox(l: Float, t: Float, w: Float, h: Float, x1: Float, y1: Float, x2: Float, y2: Float, vararg stops: Pair<Float, Int>) =
    lin(l + x1 * w, t + y1 * h, l + x2 * w, t + y2 * h, *stops)

internal fun rad(cx: Float, cy: Float, r: Float, vararg stops: Pair<Float, Int>): Shader =
    RadialGradient(cx, cy, r, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)

/** A radial gradient on a circle of radius r at (cx, cy), with SVG's cx/cy/r fractions of its box. */
internal fun radBox(cx: Float, cy: Float, r: Float, fx: Float = .5f, fy: Float = .5f, fr: Float = .5f, vararg stops: Pair<Float, Int>) =
    rad(cx - r + fx * 2 * r, cy - r + fy * 2 * r, fr * 2 * r, *stops)

/** A repeating texture tile, [mm] millimetres across. */
internal fun pattern(tile: Bitmap, mm: Float, mode: BlendMode? = null, alpha: Float = 1f) =
    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(mm / tile.width, mm / tile.height) })
        }
        if (mode != null) blendMode = mode
        this.alpha = (alpha * 255).roundToInt()
    }

internal inline fun Canvas.at(x: Float, y: Float, rot: Float = 0f, block: Canvas.() -> Unit) {
    val s = save(); translate(x, y); if (rot != 0f) rotate(rot); block(); restoreToCount(s)
}

/** The mock-up's seeded random numbers (mulberry32), so textures match it. */
internal class Rng(private var seed: Int) {
    fun next(): Float {
        seed += 0x6D2B79F5
        var t = seed
        t = (t xor (t ushr 15)) * (1 or t)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }
}

/**
 * Which finish the cassette is drawn with: 2, the default since 0.6.4, is the realism finish (fine plastic stipple lit
 * in its own colour, paper fibre, wound tape packs, moulded marks, thick see-through edges); 1 is the flatter look
 * from before, kept on a switch in Diagnostics. Read when a renderer is built, so set it before.
 */
object Finish {
    const val DEFAULT = 2
    @JvmStatic var level = DEFAULT
    internal val v2 get() = level >= 2
    /** Bumped on every switch, so the deck and the tape wall rebuild their cassettes. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    private fun prefs(ctx: android.content.Context) = ctx.applicationContext.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
    fun load(ctx: android.content.Context) { level = prefs(ctx).getInt("finish", DEFAULT) }
    fun set(ctx: android.content.Context, l: Int) {
        level = l; prefs(ctx).edit().putInt("finish", l).apply()
        DeckFrames.reset(); changes.value++
    }
    val label get() = if (v2) "Realism" else "Classic (before 0.6.4)"
}

/**
 * How often the playing deck is redrawn: every other screen refresh (30 a second), or every one. Only the steady
 * running of the tape is held back; the head, the lid and winding move at the screen's full rate either way.
 * At 30 the R4 spends about a third less processor time on a playing tape.
 */
object DeckMotion {
    var half = true; private set
    private fun prefs(ctx: android.content.Context) = ctx.applicationContext.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
    fun load(ctx: android.content.Context) { half = prefs(ctx).getBoolean("fps30", true) }
    fun set(ctx: android.content.Context, on: Boolean) {
        half = on; prefs(ctx).edit().putBoolean("fps30", on).apply()
        DeckFrames.reset()
    }
}

/**
 * The deck's frame times while it animates, counted from the last finish or motion switch, so they can be weighed
 * on the player itself. A frame is slow when it comes more than half a frame late.
 */
object DeckFrames {
    @Volatile var frames = 0L; private set
    @Volatile var slow = 0L; private set
    @Volatile private var nanos = 0L
    fun reset() { frames = 0; slow = 0; nanos = 0 }
    fun add(interval: Long, period: Long) {
        if (interval <= 0 || interval > 500_000_000L) return   // a pause, not a frame
        frames++; nanos += interval
        if (interval > period * 3 / 2) slow++
    }
    val avgMs get() = if (frames > 0) nanos / frames / 1e6 else 0.0
}

/** Textures, made once. */
internal object Tiles {
    /** Fine moulded-plastic stipple, meant to be drawn about one texel to a screen pixel (no shimmer, no sandpaper). */
    val stipple: Bitmap by lazy {
        val n = 256; val r = Rng(1234)
        val px = IntArray(n * n) { val v = (128 + (r.next() + r.next() - 1f) * 40).roundToInt().coerceIn(0, 255); Color.rgb(v, v, v) }
        val b = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        // a faint mottle from the moulding, much bigger than the stipple
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG).blur(10f)
        repeat(26) {
            p.color = if (r.next() < .5f) black(.05f) else white(.05f)
            val x = r.next() * n; val y = r.next() * n; val rad = 14 + r.next() * 30
            for (dx in listOf(-n, 0, n)) for (dy in listOf(-n, 0, n)) c.drawCircle(x + dx, y + dy, rad, p)
        }
        b
    }

    /**
     * Paper: short fibres in every direction over a faint cloud, multiplied over the print. Its ground is all but white,
     * so only the fibres darken anything: the label keeps its brightness.
     */
    val paper: Bitmap by lazy {
        val n = 256; val r = Rng(808)
        val px = IntArray(n * n) { val v = (252 + (r.next() - .5f) * 7).roundToInt().coerceIn(0, 255); Color.rgb(v, v, v) }
        val b = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(b)
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).blur(9f)
        repeat(40) {
            cloud.color = if (r.next() < .6f) black(.014f) else white(.5f)
            val x = r.next() * n; val y = r.next() * n; val rad = 8 + r.next() * 22
            for (dx in listOf(-n, 0, n)) for (dy in listOf(-n, 0, n)) c.drawCircle(x + dx, y + dy, rad, cloud)
        }
        val fibre = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = .7f; strokeCap = Paint.Cap.ROUND }
        repeat(700) {
            fibre.color = if (r.next() < .7f) black(.05f + r.next() * .05f) else white(.35f)
            val x = r.next() * n; val y = r.next() * n
            val a = r.next() * 6.283f; val l = 2 + r.next() * 7
            val ex = x + kotlin.math.cos(a) * l; val ey = y + kotlin.math.sin(a) * l
            for (dx in listOf(-n, 0, n)) for (dy in listOf(-n, 0, n)) c.drawLine(x + dx, y + dy, ex + dx, ey + dy, fibre)
        }
        b
    }

    /** Matte plastic grain. */
    val grain: Bitmap by lazy {
        val n = 220; val r = Rng(99)
        val px = IntArray(n * n) { val v = (128 + (r.next() + r.next() + r.next() - 1.5f) * 70).roundToInt().coerceIn(0, 255); Color.rgb(v, v, v) }
        val b = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(90) {
            p.color = if (r.next() < .5f) black(.1f) else white(.1f)
            c.drawCircle(r.next() * n, r.next() * n, 2 + r.next() * 7, p)
        }
        b
    }

    /** Speckled moulded plastic, for the inside of the player. */
    val speck: Bitmap by lazy {
        val n = 160; val r = Rng(31)
        val px = IntArray(n * n) { val a = r.next(); val v = (128 + (a - .5f) * (if (r.next() < .06f) 150 else 46)).roundToInt().coerceIn(0, 255); Color.rgb(v, v, v) }
        Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

    /** Brushed aluminium. */
    val brush: Bitmap by lazy {
        val n = 256; val r = Rng(7)
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        for (i in 0 until n) { val v = (150 + (r.next() - .5f) * 46).roundToInt(); p.color = Color.rgb(v, v, v + 3); c.drawRect(i.toFloat(), 0f, i + 1f, n.toFloat(), p) }
        repeat(220) {
            val v = if (r.next() < .5f) 70 else 235
            p.color = Color.argb(((.08f + r.next() * .22f) * 255).roundToInt(), v, v, v)
            val x = (r.next() * n).toInt().toFloat(); val y = r.next() * n
            c.drawRect(x, y, x + 1, y + 30 + r.next() * 200, p)
        }
        b
    }
}
