package dev.spectrathefox.romify.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class DownloadPhase { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class DownloadInfo(
    val serverId: String,
    val romId: Int,
    val name: String,
    val phase: DownloadPhase,
    val bytes: Long = 0,
    val total: Long = 0,
    val error: String? = null,
) {
    val progress: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
    val active get() = phase == DownloadPhase.QUEUED || phase == DownloadPhase.RUNNING
}

data class DownloadRequest(
    val serverId: String,
    val romId: Int,
    val name: String,
    val fsName: String,
    val multi: Boolean,
    val sizeBytes: Long,
    val rootUri: String,
    val folder: String,
)

/** Limits how many downloads transfer at once; the limit can change while running. */
class AdjustableLimiter(initial: Int) {
    @Volatile var max: Int = initial.coerceAtLeast(1)
    private var active = 0
    private val mutex = Mutex()

    suspend fun acquire() {
        while (true) {
            val got = mutex.withLock { if (active < max) { active++; true } else false }
            if (got) return
            delay(300)
        }
    }

    suspend fun release() = mutex.withLock { active = (active - 1).coerceAtLeast(0) }
}

class DownloadManager(context: Context, scope: CoroutineScope) {
    private val wm = WorkManager.getInstance(context)
    val limiter = AdjustableLimiter(2)

    /** All known downloads keyed by [key]. */
    val downloads: StateFlow<Map<String, DownloadInfo>> = wm.getWorkInfosByTagFlow(TAG)
        .map { infos -> infos.mapNotNull { it.toInfo() }.associateBy { key(it.serverId, it.romId) } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun enqueue(req: DownloadRequest) {
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.K_SERVER to req.serverId,
                    DownloadWorker.K_ROM to req.romId,
                    DownloadWorker.K_NAME to req.name,
                    DownloadWorker.K_FS_NAME to req.fsName,
                    DownloadWorker.K_MULTI to req.multi,
                    DownloadWorker.K_SIZE to req.sizeBytes,
                    DownloadWorker.K_ROOT to req.rootUri,
                    DownloadWorker.K_FOLDER to req.folder,
                )
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .addTag("$T_SERVER${req.serverId}")
            .addTag("$T_ROM${req.romId}")
            .addTag("$T_NAME${req.name}")
            .build()
        wm.enqueueUniqueWork(uniqueName(req.serverId, req.romId), ExistingWorkPolicy.KEEP, work)
    }

    fun retry(req: DownloadRequest) {
        wm.pruneWork()
        enqueue(req)
    }

    fun cancel(serverId: String, romId: Int) {
        wm.cancelUniqueWork(uniqueName(serverId, romId))
    }

    fun cancelAll() {
        wm.cancelAllWorkByTag(TAG)
    }

    fun clearFinished() {
        wm.pruneWork()
    }

    private fun WorkInfo.toInfo(): DownloadInfo? {
        val server = tags.firstOrNull { it.startsWith(T_SERVER) }?.removePrefix(T_SERVER) ?: return null
        val rom = tags.firstOrNull { it.startsWith(T_ROM) }?.removePrefix(T_ROM)?.toIntOrNull() ?: return null
        val name = tags.firstOrNull { it.startsWith(T_NAME) }?.removePrefix(T_NAME) ?: "ROM $rom"
        val transferring = progress.getBoolean(DownloadWorker.P_TRANSFERRING, false)
        val phase = when (state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadPhase.QUEUED
            WorkInfo.State.RUNNING -> if (transferring) DownloadPhase.RUNNING else DownloadPhase.QUEUED
            WorkInfo.State.SUCCEEDED -> DownloadPhase.DONE
            WorkInfo.State.FAILED -> DownloadPhase.FAILED
            WorkInfo.State.CANCELLED -> DownloadPhase.CANCELLED
        }
        return DownloadInfo(
            serverId = server,
            romId = rom,
            name = name,
            phase = phase,
            bytes = progress.getLong(DownloadWorker.P_BYTES, 0),
            total = progress.getLong(DownloadWorker.P_TOTAL, 0),
            error = outputData.getString(DownloadWorker.K_ERROR),
        )
    }

    companion object {
        const val TAG = "romify-download"
        private const val T_SERVER = "srv:"
        private const val T_ROM = "rom:"
        private const val T_NAME = "name:"
        fun key(serverId: String, romId: Int) = "$serverId:$romId"
        private fun uniqueName(serverId: String, romId: Int) = "dl-$serverId-$romId"
    }
}
