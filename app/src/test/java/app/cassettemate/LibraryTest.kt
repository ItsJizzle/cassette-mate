package app.cassettemate

import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Library
import app.cassettemate.library.LibraryStore
import app.cassettemate.library.Track
import app.cassettemate.library.albumFolder
import app.cassettemate.library.buildAlbums
import app.cassettemate.library.discAndTrack
import app.cassettemate.library.yearOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)   // for org.json in the save/load test
class LibraryTest {
    private var nextId = 1L
    private fun t(path: String, title: String, no: Int = 0, disc: Int = 1, album: String? = "Alien", artist: String? = "Northlane", albumArtist: String? = null) =
        Track(nextId++, path, title, artist, album, albumArtist, disc, no, 200_000, "audio/flac")

    @Test fun `tracks play in track order, whatever order the index lists them`() {
        val d = "/sd/Music/Northlane/Alien"
        val a = buildAlbums(listOf(t("$d/03.flac", "Bloodline", 3), t("$d/01.flac", "Details Matter", 1), t("$d/02.flac", "Talking Heads", 2))).single()
        assertEquals(listOf("Details Matter", "Talking Heads", "Bloodline"), a.tracks.map { it.title })
    }

    @Test fun `disc folders join their album and play disc by disc`() {
        val d = "/sd/Music/Pink Floyd/Delicate Sound of Thunder"
        val tracks = listOf(
            t("$d/CD2/01.mp3", "Sorrow", 1, 2, "Delicate Sound of Thunder", "Pink Floyd"),
            t("$d/CD1/02.mp3", "Learning to Fly", 2, 1, "Delicate Sound of Thunder", "Pink Floyd"),
            t("$d/CD1/01.mp3", "Shine On", 1, 1, "Delicate Sound of Thunder", "Pink Floyd"),
            t("$d/Disc 2/02.mp3", "The Dogs of War", 2, 2, "Delicate Sound of Thunder", "Pink Floyd"),
        )
        val a = buildAlbums(tracks).single()
        assertEquals(d, a.folder)
        assertEquals(listOf("Shine On", "Learning to Fly", "Sorrow", "The Dogs of War"), a.tracks.map { it.title })
        assertEquals(2, a.discs)
    }

    @Test fun `untagged tracks go by file name, after the numbered ones`() {
        val d = "/sd/Music/X/Y"
        val a = buildAlbums(listOf(t("$d/b.flac", "B"), t("$d/a.flac", "A"), t("$d/z.flac", "Z", 1))).single()
        assertEquals(listOf("Z", "A", "B"), a.tracks.map { it.title })
    }

    @Test fun `two albums in one folder stay apart, and the same name in two folders too`() {
        val albums = buildAlbums(listOf(
            t("/sd/A/1.flac", "a1", 1, album = "One"), t("/sd/A/2.flac", "b1", 1, album = "Two"),
            t("/sd/B/1.flac", "c1", 1, album = "One"),
        ))
        assertEquals(3, albums.size)
    }

    @Test fun `album artist wins, else the one artist, else Various Artists`() {
        val va = buildAlbums(listOf(t("/sd/V/1.flac", "a", 1, artist = "P"), t("/sd/V/2.flac", "b", 2, artist = "Q"))).single()
        assertEquals("Various Artists", va.artist)
        val aa = buildAlbums(listOf(t("/sd/W/1.flac", "a", 1, artist = "P", albumArtist = "Band"), t("/sd/W/2.flac", "b", 2, artist = "Q"))).single()
        assertEquals("Band", aa.artist)
        val one = buildAlbums(listOf(t("/sd/X/1.flac", "a", 1, artist = "P"), t("/sd/X/2.flac", "b", 2, artist = "P"))).single()
        assertEquals("P", one.artist)
    }

    @Test fun `missing album name falls back to the folder, leading space trimmed`() {
        val a = buildAlbums(listOf(t("/sd/Music/Thornhill/ BODIES/01.flac", "x", 1, album = null))).single()
        assertEquals("BODIES", a.title)
    }

    @Test fun `albums sort by artist (ignoring The), then year`() {
        val years = mapOf("Anemoia" to 2023, "Alien" to 2019)
        val albums = buildAlbums(listOf(
            t("/sd/N/Anemoia/1.flac", "x", 1, album = "Anemoia"),
            t("/sd/N/Alien/1.flac", "x", 1, album = "Alien"),
            t("/sd/T/1.flac", "x", 1, album = "Bodies", artist = "The Thornhill"),
            t("/sd/F/1.flac", "x", 1, album = "S&V", artist = "Fox Lake"),
        )) { _, first -> years[first.album] }
        assertEquals(listOf("S&V", "Alien", "Anemoia", "Bodies"), albums.map { it.title })
    }

    @Test fun `artists list their albums`() {
        val lib = Library(buildAlbums(listOf(
            t("/sd/N/A/1.flac", "x", 1, album = "Alien"), t("/sd/N/B/1.flac", "x", 1, album = "Anemoia"),
            t("/sd/F/1.flac", "x", 1, album = "S&V", artist = "Fox Lake"),
        )))
        assertEquals(listOf("Fox Lake", "Northlane"), lib.artists.map { it.name })
        assertEquals(2, lib.artists[1].albums.size)
        val first = lib.albums.first { it.title == "Anemoia" }.tracks[0]
        assertEquals("Anemoia", lib.find(first.id)!!.first.title)
    }

    @Test fun `disc and track numbers from the media index`() {
        assertEquals(1 to 4, discAndTrack(4, null, null))
        assertEquals(2 to 4, discAndTrack(2004, null, null))
        assertEquals(3 to 7, discAndTrack(null, "7/12", "3/3"))
        assertEquals(1 to 0, discAndTrack(null, null, null))
        assertEquals("/a/b", albumFolder("/a/b/CD1"))
        assertEquals("/a/b", albumFolder("/a/b/disc 2"))
        assertEquals("/a/b/Extras", albumFolder("/a/b/Extras"))
    }

    @Test fun `years from tags`() {
        assertEquals(2019, yearOf("2019"))
        assertEquals(2019, yearOf("2019-05-03"))
        assertEquals(2019, yearOf("20190503T000000.000Z"))
        assertNull(yearOf("0"))
        assertNull(yearOf(null))
    }

    @Test fun `the saved library loads back the same`() {
        val lib = Library(buildAlbums(listOf(t("/sd/N/A/1.flac", "x", 1), t("/sd/N/A/2.flac", "y", 2, artist = null))) { _, _ -> 2019 })
        assertEquals(lib, LibraryStore.fromJson(LibraryStore.toJson(lib)))
    }

    @Test fun `art shrinks by powers of two without going under the size asked`() {
        assertEquals(1, AlbumArt.sampleSize(1000, 1000, 600))
        assertEquals(2, AlbumArt.sampleSize(3000, 3000, 1400))
        assertEquals(4, AlbumArt.sampleSize(3000, 2000, 700))
    }
}
