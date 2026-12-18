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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.silkagent.app.core.kernel.KernelMetrics
import dev.silkagent.app.core.kernel.LocalPortService
import dev.silkagent.app.core.market.MarketCatalogState
import dev.silkagent.app.core.model.AgentBotPreset
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatLayoutStyle
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.MotionMode
import dev.silkagent.app.core.model.PrivilegeMode
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.SavedChannelProfile
import dev.silkagent.app.core.model.ThemeMode
import dev.silkagent.app.core.privilege.PrivilegeStatus
import dev.silkagent.app.core.transport.ConnectionProbeResult
import dev.silkagent.app.ui.market.PluginMarketCallbacks
import dev.silkagent.app.ui.market.PluginMarketHub
import dev.silkagent.app.ui.motion.LocalSilkMotionEnabled
import dev.silkagent.app.ui.motion.SilkMotion
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.motion.moRingPulse
import dev.silkagent.app.ui.motion.moRiseIn
import dev.silkagent.app.ui.motion.moTickBounce
import dev.silkagent.app.ui.theme.LocalSilkPalette
import dev.silkagent.app.ui.theme.SilkThemeCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class SettingsSection(
    val label: String,
    val icon: ImageVector,
    val group: String = "main",
    val keywords: String = "",
) {
    OVERVIEW("概览", Icons.Rounded.GridView, "main", "概览 首页 总览"),
    ACCOUNT("渠道与密钥", Icons.Rounded.PersonOutline, "main", "账户 密钥 中转站 api key"),
    GENERAL("通用", Icons.Rounded.Settings, "main", "通用 提示词 上下文"),
    APPEARANCE("外观与动效", Icons.Rounded.Palette, "main", "外观 主题 动效 气泡 磨砂 弹簧"),
    MODELS("模型", Icons.Rounded.Tune, "main", "模型 服务商 中转站 codex 反重力 claude deepseek"),
    TEAM("智能体团队", Icons.Rounded.Groups, "main", "团队 智能体 助手 人设"),
    CONNECTIONS("连接与测速", Icons.Rounded.Link, "main", "连接 中转站 测速 网关"),
    TOOLS("工具与策略", Icons.Rounded.Widgets, "main", "工具 权限 能力"),
    MARKETPLACE("插件市场", Icons.Rounded.Storefront, "main", "插件 市场 主题 社区 dsh 技能 工具 备份"),
    USAGE("用量统计", Icons.Rounded.Speed, "main", "用量 token 统计"),
    KERNEL_PRIVILEGE("系统与权限", Icons.Rounded.Security, "engine", "权限 调度 root shizuku 终端"),
    ENGINE_PRESETS("引擎快速接入", Icons.Rounded.Terminal, "engine", "引擎 反重力 codex 本地 ollama dsh 中转"),
    AGENT_PRESETS("智能体预设", Icons.Rounded.Hub, "engine", "预设 工作流"),
    ABOUT("关于 SilkAgent", Icons.Rounded.Info, "footer", "关于 版本 开源"),
}

data class SettingsOverviewStats(
    val totalSessions: Int = 0,
    val activeTasksCount: Int = 0,
    val recentTokens: Int = 0,
    val isConnected: Boolean = false,
    val kernelMetrics: KernelMetrics = KernelMetrics(),
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus(),
    val discoveredLocalServices: List<LocalPortService> = emptyList(),
)

