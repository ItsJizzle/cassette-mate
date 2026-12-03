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

/** Textures, made once. */
internal object Tiles {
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
