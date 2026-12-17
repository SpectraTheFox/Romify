package dev.spectrathefox.romify

import android.view.KeyEvent
import dev.spectrathefox.romify.input.ControllerMapping
import dev.spectrathefox.romify.input.GamepadAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControllerMappingTest {
    @Test fun defaultsResolve() {
        assertEquals(GamepadAction.CONFIRM, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_A, emptyMap(), false))
        assertEquals(GamepadAction.BACK, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_B, emptyMap(), false))
        assertEquals(GamepadAction.SWAP_SCREENS, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_THUMBR, emptyMap(), false))
        assertEquals(GamepadAction.UP, ControllerMapping.resolve(KeyEvent.KEYCODE_DPAD_UP, emptyMap(), false))
    }

    @Test fun swapABFlipsConfirmAndBack() {
        assertEquals(GamepadAction.BACK, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_A, emptyMap(), true))
        assertEquals(GamepadAction.CONFIRM, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_B, emptyMap(), true))
        assertEquals(GamepadAction.DOWNLOAD, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_Y, emptyMap(), true))
    }

    @Test fun fallbacksAlwaysWork() {
        assertEquals(GamepadAction.BACK, ControllerMapping.resolve(KeyEvent.KEYCODE_BACK, emptyMap(), false))
        assertEquals(GamepadAction.CONFIRM, ControllerMapping.resolve(KeyEvent.KEYCODE_ENTER, emptyMap(), false))
        assertNull(ControllerMapping.resolve(KeyEvent.KEYCODE_VOLUME_UP, emptyMap(), false))
    }

    @Test fun rebindSwapsWithPreviousOwner() {
        // Put Download on X: Select (which had X) should take Y.
        val o = ControllerMapping.rebind(emptyMap(), GamepadAction.DOWNLOAD, KeyEvent.KEYCODE_BUTTON_X)
        assertEquals(GamepadAction.DOWNLOAD, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_X, o, false))
        assertEquals(GamepadAction.SELECT_TOGGLE, ControllerMapping.resolve(KeyEvent.KEYCODE_BUTTON_Y, o, false))
        assertEquals(KeyEvent.KEYCODE_BUTTON_Y, ControllerMapping.bindingFor(GamepadAction.SELECT_TOGGLE, o))
    }

    @Test fun rebindingBackToDefaultClearsOverrides() {
        val o = ControllerMapping.rebind(emptyMap(), GamepadAction.DOWNLOAD, KeyEvent.KEYCODE_BUTTON_X)
        val back = ControllerMapping.rebind(o, GamepadAction.DOWNLOAD, KeyEvent.KEYCODE_BUTTON_Y)
        assertEquals(emptyMap<GamepadAction, Int>(), back)
    }

    @Test fun everyActionHasADefault() {
        GamepadAction.entries.forEach { ControllerMapping.bindingFor(it, emptyMap()) }
        assertEquals(GamepadAction.entries.size, ControllerMapping.defaults.values.toSet().size)
    }
}
