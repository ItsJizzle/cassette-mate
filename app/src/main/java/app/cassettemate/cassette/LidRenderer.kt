package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import app.cassettemate.cassette.Tape.H
import app.cassettemate.cassette.Tape.W
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The player lids: five doors in the spirit of 80s, 90s and early-00s personal players. Original designs, no real brands. */
enum class LidKind(val title: String) {
    SPORT("Sport ’89"), SLIM("Slim ’84"), STRIPE("Stripe ’86"), CLEAR("Clear ’97"), METAL("Metal ’02");
}

/**
 * A lid over the whole player face, hinged along the cassette's bottom edge (the side its openings face), with a
 * window onto the cassette. Drawn in the cassette's millimetres like the deck ([vw] × [vh], centred on the
 * cassette), baked once (front and inside), then swung each frame with a perspective map of its four corners.
 */
class LidRenderer(val kind: LidKind, private val vw: Float, private val vh: Float, private val pxPerMm: Float) {
    private val x0 = W / 2 - vw / 2
    private val y0 = H / 2 - vh / 2
    private val x1 = x0 + vw
    private val y1 = y0 + vh
    private val door = Path().apply { addRect(x0, y0, x1, y1, Path.Direction.CW) }

    private class Design(
        val win: Path, val tint: Int, val op: Float, val tab: Int, val latch: RectF,
        val body: Canvas.() -> Unit, val over: Canvas.() -> Unit,
    )

    private val d: Design = design()

    /** The OPEN latch, in millimetres: tapping it swings a shut lid open. */
    val latch: RectF get() = d.latch
    /** The colour of the CLOSE LID tab. */
    val tabColour: Int get() = d.tab

    private val wPx = ceil(vw * pxPerMm).toInt().coerceAtLeast(1)
    private val hPx = ceil(vh * pxPerMm).toInt().coerceAtLeast(1)
    private val front: Bitmap = bake { drawFront() }
    private val back: Bitmap = bake { drawInside() }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()
    private val src = floatArrayOf(0f, 0f, wPx.toFloat(), 0f, wPx.toFloat(), hPx.toFloat(), 0f, hPx.toFloat())
    private val dst = FloatArray(8)

    fun release() { front.recycle(); back.recycle() }

