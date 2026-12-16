package app.cassettemate.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.cassettemate.MainActivity
import app.cassettemate.library.LibraryStore
import app.cassettemate.library.Playlists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The app's own player. Albums play gapless, keep going with the screen off (a foreground service with a
 * notification, a wake lock while playing), pause when headphones are pulled out and for other apps' audio, and
 * answer the side keys, headphone buttons and Bluetooth through their own media session.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    @Volatile private var session: MediaSession? = null
    /**
     * The player and its session run on their own thread, not the screen's: loading an album (and the session telling
     * Android about it) took the main thread for a third of a second, right while the case's animation was playing.
     */
    private val thread = android.os.HandlerThread("CM player", android.os.Process.THREAD_PRIORITY_AUDIO).apply { start() }
    private val handler = android.os.Handler(thread.looper)
    private val scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher("CM player"))

    override fun onCreate() {
        super.onCreate()
        // made on the player's thread (it may only be touched there); a moment's wait, so the session is ready when asked for
        val ready = java.util.concurrent.CountDownLatch(1)
        handler.post { try { setUp() } finally { ready.countDown() } }
        ready.await()
    }

    private fun setUp() {
        val player = ExoPlayer.Builder(this, HiResRenderers(this))
            .setLooper(thread.looper)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addAnalyticsListener(AudioReport.listener(this))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val s = MediaSession.Builder(this, BookPlayer(player) { LibraryStore.get(this).library.value }).setSessionActivity(open).setBitmapLoader(CacheBitmapLoader(SessionArt)).build()
        session = s
        OwnSession.token.value = s.platformToken
        restore(player)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = Resume.save(this@PlaybackService, player)
            override fun onIsPlayingChanged(isPlaying: Boolean) = Resume.save(this@PlaybackService, player)
            // the sleep timer's "end of track" is done once the player has stopped there (or run out of tracks)
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.cancel()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && SleepTimer.state.value == Sleep.TrackEnd) SleepTimer.cancel()
            }
            // a book's place is also kept as it's left: wound while paused, or its tape swapped for another
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (Resume.playlist != null) return
                Places.save(this@PlaybackService, old.mediaItem?.mediaId, old.positionMs)
                Places.save(this@PlaybackService, new.mediaItem?.mediaId, new.positionMs)
            }
        })
        // the sleep timer: a fade over its last seconds, or a stop at the end of this track
        scope.launch {
            SleepTimer.state.collectLatest { sleep ->
                player.pauseAtEndOfMediaItems = sleep == Sleep.TrackEnd
                player.volume = 1f
                if (sleep !is Sleep.Until) return@collectLatest
                delay((sleep.endsAt - SystemClock.elapsedRealtime() - SLEEP_FADE_MS).coerceAtLeast(0))
                while (isActive) {
                    player.volume = sleepVolume(sleep.endsAt - SystemClock.elapsedRealtime())
                    delay(200)
                }
            }
        }
        // keep the place every few seconds while playing, so a crash or reboot loses little
        scope.launch { while (isActive) { delay(10_000); if (player.isPlaying) Resume.save(this@PlaybackService, player) } }
    }

    /** Put back the album and place from last time, paused, once the library has loaded. */
    private fun restore(player: ExoPlayer) {
        val r = Resume.load(this) ?: return
        scope.launch {
            val store = LibraryStore.get(this@PlaybackService)
            val lib = withTimeoutOrNull(5000) { store.library.first { !it.isEmpty } } ?: return@launch
            // a playlist that's still there and still has that track comes back as the playlist; otherwise the track's album
            val pl = r.playlist?.let { f -> withContext(Dispatchers.IO) { Playlists.load(this@PlaybackService, lib).firstOrNull { it.file == f } } }
            val plItems = pl?.toMediaItems(lib)?.takeIf { r.queueIndex in it.indices }
            if (plItems != null) {
                if (player.mediaItemCount > 0) return@launch
                Resume.playlist = pl.file
                player.setMediaItems(plItems, r.queueIndex, r.positionMs)
                player.prepare()
                return@launch
            }
            val album = lib.album(r.albumKey) ?: return@launch
            if (player.mediaItemCount > 0) return@launch   // something was started meanwhile
            player.setMediaItems(album.toMediaItems(), r.index.coerceIn(0, album.tracks.size - 1), r.positionMs)
            player.prepare()
            // The saved library can be out of date: after the card is taken out and put back, Android gives every
            // file a new id, so the restored queue can't open. When the new scan comes in, rebuild it from that.
            store.library.drop(1).collect { fresh ->
                if (player.playerError == null) return@collect
                val again = fresh.album(r.albumKey) ?: return@collect
                val i = player.currentMediaItemIndex.coerceIn(0, again.tracks.size - 1)
                player.setMediaItems(again.toMediaItems(), i, player.currentPosition.coerceAtLeast(0))
                player.prepare()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // swiped away from recents: keep playing if music is playing, otherwise go
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player ?: return stopSelf()
        handler.post { if (!p.playWhenReady || p.mediaItemCount == 0) stopSelf() }
    }

    override fun onDestroy() {
        scope.cancel()
        OwnSession.token.value = null
        val s = session
        session = null
        // the player is let go on its own thread, then the thread ends
        handler.post {
            s?.let { Resume.save(this, it.player); it.player.release(); it.release() }
            thread.quitSafely()
        }
        super.onDestroy()
    }
}
