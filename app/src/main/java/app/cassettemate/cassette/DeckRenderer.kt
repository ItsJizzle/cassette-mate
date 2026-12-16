package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.cassettemate.cassette.Tape.H
import app.cassettemate.cassette.Tape.HUB_L
import app.cassettemate.cassette.Tape.HUB_R
import app.cassettemate.cassette.Tape.HUB_Y
import app.cassettemate.cassette.Tape.W
import kotlin.math.ceil

/** How the deck's two top buttons look: how far each is pushed in, and what's left on the sleep timer (null: none). */
data class TopButtons(val sleepDown: Float = 0f, val settingsDown: Float = 0f, val sleepLeft: String? = null) {
    companion object { val IDLE = TopButtons() }
}

/**
 * The inside of the player, behind the cassette, lit from the top left: a titanium-coloured mechanical deck. A light
 * brushed plate with black blocks and engraved lettering down each side; in the pocket the cassette
 * sits in, a darker dimpled plate with black spindle wells, a lamp behind the tape window, and the cavity along the
 * bottom with the head, guides and pinch rollers.
 *
 * [vw] × [vh] is the visible area in the cassette's millimetres, centred on the cassette. Everything still is baked
 * once into one picture. What moves or lights up is a few small pictures drawn over it each frame:
 * [drawEmpty] with no tape in; [drawUnder] and [drawOver] either side of the cassette's moving parts with one in.
 */
class DeckRenderer(private val vw: Float, private val vh: Float, private val pxPerMm: Float) {
    private val x0 = W / 2 - vw / 2
    private val y0 = H / 2 - vh / 2
    private val x1 = x0 + vw
    private val y1 = y0 + vh
    /** Width of the plate showing each side of the cassette's pocket. */
    private val side = (-x0 - 1.8f).coerceAtMost(11f)

    /** Where the eject sign is, on the black guide left of the cassette (mm); null where the screen leaves the plate no room. */
    val ejectAt: Pair<Float, Float>? get() = if (side > 4.5f) (-1.8f - side * FURNITURE_IN) to GUIDE_MID else null

    /** Where the lid sign is, on the guide right of the cassette: the two guides are the deck's eject and lid buttons. */
    val lidAt: Pair<Float, Float>? get() = if (side > 4.5f) (W + 1.8f + side * FURNITURE_IN) to GUIDE_MID else null

    /** Where the sleep timer's moon is, on the block at the top of the left plate. */
    val sleepAt: Pair<Float, Float>? get() = if (side > 4.5f) (-1.8f - side * FURNITURE_IN) to TOP_MID else null

    /** Where the settings cog is, on the block at the top of the right plate. */
    val settingsAt: Pair<Float, Float>? get() = if (side > 4.5f) (W + 1.8f + side * FURNITURE_IN) to TOP_MID else null

    /** Whether a touch (mm) is on the top left block, the sleep timer button. */
    fun onSleep(x: Float, y: Float) = side > 4.5f && y in TOP_TOP - 3f..TOP_BOT + 2f && x < 0f && x > -1.8f - side * .62f - 2f

    /** Whether a touch (mm) is on the top right block, the settings button. */
    fun onSettings(x: Float, y: Float) = side > 4.5f && y in TOP_TOP - 3f..TOP_BOT + 2f && x > W && x < W + 1.8f + side * .62f + 2f

    /** Whether a touch (mm) is on the left guide, the eject button: the guide itself, and a little round it. */
    fun onEject(x: Float, y: Float) = side > 4.5f && y in GUIDE_TOP - 2f..GUIDE_BOT + 2f && x < 0f && x > -1.8f - side * .62f - 2f

    /** Whether a touch (mm) is on the right guide, the lid button. */
    fun onLid(x: Float, y: Float) = side > 4.5f && y in GUIDE_TOP - 2f..GUIDE_BOT + 2f && x > W && x < W + 1.8f + side * .62f + 2f

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val turnPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pictures = mutableListOf<Bitmap>()

