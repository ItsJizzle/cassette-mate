package app.cassettemate.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cassettemate.cassette.ArtistLettering
import app.cassettemate.cassette.DeckMotion
import app.cassettemate.cassette.Letterface
import app.cassettemate.cassette.Lettering
import app.cassettemate.hunt.Find
import app.cassettemate.hunt.Finds
import app.cassettemate.hunt.HuntSettings
import app.cassettemate.hunt.Hunter
import app.cassettemate.hunt.Kind
import app.cassettemate.hunt.Saver
import app.cassettemate.hunt.artistKey
import app.cassettemate.library.AlbumArt
import app.cassettemate.library.Artist
import app.cassettemate.library.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.Typeface as ComposeTypeface

/** Artwork settings: lookups on or off, the music folder art may be added to, the Discogs token, what was found, and lettering. */
@Composable
internal fun SettingsScreen(library: Library) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hs by HuntSettings.changes.collectAsState()
    val fc by Finds.changes.collectAsState()
    val progress by Hunter.progress.collectAsState()
    val online = remember(hs) { HuntSettings.online(ctx) }
    val tree = remember(hs) { HuntSettings.tree(ctx) }
    val hasToken = remember(hs) { HuntSettings.discogs(ctx) != null }
    val finds = remember(fc) { Finds.init(ctx); Finds.all().filter { it.found } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            HuntSettings.setTree(ctx, uri)
            Hunter.kick(ctx, force = true)
        }
    }
    var openArtist by remember { mutableStateOf<String?>(null) }
    var half by remember { mutableStateOf(DeckMotion.half) }
    val ui = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var windSound by remember { mutableStateOf(ui.getBoolean("windSound", true)) }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Heading("Tape motion") }
        item {
            Card {
                Text("How often the playing tape is redrawn. The picture is the same either way: 30 is easier on the battery, " +
                    "60 turns the reels and scrolls long titles a little more smoothly.", color = Dim, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((on, name) in listOf(true to "30 a second", false to "60 a second")) {
                        TabButton(if (half == on) "$name ✓" else name, half == on) { DeckMotion.set(ctx, on); half = on }
                    }
                }
            }
        }
        item { Heading("Winding sound") }
        item {
            Card {
                Text("Winding (REW or FF held, a swipe held, or a side button held) plays the sped-up chatter of a tape going past the head. Music played by Cassette Mate " +
                    "is heard itself, backwards when rewinding; another app's is paused while you hold, with a stand-in chatter.",
                    color = Dim, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((on, name) in listOf(true to "On", false to "Off")) {
                        TabButton(if (windSound == on) "$name ✓" else name, windSound == on) { ui.edit().putBoolean("windSound", on).apply(); windSound = on }
                    }
                }
            }
        }
        item { Heading("Level meter") }
        item { MeterCard() }
        item { Heading("App icon") }
        item { Card { AppIconPicker() } }
        item { Heading("Artwork") }
        item {
            Card {
                Text("Cassette Mate looks up what your albums are missing: cassette front scans (MusicBrainz, then Discogs), band " +
                    "logos and artist photos (TheAudioDB). It runs by itself after each library scan, so new music gets it too. " +
                    "Everything found is kept, so it all works offline.", color = Dim, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TabButton(if (online) "Online lookups: on ✓" else "Online lookups: off", online) {
                        HuntSettings.setOnline(ctx, !online); if (!online) Hunter.kick(ctx)
                    }
                    if (online) TabButton("Look again", false) { Hunter.kick(ctx, force = true) }
                }
                if (progress.running) {
                    Text("Looking… ${progress.done} of ${progress.total}", color = Ink, fontSize = 14.sp)
                    LinearProgressIndicator(
                        progress = { if (progress.total > 0) progress.done / progress.total.toFloat() else 0f },
                        modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Bg,
                    )
                } else if (progress.finished > 0) {
                    Text("Done: ${finds.size} found." + progress.note.takeIf { it.isNotEmpty() }?.let { " $it." }.orEmpty(), color = Ink, fontSize = 14.sp)
                }
            }
        }
        item {
            Card {
                Text("Save art into the music folders", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("With your OK, found art is also added next to the music, named the way Kodi and other players expect: " +
                    "cassette.jpg and cover.jpg in the album folder (cover.jpg only if the album has no cover at all), clearlogo.png " +
                    "in the artist folder. It only ever adds: nothing is replaced, renamed or deleted.", color = Dim, fontSize = 14.sp)
                if (tree != null) {
                    Text("Allowed for ${Saver.rootPath(tree) ?: tree.toString()} ✓", color = Ink, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TabButton("Choose another folder", false) { pick.launch(null) }
                        TabButton("Stop saving there", false) {
                            runCatching { ctx.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                            HuntSettings.setTree(ctx, null)
                        }
                    }
                } else {
                    Text("Not allowed yet, so finds are kept inside the app only. Tap the button, open your SD card, go into the Music " +
                        "folder, then tap \"Use this folder\" and Allow.", color = Ink, fontSize = 14.sp)
                    BigButton("Choose music folder") { pick.launch(null) }
                }
            }
        }
        item { DiscogsCard(hasToken) }
        item { Heading("Lettering") }
        item {
            Card {
                Text("A band's own logo is used when there is one. Otherwise their name is lettered in a font picked from the " +
                    "genre tag. Tap a band below to choose a font by hand.", color = Dim, fontSize = 14.sp)
                val def = remember(hs) { HuntSettings.defaultFont(ctx)?.let { runCatching { Letterface.valueOf(it) }.getOrNull() } ?: Letterface.BARLOW }
                TabButton("When there's no genre: ${def.label}", false) {
                    HuntSettings.setDefaultFont(ctx, Letterface.entries[(def.ordinal + 1) % Letterface.entries.size].name)
                }
            }
        }
        items(library.artists, key = { "artist:" + it.name }) { ar ->
            ArtistRow(ar, open = openArtist == ar.name, onOpen = { openArtist = if (openArtist == ar.name) null else ar.name })
        }
        item { Heading("Found online") }
        if (finds.isEmpty()) item { Text(if (online) "Nothing yet." else "Nothing yet: lookups are off.", color = Dim, fontSize = 14.sp) }
        items(finds, key = { "find:" + it.kind + it.subject }) { f -> FindRow(f) { scope.launch(Dispatchers.IO) { Finds.reject(f.kind, f.subject); Hunter.kick(ctx) } } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** The level meter: shown where there's room for it, or hidden for good. Its button on the deck only puts it out. */
@Composable
private fun MeterCard() {
    val ctx = LocalContext.current
    remember { MeterPrefs.load(ctx) }
    val screen = remember { MeterPrefs.fits(ctx) }
    Card {
        Text("Two rows of green, amber and red lamps for left and right, on screens with plain deck to spare. They follow " +
            "music played by Cassette Mate itself, not other apps. The button under them switches them off and on; " +
            "Hidden takes them off the deck altogether.", color = Dim, fontSize = 14.sp)
        if (screen) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((show, name) in listOf(true to "Shown", false to "Hidden")) {
                TabButton(if (MeterPrefs.shown == show) "$name ✓" else name, MeterPrefs.shown == show) { MeterPrefs.setShown(ctx, show) }
            }
        } else Text("This screen has no room for it, so it stays away.", color = Ink, fontSize = 14.sp)
    }
}

@Composable
private fun Heading(t: String) = Text(t, color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

/** The Discogs token: pasted by the user from their own Discogs account, kept only on this device. */
@Composable
private fun DiscogsCard(hasToken: Boolean) {
    val ctx = LocalContext.current
    var typed by remember { mutableStateOf("") }
    Card {
        Text("Discogs (optional)", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Discogs has many more cassette scans. It needs your own personal token: on discogs.com go to Settings → " +
            "Developers → Generate new token, copy it and paste it here. It stays on this device.", color = Dim, fontSize = 14.sp)
        if (hasToken) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Token set ✓", color = Ink, fontSize = 15.sp)
                TabButton("Remove token", false) { HuntSettings.setDiscogs(ctx, null) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    typed, { typed = it }, singleLine = true, label = { Text("Discogs token") },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink, unfocusedTextColor = Ink, focusedBorderColor = Accent, cursorColor = Accent),
                )
                if (typed.isNotBlank()) BigButton("Save") { HuntSettings.setDiscogs(ctx, typed); typed = ""; Hunter.kick(ctx, force = true) }
            }
        }
    }
}

