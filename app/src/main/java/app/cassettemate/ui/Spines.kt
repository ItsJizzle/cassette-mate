package app.cassettemate.ui

import android.graphics.Bitmap
import android.graphics.Canvas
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
        val art = AlbumArt.load(a, 320).bitmap
        val d = SpineData(art, art?.let { coloursFrom(it) } ?: plain)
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

    /** A small cassette for the Tapes wall, [w] pixels wide, drawn with the same renderer as the player. Blocking. */
    fun tape(a: Album, w: Int): Bitmap {
        val key = "${a.key}@$w@${Finds.changes.value}@${HuntSettings.changes.value}@${app.cassettemate.cassette.Finish.level}"
        tapes.get(key)?.let { return it }
        val art = AlbumArt.load(a, 640).bitmap
        val text = LabelText(a.tracks.first().title, a.artist, a.title, a.year?.toString() ?: "", 'A', 1, a.tracks.size, "Cassette Mate")
            .lettered(Lettering.load(a.artist))
        val look = CassetteLook.from(art, text, LabelLayout.ART_SMART)
        val s = w / Tape.W
        val r = CassetteRenderer(look, s)
        val b = Bitmap.createBitmap(w, (Tape.H * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(s, s)
        r.draw(c, 0L, 1L, 0L, p = .35f)
        r.release()
        tapes.put(key, b)
        return b
    }
}

/** The label's band name in the band's own logo or genre lettering (as it stood when [lt] was loaded). */
fun LabelText.lettered(lt: ArtistLettering?): LabelText =
    if (lt == null) this else copy(logo = lt.logo, artistFont = if (lt.face == Letterface.BARLOW) null else lt.typeface)
