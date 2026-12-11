package app.cassettemate.diag

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.view.Display
import androidx.core.content.ContextCompat
import app.cassettemate.BuildConfig
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Library
import app.cassettemate.media.ViewerState
import app.cassettemate.playback.AudioReport
import app.cassettemate.media.stateName
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything useful for troubleshooting, as plain text you can copy into a message. */
object Diagnostics {

    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasAudioPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, audioPermission()) == PackageManager.PERMISSION_GRANTED

    fun report(ctx: Context, viewer: ViewerState, library: Library = Library.EMPTY, audio: AudioReport.State = AudioReport.State()): String = buildString {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        line("Cassette Mate diagnostics  ($now)")
        line("")
        section("App")
        kv("Version", "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
        val act = viewer.active
        kv("Mode", when {
            act == null -> "Nothing playing"
            act.own -> "Own player (Cassette Mate is playing the music)"
            else -> "Viewer, following ${act.appLabel} (${act.pkg})"
        })

        section("Cassette finish")
        kv("Finish", "${app.cassettemate.cassette.Finish.label} (${app.cassettemate.cassette.Finish.level})")
        kv("Tape motion", if (app.cassettemate.cassette.DeckMotion.half) "30 a second" else "60 a second")
        app.cassettemate.cassette.DeckFrames.let { f ->
            kv("Deck frames since switch", if (f.frames == 0L) "none yet (play a tape for a minute)"
                else "${f.frames}, avg ${"%.2f".format(f.avgMs)} ms, slow ${f.slow} (${"%.1f".format(100.0 * f.slow / f.frames)}%)")
        }

        section("Device")
        kv("Model", "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        kv("Android", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val d: Display? = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        if (d != null) {
            val mode = d.mode
            kv("Screen", "${mode.physicalWidth} × ${mode.physicalHeight} px, ${"%.1f".format(d.refreshRate)} Hz")
            kv("Refresh rates", d.supportedModes.joinToString { "%.0f".format(it.refreshRate) }.ifEmpty { "?" })
        }
        val metrics = ctx.resources.displayMetrics
        val cfg = ctx.resources.configuration
        kv("Density", "${metrics.densityDpi} dpi (×${"%.2f".format(metrics.density)}), app area ${cfg.screenWidthDp} × ${cfg.screenHeightDp} dp, font ×${"%.2f".format(cfg.fontScale)}")
        app.cassettemate.cassette.DisplayProfile(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, app.cassettemate.ui.Hold.naturalLandscape).let {
            kv("Layout", it.summary())
            kv("  Compared with the R4", when (it.shape) {
                app.cassettemate.cassette.DisplayProfile.Shape.LONGER -> "longer than 16:9 (extra room along the length)"
                app.cassettemate.cassette.DisplayProfile.Shape.SQUARER -> "squarer than 16:9 (scenes are scaled down to fit)"
                else -> "about the same shape (16:9), which the layouts were drawn for"
            })
        }

        section("Audio output")
        val am = ctx.getSystemService(AudioManager::class.java)
        kv("Mixer sample rate", (am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?") + " Hz")
        kv("Frames per buffer", am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "?")
        for (dev in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            val rates = dev.sampleRates.takeIf { it.isNotEmpty() }?.joinToString("/") ?: "any"
            val ch = dev.channelCounts.takeIf { it.isNotEmpty() }?.joinToString("/") ?: "any"
            kv("  ${typeName(dev.type)}", "\"${dev.productName}\", rates $rates Hz, channels $ch")
        }
        line("  (If the mixer rate differs from a file's rate, Android resamples it. See Own player below.)")

        section("Permissions")
        kv("Notification access (viewer)", if (viewer.access) "granted" else "NOT granted")
        kv("Read music files", if (hasAudioPermission(ctx)) "granted" else "not granted yet (needed for the library and own player)")

        section("Library")
        kv("Albums", "${library.albums.size} (${library.albums.sumOf { it.tracks.size }} tracks, ${library.artists.size} artists)")
        val formats = library.albums.flatMap { it.tracks }.groupingBy { it.mime ?: "?" }.eachCount()
        if (formats.isNotEmpty()) kv("Formats", formats.entries.sortedByDescending { it.value }.joinToString { "${it.key} × ${it.value}" })

        section("Artwork")
        app.cassettemate.hunt.Finds.init(ctx)
        val hs = app.cassettemate.hunt.HuntSettings
        kv("Online lookups", if (hs.online(ctx)) "on" else "off")
        kv("Discogs token", if (hs.discogs(ctx).isNullOrBlank()) "not set" else "set")
        kv("Saving into music folders", hs.tree(ctx)?.let { "allowed for ${app.cassettemate.hunt.Saver.rootPath(it) ?: it}" } ?: "not allowed (finds are kept in the app only)")
        val hp = app.cassettemate.hunt.Hunter.progress.value
        kv("Last look", when {
            hp.running -> "running, ${hp.done} of ${hp.total}"
            hp.finished > 0 -> java.text.DateFormat.getDateTimeInstance().format(java.util.Date(hp.finished)) + (hp.note.takeIf { it.isNotEmpty() }?.let { ", $it" } ?: "")
            else -> "not yet this session"
        })
        val finds = app.cassettemate.hunt.Finds.all().filter { it.found }
        if (finds.isEmpty()) line("  Nothing found online yet.")
        else kv("Found", finds.groupingBy { it.kind.label }.eachCount().entries.joinToString { "${it.value} ${it.key.lowercase()}" } +
            ", ${finds.count { it.saved != null }} saved into music folders")

        section("Own player")
        val hit = act?.takeIf { it.own }?.mediaId?.toLongOrNull()?.let { library.find(it) }
        if (hit == null) line("  Not playing an album of its own right now.")
        else {
            val (album, i) = hit
            val t = album.tracks[i]
            kv("Album", "${album.artist} – ${album.title}${album.year?.let { " ($it)" } ?: ""}, track ${i + 1} of ${album.tracks.size}")
            kv("File", t.path)
            kv("File's own format", fileFormat(t.path, t.mime))
            kv("Metadata", "Android's media index (title, artist, album, track, disc); year from the file's own tags")
            val art = AlbumArt.load(album, 1600)
            kv("Art", when (art.source) {
                AlbumArt.Source.FOLDER -> "folder picture ${art.file} (${art.bitmap?.width} × ${art.bitmap?.height} px as shown)"
                AlbumArt.Source.EMBEDDED -> "embedded in ${art.file} (${art.bitmap?.width} × ${art.bitmap?.height} px as shown)"
                AlbumArt.Source.ONLINE -> "found online, ${art.file}"
                AlbumArt.Source.NONE -> "none: no cover picture in the folder and none in the file"
            })
            val tape = AlbumArt.cassette(album, 1600)
            kv("Cassette front", tape?.let { "${if (it.source == AlbumArt.Source.FOLDER) "folder picture" else "found online,"} ${it.file}" }
                ?: art.bitmap?.let { b -> app.cassettemate.ui.Fronts.plan(ctx, album, if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b)
                    .let { (l, why) -> "made in Cassette Mate (no real one found), ${l.title} layout: $why" } }
                ?: "none, and no cover to make one from, so the insert is drawn")
            val lt = app.cassettemate.cassette.Lettering.load(ctx, album.artist)
            kv("Band name", lt.logoSource?.let { "logo, $it" } ?: "lettered in ${lt.face.label} (${lt.faceWhy})")
        }
        if (audio.fileMime != null) {
            kv("File format", listOfNotNull(
                audio.fileMime, audio.fileRate.takeIf { it > 0 }?.let { "$it Hz" }, audio.fileBits.takeIf { it > 0 }?.let { "$it-bit" },
                audio.channels.takeIf { it > 0 }?.let { "$it ch" },
            ).joinToString(", "))
            kv("Decoder", audio.decoder ?: "?")
            kv("Sent to Android", listOfNotNull(audio.outEncoding, audio.outRate.takeIf { it > 0 }?.let { "$it Hz" }, if (audio.offload) "offloaded" else null).joinToString(", "))
            kv("Resampling", when (audio.resampled) {
                true -> "YES: Android's mixer runs at ${audio.mixerRate} Hz, so it converts the ${audio.outRate} Hz stream"
                false -> "no, the file's rate matches the mixer (${audio.mixerRate} Hz)"
                null -> "unknown"
            })
        }

        section("Viewer")
        if (!viewer.access) {
            line("  No access, so other players can't be seen.")
        } else if (viewer.sessions.isEmpty()) {
            line("  No other player has a media session right now.")
        } else {
            kv("Following", viewer.active?.let { "${it.appLabel} (${it.pkg})" } ?: "-")
            for (s in viewer.sessions) {
                line("")
                line("  ${s.appLabel}  [${s.pkg}]  ${stateName(s.stateCode)}${if (s === viewer.active) "  ← shown" else ""}")
                kv("    Title", s.title ?: "(none)")
                kv("    Artist", s.artist ?: "(none)")
                kv("    Album", s.album ?: "(none)")
                if (s.albumArtist != null) kv("    Album artist", s.albumArtist)
                kv("    Track", listOf(
                    if (s.discNo > 0) "disc ${s.discNo}" else null,
                    if (s.trackNo > 0) "track ${s.trackNo}" + (if (s.trackCount > 0) " of ${s.trackCount}" else "") else null,
                    if (s.year > 0) "year ${s.year}" else null,
                ).filterNotNull().joinToString(", ").ifEmpty { "(no numbers)" })
                kv("    Position", "${time(s.positionNow())} / ${if (s.durationMs > 0) time(s.durationMs) else "?"}  at ${s.speed}×")
                kv("    Art", s.art?.let { "${it.width} × ${it.height} px, ${s.artSource}" } ?: s.artSource)
            }
        }
        if (viewer.error != null) kv("Error", viewer.error)
    }

    /** Rate and bit depth from the file itself (bit depth needs Android 12+). */
    private fun fileFormat(path: String, mime: String?): String = runCatching {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(path)
            val rate = if (Build.VERSION.SDK_INT >= 31) r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE) else null
            val bits = if (Build.VERSION.SDK_INT >= 31) r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE) else null
            val kbps = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.div(1000)
            listOfNotNull(mime, rate?.let { "$it Hz" }, bits?.takeIf { it != "0" }?.let { "$it-bit" }, kbps?.let { "$it kbps" }).joinToString(", ")
        } finally { r.release() }
    }.getOrDefault(mime ?: "?")

    fun time(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun typeName(t: Int) = when (t) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Line out"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (call)"
        AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony"
        else -> "Output type $t"
    }

    private fun StringBuilder.line(s: String) = append(s).append('\n')
    private fun StringBuilder.section(s: String) { append('\n').append(s.uppercase()).append('\n') }
    private fun StringBuilder.kv(k: String, v: String) = append("  ").append(k).append(": ").append(v).append('\n')
}
