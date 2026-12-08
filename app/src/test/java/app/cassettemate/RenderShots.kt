package app.cassettemate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.DeckRenderer
import app.cassettemate.cassette.Finish
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.LabelText
import app.cassettemate.cassette.Tape
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws cassettes to PNGs for checking by eye against the mock-up. Local only (see app/build.gradle.kts). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RenderShots {
    private val covers = System.getProperty("covers")?.let(::File)
    private val out = System.getProperty("renders")?.let(::File)?.apply { mkdirs() }
    private val sheet = mutableListOf<Bitmap>()

    /** Landscape shots, half size, two across, for looking at many at once. */
    private fun writeSheet(name: String = "sheet") {
        val w = 640; val h = 360
        val b = Bitmap.createBitmap(w * 2, h * ((sheet.size + 1) / 2), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        sheet.forEachIndexed { i, s -> c.drawBitmap(s, null, android.graphics.Rect((i % 2) * w, (i / 2) * h, (i % 2 + 1) * w, (i / 2 + 1) * h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shot(name: String, art: Bitmap?, text: LabelText, layout: LabelLayout, pos: Float = .3f, wPx: Int = 1334, hPx: Int = 750, headDrop: Float = 0f, lid: app.cassettemate.cassette.LidKind? = null, lidDeg: Float = 0f) {
        val upright = hPx > wPx
        val fw = if (upright) hPx else wPx; val fh = if (upright) wPx else hPx
        val s = Tape.fitScale(fw.toFloat(), fh.toFloat())
        val look = CassetteLook.from(art, text, layout)
        val r = CassetteRenderer(look, s, upright)
        val d = DeckRenderer(fw / s, fh / s, s)
        val b = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.translate(wPx / 2f, hPx / 2f); if (upright) c.rotate(90f); c.scale(s, s); c.translate(-Tape.W / 2, -Tape.H / 2)
        val at = (pos * 240_000).toLong()
        d.drawBody(c); d.drawShadow(c); r.drawBackLayer(c)
        d.drawUnder(c, r.opaque, 1f, headDrop)
        r.draw(c, at, 240_000, 0, withBack = false)
        val (left, right) = Tape.reelAngles(at, 240_000)
        d.drawOver(c, 1f, left, right)
        if (lid != null) app.cassettemate.cassette.LidRenderer(lid, fw / s, fh / s, s,
            androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().assets).draw(c, lidDeg, 2600f * (minOf(wPx, hPx) / 750f) / s)
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (wPx > hPx) sheet += b
        println("$name: ${look.shell.why}")
    }

    /** The same cassettes at the same moment in the classic finish (1) and the realism finish (2). */
    @Test fun finishes() {
        assumeTrue(covers?.isDirectory == true && out != null)
        val files = covers!!.listFiles { f -> f.name.endsWith(".jpg") && !f.name.contains("cassette") }!!.sortedBy { it.name }
        val re = Regex("""(.+?) - (.+?) \((\d{4})\)""")
        val picks = listOf(0 to LabelLayout.ART_SMART, 3 to LabelLayout.ALBUM, 5 to LabelLayout.CLASSIC, 7 to LabelLayout.MIXTAPE, 8 to LabelLayout.KRAFT, 11 to LabelLayout.STRIPES)
        try {
            for (level in 1..2) {
                Finish.level = level
                for ((i, layout) in picks) {
                    val f = files[i]; val m = re.find(f.nameWithoutExtension) ?: continue
                    val (artist, album, year) = m.destructured
                    val t = LabelText("Track ${i + 3} of the album, a fairly long title", artist, album, year, 'A', i + 3, 12, "Namida")
                    shot("finish-$i-${layout.name.lowercase()}-v$level", BitmapFactory.decodeFile(f.absolutePath), t, layout, pos = .35f)
                }
            }
        } finally { Finish.level = Finish.DEFAULT }
    }

    /** The deck's states, full size: empty as a tape comes in, then paused and playing, in solid and clear shells. */
    @Test fun deckStates() {
        assumeTrue(covers?.isDirectory == true && out != null)
        val dir = File(out, "states").apply { mkdirs() }
        val art = BitmapFactory.decodeFile(File(covers, "Northlane - Alien (2019) [metal].jpg").absolutePath)
        val solid = CassetteLook.from(art, LabelText("Details Matter", "Northlane", "Alien", "2019", 'A', 8, 11, "Cassette Mate"), LabelLayout.ART_SMART)
        val clear = CassetteLook(app.cassettemate.cassette.ShellPick(app.cassettemate.cassette.ShellStyle.CLEAR, solid.shell.shell, solid.shell.shell2, "test"),
            solid.pal, art, solid.smartY, LabelLayout.CLASSIC, solid.text)
        val s = Tape.fitScale(1334f, 750f)
        val deck = DeckRenderer(1334 / s, 750 / s, s)
        fun picture(name: String, look: CassetteLook?, lamp: Float, pos: Long = 84_000) {
            val b = Bitmap.createBitmap(1334, 750, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.translate(667f, 375f); c.scale(s, s); c.translate(-Tape.W / 2, -Tape.H / 2)
            if (look == null) deck.drawEmpty(c, lamp, 3f) else {
                val r = CassetteRenderer(look, s)
                deck.drawBody(c); deck.drawShadow(c); r.drawBackLayer(c)
                deck.drawUnder(c, r.opaque, lamp, if (lamp > 0f) 0f else 1.2f)
                r.draw(c, pos, 240_000, 0, withBack = false)
                val (left, right) = Tape.reelAngles(pos, 240_000)
                deck.drawOver(c, lamp, left, right)
            }
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        picture("empty-lit", null, 1f); picture("empty-dark", null, 0f)
        picture("solid-paused", solid, 0f); picture("solid-playing", solid, 1f)
        picture("clear-paused", clear, 0f); picture("clear-playing", clear, 1f)
        picture("solid-start", solid, 1f, 6_000); picture("solid-end", solid, 1f, 234_000)
    }

    /** Every pickable app icon from its real resources, as a launcher's rounded square shows it, on one sheet. */
    @Test fun appIcons() {
        assumeTrue(out != null)
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val icons = app.cassettemate.ui.APP_ICONS
        val n = 192; val gap = 16; val cols = 6
        val sheet = Bitmap.createBitmap(cols * (n + gap) + gap, ((icons.size + cols - 1) / cols) * (n + gap) + gap, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(0xFF222222.toInt())
        icons.forEachIndexed { i, a ->
            val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val ic = Canvas(b)
            ic.clipPath(android.graphics.Path().apply { addRoundRect(android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()), n * .23f, n * .23f, android.graphics.Path.Direction.CW) })
            ic.drawColor(a.bg.toInt())
            // the adaptive icon's 108 drawn at 1.5 times, so its middle 72 fills the square
            ctx.getDrawable(a.fg)!!.apply { setBounds(-n / 4, -n / 4, n + n / 4, n + n / 4) }.draw(ic)
            c.drawBitmap(b, (gap + (i % cols) * (n + gap)).toFloat(), (gap + (i / cols) * (n + gap)).toFloat(), null)
        }
        File(out, "app-icons.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun renders() {
        assumeTrue(covers?.isDirectory == true && out != null)
        val files = covers!!.listFiles { f -> f.name.endsWith(".jpg") && !f.name.contains("cassette") }!!.sortedBy { it.name }
        val re = Regex("""(.+?) - (.+?) \((\d{4})\)""")
        files.take(12).forEachIndexed { i, f ->
            val m = re.find(f.nameWithoutExtension) ?: return@forEachIndexed
            val (artist, album, year) = m.destructured
            val art = BitmapFactory.decodeFile(f.absolutePath)
            val layout = LabelLayout.entries[i % LabelLayout.entries.size]
            val t = LabelText("Track ${i + 3} of the album, a fairly long title", artist, album, year, 'A', i + 3, 12, "Namida")
            shot("%02d-%s-%s".format(i, layout.name.lowercase(), album.take(20).replace(Regex("\\W+"), "_")), art, t, layout, pos = i / 12f)
        }
        val art = BitmapFactory.decodeFile(files.first().absolutePath)
        shot("upright", art, LabelText("Upright view", "Children of Bodom", "Are You Dead Yet?", "2005", 'A', 1, 10, "Namida"), LabelLayout.ART_SMART, wPx = 720, hPx = 1280)
        shot("no-art", null, LabelText("Nothing playing", "Cassette Mate", "Start a track in your player"), LabelLayout.ALBUM)
        writeSheet()
        for ((k, drop) in listOf(7f, 3.5f, 0f).withIndex())
            shot("head-$k", art, LabelText("Head rising", "Children of Bodom", "Are You Dead Yet?", "2005"), LabelLayout.CLASSIC, headDrop = drop)
        // every lid, shut and part open, then one nearly away and one upright
        sheet.clear()
        val lidArt = BitmapFactory.decodeFile(files[3].absolutePath)
        for (k in app.cassettemate.cassette.LidKind.entries) for (deg in listOf(0f, -55f))
            shot("lid-${k.name.lowercase()}-${-deg.toInt()}", lidArt, LabelText("Under the lid", "Northlane", "Alien", "2019"), LabelLayout.CLASSIC, lid = k, lidDeg = deg)
        shot("lid-splash-95", lidArt, LabelText("Under the lid", "Northlane", "Alien", "2019"), LabelLayout.CLASSIC, lid = app.cassettemate.cassette.LidKind.SPLASH, lidDeg = -95f)
        shot("lid-splash-upright", lidArt, LabelText("Under the lid", "Northlane", "Alien", "2019"), LabelLayout.CLASSIC, wPx = 750, hPx = 1334, lid = app.cassettemate.cassette.LidKind.SPLASH)
        writeSheet("lids")
        // every cover's shell pick, to compare with the mock-up's
        File(out, "picks.txt").printWriter().use { w ->
            covers.listFiles { f -> f.name.endsWith(".jpg") && !f.name.contains("cassette") }!!.sortedBy { it.name }.forEach { f ->
                val px = IntArray(64 * 64)
                CassetteLook.sample(BitmapFactory.decodeFile(f.absolutePath)).getPixels(px, 0, 64, 0, 0, 64, 64)
                val a = app.cassettemate.cassette.analyse(px)
                val p = app.cassettemate.cassette.autoShell(a)
                w.println("${f.nameWithoutExtension.substringBefore(" [")}\t${p.style}\t${"%.2f".format(a.score)}\t${p.why}")
            }
        }
    }
}