    /** A picture of one part, [l],[t],[w],[h] millimetres, with where it goes. */
    private inner class Part(l: Float, t: Float, w: Float, h: Float, draw: Canvas.() -> Unit) {
        val bmp: Bitmap = Bitmap.createBitmap(ceil(w * pxPerMm).toInt(), ceil(h * pxPerMm).toInt(), Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { scale(pxPerMm, pxPerMm); translate(-l, -t); draw() }
            pictures += it
        }
        val dst = RectF(l, t, l + bmp.width / pxPerMm, t + bmp.height / pxPerMm)
        fun on(c: Canvas, paint: Paint = bmpPaint) = c.drawBitmap(bmp, null, dst, paint)
    }

    /** The floor of the pocket the cassette sits in. */
    private val floor = rr(-.8f, -.8f, W + 1.6f, H + 1.6f, 3.4f)

    // (declared after everything drawDeck() reads, as it runs here and now)
    private val body = Part(x0, y0, vw, vh) { drawDeck() }

    fun release() = pictures.forEach { it.recycle() }

    private val shadeTop = fill(lin(0f, 0f, 0f, SHADE_TOP, 0f to black(.5f), 1f to black(0f)))
    private val shadeLeft = fill(lin(0f, 0f, SHADE_LEFT, 0f, 0f to black(.4f), 1f to black(0f)))
    private val shadeRight = fill(lin(W - SHADE_LEFT / 2, 0f, W, 0f, 0f to black(0f), 1f to black(.25f)))

    // ---------------------------------------------------------------- metal
    private fun chrome(l: Float, r: Float) =
        lin(l, 0f, r, 0f, 0f to hex("#55534f"), .3f to hex("#efece5"), .55f to hex("#97938c"), .75f to hex("#d8d4cc"), 1f to hex("#46443f"))

    private fun Canvas.brushed(p: Path, l: Float, t: Float, w: Float, h: Float, top: String, mid: String, low: String, grain: Float) {
        drawPath(p, fill(linBox(l, t, w, h, 0f, 0f, .25f, 1f, 0f to hex(top), .5f to hex(mid), 1f to hex(low))))
        drawPath(p, pattern(Tiles.brush, 36f, BlendMode.SOFT_LIGHT, grain))
    }

