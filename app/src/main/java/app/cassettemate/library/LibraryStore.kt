package app.cassettemate.library

import android.content.Context
import app.cassettemate.hunt.Hunter
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The library, kept for the whole app: it starts from the copy saved last time (so the rack is there at once),
 * then rescans Android's media index in the background, and again whenever the index changes. Reads only.
 */
class LibraryStore private constructor(private val app: Context) {
    enum class Status { LOADING, READY, NO_PERMISSION }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _library = MutableStateFlow(Library.EMPTY)
    private val _status = MutableStateFlow(Status.LOADING)
    val library: StateFlow<Library> = _library
    val status: StateFlow<Status> = _status
    private val cacheFile = File(app.filesDir, "library.json")
    private var scanJob: Job? = null
    private var observing = false

    init {
        scope.launch { load()?.let { _library.value = it; if (it.albums.isNotEmpty()) _status.value = Status.READY } }
    }

    /** Scan now (after the permission is granted, or when the app opens). */
    fun refresh() {
        if (!Permissions.canReadMusic(app)) { _status.value = Status.NO_PERMISSION; return }
        watch()
        scanJob?.cancel()
        scanJob = scope.launch {
            val t0 = System.currentTimeMillis()
            val old = _library.value.albums.associate { it.key to it.year }
            val lib = runCatching { scan(old) }.onFailure { Log.w(TAG, "scan failed", it) }.getOrNull() ?: return@launch
            Log.i(TAG, "scanned ${lib.albums.size} albums, ${lib.albums.sumOf { it.tracks.size }} tracks in ${System.currentTimeMillis() - t0} ms")
            if (lib != _library.value) { _library.value = lib; save(lib) }
            _status.value = Status.READY
            // look up whatever's missing (new music included); quietly does nothing when lookups are off
            Hunter.kick(app)
        }
    }

