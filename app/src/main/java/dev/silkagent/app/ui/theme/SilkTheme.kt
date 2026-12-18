package dev.silkagent.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.CustomThemePack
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

object SilkThemeCatalog {
    val builtIns: List<CustomThemePack> = listOf(
        CustomThemePack(
            id = "theme_graphite",
            name = "深炭黑",
            author = "SilkAgent",
            description = "默认旗舰级中性深炭灰工作台，低眩光高对比",
            isDark = true,
            canvasHex = 0xFF171719,
            sidebarHex = 0xFF131315,
            surfaceHex = 0xFF202024,
            cardHex = 0xFF1E1E22,
            borderHex = 0xFF2B2B31,
            accentHex = 0xFF6B8AFF,
            textPrimaryHex = 0xFFECEEF2,
            textSecondaryHex = 0xFFA1A5B0,
        ),
        CustomThemePack(
            id = "theme_soft_light",
            name = "柔光白",
            author = "SilkAgent",
            description = "清爽通透的浅色办公主题，日间高可读性",
            isDark = false,
            canvasHex = 0xFFF8F9FA,
            sidebarHex = 0xFFF1F3F6,
            surfaceHex = 0xFFFFFFFF,
            cardHex = 0xFFFFFFFF,
            borderHex = 0xFFE3E6EE,
            accentHex = 0xFF3B63F6,
            textPrimaryHex = 0xFF14161B,
            textSecondaryHex = 0xFF525866,
        ),
        CustomThemePack(
            id = "theme_oled_obsidian",
            name = "纯黑 OLED",
            author = "SilkAgent",
            description = "AMOLED 纯黑省电画布，深邃黑曜石质感",
            isDark = true,
            canvasHex = 0xFF000000,
            sidebarHex = 0xFF08080A,
            surfaceHex = 0xFF111114,
            cardHex = 0xFF121216,
            borderHex = 0xFF23232A,
            accentHex = 0xFF7C9BFF,
            textPrimaryHex = 0xFFF4F5F7,
            textSecondaryHex = 0xFF9CA3AF,
        ),
        CustomThemePack(
            id = "theme_tokyo_night",
            name = "东京夜幕",
            author = "SilkAgent",
            description = "经典代码编辑器蓝紫夜景配色，长时间编码更舒适",
            isDark = true,
            canvasHex = 0xFF1A1B26,
            sidebarHex = 0xFF16161E,
            surfaceHex = 0xFF24283B,
            cardHex = 0xFF1F2335,
            borderHex = 0xFF2F3549,
            accentHex = 0xFF7AA2F7,
            textPrimaryHex = 0xFFC0CAF5,
            textSecondaryHex = 0xFF9AA5CE,
        ),
        CustomThemePack(
            id = "theme_nord_frost",
            name = "北欧极光",
            author = "SilkAgent",
            description = "冷静克制的 Nord 极地蓝灰与冰青点缀",
            isDark = true,
            canvasHex = 0xFF242933,
            sidebarHex = 0xFF1E222A,
            surfaceHex = 0xFF2E3440,
            cardHex = 0xFF2B303B,
            borderHex = 0xFF3B4252,
            accentHex = 0xFF88C0D0,
            textPrimaryHex = 0xFFECEFF4,
            textSecondaryHex = 0xFFD8DEE9,
        ),
        CustomThemePack(
            id = "theme_emerald_studio",
            name = "翡翠终端",
            author = "SilkAgent",
            description = "深林墨绿与青翠高亮，适合系统运维与命令行任务",
            isDark = true,
            canvasHex = 0xFF101715,
            sidebarHex = 0xFF0C1210,
            surfaceHex = 0xFF18221F,
            cardHex = 0xFF16201D,
            borderHex = 0xFF253530,
            accentHex = 0xFF34D399,
            textPrimaryHex = 0xFFE6F4EF,
            textSecondaryHex = 0xFF98B5AA,
        ),
        CustomThemePack(
            id = "theme_warm_paper",
            name = "暖纸阅读",
            author = "SilkAgent",
            description = "低蓝光羊皮纸浅色护眼配色，适合长文阅读与写作",
            isDark = false,
            canvasHex = 0xFFF7F3EA,
            sidebarHex = 0xFFEFE9DC,
            surfaceHex = 0xFFFCF9F2,
            cardHex = 0xFFFFFDF8,
            borderHex = 0xFFE2DACB,
            accentHex = 0xFFC26D2D,
            textPrimaryHex = 0xFF2B241D,
            textSecondaryHex = 0xFF6B5E50,
        ),
    )

    fun toPalette(pack: CustomThemePack): SilkPalette {
        val canvas = Color(pack.canvasHex)
        val sidebar = Color(pack.sidebarHex)
        val surface = Color(pack.surfaceHex)
        val card = Color(pack.cardHex)
        val border = Color(pack.borderHex)
        val accent = Color(pack.accentHex)
        val textPrimary = Color(pack.textPrimaryHex)
        val textSecondary = Color(pack.textSecondaryHex)
        val muted = textSecondary.copy(alpha = 0.72f)
        val base = if (pack.isDark) DarkSilkPalette else LightSilkPalette
        return base.copy(
            isDark = pack.isDark,
            canvas = canvas,
            sidebar = sidebar,
            surfaceGlass = surface,
            surfaceElevated = surface,
            surfaceHover = if (pack.isDark) surface.copy(alpha = 0.92f) else border.copy(alpha = 0.45f),
            glassBorder = border,
            divider = border.copy(alpha = 0.85f),
            userBubble = if (pack.isDark) surface else accent.copy(alpha = 0.12f),
            userBubbleText = textPrimary,
            codeBackground = sidebar,
            codeHeader = card,
            inlineCodeBg = surface,
            inlineCodeBorder = border,
            thinkingBg = card,
            accent = accent,
            accentSoft = accent.copy(alpha = if (pack.isDark) 0.18f else 0.12f),
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            textMuted = muted,
            settingsRail = sidebar,
            settingsPane = canvas,
            settingsCard = card,
            settingsCardBorder = border,
            settingsNavActiveBg = accent.copy(alpha = if (pack.isDark) 0.22f else 0.14f),
            settingsNavActiveIcon = accent,
            settingsChipBg = if (pack.isDark) surface else border.copy(alpha = 0.55f),
        )
    }

    fun resolve(
        themeMode: ThemeMode,
        activeThemeId: String,
        customThemes: List<CustomThemePack>,
        systemDark: Boolean,
    ): SilkPalette {
        if (activeThemeId.isNotBlank() && activeThemeId != "auto") {
            val found = (builtIns + customThemes).firstOrNull { it.id == activeThemeId }
            if (found != null) return toPalette(found)
        }
        val isDark = when (themeMode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        return if (isDark) DarkSilkPalette else LightSilkPalette
    }
}

private val SilkTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 21.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 17.sp,
    ),
)

@Composable
fun SilkTheme(
    themeMode: ThemeMode,
    activeThemeId: String = "auto",
    customThemes: List<CustomThemePack> = emptyList(),
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val palette = remember(themeMode, activeThemeId, customThemes, systemDark) {
        SilkThemeCatalog.resolve(
            themeMode = themeMode,
            activeThemeId = activeThemeId,
            customThemes = customThemes,
            systemDark = systemDark,
        )
    }
    val colorScheme = remember(palette) {
        if (palette.isDark) {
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
    }

    CompositionLocalProvider(LocalSilkPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SilkTypography,
            content = content,
        )
    }
}
