package dev.spectrathefox.romify

import android.Manifest
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.spectrathefox.romify.display.DisplayLayout
import kotlinx.coroutines.launch

/** Runs on the display the app was launched on and manages the companion window on the other one. */
class MainActivity : BaseDisplayActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container.screens.setPrimary(displayIdCompat)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.screens.layout.collect { manageCompanion(it) }
            }
        }

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun manageCompanion(layout: DisplayLayout) {
        val companion = CompanionActivity.current
        val target = layout.secondaryId
        if (layout.dual && target != null) {
            if (companion != null && companion.displayIdCompat == target) {
                // Already on the right screen. If it's been covered (Home pressed on that screen),
                // starting it again brings the existing window back to the front.
                if (CompanionActivity.started) return
            } else {
                companion?.finish()
            }
            val now = SystemClock.uptimeMillis()
            if (now - lastCompanionLaunch < 1000) return
            lastCompanionLaunch = now
            runCatching {
                val options = ActivityOptions.makeBasic().setLaunchDisplayId(target)
                startActivity(
                    Intent(this, CompanionActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                    options.toBundle(),
                )
            }.onFailure { Log.w("Romify", "Couldn't open the second screen", it) }
        } else if (companion != null) {
            companion.finish()
            reclaimFocus()
        }
    }

    private var lastCompanionLaunch = 0L

    override fun onResume() {
        super.onResume()
        manageCompanion(container.screens.layout.value)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) restoreCompanionIfHidden()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Opened again from a launcher (on either screen) while already running.
        restoreCompanionIfHidden()
    }

    // Pressing Home on the other screen covers the companion while this window stays resumed and
    // focused, so none of the lifecycle callbacks above fire. Using this screen brings it back.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) restoreCompanionIfHidden()
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) restoreCompanionIfHidden()
        return super.dispatchKeyEvent(event)
    }

    private fun restoreCompanionIfHidden() {
        if (isFinishing || CompanionActivity.started) return
        manageCompanion(container.screens.layout.value)
    }

    /**
     * Once the companion closes, the system hands input focus to whatever is left on the other
     * display (usually the launcher), so controller buttons would stop reaching us. Bringing our own
     * task to the front again makes this display the focused one.
     */
    private fun reclaimFocus() {
        window.decorView.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    ActivityOptions.makeBasic().setLaunchDisplayId(displayIdCompat).toBundle(),
                )
            }.onFailure { Log.w("Romify", "Couldn't take focus back", it) }
        }, 350)
    }

    override fun onExitRequested() = finishAll()

    override fun finishAll() {
        CompanionActivity.current?.finish()
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) CompanionActivity.current?.finish()
        super.onDestroy()
    }
}
