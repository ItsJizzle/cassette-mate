package app.cassettemate.playback

import android.content.Context
import android.media.MediaFormat
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/** Lossless formats: nothing to trim between tracks, so they can take the full-depth (float) path. */
val LOSSLESS = setOf(MimeTypes.AUDIO_FLAC, MimeTypes.AUDIO_WAV, MimeTypes.AUDIO_ALAC, MimeTypes.AUDIO_RAW, "audio/x-flac")

/**
 * Keeps 24-bit files 24-bit. Android's decoders hand over 16-bit unless asked for float, so lossless files ask for
 * float and reach Android at full depth. MP3 and AAC stay on the 16-bit path, where the player trims the encoder's
 * padding so albums like live recordings stay gapless (the float path doesn't trim).
 */
@OptIn(UnstableApi::class)
class HiResRenderers(ctx: Context) : DefaultRenderersFactory(ctx) {
    init { setEnableAudioFloatOutput(true) }

    override fun buildAudioRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
        audioSink: AudioSink, eventHandler: Handler, eventListener: AudioRendererEventListener, out: ArrayList<Renderer>,
    ) {
        out += object : MediaCodecAudioRenderer(context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, LevelSink(audioSink)) {
            override fun getMediaFormat(format: Format, codecMimeType: String, codecMaxInputSize: Int, codecOperatingRate: Float): MediaFormat =
                super.getMediaFormat(format, codecMimeType, codecMaxInputSize, codecOperatingRate).apply {
                    if (format.sampleMimeType !in LOSSLESS && containsKey(MediaFormat.KEY_PCM_ENCODING)) removeKey(MediaFormat.KEY_PCM_ENCODING)
                }
        }
    }
}
