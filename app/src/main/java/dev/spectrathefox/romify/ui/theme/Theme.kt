package dev.spectrathefox.romify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.spectrathefox.romify.data.settings.AccentSetting
import dev.spectrathefox.romify.data.settings.GlassSettings

data class NamedAccent(val name: String, val color: Color)

object Accents {
    val builtIn = listOf(
        NamedAccent("Blue", Color(0xFF0A84FF)),
        NamedAccent("Indigo", Color(0xFF5E5CE6)),
        NamedAccent("Purple", Color(0xFFBF5AF2)),
        NamedAccent("Pink", Color(0xFFFF375F)),
        NamedAccent("Red", Color(0xFFFF453A)),
        NamedAccent("Orange", Color(0xFFFF9F0A)),
        NamedAccent("Yellow", Color(0xFFFFD60A)),
        NamedAccent("Green", Color(0xFF30D158)),
        NamedAccent("Mint", Color(0xFF63E6E2)),
        NamedAccent("Teal", Color(0xFF40C8E0)),
        NamedAccent("Rose Gold", Color(0xFFE8B4B8)),
        NamedAccent("Graphite", Color(0xFF8E8E93)),
    )

    fun resolve(setting: AccentSetting): Color =
        builtIn.getOrNull(setting.builtInIndex)?.color ?: Color(setting.custom.toInt())
}

@Immutable
data class RomifyColors(
    val accent: Color,
    val onAccent: Color,
    val text: Color = Color.White,
    val textSecondary: Color = Color.White.copy(alpha = 0.66f),
    val textTertiary: Color = Color.White.copy(alpha = 0.42f),
    val success: Color = Color(0xFF30D158),
    val warning: Color = Color(0xFFFF9F0A),
    val danger: Color = Color(0xFFFF453A),
    val base: Color = Color(0xFF07080C),
)

val LocalRomifyColors = staticCompositionLocalOf { RomifyColors(Color(0xFF0A84FF), Color.White) }
val LocalGlassSettings = staticCompositionLocalOf { GlassSettings() }

object Romify {
    val colors: RomifyColors @Composable get() = LocalRomifyColors.current
    val glass: GlassSettings @Composable get() = LocalGlassSettings.current
}

private val typography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun RomifyTheme(accent: Color, glass: GlassSettings, content: @Composable () -> Unit) {
    val onAccent = if (accent.luminance() > 0.55f) Color.Black else Color.White
    val colors = RomifyColors(accent = accent, onAccent = onAccent)
    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        secondary = lerp(accent, Color.White, 0.3f),
        background = colors.base,
        surface = Color(0xFF15171D),
        onSurface = Color.White,
        onBackground = Color.White,
    )
    MaterialTheme(colorScheme = scheme, typography = typography) {
        CompositionLocalProvider(
            LocalRomifyColors provides colors,
            LocalGlassSettings provides glass,
            content = content,
        )
    }
}

fun Color.toHex(): String {
    val argb = (alpha * 255).toInt() shl 24 or ((red * 255).toInt() shl 16) or ((green * 255).toInt() shl 8) or (blue * 255).toInt()
    return "#%06X".format(argb and 0xFFFFFF)
}

fun parseHexColor(text: String): Color? {
    val s = text.trim().removePrefix("#")
    val v = s.toLongOrNull(16) ?: return null
    return when (s.length) {
        6 -> Color((0xFF000000 or v).toInt())
        8 -> Color(v.toInt())
        else -> null
    }
}
