package app.cassettemate.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import app.cassettemate.cassette.ArtistLettering
import app.cassettemate.cassette.InsertLayout
import app.cassettemate.cassette.InsertMaker
import app.cassettemate.cassette.LabelPalette
import app.cassettemate.library.Album

/**
 * Made-up cassette fronts, for albums with no real one (no cassette.jpg in the folder, none found online): drawn
 * from the cover in the layout that suits it, or the one picked for the album with FRONT ⇄ on the case.
 * They're made on the player when needed and never written into the music folders.
 */
object Fronts {
    class Made(val bitmap: Bitmap, val layout: InsertLayout, val why: String, val chosen: Boolean)

    private val cache = LruCache<String, Bitmap>(3)   // the pictures only: whether it was picked by hand can change

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("fronts", Context.MODE_PRIVATE)

    /** The layout picked by hand for [album], or null to let the app choose. */
    fun choice(ctx: Context, album: Album): InsertLayout? =
        prefs(ctx).getString(album.key, null)?.let { n -> InsertLayout.entries.firstOrNull { it.name == n } }

    /** Moves [album] to the next layout: the app's own choice, then each layout in turn, then back to the app's. */
    fun next(ctx: Context, album: Album): InsertLayout? {
        val now = choice(ctx, album)
        val nxt = if (now == null) InsertLayout.entries.first() else InsertLayout.entries.getOrNull(now.ordinal + 1)
        prefs(ctx).edit().apply { if (nxt == null) remove(album.key) else putString(album.key, nxt.name) }.apply()
        return nxt
    }

    /** The layout [album] gets and why, without drawing it (for Diagnostics). */
    fun plan(ctx: Context, album: Album, art: Bitmap): Pair<InsertLayout, String> {
        choice(ctx, album)?.let { return it to "picked by hand with FRONT ⇄ on the case" }
        val p = InsertMaker.pick(art, album.key)
        return p.layout to "chosen to suit the cover: ${p.why}"
    }

    /** Draws [album]'s front. Blocking: call it off the main thread. */
    fun make(ctx: Context, album: Album, art: Bitmap, pal: LabelPalette, lettering: ArtistLettering?): Made {
        val (layout, why) = plan(ctx, album, art)
        val key = "${album.key}#$layout"
        val pic = cache.get(key)?.takeIf { !it.isRecycled } ?: run {
            val a = if (art.config == Bitmap.Config.HARDWARE) art.copy(Bitmap.Config.ARGB_8888, false) else art
            val band = InsertMaker.Band(album.artist, album.title, album.year, lettering?.logo?.takeIf { !it.isRecycled }, lettering?.typeface)
            InsertMaker.make(a, band, pal, layout).also { cache.put(key, it) }
        }
        return Made(pic, layout, why, choice(ctx, album) != null)
    }
}
