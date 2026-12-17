package app.cassettemate.ui

import app.cassettemate.cassette.Design
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.cassettemate.hunt.HuntSettings
import app.cassettemate.hunt.Finds
import androidx.compose.ui.graphics.CompositingStrategy
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import app.cassettemate.library.Album
import androidx.compose.ui.platform.LocalDensity
import app.cassettemate.cassette.Finish
import app.cassettemate.diag.Diagnostics
import app.cassettemate.library.Library
import app.cassettemate.library.LibraryStore
import app.cassettemate.library.Permissions
import app.cassettemate.playback.AudioReport
import app.cassettemate.playback.OwnPlayer
import app.cassettemate.playback.Places
import app.cassettemate.media.MediaListenerService
import app.cassettemate.media.SessionInfo
import app.cassettemate.media.SessionWatcher
import app.cassettemate.media.Transport
import app.cassettemate.media.ViewerState
import app.cassettemate.media.stateName
import kotlinx.coroutines.delay

internal val Bg = Color(0xFF0E0F11)
internal val Panel = Color(0xFF1A1B1F)
internal val Ink = Color(0xFFF1F2F4)
internal val Dim = Color(0xFF9A9DA3)
internal val Accent = Color(0xFFF2C200)

@Composable
fun AppRoot(watcher: SessionWatcher) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
        val ctx = LocalContext.current
        val state by watcher.state.collectAsState()
        val store = remember { LibraryStore.get(ctx) }
        val library by store.library.collectAsState()
        val libStatus by store.status.collectAsState()
        var canRead by remember { mutableStateOf(Permissions.canReadMusic(ctx)) }
        // Android 13 and newer: the player's notification (and its lock-screen controls) need this asked for too
        val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val askMusic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            canRead = ok
            store.refresh()
            if (ok) {
                OwnPlayer.connect(ctx)
                if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        // The deck needs neither permission: it shows whatever another app is playing once notification access is on,
        // and the library once music can be read. "Look around first" on the welcome page opens it with neither.
        val setup = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
        var welcomed by remember { mutableStateOf(setup.getBoolean("welcomed", false)) }
        // scan (or report the missing permission) and wake the own player, which puts back last time's album, paused
        LaunchedEffect(Unit) { store.refresh(); if (canRead) OwnPlayer.connect(ctx) }
        // The library's pictures are made ahead of being looked at: after the scan, and again when new art is found or
        // a lettering choice changes. The pause lets the deck get on screen first, and bursts of changes settle.
        val found by Finds.changes.collectAsState()
        val lettered by HuntSettings.changes.collectAsState()
        LaunchedEffect(library, found, lettered) {
            delay(2500)
            withContext(Dispatchers.IO) { Spines.makeAhead(library) }
        }
        // 0 = the cassette player (full screen), 1 = plain viewer, 2 = diagnostics
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var libOpen by rememberSaveable { mutableStateOf(false) }
        val libIn = remember { Animatable(0f) }                // the library: 0 off the screen, 1 right on it
        val libShowing by remember { derivedStateOf { libIn.value > 0f } }
        // the case that's out (and where its spine was), and the album whose tape is in the air on its way to the deck
        // (the deck shows no tape of its own until it lands)
        var case by remember { mutableStateOf<Pair<Album, androidx.compose.ui.geometry.Rect?>?>(null) }
        // The deck, the library and the case turn with the device; the menu screens stay landscape. (Held upright the deck
        // still draws itself on its side: it's Android's own swipes that need to know which way up the player is.)
        val onDeck = tab == 0 && (state.access || canRead || welcomed)
        val held = Hold.held.intValue
        LaunchedEffect(onDeck, held) { (ctx as? app.cassettemate.MainActivity)?.followRotation(onDeck) }
        var landing by remember { mutableStateOf<Album?>(null) }
        // a tape picked straight from the library (its first track's id): loaded, but not started until it's in the deck
        var incoming by remember { mutableStateOf<Long?>(null) }
        fun pick(first: Long?, load: () -> Unit) {
            // whatever's playing stops as its tape goes, and the deck turns to the app's own player
            watcher.state.value.active?.takeIf { it.isPlaying }?.let { watcher.send(it.pkg, Transport.PAUSE) }
            watcher.follow(ctx.packageName)
            load()
            incoming = first
            libOpen = false
        }
        // once the tape is in the air the rack goes at once, not sliding, so the deck shows through as the case fades
        var libQuiet by remember { mutableStateOf(false) }
        LaunchedEffect(libOpen) { if (libOpen) libQuiet = false }
        val ownNow = state.active?.takeIf { it.own }?.mediaId?.toLongOrNull()?.let { library.find(it) }
        // while a case is out the library behind it is hidden: hold what it shows as playing until the case is put
        // away, so loading a tape doesn't make it redo its shelves mid-flight
        // (and while it's put away, so it isn't redone in the background at every change of track)
        val libActive = if (libOpen && case == null) state.active else remember(libOpen, case) { state.active }
        // once the case's room is up it covers the whole screen: the deck and the library under it aren't drawn at
        // all then (on the R4 the GPU couldn't keep up drawing all three each frame as the case came out)
        var caseUpFor by remember { mutableStateOf<Any?>(null) }
        val caseCovers = case != null && caseUpFor === case
        if (tab == 0 && (state.access || canRead || welcomed)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val portrait = maxHeight > maxWidth
                val u = with(LocalDensity.current) { Design.flow(maxWidth.toPx(), maxHeight.toPx()) }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (caseCovers && landing == null) 0f else 1f }) {
                    PlayerScreen(
                        state, watcher, library, covered = libOpen || (case != null && landing == null), hideTape = landing != null,
                        onSettings = { tab = 3 }, onLibrary = { libOpen = true }, onCase = { a -> case = a to null },
                        incoming = incoming, libraryGone = !libOpen && !libShowing,
                        onLanded = { if (incoming != null) { incoming = null; OwnPlayer.play(ctx) } },
                    )
                }
                // The library stays built once it's been made (a moment after the app opens), waiting off the edge of the
                // screen, so it slides out as soon as it's asked for (building it on the spot held the R4 up for a third
                // of a second). Off screen it can't be touched, and it's not drawn.
                var libMade by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(1200); libMade = true }
                val portraitNow by rememberUpdatedState(portrait)
                LaunchedEffect(libOpen) {
                    if (libOpen) {
                        // If the screen has to turn for how the player's held, it turns first, while the rack is still
                        // off it (a cut that doesn't show), and the rack is laid out before it starts to move.
                        if (libIn.value == 0f) {
                            val upright = !Hold.isLandscape(Hold.held.intValue)
                            withTimeoutOrNull(600) { snapshotFlow { portraitNow }.first { it == upright } }
                            withFrameNanos { }; withFrameNanos { }
                        }
                        libIn.animateTo(1f, tween(380, easing = CubicBezierEasing(.16f, .84f, .3f, 1f)))
                    } else libIn.animateTo(0f, tween(300, easing = CubicBezierEasing(.45f, 0f, .7f, .6f)))
                }
                if (libMade || libOpen) Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val away = 1f - libIn.value
                        if (portrait) translationY = size.height * away else translationX = -size.width * away
                        alpha = if (libQuiet || caseCovers || libIn.value == 0f) 0f else 1f
                        // on the move, the rack is drawn once into a picture and only that is slid
                        compositingStrategy = if (libIn.value > 0f && libIn.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    },
                ) {
                    LibraryScreen(
                        library, libStatus, libActive, libActive?.art, open = libOpen,
                        onPlay = { a ->
                            val at = if (a.book) Places.load(ctx, a).index else 0
                            pick(a.tracks.getOrNull(at)?.id) { OwnPlayer.prepareAlbum(ctx, a, at) }
                        },
                        onPlaylist = { pl ->
                            pick(pl.tracks.firstOrNull { library.find(it.id) != null }?.id) { OwnPlayer.preparePlaylist(ctx, pl, library) }
                        },
                        onOpen = { a, r -> case = a to r },
                        onClose = { libOpen = false },
                        onAllow = { askMusic.launch(Permissions.music) },
                    )
                }
                case?.let { open ->
                    val (a, r) = open
                    key(a.key) {
                        // worked out before the call, never in a branch inside it: the branch changed as the tape loaded,
                        // which rebuilt the case and lost the animation
                        val savedAt = remember { if (a.book) Places.load(ctx, a).index else 0 }
                        CaseScreen(
                            a, r, nowIndex = if (ownNow?.first?.key == a.key) ownNow.second else -1,
                            resumeIndex = if (a.book && ownNow?.first?.key == a.key) ownNow.second else savedAt,
                            onShown = { caseUpFor = open },
                            onPrepare = { ti -> OwnPlayer.prepareAlbum(ctx, a, ti) },
                            onFly = { landing = a; libQuiet = true; libOpen = false },
                            onDone = { OwnPlayer.play(ctx); landing = null; case = null; libOpen = false },
                            onLibrary = { landing = null; case = null; libOpen = true },
                        )
                    }
                }
            }
            return@MaterialTheme
        }
        // Back goes to the player from these pages, not out of the app
        BackHandler(enabled = tab != 0) { tab = 0 }
        Column(Modifier.fillMaxSize().background(Bg).safeDrawingPadding().padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // the way back to the deck, where it stays put however far the tabs have been scrolled
                if (tab != 0) BackButton { tab = 0 }
                // scrolls sideways when the tabs don't all fit (a squeezed button would wrap letter by letter and grow tall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("CASSETTE MATE", color = Accent, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 3.sp)
                Spacer(Modifier.width(12.dp))
                if (tab == 0) TabButton("Player", true) {}   // the welcome page
                TabButton("Viewer", tab == 1) { tab = 1 }
                TabButton("Settings", tab == 3) { tab = 3 }
                TabButton("Diagnostics", tab == 2) { tab = 2 }
                Spacer(Modifier.width(12.dp))
                ScreenOnButton()
                }
            }
            Spacer(Modifier.height(12.dp))
            when (tab) {
                0 -> WelcomeScreen(
                    onMusic = { askMusic.launch(Permissions.music) },
                    onLookAround = { setup.edit().putBoolean("welcomed", true).apply(); welcomed = true },
                )
                1 -> if (state.access) ViewerScreen(state, watcher) else AccessScreen()
                3 -> SettingsScreen(library)
                else -> DiagnosticsScreen(state, watcher, library)
            }
        }
    }
}

