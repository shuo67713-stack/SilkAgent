package dev.silkagent.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.ThemeMode

@Immutable
data class SilkPalette(
    val isDark: Boolean,
    val canvas: Color,
    val sidebar: Color,
    val surfaceGlass: Color,
    val surfaceElevated: Color,
    val glassBorder: Color,
    val userBubble: Color,
    val userBubbleText: Color,
    val codeBackground: Color,
    val codeHeader: Color,
    val inlineCodeBg: Color,
    val thinkingBg: Color,
    val accent: Color,
    val accentSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val danger: Color,
    val scrim: Color,
)

private val DarkSilkPalette = SilkPalette(
    isDark = true,
    canvas = Color(0xFF0B0E14),
    sidebar = Color(0xE6111621),
    surfaceGlass = Color(0xCC161C29),
    surfaceElevated = Color(0xFF1A2233),
    glassBorder = Color(0x24FFFFFF),
    userBubble = Color(0xFF1F2A40),
    userBubbleText = Color(0xFFF1F5F9),
    codeBackground = Color(0xFF0F141E),
    codeHeader = Color(0xFF161E2E),
    inlineCodeBg = Color(0x2838BDF8),
    thinkingBg = Color(0xFF131926),
    accent = Color(0xFF60A5FA),
    accentSoft = Color(0x2460A5FA),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    danger = Color(0xFFF87171),
    scrim = Color(0x8804070D),
)

private val LightSilkPalette = SilkPalette(
    isDark = false,
    canvas = Color(0xFFF6F8FC),
    sidebar = Color(0xEBFFFFFF),
    surfaceGlass = Color(0xDBFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    glassBorder = Color(0x140F172A),
    userBubble = Color(0xFFE7EFFD),
    userBubbleText = Color(0xFF0F172A),
    codeBackground = Color(0xFFF1F5F9),
    codeHeader = Color(0xFFE2E8F0),
    inlineCodeBg = Color(0x182563EB),
    thinkingBg = Color(0xFFEDF2FA),
    accent = Color(0xFF2563EB),
    accentSoft = Color(0x1A2563EB),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF94A3B8),
    danger = Color(0xFFDC2626),
    scrim = Color(0x550F172A),
)

val LocalSilkPalette = staticCompositionLocalOf { DarkSilkPalette }

private val SilkTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

@Composable
fun SilkTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val palette = if (isDark) DarkSilkPalette else LightSilkPalette
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            background = palette.canvas,
            surface = palette.surfaceElevated,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            background = palette.canvas,
            surface = palette.surfaceElevated,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.danger,
        )
    }

    CompositionLocalProvider(LocalSilkPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SilkTypography,
            content = content,
        )
    }
}
