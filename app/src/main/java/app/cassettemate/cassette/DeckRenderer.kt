package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import app.cassettemate.cassette.Tape.H
import app.cassettemate.cassette.Tape.W
import kotlin.math.ceil
import kotlin.math.min

/**
 * The inside of the player, behind the cassette, lit from the top left: speckled moulded plastic, a stepped
 * pocket the cassette sits in, the play head and pinch rollers reaching into the cassette's openings, and
 * (when the screen is wide enough) a brushed-aluminium plate down each side wall: engraved lettering on the
 * left, a red LED in a chrome bezel on the right, lit while playing.
 *
 * [vw] × [vh] is the visible area in the cassette's millimetres, centred on the cassette. Baked once into a
 * bitmap; only the LED is drawn each frame.
 */
class DeckRenderer(private val vw: Float, private val vh: Float, private val pxPerMm: Float) {
    private val x0 = W / 2 - vw / 2
    private val y0 = H / 2 - vh / 2
    private val x1 = x0 + vw
    private val y1 = y0 + vh
    private val peek = 1.9f
    private val gw = -3.4f - x0 - peek
    private val side = gw > 3
    private val gl = (x0 + peek - 3.4f) / 2
    private val gr = (x1 - peek + W + 3.4f) / 2
    private val bmp: Bitmap = Bitmap.createBitmap(ceil(vw * pxPerMm).toInt(), ceil(vh * pxPerMm).toInt(), Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply { scale(pxPerMm, pxPerMm); translate(-x0, -y0); draw() }
    }
    private val dst = RectF(x0, y0, x1, y1)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ledAt = if (side) gr to 17.6f else null

    fun release() { bmp.recycle(); headBmp.recycle(); ledOn?.recycle(); ledOff?.recycle() }

