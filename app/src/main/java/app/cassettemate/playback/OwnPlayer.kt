package app.cassettemate.playback

import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.cassettemate.library.Album
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Library
import app.cassettemate.library.Playlist
import app.cassettemate.library.Track
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow

/** The own session's platform token, so the watcher can follow the own player like any other (in the same process). */
object OwnSession {
    val token = MutableStateFlow<android.media.session.MediaSession.Token?>(null)
}

/** The app's handle on its own player: starting albums. Play, pause and skip go through the session like any player's. */
object OwnPlayer {
    private var future: ListenableFuture<MediaController>? = null

    /** Connect to the player service (it starts, and puts back last time's album, paused). */
    fun connect(ctx: Context): ListenableFuture<MediaController> =
        future?.takeUnless { it.isCancelled } ?: MediaController.Builder(
            ctx.applicationContext, SessionToken(ctx.applicationContext, ComponentName(ctx.applicationContext, PlaybackService::class.java)),
        ).buildAsync().also { future = it }

    private fun withController(ctx: Context, block: (MediaController) -> Unit) {
        val f = connect(ctx)
        f.addListener({ runCatching { f.get() }.getOrNull()?.let(block) }, ContextCompat.getMainExecutor(ctx))
    }

    /**
     * Works out the queue off the main thread (finding each album's cover means looking in its folder, which held up
     * the case's animation), then hands it to the player. Everything goes through here in order, so a [play] sent
     * straight after [prepareAlbum] still starts the new album, not the old one.
     */
    private val prep = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "CM queue").apply { isDaemon = true } }
    private fun <T> queued(ctx: Context, build: () -> T, apply: (MediaController, T) -> Unit) {
        val main = ContextCompat.getMainExecutor(ctx)
        prep.execute {
            val v = runCatching(build).getOrNull() ?: return@execute
            main.execute { withController(ctx) { c -> apply(c, v) } }
        }
    }

    /** Where in its [index]th track to start: the top, unless it's a book that was put down part way through it. */
    private fun startAt(ctx: Context, p: Player, album: Album, index: Int): Long {
        if (!album.book) return 0L
        val here = p.currentMediaItem?.mediaId == album.tracks[index].id.toString()
        val at = if (here) p.currentPosition else Places.load(ctx, album).takeIf { it.index == index }?.positionMs ?: 0L
        return if (Places.finished(album, index, at)) 0L else at.coerceAtLeast(0)
    }

    /** Load [album] from its [index]th track without starting it (the tape is still on its way to the deck). */
    fun prepareAlbum(ctx: Context, album: Album, index: Int = 0) = queued(ctx, { album.toMediaItems() }) { c, items ->
        c.pause()
        val i = index.coerceIn(0, album.tracks.size - 1)
        val from = startAt(ctx, c, album, i)
        Resume.playlist = null
        c.setMediaItems(items, i, from)
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.shuffleModeEnabled = false
        c.prepare()
    }

    /** Start what's loaded. */
    fun play(ctx: Context) = queued(ctx, { Unit }) { c, _ -> c.play() }

    /** Play [album] from its [index]th track, straight through. */
    fun playAlbum(ctx: Context, album: Album, index: Int = 0) = queued(ctx, { album.toMediaItems() }) { c, items ->
        val i = index.coerceIn(0, album.tracks.size - 1)
        val from = startAt(ctx, c, album, i)
        Resume.playlist = null
        c.setMediaItems(items, i, from)
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.shuffleModeEnabled = false
        c.prepare()
        c.play()
    }

    /** Load a playlist from the top, as a mixtape (each track as its own album's), without starting it. */
    fun preparePlaylist(ctx: Context, pl: Playlist, lib: Library) = queued(ctx, { pl.toMediaItems(lib) }) { c, items ->
        if (items.isEmpty()) return@queued
        c.pause()
        Resume.playlist = pl.file
        c.setMediaItems(items, 0, 0L)
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.shuffleModeEnabled = false
        c.prepare()
    }
}

/** A playlist as a queue, each track labelled with its own album. */
fun Playlist.toMediaItems(lib: Library): List<MediaItem> {
    val covers = HashMap<String, Uri?>()
    return tracks.mapNotNull { t ->
        val (a, _) = lib.find(t.id) ?: return@mapNotNull null
        mediaItem(t, a, covers.getOrPut(a.folder) { AlbumArt.folderPictures(a.folder).firstOrNull()?.let { Uri.fromFile(it) } })
    }
}

/** The album as a queue. The media id is the track's MediaStore id, so the cassette can find the album again. */
fun Album.toMediaItems(): List<MediaItem> {
    val cover = AlbumArt.folderPictures(folder).firstOrNull()?.let { Uri.fromFile(it) }
    return tracks.map { t -> mediaItem(t, this, cover) }
}

private fun mediaItem(t: Track, a: Album, cover: Uri?): MediaItem = MediaItem.Builder()
    .setMediaId(t.id.toString())
    .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, t.id))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(t.title).setArtist(t.artist ?: a.artist).setAlbumTitle(a.title).setAlbumArtist(a.artist)
            .setTrackNumber(t.no.takeIf { it > 0 }).setTotalTrackCount(a.tracks.size)
            .setDiscNumber(t.disc).setTotalDiscCount(a.discs)
            .setReleaseYear(a.year)
            .setArtworkUri(cover)
            .setIsPlayable(true).setIsBrowsable(false)
            .build(),
    )
    .build()
