package app.cassettemate.ui

import app.cassettemate.cassette.Design
import app.cassettemate.library.Playlist
import app.cassettemate.library.Playlists
import app.cassettemate.cassette.GenreFonts
import app.cassettemate.cassette.Letterface
import app.cassettemate.cassette.Lettering
import app.cassettemate.hunt.Finds
import app.cassettemate.hunt.HuntSettings
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.cassettemate.cassette.Fonts
import app.cassettemate.library.Album
import app.cassettemate.library.Artist
import app.cassettemate.library.Library
import app.cassettemate.library.LibraryStore
import app.cassettemate.media.SessionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The four organisers from the mock-up. Colours are the mock-up's own. */
enum class Organiser(val title: String) {
    WOOD("70s woodgrain"), NYLON("Black nylon carry case"), YELLOW("Yellow sound box"), ACRYLIC("Smoked acrylic & chrome");
    fun next() = entries[(ordinal + 1) % entries.size]
}

private class OrgStyle(
    val screen: Brush, val rack: Brush, val rackRadius: Float, val slot: Brush, val slotRadius: Float,
    val lip: Brush, val lipH: Float, val lipOut: Float,
    val nav: Brush, val btn: Brush, val btnText: Color, val btnOn: Brush, val btnOnText: Color, val ring: Color, val btnDrop: Color,
    val head: Color, val sub: Color,
)

private fun v(vararg c: Long) = Brush.verticalGradient(c.map { Color(it) })
private fun vs(vararg c: Pair<Float, Long>) = Brush.verticalGradient(*c.map { it.first to Color(it.second) }.toTypedArray())

private fun styleOf(o: Organiser): OrgStyle = when (o) {
    Organiser.WOOD -> OrgStyle(
        screen = v(0xFF3B2414, 0xFF3B2414),
        rack = Brush.horizontalGradient(0f to Color(0xFF6E4524), .3f to Color(0xFF8A5A31), .6f to Color(0xFF7A4D29), 1f to Color(0xFF6A4122)),
        rackRadius = 0f, slot = vs(0f to 0xFF1A0F07, .8f to 0xFF24160B, 1f to 0xFF3A2513), slotRadius = 0f,
        lip = v(0xFFA2703F, 0xFF7B5130), lipH = 9f, lipOut = 4f,
        nav = v(0xFF5C391C, 0xFF4A2D16), btn = v(0xFFC9C6BD, 0xFF9D9A91), btnText = Color(0xFF2B2A27),
        btnOn = v(0xFFF2EAD8, 0xFFD5CAB0), btnOnText = Color.Black, ring = Color(0xFFF6D27A), btnDrop = Color(0xFF2E1C0D),
        head = Color(0xFFF3E6D0), sub = Color(0xFFC8B597),
    )
    Organiser.NYLON -> OrgStyle(
        screen = v(0xFF111214, 0xFF111214), rack = v(0xFF1D1E21, 0xFF1D1E21), rackRadius = 18f,
        slot = vs(0f to 0xFF08080A, .85f to 0xFF151618, 1f to 0xFF202124), slotRadius = 0f,
        lip = v(0xFF64666B, 0xFF3C3E42), lipH = 8f, lipOut = 4f,
        nav = v(0xFF202125, 0xFF141518), btn = v(0xFF4A4C51, 0xFF323438), btnText = Color(0xFFD9DADD),
        btnOn = v(0xFFE1E2E5, 0xFFA9ABB0), btnOnText = Color(0xFF111111), ring = Color(0xFF8F9196), btnDrop = Color(0xFF08090A),
        head = Color(0xFFE4E5E8), sub = Color(0xFFA0A2A8),
    )
    Organiser.YELLOW -> OrgStyle(
        screen = v(0xFFC99700, 0xFFC99700), rack = v(0xFFFFD424, 0xFFF1B800), rackRadius = 20f,
        slot = vs(0f to 0xFFA87A00, .7f to 0xFFCF9C00, 1f to 0xFFEAB40A), slotRadius = 6f,
        lip = v(0xFFFFE36B, 0xFFE8AD00), lipH = 10f, lipOut = 2f,
        nav = v(0xFFE6AA00, 0xFFC48F00), btn = v(0xFF2E2F33, 0xFF18191C), btnText = Color(0xFFFFD21F),
        btnOn = v(0xFF45474C, 0xFF26272B), btnOnText = Color(0xFFFFF2A8), ring = Color(0xFFFFF2A8), btnDrop = Color(0xFF7A5800),
        head = Color(0xFF3A2A00), sub = Color(0xFF6B5000),
    )
    Organiser.ACRYLIC -> OrgStyle(
        screen = Brush.radialGradient(listOf(Color(0xFF1D2229), Color(0xFF0A0C0F))),
        rack = Brush.horizontalGradient(listOf(Color(0xE0262C35), Color(0xE5343E4C), Color(0xE0262C35))), rackRadius = 0f,
        slot = Brush.verticalGradient(listOf(Color(0xEB06080B), Color(0xBF1C222A))), slotRadius = 0f,
        lip = vs(0f to 0xFFF6F8FA, .5f to 0xFF9BA1A7, 1f to 0xFF565B61), lipH = 6f, lipOut = 4f,
        nav = v(0xFF24282E, 0xFF121418), btn = v(0xFFE9ECEF, 0xFF9EA4AA), btnText = Color(0xFF1D2024),
        btnOn = v(0xFFFFFFFF, 0xFFCFD4D9), btnOnText = Color(0xFF1D2024), ring = Color(0xFF8FD0FF), btnDrop = Color.Black,
        head = Color(0xFFE4E9EF), sub = Color(0xFF9AA4AE),
    )
}

