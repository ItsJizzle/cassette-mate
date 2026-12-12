package app.cassettemate.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.cassettemate.cassette.CaseGeom
import app.cassettemate.cassette.Blur
import app.cassettemate.cassette.CaseRenderer
import app.cassettemate.cassette.CaseState
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.Fonts
import app.cassettemate.cassette.M4
import app.cassettemate.cassette.Pose
import app.cassettemate.cassette.Quat
import app.cassettemate.cassette.Tape
import app.cassettemate.cassette.V3
import app.cassettemate.library.Album
import app.cassettemate.library.AlbumArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

// the mock-up's timings and easings
private const val CASE_IN_MS = 900
private const val CASE_FACE_MS = 420
private const val LID_OPEN_MS = 640
private const val TAPE_SLIDE_MS = 520
private const val TAPE_TO_DECK_MS = 720
private const val CASE_TILT = 28f
private const val LID_ANGLE = -112f
private val CASE_EASE = CubicBezierEasing(.2f, .8f, .2f, 1f)

private class CaseData(
    val art: Bitmap?, val look: CassetteLook, val spine: SpineColours, val layout: app.cassettemate.cassette.LabelLayout,
    val scan: Bitmap?, val lettering: app.cassettemate.cassette.ArtistLettering?,
    val made: Fronts.Made?,      // the made-up front, when there's no real one (then [scan] is its picture)
)

/**
 * The album's case: it slides out of the rack and turns to show its front. Upright, swipe sideways to turn it over
 * and read the track list on the back insert; on its side the list is a fold-out insert beside it. Tap the case (or
 * a track) to load it: the case turns hinge-away and tips back, the lid swings up, the tape slides out of its pocket
 * and drops into the deck, and the music starts. A tap skips all that. Swipe down, Back or LIBRARY goes back.
 */
@Composable
fun CaseScreen(
    album: Album,
    from: androidx.compose.ui.geometry.Rect?,
    nowIndex: Int,
    onPrepare: (Int) -> Unit,
    onFly: () -> Unit,
    onDone: () -> Unit,
    onLibrary: () -> Unit,
    onShown: () -> Unit = {},
    resumeIndex: Int = 0,   // the track a tap on the case starts from: where a book was put down
) {
    val ctx = LocalContext.current
    var frontTick by remember(album.key) { mutableStateOf(0) }
    val data by produceState<CaseData?>(null, album.key, frontTick) {
        value = withContext(Dispatchers.IO) {
            val art = AlbumArt.load(album, 1600).bitmap
            val layout = LabelMemory(ctx).get(album.key)
            val lt = app.cassettemate.cassette.Lettering.load(ctx, album.artist)
            val scan = AlbumArt.cassette(album, 1600)?.bitmap
            val look = CassetteLook.from(art, ownLabelText(album, 0).lettered(lt), layout)
            // no real cassette front: one is made from the cover
            val made = if (scan == null && art != null) runCatching { Fronts.make(ctx, album, art, look.pal, lt) }.getOrNull() else null
            CaseData(art, look, Spines.load(album).colours, layout, scan ?: made?.bitmap, lt, made)
        }
    }
    // The track marked as playing on the back insert, held still once a tape is being loaded: loading makes this
    // album the playing one, and rebuilding the case for that mid-animation stalled it and swung it back to rest.
    var loadingTape by remember(album.key) { mutableStateOf(false) }
    var marked by remember(album.key) { mutableStateOf(nowIndex) }
    if (!loadingTape) marked = nowIndex
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val d = data
        // The case is built and all its faces painted (and handed to the GPU) off the main thread before it shows,
        // so its first frames have nothing to do but move it. A new one (another front, the screen turning) is built
        // the same way while the old one stays up.
        var built by remember { mutableStateOf<CaseBuilt?>(null) }
        LaunchedEffect(d, wPx, hPx, marked) {
            if (d == null) return@LaunchedEffect
            val b = withContext(Dispatchers.Default) { buildCase(album, d, wPx, hPx, marked) }
            val old = built
            built = b
            withFrameNanos { }
            onShown()   // the room is drawn: what's under it can stop drawing
            withFrameNanos { }   // the old pictures may still be on their way to the screen
            old?.release()
        }
        DisposableEffect(Unit) { onDispose { built?.release() } }
        val b = built
        // while the cover loads the rack stays in view (it's only a moment), but taps wait for the case
        if (d == null || b == null) { Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }); return@BoxWithConstraints }
        CaseStage(album, d, b, wPx, hPx, from, nowIndex, resumeIndex, { loadingTape = true; onPrepare(it) }, onFly, onDone, onLibrary) {
            Fronts.next(ctx, album); frontTick++
        }
    }
}

