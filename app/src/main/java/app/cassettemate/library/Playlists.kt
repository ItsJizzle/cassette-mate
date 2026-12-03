package app.cassettemate.library

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import app.cassettemate.BuildConfig
import java.io.File
import java.net.URLDecoder

/** A playlist file, matched against the library. [missing] counts the lines that point at music that isn't there. */
data class Playlist(val name: String, val file: String, val tracks: List<Track>, val missing: Int) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
}

/**
 * Namida's M3U playlists (Namida/M3U Playlists on the device), read only: the app never writes, moves or deletes
 * them. Each line is matched to a track in the library by its path, or failing that by its file name.
 */
object Playlists {
    private const val TAG = "CM.Playlists"
    const val NAMIDA_DIR = "Namida/M3U Playlists"

    /** Where playlists are read from: Namida's folder, plus (dev builds only) the app's own test folder. */
    fun folders(ctx: Context): List<File> = listOfNotNull(
        File(Environment.getExternalStorageDirectory(), NAMIDA_DIR),
        if (BuildConfig.APPLICATION_ID.endsWith(".dev")) ctx.getExternalFilesDir("playlists") else null,
    )

    /** Blocking: reads the playlist files. Call off the main thread. */
    fun load(ctx: Context, lib: Library): List<Playlist> {
        val files = LinkedHashMap<String, File>()
        for (dir in folders(ctx)) dir.listFiles()?.filter { isPlaylist(it.name) }?.forEach { files[it.path] = it }
        // Android may hide non-music files from a plain folder listing: the media index lists playlists too
        runCatching {
            ctx.contentResolver.query(
                MediaStore.Files.getContentUri("external"), arrayOf(MediaStore.Files.FileColumns.DATA),
                "${MediaStore.Files.FileColumns.DATA} LIKE ?", arrayOf("%/$NAMIDA_DIR/%"), null,
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { p -> if (isPlaylist(p)) files.putIfAbsent(p, File(p)) } }
        }.onFailure { Log.i(TAG, "media index has no playlists for us: ${it.message}") }
        val index = Index(lib)
        return files.values.mapNotNull { f ->
            runCatching {
                val entries = parse(f.readText(), f.parentFile?.path ?: "")
                val tracks = entries.mapNotNull { index.match(it) }
                Playlist(f.nameWithoutExtension, f.path, tracks, entries.size - tracks.size)
            }.onFailure { Log.w(TAG, "couldn't read ${f.path}: ${it.message}") }.getOrNull()
        }.sortedBy { it.name.lowercase() }
    }

    fun isPlaylist(name: String) = name.endsWith(".m3u", true) || name.endsWith(".m3u8", true)

    /** The entries of an M3U file as full paths ([base] is the playlist's own folder, for relative lines). */
    fun parse(text: String, base: String): List<String> = text.removePrefix("﻿").lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { line ->
            when {
                line.startsWith("file://") -> runCatching { URLDecoder.decode(line.removePrefix("file://").replace("+", "%2B"), "UTF-8") }.getOrDefault(line.removePrefix("file://"))
                line.startsWith("/") -> line
                Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(line) -> line.replace('\\', '/')   // a Windows path: only the name will match
                else -> normalise("$base/${line.replace('\\', '/')}")
            }
        }.toList()

    private fun normalise(p: String): String {
        val out = ArrayDeque<String>()
        for (part in p.split('/')) when (part) {
            "", "." -> {}
            ".." -> out.removeLastOrNull()
            else -> out.addLast(part)
        }
        return "/" + out.joinToString("/")
    }

    /** Finds library tracks by path: exactly, then the same path on another name for the same storage, then the file name if only one track has it. */
    class Index(lib: Library) {
        private val byPath = HashMap<String, Track>()
        private val byTail = HashMap<String, Track>()
        private val byName = HashMap<String, MutableList<Track>>()

        init {
            for (a in lib.albums) for (t in a.tracks) {
                byPath[t.path] = t
                tail(t.path)?.let { byTail[it] = t }
                byName.getOrPut(t.fileName.lowercase()) { mutableListOf() } += t
            }
        }

        fun match(path: String): Track? =
            byPath[path] ?: tail(path)?.let { byTail[it] }
                ?: byName[path.substringAfterLast('/').lowercase()]?.singleOrNull()

        /** The path inside its storage: /storage/emulated/0/Music/x.flac and /sdcard/Music/x.flac are the same file. */
        private fun tail(p: String): String? {
            val m = Regex("^/(?:storage/(?:emulated/\\d+|self/primary|[^/]+)|sdcard|mnt/sdcard)/(.+)$").find(p) ?: return null
            return m.groupValues[1].lowercase()
        }
    }
}
