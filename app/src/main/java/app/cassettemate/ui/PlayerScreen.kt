package app.cassettemate.ui

import app.cassettemate.cassette.Design
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import android.content.Context
import app.cassettemate.cassette.TopButtons
import app.cassettemate.playback.CueSound
import app.cassettemate.playback.Sleep
import app.cassettemate.playback.SleepTimer
import app.cassettemate.playback.WIND_X
import app.cassettemate.playback.trackUri
import android.media.session.PlaybackState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.LinearEasing
import app.cassettemate.cassette.EjectFlight
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.keyframes
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import android.graphics.RectF
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import app.cassettemate.cassette.Lettering
import app.cassettemate.hunt.Finds
import app.cassettemate.hunt.HuntSettings
import app.cassettemate.library.Album
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameMillis
import app.cassettemate.cassette.CassetteLook
import app.cassettemate.cassette.CassetteRenderer
import app.cassettemate.cassette.DeckRenderer
import app.cassettemate.cassette.Ballistics
import app.cassettemate.cassette.LevelMeter
import app.cassettemate.playback.BOOK_SKIP_MS
import app.cassettemate.playback.Levels
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.platform.LocalLayoutDirection
import app.cassettemate.cassette.LabelLayout
import app.cassettemate.cassette.LabelText
import app.cassettemate.cassette.LidKind
import app.cassettemate.cassette.LidRenderer
import app.cassettemate.cassette.Tape
import app.cassettemate.media.SessionInfo
import app.cassettemate.media.SessionWatcher
import app.cassettemate.media.Transport
import app.cassettemate.media.ViewerState
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** How long the head plate takes to rise into the cassette, and how far below it starts (clear of the openings). */
private const val HEAD_MS = 560
private const val HEAD_DROP_MM = 7f
/** Where the head rests while paused: backed off the tape, but not right down. */
private const val HEAD_PAUSED = .62f
/** A single tap waits this long in case it's the start of a double-tap. */
private const val TAP_WAIT = 260L
private const val SWIPE_HOLD_MS = 350L   // a swipe whose finger then rests this long winds the tape instead of skipping
/** Winding speed with FF/REW held, times normal speed. */
/** The lid's swing: open is 104° towards you (past flat, out of the way), shutting has a small slam. */
/** The label on the cassette, in millimetres: a long press on it opens the art full screen. */
private val LABEL_RECT = android.graphics.RectF(7f, 6.5f, 7f + 86.4f, 6.5f + 41.1f)
private const val LONG_PRESS_MS = 550L
private const val LID_MS = 620
private const val LID_OPEN_DEG = -104f
private val LID_OPENING = CubicBezierEasing(.4f, 0f, .6f, 1f)
private val LID_SHUTTING = CubicBezierEasing(.5f, 0f, .3f, 1.12f)

/** Ejecting: the tape's way out (going back in is the same, backwards), and how long the bare deck shows. */
private const val EJECT_MS = 650
private const val BARE_MS = 350L
/** How far above or below the eject button a tap on the left plate still counts, mm. */

/** The screen's edges at the deck's two ends (its left, then its right), from the edges of a screen it's turned [turn] in. */
internal fun <T> deckEnds(turn: Int, left: T, top: T, right: T, bottom: T): Pair<T, T> = when (turn) {
    90 -> top to bottom
    270 -> bottom to top
    else -> left to right
}

/** Which label style each album uses, remembered between runs. */
internal class LabelMemory(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("labels", Context.MODE_PRIVATE)
    fun get(album: String) = LabelLayout.entries.getOrElse(prefs.getInt(album, 0)) { LabelLayout.ART_SMART }
    fun set(album: String, l: LabelLayout) = prefs.edit().putInt(album, l.ordinal).apply()
}

/** A cheap fingerprint, so the cassette is only rebuilt when the art really changes (sessions hand over a new Bitmap every update). */
private fun artKey(b: Bitmap?): String {
    if (b == null || b.isRecycled) return "none"
    if (b.config == Bitmap.Config.HARDWARE) return "${b.width}x${b.height}"
    var h = 17L
    for (i in 1..4) for (j in 1..4) h = h * 31 + b.getPixel(b.width * i / 5, b.height * j / 5)
    return "${b.width}x${b.height}:$h"
}

private fun labelText(s: SessionInfo?): LabelText = if (s == null)
    LabelText("Nothing playing", "Cassette Mate", "Start a track in your player")
else LabelText(
    title = s.title ?: "Unknown track",
    artist = s.albumArtist ?: s.artist ?: "Unknown artist",
    album = s.album ?: "",
    year = if (s.year > 0) s.year.toString() else "",
    side = 'A' + ((s.discNo.toInt() - 1).coerceIn(0, 25)),
    trackNo = s.trackNo.toInt(),
    trackCount = s.trackCount.toInt(),
    via = s.appLabel,
)

/** The label for the own player: everything from the library, which knows more than the session does. */
internal fun ownLabelText(album: Album, index: Int): LabelText {
    val t = album.tracks[index]
    return LabelText(
        title = t.title,
        artist = album.artist,
        album = album.title,
        year = album.year?.toString() ?: "",
        side = 'A' + ((t.disc - 1).coerceIn(0, 25)),
        trackNo = if (t.no > 0) t.no else index + 1,
        trackCount = album.tracks.count { it.disc == t.disc },
        via = "Cassette Mate",
    )
}

/**
 * The playing screen: the inside of a personal player with the cassette in it, driven by whatever the
 * other player (Namida etc.) is playing. Tap plays/pauses, double-tap changes the label style,
 * a swipe on the cassette skips tracks (right for the next, left for the one before). The green screw (top left) opens the library, the red one the track list.
 * On the deck itself: the sleep timer and settings at the top of its side plates, eject and the lids at the bottom.
 */
