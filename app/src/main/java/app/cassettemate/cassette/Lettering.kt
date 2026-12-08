package app.cassettemate.cassette

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.util.LruCache
import app.cassettemate.hunt.Find
import app.cassettemate.hunt.Finds
import app.cassettemate.hunt.HuntSettings
import app.cassettemate.hunt.Hunter
import app.cassettemate.hunt.Kind
import app.cassettemate.hunt.artistKey
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Artist
import app.cassettemate.library.LibraryStore
import java.io.File

/** The bundled lettering, all open-licence (see assets/fonts/licences). */
enum class Letterface(val label: String, val file: String, val weight: Int = 0) {
    BARLOW("Barlow Condensed", "BarlowCondensed-ExtraBold.ttf"),
    METAL_MANIA("Metal Mania", "MetalMania-Regular.ttf"),
    PIRATA("Pirata One", "PirataOne-Regular.ttf"),
    NEW_ROCKER("New Rocker", "NewRocker-Regular.ttf"),
    BUNGEE("Bungee", "Bungee-Regular.ttf"),
    MARKER("Permanent Marker", "PermanentMarker-Regular.ttf"),
    RIGHTEOUS("Righteous", "Righteous-Regular.ttf"),
    AUDIOWIDE("Audiowide", "Audiowide-Regular.ttf"),
    ORBITRON("Orbitron", "Orbitron-Variable.ttf", 800),
    MONOTON("Monoton", "Monoton-Regular.ttf"),
    BANGERS("Bangers", "Bangers-Regular.ttf"),
    CAVEAT("Caveat", "Caveat-Variable.ttf", 700),
    SPECIAL_ELITE("Special Elite", "SpecialElite-Regular.ttf"),
}

/** Picks lettering from a genre ("Metalcore", "Synthwave", "Lo-Fi Hip Hop"…). */
object GenreFonts {
    private var assets: AssetManager? = null
    private val faces = HashMap<Letterface, Typeface>()

    fun init(a: AssetManager) { assets = a }

    // first match wins, so the narrower styles come before the broad ones
    private val rules: List<Pair<List<String>, Letterface>> = listOf(
        listOf("black metal", "death metal", "doom", "gothic", "folk metal", "viking", "symphonic") to Letterface.PIRATA,
        listOf("metalcore", "deathcore", "hardcore", "djent", "post-hardcore", "nu metal", "nu-metal", "mathcore") to Letterface.NEW_ROCKER,
        listOf("metal", "thrash", "grind") to Letterface.METAL_MANIA,
        listOf("synthwave", "retrowave", "outrun", "darksynth", "vaporwave", "synthpop", "synth-pop") to Letterface.MONOTON,
        listOf("techno", "trance", "eurobeat", "edm", "house", "drum and bass", "dnb", "dubstep", "electro", "phonk", "hardstyle", "game", "soundtrack") to Letterface.ORBITRON,
        listOf("lo-fi", "lofi", "chillhop", "jazz", "boom bap") to Letterface.SPECIAL_ELITE,
        listOf("hip hop", "hip-hop", "hiphop", "rap", "trap", "grime") to Letterface.BANGERS,
        listOf("downtempo", "ambient", "chill", "trip hop", "trip-hop", "acoustic", "folk", "indie") to Letterface.CAVEAT,
        listOf("electronic", "electronica", "idm", "dance", "industrial") to Letterface.AUDIOWIDE,
        listOf("progressive", "prog", "psychedelic", "classic rock", "space rock", "blues", "funk", "soul", "disco") to Letterface.RIGHTEOUS,
        listOf("punk", "grunge", "garage", "emo", "ska") to Letterface.MARKER,
        listOf("rock", "alternative", "pop") to Letterface.BUNGEE,
    )

    fun forGenre(genre: String?): Letterface? {
        val g = genre?.lowercase() ?: return null
        return rules.firstOrNull { (words, _) -> words.any { g.contains(it) } }?.second
    }

    @Synchronized fun typeface(f: Letterface): Typeface {
        faces[f]?.let { return it }
        val a = assets ?: return Fonts.cond(800)
        val tf = runCatching {
            val b = Typeface.Builder(a, "fonts/${f.file}")
            if (f.weight > 0) b.setFontVariationSettings("'wght' ${f.weight}")
            b.build()
        }.getOrNull() ?: Fonts.cond(800)
        faces[f] = tf
        return tf
    }
}

