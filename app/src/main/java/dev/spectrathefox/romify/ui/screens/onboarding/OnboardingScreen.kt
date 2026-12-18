package dev.spectrathefox.romify.ui.screens.onboarding

import dev.spectrathefox.romify.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.Image
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.data.local.SafTree
import dev.spectrathefox.romify.data.settings.ConnectionPreference
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.glass.shiftHue
import dev.spectrathefox.romify.ui.rows.ActionRow
import dev.spectrathefox.romify.ui.rows.HeaderRow
import dev.spectrathefox.romify.ui.rows.InfoRow
import dev.spectrathefox.romify.ui.rows.NavRow
import dev.spectrathefox.romify.ui.rows.RowsPage
import dev.spectrathefox.romify.ui.rows.TextRow
import dev.spectrathefox.romify.ui.rows.UiRow
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.PageTarget
import dev.spectrathefox.romify.ui.theme.Romify
import kotlinx.coroutines.launch

private enum class Step(val title: String, val blurb: String) {
    WELCOME("Welcome", "Romify keeps your handheld in sync with your RomM library."),
    SERVER("Connect to RomM", "Enter your server's address on your home network and your RomM login."),
    FOLDER("Pick your ROM folder", "Choose the folder that holds your platform folders (snes, gba, psx…)."),
    DONE("All set", "Your library is loading. Pick a platform on the controls screen to start."),
}

@Composable
fun AppLogo(size: Dp) {
    val accent = Romify.colors.accent
    Box(
        Modifier
            .size(size)
            .glass(cornerRadius = size / 2)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(accent.shiftHue(-25f).copy(alpha = 0.85f), accent.shiftHue(35f, valueScale = 0.8f).copy(alpha = 0.75f)))),
        contentAlignment = Alignment.Center,
    ) {
        // The launcher icon's artwork; its canvas has padding for launcher masks, so draw it larger.
        Image(painterResource(R.drawable.ic_launcher_foreground), null, modifier = Modifier.requiredSize(size * 1.3f))
    }
}

@Composable
fun OnboardingScreen(controller: AppController) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val settings by controller.settings.collectAsState()

    Row(Modifier.fillMaxSize().padding(28.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.weight(0.9f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            AppLogo(84.dp)
            Spacer(Modifier.height(22.dp))
            Text(step.title, style = MaterialTheme.typography.displaySmall, color = Romify.colors.text)
            Spacer(Modifier.height(8.dp))
            Text(step.blurb, style = MaterialTheme.typography.bodyLarge, color = Romify.colors.textSecondary)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Step.entries.forEach { s ->
                    Box(
                        Modifier
                            .height(6.dp)
                            .width(if (s == step) 26.dp else 6.dp)
                            .background(if (s.ordinal <= step.ordinal) Romify.colors.accent else Romify.colors.textTertiary, RoundedCornerShape(3.dp))
                    )
                }
            }
        }
        Box(
            Modifier
                .weight(1.1f)
                .widthIn(max = 620.dp)
                .fillMaxHeight()
                .glass(cornerRadius = 30.dp, emphasis = 0.5f)
                .clip(RoundedCornerShape(30.dp)),
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = { (fadeIn() + slideInHorizontally { it / 6 }) togetherWith fadeOut() },
                label = "onboarding",
            ) { current ->
                val rows = when (current) {
                    Step.WELCOME -> listOf<UiRow>(
                        InfoRow("Browse every game on your RomM server, see what's already on this device, and download the rest."),
                        InfoRow("Use the touch screens or your controller — everything works with both."),
                        ActionRow("Get started", Icons.AutoMirrored.Rounded.ArrowForward, ActionRow.Style.Primary) { step = Step.SERVER },
                    )
                    Step.SERVER -> serverRows(controller) { step = Step.FOLDER }
                    Step.FOLDER -> folderRows(controller, settings.romRootUri) { step = Step.DONE }
                    Step.DONE -> listOf(
                        InfoRow("Connected to ${settings.activeServer?.name ?: "RomM"}", icon = Icons.Rounded.CheckCircle, tint = Romify.colors.success),
                        InfoRow("ROM folder: ${SafTree.describe(settings.romRootUri?.let(Uri::parse))}", icon = Icons.Rounded.Folder),
                        InfoRow("You can add an external address, more servers, change the look and remap buttons any time in Settings."),
                        ActionRow("Open my library", Icons.AutoMirrored.Rounded.ArrowForward, ActionRow.Style.Primary) { controller.finishOnboarding() },
                    )
                }
                RowsPage(
                    controller = controller,
                    target = PageTarget.ONBOARDING,
                    pageKey = "onboarding:${current.name}",
                    title = null,
                    rows = rows,
                    onBack = null,
                    backHandler = {
                        if (current.ordinal > 0 && current != Step.DONE) step = Step.entries[current.ordinal - 1]
                    },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(22.dp),
                )
            }
        }
    }
}

@Composable
private fun serverRows(controller: AppController, onDone: () -> Unit): List<UiRow> {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var external by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    return buildList {
        add(TextRow("Server address", address, "192.168.1.20:8080", keyboard = KeyboardType.Uri) { address = it })
        add(TextRow("Username", user, "Your RomM username") { user = it })
        add(TextRow("Password", password, "••••••••", password = true) { password = it })
        add(HeaderRow("Optional"))
        add(TextRow("Name", name, "Home") { name = it })
        add(TextRow("External address or domain", external, "https://romm.example.com", keyboard = KeyboardType.Uri) { external = it })
        error?.let { add(InfoRow("Couldn't connect", it, Icons.Rounded.Error, tint = Romify.colors.danger)) }
        add(ActionRow(if (busy) "Connecting…" else "Connect", Icons.AutoMirrored.Rounded.ArrowForward, ActionRow.Style.Primary, enabled = !busy) {
            busy = true
            error = null
            scope.launch {
                val err = controller.saveServer(
                    existingId = null, name = name.ifBlank { "Home" }, localUrl = address, externalUrl = external,
                    username = user, password = password, preference = ConnectionPreference.AUTO, activate = true,
                )
                busy = false
                if (err == null) onDone() else error = err
            }
        })
    }
}

@Composable
private fun folderRows(controller: AppController, root: String?, onDone: () -> Unit): List<UiRow> {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri?.let(controller::setRomRoot)
    }
    return listOf(
        NavRow("ROM folder", SafTree.describe(root?.let(Uri::parse)), Icons.Rounded.Folder, trailing = if (root == null) "Choose" else "Change") {
            picker.launch(root?.let(Uri::parse))
        },
        InfoRow("Games go into a sub-folder per platform named after RomM's folders (e.g. ROMs/snes). You can rename any of them later."),
        ActionRow("Continue", Icons.AutoMirrored.Rounded.ArrowForward, ActionRow.Style.Primary, enabled = root != null) { onDone() },
        ActionRow("Skip for now") { onDone() },
    )
}

/** What the second screen shows during setup. */
@Composable
fun OnboardingCompanion() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppLogo(110.dp)
        Spacer(Modifier.height(20.dp))
        Text("Romify", style = MaterialTheme.typography.displaySmall, color = Romify.colors.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Finish setting up on the other screen.\nThis screen will hold your platforms and settings.",
            style = MaterialTheme.typography.bodyLarge,
            color = Romify.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
