package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/** The nine label styles. Double-tapping the cassette steps through them (remembered per album). */
enum class LabelLayout(val title: String, val onArt: Boolean = false) {
    ART_SMART("Full art · best crop", true),
    ART_CENTRE("Full art · centred", true),
    ART_WHOLE("Full art · whole cover", true),
    ALBUM("Album first"),
    RELEASE("Release"),
    CLASSIC("Classic · lined"),
    STRIPES("Classic · stripes"),
    MIXTAPE("Classic · mixtape"),
    KRAFT("Classic · kraft");

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** What's printed on the label. Blank fields are simply left off. */
data class LabelText(
    val title: String,
    val artist: String,
    val album: String,
    val year: String = "",
    val side: Char = 'A',
    val trackNo: Int = 0,
    val trackCount: Int = 0,
    val via: String? = null,
    /** The band's logo (white on clear; drawn in the label's colour), if one was found. */
    val logo: Bitmap? = null,
    /** The font for the band name when there's no logo: picked by genre, or chosen by hand. */
    val artistFont: Typeface? = null,
) {
    val no get() = if (trackNo > 0) trackNo.toString().padStart(2, '0') else ""
    /** "2003  ·  via Namida" */
    val meta get() = listOf(year, via?.let { "via $it" }).filter { !it.isNullOrBlank() }.joinToString("  ·  ")
}

/**
 * Typefaces: the bundled Barlow Condensed (as in the mock-up), Permanent Marker and Special Elite, once [init] has
 * been given the app's assets; Android's own condensed sans, casual hand and typewriter until then (and in tests).
 */
object Fonts {
    private val condensed: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    private var barlow: Array<Typeface>? = null   // semibold, bold, extrabold
    private var markerTf: Typeface? = null
    private var typewriterTf: Typeface? = null

    fun init(assets: android.content.res.AssetManager) {
        if (barlow != null) return
        runCatching {
            barlow = arrayOf("SemiBold", "Bold", "ExtraBold").map { Typeface.createFromAsset(assets, "fonts/BarlowCondensed-$it.ttf") }.toTypedArray()
            markerTf = Typeface.createFromAsset(assets, "fonts/PermanentMarker-Regular.ttf")
            typewriterTf = Typeface.createFromAsset(assets, "fonts/SpecialElite-Regular.ttf")
            GenreFonts.init(assets)
        }
    }

