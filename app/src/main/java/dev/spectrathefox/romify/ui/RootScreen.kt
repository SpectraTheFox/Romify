package dev.spectrathefox.romify.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.display.ScreenRole
import dev.spectrathefox.romify.ui.components.ToastHost
import dev.spectrathefox.romify.ui.components.tap
import dev.spectrathefox.romify.ui.glass.AppBackground
import dev.spectrathefox.romify.ui.glass.GlassBackdropHost
import dev.spectrathefox.romify.ui.glass.LocalGlassQuality
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.screens.controls.CombinedScreen
import dev.spectrathefox.romify.ui.screens.controls.ControlsScreen
import dev.spectrathefox.romify.ui.screens.library.LibraryPane
import dev.spectrathefox.romify.ui.screens.onboarding.OnboardingCompanion
import dev.spectrathefox.romify.ui.screens.onboarding.OnboardingScreen
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.theme.Accents
import dev.spectrathefox.romify.ui.theme.Romify
import dev.spectrathefox.romify.ui.theme.RomifyTheme

/** Everything one window shows. [role] decides whether this display is the library, the controls, or both. */
@Composable
fun RootScreen(controller: AppController, role: ScreenRole) {
    val settings by controller.settings.collectAsState()
    val focused by controller.focusedGame.collectAsState()
    val capturing by controller.capturing.collectAsState()
    val idle by controller.idle.collectAsState()

    RomifyTheme(accent = Accents.resolve(settings.accent), glass = settings.glass) {
        CompositionLocalProvider(LocalGlassQuality provides settings.glassQuality) {
        GlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            background = { AppBackground(settings.background, focused?.coverLargeUrl, paused = idle && settings.background.pauseWhenIdle) },
        ) {
            Crossfade(targetState = role to settings.onboardingDone, animationSpec = tween(350), label = "role") { (r, done) ->
                when {
                    !done && r == ScreenRole.CONTROLS -> OnboardingCompanion()
                    !done -> OnboardingScreen(controller)
                    r == ScreenRole.LIBRARY -> LibraryPane(controller, compact = false)
                    r == ScreenRole.CONTROLS -> ControlsScreen(controller)
                    else -> CombinedScreen(controller)
                }
            }
            if (role != ScreenRole.CONTROLS) ToastHost(controller)
            if (capturing) RebindOverlay(controller)
        }
        }
    }
}

@Composable
private fun RebindOverlay(controller: AppController) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).tap { controller.cancelRebind() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.glass(cornerRadius = 28.dp, emphasis = 1f).padding(horizontal = 36.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.Gamepad, null, tint = Romify.colors.accent, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("Press a button", style = MaterialTheme.typography.headlineSmall, color = Romify.colors.text)
            Spacer(Modifier.height(4.dp))
            Text("Tap anywhere to cancel", style = MaterialTheme.typography.bodyMedium, color = Romify.colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}
