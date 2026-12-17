package dev.spectrathefox.romify.data.local

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/**
 * Thin, fast helpers over a Storage Access Framework tree. Uses DocumentsContract queries directly,
 * which is far quicker than DocumentFile for large ROM folders.
 */
class SafTree(private val resolver: ContentResolver) {
    data class Child(val documentId: String, val name: String, val isDir: Boolean)

    fun rootId(tree: Uri): String = DocumentsContract.getTreeDocumentId(tree)

    fun documentUri(tree: Uri, documentId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)

    fun children(tree: Uri, parentId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val out = ArrayList<Child>()
        resolver.query(
            uri,
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                out += Child(id, name, c.getString(2) == Document.MIME_TYPE_DIR)
            }
        }
        return out
    }

    fun findChild(tree: Uri, parentId: String, name: String): Child? =
        children(tree, parentId).let { list ->
            list.firstOrNull { it.name == name } ?: list.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }

    /** Finds a folder by a relative path like "snes" or "Nintendo/SNES"; null if any part is missing. */
    fun findDir(tree: Uri, path: String): String? {
        var current = rootId(tree)
        for (segment in segments(path)) {
            val child = findChild(tree, current, segment)?.takeIf { it.isDir } ?: return null
            current = child.documentId
        }
        return current
    }

    /** Like [findDir] but creates missing folders. */
    fun ensureDir(tree: Uri, path: String): String {
        var current = rootId(tree)
        for (segment in segments(path)) current = ensureChildDir(tree, current, segment)
        return current
    }

    fun ensureChildDir(tree: Uri, parentId: String, name: String): String {
        findChild(tree, parentId, name)?.takeIf { it.isDir }?.let { return it.documentId }
        val created = DocumentsContract.createDocument(resolver, documentUri(tree, parentId), Document.MIME_TYPE_DIR, name)
            ?: error("Couldn't create folder \"$name\"")
        return DocumentsContract.getDocumentId(created)
    }

    fun createFile(tree: Uri, parentId: String, name: String): Uri =
        DocumentsContract.createDocument(resolver, documentUri(tree, parentId), "application/octet-stream", name)
            ?: error("Couldn't create \"$name\"")

    fun rename(uri: Uri, newName: String): Uri? = DocumentsContract.renameDocument(resolver, uri, newName)

    fun delete(uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
    }

    private fun segments(path: String) = path.split('/').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        /** Human-readable form of a tree URI, e.g. "Internal storage/Roms" or "SD card/Roms". */
        fun describe(tree: Uri?): String {
            if (tree == null) return "Not set"
            val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
            val volume = id.substringBefore(':')
            val path = id.substringAfter(':', "")
            val volumeName = if (volume.equals("primary", true)) "Internal storage" else "SD card"
            return if (path.isEmpty()) volumeName else "$volumeName/$path"
        }
    }
}