enum class LibTab(val title: String) { ALBUMS("Albums"), ARTISTS("Artists"), PLAYLISTS("Playlists"), TAPES("Tapes"), BOOKS("Books") }

fun loadOrganiser(ctx: Context) = Organiser.entries.getOrElse(ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("org", 0)) { Organiser.WOOD }

/** Text that turns on its side, reading bottom to top (the year on a spine). */
private fun Modifier.sideways() = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, minHeight = 0, maxWidth = c.maxHeight, maxHeight = c.maxWidth))
    layout(p.height, p.width) { p.place(-(p.width / 2 - p.height / 2), -(p.height / 2 - p.width / 2)) }
}.rotate(-90f)

/**
 * The library: the organiser rack of album spines (two columns, about 12 to a screen), artists, playlists and a
 * wall of tapes, with the menu along the bottom. Tapping an album plays it.
 */
@Composable
fun LibraryScreen(
    library: Library,
    status: LibraryStore.Status,
    nowPlaying: SessionInfo?,
    nowArt: Bitmap?,
    onPlay: (Album) -> Unit,
    onPlaylist: (Playlist) -> Unit,
    onOpen: (Album, androidx.compose.ui.geometry.Rect) -> Unit,
    onClose: () -> Unit,
    onAllow: () -> Unit,
    open: Boolean = true,
) {
    val ctx = LocalContext.current
    val ui = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var org by remember { mutableStateOf(loadOrganiser(ctx)) }
    var tab by remember { mutableStateOf(LibTab.entries.getOrElse(ui.getInt("libTab", 0)) { LibTab.ALBUMS }) }
    var artistFilter by remember { mutableStateOf<String?>(null) }
    // Books is only there when there are some
    val hasBooks = remember(library) { library.albums.any { it.book } }
    val tabs = LibTab.entries.filter { it != LibTab.BOOKS || hasBooks }
    val shown = if (tab in tabs) tab else LibTab.ALBUMS
    val haptic = LocalHapticFeedback.current
    fun fileBook(a: Album) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        LibraryStore.get(ctx).fileAsBook(a, !a.book)
        Toast.makeText(ctx, if (a.book) "Taken out of Books" else "Filed under Books", Toast.LENGTH_SHORT).show()
    }
    val st = styleOf(org)
    val grid = rememberLazyGridState()
    BackHandler(enabled = open) { if (artistFilter != null) artistFilter = null else onClose() }
    // it stays built while put away: come back to the whole shelf, not one artist's
    LaunchedEffect(open) { if (!open) artistFilter = null }
    LaunchedEffect(tab, artistFilter) { grid.scrollToItem(0) }
    // the playlists are read when their tab is opened (and again when the library changes)
    val playlists by produceState<List<Playlist>?>(null, library, tab) {
        if (tab == LibTab.PLAYLISTS && !library.isEmpty) value = withContext(Dispatchers.IO) { Playlists.load(ctx, library) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(st.screen)) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val portrait = hPx > wPx
        val u = Design.flow(wPx, hPx)
        fun d(px: Float): Dp = with(density) { px.toDp() }
        val navH = 84 * u
        // on a squarer screen the three tabs give up a little width so the pill at the end isn't pushed off the edge
        val tabW = ((wPx / u - 60f - 250f - 36f - 14f * (tabs.size + 1) - 24f) / tabs.size).coerceIn(120f, 200f)
        // upright there's less to go round: a fifth tab takes its room from the others
        val tabUp = ((wPx / u - 28f - 56f - 60f - 8f * (tabs.size + 1)) / tabs.size).coerceAtMost(128f)
        val shelves = if (portrait) 11 else 6      // how many slots tall the rack is
        val rowH = (hPx - navH - 16 * u) / shelves
        val close by rememberUpdatedState(onClose)

        // close it back towards the edge it came from: down (from the top of the list, or on the bar) upright, left on its side
        Box(Modifier.fillMaxSize().pointerInput(portrait) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: continue
                    val start = down.position
                    val atTop = grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0 || start.y > hPx - navH
                    var claimed = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val dx = c.position.x - start.x; val dy = c.position.y - start.y
                        val mine = if (portrait) atTop && dy > 24 * u && dy > abs(dx) * 1.2f else -dx > 24 * u && -dx > abs(dy) * 1.2f
                        if (mine) claimed = true
                        if (claimed) c.consume()   // a swipe, not a tap or a scroll
                        if (!c.pressed) {
                            if (claimed && (if (portrait) dy > 90 * u else dx < -90 * u)) close()
                            break
                        }
                    }
                }
            }
        }) {
            val margin = (if (portrait) 14 else 22) * u
            val pad = (if (portrait) 14 else 18) * u
            // the rack board, behind the scrolling slots
            Box(
                Modifier.padding(start = d(margin), end = d(margin)).fillMaxWidth().height(d(hPx - navH))
                    .clip(RoundedCornerShape(d(st.rackRadius * u))).background(st.rack)
                    .drawBehind { rackDetail(org, u) },
            ) {
                val empty = when {
                    status == LibraryStore.Status.NO_PERMISSION -> Empty.PERMISSION
                    library.isEmpty && status == LibraryStore.Status.LOADING -> Empty.LOADING
                    library.isEmpty -> Empty.NOTHING
                    else -> null
                }
                if (empty != null) EmptyState(empty, st, u, onAllow)
                else when (shown) {
                    LibTab.ALBUMS, LibTab.BOOKS -> {
                        val list = if (shown == LibTab.BOOKS) library.albums.filter { it.book }
                        else artistFilter?.let { n -> library.albums.filter { it.artist.equals(n, true) } } ?: library.albums
                        LazyVerticalGrid(
                            GridCells.Fixed(if (portrait) 1 else 2), state = grid, modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = d(pad), end = d(pad), top = d(16 * u), bottom = d(30 * u)),
                            horizontalArrangement = Arrangement.spacedBy(d(26 * u)),
                        ) {
                            // an artist's drawer: their name takes the top shelf
                            artistFilter?.let { n ->
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    RackHead(n, library.artists.firstOrNull { it.name.equals(n, true) }, st, rowH, u) { artistFilter = null }
                                }
                            }
                            items(list, key = { it.key }) { a -> Slot(st, rowH, u) { Spine(a, rowH, u, { fileBook(a) }) { r -> onOpen(a, r) } } }
                            items(emptySlots(list.size, if (portrait) 1 else 2, shelves - if (artistFilter != null) 1 else 0)) { Slot(st, rowH, u) {} }
                        }
                    }
                    LibTab.ARTISTS -> LazyVerticalGrid(
                        GridCells.Fixed(if (portrait) 3 else 6), state = grid, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = d(pad + 6 * u), end = d(pad + 6 * u), top = d(26 * u), bottom = d(30 * u)),
                        horizontalArrangement = Arrangement.spacedBy(d(18 * u)), verticalArrangement = Arrangement.spacedBy(d(26 * u)),
                    ) {
                        items(library.artists, key = { it.name }) { ar ->
                            ArtistCell(ar, st, u) { artistFilter = ar.name; tab = LibTab.ALBUMS }
                        }
                    }
                    LibTab.PLAYLISTS -> {
                        val pls = playlists
                        if (pls.isNullOrEmpty()) EmptyState(if (pls == null) Empty.LOADING_PLAYLISTS else Empty.PLAYLISTS, st, u, onAllow)
                        else LazyVerticalGrid(
                            GridCells.Fixed(if (portrait) 1 else 2), state = grid, modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = d(pad), end = d(pad), top = d(16 * u), bottom = d(30 * u)),
                            horizontalArrangement = Arrangement.spacedBy(d(26 * u)),
                        ) {
                            items(pls, key = { it.file }) { pl -> Slot(st, rowH, u) { MixtapeSpine(pl, rowH, u) { onPlaylist(pl) } } }
                            items(emptySlots(pls.size, if (portrait) 1 else 2, shelves)) { Slot(st, rowH, u) {} }
                        }
                    }
                    LibTab.TAPES -> LazyVerticalGrid(
                        GridCells.Fixed(if (portrait) 2 else 3), state = grid, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = d(pad + 6 * u), end = d(pad + 6 * u), top = d(20 * u), bottom = d(30 * u)),
                        horizontalArrangement = Arrangement.spacedBy(d((if (portrait) 16 else 22) * u)),
                        verticalArrangement = Arrangement.spacedBy(d((if (portrait) 22 else 26) * u)),
                    ) {
                        items(library.albums, key = { it.key }) { a -> WallTape(a) { onPlay(a) } }
                    }
                }
            }

            // the menu along the bottom
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(d(navH))
                    .shadow(d(20 * u)).background(st.nav)
                    .drawBehind { navDetail(org, u) },
            ) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = d(if (portrait) 14 * u else 18 * u)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (portrait) Arrangement.spacedBy(d(8 * u)) else Arrangement.spacedBy(d(14 * u), Alignment.CenterHorizontally),
                ) {
                    NavButton(null, false, st, u, d(if (portrait) 56 * u else 60 * u)) {
                        org = org.next(); ui.edit().putInt("org", org.ordinal).apply()
                    }
                    if (!portrait) Spacer(Modifier.weight(1f))
                    for (t in tabs) {
                        NavButton(t.title, shown == t, st, u, d(if (portrait) tabUp * u else tabW * u)) {
                            tab = t; artistFilter = null; ui.edit().putInt("libTab", t.ordinal).apply()
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    NowPill(nowPlaying, nowArt, portrait, u, onClose)
                }
            }
        }
    }
}

