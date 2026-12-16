package app.cassettemate

import app.cassettemate.playback.CUE_GRAIN_MS
import app.cassettemate.playback.CUE_PITCH
import app.cassettemate.playback.chatterGrain
import app.cassettemate.playback.cueGrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** The sound of a tape wound past the head. */
class CueSoundTest {
    private val rate = 44_100
    private fun tone(hz: Float, ms: Int) = ShortArray(rate * ms / 1000) { (8000 * sin(2 * PI * hz * it / rate)).toInt().toShort() }
    private fun crossings(a: ShortArray) = (1 until a.size).count { (a[it - 1] < 0) != (a[it] < 0) }
    private val none = object : Random() { override fun nextBits(bitCount: Int) = if (bitCount >= 24) 1 shl 23 else 0 }   // no hiss: nextFloat is one half

    @Test fun theMusicComesOutHigherByThePitch() {
        val src = tone(300f, (CUE_GRAIN_MS * CUE_PITCH).toInt() + 1)
        val out = cueGrain(src, rate, rate, backwards = false, noise = none)
        assertEquals(rate * CUE_GRAIN_MS / 1000, out.size)
        val hz = crossings(out) / 2f / (CUE_GRAIN_MS / 1000f)
        assertEquals(300f * CUE_PITCH, hz, 30f)
    }

    @Test fun rewindingPlaysItBackwards() {
        // quiet for the first half, loud for the second
        val src = tone(300f, 210).also { for (i in 0 until it.size / 2) it[i] = (it[i] / 10).toShort() }
        fun loudness(a: ShortArray, from: Int, to: Int) = (from until to).sumOf { abs(a[it].toInt()) }
        val on = cueGrain(src, rate, rate, backwards = false, noise = none)
        val back = cueGrain(src, rate, rate, backwards = true, noise = none)
        assertTrue(loudness(on, 0, on.size / 3) * 3 < loudness(on, on.size * 2 / 3, on.size))
        assertTrue(loudness(back, 0, back.size / 3) > 3 * loudness(back, back.size * 2 / 3, back.size))
    }

    @Test fun burstsStartAndEndSoftly_soTheyDontClick() {
        for (g in listOf(cueGrain(tone(500f, 220), rate, rate, false), chatterGrain(rate, false, Random(3)), chatterGrain(rate, true, Random(4)))) {
            assertTrue(abs(g.first().toInt()) < 600); assertTrue(abs(g.last().toInt()) < 600)
            assertTrue("it can be heard", g.maxOf { abs(it.toInt()) } > 1500)
        }
    }

    @Test fun nothingReadIsSilence() = assertTrue(cueGrain(ShortArray(0), rate, rate, false).all { it == 0.toShort() })
}
