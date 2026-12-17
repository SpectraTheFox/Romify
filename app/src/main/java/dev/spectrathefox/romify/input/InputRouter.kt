package dev.spectrathefox.romify.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import dev.spectrathefox.romify.data.settings.ControllerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Receives raw key and motion events from *both* windows (top and bottom screen) and turns them
 * into [GamepadAction]s for one app-wide [handler]. This way the controller drives the whole app no
 * matter which display currently has input focus.
 */
class InputRouter(
    private val scope: CoroutineScope,
    private val settings: () -> ControllerSettings,
) {
    /** Returns true if the action was used. */
    var handler: ((GamepadAction) -> Boolean)? = null

    private var capture: ((Int) -> Unit)? = null
    private val _capturing = MutableStateFlow(false)
    val capturing: StateFlow<Boolean> = _capturing.asStateFlow()

    /** Set while an on-screen text field has focus so keyboard keys reach it. */
    @Volatile var textInputActive = false

    private var stickDir: GamepadAction? = null
    private var repeatJob: Job? = null
    private var leftTriggerDown = false
    private var rightTriggerDown = false
    private val devicesWithTriggerKeys = HashSet<Int>()
    private val devicesWithDpadKeys = HashSet<Int>()

    /** The next gamepad button pressed is passed to [onKey] instead of being handled. */
    fun startCapture(onKey: (Int) -> Unit) {
        capture = onKey
        _capturing.value = true
    }

    fun cancelCapture() {
        capture = null
        _capturing.value = false
    }

    fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val fromPad = event.isFromSource(InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
            event.isFromSource(InputDevice.SOURCE_DPAD)
        if (fromPad) {
            if (code == KeyEvent.KEYCODE_BUTTON_L2 || code == KeyEvent.KEYCODE_BUTTON_R2) devicesWithTriggerKeys += event.deviceId
            if (code in DPAD_KEYS) devicesWithDpadKeys += event.deviceId
        }

        capture?.let { cb ->
            if (fromPad && ControllerMapping.isGamepadKey(code)) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    cancelCapture()
                    cb(code)
                }
                return true
            }
        }

        // Let text fields have the keyboard (but gamepad buttons and back still work).
        if (!fromPad && textInputActive && code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_ESCAPE) return false
        if (!fromPad && code !in KEYBOARD_KEYS) return false

        val s = settings()
        val action = ControllerMapping.resolve(code, s.bindings, s.swapAB) ?: return false
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0 && action !in REPEATABLE) return true
                dispatch(action)
            }
            // Swallow the release of keys we handled so the system doesn't act on them (e.g. B = back).
            KeyEvent.ACTION_UP -> if (action == GamepadAction.BACK) consumedBackDown else handler != null
            else -> false
        }
    }

    private var consumedBackDown = false

    fun onMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return false
        val s = settings()
        val dz = s.stickDeadzone.coerceIn(0.1f, 0.95f)

        val useHat = event.deviceId !in devicesWithDpadKeys
        val hx = if (useHat) event.getAxisValue(MotionEvent.AXIS_HAT_X) else 0f
        val hy = if (useHat) event.getAxisValue(MotionEvent.AXIS_HAT_Y) else 0f
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)
        val dir = direction(hx, hy, 0.5f) ?: direction(x, y, dz)
        if (dir != stickDir) {
            stickDir = dir
            repeatJob?.cancel()
            if (dir != null) {
                dispatch(dir)
                repeatJob = scope.launch {
                    delay(s.repeatDelayMs.toLong())
                    while (true) {
                        dispatch(dir)
                        delay(s.repeatRateMs.coerceAtLeast(30).toLong())
                    }
                }
            }
        }

        if (event.deviceId !in devicesWithTriggerKeys) {
            val lt = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rt = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
            if (lt > 0.6f && !leftTriggerDown) triggerAction(KeyEvent.KEYCODE_BUTTON_L2, s)
            if (rt > 0.6f && !rightTriggerDown) triggerAction(KeyEvent.KEYCODE_BUTTON_R2, s)
            leftTriggerDown = lt > 0.6f
            rightTriggerDown = rt > 0.6f
        }
        return true
    }

    private fun triggerAction(code: Int, s: ControllerSettings) {
        capture?.let { cb ->
            cancelCapture()
            cb(code)
            return
        }
        ControllerMapping.resolve(code, s.bindings, s.swapAB)?.let { dispatch(it) }
    }

    private fun direction(x: Float, y: Float, threshold: Float): GamepadAction? = when {
        abs(x) < threshold && abs(y) < threshold -> null
        abs(x) > abs(y) -> if (x > 0) GamepadAction.RIGHT else GamepadAction.LEFT
        else -> if (y > 0) GamepadAction.DOWN else GamepadAction.UP
    }

    private fun dispatch(action: GamepadAction): Boolean {
        if (capture != null) return true
        val used = handler?.invoke(action) ?: false
        if (action == GamepadAction.BACK) consumedBackDown = used
        return used
    }

    companion object {
        private val DPAD_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        )
        private val KEYBOARD_KEYS = DPAD_KEYS + setOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
        )
        private val REPEATABLE = setOf(
            GamepadAction.UP, GamepadAction.DOWN, GamepadAction.LEFT, GamepadAction.RIGHT,
            GamepadAction.PAGE_UP, GamepadAction.PAGE_DOWN,
            GamepadAction.PREV_PLATFORM, GamepadAction.NEXT_PLATFORM,
        )
    }
}
