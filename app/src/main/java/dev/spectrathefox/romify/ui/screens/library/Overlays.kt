package dev.spectrathefox.romify.ui.screens.library

import dev.spectrathefox.romify.data.saves.SaveMatching
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.data.api.RomDto
import dev.spectrathefox.romify.download.DownloadPhase
import dev.spectrathefox.romify.download.DownloadWorker
import dev.spectrathefox.romify.ui.components.CoverImage
import dev.spectrathefox.romify.ui.components.formatSize
import dev.spectrathefox.romify.ui.components.tap
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.rows.ActionRow
import dev.spectrathefox.romify.ui.rows.CustomRow
import dev.spectrathefox.romify.ui.rows.HeaderRow
import dev.spectrathefox.romify.ui.rows.InfoRow
import dev.spectrathefox.romify.ui.rows.RowsPage
import dev.spectrathefox.romify.ui.rows.UiRow
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.GameStatus
import dev.spectrathefox.romify.ui.state.PageTarget
import dev.spectrathefox.romify.ui.theme.Romify

@Composable
internal fun BoxScope.OverlayPanel(content: @Composable () -> Unit) {
    Box(
        Modifier
            .align(Alignment.Center)
            .padding(24.dp)
            .widthIn(max = 880.dp)
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .glass(cornerRadius = 30.dp, emphasis = 0.6f)
            .clip(RoundedCornerShape(30.dp))
            .tap { /* swallow taps so they don't close the overlay */ },
    ) { content() }
}