    private fun bake(block: Canvas.() -> Unit) = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply { scale(pxPerMm, pxPerMm); translate(-x0, -y0); block() }
    }

    /**
     * Draws the lid swung [deg] degrees about its hinge (0 = shut, negative = towards you; the mock-up opens it to
     * -104), seen from [persp] millimetres away, looking from the top centre of the screen (CSS perspective-origin 50% 0).
     * The canvas is in the cassette's millimetres.
     */
    fun draw(c: Canvas, deg: Float, persp: Float) {
        val a = Math.toRadians(deg.toDouble())
        val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
        val ox = W / 2; val oy = y0
        fun put(i: Int, x: Float, y: Float) {
            val dy = y - y1
            val yy = y1 + dy * ca
            val z = dy * sa
            val f = persp / (persp - z)
            dst[i] = ox + (x - ox) * f; dst[i + 1] = oy + (yy - oy) * f
        }
        val bmp: Bitmap
        if (ca >= 0f) {   // the outside faces you
            bmp = front; put(0, x0, y0); put(2, x1, y0); put(4, x1, y1); put(6, x0, y1)
        } else {          // past upright: the inside of the door
            bmp = back; put(0, x0, y1); put(2, x1, y1); put(4, x1, y0); put(6, x0, y0)
        }
        m.setPolyToPoly(src, 0, dst, 0, 4)
        val s = c.save()
        c.concat(m)
        c.drawBitmap(bmp, 0f, 0f, bmpPaint)
        c.restoreToCount(s)
    }

    /* ---------- drawing ---------- */

    private fun Canvas.drawFront() {
        val s0 = save()
        clipPath(door)
        save(); clipOutPath(d.win); d.body(this); restore()
        // the window: the door's own thickness throws a soft shadow onto the cassette, then tinted glass and its glare
        save(); clipPath(d.win)
        save(); translate(.35f, .6f); drawPath(d.win, stroke(black(.6f), 2.4f).blur(.7f)); restore()
        drawRect(x0, y0, x1, y1, fill(d.tint).alpha(d.op))
        drawRect(x0, y0, x1, y1, fill(linBox(x0, y0, vw, vh, 0f, 0f, 1f, .7f,
            .08f to white(0f), .3f to white(.2f), .38f to white(.04f), .5f to white(0f), .62f to white(.09f), .7f to white(0f))))
        restore()
        d.over(this)
        restoreToCount(s0)
        drawPath(rr(x0 + .25f, y0 + .25f, vw - .5f, vh - .5f, 1.2f),
            stroke(linBox(x0, y0, vw, vh, 0f, 0f, 1f, 1f, 0f to white(.55f), .5f to white(.08f), 1f to black(.5f)), .18f))
    }

    /** The inside of the door, seen as it swings past upright: plain plastic, the pressure spring, a label. */
    private fun Canvas.drawInside() {
        drawPath(door, fill(hex("#202125")))
        drawPath(door, stroke(white(.08f), .3f))
        drawPath(rr(6f, 4f, 88.4f, 55.8f, 3f), stroke(white(.06f), .6f))
        drawPath(Path().apply { moveTo(30f, 10f); quadTo(50.2f, 3f, 70.4f, 10f) }, stroke(hex("#b9bdc2"), .7f))
        txt("INSERT CASSETTE · SIDE A FACING OUT", 50.2f, 34f, 1.8f, white(.22f), anchor = Anchor.MIDDLE, ls = .5f)
    }

    private fun Canvas.txt(
        t: String, x: Float, y: Float, size: Float, colour: Int, weight: Int = 700, anchor: Anchor = Anchor.START,
        ls: Float = .35f, italic: Boolean = false,
    ) {
        val p = Paint(TEXT_FLAGS).apply {
            typeface = Typeface.create(Fonts.cond(weight), weight, italic)
            textSize = size; letterSpacing = ls / size; color = colour
            textAlign = when (anchor) { Anchor.START -> Paint.Align.LEFT; Anchor.MIDDLE -> Paint.Align.CENTER; Anchor.END -> Paint.Align.RIGHT }
        }
        drawText(t, x, y, p)
    }

    /** Cut into the surface: dark letters with a bright lower lip. */
    private fun Canvas.eng(t: String, x: Float, y: Float, size: Float, colour: Int, anchor: Anchor = Anchor.START, ls: Float = .35f) {
        txt(t, x, y + .08f, size, white(.55f), anchor = anchor, ls = ls)
        txt(t, x, y, size, colour, anchor = anchor, ls = ls)
    }

    private fun Canvas.screw(x: Float, y: Float, r: Float = 1.1f, hexHead: Boolean = false) = at(x, y) {
        drawCircle(0f, 0f, r * 1.45f, fill(black(.35f)))
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .35f, .3f, .5f, 0f to hex("#f2f3f4"), .6f to hex("#9a9da0"), 1f to hex("#505255"))))
        drawCircle(0f, 0f, r, stroke(black(.55f), .08f))
        if (hexHead) {
            drawPath(Path().apply {
                moveTo(r * .5f, 0f); lineTo(r * .25f, r * .43f); lineTo(-r * .25f, r * .43f)
                lineTo(-r * .5f, 0f); lineTo(-r * .25f, -r * .43f); lineTo(r * .25f, -r * .43f); close()
            }, fill(hex("#26272a")))
        } else {
            stroke(hex("#2a2b2e"), r * .22f).round().let { drawLine(-r * .6f, 0f, r * .6f, 0f, it); drawLine(0f, -r * .6f, 0f, r * .6f, it) }
        }
    }

    private fun Canvas.ridges(x: Float, y: Float, w: Float, h: Float, n: Int, col: Int = black(.45f), hi: Int = white(.3f)) {
        val a = stroke(col, .28f); val b = stroke(hi, .1f)
        for (i in 1..n) {
            val xx = x + w * i / (n + 1)
            drawLine(xx, y + h * .22f, xx, y + h * .78f, a)
            drawLine(xx + .2f, y + h * .22f, xx + .2f, y + h * .78f, b)
        }
    }

    /** An SVG radial gradient in bounding-box units over a non-square box: an ellipse. */
    private fun radBB(l: Float, t: Float, w: Float, h: Float, fx: Float, fy: Float, fr: Float, vararg stops: Pair<Float, Int>): Shader =
        RadialGradient(0f, 0f, 1f, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(fr * w, fr * h); postTranslate(l + fx * w, t + fy * h) })
        }

    private fun chrome(l: Float, t: Float, w: Float, h: Float) = linBox(l, t, w, h, 0f, 0f, 1f, 1f,
        0f to hex("#fafbfc"), .35f to hex("#8d939a"), .55f to hex("#eef1f4"), 1f to hex("#5a5f66"))

    private fun rubber(l: Float, t: Float, w: Float, h: Float) = radBB(l, t, w, h, .4f, .2f, 1f, 0f to hex("#55575c"), 1f to hex("#26272a"))

    /** Brushed metal running across, as a multiplied texture. */
    private fun brushAcross(alpha: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(Tiles.brush, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(26f / Tiles.brush.width, 26f / Tiles.brush.height); postRotate(90f) })
        }
        blendMode = BlendMode.MULTIPLY
        this.alpha = (alpha * 255).roundToInt()
    }

    private fun Canvas.speck(alpha: Float) = drawRect(x0, y0, x1, y1, pattern(Tiles.speck, 2.2f, BlendMode.OVERLAY, alpha))

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) =
        Path().apply { addOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW) }

    private fun design(): Design = when (kind) {
        // late-80s sports player: canary-yellow body, grey rubber bumper and window gasket, hex screws, a chunky rubber OPEN slide
        LidKind.SPORT -> Design(rr(14f, 13.4f, 72.4f, 27.6f, 7f), hex("#2a2a20"), .06f, hex("#f2c200"), RectF(73f, 52f, 94f, 59.4f),
            body = {
                drawRect(x0, y0, x1, y1, fill(linBox(x0, y0, vw, vh, 0f, 0f, .3f, 1f, 0f to hex("#ffe04a"), .55f to hex("#ffcc12"), 1f to hex("#f0b400"))))
                speck(.2f)
                for (i in 0..5) {
                    drawLine(5f, 50.6f + i * 1.75f, 25f, 50.6f + i * 1.75f, stroke(rgba(120, 80, 0, .45f), .55f).round())
                    drawLine(5f, 51f + i * 1.75f, 25f, 51f + i * 1.75f, stroke(white(.45f), .22f).round())
                }
                txt("SPORTS", 30.3f, 61.2f, 8f, white(.5f), 900, ls = .6f, italic = true)
                txt("SPORTS", 30f, 60.9f, 8f, rgba(140, 92, 0, .55f), 900, ls = .6f, italic = true)
                txt("WATER RESISTANT · AUTO REVERSE", 30.4f, 50.4f, 1.55f, rgba(90, 60, 0, .75f), ls = .42f)
            },
            over = {
                drawPath(rr(12.7f, 12.1f, 75f, 30.2f, 8.2f), stroke(rubber(12.7f, 12.1f, 75f, 30.2f), 2.6f))
                drawPath(rr(11.5f, 10.9f, 77.4f, 32.6f, 9.2f), stroke(white(.18f), .16f))
                drawPath(door, stroke(rubber(x0, y0, vw, vh), 3.6f))
                drawPath(rr(x0 + 2.7f, y0 + 2.7f, vw - 5.4f, vh - 5.4f, 2.4f), stroke(white(.22f), .14f))
                screw(8f, 8.2f, 1.15f, true); screw(92.4f, 8.2f, 1.15f, true); screw(8f, 46.6f, 1.15f, true); screw(92.4f, 46.6f, 1.15f, true)
                drawPath(rr(73f, 52f, 21f, 7.4f, 3.7f), fill(rubber(73f, 52f, 21f, 7.4f)))
                drawPath(rr(73f, 52f, 21f, 7.4f, 3.7f), stroke(black(.6f), .12f))
                drawPath(rr(73.3f, 52.25f, 20.4f, 3f, 1.5f), fill(white(.1f)))
                ridges(76f, 52f, 9f, 7.4f, 5, black(.6f), white(.18f))
                txt("OPEN ▸", 89.4f, 56.8f, 1.9f, hex("#f3c200"), anchor = Anchor.MIDDLE, ls = .25f)
            })

        // mid-80s slim player: brushed aluminium, black pinstripes, a slim smoked window over the reels, a tiny slide latch
        LidKind.SLIM -> Design(rr(16.4f, 19.2f, 67.6f, 16f, 8f), hex("#18202a"), .42f, hex("#c9ccd0"), RectF(80f, 1.6f, 93.4f, 6.4f),
            body = {
                drawRect(x0, y0, x1, y1, fill(linBox(x0, y0, vw, vh, 0f, 0f, 0f, 1f, 0f to hex("#f1f3f5"), .5f to hex("#c8cbcf"), 1f to hex("#a3a7ac"))))
                drawRect(x0, y0, x1, y1, brushAcross(.55f))
                drawLine(x0, 50.1f, x1, 50.1f, stroke(hex("#1b1c1f"), .45f))
                drawLine(x0, 51.3f, x1, 51.3f, stroke(hex("#1b1c1f"), .18f))
                drawLine(x0, 50.45f, x1, 50.45f, stroke(white(.7f), .08f))
                eng("STEREO CASSETTE PLAYER", 8f, 8.6f, 1.75f, rgba(28, 30, 34, .8f), ls = .55f)
                eng("AUTO REVERSE", 92.4f, 8.6f, 1.75f, rgba(28, 30, 34, .8f), Anchor.END, .55f)
                eng("METAL · CHROME · NORMAL", 8f, 57.4f, 1.55f, rgba(28, 30, 34, .7f), ls = .5f)
                drawRect(88.4f, 55.6f, 90.6f, 57.8f, fill(hex("#d4262a")))
            },
            over = {
                drawPath(rr(15.9f, 18.7f, 68.6f, 17f, 8.5f), stroke(chrome(15.9f, 18.7f, 68.6f, 17f), .55f))
                drawPath(rr(16.4f, 19.2f, 67.6f, 16f, 8f), stroke(black(.6f), .15f))
                drawPath(rr(80f, 1.6f, 13.4f, 4.8f, 1.1f), fill(hex("#9a9ea4")))
                drawPath(rr(80f, 1.6f, 13.4f, 4.8f, 1.1f), stroke(black(.55f), .1f))
                ridges(80f, 1.6f, 13.4f, 4.8f, 7, black(.5f), white(.6f))
                eng("◂ OPEN", 78.6f, 5f, 1.5f, rgba(28, 30, 34, .75f), Anchor.END, .35f)
            })

        // mid-80s budget player: black textured plastic, a big smoked window, a silver band with red/orange/yellow stripes
        LidKind.STRIPE -> Design(rr(9.4f, 8.4f, 81.6f, 38.4f, 2.6f), hex("#1c1c1e"), .3f, hex("#c5c8cc"), RectF(78.6f, 56.8f, 93.2f, 62.4f),
            body = {
                drawRect(x0, y0, x1, y1, fill(hex("#17181b")))
                speck(.5f)
                drawRect(x0, 49.4f, x1, y1, fill(lin(0f, 49.4f, 0f, y1, 0f to hex("#e2e4e7"), .5f to hex("#b6b9bd"), 1f to hex("#8e9195"))))
                drawRect(x0, 49.4f, x1, y1, brushAcross(.35f))
                drawLine(x0, 49.25f, x1, 49.25f, stroke(hex("#000000"), .35f))
                drawLine(x0, 49.6f, x1, 49.6f, stroke(white(.8f), .12f))
                drawRect(x0, 51.6f, 62f, 52.65f, fill(hex("#e0322a")))
                drawRect(x0, 53f, 62f, 54.05f, fill(hex("#f2941c")))
                drawRect(x0, 54.4f, 62f, 55.45f, fill(hex("#f5cf25")))
                txt("STEREO", 64.5f, 55f, 3.3f, hex("#d42a22"), 900, ls = .5f, italic = true)
                txt("AUTO REVERSE", 9.6f, 6f, 1.55f, hex("#c9cbcf"), ls = .6f)
                txt("CASSETTE PLAYER", 91f, 6f, 1.55f, hex("#c9cbcf"), anchor = Anchor.END, ls = .6f)
            },
            over = {
                drawPath(rr(8.9f, 7.9f, 82.6f, 39.4f, 3f), stroke(chrome(8.9f, 7.9f, 82.6f, 39.4f), .6f))
                drawPath(rr(78.6f, 56.8f, 14.6f, 5.6f, 1.2f), fill(hex("#1c1d20")))
                drawPath(rr(78.6f, 56.8f, 14.6f, 5.6f, 1.2f), stroke(black(.6f), .1f))
                ridges(78.6f, 56.8f, 6f, 5.6f, 3, white(.25f), black(.5f))
                txt("OPEN ▸", 89.2f, 60.2f, 1.7f, hex("#f0f1f2"), anchor = Anchor.MIDDLE, ls = .25f)
            })

        // late-90s see-through: the whole door is tinted clear plastic, frosted at the edge, with the springs and screw posts showing
        LidKind.CLEAR -> Design(Path(door), hex("#2f7ae0"), .3f, hex("#3f86e6"), RectF(x1 - 17f, y1 - 8.6f, x1 - 6f, y1 - 3.6f),
            body = {},
            over = {
                drawPath(door, stroke(rgba(220, 236, 255, .28f), 5.5f).blur(.7f))
                drawPath(rr(x0 + 3.2f, y0 + 3.2f, vw - 6.4f, vh - 6.4f, 2f), stroke(white(.3f), .12f))
                for ((x, y) in listOf(x0 + 4.4f to y0 + 4.4f, x1 - 4.4f to y0 + 4.4f, x0 + 4.4f to y1 - 4.4f, x1 - 4.4f to y1 - 4.4f)) {
                    drawCircle(x, y, 2.1f, fill(rgba(160, 200, 255, .28f)))
                    drawCircle(x, y, 2.1f, stroke(white(.35f), .12f))
                    screw(x, y, .9f)
                }
                drawPath(Path().apply { moveTo(36f, y1 - 1.6f); quadTo(50.2f, y1 - 6.5f, 64.4f, y1 - 1.6f) }, stroke(rgba(230, 236, 244, .75f), .55f))
                drawRoundRect(RectF(47f, y1 - 5.8f, 53.4f, y1 - 3.4f), .5f, .5f, fill(rgba(240, 244, 250, .55f)))
                txt("AUTO REVERSE", x0 + 8.6f, y0 + 5.2f, 1.6f, white(.55f), ls = .6f)
                txt("SEE-THROUGH", x1 - 8.6f, y0 + 5.2f, 1.6f, white(.55f), anchor = Anchor.END, ls = .6f)
                drawPath(rr(x1 - 17f, y1 - 8.6f, 11f, 5f, 2.5f), fill(hex("#2c66c4")))
                drawPath(rr(x1 - 17f, y1 - 8.6f, 11f, 5f, 2.5f), stroke(black(.4f), .1f))
                ridges(x1 - 17f, y1 - 8.6f, 11f, 5f, 5, black(.35f), white(.4f))
                txt("OPEN", x1 - 11.5f, y1 - 9.6f, 1.4f, white(.7f), anchor = Anchor.MIDDLE, ls = .3f)
            })

        // early-00s: pearly silver-blue metal, a deep-blue swoosh panel, an oval chrome-ringed window, small badges
        LidKind.METAL -> Design(ellipse(50.2f, 27.2f, 36f, 14f), hex("#163866"), .2f, hex("#9fb0c4"), RectF(87f, 49f, 97f, 57.6f),
            body = {
                drawRect(x0, y0, x1, y1, fill(linBox(x0, y0, vw, vh, 0f, 0f, 1f, 1f,
                    0f to hex("#e6ecf2"), .45f to hex("#b2c0cf"), .75f to hex("#8495ab"), 1f to hex("#c3cdd8"))))
                speck(.18f)
                val sw = Path().apply { moveTo(x1, y0); lineTo(80f, y0); cubicTo(93f, 16f, 82f, 42f, 99f, y1); lineTo(x1, y1); close() }
                drawPath(sw, fill(linBox(80f, y0, x1 - 80f, vh, 0f, 0f, 1f, 1f, 0f to hex("#3a6cb0"), 1f to hex("#16325e"))))
                drawPath(Path().apply { moveTo(80f, y0); cubicTo(93f, 16f, 82f, 42f, 99f, y1) }, stroke(white(.6f), .25f))
                drawRect(x0, y0, x1, y1, fill(radBB(x0, y0, vw, vh, .35f, 0f, .7f, 0f to white(.55f), 1f to white(0f))))
                txt("⟲ AUTO REVERSE", 12f, 51.6f, 1.7f, hex("#1d3a66"), ls = .45f)
                drawPath(rr(12f, 54.2f, 17.6f, 3.8f, 1.9f), fill(hex("#1d3a66")))
                txt("BASS BOOST", 20.8f, 56.8f, 1.7f, hex("#e8eef6"), anchor = Anchor.MIDDLE, ls = .4f)
            },
            over = {
                drawPath(ellipse(50.2f, 27.2f, 36f, 14f), stroke(chrome(14.2f, 13.2f, 72f, 28f), 1.1f))
                drawPath(ellipse(50.2f, 27.2f, 36.8f, 14.8f), stroke(black(.35f), .15f))
                drawOval(RectF(87.4f, 51.9f, 96.6f, 57.3f), fill(chrome(87.4f, 51.9f, 9.2f, 5.4f)))
                drawOval(RectF(87.4f, 51.9f, 96.6f, 57.3f), stroke(black(.45f), .1f))
                drawOval(RectF(88.6f, 52.7f, 95.4f, 55.5f), fill(white(.35f)))
                txt("OPEN", 92f, 50.6f, 1.5f, hex("#e8eef6"), anchor = Anchor.MIDDLE, ls = .35f)
            })
    }
}
