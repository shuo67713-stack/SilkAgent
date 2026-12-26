package dev.silkagent.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.silkagent.app.core.kernel.LocalPortService
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.AttachmentLoader
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SshHostConfig
import dev.silkagent.app.core.model.WorkspaceViewTab
import dev.silkagent.app.core.transport.ConnectionProbeResult
import dev.silkagent.app.ui.chat.ChatUiState
import dev.silkagent.app.ui.chat.ChatViewModel
import dev.silkagent.app.ui.chat.FloatingTaskDock
import dev.silkagent.app.ui.chat.SilkChatList
import dev.silkagent.app.ui.chat.SilkComposer
import dev.silkagent.app.ui.chat.ToolApprovalDock
import dev.silkagent.app.ui.codex.CodexDiffPanel
import dev.silkagent.app.ui.codex.CodexFilesPanel
import dev.silkagent.app.ui.codex.CodexTerminalPanel
import dev.silkagent.app.ui.codex.PlatformPanel
import dev.silkagent.app.feature.agentx.PlanPhase
import dev.silkagent.app.feature.git.GitPanel
import android.content.Intent
import android.net.Uri
import java.io.File
import dev.silkagent.app.ui.market.PluginMarketCallbacks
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
                    toolBus = app.toolBus,
                    pluginEngine = app.pluginEngine,
                    notifications = app.notifications,
                )
            )
            val state by vm.uiState.collectAsStateWithLifecycle()
            val marketCallbacks = remember(vm) {
                PluginMarketCallbacks(
                    onLoadCatalog = vm::loadMarketCatalog,
                    onInstallCommunity = vm::installCommunityPlugin,
                    onInstallDirectInput = vm::installPluginFromDirectInput,
                    onUninstallCustom = vm::uninstallCustomPlugin,
                    onBridgeInstallDsh = vm::bridgeInstallToLocalDsh,
                    onAiSearch = vm::aiSearchMarket,
                    onAiRecommend = vm::aiRecommendMarket,
                    onExportBackup = vm::exportMarketBackup,
                    onImportBackup = vm::importMarketBackup,
                    onRunDiagnostics = vm::runMarketDiagnostics,
                )
            }

            SilkTheme(
                themeMode = state.settings.themeMode,
                activeThemeId = state.settings.activeThemeId,
                customThemes = state.settings.customThemes,
            ) {
                ProvideSilkMotion(mode = state.settings.motionMode) {
                    SilkAgentRoot(
                        state = state,
                        marketCallbacks = marketCallbacks,
                        onSend = vm::sendMessage,
                        onRegenerateLast = vm::regenerateLastReply,
                        onStop = vm::stopGeneration,
                        onNewChat = vm::createNewSession,
                        onRenameSession = vm::renameActiveSession,
                        onSelectSession = vm::selectSession,
                        onSelectTab = vm::selectTab,
                        onTogglePin = vm::togglePin,
                        onDeleteSession = vm::deleteSession,
                        onSearchChange = vm::setSearchQuery,
                        onAddAttachment = vm::addAttachment,
                        onRemoveAttachment = vm::removeAttachment,
                        onResolveApproval = vm::resolveToolApproval,
                        onAddTask = vm::addTask,
                        onToggleTask = vm::toggleTask,
                        onDeleteTask = vm::deleteTask,
                        onCyclePermission = vm::cyclePermissionMode,
                        onCycleReasoningEffort = vm::cycleReasoningEffort,
                        onSelectModelFromGroup = vm::selectModelFromGroup,
                        onDismissBanner = vm::dismissBanner,
                        onUpdateSettings = vm::updateSettings,
                        onTestConnection = vm::probeProviderConnection,
                        onFetchModels = vm::fetchProviderModels,
                        onScanLocalEngines = vm::scanLocalEngines,
                        onRefreshPrivilege = vm::refreshPrivilegeStatus,
                        onRequestShizuku = vm::requestShizukuPermission,
                        onRefreshDevice = vm::collectDeviceSnapshot,
                        onRunTerminal = vm::runTerminalCommand,
                        onRunSsh = vm::runSshCommand,
                        onAddMemory = vm::addMemoryNote,
                        onDeleteMemory = vm::deleteMemoryNote,
                        onTogglePlan = vm::togglePlanMode,
                        onApprovePlan = vm::approvePlan,
                        onRejectPlan = vm::rejectPlan,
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
    marketCallbacks: PluginMarketCallbacks,
    onSend: (String) -> Unit,
    onRegenerateLast: () -> Unit,
    onStop: () -> Unit,
    onNewChat: (String) -> Unit,
    onRenameSession: (String) -> Unit,
    onSelectSession: (String) -> Unit,
    onSelectTab: (WorkspaceViewTab) -> Unit,
    onTogglePin: (ChatSession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onAddAttachment: (ChatAttachment) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onResolveApproval: (Boolean) -> Unit,
    onAddTask: (String) -> Unit,
    onToggleTask: (SessionTaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onCyclePermission: () -> Unit,
    onCycleReasoningEffort: () -> Unit,
    onSelectModelFromGroup: (String, ProviderConfig, String) -> Unit,
    onDismissBanner: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: suspend (ProviderConfig) -> ConnectionProbeResult,
    onFetchModels: suspend (ProviderConfig) -> Result<List<String>>,
    onScanLocalEngines: suspend () -> List<LocalPortService>,
    onRefreshPrivilege: () -> Unit,
    onRequestShizuku: () -> Boolean,
    onRefreshDevice: () -> Unit,
    onRunTerminal: (String) -> Unit,
    onRunSsh: (SshHostConfig, String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onTogglePlan: () -> Unit = {},
    onApprovePlan: () -> Unit = {},
    onRejectPlan: () -> Unit = {},
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var showSettings by remember { mutableStateOf(false) }
    var settingsTargetSection by remember { mutableStateOf(SettingsSection.OVERVIEW) }
    var desktopSidebarOpen by remember { mutableStateOf(true) }
    var mobileDrawerOpen by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun openSettingsAt(section: SettingsSection) {
        settingsTargetSection = section
        showSettings = true
    }

    fun showToast(msg: String) {
        toastText = msg
        toastSeq++
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                AttachmentLoader.loadFromUri(context, uri, forceImage = true)
                    .onSuccess {
                        onAddAttachment(it)
                        showToast("已附加图片：${it.name}")
                    }
                    .onFailure { showToast(it.message ?: "读取图片失败") }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                AttachmentLoader.loadFromUri(context, uri, forceImage = false)
                    .onSuccess {
                        onAddAttachment(it)
                        showToast("已附加文件：${it.name}")
                    }
                    .onFailure { showToast(it.message ?: "读取文件失败") }
            }
        }
    }

    LaunchedEffect(toastSeq) {
        if (toastText != null) {
            delay(2000L)
            toastText = null
        }
    }

    val activeTitle = remember(state.sessions, state.activeSessionId) {
        state.sessions.firstOrNull { it.id == state.activeSessionId }?.title ?: "新任务"
    }
    val apiConfigured = remember(state.settings.provider) {
        ModelCatalogHelper.isConfigured(state.settings.provider)
    }
    val activeProviderLabel = remember(state.settings) {
        ModelCatalogHelper.activeProviderLabel(state.settings)
    }

    if (showRenameDialog && state.activeSessionId != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = palette.settingsCard,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            shape = RoundedCornerShape(16.dp),
            title = { Text("重命名任务", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("任务标题", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.settingsCardBorder,
                        focusedContainerColor = palette.canvas,
                        unfocusedContainerColor = palette.canvas,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameSession(renameDraft)
                        showRenameDialog = false
                        showToast("已更新任务标题")
                    },
                ) {
                    Text("确定", color = palette.accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("取消", color = palette.textSecondary) }
            },
        )
    }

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
        state.discoveredLocalServices,
    ) {
        SettingsOverviewStats(
            totalSessions = state.sessions.size,
            activeTasksCount = state.tasks.count { !it.done },
            recentTokens = state.telemetry.estimatedTokens,
            isConnected = apiConfigured,
            kernelMetrics = state.kernelMetrics,
            privilegeStatus = state.privilegeStatus,
            discoveredLocalServices = state.discoveredLocalServices,
        )
    }

    val pickImageAction: () -> Unit = {
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val pickFileAction: () -> Unit = {
        filePicker.launch(arrayOf("text/*", "application/json", "application/xml", "*/*"))
    }
    val renameClickAction: () -> Unit = {
        if (state.activeSessionId != null) {
            renameDraft = activeTitle
            showRenameDialog = true
        }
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
                                providerLabel = activeProviderLabel,
                                apiKeyConfigured = apiConfigured,
                                searchQuery = state.searchQuery,
                                onSearchChange = onSearchChange,
                                onNewChat = onNewChat,
                                onSelectSession = onSelectSession,
                                onSelectTab = onSelectTab,
                                onTogglePin = onTogglePin,
                                onDeleteSession = onDeleteSession,
                                onOpenSettings = { openSettingsAt(SettingsSection.MODELS) },
                                onOpenMarketplace = { openSettingsAt(SettingsSection.MARKETPLACE) },
                                onCollapseSidebar = { desktopSidebarOpen = false },
                                modifier = Modifier.width(252.dp),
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
                        onRenameClick = renameClickAction,
                        onNewChat = { onNewChat(state.activeWorkspace) },
                        onSelectTab = onSelectTab,
                        onOpenSettings = { openSettingsAt(SettingsSection.MODELS) },
                        onOpenOverview = { openSettingsAt(SettingsSection.OVERVIEW) },
                        onOpenMarketplace = { openSettingsAt(SettingsSection.MARKETPLACE) },
                        onSend = onSend,
                        onRegenerateLast = onRegenerateLast,
                        onStop = onStop,
                        onPickImage = pickImageAction,
                        onPickFile = pickFileAction,
                        onRemoveAttachment = onRemoveAttachment,
                        onResolveApproval = onResolveApproval,
                        onAddTask = onAddTask,
                        onToggleTask = onToggleTask,
                        onDeleteTask = onDeleteTask,
                        onCyclePermission = onCyclePermission,
                        onCycleReasoningEffort = onCycleReasoningEffort,
                        onSelectModelFromGroup = onSelectModelFromGroup,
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
                        onTogglePlan = onTogglePlan,
                        onApprovePlan = onApprovePlan,
                        onRejectPlan = onRejectPlan,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                // Phone layout: silky 120Hz spring drawer with smooth horizontal gradient scrim fade & subtle depth!
                BackHandler(enabled = mobileDrawerOpen && !showSettings) {
                    mobileDrawerOpen = false
                }
                val drawerBlur by animateDpAsState(
                    targetValue = if (mobileDrawerOpen && canHardwareBlur) 6.dp else 0.dp,
                    animationSpec = tween(
                        durationMillis = if (motionEnabled) SilkMotion.scaledMs(200) else 1,
                        easing = SilkMotion.SheetInEasing,
                    ),
                    label = "mobileDrawerBlur",
                )
                val workspaceScale by animateFloatAsState(
                    targetValue = if (mobileDrawerOpen && motionEnabled) 0.975f else 1f,
                    animationSpec = SilkMotion.springTween(SilkMotion.SpringPreset.SOFT),
                    label = "mobileWorkspaceScale",
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    ChatWorkspacePane(
                        title = activeTitle,
                        state = state,
                        isWide = false,
                        showMenuButton = true,
                        apiConfigured = apiConfigured,
                        onToggleMenu = { mobileDrawerOpen = true },
                        onRenameClick = renameClickAction,
                        onNewChat = { onNewChat(state.activeWorkspace) },
                        onSelectTab = onSelectTab,
                        onOpenSettings = { openSettingsAt(SettingsSection.MODELS) },
                        onOpenOverview = { openSettingsAt(SettingsSection.OVERVIEW) },
                        onOpenMarketplace = { openSettingsAt(SettingsSection.MARKETPLACE) },
                        onSend = onSend,
                        onRegenerateLast = onRegenerateLast,
                        onStop = onStop,
                        onPickImage = pickImageAction,
                        onPickFile = pickFileAction,
                        onRemoveAttachment = onRemoveAttachment,
                        onResolveApproval = onResolveApproval,
                        onAddTask = onAddTask,
                        onToggleTask = onToggleTask,
                        onDeleteTask = onDeleteTask,
                        onCyclePermission = onCyclePermission,
                        onCycleReasoningEffort = onCycleReasoningEffort,
                        onSelectModelFromGroup = onSelectModelFromGroup,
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
                        onTogglePlan = onTogglePlan,
                        onApprovePlan = onApprovePlan,
                        onRejectPlan = onRejectPlan,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = workspaceScale
                                scaleY = workspaceScale
                            }
                            .then(if (drawerBlur > 0.dp) Modifier.blur(drawerBlur) else Modifier),
                    )

                    // Smooth fading gradient scrim backdrop
                    AnimatedVisibility(
                        visible = mobileDrawerOpen,
                        enter = SilkMotion.settingsBackdropEnter(motionEnabled),
                        exit = SilkMotion.settingsBackdropExit(motionEnabled),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black.copy(alpha = 0.62f),
                                            0.62f to Color.Black.copy(alpha = 0.44f),
                                            1.0f to Color.Black.copy(alpha = 0.18f),
                                        )
                                    )
                                )
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = { mobileDrawerOpen = false },
                                ),
                        )
                    }

                    // Spring-animated drawer sheet with soft right-edge gradient shadow
                    AnimatedVisibility(
                        visible = mobileDrawerOpen,
                        enter = SilkMotion.drawerEnter(motionEnabled),
                        exit = SilkMotion.drawerExit(motionEnabled),
                        modifier = Modifier.align(Alignment.CenterStart),
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            Surface(
                                color = palette.sidebar,
                                shadowElevation = 18.dp,
                                modifier = Modifier.width(292.dp).fillMaxHeight(),
                            ) {
                                SidebarPanel(
                                    sessions = state.sessions,
                                    activeSessionId = state.activeSessionId,
                                    activeWorkspace = state.activeWorkspace,
                                    activeTab = state.activeTab,
                                    enabledPlugins = state.settings.enabledPlugins,
                                    isStreaming = state.isStreaming,
                                    providerLabel = activeProviderLabel,
                                    apiKeyConfigured = apiConfigured,
                                    searchQuery = state.searchQuery,
                                    onSearchChange = onSearchChange,
                                    onNewChat = { ws ->
                                        onNewChat(ws)
                                        mobileDrawerOpen = false
                                    },
                                    onSelectSession = { id ->
                                        onSelectSession(id)
                                        mobileDrawerOpen = false
                                    },
                                    onSelectTab = { tab ->
                                        onSelectTab(tab)
                                        mobileDrawerOpen = false
                                    },
                                    onTogglePin = onTogglePin,
                                    onDeleteSession = onDeleteSession,
                                    onOpenSettings = {
                                        mobileDrawerOpen = false
                                        openSettingsAt(SettingsSection.MODELS)
                                    },
                                    onOpenMarketplace = {
                                        mobileDrawerOpen = false
                                        openSettingsAt(SettingsSection.MARKETPLACE)
                                    },
                                    onCollapseSidebar = { mobileDrawerOpen = false },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            // Right edge soft feather gradient
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent)
                                        )
                                    ),
                            )
                        }
                    }
                }
            }
        }

        SettingsOverlay(
            visible = showSettings,
            initialSection = settingsTargetSection,
            settings = state.settings,
            stats = overviewStats,
            marketCatalog = state.marketCatalog,
            marketCallbacks = marketCallbacks,
            onUpdateSettings = onUpdateSettings,
            onTestConnection = onTestConnection,
            onFetchModels = onFetchModels,
            onScanLocalEngines = onScanLocalEngines,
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
    onRenameClick: () -> Unit,
    onNewChat: () -> Unit,
    onSelectTab: (WorkspaceViewTab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onSend: (String) -> Unit,
    onRegenerateLast: () -> Unit,
    onStop: () -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onResolveApproval: (Boolean) -> Unit,
    onAddTask: (String) -> Unit,
    onToggleTask: (SessionTaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onCyclePermission: () -> Unit,
    onCycleReasoningEffort: () -> Unit,
    onSelectModelFromGroup: (String, ProviderConfig, String) -> Unit,
    onDismissBanner: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRefreshDevice: () -> Unit,
    onRequestShizuku: () -> Unit,
    onRunTerminal: (String) -> Unit,
    onRunSsh: (SshHostConfig, String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onToast: (String) -> Unit,
    onTogglePlan: () -> Unit = {},
    onApprovePlan: () -> Unit = {},
    onRejectPlan: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    val providerName = remember(state.settings) {
        ModelCatalogHelper.activeProviderLabel(state.settings)
    }
    val modelGroups = remember(state.settings) {
        ModelCatalogHelper.buildModelGroups(state.settings)
    }
    var prevTabOrdinal by remember { mutableIntStateOf(state.activeTab.ordinal) }

    Column(
        modifier = modifier
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (showMenuButton) {
                    IconButton(onClick = onToggleMenu, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "打开侧边栏",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = state.activeSessionId != null, onClick = onRenameClick)
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                )

                if (isWide) {
                    Text(
                        text = state.settings.permissionMode.label,
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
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
                                    .size(6.5.dp)
                                    .clip(CircleShape)
                                    .background(if (apiConfigured) palette.success else palette.warning),
                            )
                            val modelPart = state.settings.provider.model.ifBlank { "未选模型" }
                            Text(
                                text = "$providerName · $modelPart",
                                color = palette.textPrimary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onNewChat, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "新建任务",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(onClick = onOpenOverview, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "打开设置",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in state.visibleTabs) {
                val active = state.activeTab == tab
                val barWidth by animateDpAsState(
                    targetValue = if (active) 24.dp else 0.dp,
                    animationSpec = SilkMotion.springTween(SilkMotion.SpringPreset.SNAP),
                    label = "tabUnderline_${tab.name}",
                )
                Column(
                    modifier = Modifier
                        .clickable {
                            prevTabOrdinal = state.activeTab.ordinal
                            onSelectTab(tab)
                        }
                        .padding(top = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) palette.accent else palette.textSecondary,
                        fontSize = 12.5.sp,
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

                        ToolApprovalDock(
                            approval = state.pendingApproval,
                            onApprove = { onResolveApproval(true) },
                            onDeny = { onResolveApproval(false) },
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

                        if (state.planState.phase == PlanPhase.AWAITING_APPROVAL) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.settingsCard,
                                border = BorderStroke(1.dp, palette.settingsCardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "计划待批准：${state.planState.goal}",
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    for ((index, step) in state.planState.steps.withIndex()) {
                                        Text(
                                            text = "${index + 1}. ${step.title}",
                                            color = palette.textSecondary,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(top = 8.dp),
                                    ) {
                                        TextButton(onClick = onApprovePlan) {
                                            Text("批准并执行", color = palette.accent, fontWeight = FontWeight.SemiBold)
                                        }
                                        TextButton(onClick = onRejectPlan) {
                                            Text("打回改计划", color = palette.textSecondary)
                                        }
                                    }
                                }
                            }
                        }

                        SilkComposer(
                            isStreaming = state.isStreaming,
                            modelBadge = state.settings.provider.model,
                            modelGroups = modelGroups,
                            pendingAttachments = state.pendingAttachments,
                            permissionMode = state.settings.permissionMode,
                            telemetry = state.telemetry,
                            onSend = onSend,
                            onStop = onStop,
                            onPickImage = onPickImage,
                            onPickFile = onPickFile,
                            onRemoveAttachment = onRemoveAttachment,
                            onCyclePermission = onCyclePermission,
                            reasoningEffort = state.settings.provider.reasoningEffort,
                            onCycleReasoningEffort = onCycleReasoningEffort,
                            onSelectModelFromGroup = onSelectModelFromGroup,
                            onOpenSettings = onOpenSettings,
                            onOpenMarketplace = onOpenMarketplace,
                            planActive = state.planState.isActive,
                            onTogglePlan = onTogglePlan,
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

                WorkspaceViewTab.FILES -> {
                    CodexFilesPanel(modifier = Modifier.fillMaxSize())
                }

                WorkspaceViewTab.DIFF -> {
                    CodexDiffPanel(modifier = Modifier.fillMaxSize())
                }

                WorkspaceViewTab.GIT -> {
                    val gitContext = LocalContext.current
                    GitPanel(
                        workspaceDir = File(gitContext.filesDir, "workspace"),
                        approvalMode = state.settings.permissionMode,
                        modifier = Modifier.fillMaxSize(),
                        onOpenUrl = { url ->
                            runCatching {
                                gitContext.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(url)),
                                )
                            }
                        },
                    )
                }

                WorkspaceViewTab.PLATFORM -> {
                    PlatformPanel(
                        settings = state.settings,
                        onUpdateSettings = onUpdateSettings,
                        onToast = onToast,
                        modifier = Modifier.fillMaxSize(),
                    )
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
                    // SilkCode v0.2：终端页签受限真执行（审批模式联动）
                    CodexTerminalPanel(
                        approvalMode = state.settings.permissionMode,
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
