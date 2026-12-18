package dev.spectrathefox.romify.ui.state

import android.provider.Settings
import dev.spectrathefox.romify.data.saves.FoundFolder
import dev.spectrathefox.romify.data.saves.SaveEntry
import dev.spectrathefox.romify.data.saves.SaveMatching
import dev.spectrathefox.romify.data.saves.SavePlatform
import dev.spectrathefox.romify.data.saves.TreeSaveFolder
import android.content.Intent
import android.net.Uri
import dev.spectrathefox.romify.AppContainer
import dev.spectrathefox.romify.data.api.ConnectionState
import dev.spectrathefox.romify.data.api.ServerUrls
import dev.spectrathefox.romify.data.db.PlatformEntity
import dev.spectrathefox.romify.data.db.RomEntity
import dev.spectrathefox.romify.data.local.FolderMapping
import dev.spectrathefox.romify.data.local.LocalFolderIndex
import dev.spectrathefox.romify.data.local.LocalLibrary
import dev.spectrathefox.romify.data.local.RomMatcher
import dev.spectrathefox.romify.data.settings.AppSettings
import dev.spectrathefox.romify.data.settings.ConnectionPreference
import dev.spectrathefox.romify.data.settings.DisplayMode
import dev.spectrathefox.romify.data.settings.LibraryFilter
import dev.spectrathefox.romify.data.settings.ServerProfile
import dev.spectrathefox.romify.data.settings.SortOrder
import dev.spectrathefox.romify.data.settings.ViewMode
import dev.spectrathefox.romify.download.DownloadInfo
import dev.spectrathefox.romify.download.DownloadPhase
import dev.spectrathefox.romify.download.DownloadRequest
import dev.spectrathefox.romify.input.GamepadAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * The app's brain, shared by the top and bottom screen. Holds navigation/focus state, derives the
 * platform and game lists, and turns gamepad actions and taps into changes.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
private const val IDLE_AFTER_MS = 30_000L

class AppController(private val c: AppContainer) {
    private val scope = c.scope

    val settings: StateFlow<AppSettings> = c.settings.settings
    val connection: StateFlow<ConnectionState> = c.session.state
    val sync = c.library.sync
    val scanning = c.local.scanning
    val rootError = c.local.rootError
    val layout = c.screens.layout
    val capturing = c.input.capturing

    private val _nav = MutableStateFlow(NavState())
    val nav: StateFlow<NavState> = _nav.asStateFlow()

    private val _toasts = MutableSharedFlow<Toast>(extraBufferCapacity = 8)
    val toasts: SharedFlow<Toast> = _toasts.asSharedFlow()

    private val _exit = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val exitRequests: SharedFlow<Unit> = _exit.asSharedFlow()

    private val pageInputs = PageTarget.entries.associateWith { MutableSharedFlow<GamepadAction>(extraBufferCapacity = 32) }
    fun pageInput(target: PageTarget): SharedFlow<GamepadAction> = pageInputs.getValue(target)

    /** Columns currently shown, reported by the UI, so the d-pad moves through grids naturally. */
    @Volatile var platformColumns = 1
    @Volatile var gameColumns = 1

    private val _idle = MutableStateFlow(false)
    /** True after [IDLE_AFTER_MS] without a button press or touch. */
    val idle: StateFlow<Boolean> = _idle.asStateFlow()
    private var idleJob: Job? = null

