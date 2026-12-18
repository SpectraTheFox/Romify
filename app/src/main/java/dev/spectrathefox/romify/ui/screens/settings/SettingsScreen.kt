package dev.spectrathefox.romify.ui.screens.settings

import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.FolderOpen
import dev.spectrathefox.romify.data.saves.FoundFolder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.BuildConfig
import dev.spectrathefox.romify.data.api.ConnectionState
import dev.spectrathefox.romify.data.api.ConnectionTest
import dev.spectrathefox.romify.data.local.FolderMapping
import dev.spectrathefox.romify.data.local.SafTree
import dev.spectrathefox.romify.data.settings.AppSettings
import dev.spectrathefox.romify.data.settings.BackgroundStyle
import dev.spectrathefox.romify.data.settings.GlassQuality
import dev.spectrathefox.romify.data.settings.ConnectionPreference
import dev.spectrathefox.romify.data.settings.DisplayMode
import dev.spectrathefox.romify.data.settings.GlassSettings
import dev.spectrathefox.romify.data.settings.SortOrder
import dev.spectrathefox.romify.data.settings.ViewMode
import dev.spectrathefox.romify.input.ControllerMapping
import dev.spectrathefox.romify.input.GamepadAction
import dev.spectrathefox.romify.ui.components.GlassPill
import dev.spectrathefox.romify.ui.glass.GlassSurface
import dev.spectrathefox.romify.ui.rows.ActionRow
import dev.spectrathefox.romify.ui.rows.ChoiceRow
import dev.spectrathefox.romify.ui.rows.CustomRow
import dev.spectrathefox.romify.ui.rows.HeaderRow
import dev.spectrathefox.romify.ui.rows.InfoRow
import dev.spectrathefox.romify.ui.rows.NavRow
import dev.spectrathefox.romify.ui.rows.RowsPage
import dev.spectrathefox.romify.ui.rows.SliderRow
import dev.spectrathefox.romify.ui.rows.SwatchRow
import dev.spectrathefox.romify.ui.rows.TextRow
import dev.spectrathefox.romify.ui.rows.ToggleRow
import dev.spectrathefox.romify.ui.rows.UiRow
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.PageTarget
import dev.spectrathefox.romify.ui.state.SettingsRoute
import dev.spectrathefox.romify.ui.theme.Accents
import dev.spectrathefox.romify.ui.theme.Romify
import dev.spectrathefox.romify.ui.theme.parseHexColor
import dev.spectrathefox.romify.ui.theme.toHex
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(controller: AppController) {
    val nav by controller.nav.collectAsState()
    val route = nav.settingsStack.lastOrNull() ?: return
    val settings by controller.settings.collectAsState()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri?.let(controller::setRomRoot)
    }
    val pickFolder = { folderPicker.launch(settings.romRootUri?.let(Uri::parse)) }
    val context = LocalContext.current
    var saveFolderFor by remember { mutableStateOf<String?>(null) }
    val saveFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val slug = saveFolderFor
        if (uri != null && slug != null) controller.addSaveFolder(slug, uri)
        saveFolderFor = null
    }
    val pickSaveFolder = { fsSlug: String -> saveFolderFor = fsSlug; saveFolderPicker.launch(null) }
    val openAllFilesAccess: () -> Unit = { runCatching { context.startActivity(controller.allFilesAccessIntent()) } }

    val rows: List<UiRow> = when (route) {
        SettingsRoute.Home -> homeRows(controller, settings)
        SettingsRoute.Servers -> serversRows(controller, settings)
        is SettingsRoute.ServerDetail -> serverDetailRows(controller, settings, route.serverId)
        is SettingsRoute.ServerEditor -> serverEditorRows(controller, settings, route.serverId)
        SettingsRoute.Folders -> foldersRows(controller, settings, pickFolder)
        is SettingsRoute.FolderEdit -> folderEditRows(controller, settings, route)
        SettingsRoute.Appearance -> appearanceRows(controller, settings)
        SettingsRoute.CustomAccent -> customAccentRows(controller, settings)
        SettingsRoute.Library -> libraryRows(controller, settings)
        SettingsRoute.Display -> displayRows(controller, settings)
        SettingsRoute.Controller -> controllerRows(controller, settings)
        SettingsRoute.Downloads -> downloadRows(controller, settings)
        SettingsRoute.About -> aboutRows(controller)
        SettingsRoute.Saves -> savesRows(controller, settings, openAllFilesAccess)
        is SettingsRoute.SaveFolders -> saveFolderRows(controller, settings, route, pickSaveFolder)
    }
    RowsPage(
        controller = controller,
        target = PageTarget.SETTINGS,
        pageKey = route.toString(),
        title = route.title,
        rows = rows,
        onBack = { controller.popSettings() },
    )
}