    private fun Canvas.screw(x: Float, y: Float, r: Float, turn: Float) = at(x, y, turn) {
        drawCircle(0f, 0f, r * 1.45f, fill(rad(0f, 0f, r * 1.45f, .6f to black(.55f), 1f to black(0f))))
        drawCircle(0f, 0f, r * 1.18f, stroke(white(.3f), .14f))
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .35f, .3f, .6f, 0f to hex("#e9e6df"), .6f to hex("#a29e96"), 1f to hex("#55524c"))))
        stroke(hex("#2c2a26"), r * .24f).round().let { drawLine(-r * .55f, 0f, r * .55f, 0f, it); drawLine(0f, -r * .55f, 0f, r * .55f, it) }
    }

    /** Engraved into metal: a dark cut with a bright lower lip where the light catches it. Reads bottom to top. */
    private fun Canvas.engrave(t: String, x: Float, y: Float, size: Float) = at(x, y, -90f) {
        val p = Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(600); textSize = size; letterSpacing = .14f; textAlign = Paint.Align.CENTER }
        drawText(t, 0f, size * .36f + .12f, Paint(p).apply { color = white(.4f) })
        drawText(t, 0f, size * .36f, p.apply { color = rgba(30, 28, 24, .72f) })
    }

    /** A pressed or milled hollow: dark floor, shade under the top edge, light on the bottom lip. */
    private fun Canvas.hollow(p: Path, floor: String = "#0c0b0a", depth: Float = .5f) {
        at(0f, .22f) { drawPath(p, stroke(white(.55f), .22f)) }
        drawPath(p, fill(hex(floor)))
        val s = save(); clipPath(p); at(0f, depth) { drawPath(p, stroke(black(.85f), depth * 2.4f).blur(depth)) }; restoreToCount(s)
        drawPath(p, stroke(black(.45f), .14f))
    }

    private fun circle(x: Float, y: Float, r: Float) = Path().apply { addCircle(x, y, r, Path.Direction.CW) }

    // ---------------------------------------------------------------- the still picture
    private fun Canvas.drawDeck() {
        brushed(Path().apply { addRect(x0, y0, x1, y1, Path.Direction.CW) }, x0, y0, vw, vh, "#c9c4ba", "#a7a299", "#85817a", .8f)
        drawRect(x0, y0, x1, y1, fill(rad(W * .2f, -8f, vw * .8f, 0f to white(.2f), 1f to white(0f))))
        drawRect(x0, y0, x1, y1, fill(rad(W / 2, H / 2, vw * .66f, .65f to black(0f), 1f to black(.35f))))
        pocket()
        if (side > 4.5f) sides()
    }

    private fun Canvas.pocket() {
        val lip = rr(-1.5f, -1.5f, W + 3f, H + 3f, 3.8f)
        // the plate rolls down into the pocket, shaded all round just outside the cut, which is what sets it deep
        drawPath(lip, stroke(black(.42f), 3.4f).blur(1.2f))
        at(0f, .35f) { drawPath(lip, stroke(white(.7f), .32f)) }
        // the wall of the cut: all but black under the top edge, catching a little light at the bottom
        drawPath(lip, fill(linBox(-1.5f, -1.5f, W + 3f, H + 3f, .2f, 0f, .5f, 1f, 0f to hex("#060605"), .55f to hex("#1c1b19"), 1f to hex("#57544e"))))
        drawPath(floor, fill(linBox(0f, 0f, W, H, 0f, 0f, .3f, 1f, 0f to hex("#6f6d68"), 1f to hex("#4a4945"))))
        val s = save()
        clipPath(floor)
        dimpledPlate()
        for (x in listOf(HUB_L, HUB_R)) {
            hollow(circle(x, HUB_Y, 6.8f), "#0a0a09", .9f)
            drawCircle(x, HUB_Y, 7.2f, stroke(black(.5f), .7f)); drawCircle(x, HUB_Y, 7.7f, stroke(white(.28f), .22f))
        }
        hollow(rr(41.6f, 21.6f, 17.2f, 11.2f, 1.3f), depth = .3f)
        lampWindow(lit = false)
        cavity()
        // the walls' shade on the floor: all round, and deeper under the top and left, away from the light
        drawPath(floor, stroke(black(.85f), 4.4f).blur(1.7f))
        at(1f, 1.5f) { drawPath(floor, stroke(black(.6f), 2.6f).blur(1.2f)) }
        restoreToCount(s)
    }

    private fun Canvas.dimpledPlate() {
        val face = rr(9f, 5f, W - 18f, 47f, 2f)
        at(.5f, .8f) { drawPath(face, fill(black(.5f)).blur(.8f)) }
        drawPath(face, fill(linBox(9f, 5f, W - 18f, 47f, 0f, 0f, .3f, 1f, 0f to hex("#a19e98"), 1f to hex("#75736e"))))
        // one tile of the dimples: a hollow shaded on its upper left, lit on its lower right
        val tile = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        Canvas(tile).apply {
            drawColor(Color.rgb(128, 128, 128))
            for ((x, y) in listOf(6f to 6f, 18f to 18f)) {
                drawCircle(x + 1f, y + 1f, 4.2f, fill(white(.55f)))
                drawCircle(x - .7f, y - .7f, 4.2f, fill(black(.55f)))
                drawCircle(x, y, 3.6f, fill(Color.rgb(128, 128, 128)))
            }
        }
        drawPath(face, pattern(tile, 2.1f, BlendMode.HARD_LIGHT, .6f))
        drawPath(face, stroke(white(.35f), .2f))
        hollow(rr(45f, 6.5f, 10.4f, 6f, .8f))
        hollow(circle(50.2f, 44f, 1.5f))
        screw(13f, 47.5f, 1.2f, 25f); screw(W - 13f, 47.5f, 1.2f, 70f)
    }

    /** The works along the bottom: a dark cavity with the capstan pins. The head plate moves, so it's its own picture. */
    private fun Canvas.cavity() {
        val p = Path().apply {
            moveTo(15f, H + 30f); lineTo(15f, 59.2f); quadTo(15f, 57.4f, 17f, 57.4f); lineTo(83.4f, 57.4f)
            quadTo(85.4f, 57.4f, 85.4f, 59.2f); lineTo(85.4f, H + 30f); close()
        }
        hollow(p, "#12110f", .9f)
        for (x in listOf(26.4f, 74f)) {
            drawCircle(x, 60.6f, .9f, fill(chrome(x - .9f, x + .9f))); drawCircle(x - .22f, 60.36f, .24f, fill(white(.85f)))
        }
    }

    /** What stands either side of the cassette: black moulded blocks top and bottom (all four are buttons) and a little engraving. */
    private fun Canvas.sides() {
        val w = side * .62f
        for (dir in listOf(1f, -1f)) {
            // over the guide, not midway across the plate: the screen's edges (and the R4's bezel) crowd anything further out
            val cx = if (dir > 0) -1.8f - side * FURNITURE_IN else W + 1.8f + side * FURNITURE_IN
            val inner = if (dir > 0) -1.8f else W + 1.8f
            for ((block, top) in listOf(topPath(dir) to TOP_TOP, guidePath(dir) to GUIDE_TOP)) {
                at(.6f, .9f) { drawPath(block, fill(black(.5f)).blur(.8f)) }
                drawPath(block, fill(linBox(inner - w, top, w * 2, 26f, 0f, 0f, 1f, 1f, 0f to hex("#4a4845"), .5f to hex("#1f1e1c"), 1f to hex("#0f0f0e"))))
                drawPath(block, stroke(white(.18f), .18f))
            }
            engrave(if (dir > 0) "AUTO REVERSE" else "STEREO CASSETTE DECK", cx, LETTERING_Y, 1.55f)
        }
    }

    /** The block at the top of a plate, [dir] as [guidePath]: its mirror image, shorter. */
    private fun topPath(dir: Float) = Path().apply {
        val w = side * .62f
        val inner = if (dir > 0) -1.8f else W + 1.8f
        moveTo(inner, TOP_BOT); lineTo(inner - dir * w * .55f, TOP_BOT); lineTo(inner - dir * w, TOP_BOT - 3.4f); lineTo(inner - dir * w, TOP_TOP + 1.6f)
        quadTo(inner - dir * w, TOP_TOP, inner - dir * (w - 1.6f), TOP_TOP); lineTo(inner, TOP_TOP); close()
    }

    /** The black moulded guide beside the cassette, [dir] 1 on the left and -1 on the right: also the button. */
    private fun guidePath(dir: Float) = Path().apply {
        val w = side * .62f
        val inner = if (dir > 0) -1.8f else W + 1.8f
        moveTo(inner, 34f); lineTo(inner - dir * w * .55f, 34f); lineTo(inner - dir * w, 41f); lineTo(inner - dir * w, 58f)
        quadTo(inner - dir * w, 59.6f, inner - dir * (w - 1.6f), 59.6f); lineTo(inner, 59.6f); close()
    }
    private val guideLeft by lazy { guidePath(1f) }
    private val guideRight by lazy { guidePath(-1f) }
    private val topLeft by lazy { topPath(1f) }
    private val topRight by lazy { topPath(-1f) }
    private val cog by lazy { cogSign() }
    private val moon by lazy { moonSign() }
    // the top buttons' signs are filled with paint, so they're found at a glance; the moon lights amber while a timer runs
    private val signPaint = fill(rgba(226, 219, 202, .88f))
    private val signLit = fill(hex("#ffb52e"))
    private val signShade = fill(black(.7f))
    private val leftText = Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(700); textAlign = Paint.Align.CENTER; color = hex("#ffb52e") }
    private val ejectGlyph by lazy { ejectSign() }
    private val lidGlyph by lazy { lidSign() }
    private val pressShade = fill(black(1f))
    private val pressEdge = stroke(black(1f), .35f)
    private val glyphLip = fill(white(.17f))
    private val glyphRecess = fill(black(.6f))
    private val glyphFloor = fill(hex("#1c1b1a"))

    /**
     * The signs on the two guides (eject on the left, lids on the right), pressed into them, and the guides' feel under
     * a finger: [ejectDown] and [lidDown] are how far each is pushed in, 0 to 1. Drawn over the deck each frame.
     */
    fun drawGuides(c: Canvas, ejectDown: Float, lidDown: Float, top: TopButtons = TopButtons.IDLE) {
        sleepAt?.let { (x, y) -> sleepSign(c, x, y, top) }
        settingsAt?.let { (x, y) ->
            pushIn(c, topRight, top.settingsDown)
            paintSign(c, cog, x, y, top.settingsDown, signPaint, 2.1f)
        }
        val k = (side * FURNITURE_IN).coerceAtMost(2.3f) / 2.3f
        ejectAt?.let { (x, y) -> guideSign(c, guideLeft, x, y, k, ejectGlyph, ejectDown) }
        lidAt?.let { (x, y) -> guideSign(c, guideRight, x, y, k, lidGlyph, lidDown) }
    }

    /** The moon, and under it what's left while a timer's running. */
    private fun sleepSign(c: Canvas, x: Float, y: Float, top: TopButtons) {
        pushIn(c, topLeft, top.sleepDown)
        val left = top.sleepLeft
        if (left == null) return paintSign(c, moon, x, y, top.sleepDown, signPaint, 2.1f)
        paintSign(c, moon, x, y - 1.7f, top.sleepDown, signLit, 1.7f)
        leftText.textSize = 2.7f
        c.drawText(left, x, y + 3.4f, leftText)
    }

    private fun paintSign(c: Canvas, sign: Path, x: Float, y: Float, down: Float, paint: Paint, size: Float) {
        val d = down.coerceIn(0f, 1f)
        c.at(x + .1f * d, y + .14f * d) {
            val k = size * (side * FURNITURE_IN / 2.4f).coerceAtMost(1f)
            scale(k, k)
            at(.08f, .1f) { drawPath(sign, signShade) }
            drawPath(sign, paint)
        }
    }

    /** Pushed in: darker, and the lit lip on its edge gone. */
    private fun pushIn(c: Canvas, block: Path, down: Float) {
        val d = down.coerceIn(0f, 1f)
        if (d <= 0f) return
        pressShade.alpha = (d * 90).toInt(); c.drawPath(block, pressShade)
        pressEdge.alpha = (d * 190).toInt(); c.drawPath(block, pressEdge)
    }

    private fun cogSign() = Path().apply {
        val teeth = 8
        for (i in 0 until teeth * 4) {
            // a tooth is two points out and two in
            val r = if (i % 4 < 2) 1f else .74f
            val a = (i - .5f) / (teeth * 4) * 2 * Math.PI.toFloat()
            val px = r * kotlin.math.cos(a); val py = r * kotlin.math.sin(a)
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
        addCircle(0f, 0f, .34f, Path.Direction.CCW)
        fillType = Path.FillType.EVEN_ODD
    }

    private fun moonSign() = Path().apply { addCircle(0f, 0f, .95f, Path.Direction.CW) }.apply {
        op(Path().apply { addCircle(.48f, -.34f, .8f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
    }

    private fun guideSign(c: Canvas, block: Path, x: Float, y: Float, k: Float, sign: Path, down: Float) {
        val d = down.coerceIn(0f, 1f)
        pushIn(c, block, d)
        c.at(x + .1f * d, y + .14f * d) {
            scale(k * 1.7f, k * 1.7f)
            at(.06f, .08f) { drawPath(sign, glyphLip) }
            drawPath(sign, glyphRecess)
            val keep = save(); clipPath(sign)
            at(.1f, .11f) { drawPath(sign, glyphFloor) }
            restoreToCount(keep)
        }
    }

    private fun ejectSign() = Path().apply {
        moveTo(0f, -.78f); lineTo(.76f, .18f); lineTo(-.76f, .18f); close()
        addRect(-.76f, .42f, .76f, .72f, Path.Direction.CW)
    }

    /** A lid raised over the player (the eject sign's pair), with its window cut out. */
    private fun lidSign() = Path().apply {
        moveTo(-.78f, .2f); lineTo(-.46f, -.78f); lineTo(.46f, -.78f); lineTo(.78f, .2f); close()
        moveTo(-.32f, -.08f); lineTo(.32f, -.08f); lineTo(.2f, -.5f); lineTo(-.2f, -.5f); close()
        addRect(-.78f, .42f, .78f, .72f, Path.Direction.CW)
    }

    /** The cassette's shadow on the plate, for under its back half (an empty deck has none). */
    fun drawShadow(c: Canvas) = c.drawPath(rr(.5f, 1.2f, W, H, 3.4f), fill(black(.6f)).blur(1.1f))

    /** The deck with nothing moving or lit: what goes under the cassette. */
    fun drawBody(c: Canvas) = body.on(c)

    // ---------------------------------------------------------------- the head plate: guides, head and pinch rollers
    private val head = Part(23.5f, 57f, 53.4f, 8f) {
        for (x in listOf(41.5f, 58.9f)) {
            drawPath(rr(x - 1f, 59.2f, 2f, 7f, .5f), fill(chrome(x - 1f, x + 1f))); drawRect(x - .45f, 59.2f, x + .45f, 60.8f, fill(hex("#100f0e")))
        }
        // the arms the rollers are on, and their springs
        for ((x, d) in listOf(34f to -1f, 66.4f to 1f)) {
            drawPath(Path().apply { moveTo(x, 61f); lineTo(x + d * 6f, 66.4f); lineTo(x + d * 4f, 68.4f); lineTo(x - d * 2f, 63f); close() }, fill(chrome(x - 6f, x + 6f)))
            for (i in 0..5) drawCircle(x + d * (5.6f + i * .8f), 66.6f - i * .2f, .6f, stroke(hex("#c3bfb7"), .2f))
        }
        val face = Path().apply { moveTo(45.4f, 70f); lineTo(45.4f, 60.5f); quadTo(50.2f, 58.9f, 55f, 60.5f); lineTo(55f, 70f); close() }
        drawPath(face, fill(lin(45.4f, 0f, 55f, 0f, 0f to hex("#615e58"), .3f to hex("#f3f0ea"), .5f to hex("#b2aea6"), .65f to hex("#fbf9f4"), 1f to hex("#6a665f"))))
        drawPath(face, stroke(black(.5f), .12f))
        drawPath(rr(47.6f, 60f, 5.2f, 2.8f, .3f), fill(hex("#16151a")))
        for (x in listOf(48.8f, 50.9f)) drawRect(x, 60.2f, x + .7f, 62.6f, fill(hex("#d9a85a")))
        for (x in listOf(34f, 66.4f)) {
            drawCircle(x + .3f, 62.9f, 2.5f, fill(black(.6f)).blur(.4f))
            drawCircle(x, 62.4f, 2.5f, fill(radBox(x, 62.4f, 2.5f, .4f, .35f, .6f, 0f to hex("#4a4845"), .75f to hex("#191817"), 1f to hex("#060606"))))
            drawCircle(x, 62.4f, 1f, fill(chrome(x - 1f, x + 1f)))
        }
    }
    private val headAt = RectF()
    /** Where the head can be seen with a tape in: through the cassette's bottom openings, and below its edge. */
    private val headWindow = Path().apply {
        addRect(44.4f, 58.2f, 56f, 64.6f, Path.Direction.CW)
        addRect(31.8f, 59.6f, 36.2f, 64.6f, Path.Direction.CW)
        addRect(64.2f, 59.6f, 68.6f, 64.6f, Path.Direction.CW)
        addRect(0f, H, W, H + 40f, Path.Direction.CW)
    }

    /**
     * The head plate, [drop] millimetres below where it sits when playing (it rises into the cassette when a tape
     * goes in). [overCassette] clips it to the openings, for drawing on top of the cassette's back half.
     */
    private fun drawHead(c: Canvas, drop: Float, overCassette: Boolean) {
        val s = c.save()
        c.clipPath(floor)
        if (overCassette) c.clipPath(headWindow)
        headAt.set(head.dst); headAt.offset(0f, drop)
        c.drawBitmap(head.bmp, null, headAt, bmpPaint)
        c.restoreToCount(s)
    }

    // ---------------------------------------------------------------- the lamp behind the tape window
    private fun Canvas.lampWindow(lit: Boolean) {
        val win = rr(42.4f, 22.4f, 15.6f, 9.6f, .9f)
        if (lit) drawPath(win, fill(hex("#ffb869")).blur(1.8f))
        drawPath(win, fill(rad(50.2f, 27.2f, 10f, 0f to hex(if (lit) "#fff1d4" else "#8a7458"), .6f to hex(if (lit) "#ffd096" else "#6d5a43"), 1f to hex(if (lit) "#f09a52" else "#4a3d2e"))))
        for (x in LAMP_BARS) drawRect(x, 23.8f, x + .8f, 30.6f, fill(black(.55f)))
    }

    private val barShade = fill(rgba(60, 28, 4, .5f))

    private val lampLit = Part(38.4f, 18.4f, 23.6f, 17.6f) { lampWindow(lit = true) }
    // the light it throws on whatever's in front of it: tight in a solid shell's window, wide through see-through plastic
    private val spillSolid = fill(rad(50.2f, 27.2f, 14f, 0f to rgba(255, 230, 180, 1f), .3f to rgba(255, 178, 84, .92f), 1f to rgba(190, 96, 20, .35f)))
    private val spillClear = fill(rad(50.2f, 27.2f, 30f, 0f to rgba(255, 230, 180, .85f), .3f to rgba(255, 178, 84, .55f), 1f to rgba(190, 96, 20, 0f)))
    private val window = rr(40f, 21.9f, 20.4f, 10.6f, .8f)
    /** And its soft bloom over the window and the plastic round it. */
    private val bloom = Part(32f, 9f, 36.4f, 36.4f) {
        drawCircle(50.2f, 27.2f, 17f, fill(rad(50.2f, 27.2f, 17f, 0f to rgba(255, 168, 70, .3f), .5f to rgba(255, 150, 50, .13f), 1f to rgba(255, 140, 40, 0f))))
        drawPath(window, stroke(rgba(255, 186, 100, .55f), .7f).blur(.6f))
    }
    private val lampPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bloomPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.SCREEN }

    private fun level(l: Float) = (l.coerceIn(0f, 1f) * 255).toInt()

    // ---------------------------------------------------------------- the spindles
    private val spindleBlack = hex("#1d1c1a")

    private fun Canvas.drive(inner: Float, outer: Float, half: Float, colour: Int) {
        for (k in 0..2) at(0f, 0f, k * 120f) {
            drawRoundRect(-half, -outer, half, -inner, half * .55f, half * .55f, fill(colour))
            drawLine(-half * .5f, -outer + .2f, -half * .5f, -inner - .4f, stroke(white(.25f), half * .28f))
        }
    }

    /** A spindle standing in an empty deck. */
    private val spindle = Part(-6f, -6f, 12f, 12f) {
        drawCircle(.9f, 1.3f, 4f, fill(black(.5f)).blur(1f))
        drawCircle(0f, 0f, 3.7f, fill(radBox(0f, 0f, 3.7f, .35f, .3f, .75f, 0f to hex("#8d8a85"), .35f to spindleBlack, 1f to hex("#0b0b0a"))))
        at(0f, 0f, 20f) { drive(2.8f, 5.2f, .7f, spindleBlack) }
        drawCircle(0f, 0f, 1.9f, fill(radBox(0f, 0f, 1.9f, .35f, .3f, .7f, 0f to hex("#f1eee8"), .55f to hex("#8f8b84"), 1f to hex("#34322e"))))
        drawCircle(0f, 0f, .55f, fill(hex("#1b1a18")))
    }

    // the spindle's tip seen inside a hub: its three drive keys turn, the chrome cap keeps its light where it is
    private val tipKeys = Part(-4f, -4f, 8f, 8f) { drive(1.8f, 3.7f, .55f, hex("#57544e")) }
    private val tipCap = Part(-3.5f, -3.5f, 7f, 7f) {
        drawCircle(.35f, .5f, 2.3f, fill(black(.55f)).blur(.4f))
        drawCircle(0f, 0f, 2.25f, fill(radBox(0f, 0f, 2.25f, .35f, .3f, .7f, 0f to hex("#f4f1ea"), .5f to hex("#a29e96"), 1f to hex("#3d3b36"))))
        drawCircle(0f, 0f, .7f, fill(hex("#211f1c")))
    }

    // ---------------------------------------------------------------- what a frame draws. Canvas in millimetres, cassette at 0,0.
    /** The deck with no tape in it; [lamp] is how lit it is, 0 to 1. */
    fun drawEmpty(c: Canvas, lamp: Float, headDrop: Float, ejectDown: Float = 0f, lidDown: Float = 0f, top: TopButtons = TopButtons.IDLE) {
        drawBody(c)
        drawGuides(c, ejectDown, lidDown, top)
        if (lamp > 0f) { lampPaint.alpha = level(lamp); lampLit.on(c, lampPaint) }
        for (x in listOf(HUB_L, HUB_R)) c.at(x, HUB_Y) { spindle.on(this) }
        drawHead(c, headDrop, overCassette = false)
    }

    /**
     * Between the cassette's back half (already on the canvas) and its tape: the head reaching in through the
     * openings, and the lamp, so the tape packs stand against its light. [solid] says the shell hides all but its holes.
     */
    fun drawUnder(c: Canvas, solid: Boolean, lamp: Float, headDrop: Float) {
        drawHead(c, headDrop, overCassette = true)
        if (lamp <= 0f) return
        val s = c.save()
        if (solid) c.clipPath(window)
        val spill = if (solid) spillSolid else spillClear
        spill.alpha = level(lamp)
        c.drawCircle(50.2f, 27.2f, if (solid) 14f else 30f, spill)
        barShade.alpha = level(lamp * .5f)   // the lamp's two bars, standing against its light
        for (x in LAMP_BARS) c.drawRect(x, 23.8f, x + .8f, 30.6f, barShade)
        c.restoreToCount(s)
    }

    /** Over the cassette: the spindle tips turning in its hubs (angles as [Tape.reelAngles]), and the lamp's bloom. */
    fun drawOver(c: Canvas, lamp: Float, angleL: Float, angleR: Float, ejectDown: Float = 0f, lidDown: Float = 0f, top: TopButtons = TopButtons.IDLE) {
        drawGuides(c, ejectDown, lidDown, top)
        // the cassette is down in the pocket, so the walls the light comes over shade its edges
        c.drawRect(0f, 0f, W, SHADE_TOP, shadeTop)
        c.drawRect(0f, 0f, SHADE_LEFT, H, shadeLeft)
        c.drawRect(W - SHADE_LEFT / 2, 0f, W, H, shadeRight)
        tip(c, HUB_L, angleL); tip(c, HUB_R, angleR)
        if (lamp > 0f) { bloomPaint.alpha = level(lamp); bloom.on(c, bloomPaint) }
    }

    private fun tip(c: Canvas, x: Float, angle: Float) = c.at(x, HUB_Y) {
        at(0f, 0f, (-Math.toDegrees(angle.toDouble()) % 360).toFloat()) { tipKeys.on(this, turnPaint) }
        tipCap.on(this)
    }

    private companion object {
        val LAMP_BARS = floatArrayOf(44.4f, 55.2f)
        const val TOP_TOP = 3.6f
        const val TOP_BOT = 14.6f
        const val TOP_MID = (TOP_TOP + TOP_BOT) / 2
        /** The middle of each plate's engraving, between its two blocks. */
        const val LETTERING_Y = 24.4f
        const val GUIDE_TOP = 34f
        const val GUIDE_BOT = 59.6f
        const val GUIDE_MID = (GUIDE_TOP + GUIDE_BOT) / 2
        /** How far in from the cassette's edges the pocket's shade falls, mm. */
        const val SHADE_TOP = 2.6f
        const val SHADE_LEFT = 2.4f
        /** How far out from the cassette's pocket the side plates' screws, lettering and button sit, of the plate's width. */
        const val FURNITURE_IN = .31f
    }
}
