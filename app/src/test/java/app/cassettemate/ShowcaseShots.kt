package app.cassettemate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.cassettemate.cassette.CaseGeom
import app.cassettemate.cassette.CaseRenderer
import app.cassettemate.cassette.CaseState
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.DeckRenderer
import app.cassettemate.cassette.EjectFlight
import app.cassettemate.cassette.Fonts
import app.cassettemate.cassette.GenreFonts
import app.cassettemate.cassette.Hsl
import app.cassettemate.cassette.InsertLayout
import app.cassettemate.cassette.InsertMaker
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.Letterface
import app.cassettemate.cassette.Lettering
import app.cassettemate.cassette.LidKind
import app.cassettemate.cassette.LidRenderer
import app.cassettemate.cassette.Pose
import app.cassettemate.cassette.ShellPick
import app.cassettemate.cassette.Tape
import app.cassettemate.hunt.Finds
import app.cassettemate.library.Album
import app.cassettemate.library.Library
import app.cassettemate.library.LibraryStore
import app.cassettemate.library.Track
import app.cassettemate.ui.CaseScreen
import app.cassettemate.ui.LidMenu
import app.cassettemate.ui.LibTab
import app.cassettemate.ui.LibraryScreen
import app.cassettemate.ui.Organiser
import app.cassettemate.ui.lettered
import app.cassettemate.ui.ownLabelText
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The pictures on the project page (docs/showcase). Every screen is drawn by the app's own code, with bands, albums
 * and covers invented here, so no real artwork goes public. To make them again:
 * `./gradlew testDebugUnitTest -Prenders --tests '*ShowcaseShots*'`, then copy app/build/renders/showcase/ across.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w667dp-h375dp-land-xhdpi")