// ------------------------------------------------------------------- home

private fun homeRows(controller: AppController, s: AppSettings): List<UiRow> = listOf(
    NavRow("RomM servers", s.activeServer?.let { "${it.name} · ${it.username}" } ?: "Not connected", Icons.Rounded.Dns) {
        controller.pushSettings(SettingsRoute.Servers)
    },
    NavRow("ROM folders", SafTree.describe(s.romRootUri?.let(Uri::parse)), Icons.Rounded.Folder) {
        controller.pushSettings(SettingsRoute.Folders)
    },
    NavRow("Save sync", "Save folders for each platform", Icons.Rounded.Save) {
        controller.pushSettings(SettingsRoute.Saves)
    },
    NavRow("Appearance", "Glass, accent colour, background", Icons.Rounded.Palette) {
        controller.pushSettings(SettingsRoute.Appearance)
    },
    NavRow("Library", "View, sorting, grid size", Icons.Rounded.ViewModule) {
        controller.pushSettings(SettingsRoute.Library)
    },
    NavRow("Screens", "Dual / single screen, swap", Icons.Rounded.Splitscreen) {
        controller.pushSettings(SettingsRoute.Display)
    },
    NavRow("Controller", "Button mapping, stick, repeat", Icons.Rounded.Gamepad) {
        controller.pushSettings(SettingsRoute.Controller)
    },
    NavRow("Downloads", "Parallel downloads, extraction", Icons.Rounded.Download) {
        controller.pushSettings(SettingsRoute.Downloads)
    },
    NavRow("About", "Romify ${BuildConfig.VERSION_NAME}", Icons.Rounded.Info) {
        controller.pushSettings(SettingsRoute.About)
    },
    ActionRow("Swap screens", Icons.Rounded.SwapVert) { controller.swapScreens() },
)

// ------------------------------------------------------------------- servers

private fun serversRows(controller: AppController, s: AppSettings): List<UiRow> = buildList {
    s.servers.forEach { server ->
        val active = server.id == s.activeServer?.id
        add(
            NavRow(
                server.name,
                buildString {
                    append(server.localUrl.ifBlank { "—" })
                    if (server.externalUrl.isNotBlank()) append(" · ").append(server.externalUrl)
                },
                Icons.Rounded.Dns,
                checked = active,
                key = "srv:${server.id}",
            ) { controller.pushSettings(SettingsRoute.ServerDetail(server.id)) }
        )
    }
    add(ActionRow("Add server", Icons.Rounded.Add) { controller.pushSettings(SettingsRoute.ServerEditor(null)) })
}