/** The board's own texture: wood grain, nylon weave and stitching, or chrome rails. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.rackDetail(o: Organiser, u: Float) {
    when (o) {
        Organiser.WOOD -> {
            var x = 0f; var k = 0
            while (x < size.width) {
                val w = (3 + (k * 7) % 6) * u
                drawRect(if (k % 3 == 0) Color(0x14000000) else Color(0x08FFFFFF), Offset(x, 0f), Size(w, size.height))
                x += w + (4 + (k * 5) % 9) * u; k++
            }
        }
        Organiser.NYLON -> {
            val step = 4 * u
            var i = -size.height
            while (i < size.width) {
                drawLine(Color(0x07FFFFFF), Offset(i, size.height), Offset(i + size.height, 0f), strokeWidth = 2 * u)
                drawLine(Color(0x4D000000), Offset(i, 0f), Offset(i + size.height, size.height), strokeWidth = 2 * u)
                i += step * 2
            }
            drawRoundRect(
                Color(0x38C8CAD0), Offset(7 * u, 7 * u), Size(size.width - 14 * u, size.height - 14 * u), CornerRadius(13 * u),
                style = Stroke(2 * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8 * u, 6 * u))),
            )
        }
        Organiser.YELLOW -> {
            drawRect(Brush.radialGradient(listOf(Color(0x66FFFFFF), Color.Transparent), Offset(size.width * .25f, 0f), size.width * .45f))
            drawRect(Color(0xA6FFFFFF), size = Size(size.width, 3 * u))
        }
        Organiser.ACRYLIC -> {
            drawRect(Color(0x38C8D7E6), style = Stroke(2 * u))
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.navDetail(o: Organiser, u: Float) {
    when (o) {
        Organiser.NYLON -> { var x = 0f; while (x < size.width) { drawRect(Color(0xFF9A9CA1), Offset(x, 0f), Size(3 * u, 7 * u)); x += 6 * u } }
        Organiser.ACRYLIC -> drawRect(Color(0xFFC9CED3), size = Size(size.width, 2 * u))
        else -> drawRect(Color(0x33FFFFFF), size = Size(size.width, 1.5f * u))
    }
}

@Composable
private fun Slot(st: OrgStyle, rowH: Float, u: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    fun d(px: Float) = with(density) { px.toDp() }
    Box(
        Modifier.fillMaxWidth().height(d(rowH))
            .drawBehind {
                drawRoundRect(st.slot, cornerRadius = CornerRadius(st.slotRadius * u))
                // the inner shadow at the top of the slot
                drawRect(Brush.verticalGradient(listOf(Color(0xA6000000), Color.Transparent), 0f, 12 * u), size = Size(size.width, 12 * u))
                // the shelf lip
                drawRoundRect(
                    st.lip, Offset(-st.lipOut * u, size.height - st.lipH * u), Size(size.width + 2 * st.lipOut * u, st.lipH * u),
                    CornerRadius(2 * u),
                )
            }
            .padding(start = d(6 * u), end = d(6 * u), top = d(9 * u), bottom = d(13 * u)),
    ) { content() }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun Spine(a: Album, rowH: Float, u: Float, onHold: () -> Unit, onClick: (androidx.compose.ui.geometry.Rect) -> Unit) {
    var bounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val density = LocalDensity.current
    fun d(px: Float) = with(density) { px.toDp() }
    fun sp(px: Float): TextUnit = with(density) { px.toSp() }
    val data by produceState(Spines.cached(a), a.key) { if (value == null) value = withContext(Dispatchers.IO) { Spines.load(a) } }
    val ctx = LocalContext.current
    val hsN by HuntSettings.changes.collectAsState()
    val fcN by Finds.changes.collectAsState()
    val lettering by produceState(Lettering.cached(a.artist), a.artist, hsN, fcN) { value = withContext(Dispatchers.IO) { Lettering.load(ctx, a.artist) } }
    val col = data?.colours ?: Spines.colours(a)
    val bg = Color(col?.bg ?: 0xFF2C2C30.toInt())
    val fg = Color(col?.fg ?: 0xFFE6E6E6.toInt())
    val acc = Color(col?.acc ?: 0xFFF2C200.toInt())
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val slide by animateFloatAsState(if (pressed) 10 * u else 0f, tween(250), label = "spine")
    Row(
        Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInRoot() }.graphicsLayer { translationX = slide }
            .clip(RoundedCornerShape(d(3 * u))).background(bg)
            .combinedClickable(press, indication = null, onLongClick = onHold) { onClick(bounds) }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(
                    0f to Color(0x47FFFFFF), .22f to Color(0x0DFFFFFF), .45f to Color.Transparent, .78f to Color.Transparent, 1f to Color(0x1AFFFFFF),
                ))
                drawRoundRect(Color(0x38E1EBF0), Offset(1.5f * u, 1.5f * u), Size(size.width - 3 * u, size.height - 3 * u), CornerRadius(3 * u), style = Stroke(3 * u))
                drawRoundRect(Color(0x59000000), Offset(3.5f * u, 3.5f * u), Size(size.width - 7 * u, size.height - 7 * u), CornerRadius(2 * u), style = Stroke(1 * u))
            },
    ) {
        Box(Modifier.fillMaxHeight().aspectRatio(1.15f).background(Color(0x22000000))) {
            data?.art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = d(16 * u)), verticalArrangement = Arrangement.spacedBy(d(2 * u), Alignment.CenterVertically)) {
            val lt = lettering
            if (lt?.logo != null) {
                Image(
                    lt.logo.asImageBitmap(), a.artist, Modifier.fillMaxWidth().height(d(rowH * .38f)), contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart, colorFilter = ColorFilter.tint(acc),
                )
            } else if (lt != null && lt.face != Letterface.BARLOW) {
                FitText(a.artist, sp(rowH * .33f), sp(14 * u), TextStyle(color = acc, fontFamily = letterFamily(lt.face)).tight(1.1f))
            } else {
                FitText(a.artist, sp(rowH * .33f), sp(14 * u), TextStyle(color = acc, fontFamily = ArtistFont, fontWeight = FontWeight.Bold).tight(1.1f))
            }
            Text(
                a.title.uppercase(), color = fg.copy(alpha = .92f), fontFamily = CondFont, fontWeight = FontWeight.SemiBold,
                fontSize = sp(rowH * .19f), letterSpacing = .08.em, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                style = TextStyle().tight(1.15f),
            )
        }
        Box(
            Modifier.fillMaxHeight().drawBehind { drawRect(Color(0x1FFFFFFF), size = Size(1 * u, size.height)) }.padding(horizontal = d(10 * u)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                a.year?.toString() ?: "", Modifier.sideways(), color = fg.copy(alpha = .8f), fontFamily = CondFont, fontWeight = FontWeight.Bold,
                fontSize = sp(rowH * .15f), letterSpacing = .12.em, maxLines = 1, softWrap = false,
            )
        }
    }
}

/**
 * A playlist as a home-made mixtape: a cream J-card spine with the name written on in marker, a strip of coloured
 * tape, and the count and length pencilled at the end. Tap to play it.
 */
