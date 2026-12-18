package dev.spectrathefox.romify.data.settings

import dev.spectrathefox.romify.input.GamepadAction
import kotlinx.serialization.Serializable

/** Everything the user can configure. Persisted as one JSON document in DataStore. */
@Serializable
data class AppSettings(
    val servers: List<ServerProfile> = emptyList(),
    val activeServerId: String? = null,
    val onboardingDone: Boolean = false,
    /** Tree URI from the system folder picker. */
    val romRootUri: String? = null,
    /** Platform fs_slug -> sub-folder name under the ROM root. */
    val folderOverrides: Map<String, String> = emptyMap(),
    val glass: GlassSettings = GlassSettings(),
    val glassQuality: GlassQuality = GlassQuality.FULL,
    val accent: AccentSetting = AccentSetting(),
    val background: BackgroundSettings = BackgroundSettings(),
    val library: LibrarySettings = LibrarySettings(),
    val display: DisplaySettings = DisplaySettings(),
    val controller: ControllerSettings = ControllerSettings(),
    val downloads: DownloadSettings = DownloadSettings(),
    val saves: SaveSettings = SaveSettings(),
) {
    val activeServer: ServerProfile? get() = servers.firstOrNull { it.id == activeServerId } ?: servers.firstOrNull()
}

@Serializable
enum class ConnectionPreference { AUTO, LOCAL, EXTERNAL }

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val localUrl: String,
    val externalUrl: String = "",
    val username: String,
    val preference: ConnectionPreference = ConnectionPreference.AUTO,
)

@Serializable
data class GlassSettings(
    /** How strongly the edge bends the backdrop, in px at 1x scale. */
    val refraction: Float = 0.55f,
    /** Width of the curved bezel, as a fraction of the shorter side. */
    val edgeDepth: Float = 0.35f,
    /** Backdrop blur radius in dp. */
    val blur: Float = 14f,
    /** Opacity of the tint fill (0 = clear, 1 = solid). */
    val opacity: Float = 0.18f,
    /** How much of the accent colour is mixed into the tint. */
    val tint: Float = 0.25f,
    /** Rim + specular highlight strength. */
    val highlight: Float = 0.6f,
    /** Chromatic dispersion at the edges. */
    val dispersion: Float = 0.25f,
    val cornerRadius: Float = 22f,
    val borderWidth: Float = 1.2f,
) {
    companion object {
        val Clear = GlassSettings(refraction = 0.75f, edgeDepth = 0.4f, blur = 4f, opacity = 0.06f, tint = 0.1f, highlight = 0.75f, dispersion = 0.4f)
        val Frosted = GlassSettings(refraction = 0.4f, edgeDepth = 0.3f, blur = 26f, opacity = 0.22f, tint = 0.15f, highlight = 0.5f, dispersion = 0.15f)
        val Tinted = GlassSettings(refraction = 0.5f, edgeDepth = 0.35f, blur = 16f, opacity = 0.32f, tint = 0.7f, highlight = 0.55f, dispersion = 0.2f)
        val presets = listOf("Default" to GlassSettings(), "Clear" to Clear, "Frosted" to Frosted, "Tinted" to Tinted)
    }
}

@Serializable
data class AccentSetting(
    /** Index into [dev.spectrathefox.romify.ui.theme.Accents.builtIn], or -1 for [custom]. */
    val builtInIndex: Int = 0,
    /** ARGB colour used when [builtInIndex] is -1. */
    val custom: Long = 0xFF0A84FF,
)

@Serializable
enum class BackgroundStyle { AURORA, COVER_ART, SOLID }

@Serializable
data class BackgroundSettings(
    val style: BackgroundStyle = BackgroundStyle.AURORA,
    val dim: Float = 0.35f,
    val animate: Boolean = true,
    /** How often the animated background redraws. It moves slowly, so 30 fps looks smooth enough. */
    val frameRate: Int = 30,
    /** Stop the animation after a while without input; it picks up again on the next press or touch. */
    val pauseWhenIdle: Boolean = true,
)

/** FULL: blurred, refracting glass. LITE: plain translucent panes, much lighter on the GPU. */
@Serializable
enum class GlassQuality { FULL, LITE }

@Serializable
data class SaveSettings(
    /** Extra save folders the user picked, by platform fs_slug, as SaveFolder ids. */
    val customFolders: Map<String, List<String>> = emptyMap(),
    /** Where saves that only exist on the server are written, by platform fs_slug. */
    val downloadTarget: Map<String, String> = emptyMap(),
    /** Back up a local save before a download replaces it. */
    val backupBeforeDownload: Boolean = true,
)

@Serializable
enum class ViewMode { LIST, GRID }

@Serializable
enum class SortOrder { NAME, SIZE, NEWEST }

@Serializable
enum class LibraryFilter { ALL, MISSING, ON_DEVICE }

@Serializable
data class LibrarySettings(
    val viewMode: ViewMode = ViewMode.GRID,
    val gridColumns: Int = 6,
    val sort: SortOrder = SortOrder.NAME,
    val filter: LibraryFilter = LibraryFilter.ALL,
    val showFileNames: Boolean = false,
)

@Serializable
enum class DisplayMode { AUTO, DUAL, SINGLE }

@Serializable
data class DisplaySettings(
    val mode: DisplayMode = DisplayMode.AUTO,
    val swapScreens: Boolean = false,
)

@Serializable
data class ControllerSettings(
    /** Overrides of the default binding for each action (Android keycodes). */
    val bindings: Map<GamepadAction, Int> = emptyMap(),
    /** Nintendo-style layout: physical A/B are swapped for confirm/back. */
    val swapAB: Boolean = false,
    val stickDeadzone: Float = 0.45f,
    val repeatDelayMs: Int = 380,
    val repeatRateMs: Int = 90,
)

@Serializable
data class DownloadSettings(
    val concurrent: Int = 2,
    val extractMultiFileZips: Boolean = true,
    val overwriteExisting: Boolean = false,
)
