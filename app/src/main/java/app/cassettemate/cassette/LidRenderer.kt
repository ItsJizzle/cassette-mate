package app.cassettemate.cassette

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import app.cassettemate.cassette.Tape.H
import app.cassettemate.cassette.Tape.W
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The player lids, oldest first: doors in the spirit of 80s and 90s personal players, with our own names on them.
 * Most are [picture]s lit ahead of time (assets/lids, made by tools/lids); the rest are drawn here.
 */
enum class LidKind(
    val title: String, val picture: String? = null,
    /** For a picture lid on a bigger door: the width kept as drawn at the left and right edges, and the band inside it that stretches. In mm. */
    val edgeX: Float = 3f, val bandX: Float = 1.7f,
    /** The same at the top and bottom, where the lettering and latch sit closer to the edge, so the band is thinner and nearer it. */
    val edgeY: Float = 1.8f, val bandY: Float = 2.2f,
) {
    SILVER("Silver ’83", "silver"), CREAM("Cream ’84", "cream"), SLIM("Slim ’84"), RED("Red ’85", "red"),
    STRIPE("Stripe ’86"), BLACK("Black ’89", "black"), SPLASH("Splash ’90", "splash"), SPORTS("Sports ’91", "sports"),
    CURVE("Curve ’96", "curve"), CLEAR("Clear ’97"), SLOT("Slot ’98", "slot");

    companion object {
        /**
         * The saved choice, or null for no lid: [name] if it has been saved by name, otherwise the [number] earlier
         * versions saved (0 off, then Sport, Slim, Stripe, Clear, Metal; the two that are gone get their nearest).
         */
        fun saved(name: String?, number: Int): LidKind? =
            if (name != null) entries.find { it.name == name }
            else listOf(null, SPLASH, SLIM, STRIPE, CLEAR, SLOT).getOrNull(number)
    }
}

/**
 * A lid over the whole player face, hinged along the cassette's bottom edge (the side its openings face), with a
 * window onto the cassette. Drawn in the cassette's millimetres like the deck ([vw] × [vh], centred on the
 * cassette), baked or loaded once (front and inside), then swung each frame with a perspective map of its four corners.
 */
