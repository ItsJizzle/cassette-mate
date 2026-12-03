package app.cassettemate.hunt

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The artwork settings: whether lookups may use the network at all, the user's own Discogs token (kept only on the
 * device, never shown in diagnostics), and the music folder they let the app add artwork to.
 */
object HuntSettings {
    /** Bumped on every change, so screens can redraw. */
    val changes = MutableStateFlow(0)
    private fun p(ctx: Context): SharedPreferences = ctx.applicationContext.getSharedPreferences("hunt", Context.MODE_PRIVATE)
    private fun edit(ctx: Context, block: SharedPreferences.Editor.() -> Unit) { p(ctx).edit().apply(block).apply(); changes.value++ }

    fun online(ctx: Context) = p(ctx).getBoolean("online", true)
    fun setOnline(ctx: Context, on: Boolean) = edit(ctx) { putBoolean("online", on) }

    fun discogs(ctx: Context): String? = p(ctx).getString("discogs", null)?.trim()?.takeIf { it.isNotEmpty() }
    fun setDiscogs(ctx: Context, token: String?) = edit(ctx) { if (token.isNullOrBlank()) remove("discogs") else putString("discogs", token.trim()) }

    /** The folder tree the user picked for saving artwork, if Android still lets the app write there. */
    fun tree(ctx: Context): Uri? {
        val s = p(ctx).getString("tree", null) ?: return null
        val uri = Uri.parse(s)
        val held = ctx.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        return uri.takeIf { held }
    }
    fun setTree(ctx: Context, uri: Uri?) = edit(ctx) { if (uri == null) remove("tree") else putString("tree", uri.toString()) }

    /** The lettering chosen by hand for an artist (a [app.cassettemate.cassette.Face] name), or null for automatic. */
    fun font(ctx: Context, artistKey: String): String? = p(ctx).getString("font:$artistKey", null)
    fun setFont(ctx: Context, artistKey: String, face: String?) = edit(ctx) { if (face == null) remove("font:$artistKey") else putString("font:$artistKey", face) }

    /** The lettering for artists with no genre to go on. */
    fun defaultFont(ctx: Context): String? = p(ctx).getString("font:*", null)
    fun setDefaultFont(ctx: Context, face: String?) = setFont(ctx, "*", face)
}
