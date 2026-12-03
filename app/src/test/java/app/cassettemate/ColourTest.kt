package app.cassettemate

import app.cassettemate.cassette.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ColourTest {
    private val n = ArtLook.N
    private fun flat(c: Int) = IntArray(n * n) { c }
    private fun halves(a: Int, b: Int) = IntArray(n * n) { if (it % n < n / 2) a else b }
    private fun noise(seed: Int, dark: Boolean): IntArray {
        val r = Random(seed)
        return IntArray(n * n) {
            val v = if (dark) r.nextInt(90) else 160 + r.nextInt(95)
            (0xFF shl 24) or ((v + r.nextInt(-15, 15)).coerceIn(0, 255) shl 16) or (v shl 8) or (v + r.nextInt(-10, 10)).coerceIn(0, 255)
        }
    }

    @Test fun hslRoundTrips() {
        for (c in listOf(0xFFE01010.toInt(), 0xFF10A040.toInt(), 0xFF2050D0.toInt(), 0xFF808080.toInt())) {
            val h = Hsl.of((c shr 16) and 255, (c shr 8) and 255, c and 255)
            val back = h.argb()
            for (s in listOf(16, 8, 0)) assertEquals(((c shr s) and 255).toDouble(), ((back shr s) and 255).toDouble(), 1.0)
        }
    }

    @Test fun plainRedArtGetsSolidRedShell() {
        val look = analyse(flat(0xFFD02020.toInt()))
        assertFalse(look.busy)
        val pick = autoShell(look)
        assertEquals(ShellStyle.SOLID, pick.style)
        assertEquals("red", colourName(pick.shell.h))
    }

    @Test fun twoStrongColoursGetTwoTone() {
        val pick = autoShell(analyse(halves(0xFFD02020.toInt(), 0xFF2040D0.toInt())))
        assertEquals(ShellStyle.TWOTONE, pick.style)
        assertNotNull(pick.shell2)
    }

    @Test fun greyArtGetsANeutral() {
        assertEquals(Hsl(0f, 0f, .08f), autoShell(analyse(flat(0xFF151515.toInt()))).shell)
        assertEquals(42f, autoShell(analyse(flat(0xFFE8E8E8.toInt()))).shell.h)
    }

    @Test fun noisyArtIsBusy() {
        val dark = analyse(noise(1, dark = true))
        assertTrue(dark.busy)
        assertEquals(ShellStyle.TINTED, autoShell(dark).style)
        assertEquals(ShellStyle.CLEAR, autoShell(analyse(noise(2, dark = false))).style)
    }

    @Test fun labelTextAlwaysReadable() {
        for (art in listOf(flat(0xFFD02020.toInt()), flat(0xFF101010.toInt()), flat(0xFFF0F0F0.toInt()), halves(0xFF203080.toInt(), 0xFFF0C020.toInt()), noise(3, true))) {
            val p = derivePalette(analyse(art))
            assertTrue("accent on label ${contrast(p.acc, p.labelBg)}", contrast(p.acc, p.labelBg) >= 4.5f)
            assertTrue("ink on paper", contrast(p.ink, p.paper) >= 7f)
        }
    }

    @Test fun bestCropFindsTheDetail() {
        // detail only in the bottom third
        val px = IntArray(n * n) { if (it / n > n * 2 / 3 && ((it % n) / 2 + (it / n) / 2) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        assertTrue(smartY(analyse(px)) > .3f)
    }
}
