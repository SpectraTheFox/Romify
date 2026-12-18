package dev.spectrathefox.romify.ui.screens.controls

import androidx.compose.material.icons.rounded.Save
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.data.api.AddressKind
import dev.spectrathefox.romify.data.api.ConnectionState
import dev.spectrathefox.romify.data.settings.DisplayMode
import dev.spectrathefox.romify.data.settings.LibraryFilter
import dev.spectrathefox.romify.data.settings.ViewMode
import dev.spectrathefox.romify.ui.components.GlassIconButton
import dev.spectrathefox.romify.ui.components.GlassPill
import dev.spectrathefox.romify.ui.components.PlatformIcon
import dev.spectrathefox.romify.ui.components.Segmented
import dev.spectrathefox.romify.ui.components.tap
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.screens.library.LibraryPane
import dev.spectrathefox.romify.ui.screens.settings.SettingsScreen
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.Pane
import dev.spectrathefox.romify.ui.state.PlatformUi
import dev.spectrathefox.romify.ui.theme.Romify

/** Bottom screen: platform selector, swap button (top-left) and settings (top-right). */
@Composable
fun ControlsScreen(controller: AppController) {
    val nav by controller.nav.collectAsState()
    AnimatedContent(
        targetState = nav.settingsStack.isNotEmpty(),
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.97f)) togetherWith fadeOut() },
        label = "controls",
    ) { inSettings ->
        if (inSettings) SettingsScreen(controller) else ControlsHome(controller)
    }
}

@Composable
private fun ControlsHome(controller: AppController) {
    val settings by controller.settings.collectAsState()
    val downloads by controller.downloadList.collectAsState()
    val active = downloads.count { it.active }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(Icons.Rounded.SwapVert, "Swap screens") { controller.swapScreens() }
            Spacer(Modifier.weight(1f))
            AppTitle(controller)
            Spacer(Modifier.weight(1f))
            GlassIconButton(Icons.Rounded.Settings, "Settings") { controller.openSettings() }
        }

        PlatformGrid(controller, Modifier.weight(1f))

        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .glass(cornerRadius = 26.dp)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Segmented(
                options = listOf(LibraryFilter.ALL to "All", LibraryFilter.MISSING to "Missing", LibraryFilter.ON_DEVICE to "On device"),
                selected = settings.library.filter,
                onSelect = controller::setFilter,
                modifier = Modifier.weight(1f),
            )
            GlassIconButton(
                if (settings.library.viewMode == ViewMode.GRID) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                "Grid or list view",
                size = 40.dp,
            ) { controller.toggleViewMode() }
            GlassIconButton(
                Icons.Rounded.Downloading,
                "Download queue",
                size = 40.dp,
                highlighted = active > 0,
                badge = active.takeIf { it > 0 }?.toString(),
            ) { controller.openQueue() }
            GlassIconButton(Icons.Rounded.Save, "Saves", size = 40.dp) { controller.openSaves() }
            GlassIconButton(Icons.Rounded.CloudDownload, "Download everything missing", size = 40.dp) { controller.downloadAllMissing() }
        }
    }
}

@Composable
fun AppTitle(controller: AppController, modifier: Modifier = Modifier) {
    val connection by controller.connection.collectAsState()
    val colors = Romify.colors
    val (dot, label) = when (val c = connection) {
        is ConnectionState.Connected -> colors.success to "${c.serverName} · ${if (c.via == AddressKind.LOCAL) "local" else "remote"}"
        is ConnectionState.Connecting -> colors.warning to "Connecting…"
        is ConnectionState.Failed -> colors.danger to "${c.serverName} offline"
        ConnectionState.NoServer -> colors.textTertiary to "No server"
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Romify", color = colors.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(dot, CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(label, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlatformGrid(controller: AppController, modifier: Modifier) {
    val platforms by controller.platforms.collectAsState()
    val nav by controller.nav.collectAsState()
    val state = rememberLazyGridState()
    LaunchedEffect(nav.platformIndex) {
        val visible = state.layoutInfo.visibleItemsInfo
        if (visible.none { it.index == nav.platformIndex }) state.animateScrollToItem(nav.platformIndex)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cols = (maxWidth / 124.dp).toInt().coerceIn(2, 7)
        SideEffect { controller.platformColumns = cols }
        if (platforms.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Platforms appear here once your library loads.", color = Romify.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = state,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(platforms, key = { _, p -> p.id }) { index, p ->
                val selected = index == nav.platformIndex
                PlatformTile(
                    platform = p,
                    selected = selected,
                    focused = selected && nav.pane == Pane.PLATFORMS,
                ) {
                    controller.selectPlatform(index, moveToGames = selected)
                    if (!selected) controller.setPane(Pane.PLATFORMS)
                }
            }
        }
    }
}

