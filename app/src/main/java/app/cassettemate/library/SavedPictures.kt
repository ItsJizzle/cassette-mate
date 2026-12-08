package app.cassettemate.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Small ready-made copies of the library's pictures (spines, wall tapes, artist badges), kept in the app's own storage
 * so that they're read rather than made again from covers that can be many megabytes. Each is filed under what it's a
 * picture of and a stamp of what it was made from: when the source changes, so does the stamp, and the old copy is
 * thrown out. Nothing is ever written in the music folders.
 */
object SavedPictures {
    private const val TAG = "CM.Pictures"
    private var dir: File? = null
    private val locks = ConcurrentHashMap<String, Any>()

    /** Changes with every install of the app, for pictures the app draws itself: its drawing may have changed. */
    var drawnBy = 0L
        private set

    fun init(ctx: Context) {
        val app = ctx.applicationContext
        val here = File(app.filesDir, "pictures")
        if (dir == here && here.isDirectory) return
        drawnBy = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        dir = here.apply { mkdirs() }
    }

    /** True if there's a copy of [of] made from [stamp]. */
    fun has(of: String, stamp: String): Boolean = file(of, stamp)?.exists() == true

    /** The copy of [of] made from [stamp]: read if it's saved, otherwise made by [make] and saved. Blocking. */
    fun get(of: String, stamp: String, make: () -> Bitmap?): Bitmap? {
        val file = file(of, stamp) ?: return make()
        return synchronized(locks.getOrPut(of) { Any() }) {
            read(file) ?: make()?.let { made ->
                if (!write(made, file)) made
                else {
                    val mine = hash(of) + "-"
                    file.parentFile?.listFiles()?.filter { it.name.startsWith(mine) && !it.name.startsWith(file.name) }?.forEach { it.delete() }
                    // the saved one is what comes back, so it looks the same the first time as every time after
                    read(file) ?: made
                }
            }
        }
    }

    /** What was noted with the copy of [of] made from [stamp], if anything was. */
    fun note(of: String, stamp: String): String? = noteFile(of, stamp)?.takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    /** Keeps a few words with that copy: what has to be worked out from the original, not from the copy. */
    fun note(of: String, stamp: String, text: String) {
        noteFile(of, stamp)?.let { runCatching { it.writeText(text) } }
    }

    private fun noteFile(of: String, stamp: String) = file(of, stamp)?.let { File(it.path + ".note") }

    /** Throws out the copies of anything not in [of]: music that's gone. */
    fun keepOnly(of: Collection<String>) {
        val keep = of.mapTo(HashSet()) { hash(it) }
        dir?.listFiles()?.filter { it.name.substringBefore('-') !in keep }?.forEach { it.delete() }
    }

    private fun file(of: String, stamp: String): File? = dir?.let { File(it, "${hash(of)}-${hash(stamp)}.webp") }

    private fun hash(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    private fun read(f: File): Bitmap? = if (!f.exists()) null else BitmapFactory.decodeFile(f.path)?.apply { density = Bitmap.DENSITY_NONE }

    // written to one side and then moved into place, so a half-written copy is never read
    private fun write(b: Bitmap, f: File): Boolean {
        val part = File(f.path + ".part")
        return runCatching {
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            part.outputStream().use { b.compress(format, 92, it) } && part.renameTo(f)
        }.onFailure { Log.w(TAG, "couldn't save a picture", it) }.getOrDefault(false).also { if (!it) part.delete() }
    }
}
