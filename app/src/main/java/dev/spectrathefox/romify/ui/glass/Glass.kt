package dev.spectrathefox.romify.ui.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.spectrathefox.romify.data.settings.GlassQuality
import dev.spectrathefox.romify.data.settings.GlassSettings
import dev.spectrathefox.romify.ui.theme.LocalGlassSettings
import dev.spectrathefox.romify.ui.theme.LocalRomifyColors

/**
 * Refraction for a rounded-rect pane of glass. Near the rim the surface is modelled as a curved
 * bezel: the backdrop is sampled from further inside (magnified and bent), with optional chromatic
 * dispersion. The backdrop is already blurred by the inner RenderEffect.
 */
private const val REFRACTION_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float refraction;
uniform float depth;
uniform float dispersion;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 hs = size * 0.5;
    float2 p = coord - hs;
    float r = min(radius, min(hs.x, hs.y));
    float d = sdRoundRect(p, hs, r);
    float t = clamp(-d / max(depth, 1.0), 0.0, 1.0);
    float e = 1.0;
    float2 g = float2(
        sdRoundRect(p + float2(e, 0.0), hs, r) - sdRoundRect(p - float2(e, 0.0), hs, r),
        sdRoundRect(p + float2(0.0, e), hs, r) - sdRoundRect(p - float2(0.0, e), hs, r));
    float gl = length(g);
    float2 n = gl > 0.0001 ? g / gl : float2(0.0, 0.0);
    float u = 1.0 - t;
    float bend = 1.0 - sqrt(max(1.0 - u * u, 0.0));
    float2 offset = -n * bend * refraction;
    if (dispersion > 0.001) {
        half4 mid = content.eval(coord + offset);
        half red = content.eval(coord + offset * (1.0 + dispersion)).r;
        half blue = content.eval(coord + offset * max(1.0 - dispersion, 0.0)).b;
        return half4(red, mid.g, blue, mid.a);
    }
    return content.eval(coord + offset);
}
"""

class BackdropState(val layer: GraphicsLayer) {
    var hostOffset: Offset = Offset.Zero
}

val LocalBackdrop = compositionLocalOf<BackdropState?> { null }

val LocalGlassQuality = staticCompositionLocalOf { GlassQuality.FULL }

/**
 * Records [background] into a layer that every [glass] surface inside [content] samples, so the
 * panes refract and blur what is actually behind them.
 */
@Composable
fun GlassBackdropHost(
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val layer = rememberGraphicsLayer()
    val state = remember(layer) { BackdropState(layer) }
    Box(modifier.onGloballyPositioned { state.hostOffset = it.positionInRoot() }) {
        Box(
            Modifier
                .matchParentSize()
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
            content = background,
        )
        CompositionLocalProvider(LocalBackdrop provides state) {
            Box(Modifier.matchParentSize(), content = content)
        }
    }
}

/**
 * Liquid-glass surface: refracted + blurred backdrop, tint, top sheen and a light-catching rim.
 * [emphasis] brightens the pane (e.g. focused items); [accentRim] draws an accent-coloured ring.
 */
fun Modifier.glass(
    cornerRadius: Dp? = null,
    emphasis: Float = 0f,
    accentRim: Boolean = false,
    tintOverride: Color? = null,
): Modifier = composed {
    val settings = LocalGlassSettings.current
    val colors = LocalRomifyColors.current
    val lite = LocalGlassQuality.current == GlassQuality.LITE
    // Blur and refraction each need an offscreen render pass per pane, every time the background
    // changes. Lite mode (or settings where they'd be invisible) draws the backdrop as it is.
    val needsRefraction = !lite && (settings.refraction > 0.01f || settings.dispersion > 0.01f)
    val needsBlur = !lite && settings.blur > 0.5f
    val backdrop = LocalBackdrop.current
    val density = LocalDensity.current
    val radiusDp = cornerRadius ?: settings.cornerRadius.dp
    val resolvedShape = RoundedCornerShape(radiusDp)
    val glassLayer = rememberGraphicsLayer()
    val shader = remember { RuntimeShader(REFRACTION_AGSL) }
    var position by remember { mutableStateOf(Offset.Zero) }

    val radiusPx = with(density) { radiusDp.toPx() }
    val blurPx = with(density) { settings.blur.dp.toPx() }
    val borderPx = with(density) { settings.borderWidth.dp.toPx() }
    val maxRefractionPx = with(density) { 36.dp.toPx() }
    val tintBase = tintOverride ?: lerp(Color(0xFF2A2D38), colors.accent, settings.tint.coerceIn(0f, 1f))
    // Without blur, a touch more tint keeps text readable over the background.
    val fillAlpha = (settings.opacity + emphasis * 0.12f + if (lite) 0.1f else 0f).coerceIn(0f, 1f)
    val hl = settings.highlight.coerceIn(0f, 1f)

    this
        .onGloballyPositioned { coords ->
            position = coords.positionInRoot() - (backdrop?.hostOffset ?: Offset.Zero)
        }
        .drawWithCache {
            val outline = resolvedShape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            val minSide = minOf(size.width, size.height)
            if (backdrop != null) {
                val blur = if (needsBlur) RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP) else null
                val effect = if (needsRefraction) {
                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("radius", minOf(radiusPx, minSide / 2f))
                    shader.setFloatUniform("refraction", settings.refraction * maxRefractionPx)
                    shader.setFloatUniform("depth", (settings.edgeDepth * minSide * 0.5f).coerceAtLeast(1f))
                    shader.setFloatUniform("dispersion", settings.dispersion * 0.6f)
                    val refract = RenderEffect.createRuntimeShaderEffect(shader, "content")
                    if (blur != null) RenderEffect.createChainEffect(refract, blur) else refract
                } else blur
                glassLayer.renderEffect = effect?.asComposeRenderEffect()
            }

            val rim = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.55f * hl + emphasis * 0.2f),
                0.35f to Color.White.copy(alpha = 0.10f * hl),
                0.65f to Color.White.copy(alpha = 0.04f * hl),
                1f to Color.White.copy(alpha = 0.30f * hl),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            val sheen = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.12f * hl + emphasis * 0.05f),
                0.45f to Color.White.copy(alpha = 0.02f * hl),
                1f to Color.Transparent,
                endY = size.height,
            )
            val fallbackFill = tintBase.copy(alpha = (fillAlpha + 0.35f).coerceAtMost(0.92f))

            onDrawWithContent {
                if (backdrop != null) {
                    val pos = position
                    glassLayer.record(size = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))) {
                        translate(-pos.x, -pos.y) { drawLayer(backdrop.layer) }
                    }
                    clipPath(path) { drawLayer(glassLayer) }
                    drawOutline(outline, tintBase.copy(alpha = fillAlpha))
                } else {
                    drawOutline(outline, fallbackFill)
                }
                drawOutline(outline, sheen)
                if (accentRim) {
                    drawOutline(outline, colors.accent.copy(alpha = 0.18f))
                    drawOutline(outline, colors.accent, style = Stroke(width = borderPx * 2.2f))
                } else if (borderPx > 0f) {
                    drawOutline(outline, rim, style = Stroke(width = borderPx))
                }
                drawContent()
            }
        }
}

/** Convenience container: a [Box] with the [glass] modifier. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp? = null,
    emphasis: Float = 0f,
    accentRim: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(cornerRadius, emphasis, accentRim), content = content)
}

/** Settings used for the small live preview in Appearance settings. */
fun GlassSettings.clamped() = copy(
    refraction = refraction.coerceIn(0f, 1f),
    edgeDepth = edgeDepth.coerceIn(0.05f, 1f),
    blur = blur.coerceIn(0f, 40f),
    opacity = opacity.coerceIn(0f, 1f),
)
