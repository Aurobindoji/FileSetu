package app.filesetu.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.filesetu.core.AppSettings
import app.filesetu.core.LocalLang
import app.filesetu.core.ThemeMode

/** A colour with the background and border that go with it. */
@Immutable
data class Tone(val fg: Color, val bg: Color, val border: Color)

@Immutable
data class FsColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val cardBorder: Color,
    val dialog: Color,
    val text: Color,
    val muted: Color,
    val onAccent: Color,
    val accent: Tone,
    val success: Tone,
    val warning: Tone,
    val danger: Tone,
    val info: Tone,
    val orange: Tone,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9CD67D), onPrimary = Color(0xFF123800),
    primaryContainer = Color(0xFF205107), onPrimaryContainer = Color(0xFFB7F397),
    secondary = Color(0xFFBDCBB0), tertiary = Color(0xFFA0CFD0),
    background = Color(0xFF0A0D0A), onBackground = Color(0xFFE3E7DF),
    surface = Color(0xFF111511), onSurface = Color(0xFFE3E7DF), onSurfaceVariant = Color(0xFFA5B0A0),
    outline = Color(0xFF6B7768), outlineVariant = Color(0xFF2E372C),
)
private val Light = lightColorScheme(
    primary = Color(0xFF2E6B1E), onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F5C4), onPrimaryContainer = Color(0xFF0B2903),
    secondary = Color(0xFF53634A), tertiary = Color(0xFF1F6A6D),
    background = Color(0xFFF5F7F3), onBackground = Color(0xFF181D17),
    surface = Color.White, onSurface = Color(0xFF181D17), onSurfaceVariant = Color(0xFF475244),
    outline = Color(0xFF747E70), outlineVariant = Color(0xFFC5CFC1),
)

private fun style(size: Int, line: Int, weight: FontWeight) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val Type = Typography(
    headlineMedium = style(24, 30, FontWeight.Bold),
    titleLarge = style(20, 26, FontWeight.Bold),
    titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(15, 22, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 17, FontWeight.Normal),
    labelLarge = style(14, 18, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 15, FontWeight.Medium),
)

private fun colorsOf(s: ColorScheme, dark: Boolean): FsColors {
    // The animated background shines through the cards a little.
    fun tone(fg: Long, bg: Long, border: Long) = Tone(Color(fg), Color(bg).copy(alpha = if (dark) 0.84f else 0.93f), Color(border))
    val accent = Tone(s.primary, s.primaryContainer.copy(alpha = if (dark) 0.55f else 0.7f), s.primary.copy(alpha = 0.5f))
    return if (dark) FsColors(
        true, s.background, s.surface.copy(alpha = 0.8f), s.outlineVariant, s.surface, s.onSurface, s.onSurfaceVariant, s.onPrimary, accent,
        success = tone(0xFF69DC7E, 0xFF10331A, 0xFF2E8B45),
        warning = tone(0xFFFFB74D, 0xFF332108, 0xFFD98218),
        danger = tone(0xFFFF8A84, 0xFF3D1010, 0xFFC62828),
        info = tone(0xFF7CB4FF, 0xFF10243E, 0xFF3E6FB0),
        orange = tone(0xFFFF9A57, 0xFF3A1C07, 0xFFB85A1C),
    ) else FsColors(
        false, s.background, s.surface.copy(alpha = 0.88f), s.outlineVariant, s.surface, s.onSurface, s.onSurfaceVariant, s.onPrimary, accent,
        success = tone(0xFF1B7A34, 0xFFE6F6EA, 0xFF7EC98F),
        warning = tone(0xFFA1490A, 0xFFFFF5E0, 0xFFE5A03B),
        danger = tone(0xFFC62828, 0xFFFFEBEE, 0xFFE57373),
        info = tone(0xFF1565C0, 0xFFE8F1FC, 0xFF90B8E8),
        orange = tone(0xFFC43C0E, 0xFFFFF0E6, 0xFFE8A080),
    )
}

val LocalFsColors = staticCompositionLocalOf { colorsOf(Dark, dark = true) }

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun FileSetuTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isDark(settings.themeMode)
    val ctx = LocalContext.current
    val scheme = remember(dark, settings.dynamicColor, settings.pureBlack, ctx) {
        val base = when {
            settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            dark -> Dark
            else -> Light
        }
        if (dark && settings.pureBlack) base.copy(background = Color.Black, surface = Color(0xFF0E120E)) else base
    }
    val colors = remember(scheme, dark) { colorsOf(scheme, dark) }
    CompositionLocalProvider(LocalFsColors provides colors, LocalLang provides settings.lang) {
        MaterialTheme(scheme, typography = Type, content = content)
    }
}
