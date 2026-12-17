package app.cassettemate.playback

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import app.cassettemate.media.MediaListenerService
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What the sleep timer is set to. */
sealed interface Sleep {
    data object Off : Sleep
    /** Pause at [endsAt], on the clock that counts while asleep (elapsed realtime, milliseconds). */
    data class Until(val endsAt: Long, val minutes: Int) : Sleep
    /** Pause when the track that's playing ends. */
    data object TrackEnd : Sleep
}

/** How long the app's own player takes to fade out before the timer pauses it. */
const val SLEEP_FADE_MS = 15_000L

/** Whole minutes left, counting a part of one as one: 1 right up to the end. */
fun minutesLeft(endsAt: Long, now: Long): Int = ((endsAt - now + 59_999) / 60_000).toInt().coerceAtLeast(0)

/** The volume, 0 to 1, with [left] milliseconds to go: full until the fade, then down to nothing. */
fun sleepVolume(left: Long): Float = (left.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)

/**
 * The sleep timer. It pauses whatever is playing, the app's own player or another app's (those need notification
 * access, as for the deck). It lives with the app's process, which playing music and notification access keep alive
 * with the screen off. The own player fades itself out on the way (see PlaybackService), and handles "end of track"
 * itself, to the sample.
 */
object SleepTimer {
    val MINUTES = listOf(15, 30, 45, 60, 90)
    /** The range a time of your own can be, in minutes. */
    val CUSTOM = 1..600

    private const val KEY_CUSTOM = "sleepCustom"

    /** The listener's own time, the menu's custom slot; null until they've made one. */
    fun custom(ctx: Context): Int? = prefs(ctx).getInt(KEY_CUSTOM, 0).takeIf { it in CUSTOM }
    fun setCustom(ctx: Context, minutes: Int) = prefs(ctx).edit().putInt(KEY_CUSTOM, minutes.coerceIn(CUSTOM)).apply()
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<Sleep>(Sleep.Off)
    val state: StateFlow<Sleep> = _state

    private val scope by lazy { MainScope() }
    private var job: Job? = null

    fun start(ctx: Context, minutes: Int) {
        val app = ctx.applicationContext
        val until = Sleep.Until(SystemClock.elapsedRealtime() + minutes * 60_000L, minutes)
        job?.cancel()
        _state.value = until
        job = scope.launch {
            while (true) {
                val left = until.endsAt - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(left.coerceAtMost(1000))
            }
            sessions(app).filter { it.playing }.forEach { it.transportControls.pause() }
            delay(1000)   // the pause lands before the own player turns its volume back up
            _state.value = Sleep.Off
        }
    }

    fun atTrackEnd(ctx: Context) {
        val app = ctx.applicationContext
        job?.cancel()
        _state.value = Sleep.TrackEnd
        job = scope.launch {
            // the other apps: their track is watched from here
            val seen = HashMap<String, Pair<String?, Long>>()   // per app, its track and how much of it was left
            while (true) {
                for (c in sessions(app).filter { it.packageName != app.packageName && it.playing }) {
                    val title = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    val left = left(c)
                    val before = seen[c.packageName]
                    // at the very end, or it has just moved on by itself (a skip part way through doesn't count)
                    if (left in 0..700 || before != null && before.first != title && before.second in 0..2500) {
                        c.transportControls.pause()
                        // some apps carry on into the next track over a pause sent right at the change: say it again
                        delay(900)
                        if (c.playing) c.transportControls.pause()
                        _state.value = Sleep.Off
                        return@launch
                    }
                    seen[c.packageName] = title to left
                }
                delay(250)
            }
        }
    }

    fun cancel() {
        job?.cancel(); job = null
        _state.value = Sleep.Off
    }

    private val MediaController.playing get() = playbackState?.state == PlaybackState.STATE_PLAYING

    /** Milliseconds left of a session's track, or -1 if it doesn't say. */
    private fun left(c: MediaController): Long {
        val s = c.playbackState ?: return -1
        val dur = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        if (dur <= 0 || s.lastPositionUpdateTime <= 0) return -1
        val at = s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
        return (dur - at).coerceAtLeast(0)
    }

    /** The app's own session, and every other app's that Android will show us. */
    private fun sessions(ctx: Context): List<MediaController> {
        val own = OwnSession.token.value?.let { MediaController(ctx, it) }
        val others = runCatching {
            ctx.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(ctx, MediaListenerService::class.java))
                .filter { it.packageName != ctx.packageName }
        }.getOrDefault(emptyList())
        return others + listOfNotNull(own)
    }
}
