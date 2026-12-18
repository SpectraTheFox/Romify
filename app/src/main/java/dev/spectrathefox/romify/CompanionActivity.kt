package dev.spectrathefox.romify

import android.os.Bundle
import java.lang.ref.WeakReference

/** The window on the second screen. It renders whatever role the layout gives its display. */
class CompanionActivity : BaseDisplayActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ref = WeakReference(this)
    }

    override fun onStart() {
        super.onStart()
        started = true
    }

    override fun onStop() {
        started = false
        super.onStop()
    }

    override fun onDestroy() {
        if (ref?.get() === this) ref = null
        super.onDestroy()
    }

    override fun finishAll() {
        finish()
    }

    companion object {
        private var ref: WeakReference<CompanionActivity>? = null

        /** False once something (e.g. Home on that screen) covers the companion window. */
        var started = false
            private set
        val current: CompanionActivity? get() = ref?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    }
}
