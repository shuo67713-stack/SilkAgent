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
    val surfaceHover: Color,
    val glassBorder: Color,
    val divider: Color,
    val userBubble: Color,
    val userBubbleText: Color,
    val codeBackground: Color,
    val codeHeader: Color,
    val inlineCodeBg: Color,
    val inlineCodeBorder: Color,
    val thinkingBg: Color,
    val accent: Color,
    val accentSoft: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val danger: Color,
    val scrim: Color,
    val settingsRail: Color,
    val settingsPane: Color,
    val settingsCard: Color,
    val settingsCardBorder: Color,
    val settingsNavActiveBg: Color,
    val settingsNavActiveIcon: Color,
    val settingsChipBg: Color,
)

/**
 * Neutral graphite-charcoal workstation dark theme inspired by flagship desktop AI studios.
 */
private val DarkSilkPalette = SilkPalette(
    isDark = true,
    canvas = Color(0xFF171719),
    sidebar = Color(0xFF131315),
    surfaceGlass = Color(0xFF202024),
    surfaceElevated = Color(0xFF232328),
    surfaceHover = Color(0xFF2A2A30),
    glassBorder = Color(0xFF313138),
    divider = Color(0xFF242429),
    userBubble = Color(0xFF27272D),
    userBubbleText = Color(0xFFF3F4F6),
    codeBackground = Color(0xFF121215),
    codeHeader = Color(0xFF1C1C20),
    inlineCodeBg = Color(0xFF26272D),
    inlineCodeBorder = Color(0xFF363842),
    thinkingBg = Color(0xFF1C1C20),
    accent = Color(0xFF6B8AFF),
    accentSoft = Color(0x226B8AFF),
    success = Color(0xFF34D399),
    successSoft = Color(0x1E34D399),
    warning = Color(0xFFFBBF24),
    textPrimary = Color(0xFFECEEF2),
    textSecondary = Color(0xFFA1A5B0),
    textMuted = Color(0xFF6F7480),
    danger = Color(0xFFF87171),
    scrim = Color(0xB3070709),
    settingsRail = Color(0xFF141416),
    settingsPane = Color(0xFF17171A),
    settingsCard = Color(0xFF1E1E22),
    settingsCardBorder = Color(0xFF2B2B31),
    settingsNavActiveBg = Color(0xFF282D44),
    settingsNavActiveIcon = Color(0xFF6A8CFF),
    settingsChipBg = Color(0xFF2A2A30),
)

private val LightSilkPalette = SilkPalette(
    isDark = false,
    canvas = Color(0xFFF8F9FA),
    sidebar = Color(0xFFF1F3F6),
    surfaceGlass = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceHover = Color(0xFFE9ECF1),
    glassBorder = Color(0xFFE0E3EA),
    divider = Color(0xFFE5E7EE),
    userBubble = Color(0xFFEBEFF7),
    userBubbleText = Color(0xFF111827),
    codeBackground = Color(0xFFF2F4F8),
    codeHeader = Color(0xFFE6EAF0),
    inlineCodeBg = Color(0xFFEDF0F5),
    inlineCodeBorder = Color(0xFFD5DBE6),
    thinkingBg = Color(0xFFF1F4F9),
    accent = Color(0xFF3B63F6),
    accentSoft = Color(0x183B63F6),
    success = Color(0xFF10B981),
    successSoft = Color(0x1A10B981),
    warning = Color(0xFFD97706),
    textPrimary = Color(0xFF14161B),
    textSecondary = Color(0xFF525866),
    textMuted = Color(0xFF8A909E),
    danger = Color(0xFFDC2626),
    scrim = Color(0x66111827),
    settingsRail = Color(0xFFF2F3F7),
    settingsPane = Color(0xFFF9FAFC),
    settingsCard = Color(0xFFFFFFFF),
    settingsCardBorder = Color(0xFFE3E6EE),
    settingsNavActiveBg = Color(0xFFE6ECFF),
    settingsNavActiveIcon = Color(0xFF3B63F6),
    settingsChipBg = Color(0xFFEDF0F6),
)

val LocalSilkPalette = staticCompositionLocalOf { DarkSilkPalette }

private val SilkTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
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
            surfaceVariant = palette.surfaceHover,
            outline = palette.glassBorder,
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
            surfaceVariant = palette.surfaceHover,
            outline = palette.glassBorder,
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