@Composable
fun SettingsOverlay(
    visible: Boolean,
    initialSection: SettingsSection = SettingsSection.OVERVIEW,
    settings: AppSettings,
    stats: SettingsOverviewStats,
    marketCatalog: MarketCatalogState,
    marketCallbacks: PluginMarketCallbacks,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onScanLocalEngines: suspend () -> List<LocalPortService>,
    onRefreshPrivilege: () -> Unit,
    onRequestShizuku: () -> Boolean,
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
            CompositionLocalProvider(LocalSettingsVisible provides visible) {
                SettingsModalContent(
                    isWide = isWide,
                    initialSection = initialSection,
                    settings = settings,
                    stats = stats,
                    marketCatalog = marketCatalog,
                    marketCallbacks = marketCallbacks,
                    onUpdateSettings = onUpdateSettings,
                    onTestConnection = onTestConnection,
                    onFetchModels = onFetchModels,
                    onScanLocalEngines = onScanLocalEngines,
                    onRefreshPrivilege = onRefreshPrivilege,
                    onRequestShizuku = onRequestShizuku,
                    onToast = onToast,
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

// AnimatedVisibility retains exiting editors. Cancel jobs at the start of the exit.
private val LocalSettingsVisible = compositionLocalOf { true }

@Composable
private fun SettingsModalContent(
    isWide: Boolean,
    initialSection: SettingsSection,
    settings: AppSettings,
    stats: SettingsOverviewStats,
    marketCatalog: MarketCatalogState,
    marketCallbacks: PluginMarketCallbacks,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onScanLocalEngines: suspend () -> List<LocalPortService>,
    onRefreshPrivilege: () -> Unit,
    onRequestShizuku: () -> Boolean,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    var currentSection by remember(initialSection) { mutableStateOf(initialSection) }
    var previousIndex by remember { mutableIntStateOf(initialSection.ordinal) }
    var narrowShowingDetail by remember(initialSection) { mutableStateOf(initialSection != SettingsSection.OVERVIEW) }
    var searchQuery by remember { mutableStateOf("") }
    var showConfigModal by remember { mutableStateOf(false) }
    var showGuideModal by remember { mutableStateOf(false) }
    var showNewBotDialog by remember { mutableStateOf(false) }
    var showImportPluginDialog by remember { mutableStateOf(false) }

    LaunchedEffect(initialSection) {
        currentSection = initialSection
        if (!isWide && initialSection != SettingsSection.OVERVIEW) {
            narrowShowingDetail = true
        }
    }

    fun navigateTo(section: SettingsSection) {
        previousIndex = currentSection.ordinal
        currentSection = section
        if (!isWide) narrowShowingDetail = true
    }

    if (showConfigModal) {
        ConfigJsonDialog(
            settings = settings,
            onCopy = { onToast("已复制配置文件内容") },
            onDismiss = { showConfigModal = false },
        )
    }

    if (showGuideModal) {
        QuickStartGuideDialog(onDismiss = { showGuideModal = false })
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

    if (showImportPluginDialog) {
        ImportCustomPluginDialog(
            onImport = { spec ->
                onUpdateSettings { prev ->
                    prev.copy(
                        customPlugins = prev.customPlugins + spec,
                        enabledPlugins = prev.enabledPlugins + spec.id,
                    )
                }
                showImportPluginDialog = false
                onToast("已安装第三方插件：${spec.name}")
            },
            onDismiss = { showImportPluginDialog = false },
        )
    }

    val containerModifier = if (isWide) {
        Modifier
            .imePadding()
            .padding(horizontal = 28.dp, vertical = 24.dp)
            .widthIn(max = 1060.dp)
            .fillMaxWidth(0.9f)
            .fillMaxHeight(0.88f)
    } else {
        Modifier.fillMaxSize().imePadding()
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
                    enabledPluginCount = settings.enabledPlugins.size,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onSelect = ::navigateTo,
                    modifier = Modifier.width(214.dp).fillMaxHeight(),
                )
                VerticalDivider(color = palette.divider, thickness = 1.dp)
                SettingsRightPane(
                    section = currentSection,
                    forwardTransition = currentSection.ordinal >= previousIndex,
                    showBackButton = false,
                    settings = settings,
                    stats = stats,
                    marketCatalog = marketCatalog,
                    marketCallbacks = marketCallbacks,
                    onBack = {},
                    onNavigate = ::navigateTo,
                    onOpenConfig = { showConfigModal = true },
                    onOpenGuide = { showGuideModal = true },
                    onOpenNewBot = { showNewBotDialog = true },
                    onOpenImportPlugin = { showImportPluginDialog = true },
                    onUpdateSettings = onUpdateSettings,
                    onTestConnection = onTestConnection,
                    onFetchModels = onFetchModels,
                    onScanLocalEngines = onScanLocalEngines,
                    onRefreshPrivilege = onRefreshPrivilege,
                    onRequestShizuku = onRequestShizuku,
                    onToast = onToast,
                    onDismiss = onDismiss,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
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
                                text = "设置中心",
                                color = palette.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            CloseCircleButton(onClick = onDismiss)
                        }
                        SettingsLeftRail(
                            selected = currentSection,
                            botCount = settings.bots.size,
                            enabledPluginCount = settings.enabledPlugins.size,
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
                        marketCatalog = marketCatalog,
                        marketCallbacks = marketCallbacks,
                        onBack = { narrowShowingDetail = false },
                        onNavigate = ::navigateTo,
                        onOpenConfig = { showConfigModal = true },
                        onOpenGuide = { showGuideModal = true },
                        onOpenNewBot = { showNewBotDialog = true },
                        onOpenImportPlugin = { showImportPluginDialog = true },
                        onUpdateSettings = onUpdateSettings,
                        onTestConnection = onTestConnection,
                        onFetchModels = onFetchModels,
                        onScanLocalEngines = onScanLocalEngines,
                        onRefreshPrivilege = onRefreshPrivilege,
                        onRequestShizuku = onRequestShizuku,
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
    enabledPluginCount: Int,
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
        // Search box (100% Chinese)
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = palette.settingsCard,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth().height(40.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("搜索设置项", color = palette.textMuted, fontSize = 13.sp)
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
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { onSearchChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清除",
                            tint = palette.textMuted,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = palette.settingsChipBg,
                    ) {
                        Text(
                            text = "快搜",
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
                    trailingCount = when (sec) {
                        SettingsSection.TEAM -> botCount
                        SettingsSection.MARKETPLACE -> enabledPluginCount
                        else -> null
                    },
                    onClick = { onSelect(sec) },
                )
            }

            if (engineSections.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "引擎与系统",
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
                    text = "关于本应用",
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
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) palette.settingsNavActiveBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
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
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = section.label,
                color = if (selected) palette.textPrimary else palette.textSecondary,
                fontSize = 12.5.sp,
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
    marketCatalog: MarketCatalogState,
    marketCallbacks: PluginMarketCallbacks,
    onBack: () -> Unit,
    onNavigate: (SettingsSection) -> Unit,
    onOpenConfig: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenNewBot: () -> Unit,
    onOpenImportPlugin: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onScanLocalEngines: suspend () -> List<LocalPortService>,
    onRefreshPrivilege: () -> Unit,
    onRequestShizuku: () -> Boolean,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current

    Column(
        modifier = modifier
            .background(palette.settingsPane)
            .padding(
                horizontal = if (showBackButton) 16.dp else 28.dp,
                vertical = if (showBackButton) 14.dp else 22.dp,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (showBackButton) {
                    IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = section.label,
                    color = palette.textPrimary,
                    fontSize = if (showBackButton) 17.sp else 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    onClick = onOpenConfig,
                    shape = RoundedCornerShape(9.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.heightIn(min = 36.dp).moPressScale(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = if (showBackButton) 10.dp else 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (showBackButton) "配置" else "打开配置文件",
                            color = palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Surface(
                    onClick = onOpenGuide,
                    shape = RoundedCornerShape(9.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.heightIn(min = 36.dp).moPressScale(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Explore,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "引导",
                            color = palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                CloseCircleButton(onClick = onDismiss)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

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
                                prev.copy(
                                    activeBotId = bot.id,
                                    provider = prev.provider.copy(
                                        model = bot.model.ifBlank { prev.provider.model },
                                        systemPrompt = bot.systemPrompt,
                                    ),
                                )
                            }
                            val modelSuffix = bot.model.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                            onToast("已切换至 ${bot.name}$modelSuffix")
                        },
                        onOpenNewBot = onOpenNewBot,
                        onToggleDarkLight = { targetMode ->
                            onUpdateSettings { it.copy(themeMode = targetMode) }
                        },
                    )

                    SettingsSection.APPEARANCE -> AppearanceSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings,
                        onOpenThemeMarket = { onNavigate(SettingsSection.MARKETPLACE) },
                        onToast = onToast,
                    )

                    SettingsSection.MODELS -> ModelsHubSection(
                        settings = settings,
                        stats = stats,
                        onUpdateSettings = onUpdateSettings,
                        onTestConnection = onTestConnection,
                        onFetchModels = onFetchModels,
                        onScanLocalEngines = onScanLocalEngines,
                        onToast = onToast,
                    )

                    SettingsSection.ACCOUNT, SettingsSection.CONNECTIONS -> ProviderConfigSection(
                        section = target,
                        settings = settings,
                        onUpdateSettings = onUpdateSettings,
                        onTestConnection = onTestConnection,
                        onFetchModels = onFetchModels,
                        onToast = onToast,
                    )

                    SettingsSection.MARKETPLACE -> PluginMarketHub(
                        settings = settings,
                        catalog = marketCatalog,
                        callbacks = marketCallbacks,
                        onUpdateSettings = onUpdateSettings,
                        onToast = onToast,
                    )

                    SettingsSection.KERNEL_PRIVILEGE -> KernelAndPrivilegeSection(
                        settings = settings,
                        stats = stats,
                        onUpdateSettings = onUpdateSettings,
                        onRefreshPrivilege = onRefreshPrivilege,
                        onRequestShizuku = onRequestShizuku,
                        onToast = onToast,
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
                                        model = bot.model.ifBlank { prev.provider.model },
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
                            onToast("已移除智能体")
                        },
                        onOpenNewBot = onOpenNewBot,
                    )

                    SettingsSection.TOOLS -> ToolsSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings,
                    )

                    SettingsSection.ENGINE_PRESETS -> EngineQuickConnectSection(
                        settings = settings,
                        onApplyPreset = { presetId, protocol, baseUrl, path, model ->
                            onUpdateSettings { prev ->
                                prev.copy(
                                    provider = prev.provider.copy(
                                        presetId = presetId,
                                        protocol = protocol,
                                        baseUrl = baseUrl,
                                        customPath = path,
                                        model = model,
                                    ),
                                )
                            }
                            onToast("已套用协议模板，请在「模型」页面填写地址与模型")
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
        modifier = Modifier.size(38.dp).moPressScale(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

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
    val totalModels = remember(settings) {
        ModelCatalogHelper.totalConfiguredModelCount(settings)
    }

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
            text = "智能体 · ${settings.bots.size}   群聊 · 0",
            color = palette.textMuted,
            fontSize = 12.sp,
        )
    }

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
                        text = bot.model.ifBlank { "跟随当前模型" },
                        color = palette.textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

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
                    contentDescription = "新建智能体",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "新智能体",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(4.dp))

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cols = if (maxWidth >= 560.dp) 3 else 2

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (cols == 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Tune,
                        title = "模型与渠道",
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
                            BentoPillChip("中转站")
                            BentoPillChip("反重力")
                            BentoPillChip("Codex")
                        }
                    }

                    OverviewBentoCard(
                        icon = Icons.Rounded.Security,
                        title = "权限与配置",
                        staggerIndex = 1,
                        onClick = { onNavigate(SettingsSection.KERNEL_PRIVILEGE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(
                            value = if (stats.isConnected) "1" else "0",
                            unit = if (stats.isConnected) "已配置" else "待配置",
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BentoPillChip(stats.privilegeStatus.activeChannelLabel)
                            BentoPillChip(if (stats.isConnected) "需测速验在线" else "未配置")
                        }
                    }

                    OverviewBentoCard(
                        icon = Icons.Rounded.Storefront,
                        title = "插件市场",
                        staggerIndex = 2,
                        onClick = { onNavigate(SettingsSection.MARKETPLACE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = settings.enabledPlugins.size.toString(), unit = "项已装")
                        Spacer(modifier = Modifier.height(10.dp))
                        BentoPillChip("社区直连")
                    }
                }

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
                        title = "待办任务",
                        staggerIndex = 4,
                        onClick = { onNavigate(SettingsSection.GENERAL) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(
                            value = stats.activeTasksCount.toString(),
                            unit = "个进行中",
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Tune,
                        title = "模型与渠道",
                        staggerIndex = 0,
                        onClick = { onNavigate(SettingsSection.MODELS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = totalModels.toString(), unit = "个模型")
                    }
                    OverviewBentoCard(
                        icon = Icons.Rounded.Storefront,
                        title = "插件市场",
                        staggerIndex = 1,
                        onClick = { onNavigate(SettingsSection.MARKETPLACE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoMetricRow(value = settings.enabledPlugins.size.toString(), unit = "项已装")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OverviewBentoCard(
                        icon = Icons.Rounded.Security,
                        title = "系统与权限",
                        staggerIndex = 2,
                        onClick = { onNavigate(SettingsSection.KERNEL_PRIVILEGE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        BentoPillChip(stats.privilegeStatus.activeChannelLabel)
                    }
                    AppearanceBentoCard(
                        settings = settings,
                        staggerIndex = 3,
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
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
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
        val activeThemeName = remember(settings.activeThemeId, settings.customThemes, palette.isDark) {
            val all = SilkThemeCatalog.builtIns + settings.customThemes
            all.firstOrNull { it.id == settings.activeThemeId }?.name
                ?: if (palette.isDark) "深炭黑" else "柔光白"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeThemeName,
                    color = palette.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${settings.chatLayoutStyle.label} · 动效${settings.motionMode.label}",
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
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
                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF4F6BFF)))
                }
                Box(
                    modifier = Modifier
                        .size(width = 25.dp, height = 28.dp)
                        .background(Color(0xFF14151D))
                        .clickable { onToggleDarkLight(ThemeMode.DARK) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF6B8AFF)))
                }
            }
        }
    }
}

/**
 * Scheduler + Root & Shizuku Privilege Control Panel.
 */
@Composable
private fun KernelAndPrivilegeSection(
    settings: AppSettings,
    stats: SettingsOverviewStats,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRefreshPrivilege: () -> Unit,
    onRequestShizuku: () -> Boolean,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val priv = stats.privilegeStatus
    val km = stats.kernelMetrics

    SettingsSectionCard(
        title = "特权执行通道（Root / Shizuku）",
        subtitle = "为特权终端、SSH 工作区与设备体检提供底层执行权限，默认不常驻后台",
    ) {
        SegmentedOptionRow(
            options = PrivilegeMode.entries,
            selected = settings.privilegeMode,
            labelOf = { it.label },
            onSelect = { mode ->
                onUpdateSettings { it.copy(privilegeMode = mode) }
                onToast("执行通道偏好：${mode.label}")
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = palette.canvas,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("当前生效通道：${priv.activeChannelLabel}", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text("Root 状态：${priv.rootDetail}", color = if (priv.rootAvailable) palette.success else palette.textSecondary, fontSize = 12.sp)
                Text("Shizuku 状态：${priv.shizukuDetail}", color = if (priv.shizukuGranted) palette.success else palette.textSecondary, fontSize = 12.sp)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    onRefreshPrivilege()
                    onToast("已重新检测 Root 与 Shizuku 状态")
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.settingsChipBg),
                modifier = Modifier.weight(1f).moPressScale(),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("重新检测", color = palette.textPrimary, fontSize = 13.sp)
            }
            Button(
                onClick = {
                    val ok = onRequestShizuku()
                    onToast(if (ok) "已调起 Shizuku 授权弹窗" else "未检测到运行中的 Shizuku 服务，请先启动 Shizuku")
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                modifier = Modifier.weight(1f).moPressScale(),
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("申请 Shizuku 授权", fontSize = 13.sp)
            }
        }
    }

    SettingsSectionCard(
        title = "运行调度状态",
        subtitle = "独立管理网络流式、工具调用与后台任务通道，保障 120Hz 流畅渲染",
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KernelStatBox("活跃插件", "${km.activePluginCount}", Modifier.weight(1f))
            KernelStatBox("运行任务", "${km.activeJobs}", Modifier.weight(1f))
            KernelStatBox("已完成调度", "${km.completedJobs}", Modifier.weight(1f))
        }
    }
}

@Composable
private fun KernelStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.canvas,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = palette.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(label, color = palette.textMuted, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun ProviderConfigSection(
    section: SettingsSection,
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var presetId by remember(settings.provider.presetId) { mutableStateOf(settings.provider.presetId) }
    var displayName by remember(settings.provider.displayName) { mutableStateOf(settings.provider.displayName) }
    var protocol by remember(settings.provider.protocol) { mutableStateOf(settings.provider.protocol) }
    var baseUrl by remember(settings.provider.baseUrl) { mutableStateOf(settings.provider.baseUrl) }
    var customPath by remember(settings.provider.customPath) { mutableStateOf(settings.provider.customPath) }
    var customHeaders by remember(settings.provider.customHeaders) { mutableStateOf(settings.provider.customHeaders) }
    var apiKey by remember(settings.provider.apiKey) { mutableStateOf(settings.provider.apiKey) }
    var model by remember(settings.provider.model) { mutableStateOf(settings.provider.model) }
    var models by remember(settings.provider.models) { mutableStateOf(ModelCatalogHelper.cleanModelList(settings.provider.models)) }
    var temperature by remember(settings.provider.temperature) { mutableFloatStateOf(settings.provider.temperature) }
    var channelNameDraft by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var probeStatus by remember { mutableStateOf<String?>(null) }
    var isProbing by remember { mutableStateOf(false) }
    var savePulse by remember { mutableIntStateOf(0) }
    var fetchedPickerList by remember { mutableStateOf<List<String>?>(null) }
    val requestGeneration = remember { SettingsRequestGeneration() }
    var requestJob by remember { mutableStateOf<Job?>(null) }

    fun cancelCurrentProviderRequest(clearFeedback: Boolean = true) {
        requestGeneration.invalidate()
        requestJob?.cancel()
        requestJob = null
        isProbing = false
        fetchedPickerList = null
        if (clearFeedback) probeStatus = null
    }

    val editorVisible = LocalSettingsVisible.current
    DisposableEffect(requestGeneration, editorVisible) {
        if (!editorVisible) cancelCurrentProviderRequest()
        onDispose {
            requestGeneration.invalidate()
            requestJob?.cancel()
        }
    }

    LaunchedEffect(settings.provider, settings.activeChannelId) {
        cancelCurrentProviderRequest()
    }

    fun currentDraftConfig(): ProviderConfig = settings.provider.copy(
        presetId = presetId,
        displayName = displayName.trim(),
        protocol = protocol,
        baseUrl = baseUrl.trim(),
        customPath = customPath.trim(),
        customHeaders = customHeaders,
        apiKey = apiKey.trim(),
        model = model.trim(),
        models = ModelCatalogHelper.cleanModelList(
            buildList {
                addAll(models)
                if (model.isNotBlank()) add(model.trim())
            }
        ),
        temperature = temperature,
    )

    val pickerCandidates = fetchedPickerList
    if (pickerCandidates != null) {
        FetchModelsPickerDialog(
            fetchedModels = pickerCandidates,
            existingModels = models,
            onConfirm = { picked ->
                val merged = ModelCatalogHelper.cleanModelList(picked)
                models = merged
                if (model.isBlank() && merged.isNotEmpty()) {
                    model = merged.first()
                }
                fetchedPickerList = null
                probeStatus = "已选入 ${merged.size} 个模型，点击底部「保存配置」生效"
                onToast("已选入 ${merged.size} 个模型")
            },
            onDismiss = { fetchedPickerList = null },
        )
    }

    // Saved relay/provider channel switcher (unique active highlight)
    val activeSavedChannelId = remember(settings) {
        SettingsProviderHelpers.resolveActiveSavedChannelId(settings)
    }
    if (settings.savedChannels.isNotEmpty()) {
        SettingsSectionCard(title = "已保存的服务商（点击切换）") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ch in settings.savedChannels) {
                    val isSelectedChannel = ch.id == activeSavedChannelId
                    Surface(
                        onClick = {
                            cancelCurrentProviderRequest()
                            presetId = ch.config.presetId
                            displayName = ch.name
                            protocol = ch.config.protocol
                            baseUrl = ch.config.baseUrl
                            customPath = ch.config.customPath
                            customHeaders = ch.config.customHeaders
                            apiKey = ch.config.apiKey
                            model = ch.config.model
                            models = ModelCatalogHelper.modelsForConfig(ch.config)
                            temperature = ch.config.temperature
                            revealKey = false
                            onUpdateSettings { it.copy(activeChannelId = ch.id, provider = ch.config.copy(displayName = ch.name)) }
                            onToast("已切换服务商：${ch.name}")
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelectedChannel) palette.accentSoft else palette.canvas,
                        border = BorderStroke(
                            width = if (isSelectedChannel) 1.2.dp else 1.dp,
                            color = if (isSelectedChannel) palette.accent.copy(alpha = 0.7f) else palette.settingsCardBorder,
                        ),
                        modifier = Modifier.fillMaxWidth().moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = ch.name,
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isSelectedChannel) {
                                        BentoPillChip("当前")
                                    }
                                }
                                Text(
                                    "${ch.config.protocol.displayName} · ${ModelCatalogHelper.modelsForConfig(ch.config).size} 个模型",
                                    color = palette.textMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    cancelCurrentProviderRequest()
                                    onUpdateSettings { prev ->
                                        prev.copy(
                                            activeChannelId = if (prev.activeChannelId == ch.id) "" else prev.activeChannelId,
                                            savedChannels = prev.savedChannels.filterNot { it.id == ch.id },
                                        )
                                    }
                                    onToast("已删除服务商 ${ch.name}")
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    SettingsSectionCard(
        title = when (section) {
            SettingsSection.ACCOUNT -> "接口密钥与渠道鉴权"
            SettingsSection.CONNECTIONS -> "接口连接、自定义路径与测速"
            else -> "协议、模型与推理参数"
        },
    ) {
        ProtocolDropdownBox(
            selected = protocol,
            onSelect = {
                cancelCurrentProviderRequest()
                protocol = it
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        SilkOutlinedInput(
            value = baseUrl,
            onValueChange = {
                cancelCurrentProviderRequest()
                baseUrl = it
            },
            label = "接口地址",
            placeholder = "",
        )
        Spacer(modifier = Modifier.height(10.dp))
        SilkOutlinedInput(
            value = apiKey,
            onValueChange = {
                cancelCurrentProviderRequest()
                apiKey = it
            },
            label = "API Key",
            placeholder = "",
            isPassword = !revealKey,
            trailing = {
                IconButton(onClick = { revealKey = !revealKey }) {
                    Icon(
                        imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "显示或隐藏密钥",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        SilkOutlinedInput(
            value = model,
            onValueChange = {
                cancelCurrentProviderRequest()
                model = it
            },
            label = "当前模型",
            placeholder = "",
        )
        if (models.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(models, key = { it }) { m ->
                    val chosen = m == model
                    Surface(
                        onClick = {
                            cancelCurrentProviderRequest()
                            model = m
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (chosen) palette.settingsNavActiveBg else palette.settingsChipBg,
                        modifier = Modifier.heightIn(min = 34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
                            Text(
                                text = m,
                                color = if (chosen) palette.settingsNavActiveIcon else palette.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    if (!isProbing) {
                        val requestConfig = currentDraftConfig()
                        val requestId = requestGeneration.begin()
                        isProbing = true
                        requestJob = scope.launch {
                            try {
                                val result = onTestConnection(requestConfig)
                                if (!requestGeneration.isCurrent(requestId)) return@launch
                                probeStatus = result.message
                                onToast(result.message)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                if (requestGeneration.isCurrent(requestId)) {
                                    val message = error.message ?: "测速失败"
                                    probeStatus = message
                                    onToast(message)
                                }
                            } finally {
                                if (requestGeneration.isCurrent(requestId)) {
                                    isProbing = false
                                    requestJob = null
                                }
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.weight(1f).moPressScale(),
            ) {
                Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isProbing) "测速中…" else "测试连通性", color = palette.textPrimary, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = {
                    if (!isProbing) {
                        val requestConfig = currentDraftConfig()
                        val requestId = requestGeneration.begin()
                        isProbing = true
                        requestJob = scope.launch {
                            try {
                                val result = onFetchModels(requestConfig)
                                if (!requestGeneration.isCurrent(requestId)) return@launch
                                result.onSuccess { list ->
                                    fetchedPickerList = list
                                }.onFailure { error ->
                                    if (error is CancellationException) throw error
                                    val message = error.message ?: "拉取模型失败"
                                    probeStatus = message
                                    onToast(message)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                if (requestGeneration.isCurrent(requestId)) {
                                    val message = error.message ?: "拉取模型失败"
                                    probeStatus = message
                                    onToast(message)
                                }
                            } finally {
                                if (requestGeneration.isCurrent(requestId)) {
                                    isProbing = false
                                    requestJob = null
                                }
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.weight(1f).moPressScale(),
            ) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isProbing) "获取中…" else "获取模型列表", color = palette.textPrimary, fontSize = 12.sp)
            }
        }

        if (probeStatus != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(probeStatus.orEmpty(), color = palette.accent, fontSize = 12.sp)
        }

        Spacer(modifier = Modifier.height(12.dp))
        SilkOutlinedInput(
            value = customPath,
            onValueChange = {
                cancelCurrentProviderRequest()
                customPath = it
            },
            label = "自定义接口路径（留空则自动匹配协议）",
            placeholder = "",
        )
        Spacer(modifier = Modifier.height(10.dp))
        SilkOutlinedInput(
            value = customHeaders,
            onValueChange = {
                cancelCurrentProviderRequest()
                customHeaders = it
            },
            label = "自定义请求头（每行一条，格式 键: 值）",
            placeholder = "",
            singleLine = false,
            minLines = 2,
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("采样温度", color = palette.textSecondary, fontSize = 12.sp)
            Text(
                text = String.format(Locale.US, "%.2f", temperature),
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Slider(
            value = temperature,
            onValueChange = {
                cancelCurrentProviderRequest()
                temperature = it
            },
            valueRange = 0f..1.5f,
            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
        )

        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                SilkOutlinedInput(
                    value = channelNameDraft,
                    onValueChange = { channelNameDraft = it },
                    label = "服务商名称（保存为常用）",
                    placeholder = "",
                )
            }
            OutlinedButton(
                onClick = {
                    cancelCurrentProviderRequest()
                    val cfg = currentDraftConfig()
                    val label = channelNameDraft.trim()
                        .ifBlank { ModelCatalogHelper.hostLabel(cfg.baseUrl).ifBlank { "自定义服务商" } }
                    val newId = "ch_${UUID.randomUUID().toString().take(8)}"
                    val cfgNamed = cfg.copy(displayName = label)
                    onUpdateSettings { prev ->
                        prev.copy(
                            activeChannelId = newId,
                            provider = cfgNamed,
                            savedChannels = prev.savedChannels + SavedChannelProfile(
                                id = newId,
                                name = label,
                                config = cfgNamed,
                            ),
                        )
                    }
                    channelNameDraft = ""
                    onToast("已保存服务商：$label")
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.height(50.dp).moPressScale(),
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("存为服务商", color = palette.textPrimary, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                cancelCurrentProviderRequest()
                savePulse++
                val cfg = currentDraftConfig()
                onUpdateSettings { prev ->
                    val updatedChannels = if (prev.activeChannelId.isNotBlank()) {
                        prev.savedChannels.map { ch ->
                            if (ch.id == prev.activeChannelId) ch.copy(config = cfg.copy(displayName = ch.name)) else ch
                        }
                    } else prev.savedChannels
                    prev.copy(provider = cfg, savedChannels = updatedChannels)
                }
                onToast("已保存并立即生效")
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
            Text("保存配置并立即生效", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AppearanceSection(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenThemeMarket: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var previewTick by remember { mutableIntStateOf(0) }
    var previewRing by remember { mutableIntStateOf(0) }
    var previewPreset by remember { mutableStateOf(SilkMotion.SpringPreset.POP) }
    val allThemes = remember(settings.customThemes) { SilkThemeCatalog.builtIns + settings.customThemes }

    SettingsSectionCard(title = "明暗模式") {
        SegmentedOptionRow(
            options = ThemeMode.entries,
            selected = settings.themeMode,
            labelOf = { it.label },
            onSelect = { onUpdateSettings { prev -> prev.copy(themeMode = it, activeThemeId = "auto") } },
        )
    }

    SettingsSectionCard(
        title = "主题皮肤包",
        subtitle = "点选立即切换整套工作台配色；也可前往插件市场一键安装社区主题",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (pack in allThemes) {
                val active = settings.activeThemeId == pack.id
                Surface(
                    onClick = {
                        onUpdateSettings { prev ->
                            prev.copy(
                                activeThemeId = pack.id,
                                themeMode = if (pack.isDark) ThemeMode.DARK else ThemeMode.LIGHT,
                            )
                        }
                        onToast("已切换主题：${pack.name}")
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) palette.settingsNavActiveBg else palette.canvas,
                    border = BorderStroke(
                        width = if (active) 1.2.dp else 1.dp,
                        color = if (active) palette.accent else palette.settingsCardBorder,
                    ),
                    modifier = Modifier.moPressScale(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(pack.canvasHex))
                                .border(1.5.dp, Color(pack.accentHex), CircleShape),
                        )
                        Text(
                            text = pack.name,
                            color = if (active) palette.textPrimary else palette.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenThemeMarket,
            shape = RoundedCornerShape(9.dp),
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.moPressScale(),
        ) {
            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("浏览更多社区主题（插件市场）", color = palette.textPrimary, fontSize = 12.5.sp)
        }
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
        title = "界面动效（120Hz 原生弹簧引擎）",
        subtitle = "进场微弹、退场干脆；可随时关闭或跟随系统无障碍设置",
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
        ) {
            val presetLabels = listOf(
                SilkMotion.SpringPreset.SNAP to "干脆",
                SilkMotion.SpringPreset.POP to "轻弹",
                SilkMotion.SpringPreset.SOFT to "柔浮",
            )
            for ((preset, cnName) in presetLabels) {
                val dur = SilkMotion.curve(preset).durationMs
                Surface(
                    onClick = {
                        previewPreset = preset
                        previewTick++
                        previewRing++
                        onToast("试玩「$cnName」弹簧 (${dur}ms)")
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
                        Text(cnName, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("${dur}ms", color = palette.textMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    SettingsSectionCard(title = "弹窗磨砂虚化（硬件加速）") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "仅在打开设置弹窗时对背景施加虚化，主对话滚动全程零负担",
                color = palette.textSecondary,
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Switch(
                checked = settings.enableFrostedGlass,
                onCheckedChange = { onUpdateSettings { prev -> prev.copy(enableFrostedGlass = it) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
            )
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

    SettingsSectionCard(title = "全局系统提示词") {
        SilkOutlinedInput(
            value = prompt,
            onValueChange = { prompt = it },
            label = "系统提示词",
            placeholder = "定义助手角色与中文回答风格…",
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

    SettingsSectionCard(title = "上下文窗口上限（用于底部进度估算）") {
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
    SettingsSectionCard(title = "智能体预设（点击一键切换模型与系统提示词）") {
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(bot.name, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                if (active) BentoPillChip("当前使用")
                            }
                            Text(bot.model, color = palette.textSecondary, fontSize = 12.sp)
                        }
                        if (settings.bots.size > 1) {
                            IconButton(onClick = { onDeleteBot(bot.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = palette.textMuted, modifier = Modifier.size(16.dp))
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
                Text("新建智能体预设", color = palette.textPrimary)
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
    SettingsSectionCard(title = "智能体执行权限策略") {
        SegmentedOptionRow(
            options = AgentPermissionMode.entries,
            selected = settings.permissionMode,
            labelOf = { it.label },
            onSelect = { onUpdateSettings { prev -> prev.copy(permissionMode = it) } },
        )
    }

    SettingsSectionCard(title = "快捷斜杠指令一览") {
        val cmds = listOf(
            "/new" to "快速清空并开启全新会话",
            "/find-plugin 需求" to "AI 智能检索 16,000+ 社区插件与主题",
            "/task 内容" to "添加待办到任务看板（需启用任务看板插件）",
            "/shell 命令" to "经 Root / Shizuku / 普通终端运行命令并返回结果",
            "/mem 事实" to "写入本地长期记忆库，后续对话自动生效",
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((cmd, desc) in cmds) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(cmd, color = palette.accent, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
                    Text(desc, color = palette.textSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun EngineQuickConnectSection(
    settings: AppSettings,
    onApplyPreset: (presetId: String, protocol: ProviderProtocol, baseUrl: String, path: String, model: String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val localPresets = remember {
        listOf(
            EngineQuickItem("反重力 (Antigravity) 本机网关", "antigravity", ProviderProtocol.ANTIGRAVITY_GATEWAY, "http://127.0.0.1:8787/v1", "", "", "本地直连"),
            EngineQuickItem("本机 Ollama 本地推理", "local", ProviderProtocol.OPENAI_COMPATIBLE, "http://127.0.0.1:11434/v1", "", "", "本地直连"),
            EngineQuickItem("本机 DSH / LM Studio 网关", "local", ProviderProtocol.OPENAI_COMPATIBLE, "http://127.0.0.1:8080/v1", "", "", "本地直连"),
        )
    }
    val cloudPresets = remember {
        listOf(
            EngineQuickItem("OpenAI Chat Completions 协议", "relay", ProviderProtocol.OPENAI_COMPATIBLE, "", "", "", "通用中转"),
            EngineQuickItem("OpenAI Responses (Codex) 协议", "codex", ProviderProtocol.OPENAI_RESPONSES, "", "/responses", "", "Responses"),
            EngineQuickItem("Anthropic Messages 协议", "anthropic", ProviderProtocol.ANTHROPIC, "", "", "", "Claude"),
        )
    }

    SettingsSectionCard(
        title = "本机运行引擎（127.0.0.1 免密直连）",
        subtitle = "连接运行在当前设备上的本地 AI 网关或推理服务，无需配置 API Key",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (item in localPresets) {
                EngineQuickRowCard(item = item, onApply = onApplyPreset)
            }
        }
    }

    SettingsSectionCard(
        title = "云端服务商与 API 中转站模板",
        subtitle = "套用协议与路径模板后，在「模型」页面填入你的中转地址与 API Key 即可使用",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (item in cloudPresets) {
                EngineQuickRowCard(item = item, onApply = onApplyPreset)
            }
            Text(
                text = "当前地址：${settings.provider.baseUrl}",
                color = palette.textMuted,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun EngineQuickRowCard(
    item: EngineQuickItem,
    onApply: (presetId: String, protocol: ProviderProtocol, baseUrl: String, path: String, model: String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    Surface(
        onClick = { onApply(item.presetId, item.protocol, item.url, item.path, item.model) },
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(item.title, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    BentoPillChip(item.badge)
                }
                Text(
                    text = item.url.ifBlank { item.protocol.displayName },
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text("套用", color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private data class EngineQuickItem(
    val title: String,
    val presetId: String,
    val protocol: ProviderProtocol,
    val url: String,
    val path: String,
    val model: String,
    val badge: String,
)

@Composable
private fun UsageSection(
    stats: SettingsOverviewStats,
    settings: AppSettings,
) {
    val palette = LocalSilkPalette.current
    SettingsSectionCard(title = "本地会话与 Token 统计") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(11.dp), color = palette.canvas, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("当前会话估算", color = palette.textMuted, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("${formatCompactTokens(stats.recentTokens)} Token", color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
            Surface(shape = RoundedCornerShape(11.dp), color = palette.canvas, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("本地会话总数", color = palette.textMuted, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("${stats.totalSessions} 个", color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "上下文上限：${settings.contextWindowTokens / 1000}K Token · 所有记录仅存于本机数据库，绝不上传第三方。",
            color = palette.textMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun AboutSection(onToast: (String) -> Unit) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    SettingsSectionCard(title = "SilkAgent 原生 AI 工作台") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.settingsNavActiveBg,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.settingsNavActiveIcon, modifier = Modifier.size(24.dp))
                }
            }
            Column {
                Text("SilkAgent v${BuildConfig.VERSION_NAME}", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Kotlin + Jetpack Compose · 120Hz 原生架构 · MIT 开源", color = palette.textSecondary, fontSize = 12.sp)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            onClick = {
                clipboard.setText(AnnotatedString("https://github.com/shuo67713-stack/SilkAgent"))
                onToast("已复制开源仓库地址")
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text("github.com/shuo67713-stack/SilkAgent", color = palette.textPrimary, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
                }
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun BentoMetricRow(value: String, unit: String) {
    val palette = LocalSilkPalette.current
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(text = value, color = palette.textPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
        Text(text = unit, color = palette.textMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
    }
}

@Composable
private fun BentoPillChip(label: String) {
    val palette = LocalSilkPalette.current
    Surface(shape = RoundedCornerShape(6.dp), color = palette.settingsChipBg) {
        Text(text = label, color = palette.textSecondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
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
                val pr = r * 0.56f
                drawCircle(baseColor, radius = pr, center = Offset(c.x - r * 0.25f, c.y - r * 0.12f))
                drawCircle(baseColor, radius = pr, center = Offset(c.x + r * 0.25f, c.y - r * 0.12f))
                drawCircle(baseColor, radius = pr, center = Offset(c.x, c.y - r * 0.34f))
                drawCircle(baseColor, radius = pr, center = Offset(c.x, c.y + r * 0.26f))
                drawCircle(Color(0xFF1A1A1E), radius = r * 0.1f, center = Offset(c.x - r * 0.14f, c.y + r * 0.04f))
                drawCircle(Color(0xFF1A1A1E), radius = r * 0.1f, center = Offset(c.x + r * 0.14f, c.y + r * 0.04f))
            } else {
                drawCircle(baseColor, radius = r * 0.86f, center = c)
                drawCircle(Color.White.copy(alpha = 0.88f), radius = r * 0.42f, center = Offset(c.x + r * 0.18f, c.y - r * 0.06f))
                drawCircle(Color(0xFF1A1A2E), radius = r * 0.12f, center = Offset(c.x + r * 0.25f, c.y - r * 0.08f))
            }
        }
        if (bot.isFeatured) {
            Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.align(Alignment.BottomEnd).size(14.dp))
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
            Text(title, color = palette.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(subtitle, color = palette.textMuted, fontSize = 12.sp)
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
        label = if (label.isNotBlank()) ({ Text(label, fontSize = 12.sp) }) else null,
        placeholder = if (placeholder.isNotBlank()) ({ Text(placeholder, color = palette.textMuted, fontSize = 12.5.sp) }) else null,
        textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp, lineHeight = 19.sp),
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
    var prompt by remember { mutableStateOf("你是 SilkAgent 专属智能体，简洁直接地完成任务。") }
    var useFlower by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = { Text("新建智能体预设", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SilkOutlinedInput(name, { name = it }, "名称", "例如：架构师")
                SilkOutlinedInput(model, { model = it }, "模型名称", defaultModel)
                SilkOutlinedInput(prompt, { prompt = it }, "系统提示词", "定义人设…", singleLine = false, minLines = 2)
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
                    val cleanName = name.trim().ifBlank { "智能体 ${System.currentTimeMillis() % 100}" }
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
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
        },
    )
}

@Composable
private fun ImportCustomPluginDialog(
    onImport: (CustomPluginSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = { Text("导入第三方扩展插件", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SilkOutlinedInput(name, { name = it }, "插件名称", "例如：联网搜索 MCP / 私有工具网关")
                SilkOutlinedInput(desc, { desc = it }, "功能说明", "简述插件提供的能力")
                SilkOutlinedInput(endpoint, { endpoint = it }, "服务端点（可选）", "http://127.0.0.1:9000/mcp")
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) {
                        onImport(
                            CustomPluginSpec(
                                id = "custom_${UUID.randomUUID().toString().take(8)}",
                                name = clean,
                                description = desc.trim(),
                                endpointUrl = endpoint.trim(),
                            )
                        )
                    }
                },
            ) {
                Text("安装", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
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
    } else if (settings.provider.apiKey.isNotBlank()) "••••" else ""

    val jsonPreview = remember(settings) {
        buildString {
            appendLine("{")
            appendLine("  \"应用\": \"SilkAgent\",")
            appendLine("  \"版本\": \"${BuildConfig.VERSION_NAME}\",")
            appendLine("  \"主题\": \"${settings.themeMode.label}\",")
            appendLine("  \"动效\": \"${settings.motionMode.label}\",")
            appendLine("  \"排版\": \"${settings.chatLayoutStyle.label}\",")
            appendLine("  \"执行权限\": \"${settings.privilegeMode.label}\",")
            appendLine("  \"已启用插件\": ${settings.enabledPlugins.joinToString(", ", "[", "]") { "\"$it\"" }},")
            appendLine("  \"模型引擎\": {")
            appendLine("    \"协议\": \"${settings.provider.protocol.displayName}\",")
            appendLine("    \"接口地址\": \"${settings.provider.baseUrl}\",")
            appendLine("    \"模型\": \"${settings.provider.model}\",")
            appendLine("    \"密钥\": \"$maskedKey\"")
            appendLine("  }")
            append("}")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        title = { Text("当前配置文件", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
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
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(jsonPreview)); onCopy() }) {
                Text("复制配置", color = palette.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = palette.textSecondary) }
        },
    )
}

private enum class ModelsSubTab(val label: String) {
    PROVIDERS("服务商"),
    LOCAL_AGENT("本地引擎"),
    BOT_MODELS("智能体模型"),
    RELAY_TEST("中转测速"),
}

private data class ProviderRowItem(
    val id: String,
    val title: String,
    val slug: String,
    val badgeText: String,
    val badgeTint: Color,
    val modelCount: Int,
    val isConfigured: Boolean,
    val isSavedChannel: Boolean,
    val config: ProviderConfig,
)

@Composable
private fun ModelsHubSection(
    settings: AppSettings,
    stats: SettingsOverviewStats,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onScanLocalEngines: suspend () -> List<LocalPortService>,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var subTab by remember { mutableStateOf(ModelsSubTab.PROVIDERS) }
    var editingProviderId by remember { mutableStateOf<String?>(null) }
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var scanningLocal by remember { mutableStateOf(false) }
    var providerSearchQuery by remember { mutableStateOf("") }
    val probeRecords = remember { mutableStateMapOf<String, ProviderProbeSnapshot>() }

    val activeSavedChannelId = remember(settings) {
        SettingsProviderHelpers.resolveActiveSavedChannelId(settings)
    }

    val providerRows = remember(settings, activeSavedChannelId) {
        val rows = mutableListOf<ProviderRowItem>()

        for (ch in settings.savedChannels) {
            val effectiveCfg = SettingsProviderHelpers.effectiveConfigForChannel(
                settings = settings,
                channel = ch,
                activeSavedChannelId = activeSavedChannelId,
            )
            val modelCount = ModelCatalogHelper.modelsForConfig(effectiveCfg).size
            rows += ProviderRowItem(
                id = ch.id,
                title = ch.name.ifBlank { ModelCatalogHelper.hostLabel(effectiveCfg.baseUrl).ifBlank { "自定义服务商" } },
                slug = ModelCatalogHelper.hostLabel(effectiveCfg.baseUrl).ifBlank { ch.id.removePrefix("ch_") },
                badgeText = ch.name.trim().take(1).uppercase(Locale.ROOT).ifBlank { "A" },
                badgeTint = Color(0xFF6B8AFF),
                modelCount = modelCount,
                isConfigured = ModelCatalogHelper.isConfigured(effectiveCfg),
                isSavedChannel = true,
                config = effectiveCfg,
            )
        }

        if (activeSavedChannelId == null && (settings.provider.baseUrl.isNotBlank() || settings.provider.apiKey.isNotBlank() || settings.provider.models.isNotEmpty())) {
            val label = settings.provider.displayName
                .ifBlank { ModelCatalogHelper.hostLabel(settings.provider.baseUrl) }
                .ifBlank { "当前服务商" }
            rows.add(
                0,
                ProviderRowItem(
                    id = SettingsProviderHelpers.UNSAVED_ACTIVE_ROW_ID,
                    title = label,
                    slug = ModelCatalogHelper.hostLabel(settings.provider.baseUrl),
                    badgeText = label.trim().take(1).uppercase(Locale.ROOT).ifBlank { "S" },
                    badgeTint = Color(0xFF5B8DEF),
                    modelCount = ModelCatalogHelper.modelsForConfig(settings.provider).size,
                    isConfigured = ModelCatalogHelper.isConfigured(settings.provider),
                    isSavedChannel = false,
                    config = settings.provider,
                )
            )
        }
        rows
    }

    val currentProviderRowId = remember(settings, providerRows) {
        SettingsProviderHelpers.resolveCurrentRowId(
            settings = settings,
            hasUnsavedActiveRow = providerRows.any { !it.isSavedChannel },
        )
    }

    val filteredProviderRows = remember(providerRows, providerSearchQuery) {
        val q = providerSearchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) providerRows else providerRows.filter {
            it.title.lowercase(Locale.ROOT).contains(q) ||
                it.slug.lowercase(Locale.ROOT).contains(q) ||
                it.config.protocol.displayName.lowercase(Locale.ROOT).contains(q)
        }
    }

    val editingProvider = remember(providerRows, editingProviderId) {
        editingProviderId?.let { id -> providerRows.firstOrNull { it.id == id } }
    }

    if (showAddProviderDialog) {
        AddProviderDialog(
            onCreate = { name, cfg ->
                val newId = "ch_${UUID.randomUUID().toString().take(6)}"
                val namedCfg = cfg.copy(displayName = name)
                val newChannel = SavedChannelProfile(
                    id = newId,
                    name = name,
                    config = namedCfg,
                )
                onUpdateSettings { prev ->
                    prev.copy(
                        activeChannelId = newId,
                        provider = namedCfg.copy(systemPrompt = prev.provider.systemPrompt),
                        savedChannels = prev.savedChannels + newChannel,
                    )
                }
                showAddProviderDialog = false
                editingProviderId = newId
                onToast("已添加服务商「$name」，点击「获取模型列表」即可选模型")
            },
            onDismiss = { showAddProviderDialog = false },
        )
    }

    // Sub-tab strip ("服务商 | 本地引擎 | 智能体模型 | 中转测速")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        for (tab in ModelsSubTab.entries) {
            val active = subTab == tab
            Column(
                modifier = Modifier
                    .clickable {
                        subTab = tab
                        editingProviderId = null
                    }
                    .padding(bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = tab.label,
                    color = if (active) palette.textPrimary else palette.textMuted,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
                Spacer(modifier = Modifier.height(7.dp))
                Box(
                    modifier = Modifier
                        .width(if (active) 32.dp else 0.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(palette.textPrimary),
                )
            }
        }
    }

    HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

    when (subTab) {
        ModelsSubTab.PROVIDERS -> {
            if (editingProvider != null) {
                ProviderDetailEditorCard(
                    item = editingProvider,
                    probeSnapshot = probeRecords[editingProvider.id],
                    onProbeResult = { tested, record ->
                        probeRecords[editingProvider.id] = ProviderProbeSnapshot(tested, record)
                    },
                    onBack = { editingProviderId = null },
                    onSave = { nextCfg, nextName ->
                        val cleanedModels = ModelCatalogHelper.cleanModelList(
                            buildList {
                                addAll(nextCfg.models)
                                if (nextCfg.model.isNotBlank()) add(nextCfg.model)
                            }
                        )
                        val resolvedModel = when {
                            nextCfg.model.isNotBlank() && cleanedModels.any { it == nextCfg.model } -> nextCfg.model
                            cleanedModels.isNotEmpty() -> cleanedModels.first()
                            else -> ""
                        }
                        val finalCfg = nextCfg.copy(
                            displayName = nextName,
                            model = resolvedModel,
                            models = cleanedModels,
                        )
                        onUpdateSettings { prev ->
                            if (editingProvider.isSavedChannel) {
                                val updatedChannels = prev.savedChannels.map {
                                    if (it.id == editingProvider.id) it.copy(name = nextName, config = finalCfg) else it
                                }
                                prev.copy(
                                    activeChannelId = editingProvider.id,
                                    provider = finalCfg,
                                    savedChannels = updatedChannels,
                                )
                            } else {
                                val promotedId = "ch_${UUID.randomUUID().toString().take(6)}"
                                prev.copy(
                                    activeChannelId = promotedId,
                                    provider = finalCfg,
                                    savedChannels = prev.savedChannels + SavedChannelProfile(
                                        id = promotedId,
                                        name = nextName,
                                        config = finalCfg,
                                    ),
                                )
                            }
                        }
                        onToast("已保存服务商「$nextName」")
                    },
                    onDelete = {
                        probeRecords.remove(editingProvider.id)
                        onUpdateSettings { prev ->
                            if (editingProvider.isSavedChannel) {
                                val remaining = prev.savedChannels.filterNot { it.id == editingProvider.id }
                                val fallback = remaining.firstOrNull()
                                prev.copy(
                                    activeChannelId = if (prev.activeChannelId == editingProvider.id) fallback?.id.orEmpty() else prev.activeChannelId,
                                    provider = if (prev.activeChannelId == editingProvider.id) {
                                        fallback?.config ?: ProviderConfig(systemPrompt = prev.provider.systemPrompt)
                                    } else prev.provider,
                                    savedChannels = remaining,
                                )
                            } else {
                                prev.copy(
                                    activeChannelId = "",
                                    provider = ProviderConfig(systemPrompt = prev.provider.systemPrompt),
                                )
                            }
                        }
                        editingProviderId = null
                        onToast("已删除服务商「${editingProvider.title}」")
                    },
                    onTestConnection = onTestConnection,
                    onFetchModels = onFetchModels,
                    onToast = onToast,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "模型服务商 · ${providerRows.size}",
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Surface(
                        onClick = { showAddProviderDialog = true },
                        shape = RoundedCornerShape(8.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.heightIn(min = 36.dp).moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(15.dp))
                            Text("添加服务商", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                if (providerRows.size >= 5) {
                    PlainFormInputBox(
                        value = providerSearchQuery,
                        onValueChange = { providerSearchQuery = it },
                        leading = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
                        },
                        trailing = {
                            if (providerSearchQuery.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { providerSearchQuery = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = palette.textMuted, modifier = Modifier.size(15.dp))
                                }
                            }
                        },
                    )
                }

                if (providerRows.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "尚未添加模型服务商",
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "直接粘贴你的接口地址与 API Key，再获取或添加所需模型即可开始对话",
                                color = palette.textMuted,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { showAddProviderDialog = true },
                                shape = RoundedCornerShape(9.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                modifier = Modifier.moPressScale(),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("添加服务商", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                } else if (filteredProviderRows.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("未找到匹配的服务商", color = palette.textMuted, fontSize = 13.sp)
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            filteredProviderRows.forEachIndexed { idx, row ->
                                val isCurrent = row.id == currentProviderRowId
                                val statusLabels = SettingsProviderHelpers.buildStatusLabels(
                                    isConfigured = row.isConfigured,
                                    probe = probeRecords[row.id]?.resultFor(row.config),
                                )
                                val statusColor = when (statusLabels.isOnline) {
                                    true -> palette.success
                                    false -> palette.danger
                                    null -> if (statusLabels.isConfigured) palette.accent else palette.danger
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isCurrent) palette.accentSoft.copy(alpha = 0.55f) else Color.Transparent)
                                        .clickable { editingProviderId = row.id }
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(9.dp),
                                            color = if (isCurrent) palette.settingsNavActiveBg else palette.settingsChipBg,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = row.badgeText,
                                                    color = row.badgeTint,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = row.title,
                                                    color = palette.textPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (isCurrent) {
                                                    BentoPillChip("当前")
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = buildString {
                                                    if (row.slug.isNotBlank()) append("${row.slug} · ")
                                                    append("${row.modelCount} 个模型")
                                                },
                                                color = palette.textMuted,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(statusColor),
                                                )
                                                Text(
                                                    text = statusLabels.configLabel,
                                                    color = if (statusLabels.isConfigured) palette.textPrimary else palette.danger,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                            Text(
                                                text = statusLabels.onlineLabel,
                                                color = when (statusLabels.isOnline) {
                                                    true -> palette.success
                                                    false -> palette.danger
                                                    null -> palette.textMuted
                                                },
                                                fontSize = 10.5.sp,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                if (idx < filteredProviderRows.lastIndex) {
                                    HorizontalDivider(
                                        color = palette.divider,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ModelsSubTab.LOCAL_AGENT -> {
            SettingsSectionCard(
                title = "本机 AI 引擎自动发现（127.0.0.1）",
                subtitle = "一键扫描本机运行中的反重力网关、DSH 引擎、Ollama、LM Studio 端口并直连",
            ) {
                Button(
                    onClick = {
                        if (!scanningLocal) {
                            scanningLocal = true
                            scope.launch {
                                val found = onScanLocalEngines()
                                scanningLocal = false
                                onToast(if (found.isEmpty()) "未发现本机开放的 AI 引擎端口" else "扫描到 ${found.size} 个本机运行中的服务")
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    modifier = Modifier.fillMaxWidth().moPressScale(),
                ) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (scanningLocal) "正在并行扫描本机端口…" else "扫描本机引擎端口", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (stats.discoveredLocalServices.isEmpty()) {
                    Text(
                        text = "点击上方按钮扫描 8787 / 8080 / 11434 / 1234 / 3000 / 3001 / 18789 等本机常用端口。",
                        color = palette.textMuted,
                        fontSize = 12.sp,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (svc in stats.discoveredLocalServices) {
                            Surface(
                                onClick = {
                                    val isAgy = svc.port == 8787
                                    val newId = "ch_${UUID.randomUUID().toString().take(6)}"
                                    val localCfg = ProviderConfig(
                                        presetId = if (isAgy) "antigravity" else "local",
                                        displayName = svc.label,
                                        protocol = if (isAgy) ProviderProtocol.ANTIGRAVITY_GATEWAY else ProviderProtocol.OPENAI_COMPATIBLE,
                                        baseUrl = svc.suggestedUrl,
                                        systemPrompt = settings.provider.systemPrompt,
                                    )
                                    onUpdateSettings { prev ->
                                        prev.copy(
                                            activeChannelId = newId,
                                            provider = localCfg,
                                            savedChannels = prev.savedChannels + SavedChannelProfile(
                                                id = newId,
                                                name = svc.label,
                                                config = localCfg,
                                            ),
                                        )
                                    }
                                    subTab = ModelsSubTab.PROVIDERS
                                    editingProviderId = newId
                                    onToast("已接入本机服务：${svc.label}，可点击获取模型列表")
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = palette.canvas,
                                border = BorderStroke(1.dp, palette.success.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth().moPressScale(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text("${svc.label} (:${svc.port})", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(svc.suggestedUrl, color = palette.textMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                    }
                                    Text("直连", color = palette.success, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        ModelsSubTab.BOT_MODELS -> {
            SettingsSectionCard(title = "各智能体默认绑定模型") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (bot in settings.bots) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.canvas)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                BotAvatarBadge(bot = bot, badgeSize = 28.dp)
                                Column {
                                    Text(bot.name, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(bot.model.ifBlank { "跟随当前模型" }, color = palette.textMuted, fontSize = 11.5.sp)
                                }
                            }
                            TextButton(
                                onClick = {
                                    onUpdateSettings { prev ->
                                        prev.copy(
                                            bots = prev.bots.map {
                                                if (it.id == bot.id) it.copy(model = prev.provider.model, presetId = prev.provider.presetId) else it
                                            }
                                        )
                                    }
                                    val label = settings.provider.model.ifBlank { "跟随当前模型" }
                                    onToast("已将「${bot.name}」绑定为 $label")
                                },
                            ) {
                                Text("绑定当前模型", color = palette.accent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        ModelsSubTab.RELAY_TEST -> {
            ProviderConfigSection(
                section = SettingsSection.CONNECTIONS,
                settings = settings,
                onUpdateSettings = onUpdateSettings,
                onTestConnection = onTestConnection,
                onFetchModels = onFetchModels,
                onToast = onToast,
            )
        }
    }
}

@Composable
private fun ProviderDetailEditorCard(
    item: ProviderRowItem,
    probeSnapshot: ProviderProbeSnapshot?,
    onProbeResult: (ProviderConfig, ProviderProbeRecord) -> Unit,
    onBack: () -> Unit,
    onSave: (ProviderConfig, String) -> Unit,
    onDelete: () -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var title by remember(item.id) { mutableStateOf(item.title) }
    var protocol by remember(item.id) { mutableStateOf(item.config.protocol) }
    var baseUrl by remember(item.id) { mutableStateOf(item.config.baseUrl) }
    var apiKey by remember(item.id) { mutableStateOf(item.config.apiKey) }
    var activeModel by remember(item.id) { mutableStateOf(item.config.model) }
    var models by remember(item.id) { mutableStateOf(ModelCatalogHelper.modelsForConfig(item.config)) }
    var modelFilterQuery by remember(item.id) { mutableStateOf("") }
    var customPath by remember(item.id) { mutableStateOf(item.config.customPath) }
    var customHeaders by remember(item.id) { mutableStateOf(item.config.customHeaders) }
    var temperature by remember(item.id) { mutableFloatStateOf(item.config.temperature) }
    var revealKey by remember(item.id) { mutableStateOf(false) }
    var showAdvanced by remember(item.id) { mutableStateOf(false) }
    var statusText by remember(item.id) { mutableStateOf<String?>(null) }
    var busy by remember(item.id) { mutableStateOf(false) }
    var fetchedCandidates by remember(item.id) { mutableStateOf<List<String>?>(null) }
    var showManualAddModel by remember(item.id) { mutableStateOf(false) }
    val requestGeneration = remember(item.id) { SettingsRequestGeneration() }
    var requestJob by remember(item.id) { mutableStateOf<Job?>(null) }

    fun cancelCurrentProviderRequest() {
        requestGeneration.invalidate()
        requestJob?.cancel()
        requestJob = null
        busy = false
        fetchedCandidates = null
        statusText = null
    }

    val editorVisible = LocalSettingsVisible.current
    DisposableEffect(requestGeneration, editorVisible) {
        if (!editorVisible) cancelCurrentProviderRequest()
        onDispose {
            requestGeneration.invalidate()
            requestJob?.cancel()
        }
    }

    val filteredModels = remember(models, modelFilterQuery) {
        val q = modelFilterQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) models else models.filter { it.lowercase(Locale.ROOT).contains(q) }
    }

    fun buildCfg(
        overrideModel: String = activeModel,
        overrideModels: List<String> = models,
    ) = item.config.copy(
        displayName = title.trim(),
        protocol = protocol,
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        model = overrideModel.trim(),
        models = ModelCatalogHelper.cleanModelList(overrideModels),
        customPath = customPath.trim(),
        customHeaders = customHeaders,
        temperature = temperature,
    )

    val candidates = fetchedCandidates
    if (candidates != null) {
        FetchModelsPickerDialog(
            fetchedModels = candidates,
            existingModels = models,
            onConfirm = { selected ->
                val cleaned = ModelCatalogHelper.cleanModelList(selected)
                models = cleaned
                if (activeModel.isBlank() || cleaned.none { it == activeModel }) {
                    activeModel = cleaned.firstOrNull().orEmpty()
                }
                fetchedCandidates = null
                onSave(buildCfg(overrideModel = activeModel, overrideModels = cleaned), title.trim().ifBlank { item.title })
            },
            onDismiss = { fetchedCandidates = null },
        )
    }

    if (showManualAddModel) {
        ManualAddModelDialog(
            onAdd = { newModel ->
                val cleaned = ModelCatalogHelper.cleanModelList(models + newModel)
                models = cleaned
                if (activeModel.isBlank()) activeModel = newModel
                showManualAddModel = false
                onSave(buildCfg(overrideModel = activeModel, overrideModels = cleaned), title.trim().ifBlank { item.title })
            },
            onDismiss = { showManualAddModel = false },
        )
    }

    val currentConfig = item.config.copy(
        baseUrl = baseUrl.trim(), protocol = protocol, customPath = customPath.trim(),
        customHeaders = customHeaders, apiKey = apiKey.trim(), model = activeModel.trim(),
    )
    val configuredNow = ModelCatalogHelper.isConfigured(currentConfig)
    val statusLabels = SettingsProviderHelpers.buildStatusLabels(
        isConfigured = configuredNow,
        probe = probeSnapshot?.resultFor(currentConfig),
    )

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // Header row: back + badge + name + distinct "已配置/未配置" & "在线/未测速/不可达" badges
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                IconButton(
                    onClick = {
                        cancelCurrentProviderRequest()
                        onBack()
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回列表",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.settingsChipBg,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = title.trim().take(1).uppercase(Locale.ROOT).ifBlank { item.badgeText },
                            color = item.badgeTint,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.trim().ifBlank { "未命名服务商" },
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val host = ModelCatalogHelper.hostLabel(baseUrl)
                        if (host.isNotBlank()) {
                            Text(
                                text = host,
                                color = palette.textMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        Text("${models.size} 模型", color = palette.textMuted, fontSize = 11.5.sp)
                        Text(
                            text = statusLabels.configLabel,
                            color = if (statusLabels.isConfigured) palette.accent else palette.danger,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (statusLabels.isOnline) {
                                            true -> palette.success
                                            false -> palette.danger
                                            null -> palette.textMuted
                                        }
                                    ),
                            )
                            Text(
                                text = statusLabels.onlineLabel,
                                color = when (statusLabels.isOnline) {
                                    true -> palette.success
                                    false -> palette.danger
                                    null -> palette.textMuted
                                },
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    cancelCurrentProviderRequest()
                    onSave(buildCfg(), title.trim().ifBlank { ModelCatalogHelper.hostLabel(baseUrl).ifBlank { "自定义服务商" } })
                },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 38.dp).moPressScale(),
            ) {
                Text("保存", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Section 1: 连接方式 (Exact DS Bot clean grouped row card)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("连接方式", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ProviderFormRow(label = "名字") {
                        PlainFormInputBox(
                            value = title,
                            onValueChange = {
                                cancelCurrentProviderRequest()
                                title = it
                            },
                        )
                    }
                    HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

                    ProviderFormRow(label = "API key") {
                        PlainFormInputBox(
                            value = apiKey,
                            onValueChange = {
                                cancelCurrentProviderRequest()
                                apiKey = it
                            },
                            isPassword = !revealKey,
                            leading = {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (apiKey.isNotBlank()) {
                                        Text("✓ 已填", color = palette.success, fontSize = 11.sp)
                                        Text(
                                            text = "清除",
                                            color = palette.textMuted,
                                            fontSize = 11.sp,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    cancelCurrentProviderRequest()
                                                    apiKey = ""
                                                }
                                                .padding(horizontal = 6.dp, vertical = 5.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .clickable { revealKey = !revealKey },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "显示密钥",
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

                    // Endpoint row: completely blank plain rectangular box — ZERO prefilled text, ZERO placeholder text!
                    ProviderFormRow(label = "接口地址") {
                        PlainFormInputBox(
                            value = baseUrl,
                            onValueChange = {
                                cancelCurrentProviderRequest()
                                baseUrl = it
                            },
                        )
                    }
                    HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

                    ProviderFormRow(label = "协议") {
                        ProtocolDropdownBox(
                            selected = protocol,
                            onSelect = {
                                cancelCurrentProviderRequest()
                                protocol = it
                            },
                        )
                    }
                }
            }
        }

        // Section 2: 模型 [N] with right-aligned "获取模型列表" + "+ 添加"
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text("模型", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = palette.settingsChipBg,
                    ) {
                        Text(
                            text = "${models.size}",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        onClick = {
                            if (!busy) {
                                val requestConfig = buildCfg()
                                val requestId = requestGeneration.begin()
                                busy = true
                                requestJob = scope.launch {
                                    try {
                                        val result = onTestConnection(requestConfig)
                                        if (!requestGeneration.isCurrent(requestId)) return@launch
                                        statusText = result.message
                                        onProbeResult(
                                            requestConfig,
                                            ProviderProbeRecord(
                                                reachable = result.ok,
                                                latencyMs = result.latencyMs,
                                                message = result.message,
                                            )
                                        )
                                        onToast(result.message)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        if (requestGeneration.isCurrent(requestId)) {
                                            val message = error.message ?: "测速失败"
                                            statusText = message
                                            onProbeResult(requestConfig, ProviderProbeRecord(reachable = false, message = message))
                                            onToast(message)
                                        }
                                    } finally {
                                        if (requestGeneration.isCurrent(requestId)) {
                                            busy = false
                                            requestJob = null
                                        }
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.heightIn(min = 36.dp).moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                            Text(if (busy) "测速中" else "测速", color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }
                    Surface(
                        onClick = {
                            if (!busy) {
                                val requestConfig = buildCfg()
                                val requestId = requestGeneration.begin()
                                busy = true
                                requestJob = scope.launch {
                                    try {
                                        val result = onFetchModels(requestConfig)
                                        if (!requestGeneration.isCurrent(requestId)) return@launch
                                        result.onSuccess { list ->
                                            onProbeResult(
                                                requestConfig,
                                                ProviderProbeRecord(
                                                    reachable = true,
                                                    latencyMs = 0L,
                                                    message = "已获取 ${list.size} 个模型",
                                                )
                                            )
                                            fetchedCandidates = list
                                        }.onFailure { error ->
                                            if (error is CancellationException) throw error
                                            val message = error.message ?: "获取模型列表失败"
                                            onProbeResult(requestConfig, ProviderProbeRecord(reachable = false, message = message))
                                            statusText = message
                                            onToast(message)
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        if (requestGeneration.isCurrent(requestId)) {
                                            val message = error.message ?: "获取模型列表失败"
                                            onProbeResult(requestConfig, ProviderProbeRecord(reachable = false, message = message))
                                            statusText = message
                                            onToast(message)
                                        }
                                    } finally {
                                        if (requestGeneration.isCurrent(requestId)) {
                                            busy = false
                                            requestJob = null
                                        }
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.heightIn(min = 36.dp).moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                            Text(if (busy) "获取中…" else "获取模型", color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }
                    Surface(
                        onClick = {
                            cancelCurrentProviderRequest()
                            showManualAddModel = true
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.heightIn(min = 36.dp).moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                            Text("添加", color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (statusText != null) {
                Text(statusText.orEmpty(), color = palette.accent, fontSize = 12.sp, lineHeight = 18.sp)
            }

            if (models.size >= 6) {
                PlainFormInputBox(
                    value = modelFilterQuery,
                    onValueChange = { modelFilterQuery = it },
                    leading = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
                    },
                    trailing = {
                        if (modelFilterQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { modelFilterQuery = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除筛选", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                            }
                        } else {
                            Text("${filteredModels.size}/${models.size}", color = palette.textMuted, fontSize = 11.sp)
                        }
                    },
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (models.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 22.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "暂无模型，点击右上角「获取模型」或「+ 添加」",
                            color = palette.textMuted,
                            fontSize = 12.5.sp,
                        )
                    }
                } else if (filteredModels.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "未找到匹配「$modelFilterQuery」的模型",
                            color = palette.textMuted,
                            fontSize = 12.5.sp,
                        )
                    }
                } else {
                    val renderModelRow: @Composable (String, Boolean) -> Unit = { modelId, showDivider ->
                        val isSelected = modelId == activeModel
                        val isReasoning = ModelCatalogHelper.isReasoningModel(modelId)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .background(if (isSelected) palette.accentSoft else Color.Transparent)
                                    .clickable {
                                        cancelCurrentProviderRequest()
                                        activeModel = modelId
                                        onSave(buildCfg(overrideModel = modelId), title.trim().ifBlank { item.title })
                                    }
                                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) palette.accent else Color.Transparent),
                                    )
                                    Text(
                                        text = modelId,
                                        color = if (isSelected) palette.textPrimary else palette.textSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (isReasoning) {
                                        Surface(
                                            shape = RoundedCornerShape(5.dp),
                                            color = palette.settingsChipBg,
                                        ) {
                                            Text(
                                                text = "推理",
                                                color = palette.textSecondary,
                                                fontSize = 10.5.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Surface(
                                            shape = RoundedCornerShape(5.dp),
                                            color = palette.settingsNavActiveBg,
                                        ) {
                                            Text(
                                                text = "当前",
                                                color = palette.settingsNavActiveIcon,
                                                fontSize = 10.5.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            cancelCurrentProviderRequest()
                                            val remaining = models.filterNot { it == modelId }
                                            models = remaining
                                            if (activeModel == modelId) {
                                                activeModel = remaining.firstOrNull().orEmpty()
                                            }
                                            onSave(buildCfg(overrideModel = activeModel, overrideModels = remaining), title.trim().ifBlank { item.title })
                                        },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "移除模型",
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            if (showDivider) {
                                HorizontalDivider(
                                    color = palette.divider,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                )
                            }
                        }
                    }

                    if (filteredModels.size > 10) {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().height(360.dp),
                        ) {
                            items(filteredModels, key = { it }) { modelId ->
                                renderModelRow(modelId, modelId != filteredModels.lastOrNull())
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            filteredModels.forEachIndexed { idx, modelId ->
                                renderModelRow(modelId, idx < filteredModels.lastIndex)
                            }
                        }
                    }
                }
            }
        }

        // Section 3: 高级 (Collapsible to stay super clean)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("高级", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(15.dp),
                )
            }

            AnimatedVisibility(visible = showAdvanced) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (!busy) {
                                    val requestConfig = buildCfg()
                                    val requestId = requestGeneration.begin()
                                    busy = true
                                    requestJob = scope.launch {
                                        try {
                                            val result = onTestConnection(requestConfig)
                                            if (!requestGeneration.isCurrent(requestId)) return@launch
                                            statusText = result.message
                                            onProbeResult(
                                                requestConfig,
                                                ProviderProbeRecord(
                                                    reachable = result.ok,
                                                    latencyMs = result.latencyMs,
                                                    message = result.message,
                                                )
                                            )
                                            onToast(result.message)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            if (requestGeneration.isCurrent(requestId)) {
                                                val message = error.message ?: "测速失败"
                                                statusText = message
                                                onProbeResult(requestConfig, ProviderProbeRecord(reachable = false, message = message))
                                                onToast(message)
                                            }
                                        } finally {
                                            if (requestGeneration.isCurrent(requestId)) {
                                                busy = false
                                                requestJob = null
                                            }
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, palette.settingsCardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (busy) "测速中…" else "测试接口连通性", color = palette.textPrimary, fontSize = 12.sp)
                        }
                        SilkOutlinedInput(
                            value = customPath,
                            onValueChange = {
                                cancelCurrentProviderRequest()
                                customPath = it
                            },
                            label = "自定义接口路径（可选）",
                            placeholder = "",
                        )
                        SilkOutlinedInput(
                            value = customHeaders,
                            onValueChange = {
                                cancelCurrentProviderRequest()
                                customHeaders = it
                            },
                            label = "自定义请求头（每行 键: 值）",
                            placeholder = "",
                            singleLine = false,
                            minLines = 2,
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("采样温度", color = palette.textSecondary, fontSize = 12.sp)
                            Text(String.format(Locale.US, "%.2f", temperature), color = palette.textPrimary, fontSize = 12.sp)
                        }
                        Slider(
                            value = temperature,
                            onValueChange = {
                                cancelCurrentProviderRequest()
                                temperature = it
                            },
                            valueRange = 0f..1.5f,
                            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                        )
                    }
                }
            }
        }

        // Bottom delete link matching Screenshot 1 ("删除服务商")
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    cancelCurrentProviderRequest()
                    onDelete()
                }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = palette.danger,
                modifier = Modifier.size(15.dp),
            )
            Text("删除服务商", color = palette.danger, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ProviderFormRow(
    label: String,
    content: @Composable () -> Unit,
) {
    val palette = LocalSilkPalette.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= 420.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    modifier = Modifier.width(88.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    content()
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = label,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                content()
            }
        }
    }
}

@Composable
private fun PlainFormInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    isPassword: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.canvas,
        border = BorderStroke(0.8.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth().height(42.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leading != null) leading()
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    textStyle = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) trailing()
        }
    }
}

@Composable
private fun ProtocolDropdownBox(
    selected: ProviderProtocol,
    onSelect: (ProviderProtocol) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            color = palette.canvas,
            border = BorderStroke(0.8.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth().height(42.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = selected.displayName,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "选择协议",
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.settingsCard,
        ) {
            for (proto in ProviderProtocol.entries) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = proto.displayName,
                            color = if (proto == selected) palette.accent else palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = if (proto == selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(proto)
                    },
                )
            }
        }
    }
}

@Composable
private fun FetchModelsPickerDialog(
    fetchedModels: List<String>,
    existingModels: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var query by remember { mutableStateOf("") }
    val choices = remember(fetchedModels, existingModels) {
        ModelCatalogHelper.cleanModelList(existingModels + fetchedModels)
    }
    var selectedSet by remember(fetchedModels, existingModels) {
        mutableStateOf(ModelCatalogHelper.cleanModelList(existingModels).toSet())
    }
    val filtered = remember(choices, query) {
        val q = query.trim()
        if (q.isEmpty()) choices else choices.filter { it.contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        shape = RoundedCornerShape(14.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("选择要添加的模型", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("已选 ${selectedSet.size}/${choices.size}", color = palette.textMuted, fontSize = 12.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PlainFormInputBox(
                    value = query,
                    onValueChange = { query = it },
                    leading = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                    },
                    trailing = {
                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { query = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { selectedSet = selectedSet + filtered },
                        shape = RoundedCornerShape(6.dp),
                        color = palette.settingsChipBg,
                    ) {
                        Text("全选当前 (${filtered.size})", color = palette.textSecondary, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                    Surface(
                        onClick = { selectedSet = selectedSet - filtered.toSet() },
                        shape = RoundedCornerShape(6.dp),
                        color = palette.settingsChipBg,
                    ) {
                        Text("取消全选", color = palette.textSecondary, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.canvas,
                    border = BorderStroke(0.8.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 4.dp),
                    ) {
                        items(filtered, key = { it }) { m ->
                            val checked = m in selectedSet
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp)
                                    .clickable {
                                        selectedSet = if (checked) selectedSet - m else selectedSet + m
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedSet = if (isChecked) selectedSet + m else selectedSet - m
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = palette.accent,
                                        uncheckedColor = palette.textMuted,
                                    ),
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = m,
                                    color = if (checked) palette.textPrimary else palette.textSecondary,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedSet.toList()) }) {
                Text("确认添加 (${selectedSet.size})", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary, fontSize = 13.sp) }
        },
    )
}

@Composable
private fun ManualAddModelDialog(
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var modelId by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        shape = RoundedCornerShape(14.dp),
        title = { Text("添加模型", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("模型 ID", color = palette.textSecondary, fontSize = 12.sp)
                PlainFormInputBox(
                    value = modelId,
                    onValueChange = { modelId = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = modelId.trim().isNotEmpty(),
                onClick = {
                    val clean = modelId.trim()
                    if (clean.isNotEmpty()) onAdd(clean)
                },
            ) {
                Text("添加", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary, fontSize = 13.sp) }
        },
    )
}

@Composable
private fun AddProviderDialog(
    onCreate: (String, ProviderConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var name by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(ProviderProtocol.OPENAI_COMPATIBLE) }
    // Completely empty endpoint box — NO prefilled "https://", NO placeholder text!
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        shape = RoundedCornerShape(14.dp),
        title = { Text("添加服务商", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("名字", color = palette.textSecondary, fontSize = 12.sp)
                    PlainFormInputBox(value = name, onValueChange = { name = it })
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("接口地址", color = palette.textSecondary, fontSize = 12.sp)
                    PlainFormInputBox(value = baseUrl, onValueChange = { baseUrl = it })
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("API key", color = palette.textSecondary, fontSize = 12.sp)
                    PlainFormInputBox(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        isPassword = !revealKey,
                        trailing = {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { revealKey = !revealKey },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "显示密钥",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("协议", color = palette.textSecondary, fontSize = 12.sp)
                    ProtocolDropdownBox(selected = protocol, onSelect = { protocol = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanUrl = baseUrl.trim()
                    val cleanName = name.trim()
                        .ifBlank { ModelCatalogHelper.hostLabel(cleanUrl).ifBlank { "自定义服务商" } }
                    onCreate(
                        cleanName,
                        ProviderConfig(
                            presetId = "relay",
                            displayName = cleanName,
                            protocol = protocol,
                            baseUrl = cleanUrl,
                            apiKey = apiKey.trim(),
                            model = "",
                            models = emptyList(),
                        ),
                    )
                },
            ) {
                Text("添加", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary, fontSize = 13.sp) }
        },
    )
}

@Composable
private fun QuickStartGuideDialog(onDismiss: () -> Unit) {
    val palette = LocalSilkPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        shape = RoundedCornerShape(16.dp),
        title = { Text("SilkAgent 快速上手引导", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. 接入中转站 / 反重力 / Codex：在「模型 → 服务商」点「+ 添加服务商」，填好地址与密钥即可测速并拉取全部模型。", fontSize = 13.sp, lineHeight = 19.sp)
                Text("2. 按需挂载插件：在「插件市场」自由开关 上下文洞察、任务看板、SSH 远程工作区、Root/Shizuku 特权终端、长期记忆库 与 网页读取。", fontSize = 13.sp, lineHeight = 19.sp)
                Text("3. 多模态与快捷指令：点输入框左下角「+」附加图片或代码文件；输入 `/` 自动弹出快捷指令菜单。", fontSize = 13.sp, lineHeight = 19.sp)
                Text("4. 特权工具闭环：在「内核与权限」接入 Root 或 Shizuku，切换 创造/完全权限 即可让智能体自动调用设备与终端工具。", fontSize = 13.sp, lineHeight = 19.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了", color = palette.accent, fontWeight = FontWeight.SemiBold) }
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
