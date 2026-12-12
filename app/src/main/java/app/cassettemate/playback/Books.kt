package app.cassettemate.playback

import android.content.Context
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import app.cassettemate.library.Album
import app.cassettemate.library.Library
import app.cassettemate.library.LibraryStore

/** How far a tap of REW or FF moves in a book. */
const val BOOK_SKIP_MS = 30_000L

/** A book put down this close to its end has been finished: next time it starts from the top. */
private const val FINISHED_MS = 15_000L

/** A place in a book: which part, and how far into it. */
data class At(val index: Int, val positionMs: Long)

/** Where each book was put down, so its tape carries on from there whatever's been played since. */
object Places {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("places", Context.MODE_PRIVATE)

    /** Note the place, if the track is part of a book. */
    fun save(ctx: Context, mediaId: String?, positionMs: Long) {
        val id = mediaId?.toLongOrNull() ?: return
        val (album, i) = LibraryStore.get(ctx).library.value.find(id) ?: return
        if (!album.book) return
        prefs(ctx).edit().putString(album.key, "$positionMs\n${album.tracks[i].path}").apply()
    }

    fun load(ctx: Context, album: Album): At {
        val s = prefs(ctx).getString(album.key, null) ?: return At(0, 0)
        return find(album, s.substringAfter('\n'), s.substringBefore('\n').toLongOrNull() ?: 0L)
    }

    /** The saved file and position as a place in [album] as it is now: the top, if the file has gone or the book's done. */
    fun find(album: Album, path: String, positionMs: Long): At {
        val i = album.tracks.indexOfFirst { it.path == path }
        return if (i < 0 || finished(album, i, positionMs)) At(0, 0) else At(i, positionMs)
    }

    fun finished(album: Album, index: Int, positionMs: Long): Boolean {
        val dur = album.tracks[index].durationMs
        return index == album.tracks.size - 1 && dur > 0 && positionMs >= dur - FINISHED_MS
    }
}

/** Where moving [delta] along from a place lands, running on into the next part or back into the one before. */
fun bookSkip(index: Int, positionMs: Long, durations: List<Long>, delta: Long): At {
    val dur = durations.getOrElse(index) { 0L }
    val p = positionMs + delta
    return when {
        p < 0 && index > 0 -> At(index - 1, (durations[index - 1] + p).coerceAtLeast(0))
        p < 0 -> At(index, 0)
        dur > 0 && p >= dur && index < durations.size - 1 -> At(index + 1, p - dur)
        dur > 0 && p >= dur -> At(index, (dur - 1000).coerceAtLeast(0))
        else -> At(index, p)
    }
}

/**
 * The player as the outside world sees it. In a book, "previous" and "next" (REW, FF, a swipe, headset, car and lock
 * screen buttons) move by seconds: on a book that is one long file, "previous" would throw the place away.
 */
class BookPlayer(player: Player, private val library: () -> Library) : ForwardingPlayer(player) {
    private fun track(mediaId: String?) = mediaId?.toLongOrNull()?.let { library().find(it) }
    private val inBook get() = track(currentMediaItem?.mediaId)?.first?.book == true

    private fun hop(delta: Long) {
        val durations = (0 until mediaItemCount).map { i -> track(getMediaItemAt(i).mediaId)?.let { (a, n) -> a.tracks[n].durationMs } ?: 0L }
        val to = bookSkip(currentMediaItemIndex, currentPosition, durations, delta)
        seekTo(to.index, to.positionMs)
    }

    override fun seekToPrevious() = if (inBook) hop(-BOOK_SKIP_MS) else super.seekToPrevious()
    override fun seekToPreviousMediaItem() = if (inBook) hop(-BOOK_SKIP_MS) else super.seekToPreviousMediaItem()
    override fun seekToNext() = if (inBook) hop(BOOK_SKIP_MS) else super.seekToNext()
    override fun seekToNextMediaItem() = if (inBook) hop(BOOK_SKIP_MS) else super.seekToNextMediaItem()

    // a one-file book has no "next track", but it can always skip on
    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().let {
        if (!inBook) it else it.buildUpon().addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_NEXT).build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)
}
