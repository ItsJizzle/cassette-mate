package app.cassettemate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.Fonts
import app.cassettemate.cassette.GenreFonts
import app.cassettemate.cassette.InsertLayout
import app.cassettemate.cassette.InsertMaker
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.Lettering
import app.cassettemate.cassette.Letterface
import app.cassettemate.library.Album
import app.cassettemate.library.Track
import app.cassettemate.ui.ownLabelText
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The made-up cassette fronts, every layout side by side for each album, for checking by eye. Local only: the
 * covers and logos come from a folder given with -Dinserts (never in the repo).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class InsertShots {
    private val src = System.getProperty("inserts")?.let(::File)
    private val out = System.getProperty("renders")?.let(::File)?.apply { mkdirs() }

    private class Case(val file: String, val artist: String, val album: String, val year: Int, val logo: String?, val face: Letterface?)

    @Test
    fun inserts() {
        assumeTrue(src?.isDirectory == true && out != null)
        Fonts.init(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        val cases = listOf(
            Case("mecha.jpg", "MICROMECHA", "Mecha Jungle", 2025, "logo-MICROMECHA.png", null),
            Case("anemoia.jpg", "Northlane", "Anemoia", 2026, "logo-Northlane.png", null),
            Case("foxlake.jpg", "Fox Lake", "Silence & Violence", 2020, null, Letterface.METAL_MANIA),
            Case("bodies.jpg", "Thornhill", "Bodies", 2025, null, GenreFonts.forGenre("metalcore")),
            Case("sins.jpg", "slowerpace 音楽", "7 Deadly Sins", 2022, "logo-Slowerpace.png", null),
            Case("hurakan.png", "Hurakan", "Eternal Scars", 2026, null, Letterface.METAL_MANIA),
        )
        val picks = mutableListOf<Triple<String, InsertMaker.Pick, Bitmap>>()
        for (k in cases) {
            val art = BitmapFactory.decodeFile(File(src, k.file).path) ?: continue
            val logo = k.logo?.let { BitmapFactory.decodeFile(File(src, it).path) }?.let { Lettering.trim(it) }
            val a = Album("k", k.album, k.artist, k.year, "/x", listOf(Track(1, "/x/1.flac", "One", null, null, null, 1, 1, 200_000L, "audio/flac")))
            val pal = CassetteLook.from(art, ownLabelText(a, 0), LabelLayout.ART_SMART).pal
            val band = InsertMaker.Band(k.artist, k.album, k.year, logo, k.face?.let { GenreFonts.typeface(it) })
            val pick = (System.getProperty("layouts") ?: "").split(',').mapNotNull { n -> InsertLayout.entries.firstOrNull { it.name.equals(n.trim(), true) } }
            val shots = (pick.ifEmpty { InsertLayout.entries }).map { it to InsertMaker.make(art, band, pal, it) }
            sheet(k.file.substringBefore('.'), shots)
            val pk = InsertMaker.pick(art, a.key + a.title)
            picks += Triple("${k.artist} – ${k.album}", pk, InsertMaker.make(art, band, pal, pk.layout))
            println("PICK ${k.artist} – ${k.album}: ${pk.layout.title} (${pk.why})")
        }
        // what the app would choose for each album by itself
        val k = .5f; val gap = 28; val top = 64
        val w = (InsertMaker.W * k).toInt(); val h = (InsertMaker.H * k).toInt()
        val cols = 3; val rows = (picks.size + cols - 1) / cols
        val b = Bitmap.createBitmap(gap + cols * (w + gap), rows * (top + h + 20) + gap, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(0xFF1B1B1F.toInt())
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 26f; typeface = Fonts.cond(700) }
        val t2 = Paint(t).apply { color = 0xFFF2B84B.toInt(); textSize = 24f }
        picks.forEachIndexed { i, (name, pk, bmp) ->
            val x = gap + (i % cols) * (w + gap).toFloat(); val y0 = (i / cols) * (top + h + 20).toFloat()
            c.drawText(name.take(30), x, y0 + 30f, t)
            c.drawText(pk.layout.title.uppercase(), x, y0 + 58f, t2)
            c.drawBitmap(bmp, null, RectF(x, y0 + top + 6, x + w, y0 + top + 6 + h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        File(out, "insert-picks.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The layouts in a row, numbered, on a dark background, small enough to read on a phone. */
    private fun sheet(name: String, shots: List<Pair<InsertLayout, Bitmap>>) {
        val k = .5f; val gap = 28; val top = 64
        val w = (InsertMaker.W * k).toInt(); val h = (InsertMaker.H * k).toInt()
        val cols = minOf(3, shots.size); val rows = (shots.size + cols - 1) / cols
        val b = Bitmap.createBitmap(gap + cols * (w + gap), rows * (top + h) + gap, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(0xFF1B1B1F.toInt())
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 30f; typeface = Fonts.cond(700) }
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        shots.forEachIndexed { i, (layout, bmp) ->
            val x = gap + (i % cols) * (w + gap).toFloat(); val y0 = (i / cols) * (top + h).toFloat()
            c.drawText("${layout.ordinal + 1}  ${layout.title.uppercase()}", x, y0 + 44f, t)
            c.drawBitmap(bmp, null, RectF(x, y0 + top, x + w, y0 + top + h), p)
        }
        File(out, "insert-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The picker over a bigger pile of covers (the mock-up covers, lettered by the genre in their file names). */
    @Test
    fun morePicks() {
        val dir = System.getProperty("covers")?.let(::File)
        assumeTrue(dir?.isDirectory == true && out != null && src != null)
        Fonts.init(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        val re = Regex("""^(.+?) - (.+?) \((\d{4})\) \[(\w+)\]\.jpg$""")
        val files = dir!!.listFiles()!!.sortedBy { it.name }.mapNotNull { f -> re.find(f.name)?.let { f to it.groupValues } }
        val counts = HashMap<InsertLayout, Int>()
        val shots = files.mapNotNull { (f, g) ->
            val art = BitmapFactory.decodeFile(f.path) ?: return@mapNotNull null
            val a = Album("k", g[2], g[1], g[3].toInt(), "/x", listOf(Track(1, "/x/1.flac", "One", null, null, null, 1, 1, 200_000L, "audio/flac")))
            val pal = CassetteLook.from(art, ownLabelText(a, 0), LabelLayout.ART_SMART).pal
            val face = GenreFonts.forGenre(g[4])
            val band = InsertMaker.Band(g[1], g[2], g[3].toInt(), null, face?.let { GenreFonts.typeface(it) })
            val pk = InsertMaker.pick(art, a.key + a.title)
            counts[pk.layout] = (counts[pk.layout] ?: 0) + 1
            Triple("${g[1]} – ${g[2]}", pk, InsertMaker.make(art, band, pal, pk.layout))
        }
        println("PICKS " + counts.entries.sortedBy { it.key.ordinal }.joinToString { "${it.key.title} ${it.value}" })
        val k = .3f; val gap = 16; val top = 50
        val w = (InsertMaker.W * k).toInt(); val h = (InsertMaker.H * k).toInt()
        val cols = 6; val rows = (shots.size + cols - 1) / cols
        val b = Bitmap.createBitmap(gap + cols * (w + gap), rows * (top + h + 10) + gap, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(0xFF1B1B1F.toInt())
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 17f; typeface = Fonts.cond(600) }
        val t2 = Paint(t).apply { color = 0xFFF2B84B.toInt(); textSize = 19f; typeface = Fonts.cond(700) }
        shots.forEachIndexed { i, (name, pk, bmp) ->
            val x = gap + (i % cols) * (w + gap).toFloat(); val y0 = (i / cols) * (top + h + 10).toFloat()
            c.drawText(name.take(28), x, y0 + 22f, t)
            c.drawText(pk.layout.title.uppercase(), x, y0 + 44f, t2)
            c.drawBitmap(bmp, null, RectF(x, y0 + top, x + w, y0 + top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        File(out, "insert-picks-more.png").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    }
}
