package dev.spectrathefox.romify

import android.Manifest
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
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
            if (companion != null && companion.displayIdCompat == target) return
            companion?.finish()
            runCatching {
                val options = ActivityOptions.makeBasic().setLaunchDisplayId(target)
                startActivity(
                    Intent(this, CompanionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    options.toBundle(),
                )
            }.onFailure { Log.w("Romify", "Couldn't open the second screen", it) }
        } else if (companion != null) {
            companion.finish()
            reclaimFocus()
        }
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
