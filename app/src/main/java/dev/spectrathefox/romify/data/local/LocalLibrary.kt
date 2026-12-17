package dev.spectrathefox.romify.data.local

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Indexes of the platform folders under the chosen ROM root, keyed by lower-cased folder path. */
class LocalLibrary(context: Context, private val scope: CoroutineScope) {
    private val resolver = context.contentResolver
    val tree = SafTree(resolver)

    private val _index = MutableStateFlow<Map<String, LocalFolderIndex>>(emptyMap())
    val index: StateFlow<Map<String, LocalFolderIndex>> = _index.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _rootError = MutableStateFlow<String?>(null)
    val rootError: StateFlow<String?> = _rootError.asStateFlow()

    private val mutex = Mutex()

    fun hasPermission(root: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == root && it.isReadPermission && it.isWritePermission }

    fun scanAllAsync(root: Uri?, folders: Collection<String>) {
        scope.launch { scanAll(root, folders) }
    }

    suspend fun scanAll(root: Uri?, folders: Collection<String>) = withContext(Dispatchers.IO) {
        if (root == null) {
            _index.value = emptyMap()
            return@withContext
        }
        mutex.withLock {
            _scanning.value = true
            try {
                if (!hasPermission(root)) {
                    _rootError.value = "Romify lost access to the ROM folder. Pick it again in Settings."
                    _index.value = emptyMap()
                    return@withLock
                }
                _rootError.value = null
                val result = HashMap<String, LocalFolderIndex>()
                for (folder in folders.distinct()) {
                    result[key(folder)] = scanFolder(root, folder)
                }
                _index.value = result
            } catch (e: Exception) {
                Log.w("Romify", "scan failed", e)
                _rootError.value = "Couldn't read the ROM folder: ${e.message}"
            } finally {
                _scanning.value = false
            }
        }
    }

    suspend fun rescan(root: Uri?, folder: String) = withContext(Dispatchers.IO) {
        if (root == null) return@withContext
        val idx = runCatching { scanFolder(root, folder) }.getOrNull() ?: return@withContext
        _index.update { it + (key(folder) to idx) }
    }

    private fun scanFolder(root: Uri, folder: String): LocalFolderIndex {
        val dirId = tree.findDir(root, folder) ?: return LocalFolderIndex.Missing
        val children = tree.children(root, dirId)
        return LocalFolderIndex.of(
            folderDocumentId = dirId,
            fileNames = children.filter { !it.isDir }.map { it.name },
            dirNames = children.filter { it.isDir }.map { it.name },
        )
    }

    fun indexFor(folder: String): LocalFolderIndex? = _index.value[key(folder)]

    companion object {
        fun key(folder: String) = folder.trim().trim('/').lowercase()
    }
}