@Composable
private fun MixtapeSpine(pl: Playlist, rowH: Float, u: Float, onClick: () -> Unit) {
    val density = LocalDensity.current
    fun d(px: Float) = with(density) { px.toDp() }
    fun sp(px: Float): TextUnit = with(density) { px.toSp() }
    // each playlist gets its own tape colour, the same every time
    val hue = ((pl.name.hashCode() and 0x7fffffff) % 360).toFloat()
    val tape = Color.hsl(hue, .55f, .55f)
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val slide by animateFloatAsState(if (pressed) 10 * u else 0f, tween(250), label = "mixtape")
    val mins = (pl.durationMs / 60000).toInt()
    Row(
        Modifier.fillMaxSize().graphicsLayer { translationX = slide }
            .clip(RoundedCornerShape(d(3 * u))).background(Color(0xFFEDE3CC))
            .clickable(press, indication = null, onClick = onClick)
            .drawWithContent {
                drawContent()
                // faint ruled lines, like a blank insert card
                for (i in 1..3) drawRect(Color(0x225A7BB5), Offset(0f, size.height * i / 4f), Size(size.width, 1.2f * u))
                drawRect(Brush.verticalGradient(0f to Color(0x33FFFFFF), .4f to Color.Transparent, 1f to Color(0x14000000)))
                drawRoundRect(Color(0x59000000), Offset(1.5f * u, 1.5f * u), Size(size.width - 3 * u, size.height - 3 * u), CornerRadius(2 * u), style = Stroke(1 * u))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.fillMaxHeight().width(d(rowH * .42f)).background(tape))
        Column(Modifier.weight(1f).padding(horizontal = d(16 * u)), verticalArrangement = Arrangement.spacedBy(d(1 * u), Alignment.CenterVertically)) {
            FitText(pl.name, sp(rowH * .4f), sp(14 * u), TextStyle(color = Color(0xFF1D2A55), fontFamily = MarkerFont).tight(1.15f))
            Text(
                "MIXTAPE" + if (pl.missing > 0) "  ·  ${pl.missing} not found" else "", color = Color(0xFF6B6250), fontFamily = CondFont,
                fontWeight = FontWeight.SemiBold, fontSize = sp(rowH * .15f), letterSpacing = .14.em, maxLines = 1, style = TextStyle().tight(1.15f),
            )
        }
        Column(
            Modifier.fillMaxHeight().drawBehind { drawRect(Color(0x33000000), size = Size(1 * u, size.height)) }.padding(horizontal = d(12 * u)),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.End,
        ) {
            Text("${pl.tracks.size} trk", color = Color(0xFF3A3A3A), fontFamily = PencilFont, fontSize = sp(rowH * .2f), maxLines = 1)
            Text("${mins} min", color = Color(0xFF3A3A3A), fontFamily = PencilFont, fontSize = sp(rowH * .2f), maxLines = 1)
        }
    }
}