@Composable
private fun serverDetailRows(controller: AppController, s: AppSettings, serverId: String): List<UiRow> {
    val server = s.servers.firstOrNull { it.id == serverId } ?: return listOf(InfoRow("Server not found"))
    val connection by controller.connection.collectAsState()
    val scope = rememberCoroutineScope()
    var testing by remember(serverId) { mutableStateOf(false) }
    var test by remember(serverId) { mutableStateOf<ConnectionTest?>(null) }
    var confirmDelete by remember(serverId) { mutableStateOf(false) }
    val active = server.id == s.activeServer?.id
    val colors = Romify.colors

    return buildList {
        add(InfoRow(server.name, "Signed in as ${server.username}", Icons.Rounded.Dns))
        if (active) {
            val status = when (val c = connection) {
                is ConnectionState.Connected -> "Connected via ${c.baseUrl}${c.version?.let { " · RomM $it" } ?: ""}"
                is ConnectionState.Connecting -> "Connecting…"
                is ConnectionState.Failed -> c.message
                ConnectionState.NoServer -> "Not connected"
            }
            add(InfoRow("Active server", status, Icons.Rounded.CheckCircle, tint = if (connection is ConnectionState.Connected) colors.success else colors.warning))
        } else {
            add(ActionRow("Use this server", Icons.Rounded.CheckCircle, ActionRow.Style.Primary) {
                controller.switchServer(server.id)
                controller.popSettings()
            })
        }
        add(ActionRow(if (testing) "Testing…" else "Test connection", Icons.Rounded.NetworkCheck, enabled = !testing) {
            testing = true
            scope.launch {
                test = controller.testServer(server, null)
                testing = false
            }
        })
        test?.let { t ->
            fun mark(ok: Boolean?) = when (ok) { true -> "reachable"; false -> "not reachable"; null -> "not set" }
            add(InfoRow("Local address", "${server.localUrl.ifBlank { "—" }} · ${mark(t.localReachable)}", tint = if (t.localReachable == true) colors.success else null))
            add(InfoRow("External address", "${server.externalUrl.ifBlank { "—" }} · ${mark(t.externalReachable)}", tint = if (t.externalReachable == true) colors.success else null))
            add(InfoRow(if (t.loginError == null) "Login OK" else "Login failed", t.loginError, if (t.loginError == null) Icons.Rounded.CheckCircle else Icons.Rounded.Error, tint = if (t.loginError == null) colors.success else colors.danger))
        }
        add(NavRow("Edit", "Addresses, username, password", Icons.Rounded.Edit) { controller.pushSettings(SettingsRoute.ServerEditor(server.id)) })
        add(ActionRow(if (confirmDelete) "Press again to remove ${server.name}" else "Remove server", Icons.Rounded.Delete, ActionRow.Style.Destructive) {
            if (confirmDelete) controller.deleteServer(server.id) else confirmDelete = true
        })
    }
}