/** The keep-the-screen-on setting (on by default): while music plays on the cassette, the screen doesn't time out. */
@Composable
private fun ScreenOnButton() {
    val ctx = LocalContext.current
    val ui = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var on by remember { mutableStateOf(ui.getBoolean("screenOn", true)) }
    TabButton(if (on) "Screen stays on ✓" else "Screen stays on ✗", false) {
        on = !on; ui.edit().putBoolean("screenOn", on).apply()
    }
}

/* ---------- first run: play music here, or show another player ---------- */
@Composable
private fun WelcomeScreen(onMusic: () -> Unit, onLookAround: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Welcome to Cassette Mate", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Cassette Mate shows whatever is playing on your device as a cassette: Spotify, YouTube Music, Namida, a podcast app, " +
            "anything that shows its track on the lock screen. It can also play your own music files and keep them as a rack of " +
            "albums. Use either, or both.",
            color = Dim, fontSize = 15.sp)
        Spacer(Modifier.height(4.dp))
        Text("Show what's playing in another app", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Turn on notification access so the cassette can follow the other app and its keys can control it. Find Cassette Mate in the list, " +
            "switch it on and confirm with Allow, then press Back. Nothing is read from your notifications.", color = Ink, fontSize = 15.sp)
        RestrictedSettingsNote()
        BigButton("Open notification access") { openListenerSettings(ctx) }
        Spacer(Modifier.height(4.dp))
        Text("Play my music files here", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Allow Cassette Mate to read your music and audio files, for the rack of albums and the app's own player. It only reads them: " +
            "nothing is ever changed, moved or deleted. Needs music stored on the device or its SD card.", color = Ink, fontSize = 15.sp)
        BigButton("Allow reading music", onMusic)
        Spacer(Modifier.height(4.dp))
        Text("Not sure yet?", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("The deck opens without either. Both can be set up later: notification access under Viewer (the cog at the deck's top right, then Viewer), " +
            "and music from the library button.", color = Ink, fontSize = 15.sp)
        BigButton("Look around first", onLookAround)
    }
}

