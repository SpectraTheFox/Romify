package dev.spectrathefox.romify.data.saves

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import dev.spectrathefox.romify.data.api.RommJson
import dev.spectrathefox.romify.data.api.SaveDto
import dev.spectrathefox.romify.data.api.SessionManager
import dev.spectrathefox.romify.data.local.LocalLibrary
import dev.spectrathefox.romify.data.local.SafTree
import dev.spectrathefox.romify.data.repo.LibraryRepository
import dev.spectrathefox.romify.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale

/** What the sync code needs to know about a platform. */
data class SavePlatform(val id: Int, val name: String, val fsSlug: String, val romFolder: String)

data class FoundFolder(val folder: SaveFolder, val saves: Int, val source: Source) {
    enum class Source { ROM_FOLDER, RETROARCH, KNOWN, CUSTOM }
}

data class LocalSave(val folder: SaveFolder, val file: SaveFileInfo, val md5: String)

data class SaveEntry(
    val romId: Int,
    val romName: String,
    val fileName: String,
    val local: LocalSave?,
    val remote: SaveDto?,
    val state: SaveMatching.State,
) {
    /** Unique per local copy, so the same save in two folders shows up twice. */
    val key: String get() = "$romId|${fileName.lowercase()}|${local?.folder?.id ?: "server"}"
}

data class PlatformSaves(
    val platform: SavePlatform,
    val folders: List<FoundFolder>,
    val entries: List<SaveEntry>,
    /** Where a save that only exists on the server is written; null if there's nowhere to put it. */
    val downloadTarget: SaveFolder?,
)

class SaveSyncException(message: String) : IOException(message)

/**
 * Finds save files on the device for each platform, compares them with the saves stored in RomM,
 * and moves them either way. Romify remembers the hash of every save it synced, so it can tell
 * which side changed since.
 */
class SaveSyncManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val session: SessionManager,
    private val library: LibraryRepository,
    private val local: LocalLibrary,
) {
    private val resolver = context.contentResolver
    private val records = SyncRecords(File(context.filesDir, "save-sync.json"))
    private val hashCache = HashMap<String, Pair<Long, String>>()

    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    // ---------------------------------------------------------------- finding folders

    /** Every folder that holds (or should hold) this platform's saves. */
    suspend fun findFolders(platform: SavePlatform): List<FoundFolder> = withContext(Dispatchers.IO) {
        val index = SaveMatching.index(romKeys(platform))
        findFolders(platform, index)
    }

    private suspend fun romKeys(platform: SavePlatform): List<SaveMatching.RomKey> {
        val server = settings.current.activeServer ?: return emptyList()
        return library.romsFor(server.id, platform.id).map { SaveMatching.RomKey(it.id, it.fsName, it.fsNameNoExt) }
    }

    private fun findFolders(platform: SavePlatform, index: Map<String, Int>): List<FoundFolder> {
        val out = LinkedHashMap<String, FoundFolder>()
        fun count(folder: SaveFolder) = runCatching {
            folder.list().count { SaveMatching.isSave(it.name) && SaveMatching.romFor(it.name, index) != null }
        }.getOrDefault(0)
        fun add(folder: SaveFolder, source: FoundFolder.Source, force: Boolean) {
            if (folder.id in out || !folder.exists()) return
            val n = count(folder)
            if (n > 0 || force) out[folder.id] = FoundFolder(folder, n, source)
        }

        // Next to the ROMs: what many standalone emulators (and RetroArch, if set so) do.
        val root = settings.current.romRootUri?.let(Uri::parse)
        if (root != null) {
            runCatching { local.tree.findDir(root, platform.romFolder) }.getOrNull()?.let { doc ->
                add(TreeSaveFolder(resolver, root, doc, "ROM folder · ${SafTree.describe(root)}/${platform.romFolder}"), FoundFolder.Source.ROM_FOLDER, force = true)
            }
        }

        if (hasAllFilesAccess()) {
            for (base in retroArchSaveRoots()) {
                add(PathSaveFolder(base), FoundFolder.Source.RETROARCH, force = false)
                base.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name.lowercase() }?.forEach { core ->
                    add(PathSaveFolder(core), FoundFolder.Source.RETROARCH, force = SaveMatching.coreMatches(core.name, platform.fsSlug))
                }
            }
            knownFolders(platform.fsSlug).forEach { add(PathSaveFolder(it), FoundFolder.Source.KNOWN, force = false) }
        }

        settings.current.saves.customFolders[platform.fsSlug].orEmpty().forEach { id ->
            SaveFolderIds.parse(resolver, id)?.let { folder ->
                out.remove(folder.id)
                out[folder.id] = FoundFolder(folder, if (folder.exists()) count(folder) else 0, FoundFolder.Source.CUSTOM)
            }
        }
        return out.values.toList()
    }

    /** RetroArch's save folders on every storage volume, plus the one its config names. */
    private fun retroArchSaveRoots(): List<File> {
        val volumes = storageVolumes()
        val candidates = volumes.map { File(it, "RetroArch/saves") }.toMutableList()
        volumes.map { File(it, "RetroArch/retroarch.cfg") }.filter { it.canRead() }.forEach { cfg ->
            runCatching {
                cfg.useLines { lines ->
                    lines.firstOrNull { it.trimStart().startsWith("savefile_directory") }
                        ?.substringAfter('=')?.trim()?.trim('"')
                        ?.takeIf { it.startsWith("/") }
                        ?.let { candidates.add(0, File(it)) }
                }
            }
        }
        return candidates.filter { it.isDirectory }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.path) }
    }

    /** Shared-storage save folders of standalone emulators that keep them outside Android/data. */
    private fun knownFolders(fsSlug: String): List<File> {
        val volumes = storageVolumes()
        return when (fsSlug.lowercase()) {
            "nds" -> volumes.map { File(it, "DraStic/backup") }
            else -> emptyList()
        }.filter { it.isDirectory }
    }

    private fun storageVolumes(): List<File> {
        val internal = Environment.getExternalStorageDirectory()
        val others = File("/storage").listFiles()
            ?.filter { it.isDirectory && it.name != "emulated" && it.name != "self" && it.canRead() }
            .orEmpty()
        return listOf(internal) + others
    }

    // ---------------------------------------------------------------- comparing

    suspend fun scan(platform: SavePlatform): PlatformSaves = withContext(Dispatchers.IO) {
        val server = settings.current.activeServer ?: throw SaveSyncException("Not connected to a RomM server")
        val roms = library.romsFor(server.id, platform.id)
        val names = roms.associate { it.id to it.name }
        val index = SaveMatching.index(roms.map { SaveMatching.RomKey(it.id, it.fsName, it.fsNameNoExt) })
        val folders = findFolders(platform, index)

        val locals = folders.flatMap { found ->
            runCatching { found.folder.list() }.getOrDefault(emptyList())
                .filter { SaveMatching.isSave(it.name) }
                .mapNotNull { file ->
                    val romId = SaveMatching.romFor(file.name, index) ?: return@mapNotNull null
                    val md5 = runCatching { hash(found.folder, file) }.getOrNull() ?: return@mapNotNull null
                    romId to LocalSave(found.folder, file, md5)
                }
        }

        // Several uploads of one file keep history on the server; the newest is the one to compare.
        val remote = fetchRemote(platform.id)
            .groupBy { it.romId to it.fileName.lowercase() }
            .mapValues { (_, list) -> list.maxBy { modified(it) } }

        val entries = ArrayList<SaveEntry>()
        val pairedRemote = HashSet<Pair<Int, String>>()
        for ((romId, save) in locals) {
            val key = romId to save.file.name.lowercase()
            val r = remote[key]
            if (r != null) pairedRemote += key
            val state = SaveMatching.state(save.md5, r?.contentHash, records.get(server.id, romId, save.file.name), save.file.modified, r?.let(::modified) ?: 0L)
            entries += SaveEntry(romId, names[romId] ?: save.file.name, save.file.name, save, r, state)
        }
        for ((key, r) in remote) {
            if (key in pairedRemote) continue
            entries += SaveEntry(key.first, names[key.first] ?: r.fileName, r.fileName, null, r, SaveMatching.State.SERVER_ONLY)
        }
        // Remember saves that are already identical on both sides, so later changes are attributed correctly.
        entries.filter { it.state == SaveMatching.State.SYNCED }.forEach { records.put(server.id, it.romId, it.fileName, it.local!!.md5) }

        PlatformSaves(
            platform = platform,
            folders = folders,
            entries = entries.sortedWith(compareBy({ it.romName.lowercase() }, { it.fileName.lowercase() })),
            downloadTarget = downloadTarget(platform, folders),
        )
    }

    private fun downloadTarget(platform: SavePlatform, folders: List<FoundFolder>): SaveFolder? {
        settings.current.saves.downloadTarget[platform.fsSlug]?.let { id ->
            folders.firstOrNull { it.folder.id == id }?.let { return it.folder }
        }
        // Wherever this platform's saves already live; the ROM folder breaks ties.
        return folders.sortedWith(
            compareByDescending<FoundFolder> { it.saves }
                .thenBy { if (it.source == FoundFolder.Source.ROM_FOLDER) 0 else 1 }
        ).firstOrNull()?.folder
    }

    private fun fetchRemote(platformId: Int): List<SaveDto> {
        val url = apiUrl("api/saves") { addQueryParameter("platform_id", platformId.toString()) }
        return call({ Request.Builder().url(url).get().build() }, "read").use { res ->
            RommJson.decodeFromString(ListSerializer(SaveDto.serializer()), res.body?.string().orEmpty())
        }
    }

    // ---------------------------------------------------------------- moving saves

    suspend fun upload(entry: SaveEntry): SaveEntry = withContext(Dispatchers.IO) {
        val server = settings.current.activeServer ?: throw SaveSyncException("Not connected to a RomM server")
        val local = entry.local ?: throw SaveSyncException("There's no save on this device to upload")
        val bytes = local.folder.open(local.file).use { it.readBytes() }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("saveFile", local.file.name, bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val existing = entry.remote?.takeIf { it.fileName == local.file.name }
        val request = {
            if (existing != null) {
                Request.Builder().url(apiUrl("api/saves/${existing.id}") {}).put(body).build()
            } else {
                Request.Builder().url(apiUrl("api/saves") { addQueryParameter("rom_id", entry.romId.toString()) }).post(body).build()
            }
        }
        val saved = call(request, "upload").use { res ->
            RommJson.decodeFromString(SaveDto.serializer(), res.body?.string().orEmpty())
        }
        val md5 = md5(bytes)
        records.put(server.id, entry.romId, local.file.name, md5)
        entry.copy(remote = saved.copy(contentHash = saved.contentHash ?: md5), state = SaveMatching.State.SYNCED)
    }

    suspend fun download(entry: SaveEntry, fallbackTarget: SaveFolder?, fsSlug: String): SaveEntry = withContext(Dispatchers.IO) {
        val server = settings.current.activeServer ?: throw SaveSyncException("Not connected to a RomM server")
        val remote = entry.remote ?: throw SaveSyncException("This save isn't on the server")
        val bytes = call({ Request.Builder().url(apiUrl("api/saves/${remote.id}/content") {}).get().build() }, "download").use { res ->
            res.body?.bytes() ?: throw SaveSyncException("The server sent an empty save")
        }
        val folder = entry.local?.folder ?: fallbackTarget
            ?: throw SaveSyncException("No save folder for this platform. Add one in Settings › Save sync.")
        val name = entry.local?.file?.name ?: remote.fileName
        entry.local?.let { if (settings.current.saves.backupBeforeDownload) backup(fsSlug, it) }
        folder.write(name, bytes)
        val md5 = md5(bytes)
        records.put(server.id, entry.romId, name, md5)
        val written = folder.list().firstOrNull { it.name == name } ?: SaveFileInfo(name, bytes.size.toLong(), System.currentTimeMillis(), "")
        hashCache[folder.id + "/" + name] = written.modified to md5
        entry.copy(local = LocalSave(folder, written, md5), state = SaveMatching.State.SYNCED)
    }

    /** Keeps the local copy a download is about to replace, in Romify's own folder. */
    private fun backup(fsSlug: String, save: LocalSave) {
        runCatching {
            val dir = File(context.getExternalFilesDir("save-backups"), fsSlug).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            save.folder.open(save.file).use { input -> File(dir, "${save.file.name}.$stamp").outputStream().use { input.copyTo(it) } }
        }.onFailure { Log.w(TAG, "Couldn't back up ${save.file.name}", it) }
    }

    // ---------------------------------------------------------------- helpers

    private fun apiUrl(path: String, query: HttpUrl.Builder.() -> Unit): HttpUrl =
        (session.url(path) ?: throw SaveSyncException("Not connected to a RomM server")).newBuilder().apply(query).build()

    /** Runs a request; on 403 signs in again once (older logins lack the saves permission) and retries. */
    private fun call(build: () -> Request, what: String): Response {
        var res = session.apiClient.newCall(build()).execute()
        if (res.code == 403) {
            res.close()
            if (session.reloginBlocking()) res = session.apiClient.newCall(build()).execute()
            else throw SaveSyncException("Sign in again (Settings › RomM servers) to allow save sync.")
        }
        if (!res.isSuccessful) {
            val code = res.code
            res.close()
            throw SaveSyncException(
                when (code) {
                    403 -> "Your RomM account isn't allowed to $what saves."
                    404 -> "The server couldn't find that save (404)."
                    else -> "Couldn't $what saves: server answered $code."
                }
            )
        }
        return res
    }

    private fun hash(folder: SaveFolder, file: SaveFileInfo): String {
        val key = folder.id + "/" + file.name
        hashCache[key]?.let { (modified, md5) -> if (modified == file.modified) return md5 }
        val md5 = folder.open(file).use { input ->
            val digest = MessageDigest.getInstance("MD5")
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
            digest.digest().toHex()
        }
        hashCache[key] = file.modified to md5
        return md5
    }

    private fun md5(bytes: ByteArray) = MessageDigest.getInstance("MD5").digest(bytes).toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private fun modified(save: SaveDto): Long {
        val text = save.updatedAt ?: save.createdAt ?: return 0L
        return try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            runCatching { Instant.parse(text + "Z").toEpochMilli() }.getOrDefault(0L)
        }
    }

    companion object {
        private const val TAG = "Romify"
    }
}

/** The hash each save had when Romify last synced it, per server, game and file name. */
private class SyncRecords(private val file: File) {
    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val map: MutableMap<String, String> by lazy {
        runCatching { RommJson.decodeFromString(serializer, file.readText()).toMutableMap() }.getOrDefault(HashMap())
    }

    private fun key(serverId: String, romId: Int, fileName: String) = "$serverId|$romId|${fileName.lowercase()}"

    @Synchronized fun get(serverId: String, romId: Int, fileName: String): String? = map[key(serverId, romId, fileName)]

    @Synchronized fun put(serverId: String, romId: Int, fileName: String, md5: String) {
        if (map.put(key(serverId, romId, fileName), md5) == md5) return
        runCatching { file.writeText(RommJson.encodeToString(serializer, map)) }
    }
}
