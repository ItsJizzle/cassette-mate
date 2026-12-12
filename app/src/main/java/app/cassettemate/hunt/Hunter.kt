package app.cassettemate.hunt

import android.content.Context
import android.util.Log
import app.cassettemate.library.Album
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Artist
import app.cassettemate.library.LibraryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Looks up what the library is missing, by itself, after each scan (so new music gets it too): artist photos and
 * band logos from TheAudioDB, cassette front scans from MusicBrainz / Cover Art Archive and then Discogs (with the
 * user's own token), and a cover for any album that has none at all. Each thing is looked up once; what wasn't
 * found is tried again after a couple of weeks. Everything found is kept for offline use.
 */
object Hunter {
    data class Progress(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val finished: Long = 0L, val note: String = "")
    val progress = MutableStateFlow(Progress())

    private const val TAG = "CM.Hunt"
    private const val RETRY_MS = 14L * 24 * 3600 * 1000
    private const val ADB = "https://www.theaudiodb.com/api/v1/json/123"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var again = false
    @Volatile private var again_force = false

    /** Look for anything missing (in the background). [force] also retries things that weren't found last time. */
    fun kick(ctx: Context, force: Boolean = false) {
        val app = ctx.applicationContext
        Finds.init(app)
        if (!HuntSettings.online(app)) return
        synchronized(this) {
            if (job?.isActive == true) { again = true; again_force = again_force || force; return }
            job = scope.launch {
                var f = force
                do {
                    again = false
                    runCatching { run(app, f) }.onFailure { Log.w(TAG, "lookup stopped", it) }
                    f = again_force; again_force = false
                } while (again)
            }
        }
    }

    private class Stop(why: String) : Exception(why)
    /** Discogs turned the token down (wrong, revoked, or the account isn't active). */
    private class DiscogsRefused : Exception()

    private fun run(ctx: Context, force: Boolean) {
        val lib = LibraryStore.get(ctx).library.value
        if (lib.isEmpty) return
        // books and podcasts aren't looked up: an author would be taken for a band of the same name
        val artists = lib.artists.filter { ar -> ar.albums.any { !it.book } }
        val albums = lib.albums.filter { !it.book }
        val total = artists.size + albums.size
        var done = 0
        progress.value = Progress(true, 0, total)
        var note = ""
        var discogsOk = HuntSettings.discogs(ctx) != null
        catchUpSaves(ctx, lib)
        try {
            for (ar in artists) {
                if (!HuntSettings.online(ctx)) throw Stop("Lookups switched off")
                skipOnError("artist ${ar.name}") { artist(ctx, ar, force) }
                progress.value = Progress(true, ++done, total)
            }
            for (a in albums) {
                if (!HuntSettings.online(ctx)) throw Stop("Lookups switched off")
                try {
                    skipOnError("album ${a.title}") { album(ctx, a, force, discogsOk) }
                } catch (e: DiscogsRefused) {
                    discogsOk = false; note = "Discogs didn't accept the token"
                }
                progress.value = Progress(true, ++done, total, note = note)
            }
        } catch (e: Stop) {
            note = e.message ?: ""
        } catch (e: IOException) {
            note = "No connection, will try again later"
            Log.i(TAG, "offline: ${e.message}")
        }
        progress.value = Progress(false, done, total, System.currentTimeMillis(), note)
    }

    /**
     * One artist or album: a bad link or a server hiccup skips just that one. No connection at all (or Discogs
     * refusing the token) is passed on, to stop the run.
     */
    private inline fun skipOnError(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Net.HttpError) {
            Log.i(TAG, "skipped $what: ${e.message}")
        } catch (e: java.net.UnknownHostException) { throw e
        } catch (e: java.net.ConnectException) { throw e
        } catch (e: java.net.NoRouteToHostException) { throw e
        } catch (e: IOException) {
            Log.i(TAG, "skipped $what: ${e.message}")
        } catch (e: org.json.JSONException) {
            Log.i(TAG, "skipped $what: odd answer (${e.message})")
        }
    }

    /**
     * Art found before the user allowed saving (or while the card was out) is added to the music folders once
     * saving is allowed, under the same add-only rules. No network needed.
     */
    private fun catchUpSaves(ctx: Context, lib: app.cassettemate.library.Library) {
        if (HuntSettings.tree(ctx) == null) return
        for (f in Finds.all()) {
            if (!f.found || f.saved != null) continue
            val bytes = runCatching { File(f.file!!).readBytes() }.getOrNull() ?: continue
            val saved = when (f.kind) {
                Kind.LOGO -> lib.artists.firstOrNull { artistKey(it.name) == f.subject }
                    ?.takeIf { localLogo(it) == null }?.let { artistDir(it) }
                    ?.let { Saver.save(ctx, it, "clearlogo.png", "image/png", bytes) }
                Kind.CASSETTE -> lib.album(f.subject)?.takeIf { localCassette(it) == null }
                    ?.let { Saver.save(ctx, File(it.folder), "cassette.jpg", "image/jpeg", bytes) }
                Kind.COVER -> lib.album(f.subject)?.takeIf { AlbumArt.folderPictures(it.folder).isEmpty() }
                    ?.let { Saver.save(ctx, File(it.folder), "cover.jpg", "image/jpeg", bytes) }
                Kind.PHOTO -> null     // artist photos stay in the app (no agreed file name for them)
            }
            if (saved != null) Finds.put(f.copy(saved = saved))
        }
    }

    private fun due(f: Find?, force: Boolean) = f == null || (!f.found && (force || System.currentTimeMillis() - f.tried > RETRY_MS))

    /* ---------- artists: photo, logo and genre from TheAudioDB ---------- */

    /** The artist's own folder (the one their albums sit in), if it's clearly theirs. */
    fun artistDir(ar: Artist): File? {
        val parents = ar.albums.mapNotNull { File(it.folder).parentFile }.distinct()
        val d = parents.singleOrNull() ?: return null
        val dk = artistKey(d.name); val ak = artistKey(ar.name)
        return d.takeIf { ak.isNotEmpty() && (dk == ak || dk.startsWith(ak) || ak.startsWith(dk) && dk.length >= 3) }
    }

    /** A logo the user put in the artist's folder themselves. */
    fun localLogo(ar: Artist): File? {
        val dir = artistDir(ar) ?: return null
        return listOf("clearlogo.png", "logo.png", "clearlogo.webp", "logo.webp").map { File(dir, it) }
            .firstOrNull { it.exists() && !Finds.isIgnored(it.path) }
    }

    private fun artist(ctx: Context, ar: Artist, force: Boolean) {
        val k = artistKey(ar.name)
        if (k.isEmpty() || k == "variousartists" || k == "unknownartist") return
        val p = Finds.get(Kind.PHOTO, k); val l = Finds.get(Kind.LOGO, k)
        val needPhoto = AlbumArt.artistPicture(ar) == null && due(p, force)
        val needLogo = localLogo(ar) == null && due(l, force)
        val needGenre = p == null
        if (!needPhoto && !needLogo && !needGenre) return
        val a = audioDb(ar.name)
        val now = System.currentTimeMillis()
        val genre = a?.let { listOfNotNull(it.text("strGenre"), it.text("strStyle")).distinct().joinToString(" / ").takeIf { g -> g.isNotEmpty() } }
        var photo = (p ?: Find(Kind.PHOTO, k, ar.name)).copy(tried = now, genre = genre ?: p?.genre)
        if (needPhoto) a?.text("strArtistThumb")?.takeIf { it !in photo.rejected }?.let { url ->
            Net.bytes(url)?.takeIf { Img.size(it) != null }?.let { b ->
                val f = Finds.cacheFile(Kind.PHOTO, k, "jpg"); f.writeBytes(Img.asJpeg(b) ?: b)
                photo = photo.copy(source = "TheAudioDB", url = url, file = f.path)
            }
        }
        Finds.put(photo)
        if (needLogo) {
            var logo = (l ?: Find(Kind.LOGO, k, ar.name)).copy(tried = now)
            a?.text("strArtistLogo")?.takeIf { it !in logo.rejected }?.let { url ->
                Net.bytes(url)?.takeIf { Img.isPng(it) && Img.size(it) != null }?.let { b ->
                    val f = Finds.cacheFile(Kind.LOGO, k, "png"); f.writeBytes(b)
                    val saved = artistDir(ar)?.let { Saver.save(ctx, it, "clearlogo.png", "image/png", b) }
                    logo = logo.copy(source = "TheAudioDB", url = url, file = f.path, saved = saved)
                }
            }
            Finds.put(logo)
        }
    }

    /**
     * The user pasted a link to a picture for [ar] (a photo, or a logo if it's a PNG with a see-through background).
     * Blocking: call off the main thread. Returns what went wrong, or null when it's in place.
     */
    fun useLink(ctx: Context, ar: Artist, kind: Kind, link: String): String? {
        val url = link.trim()
        if (!url.startsWith("https://")) return "That needs to be an https:// link to a picture"
        val b = try { Net.bytes(url) } catch (e: IOException) { return "Couldn't download it (${e.message})" } ?: return "Nothing at that link"
        if (Img.size(b) == null) return "That link isn't a picture"
        if (kind == Kind.LOGO && !Img.isPng(b)) return "A logo needs to be a PNG (with a see-through background)"
        val k = artistKey(ar.name)
        val old = Finds.get(kind, k)
        val f = Finds.cacheFile(kind, k, if (kind == Kind.LOGO) "png" else "jpg")
        f.writeBytes(if (kind == Kind.LOGO) b else Img.asJpeg(b) ?: b)
        val saved = if (kind == Kind.LOGO) artistDir(ar)?.let { Saver.save(ctx, it, "clearlogo.png", "image/png", b) } else null
        Finds.put((old ?: Find(kind, k, ar.name)).copy(source = "your link", url = url, file = f.path, saved = saved ?: old?.saved, tried = System.currentTimeMillis()))
        return null
    }

    /** TheAudioDB's entry for exactly this artist (not just a similar name). */
    private fun audioDb(name: String): JSONObject? {
        val o = Net.json("$ADB/search.php?s=${Net.enc(name)}") ?: return null
        val arr = o.optJSONArray("artists") ?: return null
        val k = artistKey(name)
        return (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { artistKey(it.text("strArtist") ?: "") == k }
    }

    /* ---------- albums: the cassette front, and a cover when there's none ---------- */

    /** A cassette front the user put in the album folder themselves. */
    fun localCassette(a: Album): File? =
        listOf("cassette.jpg", "cassette.jpeg", "cassette.png", "cassette.webp").map { File(a.folder, it) }
            .firstOrNull { it.exists() && !Finds.isIgnored(it.path) }

    private class Hit(val source: String, val url: String, val bytes: ByteArray)

    private fun album(ctx: Context, a: Album, force: Boolean, discogs: Boolean) {
        val now = System.currentTimeMillis()
        if (localCassette(a) == null) {
            val c = Finds.get(Kind.CASSETTE, a.key)
            if (due(c, force)) {
                var f = (c ?: Find(Kind.CASSETTE, a.key, "${a.artist} – ${a.title}")).copy(tried = now)
                val token = HuntSettings.discogs(ctx).takeIf { discogs }
                val hit = mbCassette(a, f.rejected) ?: token?.let { discogsCassette(a, it, f.rejected) }
                hit?.let { h ->
                    val jpg = Img.asJpeg(h.bytes) ?: return@let
                    val file = Finds.cacheFile(Kind.CASSETTE, a.key, "jpg"); file.writeBytes(jpg)
                    val saved = Saver.save(ctx, File(a.folder), "cassette.jpg", "image/jpeg", jpg)
                    f = f.copy(source = h.source, url = h.url, file = file.path, saved = saved)
                }
                Finds.put(f)
            }
        }
        // a cover only for albums with no picture at all (folder or embedded); never replaces one
        if (AlbumArt.folderPictures(a.folder).isEmpty() && AlbumArt.load(a, 96).source == AlbumArt.Source.NONE) {
            val c = Finds.get(Kind.COVER, a.key)
            if (due(c, force)) {
                var f = (c ?: Find(Kind.COVER, a.key, "${a.artist} – ${a.title}")).copy(tried = now)
                mbReleases(a, cassette = false).firstNotNullOfOrNull { id -> caaFront(id)?.takeIf { it !in f.rejected } }?.let { url ->
                    Net.bytes(url)?.let(Img::asJpeg)?.let { jpg ->
                        val file = Finds.cacheFile(Kind.COVER, a.key, "jpg"); file.writeBytes(jpg)
                        val saved = Saver.save(ctx, File(a.folder), "cover.jpg", "image/jpeg", jpg)
                        f = f.copy(source = "Cover Art Archive", url = url, file = file.path, saved = saved)
                    }
                }
                Finds.put(f)
            }
        }
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    /** MusicBrainz releases of this album (cassette ones only, if asked), best matches first. */
    private fun mbReleases(a: Album, cassette: Boolean): List<String> {
        val q = "release:\"${esc(a.title)}\" AND artist:\"${esc(a.artist)}\"" + if (cassette) " AND format:Cassette" else ""
        val o = Net.json("https://musicbrainz.org/ws/2/release/?query=${Net.enc(q)}&fmt=json&limit=10") ?: return emptyList()
        val arr = o.optJSONArray("releases") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optInt("score") >= 90 }
            .filter { r ->
                !cassette || r.optJSONArray("media")?.let { m -> (0 until m.length()).any { m.getJSONObject(it).text("format") == "Cassette" } } == true
            }
            .mapNotNull { it.text("id") }
            .take(6)
    }

    /** The front picture Cover Art Archive has for a MusicBrainz release, if any. */
    private fun caaFront(id: String): String? {
        val o = Net.json("https://coverartarchive.org/release/$id") ?: return null
        val imgs = o.optJSONArray("images") ?: return null
        val front = (0 until imgs.length()).map { imgs.getJSONObject(it) }.firstOrNull { it.optBoolean("front") } ?: return null
        val th = front.optJSONObject("thumbnails")
        return th?.text("1200") ?: th?.text("large") ?: front.text("image")
    }

    private fun jcard(source: String, url: String): Hit? {
        val b = Net.bytes(url) ?: return null
        val (w, h) = Img.size(b) ?: return null
        return if (Img.looksLikeJCard(w, h)) Hit(source, url, b) else null.also { Log.i(TAG, "not a cassette front shape ($w×$h): $url") }
    }

    private fun mbCassette(a: Album, rejected: Set<String>): Hit? =
        mbReleases(a, cassette = true).firstNotNullOfOrNull { id ->
            caaFront(id)?.takeIf { it !in rejected }?.let { jcard("Cover Art Archive", it) }
        }

    private fun discogsCassette(a: Album, token: String, rejected: Set<String>): Hit? {
        val url = "https://api.discogs.com/database/search?type=release&format=Cassette" +
            "&artist=${Net.enc(a.artist)}&release_title=${Net.enc(a.title)}&per_page=10"
        val o = try { Net.json(url, mapOf("Authorization" to "Discogs token=$token")) } catch (e: Net.HttpError) {
            if (e.code == 401 || e.code == 403) throw DiscogsRefused() else throw e
        } ?: return null
        val arr = o.optJSONArray("results") ?: return null
        val want = artistKey(a.title)
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { r -> artistKey(r.text("title") ?: "").contains(want) }
            .mapNotNull { it.text("cover_image") }
            .filter { it !in rejected && !it.contains("spacer.gif") }
            .take(5)
            .firstNotNullOfOrNull { jcard("Discogs", it) }
    }
}
