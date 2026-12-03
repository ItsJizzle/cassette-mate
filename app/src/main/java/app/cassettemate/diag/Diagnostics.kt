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
import app.cassettemate.media.ViewerState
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

    fun report(ctx: Context, viewer: ViewerState): String = buildString {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        line("Cassette Mate diagnostics  ($now)")
        line("")
        section("App")
        kv("Version", "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
        kv("Mode", "Viewer (own player arrives in Phase 3)")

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
        kv("Density", "${metrics.densityDpi} dpi (×${"%.2f".format(metrics.density)}), app area ${cfg.screenWidthDp} × ${cfg.screenHeightDp} dp")

        section("Audio output")
        val am = ctx.getSystemService(AudioManager::class.java)
        kv("Mixer sample rate", (am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?") + " Hz")
        kv("Frames per buffer", am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "?")
        for (dev in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            val rates = dev.sampleRates.takeIf { it.isNotEmpty() }?.joinToString("/") ?: "any"
            val ch = dev.channelCounts.takeIf { it.isNotEmpty() }?.joinToString("/") ?: "any"
            kv("  ${typeName(dev.type)}", "\"${dev.productName}\", rates $rates Hz, channels $ch")
        }
        line("  (If the mixer rate differs from a file's rate, Android resamples it. Own playback checks this per file in Phase 3.)")

        section("Permissions")
        kv("Notification access (viewer)", if (viewer.access) "granted" else "NOT granted")
        kv("Read music files", if (hasAudioPermission(ctx)) "granted" else "not granted yet (needed from Phase 3)")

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