/**
 * One fixed-height line whatever font draws it: Japanese and other scripts fall back to taller fonts, whose extra
 * line height would otherwise push the album name off the bottom of the spine.
 */
private fun TextStyle.tight(lh: Float) = copy(
    lineHeight = lh.em,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

private val CondFont = FontFamily(Fonts.cond(600))
private val ArtistFont = FontFamily(Fonts.cond(800))
private val MarkerFont by lazy { FontFamily(GenreFonts.typeface(Letterface.MARKER)) }
private val PencilFont by lazy { FontFamily(GenreFonts.typeface(Letterface.CAVEAT)) }
private val letterFamilies = HashMap<Letterface, FontFamily>()
private fun letterFamily(f: Letterface) = letterFamilies.getOrPut(f) { FontFamily(GenreFonts.typeface(f)) }

/** One line that shrinks until it fits (an artist name on a spine), down to [min]. */
@Composable
private fun FitText(text: String, max: TextUnit, min: TextUnit, style: TextStyle) {
    var size by remember(text, max) { mutableFloatStateOf(max.value) }
    Text(
        text, style = style.copy(fontSize = TextUnit(size, max.type)), maxLines = 1, softWrap = false,
        onTextLayout = { if (it.didOverflowWidth && size > min.value) size -= 1f },
    )
}

/** An artist's drawer front: their picture as a badge, their name in their own logo or lettering, and the way back. */
@Composable
private fun RackHead(name: String, artist: Artist?, st: OrgStyle, rowH: Float, u: Float, onClear: () -> Unit) {
    val density = LocalDensity.current
    fun sp(px: Float) = with(density) { px.toSp() }
    fun d(px: Float) = with(density) { px.toDp() }
    val ctx = LocalContext.current
    val hsN by HuntSettings.changes.collectAsState()
    val fcN by Finds.changes.collectAsState()
    val pic by produceState<Bitmap?>(null, name, fcN) { value = withContext(Dispatchers.IO) { artist?.let { Spines.artist(it) } } }
    val lettering by produceState(Lettering.cached(name), name, hsN, fcN) { value = withContext(Dispatchers.IO) { Lettering.load(ctx, name) } }
    Row(Modifier.fillMaxWidth().height(d(rowH)).padding(start = d(4 * u), bottom = d(8 * u)), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(d(rowH * .82f)).shadow(d(8 * u), CircleShape).clip(CircleShape).background(Color(0xFF2A2A2E))
                .drawWithContent { drawContent(); drawCircle(st.head.copy(alpha = .55f), radius = size.width / 2 - 1.5f * u, style = Stroke(3 * u)) },
            contentAlignment = Alignment.Center,
        ) {
            val p = pic
            if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(name.take(1).uppercase(), color = Color(0xFFBDBDBD), fontFamily = ArtistFont, fontSize = sp(rowH * .4f))
        }
        Box(Modifier.weight(1f).padding(horizontal = d(18 * u)), contentAlignment = Alignment.CenterStart) {
            val lt = lettering
            if (lt?.logo != null) {
                Image(
                    lt.logo.asImageBitmap(), name, Modifier.fillMaxWidth().height(d(rowH * .56f)), contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart, colorFilter = ColorFilter.tint(st.head),
                )
            } else {
                val face = lt?.face?.takeIf { it != Letterface.BARLOW }
                FitText(name, sp(rowH * .46f), sp(18 * u), TextStyle(
                    color = st.head, fontFamily = face?.let { letterFamily(it) } ?: ArtistFont,
                    fontWeight = if (face == null) FontWeight.Bold else null,
                ).tight(1.15f))
            }
        }
        Text(
            "All albums ✕", color = st.head, fontFamily = CondFont, fontSize = sp(20 * u),
            modifier = Modifier.clip(RoundedCornerShape(d(20 * u))).background(Color(0x4D000000)).clickable(onClick = onClear)
                .padding(horizontal = d(14 * u), vertical = d(6 * u)),
        )
    }
}