    /** Rescan a moment after the media index changes (it changes in bursts while Android scans the card). */
    private fun watch() {
        if (observing) return
        observing = true
        app.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                private var pending: Job? = null
                override fun onChange(selfChange: Boolean) {
                    pending?.cancel()
                    pending = scope.launch { delay(3000); refresh() }
                }
            })
    }

    private fun scan(knownYears: Map<String, Int?>): Library {
        val q30 = Build.VERSION.SDK_INT >= 30
        val cols = buildList {
            add(MediaStore.Audio.Media._ID); add(MediaStore.Audio.Media.DATA); add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST); add(MediaStore.Audio.Media.ALBUM); add("album_artist")
            add(MediaStore.Audio.Media.TRACK); add(MediaStore.Audio.Media.DURATION); add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.IS_PODCAST); add(MediaStore.Audio.Media.IS_AUDIOBOOK)
            if (q30) { add(MediaStore.Audio.Media.CD_TRACK_NUMBER); add(MediaStore.Audio.Media.DISC_NUMBER); add(MediaStore.Audio.Media.GENRE) }
        }.toTypedArray()
        val tracks = ArrayList<Track>()
        app.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.IS_PODCAST} != 0 OR ${MediaStore.Audio.Media.IS_AUDIOBOOK} != 0",
            null, null,
        )?.use { c ->
            fun s(name: String) = c.getColumnIndex(name).takeIf { it >= 0 }?.let { c.getString(it) }
            while (c.moveToNext()) {
                val path = s(MediaStore.Audio.Media.DATA) ?: continue
                val trackCol = c.getColumnIndex(MediaStore.Audio.Media.TRACK).takeIf { it >= 0 && !c.isNull(it) }?.let { c.getInt(it) }
                val (disc, no) = discAndTrack(
                    trackCol,
                    if (q30) s(MediaStore.Audio.Media.CD_TRACK_NUMBER) else null,
                    if (q30) s(MediaStore.Audio.Media.DISC_NUMBER) else null,
                )
                tracks += Track(
                    id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)),
                    path = path,
                    title = s(MediaStore.Audio.Media.TITLE)?.takeIf { it.isNotBlank() } ?: path.substringAfterLast('/').substringBeforeLast('.'),
                    artist = s(MediaStore.Audio.Media.ARTIST)?.takeIf { it != "<unknown>" },
                    album = s(MediaStore.Audio.Media.ALBUM),
                    albumArtist = s("album_artist"),
                    disc = disc, no = no,
                    durationMs = s(MediaStore.Audio.Media.DURATION)?.toLongOrNull() ?: 0L,
                    mime = s(MediaStore.Audio.Media.MIME_TYPE),
                    genre = if (q30) s(MediaStore.Audio.Media.GENRE) else null,
                    book = looksLikeBook(
                        path, if (q30) s(MediaStore.Audio.Media.GENRE) else null,
                        s(MediaStore.Audio.Media.IS_PODCAST) == "1" || s(MediaStore.Audio.Media.IS_AUDIOBOOK) == "1",
                    ),
                )
            }
        }
        // the media index on Android 12 has no year for these files, so read it from the first track's own tags
        return Library(buildAlbums(tracks, ::filed) { key, first -> if (key in knownYears) knownYears[key] else readYear(first.path) })
    }

    /** What the user has said about an album being a book, if anything. */
    private fun filed(key: String): Boolean? = app.getSharedPreferences("books", Context.MODE_PRIVATE)
        .takeIf { it.contains(key) }?.getBoolean(key, false)

    /** File [album] under Books, or take it out: for a book whose files don't say what they are (or the other way). */
    fun fileAsBook(album: Album, book: Boolean) {
        app.getSharedPreferences("books", Context.MODE_PRIVATE).edit().putBoolean(album.key, book).apply()
        val lib = Library(_library.value.albums.map { if (it.key == album.key) it.copy(book = book) else it })
        _library.value = lib
        scope.launch { save(lib) }
    }

    private fun readYear(path: String): Int? = runCatching {
        MediaMetadataRetriever().run {
            try {
                setDataSource(path)
                yearOf(extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR))
                    // an .mp4 or .m4b with no date of its own answers 1904, where its clock starts
                    ?: yearOf(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))?.takeIf { it != 1904 }
            } finally { release() }
        }
    }.getOrNull()

    private fun save(lib: Library) = runCatching { cacheFile.writeText(toJson(lib).toString()) }

    private fun load(): Library? = runCatching { if (cacheFile.exists()) fromJson(JSONObject(cacheFile.readText())) else null }.getOrNull()

    companion object {
        private const val TAG = "CM.Library"
        @Volatile private var inst: LibraryStore? = null
        fun get(ctx: Context): LibraryStore = inst ?: synchronized(this) { inst ?: LibraryStore(ctx.applicationContext).also { inst = it } }

        fun toJson(lib: Library): JSONObject = JSONObject().put("v", 1).put("albums", JSONArray().apply {
            lib.albums.forEach { a ->
                put(JSONObject().put("key", a.key).put("title", a.title).put("artist", a.artist).put("year", a.year ?: 0).put("book", a.book)
                    .put("folder", a.folder).put("tracks", JSONArray().apply {
                        a.tracks.forEach { t ->
                            put(JSONObject().put("id", t.id).put("path", t.path).put("title", t.title).put("artist", t.artist ?: "")
                                .put("album", t.album ?: "").put("albumArtist", t.albumArtist ?: "").put("disc", t.disc).put("no", t.no)
                                .put("dur", t.durationMs).put("mime", t.mime ?: "").put("genre", t.genre ?: "").put("book", t.book))
                        }
                    }))
            }
        })

        fun fromJson(o: JSONObject): Library? {
            if (o.optInt("v") != 1) return null
            val arr = o.getJSONArray("albums")
            fun JSONObject.str(k: String) = optString(k).takeIf { it.isNotEmpty() }
            return Library((0 until arr.length()).map { i ->
                val a = arr.getJSONObject(i)
                val ts = a.getJSONArray("tracks")
                Album(a.getString("key"), a.getString("title"), a.getString("artist"), a.optInt("year").takeIf { it > 0 }, a.getString("folder"),
                    (0 until ts.length()).map { j ->
                        val t = ts.getJSONObject(j)
                        Track(t.getLong("id"), t.getString("path"), t.getString("title"), t.str("artist"), t.str("album"), t.str("albumArtist"),
                            t.getInt("disc"), t.getInt("no"), t.getLong("dur"), t.str("mime"), t.str("genre"), t.optBoolean("book"))
                    }, a.optBoolean("book"))
            })
        }
    }
}

/** The year from a tag like "2019", "2019-05-03" or "20190503T000000.000Z"; null when there isn't a sensible one. */
fun yearOf(tag: String?): Int? = tag?.trim()?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 }
