package app.cassettemate

import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.Hsl
import app.cassettemate.cassette.LabelPalette
import app.cassettemate.cassette.ShellPick
import app.cassettemate.cassette.ShellStyle
import app.cassettemate.cassette.contrast
import app.cassettemate.cassette.hueDiff

/**
 * Design-review prototypes, not part of the app: two ways to make the tapes less alike, worked on top of what the app
 * already decides from the art. They only choose colours, so each can be drawn with the app's own cassette renderer
 * (`ShowcaseShots.lookOptions`) and compared with how tapes look now.
 *
 * - [era]: the shell's colour comes from a palette of the album's decade (browns, golds and avocados in the 70s;
 *   primaries, whites and steel in the early 80s; neons and chrome later), taking whichever colours sit near the art's
 *   hue, so it still belongs to the album but isn't the same saturated mid-tone every time.
 * - [grounds]: the label's ground is no longer always near-black: it can be deep colour, cream paper or a bright solid.
 *
 * Both pick the same way every time for the same album (from its key), so a tape never changes between visits.
 */
object LookOptions {
    class P(val name: String, h: Float, s: Float, l: Float) { val c = Hsl(h, s, l) }

    private val seventies = listOf(
        P("harvest gold", 42f, .88f, .50f), P("burnt orange", 22f, .82f, .47f), P("avocado", 84f, .42f, .36f),
        P("chocolate", 20f, .50f, .20f), P("brick", 8f, .62f, .36f), P("sand", 38f, .40f, .78f), P("mustard", 48f, .78f, .44f),
    )
    private val earlyEighties = listOf(
        P("signal red", 4f, .82f, .47f), P("cobalt", 218f, .78f, .42f), P("studio white", 40f, .10f, .93f), P("black", 0f, 0f, .08f),
        P("steel grey", 212f, .06f, .58f), P("teal", 176f, .68f, .34f), P("violet", 272f, .50f, .36f), P("sun yellow", 51f, .95f, .54f),
    )
    private val lateEighties = listOf(
        P("hot pink", 330f, .88f, .57f), P("electric blue", 200f, .92f, .50f), P("acid lime", 88f, .78f, .48f), P("magenta", 298f, .72f, .46f),
        P("neon orange", 18f, .96f, .55f), P("turquoise", 172f, .82f, .42f), P("gunmetal", 215f, .08f, .25f), P("chrome", 210f, .04f, .78f),
    )

    fun palette(year: Int): List<P> = when { year < 1980 -> seventies; year < 1985 -> earlyEighties; else -> lateEighties }

    private fun hash(key: String, salt: Int = 0) = (key.hashCode() * 31 + salt) and 0x7fffffff

    /** The era palette's colours that sit near [h] (a neutral art takes the neutrals); the nearest one if none do. */
    private fun near(pal: List<P>, h: Float, neutralArt: Boolean): List<P> {
        val eligible = pal.filter { if (it.c.s < .15f) neutralArt else !neutralArt && hueDiff(it.c.h, h) <= 70f }
        return eligible.ifEmpty { listOf(pal.minBy { if (it.c.s < .15f) 999f else hueDiff(it.c.h, h) }) }
    }

    /** The shell for an album of [year], from the art's own pick [now]. */
    fun era(now: ShellPick, year: Int, key: String): Pair<ShellPick, String> {
        if (now.style == ShellStyle.CLEAR) return now to "clear (as now)"
        val pal = palette(year)
        val neutralArt = now.shell.s < .2f
        val main = near(pal, now.shell.h, neutralArt).let { it[hash(key) % it.size] }
        val shell2 = if (now.shell2 != null) {
            val others = pal.filter { it !== main && hueDiff(it.c.h, main.c.h) >= 55f || (it !== main && it.c.s < .15f) }
            others[hash(key, 7) % others.size].c
        } else null
        val picked = ShellPick(now.style, if (now.style == ShellStyle.TINTED) main.c.copy(l = main.c.l.coerceIn(.34f, .5f)) else main.c, shell2, now.why)
        return picked to main.name
    }

    enum class Ground(val title: String) { INK("ink"), DEEP("deep colour"), PAPER("paper"), BRIGHT("bright") }

    fun groundOf(key: String): Ground = Ground.entries[hash(key, 3) % Ground.entries.size]

    /** The label's colours with a ground other than near-black, as well as near-black. */
    fun grounds(now: LabelPalette, key: String, shell: Hsl? = null): Pair<LabelPalette, Ground> {
        var g = groundOf(key)
        val v = now.vivid
        // a ground close to the shell's colour makes the label vanish into it: take the next one along that doesn't
        fun clashes(k: Ground): Boolean {
            val bg = when (k) {
                Ground.INK -> return false
                Ground.DEEP -> Hsl(v.h, .6f, .2f)
                Ground.PAPER -> Hsl(now.light.h, .3f, .9f)
                Ground.BRIGHT -> Hsl(v.h, maxOf(.72f, v.s), v.l.coerceIn(.46f, .58f))
            }
            return shell != null && contrast(bg, shell) < 1.5f && (shell.s < .2f || bg.s < .2f || hueDiff(bg.h, shell.h) < 45f)
        }
        var tries = 0
        while (clashes(g) && tries++ < Ground.entries.size) g = Ground.entries[(g.ordinal + 1) % Ground.entries.size]
        return when (g) {
            Ground.INK -> now to g
            Ground.DEEP -> {
                val bg = Hsl(v.h, .6f, .2f)
                now.copy(labelBg = bg, acc = lift(now.acc, bg), fg = Hsl(v.h, .25f, .92f)) to g
            }
            Ground.PAPER -> {
                val bg = Hsl(now.light.h, .3f, .9f)
                val ink = Hsl(now.dark.h, .4f, .14f)
                now.copy(labelBg = bg, acc = sink(Hsl(v.h, .8f, .36f), bg), fg = ink, paper = bg) to g
            }
            Ground.BRIGHT -> {
                val bg = Hsl(v.h, maxOf(.72f, v.s), v.l.coerceIn(.46f, .58f))
                val text = if (contrast(Hsl.WHITE, bg) >= contrast(Hsl.BLACK, bg)) Hsl(0f, 0f, 1f) else Hsl(0f, 0f, .08f)
                now.copy(labelBg = bg, acc = text, fg = text) to g
            }
        }
    }

    /** Lightens [c] until it reads on the dark [bg]. */
    private fun lift(c: Hsl, bg: Hsl): Hsl { var x = c; while (contrast(x, bg) < 5f && x.l < .95f) x = x.copy(l = x.l + .04f); return x }

    /** Darkens [c] until it reads on the light [bg]. */
    private fun sink(c: Hsl, bg: Hsl): Hsl { var x = c; while (contrast(x, bg) < 5f && x.l > .05f) x = x.copy(l = x.l - .04f); return x }

    fun withShell(look: CassetteLook, shell: ShellPick) = CassetteLook(shell, look.pal, look.art, look.smartY, look.layout, look.text)
    fun withPal(look: CassetteLook, pal: LabelPalette) = CassetteLook(look.shell, pal, look.art, look.smartY, look.layout, look.text)
}
