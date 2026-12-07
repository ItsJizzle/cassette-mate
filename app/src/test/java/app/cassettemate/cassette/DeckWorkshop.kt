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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Workshop for new deck beds: four directions drawn as separate layers (bed, side strips, transport, cassette holders)
 * so parts can be mixed. Local only: ./gradlew testDebugUnitTest -Prenders --tests '*DeckWorkshop*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DeckWorkshop {
    private val covers = System.getProperty("covers")?.let(::File)
    private val out = System.getProperty("renders")?.let { File(it, "deck") }

    /** The screen in the cassette's millimetres, and the two side strips. */
    private class View(val s: Float) {
        val vw = 1334f / s; val vh = 750f / s
        val x0 = W / 2 - vw / 2; val y0 = H / 2 - vh / 2
        val x1 = x0 + vw; val y1 = y0 + vh
        private val inL = x0 + 2.1f; private val inR = -2.1f      // clear of the library tab and the cassette holders
        val gw = inR - inL
        val gl = (inL + inR) / 2
        val gr = W - gl
    }

    // ---------------------------------------------------------------- shared bits
    private fun chrome(l: Float, r: Float) =
        lin(l, 0f, r, 0f, 0f to hex("#4c5055"), .3f to hex("#f4f6f8"), .55f to hex("#8f959b"), .75f to hex("#d9dde1"), 1f to hex("#3c3f43"))

    private fun Canvas.screw(x: Float, y: Float, r: Float = .8f, turn: Float = 20f, tint: String = "#9a9da0") = at(x, y, turn) {
        drawCircle(0f, 0f, r * 1.5f, fill(rad(0f, 0f, r * 1.5f, .55f to black(.6f), 1f to black(0f))))
        drawCircle(0f, 0f, r, fill(radBox(0f, 0f, r, .35f, .3f, .55f, 0f to hex("#f4f5f6"), .6f to hex(tint), 1f to hex("#4a4c50"))))
        drawCircle(0f, 0f, r, stroke(black(.55f), .08f))
        stroke(hex("#222326"), r * .24f).round().let { drawLine(-r * .55f, 0f, r * .55f, 0f, it); drawLine(0f, -r * .55f, 0f, r * .55f, it) }
    }

    private fun Canvas.label(t: String, x: Float, y: Float, size: Float, color: Int, rot: Float = 0f, track: Float = .12f, weight: Int = 700) = at(x, y, rot) {
        drawText(t, 0f, size * .36f, Paint(TEXT_FLAGS).apply {
            typeface = Fonts.cond(weight); textSize = size; letterSpacing = track; textAlign = Paint.Align.CENTER; this.color = color
        })
    }

    private fun Canvas.well(p: Path, depth: Float = .35f) {
        drawPath(p, fill(hex("#050506")))
        val s = save(); clipPath(p); drawPath(p, stroke(black(.9f), depth * 3).blur(depth)); restoreToCount(s)
        drawPath(p, stroke(white(.14f), .12f))
    }

    /** The pocket the cassette drops into: a wall catching light at the bottom, a floor, and the cassette's shadow. */
    private fun Canvas.pocket(wallTop: String, wallLow: String, floorFill: Paint, details: Canvas.() -> Unit = {}) {
        drawPath(rr(-1.3f, -1.3f, W + 2.6f, H + 2.6f, 4.2f),
            fill(linBox(-1.3f, -1.3f, W + 2.6f, H + 2.6f, .3f, 0f, .7f, 1f, 0f to hex("#030304"), .55f to hex(wallTop), 1f to hex(wallLow))))
        val floor = rr(-.7f, -.7f, W + 1.4f, H + 1.4f, 3.8f)
        drawPath(floor, floorFill)
        val s = save(); clipPath(floor)
        details()
        drawPath(floor, stroke(black(.8f), 2.2f).blur(1f))
        drawPath(rr(.25f, .7f, W - .2f, H - .3f, 3.2f), fill(black(.55f)).blur(.6f))
        restoreToCount(s)
    }

    private fun Canvas.capstans() {
        for (x in listOf(26.4f, 74f)) {
            drawCircle(x, 60.6f, .85f, fill(chrome(x - .85f, x + .85f))); drawCircle(x, 60.6f, .85f, stroke(black(.4f), .06f))
            drawCircle(x - .22f, 60.38f, .22f, fill(white(.85f)))
        }
    }

    private fun Canvas.vignette(v: View, a: Float = .5f) =
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(rad(W / 2, H / 2, v.vw * .68f, .6f to black(0f), 1f to black(a))))

    private fun Canvas.led(x: Float, y: Float, r: Float, on: Boolean, colour: String = "#ff4a24") {
        if (on) drawCircle(x, y, r * 1.6f, fill(hex(colour)).alpha(.55f).blur(r * .9f))
        drawCircle(x, y, r, fill(if (on) hex(colour) else hex("#2a1210")))
        drawCircle(x, y, r, fill(radBox(x, y, r, .4f, .35f, .7f, 0f to white(.35f), .6f to white(0f), 1f to black(.4f))))
        drawCircle(x - r * .32f, y - r * .34f, r * .22f, fill(white(.7f)))
    }

    private fun Canvas.gear(x: Float, y: Float, r: Float, teeth: Int, body: String, turn: Float = 0f) = at(x, y, turn) {
        val p = Path()
        for (i in 0 until teeth * 4) {
            val a = i * 2 * PI.toFloat() / (teeth * 4)
            val rr = if (i % 4 < 2) r else r * .86f
            if (i == 0) p.moveTo(cos(a) * rr, sin(a) * rr) else p.lineTo(cos(a) * rr, sin(a) * rr)
        }
        p.close()
        at(.35f, .55f) { drawPath(p, fill(black(.5f)).blur(.4f)) }
        drawPath(p, fill(hex(body)))
        drawPath(p, fill(radBox(0f, 0f, r, .35f, .3f, .7f, 0f to white(.3f), .7f to white(0f), 1f to black(.3f))))
        drawCircle(0f, 0f, r * .62f, stroke(black(.18f), r * .1f))
        for (k in 0..2) at(0f, 0f, k * 120f) { drawCircle(0f, -r * .42f, r * .14f, fill(black(.55f))) }
        drawCircle(0f, 0f, r * .22f, fill(chrome(-r * .22f, r * .22f)))
    }

    // ---------------------------------------------------------------- A: Pocket '86 (a personal player's door)
    private fun Canvas.bedA(v: View) {
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(linBox(v.x0, v.y0, v.vw, v.vh, 0f, 0f, 1f, 1f, 0f to hex("#2a2b2f"), .5f to hex("#19191c"), 1f to hex("#0c0c0e"))))
        drawRect(v.x0, v.y0, v.x1, v.y1, pattern(Tiles.speck, 2.2f, BlendMode.OVERLAY, .2f))
        drawRect(v.x0, v.y0, v.x1, v.y1, pattern(Tiles.grain, 9f, BlendMode.SOFT_LIGHT, .18f))
        pocket("#101114", "#3a3c42", fill(hex("#141518"))) {
            drawRect(0f, 0f, W, H, pattern(Tiles.speck, 2f, BlendMode.OVERLAY, .15f))
            // moulded ribs and the two spindle wells, seen through clear shells
            fun rib(p: Path) { at(0f, .25f) { drawPath(p, stroke(black(.7f), .45f)) }; drawPath(p, stroke(white(.13f), .3f)) }
            for (x in listOf(HUB_L, HUB_R)) { well(Path().apply { addCircle(x, HUB_Y, 8.5f, Path.Direction.CW) }); rib(Path().apply { addCircle(x, HUB_Y, 13f, Path.Direction.CW) }) }
            rib(rr(6f, 6f, W - 12f, 44f, 2.5f)); rib(Path().apply { moveTo(HUB_L + 13f, HUB_Y); lineTo(HUB_R - 13f, HUB_Y) })
            for (x in listOf(14f, 22f, 78f, 86f)) rib(Path().apply { moveTo(x, 44f); lineTo(x, 50f) })
            for (x in listOf(HUB_L, HUB_R)) {
                drawCircle(x, HUB_Y, 5f, fill(radBox(x, HUB_Y, 5f, .35f, .3f, .7f, 0f to hex("#d7dade"), .6f to hex("#7b7f85"), 1f to hex("#2e3034"))))
                for (k in 0..2) at(x, HUB_Y, k * 120f) { drawRoundRect(-.8f, -6.6f, .8f, -3.4f, .4f, .4f, fill(hex("#cfd3d7"))) }
                drawCircle(x, HUB_Y, 1.8f, fill(hex("#1c1d20")))
            }
            label("▶  SIDE A   ·   AUTO REVERSE MECHANISM", W / 2, 53.5f, 1.8f, white(.2f))
        }
        capstans(); vignette(v)
    }
    private fun Canvas.slider(cx: Float, cy: Float, w: Float, h: Float, at: Float) {
        val sw = minOf(w * .5f, 3.4f)
        well(rr(cx - sw / 2, cy - h / 2, sw, h, sw / 2))
        val ky = cy - h / 2 + sw * .9f + at * (h - sw * 1.8f)
        val k = rr(cx - sw * .46f, ky - sw * .85f, sw * .92f, sw * 1.7f, .5f)
        at(0f, .5f) { drawPath(k, fill(black(.7f)).blur(.4f)) }
        drawPath(k, fill(chrome(cx - sw / 2, cx + sw / 2)))
        for (i in -2..2) drawLine(cx - sw * .36f, ky + i * sw * .24f, cx + sw * .36f, ky + i * sw * .24f, stroke(black(.45f), .14f))
    }
    private fun Canvas.leftA(v: View) {
        val cx = v.gl; val w = v.gw
        label("NR", cx, 10f, 2f, white(.75f))
        label("ON", cx, 13.2f, 1.3f, white(.4f))
        slider(cx, 20f, w, 10f, 0f)
        label("OFF", cx, 27f, 1.3f, white(.4f))
        // the foil rating sticker
        val fw = minOf(w * .84f, 5.6f)
        val r = rr(cx - fw / 2, 31f, fw, 26f, .6f)
        drawPath(r, fill(linBox(cx - fw / 2, 31f, fw, 26f, 0f, 0f, 1f, 1f, 0f to hex("#c9cdd1"), .4f to hex("#f1f3f5"), .7f to hex("#aeb3b9"), 1f to hex("#d6d9dd"))))
        drawPath(r, pattern(Tiles.brush, 14f, BlendMode.MULTIPLY, .35f))
        label("STEREO CASSETTE PLAYER", cx - fw * .17f, 44f, 1.55f, black(.8f), -90f)
        label("DC 3V ⎓  MADE FOR MIXTAPES", cx + fw * .2f, 44f, 1.15f, black(.55f), -90f)
        screw(cx, v.y1 - 3.2f, .85f, 40f); screw(cx, v.y0 + 3.2f, .85f, 10f)
    }
    private fun Canvas.rightA(v: View) {
        val cx = v.gr; val w = v.gw
        drawCircle(cx, 14f, 2.1f, fill(radBox(cx, 14f, 2.1f, .38f, .32f, .75f, 0f to hex("#ffffff"), .45f to hex("#a9aeb4"), 1f to hex("#2a2c30"))))
        drawCircle(cx, 14f, 1.45f, fill(hex("#120505"))); led(cx, 14f, 1.2f, true)
        label("PLAY", cx, 18.6f, 1.4f, white(.55f))
        label("TAPE", cx, 28f, 1.7f, white(.75f))
        label("NORM", cx, 31.4f, 1.2f, white(.4f))
        slider(cx, 40f, w, 12f, 1f)
        label("METAL", cx, 48.4f, 1.2f, white(.75f))
        label("CrO₂", cx, 50.4f, 1.1f, white(.35f))
        screw(cx, v.y1 - 3.2f, .85f, 70f); screw(cx, v.y0 + 3.2f, .85f, 30f)
    }

    // ---------------------------------------------------------------- B: Open mechanism (the works on show)
    private fun Canvas.bedB(v: View) {
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(linBox(v.x0, v.y0, v.vw, v.vh, 0f, 0f, 1f, 1f, 0f to hex("#9aa0a2"), .3f to hex("#777d80"), .6f to hex("#8d8f86"), 1f to hex("#4d5154"))))
        drawRect(v.x0, v.y0, v.x1, v.y1, pattern(Tiles.grain, 12f, BlendMode.SOFT_LIGHT, .5f))
        pocket("#1a1b1d", "#4a4d50", fill(linBox(0f, 0f, W, H, 0f, 0f, 1f, 1f, 0f to hex("#868d91"), .5f to hex("#6c7275"), 1f to hex("#575b5e")))) {
            drawRect(0f, 0f, W, H, pattern(Tiles.brush, 40f, BlendMode.SOFT_LIGHT, .5f))
            // pressed ribs and punched holes
            fun press(p: Path) { at(.25f, .35f) { drawPath(p, stroke(black(.35f), 1f)) }; at(-.2f, -.25f) { drawPath(p, stroke(white(.4f), .7f)) }; drawPath(p, stroke(hex("#7d8488"), .6f)) }
            press(rr(4f, 4f, W - 8f, H - 20f, 5f))
            for ((x, y) in listOf(50f to 9f, 9f to 45f, 91f to 45f, 50f to 47f)) well(Path().apply { addCircle(x, y, 2.1f, Path.Direction.CW) }, .3f)
            well(rr(40f, 33f, 20f, 7f, 3.5f), .4f)
            // flywheel, belt and gears: set low, where they show past the reels through a clear shell
            val fx = 71f; val fy = 49f
            val belt = Path().apply { moveTo(fx - 3f, fy - 14.6f); lineTo(33f, 44.6f); quadTo(28f, 49f, 33f, 53.4f); lineTo(fx - 3f, fy + 14.6f) }
            at(.4f, .7f) { drawCircle(fx, fy, 15f, fill(black(.5f)).blur(.8f)) }
            drawCircle(fx, fy, 15f, fill(radBox(fx, fy, 15f, .35f, .28f, .75f, 0f to hex("#f7e3a4"), .45f to hex("#c19a48"), .85f to hex("#8a6a28"), 1f to hex("#5c4414"))))
            for (r in listOf(13.6f, 10.6f, 10f, 5.4f)) drawCircle(fx, fy, r, stroke(black(.22f), .3f))
            for (k in 0..4) at(fx, fy, k * 72f + 12f) { well(Path().apply { addCircle(0f, -7.8f, 1.8f, Path.Direction.CW) }, .25f) }
            drawPath(belt, stroke(hex("#101011"), 1.5f)); drawPath(belt, stroke(white(.14f), .35f))
            gear(fx, fy, 4.4f, 18, "#e8e4d6")
            gear(HUB_L, HUB_Y, 11f, 30, "#e8e4d6", 4f)
            gear(20f, 47f, 9f, 24, "#e8e4d6", 9f)
            gear(31.5f, 49f, 4.2f, 14, "#2a2b2e")
            gear(50.2f, HUB_Y + 1f, 7f, 20, "#d9d4c2", 5f)
            screw(8f, 8f, 1.1f, 15f, "#c9a24a"); screw(W - 8f, 8f, 1.1f, 60f); screw(50f, 55f, 1.1f, 35f)
            label("MECHA  CM-8706   REV.B", 50f, 12f, 1.7f, black(.5f))
        }
        capstans(); vignette(v, .55f)
    }
    private fun Canvas.leftB(v: View) {
        val cx = v.gl; val w = v.gw
        // ribbon wires clipped down the side
        listOf("#b3261e", "#e8e6df", "#1c1c1e", "#2457a8").forEachIndexed { i, c ->
            val x = cx - 2.2f + i * 1.45f
            val p = Path().apply { moveTo(x, v.y0); cubicTo(x, 12f, x + 1.6f, 18f, x + .8f, 28f); cubicTo(x - .4f, 40f, x, 50f, x - .3f, v.y1) }
            at(.3f, .4f) { drawPath(p, stroke(black(.45f), 1.15f)) }
            drawPath(p, stroke(hex(c), 1.05f)); drawPath(p, stroke(white(.3f), .25f))
        }
        val cw = minOf(w * .95f, 6.4f)
        for (y in listOf(9f, 46f)) {
            val clip = rr(cx - cw / 2, y, cw, 3f, .8f)
            at(0f, .5f) { drawPath(clip, fill(black(.5f)).blur(.4f)) }
            drawPath(clip, fill(chrome(cx - cw / 2, cx + cw / 2))); screw(cx + cw * .3f, y + 1.5f, .55f)
        }
        gear(cx + .2f, 55.5f, minOf(w * .46f, 3.2f), 14, "#e8e4d6", 7f)
        screw(cx, v.y0 + 3.2f, .85f, 30f, "#c9a24a")
    }
    private fun Canvas.rightB(v: View) {
        val cx = v.gr; val w = v.gw
        val bw = minOf(w * .98f, 7f)
        val board = rr(cx - bw / 2, 5f, bw, H - 10f, .8f)
        at(.4f, .6f) { drawPath(board, fill(black(.55f)).blur(.6f)) }
        drawPath(board, fill(lin(cx - bw / 2, 0f, cx + bw / 2, 0f, 0f to hex("#1d6b41"), .5f to hex("#2a8654"), 1f to hex("#14502f"))))
        val track = stroke(rgba(190, 230, 190, .28f), .35f)
        for (k in 0..3) drawPath(Path().apply { val x = cx - bw * .36f + k * bw * .22f; moveTo(x, 7f); lineTo(x, 16f + k * 7f); lineTo(x + 1.2f, 18f + k * 7f); lineTo(x + 1.2f, 56f) }, track)
        led(cx, 12f, 1.3f, true)
        // capacitors, resistors, solder
        fun cap(x: Float, y: Float, r: Float, c: String) {
            drawCircle(x + .4f, y + .6f, r, fill(black(.5f)).blur(.4f))
            drawCircle(x, y, r, fill(hex(c))); drawCircle(x, y, r * .72f, fill(radBox(x, y, r, .35f, .3f, .7f, 0f to hex("#f1f3f5"), .8f to hex("#8c9197"), 1f to hex("#5a5e63"))))
            drawLine(x - r * .5f, y, x + r * .5f, y, stroke(black(.35f), .14f)); drawLine(x, y - r * .5f, x, y + r * .5f, stroke(black(.35f), .14f))
        }
        cap(cx - bw * .18f, 20f, 1.7f, "#17213d"); cap(cx + bw * .22f, 24f, 1.4f, "#17213d"); cap(cx, 46f, 2.1f, "#101011")
        fun res(x: Float, y: Float, bands: List<String>) = at(x, y) {
            drawLine(0f, -2.6f, 0f, 2.6f, stroke(hex("#c9ccd0"), .3f))
            drawRoundRect(-.75f, -1.7f, .75f, 1.7f, .6f, .6f, fill(hex("#c9a874")))
            bands.forEachIndexed { i, b -> drawRect(-.75f, -1.1f + i * .7f, .75f, -.75f + i * .7f, fill(hex(b))) }
        }
        res(cx - bw * .26f, 31f, listOf("#7a3b12", "#101011", "#b3261e"))
        res(cx, 31f, listOf("#e0a010", "#6b2fa0", "#7a3b12"))
        res(cx + bw * .26f, 36f, listOf("#b3261e", "#b3261e", "#e0a010"))
        val chip = rr(cx - bw * .3f, 51f, bw * .6f, 5.5f, .3f)
        for (i in 0..3) { val y = 52f + i * 1.2f; drawLine(cx - bw * .42f, y, cx + bw * .42f, y, stroke(hex("#d4d7da"), .35f)) }
        drawPath(chip, fill(hex("#17181a"))); label("CM386", cx, 53.8f, 1.15f, white(.6f))
        for (i in 0..5) drawCircle(cx - bw * .34f + (i % 3) * bw * .34f, if (i < 3) 7f else 58.8f, .5f, fill(chrome(cx - 4f, cx + 4f)))
        screw(cx, v.y0 + 2.4f, .8f, 5f); screw(cx, v.y1 - 2.4f, .8f, 50f, "#c9a24a")
    }

    // ---------------------------------------------------------------- C: Hi-fi well (a home deck, backlit)
    private fun Canvas.bedC(v: View) {
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(linBox(v.x0, v.y0, v.vw, v.vh, 0f, 0f, 0f, 1f, 0f to hex("#1b1c1f"), .5f to hex("#0b0b0c"), 1f to hex("#161719"))))
        drawRect(v.x0, v.y0, v.x1, v.y1, pattern(Tiles.brush, 30f, BlendMode.SOFT_LIGHT, .55f))
        val frame = rr(-2.4f, -2.4f, W + 4.8f, H + 4.8f, 5.2f)
        drawPath(frame, fill(linBox(-2.4f, -2.4f, W, H, 0f, 0f, .4f, 1f, 0f to hex("#eef0f2"), .35f to hex("#8d9399"), .65f to hex("#d3d7db"), 1f to hex("#565b61"))))
        pocket("#0a0806", "#6b4a1c", fill(hex("#0d0a07"))) {
            // the well lamp: warm light from behind the tape
            drawRect(-1f, -1f, W + 1f, H + 1f, fill(rad(W / 2, 26f, 62f, 0f to hex("#ffd58a"), .25f to hex("#e59a2c"), .6f to hex("#6a3c0c"), 1f to hex("#140c04"))))
            for (i in 0..24) { val x = 4f + i * 3.85f; drawLine(x, 2f, x, H - 14f, stroke(black(.16f), 1.2f)) }
            for (x in listOf(HUB_L, HUB_R)) {
                drawCircle(x, HUB_Y, 9f, fill(black(.55f)).blur(2f))
                drawCircle(x, HUB_Y, 5f, fill(chrome(x - 5f, x + 5f)))
                for (k in 0..2) at(x, HUB_Y, k * 120f + 25f) { drawRoundRect(-.8f, -6.8f, .8f, -3.4f, .4f, .4f, fill(hex("#26282b"))) }
            }
        }
        // the lamp spilling out round the cassette
        drawPath(rr(-1.2f, -1.2f, W + 2.4f, H + 2.4f, 4f), stroke(rgba(255, 170, 60, .75f), .9f).blur(.9f))
        capstans(); vignette(v, .4f)
    }
    private fun Canvas.leftC(v: View) {
        val cx = v.gl; val w = v.gw
        label("COUNTER", cx, 12f, 1.15f, white(.6f), track = .04f)
        // three drums behind a window, like a mechanical counter: it would follow the track's position
        val dw = minOf(w * .29f, 2.7f); val top = 14.6f; val hh = 5.6f
        val bezel = rr(cx - dw * 1.5f - .35f, top - .5f, dw * 3 + .7f, hh + 1f, .6f)
        drawPath(bezel, fill(chrome(cx - dw * 2, cx + dw * 2)))
        "247".forEachIndexed { i, d ->
            val x = cx - dw * 1.5f + i * dw
            drawRect(x + .08f, top, x + dw - .08f, top + hh, fill(lin(0f, top, 0f, top + hh, 0f to hex("#000000"), .5f to hex("#33353a"), 1f to hex("#000000"))))
            label(d.toString(), x + dw / 2, top + hh / 2, minOf(4.1f, dw * 1.9f), hex("#f3efe2"), track = 0f)
            drawRect(x + .08f, top, x + dw - .08f, top + hh, fill(lin(0f, top, 0f, top + hh, 0f to black(.7f), .3f to black(0f), .7f to black(0f), 1f to black(.7f))))
        }
        val by = 26f
        drawCircle(cx, by + .5f, 2f, fill(black(.7f)).blur(.4f))
        drawCircle(cx, by, 1.9f, fill(radBox(cx, by, 1.9f, .35f, .3f, .7f, 0f to hex("#ffffff"), .6f to hex("#a4aab0"), 1f to hex("#4d5258"))))
        label("RESET", cx, 30f, 1.2f, white(.4f))
        label("DOLBY-FREE · 70µs", cx, 47f, 1.2f, rgba(255, 180, 80, .7f), -90f)
        screw(cx, v.y0 + 3.2f, .8f, 25f, "#6b6e72"); screw(cx, v.y1 - 3.2f, .8f, 65f, "#6b6e72")
    }
    private fun Canvas.rightC(v: View) {
        val cx = v.gr; val w = v.gw
        val cw = minOf(w * .34f, 2.6f)
        label("L", cx - cw * .7f, 8f, 1.5f, white(.6f)); label("R", cx + cw * .7f, 8f, 1.5f, white(.6f))
        well(rr(cx - cw * 1.4f, 10f, cw * 2.8f, 41f, .8f))
        val n = 16
        for ((col, lit) in listOf(cx - cw * .7f to 11, cx + cw * .7f to 9)) for (i in 0 until n) {
            val y = 48.6f - i * 2.45f
            val c = if (i >= 13) "#ff3b30" else if (i >= 10) "#ffb300" else "#3ee08a"
            val on = i < lit
            val r = rr(col - cw * .5f, y, cw, 1.6f, .3f)
            if (on) drawPath(r, fill(hex(c)).alpha(.7f).blur(.5f))
            drawPath(r, fill(hex(c)).alpha(if (on) 1f else .13f))
        }
        label("PEAK dB", cx, 54f, 1.4f, white(.55f))
        screw(cx, v.y0 + 3.2f, .8f, 75f, "#6b6e72"); screw(cx, v.y1 - 3.2f, .8f, 15f, "#6b6e72")
    }

    // ---------------------------------------------------------------- D: Studio silver (a '70s portable recorder)
    private fun Canvas.bedD(v: View) {
        drawRect(v.x0, v.y0, v.x1, v.y1, fill(linBox(v.x0, v.y0, v.vw, v.vh, 0f, 0f, 1f, 1f, 0f to hex("#e3e4e2"), .4f to hex("#b9bcbb"), .7f to hex("#cfd1ce"), 1f to hex("#8f9391"))))
        drawRect(v.x0, v.y0, v.x1, v.y1, pattern(Tiles.brush, 34f, BlendMode.MULTIPLY, .4f))
        drawPath(rr(-2.2f, -2.2f, W + 4.4f, H + 4.4f, 5f), stroke(hex("#e0641c"), .75f))
        pocket("#151517", "#55575a", fill(hex("#1b1b1d"))) {
            drawRect(0f, 0f, W, H, pattern(Tiles.speck, 2f, BlendMode.OVERLAY, .2f))
            for (x in listOf(HUB_L, HUB_R)) {
                well(Path().apply { addCircle(x, HUB_Y, 9f, Path.Direction.CW) })
                drawCircle(x, HUB_Y, 5.2f, fill(radBox(x, HUB_Y, 5.2f, .35f, .3f, .7f, 0f to hex("#f4f4f2"), .65f to hex("#c9c9c4"), 1f to hex("#77776f"))))
                for (k in 0..2) at(x, HUB_Y, k * 120f + 10f) { drawRoundRect(-.8f, -6.8f, .8f, -3.4f, .4f, .4f, fill(hex("#e2e2dd"))) }
                drawCircle(x, HUB_Y, 2f, fill(hex("#e0641c")))
            }
            drawRect(0f, 45f, W, 45.9f, fill(hex("#e0641c"))); drawRect(0f, 46.7f, W, 47.2f, fill(hex("#e8b23a")))
            label("3 HEAD  ·  FIELD STEREO", W / 2, 52f, 2f, white(.3f))
        }
        capstans(); vignette(v, .3f)
    }
    private fun Canvas.leftD(v: View) {
        val cx = v.gl; val w = v.gw
        val tw = minOf(w * .7f, 5f)
        label("LEVEL", cx, 8.5f, 1.5f, black(.65f))
        // a knurled thumbwheel half sunk into the plate
        well(rr(cx - tw / 2 - .6f, 11f, tw + 1.2f, 22f, 1.6f))
        val wheel = rr(cx - tw / 2, 11.8f, tw, 20.4f, 1.2f)
        drawPath(wheel, fill(lin(0f, 11.8f, 0f, 32.2f, 0f to hex("#35373a"), .25f to hex("#d9dcde"), .5f to hex("#f7f8f8"), .75f to hex("#a9adb0"), 1f to hex("#26282b"))))
        var y = 12.6f; var step = .55f
        while (y < 31.5f) { drawLine(cx - tw / 2 + .2f, y, cx + tw / 2 - .2f, y, stroke(black(.42f), .22f)); step = .55f + .55f * sin((y - 12f) / 20f * PI.toFloat()); y += step }
        drawCircle(cx, 22f, .55f, fill(hex("#d4391a")))
        label("MIC", cx, 39f, 1.5f, black(.65f))
        // a toggle switch
        drawCircle(cx, 47f, 2.4f, fill(chrome(cx - 2.4f, cx + 2.4f))); drawCircle(cx, 47f, 1.3f, fill(hex("#303236")))
        val lever = Path().apply { moveTo(cx - .55f, 47f); lineTo(cx - 1f, 52.6f); quadTo(cx, 54.2f, cx + 1f, 52.6f); lineTo(cx + .55f, 47f); close() }
        at(.6f, .7f) { drawPath(lever, fill(black(.4f)).blur(.4f)) }
        drawPath(lever, fill(chrome(cx - 1.1f, cx + 1.1f)))
        screw(cx, v.y0 + 3.2f, .85f, 25f); screw(cx, v.y1 - 3.2f, .85f, 65f)
    }
    private fun Canvas.rightD(v: View) {
        val cx = v.gr; val w = v.gw
        val mw = minOf(w * .98f, 7.4f); val top = 7f; val hh = 30f
        val bezel = rr(cx - mw / 2, top, mw, hh, 1.2f)
        at(0f, .6f) { drawPath(bezel, fill(black(.45f)).blur(.6f)) }
        drawPath(bezel, fill(hex("#1d1e20")))
        val face = rr(cx - mw / 2 + .6f, top + .6f, mw - 1.2f, hh - 1.2f, .7f)
        drawPath(face, fill(linBox(cx - mw / 2, top, mw, hh, 0f, 0f, 0f, 1f, 0f to hex("#fff4cf"), 1f to hex("#e7d39a"))))
        // the meter stands on its side: pivot at the outer edge, the scale arcing inwards
        val s = save(); clipPath(face)
        val px = cx + mw * .86f; val py = top + hh / 2 + 1.5f; val r = mw * 1.0f
        val arc = RectF(px - r, py - r, px + r, py + r)
        drawArc(arc, 180f - 48f, 66f, false, stroke(hex("#222222"), .3f))
        drawArc(arc, 180f + 18f, 30f, false, stroke(hex("#c4321a"), 1f))
        for (i in 0..8) at(px, py, -48f + i * 12f) { drawLine(-r, 0f, -r - if (i % 2 == 0) 1.3f else .8f, 0f, stroke(if (i > 5) hex("#c4321a") else hex("#222222"), .22f)) }
        at(px, py, -9f) { drawLine(0f, 0f, -r - 1f, 0f, stroke(hex("#141414"), .32f)) }
        restoreToCount(s)
        label("VU", cx - mw * .1f, top + 3f, 2.1f, hex("#222222"))
        drawPath(face, fill(linBox(cx - mw / 2, top, mw, hh, 0f, 0f, 1f, .5f, 0f to white(.35f), .35f to white(0f), 1f to black(.12f))))
        label("BATT", cx, 42f, 1.5f, black(.65f)); led(cx, 46f, 1.2f, true)
        label("REC", cx, 52f, 1.5f, black(.65f)); led(cx, 56f, 1.2f, false)
        screw(cx, v.y0 + 3.2f, .85f, 80f); screw(cx, v.y1 - 3.2f, .85f, 40f)
    }

    // ---------------------------------------------------------------- transports (head, guides, pinch rollers)
    private val headWindow = Path().apply {
        addRect(44.4f, 58.2f, 56f, 64.6f, Path.Direction.CW)
        addRect(31.8f, 59.6f, 36.2f, 64.6f, Path.Direction.CW)
        addRect(64.2f, 59.6f, 68.6f, 64.6f, Path.Direction.CW)
        addRect(0f, H, W, H + 40f, Path.Direction.CW)
    }

    private fun Canvas.roller(x: Float, y: Float, r: Float, rubber: String, bush: String) {
        drawCircle(x + .3f, y + .5f, r, fill(black(.6f)).blur(.4f))
        drawCircle(x, y, r, fill(radBox(x, y, r, .4f, .35f, .6f, 0f to hex(rubber), .75f to hex("#17171a"), 1f to hex("#050505"))))
        drawCircle(x, y, r * .82f, stroke(white(.1f), .14f))
        drawCircle(x, y, r * .4f, fill(radBox(x, y, r * .4f, .35f, .3f, .7f, 0f to hex("#ffffff"), .5f to hex(bush), 1f to hex("#4a4030"))))
        drawCircle(x, y, r * .13f, fill(hex("#222222")))
    }

    /** A real-looking head block: erase head, tape guides, record/play head on its azimuth screws, rollers on arms. */
    private fun Canvas.transport(metal: Boolean) {
        val plate = rr(23f, 62.4f, 54.4f, 9f, 1.4f)
        drawPath(plate, fill(lin(0f, 62.4f, 0f, 71f, 0f to hex(if (metal) "#c4c8cb" else "#3a3c40"), 1f to hex(if (metal) "#70757a" else "#141517"))))
        drawPath(plate, stroke(white(.25f), .15f))
        // roller arms and their springs
        for ((x, dir) in listOf(34f to -1f, 66.4f to 1f)) {
            val arm = Path().apply { moveTo(x - 1.6f * dir, 61.6f); lineTo(x + 6.5f * dir, 67.4f); lineTo(x + 4.6f * dir, 69.4f); lineTo(x - 2.4f * dir, 63.6f); close() }
            drawPath(arm, fill(chrome(x - 5f, x + 5f))); drawPath(arm, stroke(black(.45f), .1f))
            for (i in 0..6) drawCircle(x + dir * (5.6f + i * .75f), 67.6f - i * .15f, .55f, stroke(hex("#b9bec3"), .2f))
        }
        // the record/play head
        drawPath(rr(43.6f, 61.6f, 13.2f, 8f, .8f), fill(chrome(43.6f, 56.8f)))
        val face = Path().apply { moveTo(46f, 66f); lineTo(46f, 60.4f); quadTo(50.2f, 58.9f, 54.4f, 60.4f); lineTo(54.4f, 66f); close() }
        drawPath(face, fill(lin(46f, 0f, 54.4f, 0f, 0f to hex("#6a6e73"), .3f to hex("#f5f7f8"), .5f to hex("#b4b9be"), .66f to hex("#fdfdfd"), 1f to hex("#6c7076"))))
        drawPath(face, stroke(black(.5f), .12f))
        drawPath(rr(47.4f, 59.9f, 5.6f, 3.2f, .3f), fill(hex("#16171a")))
        for (x in listOf(48.6f, 51.2f)) drawRect(x, 60.1f, x + .7f, 62.9f, fill(hex(if (metal) "#e7e9eb" else "#d6a43c")))
        screw(44.8f, 68f, .8f, 20f, "#c9a24a"); screw(55.6f, 68f, .8f, 70f, "#c9a24a")
        // tape guides either side, and the erase head
        for (x in listOf(42f, 58.4f)) {
            drawPath(rr(x - 1.1f, 59.4f, 2.2f, 5.6f, .4f), fill(chrome(x - 1.1f, x + 1.1f)))
            drawRect(x - .45f, 59.4f, x + .45f, 61f, fill(hex("#121213")))
        }
        drawPath(rr(38.4f, 60.4f, 2.4f, 6f, .4f), fill(hex("#101012"))); drawLine(39.6f, 60.4f, 39.6f, 62.8f, stroke(white(.35f), .2f))
        // tape itself, running across
        drawLine(20f, 59.55f, 81f, 59.55f, stroke(hex("#5a3a22"), .45f))
        roller(34f, 62.4f, 2.5f, if (metal) "#6a6d72" else "#3a3b3f", if (metal) "#d9dde1" else "#c9a24a")
        roller(66.4f, 62.4f, 2.5f, if (metal) "#6a6d72" else "#3a3b3f", if (metal) "#d9dde1" else "#c9a24a")
        // the gold contact leads
        for (i in 0..3) drawPath(Path().apply { moveTo(48f + i * 1.5f, 69.6f); quadTo(47f + i * 2f, 73f, 45f + i * 3.4f, 76f) },
            stroke(hex(listOf("#b3261e", "#e8e6df", "#2457a8", "#1c1c1e")[i]), .6f))
    }

    // ---------------------------------------------------------------- cassette holders (drawn over the cassette)
    private fun Canvas.springs() {
        for ((edge, d) in listOf(0f to 1f, W to -1f)) {
            val p = Path().apply {
                moveTo(edge - 1.6f * d, 10f); cubicTo(edge - 1.4f * d, 20f, edge + 1.5f * d, 24f, edge + 1.5f * d, 32f)
                cubicTo(edge + 1.5f * d, 40f, edge - 1.4f * d, 44f, edge - 1.6f * d, 54f)
            }
            at(.35f * d, .6f) { drawPath(p, stroke(black(.55f), 1.8f).blur(.5f).round()) }
            drawPath(p, stroke(chrome(edge - 1.8f, edge + 1.8f), 1.5f).round())
            drawPath(p, stroke(white(.55f), .25f))
            for (y in listOf(10f, 54f)) { drawCircle(edge - 1.7f * d, y, 1.3f, fill(chrome(edge - 3f, edge))); drawCircle(edge - 1.7f * d, y, .5f, fill(hex("#3a3c40"))) }
        }
    }
    private fun Canvas.clips() {
        for ((edge, d) in listOf(0f to 1f, W to -1f)) for (y in listOf(13f, 45f)) {
            val p = rr(minOf(edge - 2.4f * d, edge + 1.7f * d), y, 4.1f, 7f, 1.1f)
            at(.4f * d, .7f) { drawPath(p, fill(black(.6f)).blur(.6f)) }
            drawPath(p, fill(linBox(edge - 2.4f, y, 4.8f, 7f, 0f, 0f, 1f, 1f, 0f to hex("#4a4c52"), .5f to hex("#222327"), 1f to hex("#0d0d0f"))))
            drawPath(p, stroke(white(.22f), .15f))
            for (i in 1..3) drawLine(edge - .9f, y + i * 1.75f, edge + .9f, y + i * 1.75f, stroke(black(.6f), .3f))
        }
    }
    private fun Canvas.rails() {
        for ((edge, d) in listOf(0f to 1f, W to -1f)) {
            val l = minOf(edge - 1.6f * d, edge + .9f * d)
            val p = rr(l, 7.5f, 2.5f, H - 15f, 1.2f)
            at(.35f * d, .5f) { drawPath(p, fill(black(.5f)).blur(.5f)) }
            drawPath(p, fill(chrome(l, l + 2.5f)))
            drawPath(p, stroke(black(.4f), .1f))
            screw(l + 1.25f, 10f, .6f, 30f); screw(l + 1.25f, H - 10f, .6f, 80f)
        }
    }

    // ---------------------------------------------------------------- output
    private fun layer(v: View, name: String, jpg: Boolean = false, draw: Canvas.() -> Unit): Bitmap {
        val b = Bitmap.createBitmap(1334, 750, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { scale(v.s, v.s); translate(-v.x0, -v.y0); draw() }
        File(out, "$name.${if (jpg) "jpg" else "png"}").outputStream().use {
            b.compress(if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 90, it)
        }
        return b
    }

    @Test fun layers() {
        assumeTrue(covers?.isDirectory == true && out != null)
        out!!.mkdirs()
        val art = BitmapFactory.decodeFile(File(covers, "Northlane - Alien (2019) [metal].jpg").absolutePath)
        val text = LabelText("Details Matter", "Northlane", "Alien", "2019", 'A', 8, 11, "Cassette Mate")
        val base = CassetteLook.from(art, text, LabelLayout.ART_SMART)
        val clear = CassetteLook(ShellPick(ShellStyle.CLEAR, base.shell.shell, base.shell.shell2, "workshop"), base.pal, art, base.smartY, LabelLayout.CLASSIC, text)
        // full: the cassette as big as it is now. room: a little smaller, for more of the deck round it
        for ((size, s) in listOf("full" to Tape.fitScale(1334f, 750f), "room" to 750f * .865f / H)) {
            val v = View(s)
            val beds = listOf<Canvas.(View) -> Unit>({ bedA(it) }, { bedB(it) }, { bedC(it) }, { bedD(it) })
            val lefts = listOf<Canvas.(View) -> Unit>({ leftA(it) }, { leftB(it) }, { leftC(it) }, { leftD(it) })
            val rights = listOf<Canvas.(View) -> Unit>({ rightA(it) }, { rightB(it) }, { rightC(it) }, { rightD(it) })
            val bedP = beds.mapIndexed { i, f -> layer(v, "$size-bed$i", jpg = true) { f(v) } }
            val leftP = lefts.mapIndexed { i, f -> layer(v, "$size-left$i") { f(v) } }
            val rightP = rights.mapIndexed { i, f -> layer(v, "$size-right$i") { f(v) } }
            val deck = DeckRenderer(v.vw, v.vh, s)
            val mech = listOf<Canvas.() -> Unit>({ deck.drawHead(this, 0f, false) }, { transport(false) }, { transport(true) })
            val under = mech.mapIndexed { i, f -> layer(v, "$size-under$i") { f() } }
            val over = mech.mapIndexed { i, f -> layer(v, "$size-over$i") { val k = save(); clipPath(headWindow); f(); restoreToCount(k) } }
            val holds = listOf<Canvas.() -> Unit>({}, { springs() }, { clips() }, { rails() })
            val holdP = holds.mapIndexed { i, f -> layer(v, "$size-hold$i") { f() } }
            val shells = listOf("solid" to base, "clear" to clear).map { (n, look) ->
                val r = CassetteRenderer(look, s)
                n to (layer(v, "$size-$n-back") { r.drawBackLayer(this) } to layer(v, "$size-$n-front") { r.draw(this, 84_000, 240_000, 0, withBack = false) })
            }.toMap()
            layer(v, "$size-now", jpg = true) { deck.draw(this, true); CassetteRenderer(base, s).draw(this, 84_000, 240_000, 0) }
            // the four directions as they'd look whole, on one sheet
            val mechOf = listOf(1, 1, 2, 0); val holdOf = listOf(1, 0, 3, 2)
            val sheet = Bitmap.createBitmap(1334, 4 * 826, Bitmap.Config.ARGB_8888)
            val sc = Canvas(sheet)
            for (shell in listOf("solid", "clear")) {
                for (i in 0..3) {
                    val y = i * 826f + 76f
                    for (b in listOf(bedP[i], under[mechOf[i]], shells.getValue(shell).first, over[mechOf[i]], shells.getValue(shell).second, leftP[i], rightP[i], holdP[holdOf[i]]))
                        sc.drawBitmap(b, 0f, y, null)
                    sc.drawRect(0f, y - 76f, 1334f, y, fill(hex("#101114")))
                    sc.drawText("${'A' + i}   ${listOf("POCKET ’86", "OPEN MECHANISM", "HI-FI WELL", "STUDIO SILVER")[i]}", 28f, y - 20f,
                        Paint(TEXT_FLAGS).apply { typeface = Fonts.cond(800); textSize = 50f; letterSpacing = .06f; color = 0xFFF2C200.toInt() })
                }
                File(out, "sheet-$size-$shell.jpg").outputStream().use { sheet.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            }
        }
    }
}
