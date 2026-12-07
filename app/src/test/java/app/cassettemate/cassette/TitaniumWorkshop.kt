package app.cassettemate.cassette

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.cassettemate.cassette.Tape.H
import app.cassettemate.cassette.Tape.HUB_L
import app.cassettemate.cassette.Tape.HUB_R
import app.cassettemate.cassette.Tape.HUB_Y
import app.cassettemate.cassette.Tape.W
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Second round of deck beds: quiet titanium-coloured mechanisms, from photos of real decks, with a lamp that glows
 * behind the tape window while playing. Local only: ./gradlew testDebugUnitTest -Prenders --tests '*Titanium*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TitaniumWorkshop {
    private val covers = System.getProperty("covers")?.let(::File)
    private val out = System.getProperty("renders")?.let { File(it, "titanium") }

    private class View(val s: Float) {
        val vw = 1334f / s; val vh = 750f / s
        val x0 = W / 2 - vw / 2; val y0 = H / 2 - vh / 2
        val x1 = x0 + vw; val y1 = y0 + vh
        private val margin = -x0                  // from the screen's edge to the cassette
        val side = (margin - 1.8f).coerceAtMost(11f)
        val gl = -1.8f - side / 2
        val gr = W - gl
    }

    private enum class Deck(val title: String, val note: String) {
        SATIN("1  SATIN", "brushed plate, chrome spindle seats, lamp slot"),
        CHASSIS("2  CHASSIS", "pressed metal, levers and springs, lit window"),
        GUNMETAL("3  GUNMETAL", "darker, dimpled plate, black spindles"),
    }

    // ---------------------------------------------------------------- metal
    private fun chrome(l: Float, r: Float) =
        lin(l, 0f, r, 0f, 0f to hex("#55534f"), .3f to hex("#efece5"), .55f to hex("#97938c"), .75f to hex("#d8d4cc"), 1f to hex("#46443f"))

    private val dimple: Bitmap by lazy {
        Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                drawColor(rgba(128, 128, 128, 1f))
                for ((x, y) in listOf(6f to 6f, 18f to 18f)) {
                    drawCircle(x + 1f, y + 1f, 4.2f, fill(white(.55f)))
                    drawCircle(x - .7f, y - .7f, 4.2f, fill(black(.55f)))
                    drawCircle(x, y, 3.6f, fill(rgba(128, 128, 128, 1f)))
                }
            }
        }
    }

    private fun Canvas.brushed(p: Path, l: Float, t: Float, w: Float, h: Float, top: String, mid: String, low: String, grain: Float = .75f) {
        drawPath(p, fill(linBox(l, t, w, h, 0f, 0f, .25f, 1f, 0f to hex(top), .5f to hex(mid), 1f to hex(low))))
        drawPath(p, pattern(Tiles.brush, 36f, BlendMode.SOFT_LIGHT, grain))
    }

    private fun Canvas.screw(x: Float, y: Float, r: Float, turn: Float) = at(x, y, turn) {
        drawCircle(0f, 0f, r * 1.45f, fill(rad(0f, 0f, r * 1.45f, .6f to black(.55f), 1f to black(0f))))
        drawCircle(0f, 0f, r * 1.18f, stroke(white(.3f), .14f))
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .35f, .3f, .6f, 0f to hex("#e9e6df"), .6f to hex("#a29e96"), 1f to hex("#55524c"))))
        stroke(hex("#2c2a26"), r * .24f).round().let { drawLine(-r * .55f, 0f, r * .55f, 0f, it); drawLine(0f, -r * .55f, 0f, r * .55f, it) }
    }

    private fun Canvas.engrave(t: String, x: Float, y: Float, size: Float, rot: Float = 0f) = at(x, y, rot) {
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

    /** The pocket the cassette sits in, cut into the plate. */
    private fun Canvas.bay(wallTop: String, wallLow: String, floor: Canvas.(Path) -> Unit, details: Canvas.() -> Unit) {
        val lip = rr(-1.5f, -1.5f, W + 3f, H + 3f, 3.8f)
        at(0f, .3f) { drawPath(lip, stroke(white(.55f), .3f)) }
        drawPath(lip, fill(linBox(-1.5f, -1.5f, W + 3f, H + 3f, .2f, 0f, .6f, 1f, 0f to hex(wallTop), 1f to hex(wallLow))))
        val f = rr(-.8f, -.8f, W + 1.6f, H + 1.6f, 3.4f)
        floor(f)
        val s = save(); clipPath(f)
        details()
        drawPath(f, stroke(black(.6f), 1.8f).blur(.9f))
        restoreToCount(s)
    }

    /** The spindle as it stands in an empty deck. */
    private fun Canvas.spindle(x: Float, y: Float, body: Int) {
        drawCircle(x + .9f, y + 1.3f, 4f, fill(black(.5f)).blur(1f))
        drawCircle(x, y, 3.7f, fill(radBox(x, y, 3.7f, .35f, .3f, .75f, 0f to hex("#8d8a85"), .35f to body, 1f to hex("#0b0b0a"))))
        for (k in 0..2) at(x, y, k * 120f + 20f) { drawRoundRect(-.7f, -5.2f, .7f, -2.8f, .4f, .4f, fill(body)); drawLine(-.35f, -5f, -.35f, -3.2f, stroke(white(.25f), .2f)) }
        drawCircle(x, y, 1.9f, fill(radBox(x, y, 1.9f, .35f, .3f, .7f, 0f to hex("#f1eee8"), .55f to hex("#8f8b84"), 1f to hex("#34322e"))))
        drawCircle(x, y, .55f, fill(hex("#1b1a18")))
    }

    private fun Canvas.slotLamp(l: Float, t: Float, w: Float, h: Float, on: Boolean) {
        hollow(rr(l - .5f, t - .5f, w + 1f, h + 1f, (h + 1f) / 2), depth = .3f)
        val p = rr(l, t, w, h, h / 2)
        if (on) drawPath(p, fill(hex("#ffb347")).blur(1.6f))
        drawPath(p, fill(lin(0f, t, 0f, t + h, 0f to hex(if (on) "#ffd488" else "#5a4426"), .5f to hex(if (on) "#fff2cf" else "#7a5c32"), 1f to hex(if (on) "#ffb347" else "#43321c"))))
    }

    /** The works along the bottom: a dark cavity with the head, guides, pinch rollers and capstan pins. */
    private fun Canvas.transport() {
        val cavity = Path().apply {
            moveTo(15f, H + 30f); lineTo(15f, 59.2f); quadTo(15f, 57.4f, 17f, 57.4f); lineTo(83.4f, 57.4f)
            quadTo(85.4f, 57.4f, 85.4f, 59.2f); lineTo(85.4f, H + 30f); close()
        }
        hollow(cavity, "#12110f", .9f)
        // tape guides and the springs behind the rollers
        for (x in listOf(41.5f, 58.9f)) { drawPath(rr(x - 1f, 59.2f, 2f, 7f, .5f), fill(chrome(x - 1f, x + 1f))); drawRect(x - .45f, 59.2f, x + .45f, 60.8f, fill(hex("#100f0e"))) }
        for ((x, d) in listOf(34f to -1f, 66.4f to 1f)) {
            drawPath(Path().apply { moveTo(x, 61f); lineTo(x + d * 6f, 66.4f); lineTo(x + d * 4f, 68.4f); lineTo(x - d * 2f, 63f); close() }, fill(chrome(x - 6f, x + 6f)))
            for (i in 0..5) drawCircle(x + d * (5.6f + i * .8f), 66.6f - i * .2f, .6f, stroke(hex("#c3bfb7"), .2f))
        }
        // the head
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
        drawLine(20f, 59.5f, 80.4f, 59.5f, stroke(hex("#5a3a22"), .4f))
        for (x in listOf(26.4f, 74f)) {
            drawCircle(x, 60.6f, .9f, fill(chrome(x - .9f, x + .9f))); drawCircle(x - .22f, 60.36f, .24f, fill(white(.85f)))
        }
    }

    // ---------------------------------------------------------------- the three beds
    private fun Canvas.plate(v: View, top: String, mid: String, low: String, grain: Float) {
        brushed(Path().apply { addRect(v.x0, v.y0, v.x1, v.y1, Path.Direction.CW) }, v.x0, v.y0, v.vw, v.vh, top, mid, low, grain)
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(rad(W * .2f, -8f, v.vw * .8f, 0f to white(.2f), 1f to white(0f))))
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(rad(W / 2, H / 2, v.vw * .66f, .65f to black(0f), 1f to black(.35f))))
    }

    private fun Canvas.satin(v: View, on: Boolean) {
        plate(v, "#c9c4ba", "#a7a299", "#85817a", .8f)
        bay("#3d3a35", "#a9a49b", { brushed(it, 0f, 0f, W, H, "#b6b1a8", "#a09b92", "#807c74") }) {
            // one long machined seat joining the two spindles, as on the silver deck
            val seat = stadium(HUB_L, HUB_R, HUB_Y, 12.5f)
            drawPath(seat, stroke(black(.28f), .35f)); at(0f, .4f) { drawPath(seat, stroke(white(.45f), .25f)) }
            for (x in listOf(HUB_L, HUB_R)) {
                drawCircle(x + .5f, HUB_Y + .9f, 8.6f, fill(black(.4f)).blur(1f))
                drawCircle(x, HUB_Y, 8.4f, fill(linBox(x - 8.4f, HUB_Y - 8.4f, 16.8f, 16.8f, .1f, 0f, .8f, 1f, 0f to hex("#f4f1ea"), .35f to hex("#a5a199"), .65f to hex("#dedad2"), 1f to hex("#6b6760"))))
                var r = 8f; while (r > 5.6f) { drawCircle(x, HUB_Y, r, stroke(black(.1f), .12f)); r -= .55f }
                hollow(circle(x, HUB_Y, 5.6f), "#26241f", .6f)
            }
            slotLamp(41.8f, 25.8f, 16.8f, 2.8f, on)
            hollow(circle(14f, 41f, 1.4f)); hollow(circle(36f, 48f, 1.7f)); drawCircle(36f, 48f, .8f, fill(chrome(35.2f, 36.8f)))
            engrave("AUTOMATIC  CrO₂  TAPE SELECTOR", W / 2, 43.5f, 2.2f)
            screw(6.5f, 12f, 1.5f, 20f); screw(W - 6.5f, 12f, 1.5f, 65f)
            transport()
        }
    }

    private fun Canvas.chassis(v: View, on: Boolean) {
        plate(v, "#b7b4ac", "#97948d", "#74716b", .55f)
        bay("#35332f", "#9b978f", { brushed(it, 0f, 0f, W, H, "#a9a69e", "#8f8c85", "#6f6c66", .5f) }) {
            fun press(p: Path) { at(.3f, .4f) { drawPath(p, stroke(black(.35f), .9f)) }; at(-.2f, -.3f) { drawPath(p, stroke(white(.45f), .6f)) }; drawPath(p, stroke(hex("#97948c"), .5f)) }
            press(rr(4f, 4f, W - 8f, 40f, 4f))
            press(Path().apply { moveTo(4f, 50f); lineTo(24f, 50f); lineTo(30f, 54f); lineTo(70f, 54f); lineTo(76f, 50f); lineTo(W - 4f, 50f) })
            for ((x, y) in listOf(50f to 10f, 11f to 36f, 89f to 36f)) hollow(circle(x, y, 2.2f))
            hollow(rr(14f, 8f, 12f, 3.6f, 1.8f)); hollow(rr(74f, 8f, 12f, 3.6f, 1.8f))
            hollow(rr(40f, 38f, 20.4f, 5f, 2.5f))
            for (x in listOf(HUB_L, HUB_R)) {
                hollow(circle(x, HUB_Y, 8f), "#201f1c", .8f)
                drawCircle(x, HUB_Y, 8.4f, stroke(chrome(x - 8.4f, x + 8.4f), .8f))
            }
            // the lit window between the spindles, with its two dark bars
            val win = rr(42.4f, 22.4f, 15.6f, 9.6f, .9f)
            hollow(rr(41.6f, 21.6f, 17.2f, 11.2f, 1.3f), depth = .3f)
            if (on) drawPath(win, fill(hex("#ffb869")).blur(1.8f))
            drawPath(win, fill(rad(50.2f, 27.2f, 10f, 0f to hex(if (on) "#fff1d4" else "#8a7458"), .6f to hex(if (on) "#ffd096" else "#6d5a43"), 1f to hex(if (on) "#f09a52" else "#4a3d2e"))))
            for (x in listOf(44.4f, 55.2f)) drawRect(x, 23.8f, x + .8f, 30.6f, fill(black(.55f)))
            lever(20f, 46f, 40f, 50.5f); lever(80f, 46f, 62f, 50.5f)
            spring(30f, 38.4f, 39.4f, 38.4f); spring(61f, 38.4f, 70.4f, 38.4f)
            screw(7f, 7f, 1.5f, 10f); screw(W - 7f, 7f, 1.5f, 55f); screw(50f, 49f, 1.4f, 35f)
            transport()
        }
    }

    private fun Canvas.lever(px: Float, py: Float, ex: Float, ey: Float) {
        val p = Path().apply { moveTo(px, py); lineTo(ex, ey) }
        at(.4f, .7f) { drawPath(p, stroke(black(.45f), 3f).blur(.5f).round()) }
        drawPath(p, stroke(lin(0f, py - 1.5f, 0f, ey + 1.5f, 0f to hex("#e3e0d8"), 1f to hex("#77736c")), 2.8f).round())
        drawCircle(px, py, 2f, fill(chrome(px - 2f, px + 2f))); screw(px, py, .9f, 30f)
        drawCircle(ex, ey, .9f, fill(hex("#2b2a27")))
    }

    private fun Canvas.spring(x1: Float, y1: Float, x2: Float, y2: Float) {
        drawLine(x1, y1, x2, y2, stroke(black(.35f), .3f))
        var x = x1 + 1.5f
        while (x < x2 - 1.5f) { drawOval(RectF(x - .5f, y1 - 1.1f, x + .5f, y1 + 1.1f), stroke(hex("#d9d5cc"), .24f)); x += .7f }
        for (x3 in listOf(x1, x2)) drawCircle(x3, y1, .8f, fill(chrome(x3 - .8f, x3 + .8f)))
    }

    private fun Canvas.gunmetal(v: View, on: Boolean) {
        plate(v, "#8b8984", "#6a6864", "#4b4a47", .6f)
        bay("#151413", "#6d6b66", { drawPath(it, fill(linBox(0f, 0f, W, H, 0f, 0f, .3f, 1f, 0f to hex("#8f8d88"), 1f to hex("#5c5b57")))) }) {
            val face = rr(9f, 5f, W - 18f, 47f, 2f)
            at(.5f, .8f) { drawPath(face, fill(black(.5f)).blur(.8f)) }
            drawPath(face, fill(linBox(9f, 5f, W - 18f, 47f, 0f, 0f, .3f, 1f, 0f to hex("#a19e98"), 1f to hex("#75736e"))))
            drawPath(face, pattern(dimple, 2.1f, BlendMode.HARD_LIGHT, .6f))
            drawPath(face, stroke(white(.35f), .2f))
            hollow(rr(45f, 6.5f, 10.4f, 6f, .8f))
            for (x in listOf(HUB_L, HUB_R)) { hollow(circle(x, HUB_Y, 6.8f), "#0a0a09", .9f); drawCircle(x, HUB_Y, 7.2f, stroke(black(.5f), .7f)); drawCircle(x, HUB_Y, 7.7f, stroke(white(.28f), .22f)) }
            slotLamp(42f, 26f, 16.4f, 2.4f, on)
            hollow(circle(50.2f, 44f, 1.5f))
            screw(13f, 47.5f, 1.2f, 25f); screw(W - 13f, 47.5f, 1.2f, 70f)
            transport()
        }
    }

    /** What stands either side of the cassette. Quiet: a holder, a screw or two, a little engraving. */
    private fun Canvas.sides(v: View, d: Deck) {
        for ((cx, dir) in listOf(v.gl to 1f, v.gr to -1f)) {
            val w = v.side * .62f
            when (d) {
                Deck.SATIN -> {
                    // black moulded cassette guides low down, as on the real decks
                    val inner = if (dir > 0) -1.8f else W + 1.8f
                    val block = Path().apply {
                        moveTo(inner, 34f); lineTo(inner - dir * w * .55f, 34f); lineTo(inner - dir * w, 41f); lineTo(inner - dir * w, 58f)
                        quadTo(inner - dir * w, 59.6f, inner - dir * (w - 1.6f), 59.6f); lineTo(inner, 59.6f); close()
                    }
                    at(.6f, .9f) { drawPath(block, fill(black(.5f)).blur(.8f)) }
                    drawPath(block, fill(linBox(inner - w, 34f, w * 2, 26f, 0f, 0f, 1f, 1f, 0f to hex("#4a4845"), .5f to hex("#1f1e1c"), 1f to hex("#0f0f0e"))))
                    drawPath(block, stroke(white(.18f), .18f))
                    screw(cx, 8f, 1.25f, if (dir > 0) 15f else 58f)
                    engrave(if (dir > 0) "AUTO REVERSE" else "STEREO CASSETTE DECK", cx, 21f, 1.55f, -90f)
                }
                Deck.CHASSIS -> {
                    screw(cx, 7f, 1.2f, 20f); screw(cx, H - 5f, 1.2f, 75f)
                    hollow(rr(cx - 1.1f, 13f, 2.2f, 11f, 1.1f))
                    drawCircle(cx, 15.5f, 1.5f, fill(chrome(cx - 1.5f, cx + 1.5f))); drawCircle(cx, 15.5f, .55f, fill(hex("#2b2a27")))
                    val arm = rr(cx - w * .34f, 28f, w * .68f, 24f, w * .3f)
                    at(.5f, .8f) { drawPath(arm, fill(black(.45f)).blur(.7f)) }
                    brushed(arm, cx - w / 2, 28f, w, 24f, "#d2cec6", "#a8a49c", "#827e77", .6f)
                    drawPath(arm, stroke(black(.35f), .14f))
                    screw(cx, 32f, 1f, 40f)
                    drawCircle(cx, 47.5f, 1.7f, fill(radBox(cx, 47.5f, 1.7f, .35f, .3f, .7f, 0f to hex("#f2efe6"), 1f to hex("#a49f90"))))
                    drawCircle(cx, 47.5f, .6f, fill(hex("#3a372f")))
                }
                Deck.GUNMETAL -> {
                    val rail = rr(cx - w / 2, 6f, w, H - 12f, 1.4f)
                    at(.5f, .8f) { drawPath(rail, fill(black(.5f)).blur(.8f)) }
                    brushed(rail, cx - w / 2, 6f, w, H - 12f, "#8f8c86", "#716f6a", "#55534f", .7f)
                    drawPath(rail, stroke(white(.25f), .16f))
                    screw(cx, 9.6f, 1f, 30f); screw(cx, H - 9.6f, 1f, 80f)
                    engrave(if (dir > 0) "AUTO REVERSE" else "NORMAL · CrO₂ · METAL", cx, H / 2, 1.45f, -90f)
                }
            }
        }
    }

    // ---------------------------------------------------------------- the lamp, and the spindle seen in a hub
    private val window get() = rr(40f, 21.9f, 20.4f, 10.6f, .8f)

    /** The light behind the tape: drawn over the cassette's back half and under the tape, so the packs stand against it. */
    private fun Canvas.lampBehind(clear: Boolean) {
        val s = save()
        if (!clear) clipPath(window)
        drawCircle(50.2f, 27.2f, if (clear) 30f else 14f, fill(rad(50.2f, 27.2f, if (clear) 30f else 14f,
            0f to rgba(255, 230, 180, if (clear) .85f else 1f), .3f to rgba(255, 178, 84, if (clear) .55f else .92f), 1f to rgba(190, 96, 20, if (clear) 0f else .35f))))
        restoreToCount(s)
    }

    /** And its soft spill over the window and the plastic round it. */
    private fun Canvas.lampBloom() {
        drawCircle(50.2f, 27.2f, 17f, fill(rad(50.2f, 27.2f, 17f, 0f to rgba(255, 168, 70, .3f), .5f to rgba(255, 150, 50, .13f), 1f to rgba(255, 140, 40, 0f))).apply { blendMode = BlendMode.SCREEN })
        drawPath(window, stroke(rgba(255, 186, 100, .55f), .7f).blur(.6f))
    }

    private fun Canvas.tips(turnL: Float, turnR: Float) {
        for ((x, turn) in listOf(HUB_L to turnL, HUB_R to turnR)) at(x, HUB_Y, turn) {
            for (k in 0..2) at(0f, 0f, k * 120f) { drawRoundRect(-.55f, -3.7f, .55f, -1.8f, .3f, .3f, fill(hex("#57544e"))); drawLine(-.25f, -3.5f, -.25f, -2.2f, stroke(white(.25f), .15f)) }
            drawCircle(.35f, .5f, 2.3f, fill(black(.55f)).blur(.4f))
            drawCircle(0f, 0f, 2.25f, fill(radBox(0f, 0f, 2.25f, .35f, .3f, .7f, 0f to hex("#f4f1ea"), .5f to hex("#a29e96"), 1f to hex("#3d3b36"))))
            drawCircle(0f, 0f, .7f, fill(hex("#211f1c")))
        }
    }

    // ---------------------------------------------------------------- output
    private fun Canvas.bed(d: Deck, v: View, on: Boolean) = when (d) {
        Deck.SATIN -> satin(v, on)
        Deck.CHASSIS -> chassis(v, on)
        Deck.GUNMETAL -> gunmetal(v, on)
    }

    private val headWindow = Path().apply {
        addRect(44.4f, 58.2f, 56f, 64.6f, Path.Direction.CW)
        addRect(31.8f, 59.6f, 36.2f, 64.6f, Path.Direction.CW)
        addRect(64.2f, 59.6f, 68.6f, 64.6f, Path.Direction.CW)
        addRect(0f, H, W, H + 40f, Path.Direction.CW)
    }

    /** One screen: [look] null is the empty deck, as it shows while a tape is on its way in. */
    private fun screen(d: Deck, v: View, look: CassetteLook?, on: Boolean, pos: Long = 84_000): Bitmap {
        val b = Bitmap.createBitmap(1334, 750, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            scale(v.s, v.s); translate(-v.x0, -v.y0)
            bed(d, v, on && look == null)
            sides(v, d)
            if (look == null) {
                for (x in listOf(HUB_L, HUB_R)) spindle(x, HUB_Y, hex("#1d1c1a"))
                return@apply
            }
            // the cassette's shadow on the plate
            drawPath(rr(.5f, 1.2f, W, H, 3.4f), fill(black(.6f)).blur(1.1f))
            val r = CassetteRenderer(look, v.s)
            r.drawBackLayer(this)
            val clear = look.shell.style == ShellStyle.CLEAR || look.shell.style == ShellStyle.TINTED
            if (on) lampBehind(clear)
            val k = save(); clipPath(headWindow); clipPath(rr(-.8f, -.8f, W + 1.6f, H + 1.6f, 3.4f)); transport(); restoreToCount(k)   // not over the bay's lip
            r.draw(this, pos, 240_000, 0, withBack = false, trim = false)
            val (a, c) = Tape.reelAngles(pos, 240_000)
            tips((-Math.toDegrees(a.toDouble()) % 360).toFloat(), (-Math.toDegrees(c.toDouble()) % 360).toFloat())
            if (on) lampBloom()
        }
        return b
    }

    private fun save(b: Bitmap, name: String) =
        File(out, "$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }

    private fun Canvas.caption(t: String, sub: String, y: Float) {
        drawText(t, 28f, y, Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(800); textSize = 46f; letterSpacing = .06f; color = 0xFFF2C200.toInt() })
        drawText(sub, 1306f, y, Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(600); textSize = 32f; textAlign = Paint.Align.RIGHT; color = 0xFFB9BBC0.toInt() })
    }

    private fun stack(name: String, rows: List<Triple<String, String, Bitmap>>) {
        val b = Bitmap.createBitmap(1334, rows.size * 826, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            drawColor(hex("#101114"))
            rows.forEachIndexed { i, (t, sub, pic) -> caption(t, sub, i * 826f + 54f); drawBitmap(pic, 0f, i * 826f + 76f, null) }
        }
        save(b, name)
    }

    @Test fun titanium() {
        assumeTrue(covers?.isDirectory == true && out != null)
        out!!.mkdirs()
        val art = BitmapFactory.decodeFile(File(covers, "Northlane - Alien (2019) [metal].jpg").absolutePath)
        val text = LabelText("Details Matter", "Northlane", "Alien", "2019", 'A', 8, 11, "Cassette Mate")
        val solid = CassetteLook.from(art, text, LabelLayout.ART_SMART)
        val clear = CassetteLook(ShellPick(ShellStyle.CLEAR, solid.shell.shell, solid.shell.shell2, "workshop"), solid.pal, art, solid.smartY, LabelLayout.CLASSIC, text)
        val full = View(Tape.fitScale(1334f, 750f))
        val room = View(750f * .865f / H)

        // all three as they'd look playing, one under another
        stack("all-playing", Deck.entries.map { Triple(it.title, it.note, screen(it, full, solid, true)) })
        stack("all-clear", Deck.entries.map { Triple(it.title, "clear tape, playing", screen(it, full, clear, true)) })
        stack("all-empty", Deck.entries.map { Triple(it.title, "empty, as a tape comes in", screen(it, room, null, true)) })
        stack("all-smaller", Deck.entries.map { Triple(it.title, "tape a little smaller", screen(it, room, solid, true)) })

        // the lamp, close up: paused beside playing
        val sheet = Bitmap.createBitmap(1334, 2 * 380, Bitmap.Config.ARGB_8888)
        Canvas(sheet).apply {
            drawColor(hex("#101114"))
            listOf(solid to "SOLID TAPE", clear to "CLEAR TAPE").forEachIndexed { row, (look, name) ->
                for ((col, on) in listOf(false, true).withIndex()) {
                    val pic = screen(Deck.SATIN, full, look, on)
                    val x = col * 667f; val y = row * 380f
                    drawBitmap(pic, android.graphics.Rect(337, 150, 997, 490), android.graphics.Rect(x.toInt() + 3, y.toInt() + 37, x.toInt() + 663, y.toInt() + 377), Paint(Paint.FILTER_BITMAP_FLAG))
                    drawText("$name  ·  ${if (on) "PLAYING" else "PAUSED"}", x + 14f, y + 29f, Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(800); textSize = 28f; letterSpacing = .06f; color = if (on) 0xFFF2C200.toInt() else 0xFFB9BBC0.toInt() })
                }
            }
        }
        save(sheet, "lamp")
    }
}
