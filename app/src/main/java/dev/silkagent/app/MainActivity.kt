package dev.silkagent.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SshHostConfig
import dev.silkagent.app.core.model.WorkspaceViewTab
import dev.silkagent.app.core.transport.ConnectionProbeResult
import dev.silkagent.app.ui.chat.ChatUiState
import dev.silkagent.app.ui.chat.ChatViewModel
import dev.silkagent.app.ui.chat.FloatingTaskDock
import dev.silkagent.app.ui.chat.SilkChatList
import dev.silkagent.app.ui.chat.SilkComposer
import dev.silkagent.app.ui.motion.LocalSilkMotionEnabled
import dev.silkagent.app.ui.motion.ProvideSilkMotion
import dev.silkagent.app.ui.motion.SilkMotion
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.settings.SettingsOverlay
import dev.silkagent.app.ui.settings.SettingsOverviewStats
import dev.silkagent.app.ui.settings.SettingsSection
import dev.silkagent.app.ui.sidebar.SidebarPanel
import dev.silkagent.app.ui.theme.LocalSilkPalette
import dev.silkagent.app.ui.theme.SilkTheme
import dev.silkagent.app.ui.workspace.ContextInsightView
import dev.silkagent.app.ui.workspace.MemoryVaultView
import dev.silkagent.app.ui.workspace.PrivilegeTerminalView
import dev.silkagent.app.ui.workspace.SshWorkspaceView
import dev.silkagent.app.ui.workspace.TaskBoardView
import dev.silkagent.app.ui.workspace.TrajectoryView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighestRefreshRate()

        val app = application as SilkAgentApp
        setContent {
            val vm: ChatViewModel = viewModel(
                factory = ChatViewModel.factory(
                    kernel = app.kernel,
                    repository = app.repository,
                    settingsStore = app.settingsStore,
                    transport = app.transport,
                    privilegeBridge = app.privilegeBridge,
                )
            )
            val state by vm.uiState.collectAsStateWithLifecycle()

            SilkTheme(themeMode = state.settings.themeMode) {
                ProvideSilkMotion(mode = state.settings.motionMode) {
                    SilkAgentRoot(
                        state = state,
                        onSend = vm::sendMessage,
                        onRegenerateLast = vm::regenerateLastReply,
                        onStop = vm::stopGeneration,
                        onNewChat = vm::createNewSession,
                        onSelectSession = vm::selectSession,
                        onSelectTab = vm::selectTab,
                        onTogglePin = vm::togglePin,
                        onDeleteSession = vm::deleteSession,
                        onSearchChange = vm::setSearchQuery,
                        onAddTask = vm::addTask,
                        onToggleTask = vm::toggleTask,
                        onDeleteTask = vm::deleteTask,
                        onCyclePermission = vm::cyclePermissionMode,
                        onQuickSelectModel = vm::selectQuickModel,
                        onDismissBanner = vm::dismissBanner,
                        onUpdateSettings = vm::updateSettings,
                        onTestConnection = vm::probeProviderConnection,
                        onFetchModels = vm::fetchProviderModels,
                        onRefreshPrivilege = vm::refreshPrivilegeStatus,
                        onRequestShizuku = vm::requestShizukuPermission,
                        onRefreshDevice = vm::collectDeviceSnapshot,
                        onRunTerminal = vm::runTerminalCommand,
                        onRunSsh = vm::runSshCommand,
                        onAddMemory = vm::addMemoryNote,
                        onDeleteMemory = vm::deleteMemoryNote,
                    )
                }
            }
        }
    }

    private fun requestHighestRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bestMode = display?.supportedModes?.maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = bestMode.modeId
                window.attributes = attrs
            }
        }
    }
}

