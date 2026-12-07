package app.cassettemate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.animation.core.CubicBezierEasing
import app.cassettemate.cassette.CaseGeom
import app.cassettemate.cassette.CaseRenderer
import app.cassettemate.cassette.CaseState
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.M4
import app.cassettemate.cassette.Pose
import app.cassettemate.cassette.Quat
import app.cassettemate.cassette.Tape
import app.cassettemate.cassette.V3
import app.cassettemate.library.Album
import app.cassettemate.library.Track
import app.cassettemate.ui.ownLabelText
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The case's animation, frame by frame, as contact sheets for checking by eye. Local only, like RenderShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class CaseShots {
    private val covers = System.getProperty("covers")?.let(::File)
    private val out = System.getProperty("renders")?.let(::File)?.apply { mkdirs() }

    private fun album(withArt: Boolean) = Album(
        "k", "Eternal Scars", "Hurakan", 2026, "/x",
        (1..11).map { Track(it.toLong(), "/x/$it.flac", "Track number $it" + if (it == 4) " with a much longer title than most" else "", null, null, null, 1, it, 200_000L + it * 7_000, "audio/flac") },
    ).let { if (withArt) it else it.copy(title = "No Art Here", artist = "Unknown Artist") }

    private fun sheet(name: String, frames: List<Pair<String, Bitmap>>, w: Int, h: Int) {
        val cols = 3; val k = .5f
        val cw = (w * k).toInt(); val ch = (h * k).toInt()
        val b = Bitmap.createBitmap(cw * cols, ch * ((frames.size + cols - 1) / cols), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.FILTER_BITMAP_FLAG); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED; textSize = 22f }
        frames.forEachIndexed { i, (label, f) ->
            val x = (i % cols) * cw.toFloat(); val y = (i / cols) * ch.toFloat()
            c.drawBitmap(f, null, android.graphics.RectF(x, y, x + cw, y + ch), p)
            c.drawText(label, x + 8, y + 26, t)
        }
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun run(name: String, w: Int, h: Int, art: Bitmap?) {
        val portrait = h > w
        val g = CaseGeom.of(w.toFloat(), h.toFloat())
        val a = album(art != null)
        val look = CassetteLook.from(art, ownLabelText(a, 0), LabelLayout.ART_SMART)
        val deckS = Tape.fitScale(maxOf(w, h).toFloat(), minOf(w, h).toFloat())
        val cr = CaseRenderer(a, art, look.pal, Triple(0xFF1E1D1A.toInt(), 0xFFC89B4A.toInt(), 0xFFEEEEEE.toInt()), g, 2, CassetteRenderer(look, deckS, portrait))
        val frames = mutableListOf<Pair<String, Bitmap>>()
        fun frame(label: String, s: CaseState, fly: Pair<Float, Triple<Quat, V3, Float>>? = null, bg: Float = 1f) {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(0xFF15151A.toInt())
            if (bg > 0f) cr.draw(c, s, bg)
            if (fly != null) {
                val (f, f0) = fly
                val q1 = Quat.of(M4.rotZ(if (portrait) 90f else 0f), 1f)
                val cx = w / 2f; val cy = h / 2f; val u = g.u
                val mid = V3(cx, cy - 22 * u, 30 * u)
                val (q, t, sc) = if (f < .8f) { val k = f / .8f; Triple(Quat.slerp(f0.first, q1, k), f0.second + (mid - f0.second) * k, f0.third + (1.02f - f0.third) * k) }
                else { val k = (f - .8f) / .2f; Triple(q1, mid + (V3(cx, cy, 0f) - mid) * k, 1.02f + (1f - 1.02f) * k) }
                val long = Tape.W * deckS; val short = Tape.H * deckS
                cr.cam.quad(M4.of(q, t, sc), long, short)?.let { quad ->
                    val m = Matrix(); m.setPolyToPoly(floatArrayOf(0f, 0f, long, 0f, long, short, 0f, short), 0, quad, 0, 4)
                    c.save(); c.concat(m); c.scale(deckS, deckS); cr.tape!!.draw(c, 0L, 1L, 0L, p = 0f); c.restore()
                }
            }
            frames += label to b
        }
        val ease = CubicBezierEasing(.2f, .8f, .2f, 1f)
        // pulled out of a spine at the top right of the rack
        val spine = if (portrait) android.graphics.RectF(380f, 300f, 730f, 360f) else android.graphics.RectF(686f, 130f, 1290f, 220f)
        val start = Pose(tx = spine.centerX() - g.cx, ty = spine.centerY() - g.cy, rz = 90f, ry = 90f, scale = spine.width() / g.bh)
        val rest = Pose(ry = if (g.flip) 14f else 24f, rx2 = 4f)
        for (t in listOf(0f, .08f, .18f, .3f, .5f, 1f)) frame("in %.2f".format(t), CaseState(start.lerp(rest, ease.transform(t))))
        var p = rest
        if (g.flip) {
            val back = Pose(ry = 180f + 14f, rx2 = 3f)
            for (t in listOf(.15f, .35f, 1f)) frame("flip %.2f".format(t), CaseState(rest.lerp(back, ease.transform(t))))
        }
        val hold = Pose(tx = g.ox + g.dw / 2 - g.cx, ty = g.oy + g.dh * (if (portrait) .7f else .76f) - g.cy, rx = 28f, rz = 90f, ry = 0f, scale = if (portrait) .62f else .7f)
        for (t in listOf(.5f, 1f)) { p = rest.lerp(hold, t); frame("hold %.1f".format(t), CaseState(p)) }
        for (l in listOf(-50f, -112f)) frame("lid $l", CaseState(hold, l))
        for (sl in listOf(.5f, 1f)) frame("slide $sl", CaseState(hold, -112f, cr.ts * .55f * sl))
        val st = CaseState(hold, -112f, cr.ts * .55f)
        val m0 = cr.tapeM(st) * M4.scale(cr.tl / (Tape.W * deckS))
        val s0 = m0.dir(1f, 0f, 0f).len()
        val f0 = Triple(Quat.of(m0, s0), m0.apply(0f, 0f), s0)
        for (f in listOf(0f, .3f, .6f, .9f, 1f)) frame("fly $f", st.copy(tapeInLid = false), f to f0, bg = (1f - f * 1.6f).coerceAtLeast(0f))
        sheet(name, frames, w, h)
    }

    @Test fun cases() {
        assumeTrue(covers?.isDirectory == true && out != null)
        val pick = System.getProperty("caseCover")   // part of a cover's file name, to try a particular one
        val art = covers!!.listFiles { f -> f.name.endsWith(".jpg") && !f.name.contains("cassette") && (pick == null || f.name.contains(pick)) }!!.minByOrNull { it.name }!!
            .let { BitmapFactory.decodeFile(it.absolutePath) }
        run("case-landscape", 1334, 750, art)
        run("case-portrait", 750, 1334, art)
        run("case-noart", 1334, 750, null)
    }
}
