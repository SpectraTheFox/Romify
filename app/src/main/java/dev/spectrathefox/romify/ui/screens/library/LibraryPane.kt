package dev.spectrathefox.romify.ui.screens.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.spectrathefox.romify.data.api.ConnectionState
import dev.spectrathefox.romify.data.repo.SyncState
import dev.spectrathefox.romify.data.settings.LibraryFilter
import dev.spectrathefox.romify.data.settings.SortOrder
import dev.spectrathefox.romify.data.settings.ViewMode
import dev.spectrathefox.romify.ui.components.ArmedTextField
import dev.spectrathefox.romify.ui.components.ButtonHints
import dev.spectrathefox.romify.ui.components.CoverImage
import dev.spectrathefox.romify.ui.components.GlassIconButton
import dev.spectrathefox.romify.ui.components.GlassPill
import dev.spectrathefox.romify.ui.components.PlatformIcon
import dev.spectrathefox.romify.ui.components.Segmented
import dev.spectrathefox.romify.ui.components.StatusBadge
import dev.spectrathefox.romify.ui.components.formatSize
import dev.spectrathefox.romify.ui.components.tap
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.ButtonHint
import dev.spectrathefox.romify.ui.state.GameStatus
import dev.spectrathefox.romify.ui.state.GameUi
import dev.spectrathefox.romify.ui.state.LibraryOverlay
import dev.spectrathefox.romify.ui.state.Pane
import dev.spectrathefox.romify.ui.state.SettingsRoute
import dev.spectrathefox.romify.ui.theme.Romify

/**
 * The game library for the selected platform. Used full-screen on the top display and as the right
 * side of single-screen mode ([compact]).
 */
