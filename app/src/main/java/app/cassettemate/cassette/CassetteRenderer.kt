package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import app.cassettemate.cassette.Tape.H
import app.cassettemate.cassette.Tape.HUB_L
import app.cassettemate.cassette.Tape.HUB_R
import app.cassettemate.cassette.Tape.HUB_Y
import app.cassettemate.cassette.Tape.RF
import app.cassettemate.cassette.Tape.RH
import app.cassettemate.cassette.Tape.W
import kotlin.math.atan2
import kotlin.math.ceil

/** Everything that decides how one album's cassette looks. */
class CassetteLook(
    val shell: ShellPick,
    val pal: LabelPalette,
    val art: Bitmap?,
    val smartY: Float,
    val layout: LabelLayout,
    val text: LabelText,
) {
    companion object {
        /** Works out the shell and label colours from the art (or plain black and cream when there's no art). */
        fun from(art0: Bitmap?, text: LabelText, layout: LabelLayout): CassetteLook {
            val art = art0?.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
            val px = IntArray(ArtLook.N * ArtLook.N)
            if (art != null) sample(art).getPixels(px, 0, ArtLook.N, 0, 0, ArtLook.N, ArtLook.N)
            else px.fill(0xFF1A1A1C.toInt())
            val look = analyse(px)
            return CassetteLook(autoShell(look), derivePalette(look), art, smartY(look), layout, text)
        }

        /** Shrinks the art to 64 × 64 by halving, so every pixel counts (one big jump would skip most of them). */
        fun sample(art: Bitmap): Bitmap {
            var b = art
            while (b.width >= ArtLook.N * 4 && b.height >= ArtLook.N * 4) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
            return Bitmap.createScaledBitmap(b, ArtLook.N, ArtLook.N, true)
        }
    }
}

/**
 * Draws a cassette natively, ported from the approved mock-up. Everything that doesn't move (the back
 * moulding, and the front shell with its label, window and screws, holes cut right through) is baked
 * once into two bitmaps; each frame only draws the tape, the two packs, the turning hubs and any
 * scrolling text between them. Draw into a canvas already scaled to millimetres.
 */
class CassetteRenderer(private val look: CassetteLook, private val pxPerMm: Float, private val upright: Boolean = false) {
    private val st = look.shell.style
    private val opaque = st == ShellStyle.SOLID || st == ShellStyle.TWOTONE
    private val clear = st == ShellStyle.CLEAR
    private val shellCol = if (clear) hex("#eef4f7") else look.shell.shell.c()
    private val light = opaque && look.shell.shell.lum() > .35f
    private val detail = if (light) 0 else 255
    private fun det(a: Float) = rgba(detail, detail, detail, a)

