package dev.spectrathefox.romify

import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import dev.spectrathefox.romify.ui.RootScreen
import kotlinx.coroutines.launch

/**
 * One window on one display. Both screens run one of these; they render the same app state, and
 * route every controller event into the shared [dev.spectrathefox.romify.input.InputRouter].
 */
abstract class BaseDisplayActivity : ComponentActivity() {
    protected val container: AppContainer get() = RomifyApp.container(this)

    val displayIdCompat: Int get() = display?.displayId ?: Display.DEFAULT_DISPLAY

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        goImmersive()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onExitRequested()
        })

        setContent {
            val layout by container.screens.layout.collectAsState()
            RootScreen(container.controller, layout.roleFor(displayIdCompat))
        }

        lifecycleScope.launch {
            container.controller.exitRequests.collect { finishAll() }
        }
    }

    override fun onResume() {
        super.onResume()
        container.controller.onAppResumed()
        container.controller.noteActivity()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()
    }

    private fun goImmersive() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) container.controller.noteActivity()
        return container.input.onKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) container.controller.noteActivity()
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        container.controller.noteActivity()
        return container.input.onMotionEvent(event) || super.dispatchGenericMotionEvent(event)
    }

    /** Back pressed with nothing left to close. */
    protected open fun onExitRequested() = container.controller.requestExit()

    protected abstract fun finishAll()
}
