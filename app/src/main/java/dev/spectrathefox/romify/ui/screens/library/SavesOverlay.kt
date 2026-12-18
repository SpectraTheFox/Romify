package dev.spectrathefox.romify.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.data.saves.SaveEntry
import dev.spectrathefox.romify.data.saves.SaveMatching.State
import dev.spectrathefox.romify.ui.components.GlassPill
import dev.spectrathefox.romify.ui.rows.ActionRow
import dev.spectrathefox.romify.ui.rows.CustomRow
import dev.spectrathefox.romify.ui.rows.HeaderRow
import dev.spectrathefox.romify.ui.rows.InfoRow
import dev.spectrathefox.romify.ui.rows.RowsPage
import dev.spectrathefox.romify.ui.rows.UiRow
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.PageTarget
import dev.spectrathefox.romify.ui.state.SettingsRoute
import dev.spectrathefox.romify.ui.theme.Romify

/** Which way a save should go, or null when there's nothing to do (or the user must choose). */
enum class SaveDirection { UPLOAD, DOWNLOAD }

fun SaveEntry.suggested(): SaveDirection? = when (state) {
    State.LOCAL_NEWER, State.LOCAL_ONLY -> SaveDirection.UPLOAD
    State.SERVER_NEWER, State.SERVER_ONLY -> SaveDirection.DOWNLOAD
    State.SYNCED, State.CONFLICT -> null
}

fun SaveEntry.stateLabel(): String = when (state) {
    State.SYNCED -> "In sync"
    State.LOCAL_NEWER -> "Newer on this device"
    State.SERVER_NEWER -> "Newer on the server"
    State.LOCAL_ONLY -> "Only on this device"
    State.SERVER_ONLY -> "Only on the server"
    State.CONFLICT -> "Changed on both"
}

@Composable
fun SaveEntry.stateColor(): Color = when (state) {
    State.SYNCED -> Romify.colors.success
    State.CONFLICT -> Romify.colors.warning
    else -> Romify.colors.accent
}

fun AppController.runSuggested(entry: SaveEntry) {
    when (entry.suggested()) {
        SaveDirection.UPLOAD -> uploadSave(entry)
        SaveDirection.DOWNLOAD -> downloadSave(entry)
        null -> Unit
    }
}

@Composable
fun BoxScope.SavesOverlay(controller: AppController) {
    val ui by controller.saves.collectAsState()
    val platform by controller.selectedPlatform.collectAsState()
    LaunchedEffect(platform?.id) { if (platform != null && platform?.id != ui.platformId) controller.refreshSaves() }

    OverlayPanel {
        val data = ui.data?.takeIf { it.platform.id == platform?.id }
        val rows = buildList<UiRow> {
            if (ui.loading && data == null) add(InfoRow("Looking for saves…", icon = Icons.Rounded.Sync))
            ui.error?.let { add(InfoRow(it, icon = Icons.Rounded.Error, tint = Romify.colors.danger)) }
            if (data != null) {
                val ups = data.entries.count { it.suggested() == SaveDirection.UPLOAD }
                val downs = data.entries.count { it.suggested() == SaveDirection.DOWNLOAD }
                val conflicts = data.entries.count { it.state == State.CONFLICT }
                add(
                    ActionRow(
                        if (ui.syncingAll) "Syncing…" else "Sync all",
                        Icons.Rounded.Sync,
                        ActionRow.Style.Primary,
                        enabled = !ui.syncingAll && ups + downs > 0,
                        subtitle = if (ups + downs + conflicts == 0) "Everything is in sync"
                        else listOfNotNull(
                            "$ups to upload".takeIf { ups > 0 },
                            "$downs to download".takeIf { downs > 0 },
                            "$conflicts changed on both sides".takeIf { conflicts > 0 },
                        ).joinToString(" · "),
                    ) { controller.syncAllSaves() }
                )
                if (data.folders.isEmpty()) {
                    add(InfoRow("No save folder found", "Add one, or allow all files access, in Settings › Save sync.", Icons.Rounded.FolderOpen, Romify.colors.warning))
                } else {
                    add(InfoRow("Searching ${data.folders.size} folder${if (data.folders.size == 1) "" else "s"}", data.folders.joinToString("\n") { it.folder.label }, Icons.Rounded.FolderOpen))
                }
                add(HeaderRow("Saves (${data.entries.size})"))
                if (data.entries.isEmpty()) add(InfoRow("No saves for this platform yet", "Play a game, then come back to upload its save."))
                data.entries.forEach { e ->
                    add(CustomRow(
                        key = "sv:${e.key}",
                        focusable = true,
                        onConfirm = { controller.runSuggested(e) },
                        onLeft = { if (e.local != null) controller.uploadSave(e) },
                        onRight = { if (e.remote != null) controller.downloadSave(e) },
                    ) { focused -> SaveEntryView(controller, e, focused, busy = e.key in ui.busy, error = ui.failures[e.key]) })
                }
            }
            add(HeaderRow("More"))
            add(ActionRow(if (ui.loading) "Checking…" else "Check again", Icons.Rounded.Refresh, enabled = !ui.loading) { controller.refreshSaves() })
            add(ActionRow("Save folders", Icons.Rounded.FolderOpen) {
                controller.closeOverlay()
                controller.openSettings(SettingsRoute.Saves)
            })
            add(ActionRow("Close", Icons.Rounded.Close) { controller.closeOverlay() })
        }
        RowsPage(
            controller = controller,
            target = PageTarget.OVERLAY,
            pageKey = "saves:${platform?.id}",
            title = "Saves · ${platform?.name ?: ""}",
            rows = rows,
            onBack = { controller.closeOverlay() },
        )
    }
}

@Composable
private fun SaveEntryView(controller: AppController, e: SaveEntry, focused: Boolean, busy: Boolean, error: String?) {
    val colors = Romify.colors
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.romName, color = colors.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (busy) "Working…" else e.stateLabel(), color = if (busy) colors.textSecondary else e.stateColor(), style = MaterialTheme.typography.labelMedium)
        }
        Text(
            e.fileName + " · " + (e.local?.folder?.label ?: "not on this device"),
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        error?.let { Text(it, color = colors.danger, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SaveButton("Upload", Icons.Rounded.CloudUpload, enabled = e.local != null && !busy, highlight = e.suggested() == SaveDirection.UPLOAD) { controller.uploadSave(e) }
            SaveButton("Download", Icons.Rounded.CloudDownload, enabled = e.remote != null && !busy, highlight = e.suggested() == SaveDirection.DOWNLOAD) { controller.downloadSave(e) }
            if (focused) {
                Text(
                    "◀ upload · ▶ download" + if (e.suggested() != null) " · A ${e.suggested()!!.name.lowercase()}" else "",
                    color = colors.textTertiary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun SaveButton(label: String, icon: ImageVector, enabled: Boolean, highlight: Boolean, onClick: () -> Unit) {
    val colors = Romify.colors
    val tint = if (enabled) colors.text else colors.textTertiary
    GlassPill(selected = highlight && enabled, onClick = if (enabled) onClick else null) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelLarge)
    }
}