/** A case ready to show: its renderer with every face painted, where it sits, and the room's blurred light. */
private class CaseBuilt(val cr: CaseRenderer, val g: CaseGeom, val deckS: Float, val bgBlur: Bitmap?) {
    fun release() { cr.tape?.release(); cr.release(); bgBlur?.recycle() }
}

/** Builds the case for a [wPx] × [hPx] screen and paints everything it will draw. Off the main thread. */
private suspend fun buildCase(album: Album, d: CaseData, wPx: Float, hPx: Float, nowIndex: Int): CaseBuilt = coroutineScope {
    val g = CaseGeom.of(wPx, hPx)
    // the deck's own tape size, so the flying tape lands exactly where the player draws it
    val deckS = Tape.fitScale(maxOf(wPx, hPx), minOf(wPx, hPx))
    val cr = traced("CM case renderer") {
        CaseRenderer(album, d.art, d.look.pal, Triple(d.spine.bg, d.spine.acc, d.spine.fg), g, nowIndex,
            null, d.scan, d.lettering)
    }
    // the cassette takes as long to make as all the case's faces together, so the two are done side by side
    val tape = launch {
        cr.tape = traced("CM case cassette") { CassetteRenderer(d.look, deckS, g.portrait) }
        cr.warmTape(deckS)
    }
    cr.warm()
    tape.join()
    cr.prepare()
    // the room behind it, lit by the cover: blurred smooth (a 16-pixel thumbnail stretched over the screen was blocky)
    val blur = d.art?.let { traced("CM case room") { Blur.soft(it, 64, 3) } }?.also { it.prepareToDraw() }
    CaseBuilt(cr, g, deckS, blur)
}

