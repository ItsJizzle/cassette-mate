package app.cassettemate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * More made-up albums for the project page's pictures (`ShowcaseShots`): busier, brighter covers in a wider run of
 * colours, so the shell and label the app itself picks from each cover show how much range it has. The app's own
 * choice of colours is not touched. These covers are invented replacements for your own album artwork.
 */
object WallArt {
    private fun ink(vararg hex: Long) = IntArray(hex.size) { (0xFF000000 or hex[it]).toInt() }

    /** An invented album: its cover is one of [cover]'s kinds in these four inks. */
    class Spec(val artist: String, val title: String, val year: Int, val genre: String, val kind: Int, val inks: IntArray)

    private fun s(artist: String, title: String, year: Int, genre: String, kind: Int, inks: IntArray) = Spec(artist, title, year, genre, kind, inks)

    /** Albums with loud, varied covers (hues across the wheel, light and dark grounds), so the app's own pick of shell and label shows its range. */
    val all = listOf(
        s("Sunny Ray Collective", "Golden Hour Boogie", 1976, "funk", 8, ink(0x3B1F0E, 0xF2A83B, 0xE8651A, 0x8C2A12)),
        s("Flower Bed Orchestra", "Petal Soul", 1971, "psychedelic", 16, ink(0xF1E3BD, 0xE8651A, 0xC9A227, 0x5B7B3A)),
        s("Mister Mustard", "Hot Wax and Chrome", 1978, "disco", 12, ink(0x4A1C14, 0xF2B233, 0xD94F1E, 0xF3E6C8)),
        s("Brick Lane Band", "Seven Inch Sunday", 1975, "classic rock", 9, ink(0xEADFC3, 0x8E2F1E, 0x3A2A20, 0xD99A2B)),
        s("Sandstone", "Desert Radio", 1977, "prog", 18, ink(0x2A1A3A, 0xE0A458, 0xB5532A, 0xF1E3BD)),
        s("The Velvet Elephants", "Late Night Lava", 1974, "psychedelic", 15, ink(0x1F1235, 0xFF8A00, 0xE0245E, 0x5BC0BE)),
        s("Cinnamon Skyway", "Funky Weather", 1979, "soul", 13, ink(0xF4E1B5, 0xE8651A, 0xB5322A, 0x7A4B1E)),
        s("Avocado Drive", "Shag Carpet Sessions", 1973, "folk", 6, ink(0xEFE2BF, 0x6E8B3D, 0xE8651A, 0x3A2A20)),
        s("Tangerine Tide", "Surf and Turf", 1978, "rock", 10, ink(0x2B1B4D, 0xFF9E3D, 0xF25C54, 0xFFE066)),
        s("Signal Fire", "Red Alert", 1981, "punk", 17, ink(0x111111, 0xE63946, 0xF1FAEE, 0xF4D35E)),
        s("Cobalt Club", "Blue Monday Morning", 1983, "synthpop", 11, ink(0x0B1B4D, 0x2F6BFF, 0xFFD23F, 0xFF4F8B)),
        s("Studio White", "Clean Sheets", 1982, "pop", 14, ink(0xF5F5F0, 0x1F1F1F, 0xE63946, 0x2F6BFF)),
        s("Black Box Theatre", "Dark Room", 1984, "metal", 17, ink(0x0C0C0C, 0xC21F1F, 0xBFBFBF, 0xF0C419)),
        s("Steel Harbour", "Concrete Poems", 1983, "electronic", 14, ink(0x1B2733, 0x7FA6C9, 0xE9EEF2, 0xF26B21)),
        s("Teal Telephone", "Party Line", 1982, "synthpop", 7, ink(0x0E5A5A, 0xFF6F91, 0xFFD166, 0xF9F7F0)),
        s("Violet Hush", "After Dark", 1984, "synthwave", 2, ink(0x1B0B3A, 0xFF4FD8, 0x38E8FF, 0xFFB347)),
        s("Lemon Drop Parade", "Sherbet Sky", 1981, "ska", 9, ink(0xFFF3B0, 0x111111, 0xE63946, 0x2A9D8F)),
        s("Chromatic Gate", "Ghost in the Gate", 1982, "trance", 8, ink(0x0F0F1A, 0x7B2FF7, 0xF107A3, 0x00F5D4)),
        s("Hot Pink Hotline", "Call Me Tomorrow", 1986, "pop", 7, ink(0x1A1A40, 0xFF2E93, 0x00E5FF, 0xFFE600)),
        s("Electric Avenue Kids", "Voltage", 1987, "electronic", 17, ink(0x050B2E, 0x00B4FF, 0xFFE600, 0xFF2E93)),
        s("Acid Lime Orchestra", "Rave On Rewind", 1989, "house", 15, ink(0x0A0A0A, 0xB6FF00, 0xFF2E93, 0x00E5FF)),
        s("Magenta Mile", "Glossy Pages", 1988, "pop", 12, ink(0x2B0A3D, 0xFF3CAC, 0x784BA0, 0x2B86C5)),
        s("Fluoro Sunset", "Boulevard", 1987, "synthwave", 0, ink(0x1B0B3A, 0xFFD23F, 0xFF6B35, 0xE0245E)),
        s("Turquoise Tides", "Pool Party", 1990, "hip hop", 10, ink(0x00334E, 0x00E5C4, 0xFF6F61, 0xFFE66D)),
        s("Gunmetal Gospel", "Heavy Rotation", 1986, "metal", 11, ink(0x101820, 0xF2AA4C, 0x9FA8B3, 0xE63946)),
        s("Chrome Cherub", "Mirror Ball", 1988, "disco", 13, ink(0xE9ECEF, 0xFF2E93, 0x3C91E6, 0x1A1A2E)),
        s("Day-Glo Dynamite", "Turn It Up", 1991, "grunge", 14, ink(0xFFF200, 0xFF2E93, 0x00B4FF, 0x111111)),
    )

