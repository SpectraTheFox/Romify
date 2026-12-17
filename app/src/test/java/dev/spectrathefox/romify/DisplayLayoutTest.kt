package dev.spectrathefox.romify

import dev.spectrathefox.romify.data.settings.DisplayMode
import dev.spectrathefox.romify.data.settings.DisplaySettings
import dev.spectrathefox.romify.display.DisplayLayout
import dev.spectrathefox.romify.display.ScreenRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DisplayLayoutTest {
    @Test fun oneScreenIsCombined() {
        val l = DisplayLayout.compute(0, null, DisplaySettings())
        assertFalse(l.dual)
        assertEquals(ScreenRole.COMBINED, l.roleFor(0))
    }

    @Test fun libraryOnDefaultDisplayByDefault() {
        val l = DisplayLayout.compute(0, 2, DisplaySettings())
        assertEquals(ScreenRole.LIBRARY, l.roleFor(0))
        assertEquals(ScreenRole.CONTROLS, l.roleFor(2))
    }

    @Test fun launchedOnSecondScreenStillPutsLibraryOnDefault() {
        val l = DisplayLayout.compute(2, 0, DisplaySettings())
        assertEquals(ScreenRole.LIBRARY, l.roleFor(0))
        assertEquals(ScreenRole.CONTROLS, l.roleFor(2))
    }

    @Test fun swapFlipsRoles() {
        val l = DisplayLayout.compute(0, 2, DisplaySettings(swapScreens = true))
        assertEquals(ScreenRole.CONTROLS, l.roleFor(0))
        assertEquals(ScreenRole.LIBRARY, l.roleFor(2))
    }

    @Test fun singleModeIgnoresSecondScreen() {
        val l = DisplayLayout.compute(0, 2, DisplaySettings(mode = DisplayMode.SINGLE, swapScreens = true))
        assertFalse(l.dual)
        assertEquals(ScreenRole.COMBINED, l.roleFor(0))
    }
}