class ShowcaseShots {
    @get:Rule(order = 0) val host = object : ExternalResource() {
        override fun before() {
            val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
            val cn = ComponentName(ctx.packageName, ComponentActivity::class.java.name)
            Shadows.shadowOf(ctx.packageManager).apply {
                addOrUpdateActivity(ActivityInfo().apply { name = cn.className; packageName = cn.packageName })
                addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            }
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private val out = System.getProperty("renders")?.let { File(it, "showcase") }
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    // ------------------------------------------------------------------------------------------------ made-up music

    private class Made(val artist: String, val title: String, val year: Int, val genre: String, val art: Int, val inks: IntArray)

    private fun inks(vararg hex: Long) = IntArray(hex.size) { (0xFF000000 or hex[it]).toInt() }

    private val made = listOf(
        Made("The Copper Satellites", "Long Way Down the Dial", 1979, "progressive rock", 0, inks(0x2B1B3D, 0xF2B33D, 0xE5702A, 0xC23B2A)),
        Made("The Copper Satellites", "Orbit Season", 1981, "progressive rock", 1, inks(0x12343B, 0xF1E6CF, 0xE5702A, 0x2E7F7A)),
        Made("The Copper Satellites", "Signal to Noise", 1983, "progressive rock", 4, inks(0x1A1512, 0xF2B33D, 0xF1E6CF, 0xE5702A)),
        Made("Velvet Antenna", "Night Frequencies", 1982, "synthpop", 2, inks(0x14123A, 0xFF4F8B, 0x37D6E0, 0xFFC24B)),
        Made("Velvet Antenna", "Colour Bars", 1984, "synthpop", 5, inks(0xEDE3CC, 0xC23B2A, 0x1F4E8C, 0xF2B33D)),
        Made("Midnight Ferrite", "Iron Oxide", 1980, "heavy metal", 3, inks(0x0E0E12, 0x8E1B14, 0x55565E, 0xD9D4C7)),
        Made("Paper Meadows", "Porch Light", 1978, "indie folk", 3, inks(0xF4D58D, 0x708D81, 0x3C5A48, 0xBF4E30)),
        Made("Parallel Sundays", "Slow Motion Summer", 1983, "synthwave", 0, inks(0x1B1040, 0xFFD166, 0xEF476F, 0x8338EC)),
        Made("Chrome Dioxide", "High Bias", 1985, "electronic", 5, inks(0x111417, 0x9FD356, 0xE8E8E8, 0x3C91E6)),
        Made("Chrome Dioxide", "Azimuth", 1986, "electronic", 1, inks(0xE9EDF0, 0x16191D, 0x3C91E6, 0xC23B2A)),
        Made("Doctor Wowflutter", "Four Point Seven Six", 1977, "funk", 6, inks(0xF1E6CF, 0x6B3E26, 0xE5702A, 0xF2B33D)),
        Made("The Rewind Kids", "Pencil & Spool", 1981, "punk", 6, inks(0xF2D43D, 0x141414, 0xE63946, 0x141414)),
        Made("Harbour Lights Revival", "Coastal AM", 1979, "classic rock", 4, inks(0x0F4C5C, 0xF1E6CF, 0x9AD1D4, 0xE5702A)),
        Made("The Rewind Kids", "Side Two", 1982, "punk", 2, inks(0x101010, 0xE63946, 0xF1FAEE, 0xE63946)),
    ) + WallArt.all.map { Made(it.artist, it.title, it.year, it.genre, it.kind, it.inks) }

    private val songs = listOf(
        "Test Pattern", "Leader Tape", "Amber Lamps", "Last Bus Home", "Twin Reels", "Static on the Line", "Half Speed",
        "Counter at Zero", "The Long Fade", "Head Cleaner", "Midnight Dub", "Auto Reverse",
    )

    /** An album cover in the manner of the time: sunsets, rings, grids, ridges, waves, blocks and racing stripes. */
    private fun cover(kind: Int, k: IntArray): Bitmap {
        val b = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(colour: Int) = p.apply { shader = null; style = Paint.Style.FILL; color = colour }
        fun line(colour: Int, w: Float) = p.apply { shader = null; style = Paint.Style.STROKE; color = colour; strokeWidth = w }
        c.drawColor(k[0])
        when (kind) {
            0 -> {   // a striped sun going down
                c.drawCircle(500f, 520f, 330f, fill(k[1]))
                c.save(); c.clipPath(Path().apply { addCircle(500f, 520f, 330f, Path.Direction.CW) })
                c.drawRect(0f, 480f, 1000f, 1000f, fill(k[2])); c.drawRect(0f, 640f, 1000f, 1000f, fill(k[3]))
                var y = 500f; var gap = 8f
                while (y < 860f) { c.drawRect(0f, y, 1000f, y + gap, fill(k[0])); y += 58f; gap += 6f }
                c.restore()
                for (i in 0..2) c.drawRect(0f, 880f + i * 34, 1000f, 898f + i * 34, fill(k[1 + i]))
            }
            1 -> {   // rings, off centre
                for (i in 8 downTo 1) c.drawCircle(640f, 400f, i * 92f, fill(k[1 + i % 3]))
                c.drawCircle(640f, 400f, 44f, fill(k[0]))
            }
            2 -> {   // the grid running to the horizon
                c.drawCircle(500f, 430f, 230f, fill(k[3]))
                c.drawRect(0f, 600f, 1000f, 1000f, fill(k[0]))
                var y = 600f; var step = 14f
                while (y < 1000f) { c.drawLine(0f, y, 1000f, y, line(k[2], 5f)); y += step; step *= 1.35f }
                for (i in -9..9) c.drawLine(500f + i * 28f, 600f, 500f + i * 190f, 1000f, line(k[2], 5f))
                c.drawLine(0f, 600f, 1000f, 600f, line(k[1], 12f))
            }
            3 -> {   // ridges, one behind another
                c.drawCircle(300f, 260f, 120f, fill(k[3]))
                for ((i, top) in listOf(430f, 580f, 730f).withIndex()) {
                    val path = Path().apply {
                        moveTo(0f, 1000f); lineTo(0f, top + 90)
                        var x = 0f; var up = true
                        while (x < 1000f) { x += 170f + i * 40; lineTo(x, if (up) top - 80 + i * 20 else top + 100); up = !up }
                        lineTo(1000f, 1000f); close()
                    }
                    c.drawPath(path, fill(k[1 + i % 2]))
                }
            }
            4 -> {   // traces on a scope
                for (n in 0..12) {
                    val path = Path()
                    for (x in 0..1000 step 8) {
                        val swell = sin(x / 1000f * PI).toFloat()
                        val y = 130f + n * 62 + sin(x / 61f + n * .7f) * 46 * swell * swell
                        if (x == 0) path.moveTo(0f, y) else path.lineTo(x.toFloat(), y)
                    }
                    c.drawPath(path, line(k[1 + n % 3], 11f))
                }
            }
            5 -> {   // blocks
                c.drawRect(70f, 70f, 560f, 560f, fill(k[1])); c.drawCircle(700f, 300f, 220f, fill(k[2]))
                c.drawRect(70f, 600f, 930f, 760f, fill(k[3]))
                val tri = Path().apply { moveTo(560f, 930f); lineTo(745f, 600f); lineTo(930f, 930f); close() }
                c.drawPath(tri, fill(k[1]))
                for (i in 0..5) c.drawRect(70f + i * 80, 800f, 110f + i * 80, 930f, fill(k[2]))
            }
            else -> {   // racing stripes round a bend
                for (i in 0..3) {
                    val r = 640f - i * 112f
                    c.drawArc(RectF(120f - r, 1000f - r, 120f + r, 1000f + r), 270f, 90f, false, line(k[1 + i % 3], 76f))
                    c.drawLine(0f, 1000f - r, 122f, 1000f - r, line(k[1 + i % 3], 76f))
                }
            }
        }
        return b
    }

    internal lateinit var library: Library
    internal val covers = HashMap<String, Bitmap>()

    internal fun build() {
        Fonts.init(ctx.assets)
        Finds.init(ctx)
        Lettering.init(ctx)
        val root = File(ctx.cacheDir, "music")
        var id = 0L
        val albums = made.map { m ->
            val folder = File(root, "${m.artist}/${m.title}").apply { mkdirs() }
            val art = if (m.art >= 7) WallArt.cover(m.art, m.inks) else cover(m.art, m.inks)
            covers[m.title] = art
            File(folder, "cover.jpg").outputStream().use { art.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            val n = 8 + m.title.length % 4
            val tracks = (1..n).map { i ->
                id++
                val name = songs[(i - 1 + m.title.length) % songs.size]
                Track(id, "${folder.path}/$i.flac", name, m.artist, m.title, m.artist, 1, i, 150_000L + (id * 17_000) % 140_000, "audio/flac", m.genre)
            }
            Album(folder.path, m.title, m.artist, m.year, folder.path, tracks)
        }.sortedWith(compareBy({ it.artist.removePrefix("The ").lowercase() }, { it.year }))
        library = Library(albums)

        val store = LibraryStore.get(ctx)
        val field = LibraryStore::class.java.getDeclaredField("_library").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(store) as MutableStateFlow<Library>).value = library

        val lists = File(Environment.getExternalStorageDirectory(), "Namida/M3U Playlists").apply { mkdirs() }
        val all = albums.flatMap { it.tracks }
        listOf(
            "Late Night Drive" to 17, "Side B Favourites" to 11, "Workshop Radio" to 23, "Rainy Sunday" to 9,
            "For The Long Bus Ride" to 14, "Kitchen Disco" to 19, "Do Not Record Over" to 12, "Summer '83" to 16,
            "Headphones Only" to 8, "Dad's Old Tapes" to 21,
        ).forEachIndexed { i, (name, count) ->
            File(lists, "$name.m3u").writeText((0 until count).joinToString("\n") { all[(it * 7 + i * 13) % all.size].path })
        }
    }

    private fun album(title: String) = library.albums.first { it.title == title }

    private fun look(a: Album, i: Int) = CassetteLook.from(
        covers.getValue(a.title), ownLabelText(a, i).lettered(Lettering.load(a.artist)), LabelLayout.ART_SMART,
    )

    // ------------------------------------------------------------------------------------------------ the app's screens

    // the screen this test is run on (the R4's 1334 × 750 unless a test asks for another with @Config)
    private val sw get() = ctx.resources.displayMetrics.widthPixels
    private val sh get() = ctx.resources.displayMetrics.heightPixels
    private val s get() = Tape.fitScale(maxOf(sw, sh).toFloat(), minOf(sw, sh).toFloat())

    private fun screen(draw: (Canvas) -> Unit) = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    /** A canvas set to the cassette's millimetres, as the player screen sets it. */
    private fun Canvas.mm(draw: Canvas.() -> Unit) {
        save(); translate(sw / 2f, sh / 2f); scale(s, s); translate(-Tape.W / 2, -Tape.H / 2); draw(); restore()
    }

    private val deck by lazy { DeckRenderer(sw / s, sh / s, s) }

    private fun playing(a: Album, i: Int, at: Float, lid: LidKind? = null, lidDeg: Float = 0f): Bitmap {
        val r = CassetteRenderer(look(a, i), s)
        val dur = a.tracks[i].durationMs
        val pos = (dur * at).toLong()
        return screen { c ->
            c.mm {
                deck.drawBody(this); deck.drawShadow(this); r.drawBackLayer(this)
                deck.drawUnder(this, r.opaque, 1f, 0f)
                r.draw(this, pos, dur, 0L, withBack = false)
                val (left, right) = Tape.reelAngles(pos, dur)
                deck.drawOver(this, 1f, left, right)
                if (lid != null) LidRenderer(lid, sw / s, sh / s, s, ctx.assets).draw(this, lidDeg, 2600f / s)
            }
        }
    }

    private fun ejecting(a: Album, way: Float): Bitmap {
        val r = CassetteRenderer(look(a, 2), s)
        val flight = EjectFlight(s, sh.toFloat())
        return screen { c ->
            c.mm { deck.drawEmpty(this, .75f, 3f) }
            c.save(); c.translate(sw / 2f, sh / 2f)
            flight.draw(c, r, way, 60_000L, a.tracks[2].durationMs, 0L)
            c.restore()
        }
    }

    private fun case(a: Album, state: (CaseGeom, CaseRenderer) -> CaseState): Bitmap {
        val g = CaseGeom.of(sw.toFloat(), sh.toFloat())
        val art = covers.getValue(a.title)
        val lk = look(a, 0)
        val lettering = Lettering.load(a.artist)
        val front = InsertMaker.make(art, InsertMaker.Band(a.artist, a.title, a.year, null, lettering?.typeface), lk.pal, InsertLayout.entries[1])
        val cr = CaseRenderer(
            a, art, lk.pal, Triple(0xFF1E1D1A.toInt(), 0xFFC89B4A.toInt(), 0xFFEEEEEE.toInt()), g, 2,
            CassetteRenderer(lk, s), front, lettering,
        )
        return screen { c -> c.drawColor(0xFF15151A.toInt()); cr.draw(c, state(g, cr), 1f) }
    }

    private fun settle() {
        repeat(25) {
            rule.waitForIdle()
            Thread.sleep(80)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        rule.waitForIdle()
    }

    private fun grab(): Bitmap {
        lateinit var b: Bitmap
        rule.runOnUiThread {
            val v = rule.activity.window.decorView
            b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
        }
        return b
    }

    private class Racks(val albums: Bitmap, val drawer: Bitmap, val artists: Bitmap, val mixtapes: Bitmap, val tapes: Bitmap, val case: Bitmap, val lidMenu: Bitmap?)

    /** What the lids menu is drawn from: the deck under it, a picture of each lid (none first) on the player, and the one on. */
    private class MenuOf(val under: Bitmap, val lids: List<Bitmap>, val on: Int)

    private fun racks(picked: Album, menu: MenuOf? = null): Racks {
        val prefs = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)
        fun set(tab: LibTab, org: Organiser) = prefs.edit().putInt("libTab", tab.ordinal).putInt("org", org.ordinal).commit()
        var shot by mutableIntStateOf(0)
        set(LibTab.ALBUMS, Organiser.WOOD)
        // the test renderer keeps a list's first clip, 60 pixels short; a change of width makes it measure it again
        var short by mutableIntStateOf(0)
        rule.setContent {
            Box(Modifier.fillMaxSize().padding(end = short.dp)) {
                key(shot) {
                    if (shot == LIDS && menu != null) {
                        // the real lids menu, over the deck it came up on
                        Image(menu.under.asImageBitmap(), null, Modifier.fillMaxSize())
                        LidMenu(
                            listOf("No lid") + LidKind.entries.map { it.title },
                            menu.lids.map { Bitmap.createScaledBitmap(it, 520, 520 * sh / sw, true) },
                            menu.on, sw.toFloat() / sh, false, {}, {},
                        )
                    } else if (shot < CASE) LibraryScreen(library, LibraryStore.Status.READY, null, null, {}, {}, { _, _ -> }, {}, {})
                    else CaseScreen(picked, null, -1, {}, {}, {}, {})
                }
            }
        }
        fun still(): Bitmap {
            rule.runOnUiThread { short = 40 }; settle()
            rule.runOnUiThread { short = 0 }; settle()
            return grab()
        }
        fun next(tab: LibTab, org: Organiser): Bitmap {
            set(tab, org); rule.runOnUiThread { shot++ }; settle(); return still()
        }
        settle()
        val albums = still()
        val artists = next(LibTab.ARTISTS, Organiser.YELLOW)
        next(LibTab.ARTISTS, Organiser.WOOD)
        rule.onNodeWithText("The Copper Satellites").performClick()
        settle()
        val drawer = still()
        val mixtapes = next(LibTab.PLAYLISTS, Organiser.NYLON)
        val tapes = next(LibTab.TAPES, Organiser.ACRYLIC)
        rule.runOnUiThread { shot = CASE }
        settle()
        val case = grab()
        var lidMenu: Bitmap? = null
        if (menu != null) { rule.runOnUiThread { shot = LIDS }; settle(); lidMenu = grab() }
        return Racks(albums, drawer, artists, mixtapes, tapes, case, lidMenu)
    }

    // ------------------------------------------------------------------------------------------------ the panels

    private val ground = 0xFF17120F.toInt()
    private val cream = 0xFFF1E6CF.toInt()
    private val amber = 0xFFF2B33D.toInt()
    private val orange = 0xFFE5702A.toInt()
    private val red = 0xFFC23B2A.toInt()
    private val teal = 0xFF3A9A92.toInt()
    private val muted = 0xFFB4A68C.toInt()
    private val bands = intArrayOf(red, orange, amber, teal)

    private val logoFace by lazy { GenreFonts.typeface(Letterface.MONOTON) }
    private val headFace by lazy { GenreFonts.typeface(Letterface.ORBITRON) }
    private val noteFace by lazy { GenreFonts.typeface(Letterface.SPECIAL_ELITE) }

    private fun type(face: Typeface, size: Float, colour: Int, spacing: Float = 0f, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face; textSize = size; color = colour; letterSpacing = spacing; textAlign = align
        }

    private fun solid(colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
    private fun ruled(colour: Int, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour; style = Paint.Style.STROKE; strokeWidth = w }

    private fun stripes(c: Canvas, x0: Float, x1: Float, y: Float, h: Float) =
        bands.forEachIndexed { i, k -> c.drawRect(x0, y + i * h * 1.5f, x1, y + i * h * 1.5f + h, solid(k)) }

    private fun panel(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(ground)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x22F2B33D, 0x00000000, Shader.TileMode.CLAMP)
        })
        draw(c)
        c.drawRect(14f, 14f, w - 14f, h - 14f, ruled(0x55F1E6CF, 2f))
        return b
    }

