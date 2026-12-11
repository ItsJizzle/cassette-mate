package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import app.cassettemate.library.Album
import kotlin.math.max
import kotlin.math.min

/** Where the case sits and how big it is, in screen pixels (the mock-up's numbers × its scale). */
data class CaseGeom(
    val bw: Float, val bh: Float, val bt: Float, val bx: Float, val by: Float,
    val fx: Float, val fw: Float,      // the fold-out insert beside it (landscape), 0 when the case flips instead
    val flip: Boolean, val portrait: Boolean, val u: Float,
    val dw: Float, val dh: Float, val ox: Float, val oy: Float,   // the design canvas (1334 × 750, see [Design]) and where it sits on screen
) {
    val cx get() = bx + bw / 2
    val cy get() = by + bh / 2

    companion object {
        /** The mock-up's layout, fitted to a [w] × [h] screen. */
        fun of(w: Float, h: Float, flipOnSide: Boolean = false): CaseGeom {
            val portrait = h > w
            val u = Design.fit(w, h)
            val dw = (if (portrait) Design.SHORT else Design.LONG) * u
            val dh = (if (portrait) Design.LONG else Design.SHORT) * u
            val ox = (w - dw) / 2; val oy = (h - dh) / 2
            return if (portrait) CaseGeom(560 * u, 872 * u, 136 * u, ox + 95 * u, oy + 150 * u, 0f, 0f, true, true, u, dw, dh, ox, oy)
            else if (flipOnSide) CaseGeom(404 * u, 630 * u, 98 * u, ox + 465 * u, oy + 56 * u, 0f, 0f, true, false, u, dw, dh, ox, oy)
            else CaseGeom(404 * u, 630 * u, 98 * u, ox + 96 * u, oy + 56 * u, ox + 560 * u, 700 * u, false, false, u, dw, dh, ox, oy)
        }
    }
}

/** How the case is right now: its pose, the lid, the tape in the lid's pocket and the track list's scroll. */
data class CaseState(
    val pose: Pose,
    val lidDeg: Float = 0f,
    val slide: Float = 0f,
    val tapeInLid: Boolean = true,
    val listScroll: Float = 0f,
)

/** Sizes of the track rows (the mock-up's big rows). */
data class RowStyle(val rowH: Float, val textPx: Float, val headPx: Float)

const val POCKET_Z = .42f

/**
 * Draws the clear cassette case in perspective: the front insert, the printed back insert with the track list, the
 * spine, the clear edge, and when the lid swings open, its inside, the tray with its spindles and the tape in the
 * lid's clear pocket. Every face is a flat picture projected onto the screen, painted back to front; the tape also
 * gets its edges (see [TapeEdges]), so it has some thickness.
 */
