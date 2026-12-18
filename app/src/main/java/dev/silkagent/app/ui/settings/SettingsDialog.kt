package dev.silkagent.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.BuildConfig
import dev.silkagent.app.core.model.AgentBotPreset
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatLayoutStyle
import dev.silkagent.app.core.model.MotionMode
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.ThemeMode
import dev.silkagent.app.ui.motion.LocalSilkMotionEnabled
import dev.silkagent.app.ui.motion.SilkMotion
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.motion.moRingPulse
import dev.silkagent.app.ui.motion.moRiseIn
import dev.silkagent.app.ui.motion.moTickBounce
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.util.Locale
import java.util.UUID

enum class SettingsSection(
    val label: String,
    val icon: ImageVector,
    val group: String = "main",
    val keywords: String = "",
) {
    OVERVIEW("概览", Icons.Rounded.GridView, "main", "overview dashboard summary 首页"),
    ACCOUNT("账户", Icons.Rounded.PersonOutline, "main", "account api key token 密钥"),
    GENERAL("通用", Icons.Rounded.Settings, "main", "general prompt system 上下文"),
    APPEARANCE("外观", Icons.Rounded.Palette, "main", "appearance theme motion dark light 动效 主题 气泡 磨砂"),
    MODELS("模型", Icons.Rounded.Tune, "main", "model provider temperature deepseek claude openai"),
    TEAM("团队", Icons.Rounded.Groups, "main", "team bot agent 机器人"),
    CONNECTIONS("连接", Icons.Rounded.Link, "main", "connection endpoint local bridge baseurl"),
    TOOLS("工具", Icons.Rounded.Widgets, "main", "tools permission capability 权限"),
    PLUGINS("插件", Icons.Rounded.Extension, "main", "plugins mcp 扩展"),
    USAGE("用量", Icons.Rounded.Speed, "main", "usage token stats 统计"),
    ENGINE_PRESETS("引擎预设", Icons.Rounded.Terminal, "engine", "engine codex local runtime"),
    AGENT_PRESETS("Agent 预设", Icons.Rounded.Hub, "engine", "agent preset workflow"),
    ABOUT("关于 SilkAgent", Icons.Rounded.Info, "footer", "about version update 版本"),
}

data class SettingsOverviewStats(
    val totalSessions: Int = 0,
    val activeTasksCount: Int = 0,
    val recentTokens: Int = 0,
    val isConnected: Boolean = false,
)

