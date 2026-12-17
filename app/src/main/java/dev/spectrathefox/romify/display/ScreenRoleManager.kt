package dev.spectrathefox.romify.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import dev.spectrathefox.romify.data.settings.DisplayMode
import dev.spectrathefox.romify.data.settings.DisplaySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class ScreenRole { LIBRARY, CONTROLS, COMBINED }

data class DisplayLayout(
    /** Display the main activity was started on. */
    val primaryId: Int,
    /** The other built-in screen, if any. */
    val secondaryId: Int?,
    val dual: Boolean,
    /** Display that shows the library when [dual]. */
    val libraryDisplayId: Int,
) {
    fun roleFor(displayId: Int): ScreenRole = when {
        !dual -> ScreenRole.COMBINED
        displayId == libraryDisplayId -> ScreenRole.LIBRARY
        else -> ScreenRole.CONTROLS
    }

    companion object {
        fun compute(primaryId: Int, secondaryId: Int?, settings: DisplaySettings): DisplayLayout {
            val dual = secondaryId != null && settings.mode != DisplayMode.SINGLE
            val library = when {
                !dual -> primaryId
                // By default the library sits on the device's default display (the big top screen on the Thor).
                else -> {
                    val defaultIsPrimary = primaryId == Display.DEFAULT_DISPLAY || secondaryId != Display.DEFAULT_DISPLAY
                    val natural = if (defaultIsPrimary) primaryId else secondaryId!!
                    val other = if (natural == primaryId) secondaryId!! else primaryId
                    if (settings.swapScreens) other else natural
                }
            }
            return DisplayLayout(primaryId, secondaryId, dual, library)
        }
    }
}

/**
 * Tracks the device's screens and decides which one shows the library and which shows the
 * controls (platform selector, settings). Swapping only changes this mapping; both windows observe
 * it and re-render, so nothing has to be relaunched.
 */
class ScreenRoleManager(
    context: Context,
    scope: CoroutineScope,
    displaySettings: StateFlow<DisplaySettings>,
) {
    private val dm = context.getSystemService(DisplayManager::class.java)
    private val primary = MutableStateFlow(Display.DEFAULT_DISPLAY)
    private val secondary = MutableStateFlow(findSecondary(Display.DEFAULT_DISPLAY))
    private val _displayCount = MutableStateFlow(countDisplays())
    val displayCount: StateFlow<Int> = _displayCount.asStateFlow()

    val layout: StateFlow<DisplayLayout> = combine(primary, secondary, displaySettings) { p, s, settings ->
        DisplayLayout.compute(p, s, settings)
    }.stateIn(scope, SharingStarted.Eagerly, DisplayLayout.compute(primary.value, secondary.value, displaySettings.value))

    init {
        dm.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = refresh()
            override fun onDisplayRemoved(displayId: Int) = refresh()
            override fun onDisplayChanged(displayId: Int) = refresh()
        }, Handler(Looper.getMainLooper()))
    }

    /** Called by the main activity with the display it actually started on. */
    fun setPrimary(displayId: Int) {
        primary.value = displayId
        refresh()
    }

    fun describeDisplays(): List<String> = dm.displays.map { d ->
        val mode = d.mode
        "#${d.displayId} ${d.name} ${mode.physicalWidth}×${mode.physicalHeight}"
    }

    private fun refresh() {
        secondary.value = findSecondary(primary.value)
        _displayCount.value = countDisplays()
    }

    private fun usable(d: Display) = d.isValid && (d.flags and Display.FLAG_PRIVATE) == 0 && d.state != Display.STATE_OFF

    private fun countDisplays() = dm.displays.count { usable(it) }

    private fun findSecondary(primaryId: Int): Int? {
        val candidates = dm.displays.filter { it.displayId != primaryId && usable(it) }
        // Prefer built-in panels: the default display, then presentation-capable ones.
        return candidates.firstOrNull { it.displayId == Display.DEFAULT_DISPLAY }?.displayId
            ?: dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                .firstOrNull { it.displayId != primaryId && usable(it) }?.displayId
            ?: candidates.firstOrNull()?.displayId
    }
}