@Composable
private fun PlatformTile(platform: PlatformUi, selected: Boolean, focused: Boolean, onClick: () -> Unit) {
    val colors = Romify.colors
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.9f)
            .glass(cornerRadius = 24.dp, emphasis = if (focused) 1f else if (selected) 0.5f else 0f, accentRim = selected)
            .clip(RoundedCornerShape(24.dp))
            .tap(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PlatformIcon(platform, size = 44.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            platform.name,
            color = colors.text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text("${platform.onDevice} / ${platform.total}", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { if (platform.total > 0) platform.onDevice.toFloat() / platform.total else 0f },
            modifier = Modifier.width(64.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
            color = colors.accent,
            trackColor = Color.White.copy(alpha = 0.15f),
            drawStopIndicator = {},
        )
    }
}

/** Single-screen layout: platform rail on the left, library on the right. */
@Composable
fun CombinedScreen(controller: AppController) {
    val nav by controller.nav.collectAsState()
    val displayCount by controller.displayCount.collectAsState()
    val downloads by controller.downloadList.collectAsState()
    val active = downloads.count { it.active }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .width(290.dp)
                    .fillMaxSize()
                    .padding(start = 14.dp, top = 14.dp, bottom = 14.dp)
                    .glass(cornerRadius = 30.dp)
                    .padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (displayCount >= 2) {
                        GlassIconButton(Icons.Rounded.ViewAgenda, "Use both screens", size = 40.dp) {
                            controller.setDisplayMode(DisplayMode.DUAL)
                        }
                    } else {
                        GlassIconButton(Icons.Rounded.SwapVert, "Swap screens", size = 40.dp) { controller.swapScreens() }
                    }
                    AppTitle(controller, Modifier.weight(1f))
                    GlassIconButton(Icons.Rounded.Settings, "Settings", size = 40.dp) { controller.openSettings() }
                }
                Spacer(Modifier.height(10.dp))
                PlatformRail(controller, Modifier.weight(1f))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPill(selected = active > 0, onClick = { controller.openQueue() }) {
                        Icon(Icons.Rounded.Downloading, null, tint = Romify.colors.text, modifier = Modifier.size(18.dp))
                        Text(if (active > 0) "$active" else "Queue", color = Romify.colors.text, style = MaterialTheme.typography.labelLarge)
                    }
                    GlassPill(onClick = { controller.openSaves() }) {
                        Icon(Icons.Rounded.Save, null, tint = Romify.colors.text, modifier = Modifier.size(18.dp))
                    }
                    GlassPill(onClick = { controller.downloadAllMissing() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.CloudDownload, null, tint = Romify.colors.text, modifier = Modifier.size(18.dp))
                        Text("Get missing", color = Romify.colors.text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
            LibraryPane(controller, compact = true, modifier = Modifier.weight(1f))
        }

        if (nav.settingsStack.isNotEmpty()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tap { controller.closeSettings() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .padding(20.dp)
                        .width(720.dp)
                        .fillMaxSize()
                        .glass(cornerRadius = 30.dp, emphasis = 0.6f)
                        .clip(RoundedCornerShape(30.dp))
                        .tap { },
                ) { SettingsScreen(controller) }
            }
        }
    }
}

@Composable
private fun PlatformRail(controller: AppController, modifier: Modifier) {
    val platforms by controller.platforms.collectAsState()
    val nav by controller.nav.collectAsState()
    val state = rememberLazyListState()
    SideEffect { controller.platformColumns = 1 }
    LaunchedEffect(nav.platformIndex) {
        val visible = state.layoutInfo.visibleItemsInfo
        if (visible.size > 2 && (nav.platformIndex <= visible.first().index || nav.platformIndex >= visible.last().index)) {
            state.animateScrollToItem((nav.platformIndex - 2).coerceAtLeast(0))
        }
    }
    LazyColumn(modifier, state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(platforms, key = { _, p -> p.id }) { index, p ->
            val selected = index == nav.platformIndex
            val focused = selected && nav.pane == Pane.PLATFORMS
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .glass(cornerRadius = 16.dp, emphasis = if (focused) 1f else if (selected) 0.4f else 0f, accentRim = selected)
                    .clip(RoundedCornerShape(16.dp))
                    .tap {
                        controller.selectPlatform(index, moveToGames = selected)
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlatformIcon(p, size = 34.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Romify.colors.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${p.onDevice} of ${p.total} on device", color = Romify.colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}