@Composable
private fun SilkAgentRoot(
    state: ChatUiState,
    onSend: (String) -> Unit,
    onRegenerateLast: () -> Unit,
    onStop: () -> Unit,
    onNewChat: (String) -> Unit,
    onSelectSession: (String) -> Unit,
    onSelectTab: (WorkspaceViewTab) -> Unit,
    onTogglePin: (ChatSession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onAddTask: (String) -> Unit,
    onToggleTask: (SessionTaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onCyclePermission: () -> Unit,
    onQuickSelectModel: (String) -> Unit,
    onDismissBanner: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onRefreshPrivilege: () -> Unit,
    onRequestShizuku: () -> Boolean,
    onRefreshDevice: () -> Unit,
    onRunTerminal: (String) -> Unit,
    onRunSsh: (SshHostConfig, String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    var showSettings by remember { mutableStateOf(false) }
    var settingsTargetSection by remember { mutableStateOf(SettingsSection.OVERVIEW) }
    var desktopSidebarOpen by remember { mutableStateOf(true) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun openSettingsAt(section: SettingsSection) {
        settingsTargetSection = section
        showSettings = true
    }

    fun showToast(msg: String) {
        toastText = msg
        toastSeq++
    }

    LaunchedEffect(toastSeq) {
        if (toastText != null) {
            delay(2000L)
            toastText = null
        }
    }

    val activeTitle = remember(state.sessions, state.activeSessionId) {
        state.sessions.firstOrNull { it.id == state.activeSessionId }?.title ?: "新会话"
    }
    val apiConfigured = state.settings.provider.apiKey.isNotBlank() ||
        state.settings.provider.baseUrl.contains("127.0.0.1") ||
        state.settings.provider.baseUrl.contains("localhost")

    val canHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && state.settings.enableFrostedGlass
    val backdropBlur by animateDpAsState(
        targetValue = if (showSettings && canHardwareBlur) 14.dp else 0.dp,
        animationSpec = tween(
            durationMillis = if (motionEnabled) SilkMotion.scaledMs(180) else 1,
            easing = SilkMotion.SheetInEasing,
        ),
        label = "settingsBackdropBlur",
    )

    val overviewStats = remember(
        state.sessions.size,
        state.tasks,
        state.telemetry.estimatedTokens,
        apiConfigured,
        state.kernelMetrics,
        state.privilegeStatus,
    ) {
        SettingsOverviewStats(
            totalSessions = state.sessions.size,
            activeTasksCount = state.tasks.count { !it.done },
            recentTokens = state.telemetry.estimatedTokens,
            isConnected = apiConfigured,
            kernelMetrics = state.kernelMetrics,
            privilegeStatus = state.privilegeStatus,
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdropBlur > 0.dp) Modifier.blur(backdropBlur) else Modifier),
        ) {
            val isWide = maxWidth >= 820.dp

            if (isWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = desktopSidebarOpen,
                        enter = SilkMotion.drawerEnter(motionEnabled),
                        exit = SilkMotion.drawerExit(motionEnabled),
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            SidebarPanel(
                                sessions = state.sessions,
                                activeSessionId = state.activeSessionId,
                                activeWorkspace = state.activeWorkspace,
                                activeTab = state.activeTab,
                                enabledPlugins = state.settings.enabledPlugins,
                                isStreaming = state.isStreaming,
                                providerPresetId = state.settings.provider.presetId,
                                apiKeyConfigured = apiConfigured,
                                searchQuery = state.searchQuery,
                                onSearchChange = onSearchChange,
                                onNewChat = onNewChat,
                                onSelectSession = onSelectSession,
                                onSelectTab = onSelectTab,
                                onTogglePin = onTogglePin,
                                onDeleteSession = onDeleteSession,
                                onOpenSettings = { openSettingsAt(SettingsSection.OVERVIEW) },
                                onOpenMarketplace = { openSettingsAt(SettingsSection.MARKETPLACE) },
                                onCollapseSidebar = { desktopSidebarOpen = false },
                                modifier = Modifier.width(276.dp),
                            )
                            VerticalDivider(color = palette.divider, thickness = 0.5.dp)
                        }
                    }

                    ChatWorkspacePane(
                        title = activeTitle,
                        state = state,
                        isWide = true,
                        showMenuButton = !desktopSidebarOpen,
                        apiConfigured = apiConfigured,
                        onToggleMenu = { desktopSidebarOpen = !desktopSidebarOpen },
                        onNewChat = { onNewChat(state.activeWorkspace) },
                        onSelectTab = onSelectTab,
                        onOpenSettings = { openSettingsAt(SettingsSection.OVERVIEW) },
                        onOpenMarketplace = { openSettingsAt(SettingsSection.MARKETPLACE) },
                        onSend = onSend,
                        onRegenerateLast = onRegenerateLast,
                        onStop = onStop,
                        onAddTask = onAddTask,
                        onToggleTask = onToggleTask,
                        onDeleteTask = onDeleteTask,
                        onCyclePermission = onCyclePermission,
                        onQuickSelectModel = onQuickSelectModel,
                        onDismissBanner = onDismissBanner,
                        onUpdateSettings = onUpdateSettings,
                        onRefreshDevice = onRefreshDevice,
                        onRequestShizuku = {
                            val ok = onRequestShizuku()
                            showToast(if (ok) "已调起 Shizuku 授权弹窗" else "未检测到运行中的 Shizuku 服务")
                        },
                        onRunTerminal = onRunTerminal,
                        onRunSsh = onRunSsh,
                        onAddMemory = onAddMemory,
                        onDeleteMemory = onDeleteMemory,
                        onToast = ::showToast,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    scrimColor = palette.scrim,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = Color.Transparent,
                            modifier = Modifier.width(292.dp),
                        ) {
                            SidebarPanel(
                                sessions = state.sessions,
                                activeSessionId = state.activeSessionId,
                                activeWorkspace = state.activeWorkspace,
                                activeTab = state.activeTab,
                                enabledPlugins = state.settings.enabledPlugins,
                                isStreaming = state.isStreaming,
                                providerPresetId = state.settings.provider.presetId,
                                apiKeyConfigured = apiConfigured,
                                searchQuery = state.searchQuery,
                                onSearchChange = onSearchChange,
                                onNewChat = { ws ->
                                    onNewChat(ws)
                                    scope.launch { drawerState.close() }
                                },
                                onSelectSession = { id ->
                                    onSelectSession(id)
                                    scope.launch { drawerState.close() }
                                },
                                onSelectTab = { tab ->
                                    onSelectTab(tab)
                                    scope.launch { drawerState.close() }
                                },
                                onTogglePin = onTogglePin,
                                onDeleteSession = onDeleteSession,
                                onOpenSettings = {
                                    scope.launch { drawerState.close() }
                                    openSettingsAt(SettingsSection.OVERVIEW)
                                },
                                onOpenMarketplace = {
                                    scope.launch { drawerState.close() }
                                    openSettingsAt(SettingsSection.MARKETPLACE)
                                },
                                onCollapseSidebar = { scope.launch { drawerState.close() } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                ) {
                    ChatWorkspacePane(
                        title = activeTitle,
                        state = state,
                        isWide = false,
                        showMenuButton = true,
                        apiConfigured = apiConfigured,
                        onToggleMenu = { scope.launch { drawerState.open() } },
                        onNewChat = { onNewChat(state.activeWorkspace) },
                        onSelectTab = onSelectTab,
                        onOpenSettings = { openSettingsAt(SettingsSection.OVERVIEW) },
                        onOpenMarketplace = { openSettingsAt(SettingsSection.MARKETPLACE) },
                        onSend = onSend,
                        onRegenerateLast = onRegenerateLast,
                        onStop = onStop,
                        onAddTask = onAddTask,
                        onToggleTask = onToggleTask,
                        onDeleteTask = onDeleteTask,
                        onCyclePermission = onCyclePermission,
                        onQuickSelectModel = onQuickSelectModel,
                        onDismissBanner = onDismissBanner,
                        onUpdateSettings = onUpdateSettings,
                        onRefreshDevice = onRefreshDevice,
                        onRequestShizuku = {
                            val ok = onRequestShizuku()
                            showToast(if (ok) "已调起 Shizuku 授权弹窗" else "未检测到运行中的 Shizuku 服务")
                        },
                        onRunTerminal = onRunTerminal,
                        onRunSsh = onRunSsh,
                        onAddMemory = onAddMemory,
                        onDeleteMemory = onDeleteMemory,
                        onToast = ::showToast,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        SettingsOverlay(
            visible = showSettings,
            initialSection = settingsTargetSection,
            settings = state.settings,
            stats = overviewStats,
            onUpdateSettings = onUpdateSettings,
            onTestConnection = onTestConnection,
            onFetchModels = onFetchModels,
            onRefreshPrivilege = onRefreshPrivilege,
            onRequestShizuku = onRequestShizuku,
            onToast = ::showToast,
            onDismiss = { showSettings = false },
        )

        AnimatedVisibility(
            visible = toastText != null,
            enter = SilkMotion.toastEnter(motionEnabled),
            exit = SilkMotion.toastExit(motionEnabled),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                shadowElevation = 12.dp,
            ) {
                Text(
                    text = toastText.orEmpty(),
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatWorkspacePane(
    title: String,
    state: ChatUiState,
    isWide: Boolean,
    showMenuButton: Boolean,
    apiConfigured: Boolean,
    onToggleMenu: () -> Unit,
    onNewChat: () -> Unit,
    onSelectTab: (WorkspaceViewTab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onSend: (String) -> Unit,
    onRegenerateLast: () -> Unit,
    onStop: () -> Unit,
    onAddTask: (String) -> Unit,
    onToggleTask: (SessionTaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onCyclePermission: () -> Unit,
    onQuickSelectModel: (String) -> Unit,
    onDismissBanner: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRefreshDevice: () -> Unit,
    onRequestShizuku: () -> Unit,
    onRunTerminal: (String) -> Unit,
    onRunSsh: (SshHostConfig, String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    val providerName = remember(state.settings.provider.presetId) {
        ProviderPresets.byId(state.settings.provider.presetId).name
    }
    var prevTabOrdinal by remember { mutableIntStateOf(state.activeTab.ordinal) }

    Column(
        modifier = modifier
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Row 1: Title + Permission + Active Provider Pill + Quick Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (showMenuButton) {
                    IconButton(onClick = onToggleMenu, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "打开侧边栏",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                if (isWide) {
                    Text(
                        text = state.settings.permissionMode.label,
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCyclePermission)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(999.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                        modifier = Modifier.moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (apiConfigured) palette.success else palette.warning),
                            )
                            Text(
                                text = "$providerName · ${state.settings.provider.model}",
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onNewChat, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "新建会话",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "打开设置",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Row 2: Microkernel Dynamic Tab Strip (Core tabs + currently installed plugin tabs only!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in state.visibleTabs) {
                val active = state.activeTab == tab
                val barWidth by animateDpAsState(
                    targetValue = if (active) 28.dp else 0.dp,
                    animationSpec = SilkMotion.springTween(SilkMotion.SpringPreset.SNAP),
                    label = "tabUnderline_${tab.name}",
                )
                Column(
                    modifier = Modifier
                        .clickable {
                            prevTabOrdinal = state.activeTab.ordinal
                            onSelectTab(tab)
                        }
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) palette.accent else palette.textSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(barWidth)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(palette.accent),
                    )
                }
            }
        }
        HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

        val banner = state.bannerMessage
        AnimatedVisibility(
            visible = banner != null,
            enter = SilkMotion.popEnter(motionEnabled),
            exit = SilkMotion.popExit(motionEnabled),
        ) {
            if (banner != null) {
                Surface(
                    onClick = {
                        onDismissBanner()
                        onOpenSettings()
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = palette.accentSoft,
                    border = BorderStroke(0.5.dp, palette.glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = banner,
                        color = palette.accent,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        }

        AnimatedContent(
            targetState = state.activeTab,
            transitionSpec = {
                SilkMotion.paneContentTransform(
                    enabled = motionEnabled,
                    forward = targetState.ordinal >= prevTabOrdinal,
                )
            },
            label = "workspaceTabContent",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { tab ->
            when (tab) {
                WorkspaceViewTab.CHAT -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SilkChatList(
                            messages = state.messages,
                            modelName = state.settings.provider.model,
                            chatLayoutStyle = state.settings.chatLayoutStyle,
                            showMinimapRail = isWide,
                            onStarterClick = onSend,
                            onRegenerateLast = onRegenerateLast,
                            onToast = onToast,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )

                        if (state.settings.enabledPlugins.contains(PluginIds.KANBAN)) {
                            FloatingTaskDock(
                                tasks = state.tasks,
                                onToggleTask = onToggleTask,
                                onOpenTasksTab = {
                                    prevTabOrdinal = state.activeTab.ordinal
                                    onSelectTab(WorkspaceViewTab.TASKS)
                                },
                            )
                        }

                        SilkComposer(
                            isStreaming = state.isStreaming,
                            modelBadge = state.settings.provider.model,
                            presetId = state.settings.provider.presetId,
                            discoveredModels = state.settings.discoveredModels,
                            permissionMode = state.settings.permissionMode,
                            telemetry = state.telemetry,
                            onSend = onSend,
                            onStop = onStop,
                            onCyclePermission = onCyclePermission,
                            onQuickSelectModel = onQuickSelectModel,
                            onOpenSettings = onOpenSettings,
                            onOpenMarketplace = onOpenMarketplace,
                            onOpenTasks = {
                                prevTabOrdinal = state.activeTab.ordinal
                                if (state.settings.enabledPlugins.contains(PluginIds.KANBAN)) {
                                    onSelectTab(WorkspaceViewTab.TASKS)
                                } else {
                                    onOpenMarketplace()
                                }
                            },
                        )
                    }
                }

                WorkspaceViewTab.TRAJECTORY -> {
                    TrajectoryView(
                        messages = state.messages,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                WorkspaceViewTab.CONTEXT -> {
                    ContextInsightView(
                        messages = state.messages,
                        systemPrompt = state.settings.provider.systemPrompt,
                        telemetry = state.telemetry,
                        contextWindow = state.settings.contextWindowTokens,
                        onToast = onToast,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                WorkspaceViewTab.TASKS -> {
                    TaskBoardView(
                        tasks = state.tasks,
                        onAddTask = onAddTask,
                        onToggleTask = onToggleTask,
                        onDeleteTask = onDeleteTask,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                WorkspaceViewTab.SSH -> {
                    SshWorkspaceView(
                        hosts = state.settings.sshHosts,
                        logs = state.sshLogs,
                        onSaveHost = { host ->
                            onUpdateSettings { prev -> prev.copy(sshHosts = prev.sshHosts + host) }
                            onToast("已保存 SSH 主机：${host.label}")
                        },
                        onDeleteHost = { id ->
                            onUpdateSettings { prev -> prev.copy(sshHosts = prev.sshHosts.filterNot { it.id == id }) }
                            onToast("已移除 SSH 主机")
                        },
                        onRunCommand = onRunSsh,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                WorkspaceViewTab.TERMINAL -> {
                    PrivilegeTerminalView(
                        privilegeStatus = state.privilegeStatus,
                        snapshot = state.deviceSnapshot,
                        logs = state.terminalLogs,
                        onRefreshDevice = onRefreshDevice,
                        onRequestShizuku = onRequestShizuku,
                        onRunCommand = onRunTerminal,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                WorkspaceViewTab.MEMORY -> {
                    MemoryVaultView(
                        memories = state.settings.memories,
                        onAddMemory = { title, content ->
                            onAddMemory(title, content)
                            onToast("已写入本地长期记忆")
                        },
                        onDeleteMemory = { id ->
                            onDeleteMemory(id)
                            onToast("已移除记忆条目")
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
