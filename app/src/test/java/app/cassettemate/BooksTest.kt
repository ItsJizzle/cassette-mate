package app.cassettemate

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.cassettemate.library.Library
import app.cassettemate.library.LibraryStore
import app.cassettemate.library.Track
import app.cassettemate.library.buildAlbums
import app.cassettemate.library.looksLikeBook
import app.cassettemate.playback.At
import app.cassettemate.playback.BookPlayer
import app.cassettemate.playback.Places
import app.cassettemate.playback.bookSkip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BooksTest {
    private fun track(id: Long, path: String, album: String?, book: Boolean, durMs: Long = 600_000) =
        Track(id, path, path.substringAfterLast('/').substringBeforeLast('.'), "Someone", album, null, 1, id.toInt(), durMs, "audio/mpeg", null, book)

    @Test fun `books are known by their mark, type, genre or folder`() {
        assertTrue(looksLikeBook("/s/Music/A/one.mp3", null, marked = true))
        assertTrue(looksLikeBook("/s/Music/A/one.M4B", null, marked = false))
        assertTrue(looksLikeBook("/s/Music/A/one.mp3", "Audiobook", marked = false))
        assertTrue(looksLikeBook("/s/Music/A/one.mp3", "Spoken Word", marked = false))
        assertTrue(looksLikeBook("/s/Audiobooks/A/one.mp3", null, marked = false))
        assertTrue(looksLikeBook("/s/Podcasts/one.mp3", null, marked = false))
        assertFalse(looksLikeBook("/s/Music/Band/Album/one.mp3", "Rock", marked = false))
        assertFalse(looksLikeBook("/s/Music/Band/Podcasts.mp3", null, marked = false))
    }

    @Test fun `books lying loose stay apart, and a book in its own folder stays whole`() {
        val albums = buildAlbums(listOf(
            track(1, "/s/Audiobooks/First.m4b", "Audiobooks", true),
            track(2, "/s/Audiobooks/Second.m4b", "Audiobooks", true),
            track(3, "/s/Audiobooks/Third/01.mp3", "Third", true),
            track(4, "/s/Audiobooks/Third/02.mp3", "Third", true),
            track(5, "/s/Music/Band/Album/01.mp3", "Album", false),
        ))
        assertEquals(listOf("Album", "First", "Second", "Third"), albums.map { it.title }.sorted())
        assertEquals(2, albums.first { it.title == "Third" }.tracks.size)
        assertEquals(listOf("First", "Second", "Third"), albums.filter { it.book }.map { it.title }.sorted())
    }

    @Test fun `what the user files wins, and survives the saved copy`() {
        val tracks = listOf(track(1, "/s/Music/A/B/01.mp3", "B", false))
        val key = buildAlbums(tracks).single().key
        val filed = buildAlbums(tracks, filed = { if (it == key) true else null })
        assertTrue(filed.single().book)
        assertTrue(LibraryStore.fromJson(LibraryStore.toJson(Library(filed)))!!.albums.single().book)
    }

    private val book = buildAlbums(listOf(
        track(1, "/s/Audiobooks/T/01.mp3", "T", true), track(2, "/s/Audiobooks/T/02.mp3", "T", true),
    )).single()

    @Test fun `a place is found again by its file, and a finished book starts over`() {
        assertEquals(At(1, 40_000), Places.find(book, "/s/Audiobooks/T/02.mp3", 40_000))
        assertEquals(At(0, 599_000), Places.find(book, "/s/Audiobooks/T/01.mp3", 599_000))
        assertEquals(At(0, 0), Places.find(book, "/s/Audiobooks/T/02.mp3", 592_000))
        assertEquals(At(0, 0), Places.find(book, "/s/Audiobooks/T/gone.mp3", 40_000))
    }

    @Test fun `skipping moves by seconds, into the next part and back`() {
        val d = listOf(600_000L, 600_000L)
        assertEquals(At(0, 70_000), bookSkip(0, 100_000, d, -30_000))
        assertEquals(At(0, 0), bookSkip(0, 10_000, d, -30_000))
        assertEquals(At(0, 580_000), bookSkip(1, 10_000, d, -30_000))
        assertEquals(At(1, 20_000), bookSkip(0, 590_000, d, 30_000))
        assertEquals(At(1, 599_000), bookSkip(1, 590_000, d, 30_000))
    }

    @Test fun `previous on a one-file book goes back thirty seconds, not to the start`() {
        val one = buildAlbums(listOf(track(7, "/s/Audiobooks/Long.m4b", "Audiobooks", true, 3_600_000))).single()
        val music = buildAlbums(listOf(track(8, "/s/Music/A/B/01.mp3", "B", false))).single()
        val lib = Library(listOf(one, music))
        val exo = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        val player = BookPlayer(exo) { lib }
        player.setMediaItem(MediaItem.Builder().setMediaId("7").setUri("file:///nothing.m4b").build(), 900_000)
        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        player.seekToPrevious()
        assertEquals(870_000, player.currentPosition)
        player.seekToNext()
        assertEquals(900_000, player.currentPosition)
        // music keeps the usual behaviour
        player.setMediaItem(MediaItem.Builder().setMediaId("8").setUri("file:///nothing.mp3").build(), 100_000)
        player.seekToPrevious()
        assertEquals(0, player.currentPosition)
        exo.release()
    }
}