@Composable
fun BoxScope.GameDetailOverlay(controller: AppController, romId: Int) {
    val games by controller.games.collectAsState()
    val platform by controller.selectedPlatform.collectAsState()
    val game = games.firstOrNull { it.id == romId }
    var details by remember(romId) { mutableStateOf<RomDto?>(null) }
    LaunchedEffect(romId) { details = controller.romDetails(romId) }
    val saves by controller.saves.collectAsState()
    // Load this platform's saves once so the game's own saves can be shown.
    LaunchedEffect(platform?.id) { if (platform != null && (saves.platformId != platform?.id || (saves.data == null && !saves.loading))) controller.refreshSaves() }

    OverlayPanel {
        if (game == null) {
            Text("This game is no longer in the list.", color = Romify.colors.textSecondary, modifier = Modifier.padding(24.dp))
            return@OverlayPanel
        }
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            CoverImage(
                game.coverLargeUrl ?: game.coverUrl,
                game.name,
                Modifier.width(230.dp).aspectRatio(3f / 4f),
                corner = 18.dp,
            )
            val rows = buildList<UiRow> {
                add(
                    when (game.status) {
                        GameStatus.MISSING -> ActionRow("Download · ${formatSize(game.sizeBytes)}", Icons.Rounded.CloudDownload, ActionRow.Style.Primary) { controller.primaryAction(game) }
                        GameStatus.FAILED -> ActionRow("Retry download", Icons.Rounded.Refresh, ActionRow.Style.Primary, subtitle = game.error) { controller.primaryAction(game) }
                        GameStatus.QUEUED, GameStatus.DOWNLOADING -> ActionRow("Cancel download", Icons.Rounded.StopCircle, ActionRow.Style.Destructive) { controller.primaryAction(game) }
                        GameStatus.ON_DEVICE -> ActionRow("On this device", Icons.Rounded.CheckCircle, ActionRow.Style.Normal, enabled = false) {}
                    }
                )
                if (game.status == GameStatus.DOWNLOADING || game.status == GameStatus.QUEUED) {
                    add(CustomRow("progress") {
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            LinearProgressIndicator(
                                progress = { game.progress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = Romify.colors.accent,
                                trackColor = Color.White.copy(alpha = 0.15f),
                                drawStopIndicator = {},
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (game.status == GameStatus.QUEUED) "Waiting…" else DownloadWorker.formatProgress(game.bytes, game.total),
                                color = Romify.colors.textSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    })
                }
                add(
                    ActionRow(
                        if (game.selected) "Selected" else "Select for batch download",
                        if (game.selected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    ) { controller.toggleSelection(game.id) }
                )
                add(ActionRow("Close", Icons.Rounded.Close) { controller.closeOverlay() })
                val mySaves = saves.data?.takeIf { it.platform.id == game.platformId }?.entries?.filter { it.romId == romId }
                add(HeaderRow("Saves"))
                when {
                    mySaves == null && saves.loading -> add(InfoRow("Checking saves…", key = "ds:loading"))
                    mySaves == null -> add(InfoRow(saves.error ?: "Saves not loaded", key = "ds:none"))
                    mySaves.isEmpty() -> add(InfoRow("No saves yet", "Saves show up here once you've played the game.", key = "ds:empty"))
                    else -> mySaves.forEach { e ->
                        val busy = e.key in saves.busy
                        val dir = e.suggested()
                        add(
                            ActionRow(
                                when {
                                    busy -> "Working…"
                                    dir == SaveDirection.UPLOAD -> "Upload save"
                                    dir == SaveDirection.DOWNLOAD -> "Download save"
                                    e.state == SaveMatching.State.CONFLICT -> "Keep this device's save"
                                    else -> "Save in sync"
                                },
                                when (dir) {
                                    SaveDirection.DOWNLOAD -> Icons.Rounded.CloudDownload
                                    SaveDirection.UPLOAD -> Icons.Rounded.CloudUpload
                                    null -> if (e.state == SaveMatching.State.CONFLICT) Icons.Rounded.CloudUpload else Icons.Rounded.CheckCircle
                                },
                                enabled = !busy && e.state != SaveMatching.State.SYNCED,
                                subtitle = "${e.fileName} · ${saves.failures[e.key] ?: e.stateLabel()}",
                                key = "ds:${e.key}",
                            ) { if (e.state == SaveMatching.State.CONFLICT) controller.uploadSave(e) else controller.runSuggested(e) }
                        )
                        if (e.state == SaveMatching.State.CONFLICT) {
                            add(ActionRow("Keep the server's save", Icons.Rounded.CloudDownload, enabled = !busy, key = "dsd:${e.key}") { controller.downloadSave(e) })
                        }
                    }
                }
                add(HeaderRow("Details"))
                add(InfoRow("File", game.fsName))
                add(InfoRow("Size", formatSize(game.sizeBytes)))
                platform?.let { add(InfoRow("Saved to", "${it.folder}/${if (game.multi) game.fsName + "/" else game.fsName}")) }
                val files = details?.files.orEmpty()
                if (files.size > 1) {
                    add(HeaderRow("Files (${files.size})"))
                    files.take(30).forEach { f ->
                        add(InfoRow(f.fileName, formatSize(f.fileSizeBytes), Icons.AutoMirrored.Rounded.InsertDriveFile, key = "f:${f.id}:${f.fileName}"))
                    }
                }
                val summary = details?.summary ?: game.summary
                if (!summary.isNullOrBlank()) {
                    add(HeaderRow("About"))
                    add(CustomRow("summary") {
                        Text(summary, color = Romify.colors.textSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
                    })
                }
            }
            RowsPage(
                controller = controller,
                target = PageTarget.OVERLAY,
                pageKey = "detail:$romId",
                title = null,
                rows = rows,
                onBack = null,
                header = {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        Text(game.name, style = MaterialTheme.typography.headlineSmall, color = Romify.colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        platform?.let { Text(it.name, color = Romify.colors.textSecondary, style = MaterialTheme.typography.bodyMedium) }
                    }
                },
                contentPadding = PaddingValues(0.dp),
                backHandler = { controller.closeOverlay() },
            )
        }
    }
}

@Composable
fun BoxScope.QueueOverlay(controller: AppController) {
    val downloads by controller.downloadList.collectAsState()
    OverlayPanel {
        val rows = buildList<UiRow> {
            if (downloads.isEmpty()) add(InfoRow("No downloads yet", "Press Y on a game to download it."))
            downloads.forEach { d ->
                add(CustomRow(
                    key = "dl:${d.romId}",
                    focusable = true,
                    onConfirm = { if (d.active) controller.cancel(d.romId) },
                ) { _ ->
                    Column(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, color = Romify.colors.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when (d.phase) {
                                    DownloadPhase.QUEUED -> "Queued"
                                    DownloadPhase.RUNNING -> DownloadWorker.formatProgress(d.bytes, d.total)
                                    DownloadPhase.DONE -> "Done"
                                    DownloadPhase.FAILED -> "Failed"
                                    DownloadPhase.CANCELLED -> "Cancelled"
                                },
                                color = when (d.phase) {
                                    DownloadPhase.DONE -> Romify.colors.success
                                    DownloadPhase.FAILED -> Romify.colors.danger
                                    else -> Romify.colors.textSecondary
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (d.phase == DownloadPhase.RUNNING) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { d.progress },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                color = Romify.colors.accent,
                                trackColor = Color.White.copy(alpha = 0.15f),
                                drawStopIndicator = {},
                            )
                        }
                        d.error?.let { Text(it, color = Romify.colors.danger, style = MaterialTheme.typography.bodySmall) }
                        if (d.active) Text("A to cancel", color = Romify.colors.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                })
            }
            add(HeaderRow("Actions"))
            add(ActionRow("Cancel all", Icons.Rounded.StopCircle, ActionRow.Style.Destructive, enabled = downloads.any { it.active }) { controller.cancelAllDownloads() })
            add(ActionRow("Clear finished", Icons.Rounded.DeleteSweep) { controller.clearFinishedDownloads() })
            add(ActionRow("Close", Icons.Rounded.Close) { controller.closeOverlay() })
        }
        RowsPage(
            controller = controller,
            target = PageTarget.OVERLAY,
            pageKey = "queue",
            title = "Downloads",
            rows = rows,
            onBack = { controller.closeOverlay() },
        )
    }
}