@Composable
private fun serverEditorRows(controller: AppController, s: AppSettings, serverId: String?): List<UiRow> {
    val existing = s.servers.firstOrNull { it.id == serverId }
    var name by remember(serverId) { mutableStateOf(existing?.name.orEmpty()) }
    var local by remember(serverId) { mutableStateOf(existing?.localUrl.orEmpty()) }
    var external by remember(serverId) { mutableStateOf(existing?.externalUrl.orEmpty()) }
    var user by remember(serverId) { mutableStateOf(existing?.username.orEmpty()) }
    var password by remember(serverId) { mutableStateOf("") }
    var pref by remember(serverId) { mutableStateOf(existing?.preference ?: ConnectionPreference.AUTO) }
    var activate by remember(serverId) { mutableStateOf(existing == null || existing.id == s.activeServer?.id) }
    var busy by remember(serverId) { mutableStateOf(false) }
    var error by remember(serverId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    return buildList {
        add(TextRow("Name", name, "Home server") { name = it })
        add(HeaderRow("Addresses"))
        add(TextRow("Local address (LAN IP and port)", local, "192.168.1.20:8080", keyboard = KeyboardType.Uri) { local = it })
        add(TextRow("External address or domain (optional)", external, "https://romm.example.com", keyboard = KeyboardType.Uri) { external = it })
        add(ChoiceRow("Connect using", listOf("Auto", "Local only", "External only"), pref.ordinal) { pref = ConnectionPreference.entries[it] })
        add(InfoRow("Auto tries the local address first and falls back to the external one when you're away from home."))
        add(HeaderRow("Account"))
        add(TextRow("Username", user, "admin") { user = it })
        add(TextRow(if (existing != null) "Password (leave blank to keep)" else "Password", password, "••••••••", password = true) { password = it })
        if (existing != null && existing.id != s.activeServer?.id) {
            add(ToggleRow("Make this the active server", activate) { activate = it })
        }
        error?.let { add(InfoRow("Couldn't save", it, Icons.Rounded.Error, tint = Romify.colors.danger)) }
        add(ActionRow(if (busy) "Connecting…" else "Save", Icons.Rounded.Save, ActionRow.Style.Primary, enabled = !busy) {
            busy = true
            error = null
            scope.launch {
                val err = controller.saveServer(
                    existingId = existing?.id,
                    name = name, localUrl = local, externalUrl = external, username = user,
                    password = password.ifEmpty { null }, preference = pref, activate = activate,
                )
                busy = false
                if (err == null) controller.popSettings() else error = err
            }
        })
    }
}

// ------------------------------------------------------------------- folders

@Composable
private fun foldersRows(controller: AppController, s: AppSettings, pickFolder: () -> Unit): List<UiRow> {
    val platforms by controller.platforms.collectAsState()
    val scanning by controller.scanning.collectAsState()
    val rootError by controller.rootError.collectAsState()
    val root = SafTree.describe(s.romRootUri?.let(Uri::parse))
    return buildList {
        add(NavRow("ROM folder", root, Icons.Rounded.Folder, trailing = "Change") { pickFolder() })
        rootError?.let { add(InfoRow(it, icon = Icons.Rounded.Error, tint = Romify.colors.danger)) }
        add(ActionRow(if (scanning) "Scanning…" else "Rescan device", Icons.Rounded.Refresh, enabled = !scanning) { controller.rescan() })
        add(InfoRow("Each platform uses a sub-folder named after RomM's folder for it. Change one if your emulator setup uses a different name (e.g. \"psx\" instead of \"ps\"). Nested paths like \"Nintendo/SNES\" work too."))
        add(HeaderRow("Platform folders"))
        platforms.forEach { p ->
            add(
                NavRow(
                    p.name,
                    "$root/${p.folder}" + if (!p.folderExists && s.romRootUri != null) " · will be created" else "",
                    trailing = if (p.folder != p.fsSlug) "custom" else null,
                    key = "pf:${p.id}",
                ) { controller.pushSettings(SettingsRoute.FolderEdit(p.fsSlug, p.name)) }
            )
        }
    }
}

@Composable
private fun folderEditRows(controller: AppController, s: AppSettings, route: SettingsRoute.FolderEdit): List<UiRow> {
    var text by remember(route) { mutableStateOf(FolderMapping.folderFor(route.fsSlug, s.folderOverrides)) }
    return listOf(
        TextRow("Folder name under your ROM folder", text, route.fsSlug) { text = it },
        InfoRow("RomM's default", route.fsSlug),
        ActionRow("Save", Icons.Rounded.Save, ActionRow.Style.Primary) {
            controller.setFolderOverride(route.fsSlug, text)
            controller.popSettings()
        },
        ActionRow("Use default (${route.fsSlug})", Icons.Rounded.RestartAlt) {
            controller.setFolderOverride(route.fsSlug, null)
            controller.popSettings()
        },
    )
}

// ------------------------------------------------------------------- saves

@Composable
private fun savesRows(controller: AppController, s: AppSettings, openAllFilesAccess: () -> Unit): List<UiRow> {
    val platforms by controller.platforms.collectAsState()
    val found by controller.saveFolders.collectAsState()
    val searching by controller.searchingSaves.collectAsState()
    val access by controller.allFilesAccess.collectAsState()
    LaunchedEffect(Unit) { controller.searchSaveFolders() }
    return buildList {
        add(InfoRow("Romify matches save files to games by name and syncs them with RomM. Open a platform's saves from the save button on the bottom screen."))
        if (access) {
            add(InfoRow("All files access is on", "RetroArch and other shared save folders are searched automatically.", Icons.Rounded.CheckCircle, Romify.colors.success))
        } else {
            add(ActionRow(
                "Allow all files access",
                Icons.Rounded.FolderOpen,
                ActionRow.Style.Primary,
                subtitle = "Lets Romify find saves in RetroArch and other emulator folders on its own. Without it, only ROM folders and folders you add are searched.",
            ) { openAllFilesAccess() })
        }
        add(ActionRow(if (searching) "Searching…" else "Search for save folders", Icons.Rounded.Search, enabled = !searching) { controller.searchSaveFolders() })
        add(ToggleRow("Back up before downloading", s.saves.backupBeforeDownload, subtitle = "Keeps the save a download replaces, in Romify's own folder") { v ->
            controller.updateSettings { it.copy(saves = it.saves.copy(backupBeforeDownload = v)) }
        })
        add(HeaderRow("Platforms"))
        platforms.forEach { p ->
            val folders = found[p.id]
            val count = folders?.sumOf { it.saves } ?: 0
            add(NavRow(
                p.name,
                when {
                    folders == null -> if (searching) "Searching…" else "Not searched yet"
                    folders.isEmpty() -> "No save folder found"
                    else -> "$count save${if (count == 1) "" else "s"} · " + folders.joinToString(", ") { it.folder.label.substringAfterLast('/') }
                },
                trailing = if (s.saves.customFolders[p.fsSlug].isNullOrEmpty()) null else "custom",
                key = "sp:${p.id}",
            ) { controller.pushSettings(SettingsRoute.SaveFolders(p.id, p.name)) })
        }
        add(InfoRow(
            "Can't find an emulator's saves?",
            "Android doesn't let other apps into Android/data, where some emulators (e.g. DuckStation, Dolphin) keep saves by default. Point the emulator at a folder outside it, then add that folder here.",
        ))
    }
}

@Composable
private fun saveFolderRows(controller: AppController, s: AppSettings, route: SettingsRoute.SaveFolders, pickSaveFolder: (String) -> Unit): List<UiRow> {
    val platforms by controller.platforms.collectAsState()
    val found by controller.saveFolders.collectAsState()
    val searching by controller.searchingSaves.collectAsState()
    val platform = platforms.firstOrNull { it.id == route.platformId } ?: return listOf(InfoRow("This platform is no longer on the server."))
    val folders = found[platform.id].orEmpty()
    val custom = s.saves.customFolders[platform.fsSlug].orEmpty()
    return buildList {
        add(HeaderRow("Folders"))
        if (folders.isEmpty()) add(InfoRow(if (searching) "Searching…" else "No save folder found", "Add the folder your emulator saves to."))
        folders.forEach { f ->
            val isCustom = f.folder.id in custom
            val subtitle = "${f.saves} save${if (f.saves == 1) "" else "s"} · " + when (f.source) {
                FoundFolder.Source.ROM_FOLDER -> "next to the ROMs"
                FoundFolder.Source.RETROARCH -> "RetroArch"
                FoundFolder.Source.KNOWN -> "emulator folder"
                FoundFolder.Source.CUSTOM -> "added by you"
            }
            if (isCustom) add(NavRow(f.folder.label, subtitle, Icons.Rounded.Folder, trailing = "Remove", key = "sf:${f.folder.id}") { controller.removeSaveFolder(platform.fsSlug, f.folder.id) })
            else add(InfoRow(f.folder.label, subtitle, Icons.Rounded.Folder, key = "sf:${f.folder.id}"))
        }
        add(ActionRow("Add a folder…", Icons.Rounded.Add) { pickSaveFolder(platform.fsSlug) })
        if (folders.isNotEmpty()) {
            val chosen = s.saves.downloadTarget[platform.fsSlug]
            val options = listOf("Automatic") + folders.map { it.folder.label.substringAfterLast('/') }
            val index = folders.indexOfFirst { it.folder.id == chosen }.let { if (it < 0) 0 else it + 1 }
            add(ChoiceRow("New saves from the server go to", options, index) { i ->
                controller.setSaveDownloadTarget(platform.fsSlug, if (i == 0) null else folders[i - 1].folder.id)
            })
            add(InfoRow("Automatic picks the folder that already has the most saves for this platform."))
        }
    }
}

// ------------------------------------------------------------------- appearance

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

private fun appearanceRows(controller: AppController, s: AppSettings): List<UiRow> {
    val g = s.glass
    fun setGlass(t: (GlassSettings) -> GlassSettings) = controller.updateSettings { it.copy(glass = t(it.glass)) }
    val presetIndex = GlassSettings.presets.indexOfFirst { it.second == g }
    val presetNames = GlassSettings.presets.map { it.first } + if (presetIndex < 0) listOf("Custom") else emptyList()
    val accentIndex = if (s.accent.builtInIndex in Accents.builtIn.indices) s.accent.builtInIndex else Accents.builtIn.size

    return listOf(
        CustomRow("preview") { GlassPreview() },
        HeaderRow("Glass"),
        ChoiceRow("Quality", listOf("Full", "Lite"), s.glassQuality.ordinal) { i ->
            controller.updateSettings { it.copy(glassQuality = GlassQuality.entries[i]) }
        },
        ChoiceRow("Preset", presetNames, if (presetIndex < 0) presetNames.lastIndex else presetIndex) { i ->
            GlassSettings.presets.getOrNull(i)?.let { (_, preset) -> setGlass { preset.copy(cornerRadius = it.cornerRadius, borderWidth = it.borderWidth) } }
        },
        SliderRow("Refraction", g.refraction, 0f..1f, 0.05f, format = ::pct) { v -> setGlass { it.copy(refraction = v) } },
        SliderRow("Edge depth", g.edgeDepth, 0.05f..1f, 0.05f, format = ::pct) { v -> setGlass { it.copy(edgeDepth = v) } },
        SliderRow("Blur", g.blur, 0f..40f, 1f, format = { "${it.roundToInt()} dp" }) { v -> setGlass { it.copy(blur = v) } },
        SliderRow("Opacity", g.opacity, 0f..1f, 0.02f, format = ::pct) { v -> setGlass { it.copy(opacity = v) } },
        SliderRow("Tint", g.tint, 0f..1f, 0.05f, format = ::pct) { v -> setGlass { it.copy(tint = v) } },
        SliderRow("Highlight", g.highlight, 0f..1f, 0.05f, format = ::pct) { v -> setGlass { it.copy(highlight = v) } },
        SliderRow("Dispersion", g.dispersion, 0f..1f, 0.05f, format = ::pct) { v -> setGlass { it.copy(dispersion = v) } },
        SliderRow("Corner radius", g.cornerRadius, 0f..40f, 1f, format = { "${it.roundToInt()} dp" }) { v -> setGlass { it.copy(cornerRadius = v) } },
        SliderRow("Border", g.borderWidth, 0f..3f, 0.1f, format = { "%.1f dp".format(it) }) { v -> setGlass { it.copy(borderWidth = v) } },
        HeaderRow("Accent colour"),
        SwatchRow(
            colors = Accents.builtIn.map { it.color },
            selected = accentIndex,
            customColor = Color(s.accent.custom.toInt()),
        ) { i ->
            if (i < Accents.builtIn.size) controller.updateSettings { it.copy(accent = it.accent.copy(builtInIndex = i)) }
            else controller.updateSettings { it.copy(accent = it.accent.copy(builtInIndex = -1)) }
        },
        NavRow(
            "Custom accent",
            if (accentIndex == Accents.builtIn.size) Color(s.accent.custom.toInt()).toHex() else Accents.builtIn[accentIndex].name,
            Icons.Rounded.Palette,
        ) { controller.pushSettings(SettingsRoute.CustomAccent) },
        HeaderRow("Background"),
        ChoiceRow("Style", listOf("Aurora", "Game art", "Solid"), s.background.style.ordinal) { i ->
            controller.updateSettings { it.copy(background = it.background.copy(style = BackgroundStyle.entries[i])) }
        },
        SliderRow("Dim", s.background.dim, 0f..0.9f, 0.05f, format = ::pct) { v ->
            controller.updateSettings { it.copy(background = it.background.copy(dim = v)) }
        },
        ChoiceRow("Animation", ANIMATION_RATES.map { it.second }, animationIndex(s.background)) { i ->
            val fps = ANIMATION_RATES[i].first
            controller.updateSettings {
                it.copy(background = it.background.copy(animate = fps > 0, frameRate = if (fps > 0) fps else it.background.frameRate))
            }
        },
        ToggleRow("Pause animation when idle", s.background.pauseWhenIdle) { v ->
            controller.updateSettings { it.copy(background = it.background.copy(pauseWhenIdle = v)) }
        },
        ActionRow("Reset appearance", Icons.Rounded.RestartAlt, ActionRow.Style.Destructive) {
            controller.updateSettings { it.copy(glass = GlassSettings(), glassQuality = GlassQuality.FULL, accent = dev.spectrathefox.romify.data.settings.AccentSetting(), background = dev.spectrathefox.romify.data.settings.BackgroundSettings()) }
        },
    )
}

private val ANIMATION_RATES = listOf(0 to "Off", 15 to "15 fps", 30 to "30 fps", 60 to "60 fps")

private fun animationIndex(b: dev.spectrathefox.romify.data.settings.BackgroundSettings): Int =
    if (!b.animate) 0 else ANIMATION_RATES.indexOfFirst { it.first == b.frameRate }.takeIf { it > 0 } ?: 2

@Composable
private fun GlassPreview() {
    val colors = Romify.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassSurface(Modifier.weight(1f).height(110.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Liquid glass", color = colors.text, style = MaterialTheme.typography.titleLarge)
                Text("Changes apply to every screen live.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.background(colors.accent, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Text("Accent", color = colors.onAccent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        GlassPill(selected = true) { Text("Pill", color = colors.text) }
    }
}

@Composable
private fun customAccentRows(controller: AppController, s: AppSettings): List<UiRow> {
    val current = if (s.accent.builtInIndex in Accents.builtIn.indices) Accents.builtIn[s.accent.builtInIndex].color else Color(s.accent.custom.toInt())
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(current.toArgb(), it) }
    var hex by remember { mutableStateOf(current.toHex()) }
    LaunchedEffect(current) { if (parseHexColor(hex) != current) hex = current.toHex() }
    fun apply(c: Color) = controller.updateSettings {
        it.copy(accent = it.accent.copy(builtInIndex = -1, custom = c.toArgb().toLong() and 0xFFFFFFFFL))
    }
    fun set(h: Float = hsv[0], sat: Float = hsv[1], v: Float = hsv[2]) = apply(Color(android.graphics.Color.HSVToColor(floatArrayOf(h, sat, v))))
    return listOf(
        CustomRow("swatch") {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).background(current, RoundedCornerShape(16.dp)))
                Spacer(Modifier.width(14.dp))
                Text(current.toHex(), color = Romify.colors.text, style = MaterialTheme.typography.headlineSmall)
            }
        },
        SliderRow("Hue", hsv[0], 0f..360f, 5f, format = { "${it.roundToInt()}°" }) { set(h = it) },
        SliderRow("Saturation", hsv[1], 0f..1f, 0.05f, format = ::pct) { set(sat = it) },
        SliderRow("Brightness", hsv[2], 0.2f..1f, 0.05f, format = ::pct) { set(v = it) },
        TextRow("Hex code", hex, "#0A84FF", key = "hex") { text ->
            hex = text
            parseHexColor(text)?.let(::apply)
        },
    )
}

