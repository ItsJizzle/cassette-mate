package app.cassettemate.hunt

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** Checks on downloaded pictures, before anything is kept. */
object Img {
    /** Width and height, without decoding the picture; null if it isn't a picture Android can read. */
    fun size(b: ByteArray): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    fun isJpeg(b: ByteArray) = b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
    fun isPng(b: ByteArray) = b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()

    /** The same picture as a JPEG (cover.jpg and cassette.jpg must be JPEGs whatever the source sent). */
    fun asJpeg(b: ByteArray): ByteArray? {
        if (isJpeg(b)) return b
        val bmp = BitmapFactory.decodeByteArray(b, 0, b.size) ?: return null
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it); bmp.recycle() }.toByteArray()
    }

    /**
     * True for a picture shaped like a cassette's front insert: upright, about 65 × 101.6 mm (1 : 1.56). Photos of
     * the shell itself (wide) or of the whole unfolded card are turned down.
     */
    fun looksLikeJCard(w: Int, h: Int) = w >= 300 && h.toFloat() / w in 1.3f..1.9f
}