    fun cond(weight: Int): Typeface = barlow?.let { b -> when { weight <= 600 -> b[0]; weight <= 700 -> b[1]; else -> b[2] } }
        ?: Typeface.create(condensed, weight, false)
    val marker: Typeface get() = markerTf ?: Typeface.create("casual", Typeface.NORMAL)
    val typewriter: Typeface get() = typewriterTf ?: Typeface.create("serif-monospace", Typeface.NORMAL)
}

enum class Anchor { START, MIDDLE, END }

/**
 * Text too long for its band even at its smallest size: it scrolls back and forth instead of being cut off.
 * Rendered once into a strip (with its shadow), so each frame only slides a picture.
 */
class Marquee(
    text: String, fill: Paint, outline: Paint?, glow: Paint?, private val pxPerMm: Float,
    private val x0: Float, private val x1: Float, y: Float, private val top: Float, private val bottom: Float, private val overflow: Float,
) {
    private val pad = 1f
    private val w = x1 - x0 + overflow + 2 * pad
    private val strip: Bitmap = Bitmap.createBitmap(
        max(1, (w * pxPerMm).toInt() + 1), max(1, ((bottom - top) * pxPerMm).toInt() + 1), Bitmap.Config.ARGB_8888,
    ).also {
        Canvas(it).apply {
            scale(pxPerMm, pxPerMm); translate(pad, y - top)
            glow?.let { g -> drawText(text, 0f, .25f, g) }
            outline?.let { o -> drawText(text, 0f, 0f, o) }
            drawText(text, 0f, 0f, fill)
            // the paper's fibre runs through this ink too (made once with the strip, so it costs nothing per frame)
            if (Finish.v2) drawPaint(pattern(Tiles.paper, Tiles.paper.width / pxPerMm, BlendMode.MODULATE))
        }
    }
    private val dst = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun draw(c: Canvas, timeMs: Long) {
        val pause = 1400L
        val run = max(1600L, (overflow / 6f * 1000).toLong())  // about 6 mm a second
        val cycle = 2 * (pause + run)
        val t = timeMs % cycle
        val f = when {
            t < pause -> 0f
            t < pause + run -> (t - pause).toFloat() / run
            t < 2 * pause + run -> 1f
            else -> 1f - (t - 2 * pause - run).toFloat() / run
        }
        val ease = f * f * (3 - 2 * f)
        val left = x0 - pad - overflow * ease
        dst.set(left, top, left + strip.width / pxPerMm, top + strip.height / pxPerMm)
        val s = c.save()
        c.clipRect(x0, top, x1, bottom)
        c.drawBitmap(strip, null, dst, paint)
        c.restoreToCount(s)
    }

    fun release() = strip.recycle()
}

/** Draws one label into [c] (millimetre units). Text that won't fit goes into [marquees] to be drawn each frame. */
class LabelPainter(
    private val c: Canvas,
    private val t: LabelText,
    private val pal: LabelPalette,
    private val art: Bitmap?,
    private val smartY: Float,
    private val pxPerMm: Float,
    val marquees: MutableList<Marquee> = mutableListOf(),
) {
    private val L = RectF(Tape.LX, Tape.LY, Tape.LX + Tape.LW, Tape.LY + Tape.LH)
    private val x0 = Tape.LX + 2.2f
    private val x1 = Tape.LX + Tape.LW - 2.2f
    private val cx = Tape.LX + Tape.LW / 2
    private val albumFont get() = Fonts.cond(700)
    private val side get() = t.side.toString()

    fun text(
        s: String, x: Float, y: Float, size: Float, bx0: Float, bx1: Float,
        fill: Int = WHITE, tf: Typeface = Fonts.cond(600), anchor: Anchor = Anchor.START,
        min: Float = size * .72f, ls: Float = 0f, caps: Boolean = false, shadow: Boolean = false,
    ) {
        val str = if (caps) s.uppercase() else s
        if (str.isBlank()) return
        val p = Paint(TEXT_FLAGS).apply {
            typeface = tf; textSize = size; color = fill; letterSpacing = ls / size
        }
        val avail = bx1 - bx0
        var w = p.measureText(str)
        if (w > avail) {
            p.textSize = max(min, size * avail / w)
            p.letterSpacing = ls / p.textSize
            w = p.measureText(str)
        }
        val sz = p.textSize
        val outline = if (shadow) Paint(p).apply { style = Paint.Style.STROKE; color = black(.45f); strokeWidth = sz * .1f; strokeJoin = Paint.Join.ROUND } else null
        val glow = if (shadow) Paint(p).apply { color = black(.85f); blur(.5f) } else null
        if (w > avail + .01f) {
            p.textAlign = Paint.Align.LEFT; outline?.textAlign = Paint.Align.LEFT; glow?.textAlign = Paint.Align.LEFT
            marquees += Marquee(str, p, outline, glow, pxPerMm, bx0, bx1, y, y - sz * 1.3f, y + sz * .5f, w - avail)
            return
        }
        val align = when (anchor) { Anchor.START -> Paint.Align.LEFT; Anchor.MIDDLE -> Paint.Align.CENTER; Anchor.END -> Paint.Align.RIGHT }
        p.textAlign = align; outline?.textAlign = align; glow?.textAlign = align
        glow?.let { c.drawText(str, x, y + .25f, it) }
        outline?.let { c.drawText(str, x, y, it) }
        c.drawText(str, x, y, p)
    }

    /** The band name: their logo (in the label's colour) when there is one, otherwise lettering in their genre's font. */
    private fun lettering(bx0: Float, bx1: Float, yTop: Float, h: Float, fill: Int, anchor: Anchor = Anchor.MIDDLE, shadow: Boolean = false, tf: Typeface = albumFont) {
        val logo = t.logo?.takeIf { !it.isRecycled }
        if (logo != null) {
            // a little taller than the lettering would be, since logos carry their own air
            val boxH = h * 1.25f; val top = yTop - h * .12f
            val k = minOf(boxH / logo.height, (bx1 - bx0) / logo.width)
            val w = logo.width * k; val hh = logo.height * k
            val left = when (anchor) { Anchor.MIDDLE -> (bx0 + bx1 - w) / 2; Anchor.END -> bx1 - w; Anchor.START -> bx0 }
            val dst = RectF(left, top + (boxH - hh) / 2, left + w, top + (boxH + hh) / 2)
            if (shadow) {
                val sh = Paint(bmp).apply { colorFilter = PorterDuffColorFilter(black(.8f), PorterDuff.Mode.SRC_IN); maskFilter = BlurMaskFilter(.6f, BlurMaskFilter.Blur.NORMAL) }
                c.drawBitmap(logo, null, RectF(dst.left, dst.top + .25f, dst.right, dst.bottom + .25f), sh)
            }
            c.drawBitmap(logo, null, dst, Paint(bmp).apply { colorFilter = PorterDuffColorFilter(fill, PorterDuff.Mode.SRC_IN) })
            return
        }
        val x = when (anchor) { Anchor.MIDDLE -> (bx0 + bx1) / 2; Anchor.END -> bx1; Anchor.START -> bx0 }
        text(t.artist, x, yTop + h * .8f, h * .92f, bx0, bx1, fill, t.artistFont ?: tf, anchor, min = h * .55f, shadow = shadow)
    }

    private val bmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** Draws [b] to fill [dst], cropping its middle to keep the shape (SVG's "slice"). */
    private fun slice(b: Bitmap, dst: RectF, paint: Paint = bmp) {
        val ba = b.width.toFloat() / b.height; val da = dst.width() / dst.height()
        val src = if (ba > da) { val w = (b.height * da).toInt(); Rect((b.width - w) / 2, 0, (b.width + w) / 2, b.height) }
        else { val h = (b.width / da).toInt(); Rect(0, (b.height - h) / 2, b.width, (b.height + h) / 2) }
        c.drawBitmap(b, src, dst, paint)
    }

    private fun thumb(x: Float, y: Float, s: Float) { art?.let { slice(it, RectF(x, y, x + s, y + s)) } }
    private fun rect(col: Int, top: Float = L.top, bottom: Float = L.bottom) = c.drawRect(L.left, top, L.right, bottom, fill(col))
    private fun paperTexture() {
        if (Finish.v2) return // the realism finish lays real paper fibre over the whole label instead
        val dots = listOf(Triple(.7f, .9f, black(.07f) to .12f), Triple(2.1f, 2.2f, black(.06f) to .1f), Triple(2.5f, .4f, white(.2f) to .08f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = L.top
        while (y < L.bottom) {
            var x = L.left
            while (x < L.right) { for ((dx, dy, cr) in dots) { p.color = cr.first; c.drawCircle(x + dx, y + dy, cr.second, p) }; x += 3f }
            y += 3f
        }
    }

    fun draw(layout0: LabelLayout) {
        val layout = if (art == null && layout0.onArt) LabelLayout.ALBUM else layout0
        val acc = pal.acc.c(); val fg = pal.fg.c()
        when (layout) {
            LabelLayout.ART_SMART, LabelLayout.ART_CENTRE, LabelLayout.ART_WHOLE -> {
                val a = art!!
                val aspect = a.width.toFloat() / a.height
                if (layout == LabelLayout.ART_WHOLE) {
                    // the whole cover, with a soft blur of itself filling the sides
                    val small = Bitmap.createScaledBitmap(a, 20, max(1, (20 / aspect).toInt()), true)
                    slice(small, RectF(L.left - 6, L.top - 6, L.right + 6, L.bottom + 6), Paint(bmp).alpha(.85f))
                    rect(black(.35f))
                    val w = L.height() * aspect
                    c.drawBitmap(a, null, RectF(cx - w / 2, L.top, cx + w / 2, L.bottom), bmp)
                } else {
                    val dh = L.width() / aspect
                    val y = if (layout == LabelLayout.ART_SMART) L.top - smartY * dh else L.top + (L.height() - dh) / 2
                    c.drawBitmap(a, null, RectF(L.left, y, L.right, y + dh), bmp)
                }
                c.drawRect(L.left, L.bottom - 13.6f, L.right, L.bottom, fill(lin(0f, L.bottom, 0f, L.bottom - 13.6f, 0f to black(.82f), 1f to black(0f))))
                text("$side${t.trackNo.takeIf { it > 0 } ?: ""}", x0, 10.6f, 2.3f, x0, x0 + 12, ls = .25f, shadow = true)
                text(t.meta, x1, 10.6f, 2.3f, x1 - 30, x1, anchor = Anchor.END, ls = .2f, shadow = true)
                text(t.title, cx, 16.9f, 4.4f, x0, x1, tf = Fonts.cond(700), anchor = Anchor.MIDDLE, min = 3.4f, shadow = true)
                lettering(x0 + 8, x1 - 8, 37.2f, 5f, acc, shadow = true)
                text(t.album, cx, 45.7f, 2.2f, x0, x1, anchor = Anchor.MIDDLE, ls = .3f, caps = true, shadow = true)
            }
            LabelLayout.ALBUM -> {
                rect(pal.labelBg.c())
                c.drawPath(rr(L.left + 1, L.top + 1, L.width() - 2, L.height() - 2, 1f), stroke(pal.acc.c(.6f), .22f))
                text(t.album, cx, 16.5f, 7.4f, x0, x1, acc, albumFont, Anchor.MIDDLE, min = 4.4f)
                text(side, 14f, 30.4f, 7f, L.left, 20.9f, acc, albumFont, Anchor.MIDDLE)
                thumb(81.2f, 21.3f, 10.8f)
                lettering(x0 + 4, x1 - 4, 36.2f, 4.6f, fg)
                text(listOf(t.no, t.title, t.meta).filter { it.isNotBlank() }.joinToString("  ·  "), cx, 45.6f, 2.3f, x0, x1, acc, anchor = Anchor.MIDDLE, ls = .16f)
            }
            LabelLayout.RELEASE -> {
                rect(pal.labelBg.c())
                c.drawPath(rr(L.left + 1, L.top + 1, L.width() - 2, L.height() - 2, 1f), stroke(pal.acc.c(.7f), .22f))
                lettering(x0 + 2, x1 - 2, 8.4f, 9.2f, acc)
                thumb(81.2f, 21.3f, 10.8f)
                text(side, 14f, 30.4f, 8f, L.left, 20.9f, acc, albumFont, Anchor.MIDDLE)
                text(t.title, cx, 40.8f, 3.7f, x0, x1, fg, Fonts.cond(700), Anchor.MIDDLE, min = 3f)
                text(listOf(t.no, t.album, t.meta).filter { it.isNotBlank() }.joinToString("  ·  "), cx, 45.3f, 2.1f, x0, x1, acc, anchor = Anchor.MIDDLE, ls = .28f, caps = true)
            }
            LabelLayout.CLASSIC -> {
                val ink = pal.ink.c()
                rect(pal.paper.c()); paperTexture()
                rect(pal.stripe.c(), top = 36.4f); c.drawRect(L.left, 35.6f, L.right, 36.1f, fill(pal.stripe.c()))
                c.drawLine(x0, 18.4f, x1, 18.4f, stroke(pal.ink.c(.35f), .12f))
                c.drawRect(x0, 8.2f, x0 + 4.6f, 12.8f, stroke(ink, .25f))
                text(side, x0 + 2.3f, 11.85f, 3.6f, x0, x0 + 4.6f, ink, Fonts.cond(700), Anchor.MIDDLE)
                val count = if (t.trackNo > 0 && t.trackCount > 0) "${t.no}/${t.trackCount}" else t.no
                text(listOf(t.year, count, t.via?.let { "via $it" } ?: "").filter { it.isNotBlank() }.joinToString("  ·  "),
                    x1, 11.6f, 2.1f, x0 + 8, x1, ink, anchor = Anchor.END, ls = .28f, caps = true)
                text(t.title, x0 + 1, 17.4f, 4.3f, x0 + 1, x1, hex("#1d2a55"), Fonts.marker, min = 3.2f)
                thumb(9.3f, 21.6f, 10.4f)
                lettering(x0 + 6, x1 - 6, 37.4f, 4.8f, pal.stripeText)
                text(t.album, cx, 45.9f, 2.1f, x0, x1, pal.stripeText, anchor = Anchor.MIDDLE, ls = .3f, caps = true)
            }
            LabelLayout.STRIPES -> {
                val ink = pal.ink.c()
                rect(Hsl(pal.light.h, .08f, .94f).c())
                val s2 = pal.stripe.copy(l = min(.8f, pal.stripe.l + .18f))
                c.drawRect(L.left, 30f, L.right, 32.2f, fill(s2.c()))
                c.drawRect(L.left, 33f, L.right, 35.2f, fill(pal.stripe.c()))
                rect(pal.labelBg.c(), top = 36f)
                text(listOf(side, t.year).filter { it.isNotBlank() }.joinToString(" · "), x1, 11f, 3f, x0, x1, ink, Fonts.cond(700), Anchor.END, ls = .5f)
                text(t.title, x0, 16.8f, 3.8f, x0, x1 - 14, ink, Fonts.cond(700), min = 3f)
                c.drawLine(x0, 18.6f, x1, 18.6f, stroke(pal.ink.c(.3f), .1f))
                lettering(x0 + 6, x1 - 6, 37.2f, 5f, acc)
                text(listOf(t.no, t.album).filter { it.isNotBlank() }.joinToString(" · "), cx, 45.6f, 2.1f, x0, x1, fg, anchor = Anchor.MIDDLE, ls = .3f, caps = true)
            }
            LabelLayout.MIXTAPE -> {
                val ink = hex("#1d2a55")
                rect(hex("#f7f5ee")); paperTexture()
                var y = 15f
                val rule = stroke(hex("#7aa0c8"), .12f)
                while (y < 46f) { c.drawLine(x0, y, x1, y, rule); y += 5.2f }
                c.drawLine(x0 + 5, L.top, x0 + 5, L.bottom, stroke(hex("#dd8888"), .14f))
                text("$side  ${t.title}", x0 + 6.5f, 14f, 4.4f, x0 + 6, x1, ink, Fonts.marker, min = 3.4f)
                text(t.artist, cx, 40.6f, 4.4f, x0 + 6, x1, ink, Fonts.marker, Anchor.MIDDLE, min = 3.2f)
                val yy = if (t.year.length >= 4) " '${t.year.takeLast(2)}" else ""
                text("${t.album}$yy", cx, 45.4f, 3f, x0 + 6, x1, hex("#aa2233"), Fonts.marker, Anchor.MIDDLE)
            }
            LabelLayout.KRAFT -> {
                val ink = hex("#2b1d12")
                rect(hex("#b48a5e")); paperTexture()
                c.drawPath(rr(L.left + 1.2f, L.top + 1.2f, L.width() - 2.4f, L.height() - 2.4f, 0f),
                    stroke(rgba(0x2b, 0x1d, 0x12, .6f), .3f).apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(1.2f, .6f), 0f) })
                text(t.title, cx, 16.4f, 4f, x0, x1, ink, Fonts.typewriter, Anchor.MIDDLE, min = 3f)
                lettering(x0 + 8, x1 - 8, 36.4f, 5.2f, rgba(0x2b, 0x1d, 0x12, .85f))
                text(listOf("SIDE $side", t.no, t.album, t.year).filter { it.isNotBlank() }.joinToString(" · "),
                    cx, 45.5f, 2f, x0, x1, ink, Fonts.typewriter, Anchor.MIDDLE, ls = .2f, caps = true)
            }
        }
    }

    private companion object { const val WHITE = -1 }
}