/**
 * Android 13 and newer won't let an app that was installed from a file (not from a store) be given notification access
 * until its App info page has "Allow restricted settings" switched on: the switch in the list is greyed out until then.
 */
@Composable
private fun RestrictedSettingsNote() {
    if (Build.VERSION.SDK_INT < 33) return
    val ctx = LocalContext.current
    Column(Modifier.clip(RoundedCornerShape(8.dp)).background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("If the switch is greyed out: open the app's info page, tap the ⋮ menu at the top right, choose " +
            "\"Allow restricted settings\", and then try again. Android asks this of any app installed from a file.",
            color = Ink, fontSize = 14.sp)
        TabButton("Open app info", false) {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/** Out of the menu pages, back to the deck: outlined, so it doesn't read as one more tab. */
@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.testTag("menuBack").clip(RoundedCornerShape(10.dp)).border(2.dp, Accent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp)
    ) { Text("← Back", color = Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, softWrap = false) }
}

@Composable
internal fun TabButton(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Accent else Panel)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp)
    ) { Text(label, color = if (on) Color.Black else Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, softWrap = false) }
}

/* ---------- step-by-step: let the app see other players ---------- */
@Composable
private fun AccessScreen() {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Let Cassette Mate see what's playing", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "To show and control music playing in Spotify, Namida, YouTube Music or any other player, Android needs you to turn on " +
                "\"notification access\" for Cassette Mate. It's only used to read the other player's track and send it " +
                "play, pause and skip. Notifications themselves are never read or kept.",
            color = Dim, fontSize = 15.sp,
        )
        Text("1. Tap the button below.\n2. Find Cassette Mate in the list and switch it on.\n3. Confirm with Allow, then press Back to return here.",
            color = Ink, fontSize = 15.sp)
        RestrictedSettingsNote()
        BigButton("Open notification access") { openListenerSettings(ctx) }
    }
}