@Composable
private fun ArtistCell(ar: Artist, st: OrgStyle, u: Float, onClick: () -> Unit) {
    val density = LocalDensity.current
    fun sp(px: Float) = with(density) { px.toSp() }
    fun d(px: Float) = with(density) { px.toDp() }
    val pic by produceState<Bitmap?>(null, ar.name) { value = withContext(Dispatchers.IO) { Spines.artist(ar) } }
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).shadow(d(14 * u), CircleShape).clip(CircleShape).background(Color(0xFF2A2A2E))
                .drawWithContent { drawContent(); drawCircle(Color(0x59000000), style = Stroke(10 * u)) },
            contentAlignment = Alignment.Center,
        ) {
            val p = pic
            if (p != null) Image(p.asImageBitmap(), ar.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(ar.name.take(1).uppercase(), color = Color(0xFFBDBDBD), fontFamily = ArtistFont, fontSize = sp(60 * u))
        }
        Text(ar.name, color = st.head, fontFamily = CondFont, fontWeight = FontWeight.SemiBold, fontSize = sp(22 * u), letterSpacing = .04.em,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = d(10 * u)))
        Text("${ar.albums.size} album${if (ar.albums.size > 1) "s" else ""}", color = st.sub, fontFamily = CondFont, fontSize = sp(16 * u))
    }
}

