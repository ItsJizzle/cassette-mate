package app.cassettemate.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import app.cassettemate.playback.OwnSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One other app's media session, as the viewer sees it. */
data class SessionInfo(
    val pkg: String,
    val appLabel: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val trackNo: Long,
    val trackCount: Long,
    val discNo: Long,
    val year: Long,
    val durationMs: Long,
    val art: Bitmap?,
    val artSource: String,
    val stateCode: Int,
    val positionMs: Long,
    val updateTime: Long,
    val speed: Float,
    val actions: Long,
    val mediaId: String? = null,
    val own: Boolean = false,      // the app's own player
) {
    val isPlaying get() = stateCode == PlaybackState.STATE_PLAYING

    /** Where playback is now, worked out from the last reported position, its time and the speed (not our own timer). */
    fun positionNow(now: Long = SystemClock.elapsedRealtime()): Long {
        if (!isPlaying || updateTime <= 0) return positionMs
        val p = positionMs + ((now - updateTime) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

data class ViewerState(
    val access: Boolean = false,
    val sessions: List<SessionInfo> = emptyList(),
    val active: SessionInfo? = null,
    val error: String? = null,
)

enum class Transport { PLAY, PAUSE, STOP, NEXT, PREVIOUS }

/** Follows the media sessions of other players (Namida, Musicolet, HiByMusic, anything with a session). */
class SessionWatcher(private val ctx: Context) {
    private val msm = ctx.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent = ComponentName(ctx, MediaListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(ViewerState())
    val state: StateFlow<ViewerState> = _state

    private var controllers: List<MediaController> = emptyList()
    private var system: List<MediaController> = emptyList()   // other apps' sessions (needs notification access)
    private var own: MediaController? = null                  // the app's own player, seen without any access
    private var access = false
    private var scope: CoroutineScope? = null
    private val callbacks = mutableMapOf<MediaController, MediaController.Callback>()
    private var listening = false

    /** The player we follow when nothing is playing: the last one that started playing, or the one picked in the viewer. Kept across restarts. */
    private val prefs = ctx.getSharedPreferences("watcher", Context.MODE_PRIVATE)
    private var followPkg: String? = prefs.getString("follow", null)
    /** When the followed player was last chosen, as wall-clock ms (so it holds across restarts of the app). */
    private var followAt: Long = prefs.getLong("followAt", 0L)
    private val wasPlaying = mutableSetOf<String>()

    /** Follow [pkg] from now on (picked by hand in the viewer). */
    fun follow(pkg: String) {
        setFollow(pkg, System.currentTimeMillis())
        publish()
    }

    private fun setFollow(pkg: String, at: Long) {
        if (pkg == followPkg && at <= followAt) return
        followPkg = pkg; followAt = maxOf(followAt, at)
        prefs.edit().putString("follow", pkg).putLong("followAt", followAt).apply()
    }

    /** When [s]'s player last changed what it was doing (played, paused, skipped, sought), as wall-clock ms. */
    private fun changedAt(s: SessionInfo): Long =
        if (s.updateTime <= 0) 0L else System.currentTimeMillis() - (SystemClock.elapsedRealtime() - s.updateTime)

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        track(list ?: emptyList())
    }

    fun hasAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun start() {
        if (scope == null) scope = MainScope().also { sc ->
            sc.launch { OwnSession.token.collect { t -> own = t?.let { MediaController(ctx, it) }; track(system) } }
        }
        access = hasAccess()
        if (!access) {
            track(emptyList())
            return
        }
        try {
            if (!listening) {
                msm.addOnActiveSessionsChangedListener(sessionsChanged, listenerComponent, handler)
                listening = true
            }
            track(msm.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            access = false
            track(emptyList())
            _state.value = _state.value.copy(error = e.message)
        }
    }

    fun stop() {
        if (listening) {
            msm.removeOnActiveSessionsChangedListener(sessionsChanged)
            listening = false
        }
        callbacks.forEach { (c, cb) -> c.unregisterCallback(cb) }
        callbacks.clear()
        controllers = emptyList()
        system = emptyList()
        scope?.cancel(); scope = null
        own = null
    }

    /** Moves the other player to [ms] into the track (after winding with FF/REW held). */
    fun seek(pkg: String, ms: Long) {
        controllers.firstOrNull { it.packageName == pkg }?.transportControls?.seekTo(ms.coerceAtLeast(0))
    }

    /** Sends a key to the player that's showing. STOP pauses and goes back to the start of the track. */
    fun send(pkg: String, t: Transport) {
        val c = controllers.firstOrNull { it.packageName == pkg } ?: return
        val tc = c.transportControls
        when (t) {
            Transport.PLAY -> tc.play()
            Transport.PAUSE -> tc.pause()
            Transport.STOP -> { tc.pause(); tc.seekTo(0) }
            Transport.NEXT -> tc.skipToNext()
            Transport.PREVIOUS -> tc.skipToPrevious()
        }
    }

    private fun track(list: List<MediaController>) {
        callbacks.forEach { (c, cb) -> c.unregisterCallback(cb) }
        callbacks.clear()
        // Android lists our own session too when access is on: use the direct one instead, last so other players win ties
        system = list.filter { it.packageName != ctx.packageName }
        controllers = system + listOfNotNull(own)
        for (c in controllers) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
                override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
                override fun onSessionDestroyed() = publish()
            }
            c.registerCallback(cb, handler)
            callbacks[c] = cb
        }
        publish()
    }

    private fun publish() {
        val infos = controllers.map { describe(it) }
        // a player that has just started playing becomes the one we follow
        val nowPlaying = infos.filter { it.isPlaying }.map { it.pkg }.toSet()
        (nowPlaying - wasPlaying).firstOrNull()?.let { setFollow(it, System.currentTimeMillis()) }
        wasPlaying.clear(); wasPlaying += nowPlaying
        // and, unless the followed one is playing, whichever player was used last, even while we weren't watching
        // (played then paused in Namida while the app was shut, say). Only playing or paused players count: a
        // player that's merely been opened or has given up reports nothing worth following. Our own player is left
        // out here: it reports a change just by being woken with last time's album when the app opens (it's still
        // followed when it starts playing, above).
        if (infos.none { it.pkg == followPkg && it.isPlaying }) {
            infos.filter { !it.own && (it.stateCode == PlaybackState.STATE_PLAYING || it.stateCode == PlaybackState.STATE_PAUSED) }
                .maxByOrNull { changedAt(it) }
                ?.let { s -> val at = changedAt(s); if (s.pkg != followPkg && at > followAt + 1000) setFollow(s.pkg, at) }
        }
        // the one to show: the followed player if it is playing, else any that is playing, else the followed one
        // (so pausing it doesn't hand the screen and the keys to some other app), else Android's most recent
        val followed = infos.firstOrNull { it.pkg == followPkg }
        val active = followed?.takeIf { it.isPlaying } ?: infos.firstOrNull { it.isPlaying } ?: followed ?: infos.firstOrNull()
        _state.value = ViewerState(access = access, sessions = infos, active = active)
    }

    private fun describe(c: MediaController): SessionInfo {
        val m = c.metadata
        val s = c.playbackState
        fun str(k: String) = m?.getString(k)?.takeIf { it.isNotBlank() }
        fun num(k: String) = m?.getLong(k) ?: 0L
        val (art, source) = when {
            m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null ->
                m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) to "session: album art bitmap"
            m?.getBitmap(MediaMetadata.METADATA_KEY_ART) != null ->
                m.getBitmap(MediaMetadata.METADATA_KEY_ART) to "session: art bitmap"
            m?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) != null ->
                m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) to "session: display icon"
            str(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) != null ->
                null to "session: album art URI (not loaded yet) " + str(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            else -> null to "none from the session"
        }
        return SessionInfo(
            pkg = c.packageName,
            appLabel = labelFor(c.packageName),
            title = str(MediaMetadata.METADATA_KEY_TITLE) ?: str(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            artist = str(MediaMetadata.METADATA_KEY_ARTIST) ?: str(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            album = str(MediaMetadata.METADATA_KEY_ALBUM),
            albumArtist = str(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            trackNo = num(MediaMetadata.METADATA_KEY_TRACK_NUMBER),
            trackCount = num(MediaMetadata.METADATA_KEY_NUM_TRACKS),
            discNo = num(MediaMetadata.METADATA_KEY_DISC_NUMBER),
            year = num(MediaMetadata.METADATA_KEY_YEAR),
            durationMs = num(MediaMetadata.METADATA_KEY_DURATION),
            art = art,
            artSource = source,
            stateCode = s?.state ?: PlaybackState.STATE_NONE,
            positionMs = s?.position ?: 0L,
            updateTime = s?.lastPositionUpdateTime ?: 0L,
            speed = s?.playbackSpeed ?: 1f,
            actions = s?.actions ?: 0L,
            mediaId = str(MediaMetadata.METADATA_KEY_MEDIA_ID),
            own = c.packageName == ctx.packageName,
        )
    }

    private fun labelFor(pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}

fun stateName(code: Int): String = when (code) {
    PlaybackState.STATE_PLAYING -> "playing"
    PlaybackState.STATE_PAUSED -> "paused"
    PlaybackState.STATE_STOPPED -> "stopped"
    PlaybackState.STATE_BUFFERING -> "buffering"
    PlaybackState.STATE_CONNECTING -> "connecting"
    PlaybackState.STATE_ERROR -> "error"
    PlaybackState.STATE_FAST_FORWARDING -> "fast-forwarding"
    PlaybackState.STATE_REWINDING -> "rewinding"
    PlaybackState.STATE_SKIPPING_TO_NEXT -> "skipping to next"
    PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> "skipping to previous"
    PlaybackState.STATE_NONE -> "none"
    else -> "state $code"
}