    /** The covers: loud, busy and bright, in the manner of the time. */
    fun cover(kind: Int, k: IntArray): Bitmap {
        val b = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(kind * 7919L + k[1])
        fun fill(colour: Int) = p.apply { shader = null; style = Paint.Style.FILL; color = colour }
        fun line(colour: Int, w: Float) = p.apply { shader = null; style = Paint.Style.STROKE; color = colour; strokeWidth = w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        c.drawColor(k[0])
        when (kind) {
            7 -> { // confetti: squiggles, triangles, rings and dots
                c.drawRect(0f, 640f, 1000f, 1000f, fill(k[1]))
                repeat(46) {
                    val x = rnd.nextFloat() * 1000; val y = rnd.nextFloat() * 1000; val r = 40f + rnd.nextFloat() * 90
                    val col = k[1 + rnd.nextInt(3)].let { if (it == k[1] && y > 640) k[2] else it }
                    when (rnd.nextInt(5)) {
                        0 -> c.drawCircle(x, y, r * .6f, fill(col))
                        1 -> c.drawPath(Path().apply { moveTo(x, y - r); lineTo(x + r, y + r); lineTo(x - r, y + r); close() }, fill(col))
                        2 -> c.drawCircle(x, y, r * .6f, line(col, 16f))
                        3 -> c.drawPath(Path().apply { moveTo(x - r, y); for (i in 1..4) quadTo(x - r + i * r / 2 - r / 4, y + if (i % 2 == 0) 40 else -40, x - r + i * r / 2, y) }, line(col, 16f))
                        else -> c.drawRect(x - r / 2, y - r / 2, x + r / 2, y + r / 2, fill(col))
                    }
                }
                c.drawCircle(500f, 500f, 190f, fill(k[0])); c.drawCircle(500f, 500f, 150f, fill(k[2])); c.drawCircle(500f, 500f, 80f, fill(k[3]))
            }
            8 -> { // sunburst
                val cx = 500f; val cy = 560f
                for (i in 0 until 28) {
                    val a0 = i * 2 * PI / 28; val a1 = (i + .5) * 2 * PI / 28
                    c.drawPath(Path().apply {
                        moveTo(cx, cy); lineTo(cx + 1500 * cos(a0).toFloat(), cy + 1500 * sin(a0).toFloat()); lineTo(cx + 1500 * cos(a1).toFloat(), cy + 1500 * sin(a1).toFloat()); close()
                    }, fill(if (i % 2 == 0) k[1] else k[2]))
                }
                c.drawCircle(cx, cy, 300f, fill(k[0])); c.drawCircle(cx, cy, 260f, fill(k[3])); c.drawCircle(cx, cy, 180f, fill(k[1])); c.drawCircle(cx, cy, 90f, fill(k[0]))
            }
            9 -> { // diagonal bands over a checkerboard
                for (r in 0 until 3) for (cc in 0 until 8) if ((r + cc) % 2 == 0) c.drawRect(cc * 125f, 625f + r * 125f, cc * 125f + 125, 750f + r * 125f, fill(k[1]))
                for (i in 0 until 5) c.drawPath(Path().apply { moveTo(-200f + i * 240, 620f); lineTo(100f + i * 240, 0f); lineTo(260f + i * 240, 0f); lineTo(-40f + i * 240, 620f); close() }, fill(k[2 + i % 2]))
                c.drawCircle(500f, 420f, 200f, fill(k[0])); c.drawCircle(500f, 420f, 200f, line(k[1], 26f)); c.drawCircle(500f, 420f, 110f, fill(k[3]))
            }
            10 -> { // tropical sunset with a palm
                val sky = listOf(k[0], k[1], k[2])
                for (i in 0 until 9) c.drawRect(0f, i * 70f, 1000f, i * 70f + 72, fill(sky[(i * 3 / 9).coerceIn(0, 2)]))
                c.drawCircle(560f, 520f, 210f, fill(k[3]))
                c.drawRect(0f, 640f, 1000f, 1000f, fill(k[0]))
                for (i in 0 until 6) c.drawRect(0f, 660f + i * 56f, 1000f, 660f + i * 56f + 14 + i * 4, fill(k[1 + i % 2]))
                val dark = 0xFF0B0B14.toInt()
                c.drawPath(Path().apply { moveTo(180f, 1000f); quadTo(210f, 640f, 330f, 380f) }, line(dark, 30f))
                for (a in listOf(-160f, -125f, -90f, -55f, -20f, 15f)) {
                    val rad = Math.toRadians(a.toDouble())
                    val ex = 330f + 240 * cos(rad).toFloat(); val ey = 380f + 170 * sin(rad).toFloat() + 70
                    c.drawPath(Path().apply { moveTo(330f, 380f); quadTo(330f + 130 * cos(rad).toFloat(), 380f - 90, ex, ey) }, line(dark, 22f))
                }
            }
            11 -> { // skyline at dusk
                for (i in 0 until 8) c.drawRect(0f, i * 90f, 1000f, i * 90f + 92, fill(listOf(k[0], k[0], k[1], k[1], k[3], k[3], k[0], k[0])[i]))
                c.drawCircle(720f, 330f, 150f, fill(k[2]))
                var x = -20f
                while (x < 1000f) {
                    val w = 70f + rnd.nextInt(70); val h = 200f + rnd.nextInt(380)
                    c.drawRect(x, 1000f - h, x + w, 1000f, fill(0xFF08080F.toInt()))
                    var wy = 1000f - h + 24
                    while (wy < 970f) { var wx = x + 12; while (wx < x + w - 14) { if (rnd.nextInt(3) > 0) c.drawRect(wx, wy, wx + 10, wy + 14, fill(k[2])); wx += 22 }; wy += 30 }
                    x += w + 6
                }
            }
            12 -> { // halftone dots
                c.drawCircle(660f, 360f, 300f, fill(k[2]))
                for (r in 0 until 26) for (cc in 0 until 26) {
                    val d = kotlin.math.hypot(cc * 40f - 340f, r * 40f - 660f) / 900f
                    val rad = (1f - d).coerceIn(.05f, 1f) * 20f
                    c.drawCircle(cc * 40f + 20, r * 40f + 20, rad, fill(if ((r + cc) % 7 == 0) k[3] else k[1]))
                }
                c.drawRect(0f, 430f, 1000f, 520f, fill(k[0])); c.drawRect(0f, 450f, 1000f, 470f, fill(k[3]))
            }
            13 -> { // ribbons
                for (i in 0 until 12) c.drawPath(Path().apply { moveTo(-60f, 40f + i * 90f); cubicTo(300f, -240f + i * 90f, 620f, 560f + i * 90f - 400, 1060f, 100f + i * 90f - 200) }, line(k[1 + i % 3], 64f))
                c.drawCircle(500f, 500f, 160f, fill(k[0])); c.drawCircle(500f, 500f, 120f, line(k[1], 22f))
            }
            14 -> { // zig-zag triangles
                for (row in 0 until 8) for (col in 0 until 11) {
                    val x = col * 100f - (row % 2) * 50f; val y = row * 125f
                    c.drawPath(Path().apply { moveTo(x, y + 125); lineTo(x + 50, y); lineTo(x + 100, y + 125); close() }, fill(k[1 + (row + col) % 3]))
                }
                c.drawRect(0f, 420f, 1000f, 600f, fill(k[0])); c.drawRect(0f, 440f, 1000f, 460f, fill(k[2])); c.drawRect(0f, 560f, 1000f, 580f, fill(k[1]))
                c.drawCircle(500f, 510f, 130f, fill(k[3]))
            }
            15 -> { // three spirals
                for (arm in 0 until 3) {
                    val path = Path(); var first = true
                    var t = 0f
                    while (t < 36f) {
                        val a = t + arm * 2 * PI.toFloat() / 3
                        val x = 500 + 13f * t * cos(a); val y = 500 + 13f * t * sin(a)
                        if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y)
                        t += .08f
                    }
                    c.drawPath(path, line(k[1 + arm], 52f))
                }
                c.drawCircle(500f, 500f, 40f, fill(k[0]))
            }
            16 -> { // flower power
                for (f in 0 until 9) {
                    val x = 110f + (f % 3) * 390 + (f / 3 % 2) * 60; val y = 130f + (f / 3) * 360; val r = 60f + (f * 37 % 30)
                    c.drawLine(x, y, x, y + 520f, line(k[3], 14f))
                    for (pt in 0 until 8) { val a = pt * PI / 4; c.drawCircle(x + r * 1.1f * cos(a).toFloat(), y + r * 1.1f * sin(a).toFloat(), r * .75f, fill(k[1 + (f + pt % 2) % 2])) }
                    c.drawCircle(x, y, r * .8f, fill(k[3])); c.drawCircle(x, y, r * .4f, fill(k[0]))
                }
            }
            17 -> { // starbursts
                fun star(cx: Float, cy: Float, ro: Float, ri: Float, n: Int, col: Int) {
                    c.drawPath(Path().apply { for (i in 0 until n * 2) { val a = i * PI / n - PI / 2; val r = if (i % 2 == 0) ro else ri; val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }, fill(col))
                }
                star(500f, 500f, 520f, 300f, 14, k[1]); star(500f, 500f, 380f, 220f, 14, k[2]); star(500f, 500f, 250f, 150f, 14, k[0]); c.drawCircle(500f, 500f, 120f, fill(k[3]))
                for (i in 0 until 6) c.drawRect(0f, 60f + i * 22f, 300f - i * 30, 76f + i * 22f, fill(k[3]))
            }
            18 -> { // a ringed planet over the stars
                repeat(90) { c.drawCircle(rnd.nextFloat() * 1000, rnd.nextFloat() * 1000, 2f + rnd.nextFloat() * 5, fill(k[3])) }
                c.save(); c.rotate(-22f, 500f, 500f)
                c.drawArc(RectF(60f, 380f, 940f, 620f), 180f, 180f, false, line(k[3], 34f))
                c.drawCircle(500f, 500f, 270f, fill(k[1]))
                c.save(); c.clipPath(Path().apply { addCircle(500f, 500f, 270f, Path.Direction.CW) })
                for (i in 0 until 6) c.drawRect(200f, 260f + i * 80f, 800f, 290f + i * 80f + (i % 2) * 20, fill(k[2]))
                c.restore()
                c.drawArc(RectF(60f, 380f, 940f, 620f), 0f, 180f, false, line(k[3], 34f))
                c.restore()
            }
        }
        return b
    }
}