@Composable
private fun WallTape(a: Album, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(app.cassettemate.cassette.Tape.W / app.cassettemate.cassette.Tape.H)) {
        val bmp by produceState<Bitmap?>(null, a.key) { value = withContext(Dispatchers.Default) { Spines.tape(a) } }
        val press = remember { MutableInteractionSource() }
        val pressed by press.collectIsPressedAsState()
        val sc by animateFloatAsState(if (pressed) .97f else 1f, tween(150), label = "tape")
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = sc; scaleY = sc }.clickable(press, null, onClick = onClick)) {
            bmp?.let { Image(it.asImageBitmap(), "${a.artist}, ${a.title}", Modifier.fillMaxSize()) }
        }
    }
}

@Composable
private fun NavButton(label: String?, on: Boolean, st: OrgStyle, u: Float, width: Dp, onClick: () -> Unit) {
    val density = LocalDensity.current
    fun sp(px: Float) = with(density) { px.toSp() }
    fun d(px: Float) = with(density) { px.toDp() }
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    Box(
        Modifier.width(width).height(d(60 * u)).offset(y = if (pressed) d(2 * u) else 0.dp)
            .drawBehind {
                drawRoundRect(st.btnDrop, Offset(0f, 3 * u), size, CornerRadius(6 * u))
                if (on) drawRoundRect(st.ring, Offset(-2 * u, -2 * u), Size(size.width + 4 * u, size.height + 4 * u), CornerRadius(8 * u))
            }
            .clip(RoundedCornerShape(d(6 * u))).background(if (on) st.btnOn else st.btn)
            .clickable(press, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (on) st.btnOnText else st.btnText
        if (label != null) Text(label.uppercase(), color = ink, fontFamily = CondFont, fontWeight = FontWeight.Bold, fontSize = sp(if (width.value * density.density < 150 * u) 19 * u else 22 * u),
            letterSpacing = .14.em, maxLines = 1, softWrap = false)
        else CrateIcon(ink, d(32 * u))
    }
}

/** The organiser button's icon: a crate of tapes (from the mock-up). */
@Composable
private fun CrateIcon(c: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val k = this.size.width / 40f
        fun r(x: Float, y: Float, w: Float, h: Float, a: Float) = drawRoundRect(c.copy(alpha = a), Offset(x * k, y * k), Size(w * k, h * k), CornerRadius(k))
        r(9f, 5f, 4.6f, 15f, .55f); r(15.2f, 3f, 4.6f, 17f, .8f); r(21.4f, 6f, 4.6f, 14f, .6f); r(27.6f, 4f, 4.6f, 16f, .75f)
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(4 * k, 17 * k); lineTo(36 * k, 17 * k); lineTo(33.5f * k, 35 * k); lineTo(6.5f * k, 35 * k); close() }
        drawPath(p, c)
        drawRoundRect(Color(0x73000000), Offset(15 * k, 23 * k), Size(10 * k, 3.4f * k), CornerRadius(1.7f * k))
    }
}