@Composable
fun LibraryPane(controller: AppController, compact: Boolean, modifier: Modifier = Modifier) {
    val settings by controller.settings.collectAsState()
    val nav by controller.nav.collectAsState()
    val games by controller.games.collectAsState()
    val platform by controller.selectedPlatform.collectAsState()
    val lib = settings.library
    val showFocus = nav.pane == Pane.GAMES && nav.settingsStack.isEmpty() && nav.overlay == null
    val preferredColumns = if (compact) (lib.gridColumns - 1).coerceAtLeast(2) else lib.gridColumns

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LibraryHeader(controller, compact)
            if (compact) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Segmented(
                        options = listOf(LibraryFilter.ALL to "All", LibraryFilter.MISSING to "Missing", LibraryFilter.ON_DEVICE to "On device"),
                        selected = lib.filter,
                        onSelect = controller::setFilter,
                    )
                    Spacer(Modifier.weight(1f))
                    SortPill(controller)
                }
            }
            StatusBanners(controller)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Never squeeze covers below ~128dp, so narrow screens (like the Thor's bottom one) stay readable.
                val columns = preferredColumns.coerceAtMost((maxWidth / 128.dp).toInt().coerceAtLeast(2))
                when {
                    platform == null -> EmptyLibrary(controller)
                    games.isEmpty() -> EmptyGames(lib.filter, nav.search)
                    lib.viewMode == ViewMode.GRID -> {
                        SideEffect { controller.gameColumns = columns }
                        GamesGrid(controller, games, nav.gameIndex, showFocus, columns, lib.showFileNames)
                    }
                    else -> {
                        SideEffect { controller.gameColumns = 1 }
                        GamesList(controller, games, nav.gameIndex, showFocus, lib.showFileNames)
                    }
                }
            }
            ButtonHints(
                hints = buildList {
                    add(ButtonHint("A", "Details"))
                    add(ButtonHint("Y", if (nav.selection.isNotEmpty()) "Download ${nav.selection.size}" else "Download"))
                    add(ButtonHint("X", "Select"))
                    add(ButtonHint("L1/R1", "Platform"))
                    add(ButtonHint("Select", "View"))
                    if (!compact) add(ButtonHint("Start", "Settings"))
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }

        val overlay = nav.overlay
        AnimatedVisibility(overlay != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tap { controller.closeOverlay() }) {
                when (overlay) {
                    is LibraryOverlay.GameDetail -> GameDetailOverlay(controller, overlay.romId)
                    LibraryOverlay.Queue -> QueueOverlay(controller)
                    LibraryOverlay.Saves -> SavesOverlay(controller)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(controller: AppController, compact: Boolean) {
    val settings by controller.settings.collectAsState()
    val nav by controller.nav.collectAsState()
    val platform by controller.selectedPlatform.collectAsState()
    val sync by controller.sync.collectAsState()
    val scanning by controller.scanning.collectAsState()
    val colors = Romify.colors

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            .height(64.dp)
            .glass(cornerRadius = 32.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        platform?.let { PlatformIcon(it, size = 40.dp) }
        Column(Modifier.weight(1f)) {
            Text(
                platform?.name ?: "Library",
                color = colors.text,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            platform?.let { p ->
                Text(
                    "${p.total} games · ${p.onDevice} on device · ${p.missing} missing",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
        }
        if (sync is SyncState.Running || scanning) {
            CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
        }
        if (nav.selection.isNotEmpty()) {
            GlassPill(selected = true, onClick = { controller.downloadSelected() }) {
                Icon(Icons.Rounded.CloudDownload, null, tint = colors.text, modifier = Modifier.size(18.dp))
                Text("Download ${nav.selection.size}", color = colors.text, style = MaterialTheme.typography.labelLarge)
            }
            GlassIconButton(Icons.Rounded.Close, "Clear selection", size = 40.dp) { controller.clearSelection() }
        } else {
            SearchField(controller, nav.search, Modifier.width(if (compact) 160.dp else 240.dp))
            if (!compact) SortPill(controller)
            GlassIconButton(
                if (settings.library.viewMode == ViewMode.GRID) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                "Toggle view",
                size = 40.dp,
            ) { controller.toggleViewMode() }
            GlassIconButton(Icons.Rounded.Refresh, "Refresh", size = 40.dp) { controller.refresh() }
        }
    }
}

@Composable
private fun SortPill(controller: AppController) {
    val settings by controller.settings.collectAsState()
    val colors = Romify.colors
    GlassPill(onClick = { controller.cycleSort() }) {
        Icon(Icons.AutoMirrored.Rounded.Sort, null, tint = colors.text, modifier = Modifier.size(18.dp))
        Text(
            when (settings.library.sort) {
                SortOrder.NAME -> "Name"
                SortOrder.SIZE -> "Size"
                SortOrder.NEWEST -> "Newest"
            },
            color = colors.text,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun SearchField(controller: AppController, text: String, modifier: Modifier) {
    val colors = Romify.colors
    var armed by remember { mutableStateOf(false) }
    Row(
        modifier
            .height(40.dp)
            .glass(cornerRadius = 20.dp, accentRim = armed)
            .clip(RoundedCornerShape(20.dp))
            .tap { armed = true }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("Search", color = colors.textTertiary, style = MaterialTheme.typography.bodyMedium)
            ArmedTextField(
                value = text,
                onValueChange = controller::setSearch,
                armed = armed,
                onArm = { armed = true },
                onDisarm = { armed = false },
                textStyle = TextStyle(color = colors.text, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
                onFocus = { controller.setTextInputActive(it) },
            )
        }
        if (text.isNotEmpty()) {
            Icon(Icons.Rounded.Close, "Clear", tint = colors.textSecondary, modifier = Modifier.size(18.dp).tap { controller.setSearch("") })
        }
    }
}

@Composable
private fun StatusBanners(controller: AppController) {
    val connection by controller.connection.collectAsState()
    val sync by controller.sync.collectAsState()
    val rootError by controller.rootError.collectAsState()
    val settings by controller.settings.collectAsState()
    val colors = Romify.colors

    @Composable
    fun Banner(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: String?, onAction: () -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .glass(cornerRadius = 18.dp, tintOverride = colors.warning.copy(alpha = 0.6f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, null, tint = colors.text, modifier = Modifier.size(20.dp))
            Text(text, color = colors.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (action != null) GlassPill(onClick = onAction) { Text(action, color = colors.text, style = MaterialTheme.typography.labelLarge) }
        }
    }

    when (val c = connection) {
        is ConnectionState.Failed -> Banner(Icons.Rounded.CloudOff, "${c.serverName}: ${c.message}", "Retry") { controller.refresh() }
        is ConnectionState.Connecting -> Banner(Icons.Rounded.CloudOff, "Connecting to ${c.serverName}…", null) {}
        else -> Unit
    }
    (sync as? SyncState.Failed)?.let { Banner(Icons.Rounded.CloudOff, "Sync failed: ${it.message}", "Retry") { controller.refresh() } }
    if (settings.romRootUri == null) {
        Banner(Icons.Rounded.FolderOff, "Choose the folder that holds your ROMs to see what's on this device.", "Choose") {
            controller.openSettings(SettingsRoute.Folders)
        }
    } else rootError?.let { Banner(Icons.Rounded.FolderOff, it, "Fix") { controller.openSettings(SettingsRoute.Folders) } }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.gameClicks(controller: AppController, game: GameUi, index: Int): Modifier =
    this.combinedClickable(
        interactionSource = null,
        indication = null,
        onClick = {
            if (controller.nav.value.selection.isNotEmpty()) {
                controller.focusGame(index)
                controller.toggleSelection(game.id)
            } else {
                controller.focusGame(index)
                controller.openDetail(game.id)
            }
        },
        onLongClick = {
            controller.focusGame(index)
            controller.toggleSelection(game.id)
        },
    )

@Composable
private fun GamesGrid(
    controller: AppController,
    games: List<GameUi>,
    focusedIndex: Int,
    showFocus: Boolean,
    columns: Int,
    showFileNames: Boolean,
) {
    val state = rememberLazyGridState()
    KeepVisible(state, focusedIndex)
    SideEffect {
        val visibleRows = (state.layoutInfo.visibleItemsInfo.size / columns).coerceAtLeast(1)
        controller.gamePageSize = visibleRows * columns
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = state,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(games, key = { _, g -> g.id }) { index, game ->
            GridItem(controller, game, index, showFocus && index == focusedIndex, showFileNames)
        }
    }
}

@Composable
private fun GridItem(controller: AppController, game: GameUi, index: Int, focused: Boolean, showFileNames: Boolean) {
    val colors = Romify.colors
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "focus-scale")
    Column(Modifier.scale(scale).gameClicks(controller, game, index)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .then(if (focused) Modifier.border(3.dp, colors.accent, RoundedCornerShape(14.dp)) else Modifier),
        ) {
            CoverImage(game.coverUrl, game.name, Modifier.fillMaxSize().padding(if (focused) 3.dp else 0.dp), corner = 12.dp)
            StatusBadge(game, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (game.selected) SelectedMark(Modifier.align(Alignment.TopStart).padding(6.dp))
            if (game.status == GameStatus.DOWNLOADING || game.status == GameStatus.QUEUED) {
                LinearProgressIndicator(
                    progress = { game.progress },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = colors.accent,
                    trackColor = Color.Black.copy(alpha = 0.5f),
                    drawStopIndicator = {},
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (showFileNames) game.fsName else game.name,
            color = if (focused) colors.text else colors.textSecondary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SelectedMark(modifier: Modifier) {
    Box(modifier.size(24.dp).background(Romify.colors.accent, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, "Selected", tint = Romify.colors.onAccent, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun GamesList(
    controller: AppController,
    games: List<GameUi>,
    focusedIndex: Int,
    showFocus: Boolean,
    showFileNames: Boolean,
) {
    val state = rememberLazyListState()
    KeepVisible(state, focusedIndex)
    SideEffect { controller.gamePageSize = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1) }
    val colors = Romify.colors
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(games, key = { _, g -> g.id }) { index, game ->
            val focused = showFocus && index == focusedIndex
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .glass(cornerRadius = 18.dp, emphasis = if (focused) 1f else 0f, accentRim = focused)
                    .clip(RoundedCornerShape(18.dp))
                    .gameClicks(controller, game, index)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box {
                    CoverImage(game.coverUrl, game.name, Modifier.width(44.dp).height(58.dp), corner = 8.dp)
                    if (game.selected) SelectedMark(Modifier.align(Alignment.Center))
                }
                Column(Modifier.weight(1f)) {
                    Text(game.name, color = colors.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        buildString {
                            if (showFileNames || game.name != game.fsName) append(game.fsName).append(" · ")
                            append(formatSize(game.sizeBytes))
                            if (game.multi) append(" · multi-file")
                        },
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (game.status == GameStatus.DOWNLOADING) {
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { game.progress },
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                            color = colors.accent,
                            trackColor = Color.White.copy(alpha = 0.15f),
                            drawStopIndicator = {},
                        )
                    }
                }
                StatusChip(game) { controller.primaryAction(game) }
            }
        }
    }
}

@Composable
fun StatusChip(game: GameUi, onClick: () -> Unit) {
    val colors = Romify.colors
    val (label, color) = when (game.status) {
        GameStatus.ON_DEVICE -> "On device" to colors.success
        GameStatus.MISSING -> "Download" to colors.accent
        GameStatus.QUEUED -> "Queued" to colors.warning
        GameStatus.DOWNLOADING -> "${(game.progress * 100).toInt()}%" to colors.accent
        GameStatus.FAILED -> "Retry" to colors.danger
    }
    Row(
        Modifier
            .height(34.dp)
            .background(color.copy(alpha = 0.22f), RoundedCornerShape(17.dp))
            .clip(RoundedCornerShape(17.dp))
            .tap(enabled = game.status != GameStatus.ON_DEVICE, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatusBadge(game, size = 20.dp)
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun KeepVisible(state: LazyGridState, index: Int) {
    LaunchedEffect(index) {
        val visible = state.layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) {
            state.scrollToItem(index)
            return@LaunchedEffect
        }
        // Only consider items that are fully on screen.
        val viewportEnd = state.layoutInfo.viewportEndOffset
        val fully = visible.filter { it.offset.y >= 0 && it.offset.y + it.size.height <= viewportEnd }
        val first = fully.firstOrNull()?.index ?: visible.first().index
        val last = fully.lastOrNull()?.index ?: visible.last().index
        if (index < first || index > last) {
            val cols = (visible.count { it.row == visible.first().row }).coerceAtLeast(1)
            val target = if (index < first) index else (index - (fully.size - cols)).coerceAtLeast(0)
            state.animateScrollToItem(target)
        }
    }
}

@Composable
private fun KeepVisible(state: LazyListState, index: Int) {
    LaunchedEffect(index) {
        val visible = state.layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) {
            state.scrollToItem(index)
            return@LaunchedEffect
        }
        val viewportEnd = state.layoutInfo.viewportEndOffset
        val fully = visible.filter { it.offset >= 0 && it.offset + it.size <= viewportEnd }
        val first = fully.firstOrNull()?.index ?: visible.first().index
        val last = fully.lastOrNull()?.index ?: visible.last().index
        if (index < first) state.animateScrollToItem(index)
        else if (index > last) state.animateScrollToItem((index - fully.size + 1).coerceAtLeast(0))
    }
}

@Composable
private fun EmptyLibrary(controller: AppController) {
    val sync by controller.sync.collectAsState()
    val connection by controller.connection.collectAsState()
    CenterMessage(
        when {
            sync is SyncState.Running -> "Loading your library…"
            connection is ConnectionState.Connected -> "No platforms with games on this server yet."
            else -> "Connect to your RomM server to see your games."
        }
    )
}

@Composable
private fun EmptyGames(filter: LibraryFilter, search: String) {
    CenterMessage(
        when {
            search.isNotBlank() -> "Nothing matches \"$search\"."
            filter == LibraryFilter.MISSING -> "Everything on this platform is already on your device. 🎉"
            filter == LibraryFilter.ON_DEVICE -> "None of these games are on your device yet."
            else -> "No games on this platform."
        },
        icon = if (search.isNotBlank()) Icons.Rounded.SearchOff else null,
    )
}

@Composable
private fun CenterMessage(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            icon?.let { Icon(it, null, tint = Romify.colors.textTertiary, modifier = Modifier.size(40.dp)); Spacer(Modifier.height(8.dp)) }
            Text(text, color = Romify.colors.textSecondary, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