@Composable
private fun CaseStage(
    album: Album, d: CaseData, built: CaseBuilt, wPx: Float, hPx: Float, from: androidx.compose.ui.geometry.Rect?, nowIndex: Int,
    resumeIndex: Int, onPrepare: (Int) -> Unit, onFly: () -> Unit, onDone: () -> Unit, onLibrary: () -> Unit, onFront: () -> Unit,
) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    fun sp(px: Float) = with(density) { px.toSp() }
    val g = built.g
    val u = g.u
    val portrait = g.portrait
    val deckS = built.deckS
    val cr = built.cr
    val bgBlur = built.bgBlur

    var caseRot by remember { mutableFloatStateOf(0f) }
    var flipped by remember { mutableStateOf(false) }
    fun rest() = Pose(ry = caseRot + (if (g.flip) 14f else 24f), rx2 = if (flipped) 3f else 4f)
    val start = remember(from) {
        if (from != null) Pose(tx = from.center.x - g.cx, ty = from.center.y - g.cy, rz = 90f, ry = 90f, scale = from.width / g.bh)
        else Pose(ry = 60f, scale = .9f)
    }
    var pose by remember { mutableStateOf(start) }
    var lid by remember { mutableFloatStateOf(0f) }
    var slide by remember { mutableFloatStateOf(0f) }
    var scroll by remember { mutableFloatStateOf(0f) }
    var tapeInLid by remember { mutableStateOf(true) }
    var fly by remember { mutableFloatStateOf(-1f) }       // the tape's flight into the deck, 0..1
    var fly0 by remember { mutableStateOf<Triple<Quat, V3, Float>?>(null) }
    // how the tape ends its flight: turned as the deck will be once the screen turns back to it (90° or 270° from
    // an upright screen, as the activity decides; level in landscape), so it lands exactly where the deck draws it
    val act = LocalContext.current as? app.cassettemate.MainActivity
    var landTurn by remember { mutableFloatStateOf(if (portrait) 90f else 0f) }
    var bgAlpha by remember { mutableFloatStateOf(1f) }
    var uiAlpha by remember { mutableFloatStateOf(0f) }
    var loading by remember { mutableStateOf<Job?>(null) }
    var poseJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    fun state() = CaseState(pose, lid, slide, tapeInLid, scroll)

    fun poseTo(to: Pose, ms: Int, ease: CubicBezierEasing) {
        poseJob?.cancel()
        val f = pose
        poseJob = scope.launch { animate(0f, 1f, animationSpec = tween(ms, easing = ease)) { v, _ -> pose = f.lerp(to, v) } }
    }

    // out of the rack, turning from the spine to the front
    LaunchedEffect(cr) {
        poseTo(rest(), CASE_IN_MS, CASE_EASE)
        animate(0f, 1f, animationSpec = tween(700, delayMillis = 350)) { v, _ -> uiAlpha = v }
    }

    fun flip(dir: Int) {
        caseRot += 180f * dir; flipped = !flipped
        poseTo(rest(), CASE_IN_MS, CASE_EASE)
    }

    fun load(ti: Int) {
        if (loading != null) return
        onPrepare(ti)
        // at full length, whatever Android's animation speed says: loading a tape is meant to be watched (a tap skips it)
        loading = scope.launch {
            atFullSpeed {
                launch { animate(uiAlpha, 0f, animationSpec = tween(250)) { v, _ -> uiAlpha = v } }
                // another track: its name goes on the label while the case turns
                val relabel = if (ti == 0) null else launch(Dispatchers.Default) {
                    val old = cr.tape
                    cr.retape(CassetteRenderer(CassetteLook.from(d.art, ownLabelText(album, ti).lettered(d.lettering), d.layout), deckS, portrait), deckS)
                    old?.release()
                }
                // 1. the case turns hinge-away and tips back, as if held in your hand
                val face = (caseRot / 360f).roundToInt() * 360f
                caseRot = face; flipped = false
                val hold = Pose(
                    tx = g.ox + g.dw / 2 - g.cx, ty = g.oy + g.dh * (if (portrait) .7f else .76f) - g.cy,
                    rx = CASE_TILT, rz = 90f, ry = face, rx2 = 0f, scale = if (portrait) .62f else .7f,
                )
                poseJob?.cancel()
                val p0 = pose
                animate(0f, 1f, animationSpec = tween(CASE_FACE_MS, easing = CubicBezierEasing(.3f, .6f, .3f, 1f))) { v, _ -> pose = p0.lerp(hold, v) }
                relabel?.join()
                // 2. the lid swings open on its hinge, the tape in its pocket rising with it
                animate(0f, LID_ANGLE, animationSpec = tween(LID_OPEN_MS, easing = CubicBezierEasing(.3f, .7f, .3f, 1f))) { v, _ -> lid = v }
                // 3. the tape slides up out of the pocket, away from the hinge
                animate(0f, cr.ts * .55f, animationSpec = tween(TAPE_SLIDE_MS, easing = CubicBezierEasing(.45f, .05f, .3f, 1f))) { v, _ -> slide = v }
                // 4. it straightens up and drops into the deck while the case fades away
                val long = Tape.W * deckS
                val m0 = cr.tapeM(state()) * M4.scale(cr.tl / long)
                val s0 = m0.dir(1f, 0f, 0f).len()
                fly0 = Triple(Quat.of(m0, s0), m0.apply(0f, 0f), s0)
                landTurn = (act?.deckTurn() ?: (if (portrait) 90 else 0)).toFloat()
                tapeInLid = false; fly = 0f
                onFly()
                // the deck coming back under the case holds the R4 up for a moment (0.2 s): let that pass with the tape
                // still in its case, so it isn't half way across by the time it's next drawn
                repeat(3) { withFrameNanos { } }
                launch { animate(1f, 0f, animationSpec = tween(450, easing = LinearEasing)) { v, _ -> bgAlpha = v } }
                animate(0f, 1f, animationSpec = tween(TAPE_TO_DECK_MS, easing = CubicBezierEasing(.4f, 0f, .2f, 1f))) { v, _ -> fly = v }
                done()
            }
        }
    }

    fun skip() { loading?.cancel(); done() }

    BackHandler { if (loading != null) skip() else onLibrary() }

    val flipNow by rememberUpdatedState<(Int) -> Unit> { flip(it) }
    val loadNow by rememberUpdatedState<(Int) -> Unit> { load(it) }
    val skipNow by rememberUpdatedState<() -> Unit> { skip() }
    val libNow by rememberUpdatedState(onLibrary)

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().pointerInput(cr) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (loading != null) { down.consume(); skipNow(); return@awaitEachGesture }
                val st = state()
                val back = cr.onBack(st, down.position.x, down.position.y)
                val inList = back != null && cr.inList(back.second) && cr.maxScroll > 0f
                var last = down.position
                var scrolling = false
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    val tot = c.position - down.position
                    if (inList && !scrolling && abs(tot.y) > 12 * u && abs(tot.y) > abs(tot.x)) scrolling = true
                    if (scrolling) {
                        scroll = (scroll - (c.position.y - last.y)).coerceIn(0f, cr.maxScroll)
                        c.consume()
                    }
                    last = c.position
                    if (!c.pressed) break
                }
                if (scrolling) return@awaitEachGesture
                val dx = last.x - down.position.x; val dy = last.y - down.position.y
                when {
                    abs(dx) > 70 * u && abs(dx) > abs(dy) && g.flip -> flipNow(sign(dx).toInt())
                    dy > 120 * u && abs(dy) > abs(dx) -> libNow()
                    abs(dx) < 10 * u && abs(dy) < 10 * u -> {
                        if (back != null) cr.trackAt(back.second, scroll)?.let { loadNow(it) }
                        else if (cr.hits(st, down.position.x, down.position.y) && cr.frontShowing(st)) loadNow(resumeIndex)
                    }
                }
            }
        }) {
            drawIntoCanvas { cv ->
                val n = cv.nativeCanvas
                // the room: dark, lit by the album's colours
                if (bgAlpha > 0f) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    val a = (255 * bgAlpha).toInt()
                    p.shader = RadialGradient(size.width * .4f, size.height * .45f, maxOf(size.width, size.height) * .75f,
                        0xFF2A2B31.toInt(), 0xFF0B0B0D.toInt(), Shader.TileMode.CLAMP)
                    p.alpha = a; n.drawRect(0f, 0f, size.width, size.height, p); p.shader = null
                    bgBlur?.let { b ->
                        p.alpha = (a * .5f).toInt()
                        n.drawBitmap(b, null, RectF(-80 * u, -80 * u, size.width + 80 * u, size.height + 80 * u), p)
                        p.color = android.graphics.Color.BLACK; p.alpha = (a * .55f).toInt()
                        n.drawRect(0f, 0f, size.width, size.height, p)
                    }
                    cr.draw(n, state(), bgAlpha)
                }
                // the tape on its way into the deck
                val f0 = fly0
                if (fly >= 0f && f0 != null) {
                    val end = landTurn
                    val q1 = Quat.of(M4.rotZ(end), 1f)
                    val cx = wPx / 2; val cy = hPx / 2
                    val mid = V3(cx, cy - 22 * u, 30 * u)
                    val (q, t, s) = if (fly < .8f) {
                        val k = fly / .8f
                        Triple(Quat.slerp(f0.first, q1, k), f0.second + (mid - f0.second) * k, f0.third + (1.02f - f0.third) * k)
                    } else {
                        val k = (fly - .8f) / .2f
                        Triple(q1, mid + (V3(cx, cy, 0f) - mid) * k, 1.02f + (1f - 1.02f) * k)
                    }
                    cr.drawFlyingTape(n, M4.of(q, t, s), deckS, fly)
                }
            }
        }

        // landscape: the track list is a fold-out insert beside the case (its fade is read while drawing, so the
        // rows aren't rebuilt on every frame of it)
        if (!g.flip) FoldOut(album, d, g, nowIndex, { uiAlpha }) { loadNow(it) }

        // LIBRARY, and turning the case over: under the case (on its side, in the strip below it, a size smaller)
        val btnH = if (g.flip) 64 * u else 46 * u
        val btnY = if (g.flip) hPx - 14 * u - btnH else minOf(g.oy + g.by + g.bh + 6 * u, hPx - 4 * u - btnH)
        Row(
            Modifier.offset { IntOffset(g.bx.toInt(), btnY.toInt()) }.width(dp(g.bw)).graphicsLayer { alpha = uiAlpha },
            horizontalArrangement = Arrangement.spacedBy(dp(14 * u), Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            val btn = Modifier.height(dp(btnH)).clip(RoundedCornerShape(dp(btnH / 2))).background(Color(0x73000000))
            Box(btn.clickable { libNow() }.padding(horizontal = dp(22 * u)), contentAlignment = Alignment.Center) {
                Text("◂ LIBRARY", color = Color.White, fontFamily = FontFamily(Fonts.cond(600)), fontSize = sp(btnH * .3f), letterSpacing = .14.em)
            }
            if (g.flip) Box(btn.width(dp(64 * u)).clickable { flipNow(1) }, contentAlignment = Alignment.Center) {
                Text("⟲", color = Color.White, fontSize = sp(28 * u))
            }
            // a made-up front: try the other layouts (the app's own pick, then each in turn)
            d.made?.let { m ->
                Box(btn.clickable { onFront() }.padding(horizontal = dp(18 * u)), contentAlignment = Alignment.Center) {
                    Text("FRONT ⇄ ${if (m.chosen) m.layout.title.uppercase() else "AUTO"}", color = Color.White,
                        fontFamily = FontFamily(Fonts.cond(600)), fontSize = sp(btnH * .26f), letterSpacing = .1.em, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** The fold-out insert: paper, the album heading, and the tracks in big rows. Tap one to start there. */
@Composable
private fun FoldOut(album: Album, d: CaseData, g: CaseGeom, now: Int, alpha: () -> Float, onTrack: (Int) -> Unit) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    fun sp(px: Float) = with(density) { px.toSp() }
    val u = g.u
    val pal = d.look.pal
    val paper = Color(pal.paper.argb()); val ink = Color(pal.ink.argb()); val accent = Color(pal.stripe.argb())
    val cond = FontFamily(Fonts.cond(600))
    Column(
        Modifier.offset { IntOffset(g.fx.toInt(), g.by.toInt()) }.width(dp(g.fw)).height(dp(g.bh))
            .graphicsLayer { val a = alpha(); this.alpha = a; translationX = (1 - a) * 30 * u }
            .clip(RoundedCornerShape(dp(3 * u))).background(paper).padding(horizontal = dp(26 * u), vertical = dp(22 * u)),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = dp(10 * u), end = dp(10 * u), bottom = dp(10 * u)), verticalAlignment = Alignment.Bottom) {
            Text(album.title, color = ink, fontFamily = FontFamily(Fonts.cond(700)), fontSize = sp(42 * u), lineHeight = 1.05.em, maxLines = 2,
                modifier = Modifier.weight(1f))
            Text(album.year?.toString() ?: "", color = ink.copy(alpha = .8f), fontFamily = cond, fontWeight = FontWeight.Bold, fontSize = sp(24 * u), letterSpacing = .1.em)
        }
        Box(Modifier.fillMaxWidth().height(dp(2 * u)).background(ink))
        val multi = album.tracks.any { it.disc > 1 }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            itemsIndexed(album.tracks) { i, t ->
                if (multi && (i == 0 || album.tracks[i - 1].disc != t.disc)) {
                    Text("SIDE ${'A' + (t.disc - 1).coerceIn(0, 25)}", color = ink.copy(alpha = .6f), fontFamily = cond, fontWeight = FontWeight.Bold,
                        fontSize = sp(18 * u), letterSpacing = .3.em, modifier = Modifier.padding(top = dp(14 * u), bottom = dp(4 * u)))
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = dp(92 * u)).clip(RoundedCornerShape(dp(10 * u))).clickable { onTrack(i) }
                        .padding(horizontal = dp(10 * u), vertical = dp(8 * u)),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(dp(16 * u)),
                ) {
                    Box(Modifier.size(dp(32 * u * 1.08f)).clip(CircleShape).background(ink), contentAlignment = Alignment.Center) {
                        Text((if (t.no > 0) t.no else i + 1).toString(), color = paper, fontFamily = cond, fontWeight = FontWeight.Bold, fontSize = sp(32 * u * .72f),
                            style = TextStyle(lineHeight = 1.em, platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)))
                    }
                    Text(t.title, color = if (i == now) accent else ink, fontFamily = cond, fontWeight = FontWeight.SemiBold, fontSize = sp(32 * u),
                        lineHeight = 1.12.em, modifier = Modifier.weight(1f))
                    Text(CaseRenderer.mmss(t.durationMs), color = ink.copy(alpha = .6f), fontFamily = cond, fontSize = sp(32 * u * .8f))
                }
                Box(Modifier.fillMaxWidth().height(dp(u)).background(ink.copy(alpha = .18f)))
            }
        }
    }
}
