package app.cassettemate

import app.cassettemate.cassette.GenreFonts
import app.cassettemate.cassette.Letterface
import app.cassettemate.hunt.Img
import app.cassettemate.hunt.artistKey
import app.cassettemate.library.Album
import app.cassettemate.library.Library
import app.cassettemate.library.Playlists
import app.cassettemate.library.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HuntTest {
    @Test fun jCardShape() {
        assertTrue(Img.looksLikeJCard(650, 1016))     // 65 × 101.6 mm
        assertFalse(Img.looksLikeJCard(1000, 1000))   // a square album cover
        assertFalse(Img.looksLikeJCard(200, 312))     // too small to use
        assertFalse(Img.looksLikeJCard(1016, 650))    // sideways
    }

    @Test fun artistKeysIgnoreCaseAndPunctuation() {
        assertEquals(artistKey("Children of Bodom"), artistKey("children-of-bodom"))
        assertEquals("acdc", artistKey("AC/DC"))
        assertEquals("", artistKey("!!!".replace("!", " ")))
    }

    @Test fun genresPickLettering() {
        assertEquals(Letterface.NEW_ROCKER, GenreFonts.forGenre("Metalcore"))
        assertEquals(Letterface.PIRATA, GenreFonts.forGenre("Melodic Death Metal"))
        assertEquals(Letterface.METAL_MANIA, GenreFonts.forGenre("Heavy Metal"))
        assertEquals(Letterface.MONOTON, GenreFonts.forGenre("Synthwave"))
        assertEquals(Letterface.SPECIAL_ELITE, GenreFonts.forGenre("Lo-Fi Hip Hop"))
        assertEquals(Letterface.BANGERS, GenreFonts.forGenre("Hip-Hop"))
        assertEquals(Letterface.RIGHTEOUS, GenreFonts.forGenre("Progressive Rock"))
        assertEquals(Letterface.BUNGEE, GenreFonts.forGenre("Alternative Rock"))
        assertNull(GenreFonts.forGenre("Spoken Word"))
        assertNull(GenreFonts.forGenre(null))
    }

    @Test fun m3uLines() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:215,Band - Song\n/storage/emulated/0/Music/A/B/01.flac\n\n" +
            "file:///storage/8070-15F0/Music/A%20B/02%20Two.mp3\r\n../../Music/C/03.m4a\nsub/04.opus\nD:\\Music\\X\\05.flac\n"
        assertEquals(
            listOf(
                "/storage/emulated/0/Music/A/B/01.flac",
                "/storage/8070-15F0/Music/A B/02 Two.mp3",
                "/storage/emulated/0/Music/C/03.m4a",
                "/storage/emulated/0/Namida/M3U Playlists/sub/04.opus",
                "D:/Music/X/05.flac",
            ),
            Playlists.parse(text, "/storage/emulated/0/Namida/M3U Playlists"),
        )
    }

    @Test fun playlistEntriesMatchTracks() {
        fun t(id: Long, path: String) = Track(id, path, "t$id", "A", "B", "A", 1, id.toInt(), 1000, "audio/flac")
        val tracks = listOf(t(1, "/storage/8070-15F0/Music/A/B/01 One.flac"), t(2, "/storage/8070-15F0/Music/A/B/02 Two.flac"),
            t(3, "/storage/8070-15F0/Music/C/D/01 One.flac"))
        val ix = Playlists.Index(Library(listOf(Album("k", "B", "A", null, "/storage/8070-15F0/Music/A/B", tracks))))
        assertEquals(1L, ix.match("/storage/8070-15F0/Music/A/B/01 One.flac")?.id)          // exact
        assertEquals(2L, ix.match("/sdcard/Music/A/B/02 two.flac")?.id)                      // same place, other name for the storage
        assertEquals(2L, ix.match("D:/Music/elsewhere/02 Two.flac")?.id)                      // only one file of that name
        assertNull(ix.match("D:/Music/elsewhere/01 One.flac"))                                // two files of that name: not a guess
        assertNull(ix.match("/storage/8070-15F0/Music/Z/nothing.flac"))
    }
}

class LogoShapeTest {
    @Test fun onlyWideLogosReplaceTheName() {
        assertTrue(app.cassettemate.cassette.Lettering.isWordmark(800, 200))    // NORTHLANE-style wordmark
        assertFalse(app.cassettemate.cassette.Lettering.isWordmark(250, 290))   // a monogram like Thornhill's TH
        assertFalse(app.cassettemate.cassette.Lettering.isWordmark(300, 0))
    }
}