    private val shellPath = rr(0f, 0f, W, H, 3.2f)
    private val labelPath = rr(Tape.LX, Tape.LY, Tape.LW, Tape.LH, 1.6f).apply {
        addPath(stadium(HUB_L, HUB_R, HUB_Y, 8f)); fillType = Path.FillType.EVEN_ODD
    }
    val marquees = mutableListOf<Marquee>()
    // (declared before the layers below, which use it while they're built)
    private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val back: Bitmap = layer { drawBack() }
    private val front: Bitmap = layer { drawFront() }
    private val dst = RectF(0f, 0f, W, H)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun layer(block: Canvas.() -> Unit): Bitmap {
        val b = Bitmap.createBitmap(ceil(W * pxPerMm).toInt(), ceil(H * pxPerMm).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(b).apply { scale(pxPerMm, pxPerMm); block() }
        return b
    }

    fun release() { back.recycle(); front.recycle(); hubBase.recycle(); hubTurn.recycle(); marquees.forEach { it.release() } }

    /** The openings along the bottom edge, where the player's head and rollers reach in. */
    private fun Canvas.cutBottomOpenings() {
        drawRect(44.4f, 58.2f, 56f, 64.2f, cut)
        drawRect(31.8f, 59.6f, 36.2f, 64.6f, cut)
        drawRect(64.2f, 59.6f, 68.6f, 64.6f, cut)
        drawCircle(26.4f, 60.6f, 1.25f, cut)
        drawCircle(74f, 60.6f, 1.25f, cut)
    }

    // ---------- the back half of the shell, and the moulding you see through clear plastic ----------
    private fun Canvas.drawBack() {
        clipPath(shellPath)
        drawRect(0f, 0f, W, H, fill(if (opaque) hex("#0b0b0d") else shellCol).alpha(if (opaque) 1f else if (clear) .07f else .3f))
        cutBottomOpenings()
        if (!opaque) {
            val line = stroke(white(if (clear) .3f else .26f), .22f)
            for ((x, y) in Tape.SCREWS) { drawCircle(x, y, 2.6f, line); drawCircle(x, y, 1.2f, line) }
            drawPath(rr(8f, 12.5f, 84.4f, 30f, 3f), line)
            val half = Paint(line).alpha(line.alpha / 255f * .5f)
            drawCircle(HUB_L, HUB_Y, RF + .6f, half); drawCircle(HUB_R, HUB_Y, RF + .6f, half)
            drawLine(14.5f, 49.6f, 85.9f, 49.6f, line); drawLine(10f, 54f, 90f, 54f, half)
            drawPath(rr(11f, 14f, 78.4f, 27f, 2f), fill(white(if (clear) .05f else .03f)))
        }
    }

    // ---------- the front half: shell, label, window and screws ----------
    private fun Canvas.drawFront() {
        val s0 = save()
        clipPath(shellPath)
        // the shell itself
        drawRect(0f, 0f, W, H, fill(shellCol).alpha(if (clear) .08f else if (st == ShellStyle.TINTED) .4f else 1f))
        look.shell.shell2?.takeIf { st == ShellStyle.TWOTONE }?.let {
            drawRect(0f, H * .5f, W, H, fill(it.c()))
            drawRect(0f, H * .5f - .15f, W, H * .5f + .15f, fill(black(.25f)))
        }
        if (opaque) {
            drawRect(0f, 0f, W, H, pattern(Tiles.grain, 4.5f, BlendMode.OVERLAY, if (light) .55f else .8f))
            drawRect(0f, 0f, W, H, fill(lin(0f, 0f, 0f, H, 0f to white(.12f), .4f to white(0f), 1f to black(.16f))))
        } else {
            drawRect(0f, 0f, W, H, fill(linBox(0f, 0f, W, H, 0f, 0f, .9f, 1f, 0f to white(.3f), .22f to white(.06f), .5f to white(0f), .85f to white(.04f), 1f to white(.14f))))
            drawPath(Path().apply { moveTo(6f, H); lineTo(30f, 0f); lineTo(38f, 0f); lineTo(14f, H); close() }, fill(white(if (clear) .07f else .05f)))
            drawPath(Path().apply { moveTo(60f, H); lineTo(84f, 0f); lineTo(86.5f, 0f); lineTo(62.5f, H); close() }, fill(white(.05f)))
        }
        // the label sits in a shallow recess
        val rx = Tape.LX - .7f; val ry = Tape.LY - .7f; val rw = Tape.LW + 1.4f; val rh = Tape.LH + 1.4f
        drawPath(rr(rx, ry, rw, rh, 2.1f), fill(black(if (opaque) .06f else .04f)))
        drawPath(rr(rx, ry, rw, rh, 2.1f), stroke(recess(rx, ry, rw, rh), .42f))
        // raised lower section and its head openings
        drawPath(Path().apply { moveTo(14.5f, 49.6f); lineTo(85.9f, 49.6f); lineTo(80.9f, H); lineTo(19.5f, H); close() }, fill(det(.05f)))
        drawLine(14.5f, 49.6f, 85.9f, 49.6f, stroke(white(if (light) .55f else .25f), .28f))
        drawLine(14.5f, 49.85f, 85.9f, 49.85f, stroke(black(.35f), .2f))
        stroke(black(.3f), .3f).let { drawLine(14.5f, 49.6f, 19.5f, H, it); drawLine(85.9f, 49.6f, 80.9f, H, it) }
        drawLine(14.8f, 49.8f, 19.8f, H, stroke(white(.2f), .15f))
        fill(hex("#0b0b0c")).alpha(.85f).let { drawPath(rr(22.6f, 53f, 2f, 2f, .3f), it); drawPath(rr(75.8f, 53f, 2f, 2f, .3f), it) }
        // moulded edges: light catches the top, shadow under the bottom
        drawPath(rr(.3f, .3f, W - .6f, H - .6f, 2.95f), stroke(linBox(0f, 0f, W, H, 0f, 0f, .3f, 1f, 0f to white(.55f), .5f to white(.08f), 1f to black(.45f)), .55f))
        drawPath(rr(1.7f, 1.7f, W - 3.4f, H - 3.4f, 2.2f), stroke(det(.14f), .18f))

        // real holes, right through: the hubs, the window and the bottom openings
        drawCircle(HUB_L, HUB_Y, 6.5f, cut); drawCircle(HUB_R, HUB_Y, 6.5f, cut)
        drawPath(rr(40f, 21.9f, 20.4f, 10.6f, .8f), cut)
        cutBottomOpenings()

        // depth inside the holes: the shell's thickness and the shadow it throws on the hubs and tape
        for ((x, w, h) in listOf(Triple(44.4f, 11.6f, 2f), Triple(31.8f, 4.4f, 1.6f), Triple(64.2f, 4.4f, 1.6f))) {
            val y = if (x == 44.4f) 58.2f else 59.6f
            drawRect(x, y, x + w, y + h, fill(lin(0f, y, 0f, y + h, 0f to black(.7f), .6f to black(.2f), 1f to black(0f))))
        }
        for (x in listOf(HUB_L, HUB_R)) {
            drawCircle(x, HUB_Y, 6.5f, fill(rad(x, HUB_Y, 6.5f, .72f to black(0f), .93f to black(.35f), 1f to black(.6f))))
            drawCircle(x, HUB_Y, 6.5f, stroke(recess(x - 6.5f, HUB_Y - 6.5f, 13f, 13f), .35f))
        }
        val win = rr(40f, 21.9f, 20.4f, 10.6f, .8f)
        drawPath(win, fill(linBox(40f, 21.9f, 20.4f, 10.6f, 0f, 0f, 1f, 1f, 0f to white(.34f), .4f to white(.05f), 1f to white(.14f))))
        drawPath(win, stroke(recess(40f, 21.9f, 20.4f, 10.6f), .35f))
        drawPath(Path().apply { moveTo(41.2f, 23.2f); lineTo(44.4f, 23.2f); lineTo(41.2f, 31.2f); close() }, fill(white(.12f)))
        drawLine(50.2f, 22.6f, 50.2f, 31.8f, stroke(white(.25f), .12f))

        // the label: a printed sticker with a soft shadow, a little sheen and a thin edge
        at(.12f, .22f) { drawPath(labelPath, fill(black(.55f)).blur(.35f)) }
        val s = save()
        clipPath(labelPath)
        LabelPainter(this, look.text, look.pal, look.art, look.smartY, pxPerMm, marquees).draw(look.layout)
        drawRect(Tape.LX, Tape.LY, Tape.LX + Tape.LW, Tape.LY + Tape.LH,
            fill(linBox(Tape.LX, Tape.LY, Tape.LW, Tape.LH, 0f, 0f, .5f, 1f, 0f to white(.14f), .35f to white(0f), 1f to black(.1f))))
        restoreToCount(s)
        drawPath(labelPath, stroke(black(.4f), .16f))
        drawPath(stadium(HUB_L, HUB_R, HUB_Y, 8.05f), stroke(white(.28f), .1f))
        Tape.SCREWS.forEachIndexed { i, (x, y) -> if (i == Tape.LIST_SCREW) listScrew(x, y) else screw(x, y) }
        restoreToCount(s0)
        drawPath(rr(.1f, .1f, W - .2f, H - .2f, 3.15f), stroke(black(.65f), .22f))
    }

    private fun recess(l: Float, t: Float, w: Float, h: Float) =
        linBox(l, t, w, h, 0f, 0f, .2f, 1f, 0f to black(.55f), .5f to black(.15f), 1f to white(.35f))

    private fun Canvas.sink(r: Float) = drawCircle(0f, 0f, r, fill(rad(0f, 0f, r, .6f to black(.5f), 1f to black(0f))))
    private fun screwHead(r: Float) = fill(radBox(0f, 0f, r, .35f, .3f, .5f, 0f to hex("#fafaf8"), .55f to hex("#b0b1ae"), 1f to hex("#5e5f5e")))

    private fun Canvas.screw(x: Float, y: Float) = at(x, y) {
        sink(2.15f)
        drawCircle(0f, 0f, 1.55f, screwHead(1.55f)); drawCircle(0f, 0f, 1.55f, stroke(black(.5f), .12f))
        stroke(hex("#2a2a2c"), .34f).round().let { drawLine(-.85f, 0f, .85f, 0f, it); drawLine(0f, -.85f, 0f, .85f, it) }
        stroke(white(.35f), .1f).let { drawLine(-.85f, .12f, .85f, .12f, it); drawLine(.12f, -.85f, .12f, .85f, it) }
    }

    /** The track-list screw: a red anodised washer, three lines cut in its head. The lines stay level when upright. */
    private fun Canvas.listScrew(x: Float, y: Float) = at(x, y) {
        sink(2.3f)
        drawCircle(0f, 0f, 2.02f, fill(radBox(0f, 0f, 2.02f, .35f, .3f, .5f, 0f to hex("#ff9a6a"), .55f to hex("#d4391a"), 1f to hex("#6e1606"))))
        drawCircle(0f, 0f, 2.02f, stroke(black(.55f), .1f))
        drawCircle(0f, 0f, 1.86f, stroke(white(.35f), .08f).apply { pathEffect = DashPathEffect(floatArrayOf(2.2f, 9.5f), 0f) })
        drawCircle(0f, 0f, 1.42f, screwHead(1.42f)); drawCircle(0f, 0f, 1.42f, stroke(black(.55f), .11f))
        at(0f, 0f, if (upright) -90f else 0f) {
            stroke(hex("#2a2a2c"), .22f).round().let { p -> for (yy in listOf(-.48f, 0f, .48f)) drawLine(-.72f, yy, .72f, yy, p) }
            stroke(white(.4f), .06f).let { p -> for (yy in listOf(-.37f, .11f, .59f)) drawLine(-.72f, yy, .72f, yy, p) }
        }
    }

    // ---------- the parts that move ----------
    private val tapeDark = stroke(hex("#6e4c33"), .45f)
    private val tapeShine = stroke(rgba(255, 230, 200, .18f), .12f)
    private val tape = Path()
    private val packFill = fill(rad(0f, 0f, 1f, 0f to hex("#1a110c"), .55f to hex("#2a1c15"), .56f to hex("#2e1f17"), .8f to hex("#2b1d15"),
        .81f to hex("#33241b"), .95f to hex("#45322a"), 1f to hex("#8a6e5a")))
    private val packSheen = fill(lin(-1f, -1f, 1f, 1f, .15f to rgba(255, 240, 220, .16f), .45f to rgba(255, 240, 220, 0f), .85f to black(.25f)))

    private val hubCol = hex("#efeee8")
    private val hubFill = fill(hubCol)
    private val hubBody = fill(radBox(0f, 0f, RH, .4f, .35f, .7f, 0f to white(.35f), .6f to black(0f), 1f to black(.28f)))
    private val hubRing1 = stroke(black(.2f), .3f)
    private val hubRing2 = stroke(white(.6f), .25f)
    private val hubRing3 = stroke(black(.18f), .5f)
    private val bore = fill(rad(0f, 0f, 4.7f, 0f to hex("#2c2c30"), .8f to hex("#121214"), 1f to hex("#070708")))
    private val boreShade = fill(rad(0f, 0f, 4.7f, .6f to black(0f), 1f to black(.45f)))
    private val spokeWin = Path().apply { moveTo(-1.6f, -9.6f); lineTo(1.6f, -9.6f); lineTo(1.1f, -6.6f); lineTo(-1.1f, -6.6f); close() }
    private val spokeFill = fill(black(.5f)); private val spokeEdge = stroke(white(.25f), .12f)
    private val tooth = Path().apply { moveTo(-.7f, -4.75f); lineTo(.7f, -4.75f); lineTo(.42f, -3f); lineTo(-.42f, -3f); close() }
    private val toothLit = Path().apply { moveTo(-.7f, -4.75f); lineTo(0f, -4.75f); lineTo(0f, -3f); lineTo(-.42f, -3f); close() }
    private val toothLitPaint = fill(white(.45f)); private val toothEdge = stroke(black(.35f), .14f)
    private val marker = fill(black(.4f))

    // the pack's shading is made once for a radius of 1, and the canvas is scaled to the pack (cheaper than a new gradient every frame)
    private fun Canvas.pack(cx: Float, r: Float) = at(cx, HUB_Y) {
        scale(r, r)
        drawCircle(0f, 0f, 1f, packFill); drawCircle(0f, 0f, 1f, packSheen)
    }

    /** Draws a hub part centred on 0,0 into its own small bitmap, so each frame only turns a picture. */
    private fun sprite(block: Canvas.() -> Unit): Bitmap {
        val n = ceil(2 * RH * pxPerMm).toInt() + 2
        return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { translate(n / 2f, n / 2f); scale(pxPerMm, pxPerMm); block() }
        }
    }
    private val hubR = (ceil(2 * RH * pxPerMm).toInt() + 2) / 2f / pxPerMm
    private val hubDst = RectF(-hubR, -hubR, hubR, hubR)
    private val hubBase = sprite {
        drawCircle(0f, 0f, RH, hubFill); drawCircle(0f, 0f, RH, hubBody)
        drawCircle(0f, 0f, 10.55f, hubRing1); drawCircle(0f, 0f, 5.5f, hubRing2); drawCircle(0f, 0f, 5.05f, hubRing3)
        drawCircle(0f, 0f, 4.7f, bore)
    }
    private val hubTurn = sprite {
        for (k in 0 until 3) at(0f, 0f, k * 120f + 30f) { drawPath(spokeWin, spokeFill); drawPath(spokeWin, spokeEdge) }
        for (k in 0 until 6) at(0f, 0f, k * 60f) {
            drawPath(tooth, hubFill); drawPath(toothLit, toothLitPaint); drawLine(.7f, -4.75f, .42f, -3f, toothEdge)
        }
        drawRect(-.6f, -RH, .6f, -RH + 2.1f, marker)
    }
    private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun Canvas.hub(cx: Float, angleRad: Float) = at(cx, HUB_Y) {
        drawBitmap(hubBase, null, hubDst, spritePaint)
        // anticlockwise, as both reels turn when side A plays
        at(0f, 0f, (-Math.toDegrees(angleRad.toDouble()) % 360).toFloat()) { drawBitmap(hubTurn, null, hubDst, spritePaint) }
        drawCircle(0f, 0f, 4.7f, boreShade)
    }

