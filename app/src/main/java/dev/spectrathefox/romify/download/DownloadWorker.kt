package dev.spectrathefox.romify.download

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.spectrathefox.romify.R
import dev.spectrathefox.romify.RomifyApp
import dev.spectrathefox.romify.data.api.ConnectionState
import dev.spectrathefox.romify.data.api.SessionManager
import dev.spectrathefox.romify.data.local.RomMatcher
import dev.spectrathefox.romify.data.local.SafTree
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val container = RomifyApp.container(context)
    private val serverId = inputData.getString(K_SERVER).orEmpty()
    private val romId = inputData.getInt(K_ROM, 0)
    private val name = inputData.getString(K_NAME).orEmpty()
    private val fsName = inputData.getString(K_FS_NAME).orEmpty()
    private val multi = inputData.getBoolean(K_MULTI, false)
    private val expectedSize = inputData.getLong(K_SIZE, 0)
    private val root = Uri.parse(inputData.getString(K_ROOT).orEmpty())
    private val folder = inputData.getString(K_FOLDER).orEmpty()
    private val notificationId = 10_000 + (romId % 100_000)

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground("Waiting…", 0, 0)

    override suspend fun doWork(): Result {
        runCatching { setForeground(foreground("Waiting…", 0, 0)) }
        container.downloads.limiter.acquire()
        val tree = container.local.tree
        var partUri: Uri? = null
        var extractDirUri: Uri? = null
        try {
            ensureSession()
            setProgress(workDataOf(P_TRANSFERRING to true, P_BYTES to 0L, P_TOTAL to expectedSize))

            val settings = container.settings.current.downloads
            val requestName = if (multi) "$fsName.zip" else fsName
            val url = container.session.url("api/roms/$romId/content/${encode(requestName)}")
                ?: throw IOException("Not connected")

            withContext(Dispatchers.IO) {
                container.session.apiClient.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
                    if (!res.isSuccessful) {
                        val body = runCatching { res.peekBody(2048).string() }.getOrDefault("")
                        Log.w(TAG, "Download of rom $romId failed: ${res.code} ${res.request.url} server=${res.header("Server")} body=$body")
                        throw IOException(serverError(res.code, body, res.header("Server")))
                    }
                    val body = res.body ?: throw IOException("Empty response")
                    val total = body.contentLength().takeIf { it > 0 } ?: expectedSize
                    val folderId = tree.ensureDir(root, folder)
                    val counting = CountingStream(body.byteStream())
                    val isZip = requestName.endsWith(".zip", true) ||
                        body.contentType()?.subtype?.contains("zip") == true
                    if (multi && isZip && settings.extractMultiFileZips) {
                        val dirId = tree.ensureChildDir(root, folderId, fsName)
                        extractDirUri = tree.documentUri(root, dirId)
                        extract(tree, dirId, counting, total)
                        extractDirUri = null
                    } else {
                        val finalName = if (multi && !fsName.endsWith(".zip", true)) "$fsName.zip" else fsName
                        tree.findChild(root, folderId, finalName)?.let { existing ->
                            if (!settings.overwriteExisting) return@use // already there
                            tree.delete(tree.documentUri(root, existing.documentId))
                        }
                        val part = tree.createFile(root, folderId, finalName + RomMatcher.PART_SUFFIX)
                        partUri = part
                        applicationContext.contentResolver.openOutputStream(part, "w")!!.use { out ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = counting.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                report(counting.count, total)
                            }
                        }
                        tree.rename(part, finalName) ?: throw IOException("Couldn't rename finished file")
                        partUri = null
                    }
                }
            }
            container.local.rescan(root, folder)
            return Result.success()
        } catch (e: CancellationException) {
            cleanup(tree, partUri, extractDirUri)
            throw e
        } catch (e: Exception) {
            Log.w("Romify", "download $romId failed", e)
            cleanup(tree, partUri, extractDirUri)
            return Result.failure(workDataOf(K_ERROR to SessionManager.friendlyMessage(e)))
        } finally {
            container.downloads.limiter.release()
        }
    }

    private suspend fun extract(tree: SafTree, dirId: String, counting: CountingStream, total: Long) {
        val resolver = applicationContext.contentResolver
        val dirCache = HashMap<String, String>().apply { put("", dirId) }
        fun dirFor(path: String): String {
            if (path.isEmpty()) return dirId
            dirCache[path]?.let { return it }
            val parent = dirFor(path.substringBeforeLast('/', ""))
            val id = tree.ensureChildDir(root, parent, path.substringAfterLast('/'))
            dirCache[path] = id
            return id
        }
        ZipInputStream(counting).use { zip ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                currentCoroutineContext().ensureActive()
                val path = entry.name.replace('\\', '/').trim('/')
                if (path.isEmpty() || path.split('/').any { it == ".." }) continue
                if (entry.isDirectory) {
                    dirFor(path)
                    continue
                }
                val parent = dirFor(path.substringBeforeLast('/', ""))
                val file = tree.createFile(root, parent, path.substringAfterLast('/'))
                resolver.openOutputStream(file, "w")!!.use { out ->
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        report(counting.count, total)
                    }
                }
            }
        }
    }

    private suspend fun ensureSession() {
        val session = container.session
        val state = session.state.value
        val settings = container.settings.current
        val profile = settings.servers.firstOrNull { it.id == serverId }
            ?: throw IOException("That server was removed")
        if (state is ConnectionState.Connected && settings.activeServer?.id == serverId) return
        if (settings.activeServer?.id != serverId) throw IOException("Switch back to ${profile.name} to download this")
        session.connect(profile).getOrThrow()
    }

    private var lastReport = 0L
    private suspend fun report(bytes: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (now - lastReport < 400) return
        lastReport = now
        setProgress(workDataOf(P_TRANSFERRING to true, P_BYTES to bytes, P_TOTAL to total))
        runCatching { setForeground(foreground(formatProgress(bytes, total), bytes, total)) }
    }

    private fun cleanup(tree: SafTree, part: Uri?, extractDir: Uri?) {
        part?.let { tree.delete(it) }
        extractDir?.let { tree.delete(it) }
    }

    private fun foreground(text: String, bytes: Long, total: Long): ForegroundInfo {
        val pct = if (total > 0) ((bytes * 100) / total).toInt() else 0
        val notification: Notification = NotificationCompat.Builder(applicationContext, RomifyApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(name)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, pct, total <= 0)
            .build()
        return ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private class CountingStream(private val inner: InputStream) : InputStream() {
        var count = 0L
            private set
        override fun read(): Int = inner.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len).also { if (it > 0) count += it }
        override fun close() = inner.close()
    }

    companion object {
        const val K_SERVER = "server"
        const val K_ROM = "rom"
        const val K_NAME = "name"
        const val K_FS_NAME = "fsName"
        const val K_MULTI = "multi"
        const val K_SIZE = "size"
        const val K_ROOT = "root"
        const val K_FOLDER = "folder"
        const val K_ERROR = "error"
        const val P_BYTES = "bytes"
        const val P_TOTAL = "total"
        const val P_TRANSFERRING = "transferring"

        private const val TAG = "Romify"

        /** A readable message for a failed download, using RomM's `detail` field when there is one. */
        fun serverError(code: Int, body: String, server: String? = null): String {
            val detail = Regex("\"detail\"\\s*:\\s*\"([^\"]{1,160})\"").find(body)?.groupValues?.get(1)
            // RomM accepted the request and handed the file to its nginx, which couldn't read it.
            val fromNginx = server?.startsWith("nginx", ignoreCase = true) == true && body.trimStart().startsWith("<")
            if (code == 403 && detail == null && fromNginx) {
                return "RomM can't read this file (403). Check the library folder's permissions on the server."
            }
            val base = when (code) {
                401 -> "Not signed in (401)"
                403 -> "Server refused the download (403)"
                404 -> "Not found on the server (404)"
                else -> "Server answered $code"
            }
            return if (detail != null) "$base: $detail" else base
        }

        private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        fun formatProgress(bytes: Long, total: Long): String =
            if (total > 0) "${formatSize(bytes)} of ${formatSize(total)}" else formatSize(bytes)

        fun formatSize(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val units = listOf("KB", "MB", "GB", "TB")
            var v = bytes / 1024.0
            var i = 0
            while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
            return if (v >= 100) "%.0f %s".format(v, units[i]) else "%.1f %s".format(v, units[i])
        }
    }
}

