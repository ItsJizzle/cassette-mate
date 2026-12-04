package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The ways a made-up cassette front can be laid out from a square cover. */
enum class InsertLayout(val title: String) {
    POSTER("Poster"),      // the art fills the front, cropped at the sides, the band over a shadow at the foot
    RETRO("Retro"),        // printed-card look: colour bands, the art inset with a border, the band on paper
    FADE("Fade"),          // the whole square on top, melting into a dark panel that holds the band
    PRINT("Print"),        // the art filling most of the front (trimmed a little), a printed paper strip at the foot
    STRIPES("Stripes"),    // the retro card with 80s diagonal colour stripes across the foot
    MIXTAPE("Mixtape"),    // the art filling the front, a hand-written paper label taped across it
}

/**
 * Makes a cassette front (the part of the J-card that shows through the case) from a square cover, the band's
 * logo or lettering and the album's colours. The card is 65 × 101.6 mm, like a real insert.
 */
object InsertMaker {
    const val W = 768
    const val H = 1200

    class Band(val artist: String, val album: String, val year: Int?, val logo: Bitmap?, val face: Typeface?)

    fun make(art: Bitmap, band: Band, pal: LabelPalette, layout: InsertLayout): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        when (layout) {
            InsertLayout.POSTER -> poster(c, art, band, pal)
            InsertLayout.RETRO -> retro(c, art, band, pal)
            InsertLayout.FADE -> fade(c, art, band, pal)
            InsertLayout.PRINT -> print(c, art, band, pal)
            InsertLayout.STRIPES -> stripes(c, art, band, pal)
            InsertLayout.MIXTAPE -> mixtape(c, art, band, pal)
        }
        return out
    }

    // ---- the layouts ----

    private fun poster(c: Canvas, art: Bitmap, b: Band, pal: LabelPalette) {
        // as tall as the card, the sides trimmed: the window keeps the busiest part of the picture
        val k = H.toFloat() / art.height
        val vis = W / k
        val left = busiestWindow(art, vis)
        c.drawBitmap(art, Rect(left.roundToInt(), 0, (left + vis).roundToInt(), art.height), RectF(0f, 0f, W.toFloat(), H.toFloat()), bmpPaint())
        // a shadow rising from the foot, in the art's own darkest colour, for the band to sit on
        val shade = pal.dark.copy(l = min(pal.dark.l, .08f))
        val top = H * .5f
        c.drawRect(0f, top, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, top, 0f, H.toFloat(), intArrayOf(shade.argb(0f), shade.argb(.85f), shade.argb(.96f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        })
        bandName(c, b, RectF(60f, H * .74f, W - 60f, H * .87f), 0xFFFFFFFF.toInt())
        albumLine(c, b, W / 2f, H * .925f, W - 120f, 34f, light(pal.vivid))
    }

    private fun retro(c: Canvas, art: Bitmap, b: Band, pal: LabelPalette) {
        val paper = pal.paper
        c.drawColor(paper.argb())
        // colour bands across the top, from the art's strongest colours
        val bands = listOf(pal.vivid, pal.acc, pal.dark)
        var y = 0f
        for ((i, col) in bands.withIndex()) { val h = if (i == 0) 64f else 14f; c.drawRect(0f, y, W.toFloat(), y + h, fill(col.argb())); y += h + 6f }
        // the album title in the first band
        Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(700); textSize = 30f; letterSpacing = .22f; textAlign = Paint.Align.LEFT
            color = if (pal.vivid.l > .6f) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
            val t = b.album.uppercase()
            while (measureText(t) > W - 80f && textSize > 16f) textSize -= 1f
            c.drawText(t, 40f, 32f + textSize * .36f, this)
        }
        // the art inset, with a thin printed border
        val m = 44f
        val side = W - 2 * m
        val top = y + 30f
        c.drawRect(m - 3f, top - 3f, m + side + 3f, top + side + 3f, fill(pal.ink.argb(.85f)))
        c.drawBitmap(art, null, RectF(m, top, m + side, top + side), bmpPaint())
        val below = top + side + 3f
        bandName(c, b, RectF(m, below + 44f, W - m, H - 110f), pal.ink.argb())
        // the foot: a stripe with the year
        c.drawRect(0f, H - 58f, W.toFloat(), H.toFloat(), fill(pal.vivid.argb()))
        b.year?.let {
            Paint(TEXT_FLAGS).apply {
                typeface = Fonts.cond(700); textSize = 26f; letterSpacing = .3f; textAlign = Paint.Align.RIGHT
                color = if (pal.vivid.l > .6f) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
                c.drawText(it.toString(), W - 40f, H - 20f, this)
            }
        }
    }

    private fun fade(c: Canvas, art: Bitmap, b: Band, pal: LabelPalette) {
        val shade = pal.dark.copy(l = min(pal.dark.l, .07f))
        val side = W.toFloat()
        // below the cover: its own colours, mirrored and softened, sinking into the shade
        c.save(); c.translate(0f, 2 * side); c.scale(1f, -1f)
        c.drawBitmap(soften(art), null, RectF(0f, 0f, side, side), bmpPaint()); c.restore()
        c.drawRect(0f, side, side, H.toFloat(), fill(shade.argb(.74f)))
        c.drawBitmap(art, null, RectF(0f, 0f, side, side), bmpPaint())
        val top = side * .58f
        c.drawRect(0f, top, side, side + 2f, Paint().apply {
            shader = LinearGradient(0f, top, 0f, side + 2f, intArrayOf(shade.argb(0f), shade.argb(.55f), shade.argb(.74f)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        })
        bandName(c, b, RectF(60f, side - 110f, W - 60f, side + 90f), 0xFFFFFFFF.toInt())
        albumLine(c, b, W / 2f, side + 200f, W - 120f, 36f, light(pal.vivid))
        b.year?.let { small(c, it.toString(), W / 2f, side + 254f, 0x99FFFFFF.toInt()) }
    }

    private fun print(c: Canvas, art: Bitmap, b: Band, pal: LabelPalette) {
        val strip = 268f
        val artH = H - strip
        // the art as tall as the space above the strip: only a little comes off the sides
        val k = artH / art.height
        val vis = W / k
        val left = busiestWindow(art, vis)
        c.drawBitmap(art, Rect(left.roundToInt(), 0, (left + vis).roundToInt(), art.height), RectF(0f, 0f, W.toFloat(), artH), bmpPaint())
        // the printed strip: paper, with colour rules along its top edge
        c.drawRect(0f, artH, W.toFloat(), H.toFloat(), fill(pal.paper.argb()))
        c.drawRect(0f, artH, W.toFloat(), artH + 14f, fill(pal.vivid.argb()))
        c.drawRect(0f, artH + 20f, W.toFloat(), artH + 26f, fill(pal.acc.argb()))
        bandName(c, b, RectF(48f, artH + 50f, W - 48f, artH + 182f), pal.ink.argb())
        Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(700); textSize = 28f; letterSpacing = .2f; color = pal.ink.argb(.8f)
            val t = b.album.uppercase()
            textAlign = Paint.Align.LEFT
            while (measureText(t) > W - 220f && textSize > 16f) textSize -= 1f
            c.drawText(t, 48f, H - 34f, this)
            b.year?.let { textAlign = Paint.Align.RIGHT; c.drawText(it.toString(), W - 48f, H - 34f, this) }
        }
    }

    private fun stripes(c: Canvas, art: Bitmap, b: Band, pal: LabelPalette) {
        c.drawColor(pal.paper.argb())
        val ink = pal.ink.argb()
        // the heading: album on the left, year on the right, over a thin rule
        Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(700); textSize = 30f; letterSpacing = .22f; color = ink; textAlign = Paint.Align.LEFT
            val t = b.album.uppercase()
            while (measureText(t) > W - 200f && textSize > 16f) textSize -= 1f
            c.drawText(t, 44f, 62f, this)
            b.year?.let { textAlign = Paint.Align.RIGHT; c.drawText(it.toString(), W - 44f, 62f, this) }
        }
        c.drawRect(44f, 82f, W - 44f, 85f, fill(ink))
        val m = 44f; val side = W - 2 * m; val top = 104f
        c.drawBitmap(art, null, RectF(m, top, m + side, top + side), bmpPaint())
        bandName(c, b, RectF(m, top + side + 34f, W - m, top + side + 170f), ink)
        // three stripes sweeping up across the foot, from the art's colours
        val cols = listOf(pal.vivid, pal.acc, pal.dark)
        val base = H.toFloat() + 40f; val rise = 150f; val bw = 30f; val gap = 10f
        c.save(); c.clipRect(0f, top + side + 190f, W.toFloat(), H.toFloat())
        cols.forEachIndexed { i, col ->
            val o = i * (bw + gap)
            val path = android.graphics.Path().apply {
                moveTo(-20f, base - o); lineTo(W + 20f, base - o - rise)
                lineTo(W + 20f, base - o - rise - bw); lineTo(-20f, base - o - bw); close()
            }
            c.drawPath(path, fill(col.argb()))
        }
        c.restore()
    }

    private fun mixtape(c: Canvas, art: Bitmap, b: Band, pal: LabelPalette) {
        val k = H.toFloat() / art.height
        val vis = W / k
        val left = busiestWindow(art, vis)
        c.drawBitmap(art, Rect(left.roundToInt(), 0, (left + vis).roundToInt(), art.height), RectF(0f, 0f, W.toFloat(), H.toFloat()), bmpPaint())
        // a paper label stuck on at a slight angle, with ruled lines and two bits of tape
        val lw = 640f; val lh = 250f
        c.save(); c.translate(W / 2f, H - 210f); c.rotate(-3f)
        for (i in 1..5) c.drawRect(-lw / 2 - i, -lh / 2 + i * 2f, lw / 2 + i, lh / 2 + i * 3f, fill(0x12000000))
        c.drawRect(-lw / 2, -lh / 2, lw / 2, lh / 2, fill(0xFFF3EFE4.toInt()))
        val rule = fill(0x332A6FB0)
        var y = -lh / 2 + 64f
        while (y < lh / 2 - 10f) { c.drawRect(-lw / 2 + 16f, y, lw / 2 - 16f, y + 2f, rule); y += 46f }
        c.drawRect(-lw / 2 + 70f, -lh / 2, -lw / 2 + 72f, lh / 2, fill(0x40C0392B))
        val tape = fill(0x99F5F1DC.toInt())
        c.save(); c.rotate(-38f, -lw / 2, -lh / 2); c.drawRect(-lw / 2 - 50f, -lh / 2 - 16f, -lw / 2 + 50f, -lh / 2 + 16f, tape); c.restore()
        c.save(); c.rotate(-38f, lw / 2, lh / 2); c.drawRect(lw / 2 - 50f, lh / 2 - 16f, lw / 2 + 50f, lh / 2 + 16f, tape); c.restore()
        // the band in its logo or lettering, the album in pen
        val pen = 0xFF1C2230.toInt()
        bandName(c, b, RectF(-lw / 2 + 90f, -lh / 2 + 18f, lw / 2 - 30f, -lh / 2 + 140f), pen)
        Paint(TEXT_FLAGS).apply {
            typeface = Fonts.marker; textSize = 40f; color = 0xFF1F3F8F.toInt(); textAlign = Paint.Align.CENTER
            val t = b.album + (b.year?.let { "  ’" + (it % 100).toString().padStart(2, '0') } ?: "")
            while (measureText(t) > lw - 140f && textSize > 18f) textSize -= 1f
            c.drawText(t, 30f, lh / 2 - 42f, this)
        }
        c.restore()
    }

    // ---- pieces ----

    /** The band: their logo tinted [color], or their name in their lettering, as large as fits in [box]. */
    private fun bandName(c: Canvas, b: Band, box: RectF, color: Int) {
        val logo = b.logo?.takeIf { !it.isRecycled }
        if (logo != null) {
            val k = min(box.width() / logo.width, box.height() / logo.height)
            val lw = logo.width * k; val lh = logo.height * k
            val r = RectF(box.centerX() - lw / 2, box.centerY() - lh / 2, box.centerX() + lw / 2, box.centerY() + lh / 2)
            c.drawBitmap(logo, null, r, bmpPaint().apply { colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) })
            return
        }
        val p = Paint(TEXT_FLAGS).apply { typeface = b.face ?: Fonts.cond(800); this.color = color; textAlign = Paint.Align.CENTER }
        // one line if it reads at a good size, else two
        val words = b.artist.split(' ').filter { it.isNotBlank() }
        fun fit(lines: List<String>): Float {
            var size = box.height() / lines.size / 1.05f
            p.textSize = size
            val widest = lines.maxOf { p.measureText(it) }
            if (widest > box.width()) size *= box.width() / widest
            return size
        }
        var lines = listOf(b.artist)
        var size = fit(lines)
        if (words.size > 1 && size < box.height() * .45f) {
            val split = (1 until words.size).minBy { i -> abs(words.take(i).joinToString(" ").length - words.drop(i).joinToString(" ").length) }
            val two = listOf(words.take(split).joinToString(" "), words.drop(split).joinToString(" "))
            val s2 = fit(two)
            if (s2 > size * 1.2f) { lines = two; size = s2 }
        }
        p.textSize = size
        val fm = p.fontMetrics
        val lineH = (fm.descent - fm.ascent) * .92f
        var base = box.centerY() - lineH * (lines.size - 1) / 2 - (fm.ascent + fm.descent) / 2
        for (l in lines) { c.drawText(l, box.centerX(), base, p); base += lineH }
    }

    private fun albumLine(c: Canvas, b: Band, cx: Float, baseline: Float, maxW: Float, size: Float, color: Int) {
        Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(600); textSize = size; letterSpacing = .18f; this.color = color; textAlign = Paint.Align.CENTER
            val t = b.album.uppercase()
            while (measureText(t) > maxW && textSize > 16f) textSize -= 1f
            c.drawText(t, cx, baseline, this)
        }
    }

    private fun small(c: Canvas, t: String, cx: Float, baseline: Float, color: Int) {
        Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(600); textSize = 24f; letterSpacing = .4f; this.color = color; textAlign = Paint.Align.CENTER
            c.drawText(t, cx, baseline, this)
        }
    }

    /** A light, readable version of the art's colour, for text on a dark ground. */
    private fun light(h: Hsl) = h.copy(s = min(h.s, .7f), l = max(h.l, .74f)).argb()

    /** The left edge of the [vis]-wide column window with the most detail in it (where the subject usually is). */
    private fun busiestWindow(art: Bitmap, vis: Float): Float = window(art, vis / art.width).first * art.width

    /**
     * Where to cut a window [share] of the art's width: its left edge (as a share of the width) and how much of the
     * art's detail it keeps. The window goes where the detail is, pulled toward the middle.
     */
    private fun window(art: Bitmap, share: Float): Pair<Float, Float> {
        val col = Detail.of(art).col
        val n = col.size
        val win = (share * n).roundToInt().coerceIn(1, n)
        var best = (n - win) / 2; var bestE = -1f
        for (s in 0..(n - win)) {
            // a strong pull to the middle, so a busy edge doesn't win over the subject by a hair
            val e = (s until s + win).sumOf { col[it].toDouble() }.toFloat() * (1f - .9f * abs((s + win / 2f) / n - .5f))
            if (e > bestE) { bestE = e; best = s }
        }
        val total = col.sum().coerceAtLeast(1e-3f)
        val kept = (best until best + win).sumOf { col[it].toDouble() }.toFloat() / total
        return (best.toFloat() / n).coerceIn(0f, 1f - share) to kept
    }

    /** How much detail the art has in each column and row, and how light and colourful it is (from a 64 px copy). */
    class Detail(val col: FloatArray, val row: FloatArray, val grid: FloatArray, val lum: Float, val sat: Float) {
        companion object {
            private var last: Pair<Bitmap, Detail>? = null
            @Synchronized fun of(art: Bitmap): Detail {
                last?.let { (b, d) -> if (b === art) return d }
                val n = 64
                val small = Bitmap.createScaledBitmap(art, n, n, true)
                val px = IntArray(n * n); small.getPixels(px, 0, n, 0, 0, n, n)
                fun lum(p: Int) = ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10
                val col = FloatArray(n); val row = FloatArray(n); val grid = FloatArray(n * n)
                var lsum = 0f; var ssum = 0f
                for (y in 0 until n) for (x in 0 until n) {
                    val i = y * n + x; val p = px[i]
                    val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
                    lsum += lum(p) / 255f
                    val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
                    ssum += if (mx == 0) 0f else (mx - mn) / mx.toFloat()
                    if (x > 0 && y > 0) {
                        val e = (abs(lum(p) - lum(px[i - 1])) + abs(lum(p) - lum(px[i - n]))).toFloat()
                        col[x] += e; row[y] += e; grid[i] = e
                    }
                }
                return Detail(col, row, grid, lsum / (n * n), ssum / (n * n)).also { last = art to it }
            }
        }
    }

    /** The layout chosen for an album, and why (for Diagnostics). */
    class Pick(val layout: InsertLayout, val why: String)

    /**
     * Picks the layout that suits the cover: the full-bleed ones only when cutting the sides loses little, the ones
     * with the band over the art only when that part of the art is quiet, the paper ones for light or colourful art.
     * [seed] (the album) nudges near ties, so a run of similar covers doesn't all come out the same.
     */
    fun pick(art: Bitmap, seed: String): Pick {
        val d = Detail.of(art)
        val posterShare = W.toFloat() / H; val printShare = W / (H - 268f)
        // how much more detail the kept window holds than an even spread would (1 = evenly busy, higher = subject in the middle)
        val (leftPoster, keptPoster) = window(art, posterShare); val (leftPrint, keptPrint) = window(art, printShare)
        val focusPoster = keptPoster / posterShare; val focusPrint = keptPrint / printShare
        // how busy the art is right where the trim would cut it: lettering or a face across the cut line
        val n = d.col.size
        // measured in four strips down the art, so a title across just the top still counts
        fun cutAt(left: Float, share: Float): Float {
            val strip = n / 4
            return (0 until 4).maxOf { band ->
                val ys = (band * strip until (band + 1) * strip).filter { it > 0 }
                val mean = ys.sumOf { y -> (1 until n).sumOf { x -> d.grid[y * n + x].toDouble() } } / (ys.size * (n - 1))
                fun near(f: Float): Double { val c = (f * n).roundToInt(); return ys.sumOf { y -> (c - 2..c + 1).sumOf { x -> d.grid[y * n + x.coerceIn(1, n - 1)].toDouble() } } / (ys.size * 4) }
                (max(near(left), near(left + share)) / mean.coerceAtLeast(1e-3)).toFloat()
            }
        }
        val cutPoster = cutAt(leftPoster, posterShare); val cutPrint = cutAt(leftPrint, printShare)
        val rowMean = d.row.average().toFloat().coerceAtLeast(1e-3f)
        val foot = d.row.copyOfRange((n * .62f).toInt(), n).average().toFloat() / rowMean   // where the band sits over the art
        val dark = 1f - d.lum
        val jitter = ((seed.hashCode() ushr 1) % 1000) / 1000f * .08f - .04f
        fun busyFoot(w: Float) = w * max(0f, foot - .9f)
        fun cut(c: Float, w: Float) = w * max(0f, c - .9f)
        val scores = listOf(
            Triple(InsertLayout.POSTER, .8f + 2f * (focusPoster - 1.2f) - cut(cutPoster, .6f) - busyFoot(.5f) + .25f * dark, "the subject is in the middle, so little is lost at the sides"),
            Triple(InsertLayout.MIXTAPE, .62f + 2f * (focusPoster - 1.2f) - cut(cutPoster, .6f) + .3f * d.sat + .4f * d.lum, "bright, colourful art with its subject in the middle"),
            Triple(InsertLayout.FADE, .7f + .35f * dark - busyFoot(.6f), "dark art with a quiet lower half (nothing cut off)"),
            Triple(InsertLayout.PRINT, .8f + 1f * (focusPrint - 1f) - cut(cutPrint, .6f), "only a little is trimmed from the sides"),
            Triple(InsertLayout.RETRO, .74f + .15f * (1f - d.sat) + .25f * d.lum, "lighter, muted art suits the printed card (nothing cut off)"),
            Triple(InsertLayout.STRIPES, .7f + .35f * d.sat, "colourful art for the stripes (nothing cut off)"),
        ).map { (l, sc, why) -> Triple(l, sc + jitter * (l.ordinal % 3 - 1), why) }
        val best = scores.maxBy { it.second }
        return Pick(best.first, best.third + " (focus ${"%.2f".format(focusPoster)}/${"%.2f".format(focusPrint)}, cut ${"%.2f".format(cutPoster)}/${"%.2f".format(cutPrint)}, " +
            "foot ${"%.2f".format(foot)}, light ${"%.2f".format(d.lum)}, colour ${"%.2f".format(d.sat)})")
    }

    /** A very soft, slightly darkened copy of the art, for filling round it. */
    private fun soften(art: Bitmap): Bitmap {
        var b = Bitmap.createScaledBitmap(art, 48, 48, true)
        b = Bitmap.createScaledBitmap(b, 12, 12, true)
        b = Bitmap.createScaledBitmap(b, 48, 48, true)
        return Bitmap.createScaledBitmap(b, 192, 192, true)
    }

    private fun bmpPaint() = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
}