    private val rollerFill = fill(hex("#f2f1ec")); private val rollerEdge = stroke(black(.35f), .15f)
    private val rollerHi = fill(white(.7f)); private val rollerPin = fill(hex("#8d8d89"))
    private val pad1 = fill(hex("#8a7a5a")); private val pad2 = fill(hex("#c9b98f"))
    private val spring = stroke(hex("#bbbbbb"), .18f)
    private val springPath = Path().apply { moveTo(48.2f, 56.2f); rLineTo(1f, -1f); rLineTo(1f, 1f); rLineTo(1f, -1f); rLineTo(1f, 1f) }

    private fun tapePath(rl: Float, rr: Float) {
        val ry = Tape.ROLL_Y; val r0 = Tape.ROLL_R
        val (l1, l2) = Tape.tangent(Tape.Pt(HUB_L, HUB_Y), rl, Tape.Pt(Tape.ROLL_LX, ry), r0, true)
        val (r1, r2) = Tape.tangent(Tape.Pt(HUB_R, HUB_Y), rr, Tape.Pt(Tape.ROLL_RX, ry), r0, false)
        fun deg(p: Tape.Pt, cx: Float) = Math.toDegrees(atan2((p.y - ry).toDouble(), (p.x - cx).toDouble())).toFloat()
        tape.reset()
        tape.moveTo(l1.x, l1.y); tape.lineTo(l2.x, l2.y)
        // round the left roller to its bottom, anticlockwise
        val a0 = deg(l2, Tape.ROLL_LX)
        tape.arcTo(RectF(Tape.ROLL_LX - r0, ry - r0, Tape.ROLL_LX + r0, ry + r0), a0, -(((a0 - 90f) % 360f + 360f) % 360f))
        tape.lineTo(Tape.ROLL_RX, ry + r0)
        val a1 = deg(r2, Tape.ROLL_RX)
        tape.arcTo(RectF(Tape.ROLL_RX - r0, ry - r0, Tape.ROLL_RX + r0, ry + r0), 90f, -(((90f - a1) % 360f + 360f) % 360f))
        tape.lineTo(r1.x, r1.y)
    }

