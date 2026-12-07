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
    private val v2 = Finish.v2
    internal val opaque = st == ShellStyle.SOLID || st == ShellStyle.TWOTONE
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
    /** The shell's thickness, for when the tape is seen at an angle (the case and the flight into the deck). */
    internal val edges by lazy { TapeEdges(look.shell) }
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
            drawLine(TRAP_TL, 49.6f, TRAP_TR, 49.6f, line); drawLine(10f, 54f, 90f, 54f, half)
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
        if (v2) mouldedMarks()
        if (opaque) {
            if (v2) drawRect(0f, 0f, W, H, pattern(Tiles.stipple, Tiles.stipple.width / pxPerMm, BlendMode.OVERLAY, if (light) .38f else .55f))
            else drawRect(0f, 0f, W, H, pattern(Tiles.grain, 4.5f, BlendMode.OVERLAY, if (light) .55f else .8f))
            drawRect(0f, 0f, W, H, fill(lin(0f, 0f, 0f, H, 0f to white(.12f), .4f to white(0f), 1f to black(.16f))))
            if (v2) {
                // one broad soft light from the top left, lifting the colour rather than washing it with white,
                // and only the far corners falling away from it
                val sh = look.shell.shell
                val lit = sh.copy(s = minOf(1f, sh.s + .1f), l = minOf(.9f, sh.l + .12f))
                drawRect(0f, 0f, W, H, fill(rad(W * .22f, -H * .2f, W * .9f, 0f to lit.c(.75f), .55f to lit.c(.2f), 1f to lit.c(0f))))
                drawRect(0f, 0f, W, H, fill(rad(W * .5f, H * .45f, W * .64f, .8f to black(0f), 1f to black(if (light) .08f else .12f))))
            }
        } else {
            drawRect(0f, 0f, W, H, fill(linBox(0f, 0f, W, H, 0f, 0f, .9f, 1f, 0f to white(.3f), .22f to white(.06f), .5f to white(0f), .85f to white(.04f), 1f to white(.14f))))
            drawPath(Path().apply { moveTo(6f, H); lineTo(30f, 0f); lineTo(38f, 0f); lineTo(14f, H); close() }, fill(white(if (clear) .07f else .05f)))
            drawPath(Path().apply { moveTo(60f, H); lineTo(84f, 0f); lineTo(86.5f, 0f); lineTo(62.5f, H); close() }, fill(white(.05f)))
            if (v2) {
                // thick plastic: the edge band glows where you look through more of it
                // (in the plastic's own colour, richer, so tinted shells keep their colour; clear is just white)
                val sh = look.shell.shell
                val glow = if (clear) white(.2f) else sh.copy(s = minOf(1f, sh.s + .1f), l = minOf(.85f, sh.l + .2f)).c(.4f)
                drawPath(rr(1f, 1f, W - 2f, H - 2f, 2.6f), stroke(glow, 1.3f).blur(.45f))
            }
        }
        // the label sits in a shallow recess
        val rx = Tape.LX - .7f; val ry = Tape.LY - .7f; val rw = Tape.LW + 1.4f; val rh = Tape.LH + 1.4f
        drawPath(rr(rx, ry, rw, rh, 2.1f), fill(black(if (opaque) .06f else .04f)))
        drawPath(rr(rx, ry, rw, rh, 2.1f), stroke(recess(rx, ry, rw, rh), .42f))
        // raised lower section and its head openings: narrow at the top, flaring out to the bottom edge, as on a real shell
        drawPath(Path().apply { moveTo(TRAP_TL, 49.6f); lineTo(TRAP_TR, 49.6f); lineTo(TRAP_BR, H); lineTo(TRAP_BL, H); close() }, fill(det(.05f)))
        drawLine(TRAP_TL, 49.6f, TRAP_TR, 49.6f, stroke(white(if (light) .55f else .25f), .28f))
        drawLine(TRAP_TL, 49.85f, TRAP_TR, 49.85f, stroke(black(.35f), .2f))
        // light from the top left: the left slope catches it, the right one is in shade
        drawLine(TRAP_TL + .2f, 49.8f, TRAP_BL + .2f, H, stroke(white(if (light) .45f else .22f), .18f))
        stroke(black(.35f), .3f).let { drawLine(TRAP_TL, 49.6f, TRAP_BL, H, it); drawLine(TRAP_TR, 49.6f, TRAP_BR, H, it) }
        drawLine(TRAP_TR - .2f, 49.8f, TRAP_BR - .2f, H, stroke(black(.25f), .2f))
        fill(hex("#0b0b0c")).alpha(.85f).let { drawPath(rr(22.6f, 53f, 2f, 2f, .3f), it); drawPath(rr(75.8f, 53f, 2f, 2f, .3f), it) }
        if (v2) for (x in listOf(22.6f, 75.8f)) {
            // the hole's walls: the top one in its own shade, the bottom lip catching the light
            drawLine(x + .15f, 53.2f, x + 1.85f, 53.2f, stroke(black(.7f), .32f))
            drawLine(x + .2f, 54.92f, x + 1.8f, 54.92f, stroke(white(if (light) .55f else .28f), .1f))
        }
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
        if (v2 && !opaque) {
            // the moulded rims round the hub holes and the window catch the light through see-through plastic
            val rim = stroke(white(if (clear) .3f else .2f), .45f).blur(.22f)
            drawCircle(HUB_L, HUB_Y, 7f, rim); drawCircle(HUB_R, HUB_Y, 7f, rim)
            drawPath(rr(39.5f, 21.4f, 21.4f, 11.6f, 1.1f), rim)
        }
        drawPath(Path().apply { moveTo(41.2f, 23.2f); lineTo(44.4f, 23.2f); lineTo(41.2f, 31.2f); close() }, fill(white(.12f)))
        drawLine(50.2f, 22.6f, 50.2f, 31.8f, stroke(white(.25f), .12f))
        if (v2) {
            // a window that's been handled: two hairline scuffs and the ghost of a thumb
            stroke(white(.13f), .045f).round().let { drawLine(42.6f, 30.9f, 46.8f, 29.4f, it); drawLine(55.4f, 23.4f, 58.9f, 22.9f, it) }
            drawCircle(56.4f, 29.6f, 2.1f, fill(white(.05f)).blur(.7f))
        }

        // the label: a printed sticker with a soft shadow, a little sheen and a thin edge
        at(.12f, .22f) { drawPath(labelPath, fill(black(.55f)).blur(.35f)) }
        val s = save()
        clipPath(labelPath)
        LabelPainter(this, look.text, look.pal, look.art, look.smartY, pxPerMm, marquees).draw(look.layout)
        if (v2) {
            // paper fibre under and through the print, fainter on glossy photo labels; the cut edge a hair darker
            val photo = look.layout.onArt && look.art != null
            drawRect(Tape.LX, Tape.LY, Tape.LX + Tape.LW, Tape.LY + Tape.LH,
                pattern(Tiles.paper, Tiles.paper.width / pxPerMm, BlendMode.MULTIPLY, if (photo) .5f else 1f))
            drawPath(labelPath, stroke(black(if (photo) .2f else .12f), .6f).blur(.4f))
        }
        drawRect(Tape.LX, Tape.LY, Tape.LX + Tape.LW, Tape.LY + Tape.LH,
            fill(linBox(Tape.LX, Tape.LY, Tape.LW, Tape.LH, 0f, 0f, .5f, 1f, 0f to white(.14f), .35f to white(0f), 1f to black(.1f))))
        restoreToCount(s)
        drawPath(labelPath, stroke(black(.4f), .16f))
        drawPath(stadium(HUB_L, HUB_R, HUB_Y, 8.05f), stroke(white(.28f), .1f))
        Tape.SCREWS.forEachIndexed { i, (x, y) ->
            when (i) { Tape.LIST_SCREW -> listScrew(x, y); Tape.LIB_SCREW -> libScrew(x, y); else -> screw(x, y, SCREW_TURNS[i]) }
        }
        restoreToCount(s0)
        // the shell's outline, broken where the bottom openings are: the head and rollers reach up through them, and
        // a line across would cut straight through those
        val s2 = save()
        clipOutRect(44.4f, 58.2f, 56f, 64.2f); clipOutRect(31.8f, 59.6f, 36.2f, 64.6f); clipOutRect(64.2f, 59.6f, 68.6f, 64.6f)
        drawPath(rr(.1f, .1f, W - .2f, H - .2f, 3.15f), stroke(black(.65f), .22f))
        restoreToCount(s2)
    }

    /**
     * Raised marks moulded into the shell: the side letter in the lower left and the tape's direction arrow in the
     * lower right. Solid plastic shows a raised face lit from the top left; see-through plastic only its edges.
     */
    private fun Canvas.mouldedMarks() {
        val letter = Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(700); textSize = 4.2f; textAlign = Paint.Align.CENTER }
        val arrow = Path().apply {
            moveTo(87.4f, 53.1f); lineTo(91f, 53.1f); lineTo(91f, 51.9f); lineTo(93.3f, 53.7f)
            lineTo(91f, 55.5f); lineTo(91f, 54.3f); lineTo(87.4f, 54.3f); close()
        }
        val side = look.text.side.toString().trim()
        fun Canvas.marks(p: Paint) {
            if (side.isNotEmpty()) drawText(side, 9.8f, 55.6f, Paint(letter).apply { color = p.color; style = p.style; strokeWidth = p.strokeWidth })
            drawPath(arrow, p)
        }
        if (opaque) {
            // the raised face sits a touch lighter than the shell round it; its edges are rounded, so a little soft
            val base = look.shell.shell2?.takeIf { st == ShellStyle.TWOTONE } ?: look.shell.shell
            val face = base.copy(l = minOf(.95f, base.l + .03f)).c()
            at(.13f, .15f) { marks(fill(black(if (light) .22f else .34f)).blur(.07f)) }
            at(-.11f, -.11f) { marks(fill(white(if (light) .7f else .45f)).blur(.06f)) }
            marks(fill(face))
        } else {
            at(-.06f, -.06f) { marks(stroke(white(if (clear) .35f else .28f), .1f)) }
            at(.07f, .08f) { marks(stroke(black(.28f), .1f)) }
        }
    }

    private fun recess(l: Float, t: Float, w: Float, h: Float) =
        linBox(l, t, w, h, 0f, 0f, .2f, 1f, 0f to black(.55f), .5f to black(.15f), 1f to white(.35f))

    /**
     * The counterbore a screw sits down in: a dark hole whose wall is in shade on the top left and lit on the bottom
     * right (light comes from the top left), with the moulding's lip catching the light the other way round.
     */
    private fun Canvas.bore(r: Float) {
        drawCircle(0f, 0f, r, fill(black(if (opaque) .5f else .38f)))
        drawCircle(0f, 0f, r, fill(lin(-r, -r, r, r, 0f to black(.55f), .55f to black(.15f), 1f to white(if (light) .22f else .12f))))
        drawCircle(0f, 0f, r, stroke(lin(-r, -r, r, r, 0f to black(.6f), .5f to black(.2f), 1f to white(if (light) .7f else .4f)), .26f))
    }

    /** The head's own shadow, thrown on the bottom of the bore below and to the right of it. */
    private fun Canvas.headShadow(r: Float) = drawCircle(.22f, .26f, r, fill(black(.55f)).blur(.18f))

    /** A domed pan head down in its hole: the bore's rim shades its top left edge. */
    private fun Canvas.panHead(r: Float) {
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .36f, .32f, .62f, 0f to hex("#e9eae6"), .45f to hex("#a3a4a0"), .85f to hex("#5d5e5c"), 1f to hex("#3a3b3a"))))
        drawCircle(0f, 0f, r, fill(lin(-r, -r, 0f, 0f, 0f to black(.4f), 1f to black(0f))))
        drawCircle(0f, 0f, r, stroke(black(.55f), .1f))
        drawCircle(0f, 0f, r - .14f, stroke(lin(-r, -r, r, r, 0f to white(0f), .55f to white(0f), 1f to white(.35f)), .08f))
    }

    /** A Phillips cross: four slots that taper to a cone in the middle, the far walls catching a little light. */
    private fun Canvas.phillips(arm: Float, w: Float) {
        val slot = Path().apply {
            moveTo(0f, -w / 2); lineTo(arm - w / 2, -w / 2); quadTo(arm, -w / 2, arm, 0f); quadTo(arm, w / 2, arm - w / 2, w / 2); lineTo(0f, w / 2); close()
        }
        val dark = fill(hex("#151516")); val lit = stroke(white(.38f), .05f)
        for (k in 0 until 4) at(0f, 0f, k * 90f) {
            drawPath(slot, dark)
            drawLine(w * .9f, w * .42f, arm - w * .4f, w * .42f, lit)
        }
        drawCircle(0f, 0f, w * .85f, fill(rad(0f, 0f, w * .85f, 0f to hex("#000000"), .7f to hex("#151516"), 1f to hex("#2a2a2b"))))
    }

    private fun Canvas.screw(x: Float, y: Float, turn: Float) = at(x, y) {
        bore(2.15f)
        headShadow(1.38f)
        panHead(1.38f)
        at(0f, 0f, turn) { phillips(.88f, .28f) }
    }

    /** The track-list screw: a red anodised washer, three lines cut in its head. The lines stay level when upright. */
    private fun Canvas.listScrew(x: Float, y: Float) = washerScrew(x, y, "#ff9a6a", "#d4391a", "#6e1606") {
        stroke(hex("#2a2a2c"), .22f).round().let { p -> for (yy in listOf(-.48f, 0f, .48f)) drawLine(-.72f, yy, .72f, yy, p) }
        stroke(white(.4f), .06f).let { p -> for (yy in listOf(-.37f, .11f, .59f)) drawLine(-.72f, yy, .72f, yy, p) }
    }

    /**
     * The library screw: a green anodised washer, with three tape spines of different heights standing on a shelf
     * cut in its head. Upright like the track-list screw's lines.
     */
    private fun Canvas.libScrew(x: Float, y: Float) = washerScrew(x, y, "#7fd6a4", "#1f7a4d", "#0b3321") {
        val cut = stroke(hex("#2a2a2c"), .22f).round(); val lit = stroke(white(.4f), .06f)
        for ((xx, top) in listOf(-.5f to -.62f, 0f to -.42f, .5f to -.66f)) {
            drawLine(xx, top, xx, .42f, cut); drawLine(xx + .11f, top + .1f, xx + .11f, .5f, lit)
        }
        drawLine(-.78f, .66f, .78f, .66f, cut); drawLine(-.78f, .77f, .78f, .77f, lit)
    }

    /** A screw with a coloured anodised washer under it, marking it as a button; [glyph] is cut in its head. */
    private fun Canvas.washerScrew(x: Float, y: Float, hi: String, mid: String, lo: String, glyph: Canvas.() -> Unit) = at(x, y) {
        bore(2.3f)
        headShadow(1.98f)
        drawCircle(0f, 0f, 1.98f, fill(radBox(0f, 0f, 1.98f, .35f, .3f, .5f, 0f to hex(hi), .55f to hex(mid), 1f to hex(lo))))
        drawCircle(0f, 0f, 1.98f, fill(lin(-1.98f, -1.98f, 0f, 0f, 0f to black(.35f), 1f to black(0f))))
        drawCircle(0f, 0f, 1.98f, stroke(black(.55f), .1f))
        drawCircle(0f, 0f, 1.82f, stroke(white(.35f), .08f).apply { pathEffect = DashPathEffect(floatArrayOf(2.2f, 9.5f), 0f) })
        headShadow(1.34f)
        panHead(1.34f)
        at(0f, 0f, if (upright) -90f else 0f) { glyph() }
    }

    // ---------- the parts that move ----------
    private val tapeDark = stroke(hex("#6e4c33"), .45f)
    private val tapeShine = stroke(rgba(255, 230, 200, .18f), .12f)
    private val tape = Path()
    private val packFill = fill(rad(0f, 0f, 1f, 0f to hex("#1a110c"), .55f to hex("#2a1c15"), .56f to hex("#2e1f17"), .8f to hex("#2b1d15"),
        .81f to hex("#33241b"), .95f to hex("#45322a"), 1f to hex("#8a6e5a")))
    private val packSheen = fill(lin(-1f, -1f, 1f, 1f, .15f to rgba(255, 240, 220, .16f), .45f to rgba(255, 240, 220, 0f), .85f to black(.25f)))
    /** The wound layers, fixed to the full pack, so outer rings go as the tape winds off (drawn at the pack's real size). */
    private val packRings: Paint? = if (!v2) null else {
        val r = Rng(4242); val stops = mutableListOf(0f to black(0f))
        var f = RH / RF
        while (f < .995f) {
            stops += f to (if (r.next() < .55f) black(.04f + r.next() * .14f) else rgba(255, 225, 195, .02f + r.next() * .07f))
            f += .006f + r.next() * .02f
        }
        stops += 1f to black(0f)
        fill(rad(0f, 0f, RF, *stops.toTypedArray()))
    }
    /**
     * Tape's glossy edges light up along the radius that points at the light (top left) and the one opposite: a bow
     * tie that stays put while the pack turns.
     */
    private val packBow: Paint? = if (!v2) null else {
        val hi = rgba(255, 236, 214, .22f); val lo = rgba(255, 236, 214, .1f); val o = rgba(255, 236, 214, 0f)
        fill(android.graphics.SweepGradient(0f, 0f,
            intArrayOf(o, o, lo, o, o, hi, o, o),
            floatArrayOf(0f, .07f, .125f, .18f, .57f, .625f, .68f, 1f)))
    }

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
        if (packRings == null) { scale(r, r); drawCircle(0f, 0f, 1f, packFill); drawCircle(0f, 0f, 1f, packSheen); return@at }
        val s = save(); scale(r, r); drawCircle(0f, 0f, 1f, packFill); restoreToCount(s)
        drawCircle(0f, 0f, r, packRings)
        scale(r, r)
        packBow?.let { drawCircle(0f, 0f, 1f, it) }
        drawCircle(0f, 0f, 1f, packSheen)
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

    /** The still back half on its own, to bake into the background (then pass withBack = false to [draw]). */
    fun drawBackLayer(c: Canvas) = c.drawBitmap(back, null, dst, bmpPaint)

    // A solid shell hides the tape everywhere but its holes, so the moving parts are only drawn where a hole can
    // show them: the strip across the hubs and window, and the strip with the openings along the bottom. Most of
    // each pack is behind plastic, and shading it 60 times a second was work for nothing.
    private val hubStrip = RectF(HUB_L - 7.5f, HUB_Y - 7.5f, HUB_R + 7.5f, HUB_Y + 7.5f)
    private val bottomStrip = RectF(0f, 56f, W, H)

    private inline fun Canvas.within(r: RectF?, block: () -> Unit) {
        val s = save()
        if (r != null) clipRect(r)
        block()
        restoreToCount(s)
    }

    /**
     * Draws the cassette at track position [posMs] of [durMs] ([p] overrides the progress, for winding).
     * [timeMs] drives the scrolling text. [trim] off draws the moving parts whole, to check that trimming them
     * changes nothing.
     */
    fun draw(c: Canvas, posMs: Long, durMs: Long, timeMs: Long, p: Float? = null, withBack: Boolean = true, trim: Boolean = true) {
        val prog = p ?: if (durMs > 0) (posMs.toFloat() / durMs).coerceIn(0f, 1f) else 0f
        val rl = Tape.rLeft(prog); val rr = Tape.rRight(prog)
        val (aL, aR) = Tape.reelAngles(posMs, durMs)
        val hidden = trim && opaque
        if (withBack) c.drawBitmap(back, null, dst, bmpPaint)
        tapePath(rl, rr)
        c.within(if (hidden) hubStrip else null) {
            c.drawPath(tape, tapeDark); c.drawPath(tape, tapeShine)
            c.pack(HUB_L, rl); c.pack(HUB_R, rr)
            c.hub(HUB_L, aL); c.hub(HUB_R, aR)
        }
        c.within(if (hidden) bottomStrip else null) {
            if (hidden) { c.drawPath(tape, tapeDark); c.drawPath(tape, tapeShine) }
            for (x in listOf(Tape.ROLL_LX, Tape.ROLL_RX)) {
                c.drawCircle(x, Tape.ROLL_Y, Tape.ROLL_R, rollerFill); c.drawCircle(x, Tape.ROLL_Y, Tape.ROLL_R, rollerEdge)
                c.drawCircle(x - .4f, Tape.ROLL_Y - .4f, .6f, rollerHi); c.drawCircle(x, Tape.ROLL_Y, .42f, rollerPin)
            }
            c.drawRect(47.2f, 57.2f, 53.2f, 58.7f, pad1); c.drawRect(47.6f, 58.7f, 52.8f, 59.6f, pad2); c.drawPath(springPath, spring)
        }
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
        /** Where the library screw is (millimetres). */
        val libScrewAt get() = Tape.SCREWS[Tape.LIB_SCREW]

        // the raised lower section's corners (mm): narrower at the top, wider where it meets the bottom edge
        private const val TRAP_TL = 19.5f
        private const val TRAP_TR = 80.9f
        private const val TRAP_BL = 14.5f
        private const val TRAP_BR = 85.9f

        /** Each screw was driven home at its own angle, so the crosses don't all line up. */
        private val SCREW_TURNS = floatArrayOf(17f, 62f, -24f, 38f, 8f)
    }
}
