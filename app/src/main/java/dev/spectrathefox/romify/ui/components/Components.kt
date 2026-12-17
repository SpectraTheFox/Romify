package dev.spectrathefox.romify.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.glass.shiftHue
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.ButtonHint
import dev.spectrathefox.romify.ui.state.GameStatus
import dev.spectrathefox.romify.ui.state.GameUi
import dev.spectrathefox.romify.ui.state.PlatformUi
import dev.spectrathefox.romify.ui.theme.Romify
import kotlinx.coroutines.delay

/** Ripple-free click: the glass highlight is the feedback. */
fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    this.clickable(enabled = enabled, interactionSource = null, indication = null, onClick = onClick)

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    highlighted: Boolean = false,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .glass(cornerRadius = size / 2, emphasis = if (highlighted) 1f else 0f, accentRim = highlighted)
            .clip(CircleShape)
            .tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = Romify.colors.text, modifier = Modifier.size(size * 0.5f))
        if (badge != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .sizeIn(minWidth = 18.dp, minHeight = 18.dp)
                    .background(Romify.colors.accent, CircleShape)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text(badge, color = Romify.colors.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .height(40.dp)
            .glass(cornerRadius = 20.dp, emphasis = if (selected) 1f else 0f, accentRim = selected)
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(20.dp)).tap(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/** A row of options where exactly one is selected, drawn as one glass capsule. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(40.dp).glass(cornerRadius = 20.dp).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isSel = value == selected
            Box(
                Modifier
                    .fillMaxHeightCompat()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isSel) Romify.colors.accent.copy(alpha = 0.85f) else Color.Transparent)
                    .tap { onSelect(value) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (isSel) Romify.colors.onAccent else Romify.colors.textSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun Modifier.fillMaxHeightCompat() = this.then(Modifier.height(32.dp))

/** Tries each URL in turn (SVG, ICO, logo…) and falls back to a drawn glyph. */
@Composable
fun PlatformIcon(platform: PlatformUi, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    var attempt by remember(platform.iconUrls) { mutableIntStateOf(0) }
    val url = platform.iconUrls.getOrNull(attempt)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = platform.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onError = { attempt++ },
            )
        } else {
            val accent = Romify.colors.accent
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(size * 0.28f))
                    .background(Brush.linearGradient(listOf(accent.shiftHue(-20f), accent.shiftHue(30f, valueScale = 0.7f)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SportsEsports, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(size * 0.5f))
            }
        }
    }
}

/** Cover art with a generated placeholder (initials on an accent gradient). */
@Composable
fun CoverImage(url: String?, name: String, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    var failed by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(corner))) {
        val seed = (name.hashCode() % 60).toFloat()
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(Romify.colors.accent.shiftHue(seed, valueScale = 0.55f), Color(0xFF1A1C22))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (url == null || failed) {
                Text(
                    initials(name),
                    color = Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (url != null && !failed) {
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
            )
        }
    }
}

private fun initials(name: String) = name.split(' ', '-', ':', '_')
    .filter { it.isNotBlank() && it[0].isLetterOrDigit() }
    .take(2)
    .joinToString("") { it.take(1).uppercase() }
    .ifEmpty { "?" }

@Composable
fun StatusBadge(game: GameUi, modifier: Modifier = Modifier, size: Dp = 26.dp) {
    val colors = Romify.colors
    Box(
        modifier.size(size).background(Color.Black.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when (game.status) {
            GameStatus.ON_DEVICE -> Icon(Icons.Rounded.CheckCircle, "On device", tint = colors.success, modifier = Modifier.size(size * 0.8f))
            GameStatus.MISSING -> Icon(Icons.Rounded.CloudDownload, "Not on device", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(size * 0.66f))
            GameStatus.QUEUED -> Icon(Icons.Rounded.Schedule, "Queued", tint = colors.warning, modifier = Modifier.size(size * 0.7f))
            GameStatus.FAILED -> Icon(Icons.Rounded.ErrorOutline, "Failed", tint = colors.danger, modifier = Modifier.size(size * 0.75f))
            GameStatus.DOWNLOADING -> CircularProgressIndicator(
                progress = { game.progress },
                modifier = Modifier.size(size * 0.8f),
                color = colors.accent,
                trackColor = Color.White.copy(alpha = 0.2f),
                strokeWidth = 3.dp,
            )
        }
    }
}

@Composable
fun ButtonHints(hints: List<ButtonHint>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { h ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    Modifier
                        .sizeIn(minWidth = 22.dp, minHeight = 22.dp)
                        .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(h.button, color = Romify.colors.text, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Text(h.label, color = Romify.colors.textSecondary, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun BoxScope.ToastHost(controller: AppController) {
    var message by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        controller.toasts.collect {
            message = it.message
            visible = true
        }
    }
    LaunchedEffect(message, visible) {
        if (visible) {
            delay(2600)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
    ) {
        Box(Modifier.glass(cornerRadius = 24.dp, emphasis = 1f).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(message.orEmpty(), color = Romify.colors.text, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        color = Romify.colors.textTertiary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

fun formatSize(bytes: Long): String = dev.spectrathefox.romify.download.DownloadWorker.formatSize(bytes)