// ------------------------------------------------------------------- library / display

private fun libraryRows(controller: AppController, s: AppSettings): List<UiRow> = listOf(
    ChoiceRow("View", listOf("List", "Grid"), s.library.viewMode.ordinal) { i ->
        controller.updateSettings { it.copy(library = it.library.copy(viewMode = ViewMode.entries[i])) }
    },
    SliderRow("Grid columns", s.library.gridColumns.toFloat(), 3f..9f, 1f, snap = true, format = { it.roundToInt().toString() }) { v ->
        controller.updateSettings { it.copy(library = it.library.copy(gridColumns = v.roundToInt())) }
    },
    ChoiceRow("Sort by", listOf("Name", "Size", "Newest"), s.library.sort.ordinal) { i ->
        controller.updateSettings { it.copy(library = it.library.copy(sort = SortOrder.entries[i])) }
    },
    ToggleRow("Show file names", s.library.showFileNames, "Show the ROM file name instead of the game title") { v ->
        controller.updateSettings { it.copy(library = it.library.copy(showFileNames = v)) }
    },
)

@Composable
private fun displayRows(controller: AppController, s: AppSettings): List<UiRow> {
    val count by controller.displayCount.collectAsState()
    val layout by controller.layout.collectAsState()
    return buildList {
        add(InfoRow("Screens detected: $count", if (layout.dual) "Using both screens" else "Using one screen"))
        add(ChoiceRow("Mode", listOf("Auto", "Dual screen", "Single screen"), s.display.mode.ordinal) { i ->
            controller.setDisplayMode(DisplayMode.entries[i])
        })
        add(ToggleRow("Swap screens", s.display.swapScreens, "Show the library on the bottom screen and controls on the top") {
            controller.updateSettings { st -> st.copy(display = st.display.copy(swapScreens = it)) }
        })
        add(InfoRow("Single-screen mode puts the platforms on the left and the games on the right. Auto uses both screens whenever a second one is on."))
        add(HeaderRow("Displays"))
        controller.describeDisplays().forEach { add(InfoRow(it, key = "d:$it")) }
    }
}

