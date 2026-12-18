package dev.spectrathefox.romify.ui.glass

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.spectrathefox.romify.data.settings.BackgroundSettings
import dev.spectrathefox.romify.data.settings.BackgroundStyle
import dev.spectrathefox.romify.ui.theme.LocalRomifyColors
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

fun Color.shiftHue(degrees: Float, satScale: Float = 1f, valueScale: Float = 1f): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    hsv[1] = (hsv[1] * satScale).coerceIn(0f, 1f)
    hsv[2] = (hsv[2] * valueScale).coerceIn(0f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** The scenery behind the glass: an aurora in the accent colour, the focused game's art, or plain. */
@Composable
fun AppBackground(settings: BackgroundSettings, coverUrl: String?, paused: Boolean = false) {
    val fps = if (paused) 0 else settings.fps
    val colors = LocalRomifyColors.current
    Box(Modifier.fillMaxSize().background(colors.base)) {
        when (settings.style) {
            BackgroundStyle.AURORA -> Aurora(colors.accent, fps)
            BackgroundStyle.SOLID -> Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.22f), colors.base, colors.base))
                )
            )
            BackgroundStyle.COVER_ART -> {
                // Hidden behind the cover art most of the time, so only animate when there's no cover.
                Aurora(colors.accent, if (coverUrl == null) fps else 0)
                Crossfade(targetState = coverUrl, label = "cover-bg") { url ->
                    if (url != null) {
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().scale(1.15f).blur(48.dp),
                        )
                    }
                }
            }
        }
        if (settings.dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.dim.coerceIn(0f, 0.9f))))
    }
}

private val BackgroundSettings.fps: Int get() = if (animate) frameRate.coerceIn(0, 120) else 0

/**
 * The aurora's position in its loop, updated at most [fps] times a second (0 = still). Every glass
 * pane re-renders whenever the background changes, so redrawing it at the screen's full 120 Hz
 * costs a lot for motion this slow. The phase comes from elapsed time, so it never jumps.
 */
@Composable
private fun rememberAuroraPhase(fps: Int): State<Float> {
    val phase = remember { mutableFloatStateOf(0.8f) }
    if (fps > 0) {
        LaunchedEffect(fps) {
            val frameMs = 1000L / fps
            val startPhaseMs = (phase.floatValue / TWO_PI * LOOP_MS).toLong()
            val start = withFrameMillis { it } - startPhaseMs
            while (true) {
                val now = withFrameMillis { it }
                phase.floatValue = ((now - start) % LOOP_MS) / LOOP_MS.toFloat() * TWO_PI
                // Wait out the rest of the interval; the next withFrameMillis lines up with vsync.
                delay((frameMs - 8).coerceAtLeast(0))
            }
        }
    }
    return phase
}

private const val TWO_PI = (2 * Math.PI).toFloat()
// One loop takes this long; the slowest blob moves at about the same speed as before.
private const val LOOP_MS = 40_000
private val SPEED_X = floatArrayOf(1f, 1f, 2f, 1f)
private val SPEED_Y = floatArrayOf(1f, 2f, 1f, 1f)

@Composable
private fun Aurora(accent: Color, fps: Int) {
    val phase = rememberAuroraPhase(fps)
    val blobs = remember(accent) {
        listOf(
            accent to 0.62f,
            accent.shiftHue(42f) to 0.5f,
            accent.shiftHue(-48f, valueScale = 0.9f) to 0.55f,
            accent.shiftHue(180f, satScale = 0.6f, valueScale = 0.7f) to 0.28f,
        )
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = phase.value
        val w = size.width
        val h = size.height
        val r = maxOf(w, h)
        blobs.forEachIndexed { i, (color, alpha) ->
            // Whole-number speeds keep every motion periodic over one loop, so the restart at 2π
            // lands exactly where the loop began and there's no visible jump.
            val a = p + i * 1.7f
            val center = Offset(
                w * (0.5f + 0.38f * cos(a * SPEED_X[i])),
                h * (0.5f + 0.36f * sin(a * SPEED_Y[i] + i)),
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, r * (0.55f - i * 0.06f)),
                radius = r,
                center = center,
            )
        }
        // A few bright streaks give the glass something to bend.
        for (i in 0 until 3) {
            val y = h * (0.2f + 0.3f * i) + sin(p + i) * h * 0.06f
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
                    startX = w * 0.1f * i, endX = w * (0.7f + 0.1f * i),
                ),
                topLeft = Offset(0f, y),
                size = androidx.compose.ui.geometry.Size(w, h * 0.012f),
            )
        }
    }
}