class LidRenderer(
    val kind: LidKind, private val vw: Float, private val vh: Float, private val pxPerMm: Float, assets: AssetManager,
) {
    private val x0 = W / 2 - vw / 2
    private val y0 = H / 2 - vh / 2
    private val x1 = x0 + vw
    private val y1 = y0 + vh
    private val door = Path().apply { addRect(x0, y0, x1, y1, Path.Direction.CW) }

    private class Design(
        val win: Path, val tint: Int, val op: Float, val tab: Int, val latch: RectF,
        val body: Canvas.() -> Unit, val over: Canvas.() -> Unit,
    )

    /** How the lit picture (1:1 in millimetres, centred on the cassette) meets a door bigger than it, one axis each. */
    private val axisX = PictureAxis(vw, PICTURE_W, kind.edgeX, kind.bandX)
    private val axisY = PictureAxis(vh, PICTURE_H, kind.edgeY, kind.bandY)

    private val d: Design = design()

    /** The OPEN latch, in millimetres: tapping it swings a shut lid open. */
    val latch: RectF get() = d.latch
    /** The colour of the CLOSE LID tab. */
    val tabColour: Int get() = d.tab

    private val wPx = ceil(vw * pxPerMm).toInt().coerceAtLeast(1)
    private val hPx = ceil(vh * pxPerMm).toInt().coerceAtLeast(1)
    private val front: Bitmap = kind.picture?.let { name ->
        // its own size, whatever the screen's; laid over the door by [laidOver] (never stretched all through)
        assets.open("lids/$name.webp").use { BitmapFactory.decodeStream(it) }.apply { density = Bitmap.DENSITY_NONE }
            .let { pic -> laidOver(pic).also { pic.recycle() } }
    } ?: bake { drawFront() }
    private val back: Bitmap = bake { drawInside() }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()
    private val src = FloatArray(8)
    private val dst = FloatArray(8)

    fun release() { front.recycle(); back.recycle() }

    /**
     * The picture on a door of this screen's size: the picture's own millimetres kept as they are, centred, so the
     * window stays the cassette's size and its lettering isn't squashed. A door bigger than the picture (a longer
     * screen, or a squarer one) has the difference made up in a thin band just inside each edge, stretched, with the
     * edge itself and the corners as they were.
     */
    private fun laidOver(pic: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val picPx = pic.width / PICTURE_W                 // picture pixels to a millimetre
        val toPx = pxPerMm
        val xs = axisX.breaks(); val ys = axisY.breaks()
        val src = android.graphics.Rect(); val dst = android.graphics.Rect()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)   // (its own: this runs before the class's [bmpPaint] exists)
        for (j in 0 until ys.size - 1) for (i in 0 until xs.size - 1) {
            src.set((xs[i] * picPx).roundToInt(), (ys[j] * picPx).roundToInt(), (xs[i + 1] * picPx).roundToInt(), (ys[j + 1] * picPx).roundToInt())
            // whole pixels, so neighbouring pieces meet with no hairline between them
            dst.set((axisX.map(xs[i]) * toPx).roundToInt(), (axisY.map(ys[j]) * toPx).roundToInt(),
                (axisX.map(xs[i + 1]) * toPx).roundToInt(), (axisY.map(ys[j + 1]) * toPx).roundToInt())
            if (src.width() > 0 && src.height() > 0 && dst.width() > 0 && dst.height() > 0) c.drawBitmap(pic, src, dst, paint)
        }
        return out
    }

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
        val bw = bmp.width.toFloat(); val bh = bmp.height.toFloat()
        src[2] = bw; src[4] = bw; src[5] = bh; src[7] = bh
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

    private fun Canvas.screw(x: Float, y: Float, r: Float) = at(x, y) {
        drawCircle(0f, 0f, r * 1.45f, fill(black(.35f)))
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .35f, .3f, .5f, 0f to hex("#f2f3f4"), .6f to hex("#9a9da0"), 1f to hex("#505255"))))
        drawCircle(0f, 0f, r, stroke(black(.55f), .08f))
        stroke(hex("#2a2b2e"), r * .22f).round().let { drawLine(-r * .6f, 0f, r * .6f, 0f, it); drawLine(0f, -r * .6f, 0f, r * .6f, it) }
    }

    private fun Canvas.ridges(x: Float, y: Float, w: Float, h: Float, n: Int, col: Int = black(.45f), hi: Int = white(.3f)) {
        val a = stroke(col, .28f); val b = stroke(hi, .1f)
        for (i in 1..n) {
            val xx = x + w * i / (n + 1)
            drawLine(xx, y + h * .22f, xx, y + h * .78f, a)
            drawLine(xx + .2f, y + h * .22f, xx + .2f, y + h * .78f, b)
        }
    }

    private fun chrome(l: Float, t: Float, w: Float, h: Float) = linBox(l, t, w, h, 0f, 0f, 1f, 1f,
        0f to hex("#fafbfc"), .35f to hex("#8d939a"), .55f to hex("#eef1f4"), 1f to hex("#5a5f66"))

    /** Brushed metal running across, as a multiplied texture. */
    private fun brushAcross(alpha: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(Tiles.brush, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(26f / Tiles.brush.width, 26f / Tiles.brush.height); postRotate(90f) })
        }
        blendMode = BlendMode.MULTIPLY
        this.alpha = (alpha * 255).roundToInt()
    }

    private fun Canvas.speck(alpha: Float) = drawRect(x0, y0, x1, y1, pattern(Tiles.speck, 2.2f, BlendMode.OVERLAY, alpha))

    /** A picture lid: only its latch and tab to know, the latch given as the picture has it, on the R4's screen. */
    private fun pictured(tab: Int, l: Float, t: Float, r: Float, b: Float): Design {
        fun x(v: Float) = x0 + axisX.map(v - (W / 2 - PICTURE_W / 2))
        fun y(v: Float) = y0 + axisY.map(v - (H / 2 - PICTURE_H / 2))
        return Design(Path(), 0, 0f, tab, RectF(x(l), y(t), x(r), y(b)), {}, {})
    }

    private fun design(): Design = when (kind) {
        LidKind.SILVER -> pictured(hex("#c4bfb2"), 1.6f, 50.6f, 19.4f, 55.8f)
        LidKind.CREAM -> pictured(hex("#e6e0ce"), 96f, 3f, 104f, 7.2f)
        LidKind.RED -> pictured(hex("#cf2418"), 6f, 57.6f, 22f, 62.8f)
        LidKind.BLACK -> pictured(hex("#8d9096"), -5f, 60.2f, 11f, 64.2f)
        LidKind.SPLASH -> pictured(hex("#f2b705"), 90.9f, 53f, 105.3f, 62.6f)
        LidKind.SPORTS -> pictured(hex("#f2b705"), 13f, 3.2f, 30f, 7.6f)
        LidKind.CURVE -> pictured(hex("#8a8d91"), 99f, 15f, 107f, 37f)
        LidKind.SLOT -> pictured(hex("#b9b8b4"), 86.4f, 6.2f, 104.2f, 11.6f)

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
    }
}

/** The screen the picture lids were made for (1334 × 750 at the R4's scale), in millimetres. */
private const val PICTURE_W = 1334f / 11.172529f
private const val PICTURE_H = 750f / 11.172529f

/**
 * One direction of a lit picture ([pic] millimetres across) laid on a door [door] millimetres across.
 * [edge] at each end is kept as it is; just inside it a plain [band] takes up the difference (half each side),
 * stretched. Smaller doors are cropped evenly instead. [map] turns a place in the picture into a place on the door.
 */
internal class PictureAxis(private val door: Float, private val pic: Float, private val edge: Float, private val band: Float) {
    private val extra = door - pic

    /** Where the picture is cut into pieces: the kept ends, the bands, and the middle. */
    fun breaks(): FloatArray =
        if (extra <= 0f) floatArrayOf(0f, pic) else floatArrayOf(0f, edge, edge + band, pic - edge - band, pic - edge, pic)

    fun map(v: Float): Float {
        if (extra <= 0f) return v + extra / 2
        val grow = (band + extra / 2) / band
        return when {
            v <= edge -> v
            v <= edge + band -> edge + (v - edge) * grow
            v <= pic - edge - band -> v + extra / 2
            v <= pic - edge -> pic - edge - band + extra / 2 + (v - (pic - edge - band)) * grow
            else -> v + extra
        }
    }
}