    /**
     * Draws the cassette at track position [posMs] of [durMs] ([p] overrides the progress, for winding).
     * [timeMs] drives the scrolling text.
     */
    /** The still back half on its own, to bake into the background (then pass withBack = false to [draw]). */
    fun drawBackLayer(c: Canvas) = c.drawBitmap(back, null, dst, bmpPaint)

    fun draw(c: Canvas, posMs: Long, durMs: Long, timeMs: Long, p: Float? = null, withBack: Boolean = true) {
        val prog = p ?: if (durMs > 0) (posMs.toFloat() / durMs).coerceIn(0f, 1f) else 0f
        val rl = Tape.rLeft(prog); val rr = Tape.rRight(prog)
        val (aL, aR) = Tape.reelAngles(posMs, durMs)
        if (withBack) c.drawBitmap(back, null, dst, bmpPaint)
        tapePath(rl, rr)
        c.drawPath(tape, tapeDark); c.drawPath(tape, tapeShine)
        c.pack(HUB_L, rl); c.pack(HUB_R, rr)
        c.hub(HUB_L, aL); c.hub(HUB_R, aR)
        for (x in listOf(Tape.ROLL_LX, Tape.ROLL_RX)) {
            c.drawCircle(x, Tape.ROLL_Y, Tape.ROLL_R, rollerFill); c.drawCircle(x, Tape.ROLL_Y, Tape.ROLL_R, rollerEdge)
            c.drawCircle(x - .4f, Tape.ROLL_Y - .4f, .6f, rollerHi); c.drawCircle(x, Tape.ROLL_Y, .42f, rollerPin)
        }
        c.drawRect(47.2f, 57.2f, 53.2f, 58.7f, pad1); c.drawRect(47.6f, 58.7f, 52.8f, 59.6f, pad2); c.drawPath(springPath, spring)
        c.drawBitmap(front, null, dst, bmpPaint)
        if (marquees.isNotEmpty()) {
            val s = c.save(); c.clipPath(labelPath)
            marquees.forEach { it.draw(c, timeMs) }
            c.restoreToCount(s)
        }
    }

    companion object {
        /** Where the track-list screw is, for hit testing (millimetres). */
        val listScrewAt get() = Tape.SCREWS[Tape.LIST_SCREW]
    }
}