// ------------------------------------------------------------------- controller

private fun controllerRows(controller: AppController, s: AppSettings): List<UiRow> = buildList {
    val c = s.controller
    add(ToggleRow("Swap A and B", c.swapAB, "Nintendo-style: right face button confirms") { v ->
        controller.updateSettings { it.copy(controller = it.controller.copy(swapAB = v)) }
    })
    add(SliderRow("Stick dead zone", c.stickDeadzone, 0.1f..0.9f, 0.05f, format = ::pct) { v ->
        controller.updateSettings { it.copy(controller = it.controller.copy(stickDeadzone = v)) }
    })
    add(SliderRow("Repeat delay", c.repeatDelayMs.toFloat(), 150f..800f, 10f, format = { "${it.roundToInt()} ms" }) { v ->
        controller.updateSettings { it.copy(controller = it.controller.copy(repeatDelayMs = v.roundToInt())) }
    })
    add(SliderRow("Repeat speed", c.repeatRateMs.toFloat(), 30f..250f, 5f, format = { "${it.roundToInt()} ms" }) { v ->
        controller.updateSettings { it.copy(controller = it.controller.copy(repeatRateMs = v.roundToInt())) }
    })
    add(HeaderRow("Buttons"))
    add(InfoRow("Choose an action, then press the button you want for it."))
    GamepadAction.entries.filter { it.rebindable }.forEach { action ->
        val key = ControllerMapping.bindingFor(action, c.bindings)
        add(NavRow(action.label, trailing = ControllerMapping.keyName(key), key = "bind:${action.name}") {
            controller.startRebind(action)
        })
    }
    add(ActionRow("Reset to defaults", Icons.Rounded.RestartAlt, ActionRow.Style.Destructive) {
        controller.updateSettings { it.copy(controller = dev.spectrathefox.romify.data.settings.ControllerSettings()) }
    })
}

