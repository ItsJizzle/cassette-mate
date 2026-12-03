package app.cassettemate.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
import android.util.LruCache
import java.io.File

/**
 * Album art, read only: the folder's own picture (cover.jpg and friends, the largest if there are several), otherwise
 * the picture embedded in the first track. Decoded no bigger than asked, and kept in memory for reuse.
 */
object AlbumArt {
    enum class Source { FOLDER, EMBEDDED, NONE }
    data class Art(val bitmap: Bitmap?, val source: Source, val file: String?)

    private val NAMES = listOf("cover", "folder", "front", "album", "albumart", "cassette")
    private val EXTS = listOf("jpg", "jpeg", "png", "webp")

    // spines and the cassette share this; about 32 MB at most
    private val cache = object : LruCache<String, Art>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Art) = value.bitmap?.allocationByteCount ?: 1
    }

    /** The folder pictures that count as the album's cover, largest first. Phase 5's cassette.jpg comes later and only counts for the label. */
    fun folderPictures(folder: String, names: List<String> = NAMES.filter { it != "cassette" }): List<File> {
        val files = File(folder).listFiles() ?: return emptyList()
        return files.filter { f ->
            f.isFile && f.extension.lowercase() in EXTS && f.nameWithoutExtension.lowercase() in names
        }.sortedByDescending { it.length() }
    }

    /** The album's art no bigger than [maxPx] on its long side. Blocking: call it off the main thread. */
    fun load(album: Album, maxPx: Int): Art {
        val key = "${album.key}@$maxPx"
        cache.get(key)?.let { return it }
        // one decode at a time: a rack full of 4000-pixel covers decoding at once can run out of memory
        return synchronized(decoding) {
            cache.get(key)?.let { return it }
            failed = false
            val art = folderPictures(album.folder).firstNotNullOfOrNull { f ->
                decodeFile(f.path, maxPx)?.let { Art(it, Source.FOLDER, f.name) }
            } ?: album.tracks.firstOrNull()?.let { t -> embedded(t.path, maxPx)?.let { Art(it, Source.EMBEDDED, t.fileName) } }
            ?: Art(null, Source.NONE, null)
            // a picture that failed to read is tried again next time instead of being remembered as missing
            if (art.bitmap != null || !failed) cache.put(key, art)
            art
        }
    }

    private val decoding = Any()
    private var failed = false
    private fun fail(what: String, e: Throwable?): Bitmap? {
        failed = true
        Log.w("CM.Art", "couldn't read $what", e)
        return null
    }

    /** A picture for the Artists tab: artist.jpg (or similar) in the folder above their albums, else their latest album's art. Blocking. */
    fun artist(ar: Artist, maxPx: Int): Bitmap? {
        val parents = ar.albums.map { File(it.folder).parent }.distinct()
        for (dir in parents.filterNotNull()) {
            val f = folderPictures(dir, listOf("artist", "band", "photo", "folder")).firstOrNull() ?: continue
            synchronized(decoding) { decodeFile(f.path, maxPx) }?.let { return it }
        }
        return ar.albums.lastOrNull()?.let { load(it, maxPx).bitmap }
    }

    private fun embedded(path: String, maxPx: Int): Bitmap? = try {
        val bytes = MediaMetadataRetriever().run { try { setDataSource(path); embeddedPicture } finally { release() } } ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        o.inSampleSize = sampleSize(o.outWidth, o.outHeight, maxPx); o.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o) ?: fail("the picture in $path", null)
    } catch (e: Throwable) { fail("the picture in $path", e) }

    private fun decodeFile(path: String, maxPx: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) fail("$path (size unreadable)", null)
        else {
            o.inSampleSize = sampleSize(o.outWidth, o.outHeight, maxPx); o.inJustDecodeBounds = false
            BitmapFactory.decodeFile(path, o) ?: fail(path, null)
        }
    } catch (e: Throwable) { fail(path, e) }

    /** The largest power-of-two shrink that still leaves the long side at least [maxPx]. */
    fun sampleSize(w: Int, h: Int, maxPx: Int): Int {
        var s = 1
        while (maxOf(w, h) / (s * 2) >= maxPx) s *= 2
        return s
    }
}