    /** An SVG radial gradient over a non-square box: an ellipse. */
    private fun radEllipse(cx: Float, cy: Float, rx: Float, ry: Float, vararg stops: Pair<Float, Int>): Shader =
        RadialGradient(0f, 0f, 1f, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(rx, ry); postTranslate(cx, cy) })
        }

    private fun edge(l: Float, t: Float, w: Float, h: Float) =
        linBox(l, t, w, h, 0f, 0f, 1f, 1f, 0f to white(.16f), .5f to white(.03f), 1f to black(.6f))
    private fun chrome(cx: Float, r: Float) =
        lin(cx - r, 0f, cx + r, 0f, 0f to hex("#4c5055"), .35f to hex("#f4f6f8"), .6f to hex("#9da3a9"), 1f to hex("#3c3f43"))

    private fun Canvas.screwD(x: Float, y: Float, r: Float = .85f) = at(x, y) {
        drawCircle(0f, 0f, r * 1.45f, fill(rad(0f, 0f, r * 1.45f, .55f to black(.65f), 1f to black(0f))))
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .35f, .3f, .5f, 0f to hex("#f2f3f4"), .6f to hex("#9a9da0"), 1f to hex("#505255"))))
        drawCircle(0f, 0f, r, stroke(black(.6f), .08f))
        stroke(hex("#2a2b2e"), r * .24f).round().let { drawLine(-r * .6f, 0f, r * .6f, 0f, it); drawLine(0f, -r * .6f, 0f, r * .6f, it) }
        drawLine(-r * .6f, r * .12f, r * .6f, r * .12f, stroke(white(.3f), r * .08f))
    }

    /** Engraved into metal: a dark cut with a bright lower lip where the light catches it. Reads bottom to top. */
    private fun Canvas.eng(t: String, x: Float, y: Float, size: Float = 1.3f) = at(x, y, -90f) {
        val p = Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(700); textSize = size; letterSpacing = .38f / size; textAlign = Paint.Align.CENTER
        }
        drawText(t, 0f, .07f, Paint(p).apply { color = white(.62f) })
        drawText(t, 0f, 0f, p.apply { color = rgba(20, 22, 26, .78f) })
    }

    private fun Canvas.tri(cx: Float, cy: Float, down: Boolean) {
        at(cx, cy) {
            drawPath(Path().apply { if (down) { moveTo(-.7f, -.55f); lineTo(.7f, -.55f); lineTo(0f, .55f) } else { moveTo(-.7f, .55f); lineTo(.7f, .55f); lineTo(0f, -.55f) }; close() },
                fill(rgba(20, 22, 26, .75f)))
        }
        at(cx, cy + .07f) {
            drawPath(Path().apply { if (down) { moveTo(-.7f, -.55f); lineTo(0f, .55f) } else { moveTo(-.7f, .55f); lineTo(.7f, .55f) } }, stroke(white(.45f), .07f))
        }
    }

    private fun Canvas.plate(cx: Float, pw: Float, inner: Canvas.() -> Unit) {
        val x = cx - pw / 2; val ya = 8.5f; val yb = H - 8.5f
        drawPath(rr(x - .3f, ya - .3f, pw + .6f, yb - ya + .6f, 1.2f), fill(hex("#020203")).alpha(.9f).blur(.35f))
        val face = rr(x, ya, pw, yb - ya, .95f)
        drawPath(face, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = android.graphics.BitmapShader(Tiles.brush, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                setLocalMatrix(Matrix().apply { setScale(26f / Tiles.brush.width, 26f / Tiles.brush.height) })
            }
        })
        // toned down so the rails sit back beside the cassette: darker brushed metal, a softer bright rim
        drawPath(face, fill(black(.34f)))
        drawPath(face, fill(lin(x, 0f, x + pw, 0f, 0f to black(.45f), .18f to white(.1f), .42f to white(0f), .7f to black(.12f), 1f to black(.5f))))
        drawPath(rr(x + .07f, ya + .07f, pw - .14f, yb - ya - .14f, .9f),
            stroke(linBox(x, ya, pw, yb - ya, 0f, 0f, .4f, 1f, 0f to white(.45f), .5f to white(.08f), 1f to black(.55f)), .14f))
        screwD(cx, ya + 2.1f, .62f); screwD(cx, yb - 2.1f, .62f)
        inner()
    }

    private fun Canvas.draw() {
        drawRect(x0, y0, x1, y1, fill(linBox(x0, y0, vw, vh, 0f, 0f, 1f, 1f, 0f to hex("#2b2c31"), .45f to hex("#18191d"), 1f to hex("#0b0b0d"))))
        drawRect(x0, y0, x1, y1, pattern(Tiles.speck, 2.2f, BlendMode.OVERLAY, .22f))
        drawRect(x0, y0, x1, y1, pattern(Tiles.grain, 9f, BlendMode.SOFT_LIGHT, .16f))
        drawRect(x0, y0, x1, y1, fill(radEllipse(x0 + .18f * vw, y0 - .05f * vh, .9f * vw, .9f * vh, 0f to white(.08f), 1f to white(0f))))
        drawPath(rr(x0 + .45f, y0 + .45f, vw - .9f, vh - .9f, 3.2f), stroke(edge(x0, y0, vw, vh), .3f))

        // the pocket: a raised lip, a chamfered wall that catches the light at the bottom, then the floor
        val lip = rr(-3.4f, -3.4f, W + 6.8f, H + 6.8f, 5.6f)
        drawPath(lip, fill(white(.025f)))
        drawPath(lip, stroke(linBox(-3.4f, -3.4f, W + 6.8f, H + 6.8f, .2f, 0f, .8f, 1f, 0f to white(.2f), .5f to white(.04f), 1f to black(.5f)), .22f))
        drawPath(rr(-2.5f, -2.5f, W + 5f, H + 5f, 4.8f), fill(linBox(-2.5f, -2.5f, W + 5f, H + 5f, .3f, 0f, .7f, 1f, 0f to hex("#030304"), .55f to hex("#111215"), 1f to hex("#3a3c42"))))
        val floor = rr(-1.4f, -1.4f, W + 2.8f, H + 2.8f, 4f)
        drawPath(floor, fill(linBox(-1.4f, -1.4f, W + 2.8f, H + 2.8f, 0f, 0f, 1f, 1f, 0f to hex("#121316"), 1f to hex("#1b1c20"))))
        val s = save()
        clipPath(floor)
        drawPath(floor, stroke(black(.85f), 2.6f).blur(1.1f))
        // the cassette's own shadow where it rests on the floor
        drawPath(rr(.25f, .7f, W - .2f, H - .3f, 3.2f), fill(black(.9f)).blur(.55f))
        restoreToCount(s)

        for (x in listOf(26.4f, 74f)) {
            drawCircle(x, 60.6f, .8f, fill(chrome(x, .8f))); drawCircle(x, 60.6f, .8f, stroke(black(.4f), .06f))
            drawCircle(x - .22f, 60.38f, .22f, fill(white(.85f)))
        }

        if (side) {
            val pw = min(4.4f, gw * .66f)
            plate(gl, pw) { tri(gl, 17.5f, false); eng("AUTO REVERSE", gl, H / 2); tri(gl, H - 17.5f, true) }
            plate(gr, pw) {
                drawCircle(gr, 17.6f, 1.45f, fill(radBox(gr, 17.6f, 1.45f, .38f, .32f, .75f, 0f to hex("#ffffff"), .45f to hex("#a9aeb4"), .8f to hex("#55595f"), 1f to hex("#2a2c30"))))
                drawCircle(gr, 17.6f, 1.45f, stroke(black(.6f), .08f))
                drawCircle(gr, 17.6f, 1.02f, fill(hex("#120505")))
                eng("PLAY", gr, 22.6f, 1.05f); eng("NORMAL · HIGH · METAL", gr, H / 2 + 6)
            }
            screwD(gl, y0 + 3, .8f); screwD(gl, y1 - 3, .8f); screwD(gr, y0 + 3, .8f); screwD(gr, y1 - 3, .8f)
        }
        drawRect(x0, y0, x1, y1, fill(radEllipse(W / 2, H / 2, .75f * vw, .75f * vh, .55f to black(0f), 1f to black(.55f))))
    }


    // ---------- the head plate: bracket, play head and pinch rollers. It moves, so it's its own picture ----------
    private val hx0 = 31f; private val hy0 = 57.2f; private val hx1 = 69.6f; private val hy1 = 72f
    private val headBmp: Bitmap = Bitmap.createBitmap(ceil((hx1 - hx0) * pxPerMm).toInt(), ceil((hy1 - hy0) * pxPerMm).toInt(), Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply {
            scale(pxPerMm, pxPerMm); translate(-hx0, -hy0)
            drawPath(rr(37.2f, 59f, 26f, 12f, 1.4f), fill(hex("#1a1b1e")))
            drawPath(rr(37.2f, 59f, 26f, 12f, 1.4f), stroke(edge(37.2f, 59f, 26f, 12f), .2f))
            val head = Path().apply { moveTo(45.4f, 70f); lineTo(45.4f, 60.7f); quadTo(50.2f, 59.3f, 55f, 60.7f); lineTo(55f, 70f); close() }
            drawPath(head, fill(lin(45.4f, 0f, 55f, 0f, 0f to hex("#55595e"), .3f to hex("#e8ebee"), .48f to hex("#a9adb2"), .62f to hex("#f6f7f8"), 1f to hex("#60646a"))))
            drawPath(head, stroke(black(.5f), .1f))
            drawPath(Path().apply { moveTo(46f, 60.75f); quadTo(50.2f, 59.5f, 54.4f, 60.75f) }, stroke(white(.8f), .12f))
            drawLine(50.2f, 59.95f, 50.2f, 63.2f, stroke(black(.55f), .1f))
            drawPath(rr(47.6f, 62.6f, 5.2f, 1.2f, .3f), fill(black(.35f)))
            for (x in listOf(34f, 66.4f)) {
                drawCircle(x, 62f, 2.2f, fill(radBox(x, 62f, 2.2f, .4f, .35f, .5f, 0f to hex("#36373a"), .7f to hex("#151516"), 1f to hex("#050505"))))
                drawCircle(x, 62f, .75f, fill(chrome(x, .75f)))
            }
            screwD(38.8f, 68.4f); screwD(61.6f, 68.4f)
        }
    }
    private val headDst = RectF()
    /** Where the head can be seen: through the cassette's bottom openings, and below the cassette's edge. */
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
    fun drawHead(c: Canvas, drop: Float, overCassette: Boolean) {
        val sv = c.save()
        if (overCassette) c.clipPath(headWindow)
        headDst.set(hx0, hy0 + drop, hx0 + headBmp.width / pxPerMm, hy0 + drop + headBmp.height / pxPerMm)
        c.drawBitmap(headBmp, null, headDst, bmpPaint)
        c.restoreToCount(sv)
    }

    /** The LED, lit and unlit, baked with its glow and lens so a frame only picks one. */
    private fun ledSprite(on: Boolean): Bitmap {
        val r = 2f
        val n = (2 * r * pxPerMm).toInt() + 2
        return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                translate(n / 2f, n / 2f); scale(pxPerMm, pxPerMm)
                if (on) drawCircle(0f, 0f, 1.1f, fill(rgba(255, 74, 36, .55f)).blur(1.2f))
                drawCircle(0f, 0f, .86f, fill(hex(if (on) "#ff4a24" else "#3a0f0a")))
                drawCircle(0f, 0f, .86f, fill(radBox(0f, 0f, .86f, .4f, .35f, .7f, 0f to white(.25f), .6f to white(0f), 1f to black(.45f))))
                drawOval(-.6f, -.54f, 0f, -.14f, fill(white(.75f)))
            }
        }
    }
    private val ledOn = ledAt?.let { ledSprite(true) }
    private val ledOff = ledAt?.let { ledSprite(false) }
    private val ledDst = ledAt?.let { (x, y) -> val h = ((2 * 2f * pxPerMm).toInt() + 2) / 2f / pxPerMm; RectF(x - h, y - h, x + h, y + h) }

    /** Draws the deck, with the LED lit while [playing]. Canvas in millimetres, cassette at 0,0. */
    /** The deck alone, without the head plate and LED, which move and light up and are drawn each frame. */
    fun drawBody(c: Canvas) = c.drawBitmap(bmp, null, dst, bmpPaint)

    fun draw(c: Canvas, playing: Boolean, headDrop: Float = 0f) {
        drawBody(c)
        drawHead(c, headDrop, overCassette = false)
        drawLed(c, playing)
    }

    /** Just the LED, for when the rest of the deck is already baked into the background. */
    fun drawLed(c: Canvas, playing: Boolean) {
        val d = ledDst ?: return
        c.drawBitmap((if (playing) ledOn else ledOff)!!, null, d, bmpPaint)
    }
}
