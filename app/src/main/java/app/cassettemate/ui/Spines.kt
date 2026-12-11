package app.cassettemate.ui

import app.cassettemate.cassette.Design
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.util.LruCache
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.Hsl
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.LabelText
import app.cassettemate.cassette.Tape
import app.cassettemate.cassette.analyse
import app.cassettemate.cassette.ArtLook
import app.cassettemate.cassette.contrast
import app.cassettemate.cassette.derivePalette
import app.cassettemate.cassette.ArtistLettering
import app.cassettemate.cassette.Letterface
import app.cassettemate.cassette.Lettering
import app.cassettemate.hunt.Finds
import app.cassettemate.hunt.HuntSettings
import app.cassettemate.library.Album
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Artist
import app.cassettemate.library.Library
import app.cassettemate.library.SavedPictures
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** A spine's colours, from its album's art (as the mock-up's spineCols): the dominant colour, an accent that reads on it, and text. */
data class SpineColours(val bg: Int, val acc: Int, val fg: Int)

/** Everything a spine needs, made off the main thread and kept. */
class SpineData(val art: Bitmap?, val colours: SpineColours)

object Spines {
    // held by size, not by number: 400 covers would be well over 100 MB
    private val cache = object : LruCache<String, SpineData>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: SpineData) = value.art?.allocationByteCount ?: 1
    }
    // the colours are tiny and are kept after their picture is dropped, so a spine never goes back to grey
    private val colourCache = LruCache<String, SpineColours>(4000)
    private val tapes = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val plain = SpineColours(0xFF3A3A3E.toInt(), 0xFFF2C200.toInt(), 0xFFEDEDED.toInt())

    fun cached(a: Album): SpineData? = cache.get(a.key)
    fun colours(a: Album): SpineColours? = colourCache.get(a.key)

    /** Blocking: call off the main thread. */
    fun load(a: Album): SpineData {
        cache.get(a.key)?.let { return it }
        val (art, colours) = spineCopy(a)
        val d = SpineData(art, colours ?: plain)
        if (art != null) { cache.put(a.key, d); colourCache.put(a.key, d.colours) }   // no art yet may be a read that failed: try again next time
        return d
    }

    fun coloursFrom(art: Bitmap): SpineColours {
        val px = IntArray(ArtLook.N * ArtLook.N)
        val small = Bitmap.createScaledBitmap(CassetteLook.sample(soft(art)), ArtLook.N, ArtLook.N, true)
        small.getPixels(px, 0, ArtLook.N, 0, 0, ArtLook.N, ArtLook.N)
        val p = derivePalette(analyse(px))
        val d = p.dominant
        val bg = Hsl(d.h, minOf(.85f, d.s), d.l.coerceIn(.1f, .86f))
        val cands = listOf(p.acc, p.vivid, Hsl(0f, 0f, .97f), Hsl(p.dark.h, .4f, .1f))
        val acc = cands.firstOrNull { contrast(it, bg) >= 4.2f } ?: cands.maxBy { contrast(it, bg) }
        val fg = if (bg.lum() > .35f) Hsl(bg.h, .3f, .12f) else Hsl(bg.h, .15f, .92f)
        return SpineColours(bg.argb(), acc.argb(), fg.argb())
    }

    private fun soft(b: Bitmap) = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    /** A small cassette for the Tapes wall, drawn with the same renderer as the player. Blocking. */
    fun tape(a: Album): Bitmap {
        val key = "${a.key}@${Finds.changes.value}@${HuntSettings.changes.value}@${app.cassettemate.cassette.Finish.level}"
        tapes.get(key)?.let { return it }
        val b = tapeCopy(a) { AlbumArt.fresh(a, TAPE_ART_PX) }
        tapes.put(key, b)
        return b
    }

    /** A badge for the Artists tab and the head of an artist's drawer. Blocking. */
    fun artist(ar: Artist): Bitmap? = SavedPictures.get(badgeOf(ar), AlbumArt.artistStamp(ar)) { AlbumArt.artist(ar, BADGE_PX) }

    /**
     * Makes and saves whatever copies the library hasn't got yet, so they're ready before they're looked at, and
     * throws out those of music that's gone. Nothing is kept in memory. Gives way between albums, so it can be stopped.
     */
    suspend fun makeAhead(lib: Library) {
        if (lib.albums.isEmpty()) return
        val t0 = System.currentTimeMillis()
        var made = 0
        for (a in lib.albums) {
            currentCoroutineContext().ensureActive()
            if (SavedPictures.has(spineOf(a), spineStamp(a)) && SavedPictures.has(tapeOf(a), tapeStamp(a))) continue
            // an album that can't be done is left for when it's looked at
            runCatching {
                spineCopy(a)
                tapeCopy(a) { AlbumArt.fresh(a, TAPE_ART_PX) }
                made++
            }.onFailure { Log.w("CM.Pictures", "couldn't make the pictures for ${a.title}", it) }
            delay(20)   // let anything on screen that's waiting for a cover go first
        }
        for (ar in lib.artists) {
            currentCoroutineContext().ensureActive()
            if (SavedPictures.has(badgeOf(ar), AlbumArt.artistStamp(ar))) continue
            runCatching { artist(ar); made++ }.onFailure { Log.w("CM.Pictures", "couldn't make ${ar.name}'s badge", it) }
            delay(20)
        }
        SavedPictures.keepOnly(lib.albums.flatMap { listOf(spineOf(it), tapeOf(it)) } + lib.artists.map { badgeOf(it) })
        if (made > 0) Log.i("CM.Pictures", "made pictures for $made albums and artists in ${System.currentTimeMillis() - t0} ms")
    }

    /** How wide the wall's cassettes are drawn, for a screen whose short side is [short] pixels: as shown on its side. */
    fun sizeFor(short: Int) { tapePx = (short * 400 / Design.SHORT).toInt() }
    private var tapePx = 400

    private const val SPINE_PX = 320
    private const val TAPE_ART_PX = 640
    private const val BADGE_PX = 400

    private fun spineOf(a: Album) = "spine|${a.key}"
    private fun tapeOf(a: Album) = "tape|${a.key}"
    private fun badgeOf(ar: Artist) = "artist|${ar.name.lowercase()}"

    private fun spineStamp(a: Album) = "1|" + AlbumArt.coverStamp(a)

    /**
     * A spine's picture and its colours. The colours are worked out from the cover itself and noted with the copy:
     * taken from the squeezed copy, close calls between two colours can fall the other way.
     */
    private fun spineCopy(a: Album): Pair<Bitmap?, SpineColours?> {
        val of = spineOf(a)
        val stamp = spineStamp(a)
        val art = SavedPictures.get(of, stamp) {
            AlbumArt.fresh(a, SPINE_PX)?.also { val c = coloursFrom(it); SavedPictures.note(of, stamp, "${c.bg} ${c.acc} ${c.fg}") }
        } ?: return null to null
        val noted = SavedPictures.note(of, stamp)?.split(' ')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }
        return art to (noted?.let { SpineColours(it[0], it[1], it[2]) } ?: coloursFrom(art))
    }

    /** Everything that shows on a wall cassette: change any of it and it's drawn again. */
    private fun tapeStamp(a: Album) = listOf(
        AlbumArt.coverStamp(a), a.tracks.first().title, a.artist, a.title, a.year, a.tracks.size, Lettering.stamp(a.artist),
        app.cassettemate.cassette.Finish.level, tapePx, SavedPictures.drawnBy,
    ).joinToString("|")

    private fun tapeCopy(a: Album, art: () -> Bitmap?): Bitmap = SavedPictures.get(tapeOf(a), tapeStamp(a)) { drawTape(a, art()) }!!

    private fun drawTape(a: Album, art: Bitmap?): Bitmap {
        val text = LabelText(a.tracks.first().title, a.artist, a.title, a.year?.toString() ?: "", 'A', 1, a.tracks.size, "Cassette Mate")
            .lettered(Lettering.load(a.artist))
        val look = CassetteLook.from(art, text, LabelLayout.ART_SMART)
        val s = tapePx / Tape.W
        val r = CassetteRenderer(look, s)
        val b = Bitmap.createBitmap(tapePx, (Tape.H * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(s, s)
        r.draw(c, 0L, 1L, 0L, p = .35f)
        r.release()
        return b
    }

}

/** The label's band name in the band's own logo or genre lettering (as it stood when [lt] was loaded). */
fun LabelText.lettered(lt: ArtistLettering?): LabelText =
    if (lt == null) this else copy(logo = lt.logo, artistFont = if (lt.face == Letterface.BARLOW) null else lt.typeface)
