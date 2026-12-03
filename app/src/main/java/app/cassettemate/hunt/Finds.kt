package app.cassettemate.hunt

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** What was looked up: an artist's photo or logo, or an album's cassette front or cover. */
enum class Kind(val label: String) { PHOTO("Artist photo"), LOGO("Band logo"), CASSETTE("Cassette front"), COVER("Album cover") }

/**
 * One lookup and its result. [subject] is the artist key or the album key. [file] is the app's own copy (kept for
 * offline use); [saved] is the copy added to the music folder, if the user allowed that. [rejected] remembers
 * pictures the user said were wrong, so they're never picked again.
 */
data class Find(
    val kind: Kind,
    val subject: String,
    val name: String,
    val source: String? = null,
    val url: String? = null,
    val file: String? = null,
    val saved: String? = null,
    val tried: Long = 0L,
    val rejected: Set<String> = emptySet(),
    val genre: String? = null,
) {
    val found get() = file != null && File(file).exists()
}

/** An artist's name as a key: case, spaces and punctuation don't matter ("Children of Bodom" = "children-of-bodom"). */
fun artistKey(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

/** Every lookup so far, kept in the app's own storage (filesDir/hunt), with the pictures it found. */
object Finds {
    private var dir: File? = null
    private val map = ConcurrentHashMap<String, Find>()
    private val ignored = ConcurrentHashMap.newKeySet<String>()
    /** Bumped whenever something is found or rejected, so spines, labels and cases can pick it up. */
    val changes = MutableStateFlow(0)

    @Synchronized fun init(ctx: Context) {
        if (dir != null) return
        dir = File(ctx.applicationContext.filesDir, "hunt").apply { mkdirs() }
        runCatching {
            val f = File(dir, "finds.json")
            if (!f.exists()) return@runCatching
            val o = JSONObject(f.readText())
            val arr = o.optJSONArray("finds") ?: JSONArray()
            for (i in 0 until arr.length()) fromJson(arr.getJSONObject(i))?.let { map[key(it.kind, it.subject)] = it }
            o.optJSONArray("ignored")?.let { a -> for (i in 0 until a.length()) ignored += a.getString(i) }
        }.onFailure { Log.w("CM.Hunt", "couldn't read finds", it) }
    }

    private fun key(kind: Kind, subject: String) = "${kind.name}|$subject"
    fun get(kind: Kind, subject: String): Find? = map[key(kind, subject)]
    fun all(): List<Find> = map.values.sortedWith(compareBy({ it.kind }, { it.name.lowercase() }))

    /** The find for [subject], only if a picture was found and is still on disk. */
    fun find(kind: Kind, subject: String): Find? = get(kind, subject)?.takeIf { it.found }

    /** The picture found for [subject], if there is one and it's still on disk. */
    fun file(kind: Kind, subject: String): File? = get(kind, subject)?.file?.let(::File)?.takeIf { it.exists() }

    /** True for a file in a music folder that the user said is wrong (the app never deletes it; it just stops using it). */
    fun isIgnored(path: String) = path in ignored

    fun put(f: Find) { map[key(f.kind, f.subject)] = f; save(); changes.value++ }

    /** Where to keep the app's copy of a picture. */
    fun cacheFile(kind: Kind, subject: String, ext: String): File =
        File(dir, "${kind.name.lowercase()}-${sha1(subject).take(16)}.$ext")

    /** The user says this picture is wrong: drop the app's copy, stop using any copy added to the music folder, look again. */
    fun reject(kind: Kind, subject: String) {
        val f = get(kind, subject) ?: return
        f.file?.let { File(it).delete() }
        f.saved?.let { ignored += it }
        put(f.copy(source = null, url = null, file = null, saved = null, tried = 0L, rejected = f.rejected + listOfNotNull(f.url)))
    }

    @Synchronized private fun save() {
        val d = dir ?: return
        runCatching {
            val o = JSONObject().put("v", 1)
                .put("finds", JSONArray().apply { map.values.forEach { put(toJson(it)) } })
                .put("ignored", JSONArray(ignored.toList()))
            val tmp = File(d, "finds.json.tmp"); tmp.writeText(o.toString()); tmp.renameTo(File(d, "finds.json"))
        }.onFailure { Log.w("CM.Hunt", "couldn't save finds", it) }
    }

    private fun toJson(f: Find) = JSONObject().put("kind", f.kind.name).put("subject", f.subject).put("name", f.name)
        .put("source", f.source ?: "").put("url", f.url ?: "").put("file", f.file ?: "").put("saved", f.saved ?: "")
        .put("tried", f.tried).put("rejected", JSONArray(f.rejected.toList())).put("genre", f.genre ?: "")

    private fun fromJson(o: JSONObject): Find? = runCatching {
        fun s(k: String) = o.optString(k).takeIf { it.isNotEmpty() }
        val rej = o.optJSONArray("rejected")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        Find(Kind.valueOf(o.getString("kind")), o.getString("subject"), o.getString("name"), s("source"), s("url"), s("file"), s("saved"),
            o.optLong("tried"), rej, s("genre"))
    }.getOrNull()

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
