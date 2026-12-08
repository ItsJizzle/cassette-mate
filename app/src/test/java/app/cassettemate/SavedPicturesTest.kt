package app.cassettemate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.library.Album
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Library
import app.cassettemate.library.SavedPictures
import app.cassettemate.library.Track
import app.cassettemate.ui.Spines
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The saved copies of library pictures: made once, read after that, and made again when their source changes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SavedPicturesTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val dir get() = File(ctx.filesDir, "pictures")
    private var made = 0

    @Before fun start() = SavedPictures.init(ctx)

    private fun picture(colour: Int = Color.RED, w: Int = 40, h: Int = 40): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }

    private fun get(of: String, stamp: String) = SavedPictures.get(of, stamp) { made++; picture() }

    @Test fun madeOnceThenRead() {
        val first = get("spine|a", "1")!!
        val again = get("spine|a", "1")!!
        assertEquals(1, made)
        assertEquals(first.width, again.width)
        assertEquals(1, dir.list()!!.size)
    }

    @Test fun aChangedSourceIsMadeAgainAndTheOldCopyGoes() {
        get("spine|a", "1"); get("spine|b", "1"); get("spine|a", "2")
        assertEquals(3, made)
        assertEquals("one each of a and b", 2, dir.list()!!.size)
    }

    @Test fun nothingIsSavedForNoPicture() {
        assertNull(SavedPictures.get("spine|a", "1") { null })
        assertEquals(0, dir.list()!!.size)
    }

    @Test fun musicThatsGoneTakesItsCopiesWithIt() {
        get("spine|a", "1"); get("spine|b", "1")
        SavedPictures.keepOnly(listOf("spine|b"))
        assertEquals(1, dir.list()!!.size)
        assertEquals(true, SavedPictures.has("spine|b", "1"))
    }

    private fun album(): Album {
        val folder = File(ctx.cacheDir, "music/Band/First").apply { mkdirs() }
        File(folder, "cover.jpg").outputStream().use { picture(Color.BLUE, 900, 900).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Album("k", "First", "Band", 1983, folder.path, listOf(Track(1, "${folder.path}/1.flac", "One", null, null, null, 1, 1, 200_000L, "audio/flac")))
    }

    @Test fun aReplacedCoverChangesItsStamp() {
        val a = album()
        val before = AlbumArt.coverStamp(a)
        File(a.folder, "cover.jpg").outputStream().use { picture(Color.GREEN, 500, 500).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        assertNotEquals(before, AlbumArt.coverStamp(a))
    }

    @Test fun theLibraryIsMadeAheadAndTheSpineReadsItsCopy() {
        val a = album()
        runBlocking { Spines.makeAhead(Library(listOf(a))) }
        assertEquals("spine and its colours, wall tape, artist badge", 4, dir.list()!!.size)
        val spine = Spines.load(a)
        assertEquals("shrunk to the spine's size", 320, spine.art!!.width)
        assertEquals("the colours are the cover's own", Spines.coloursFrom(AlbumArt.fresh(a, 320)!!), spine.colours)
        assertEquals(400, Spines.tape(a).width)
        assertEquals("the saved ones were used", 4, dir.list()!!.size)
    }
}