/** A band: how their name is lettered, the font choice, and a place to paste a picture link. */
@Composable
private fun ArtistRow(ar: Artist, open: Boolean, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hs by HuntSettings.changes.collectAsState()
    val fc by Finds.changes.collectAsState()
    val lt by produceState<ArtistLettering?>(null, ar.name, hs, fc) { value = withContext(Dispatchers.IO) { Lettering.load(ctx, ar.name) } }
    val photo by produceState<Bitmap?>(null, ar.name, fc) { value = withContext(Dispatchers.IO) { Spines.artist(ar) } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).background(Bg)) {
                photo?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Box(Modifier.weight(1f).height(44.dp), contentAlignment = Alignment.CenterStart) {
                val l = lt
                if (l?.logo != null) Image(l.logo.asImageBitmap(), ar.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart, colorFilter = ColorFilter.tint(Ink))
                else Text(ar.name, color = Ink, fontSize = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontFamily = l?.let { FontFamily(ComposeTypeface(it.typeface)) })
            }
            Text(lt?.let { if (it.logo != null) "logo" else it.face.label } ?: "", color = Dim, fontSize = 13.sp)
        }
        if (open) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val l = lt
            Text(listOfNotNull(
                l?.genre?.let { "Genre: $it" } ?: "No genre tag",
                l?.logoSource?.let { "Logo from $it" },
                l?.let { "Font: ${it.face.label} (${it.faceWhy})" },
            ).joinToString(" · "), color = Dim, fontSize = 13.sp)
            val k = artistKey(ar.name)
            val chosen = remember(hs) { HuntSettings.font(ctx, k) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TabButton("Font: ${chosen?.let { runCatching { Letterface.valueOf(it).label }.getOrNull() } ?: "Automatic"}", false) {
                    // Automatic → each face in turn → back to Automatic
                    val i = chosen?.let { runCatching { Letterface.valueOf(it).ordinal }.getOrNull() } ?: -1
                    HuntSettings.setFont(ctx, k, Letterface.entries.getOrNull(i + 1)?.name)
                }
            }
            var link by remember { mutableStateOf("") }
            var msg by remember { mutableStateOf<String?>(null) }
            Text("Wrong or missing picture? Paste a link to one (a photo, or a logo PNG with a see-through background).", color = Dim, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    link, { link = it; msg = null }, singleLine = true, label = { Text("https://…") }, modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink, unfocusedTextColor = Ink, focusedBorderColor = Accent, cursorColor = Accent),
                )
                if (link.isNotBlank()) {
                    TabButton("As photo", false) { scope.launch { msg = withContext(Dispatchers.IO) { Hunter.useLink(ctx, ar, Kind.PHOTO, link) } ?: "Photo set ✓".also { link = "" } } }
                    TabButton("As logo", false) { scope.launch { msg = withContext(Dispatchers.IO) { Hunter.useLink(ctx, ar, Kind.LOGO, link) } ?: "Logo set ✓".also { link = "" } } }
                }
            }
            msg?.let { Text(it, color = Ink, fontSize = 13.sp) }
        }
    }
}

/** One thing found online: a thumbnail, where it came from, where it was saved, and a way to say it's wrong. */
@Composable
private fun FindRow(f: Find, onWrong: () -> Unit) {
    val thumb by produceState<Bitmap?>(null, f.file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.file, o)
                o.inSampleSize = AlbumArt.sampleSize(o.outWidth, o.outHeight, 200)
                o.inJustDecodeBounds = false
                BitmapFactory.decodeFile(f.file, o)
            }.getOrNull()
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(width = 64.dp, height = 80.dp).clip(RoundedCornerShape(4.dp)).background(if (f.kind == Kind.LOGO) Color(0xFF3A3C42) else Bg)) {
            thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${f.kind.label}: ${f.name}", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("From ${f.source ?: "?"}", color = Dim, fontSize = 13.sp)
            Text(f.saved?.let { "Added to $it" } ?: "Kept in the app", color = Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(4.dp))
        TabButton("Wrong match", false, onWrong)
    }
}