    /** Called on every button press and touch, from either screen. */
    fun noteActivity() {
        _idle.value = false
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(IDLE_AFTER_MS)
            _idle.value = true
        }
    }

    /** The last focused row of each settings page, so going back lands where you left off. */
    val rowFocusMemory = HashMap<String, String>()
    @Volatile var gamePageSize = 8

    private val serverId: StateFlow<String?> = settings.map { it.activeServer?.id }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, settings.value.activeServer?.id)

    private val baseUrl = connection.map { (it as? ConnectionState.Connected)?.baseUrl }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val platformRows: StateFlow<List<PlatformEntity>> = serverId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.library.platforms(id) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val romsByPlatform: StateFlow<Map<Int, List<RomEntity>>> = serverId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.library.roms(id) }
        .map { roms -> roms.groupBy { it.platformId } }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    private val downloadsForServer: StateFlow<Map<Int, DownloadInfo>> = combine(c.downloads.downloads, serverId) { all, id ->
        all.values.filter { it.serverId == id }.associateBy { it.romId }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val downloadList: StateFlow<List<DownloadInfo>> = downloadsForServer
        .map { m -> m.values.sortedWith(compareBy<DownloadInfo> { it.phase.ordinal }.thenBy { it.name.lowercase() }) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val platforms: StateFlow<List<PlatformUi>> = combine(
        platformRows, romsByPlatform, c.local.index, settings.map { it.folderOverrides }.distinctUntilChanged(), baseUrl,
    ) { rows, roms, index, overrides, base ->
        rows.filter { it.romCount > 0 || (roms[it.id]?.isNotEmpty() == true) }.map { p ->
            val folder = FolderMapping.folderFor(p.fsSlug, overrides)
            val idx = index[LocalLibrary.key(folder)]
            val list = roms[p.id].orEmpty()
            PlatformUi(
                id = p.id,
                name = p.name,
                slug = p.slug,
                fsSlug = p.fsSlug,
                folder = folder,
                total = if (list.isNotEmpty()) list.size else p.romCount,
                onDevice = list.count { RomMatcher.isOnDevice(it.fsName, it.fsNameNoExt, idx) },
                folderExists = idx?.folderDocumentId != null,
                iconUrls = iconUrls(base, p),
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, emptyList())

    val selectedPlatform: StateFlow<PlatformUi?> = combine(platforms, _nav) { list, nav ->
        list.getOrNull(nav.platformIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, null)

    private val gameInputs = combine(
        selectedPlatform, romsByPlatform, c.local.index, downloadsForServer, baseUrl,
    ) { platform, roms, index, downloads, base -> GameInputs(platform, roms, index, downloads, base) }

    val games: StateFlow<List<GameUi>> = combine(
        gameInputs,
        settings.map { it.library }.distinctUntilChanged(),
        _nav.map { it.search to it.selection }.distinctUntilChanged(),
    ) { inp, lib, (search, selection) ->
        val platform = inp.platform ?: return@combine emptyList()
        val idx = inp.index[LocalLibrary.key(platform.folder)]
        var list = inp.roms[platform.id].orEmpty().map { rom -> rom.toUi(idx, inp.downloads[rom.id], inp.base, rom.id in selection) }
        list = when (lib.filter) {
            LibraryFilter.ALL -> list
            LibraryFilter.MISSING -> list.filter { it.status != GameStatus.ON_DEVICE }
            LibraryFilter.ON_DEVICE -> list.filter { it.status == GameStatus.ON_DEVICE }
        }
        if (search.isNotBlank()) {
            val q = search.trim()
            list = list.filter { it.name.contains(q, true) || it.fsName.contains(q, true) }
        }
        when (lib.sort) {
            SortOrder.NAME -> list
            SortOrder.SIZE -> list.sortedByDescending { it.sizeBytes }
            SortOrder.NEWEST -> {
                val created = inp.roms[platform.id].orEmpty().associate { it.id to (it.createdAt ?: "") }
                list.sortedByDescending { created[it.id] }
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, emptyList())

    val focusedGame: StateFlow<GameUi?> = combine(games, _nav) { list, nav ->
        if (list.isEmpty()) null else list[nav.gameIndex.coerceIn(0, list.lastIndex)]
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private data class GameInputs(
        val platform: PlatformUi?,
        val roms: Map<Int, List<RomEntity>>,
        val index: Map<String, LocalFolderIndex>,
        val downloads: Map<Int, DownloadInfo>,
        val base: okhttp3.HttpUrl?,
    )

    // ---------------------------------------------------------------- lifecycle

    fun start() {
        c.input.handler = ::onAction
        settings.map { it.downloads.concurrent }.distinctUntilChanged()
            .onEach { c.downloads.limiter.max = it.coerceIn(1, 6) }.launchIn(scope)

        // Connect (and reconnect) whenever the active server changes.
        settings.map { it.activeServer }.distinctUntilChanged().onEach { server ->
            if (server == null) c.session.disconnect() else connectAndSync(server)
        }.launchIn(scope)

        // Rescan the device whenever the root, the platforms or folder overrides change.
        combine(
            settings.map { it.romRootUri to it.folderOverrides }.distinctUntilChanged(),
            platformRows.map { rows -> rows.map { it.fsSlug } }.distinctUntilChanged(),
        ) { (root, overrides), slugs -> Triple(root, overrides, slugs) }
            .debounce(250)
            .onEach { (root, overrides, slugs) ->
                c.local.scanAll(root?.let(Uri::parse), slugs.map { FolderMapping.folderFor(it, overrides) })
            }.launchIn(scope)

        // Keep indices in range as lists change.
        platforms.onEach { list ->
            _nav.update { it.copy(platformIndex = it.platformIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))) }
        }.launchIn(scope)
        games.onEach { list ->
            _nav.update { it.copy(gameIndex = it.gameIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))) }
        }.launchIn(scope)

        // Remember which platform the user was on per server isn't needed; reset on server switch.
        serverId.onEach { _nav.update { NavState() } }.launchIn(scope)
    }

    private var lastResumeScan = 0L
    fun onAppResumed() {
        // Coming back from the "All files access" screen: search with the new permission.
        val access = c.saves.hasAllFilesAccess()
        if (access != _allFilesAccess.value) {
            _allFilesAccess.value = access
            if (_nav.value.settingsStack.any { it is SettingsRoute.Saves || it is SettingsRoute.SaveFolders }) searchSaveFolders()
            if (_nav.value.overlay == LibraryOverlay.Saves) refreshSaves()
        }
        val now = System.currentTimeMillis()
        if (now - lastResumeScan < 4000) return
        lastResumeScan = now
        rescan()
    }

    private fun connectAndSync(server: ServerProfile) {
        scope.launch {
            val result = c.session.connect(server)
            if (result.isSuccess) c.library.sync(server.id, selectedPlatform.value?.id)
        }
    }

    fun refresh() {
        val server = settings.value.activeServer ?: return
        scope.launch {
            if (connection.value !is ConnectionState.Connected) {
                if (c.session.connect(server).isFailure) return@launch
            }
            c.library.sync(server.id, selectedPlatform.value?.id)
        }
        rescan()
    }

    fun rescan() {
        val s = settings.value
        c.local.scanAllAsync(s.romRootUri?.let(Uri::parse), platformRows.value.map { FolderMapping.folderFor(it.fsSlug, s.folderOverrides) })
    }

    fun toast(message: String) {
        _toasts.tryEmit(Toast(message))
    }

    // ---------------------------------------------------------------- navigation

    fun selectPlatform(index: Int, moveToGames: Boolean = false) {
        val count = platforms.value.size
        if (count == 0) return
        _nav.update {
            val i = index.coerceIn(0, count - 1)
            it.copy(
                platformIndex = i,
                gameIndex = if (i != it.platformIndex) 0 else it.gameIndex,
                selection = if (i != it.platformIndex) emptySet() else it.selection,
                search = if (i != it.platformIndex) "" else it.search,
                pane = if (moveToGames) Pane.GAMES else it.pane,
            )
        }
    }

    fun focusGame(index: Int, moveToGames: Boolean = true) {
        _nav.update { it.copy(gameIndex = index.coerceAtLeast(0), pane = if (moveToGames) Pane.GAMES else it.pane) }
    }

    fun setPane(pane: Pane) = _nav.update { it.copy(pane = pane) }

    fun setSearch(text: String) = _nav.update { it.copy(search = text, gameIndex = 0) }

    fun toggleSelection(romId: Int) = _nav.update {
        it.copy(selection = if (romId in it.selection) it.selection - romId else it.selection + romId)
    }

    fun clearSelection() = _nav.update { it.copy(selection = emptySet()) }

    fun openSettings(route: SettingsRoute = SettingsRoute.Home) = _nav.update {
        it.copy(settingsStack = if (route == SettingsRoute.Home) listOf(SettingsRoute.Home) else listOf(SettingsRoute.Home, route))
    }

    fun pushSettings(route: SettingsRoute) = _nav.update { it.copy(settingsStack = it.settingsStack + route) }

    fun popSettings() = _nav.update { it.copy(settingsStack = it.settingsStack.dropLast(1)) }

    fun closeSettings() = _nav.update { it.copy(settingsStack = emptyList()) }

    fun openDetail(romId: Int) = _nav.update { it.copy(overlay = LibraryOverlay.GameDetail(romId)) }

    fun openQueue() = _nav.update { it.copy(overlay = LibraryOverlay.Queue) }

    // ---------------------------------------------------------------- save sync

    private val _saves = MutableStateFlow(SavesUi())
    val saves: StateFlow<SavesUi> = _saves.asStateFlow()

    private val _allFilesAccess = MutableStateFlow(c.saves.hasAllFilesAccess())
    /** Whether Romify may read shared folders like RetroArch/saves directly. */
    val allFilesAccess: StateFlow<Boolean> = _allFilesAccess.asStateFlow()

    private val _saveFolders = MutableStateFlow<Map<Int, List<FoundFolder>>>(emptyMap())
    /** Save folders found per platform id, from the last [searchSaveFolders]. */
    val saveFolders: StateFlow<Map<Int, List<FoundFolder>>> = _saveFolders.asStateFlow()
    private val _searchingSaves = MutableStateFlow(false)
    val searchingSaves: StateFlow<Boolean> = _searchingSaves.asStateFlow()

    private fun PlatformUi.forSaves() = SavePlatform(id, name, fsSlug, folder)

    fun openSaves() {
        _nav.update { it.copy(overlay = LibraryOverlay.Saves) }
        refreshSaves()
    }

    /** Re-reads the selected platform's saves on the device and on the server. */
    fun refreshSaves() {
        val platform = selectedPlatform.value ?: return
        _saves.update { if (it.platformId == platform.id) it.copy(loading = true, error = null) else SavesUi(platform.id, loading = true) }
        scope.launch {
            val result = runCatching { c.saves.scan(platform.forSaves()) }
            _saves.update { ui ->
                if (ui.platformId != platform.id) ui
                else result.fold(
                    { ui.copy(loading = false, data = it, error = null, failures = emptyMap()) },
                    { ui.copy(loading = false, error = it.message ?: "Couldn't load saves") },
                )
            }
            result.getOrNull()?.let { data -> _saveFolders.update { it + (platform.id to data.folders) } }
        }
    }

    fun uploadSave(entry: SaveEntry) = transferSave(entry) { c.saves.upload(it) }

    fun downloadSave(entry: SaveEntry) {
        val data = _saves.value.data ?: return
        transferSave(entry) { c.saves.download(it, data.downloadTarget, data.platform.fsSlug) }
    }

    private fun transferSave(entry: SaveEntry, op: suspend (SaveEntry) -> SaveEntry) {
        if (entry.key in _saves.value.busy) return
        _saves.update { it.copy(busy = it.busy + entry.key, failures = it.failures - entry.key) }
        scope.launch { runTransfer(entry, op) }
    }

    private suspend fun runTransfer(entry: SaveEntry, op: suspend (SaveEntry) -> SaveEntry): Boolean {
        val result = runCatching { op(entry) }
        _saves.update { ui ->
            val data = ui.data
            result.fold(
                { updated ->
                    ui.copy(
                        busy = ui.busy - entry.key,
                        data = data?.copy(entries = data.entries.map { if (it.key == entry.key) updated else it }),
                    )
                },
                { e -> ui.copy(busy = ui.busy - entry.key, failures = ui.failures + (entry.key to (e.message ?: "Failed"))) },
            )
        }
        return result.isSuccess
    }

    /**
     * Moves every save that changed on one side only. Conflicts (changed on both sides) are left
     * for the user, and server-only saves are only fetched for games that are on this device.
     */
    fun syncAllSaves() {
        val data = _saves.value.data ?: return
        if (_saves.value.syncingAll) return
        val onDevice = games.value.filter { it.status == GameStatus.ON_DEVICE }.map { it.id }.toSet()
        _saves.update { it.copy(syncingAll = true) }
        scope.launch {
            var up = 0
            var down = 0
            var failed = 0
            for (entry in data.entries) {
                val op: (suspend (SaveEntry) -> SaveEntry)? = when (entry.state) {
                    SaveMatching.State.LOCAL_NEWER, SaveMatching.State.LOCAL_ONLY -> { e -> c.saves.upload(e).also { up++ } }
                    SaveMatching.State.SERVER_NEWER -> { e -> c.saves.download(e, data.downloadTarget, data.platform.fsSlug).also { down++ } }
                    SaveMatching.State.SERVER_ONLY -> if (entry.romId in onDevice && data.downloadTarget != null) {
                        { e -> c.saves.download(e, data.downloadTarget, data.platform.fsSlug).also { down++ } }
                    } else null
                    else -> null
                }
                if (op == null) continue
                _saves.update { it.copy(busy = it.busy + entry.key) }
                if (!runTransfer(entry, op)) failed++
            }
            _saves.update { it.copy(syncingAll = false) }
            val conflicts = data.entries.count { it.state == SaveMatching.State.CONFLICT }
            toast(
                buildList {
                    add(if (up + down == 0) "Saves already in sync" else "Uploaded $up, downloaded $down")
                    if (conflicts > 0) add("$conflicts need a choice")
                    if (failed > 0) add("$failed failed")
                }.joinToString(" · ")
            )
        }
    }

    /** Looks for every platform's save folders (for the settings page). */
    fun searchSaveFolders() {
        _allFilesAccess.value = c.saves.hasAllFilesAccess()
        if (_searchingSaves.value) return
        _searchingSaves.value = true
        scope.launch {
            val found = HashMap<Int, List<FoundFolder>>()
            for (p in platforms.value) {
                found[p.id] = runCatching { c.saves.findFolders(p.forSaves()) }.getOrDefault(emptyList())
            }
            _saveFolders.value = found
            _searchingSaves.value = false
        }
    }

    /** Adds a folder the user picked to a platform's save folders. */
    fun addSaveFolder(fsSlug: String, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { c.context.contentResolver.takePersistableUriPermission(uri, flags) }
        val id = runCatching { TreeSaveFolder.forTree(c.context.contentResolver, uri).id }.getOrNull() ?: return
        updateSettings {
            val list = it.saves.customFolders[fsSlug].orEmpty()
            if (id in list) it
            else it.copy(saves = it.saves.copy(customFolders = it.saves.customFolders + (fsSlug to list + id)))
        }
        scope.launch { delay(300); searchSaveFolders() }
    }

    fun removeSaveFolder(fsSlug: String, id: String) {
        updateSettings {
            val list = it.saves.customFolders[fsSlug].orEmpty() - id
            val target = it.saves.downloadTarget.takeUnless { t -> t[fsSlug] == id } ?: (it.saves.downloadTarget - fsSlug)
            it.copy(saves = it.saves.copy(
                customFolders = if (list.isEmpty()) it.saves.customFolders - fsSlug else it.saves.customFolders + (fsSlug to list),
                downloadTarget = target,
            ))
        }
        scope.launch { delay(300); searchSaveFolders() }
    }

    fun setSaveDownloadTarget(fsSlug: String, id: String?) = updateSettings {
        it.copy(saves = it.saves.copy(downloadTarget = if (id == null) it.saves.downloadTarget - fsSlug else it.saves.downloadTarget + (fsSlug to id)))
    }

    fun allFilesAccessIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${c.context.packageName}"))

    fun closeOverlay() = _nav.update { it.copy(overlay = null) }

    fun requestExit() {
        _exit.tryEmit(Unit)
    }

    // ---------------------------------------------------------------- gamepad

    /** Central handler for every controller action from either screen. Returns true if used. */
    fun onAction(action: GamepadAction): Boolean {
        val s = settings.value
        val nav = _nav.value
        if (!s.onboardingDone) return pageInputs.getValue(PageTarget.ONBOARDING).tryEmit(action).let { true }
        if (nav.settingsStack.isNotEmpty()) {
            if (action == GamepadAction.SETTINGS) closeSettings()
            else if (action == GamepadAction.SWAP_SCREENS) swapScreens()
            else pageInputs.getValue(PageTarget.SETTINGS).tryEmit(action)
            return true
        }
        if (nav.overlay != null) {
            pageInputs.getValue(PageTarget.OVERLAY).tryEmit(action)
            return true
        }
        when (action) {
            GamepadAction.SETTINGS -> openSettings()
            GamepadAction.SWAP_SCREENS -> swapScreens()
            GamepadAction.TOGGLE_VIEW -> toggleViewMode()
            GamepadAction.PREV_PLATFORM -> selectPlatform(nav.platformIndex - 1)
            GamepadAction.NEXT_PLATFORM -> selectPlatform(nav.platformIndex + 1)
            GamepadAction.SWITCH_PANE -> setPane(if (nav.pane == Pane.PLATFORMS) Pane.GAMES else Pane.PLATFORMS)
            else -> return if (nav.pane == Pane.PLATFORMS) onPlatformsAction(action, nav) else onGamesAction(action, nav)
        }
        return true
    }

    private fun onPlatformsAction(action: GamepadAction, nav: NavState): Boolean {
        val cols = platformColumns.coerceAtLeast(1)
        val count = platforms.value.size
        when (action) {
            GamepadAction.UP -> selectPlatform(nav.platformIndex - cols)
            GamepadAction.DOWN -> selectPlatform((nav.platformIndex + cols).coerceAtMost(count - 1))
            GamepadAction.LEFT -> if (cols > 1) selectPlatform(nav.platformIndex - 1)
            GamepadAction.RIGHT -> if (cols > 1 && nav.platformIndex % cols != cols - 1) selectPlatform(nav.platformIndex + 1) else setPane(Pane.GAMES)
            GamepadAction.PAGE_UP -> selectPlatform(nav.platformIndex - cols * 3)
            GamepadAction.PAGE_DOWN -> selectPlatform(nav.platformIndex + cols * 3)
            GamepadAction.CONFIRM -> setPane(Pane.GAMES)
            GamepadAction.DOWNLOAD -> downloadAllMissing()
            GamepadAction.BACK -> Unit // at the root: stay put (Home leaves the app), so B can't close it by accident
            else -> Unit
        }
        return true
    }

    private fun onGamesAction(action: GamepadAction, nav: NavState): Boolean {
        val list = games.value
        val cols = gameColumns.coerceAtLeast(1)
        val i = nav.gameIndex
        fun go(to: Int) = focusGame(to.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
        when (action) {
            GamepadAction.UP -> go(i - cols)
            GamepadAction.DOWN -> if (i + cols < list.size) go(i + cols) else if (i / cols < (list.size - 1) / cols) go(list.size - 1)
            GamepadAction.LEFT -> if (cols == 1 || i % cols == 0) setPane(Pane.PLATFORMS) else go(i - 1)
            GamepadAction.RIGHT -> if (cols > 1 && i % cols != cols - 1) go(i + 1)
            GamepadAction.PAGE_UP -> go(i - gamePageSize.coerceAtLeast(cols))
            GamepadAction.PAGE_DOWN -> go(i + gamePageSize.coerceAtLeast(cols))
            GamepadAction.CONFIRM -> list.getOrNull(i)?.let { openDetail(it.id) }
            GamepadAction.SELECT_TOGGLE -> list.getOrNull(i)?.let { toggleSelection(it.id) }
            GamepadAction.DOWNLOAD -> if (nav.selection.isNotEmpty()) downloadSelected() else list.getOrNull(i)?.let { primaryAction(it) }
            GamepadAction.BACK -> if (nav.selection.isNotEmpty()) clearSelection()
                else if (nav.search.isNotEmpty()) setSearch("")
                else setPane(Pane.PLATFORMS)
            else -> Unit
        }
        return true
    }

    // ---------------------------------------------------------------- downloads

    /** Download if missing, cancel if downloading, retry if failed. */
    fun primaryAction(game: GameUi) {
        when (game.status) {
            GameStatus.MISSING, GameStatus.FAILED -> download(listOf(game))
            GameStatus.QUEUED, GameStatus.DOWNLOADING -> cancel(game.id)
            GameStatus.ON_DEVICE -> toast("${game.name} is already on this device")
        }
    }

    fun download(list: List<GameUi>) {
        val s = settings.value
        val server = s.activeServer ?: return
        val root = s.romRootUri
        if (root == null) {
            toast("Choose a ROM folder first")
            openSettings(SettingsRoute.Folders)
            return
        }
        val platformsById = platforms.value.associateBy { it.id }
        var count = 0
        list.filter { it.status == GameStatus.MISSING || it.status == GameStatus.FAILED }.forEach { g ->
            val p = platformsById[g.platformId] ?: return@forEach
            val req = DownloadRequest(server.id, g.id, g.name, g.fsName, g.multi, g.sizeBytes, root, p.folder)
            if (g.status == GameStatus.FAILED) c.downloads.retry(req) else c.downloads.enqueue(req)
            count++
        }
        if (count > 1) toast("Queued $count downloads")
    }

    fun downloadSelected() {
        val sel = _nav.value.selection
        download(games.value.filter { it.id in sel })
        clearSelection()
    }

    fun downloadAllMissing() {
        val platform = selectedPlatform.value ?: return
        val idx = c.local.indexFor(platform.folder)
        val dls = downloadsForServer.value
        val base = baseUrl.value
        val missing = romsByPlatform.value[platform.id].orEmpty()
            .map { it.toUi(idx, dls[it.id], base, false) }
            .filter { it.status == GameStatus.MISSING || it.status == GameStatus.FAILED }
        if (missing.isEmpty()) toast("Everything from ${platform.name} is already here") else download(missing)
    }

    fun cancel(romId: Int) {
        val id = serverId.value ?: return
        c.downloads.cancel(id, romId)
    }

    fun cancelAllDownloads() = c.downloads.cancelAll()

    fun clearFinishedDownloads() = c.downloads.clearFinished()

    suspend fun romDetails(romId: Int) = c.library.romDetails(romId)

    // ---------------------------------------------------------------- settings actions

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch { c.settings.update(transform) }
    }

    fun toggleViewMode() = updateSettings {
        it.copy(library = it.library.copy(viewMode = if (it.library.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID))
    }

    fun setFilter(filter: LibraryFilter) = updateSettings { it.copy(library = it.library.copy(filter = filter)) }.also {
        _nav.update { it.copy(gameIndex = 0) }
    }

    fun cycleSort() = updateSettings {
        val next = SortOrder.entries[(it.library.sort.ordinal + 1) % SortOrder.entries.size]
        it.copy(library = it.library.copy(sort = next))
    }

    fun swapScreens() {
        if (!layout.value.dual) {
            toast(if (c.screens.displayCount.value < 2) "Only one screen detected" else "Switch to dual-screen mode first")
            return
        }
        updateSettings { it.copy(display = it.display.copy(swapScreens = !it.display.swapScreens)) }
    }

    fun setDisplayMode(mode: DisplayMode) = updateSettings { it.copy(display = it.display.copy(mode = mode)) }

    val displayCount get() = c.screens.displayCount
    fun describeDisplays() = c.screens.describeDisplays()

    /** Takes persistable access to a folder from the system picker and makes it the ROM root. */
    fun setRomRoot(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val resolver = c.context.contentResolver
        runCatching { resolver.takePersistableUriPermission(uri, flags) }
        val old = settings.value.romRootUri
        if (old != null && old != uri.toString()) {
            runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), flags) }
        }
        updateSettings { it.copy(romRootUri = uri.toString()) }
    }

    fun setFolderOverride(fsSlug: String, folder: String?) = updateSettings {
        val clean = folder?.trim()?.trim('/')
        it.copy(folderOverrides = if (clean.isNullOrEmpty() || clean == fsSlug) it.folderOverrides - fsSlug else it.folderOverrides + (fsSlug to clean))
    }

    /**
     * Saves a server (new or edited) after checking we can sign in. With [activate], it becomes the
     * active server. Returns an error message on failure.
     */
    suspend fun saveServer(
        existingId: String?,
        name: String,
        localUrl: String,
        externalUrl: String,
        username: String,
        password: String?,
        preference: ConnectionPreference,
        activate: Boolean,
    ): String? {
        if (ServerUrls.normalize(localUrl) == null && ServerUrls.normalize(externalUrl) == null) return "Enter a server address."
        if (username.isBlank()) return "Enter your username."
        val profile = ServerProfile(
            id = existingId ?: UUID.randomUUID().toString(),
            name = name.ifBlank { localUrl.ifBlank { externalUrl }.substringAfter("://").substringBefore('/') },
            localUrl = localUrl.trim(),
            externalUrl = externalUrl.trim(),
            username = username.trim(),
            preference = preference,
        )
        val isActive = activate || settings.value.activeServerId == profile.id
        if (isActive) {
            val result = c.session.connect(profile, password?.takeIf { it.isNotEmpty() })
            if (result.isFailure) return dev.spectrathefox.romify.data.api.SessionManager.friendlyMessage(result.exceptionOrNull()!!)
        } else {
            val test = c.session.test(profile, password?.takeIf { it.isNotEmpty() })
            if (!test.ok) return test.loginError ?: "Couldn't reach the server."
            if (!password.isNullOrEmpty()) c.secrets.put(dev.spectrathefox.romify.data.settings.SecretStore.passwordKey(profile.id), password)
        }
        c.settings.update { s ->
            val servers = if (s.servers.any { it.id == profile.id }) s.servers.map { if (it.id == profile.id) profile else it } else s.servers + profile
            s.copy(servers = servers, activeServerId = if (isActive) profile.id else s.activeServerId ?: profile.id)
        }
        if (isActive) c.library.sync(profile.id)
        return null
    }

    suspend fun testServer(profile: ServerProfile, password: String?) = c.session.test(profile, password)

    fun switchServer(id: String) {
        if (settings.value.activeServerId == id && connection.value is ConnectionState.Connected) return
        updateSettings { it.copy(activeServerId = id) }
        // Same id but disconnected: reconnect explicitly (the settings flow won't change).
        if (settings.value.activeServerId == id) settings.value.servers.firstOrNull { it.id == id }?.let { connectAndSync(it) }
    }

    fun deleteServer(id: String) {
        scope.launch {
            c.secrets.removeAllFor(id)
            c.library.forgetServer(id)
            c.settings.update { s ->
                val remaining = s.servers.filterNot { it.id == id }
                s.copy(
                    servers = remaining,
                    activeServerId = if (s.activeServerId == id) remaining.firstOrNull()?.id else s.activeServerId,
                    onboardingDone = s.onboardingDone && remaining.isNotEmpty(),
                )
            }
            _nav.update { it.copy(settingsStack = it.settingsStack.filterNot { r -> r is SettingsRoute.ServerDetail || r is SettingsRoute.ServerEditor }) }
        }
    }

    fun finishOnboarding() = updateSettings { it.copy(onboardingDone = true) }

    // ---------------------------------------------------------------- controller remap

    fun startRebind(action: GamepadAction) {
        c.input.startCapture { key ->
            updateSettings {
                val bindings = dev.spectrathefox.romify.input.ControllerMapping.rebind(it.controller.bindings, action, key)
                it.copy(controller = it.controller.copy(bindings = bindings))
            }
            toast("${action.label} → ${dev.spectrathefox.romify.input.ControllerMapping.keyName(key)}")
        }
    }

    fun cancelRebind() = c.input.cancelCapture()

    fun setTextInputActive(active: Boolean) {
        c.input.textInputActive = active
    }

    // ---------------------------------------------------------------- mapping helpers

    private fun RomEntity.toUi(idx: LocalFolderIndex?, dl: DownloadInfo?, base: okhttp3.HttpUrl?, selected: Boolean): GameUi {
        val onDevice = RomMatcher.isOnDevice(fsName, fsNameNoExt, idx)
        val status = when {
            dl?.phase == DownloadPhase.RUNNING -> GameStatus.DOWNLOADING
            dl?.phase == DownloadPhase.QUEUED -> GameStatus.QUEUED
            onDevice || dl?.phase == DownloadPhase.DONE -> GameStatus.ON_DEVICE
            dl?.phase == DownloadPhase.FAILED -> GameStatus.FAILED
            else -> GameStatus.MISSING
        }
        return GameUi(
            id = id,
            platformId = platformId,
            name = name,
            fsName = fsName,
            sizeBytes = sizeBytes,
            coverUrl = base?.let { ServerUrls.resourceUrl(it, coverSmall ?: coverLarge) } ?: urlCover,
            coverLargeUrl = base?.let { ServerUrls.resourceUrl(it, coverLarge ?: coverSmall) } ?: urlCover,
            multi = multi,
            status = status,
            progress = dl?.progress ?: 0f,
            bytes = dl?.bytes ?: 0,
            total = dl?.total ?: sizeBytes,
            error = dl?.error,
            selected = selected,
            summary = summary,
        )
    }

    private fun iconUrls(base: okhttp3.HttpUrl?, p: PlatformEntity): List<String> {
        val out = ArrayList<String>()
        if (base != null) {
            for (slug in listOf(p.slug, p.fsSlug).distinct().filter { it.isNotBlank() }) {
                ServerUrls.resolve(base, "assets/platforms/${slug.lowercase()}.svg")?.let { out += it.toString() }
                ServerUrls.resolve(base, "assets/platforms/${slug.lowercase()}.ico")?.let { out += it.toString() }
            }
        }
        p.logoUrl?.takeIf { it.isNotBlank() }?.let { logo ->
            out += if (logo.startsWith("http")) logo else (base?.let { ServerUrls.resourceUrl(it, logo) } ?: return@let)
        }
        return out
    }
}
