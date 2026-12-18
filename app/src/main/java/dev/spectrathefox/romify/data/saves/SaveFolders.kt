package dev.spectrathefox.romify.data.saves

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import dev.spectrathefox.romify.data.local.SafTree
import java.io.File
import java.io.IOException
import java.io.InputStream

/** One save file in a [SaveFolder]. [ref] identifies it inside the folder (a path or document id). */
data class SaveFileInfo(val name: String, val size: Long, val modified: Long, val ref: String)

/**
 * A folder that holds save files. Either a plain path (readable with All files access) or a
 * Storage Access Framework tree the user picked. [id] is stable and is what settings store.
 */
sealed interface SaveFolder {
    val id: String
    val label: String
    fun exists(): Boolean
    fun list(): List<SaveFileInfo>
    fun open(file: SaveFileInfo): InputStream
    /** Creates or replaces [name] with [data]. */
    fun write(name: String, data: ByteArray)
}

class PathSaveFolder(val dir: File) : SaveFolder {
    override val id = "file:${dir.absolutePath}"
    override val label = describePath(dir.absolutePath)
    override fun exists() = dir.isDirectory && dir.canRead()

    override fun list(): List<SaveFileInfo> =
        dir.listFiles()?.filter { it.isFile }?.map { SaveFileInfo(it.name, it.length(), it.lastModified(), it.absolutePath) }
            .orEmpty()

    override fun open(file: SaveFileInfo): InputStream = File(file.ref).inputStream()

    override fun write(name: String, data: ByteArray) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Couldn't create ${dir.absolutePath}")
        val target = File(dir, name)
        val tmp = File(dir, "$name.romify-tmp")
        tmp.writeBytes(data)
        if (target.exists() && !target.delete()) {
            tmp.delete()
            throw IOException("Couldn't replace ${target.name}")
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw IOException("Couldn't write ${target.name}")
        }
    }

    companion object {
        /** "/storage/emulated/0/RetroArch/saves" -> "Internal storage/RetroArch/saves". */
        fun describePath(path: String): String {
            val internal = "/storage/emulated/0"
            if (path == internal) return "Internal storage"
            if (path.startsWith("$internal/")) return "Internal storage/" + path.removePrefix("$internal/")
            val m = Regex("^/storage/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})(/.*)?$").find(path)
            if (m != null) return "SD card" + (m.groupValues[2].takeIf { it.isNotEmpty() } ?: "")
            return path
        }
    }
}

class TreeSaveFolder(
    private val resolver: ContentResolver,
    val tree: Uri,
    val documentId: String,
    labelOverride: String? = null,
) : SaveFolder {
    override val id = "saf:$tree#$documentId"
    override val label = labelOverride ?: describeDocument(documentId)

    override fun exists(): Boolean = runCatching {
        resolver.query(docUri(documentId), arrayOf(Document.COLUMN_MIME_TYPE), null, null, null)?.use {
            it.moveToFirst() && it.getString(0) == Document.MIME_TYPE_DIR
        } ?: false
    }.getOrDefault(false)

    override fun list(): List<SaveFileInfo> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val out = ArrayList<SaveFileInfo>()
        resolver.query(
            uri,
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(2) == Document.MIME_TYPE_DIR) continue
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                out += SaveFileInfo(name, c.getLong(3), c.getLong(4), id)
            }
        }
        return out
    }

    override fun open(file: SaveFileInfo): InputStream =
        resolver.openInputStream(docUri(file.ref)) ?: throw IOException("Couldn't open ${file.name}")

    override fun write(name: String, data: ByteArray) {
        val existing = list().firstOrNull { it.name == name }
        val uri = existing?.let { docUri(it.ref) }
            ?: DocumentsContract.createDocument(resolver, docUri(documentId), "application/octet-stream", name)
            ?: throw IOException("Couldn't create $name")
        // "wt" truncates, so a shorter save doesn't keep the old file's tail.
        resolver.openOutputStream(uri, "wt")?.use { it.write(data) } ?: throw IOException("Couldn't write $name")
    }

    private fun docUri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    companion object {
        /** "primary:RetroArch/saves" -> "Internal storage/RetroArch/saves". */
        fun describeDocument(documentId: String): String {
            val volume = documentId.substringBefore(':')
            val path = documentId.substringAfter(':', "")
            val volumeName = if (volume.equals("primary", true)) "Internal storage" else "SD card"
            return if (path.isEmpty()) volumeName else "$volumeName/$path"
        }

        fun forTree(resolver: ContentResolver, tree: Uri): TreeSaveFolder =
            TreeSaveFolder(resolver, tree, DocumentsContract.getTreeDocumentId(tree), SafTree.describe(tree))
    }
}

object SaveFolderIds {
    /** Rebuilds a folder from its [SaveFolder.id]; null if the id is malformed. */
    fun parse(resolver: ContentResolver, id: String): SaveFolder? = when {
        id.startsWith("file:") -> PathSaveFolder(File(id.removePrefix("file:")))
        id.startsWith("saf:") -> {
            val rest = id.removePrefix("saf:")
            val tree = Uri.parse(rest.substringBefore('#'))
            val doc = rest.substringAfter('#', "").ifEmpty { null }
            runCatching { if (doc == null) TreeSaveFolder.forTree(resolver, tree) else TreeSaveFolder(resolver, tree, doc) }.getOrNull()
        }
        else -> null
    }
}
