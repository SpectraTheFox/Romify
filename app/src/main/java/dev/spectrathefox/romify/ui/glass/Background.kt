package dev.spectrathefox.romify.ui.glass

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
fun AppBackground(settings: BackgroundSettings, coverUrl: String?) {
    val colors = LocalRomifyColors.current
    Box(Modifier.fillMaxSize().background(colors.base)) {
        when (settings.style) {
            BackgroundStyle.AURORA -> Aurora(colors.accent, settings.animate)
            BackgroundStyle.SOLID -> Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.22f), colors.base, colors.base))
                )
            )
            BackgroundStyle.COVER_ART -> {
                Aurora(colors.accent, settings.animate)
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

@Composable
private fun Aurora(accent: Color, animate: Boolean) {
    val phase: State<Float> = if (animate) {
        val t = rememberInfiniteTransition(label = "aurora")
        t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(28_000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    } else remember { mutableFloatStateOf(0.8f) }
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
            val a = p + i * 1.7f
            val center = Offset(
                w * (0.5f + 0.38f * cos(a * (0.7f + i * 0.15f))),
                h * (0.5f + 0.36f * sin(a * (0.9f + i * 0.1f) + i)),
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, r * (0.55f - i * 0.06f)),
                radius = r,
                center = center,
            )
        }
        // A few bright streaks give the glass something to bend.
        for (i in 0 until 3) {
            val y = h * (0.2f + 0.3f * i) + sin(p * 1.3f + i) * h * 0.06f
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
