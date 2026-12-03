package app.cassettemate.cassette

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A colour as hue (0–360), saturation and lightness (0–1). */
data class Hsl(val h: Float, val s: Float, val l: Float) {
    fun argb(alpha: Float = 1f): Int {
        val k = min(l, 1 - l) * s
        fun f(n: Int): Float {
            val q = (n + h / 30f) % 12f
            return l - k * max(-1f, minOf(q - 3f, 9f - q, 1f))
        }
        fun c(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
        return (c(alpha) shl 24) or (c(f(0)) shl 16) or (c(f(8)) shl 8) or c(f(4))
    }

    /** Relative luminance, for contrast checks. */
    fun lum(): Float {
        val a = argb()
        fun ch(v: Int): Float { val x = v / 255f; return if (x <= .03928f) x / 12.92f else ((x + .055f) / 1.055f).pow(2.4f) }
        return .2126f * ch((a shr 16) and 255) + .7152f * ch((a shr 8) and 255) + .0722f * ch(a and 255)
    }

    companion object {
        fun of(r: Int, g: Int, b: Int): Hsl {
            val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
            val mx = maxOf(rf, gf, bf); val mn = minOf(rf, gf, bf)
            val l = (mx + mn) / 2
            if (mx == mn) return Hsl(0f, 0f, l)
            val d = mx - mn
            val s = if (l > .5f) d / (2 - mx - mn) else d / (mx + mn)
            var h = when (mx) {
                rf -> (gf - bf) / d + (if (gf < bf) 6 else 0)
                gf -> (bf - rf) / d + 2
                else -> (rf - gf) / d + 4
            }
            h *= 60
            return Hsl(h, s, l)
        }
        val BLACK = Hsl(0f, 0f, .08f)
        val WHITE = Hsl(0f, 0f, 1f)
    }
}

fun contrast(a: Hsl, b: Hsl): Float { val x = a.lum(); val y = b.lum(); return (max(x, y) + .05f) / (min(x, y) + .05f) }
fun hueDiff(a: Float, b: Float): Float { val d = abs(a - b) % 360; return if (d > 180) 360 - d else d }

private val COLOUR_NAMES = listOf(15 to "red", 40 to "orange", 65 to "yellow", 160 to "green", 195 to "teal", 255 to "blue", 290 to "purple", 335 to "pink", 361 to "red")
fun colourName(h: Float) = COLOUR_NAMES.first { h < it.first }.second

/** What the art looks like: how busy it is, its strong colours, and where its detail sits (for the best crop). */
data class ArtLook(
    val byCount: List<Pair<Hsl, Int>>,   // colours, most common first
    val chroma: List<Chroma>,            // strong colours, most striking first
    val edge: Float,
    val distinct: Int,
    val meanL: Float,
    val rows: FloatArray,                // detail per row, for the "best crop"
) {
    val score get() = edge / BUSY_EDGE + distinct / BUSY_COLOURS
    val busy get() = score > BUSY_SCORE

    companion object {
        // busy = edge density and colour count together; 1.8 split Jay's 53 test covers about 22 simple / 31 busy
        const val BUSY_EDGE = .2f
        const val BUSY_COLOURS = 30f
        const val BUSY_SCORE = 1.8f
        const val N = 64
    }
}
data class Chroma(val h: Float, val s: Float, val l: Float, val share: Float)

/** Analyses the art from a 64 × 64 sample (ARGB pixels, row by row). */
fun analyse(px: IntArray): ArtLook {
    val n = ArtLook.N
    val lum = FloatArray(n * n)
    data class Bin(var r: Long = 0, var g: Long = 0, var b: Long = 0, var n: Int = 0)
    data class Sect(var x: Float = 0f, var y: Float = 0f, var s: Float = 0f, var l: Float = 0f, var n: Int = 0)
    val bins = HashMap<Int, Bin>()
    val sects = HashMap<Int, Sect>()
    var sumL = 0f
    for (p in 0 until n * n) {
        val c = px[p]
        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        val h = Hsl.of(r, g, b)
        lum[p] = h.l; sumL += h.l
        val k = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
        val bin = bins.getOrPut(k) { Bin() }
        bin.r += r; bin.g += g; bin.b += b; bin.n++
        if (h.s > .35f && h.l > .18f && h.l < .82f) {
            val sk = (h.h / 30f).roundToInt() % 12
            val s = sects.getOrPut(sk) { Sect() }
            val rad = h.h * PI.toFloat() / 180f
            s.x += cos(rad); s.y += sin(rad); s.s += h.s; s.l += h.l; s.n++
        }
    }
    var e = 0f
    val rows = FloatArray(n)
    for (y in 1 until n - 1) for (x in 1 until n - 1) {
        val p = y * n + x
        val v = abs(lum[p + 1] - lum[p - 1]) + abs(lum[p + n] - lum[p - n])
        e += v; rows[y] += v
    }
    e /= ((n - 2) * (n - 2)).toFloat()
    val tot = (n * n).toFloat()
    val byCount = bins.values.map { Hsl.of((it.r / it.n).toInt(), (it.g / it.n).toInt(), (it.b / it.n).toInt()) to it.n }.sortedByDescending { it.second }
    val distinct = byCount.count { it.second / tot >= .008f }
    val chroma = sects.values.map {
        Chroma(((atan2(it.y, it.x) * 180f / PI.toFloat()) + 360f) % 360f, it.s / it.n, it.l / it.n, it.n / tot)
    }.sortedByDescending { it.share * sqrt(it.s) }
    return ArtLook(byCount, chroma, e, distinct, sumL / tot, rows)
}

/** Where the "best crop" should centre (0 top, 1 bottom): the band of the art with the most detail. */
fun smartY(look: ArtLook, labelAspect: Float = Tape.LW / Tape.LH): Float {
    val n = ArtLook.N
    val win = (n / labelAspect).roundToInt().coerceIn(1, n)
    var best = 0; var bestV = -1f
    for (top in 0..(n - win)) {
        var v = 0f
        for (y in top until top + win) v += look.rows[y]
        if (v > bestV) { bestV = v; best = top }
    }
    return best.toFloat() / n
}

enum class ShellStyle { SOLID, TWOTONE, TINTED, CLEAR }
data class ShellPick(val style: ShellStyle, val shell: Hsl, val shell2: Hsl? = null, val why: String)

/**
 * Real shells are either a confident plastic colour or a neutral (black, white, cream, smoke, clear).
 * Muddy in-between colours lifted straight from art make a tape feel "off", so they're never used.
 */
fun autoShell(a: ArtLook): ShellPick {
    val strong = a.chroma.filter { it.share >= .08f && it.s >= .42f }
    val main = strong.firstOrNull()
    if (main != null) {
        val plastic = Hsl(main.h, main.s.coerceIn(.55f, .88f), main.l.coerceIn(.4f, .56f))
        val second = strong.firstOrNull { hueDiff(it.h, main.h) >= 55 && it.share >= .12f }
        if (!a.busy && second != null)
            return ShellPick(ShellStyle.TWOTONE, plastic, Hsl(second.h, second.s.coerceIn(.5f, .85f), second.l.coerceIn(.35f, .55f)),
                "Two-tone: simple art with two strong colours (${colourName(main.h)} + ${colourName(second.h)})")
        if (!a.busy) return ShellPick(ShellStyle.SOLID, plastic, why = "Solid ${colourName(main.h)}: simple art, ${colourName(main.h)} stands out")
        return ShellPick(ShellStyle.TINTED, Hsl(plastic.h, max(plastic.s, .7f), plastic.l.coerceIn(.36f, .48f)),
            why = "Tinted ${colourName(main.h)}: busy art, so the shell stays see-through in its main colour")
    }
    if (a.busy) return if (a.meanL < .5f) ShellPick(ShellStyle.TINTED, Hsl(a.byCount.first().first.h, .05f, .2f), why = "Smoked tint: busy, dark art with no strong colour")
        else ShellPick(ShellStyle.CLEAR, Hsl(200f, .1f, .92f), why = "Clear: busy, light art with no strong colour")
    return if (a.meanL < .45f) ShellPick(ShellStyle.SOLID, Hsl(0f, 0f, .08f), why = "Solid black: simple, dark art with no strong colour")
        else ShellPick(ShellStyle.SOLID, Hsl(42f, .3f, .9f), why = "Solid cream: simple, light art with no strong colour")
}

/** The label's colours, all taken from the art and checked for contrast. */
data class LabelPalette(
    val labelBg: Hsl, val acc: Hsl, val fg: Hsl, val paper: Hsl, val ink: Hsl, val stripe: Hsl, val stripeText: Int,
    val dark: Hsl, val light: Hsl, val vivid: Hsl, val dominant: Hsl,
)

fun derivePalette(a: ArtLook): LabelPalette {
    val dominant = a.byCount.first().first
    val vividC = a.chroma.firstOrNull()
    val vivid = vividC?.let { Hsl(it.h, it.s, it.l) } ?: dominant
    val darkC = a.byCount.firstOrNull { it.first.l < .22f && it.second > 8 }?.first
    val dark = darkC ?: Hsl(dominant.h, min(.5f, dominant.s), .1f)
    val lightC = a.byCount.firstOrNull { it.first.l > .72f && it.second > 8 }?.first
    val light = lightC ?: Hsl(vivid.h, min(.4f, vivid.s), .88f)
    val labelBg = Hsl(dark.h, min(.55f, dark.s), dark.l.coerceIn(.06f, .14f))
    var acc = if (vividC != null) Hsl(vivid.h, max(.5f, vivid.s), max(.5f, vivid.l)) else Hsl(light.h, .12f, .86f)
    while (contrast(acc, labelBg) < 5 && acc.l < .95f) acc = acc.copy(l = acc.l + .04f)
    val stripe = if (vividC != null) Hsl(vivid.h, vivid.s.coerceIn(.5f, .85f), vivid.l.coerceIn(.38f, .55f)) else Hsl(dark.h, .2f, .25f)
    return LabelPalette(
        labelBg = labelBg, acc = acc,
        fg = Hsl(light.h, min(.25f, light.s), .9f),
        paper = Hsl(light.h, min(.28f, light.s), .9f),
        ink = Hsl(dark.h, .35f, .13f),
        stripe = stripe,
        stripeText = if (contrast(stripe, Hsl.WHITE) > 3.2f) 0xFFFFFFFF.toInt() else 0xFF111111.toInt(),
        dark = dark, light = light, vivid = vivid, dominant = dominant,
    )
}