private fun openListenerSettings(ctx: Context) {
    val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT < 30) { ctx.startActivity(list); return }
    val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, MediaListenerService::class.java).flattenToString())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(detail)
    } catch (e: ActivityNotFoundException) {
        ctx.startActivity(list)
    }
}

/* ---------- viewer: what the other player is playing, with its controls ---------- */
@Composable
private fun ViewerScreen(state: ViewerState, watcher: SessionWatcher) {
    val s = state.active
    if (s == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Nothing is playing", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Start an album in Namida or another player and it will show up here.", color = Dim, fontSize = 15.sp)
        }
        return
    }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    // our own books keep their place: STOP only stops
    val keep = s.own && s.mediaId?.toLongOrNull()?.let { LibraryStore.get(ctx).library.value.find(it) }?.first?.book == true
    val send = { t: Transport ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        watcher.send(s.pkg, if (keep && t == Transport.STOP) Transport.PAUSE else t)
    }
    // swipe left for the next track, right for the previous one
    var drag by remember { mutableStateOf(0f) }
    Row(
        Modifier.fillMaxSize().pointerInput(s.pkg) {
            detectHorizontalDragGestures(
                onDragStart = { drag = 0f },
                onDragEnd = { if (drag < -120f) send(Transport.NEXT) else if (drag > 120f) send(Transport.PREVIOUS) },
            ) { _, dx -> drag += dx }
        },
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // tap the art to open the player that's playing
        Box(
            Modifier.fillMaxHeight().width(260.dp).clip(RoundedCornerShape(8.dp)).background(Panel)
                .clickable { ctx.packageManager.getLaunchIntentForPackage(s.pkg)?.let { ctx.startActivity(it) } },
            contentAlignment = Alignment.Center,
        ) {
            val art = s.art
            if (art != null) Image(art.asImageBitmap(), contentDescription = "Album art", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Text("No art from\n${s.appLabel}", color = Dim, fontSize = 14.sp)
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // more than one player with music in it: pick which one the cassette follows
            val players = state.sessions.filter { it.title != null }
            if (players.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in players) {
                        val on = p.pkg == s.pkg
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) Accent else Panel)
                                .clickable { watcher.follow(p.pkg) }.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("${p.appLabel} · ${stateName(p.stateCode)}", color = if (on) Color.Black else Ink, fontSize = 13.sp, maxLines = 1, softWrap = false) }
                    }
                }
            } else {
                Text("${s.appLabel} · ${stateName(s.stateCode)}", color = Dim, fontSize = 13.sp)
            }
            Text(s.title ?: "Unknown title", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(s.artist ?: "Unknown artist", color = Accent, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(s.album, s.year.takeIf { it > 0 }?.toString(), s.trackNo.takeIf { it > 0 }?.let { "track $it" }).joinToString("  ·  "),
                color = Ink.copy(alpha = .8f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            val now by produceState(SystemClock.elapsedRealtime(), s) {
                while (true) { value = SystemClock.elapsedRealtime(); delay(250) }
            }
            val pos = s.positionNow(now)
            if (s.durationMs > 0) {
                LinearProgressIndicator(progress = { (pos.toFloat() / s.durationMs).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp), color = Accent, trackColor = Panel)
            }
            Text("${Diagnostics.time(pos)} / ${if (s.durationMs > 0) Diagnostics.time(s.durationMs) else "–"}", color = Dim, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KeyButton(Glyph.PREV) { send(Transport.PREVIOUS) }
                if (s.isPlaying) KeyButton(Glyph.PAUSE) { send(Transport.PAUSE) } else KeyButton(Glyph.PLAY) { send(Transport.PLAY) }
                KeyButton(Glyph.STOP) { send(Transport.STOP) }
                KeyButton(Glyph.NEXT) { send(Transport.NEXT) }
            }
        }
    }
}