@Composable
fun SettingsOverlay(
    visible: Boolean,
    settings: AppSettings,
    stats: SettingsOverviewStats,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current

    BackHandler(enabled = visible) {
        onDismiss()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 760.dp

        AnimatedVisibility(
            visible = visible,
            enter = SilkMotion.settingsBackdropEnter(motionEnabled),
            exit = SilkMotion.settingsBackdropExit(motionEnabled),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.scrim)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onDismiss,
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = if (isWide) {
                SilkMotion.settingsSheetWideEnter(motionEnabled)
            } else {
                SilkMotion.settingsSheetNarrowEnter(motionEnabled)
            },
            exit = if (isWide) {
                SilkMotion.settingsSheetWideExit(motionEnabled)
            } else {
                SilkMotion.settingsSheetNarrowExit(motionEnabled)
            },
            modifier = Modifier.align(Alignment.Center),
        ) {
            SettingsModalContent(
                isWide = isWide,
                settings = settings,
                stats = stats,
                onUpdateSettings = onUpdateSettings,
                onToast = onToast,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun SettingsModalContent(
    isWide: Boolean,
    settings: AppSettings,
    stats: SettingsOverviewStats,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    var currentSection by remember { mutableStateOf(SettingsSection.OVERVIEW) }
    var previousIndex by remember { mutableIntStateOf(0) }
    var narrowShowingDetail by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showConfigModal by remember { mutableStateOf(false) }
    var showNewBotDialog by remember { mutableStateOf(false) }

    fun navigateTo(section: SettingsSection) {
        previousIndex = currentSection.ordinal
        currentSection = section
        if (!isWide) narrowShowingDetail = true
    }

    if (showConfigModal) {
        ConfigJsonDialog(
            settings = settings,
            onCopy = { onToast("已复制配置文件 JSON") },
            onDismiss = { showConfigModal = false },
        )
    }

    if (showNewBotDialog) {
        CreateBotDialog(
            defaultModel = settings.provider.model,
            defaultPresetId = settings.provider.presetId,
            onCreate = { bot ->
                onUpdateSettings { prev ->
                    prev.copy(
                        bots = prev.bots + bot,
                        activeBotId = bot.id,
                        provider = prev.provider.copy(
                            model = bot.model,
                            systemPrompt = bot.systemPrompt,
                        ),
                    )
                }
                showNewBotDialog = false
                onToast("已创建并切换到 ${bot.name}")
            },
            onDismiss = { showNewBotDialog = false },
        )
    }

    val containerModifier = if (isWide) {
        Modifier
            .padding(horizontal = 28.dp, vertical = 24.dp)
            .widthIn(max = 1040.dp)
            .fillMaxWidth(0.9f)
            .fillMaxHeight(0.88f)
    } else {
        Modifier.fillMaxSize()
    }

    Surface(
        shape = if (isWide) RoundedCornerShape(18.dp) else RoundedCornerShape(0.dp),
        color = palette.settingsPane,
        border = if (isWide) BorderStroke(1.dp, palette.settingsCardBorder) else null,
        shadowElevation = if (isWide) 24.dp else 0.dp,
        modifier = containerModifier
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
            ),
    ) {
        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                SettingsLeftRail(
                    selected = currentSection,
                    botCount = settings.bots.size,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onSelect = ::navigateTo,
                    modifier = Modifier.width(228.dp).fillMaxHeight(),
                )
                VerticalDivider(color = palette.divider, thickness = 1.dp)
                SettingsRightPane(
                    section = currentSection,
                    forwardTransition = currentSection.ordinal >= previousIndex,
                    showBackButton = false,
                    settings = settings,
                    stats = stats,
                    onBack = {},
                    onNavigate = ::navigateTo,
                    onOpenConfig = { showConfigModal = true },
                    onOpenNewBot = { showNewBotDialog = true },
                    onUpdateSettings = onUpdateSettings,
                    onToast = onToast,
                    onDismiss = onDismiss,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            // Narrow screen: category list <-> detail pane with MO pane spring transition
            AnimatedContent(
                targetState = narrowShowingDetail,
                transitionSpec = {
                    SilkMotion.paneContentTransform(motionEnabled, forward = targetState)
                },
                label = "narrowSettingsPane",
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) { showingDetail ->
                if (!showingDetail) {
                    Column(modifier = Modifier.fillMaxSize().background(palette.settingsRail)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "设置",
                                color = palette.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            CloseCircleButton(onClick = onDismiss)
                        }
                        SettingsLeftRail(
                            selected = currentSection,
                            botCount = settings.bots.size,
                            searchQuery = searchQuery,
                            onSearchChange = { searchQuery = it },
                            onSelect = ::navigateTo,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                } else {
                    SettingsRightPane(
                        section = currentSection,
                        forwardTransition = true,
                        showBackButton = true,
                        settings = settings,
                        stats = stats,
                        onBack = { narrowShowingDetail = false },
                        onNavigate = ::navigateTo,
                        onOpenConfig = { showConfigModal = true },
                        onOpenNewBot = { showNewBotDialog = true },
                        onUpdateSettings = onUpdateSettings,
                        onToast = onToast,
                        onDismiss = onDismiss,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsLeftRail(
    selected: SettingsSection,
    botCount: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelect: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    val mainSections = remember(q) {
        SettingsSection.entries.filter {
            it.group == "main" && (q.isEmpty() || it.label.lowercase(Locale.ROOT).contains(q) || it.keywords.contains(q))
        }
    }
    val engineSections = remember(q) {
        SettingsSection.entries.filter {
            it.group == "engine" && (q.isEmpty() || it.label.lowercase(Locale.ROOT).contains(q) || it.keywords.contains(q))
        }
    }

    Column(
        modifier = modifier
            .background(palette.settingsRail)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        // Search box with "Ctrl K" badge matching screenshot
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = palette.settingsCard,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth().height(36.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("搜索", color = palette.textMuted, fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清除",
                        tint = palette.textMuted,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { onSearchChange("") },
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = palette.settingsChipBg,
                    ) {
                        Text(
                            text = "Ctrl K",
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Scrollable navigation list
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (sec in mainSections) {
                SettingsRailItem(
                    section = sec,
                    selected = sec == selected,
                    trailingCount = if (sec == SettingsSection.TEAM) botCount else null,
                    onClick = { onSelect(sec) },
                )
            }

            if (engineSections.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "引擎",
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
                for (sec in engineSections) {
                    SettingsRailItem(
                        section = sec,
                        selected = sec == selected,
                        trailingCount = null,
                        onClick = { onSelect(sec) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = palette.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(8.dp))

        // Bottom About + Version/Update pill matching screenshot footer
        val aboutSelected = selected == SettingsSection.ABOUT
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(if (aboutSelected) palette.settingsNavActiveBg else Color.Transparent)
                .clickable { onSelect(SettingsSection.ABOUT) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = if (aboutSelected) palette.settingsNavActiveIcon else palette.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "关于 SilkAgent",
                    color = if (aboutSelected) palette.textPrimary else palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (aboutSelected) FontWeight.Medium else FontWeight.Normal,
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = palette.settingsNavActiveBg,
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    color = palette.settingsNavActiveIcon,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsRailItem(
    section: SettingsSection,
    selected: Boolean,
    trailingCount: Int?,
    onClick: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) palette.settingsNavActiveBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = section.icon,
                contentDescription = null,
                tint = if (selected) palette.settingsNavActiveIcon else palette.textSecondary,
                modifier = Modifier.size(16.5.dp),
            )
            Text(
                text = section.label,
                color = if (selected) palette.textPrimary else palette.textSecondary,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingCount != null) {
            Text(
                text = trailingCount.toString(),
                color = palette.textMuted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SettingsRightPane(
    section: SettingsSection,
    forwardTransition: Boolean,
    showBackButton: Boolean,
    settings: AppSettings,
    stats: SettingsOverviewStats,
    onBack: () -> Unit,
    onNavigate: (SettingsSection) -> Unit,
    onOpenConfig: () -> Unit,
    onOpenNewBot: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current

    Column(
        modifier = modifier
            .background(palette.settingsPane)
            .padding(horizontal = 26.dp, vertical = 20.dp),
    ) {
        // Top header: Title + "打开配置文件" pill + Close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showBackButton) {
                    IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Text(
                    text = section.label,
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = onOpenConfig,
                    shape = RoundedCornerShape(9.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.moPressScale(),
                ) {
                    Text(
                        text = "打开配置文件",
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    )
                }
                CloseCircleButton(onClick = onDismiss)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Animated category content with MO soft-spring pane transition
        AnimatedContent(
            targetState = section,
            transitionSpec = {
                SilkMotion.paneContentTransform(motionEnabled, forward = forwardTransition)
            },
            label = "settingsSectionContent",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { target ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (target) {
                    SettingsSection.OVERVIEW -> OverviewDashboardSection(
                        settings = settings,
                        stats = stats,
                        onNavigate = onNavigate,
                        onSelectBot = { bot ->
                            onUpdateSettings { prev ->
                                val preset = ProviderPresets.byId(bot.presetId)
                                prev.copy(
                                    activeBotId = bot.id,
                                    provider = prev.provider.copy(
                                        presetId = preset.id,
                                        protocol = preset.protocol,
                                        model = bot.model,
                                        systemPrompt = bot.systemPrompt,
                                    ),
                                )
                            }
                            onToast("已切换至 ${bot.name} (${bot.model})")
                        },
                        onOpenNewBot = onOpenNewBot,
                        onToggleDarkLight = { targetMode ->
                            onUpdateSettings { it.copy(themeMode = targetMode) }
                        },
                    )

                    SettingsSection.APPEARANCE -> AppearanceSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings,
                        onToast = onToast,
                    )

                    SettingsSection.MODELS, SettingsSection.ACCOUNT, SettingsSection.CONNECTIONS -> ProviderConfigSection(
                        section = target,
                        settings = settings,
                        onSaveProvider = { nextProvider ->
                            onUpdateSettings { it.copy(provider = nextProvider) }
                            onToast("已保存服务商与模型配置")
                        },
                    )

                    SettingsSection.GENERAL -> GeneralSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings,
                        onToast = onToast,
                    )

                    SettingsSection.TEAM, SettingsSection.AGENT_PRESETS -> TeamSection(
                        settings = settings,
                        onSelectBot = { bot ->
                            onUpdateSettings { prev ->
                                prev.copy(
                                    activeBotId = bot.id,
                                    provider = prev.provider.copy(
                                        model = bot.model,
                                        systemPrompt = bot.systemPrompt,
                                    ),
                                )
                            }
                            onToast("已激活 ${bot.name}")
                        },
                        onDeleteBot = { botId ->
                            onUpdateSettings { prev ->
                                val remaining = prev.bots.filterNot { it.id == botId }
                                if (remaining.isEmpty()) prev
                                else prev.copy(
                                    bots = remaining,
                                    activeBotId = if (prev.activeBotId == botId) remaining.first().id else prev.activeBotId,
                                )
                            }
                            onToast("已移除 Bot")
                        },
                        onOpenNewBot = onOpenNewBot,
                    )

                    SettingsSection.TOOLS -> ToolsSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings,
                    )

                    SettingsSection.PLUGINS, SettingsSection.ENGINE_PRESETS -> PluginsAndEngineSection(
                        isEngine = target == SettingsSection.ENGINE_PRESETS,
                        settings = settings,
                        onApplyLocalPreset = { baseUrl, model ->
                            onUpdateSettings { prev ->
                                prev.copy(
                                    provider = prev.provider.copy(
                                        presetId = ProviderPresets.localEngine.id,
                                        protocol = ProviderProtocol.OPENAI_COMPATIBLE,
                                        baseUrl = baseUrl,
                                        model = model,
                                    ),
                                )
                            }
                            onToast("已套用引擎预设：$model")
                        },
                    )

                    SettingsSection.USAGE -> UsageSection(
                        stats = stats,
                        settings = settings,
                    )

                    SettingsSection.ABOUT -> AboutSection(onToast = onToast)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CloseCircleButton(onClick: () -> Unit) {
    val palette = LocalSilkPalette.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.size(32.dp).moPressScale(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = palette.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Exact recreation of the user's screenshot Overview dashboard:
 * - Top "团队" section with Bot cards (Chief, SilkCode, ...) + dashed "+ 新 Bot" card
 * - 2x3 Bento Summary Grid (模型 / 连接 / 工具 / 近7天 / 定时任务 / 外观 with dual-dot light/dark switch)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewDashboardSection(
    settings: AppSettings,
    stats: SettingsOverviewStats,
    onNavigate: (SettingsSection) -> Unit,
    onSelectBot: (AgentBotPreset) -> Unit,
    onOpenNewBot: () -> Unit,
    onToggleDarkLight: (ThemeMode) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val totalModels = remember { ProviderPresets.all.sumOf { it.suggestedModels.size } }

    // 1. 团队 Section Header
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "团队",
            color = palette.textSecondary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "Bot · ${settings.bots.size}   群聊 · 0",
            color = palette.textMuted,
            fontSize = 12.sp,
        )
    }

    // Bot Cards Row + Dashed "+ 新 Bot" Card
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        settings.bots.forEachIndexed { idx, bot ->
            val isActive = bot.id == settings.activeBotId
            Surface(
                onClick = { onSelectBot(bot) },
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(
                    width = if (isActive) 1.2.dp else 1.dp,
                    color = if (isActive) palette.accent.copy(alpha = 0.65f) else palette.settingsCardBorder,
                ),
                modifier = Modifier
                    .width(152.dp)
                    .height(122.dp)
                    .moRiseIn(key = "bot_${bot.id}", staggerIndex = idx, offsetDp = 14.dp)
                    .moPressScale(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    BotAvatarBadge(bot = bot, badgeSize = 38.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = bot.name,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = bot.model,
                        color = palette.textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Dashed "+ 新 Bot" card matching screenshot
        val dashColor = palette.settingsCardBorder
        Box(
            modifier = Modifier
                .width(152.dp)
                .height(122.dp)
                .moRiseIn(key = "bot_add", staggerIndex = settings.bots.size, offsetDp = 14.dp)
                .moPressScale()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenNewBot),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f),
                    ),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "新 Bot",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "新 Bot",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(4.dp))

    // 2. 2x3 Bento Summary Grid (3 cols on wide, 2 cols on narrow)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cols = if (maxWidth >= 560.dp) 3 else 2

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (cols == 3) {
                // Row 1: 模型 | 连接 | 工具
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Tune,
                        title = "模型",
                        staggerIndex = 0,
                        onClick = { onNavigate(SettingsSection.MODELS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = totalModels.toString(), unit = "个模型")
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BentoPillChip("DeepSeek")
                            BentoPillChip("Claude")
                            BentoPillChip("Local")
                        }
                    }

                    OverviewBentoCard(
                        icon = Icons.Rounded.Link,
                        title = "连接",
                        staggerIndex = 1,
                        onClick = { onNavigate(SettingsSection.CONNECTIONS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(
                            value = if (stats.isConnected) "1" else "0",
                            unit = "已连接",
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        BentoPillChip(ProviderPresets.byId(settings.provider.presetId).name)
                    }

                    OverviewBentoCard(
                        icon = Icons.Rounded.Widgets,
                        title = "工具",
                        staggerIndex = 2,
                        onClick = { onNavigate(SettingsSection.TOOLS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = "7", unit = "项能力")
                        Spacer(modifier = Modifier.height(10.dp))
                        BentoPillChip("插件")
                    }
                }

                // Row 2: 近 7 天 | 定时任务 | 外观
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Speed,
                        title = "近 7 天",
                        staggerIndex = 3,
                        onClick = { onNavigate(SettingsSection.USAGE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(
                            value = if (stats.recentTokens > 0) formatCompactTokens(stats.recentTokens) else "—",
                            unit = "Token",
                        )
                    }

                    OverviewBentoCard(
                        icon = Icons.Rounded.Schedule,
                        title = "定时任务",
                        staggerIndex = 4,
                        onClick = { onNavigate(SettingsSection.GENERAL) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(
                            value = stats.activeTasksCount.toString(),
                            unit = "个运行中",
                        )
                    }

                    AppearanceBentoCard(
                        settings = settings,
                        staggerIndex = 5,
                        onClick = { onNavigate(SettingsSection.APPEARANCE) },
                        onToggleDarkLight = onToggleDarkLight,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                // 2-column layout for narrower screens
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Tune,
                        title = "模型",
                        staggerIndex = 0,
                        onClick = { onNavigate(SettingsSection.MODELS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = totalModels.toString(), unit = "个模型")
                        Spacer(modifier = Modifier.height(8.dp))
                        BentoPillChip(ProviderPresets.byId(settings.provider.presetId).name)
                    }
                    OverviewBentoCard(
                        icon = Icons.Rounded.Link,
                        title = "连接",
                        staggerIndex = 1,
                        onClick = { onNavigate(SettingsSection.CONNECTIONS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = if (stats.isConnected) "1" else "0", unit = "已连接")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Widgets,
                        title = "工具",
                        staggerIndex = 2,
                        onClick = { onNavigate(SettingsSection.TOOLS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = "7", unit = "项能力")
                    }
                    OverviewBentoCard(
                        icon = Icons.Rounded.Speed,
                        title = "近 7 天",
                        staggerIndex = 3,
                        onClick = { onNavigate(SettingsSection.USAGE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(
                            value = if (stats.recentTokens > 0) formatCompactTokens(stats.recentTokens) else "—",
                            unit = "Token",
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Schedule,
                        title = "定时任务",
                        staggerIndex = 4,
                        onClick = { onNavigate(SettingsSection.GENERAL) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = stats.activeTasksCount.toString(), unit = "个运行中")
                    }
                    AppearanceBentoCard(
                        settings = settings,
                        staggerIndex = 5,
                        onClick = { onNavigate(SettingsSection.APPEARANCE) },
                        onToggleDarkLight = onToggleDarkLight,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewBentoCard(
    icon: ImageVector,
    title: String,
    staggerIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalSilkPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = modifier
            .height(136.dp)
            .moRiseIn(key = "bento_$title", staggerIndex = staggerIndex, offsetDp = 16.dp)
            .moPressScale(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = title,
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun AppearanceBentoCard(
    settings: AppSettings,
    staggerIndex: Int,
    onClick: () -> Unit,
    onToggleDarkLight: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    OverviewBentoCard(
        icon = Icons.Rounded.Palette,
        title = "外观",
        staggerIndex = staggerIndex,
        onClick = onClick,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (palette.isDark) "SilkDark" else "SilkLight",
                    color = palette.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${settings.chatLayoutStyle.label} · ${settings.motionMode.label}",
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            // Exact dual-dot Light / Dark pill switcher from user's screenshot
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .border(1.dp, palette.settingsCardBorder, RoundedCornerShape(9.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 25.dp, height = 28.dp)
                        .background(Color(0xFFF6F7FB))
                        .clickable { onToggleDarkLight(ThemeMode.LIGHT) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4F6BFF)),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 25.dp, height = 28.dp)
                        .background(Color(0xFF14151D))
                        .clickable { onToggleDarkLight(ThemeMode.DARK) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF6B8AFF)),
                    )
                }
            }
        }
    }
}

@Composable
private fun BentoMetricRow(value: String, unit: String) {
    val palette = LocalSilkPalette.current
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 26.sp,
        )
        Text(
            text = unit,
            color = palette.textMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 3.dp),
        )
    }
}

@Composable
private fun BentoPillChip(label: String) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = palette.settingsChipBg,
    ) {
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun BotAvatarBadge(bot: AgentBotPreset, badgeSize: androidx.compose.ui.unit.Dp) {
    val baseColor = Color(bot.avatarColorHex)
    Box(modifier = Modifier.size(badgeSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            if (bot.avatarIcon == "flower") {
                // Playful 4-petal coral emblem like screenshot's "asete"
                val pr = r * 0.56f
                drawCircle(baseColor, radius = pr, center = Offset(c.x - r * 0.25f, c.y - r * 0.12f))
                drawCircle(baseColor, radius = pr, center = Offset(c.x + r * 0.25f, c.y - r * 0.12f))
                drawCircle(baseColor, radius = pr, center = Offset(c.x, c.y - r * 0.34f))
                drawCircle(baseColor, radius = pr, center = Offset(c.x, c.y + r * 0.26f))
                drawCircle(Color(0xFF1A1A1E), radius = r * 0.1f, center = Offset(c.x - r * 0.14f, c.y + r * 0.04f))
                drawCircle(Color(0xFF1A1A1E), radius = r * 0.1f, center = Offset(c.x + r * 0.14f, c.y + r * 0.04f))
            } else {
                // Cobalt whale/orb emblem like screenshot's "Chief"
                drawCircle(baseColor, radius = r * 0.86f, center = c)
                drawCircle(Color.White.copy(alpha = 0.88f), radius = r * 0.42f, center = Offset(c.x + r * 0.18f, c.y - r * 0.06f))
                drawCircle(Color(0xFF1A1A2E), radius = r * 0.12f, center = Offset(c.x + r * 0.25f, c.y - r * 0.08f))
            }
        }
        if (bot.isFeatured) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = Color(0xFFFBBF24),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(14.dp),
            )
        }
    }
}

@Composable
private fun AppearanceSection(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var previewTick by remember { mutableIntStateOf(0) }
    var previewRing by remember { mutableIntStateOf(0) }
    var previewPreset by remember { mutableStateOf(SilkMotion.SpringPreset.POP) }

    SettingsSectionCard(title = "色彩主题") {
        SegmentedOptionRow(
            options = ThemeMode.entries,
            selected = settings.themeMode,
            labelOf = { it.label },
            onSelect = { onUpdateSettings { prev -> prev.copy(themeMode = it) } },
        )
    }

    SettingsSectionCard(title = "对话排版风格") {
        SegmentedOptionRow(
            options = ChatLayoutStyle.entries,
            selected = settings.chatLayoutStyle,
            labelOf = { it.label },
            onSelect = { onUpdateSettings { prev -> prev.copy(chatLayoutStyle = it) } },
        )
    }

    SettingsSectionCard(
        title = "界面动效（MO 弹簧物理引擎）",
        subtitle = "进场弹、退场干脆（snap 420/30 · pop 520/26 · soft 320/36 · bounce 0.4）",
    ) {
        SegmentedOptionRow(
            options = MotionMode.entries,
            selected = settings.motionMode,
            labelOf = { it.label },
            onSelect = { mode ->
                onUpdateSettings { prev -> prev.copy(motionMode = mode) }
                onToast("界面动效：${mode.label}")
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (preset in SilkMotion.SpringPreset.entries) {
                val dur = SilkMotion.curve(preset).durationMs
                Surface(
                    onClick = {
                        previewPreset = preset
                        previewTick++
                        previewRing++
                        onToast("试玩 ${preset.name} 弹簧 (${dur}ms)")
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (previewPreset == preset) palette.settingsNavActiveBg else palette.settingsChipBg,
                    modifier = Modifier
                        .weight(1f)
                        .moTickBounce(if (previewPreset == preset) previewTick else 0)
                        .moRingPulse(if (previewPreset == preset) previewRing else 0, palette.accent, 10.dp)
                        .moPressScale(),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = preset.name,
                            color = palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${dur}ms",
                            color = palette.textMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }

    SettingsSectionCard(title = "浮层磨砂玻璃（Android 12+ 硬件加速）") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "仅对弹窗背景施加 RenderEffect 模糊，主对话滚动零开销",
                color = palette.textSecondary,
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Switch(
                checked = settings.enableFrostedGlass,
                onCheckedChange = { onUpdateSettings { prev -> prev.copy(enableFrostedGlass = it) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = palette.accent,
                ),
            )
        }
    }
}

@Composable
private fun ProviderConfigSection(
    section: SettingsSection,
    settings: AppSettings,
    onSaveProvider: (ProviderConfig) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var presetId by remember(settings.provider.presetId) { mutableStateOf(settings.provider.presetId) }
    var protocol by remember(settings.provider.protocol) { mutableStateOf(settings.provider.protocol) }
    var baseUrl by remember(settings.provider.baseUrl) { mutableStateOf(settings.provider.baseUrl) }
    var apiKey by remember(settings.provider.apiKey) { mutableStateOf(settings.provider.apiKey) }
    var model by remember(settings.provider.model) { mutableStateOf(settings.provider.model) }
    var temperature by remember(settings.provider.temperature) { mutableFloatStateOf(settings.provider.temperature) }
    var revealKey by remember { mutableStateOf(false) }
    var savePulse by remember { mutableIntStateOf(0) }

    val activePreset = ProviderPresets.byId(presetId)

    SettingsSectionCard(title = "服务商预设") {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (preset in ProviderPresets.all) {
                val selected = preset.id == presetId
                Surface(
                    onClick = {
                        presetId = preset.id
                        protocol = preset.protocol
                        baseUrl = preset.defaultBaseUrl
                        model = preset.defaultModel
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) palette.settingsNavActiveBg else palette.settingsChipBg,
                    border = BorderStroke(
                        1.dp,
                        if (selected) palette.accent.copy(alpha = 0.7f) else palette.settingsCardBorder,
                    ),
                    modifier = Modifier.moPressScale(),
                ) {
                    Text(
                        text = preset.name,
                        color = if (selected) palette.textPrimary else palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }

    SettingsSectionCard(
        title = when (section) {
            SettingsSection.ACCOUNT -> "API 凭证"
            SettingsSection.CONNECTIONS -> "接口与协议端点"
            else -> "模型与推理参数"
        },
    ) {
        SegmentedOptionRow(
            options = ProviderProtocol.entries,
            selected = protocol,
            labelOf = { it.displayName },
            onSelect = { protocol = it },
        )
        Spacer(modifier = Modifier.height(12.dp))
        SilkOutlinedInput(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = "Base URL",
            placeholder = "https://api.deepseek.com/v1",
        )
        Spacer(modifier = Modifier.height(10.dp))
        SilkOutlinedInput(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = "API Key",
            placeholder = "sk-... (本地引擎可留空)",
            isPassword = !revealKey,
            trailing = {
                IconButton(onClick = { revealKey = !revealKey }) {
                    Icon(
                        imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        SilkOutlinedInput(
            value = model,
            onValueChange = { model = it },
            label = "当前模型 ID",
            placeholder = activePreset.defaultModel,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (suggested in activePreset.suggestedModels) {
                val chosen = suggested == model
                Surface(
                    onClick = { model = suggested },
                    shape = RoundedCornerShape(8.dp),
                    color = if (chosen) palette.settingsNavActiveBg else palette.settingsChipBg,
                ) {
                    Text(
                        text = suggested,
                        color = if (chosen) palette.settingsNavActiveIcon else palette.textSecondary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("采样温度 Temperature", color = palette.textSecondary, fontSize = 12.5.sp)
            Text(
                text = String.format(Locale.US, "%.2f", temperature),
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Slider(
            value = temperature,
            onValueChange = { temperature = it },
            valueRange = 0f..1.5f,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
            ),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = {
                savePulse++
                onSaveProvider(
                    settings.provider.copy(
                        presetId = presetId,
                        protocol = protocol,
                        baseUrl = baseUrl.trim(),
                        apiKey = apiKey.trim(),
                        model = model.trim().ifBlank { activePreset.defaultModel },
                        temperature = temperature,
                    )
                )
            },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            modifier = Modifier
                .fillMaxWidth()
                .moRingPulse(savePulse, palette.success, 10.dp)
                .moPressScale(),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("保存并立即生效", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun GeneralSection(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var prompt by remember(settings.provider.systemPrompt) { mutableStateOf(settings.provider.systemPrompt) }
    val windowOptions = listOf(32_000, 64_000, 128_000, 200_000)

    SettingsSectionCard(title = "全局系统提示词 System Prompt") {
        SilkOutlinedInput(
            value = prompt,
            onValueChange = { prompt = it },
            label = "System Prompt",
            placeholder = "定义助手角色与输出风格…",
            singleLine = false,
            minLines = 3,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                onUpdateSettings { it.copy(provider = it.provider.copy(systemPrompt = prompt)) }
                onToast("已保存系统提示词")
            },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            modifier = Modifier.moPressScale(),
        ) {
            Text("保存提示词", fontWeight = FontWeight.Medium)
        }
    }

    SettingsSectionCard(title = "上下文窗口上限（用于遥测条计算）") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (win in windowOptions) {
                val active = settings.contextWindowTokens == win
                Surface(
                    onClick = { onUpdateSettings { it.copy(contextWindowTokens = win) } },
                    shape = RoundedCornerShape(9.dp),
                    color = if (active) palette.settingsNavActiveBg else palette.settingsChipBg,
                    modifier = Modifier.weight(1f).moPressScale(),
                ) {
                    Text(
                        text = "${win / 1000}K",
                        color = if (active) palette.settingsNavActiveIcon else palette.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamSection(
    settings: AppSettings,
    onSelectBot: (AgentBotPreset) -> Unit,
    onDeleteBot: (String) -> Unit,
    onOpenNewBot: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    SettingsSectionCard(title = "已配置的 Bot（点击一键切换模型与人设）") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (bot in settings.bots) {
                val active = bot.id == settings.activeBotId
                Surface(
                    onClick = { onSelectBot(bot) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) palette.settingsNavActiveBg.copy(alpha = 0.65f) else palette.canvas,
                    border = BorderStroke(
                        1.dp,
                        if (active) palette.accent.copy(alpha = 0.7f) else palette.settingsCardBorder,
                    ),
                    modifier = Modifier.fillMaxWidth().moPressScale(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BotAvatarBadge(bot = bot, badgeSize = 36.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = bot.name,
                                    color = palette.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (active) {
                                    BentoPillChip("当前使用")
                                }
                            }
                            Text(
                                text = bot.model,
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        if (settings.bots.size > 1) {
                            IconButton(
                                onClick = { onDeleteBot(bot.id) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onOpenNewBot,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth().moPressScale(),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("新建 Bot 预设", color = palette.textPrimary)
            }
        }
    }
}

@Composable
private fun ToolsSection(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val capabilities = remember {
        listOf(
            "SSE 双协议流式解析" to "OpenAI Compatible & Anthropic 原生支持",
            "思考链时间线" to "实时计时 + 可折叠推理区块",
            "原生 Markdown 渲染" to "零 WebView，120Hz 零掉帧代码块与列表",
            "任务看板 (/task)" to "浮空清单 + 独立任务管理视图",
            "轨迹追踪" to "每轮耗时、tok/s 与工具调用审计",
            "上下文导出" to "一键导出整段 Markdown 对话",
            "MO 物理弹簧引擎" to "120Hz Choreographer 原生弹簧曲线",
        )
    }

    SettingsSectionCard(title = "Agent 执行权限模式") {
        SegmentedOptionRow(
            options = AgentPermissionMode.entries,
            selected = settings.permissionMode,
            labelOf = { it.label },
            onSelect = { onUpdateSettings { prev -> prev.copy(permissionMode = it) } },
        )
    }

    SettingsSectionCard(title = "内置 7 项原生能力") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((name, desc) in capabilities) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text(desc, color = palette.textMuted, fontSize = 12.sp)
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(palette.success),
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginsAndEngineSection(
    isEngine: Boolean,
    settings: AppSettings,
    onApplyLocalPreset: (baseUrl: String, model: String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val presets = remember {
        listOf(
            Triple("Ollama 本地推理", "http://127.0.0.1:11434/v1", "qwen2.5:14b"),
            Triple("LM Studio / vLLM", "http://127.0.0.1:1234/v1", "deepseek-r1:14b"),
            Triple("本机 DSH / OpenAI 兼容网关", "http://127.0.0.1:8080/v1", "deepseek-chat"),
        )
    }

    SettingsSectionCard(
        title = if (isEngine) "本地引擎快速接入预设" else "插件与 MCP 扩展架构",
        subtitle = if (isEngine) "已内置 Android 明文 127.0.0.1 放行策略，一键直连本地大模型服务" else "原生零 WebView 扩展层，支持标准 OpenAI Tool-Call 轨迹可视化",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((title, url, model) in presets) {
                Surface(
                    onClick = { onApplyLocalPreset(url, model) },
                    shape = RoundedCornerShape(11.dp),
                    color = palette.canvas,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth().moPressScale(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            Text("$url · $model", color = palette.textMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                        }
                        Text("套用", color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                text = "当前端点：${settings.provider.baseUrl}",
                color = palette.textMuted,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun UsageSection(
    stats: SettingsOverviewStats,
    settings: AppSettings,
) {
    val palette = LocalSilkPalette.current
    SettingsSectionCard(title = "本地会话与 Token 概览") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = palette.canvas,
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("当前会话估算", color = palette.textMuted, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${formatCompactTokens(stats.recentTokens)} tok",
                        color = palette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = palette.canvas,
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("本地会话总数", color = palette.textMuted, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${stats.totalSessions} 个",
                        color = palette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "上下文上限：${settings.contextWindowTokens / 1000}K tokens · 全部数据存储在本地 Room SQLite 数据库，绝不上传第三方。",
            color = palette.textMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun AboutSection(onToast: (String) -> Unit) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    SettingsSectionCard(title = "SilkAgent Native Workstation") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.settingsNavActiveBg,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.settingsNavActiveIcon,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column {
                Text(
                    text = "SilkAgent v${BuildConfig.VERSION_NAME}",
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Kotlin + Jetpack Compose · 120Hz 原生 AI 工作台 · MIT Open Source",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            onClick = {
                clipboard.setText(AnnotatedString("https://github.com/shuo67713-stack/SilkAgent"))
                onToast("已复制 GitHub 仓库地址")
            },
            shape = RoundedCornerShape(10.dp),
            color = palette.canvas,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth().moPressScale(),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "github.com/shuo67713-stack/SilkAgent",
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = palette.textMuted,
                    fontSize = 12.sp,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun <T> SegmentedOptionRow(
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val palette = LocalSilkPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.canvas)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (option in options) {
            val active = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) palette.settingsNavActiveBg else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(vertical = 8.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(option),
                    color = if (active) palette.textPrimary else palette.textSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SilkOutlinedInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isPassword: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalSilkPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, color = palette.textMuted, fontSize = 13.sp) },
        singleLine = singleLine,
        minLines = minLines,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = trailing,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.settingsCardBorder,
            focusedContainerColor = palette.canvas,
            unfocusedContainerColor = palette.canvas,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedLabelColor = palette.accent,
            unfocusedLabelColor = palette.textMuted,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CreateBotDialog(
    defaultModel: String,
    defaultPresetId: String,
    onCreate: (AgentBotPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var name by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(defaultModel) }
    var prompt by remember { mutableStateOf("你是 SilkAgent 专属助手，简洁直接地完成任务。") }
    var useFlower by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = { Text("新建 Bot 预设", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SilkOutlinedInput(value = name, onValueChange = { name = it }, label = "名称", placeholder = "例如：Architect")
                SilkOutlinedInput(value = model, onValueChange = { model = it }, label = "模型 ID", placeholder = defaultModel)
                SilkOutlinedInput(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = "系统提示词",
                    placeholder = "定义人设…",
                    singleLine = false,
                    minLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { useFlower = false },
                        shape = RoundedCornerShape(8.dp),
                        color = if (!useFlower) palette.settingsNavActiveBg else palette.settingsChipBg,
                    ) {
                        Text("钴蓝徽章", color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                    Surface(
                        onClick = { useFlower = true },
                        shape = RoundedCornerShape(8.dp),
                        color = if (useFlower) palette.settingsNavActiveBg else palette.settingsChipBg,
                    ) {
                        Text("珊瑚花朵", color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim().ifBlank { "Bot ${System.currentTimeMillis() % 100}" }
                    onCreate(
                        AgentBotPreset(
                            id = "bot_${UUID.randomUUID().toString().take(8)}",
                            name = cleanName,
                            model = model.trim().ifBlank { defaultModel },
                            presetId = defaultPresetId,
                            systemPrompt = prompt.trim(),
                            avatarColorHex = if (useFlower) 0xFFEF476F else 0xFF6E8BFF,
                            avatarIcon = if (useFlower) "flower" else "whale",
                            isFeatured = false,
                        )
                    )
                },
            ) {
                Text("创建", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = palette.textSecondary)
            }
        },
    )
}

@Composable
private fun ConfigJsonDialog(
    settings: AppSettings,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    val maskedKey = if (settings.provider.apiKey.length > 8) {
        settings.provider.apiKey.take(4) + "••••" + settings.provider.apiKey.takeLast(4)
    } else if (settings.provider.apiKey.isNotBlank()) {
        "••••"
    } else {
        ""
    }
    val jsonPreview = remember(settings) {
        buildString {
            appendLine("{")
            appendLine("  \"app\": \"SilkAgent\",")
            appendLine("  \"version\": \"${BuildConfig.VERSION_NAME}\",")
            appendLine("  \"themeMode\": \"${settings.themeMode.name}\",")
            appendLine("  \"motionMode\": \"${settings.motionMode.name}\",")
            appendLine("  \"chatLayoutStyle\": \"${settings.chatLayoutStyle.name}\",")
            appendLine("  \"frostedGlass\": ${settings.enableFrostedGlass},")
            appendLine("  \"permissionMode\": \"${settings.permissionMode.name}\",")
            appendLine("  \"contextWindowTokens\": ${settings.contextWindowTokens},")
            appendLine("  \"activeBotId\": \"${settings.activeBotId}\",")
            appendLine("  \"provider\": {")
            appendLine("    \"presetId\": \"${settings.provider.presetId}\",")
            appendLine("    \"protocol\": \"${settings.provider.protocol.name}\",")
            appendLine("    \"baseUrl\": \"${settings.provider.baseUrl}\",")
            appendLine("    \"model\": \"${settings.provider.model}\",")
            appendLine("    \"apiKey\": \"$maskedKey\",")
            appendLine("    \"temperature\": ${String.format(Locale.US, "%.2f", settings.provider.temperature)}")
            appendLine("  }")
            append("}")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        title = { Text("silkagent.config.json", fontFamily = FontFamily.Monospace, fontSize = 15.sp) },
        text = {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.codeBackground,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
            ) {
                Text(
                    text = jsonPreview,
                    color = palette.textPrimary,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(jsonPreview))
                    onCopy()
                },
            ) {
                Text("复制 JSON", color = palette.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = palette.textSecondary)
            }
        },
    )
}

private fun formatCompactTokens(tokens: Int): String {
    return when {
        tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000f)
        tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000f)
        else -> tokens.toString()
    }
}
