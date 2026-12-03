package app.cassettemate.hunt

import app.cassettemate.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The app's only network use: looking up artwork, logos and genres. Plain HTTPS GETs, paced per site so the free
 * services aren't hammered (MusicBrainz asks for one request a second). Nothing about the user is sent.
 */
object Net {
    private val UA = "CassetteMate/${BuildConfig.VERSION_NAME} ( https://github.com/ItsJizzle/cassette-mate )"
    private val gaps = mapOf(
        "musicbrainz.org" to 1500L, "coverartarchive.org" to 250L, "api.discogs.com" to 1100L, "www.theaudiodb.com" to 700L,
    )
    private val last = HashMap<String, Long>()

    /** A reply other than OK or Not Found (a refused token, a server in trouble). */
    class HttpError(val code: Int, url: String) : IOException("HTTP $code from ${URL(url).host}")

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun pace(host: String) {
        val gap = gaps[host] ?: return
        synchronized(last) {
            val wait = (last[host] ?: 0L) + gap - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            last[host] = System.currentTimeMillis()
        }
    }

    /** The body, or null when there's nothing there (404). Throws [IOException] when offline or refused. Blocking. */
    fun bytes(url: String, headers: Map<String, String> = emptyMap(), max: Int = 16 shl 20): ByteArray? {
        // some services still hand out http:// links for pictures that are also on https (Android blocks plain http)
        var u = URL(if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url)
        var busy = 0
        repeat(8) {
            pace(u.host)
            val c = (u.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json, image/*;q=0.9, */*;q=0.5")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                when (val code = c.responseCode) {
                    200 -> return c.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > max) throw IOException("too big: $url")
                        }
                        out.toByteArray()
                    }
                    301, 302, 303, 307, 308 -> {
                        // Cover Art Archive hands images over to archive.org; only follow to https
                        val to = URL(u, c.getHeaderField("Location") ?: throw IOException("redirect without a place"))
                        if (to.protocol != "https") throw IOException("won't follow to ${to.protocol}")
                        u = to
                    }
                    404, 410 -> return null
                    // "slow down" (MusicBrainz does this when it's busy): wait as asked, or a bit longer each time, then retry
                    429, 503 -> {
                        if (++busy > 3) throw HttpError(code, u.toString())
                        val wait = c.getHeaderField("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1, 20) ?: (2L * busy)
                        Thread.sleep(wait * 1000)
                    }
                    else -> throw HttpError(code, u.toString())
                }
            } finally { c.disconnect() }
        }
        throw IOException("too many redirects or retries: $url")
    }

    fun json(url: String, headers: Map<String, String> = emptyMap()): JSONObject? =
        bytes(url, headers, 4 shl 20)?.let { JSONObject(String(it, Charsets.UTF_8)) }
}

/** A string field, or null when it's missing, blank or JSON null. */
internal fun JSONObject.text(k: String): String? = if (isNull(k)) null else optString(k).trim().takeIf { it.isNotEmpty() && it != "null" }