    /** The top of a figure: its number in a box, the title, a line under it, and the stripes running off to the right. */
    private fun header(c: Canvas, fig: Int, title: String, sub: String) {
        c.drawRect(50f, 50f, 190f, 150f, solid(orange))
        c.drawText("FIG.", 120f, 86f, type(headFace, 24f, ground, .2f, Paint.Align.CENTER))
        c.drawText("%02d".format(fig), 120f, 136f, type(headFace, 50f, ground, .02f, Paint.Align.CENTER))
        val t = type(headFace, 54f, cream, .1f)
        c.drawText(title, 222f, 103f, t)
        c.drawText(sub, 224f, 146f, type(Fonts.cond(600), 33f, muted, .04f))
        val from = maxOf(224f + t.measureText(title), 224f + type(Fonts.cond(600), 33f, muted, .04f).measureText(sub)) + 40f
        if (from < 1450f) stripes(c, from, 1550f, 68f, 12f)
    }

    /** A screen in a dark moulded bezel. */
    private fun framed(c: Canvas, b: Bitmap, x: Float, y: Float, w: Float): Float {
        val h = w * b.height / b.width
        val edge = RectF(x - 10, y - 10, x + w + 10, y + h + 10)
        c.drawRoundRect(RectF(edge).apply { offset(0f, 10f) }, 18f, 18f, solid(0x80000000.toInt()))
        c.drawRoundRect(edge, 18f, 18f, solid(0xFF2A2622.toInt()))
        c.drawRoundRect(edge, 18f, 18f, ruled(0x66F1E6CF, 2f))
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(x, y, x + w, y + h), 9f, 9f, Path.Direction.CW) })
        c.drawBitmap(b, null, RectF(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        c.restore()
        return h
    }

    /** A screen with its name and a line about it underneath. */
    private fun shot(c: Canvas, b: Bitmap, x: Float, y: Float, w: Float, name: String, note: String): Float {
        val h = framed(c, b, x, y, w)
        c.drawRect(x, y + h + 30, x + 14, y + h + 58, solid(amber))
        val t = type(headFace, 28f, cream, .1f)
        c.drawText(name, x + 28, y + h + 54, t)
        c.drawText(note, x + 28, y + h + 94, type(Fonts.cond(600), 30f, muted, .02f))
        return h
    }

    private fun hero(b: Bitmap) = panel(1600, 1265) { c ->
        c.drawText("STEREO  PERSONAL  PLAYBACK  SYSTEM", 800f, 78f, type(headFace, 27f, amber, .35f, Paint.Align.CENTER))
        c.drawText("CASSETTE MATE", 800f, 222f, type(logoFace, 148f, cream, .02f, Paint.Align.CENTER))
        stripes(c, 14f, 1586f, 258f, 9f)
        c.drawText("EVERY ALBUM, A CASSETTE", 800f, 372f, type(headFace, 40f, cream, .28f, Paint.Align.CENTER))
        framed(c, b, 130f, 410f, 1340f)
        c.drawText(
            "NO ADS   ■   NO ANALYTICS   ■   NO ACCOUNTS   ■   MADE FOR THE HiBy R4", 800f, 1220f,
            type(Fonts.cond(700), 34f, muted, .12f, Paint.Align.CENTER),
        )
    }

    private fun anatomy(b: Bitmap) = panel(1600, 1250) { c ->
        header(c, 1, "THE DECK", "Everything is on the deck itself: screws and guides that are buttons, and the tape")
        val x = 200f; val y = 380f; val w = 1200f
        framed(c, b, x, y, w)
        val k = w / sw
        fun onDeck(mx: Float, my: Float) = (x + (sw / 2f + (mx - Tape.W / 2) * s) * k) to (y + (sh / 2f + (my - Tape.H / 2) * s) * k)

        fun callout(at: Pair<Float, Float>, tx: Float, ty: Float, colour: Int, name: String, vararg notes: String, below: Boolean, ring: Float = 17f) {
            val (px, py) = at
            val lead = ruled(colour, 3.5f)
            val sx = tx + 40f
            val sy = if (below) ty - 44f else ty + 30f + notes.size * 36f
            val knee = if (below) sy - 28f else sy + 28f
            val toward = atan2(knee - py, sx - px)
            val line = Path().apply { moveTo(sx, sy); lineTo(sx, knee); lineTo(px + ring * cos(toward), py + ring * sin(toward)) }
            c.drawPath(line, ruled(0xCC000000.toInt(), 8f))
            c.drawCircle(px, py, ring, ruled(0xCC000000.toInt(), 8f))
            c.drawPath(line, lead)
            c.drawCircle(px, py, ring, lead)
            c.drawRect(tx, ty - 24f, tx + 12, ty + 2f, solid(colour))
            c.drawText(name, tx + 26, ty, type(headFace, 27f, cream, .08f))
            notes.forEachIndexed { i, n -> c.drawText(n, tx, ty + 38f + i * 36f, type(Fonts.cond(600), 30f, muted, .01f)) }
        }
        val green = 0xFF4FBF83.toInt()
        val violet = 0xFFB58CFF.toInt()
        val pink = 0xFFFF7FB0.toInt()
        val sleep = deck.sleepAt!!
        callout(onDeck(sleep.first, sleep.second), 30f, 224f, violet, "SLEEP TIMER", "The moon pauses the", "music for you", below = false, ring = 30f)
        callout(onDeck(4.4f, 4.4f), 350f, 224f, green, "LIBRARY", "The green screw slides", "the rack out", below = false, ring = 30f)
        callout(onDeck(50f, 12f), 670f, 224f, cream, "LABEL STYLE", "Double-tap the cassette", "for the next one", below = false)
        callout(onDeck(96f, 4.4f), 990f, 224f, 0xFFFF6A45.toInt(), "TRACK LIST", "The red screw lists", "the whole tape", below = false, ring = 30f)
        val cog = deck.settingsAt!!
        callout(onDeck(cog.first, cog.second), 1300f, 224f, pink, "SETTINGS", "The cog opens them,", "Back returns", below = false, ring = 30f)
        val eject = deck.ejectAt!!
        callout(onDeck(eject.first, eject.second), 40f, 1128f, amber, "EJECT", "The left guide lifts the", "tape out, opens the rack", below = true, ring = 30f)
        callout(onDeck(40f, 29f), 350f, 1128f, orange, "PLAY / PAUSE", "Tap the cassette", below = true)
        callout(onDeck(68f, 51.5f), 640f, 1128f, teal, "SKIP & WIND", "Swipe to skip, rest your", "finger there to wind", below = true)
        val lid = deck.lidAt!!
        callout(onDeck(lid.first, lid.second), 1260f, 1128f, 0xFF5B9BE6.toInt(), "LIDS", "The right guide opens", "the player lids", below = true, ring = 30f)
        callout((x + w - 40f) to (y + w * sh / sw / 2), 990f, 1128f, cream, "KEYS TRAY", "Swipe in from the right", "for the piano keys", below = true)
    }

    private fun ejectPanel(frames: List<Bitmap>) = panel(1600, 1330) { c ->
        header(c, 2, "EJECT & LOAD", "The top edge tilts up, then the tape slides away. Loading runs it backwards")
        val names = listOf(
            "1  SEATED" to "Playing, reels turning",
            "2  LIFT" to "Tap EJECT: the top edge comes up",
            "3  SLIDE" to "Away it goes, showing the deck",
            "4  CLEAR" to "The spindles and heads, then your rack",
        )
        frames.forEachIndexed { i, f ->
            val x = if (i % 2 == 0) 50f else 822f
            val y = 200f + (i / 2) * 560f
            shot(c, f, x, y, 728f, names[i].first, names[i].second)
        }
    }

    private fun rackPanel(r: Racks) = panel(1600, 2300) { c ->
        header(c, 3, "THE RACK", "Your albums as spines, in four organisers")
        shot(c, r.albums, 50f, 200f, 1500f, "ALBUMS  ·  70s WOODGRAIN", "Each spine takes its colours from the cover, and its lettering from the genre")
        shot(c, r.drawer, 50f, 1190f, 728f, "ARTIST DRAWER", "One band's tapes, empty slots and all")
        shot(c, r.artists, 822f, 1190f, 728f, "ARTISTS  ·  SOUND BOX", "Every band, one badge each")
        shot(c, r.mixtapes, 50f, 1745f, 728f, "MIXTAPES  ·  CARRY CASE", "Your Namida playlists, hand-labelled")
        shot(c, r.tapes, 822f, 1745f, 728f, "TAPE WALL  ·  SMOKED ACRYLIC", "Tap one and it drops into the deck")
    }

    private fun casePanel(closed: Bitmap, open: Bitmap, fronts: List<Pair<InsertLayout, Bitmap>>) = panel(1600, 1310) { c ->
        header(c, 4, "THE CASE", "Pick a spine and its case slides out, insert and all")
        shot(c, closed, 50f, 200f, 728f, "THE CASE SCREEN", "Tap the case, or a track on the insert, to load it")
        shot(c, open, 822f, 200f, 728f, "OPEN", "The lid swings and the tape comes out")
        c.drawRect(50f, 762f, 64f, 790f, solid(amber))
        c.drawText("NO SCAN?  SIX MADE-UP FRONTS", 78f, 786f, type(headFace, 28f, cream, .1f))
        c.drawText("The app draws one from the album art, and picks the layout that suits it", 78f, 826f, type(Fonts.cond(600), 30f, muted, .02f))
        val w = 230f; val gap = (1500f - w * 6) / 5
        fronts.forEachIndexed { i, (layout, f) ->
            val x = 50f + i * (w + gap)
            val h = framed(c, f, x, 862f, w)
            c.drawText(layout.title.uppercase(), x + w / 2, 862f + h + 52, type(headFace, 23f, cream, .1f, Paint.Align.CENTER))
        }
    }

    private fun lidPanel(deckBare: Bitmap, menu: Bitmap, lids: List<Pair<String, Bitmap>>) = panel(1600, 2420) { c ->
        header(c, 5, "PLAYER LIDS", "The black guide on the right opens them: pick one and it drops in")
        // the deck, with the guide that opens the lids ringed
        val dx = 100f; val dy = 215f; val dw = 560f
        val dh = framed(c, deckBare, dx, dy, dw)
        val lid = deck.lidAt!!
        val k = dw / sw
        val px = dx + (sw / 2f + (lid.first - Tape.W / 2) * s) * k; val py = dy + (sh / 2f + (lid.second - Tape.H / 2) * s) * k
        c.drawCircle(px, py, 26f, ruled(0xCC000000.toInt(), 8f)); c.drawCircle(px, py, 26f, ruled(0xFF5B9BE6.toInt(), 3.5f))
        val steps = listOf(
            "1  TAP THE GUIDE" to "The lid sign is pressed into the right-hand guide, and it clicks like a key",
            "2  CHOOSE A LID" to "Each is drawn over your own deck and tape. No lid takes it off",
            "3  OPEN AND CLOSE" to "A lid swings away at OPEN and shuts again at CLOSE LID",
        )
        steps.forEachIndexed { i, (head, note) ->
            val y = 255f + i * 100f
            c.drawRect(740f, y - 26f, 752f, y + 4f, solid(bands[i % bands.size]))
            c.drawText(head, 774f, y, type(headFace, 29f, cream, .1f))
            c.drawText(note, 774f, y + 40f, type(Fonts.cond(600), 28f, muted, .02f))
        }
        val my = dy + dh + 70f
        val h = shot(c, menu, 100f, my, 1400f, "THE LIDS MENU", "Tap one to fit it. Tap outside, or CLOSE, to leave it as it is")
        val top = my + h + 170f
        val cw = 330f
        lids.forEachIndexed { i, (name, b) ->
            val x = 70f + (i % 4) * 375f
            val y = top + (i / 4) * 280f
            val ih = framed(c, b, x, y, cw)
            c.drawRect(x, y + ih + 22, x + 10, y + ih + 44, solid(bands[i % bands.size]))
            c.drawText(name.uppercase(), x + 22, y + ih + 42, type(headFace, 21f, cream, .1f))
        }
    }

    private fun save(name: String, b: Bitmap) =
        File(out, "$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 86, it) }

    private companion object { const val CASE = 100; const val LIDS = 200 }

    @Test fun showcase() {
        assumeTrue(out != null)
        out!!.mkdirs()
        build()
        // the loudest of the made-up albums lead the page: a pink confetti tape, a blue starburst and a skyline case
        val night = album("Call Me Tomorrow")
        val dial = album("Voltage")
        val skyline = album("Blue Monday Morning")

        save("01-hero", hero(playing(night, 0, .3f)))
        save("02-deck", anatomy(playing(dial, 1, .55f)))
        save("03-eject", ejectPanel(listOf(playing(night, 2, .3f), ejecting(night, .36f), ejecting(night, .61f), ejecting(night, 1f))))
        // the lids: each on the deck (and one swinging open), and the menu that chooses between them
        val lidAlbum = album("Voltage")
        val onDeck = LidKind.entries.map { it.title to playing(lidAlbum, 3, .4f, it) }
        val lidShots = onDeck + ("Swinging open" to playing(lidAlbum, 3, .4f, LidKind.SPLASH, -48f))
        val menuOf = MenuOf(onDeck[LidKind.SPLASH.ordinal].second, listOf(playing(lidAlbum, 3, .4f)) + onDeck.map { it.second }, LidKind.SPLASH.ordinal + 1)
        val screens = racks(skyline, menuOf)
        save("04-rack", rackPanel(screens))

        val open = case(skyline) { g, cr ->
            val hold = Pose(tx = g.ox + g.dw / 2 - g.cx, ty = g.oy + g.dh * .76f - g.cy, rx = 28f, rz = 90f, scale = .7f)
            CaseState(hold, -112f, cr.ts * .55f)
        }
        val front = album("Party Line")
        val art = covers.getValue(front.title)
        val band = InsertMaker.Band(front.artist, front.title, front.year, null, Lettering.load(front.artist)?.typeface)
        val pal = look(front, 0).pal
        save("05-case", casePanel(screens.case, open, InsertLayout.entries.map { it to InsertMaker.make(art, band, pal, it) }))

        save("06-lids", lidPanel(menuOf.lids[0], screens.lidMenu!!, lidShots))
    }


    // ------------------------------------------------------------------------------------------------ design review

    // ------------------------------------------------------------------------------------------------ other screens

    /**
     * The same screens on displays other than the R4's, to see how the layout copes: the deck (bare and under a lid),
     * the rack and a case. Written to `displays/<name>-*.jpg`.
     */
    private fun onThisDisplay(name: String) {
        assumeTrue(out != null)
        val dir = File(out, "displays").apply { mkdirs() }
        fun put(part: String, b: Bitmap) = File(dir, "$name-$part.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 84, it) }
        build()
        val land = sw > sh
        if (land) {
            put("deck", playing(album("Night Frequencies"), 0, .3f))
            put("lid", playing(album("Slow Motion Summer"), 3, .4f, LidKind.CREAM))
            put("lid2", playing(album("Slow Motion Summer"), 3, .4f, LidKind.SLOT))
        }
        val r = racks(album("Long Way Down the Dial"))
        put("rack", r.albums)
        put("artists", r.artists)
        put("case", r.case)
    }

    /** Every picture lid on this screen, small, in one sheet: to see that none is squashed or smeared where it was stretched. */
    private fun allLidsOnThisDisplay(name: String) {
        assumeTrue(out != null)
        val dir = File(out, "displays").apply { mkdirs() }
        build()
        val a = album("Slow Motion Summer")
        val kinds = LidKind.entries.filter { it.picture != null }
        val cw = 800; val ch = (cw * sh.toFloat() / sw).toInt()
        val cols = 2
        val sheet = Bitmap.createBitmap(cw * cols + 10 * (cols + 1), (ch + 10) * ((kinds.size + cols - 1) / cols) + 10, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(0xFF202020.toInt())
        kinds.forEachIndexed { i, k ->
            val b = playing(a, 3, .4f, k)
            c.drawBitmap(b, null, RectF(10f + (i % cols) * (cw + 10), 10f + (i / cols) * (ch + 10), 10f + (i % cols) * (cw + 10) + cw, 10f + (i / cols) * (ch + 10) + ch), Paint(Paint.FILTER_BITMAP_FLAG))
            b.recycle()
        }
        File(dir, "$name-all-lids.jpg").outputStream().use { sheet.compress(Bitmap.CompressFormat.JPEG, 86, it) }
    }

    @Config(qualifiers = "w914dp-h411dp-land-420dpi") @Test fun lids_phone_20x9() = allLidsOnThisDisplay("phone-1080x2400")
    @Config(qualifiers = "w841dp-h701dp-land-420dpi") @Test fun lids_foldable_inner() = allLidsOnThisDisplay("foldable-2208x1840")

    @Config(qualifiers = "w667dp-h375dp-land-xhdpi") @Test fun display_r4() = onThisDisplay("r4")
    @Config(qualifiers = "w914dp-h411dp-land-420dpi") @Test fun display_phone_20x9() = onThisDisplay("phone-1080x2400")
    @Config(qualifiers = "w800dp-h360dp-land-xxxhdpi") @Test fun display_phone_hires() = onThisDisplay("phone-1440x3200")
    @Config(qualifiers = "w569dp-h320dp-land-hdpi") @Test fun display_small_old() = onThisDisplay("small-480x854")
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun display_tablet_16x10() = onThisDisplay("tablet-2560x1600")
    @Config(qualifiers = "w1024dp-h768dp-land-xhdpi") @Test fun display_tablet_4x3() = onThisDisplay("tablet-2048x1536")
    @Config(qualifiers = "w841dp-h701dp-land-420dpi") @Test fun display_foldable_inner() = onThisDisplay("foldable-2208x1840")
    @Config(qualifiers = "w411dp-h914dp-port-420dpi") @Test fun display_phone_upright() = onThisDisplay("phone-upright")
    @Config(qualifiers = "w375dp-h667dp-port-xhdpi") @Test fun display_r4_upright() = onThisDisplay("r4-upright")
}
