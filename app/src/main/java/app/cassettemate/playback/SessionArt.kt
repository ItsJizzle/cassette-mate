package app.cassettemate.playback

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import app.cassettemate.library.AlbumArt
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * The cover the player's media session hands to Android (the lock screen, the notification, Bluetooth). Android
 * shrinks it to 640 pixels there, but Media3's own loader decoded the whole file first and held on to it: up to
 * 64 MB for a 4000-pixel cover. This reads it at 640 to begin with.
 */
@OptIn(UnstableApi::class)
internal object SessionArt : BitmapLoader {
    private const val PX = 640
    private val reader = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor { r -> Thread(r, "CM session art").apply { isDaemon = true } })

    override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        reader.submit(Callable { requireNotNull(AlbumArt.decode(data, PX)) { "unreadable picture" } })

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        reader.submit(Callable { requireNotNull(uri.path?.let { AlbumArt.decode(it, PX) }) { "unreadable picture: $uri" } })
}