/** What's playing, at the end of the menu: tap to go back to the cassette. */
@Composable
private fun NowPill(s: SessionInfo?, art: Bitmap?, portrait: Boolean, u: Float, onClick: () -> Unit) {
    val density = LocalDensity.current
    fun sp(px: Float) = with(density) { px.toSp() }
    fun d(px: Float) = with(density) { px.toDp() }
    Row(
        Modifier.height(d(60 * u)).then(if (portrait) Modifier else Modifier.width(d(250 * u)))
            .clip(RoundedCornerShape(d(10 * u))).background(Color(0x59000000)).clickable(onClick = onClick)
            .padding(start = d(6 * u), end = d(if (portrait) 6 * u else 14 * u)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(10 * u)),
    ) {
        Box(Modifier.size(d(48 * u)).clip(RoundedCornerShape(d(4 * u))).background(Color(0xFF26201A)), contentAlignment = Alignment.Center) {
            if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text("▶", color = Color(0xFFF3E6D0), fontSize = sp(20 * u))
        }
        if (!portrait) Text(
            if (s == null) "Back to the deck" else "${if (s.isPlaying) "▶" else "❚❚"}  ${s.title ?: ""}",
            color = Color(0xFFF3E6D0), fontFamily = CondFont, fontWeight = FontWeight.SemiBold, fontSize = sp(18 * u), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class Empty { PERMISSION, LOADING, NOTHING, PLAYLISTS, LOADING_PLAYLISTS }

@Composable
private fun EmptyState(e: Empty, st: OrgStyle, u: Float, onAllow: () -> Unit) {
    val density = LocalDensity.current
    fun sp(px: Float) = with(density) { px.toSp() }
    fun d(px: Float) = with(density) { px.toDp() }
    val (title, body) = when (e) {
        Empty.PERMISSION -> "Let Cassette Mate read your music" to
            "To fill the rack with your albums, Android needs you to allow reading music and audio files. " +
            "Cassette Mate only reads them: it never changes, moves or deletes anything.\n\n" +
            "Tap the button, then choose Allow."
        Empty.LOADING -> "Reading your music…" to "Looking through the memory card for albums. The first time can take a moment."
        Empty.NOTHING -> "No music found yet" to
            "Android hasn't listed any music on this player. Copy albums into a folder on the memory card (one folder per album is best), " +
            "then give Android a minute to notice them. They'll appear here by themselves."
        Empty.PLAYLISTS -> "No playlists yet" to
            "Playlists saved as M3U files in the Namida/M3U Playlists folder show up here as mixtapes. " +
            "They're only ever read, never changed."
        Empty.LOADING_PLAYLISTS -> "Reading playlists…" to "Matching them up with your albums."
    }
    Column(
        Modifier.fillMaxSize().padding(d(40 * u)), verticalArrangement = Arrangement.spacedBy(d(14 * u), Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = st.head, fontFamily = CondFont, fontWeight = FontWeight.Bold, fontSize = sp(36 * u), textAlign = TextAlign.Center)
        Text(body, color = st.head.copy(alpha = .85f), fontSize = sp(22 * u), textAlign = TextAlign.Center, lineHeight = sp(30 * u))
        if (e == Empty.PERMISSION) {
            Spacer(Modifier.height(d(8 * u)))
            Box(
                Modifier.height(d(64 * u)).clip(RoundedCornerShape(d(8 * u))).background(st.btnOn).clickable(onClick = onAllow).padding(horizontal = d(28 * u)),
                contentAlignment = Alignment.Center,
            ) { Text("ALLOW READING MUSIC", color = st.btnOnText, fontFamily = CondFont, fontWeight = FontWeight.Bold, fontSize = sp(24 * u), letterSpacing = .1.em) }
        }
    }
}