@Composable
fun PlayerScreen(state: ViewerState, watcher: SessionWatcher, library: Library, covered: Boolean = false, hideTape: Boolean = false,
                 onSettings: () -> Unit, onLibrary: () -> Unit, onCase: (Album) -> Unit = {},
                 incoming: Long? = null, libraryGone: Boolean = true, onLanded: () -> Unit = {}) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val memory = remember { LabelMemory(ctx) }
    val info = state.active
    // the own player: the album straight from the library (full-size art, year, disc), found by the track's id
    val ownHit = if (info?.own == true) info.mediaId?.toLongOrNull()?.let { library.find(it) } else null
    val ownAlbum = ownHit?.first
    // the keys and the screw keep the handlers they were first given, so they read the album through this
    val ownAlbumNow = rememberUpdatedState(ownAlbum)
    val onCaseNow = rememberUpdatedState(onCase)
    val albumKey = ownAlbum?.key ?: "${info?.albumArtist ?: info?.artist}|${info?.album}"
    var layout by remember(albumKey) { mutableStateOf(memory.get(albumKey)) }
    val text0 = if (ownHit != null) ownLabelText(ownHit.first, ownHit.second) else labelText(info)
    // the band's own logo, or lettering to suit their genre (found in the background; the plain label until then)
    val hsN by HuntSettings.changes.collectAsState()
    val fcN by Finds.changes.collectAsState()
    val lettering by produceState(Lettering.cached(text0.artist), text0.artist, hsN, fcN) {
        value = if (info == null) null else withContext(Dispatchers.IO) { Lettering.load(ctx, text0.artist) }
    }
    val text = text0.lettered(lettering)
    var artFor by remember { mutableStateOf<String?>(null) }   // whose [libArt] is: it holds the last one while loading
    val libArt by produceState<AlbumArt.Art?>(null, ownAlbum?.key) {
        value = ownAlbum?.let { a -> withContext(Dispatchers.IO) { AlbumArt.load(a, 1600) } }
        artFor = ownAlbum?.key
    }
    val art = if (ownAlbum != null) libArt?.bitmap ?: info?.art else info?.art
    val aKey = artKey(art)
    var badge by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf(false) }   // the art viewer is open
    var badgeN by remember { mutableIntStateOf(0) }
    LaunchedEffect(badgeN) { if (badgeN > 0) { delay(650); badge = null } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0B0D))) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val upright = hPx > wPx
        // The deck is always drawn in landscape. Held upright, the screen is upright too (so Android's swipes are along
        // the real bottom), and the deck is the same picture turned to lie along it, so nothing has to be rebuilt and
        // nothing jumps at the turn.
        val fw = max(wPx, hPx)
        val fh = min(wPx, hPx)
        val s = Tape.fitScale(fw, fh)
        val turnDeg = if (upright) ((ctx as? app.cassettemate.MainActivity)?.deckTurn() ?: 90).toFloat() else 0f
        val deck = remember(fw, fh, s) { DeckRenderer(fw / s, fh / s, s) }
        // a picked tape isn't made until its own art is in: no sense building it with the last one's first
        val (parts, partsCurrent) = rememberDeckParts(art, aKey, text, layout, deck, s, fw, fh, gather = covered || hideTape,
            wait = incoming != null && ownAlbum != null && artFor != ownAlbum.key)
        val renderer = parts.renderer
        /** Puts the canvas in the cassette's millimetres, centred (and turned when upright). */
        fun toTapeFrame(n: android.graphics.Canvas) {
            n.translate(wPx / 2f, hPx / 2f)
            if (turnDeg != 0f) n.rotate(turnDeg)
            n.scale(s, s)
            n.translate(-Tape.W / 2, -Tape.H / 2)
        }
        // the head plate: 1 is right up in the cassette, against the tape; 0 is down clear of it
        val headIn = remember { Animatable(0f) }

        DisposableEffect(deck) { onDispose { deck.release() } }
        val flight = remember(fh, s) { EjectFlight(s, fh) }
        DisposableEffect(flight) { onDispose { flight.release() } }

        // winding with its sound on pauses the player, which a real deck doesn't show: the keys and lamp stay as playing
        var windPaused by remember { mutableStateOf<String?>(null) }   // whose player we paused
        val playing = info?.isPlaying == true || windPaused != null
        // the lamp behind the tape window: warms up as playing starts, dies away a little quicker
        val lamp = remember { Animatable(0f) }
        LaunchedEffect(playing) { lamp.animateTo(if (playing) 1f else 0f, tween(if (playing) 600 else 320)) }
        // the screen stays on while the cassette is showing and music plays (a setting); paused, the normal timeout applies
        val view = LocalView.current
        val screenOn = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("screenOn", true) }
        DisposableEffect(playing, screenOn) {
            view.keepScreenOn = playing && screenOn
            onDispose { view.keepScreenOn = false }
        }
        val paused = info?.stateCode == PlaybackState.STATE_PAUSED
        val scope = rememberCoroutineScope()
        // The head follows the transport, as on a real deck, whichever player and whatever pressed the button:
        // playing, it's up against the tape; paused, it backs off a little (head and pinch roller off the tape);
        // stopped, or with the tape ejected, it drops right down. A new tape starts with it down.
        var stopped by remember { mutableStateOf(false) }
        var ejected by remember { mutableStateOf(false) }
        LaunchedEffect(playing) { if (playing) { stopped = false; ejected = false } }
        val headTarget = when {
            hideTape -> 0f   // the tape is still on its way in from the case
            playing -> 1f
            ejected || stopped -> 0f
            paused -> HEAD_PAUSED
            else -> 0f
        }
        var headTape by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(albumKey, headTarget) {
            if (headTape != albumKey) { headTape = albumKey; headIn.snapTo(0f); delay(220) }
            if (headTarget == 1f) {
                if (headIn.value >= 1f) return@LaunchedEffect
                // a lever-like push up, a hard stop with a small clunk (and a haptic tick), then it settles
                val from = headIn.value
                val ms = (HEAD_MS * (1f - from * .5f)).toInt()
                launch { delay((ms * .76f).toLong()); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                headIn.animateTo(1f, keyframes {
                    durationMillis = ms
                    from at 0 using FastOutLinearInEasing
                    1f at (ms * .76f).toInt() using LinearOutSlowInEasing
                    .93f at (ms * .87f).toInt() using FastOutSlowInEasing
                    1f at ms
                })
            } else {
                // it falls back under its spring: quicker the further it goes
                headIn.animateTo(headTarget, tween(if (headTarget == 0f) 320 else 220, easing = FastOutSlowInEasing))
            }
        }
        val ui = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
        var keyStyle by remember { mutableStateOf(KeyStyle.entries.getOrElse(ui.getInt("keys", 0)) { KeyStyle.DECK }) }
        // 0 is no lid, then the lids in order; saved by name, so it stays the same lid when they change
        var lid by remember {
            mutableIntStateOf(LidKind.saved(ui.getString("lidName", null), ui.getInt("lid", 0))?.let { it.ordinal + 1 } ?: 0)
        }
        // the lid on the player: stays drawn while it swings away after being turned off
        var lidShown by remember { mutableStateOf(LidKind.entries.getOrNull(lid - 1)) }
        val lidR = remember(lidShown, fw, fh, s) { lidShown?.let { LidRenderer(it, fw / s, fh / s, s, ctx.assets) } }
        DisposableEffect(lidR) { onDispose { lidR?.release() } }
        var lidOpen by remember { mutableStateOf(false) }
        val lidA = remember { Animatable(0f) }          // 0 shut, 1 swung right open
        var lidJob by remember { mutableStateOf<Job?>(null) }
        var keysOpen by remember { mutableStateOf(false) }
        var lidMenu by remember { mutableStateOf(false) }       // the lids to choose from are out
        var sleepMenu by remember { mutableStateOf(false) }     // the sleep timer's choices are out
        val sleep by SleepTimer.state.collectAsState()
        val sleepMins = rememberMinutesLeft(sleep)
        val sleepLeft = if (sleepMins != null) "${sleepMins}m" else if (sleep == Sleep.TrackEnd) "END" else null
        val pressSleep = remember { Animatable(0f) }
        val pressSettings = remember { Animatable(0f) }
        // how far each guide is pushed in under a finger, 0 to 1: the eject guide on the left, the lid guide on the right
        val pressEject = remember { Animatable(0f) }
        val pressLid = remember { Animatable(0f) }
        val u = Design.flow(wPx, hPx)   // the mock-up's pixels on this screen

        // The level meter, where the screen has plain metal to spare for it. It reads the app's own player only, so
        // it's away while another app is being followed. A camera cutout at one end sends it to the other.
        remember { MeterPrefs.load(ctx) }
        val cutout = WindowInsets.displayCutout
        val way = LocalLayoutDirection.current
        val (cutLeft, cutRight) = deckEnds(
            turnDeg.toInt(), cutout.getLeft(density, way), cutout.getTop(density), cutout.getRight(density, way), cutout.getBottom(density),
        )
        val spot = LevelMeter.spot(fw / s, fh / s, s / density.density, cutLeft / s, cutRight / s)
        val meter = remember(spot, s) { spot?.let { LevelMeter(it, s) } }
        DisposableEffect(meter) { onDispose { meter?.release() } }
        val metered = meter != null && MeterPrefs.shown && info?.own == true
        val levels = remember { FloatArray(2) }
        val bars = remember { arrayOf(Ballistics(), Ballistics()) }
        val barsAt = remember { longArrayOf(0L) }
        val pressMeter = remember { Animatable(0f) }

        // winding (FF/REW held) and the STOP rewind show their own tape position until the player catches up
        var windDir by remember { mutableIntStateOf(0) }
        var shownPos by remember { mutableFloatStateOf(-1f) }
        val dur = info?.durationMs ?: 0L
        val windAt = remember { java.util.concurrent.atomic.AtomicLong() }   // where the tape is, for the sound's thread
        LaunchedEffect(windDir) {
            if (windDir != 0 && dur > 0) {   // nothing to wind through without a length
                if (shownPos < 0) shownPos = (watcher.state.value.active?.positionNow() ?: 0L).toFloat()
                windAt.set(shownPos.toLong())
                val now = watcher.state.value.active
                var cue: CueSound? = null
                if (now != null && ui.getBoolean("windSound", true)) {
                    // the player goes quiet while the tape's wound against the head, then carries on from where it got to
                    if (now.isPlaying || windPaused == now.pkg) { windPaused = now.pkg; watcher.send(now.pkg, Transport.PAUSE) }
                    cue = CueSound(ctx, if (now.own) trackUri(now.mediaId) else null, backwards = windDir < 0) { windAt.get() }
                }
                try {
                var last = withFrameMillis { it }
                while (true) withFrameMillis { t ->
                    shownPos = (shownPos + (t - last) * WIND_X * windDir).coerceIn(0f, dur.toFloat())
                    windAt.set(shownPos.toLong())
                    last = t
                }
                } finally { cue?.stop() }
            } else if (shownPos >= 0) {
                val paused = windPaused
                (paused ?: watcher.state.value.active?.pkg)?.let { watcher.seek(it, shownPos.toLong()) }
                paused?.let { watcher.send(it, Transport.PLAY) }
                delay(700)
                windPaused = null
                shownPos = -1f
            }
        }
        // leaving the deck mid-wind (the key's release never comes): the player isn't left paused
        DisposableEffect(Unit) { onDispose { windPaused?.let { watcher.send(it, Transport.PLAY) } } }

        var frame by remember { mutableLongStateOf(0L) }
        var falling by remember { mutableStateOf(false) }
        LaunchedEffect(playing) { if (!playing) { falling = true; delay(1200); falling = false } }
        val animate = (playing || falling && metered || renderer.marquees.isNotEmpty()) && !viewing && !covered   // nothing to draw under the viewer or the library
        val frameView = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(animate) {
            // each frame's gap is counted too, to weigh the cassette finishes against each other (Diagnostics)
            val period = (1e9 / (frameView.display?.refreshRate ?: 60f)).toLong()
            val half = app.cassettemate.cassette.DeckMotion.half
            var last = 0L
            while (animate) {
                withFrameNanos { t ->
                    if (last != 0L) app.cassettemate.cassette.DeckFrames.add(t - last, if (half) period * 2 else period)
                    last = t; frame = t / 1_000_000
                }
                // sit out the next screen refresh: waiting a little over one means the one after is the next taken
                if (half) delay(period * 6 / 5 / 1_000_000)
            }
        }

        fun say(t: String) { badge = t; badgeN++ }

        fun lidShut() = lidShown != null && !lidOpen
        /** Fully open and out of the way: the door isn't drawn, the CLOSE LID tab shows instead. */
        fun lidAway() = lidShown != null && lidOpen && lidA.value >= 1f && !lidA.isRunning
        fun setLidOpen(open: Boolean, instant: Boolean = false) {
            lidOpen = open
            lidJob?.cancel()
            lidJob = scope.launch {
                if (instant) { lidA.snapTo(if (open) 1f else 0f); return@launch }
                lidA.animateTo(if (open) 1f else 0f, tween(LID_MS, easing = if (open) LID_OPENING else LID_SHUTTING))
                if (!open) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)   // it clicks shut
            }
        }
        /** The lid at [index] in [LIDS] (0 is none): it drops into place, open, and swings shut. */
        fun chooseLid(index: Int) {
            lid = index
            val k = LidKind.entries.getOrNull(lid - 1)
            ui.edit().putString("lidName", k?.name ?: "").apply()
            if (k == null) {
                // off: the old lid swings open and goes
                setLidOpen(true)
                scope.launch { delay(LID_MS.toLong()); if (lid == 0) lidShown = null }
            } else {
                // a new lid drops into place, open, and swings shut
                lidShown = k
                setLidOpen(true, instant = true)
                scope.launch { delay(60); if (lidShown == k) setLidOpen(false) }
            }
            say(LIDS[lid])
        }
        fun nextLid() = chooseLid((lid + 1) % LIDS.size)
        // Eject: 0 the tape is in the deck, 1 it's gone off the top and the deck is bare.
        val out = remember { Animatable(0f) }
        var ejectJob by remember { mutableStateOf<Job?>(null) }
        var relid by remember { mutableStateOf(false) }   // the lid was shut when the tape was ejected
        fun shutAgain() { if (relid) { relid = false; setLidOpen(false) } }
        /** The tape is simply back in: something's playing, or another tape is on its way. */
        suspend fun seat() {
            ejectJob?.cancel(); ejectJob = null
            ejected = false
            out.snapTo(0f)
        }
        val landedNow by rememberUpdatedState(onLanded)
        LaunchedEffect(playing, hideTape) {
            if (playing || hideTape) { seat(); shutAgain(); if (incoming != null) landedNow() }
        }
        // A tape picked straight from the library (the wall of tapes, or a mixtape): the deck is bare as the library
        // slides off, then the tape comes down into it, the eject run backwards, and starts once it's in.
        val arrived by rememberUpdatedState(
            incoming != null && info?.own == true && info.mediaId == incoming.toString() &&
                artFor == ownAlbum?.key && partsCurrent && libraryGone,
        )
        LaunchedEffect(incoming) {
            if (incoming == null) return@LaunchedEffect
            ejectJob?.cancel(); ejectJob = null
            ejected = true
            out.snapTo(1f)
            relid = false
            if (lidShown != null) setLidOpen(true, instant = true)
            // wait for the library to be off, and for the new label to stop changing (art and lettering come a moment apart)
            withTimeoutOrNull(3000) { do { snapshotFlow { arrived }.first { it }; delay(60) } while (!arrived) }
            repeat(3) { withFrameNanos { } }
            atFullSpeed { out.animateTo(0f, tween(EJECT_MS, easing = LinearEasing)) }
            ejected = false
            if (lidShown != null) setLidOpen(false)
            landedNow()
        }
        /** A touch while the tape is on its way down: it's simply in. */
        fun landNow() {
            scope.launch { out.snapTo(0f) }
            ejected = false
            if (lidShown != null) setLidOpen(false)
            landedNow()
        }
        // the library shut with nothing picked: the same tape drops back in
        LaunchedEffect(covered) {
            if (covered || incoming != null || out.value == 0f || ejectJob?.isActive == true) return@LaunchedEffect
            delay(450)   // the library slides off, and a tape picked from it has the time to arrive
            atFullSpeed { out.animateTo(0f, tween(EJECT_MS, easing = LinearEasing)) }
            ejected = false
            shutAgain()
        }

        // a new tape (and the app opening): the lid is open as it goes in, then swings shut on it
        LaunchedEffect(albumKey) {
            if (incoming != null) return@LaunchedEffect   // dealt with above
            seat(); relid = false
            if (lidShown != null) { setLidOpen(true, instant = true); delay(280); setLidOpen(false) }
        }
        /** The CLOSE LID tab, in the cassette's millimetres: centred on the bottom edge of the screen. */
        fun lidTab(): RectF {
            val w = 200f * u / s; val h = 28f * u / s; val bottom = Tape.H / 2 + fh / s / 2
            return RectF(Tape.W / 2 - w / 2, bottom - h, Tape.W / 2 + w / 2, bottom)
        }
        // Key and tap handlers can be kept from an earlier frame (the keys hold on to them), so they ask the
        // watcher for the player's state at the moment of the press rather than use what was on screen then.
        fun live() = watcher.state.value.active
        fun play() {
            val pkg = live()?.pkg ?: return
            watcher.send(pkg, Transport.PLAY)   // the head goes up when the player says it's playing
        }
        fun togglePlay() {
            val now = live() ?: return
            if (now.isPlaying) watcher.send(now.pkg, Transport.PAUSE) else play()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            say(if (now.isPlaying) "❚❚" else "▶")
        }
        /** Whether what's on the deck is one of our own audiobooks or podcasts. */
        fun onBook() = live()?.takeIf { it.own }?.mediaId?.toLongOrNull()?.let { library.find(it) }?.first?.book == true
        fun skip(dir: Int) {
            val pkg = live()?.pkg ?: return
            val book = onBook()   // where these move by seconds, not tracks (the player does that: see BookPlayer)
            watcher.send(pkg, if (dir > 0) Transport.NEXT else Transport.PREVIOUS)
            say(if (book) (if (dir > 0) "+" else "−") + "${BOOK_SKIP_MS / 1000} s" else if (dir > 0) "▶▶|" else "|◀◀")
        }
        /** The tape lifts out and away, the bare deck shows for a moment, then the library comes out for another. */
        fun eject() {
            if (incoming != null || ejectJob?.isActive == true || out.value > 0f) return
            live()?.let { watcher.send(it.pkg, Transport.PAUSE) }
            keysOpen = false
            ejectJob = scope.launch {
                // a shut lid swings open first
                if (lidShut()) { relid = true; setLidOpen(true); delay(LID_MS.toLong()) }
                ejected = true   // the head drops away
                atFullSpeed { out.animateTo(1f, tween(EJECT_MS, easing = LinearEasing)) }
                delay(BARE_MS)
                onLibrary()
            }
        }
        fun onKey(k: Key) {
            if (k == Key.EJECT) return eject()
            val now = live() ?: return
            val pkg = now.pkg
            when (k) {
                Key.PLAY -> play()
                Key.PAUSE -> if (now.isPlaying) watcher.send(pkg, Transport.PAUSE) else if (now.stateCode == PlaybackState.STATE_PAUSED) play()
                Key.STOP -> if (onBook()) watcher.send(pkg, Transport.PAUSE) else {   // a book keeps its place
                    watcher.send(pkg, Transport.STOP)
                    stopped = true
                    // the packs wind back to the start
                    val from = now.positionNow().toFloat()
                    scope.launch { animate(from, 0f, animationSpec = tween(450)) { v, _ -> shownPos = v }; delay(600); shownPos = -1f }
                }
                Key.FF -> skip(1)
                Key.REW -> skip(-1)
                Key.EJECT -> Unit   // dealt with above
            }
        }

        /** A touch on screen, in the cassette's millimetres. */
        fun toTape(o: Offset): Offset {
            val dx = o.x - wPx / 2; val dy = o.y - hPx / 2
            val lx = if (upright) dy else dx
            val ly = if (upright) -dx else dy
            return Offset(lx / s + Tape.W / 2, ly / s + Tape.H / 2)
        }
        fun onTape(p: Offset) = p.x in 0f..Tape.W && p.y in 0f..Tape.H

        var lastTap by remember { mutableLongStateOf(0L) }
        var tapJob by remember { mutableStateOf<Job?>(null) }

        /** Whether a touch (mm) is on the meter's button. Like eject: a shut lid covers it, all but the clear one. */
        fun onMeterButton(p: Offset) = metered && (!lidShut() || lidShown == LidKind.CLEAR) && meter!!.onButton(p.x, p.y)

        /** 1 if a touch at [o] lands on the eject guide, 2 on the lid guide, 3 on the meter's button, 4 on the sleep timer, 5 on settings, else 0: they click under a finger. */
        fun guideAt(o: Offset): Int {
            if (incoming != null || ejectJob?.isActive == true || keysOpen || lidMenu || sleepMenu) return 0
            val p = toTape(o)
            return when {
                deck.onSleep(p.x, p.y) -> 4
                deck.onSettings(p.x, p.y) -> 5
                (!lidShut() || lidShown == LidKind.CLEAR) && deck.onEject(p.x, p.y) -> 1
                deck.onLid(p.x, p.y) -> 2
                onMeterButton(p) -> 3
                else -> 0
            }
        }

        fun tapAt(o: Offset) {
            if (incoming != null) return landNow()
            if (ejectJob?.isActive == true) return
            if (keysOpen) { keysOpen = false; return }
            val p = toTape(o)
            // the CLOSE LID tab, when the lid is open and out of the way
            if (lidAway() && RectF(lidTab()).apply { inset(-16f * u / s, -16f * u / s) }.contains(p.x, p.y)) {
                tapJob?.cancel(); lastTap = 0
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                setLidOpen(false)
                return
            }
            // a shut lid: its OPEN latch swings it open
            if (lidShut() && RectF(lidR!!.latch).apply { inset(-3f, -3f) }.contains(p.x, p.y)) {
                tapJob?.cancel(); lastTap = 0
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                setLidOpen(true)
                return
            }
            // the two buttons at the top of the deck's plates: the sleep timer and settings. Like the library screw, they
            // work through a shut lid (and they're asked first: the screw's touch circle reaches onto the left plate)
            if (deck.onSleep(p.x, p.y)) {
                tapJob?.cancel(); lastTap = 0
                sleepMenu = true
                return
            }
            if (deck.onSettings(p.x, p.y)) {
                tapJob?.cancel(); lastTap = 0
                onSettings()
                return
            }
            // the green library screw, top left: opens the library (works with nothing playing too, and through a shut
            // lid, as it's the one way in: that corner of the screen, whether or not the lid lets you see the screw)
            val (bx, by) = CassetteRenderer.libScrewAt
            if (hypot(p.x - bx, p.y - by) < Tape.LIST_HIT) {
                tapJob?.cancel(); lastTap = 0
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLibrary()
                return
            }
            // the eject button: the black guide on the deck's left, glyph and all. A shut lid covers it,
            // all but the clear one: if it can be seen it works, and the lid swings open for the tape.
            if ((!lidShut() || lidShown == LidKind.CLEAR) && deck.onEject(p.x, p.y)) {
                tapJob?.cancel(); lastTap = 0
                eject()
                return
            }
            // the lid button: the black guide on the deck's right, the eject button's twin. It opens the lids to choose from,
            // like the library screw through a shut lid too, so a lid that's on is never in the way of changing it.
            if (deck.onLid(p.x, p.y)) {
                tapJob?.cancel(); lastTap = 0
                lidMenu = true
                return
            }
            if (onMeterButton(p)) {
                tapJob?.cancel(); lastTap = 0
                MeterPrefs.setOn(ctx, !MeterPrefs.on)
                say(if (MeterPrefs.on) "Level meter on" else "Level meter off")
                return
            }
            if (!onTape(p) || live() == null) return
            val (sx, sy) = CassetteRenderer.listScrewAt
            if (!lidShut() && hypot(p.x - sx, p.y - sy) < Tape.LIST_HIT) {
                tapJob?.cancel(); lastTap = 0
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val p0 = live()
                val own = ownAlbumNow.value
                if (p0?.own == true && own != null) onCaseNow.value(own)
                // following another player: its own app has the track list
                else p0?.pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it)?.let { i -> ctx.startActivity(i) } }
                return
            }
            val now = android.os.SystemClock.uptimeMillis()
            // double-tap: next label style for this album (remembered). A single tap plays / pauses after a short wait.
            if (now - lastTap < TAP_WAIT) {
                tapJob?.cancel(); lastTap = 0
                layout = layout.next(); memory.set(albumKey, layout); say(layout.title)
                return
            }
            lastTap = now
            tapJob = scope.launch { delay(TAP_WAIT); togglePlay() }
        }

        /** Which way a swipe on the cassette goes: 1 right (next), -1 left (the one before), 0 if it isn't one. */
        fun skipSwipe(start: Offset, dx: Float, dy: Float): Int {
            val adx = abs(dx); val ady = abs(dy)
            if (incoming != null || ejectJob?.isActive == true || !onTape(toTape(start)) || adx <= 90 * u) return 0
            val across = if (!upright) {
                // not the swipe that pulls the keys out of the right edge, nor one that puts them away
                val frame = max(150 * u, (wPx - Tape.W * s) / 2 + 40 * u)
                !keysOpen && adx > ady * 1.2f && !(start.x > wPx - frame && dx < 0)
            } else adx > ady * 1.4f && start.x > 28 * u && start.x < wPx - 28 * u
            return if (across) (if (dx > 0) 1 else -1) else 0
        }
        /** The same swipe, held: the tape winds that way until the finger lifts. */
        fun windSwipe(dir: Int) {
            if (dir != 0) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); say(if (dir > 0) "▶▶" else "◀◀") }
            windDir = dir
        }

        fun swipe(start: Offset, dx: Float, dy: Float) {
            if (incoming != null || ejectJob?.isActive == true) return
            val adx = abs(dx); val ady = abs(dy)
            if (!upright) {
                // landscape: keys out of the right edge; swipe the cassette itself to change track. The right side frame
                // (the deck beside the cassette, plus a little of the shell's edge) pulls the keys out, so a swipe needn't
                // start right at the screen edge, where Android's back gesture lives. The library has its own screw: a
                // swipe for it was too easily taken for a skip or a tap on the R4.
                val frame = max(150 * u, (wPx - Tape.W * s) / 2 + 40 * u)
                if (!(adx > 45 * u && adx > ady * 1.2f)) return
                if (keysOpen) { if (dx > 0) keysOpen = false; return }
                val dir = skipSwipe(start, dx, dy)
                when {
                    start.x > wPx - frame && dx < 0 -> keysOpen = true
                    dir != 0 -> skip(dir)
                }
                return
            }
            val dir = skipSwipe(start, dx, dy)
            when {
                dir != 0 -> skip(dir)
                dy > 90 * u && ady > adx && start.y > 40 * u -> keysOpen = true
                dy < -90 * u && ady > adx && keysOpen -> keysOpen = false
            }
        }

        /** A press that can turn into a long press: on the label, but not the track-list screw. */
        fun longOk(o: Offset): Boolean {
            if (keysOpen || lidAway() && RectF(lidTab()).apply { inset(-16f * u / s, -16f * u / s) }.contains(toTape(o).x, toTape(o).y)) return false
            val p = toTape(o)
            if (lidShut() && RectF(lidR!!.latch).apply { inset(-3f, -3f) }.contains(p.x, p.y)) return false
            val (sx, sy) = CassetteRenderer.listScrewAt
            if (!lidShut() && hypot(p.x - sx, p.y - sy) < Tape.LIST_HIT) return false
            val (bx, by) = CassetteRenderer.libScrewAt
            if (!lidShut() && hypot(p.x - bx, p.y - by) < Tape.LIST_HIT) return false
            return LABEL_RECT.contains(p.x, p.y)
        }
        fun longPress() {
            tapJob?.cancel(); lastTap = 0
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val now = live()
            if (art != null) viewing = true
            else say(if (now?.own == true) "No artwork in this album's folder or files" else "No artwork from ${now?.appLabel ?: "the player"}")
        }

        // the touch handler lives across recompositions, so it always calls the latest versions of these
        val longOkNow by rememberUpdatedState<(Offset) -> Boolean> { longOk(it) }
        val longNow by rememberUpdatedState<() -> Unit> { longPress() }
        val tapNow by rememberUpdatedState<(Offset) -> Unit> { tapAt(it) }
        val guideNow by rememberUpdatedState<(Offset) -> Int> { guideAt(it) }
        val swipeNow by rememberUpdatedState<(Offset, Float, Float) -> Unit> { a, b, c -> swipe(a, b, c) }
        val skipSwipeNow by rememberUpdatedState<(Offset, Float, Float) -> Int> { a, b, c -> skipSwipe(a, b, c) }
        val windNow by rememberUpdatedState<(Int) -> Unit> { windSwipe(it) }

        // next and previous on the player or headphones: skip, or wind while held (see MediaKeys)
        val sideKeys by rememberUpdatedState(object : MediaKeys.Deck {
            override val ready get() = live() != null
            override fun skip(dir: Int) { live()?.let { watcher.send(it.pkg, if (dir > 0) Transport.NEXT else Transport.PREVIOUS) } }
            override fun wind(dir: Int) { windDir = dir }
        })
        DisposableEffect(Unit) {
            MediaKeys.deck = object : MediaKeys.Deck {
                override val ready get() = sideKeys.ready
                override fun skip(dir: Int) = sideKeys.skip(dir)
                override fun wind(dir: Int) = sideKeys.wind(dir)
            }
            onDispose { MediaKeys.deck = null }
        }

        Canvas(
            Modifier.fillMaxSize().pointerInput(upright, wPx, hPx) {
                awaitEachGesture {
                    val d = awaitFirstDown()
                    var last = d.position
                    var ended = false
                    // the eject and lid guides are keys: they click in under a finger, and click back out
                    val guide = guideNow(d.position)
                    val guideDown = when (guide) { 1 -> pressEject; 2 -> pressLid; 4 -> pressSleep; 5 -> pressSettings; else -> pressMeter }
                    if (guide != 0) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        scope.launch { guideDown.animateTo(1f, tween(45)) }
                    }
                    if (longOkNow(d.position)) {
                        // held still on the label long enough: the art viewer
                        val r = withTimeoutOrNull(LONG_PRESS_MS) {
                            while (true) {
                                val ch = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: return@withTimeoutOrNull true
                                last = ch.position
                                if (!ch.pressed) return@withTimeoutOrNull true
                                if ((last - d.position).getDistance() > 10 * u) return@withTimeoutOrNull false
                            }
                            @Suppress("UNREACHABLE_CODE") false
                        }
                        if (r == null) {
                            longNow()
                            do { val ev = awaitPointerEvent(); ev.changes.forEach { it.consume() } } while (ev.changes.any { it.pressed })
                            return@awaitEachGesture
                        }
                        ended = r
                    }
                    while (!ended) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == d.id } ?: break
                        last = ch.position
                        if (!ch.pressed) break
                        // a swipe across the cassette, with the finger then resting where it got to: wind the tape until it
                        // lifts. Only a resting finger counts, so a slow swipe is still a swipe
                        fun way() = skipSwipeNow(d.position, last.x - d.position.x, last.y - d.position.y)
                        val dir = if (guide == 0) way() else 0
                        var resting = false
                        while (!resting && !ended && dir != 0 && way() == dir) {
                            val rest = last
                            resting = withTimeoutOrNull(SWIPE_HOLD_MS) {
                                while (true) {
                                    val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id }
                                    if (c != null) last = c.position
                                    if (c == null || !c.pressed) { ended = true; break }
                                    if ((last - rest).getDistance() > 10 * u) break
                                }
                            } == null
                        }
                        if (resting) {
                            windNow(dir)
                            try {
                                while (true) {
                                    val w = awaitPointerEvent()
                                    w.changes.forEach { it.consume() }
                                    if (w.changes.firstOrNull { it.id == d.id }?.pressed != true) break
                                }
                            } finally { windNow(0) }
                            return@awaitEachGesture
                        }
                    }
                    val dx = last.x - d.position.x; val dy = last.y - d.position.y
                    if (guide != 0) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
                        scope.launch { guideDown.animateTo(0f, tween(110)) }
                    }
                    if (abs(dx) < 10 * u && abs(dy) < 10 * u) tapNow(d.position) else swipeNow(d.position, dx, dy)
                }
            }
        ) {
            frame // redraw every frame while something moves
            val now = android.os.SystemClock.elapsedRealtime()
            val pos = if (shownPos >= 0) shownPos.toLong() else info?.positionNow(now) ?: 0L
            drawIntoCanvas { c ->
                val n = c.nativeCanvas
                val gone = out.value
                if (!hideTape && gone == 0f) { val b0 = n.save(); n.translate(wPx / 2f, hPx / 2f); n.rotate(turnDeg); n.drawBitmap(parts.background, -fw / 2f, -fh / 2f, null); n.restoreToCount(b0) }
                val sv = n.save()
                toTapeFrame(n)
                val headDrop = (1f - headIn.value) * HEAD_DROP_MM
                // while a tape flies in from its case, or once it's ejected, the deck is empty
                val top = TopButtons(pressSleep.value, pressSettings.value, sleepLeft)
                if (hideTape || gone > 0f) deck.drawEmpty(n, lamp.value, headDrop, pressEject.value, pressLid.value, top)
                else {
                    deck.drawUnder(n, renderer.opaque, lamp.value, headDrop)
                    renderer.draw(n, pos, dur, now, withBack = false)
                    val (left, right) = Tape.reelAngles(pos, dur)
                    deck.drawOver(n, lamp.value, left, right, pressEject.value, pressLid.value, top)
                }
                if (!hideTape && gone > 0f && gone < 1f) {
                    // the ejected tape, over the bare deck
                    n.save()
                    n.translate(Tape.W / 2, Tape.H / 2); n.scale(1f / s, 1f / s)   // pixels from the deck's middle
                    flight.draw(n, renderer, gone, pos, dur, now)
                    n.restore()
                }
                if (metered) {
                    // asked only while it's on and playing, so nothing is measured otherwise
                    val reading = MeterPrefs.on && playing && !hideTape && gone == 0f
                    if (reading) Levels.read(levels) else { levels[0] = 0f; levels[1] = 0f }
                    val at = System.nanoTime()
                    val dt = (at - barsAt[0]) / 1e9f
                    barsAt[0] = at
                    bars[0].step(levels[0], dt); bars[1].step(levels[1], dt)
                    meter!!.draw(n, MeterPrefs.on, bars[0].level, bars[1].level, bars[0].peak, bars[1].peak, pressMeter.value)
                }
                val lr = lidR
                if (lr != null) {
                    if (!lidAway()) lr.draw(n, LID_OPEN_DEG * lidA.value, 2600f * u / s)
                    else drawLidTab(n, lidTab(), lr.tabColour, s)
                }
                n.restoreToCount(sv)
            }
        }

        // Android's back gesture lives on the left and right screen edges. Over the middle of each side (Android allows
        // up to 200 dp per edge) it's switched off here, so swipes for the trays and for skipping reach the player.
        Box(Modifier.align(Alignment.CenterStart).width(40.dp).height(200.dp).systemGestureExclusion())
        Box(Modifier.align(Alignment.CenterEnd).width(40.dp).height(200.dp).systemGestureExclusion())

        // the lids menu: each lid drawn as it would sit on this player (drawn the first time it's opened, then kept)
        var lidThumbs by remember(fw, fh, s) { mutableStateOf<List<Bitmap?>>(emptyList()) }
        DisposableEffect(fw, fh, s) { onDispose { lidThumbs.forEach { it?.recycle() } } }
        LaunchedEffect(lidMenu, fw, fh, s) {
            if (!lidMenu || lidThumbs.isNotEmpty()) return@LaunchedEffect
            val vw = fw / s; val vh = fh / s
            val tw = 520; val th = (tw * vh / vw).roundToInt().coerceAtLeast(1)
            val k = tw / vw
            // the deck as it is now, with the tape in it: what each lid is put over
            val backdrop = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(backdrop).apply {
                drawBitmap(parts.background, null, android.graphics.Rect(0, 0, tw, th), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                scale(k, k); translate(-(Tape.W / 2 - vw / 2), -(Tape.H / 2 - vh / 2))
                val at = android.os.SystemClock.elapsedRealtime()
                val p0 = info?.positionNow(at) ?: 0L
                parts.renderer.draw(this, p0, info?.durationMs ?: 0L, at, withBack = false)
                val (l, r) = Tape.reelAngles(p0, info?.durationMs ?: 0L)
                deck.drawOver(this, 1f, l, r)
                if (metered) meter!!.draw(this, MeterPrefs.on, 0f, 0f, 0f, 0f, 0f)
            }
            val made = mutableListOf<Bitmap?>(backdrop)   // no lid: the deck itself
            lidThumbs = made.toList()
            for (kind in LidKind.entries) {
                made += withContext(Dispatchers.Default) {
                    runCatching {
                        val lr = LidRenderer(kind, vw, vh, k, ctx.assets)
                        backdrop.copy(Bitmap.Config.ARGB_8888, true).also { b ->
                            android.graphics.Canvas(b).apply {
                                scale(k, k); translate(-(Tape.W / 2 - vw / 2), -(Tape.H / 2 - vh / 2))
                                lr.draw(this, 0f, 1e5f)
                            }
                            lr.release()
                        }
                    }.getOrNull()
                }
                lidThumbs = made.toList()
            }
        }

        // the keys tray's rail buttons sit on the edge where the home bar goes when the player's held upright
        DisposableEffect(keysOpen) { HomeBar.blocked.value = keysOpen; onDispose { HomeBar.blocked.value = false } }
        KeysShelf(
            open = keysOpen, onOpen = { keysOpen = it }, upright = upright, shortPx = min(wPx, hPx),
            style = keyStyle, lid = LIDS[lid], playing = playing, paused = paused,
            onKey = ::onKey,
            onWind = { windDir = it },
            onStyle = { keyStyle = keyStyle.next(); ui.edit().putInt("keys", keyStyle.ordinal).apply() },
            onLid = { nextLid() },
            onMenu = onSettings,
            turn = Hold.turn.intValue,
        )

        // the player's own media buttons, shown pressing a bar of keys along the top of the deck
        MediaKeyBar(u, wPx, { live()?.isPlaying == true }, Hold.turn.intValue)

        AnimatedVisibility(lidMenu, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
            LidMenu(
                names = listOf("No lid") + LidKind.entries.map { it.title }, thumbs = lidThumbs, selected = lid, aspect = fw / fh,
                upright = upright,
                onPick = { i -> lidMenu = false; if (i != lid) chooseLid(i) },
                onClose = { lidMenu = false },
            )
        }

        AnimatedVisibility(sleepMenu, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
            SleepMenu(
                sleep, upright,
                onPick = { picked ->
                    sleepMenu = false
                    when (picked) {
                        is Sleep.Until -> { SleepTimer.start(ctx, picked.minutes); say("Sleep in ${picked.minutes} min") }
                        Sleep.TrackEnd -> { SleepTimer.atTrackEnd(ctx); say("Sleep after this track") }
                        Sleep.Off -> if (sleep != Sleep.Off) { SleepTimer.cancel(); say("Sleep timer off") }
                    }
                },
                onClose = { sleepMenu = false },
            )
        }

        AnimatedVisibility(viewing && art != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            // the art stays on screen while it fades out, even if the track changes underneath
            val shown = remember { art }
            // the own library's cover is read again in full while it's open, for zooming into
            val from = remember { ownAlbum }
            val full by produceState<Bitmap?>(null) { value = from?.let { a -> withContext(Dispatchers.IO) { AlbumArt.full(a) } } }
            val best = full ?: shown
            if (best != null && !best.isRecycled) ArtViewer(best) { viewing = false }
        }

        AnimatedVisibility(badge != null, Modifier.align(Alignment.Center), enter = fadeIn() + scaleIn(initialScale = .8f), exit = fadeOut()) {
            Box(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(Color(0xCC000000)).padding(horizontal = 22.dp, vertical = 14.dp)) {
                // the words stay on it while it fades out, or it shrinks to an empty little square
                val said = remember { arrayOf("") }
                badge?.let { said[0] = it }
                Text(said[0], color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** The CLOSE LID tab: a little pull in the lid's colour on the bottom edge, rounded on top. [r] is in millimetres. */
private fun drawLidTab(c: android.graphics.Canvas, r: RectF, colour: Int, pxPerMm: Float) {
    val rad = 10f / pxPerMm
    val shape = android.graphics.Path().apply {
        addRoundRect(r, floatArrayOf(rad, rad, rad, rad, 0f, 0f, 0f, 0f), android.graphics.Path.Direction.CW)
    }
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    // a soft shadow thrown upwards
    p.color = android.graphics.Color.argb(128, 0, 0, 0)
    p.maskFilter = android.graphics.BlurMaskFilter(8f / pxPerMm, android.graphics.BlurMaskFilter.Blur.NORMAL)
    c.save(); c.translate(0f, -2f / pxPerMm); c.drawPath(shape, p); c.restore()
    p.maskFilter = null
    p.color = colour; c.drawPath(shape, p)
    p.shader = android.graphics.LinearGradient(0f, r.top, 0f, r.bottom,
        android.graphics.Color.argb(89, 255, 255, 255), android.graphics.Color.argb(38, 0, 0, 0), android.graphics.Shader.TileMode.CLAMP)
    c.drawPath(shape, p)
    val t = android.graphics.Paint(app.cassettemate.cassette.TEXT_FLAGS).apply {
        typeface = android.graphics.Typeface.create(app.cassettemate.cassette.Fonts.cond(700), 700, false)
        textSize = 15f / pxPerMm; letterSpacing = .2f; color = android.graphics.Color.argb(179, 0, 0, 0)
        textAlign = android.graphics.Paint.Align.CENTER
    }
    c.drawText("▲ CLOSE LID", r.centerX(), r.centerY() + t.textSize * .36f, t)
}

/** The cassette for the label showing, and one picture of the deck with the cassette's back half in it (they never move). */
private class DeckParts(val renderer: CassetteRenderer, val background: Bitmap) {
    fun release() { renderer.release(); background.recycle() }
}

/** Builds [DeckParts] in landscape, [fw] × [fh] pixels at [s] pixels per mm. Safe off the main thread. */
private fun buildDeckParts(art: Bitmap?, text: LabelText, layout: LabelLayout, deck: DeckRenderer, s: Float, fw: Float, fh: Float): DeckParts {
    val look = traced("CM deck look") { CassetteLook.from(art?.takeIf { !it.isRecycled }, text, layout) }
    val r = traced("CM deck cassette") { CassetteRenderer(look, s) }
    val bg = traced("CM deck background") {
        Bitmap.createBitmap(fw.toInt().coerceAtLeast(1), fh.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
            val n = android.graphics.Canvas(it)
            n.translate(fw / 2f, fh / 2f); n.scale(s, s); n.translate(-Tape.W / 2, -Tape.H / 2)
            deck.drawBody(n); deck.drawShadow(n); r.drawBackLayer(n)
        }
    }
    bg.prepareToDraw()   // on to the GPU now, not on the frame it's first needed
    return DeckParts(r, bg)
}

/**
 * The deck's cassette, kept up to date with the label. The first is built at once, so the deck never opens empty;
 * after that each new one is built off the main thread while the old one stays on screen, so a new tape (art,
 * lettering and title arriving a moment apart) never stalls an animation. While the deck is hidden ([gather]) it
 * waits a moment first, so changes arriving together are built once.
 */
@Composable
private fun rememberDeckParts(art: Bitmap?, aKey: String, text: LabelText, layout: LabelLayout, deck: DeckRenderer,
                              s: Float, fw: Float, fh: Float, gather: Boolean, wait: Boolean): Pair<DeckParts, Boolean> {
    val finish by app.cassettemate.cassette.Finish.changes.collectAsState()
    val want = listOf(aKey, text, layout, finish)
    var parts by remember(deck) { mutableStateOf(buildDeckParts(art, text, layout, deck, s, fw, fh)) }
    var built by remember(deck) { mutableStateOf(want) }
    val gatherNow by rememberUpdatedState(gather)
    LaunchedEffect(want, deck, wait) {
        if (wait || want == built) return@LaunchedEffect
        if (gatherNow) delay(180)
        val fresh = withContext(Dispatchers.Default) { runCatching { buildDeckParts(art, text, layout, deck, s, fw, fh) }.getOrNull() }
            ?: return@LaunchedEffect
        val old = parts
        parts = fresh; built = want
        // the old pictures may still be on their way to the screen: let them go a couple of frames later
        withFrameNanos { }; withFrameNanos { }
        old.release()
    }
    DisposableEffect(deck) { onDispose { parts.release() } }
    return parts to (built == want)   // and whether it's the tape asked for, or still the one before
}
