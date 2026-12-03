package app.cassettemate.playback

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the own player is doing with the sound, for Diagnostics: the file's format, the decoder, what it hands
 * Android, and whether Android's mixer has to resample it.
 */
@OptIn(UnstableApi::class)
object AudioReport {
    data class State(
        val fileMime: String? = null,
        val fileRate: Int = 0,
        val fileBits: Int = 0,
        val channels: Int = 0,
        val decoder: String? = null,
        val outRate: Int = 0,
        val outEncoding: String? = null,
        val offload: Boolean = false,
        val mixerRate: Int = 0,
    ) {
        /** True when the file's rate isn't the mixer's, so Android converts it (null until something has played). */
        val resampled: Boolean? get() = if (outRate == 0 || mixerRate == 0 || offload) null else outRate != mixerRate
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun listener(ctx: Context): AnalyticsListener {
        val am = ctx.getSystemService(AudioManager::class.java)
        fun mixer() = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0
        return object : AnalyticsListener {
            override fun onAudioInputFormatChanged(t: AnalyticsListener.EventTime, f: Format, d: DecoderReuseEvaluation?) {
                _state.value = _state.value.copy(
                    fileMime = f.sampleMimeType, fileRate = f.sampleRate.coerceAtLeast(0), channels = f.channelCount.coerceAtLeast(0),
                    fileBits = bitsOf(f.pcmEncoding),
                )
            }
            override fun onAudioDecoderInitialized(t: AnalyticsListener.EventTime, name: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                _state.value = _state.value.copy(decoder = name)
            }
            override fun onAudioTrackInitialized(t: AnalyticsListener.EventTime, c: AudioSink.AudioTrackConfig) {
                android.util.Log.i("CM.Audio", "audio output opened: ${c.sampleRate} Hz, ${encodingName(c.encoding)}, offload=${c.offload}")
                _state.value = _state.value.copy(outRate = c.sampleRate, outEncoding = encodingName(c.encoding), offload = c.offload, mixerRate = mixer())
            }
        }
    }

    private fun bitsOf(enc: Int): Int = when (enc) {
        androidx.media3.common.C.ENCODING_PCM_8BIT -> 8
        androidx.media3.common.C.ENCODING_PCM_16BIT -> 16
        androidx.media3.common.C.ENCODING_PCM_24BIT -> 24
        androidx.media3.common.C.ENCODING_PCM_32BIT, androidx.media3.common.C.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    private fun encodingName(enc: Int): String = when (enc) {
        AudioFormat.ENCODING_PCM_16BIT -> "16-bit PCM"
        AudioFormat.ENCODING_PCM_FLOAT -> "32-bit float PCM"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit PCM"
        AudioFormat.ENCODING_PCM_32BIT -> "32-bit PCM"
        AudioFormat.ENCODING_PCM_8BIT -> "8-bit PCM"
        else -> "encoding $enc"
    }
}