class CaseRenderer(
    private val album: Album,
    art0: Bitmap?,
    private val pal: LabelPalette,
    private val spine: Triple<Int, Int, Int>,     // spine background, accent, text (the rack's colours)
    val g: CaseGeom,
    private val now: Int,                          // the track playing from this album, or -1
    tape0: CassetteRenderer?,                        // may follow (see [tape]), so it can be built alongside the faces
    scan0: Bitmap? = null,                            // a real cassette front (J-card) scan, shown instead of the made-up insert
    private val lettering: ArtistLettering? = null,   // the band's logo or genre lettering
) {
    // the faces are painted once into pictures (below), which needs ordinary bitmaps, not GPU-only ones
    private val art: Bitmap? = art0?.let { soft(it) }
    private val scan: Bitmap? = scan0?.let { soft(it) }

    /** The tape in the lid. Set it before [warmTape]; to change it later use [retape]. */
    var tape: CassetteRenderer? = tape0
    private val u = g.u
    val cam = Camera(2400 * u, g.ox + g.dw / 2, g.oy + g.dh / 2)
    val tl = g.bh - 44 * u
    val ts = tl * Tape.H / Tape.W
    /** How thick the tape is, as it lies in the lid. */
    private val tapeThick = TapeEdges.THICK * tl / Tape.W
    // the pocket: from the hinge to a third of the way up the tape, with a tab above and below running a little further
    private val pocketWall = g.bw / 2 - ts / 2 + ts * .36f
    private val pocketW = pocketWall - 4 * u + ts * .2f
    private val pocketH = tl + 24 * u
    val rows: RowStyle = if (g.flip) (if (g.portrait) RowStyle(104 * u, 36 * u, 46 * u) else RowStyle(84 * u, 27 * u, 34 * u)) else RowStyle(92 * u, 32 * u, 42 * u)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    /** The faces share one set of pens ([paint], [text]), so two can't be painted at once. */
    private val paintLock = Any()
    /** A clean text pen: reset() alone leaves the last alignment behind, which pushed the spine's lines half off it. */
    private fun pen() { text.reset(); text.isAntiAlias = true; text.textAlign = Paint.Align.LEFT; text.letterSpacing = 0f; text.alpha = 255 }
    private val mx = Matrix()
    // the back insert's background: the cover blurred smooth (a 24-pixel thumbnail stretched over it came out in blocks)
    private val blur: Bitmap? = art?.let { Blur.soft(it) }

    // the back insert's rows, laid out once
    private val backInset = RectF(13 * u, 11 * u, 11 * u, 11 * u)     // left, top, right, bottom (hinge on the right seen from behind)
    private val listTop: Float
    private val listBottom: Float
    private val rowTops = ArrayList<Float>()
    private val rowLayouts = ArrayList<Any>()       // StaticLayout for a track, or a String for a SIDE header
    val listHeight: Float
    private val headLayout: StaticLayout

    init {
        val innerW = g.bw - backInset.left - backInset.right - 28 * u
        text.typeface = Fonts.cond(700); text.textSize = rows.headPx
        headLayout = StaticLayout.Builder.obtain(album.title, 0, album.title.length, TextPaint(text), (innerW - 90 * u).toInt().coerceAtLeast(10))
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.05f).setIncludePad(false).build()
        listTop = backInset.top + 16 * u + headLayout.height + 24 * u
        listBottom = g.bh - backInset.bottom - 44 * u
        val multi = album.tracks.any { it.disc > 1 }
        var y = 0f; var lastDisc = 0
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.cond(600); textSize = rows.textPx }
        val titleW = (innerW - rows.textPx * 1.5f - 32 * u - rows.textPx * 2.4f).toInt().coerceAtLeast(10)
        album.tracks.forEachIndexed { i, t ->
            if (multi && t.disc != lastDisc) {
                lastDisc = t.disc
                rowTops += y; rowLayouts += "SIDE ${'A' + (t.disc - 1).coerceIn(0, 25)}"; y += 46 * u
            }
            val l = StaticLayout.Builder.obtain(t.title, 0, t.title.length, tp, titleW).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 1.12f).setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            rowTops += y; rowLayouts += Pair(i, l)
            y += maxOf(rows.rowH, l.height + 16 * u)
        }
        listHeight = y
    }

    val maxScroll get() = (listHeight - (listBottom - listTop)).coerceAtLeast(0f)

    private fun soft(b: Bitmap) = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    // ---------- the parts, as matrices ----------
    fun box(s: CaseState): M4 = M4.translate(g.cx, g.cy) * s.pose.matrix()
    private fun lid(s: CaseState): M4 =
        M4.translate(-g.bw / 2, 0f) * M4.translate(0f, 0f, g.bt / 2) * M4.rotY(s.lidDeg) * M4.translate(g.bw / 2, 0f)
    fun frontM(s: CaseState) = box(s) * lid(s)
    fun backM(s: CaseState) = box(s) * M4.rotY(180f) * M4.translate(0f, 0f, g.bt / 2)
    /** The tape in the lid's pocket: a [tl] × [ts] face (the tape lying on its side, its front towards the lid's inside). */
    fun tapeM(s: CaseState) = frontM(s) * M4.translate(s.slide, 0f, -g.bt * POCKET_Z - tapeThick / 2) * M4.rotZ(90f) * M4.rotY(180f)
    /** The pocket, just in front of the tape. */
    private fun pocketM(s: CaseState) =
        frontM(s) * M4.translate(-g.bw / 2 + pocketW / 2, 0f, -g.bt * POCKET_Z - tapeThick / 2 - 4 * u) * M4.rotY(180f)

    private class Face(val key: String, val m: M4, val w: Float, val h: Float, val draw: (Canvas, Float, Float) -> Unit)

    /*
     * Each face is painted once into a picture (a "sprite") and every frame only places those pictures in 3D, which
     * the GPU does cheaply. Painting text, gradients and art straight through a perspective every frame was what made
     * the case stutter on the player. The back's picture is repainted only when its track list scrolls.
     */
    private val sprites = HashMap<String, Bitmap>()
    private var backKey = ""
    private var shadow: Bitmap? = null
    private var flying: Bitmap? = null
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pts = FloatArray(8)

    @Volatile private var released = false

    private fun picture(key: String, w: Float, h: Float, draw: (Canvas, Float, Float) -> Unit): Bitmap {
        val bw = (w * SPRITE_K).toInt() + 2 * PAD; val bh = (h * SPRITE_K).toInt() + 2 * PAD
        val bmp = Bitmap.createBitmap(bw.coerceAtLeast(1), bh.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // a transparent pixel border, so the picture's edges come out smooth when it's turned
        c.translate(PAD.toFloat(), PAD.toFloat()); c.scale(SPRITE_K, SPRITE_K)
        // the tape draws with its own renderer's pens, so it needn't wait its turn for ours
        app.cassettemate.ui.traced("CM paint $key") { if (key == "tape") draw(c, w, h) else synchronized(paintLock) { draw(c, w, h) } }
        return bmp
    }

    private fun sprite(key: String, w: Float, h: Float, draw: (Canvas, Float, Float) -> Unit): Bitmap {
        synchronized(sprites) { sprites[key]?.let { return it } }
        // painted outside the lock, so a frame never waits while another thread paints a different face
        // (if two threads paint the same one, the second keeps the first's)
        val bmp = picture(key, w, h, draw)
        synchronized(sprites) {
            sprites[key]?.let { bmp.recycle(); return it }
            sprites[key] = bmp
        }
        return bmp
    }

    /** Hands every painted picture to the GPU now, so the first frames that show them don't have to upload them. */
    fun prepare() {
        synchronized(sprites) { sprites.values.forEach { it.prepareToDraw() }; shadow?.prepareToDraw(); flying?.prepareToDraw() }
    }

    /** The tape's two pictures (in the lid and in flight). Off the main thread, once [tape] is set. */
    fun warmTape(deckScale: Float) {
        val t = tape
        if (released || t == null) return
        sprite("tape", tl, ts) { cv, w, h -> drawTape(cv, w, h, t) }
        flyingTape(deckScale)
    }

    /**
     * Swaps in a tape with another track on its label. Both its pictures are painted first and then handed over, so
     * no frame has to wait for them. Off the main thread. The old tape is the caller's to release afterwards.
     */
    fun retape(t: CassetteRenderer, deckScale: Float) {
        val face = picture("tape", tl, ts) { cv, w, h -> drawTape(cv, w, h, t) }
        val air = flight(t, deckScale)
        face.prepareToDraw(); air.prepareToDraw()
        // the old pictures may be on their way to the screen: left for the collector rather than recycled
        synchronized(sprites) { tape = t; sprites["tape"] = face; flying = air }
    }

    /** Paint the case's faces ahead of time (off the main thread), so the first frames don't have to. */
    fun warm() {
        if (released) return
        sprite("front", g.bw, g.bh) { cv, w, h -> front(cv, w, h) }
        sprite("side", g.bt, g.bh) { cv, w, h -> side(cv, w, h) }
        sprite("rside", g.bt, g.bh) { cv, w, h -> rside(cv, w, h) }
        shadowSprite()
        backSprite(0f)
        sprite("lid", g.bw, g.bh) { cv, w, h -> lidInner(cv, w, h) }
        sprite("tray", g.bw, g.bh) { cv, w, h -> tray(cv, w, h) }
        sprite("pocket", pocketW, pocketH) { cv, w, h -> pocket(cv, w, h) }
    }

    private fun backSprite(scroll: Float): Bitmap {
        val key = "back@" + scroll.toInt()
        synchronized(sprites) { if (key != backKey) { sprites.remove(backKey)?.recycle(); backKey = key } }
        return sprite(key, g.bw, g.bh) { cv, w, h -> back(cv, w, h, scroll.toInt().toFloat()) }
    }

    /** The case's soft shadow, blurred once (at half size: it's all blur anyway). */
    private fun shadowSprite(): Bitmap = synchronized(sprites) {
        shadow ?: run {
            val k = .5f; val pad = 80 * u
            val bmp = Bitmap.createBitmap(((g.bw + 2 * pad) * k).toInt(), ((g.bh + 2 * pad) * k).toInt(), Bitmap.Config.ALPHA_8)
            val c = Canvas(bmp); c.scale(k, k)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt(); maskFilter = BlurMaskFilter(40 * u, BlurMaskFilter.Blur.NORMAL) }
            c.drawRect(pad, pad, pad + g.bw, pad + g.bh, p)
            shadow = bmp
            bmp
        }
    }

    /** The tape as one picture at [scale] pixels per mm, for its flight into the deck. */
    fun flyingTape(scale: Float): Bitmap = synchronized(sprites) {
        flying?.takeIf { it.width == (Tape.W * scale).toInt() + 2 * PAD } ?: run {
            val t = tape
            if (released || t == null) return Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8)   // nothing to paint with
            flying?.recycle()
            flight(t, scale).also { flying = it }
        }
    }

    private fun flight(t: CassetteRenderer, scale: Float): Bitmap {
        val bmp = Bitmap.createBitmap((Tape.W * scale).toInt() + 2 * PAD, (Tape.H * scale).toInt() + 2 * PAD, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.translate(PAD.toFloat(), PAD.toFloat()); c.scale(scale, scale)
        app.cassettemate.ui.traced("CM paint flying tape") { t.draw(c, 0L, 1L, 0L, p = 0f) }
        return bmp
    }

    /** Draws [bmp] (a sprite of a [w] × [h] face, at [k] pixels per unit with a [pad] border) onto the screen corners [q]. */
    private fun place(c: Canvas, bmp: Bitmap, q: FloatArray, w: Float, h: Float, k: Float, pad: Float, alpha: Int) {
        pts[0] = pad; pts[1] = pad; pts[2] = pad + w * k; pts[3] = pad; pts[4] = pad + w * k; pts[5] = pad + h * k; pts[6] = pad; pts[7] = pad + h * k
        mx.setPolyToPoly(pts, 0, q, 0, 4)
        spritePaint.alpha = alpha
        c.drawBitmap(bmp, mx, spritePaint)
    }

    /**
     * The tape in the air, [way] (0..1) of its way into the deck, put in the world by [m]: its soft shadow, its edges,
     * then its face, whose picture is [scale] pixels per mm. The shadow is gone by the time it lands.
     */
    fun drawFlyingTape(c: Canvas, m: M4, scale: Float, way: Float) {
        val long = Tape.W * scale; val short = Tape.H * scale
        val q = cam.quad(m, long, short) ?: return
        val face = flyingTape(scale)
        val shade = minOf(way / .15f, (1f - way) / .25f, 1f)
        if (shade > 0f) {
            // the case's shadow, turned a quarter so its long side runs along the tape's
            val d = 22 * u
            val sq = floatArrayOf(q[6], q[7] + d, q[0], q[1] + d, q[2], q[3] + d, q[4], q[5] + d)
            place(c, shadowSprite(), sq, g.bw, g.bh, .5f, 80 * u * .5f, (140 * shade).toInt())
        }
        tape?.edges?.draw(c, cam, m, scale)
        place(c, face, q, long, short, 1f, PAD.toFloat(), 255)
    }

    fun draw(c: Canvas, s: CaseState, alpha: Float = 1f) {
        val b = box(s)
        val faces = listOf(
            Face("front", frontM(s), g.bw, g.bh) { cv, w, h -> front(cv, w, h) },
            Face("lid", frontM(s) * M4.rotY(180f), g.bw, g.bh) { cv, w, h -> lidInner(cv, w, h) },
            Face("back", backM(s), g.bw, g.bh) { _, _, _ -> },
            Face("side", b * M4.rotY(-90f) * M4.translate(0f, 0f, g.bw / 2), g.bt, g.bh) { cv, w, h -> side(cv, w, h) },
            Face("rside", b * M4.rotY(90f) * M4.translate(0f, 0f, g.bw / 2), g.bt, g.bh) { cv, w, h -> rside(cv, w, h) },
            Face("tray", b * M4.translate(0f, 0f, -g.bt / 2 + 4 * u), g.bw, g.bh) { cv, w, h -> tray(cv, w, h) },
            // the pocket and the tape in it, sorted among the faces as one thing, from where the tape's middle is
            Face("pocket", frontM(s) * M4.translate(s.slide, 0f, -g.bt * POCKET_Z) * M4.rotY(180f), pocketW, pocketH) { cv, w, h -> pocket(cv, w, h) },
        )

        // the case's soft shadow on whatever's behind it
        val big = cam.quad(frontM(s), g.bw, g.bh)?.takeIf { facesYou(it) } ?: cam.quad(backM(s), g.bw, g.bh)
        if (big != null) {
            val q = FloatArray(8) { i -> big[i] + if (i % 2 == 1) 30 * u else 0f }
            place(c, shadowSprite(), q, g.bw, g.bh, .5f, 80 * u * .5f, (150 * alpha).toInt())
        }

        val visible = faces.mapNotNull { f -> cam.quad(f.m, f.w, f.h)?.takeIf { facesYou(it) }?.let { q -> f to q } }
            .sortedBy { (f, _) -> f.m.apply(0f, 0f).z }
        val layer = if (alpha < 1f) c.saveLayerAlpha(null, (255 * alpha).toInt()) else -1
        for ((f, q) in visible) {
            if (f.key == "pocket") { drawPocketed(c, s); continue }
            val bmp = if (f.key == "back") backSprite(s.listScroll) else sprite(f.key, f.w, f.h, f.draw)
            place(c, bmp, q, f.w, f.h, SPRITE_K, PAD.toFloat(), 255)
        }
        if (layer >= 0) c.restoreToCount(layer)
    }

    /** The tape (if it's still in the lid) with its edges, and the pocket over the end of it. */
    private fun drawPocketed(c: Canvas, s: CaseState) {
        if (s.tapeInLid) {
            val m = tapeM(s)
            cam.quad(m, tl, ts)?.takeIf { facesYou(it) }?.let { q ->
                tape?.edges?.draw(c, cam, m, tl / Tape.W)
                place(c, sprite("tape", tl, ts) { cv, w, h -> tape?.let { drawTape(cv, w, h, it) } }, q, tl, ts, SPRITE_K, PAD.toFloat(), 255)
            }
        }
        cam.quad(pocketM(s), pocketW, pocketH)?.takeIf { facesYou(it) }?.let { q ->
            place(c, sprite("pocket", pocketW, pocketH) { cv, w, h -> pocket(cv, w, h) }, q, pocketW, pocketH, SPRITE_K, PAD.toFloat(), 255)
        }
    }

    // ---------- the faces ----------
    private fun plastic(c: Canvas, w: Float, h: Float, mirror: Boolean) {
        val r = 6 * u
        paint.reset(); paint.isAntiAlias = true
        paint.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0x24FFFFFF, 0x05FFFFFF, 0x14FFFFFF), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, h, r, r, paint)
        paint.shader = null
    }

    private fun gloss(c: Canvas, w: Float, h: Float, mirror: Boolean) {
        val r = 6 * u
        paint.reset(); paint.isAntiAlias = true
        val (x0, x1) = if (mirror) w to 0f else 0f to w
        paint.shader = LinearGradient(x0, 0f, x1, h * .55f, intArrayOf(0x38FFFFFF, 0x0FFFFFFF, 0, 0, 0x12FFFFFF, 0), floatArrayOf(0f, .18f, .3f, .7f, .85f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, h, r, r, paint)
        paint.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0x2EFFFFFF, 0, 0, 0x24FFFFFF), floatArrayOf(0f, .03f, .97f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, h, r, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = 0x1AD2E1EB; paint.strokeWidth = 9 * u
        c.drawRoundRect(4.5f * u, 4.5f * u, w - 4.5f * u, h - 4.5f * u, r, r, paint)
        paint.color = 0x59E6F0F5; paint.strokeWidth = 2 * u
        c.drawRoundRect(u, u, w - u, h - u, r, r, paint)
        paint.style = Paint.Style.FILL
    }

    private fun nubs(c: Canvas, w: Float, h: Float, right: Boolean) {
        paint.reset(); paint.isAntiAlias = true; paint.color = 0x59DCE6EB
        val x = if (right) w - 8 * u else -2 * u
        c.drawRoundRect(x, 40 * u, x + 10 * u, 66 * u, 3 * u, 3 * u, paint)
        c.drawRoundRect(x, h - 66 * u, x + 10 * u, h - 40 * u, 3 * u, 3 * u, paint)
    }

    /**
     * The band's name at ([x], [baseline]): their logo tinted [color] if there is one (as tall as the text would be,
     * narrowed to [maxW]), else the name in their lettering, shrunk from [size] to fit (not below [minSize]).
     */
    private fun letter(c: Canvas, x: Float, baseline: Float, maxW: Float, size: Float, minSize: Float, color: Int, align: Paint.Align) {
        val logo = lettering?.logo?.takeIf { !it.isRecycled }
        if (logo != null) {
            var lh = size * 1.15f
            var lw = lh * logo.width / logo.height
            if (lw > maxW) { lw = maxW; lh = lw * logo.height / logo.width }
            val left = when (align) { Paint.Align.CENTER -> x - lw / 2; Paint.Align.RIGHT -> x - lw; else -> x }
            val top = baseline - size * .36f - lh / 2
            paint.reset(); paint.isAntiAlias = true; paint.isFilterBitmap = true
            paint.colorFilter = android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
            c.drawBitmap(logo, null, RectF(left, top, left + lw, top + lh), paint)
            paint.colorFilter = null
            return
        }
        pen()
        text.typeface = lettering?.takeIf { it.face != Letterface.BARLOW }?.typeface ?: Fonts.cond(800)
        text.color = color; text.textAlign = align; text.textSize = size
        while (text.measureText(album.artist) > maxW && text.textSize > minSize) text.textSize -= u
        c.drawText(album.artist, x, baseline, text)
    }

    /** The front: the insert (the art uncropped, then the artist and album on a colour-matched card) behind clear plastic. */
    private fun front(c: Canvas, w: Float, h: Float) {
        plastic(c, w, h, false)
        val card = RectF(11 * u, 11 * u, w - 13 * u, h - 11 * u)
        scan?.takeIf { !it.isRecycled }?.let { sc ->
            // the real insert: filled edge to edge (scans differ a little in shape, so a sliver may be trimmed)
            val k = max(card.width() / sc.width, card.height() / sc.height)
            val sw = card.width() / k; val sh = card.height() / k
            val src = Rect(((sc.width - sw) / 2).toInt(), ((sc.height - sh) / 2).toInt(), ((sc.width + sw) / 2).toInt(), ((sc.height + sh) / 2).toInt())
            paint.reset(); paint.isFilterBitmap = true
            c.drawBitmap(sc, src, card, paint)
            gloss(c, w, h, false)
            nubs(c, w, h, false)
            return
        }
        paint.reset(); paint.color = pal.labelBg.argb()
        c.drawRect(card, paint)
        val a = art
        var artBottom = card.top
        if (a != null) {
            val side = card.width()
            val sc = min(side / a.width, side / a.height)
            val dw = a.width * sc; val dh = a.height * sc
            val dst = RectF(card.left + (side - dw) / 2, card.top + (side - dh) / 2, card.left + (side + dw) / 2, card.top + (side + dh) / 2)
            paint.isFilterBitmap = true
            c.drawBitmap(a, null, dst, paint)
            artBottom = card.top + side
        }
        // the band: the artist large, the album small and spaced out
        val mid = (artBottom + card.bottom) / 2
        pen()
        val by = if (a == null) card.centerY() - w * .11f * .2f else mid - 4 * u
        letter(c, card.centerX(), by, card.width() - 32 * u, w * .11f, 12 * u, pal.acc.argb(), Paint.Align.CENTER)
        pen(); text.textAlign = Paint.Align.CENTER
        text.typeface = Fonts.cond(600); text.color = pal.fg.argb(); text.textSize = w * .055f; text.letterSpacing = .14f
        val alb = album.title.uppercase()
        while (text.measureText(alb) > card.width() - 32 * u && text.textSize > 10 * u) text.textSize -= u * .5f
        c.drawText(alb, card.centerX(), (if (a == null) card.centerY() + text.textSize * 1.6f else mid + text.textSize * 1.4f), text)
        text.letterSpacing = 0f
        gloss(c, w, h, false)
        nubs(c, w, h, false)
    }

    /** The back: the printed insert behind the clear base, with the track list. Seen from behind, the hinge is on the right. */
    private fun back(c: Canvas, w: Float, h: Float, scroll: Float) {
        plastic(c, w, h, true)
        val card = RectF(backInset.left, backInset.top, w - backInset.right, h - backInset.bottom)
        paint.reset(); paint.color = pal.labelBg.argb(); c.drawRect(card, paint)
        blur?.let {
            c.save(); c.clipRect(card)
            paint.isFilterBitmap = true; paint.alpha = 190
            val ext = 30 * u
            c.drawBitmap(it, null, RectF(card.left - ext, card.top - ext, card.right + ext, card.bottom + ext), paint)
            paint.alpha = 255; paint.color = 0x99000000.toInt(); c.drawRect(card, paint)
            c.restore()
        }
        // a thin rule round the edge
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = u
        paint.color = pal.acc.argb(.5f)
        c.drawRect(card.left + 7 * u, card.top + 7 * u, card.right - 7 * u, card.bottom - 7 * u, paint)
        paint.style = Paint.Style.FILL

        val fg = pal.fg.argb()
        val x0 = card.left + 14 * u + 10 * u; val x1 = card.right - 14 * u - 10 * u
        // the heading: album and year, underlined
        c.save(); c.translate(x0, card.top + 16 * u)
        headLayout.paint.color = fg
        headLayout.draw(c); c.restore()
        pen(); text.typeface = Fonts.cond(700); text.textSize = 24 * u; text.letterSpacing = .1f
        text.color = pal.fg.argb(.8f); text.textAlign = Paint.Align.RIGHT
        c.drawText(album.year?.toString() ?: "", x1, card.top + 16 * u + rows.headPx * .9f, text)
        paint.color = fg
        val ruleY = card.top + 16 * u + headLayout.height + 10 * u
        c.drawRect(x0 - 10 * u, ruleY, x1 + 10 * u, ruleY + 2 * u, paint)

        // the rows, scrolled, clipped to the list
        c.save(); c.clipRect(card.left, listTop, card.right, listBottom)
        val chipR = rows.textPx * .72f * .75f
        for (k in rowTops.indices) {
            val top = listTop + rowTops[k] - scroll
            if (top > listBottom) break
            val item = rowLayouts[k]
            if (item is String) {
                pen(); text.typeface = Fonts.cond(700); text.textSize = 18 * u; text.letterSpacing = .3f
                text.color = pal.fg.argb(.6f); c.drawText(item, x0, top + 32 * u, text); text.letterSpacing = 0f
                continue
            }
            @Suppress("UNCHECKED_CAST") val pr = item as Pair<Int, StaticLayout>
            val (i, l) = pr
            val rh = maxOf(rows.rowH, l.height + 16 * u)
            if (top + rh < listTop) continue
            val t = album.tracks[i]
            val cy = top + rh / 2
            // the number in a coloured chip
            paint.color = pal.acc.argb(); c.drawCircle(x0 + chipR, cy, chipR, paint)
            pen(); text.typeface = Fonts.cond(700); text.textSize = rows.textPx * .72f
            text.color = pal.labelBg.argb(); text.textAlign = Paint.Align.CENTER
            c.drawText((if (t.no > 0) t.no else i + 1).toString(), x0 + chipR, cy + text.textSize * .35f, text)
            // the title (wrapping), the playing one in the accent colour
            l.paint.color = if (i == now) pal.acc.argb() else fg
            c.save(); c.translate(x0 + chipR * 2 + 16 * u, cy - l.height / 2f); l.draw(c); c.restore()
            text.typeface = Fonts.cond(600); text.textSize = rows.textPx * .8f; text.color = pal.fg.argb(.6f); text.textAlign = Paint.Align.RIGHT
            c.drawText(mmss(t.durationMs), x1, cy + text.textSize * .35f, text)
            paint.color = 0x2E7F7F7F; c.drawRect(x0, top + rh - u, x1, top + rh, paint)
        }
        c.restore()

        // the foot: tracks and minutes
        pen(); text.typeface = Fonts.cond(700); text.textSize = 15 * u; text.letterSpacing = .2f
        text.color = pal.fg.argb(.7f)
        val mins = album.durationMs / 60000
        c.drawText("${album.tracks.size} TRACKS · $mins MIN", x0, card.bottom - 16 * u, text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText(if (album.discs > 1) "${album.discs} SIDES" else "SIDE A", x1, card.bottom - 16 * u, text)
        text.letterSpacing = 0f
        gloss(c, w, h, true)
        nubs(c, w, h, true)
    }

    /** The spine: the rack's spine, turned to run up the hinge edge. */
    private fun side(c: Canvas, w: Float, h: Float) {
        c.save()
        c.translate(0f, h); c.rotate(-90f)        // now h long, w tall, reading left to right
        val sw = h; val sh = w
        paint.reset(); paint.isAntiAlias = true; paint.color = spine.first
        c.drawRoundRect(0f, 0f, sw, sh, 4 * u, 4 * u, paint)
        art?.let { a ->
            val aw = sh * 1.15f
            val sc = maxOf(aw / a.width, sh / a.height)
            val src = Rect(((a.width - aw / sc) / 2).toInt().coerceAtLeast(0), ((a.height - sh / sc) / 2).toInt().coerceAtLeast(0), 0, 0)
            src.right = (src.left + aw / sc).toInt().coerceAtMost(a.width); src.bottom = (src.top + sh / sc).toInt().coerceAtMost(a.height)
            paint.isFilterBitmap = true
            c.drawBitmap(a, src, RectF(0f, 0f, aw, sh), paint)
        }
        val tx = sh * 1.15f + 16 * u
        val room = sw - tx - sh * .6f
        letter(c, tx, sh * .48f, room, sh * .33f, 8 * u, spine.second, Paint.Align.LEFT)
        pen()
        text.typeface = Fonts.cond(600); text.color = spine.third; text.textSize = sh * .19f; text.letterSpacing = .08f
        c.save(); c.clipRect(tx, 0f, tx + room, sh)
        c.drawText(album.title.uppercase(), tx, sh * .78f, text)
        c.restore()
        text.letterSpacing = 0f
        album.year?.let {
            text.textSize = sh * .15f; text.textAlign = Paint.Align.CENTER; text.alpha = 200
            c.save(); c.translate(sw - sh * .3f, sh / 2); c.rotate(-90f); c.drawText(it.toString(), 0f, text.textSize * .35f, text); c.restore()
        }
        // the clear plastic over it
        paint.reset(); paint.isAntiAlias = true
        paint.shader = LinearGradient(0f, 0f, 0f, sh, intArrayOf(0x47FFFFFF, 0x0DFFFFFF, 0, 0, 0x1AFFFFFF), floatArrayOf(0f, .22f, .45f, .78f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, sw, sh, 4 * u, 4 * u, paint)
        paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * u; paint.color = 0x38E1EBF0
        c.drawRoundRect(1.5f * u, 1.5f * u, sw - 1.5f * u, sh - 1.5f * u, 4 * u, 4 * u, paint)
        paint.style = Paint.Style.FILL
        c.restore()
    }

    /** The open edge: just clear plastic, with the tape's dark edge showing through the middle. */
    private fun rside(c: Canvas, w: Float, h: Float) {
        paint.reset(); paint.isAntiAlias = true
        paint.shader = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(0x47DCE8F0, 0x1FC8D4DC, 0x8C141416.toInt(), 0x8C141416.toInt(), 0x1FC8D4DC, 0x47DCE8F0),
            floatArrayOf(0f, .18f, .3f, .62f, .74f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, h, 4 * u, 4 * u, paint)
        paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = u; paint.color = 0x59E6F0F5
        c.drawRoundRect(0f, 0f, w, h, 4 * u, 4 * u, paint)
        paint.style = Paint.Style.FILL
    }

    /** The inside of the lid: the insert's plain back, seen through the plastic. */
    private fun lidInner(c: Canvas, w: Float, h: Float) {
        paint.reset(); paint.isAntiAlias = true; paint.color = pal.paper.argb()
        c.drawRoundRect(0f, 0f, w, h, 6 * u, 6 * u, paint)
        paint.shader = LinearGradient(0f, 0f, 0f, h, 0x38000000, 0x1A000000, Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, h, 6 * u, 6 * u, paint); paint.shader = null
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 9 * u; paint.color = 0x40D2E1EB
        c.drawRoundRect(4.5f * u, 4.5f * u, w - 4.5f * u, h - 4.5f * u, 6 * u, 6 * u, paint)
        paint.style = Paint.Style.FILL
    }

    /** The base inside: ribbed clear plastic and the two spindles the tape's hubs sit on. */
    private fun tray(c: Canvas, w: Float, h: Float) {
        paint.reset(); paint.isAntiAlias = true; paint.color = 0x29BECDD7
        c.drawRoundRect(0f, 0f, w, h, 6 * u, 6 * u, paint)
        paint.color = 0x0DFFFFFF
        var y = 0f; while (y < h) { c.drawRect(0f, y, w, y + 2 * u, paint); y += 9 * u }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * u; paint.color = 0x4DE6F0F5
        c.drawRoundRect(u, u, w - u, h - u, 6 * u, 6 * u, paint); paint.style = Paint.Style.FILL
        val hx = w / 2 + ts * 4.7f / 63.8f; val hy = tl * 21.25f / 100.4f
        for (sy in listOf(h / 2 - hy, h / 2 + hy)) {
            paint.shader = RadialGradient(hx, sy, 15 * u, intArrayOf(0x59FFFFFF, 0x26C8D4DC, 0x40000000, 0), floatArrayOf(0f, .6f, .62f, .7f), Shader.TileMode.CLAMP)
            c.drawCircle(hx, sy, 15 * u, paint); paint.shader = null
            paint.color = 0xB3FFFFFF.toInt(); c.drawRoundRect(hx - 2.5f * u, sy - 12 * u, hx + 2.5f * u, sy + 12 * u, 2 * u, 2 * u, paint)
        }
    }

    /**
     * The clear pocket in the lid that holds the head end of the tape: a ribbed wall with a thumb notch, and a tab
     * above and below. Seen from inside the lid the hinge is on the right, so it's drawn hinge-left and mirrored.
     */
    private fun pocket(c: Canvas, w: Float, h: Float) {
        c.save(); c.translate(w, 0f); c.scale(-1f, 1f)
        val x1 = pocketWall
        paint.reset(); paint.isAntiAlias = true
        // the hinge side runs off the picture, so it has no edge drawn
        fun tongue(left: Float, top: Float, right: Float, bottom: Float, r: Float) = Path().apply {
            addRoundRect(left, top, right, bottom, floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f), Path.Direction.CW)
        }
        val wall = tongue(-10 * u, u, x1, h - u, 12 * u)
        wall.op(Path().apply { addCircle(x1, h / 2, 39 * u, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        paint.shader = LinearGradient(0f, 0f, x1, 0f, intArrayOf(0x8C5F6E7A.toInt(), 0x6696A5B0, 0x99EBF2F8.toInt()), floatArrayOf(0f, .65f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(wall, paint)
        paint.shader = null; paint.color = 0x1FFFFFFF
        c.save(); c.clipPath(wall)
        var y = 0f; while (y < h) { c.drawRect(0f, y, x1, y + 2 * u, paint); y += 16 * u }
        c.restore()
        val tabs = listOf(4 * u, h - 24 * u).map { top -> tongue(x1 - 4 * u, top, x1 - 4 * u + ts * .2f, top + 20 * u, 8 * u) }
        for (tab in tabs) {
            paint.shader = LinearGradient(x1 - 4 * u, 0f, w, 0f, 0x8078878F.toInt(), 0x99F0F5FA.toInt(), Shader.TileMode.CLAMP)
            c.drawPath(tab, paint)
        }
        paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * u; paint.color = 0xE6FAFCFF.toInt()
        c.drawPath(wall, paint)
        for (tab in tabs) c.drawPath(tab, paint)
        paint.style = Paint.Style.FILL
        c.restore()
    }

    /** The tape itself, drawn by the player's own cassette renderer, squeezed into this face. */
    private fun drawTape(c: Canvas, w: Float, h: Float, t: CassetteRenderer) {
        c.save()
        c.scale(w / Tape.W, h / Tape.H)
        t.draw(c, 0L, 1L, 0L, p = 0f)
        c.restore()
    }

    // ---------- touches ----------
    /** Where a screen point lands on the back insert, in its own pixels; null if it's off it or the back isn't showing. */
    fun onBack(s: CaseState, x: Float, y: Float): Pair<Float, Float>? {
        val q = cam.quad(backM(s), g.bw, g.bh)?.takeIf { facesYou(it) } ?: return null
        val m = Matrix(); m.setPolyToPoly(floatArrayOf(0f, 0f, g.bw, 0f, g.bw, g.bh, 0f, g.bh), 0, q, 0, 4)
        val inv = Matrix(); if (!m.invert(inv)) return null
        val p = floatArrayOf(x, y); inv.mapPoints(p)
        return if (p[0] in 0f..g.bw && p[1] in 0f..g.bh) p[0] to p[1] else null
    }

    fun inList(py: Float) = py in listTop..listBottom

    /** The track under a point on the back insert ([py] in its pixels). */
    fun trackAt(py: Float, scroll: Float): Int? {
        if (!inList(py)) return null
        val y = py - listTop + scroll
        for (k in rowTops.indices.reversed()) {
            if (y >= rowTops[k]) return (rowLayouts[k] as? Pair<*, *>)?.first as? Int
        }
        return null
    }

    /** True when a screen point is on the case (either way round). */
    fun hits(s: CaseState, x: Float, y: Float): Boolean {
        val q = cam.quad(frontM(s), g.bw, g.bh)?.takeIf { facesYou(it) } ?: cam.quad(backM(s), g.bw, g.bh) ?: return false
        val p = Path().apply { moveTo(q[0], q[1]); for (i in 1..3) lineTo(q[i * 2], q[i * 2 + 1]); close() }
        val r = RectF(); p.computeBounds(r, true)
        val reg = android.graphics.Region(); reg.setPath(p, android.graphics.Region(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()))
        return reg.contains(x.toInt(), y.toInt())
    }

    /** True when the front (not the back) is towards you. */
    fun frontShowing(s: CaseState) = cam.quad(frontM(s), g.bw, g.bh)?.let { facesYou(it) } == true

    fun release() {
        released = true
        blur?.recycle()
        synchronized(sprites) { sprites.values.forEach { it.recycle() }; sprites.clear(); shadow?.recycle(); shadow = null; flying?.recycle(); flying = null }
    }

    companion object {
        private const val SPRITE_K = 1.25f   // sprite pixels per screen pixel: a little extra, so text stays crisp when the case is near
        private const val PAD = 2
        fun mmss(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }
    }
}