// ------------------------------------------------------------------- downloads / about

private fun downloadRows(controller: AppController, s: AppSettings): List<UiRow> = listOf(
    SliderRow("Parallel downloads", s.downloads.concurrent.toFloat(), 1f..6f, 1f, snap = true, format = { it.roundToInt().toString() }) { v ->
        controller.updateSettings { it.copy(downloads = it.downloads.copy(concurrent = v.roundToInt())) }
    },
    ToggleRow("Extract multi-file games", s.downloads.extractMultiFileZips, "Unzip games with several files into their own folder") { v ->
        controller.updateSettings { it.copy(downloads = it.downloads.copy(extractMultiFileZips = v)) }
    },
    ToggleRow("Overwrite existing files", s.downloads.overwriteExisting) { v ->
        controller.updateSettings { it.copy(downloads = it.downloads.copy(overwriteExisting = v)) }
    },
    ActionRow("Show download queue", Icons.Rounded.Download) {
        controller.closeSettings()
        controller.openQueue()
    },
    ActionRow("Clear finished downloads", Icons.Rounded.Delete) { controller.clearFinishedDownloads() },
)

@Composable
private fun aboutRows(controller: AppController): List<UiRow> {
    val connection by controller.connection.collectAsState()
    val platforms by controller.platforms.collectAsState()
    return listOf(
        InfoRow("Romify", "Version ${BuildConfig.VERSION_NAME} · a RomM client for dual-screen handhelds"),
        InfoRow("Server", (connection as? ConnectionState.Connected)?.let { "RomM ${it.version ?: "?"} at ${it.baseUrl}" } ?: "Not connected"),
        InfoRow("Library", "${platforms.size} platforms · ${platforms.sumOf { it.total }} games · ${platforms.sumOf { it.onDevice }} on this device"),
        ActionRow("Re-sync library now", Icons.Rounded.Refresh) { controller.refresh() },
    )
}
