package dev.spectrathefox.romify.ui.state

import dev.spectrathefox.romify.input.GamepadAction

enum class Pane { PLATFORMS, GAMES }

enum class GameStatus { ON_DEVICE, MISSING, QUEUED, DOWNLOADING, FAILED }

data class PlatformUi(
    val id: Int,
    val name: String,
    val slug: String,
    val fsSlug: String,
    val folder: String,
    val total: Int,
    val onDevice: Int,
    val folderExists: Boolean,
    val iconUrls: List<String>,
) {
    val missing get() = (total - onDevice).coerceAtLeast(0)
}

data class GameUi(
    val id: Int,
    val platformId: Int,
    val name: String,
    val fsName: String,
    val sizeBytes: Long,
    val coverUrl: String?,
    val coverLargeUrl: String?,
    val multi: Boolean,
    val status: GameStatus,
    val progress: Float = 0f,
    val bytes: Long = 0,
    val total: Long = 0,
    val error: String? = null,
    val selected: Boolean = false,
    val summary: String? = null,
)

sealed interface SettingsRoute {
    val title: String

    data object Home : SettingsRoute { override val title = "Settings" }
    data object Servers : SettingsRoute { override val title = "RomM servers" }
    data class ServerDetail(val serverId: String) : SettingsRoute { override val title = "Server" }
    data class ServerEditor(val serverId: String?) : SettingsRoute {
        override val title = if (serverId == null) "Add server" else "Edit server"
    }
    data object Folders : SettingsRoute { override val title = "ROM folders" }
    data class FolderEdit(val fsSlug: String, val platformName: String) : SettingsRoute { override val title = platformName }
    data object Appearance : SettingsRoute { override val title = "Appearance" }
    data object CustomAccent : SettingsRoute { override val title = "Custom accent" }
    data object Library : SettingsRoute { override val title = "Library" }
    data object Display : SettingsRoute { override val title = "Screens" }
    data object Controller : SettingsRoute { override val title = "Controller" }
    data object Downloads : SettingsRoute { override val title = "Downloads" }
    data object About : SettingsRoute { override val title = "About" }
}

sealed interface LibraryOverlay {
    data class GameDetail(val romId: Int) : LibraryOverlay
    data object Queue : LibraryOverlay
}

/** Where gamepad input for a "rows" page (settings, dialogs, onboarding) is delivered. */
enum class PageTarget { SETTINGS, OVERLAY, ONBOARDING }

data class NavState(
    val pane: Pane = Pane.PLATFORMS,
    val platformIndex: Int = 0,
    val gameIndex: Int = 0,
    val settingsStack: List<SettingsRoute> = emptyList(),
    val overlay: LibraryOverlay? = null,
    val selection: Set<Int> = emptySet(),
    val search: String = "",
)

data class Toast(val message: String, val id: Long = System.nanoTime())

/** A small hint shown in the footer: which button does what. */
data class ButtonHint(val button: String, val label: String)

val directionalActions = setOf(GamepadAction.UP, GamepadAction.DOWN, GamepadAction.LEFT, GamepadAction.RIGHT)
