package dev.spectrathefox.romify.data.repo

import android.util.Log
import dev.spectrathefox.romify.data.api.PlatformDto
import dev.spectrathefox.romify.data.api.RomDto
import dev.spectrathefox.romify.data.api.SessionManager
import dev.spectrathefox.romify.data.db.LibraryDao
import dev.spectrathefox.romify.data.db.PlatformEntity
import dev.spectrathefox.romify.data.db.RomEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SyncState {
    data object Idle : SyncState
    data class Running(val label: String, val done: Int, val total: Int) : SyncState
    data class Failed(val message: String) : SyncState
}

class LibraryRepository(
    private val dao: LibraryDao,
    private val session: SessionManager,
) {
    private val _sync = MutableStateFlow<SyncState>(SyncState.Idle)
    val sync: StateFlow<SyncState> = _sync.asStateFlow()
    private val mutex = Mutex()

    fun platforms(serverId: String): Flow<List<PlatformEntity>> = dao.observePlatforms(serverId)
    fun roms(serverId: String): Flow<List<RomEntity>> = dao.observeRoms(serverId)
    suspend fun rom(serverId: String, id: Int) = dao.rom(serverId, id)
    suspend fun romsFor(serverId: String, platformId: Int) = dao.romsFor(serverId, platformId)

    /** Fetches full ROM details (including the file list) straight from the server. */
    suspend fun romDetails(id: Int): RomDto? = runCatching { session.api.rom(id) }.getOrNull()

    /**
     * Refreshes platforms, then each platform's ROMs. [priorityPlatformId] is fetched first so the
     * screen the user is looking at fills in quickly.
     */
    suspend fun sync(serverId: String, priorityPlatformId: Int? = null) = withContext(Dispatchers.IO) {
        if (mutex.isLocked) return@withContext
        mutex.withLock {
            try {
                _sync.value = SyncState.Running("Platforms", 0, 0)
                val platforms = session.api.platforms()
                dao.replacePlatforms(serverId, platforms.map { it.toEntity(serverId) })
                val ordered = platforms.filter { it.romCount > 0 }
                    .sortedByDescending { it.id == priorityPlatformId }
                ordered.forEachIndexed { i, p ->
                    _sync.value = SyncState.Running(p.label, i, ordered.size)
                    dao.replaceRoms(serverId, p.id, fetchAllRoms(p).map { it.toEntity(serverId, p.id) })
                }
                platforms.filter { it.romCount == 0 }.forEach { dao.deleteRomsFor(serverId, it.id) }
                _sync.value = SyncState.Idle
            } catch (e: CancellationException) {
                _sync.value = SyncState.Idle
                throw e
            } catch (e: Exception) {
                Log.w("Romify", "sync failed", e)
                _sync.value = SyncState.Failed(SessionManager.friendlyMessage(e))
            }
        }
    }

    private suspend fun fetchAllRoms(platform: PlatformDto): List<RomDto> {
        val out = ArrayList<RomDto>(platform.romCount)
        var offset = 0
        while (true) {
            val page = session.api.roms(platformIds = platform.id, limit = PAGE, offset = offset)
            // Guard against servers that ignore the platform filter.
            out += page.items.filter { it.platformId == 0 || it.platformId == platform.id }
            offset += page.items.size
            if (page.items.isEmpty() || offset >= page.total || page.items.size < PAGE) break
        }
        return out
    }

    suspend fun forgetServer(serverId: String) = dao.deleteServer(serverId)

    companion object {
        private const val PAGE = 500
    }
}

private fun PlatformDto.toEntity(serverId: String) = PlatformEntity(
    serverId = serverId,
    id = id,
    slug = slug,
    fsSlug = fsSlug.ifBlank { slug },
    name = label,
    romCount = romCount,
    logoUrl = urlLogo,
)

private fun RomDto.toEntity(serverId: String, platformId: Int) = RomEntity(
    serverId = serverId,
    id = id,
    platformId = platformId,
    name = name?.takeIf { it.isNotBlank() } ?: fsNameNoExt.ifBlank { fsName },
    fsName = fsName,
    fsNameNoExt = fsNameNoExt.ifBlank { fsName.substringBeforeLast('.', fsName) },
    fsExtension = fsExtension,
    sizeBytes = fsSizeBytes,
    coverSmall = pathCoverSmall?.takeIf { it.isNotBlank() },
    coverLarge = pathCoverLarge?.takeIf { it.isNotBlank() },
    urlCover = urlCover?.takeIf { it.isNotBlank() },
    multi = isMulti,
    summary = summary,
    createdAt = createdAt,
)
