package app.cassettemate

import app.cassettemate.cassette.Ballistics
import app.cassettemate.cassette.LevelMeter
import app.cassettemate.cassette.LevelMeter.Place
import app.cassettemate.cassette.Tape
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import app.cassettemate.playback.LevelSink
import app.cassettemate.playback.Levels
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LevelMeterTest {
    private fun spot(w: Int, h: Int, density: Float, cutLeft: Int = 0, cutRight: Int = 0): LevelMeter.Spot? {
        val s = Tape.fitScale(max(w, h).toFloat(), min(w, h).toFloat())
        return LevelMeter.spot(w / s, h / s, s / density, cutLeft / s, cutRight / s)
    }

    @Test fun onlyScreensWithPlainMetalToSpareGetOne() {
        assertNull("HiBy R4, 16:9", spot(1334, 750, 2f))
        assertNull("small 16:9 phone", spot(854, 480, 1.5f))
        assertNull("18:9 is too tight", spot(2160, 1080, 2.625f))
        assertNull("16:10 tablet is too tight", spot(2560, 1600, 2f))
        assertEquals(Place.LEFT, spot(2400, 1080, 2.625f)!!.place)
        assertEquals(Place.LEFT, spot(2340, 1080, 2.625f)!!.place)
        assertEquals(Place.LEFT, spot(3200, 1440, 4f)!!.place)
        assertEquals(Place.BOTTOM, spot(2048, 1536, 2f)!!.place)
        assertEquals(Place.BOTTOM, spot(2208, 1840, 2.625f)!!.place)
    }

    @Test fun aCameraCutoutSendsItToTheOtherEnd() {
        assertEquals(Place.RIGHT, spot(2400, 1080, 2.625f, cutLeft = 100)!!.place)
        assertEquals(Place.LEFT, spot(2400, 1080, 2.625f, cutRight = 100)!!.place)
        assertNull("cutouts at both ends leave no room", spot(2400, 1080, 2.625f, cutLeft = 100, cutRight = 100))
    }

    @Test fun itStaysOnTheScreenAndClearOfTheCassette() {
        for ((w, h, d) in listOf(Triple(2400, 1080, 2.625f), Triple(2340, 1080, 2.625f), Triple(2048, 1536, 2f), Triple(2208, 1840, 2.625f))) {
            val s = Tape.fitScale(w.toFloat(), h.toFloat())
            val vw = w / s; val vh = h / s
            val m = LevelMeter(spot(w, h, d)!!, s)
            val b = m.bounds
            assertTrue("$w x $h on screen", b.left >= Tape.W / 2 - vw / 2 && b.right <= Tape.W / 2 + vw / 2 && b.top >= Tape.H / 2 - vh / 2 && b.bottom <= Tape.H / 2 + vh / 2)
            assertTrue("$w x $h off the cassette", b.right < -1.8f || b.left > Tape.W + 1.8f || b.top > Tape.H + 1.5f)
            assertTrue(m.onButton(m.buttonX, m.buttonY))
            assertTrue("the button only", !m.onButton(b.centerX(), b.centerY()))
        }
    }

    @Test fun lampsGoUpAtOnceAndFallSteadily() {
        assertEquals(0, LevelMeter.lit(0f))
        assertEquals(LevelMeter.DOTS, LevelMeter.lit(1f))
        val b = Ballistics()
        b.step(.9f, .016f)
        assertEquals(.9f, b.level, 0f)
        b.step(0f, .05f)
        assertTrue(b.level < .9f && b.level > .7f)
        assertEquals("the top lamp is held", .9f, b.peak, 0f)
        repeat(60) { b.step(0f, .05f) }
        assertTrue(b.still)
    }

    @Test fun audioIsMeasuredLeftAndRightAndReadWhenItIsHeard() {
        val rate = 48_000
        // a tenth of a second: full scale on the left, silence on the right
        fun pcm(encoding: Int): ByteBuffer {
            val bytes = mapOf(2 to 2, 4 to 4, 21 to 3, 22 to 4).getValue(encoding)
            val b = ByteBuffer.allocateDirect(4800 * 2 * bytes).order(ByteOrder.nativeOrder())
            repeat(4800) {
                when (encoding) {
                    2 -> { b.putShort(Short.MAX_VALUE); b.putShort(0) }
                    4 -> { b.putFloat(1f); b.putFloat(0f) }
                    22 -> { b.putInt(Int.MAX_VALUE); b.putInt(0) }
                    else -> { b.put(-1); b.put(-1); b.put(127); b.put(0); b.put(0); b.put(0) }
                }
            }
            b.flip()
            return b
        }
        val out = FloatArray(2)
        for (encoding in listOf(2, 4, 21, 22)) {
            Levels.clear()
            val b = pcm(encoding)
            Levels.measure(b, encoding, 2, rate, 1_000_000L)
            assertEquals("the audio is left where it was", 0, b.position())
            Levels.position(1_050_000L, 10L)
            Levels.read(out, 10L)
            assertEquals("encoding $encoding left", 1f, out[0], 0f)
            assertEquals("encoding $encoding right", 0f, out[1], 0f)
            // not yet heard, and long gone
            Levels.position(900_000L, 10L); Levels.read(out, 10L)
            assertEquals(0f, out[0], 0f)
            Levels.position(5_000_000L, 10L); Levels.read(out, 10L)
            assertEquals(0f, out[0], 0f)
        }
    }

    @Test fun thePlayersAudioGoesThroughUntouchedAndIsMeasuredOnce() {
        var calls = 0
        val seen = mutableListOf<Int>()
        // stands in for Android's way out: takes half a buffer, then the rest
        val under = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, m, args ->
            when (m.name) {
                "handleBuffer" -> {
                    val b = args[0] as ByteBuffer
                    seen += b.remaining()
                    calls++
                    b.position(if (calls == 1) b.limit() / 2 else b.limit())
                    calls > 1
                }
                "getCurrentPositionUs" -> 2_010_000L
                else -> null
            }
        } as AudioSink
        val sink = LevelSink(under)
        sink.configure(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2).setSampleRate(48_000).build(), 0, null)
        val out = FloatArray(2)
        sink.flush()
        Levels.read(out)                             // a meter is asking
        val b = ByteBuffer.allocateDirect(960 * 8).order(ByteOrder.nativeOrder())
        repeat(960) { b.putFloat(.5f); b.putFloat(.1f) }
        b.flip()
        sink.handleBuffer(b, 2_000_000L, 1)
        sink.handleBuffer(b, 2_000_000L, 1)
        assertEquals("all of it reached the output", listOf(960 * 8, 960 * 4), seen)
        sink.getCurrentPositionUs(false)
        Levels.read(out)
        assertEquals(Levels.level(.25), out[0], .001f)
        assertEquals(Levels.level(.01), out[1], .001f)
    }

    @Test fun nothingIsMeasuredUnlessAMeterIsAsking() {
        Levels.read(FloatArray(2), 1_000_000_000L)
        assertTrue(Levels.wanted(2_000_000_000L))
        assertTrue(!Levels.wanted(4_000_000_000L))
    }
}
