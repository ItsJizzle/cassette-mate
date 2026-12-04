package app.cassettemate.cassette

import android.graphics.Bitmap
import kotlin.math.max

/** Soft, smooth blurs of artwork, for backgrounds that are drawn much bigger than the picture they're made from. */
object Blur {
    /**
     * [art] shrunk to at most [side] pixels across (halving each time, so fine detail averages out instead of
     * sparkling), then blurred by [radius] pixels with three box passes, which comes out close to a true Gaussian.
     * Blurred well past its own pixel size, it can be stretched over a whole insert with no blocks or streaks.
     */
    fun soft(art: Bitmap, side: Int = 128, radius: Int = 5): Bitmap {
        var b = if (art.config == Bitmap.Config.HARDWARE) art.copy(Bitmap.Config.ARGB_8888, false) else art
        while (b.width > side || b.height > side) {
            val n = Bitmap.createScaledBitmap(b, max(1, b.width / 2), max(1, b.height / 2), true)
            if (b !== art) b.recycle()
            b = n
        }
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        if (b !== art) b.recycle()
        val tmp = IntArray(w * h)
        repeat(3) {
            pass(px, tmp, w, h, radius, horizontal = true)
            pass(tmp, px, w, h, radius, horizontal = false)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** One box blur along rows (or columns) from [src] into [dst], a running sum with the edges held. */
    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val n = 2 * r + 1
        for (line in 0 until lines) {
            fun at(i: Int): Int {
                val k = i.coerceIn(0, len - 1)
                return src[if (horizontal) line * w + k else k * w + line]
            }
            var a = 0; var rr = 0; var g = 0; var bb = 0
            for (i in -r..r) { val c = at(i); a += c ushr 24; rr += (c shr 16) and 255; g += (c shr 8) and 255; bb += c and 255 }
            for (i in 0 until len) {
                dst[if (horizontal) line * w + i else i * w + line] = ((a / n) shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (bb / n)
                val out = at(i - r); val inn = at(i + r + 1)
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 255) - ((out shr 16) and 255)
                g += ((inn shr 8) and 255) - ((out shr 8) and 255)
                bb += (inn and 255) - (out and 255)
            }
        }
    }
}
