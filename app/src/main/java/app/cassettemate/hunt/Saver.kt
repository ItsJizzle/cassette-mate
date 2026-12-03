package app.cassettemate.hunt

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import java.io.File

/**
 * Adds a found picture to a music folder, through the folder access the user granted (Android's folder picker).
 * It only ever adds: if a file of that name is already there it does nothing, and it never renames, overwrites,
 * moves or deletes anything.
 */
object Saver {
    /** The real path of the picked folder, e.g. "8070-15F0:Music" → /storage/8070-15F0/Music. */
    fun rootPath(tree: Uri): String? = runCatching {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val vol = id.substringBefore(':'); val rel = id.substringAfter(':', "")
        val base = if (vol.equals("primary", true)) "/storage/emulated/0" else "/storage/$vol"
        if (rel.isEmpty()) base else "$base/$rel"
    }.getOrNull()

    /** True when [dir] is inside the folder the user picked. */
    fun canSave(ctx: Context, dir: File): Boolean {
        val tree = HuntSettings.tree(ctx) ?: return false
        val root = rootPath(tree) ?: return false
        return dir.path == root || dir.path.startsWith("$root/")
    }

    /** Adds [name] to [dir] with [bytes]. Returns the new file's path, or null if it wasn't added. Blocking. */
    fun save(ctx: Context, dir: File, name: String, mime: String, bytes: ByteArray): String? {
        val target = File(dir, name)
        if (target.exists()) return null                       // never overwrite
        val tree = HuntSettings.tree(ctx) ?: return null
        val root = rootPath(tree) ?: return null
        if (!(dir.path == root || dir.path.startsWith("$root/"))) return null
        return try {
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            val rel = dir.path.removePrefix(root).trim('/')
            val parentId = when {
                rel.isEmpty() -> treeId
                treeId.endsWith(":") -> treeId + rel
                else -> "$treeId/$rel"
            }
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId)
            // ask the folder itself too (a file the app can't see directly is still there): never make a "(1)" copy
            val child = DocumentsContract.buildDocumentUriUsingTree(tree, "$parentId/$name")
            val there: Boolean? = try {
                // a missing file comes back as no answer at all (the provider logs "Failed during query" and returns null)
                ctx.contentResolver.query(child, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count > 0 } ?: false
            } catch (e: java.io.FileNotFoundException) { false } catch (e: IllegalArgumentException) {
                // the provider first checks the file is inside the tree, and says so this way when it doesn't exist
                val m = e.message.orEmpty()
                if (e.cause is java.io.FileNotFoundException || m.contains("FileNotFound") || m.contains("Missing file") || m.contains("not found", true)) false
                else { Log.i("CM.Hunt", "checking ${target.path}: $m"); null }
            }
            if (there != false) { Log.i("CM.Hunt", "not adding ${target.path}: ${if (there == true) "already there" else "can't tell if it's there"}"); return null }
            val doc = DocumentsContract.createDocument(ctx.contentResolver, parent, mime, name) ?: return null
            ctx.contentResolver.openOutputStream(doc, "w")?.use { it.write(bytes) } ?: return null
            // the provider adds " (1)" rather than overwrite; if that happened, say where it really went
            val made = File(dir, DocumentsContract.getDocumentId(doc).substringAfterLast('/'))
            Log.i("CM.Hunt", "added ${made.path}")
            made.path
        } catch (e: Exception) {
            Log.w("CM.Hunt", "couldn't add $name to ${dir.path}", e)
            null
        }
    }
}
