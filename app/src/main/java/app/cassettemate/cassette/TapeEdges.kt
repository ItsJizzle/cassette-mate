package app.cassettemate.cassette

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.cos
import kotlin.math.sin

/**
 * The sides of the cassette's shell, so a tape seen at an angle is a solid thing rather than a card. There are no
 * pictures here: the few sides that face you are filled as plain shapes straight onto the screen, and the tape's
 * face is then drawn over them.
 */
internal class TapeEdges(shell: ShellPick) {
    /** One run of the outline (mm from the face's middle) that's all one colour, with the way it faces. */
    private class Run(val pts: FloatArray, val nx: Float, val ny: Float, val colour: Int)

    private val seam = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x66000000 }
    private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD90B0B0C.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val runs: List<Run>

    init {
        val clear = shell.style == ShellStyle.CLEAR
        val alpha = when (shell.style) { ShellStyle.CLEAR -> .42f; ShellStyle.TINTED -> .72f; else -> 1f }
        val upper = if (clear) Hsl(200f, .3f, .85f) else shell.shell
        val lower = shell.shell2?.takeIf { shell.style == ShellStyle.TWOTONE } ?: upper
        // lit from the top left, like the face: the top catches it, the bottom is in its own shade
        fun lit(c: Hsl, by: Float) = c.copy(l = (c.l + by).coerceIn(.04f, .95f)).argb(alpha)

        val w = Tape.W / 2; val h = Tape.H / 2; val r = 3.2f
        // a corner's arc from [from] degrees, a quarter of a turn's half
        fun arc(cx: Float, cy: Float, from: Float) = (0..2).flatMap { i ->
            val a = Math.toRadians((from + i * 22.5f).toDouble()).toFloat()
            listOf(cx + r * cos(a), cy + r * sin(a))
        }
        fun run(nx: Float, ny: Float, colour: Int, vararg parts: List<Float>) = Run(parts.flatMap { it }.toFloatArray(), nx, ny, colour)
        val top = run(0f, -1f, lit(upper, .14f), arc(-w + r, -h + r, 225f), arc(w - r, -h + r, 270f))
        val bottom = run(0f, 1f, lit(lower, -.14f), arc(w - r, h - r, 45f), arc(-w + r, h - r, 90f))
        val sides = if (lower == upper) listOf(
            run(1f, 0f, lit(upper, -.08f), arc(w - r, -h + r, 315f), arc(w - r, h - r, 0f)),
            run(-1f, 0f, lit(upper, .04f), arc(-w + r, h - r, 135f), arc(-w + r, -h + r, 180f)),
        ) else listOf(
            run(1f, 0f, lit(upper, -.08f), arc(w - r, -h + r, 315f), listOf(w, 0f)),
            run(1f, 0f, lit(lower, -.08f), listOf(w, 0f), arc(w - r, h - r, 0f)),
            run(-1f, 0f, lit(lower, .04f), arc(-w + r, h - r, 135f), listOf(-w, 0f)),
            run(-1f, 0f, lit(upper, .04f), listOf(-w, 0f), arc(-w + r, -h + r, 180f)),
        )
        runs = sides + top + bottom
    }

    /**
     * Draws the sides of a tape whose face [m] puts in the world, [k] of the face's units to the millimetre. The
     * shell runs [THICK] back from the face.
     */
    fun draw(c: Canvas, cam: Camera, m: M4, k: Float) {
        val deep = -THICK * k
        fun at(x: Float, y: Float, z: Float) = cam.project(m.apply(x * k, y * k, z))
        fun to(x: Float, y: Float, z: Float, first: Boolean = false) {
            val (sx, sy) = at(x, y, z)
            if (first) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        // how wide a millimetre is on screen, near enough, for the seam
        seam.strokeWidth = .35f * k * m.dir(1f, 0f, 0f).len()
        for (r in runs) {
            val p = r.pts
            // does this side face the camera?
            val n = m.dir(r.nx, r.ny, 0f)
            val mid = m.apply(r.nx * Tape.W / 2 * k, r.ny * Tape.H / 2 * k, deep / 2)
            if (n.x * (cam.ox - mid.x) + n.y * (cam.oy - mid.y) + n.z * (cam.d - mid.z) <= 0f) continue
            path.rewind()
            for (i in p.indices step 2) to(p[i], p[i + 1], 0f, i == 0)
            for (i in p.size - 2 downTo 0 step 2) to(p[i], p[i + 1], deep)
            path.close()
            fill.color = r.colour
            c.drawPath(path, fill)
            // where the two halves of the shell meet
            path.rewind()
            for (i in p.indices step 2) to(p[i], p[i + 1], deep / 2, i == 0)
            c.drawPath(path, seam)
            if (r.nx != 0f) continue
            // the openings along the bottom (head and rollers), and the two record tabs along the top
            val y = r.ny * Tape.H / 2
            for ((x0, x1) in if (r.ny > 0f) HEAD else TABS) {
                path.rewind()
                to(x0 - Tape.W / 2, y, deep * .22f, true); to(x1 - Tape.W / 2, y, deep * .22f)
                to(x1 - Tape.W / 2, y, deep * .78f); to(x0 - Tape.W / 2, y, deep * .78f)
                path.close()
                c.drawPath(path, hole)
            }
        }
    }

    companion object {
        /** A cassette shell's thickness, mm. */
        const val THICK = 8.7f
        private val HEAD = listOf(31.8f to 36.2f, 44.4f to 56f, 64.2f to 68.6f)
        private val TABS = listOf(9f to 15f, 85.4f to 91.4f)
    }
}
