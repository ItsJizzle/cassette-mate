package app.cassettemate.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * The left and right levels of what the app's own player is sounding, for the meter. The player hands audio to Android
 * well before it's heard, so each stretch is kept with its time and looked up again as that time comes out of the
 * speaker. Times are microseconds on the player's clock.
 */
object Levels {
    /** Each stretch measured, in microseconds: short enough to follow a beat. */
    private const val STEP_US = 20_000L
    private const val SLOTS = 512                  // about ten seconds
    private const val FLOOR_DB = -40f              // no dots
    private const val TOP_DB = -3f                 // every dot
    /** Nothing is measured unless a meter has asked in the last two seconds. */
    private const val WANTED_NS = 2_000_000_000L

    private val from = LongArray(SLOTS)
    private val to = LongArray(SLOTS)
    private val left = FloatArray(SLOTS)
    private val right = FloatArray(SLOTS)
    private var next = 0
    private var posUs = 0L
    private var posAt = 0L
    private var asked = 0L

    @Synchronized fun wanted(now: Long = System.nanoTime()) = asked != 0L && now - asked < WANTED_NS

    @Synchronized fun clear() { from.fill(0); to.fill(0); posAt = 0 }

    /** Where the sound coming out has got to, as of [now] (nanoseconds). */
    @Synchronized fun position(us: Long, now: Long = System.nanoTime()) { posUs = us; posAt = now }

    @Synchronized private fun add(startUs: Long, endUs: Long, l: Float, r: Float) {
        from[next] = startUs; to[next] = endUs; left[next] = l; right[next] = r
        next = (next + 1) % SLOTS
    }

    /** Puts the levels being heard at [now] into [out] (left, right; 0 to 1). Nothing known is silence. */
    @Synchronized fun read(out: FloatArray, now: Long = System.nanoTime()) {
        asked = now
        out[0] = 0f; out[1] = 0f
        if (posAt == 0L) return
        // carried on from the last report, but not far: a player that has stopped reporting has stopped
        val at = posUs + ((now - posAt) / 1000).coerceIn(0, 200_000)
        for (k in 1..SLOTS) {
            val i = (next - k + SLOTS) % SLOTS
            if (at >= from[i] && at < to[i]) { out[0] = left[i]; out[1] = right[i]; return }
        }
    }

    /** A level from 0 to 1 for a stretch whose mean square (of full scale) is [meanSquare]. */
    fun level(meanSquare: Double): Float {
        if (meanSquare <= 0.0) return 0f
        val db = (20 * log10(sqrt(meanSquare))).toFloat()
        return ((db - FLOOR_DB) / (TOP_DB - FLOOR_DB)).coerceIn(0f, 1f)
    }

    /**
     * Measures the audio left in [buffer] (which is not moved), starting at [startUs]. The first two channels are
     * read; one channel counts for both.
     */
    fun measure(buffer: ByteBuffer, encoding: Int, channels: Int, rate: Int, startUs: Long) {
        val bytes = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2; C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4; else -> return
        }
        if (channels < 1 || rate <= 0) return
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        val frame = bytes * channels
        val first = b.position()
        val frames = b.remaining() / frame
        val step = (rate * STEP_US / 1_000_000).toInt().coerceAtLeast(1)
        fun sample(at: Int): Double = when (encoding) {
            C.ENCODING_PCM_16BIT -> b.getShort(at) / 32768.0
            C.ENCODING_PCM_FLOAT -> b.getFloat(at).toDouble()
            C.ENCODING_PCM_32BIT -> b.getInt(at) / 2147483648.0
            // packed little-endian, as Android's 24-bit audio is
            else -> (((b.get(at + 2).toInt() shl 16) or ((b.get(at + 1).toInt() and 255) shl 8) or (b.get(at).toInt() and 255)) / 8388608.0)
        }
        var i = 0
        while (i < frames) {
            val n = minOf(step, frames - i)
            var l = 0.0; var r = 0.0
            for (f in i until i + n) {
                val at = first + f * frame
                val a = sample(at); l += a * a
                val c = if (channels > 1) sample(at + bytes) else a; r += c * c
            }
            add(startUs + i * 1_000_000L / rate, startUs + (i + n) * 1_000_000L / rate, level(l / n), level(r / n))
            i += n
        }
    }
}

/** The player's way out to Android, watched for the meter. The audio goes through exactly as it came. */
@OptIn(UnstableApi::class)
class LevelSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var format: Format? = null
    private var measured = C.TIME_UNSET

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        format = inputFormat
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // the same buffer comes round again until it has all been taken: measure it once
        val f = format
        if (f != null && presentationTimeUs != measured && Levels.wanted()) {
            measured = presentationTimeUs
            Levels.measure(buffer, f.pcmEncoding, f.channelCount, f.sampleRate, presentationTimeUs)
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        super.getCurrentPositionUs(sourceEnded).also { if (it != AudioSink.CURRENT_POSITION_NOT_SET) Levels.position(it) }

    override fun flush() {
        measured = C.TIME_UNSET
        Levels.clear()
        super.flush()
    }
}
