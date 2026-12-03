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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.filesetu.core.AppLang
import app.filesetu.core.AppSettings
import app.filesetu.core.LocalLang
import app.filesetu.core.ThemeMode

@Immutable
data class FsColors(
    val isDark: Boolean,
    val canvas: Color,
    val cardBg: Color,
    val cardElevated: Color,
    val cardBorder: Color,
    val dialogBg: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentContainer: Color,
    val accentBorder: Color,
    val onAccent: Color,
    val pillIdleBg: Color,
    val pillIdleBorder: Color,
    val pillSelectedBg: Color,
    val pillSelectedBorder: Color,
    val pillSelectedText: Color,
    val success: Color,
    val successBg: Color,
    val successBorder: Color,
    val warning: Color,
    val warningBg: Color,
    val warningBorder: Color,
    val danger: Color,
    val dangerBg: Color,
    val dangerBorder: Color,
    val info: Color,
    val infoBg: Color,
    val orange: Color,
    val orangeBg: Color,
)

val LocalFsColors = staticCompositionLocalOf {
    buildFsColors(FallbackDarkScheme, isDark = true, pureBlack = true)
}

private val FallbackDarkScheme = darkColorScheme(
    primary = Color(0xFF9CD67D),
    onPrimary = Color(0xFF123800),
    primaryContainer = Color(0xFF205107),
    onPrimaryContainer = Color(0xFFB7F397),
    secondary = Color(0xFFBDCBB0),
    onSecondary = Color(0xFF283420),
    secondaryContainer = Color(0xFF3E4A35),
    onSecondaryContainer = Color(0xFFD9E7CB),
    tertiary = Color(0xFFA0CFD0),
    onTertiary = Color(0xFF003738),
    background = Color(0xFF0A0D0A),
    onBackground = Color(0xFFE3E7DF),
    surface = Color(0xFF111511),
    onSurface = Color(0xFFE3E7DF),
    surfaceVariant = Color(0xFF1B211B),
    onSurfaceVariant = Color(0xFFA5B0A0),
    outline = Color(0xFF3A4438),
    outlineVariant = Color(0xFF262D25),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val FallbackLightScheme = lightColorScheme(
    primary = Color(0xFF2E6B1E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F5C4),
    onPrimaryContainer = Color(0xFF0B2903),
    secondary = Color(0xFF53634A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6E8C9),
    onSecondaryContainer = Color(0xFF111F0B),
    tertiary = Color(0xFF1F6A6D),
    onTertiary = Color.White,
    background = Color(0xFFF5F7F3),
    onBackground = Color(0xFF181D17),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF181D17),
    surfaceVariant = Color(0xFFE9EFE5),
    onSurfaceVariant = Color(0xFF475244),
    outline = Color(0xFF747E70),
    outlineVariant = Color(0xFFC5CFC1),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val MorpheTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

private fun buildFsColors(scheme: ColorScheme, isDark: Boolean, pureBlack: Boolean): FsColors {
    val canvas = when {
        isDark && pureBlack -> Color(0xFF040605)
        isDark -> scheme.background
        else -> scheme.background
    }
    return if (isDark) {
        val cardBase = if (pureBlack) Color(0xFF0E120E) else scheme.surface
        val cardBg = cardBase.copy(alpha = 0.78f)
        val cardElev = scheme.surfaceVariant.copy(alpha = 0.84f)
        val accentContainer = scheme.primaryContainer.copy(alpha = 0.52f)
        FsColors(
            isDark = true,
            canvas = canvas,
            cardBg = cardBg,
            cardElevated = cardElev,
            cardBorder = scheme.outlineVariant.copy(alpha = 0.85f),
            dialogBg = Color(0xFF121612).compositeOver(canvas),
            textPrimary = scheme.onSurface,
            textMuted = scheme.onSurfaceVariant,
            accent = scheme.primary,
            accentContainer = accentContainer,
            accentBorder = scheme.primary.copy(alpha = 0.55f),
            onAccent = scheme.onPrimary,
            pillIdleBg = cardBase.copy(alpha = 0.72f),
            pillIdleBorder = scheme.outline.copy(alpha = 0.45f),
            pillSelectedBg = scheme.primaryContainer.copy(alpha = 0.72f),
            pillSelectedBorder = scheme.primary.copy(alpha = 0.80f),
            pillSelectedText = scheme.onPrimaryContainer,
            success = Color(0xFF69DC7E),
            successBg = Color(0xFF10331A).copy(alpha = 0.82f),
            successBorder = Color(0xFF2E8B45),
            warning = Color(0xFFFFB74D),
            warningBg = Color(0xFF332108).copy(alpha = 0.84f),
            warningBorder = Color(0xFFD98218),
            danger = Color(0xFFFF6E68),
            dangerBg = Color(0xFF3D1010).copy(alpha = 0.84f),
            dangerBorder = Color(0xFFC62828),
            info = Color(0xFF7CB4FF),
            infoBg = Color(0xFF10243E).copy(alpha = 0.82f),
            orange = Color(0xFFFF8A3D),
            orangeBg = Color(0xFF3A1C07).copy(alpha = 0.84f),
        )
    } else {
        FsColors(
            isDark = false,
            canvas = canvas,
            cardBg = scheme.surface.copy(alpha = 0.86f),
            cardElevated = scheme.surfaceVariant.copy(alpha = 0.90f),
            cardBorder = scheme.outlineVariant.copy(alpha = 0.90f),
            dialogBg = scheme.surface,
            textPrimary = scheme.onSurface,
            textMuted = scheme.onSurfaceVariant,
            accent = scheme.primary,
            accentContainer = scheme.primaryContainer.copy(alpha = 0.65f),
            accentBorder = scheme.primary.copy(alpha = 0.45f),
            onAccent = scheme.onPrimary,
            pillIdleBg = scheme.surface.copy(alpha = 0.84f),
            pillIdleBorder = scheme.outlineVariant,
            pillSelectedBg = scheme.primaryContainer.copy(alpha = 0.92f),
            pillSelectedBorder = scheme.primary.copy(alpha = 0.75f),
            pillSelectedText = scheme.onPrimaryContainer,
            success = Color(0xFF1B7A34),
            successBg = Color(0xFFE6F6EA).copy(alpha = 0.92f),
            successBorder = Color(0xFF7EC98F),
            warning = Color(0xFFB45309),
            warningBg = Color(0xFFFFF5E0).copy(alpha = 0.94f),
            warningBorder = Color(0xFFE5A03B),
            danger = Color(0xFFC62828),
            dangerBg = Color(0xFFFFEBEE).copy(alpha = 0.94f),
            dangerBorder = Color(0xFFE57373),
            info = Color(0xFF1565C0),
            infoBg = Color(0xFFE8F1FC).copy(alpha = 0.92f),
            orange = Color(0xFFD84315),
            orangeBg = Color(0xFFFFF0E6).copy(alpha = 0.92f),
        )
    }
}

@Composable
fun resolveIsDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun FileSetuTheme(
    settings: AppSettings,
    content: @Composable () -> Unit,
) {
    val isDark = resolveIsDark(settings.themeMode)
    val ctx = LocalContext.current
    val baseScheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        isDark -> FallbackDarkScheme
        else -> FallbackLightScheme
    }
    val scheme = if (isDark && settings.pureBlack) {
        baseScheme.copy(
            background = Color(0xFF040605),
            surface = Color(0xFF0E120E),
        )
    } else {
        baseScheme
    }
    val fsColors = buildFsColors(scheme, isDark = isDark, pureBlack = settings.pureBlack)

    CompositionLocalProvider(
        LocalFsColors provides fsColors,
        LocalLang provides settings.lang,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MorpheTypography,
            content = content,
        )
    }
}
