package app.cassettemate.library

/**
 * The music on the device as albums, read from Android's media index. Plain data, so the grouping and ordering rules can be
 * unit tested without a device.
 */
data class Track(
    val id: Long,              // MediaStore id
    val path: String,          // the file, for folder art and tags (read only)
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val disc: Int,             // 1 when not tagged
    val no: Int,               // track number, 0 when not tagged
    val durationMs: Long,
    val mime: String?,
    val genre: String? = null,  // the genre tag (Android 11+ reads it into the media index)
    val book: Boolean = false,  // part of an audiobook or a podcast (see [looksLikeBook])
) {
    val folder: String get() = path.substringBeforeLast('/', "")
    val fileName: String get() = path.substringAfterLast('/')
}

data class Album(
    val key: String,           // stable id: the album folder plus the album name
    val title: String,
    val artist: String,        // album artist, or the one artist, or "Various Artists"
    val year: Int?,
    val folder: String,
    val tracks: List<Track>,
    val book: Boolean = false,  // an audiobook or podcast: it keeps its own place, and REW and FF move in seconds
) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
    val discs: Int get() = tracks.maxOfOrNull { it.disc } ?: 1
    /** The genre most of its tracks are tagged with. */
    val genre: String? get() = tracks.mapNotNull { it.genre?.trim()?.takeIf { g -> g.isNotEmpty() } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
}

data class Artist(val name: String, val albums: List<Album>)

data class Library(val albums: List<Album>) {
    val artists: List<Artist> by lazy {
        albums.groupBy { it.artist.lowercase() }.values
            .map { Artist(it.first().artist, it.sortedWith(compareBy<Album> { a -> a.year ?: Int.MAX_VALUE }.thenBy { a -> a.title.lowercase() })) }
            .sortedBy { sortName(it.name) }
    }
    private val byTrack: Map<Long, Pair<Album, Int>> by lazy {
        buildMap { albums.forEach { a -> a.tracks.forEachIndexed { i, t -> put(t.id, a to i) } } }
    }
    /** The album a track belongs to, and its place in it. */
    fun find(trackId: Long): Pair<Album, Int>? = byTrack[trackId]
    fun album(key: String): Album? = albums.firstOrNull { it.key == key }
    val isEmpty: Boolean get() = albums.isEmpty()

    companion object { val EMPTY = Library(emptyList()) }
}

/** "The Beatles" files under B, like a record shop. */
fun sortName(s: String): String = s.lowercase().removePrefix("the ").trim()

private val DISC_FOLDER = Regex("""^(cd|disc|disk)\s*\d+$""", RegexOption.IGNORE_CASE)

/** The album's own folder: a CD1 / Disc 2 subfolder belongs to the folder above it. */
fun albumFolder(trackFolder: String): String {
    val name = trackFolder.substringAfterLast('/')
    return if (DISC_FOLDER.matches(name.trim())) trackFolder.substringBeforeLast('/', trackFolder) else trackFolder
}

/** The leading number of a tag like "4", "04/12" or "2 of 3"; null if there's none. */
fun leadingInt(s: String?): Int? = s?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull()

/**
 * Track and disc numbers from what the media index holds: the CD track and disc tags when it has them (Android 11+),
 * otherwise its old TRACK number, which packs the disc in the thousands (2004 = disc 2, track 4).
 */
fun discAndTrack(trackColumn: Int?, cdTrack: String?, discTag: String?): Pair<Int, Int> {
    val packed = trackColumn ?: 0
    val no = leadingInt(cdTrack) ?: if (packed >= 1000) packed % 1000 else packed
    val disc = leadingInt(discTag)?.takeIf { it > 0 } ?: if (packed >= 1000) packed / 1000 else 1
    return disc to no
}

/** Albums play straight through in disc and track order; untagged tracks go by file name (which usually starts with the number). */
val TRACK_ORDER: Comparator<Track> = compareBy<Track> { it.disc }
    .thenBy { if (it.no > 0) it.no else Int.MAX_VALUE }
    .thenBy { it.fileName.lowercase() }

private val BOOK_GENRE = Regex("audio[ -]?book|spoken|podcast", RegexOption.IGNORE_CASE)
private val BOOK_FOLDERS = setOf("audiobooks", "audiobook", "audio books", "podcasts")

/** Whether a file is an audiobook or podcast: Android's own mark, its type, its genre tag or the folder it's in. */
fun looksLikeBook(path: String, genre: String?, marked: Boolean): Boolean =
    marked || path.endsWith(".m4b", ignoreCase = true) || genre?.let { BOOK_GENRE.containsMatchIn(it) } == true ||
        path.split('/').dropLast(1).any { it.trim().lowercase() in BOOK_FOLDERS }

/** Folders that hold all sorts: a book file lying loose in one is a book by itself, not part of one named after the folder. */
private val SHELVES = BOOK_FOLDERS + setOf("books", "music", "download", "downloads")

private fun loose(t: Track): Boolean {
    if (!t.book) return false
    val name = albumFolder(t.folder).substringAfterLast('/')
    // with no album tag, Android names the album after the folder
    return name.trim().lowercase() in SHELVES && (t.album.isNullOrBlank() || t.album.equals(name, ignoreCase = true))
}

/**
 * Groups tracks into albums (by album folder and album name) and orders everything. [years] maps an album key to its
 * year; [filed] says whether the user has filed an album as a book (or not), over what its files look like.
 */
fun buildAlbums(
    tracks: List<Track>,
    filed: (key: String) -> Boolean? = { null },
    years: (key: String, first: Track) -> Int? = { _, _ -> null },
): List<Album> =
    tracks.groupBy { albumFolder(it.folder) + "|" + if (loose(it)) it.fileName.lowercase() else (it.album ?: "").lowercase() }
        .map { (key, ts) ->
            val sorted = ts.sortedWith(TRACK_ORDER)
            val first = sorted.first()
            val folder = albumFolder(first.folder)
            val title = if (loose(first)) first.title
                else first.album?.takeIf { it.isNotBlank() } ?: folder.substringAfterLast('/').trim()
            val artist = ts.firstNotNullOfOrNull { it.albumArtist?.takeIf { a -> a.isNotBlank() } }
                ?: ts.mapNotNull { it.artist?.takeIf { a -> a.isNotBlank() && a != "<unknown>" } }.distinct().let {
                    when (it.size) { 0 -> "Unknown artist"; 1 -> it[0]; else -> "Various Artists" }
                }
            Album(key, title, artist, years(key, first), folder, sorted, filed(key) ?: (ts.count { it.book } * 2 > ts.size))
        }
        .sortedWith(compareBy<Album> { sortName(it.artist) }.thenBy { it.year ?: Int.MAX_VALUE }.thenBy { it.title.lowercase() })
