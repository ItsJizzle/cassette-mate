package app.cassettemate.playback

import android.content.Context
import androidx.media3.common.Player
import app.cassettemate.library.LibraryStore

/** Where the own player was: the album, the track in it and the place in the track. */
object Resume {
    data class Place(val albumKey: String, val index: Int, val positionMs: Long)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("resume", Context.MODE_PRIVATE)

    fun save(ctx: Context, p: Player) {
        val id = p.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val (album, index) = LibraryStore.get(ctx).library.value.find(id) ?: return
        prefs(ctx).edit().putString("album", album.key).putInt("index", index).putLong("pos", p.currentPosition).apply()
    }

    fun load(ctx: Context): Place? {
        val p = prefs(ctx)
        val key = p.getString("album", null) ?: return null
        return Place(key, p.getInt("index", 0), p.getLong("pos", 0))
    }
}
