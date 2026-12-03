package app.cassettemate

import android.media.session.PlaybackState
import app.cassettemate.media.SessionInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** The viewer works out where a track is from the player's last report, not from its own timer. */
class PositionTest {
    private fun session(state: Int, pos: Long, at: Long, speed: Float = 1f, dur: Long = 200_000) = SessionInfo(
        pkg = "x", appLabel = "x", title = null, artist = null, album = null, albumArtist = null,
        trackNo = 0, trackCount = 0, discNo = 0, year = 0, durationMs = dur, art = null, artSource = "",
        stateCode = state, positionMs = pos, updateTime = at, speed = speed, actions = 0,
    )

    @Test fun movesOnWhilePlaying() = assertEquals(15_000, session(PlaybackState.STATE_PLAYING, 10_000, 1_000).positionNow(6_000))
    @Test fun followsThePlayersSpeed() = assertEquals(20_000, session(PlaybackState.STATE_PLAYING, 10_000, 1_000, speed = 2f).positionNow(6_000))
    @Test fun standsStillWhenPaused() = assertEquals(10_000, session(PlaybackState.STATE_PAUSED, 10_000, 1_000).positionNow(60_000))
    @Test fun neverRunsPastTheEnd() = assertEquals(200_000, session(PlaybackState.STATE_PLAYING, 199_000, 1_000).positionNow(50_000))
}
