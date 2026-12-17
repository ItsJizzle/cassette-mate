package app.cassettemate.playback

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import android.view.KeyEvent

/** How many times faster than playing the tape goes while it's wound. */
const val WIND_X = 16f
/** How long a next or previous button is held before it winds instead of skipping. */
const val KEY_HOLD_MS = 450L

/** Which way a button winds or skips: 1 forwards, -1 back, 0 for any other button. */
fun windKey(code: Int): Int = when (code) {
    KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
    KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND -> -1
    else -> 0
}

/** Where a track of our own player's is read from, by its id. */
fun trackUri(mediaId: String?): Uri? =
    mediaId?.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) }
