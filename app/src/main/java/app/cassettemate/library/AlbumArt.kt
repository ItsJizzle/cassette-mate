package app.cassettemate.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
import android.util.LruCache
import app.cassettemate.hunt.Finds
import app.cassettemate.hunt.Kind
import app.cassettemate.hunt.artistKey
import java.io.File

/**
 * Album art, read only: the folder's own picture (cover.jpg and friends, the largest if there are several), otherwise
 * the picture embedded in the first track. Decoded no bigger than asked, and kept in memory for reuse.
 * (A 3000-pixel cover is 36 MB decoded whole, and 10 MB at the 1600 the cassette needs.)
 */
object AlbumArt {
    enum class Source { FOLDER, EMBEDDED, ONLINE, NONE }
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
            val art = read(album, maxPx)
            // a picture that failed to read is tried again next time instead of being remembered as missing
            if (art.bitmap != null || !failed) cache.put(key, art)
            art
        }
    }

    /**
     * The cover in all its detail (up to 3000 pixels), for zooming into in the art viewer. Not kept: it's let go
     * when the viewer closes. Blocking.
     */
    fun full(album: Album): Bitmap? = synchronized(decoding) { read(album, 3000).bitmap }

    /**
     * The cover read afresh from its source, no bigger than [maxPx], and not kept: for making a saved copy, which
     * must show the picture that's there now. Blocking.
     */
    fun fresh(album: Album, maxPx: Int): Bitmap? = synchronized(decoding) { read(album, maxPx).bitmap }

    /** A file as it stands: a different stamp once it's been changed or replaced. */
    fun stamp(f: File) = "${f.path}:${f.length()}:${f.lastModified()}"

    /** What the cover would be read from, as it stands. */
    fun coverStamp(album: Album): String {
        val sources = folderPictures(album.folder).ifEmpty {
            listOfNotNull(album.tracks.firstOrNull()?.let { File(it.path) }, Finds.find(Kind.COVER, album.key)?.file?.let(::File))
        }
        return sources.joinToString("|") { stamp(it) }
    }

    /** What the artist's picture would be read from, as it stands. */
    fun artistStamp(ar: Artist): String = (artistPicture(ar) ?: Finds.find(Kind.PHOTO, artistKey(ar.name))?.file?.let(::File))
        ?.let { stamp(it) } ?: ar.albums.lastOrNull()?.let { coverStamp(it) }.orEmpty()

    private fun read(album: Album, maxPx: Int): Art =
        folderPictures(album.folder).firstNotNullOfOrNull { f ->
            decodeFile(f.path, maxPx)?.let { Art(it, Source.FOLDER, f.name) }
        } ?: album.tracks.firstOrNull()?.let { t -> embedded(t.path, maxPx)?.let { Art(it, Source.EMBEDDED, t.fileName) } }
        ?: Finds.find(Kind.COVER, album.key)?.let { f -> decodeFile(f.file!!, maxPx)?.let { Art(it, Source.ONLINE, f.source) } }
        ?: Art(null, Source.NONE, null)

    private val decoding = Any()
    private var failed = false
    private fun fail(what: String, e: Throwable?): Bitmap? {
        failed = true
        Log.w("CM.Art", "couldn't read $what", e)
        return null
    }

    /** The user's own picture of the artist: artist.jpg (or similar) in the folder above their albums. */
    fun artistPicture(ar: Artist): File? = ar.albums.mapNotNull { File(it.folder).parent }.distinct().firstNotNullOfOrNull { dir ->
        folderPictures(dir, listOf("artist", "band", "photo", "folder")).firstOrNull()
    }

    /**
     * A picture for the Artists tab: their own picture, else a photo found online, else their latest album's art.
     * Blocking. The second value says where it came from.
     */
    fun artist(ar: Artist, maxPx: Int): Bitmap? = artistWithSource(ar, maxPx).first

    fun artistWithSource(ar: Artist, maxPx: Int): Pair<Bitmap?, String> {
        artistPicture(ar)?.let { f -> synchronized(decoding) { decodeFile(f.path, maxPx) }?.let { return it to "folder: ${f.name}" } }
        Finds.find(Kind.PHOTO, artistKey(ar.name))?.let { f ->
            synchronized(decoding) { decodeFile(f.file!!, maxPx) }?.let { return it to "online: ${f.source}" }
        }
        return (ar.albums.lastOrNull()?.let { fresh(it, maxPx) }) to "album art"
    }

    /**
     * The album's cassette front: cassette.jpg in its folder (the user's own, or one the app added), else a scan found
     * online. Null when there's none, and the case shows a made-up insert instead. Blocking.
     */
    fun cassette(album: Album, maxPx: Int): Art? {
        val key = "${album.key}#cassette@$maxPx@${Finds.changes.value}"
        cache.get(key)?.let { return it.takeIf { a -> a.bitmap != null } }
        val local = listOf("cassette.jpg", "cassette.jpeg", "cassette.png", "cassette.webp").map { File(album.folder, it) }
            .firstOrNull { it.exists() && !Finds.isIgnored(it.path) }
        val art = synchronized(decoding) {
            local?.let { f -> decodeFile(f.path, maxPx)?.let { Art(it, Source.FOLDER, f.name) } }
                ?: Finds.find(Kind.CASSETTE, album.key)?.let { f -> decodeFile(f.file!!, maxPx)?.let { Art(it, Source.ONLINE, f.source) } }
        } ?: Art(null, Source.NONE, null)
        cache.put(key, art)
        return art.takeIf { it.bitmap != null }
    }

    private fun embedded(path: String, maxPx: Int): Bitmap? = try {
        val bytes = MediaMetadataRetriever().run { try { setDataSource(path); embeddedPicture } finally { release() } } ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        shrinkTo(o, maxPx)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)?.unscaled() ?: fail("the picture in $path", null)
    } catch (e: Throwable) { fail("the picture in $path", e) }

    private fun decodeFile(path: String, maxPx: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) fail("$path (size unreadable)", null)
        else {
            shrinkTo(o, maxPx)
            BitmapFactory.decodeFile(path, o)?.unscaled() ?: fail(path, null)
        }
    } catch (e: Throwable) { fail(path, e) }

    /** An encoded picture (a file's bytes) decoded no bigger than [maxPx], or null if it can't be read. */
    fun decode(bytes: ByteArray, maxPx: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        shrinkTo(o, maxPx)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)?.unscaled()
    }.getOrNull()

    /** A picture file decoded no bigger than [maxPx], or null if it can't be read. */
    fun decode(path: String, maxPx: Int): Bitmap? = synchronized(decoding) { decodeFile(path, maxPx) }

    /**
     * Sets up [o] (which has just read a picture's size) to decode it at [maxPx] on its long side: halved as far as
     * that allows, then scaled the rest of the way as it's read. A picture only a little over is left as it is.
     */
    private fun shrinkTo(o: BitmapFactory.Options, maxPx: Int) {
        o.inSampleSize = sampleSize(o.outWidth, o.outHeight, maxPx)
        val long = maxOf(o.outWidth, o.outHeight) / o.inSampleSize
        if (long > maxPx * 1.1f) { o.inScaled = true; o.inDensity = long; o.inTargetDensity = maxPx }
        o.inJustDecodeBounds = false
    }

    // the scaling above marks the picture with a screen density, which would have it drawn resized
    private fun Bitmap.unscaled() = apply { density = Bitmap.DENSITY_NONE }

    /** The largest power-of-two shrink that still leaves the long side at least [maxPx]. */
    fun sampleSize(w: Int, h: Int, maxPx: Int): Int {
        var s = 1
        while (maxOf(w, h) / (s * 2) >= maxPx) s *= 2
        return s
    }
}
