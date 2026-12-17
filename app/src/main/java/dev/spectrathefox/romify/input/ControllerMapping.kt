package dev.spectrathefox.romify.input

import android.view.KeyEvent
import kotlinx.serialization.Serializable

@Serializable
enum class GamepadAction(val label: String, val rebindable: Boolean = true) {
    UP("Up"),
    DOWN("Down"),
    LEFT("Left"),
    RIGHT("Right"),
    CONFIRM("Confirm / open"),
    BACK("Back"),
    SELECT_TOGGLE("Select game"),
    DOWNLOAD("Download"),
    PREV_PLATFORM("Previous platform"),
    NEXT_PLATFORM("Next platform"),
    PAGE_UP("Page up"),
    PAGE_DOWN("Page down"),
    TOGGLE_VIEW("List / grid view"),
    SETTINGS("Settings"),
    SWAP_SCREENS("Swap screens"),
    SWITCH_PANE("Switch pane"),
}

object ControllerMapping {
    val defaults: Map<GamepadAction, Int> = mapOf(
        GamepadAction.UP to KeyEvent.KEYCODE_DPAD_UP,
        GamepadAction.DOWN to KeyEvent.KEYCODE_DPAD_DOWN,
        GamepadAction.LEFT to KeyEvent.KEYCODE_DPAD_LEFT,
        GamepadAction.RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
        GamepadAction.CONFIRM to KeyEvent.KEYCODE_BUTTON_A,
        GamepadAction.BACK to KeyEvent.KEYCODE_BUTTON_B,
        GamepadAction.SELECT_TOGGLE to KeyEvent.KEYCODE_BUTTON_X,
        GamepadAction.DOWNLOAD to KeyEvent.KEYCODE_BUTTON_Y,
        GamepadAction.PREV_PLATFORM to KeyEvent.KEYCODE_BUTTON_L1,
        GamepadAction.NEXT_PLATFORM to KeyEvent.KEYCODE_BUTTON_R1,
        GamepadAction.PAGE_UP to KeyEvent.KEYCODE_BUTTON_L2,
        GamepadAction.PAGE_DOWN to KeyEvent.KEYCODE_BUTTON_R2,
        GamepadAction.TOGGLE_VIEW to KeyEvent.KEYCODE_BUTTON_SELECT,
        GamepadAction.SETTINGS to KeyEvent.KEYCODE_BUTTON_START,
        GamepadAction.SWAP_SCREENS to KeyEvent.KEYCODE_BUTTON_THUMBR,
        GamepadAction.SWITCH_PANE to KeyEvent.KEYCODE_BUTTON_THUMBL,
    )

    /** Keys that always do something sensible, whatever the bindings (keyboards, remotes, system back). */
    private val fallbacks: Map<Int, GamepadAction> = mapOf(
        KeyEvent.KEYCODE_DPAD_CENTER to GamepadAction.CONFIRM,
        KeyEvent.KEYCODE_ENTER to GamepadAction.CONFIRM,
        KeyEvent.KEYCODE_BACK to GamepadAction.BACK,
        KeyEvent.KEYCODE_ESCAPE to GamepadAction.BACK,
    )

    fun bindingFor(action: GamepadAction, overrides: Map<GamepadAction, Int>): Int =
        overrides[action] ?: defaults.getValue(action)

    /** Resolves a key press to an action given the user's overrides and A/B swap preference. */
    fun resolve(keyCode: Int, overrides: Map<GamepadAction, Int>, swapAB: Boolean): GamepadAction? {
        val code = if (swapAB) when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            else -> keyCode
        } else keyCode
        // Overrides win over defaults; a default is ignored if its key was taken by another action.
        overrides.entries.firstOrNull { it.value == code }?.let { return it.key }
        defaults.entries.firstOrNull { it.value == code && it.key !in overrides }?.let { return it.key }
        return fallbacks[keyCode]
    }

    /** Returns new overrides with [action] bound to [keyCode], moving the key off any other action. */
    fun rebind(overrides: Map<GamepadAction, Int>, action: GamepadAction, keyCode: Int): Map<GamepadAction, Int> {
        val out = overrides.toMutableMap()
        val previous = bindingFor(action, overrides)
        // Whoever had this key gets the action's old key, so nothing is left unbound.
        GamepadAction.entries.filter { it != action && bindingFor(it, overrides) == keyCode }
            .forEach { out[it] = previous }
        out[action] = keyCode
        // Drop entries equal to the default to keep settings tidy.
        return out.filterNot { (a, k) -> defaults[a] == k }
    }

    fun isGamepadKey(keyCode: Int): Boolean =
        KeyEvent.isGamepadButton(keyCode) || keyCode in setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER,
        )

    fun keyName(keyCode: Int): String = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"
        KeyEvent.KEYCODE_BUTTON_B -> "B"
        KeyEvent.KEYCODE_BUTTON_X -> "X"
        KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
        KeyEvent.KEYCODE_BUTTON_L2 -> "L2"
        KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
        KeyEvent.KEYCODE_BUTTON_START -> "Start"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "Select"
        KeyEvent.KEYCODE_BUTTON_MODE -> "Home"
        KeyEvent.KEYCODE_DPAD_UP -> "D-pad up"
        KeyEvent.KEYCODE_DPAD_DOWN -> "D-pad down"
        KeyEvent.KEYCODE_DPAD_LEFT -> "D-pad left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "D-pad right"
        else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").removePrefix("BUTTON_")
            .lowercase().replaceFirstChar { it.uppercase() }
    }
}