private enum class Glyph { PLAY, PAUSE, STOP, NEXT, PREV }

@Composable
private fun KeyButton(g: Glyph, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 84.dp, height = 64.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFD9DAD5)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(30.dp)) {
            val w = size.width
            val h = size.height
            val ink = Color(0xFF1F2023)
            fun tri(x0: Float, x1: Float, pointRight: Boolean) {
                val p = Path()
                if (pointRight) { p.moveTo(x0, h * .15f); p.lineTo(x1, h / 2); p.lineTo(x0, h * .85f) }
                else { p.moveTo(x1, h * .15f); p.lineTo(x0, h / 2); p.lineTo(x1, h * .85f) }
                p.close(); drawPath(p, ink)
            }
            when (g) {
                Glyph.PLAY -> tri(w * .2f, w * .85f, true)
                Glyph.PAUSE -> { drawRect(ink, Offset(w * .2f, h * .15f), androidx.compose.ui.geometry.Size(w * .2f, h * .7f)); drawRect(ink, Offset(w * .6f, h * .15f), androidx.compose.ui.geometry.Size(w * .2f, h * .7f)) }
                Glyph.STOP -> drawRect(ink, Offset(w * .2f, h * .2f), androidx.compose.ui.geometry.Size(w * .6f, h * .6f))
                Glyph.NEXT -> { tri(0f, w * .5f, true); tri(w * .5f, w, true) }
                Glyph.PREV -> { tri(0f, w * .5f, false); tri(w * .5f, w, false) }
            }
        }
    }
}

@Composable
internal fun BigButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, Modifier.height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

/* ---------- diagnostics: the report, a copy button, and permission shortcuts ---------- */
@Composable
private fun DiagnosticsScreen(state: ViewerState, watcher: SessionWatcher, library: Library) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var refresh by remember { mutableIntStateOf(0) }
    val askAudio = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val audio by AudioReport.state.collectAsState()
    val report = remember(state, refresh, library, audio) { Diagnostics.report(ctx, state, library, audio) }
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (copied) "Copied ✓" else "Copy report") { clipboard.setText(AnnotatedString(report)); copied = true }
            BigButton("Refresh") { watcher.start(); refresh++; copied = false }
            if (!state.access) BigButton("Notification access") { openListenerSettings(ctx) }
            if (!Diagnostics.hasAudioPermission(ctx)) BigButton("Allow reading music") { askAudio.launch(Diagnostics.audioPermission()) }
        }
        Spacer(Modifier.height(10.dp))
        // the cassette's finish: the realism one (the default) or the flatter one from before 0.6.4
        val finish by Finish.changes.collectAsState()
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabButton("Cassette finish: Realism", finish >= 0 && Finish.v2) { Finish.set(ctx, 2); refresh++ }
            TabButton("Cassette finish: Classic", finish >= 0 && !Finish.v2) { Finish.set(ctx, 1); refresh++ }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            report, color = Ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(8.dp)).background(Panel)
                .verticalScroll(rememberScrollState()).padding(12.dp),
        )
    }
}
