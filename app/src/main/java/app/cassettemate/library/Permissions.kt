package app.cassettemate.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object Permissions {
    /** The one permission that lets the app read music: "Music and audio" on Android 13+, "Files and media" before. */
    val music: String get() =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun canReadMusic(ctx: Context): Boolean = ctx.checkSelfPermission(music) == PackageManager.PERMISSION_GRANTED
}