/** How a band's name is lettered: their logo if there is one, and the font for when there isn't (or for small spots). */
class ArtistLettering(val logo: Bitmap?, val logoSource: String?, val face: Letterface, val faceWhy: String, val genre: String?) {
    val typeface: Typeface get() = GenreFonts.typeface(face)
}

object Lettering {
    private val cache = LruCache<String, ArtistLettering>(80)
    @Volatile private var appCtx: Context? = null

    fun init(ctx: Context) { appCtx = ctx.applicationContext }

    /** As [load], with the context given to [init] (for code that has none to hand). Null before [init]. */
    fun load(name: String): ArtistLettering? = appCtx?.let { load(it, name) }

    fun cached(name: String): ArtistLettering? = cache.get("$name@${Finds.changes.value}@${HuntSettings.changes.value}")

    /** Blocking (reads the logo file): call off the main thread. */
    fun load(ctx: Context, name: String): ArtistLettering {
        val key = "$name@${Finds.changes.value}@${HuntSettings.changes.value}"
        cache.get(key)?.let { return it }
        val app = ctx.applicationContext
        appCtx = app
        val from = inputs(app, name)
        val own = from.own; val found = from.found; val genre = from.genre; val chosen = from.chosen
        val decoded = (own?.path ?: found?.file)?.let { decodeLogo(it) }
        // only a wordmark can stand in for the name: a near-square symbol (a monogram, an emblem) would leave the
        // spine and label without the band's name, so those get lettered instead
        val logo = decoded?.takeIf { isWordmark(it.width, it.height) }
        val logoSource = when { logo == null -> null; own != null -> "folder: ${own.name}"; else -> "online: ${found?.source}" }
        // the font: chosen by hand, else from the genre tag, else TheAudioDB's genre, else the default
        val byGenre = GenreFonts.forGenre(genre)
        val fallback = from.fallback
        val (face, why) = when {
            chosen != null -> chosen to "chosen"
            byGenre != null -> byGenre to "genre: $genre"
            else -> fallback to "default"
        }.let { (f, w) -> f to (if (decoded != null && logo == null) "$w; their logo is a symbol, not the name" else w) }
        return ArtistLettering(logo, logoSource, face, why, genre).also { cache.put(key, it) }
    }

    /** What a band's lettering is made from. */
    private class Inputs(val own: File?, val found: Find?, val genre: String?, val chosen: Letterface?, val fallback: Letterface)

    private fun inputs(app: Context, name: String): Inputs {
        Finds.init(app)
        val k = artistKey(name)
        val ar: Artist? = LibraryStore.get(app).library.value.artists.firstOrNull { artistKey(it.name) == k }
        // the logo: the user's own file, then one found online
        val own = ar?.let { Hunter.localLogo(it) }
        val found = if (own == null) Finds.find(Kind.LOGO, k) else null
        val genre = ar?.albums?.firstNotNullOfOrNull { it.genre } ?: Finds.get(Kind.PHOTO, k)?.genre
        fun face(n: String?) = n?.let { runCatching { Letterface.valueOf(it) }.getOrNull() }
        return Inputs(own, found, genre, face(HuntSettings.font(app, k)), face(HuntSettings.defaultFont(app)) ?: Letterface.BARLOW)
    }

    /** A stamp of what [load] would make for [name]: for saved pictures with the lettering on them. Blocking. */
    fun stamp(name: String): String = appCtx?.let { app ->
        with(inputs(app, name)) {
            val logo = (own?.path ?: found?.file)?.takeUnless { Finds.isIgnored(it) }?.let { AlbumArt.stamp(File(it)) }
            "$logo|$genre|$chosen|$fallback"
        }
    }.orEmpty()

    /** True for a logo that spells out the name (wide), false for a symbol (roughly square or tall). */
    fun isWordmark(w: Int, h: Int) = h > 0 && w >= h * 1.8f

    /** A logo, decoded and trimmed to its ink (logos usually come with lots of empty margin). */
    private fun decodeLogo(path: String): Bitmap? = runCatching {
        if (!File(path).exists() || Finds.isIgnored(path)) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        o.inSampleSize = app.cassettemate.library.AlbumArt.sampleSize(o.outWidth, o.outHeight, 900)
        o.inJustDecodeBounds = false
        val b = BitmapFactory.decodeFile(path, o) ?: return null
        trim(b)
    }.getOrNull()

    internal fun trim(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var btm = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 24) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > btm) btm = y
        }
        if (r < l || btm < t) return b
        if (l == 0 && t == 0 && r == w - 1 && btm == h - 1) return b
        return Bitmap.createBitmap(b, l, t, r - l + 1, btm - t + 1)
    }
}
