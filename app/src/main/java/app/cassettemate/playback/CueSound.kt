package app.cassettemate.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** How much higher and faster the tape sounds while it's wound against the head. */
const val CUE_PITCH = 2.8f
/** One burst of sound, milliseconds. They run end to end: the chatter of a tape going by too fast. */
const val CUE_GRAIN_MS = 75

/**
 * The sound of one burst: [src] (mono, [srcRate]) sped up [CUE_PITCH] times, run backwards when rewinding, thinned
 * out as a tape lifted half off the head is, with a little hiss and a soft start and end. [outRate] is the player's.
 */
fun cueGrain(src: ShortArray, srcRate: Int, outRate: Int, backwards: Boolean, noise: Random = Random(1)): ShortArray {
    val n = outRate * CUE_GRAIN_MS / 1000
    val out = ShortArray(n)
    if (src.size < 2) return out
    val step = srcRate * CUE_PITCH / outRate
    val ramp = (outRate * 6 / 1000).coerceAtLeast(1)
    var last = 0f
    var high = 0f
    for (i in 0 until n) {
        val at = (i * step).coerceAtMost((src.size - 1).toFloat())
        val back = if (backwards) src.size - 1 - at else at
        val a = back.toInt().coerceIn(0, src.size - 2)
        val v = src[a] + (src[a + 1] - src[a]) * (back - a)
        high = .9f * (high + v - last); last = v   // the low end goes
        val edge = (minOf(i, n - 1 - i).toFloat() / ramp).coerceAtMost(1f)
        out[i] = ((high * .8f + (noise.nextFloat() - .5f) * 500f) * edge).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
}

/**
 * A burst of sped-up nonsense, for when the music itself can't be had (another app is playing it): a few quick
 * squeaky syllables with their overtones, like voices and instruments gone by too fast to make out.
 */
fun chatterGrain(outRate: Int, backwards: Boolean, noise: Random): ShortArray {
    val n = outRate * CUE_GRAIN_MS / 1000
    val out = ShortArray(n)
    val parts = 3
    for (p in 0 until parts) {
        val from = n * p / parts
        val len = n * (p + 1) / parts - from
        val pitch = 500f + noise.nextFloat() * 1300f
        val bend = .7f + noise.nextFloat() * .7f
        val loud = 2500f + noise.nextFloat() * 4500f
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toFloat() / len
            val x = if (backwards) 1f - t else t
            phase += 2 * PI * pitch * (1f + (bend - 1f) * x) / outRate
            val wave = sin(phase) + .5 * sin(2 * phase) + .3 * sin(3.02 * phase)
            val env = sin(PI * t) * (if (backwards) .35 + .65 * t else 1.0 - .65 * t)
            out[from + i] = (wave * env * loud * .6 + (noise.nextFloat() - .5f) * 700f * sin(PI * t)).toInt().coerceIn(-32768, 32767).toShort()
        }
    }
    return out
}

/**
 * Plays the cue and review sound while FF or REW is held. With [source] (one of our own player's tracks) it's that
 * music from wherever the tape has got to ([position], milliseconds), sped up, backwards when rewinding; without
 * one, or if it can't be read, the chatter. It has a thread of its own, and lets everything go when [stop]ped.
 */
class CueSound(private val ctx: Context, private val source: Uri?, private val backwards: Boolean, private val position: () -> Long) {
    @Volatile private var running = true

    private val thread = Thread({ runCatching { play() } }, "CM cue").apply { start() }

    fun stop() { running = false }

    private fun play() {
        val rate = 44_100
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate * CUE_GRAIN_MS * 2 * 2 / 1000))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        var reader = source?.let { uri -> runCatching { PcmReader(ctx, uri) }.onFailure { Log.w("CM.Cue", "can't read the track", it) }.getOrNull() }
        val noise = Random(System.nanoTime())
        try {
            track.play()
            while (running) {
                val r = reader
                var grain: ShortArray? = null
                if (r != null) grain = runCatching {
                    val len = (CUE_GRAIN_MS * CUE_PITCH).toInt()
                    // rewinding, the stretch just behind where we are, played from its far end
                    val from = if (backwards) position() - len else position()
                    cueGrain(r.read(from.coerceAtLeast(0), len), r.rate, rate, backwards, noise)
                }.getOrElse { Log.w("CM.Cue", "can't read the track", it); r.release(); reader = null; null }
                if (!running) break
                val g = grain ?: chatterGrain(rate, backwards, noise)
                track.write(g, 0, g.size)   // waits for room, which keeps time
            }
        } finally {
            reader?.release()
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }
}

/** Short stretches of a track as mono samples, from anywhere in it. */
private class PcmReader(ctx: Context, uri: Uri) {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    var rate: Int = 44_100
        private set
    private var channels = 2
    private var float = false
    private val info = MediaCodec.BufferInfo()

    init {
        try {
            extractor.setDataSource(ctx, uri, null)
            val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            val format = extractor.getTrackFormat(index)
            extractor.selectTrack(index)
            note(format)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
        } catch (e: Exception) {
            extractor.release()
            throw e
        }
    }

    private fun note(f: MediaFormat) {
        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
    }

    /** [lengthMs] of the track from [fromMs]; less at the very end. */
    fun read(fromMs: Long, lengthMs: Int): ShortArray {
        extractor.seekTo(fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        codec.flush()
        var out = ShortArray(0)
        var filled = 0
        var fed = false
        var tries = 0
        while (tries++ < 400) {
            if (!fed) {
                val i = codec.dequeueInputBuffer(2000)
                if (i >= 0) {
                    val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                    else { codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 2000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { note(codec.outputFormat); continue }
            if (o < 0) continue
            if (out.isEmpty()) out = ShortArray(rate * lengthMs / 1000)
            val bytes = if (float) 4 else 2
            val frames = info.size / (bytes * channels)
            // the seek lands a little before: skip up to where was asked for
            val skip = ((fromMs * 1000 - info.presentationTimeUs) * rate / 1_000_000).coerceIn(0, frames.toLong()).toInt()
            val b = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
            var f = skip
            while (f < frames && filled < out.size) {
                var sum = 0f
                for (c in 0 until channels) {
                    val at = info.offset + (f * channels + c) * bytes
                    sum += if (float) b.getFloat(at) * 32767f else b.getShort(at).toFloat()
                }
                out[filled++] = (sum / channels).toInt().coerceIn(-32768, 32767).toShort()
                f++
            }
            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            codec.releaseOutputBuffer(o, false)
            if (filled >= out.size || end) break
        }
        return if (filled == out.size) out else out.copyOf(filled)
    }

    fun release() {
        runCatching { codec.stop() }
        codec.release()
        extractor.release()
    }
}
