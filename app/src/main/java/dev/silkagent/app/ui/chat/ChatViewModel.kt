package dev.silkagent.app.ui.chat

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.silkagent.app.core.database.ChatRepository
import dev.silkagent.app.core.kernel.KernelMetrics
import dev.silkagent.app.core.kernel.KernelToolBus
import dev.silkagent.app.core.kernel.LocalPortService
import dev.silkagent.app.core.kernel.SilkMicroKernel
import dev.silkagent.app.core.kernel.SilkPluginCatalog
import dev.silkagent.app.core.market.AiPluginRecommendation
import dev.silkagent.app.core.market.CommunityPluginEntry
import dev.silkagent.app.core.market.MarketCatalogState
import dev.silkagent.app.core.market.MarketDiagnosticsReport
import dev.silkagent.app.core.market.PluginInstallResult
import dev.silkagent.app.core.market.SilkPluginEngine
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.MemoryNote
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.PendingToolApproval
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SessionTelemetry
import dev.silkagent.app.core.model.SshHostConfig
import dev.silkagent.app.core.model.StreamChunk
import dev.silkagent.app.core.model.ToolCallItem
import dev.silkagent.app.core.model.WorkspaceViewTab
import dev.silkagent.app.core.privilege.CommandExecResult
import dev.silkagent.app.core.privilege.DeviceSnapshot
import dev.silkagent.app.core.privilege.PrivilegeBridge
import dev.silkagent.app.core.privilege.PrivilegeStatus
import dev.silkagent.app.core.settings.SettingsStore
import dev.silkagent.app.core.transport.AgentTransport
import dev.silkagent.app.core.transport.ConnectionProbeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

@Immutable
data class ChatUiState(
    val sessions: List<ChatSession> = emptyList(),
    val activeSessionId: String? = null,
    val activeWorkspace: String = "默认工作区",
    val activeTab: WorkspaceViewTab = WorkspaceViewTab.CHAT,
    val visibleTabs: List<WorkspaceViewTab> = SilkPluginCatalog.visibleTabs(PluginIds.defaultEnabled),
    val messages: List<ChatMessage> = emptyList(),
    val tasks: List<SessionTaskItem> = emptyList(),
    val telemetry: SessionTelemetry = SessionTelemetry(),
    val isStreaming: Boolean = false,
    val searchQuery: String = "",
    val settings: AppSettings = AppSettings(),
    val kernelMetrics: KernelMetrics = KernelMetrics(),
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus(),
    val deviceSnapshot: DeviceSnapshot? = null,
    val terminalLogs: List<Pair<String, CommandExecResult>> = emptyList(),
    val sshLogs: List<Pair<String, CommandExecResult>> = emptyList(),
    val pendingAttachments: List<ChatAttachment> = emptyList(),
    val pendingApproval: PendingToolApproval? = null,
    val discoveredLocalServices: List<LocalPortService> = emptyList(),
    val marketCatalog: MarketCatalogState = MarketCatalogState(),
    val bannerMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val kernel: SilkMicroKernel,
    private val repository: ChatRepository,
    private val settingsStore: SettingsStore,
    private val transport: AgentTransport,
    private val privilegeBridge: PrivilegeBridge,
    private val toolBus: KernelToolBus,
    private val pluginEngine: SilkPluginEngine,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeSessionId = MutableStateFlow<String?>(null)
    private val activeWorkspace = MutableStateFlow("默认工作区")
    private val activeTab = MutableStateFlow(WorkspaceViewTab.CHAT)
    private val liveStreamingMessage = MutableStateFlow<ChatMessage?>(null)
    private val bannerMessage = MutableStateFlow<String?>(null)
    private val privilegeStatus = MutableStateFlow(PrivilegeStatus())
    private val deviceSnapshot = MutableStateFlow<DeviceSnapshot?>(null)
    private val terminalLogs = MutableStateFlow<List<Pair<String, CommandExecResult>>>(emptyList())
    private val sshLogs = MutableStateFlow<List<Pair<String, CommandExecResult>>>(emptyList())
    private val pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    private val pendingApproval = MutableStateFlow<PendingToolApproval?>(null)
    private val discoveredLocalServices = MutableStateFlow<List<LocalPortService>>(emptyList())

    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var streamJob: Job? = null

    private val sessionsFlow = searchQuery.flatMapLatest { q ->
        repository.observeSessions(q)
    }

    private val dbMessagesFlow = activeSessionId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }

    private val tasksFlow = activeSessionId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeTasks(id)
    }

    private val systemStateFlow = combine(
        kernel.metrics,
        privilegeStatus,
        deviceSnapshot,
        terminalLogs,
        sshLogs,
    ) { metrics, priv, snap, tLogs, sLogs ->
        SystemBundle(metrics, priv, snap, tLogs, sLogs)
    }

    private val interactiveFlow = combine(
        pendingAttachments,
        pendingApproval,
        discoveredLocalServices,
        pluginEngine.catalogState,
    ) { atts, appr, locals, catalog ->
        InteractiveBundle(atts, appr, locals, catalog)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        sessionsFlow,
        activeSessionId,
        activeWorkspace,
        activeTab,
        dbMessagesFlow,
        tasksFlow,
        liveStreamingMessage,
        settingsStore.settingsFlow,
        searchQuery,
        bannerMessage,
        systemStateFlow,
        interactiveFlow,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sessions = values[0] as List<ChatSession>
        val activeId = values[1] as String?
        val workspace = values[2] as String
        val requestedTab = values[3] as WorkspaceViewTab
        @Suppress("UNCHECKED_CAST")
        val persisted = values[4] as List<ChatMessage>
        @Suppress("UNCHECKED_CAST")
        val tasks = values[5] as List<SessionTaskItem>
        val live = values[6] as ChatMessage?
        val settings = values[7] as AppSettings
        val query = values[8] as String
        val banner = values[9] as String?
        val sys = values[10] as SystemBundle
        val inter = values[11] as InteractiveBundle

        kernel.updateActivePluginCount(settings.enabledPlugins.size)
        val visibleTabs = SilkPluginCatalog.visibleTabs(settings.enabledPlugins)
        val effectiveTab = if (requestedTab in visibleTabs) requestedTab else WorkspaceViewTab.CHAT

        val mergedMessages = if (live != null && live.sessionId == activeId) {
            persisted.filterNot { it.id == live.id } + live
        } else {
            persisted
        }

        val telemetry = computeTelemetry(mergedMessages, settings)

        ChatUiState(
            sessions = sessions,
            activeSessionId = activeId,
            activeWorkspace = workspace,
            activeTab = effectiveTab,
            visibleTabs = visibleTabs,
            messages = mergedMessages,
            tasks = tasks,
            telemetry = telemetry,
            isStreaming = live != null && live.isStreaming,
            searchQuery = query,
            settings = settings,
            kernelMetrics = sys.metrics,
            privilegeStatus = sys.priv,
            deviceSnapshot = sys.snap,
            terminalLogs = sys.terminalLogs,
            sshLogs = sys.sshLogs,
            pendingAttachments = inter.attachments,
            pendingApproval = inter.approval,
            discoveredLocalServices = inter.localServices,
            marketCatalog = inter.catalog,
            bannerMessage = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(),
    )

    init {
        refreshPrivilegeStatus()
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectTab(tab: WorkspaceViewTab) {
        activeTab.value = tab
    }

    fun selectSession(sessionId: String) {
        if (activeSessionId.value == sessionId) {
            activeTab.value = WorkspaceViewTab.CHAT
            return
        }
        val target = uiState.value.sessions.firstOrNull { it.id == sessionId }
        if (target != null) {
            activeWorkspace.value = target.workspace
        }
        activeSessionId.value = sessionId
        activeTab.value = WorkspaceViewTab.CHAT
    }

    fun createNewSession(workspace: String = activeWorkspace.value) {
        stopGeneration()
        activeWorkspace.value = workspace
        activeSessionId.value = null
        activeTab.value = WorkspaceViewTab.CHAT
        bannerMessage.value = null
    }

    fun renameActiveSession(newTitle: String) {
        val sid = activeSessionId.value ?: return
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.updateSessionTitle(sid, clean, System.currentTimeMillis())
        }
    }

    fun togglePin(session: ChatSession) {
        viewModelScope.launch {
            repository.togglePin(session.id, !session.pinned)
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            if (activeSessionId.value == sessionId) {
                stopGeneration()
                activeSessionId.value = null
            }
            repository.deleteSession(sessionId)
        }
    }

    fun addAttachment(attachment: ChatAttachment) {
        pendingAttachments.value = (pendingAttachments.value + attachment).take(6)
    }

    fun removeAttachment(id: String) {
        pendingAttachments.value = pendingAttachments.value.filterNot { it.id == id }
    }

    fun resolveToolApproval(approved: Boolean) {
        pendingApproval.value = null
        approvalDeferred?.complete(approved)
        approvalDeferred = null
    }

    fun addTask(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            addTaskInternal(clean)
        }
    }

    private suspend fun addTaskInternal(clean: String) {
        val now = System.currentTimeMillis()
        val sid = ensureActiveSession(defaultTitle = clean.take(28), now = now)
        repository.upsertTask(
            SessionTaskItem(
                id = UUID.randomUUID().toString(),
                sessionId = sid,
                title = clean,
                done = false,
                createdAt = now,
            )
        )
    }

    fun toggleTask(task: SessionTaskItem) {
        viewModelScope.launch {
            repository.toggleTask(task.id, !task.done)
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
        }
    }

    fun dismissBanner() {
        bannerMessage.value = null
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(transform)
            refreshPrivilegeStatus()
        }
    }

    fun cyclePermissionMode() {
        val modes = AgentPermissionMode.entries
        val current = uiState.value.settings.permissionMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        updateSettings { it.copy(permissionMode = next) }
    }

    fun selectQuickModel(modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        updateSettings { prev ->
            val nextModels = ModelCatalogHelper.cleanModelList(prev.provider.models + clean)
            val nextProvider = prev.provider.copy(model = clean, models = nextModels)
            val nextChannels = if (prev.activeChannelId.isNotBlank()) {
                prev.savedChannels.map { ch ->
                    if (ch.id == prev.activeChannelId) {
                        ch.copy(config = ch.config.copy(model = clean, models = ModelCatalogHelper.cleanModelList(ch.config.models + clean)))
                    } else ch
                }
            } else prev.savedChannels
            prev.copy(provider = nextProvider, savedChannels = nextChannels)
        }
    }

    fun selectModelFromGroup(channelId: String, config: ProviderConfig, modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        updateSettings { prev ->
            val nextModels = ModelCatalogHelper.cleanModelList(config.models + clean)
            val nextProvider = config.copy(
                model = clean,
                models = nextModels,
                systemPrompt = config.systemPrompt.ifBlank { prev.provider.systemPrompt },
            )
            val nextChannels = if (channelId.isNotBlank()) {
                prev.savedChannels.map { ch ->
                    if (ch.id == channelId) {
                        ch.copy(config = ch.config.copy(model = clean, models = nextModels))
                    } else ch
                }
            } else prev.savedChannels
            prev.copy(
                activeChannelId = channelId,
                provider = nextProvider,
                savedChannels = nextChannels,
            )
        }
    }

    fun refreshPrivilegeStatus() {
        viewModelScope.launch {
            val mode = uiState.value.settings.privilegeMode
            privilegeStatus.value = privilegeBridge.probeStatus(mode)
        }
    }

    fun requestShizukuPermission(): Boolean {
        val triggered = privilegeBridge.requestShizukuPermission()
        if (triggered) refreshPrivilegeStatus()
        return triggered
    }

    fun collectDeviceSnapshot() {
        viewModelScope.launch {
            deviceSnapshot.value = privilegeBridge.collectDeviceSnapshot()
            refreshPrivilegeStatus()
        }
    }

    suspend fun scanLocalEngines(): List<LocalPortService> {
        val found = toolBus.scanLocalAiPorts()
        discoveredLocalServices.value = found
        return found
    }

    fun runTerminalCommand(command: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val res = privilegeBridge.executeCommand(clean, uiState.value.settings.privilegeMode)
            terminalLogs.value = (terminalLogs.value + (clean to res)).takeLast(30)
        }
    }

    fun runSshCommand(host: SshHostConfig, command: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val res = privilegeBridge.executeSshCommand(host, clean, uiState.value.settings.privilegeMode)
            sshLogs.value = (sshLogs.value + ("${host.label}: $clean" to res)).takeLast(30)
        }
    }

    fun addMemoryNote(title: String, content: String) {
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) return
        val note = MemoryNote(
            id = "mem_${UUID.randomUUID().toString().take(8)}",
            title = title.trim().ifBlank { cleanContent.take(16) },
            content = cleanContent,
            createdAt = System.currentTimeMillis(),
        )
        updateSettings { prev ->
            prev.copy(
                memories = listOf(note) + prev.memories,
                enabledPlugins = prev.enabledPlugins + PluginIds.MEMORY_VAULT,
            )
        }
    }

    fun deleteMemoryNote(id: String) {
        updateSettings { prev ->
            prev.copy(memories = prev.memories.filterNot { it.id == id })
        }
    }

    suspend fun probeProviderConnection(config: ProviderConfig): ConnectionProbeResult {
        return transport.testConnection(config)
    }

    suspend fun fetchProviderModels(config: ProviderConfig): Result<List<String>> {
        return transport.fetchModels(config)
    }

    suspend fun loadMarketCatalog(forceRefresh: Boolean = false): MarketCatalogState {
        val s = uiState.value.settings
        return pluginEngine.loadCatalog(
            region = s.marketRegion,
            extraSources = s.marketSources,
            forceRefresh = forceRefresh,
        )
    }

    suspend fun installCommunityPlugin(
        entry: CommunityPluginEntry,
        onProgress: (String) -> Unit = {},
    ): PluginInstallResult {
        val s = uiState.value.settings
        val result = pluginEngine.installCommunityPlugin(entry, s.marketRegion, onProgress)
        if (result.success && result.spec != null) {
            val spec = result.spec
            val theme = result.compiledTheme
            settingsStore.updateSettings { prev ->
                val nextCustoms = prev.customPlugins.filterNot { it.id == spec.id } + spec
                val nextThemes = if (theme != null) {
                    prev.customThemes.filterNot { it.id == theme.id } + theme
                } else {
                    prev.customThemes
                }
                prev.copy(
                    customPlugins = nextCustoms,
                    enabledPlugins = prev.enabledPlugins + spec.id,
                    customThemes = nextThemes,
                    activeThemeId = theme?.id ?: prev.activeThemeId,
                )
            }
        }
        return result
    }

    suspend fun installPluginFromDirectInput(
        rawInput: String,
        onProgress: (String) -> Unit = {},
    ): PluginInstallResult {
        val s = uiState.value.settings
        val result = pluginEngine.installFromDirectInput(rawInput, s.marketRegion, onProgress)
        if (result.success && result.spec != null) {
            val spec = result.spec
            val theme = result.compiledTheme
            settingsStore.updateSettings { prev ->
                val nextCustoms = prev.customPlugins.filterNot { it.id == spec.id } + spec
                val nextThemes = if (theme != null) {
                    prev.customThemes.filterNot { it.id == theme.id } + theme
                } else {
                    prev.customThemes
                }
                prev.copy(
                    customPlugins = nextCustoms,
                    enabledPlugins = prev.enabledPlugins + spec.id,
                    customThemes = nextThemes,
                    activeThemeId = theme?.id ?: prev.activeThemeId,
                )
            }
        }
        return result
    }

    fun uninstallCustomPlugin(pluginId: String) {
        val target = uiState.value.settings.customPlugins.firstOrNull { it.id == pluginId }
        if (target != null) {
            pluginEngine.removePluginFiles(target)
        }
        updateSettings { prev ->
            val removedThemeId = target?.themeId.orEmpty()
            prev.copy(
                customPlugins = prev.customPlugins.filterNot { it.id == pluginId },
                enabledPlugins = prev.enabledPlugins - pluginId,
                pluginNotes = prev.pluginNotes - pluginId,
                pluginGroups = prev.pluginGroups - pluginId,
                customThemes = if (removedThemeId.isNotBlank()) prev.customThemes.filterNot { it.id == removedThemeId } else prev.customThemes,
                activeThemeId = if (removedThemeId.isNotBlank() && prev.activeThemeId == removedThemeId) "auto" else prev.activeThemeId,
            )
        }
    }

    suspend fun bridgeInstallToLocalDsh(entry: CommunityPluginEntry): String {
        return pluginEngine.bridgeInstallToLocalDsh(entry, uiState.value.settings)
    }

    suspend fun aiSearchMarket(query: String): Result<List<AiPluginRecommendation>> {
        val s = uiState.value.settings
        if (pluginEngine.catalogState.value.plugins.isEmpty()) {
            loadMarketCatalog(forceRefresh = false)
        }
        return pluginEngine.aiSearchPlugins(query, s.provider, transport)
    }

    suspend fun aiRecommendMarket(excludeIds: Set<String> = emptySet()): Result<List<AiPluginRecommendation>> {
        val s = uiState.value.settings
        if (pluginEngine.catalogState.value.plugins.isEmpty()) {
            loadMarketCatalog(forceRefresh = false)
        }
        return pluginEngine.aiRecommendPlugins(s, transport, excludeIds)
    }

    fun exportMarketBackup(): String = pluginEngine.exportBackupJson(uiState.value.settings)

    suspend fun importMarketBackup(rawJson: String): Result<String> {
        val parsed = pluginEngine.parseBackupJson(rawJson)
        val payload = parsed.getOrElse { return Result.failure(it) }
        settingsStore.updateSettings { prev ->
            val mergedPlugins = LinkedHashMap<String, dev.silkagent.app.core.model.CustomPluginSpec>()
            prev.customPlugins.forEach { mergedPlugins[it.id] = it }
            payload.customPlugins.forEach { mergedPlugins[it.id] = it }

            val mergedThemes = LinkedHashMap<String, dev.silkagent.app.core.model.CustomThemePack>()
            prev.customThemes.forEach { mergedThemes[it.id] = it }
            payload.customThemes.forEach { mergedThemes[it.id] = it }

            val mergedSources = LinkedHashMap<String, dev.silkagent.app.core.model.MarketIndexSource>()
            prev.marketSources.forEach { mergedSources[it.id] = it }
            payload.marketSources.forEach { mergedSources[it.id] = it }

            prev.copy(
                activeThemeId = payload.activeThemeId.ifBlank { prev.activeThemeId },
                enabledPlugins = prev.enabledPlugins + payload.enabledPlugins,
                customPlugins = mergedPlugins.values.toList(),
                customThemes = mergedThemes.values.toList(),
                favoritePluginIds = prev.favoritePluginIds + payload.favoritePluginIds,
                pluginNotes = prev.pluginNotes + payload.pluginNotes,
                pluginGroups = prev.pluginGroups + payload.pluginGroups,
                marketSources = mergedSources.values.toList(),
            )
        }
        return Result.success("已合并恢复 ${payload.enabledPlugins.size} 个启用项、${payload.customPlugins.size} 个扩展与 ${payload.favoritePluginIds.size} 个收藏")
    }

    suspend fun runMarketDiagnostics(): MarketDiagnosticsReport {
        return pluginEngine.runDiagnostics(uiState.value.settings)
    }

    fun stopGeneration() {
        resolveToolApproval(false)
        streamJob?.cancel()
        streamJob = null
        val current = liveStreamingMessage.value
        if (current != null) {
            val finalized = current.copy(isStreaming = false)
            liveStreamingMessage.value = null
            viewModelScope.launch {
                if (finalized.content.isNotBlank() || finalized.reasoning.isNotBlank()) {
                    repository.upsertMessage(finalized)
                    repository.touchSession(finalized.sessionId, System.currentTimeMillis())
                }
            }
        }
    }

    fun regenerateLastReply() {
        val lastUser = uiState.value.messages.lastOrNull { it.role == MessageRole.USER } ?: return
        sendMessage(lastUser.content)
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        val attachments = pendingAttachments.value
        if (prompt.isEmpty() && attachments.isEmpty()) return

        // Built-in practical slash commands
        if (prompt.startsWith("/task ")) {
            addTask(prompt.removePrefix("/task ").trim())
            return
        }
        if (prompt == "/new") {
            createNewSession()
            return
        }
        if (prompt.startsWith("/mem ")) {
            val body = prompt.removePrefix("/mem ").trim()
            if (body.isNotEmpty()) addMemoryNote(body.take(18), body)
            return
        }
        if (prompt.startsWith("/shell ")) {
            val cmd = prompt.removePrefix("/shell ").trim()
            if (cmd.isNotEmpty()) executeInlineShellInChat(cmd)
            return
        }
        if (prompt.startsWith("/fetch ")) {
            val url = prompt.removePrefix("/fetch ").trim()
            if (url.isNotEmpty()) executeInlineWebFetchInChat(url)
            return
        }
        if (prompt.startsWith("/find-plugin ") || prompt == "/find-plugin") {
            val q = prompt.removePrefix("/find-plugin").trim()
            executeFindPluginInChat(q.ifBlank { "效率 工具 记忆 主题" })
            return
        }

        val settings = uiState.value.settings
        val provider = buildEffectiveProvider(settings)
        if (provider.baseUrl.isBlank()) {
            bannerMessage.value = "请先点击这里或右下角模型按钮，添加服务商并填写接口地址"
            return
        }
        val isLocal = ModelCatalogHelper.isLocalUrl(provider.baseUrl)
        if (provider.apiKey.isBlank() && !isLocal) {
            bannerMessage.value = "请先点击这里或右下角模型按钮，填写服务商 API Key"
            return
        }
        if (provider.model.isBlank()) {
            bannerMessage.value = "请先获取模型列表或手动添加一个模型后再开始对话"
            return
        }

        pendingAttachments.value = emptyList()
        bannerMessage.value = null
        activeTab.value = WorkspaceViewTab.CHAT
        stopGeneration()

        val textFiles = attachments.filter { it.kind == AttachmentKind.TEXT_FILE }
        val imageAttachments = attachments.filter { it.kind == AttachmentKind.IMAGE }
        val fullUserText = buildString {
            append(prompt.ifBlank { "请分析我附加的图片或文件内容。" })
            for (file in textFiles) {
                append("\n\n<附件 文件名=\"${file.name}\">\n")
                append(file.data.take(16_000))
                append("\n</附件>")
            }
            if (imageAttachments.isNotEmpty()) {
                append("\n\n[已附带 ${imageAttachments.size} 张图片: ${imageAttachments.joinToString(", ") { it.name }}]")
            }
        }

        streamJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val title = (prompt.ifBlank { attachments.firstOrNull()?.name ?: "新会话" })
                .lineSequence().firstOrNull().orEmpty().take(36).ifBlank { "新会话" }
            val sessionId = ensureActiveSession(defaultTitle = title, now = now)

            val existing = repository.getMessages(sessionId)
            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = MessageRole.USER,
                content = fullUserText,
                createdAt = now,
            )
            repository.upsertMessage(userMsg)
            if (existing.isEmpty()) {
                repository.updateSessionTitle(sessionId, title, now)
            } else {
                repository.touchSession(sessionId, now)
            }

            // Multi-step Agentic tool loop (up to 4 autonomous tool rounds per user turn)
            val workingHistory = (existing + userMsg).toMutableList()
            val toolsJson = toolBus.toOpenAiToolsJson(settings)

            for (round in 0 until MAX_AGENT_TOOL_ROUNDS) {
                val assistantId = UUID.randomUUID().toString()
                val assistantStart = System.currentTimeMillis()
                val streamStartNs = System.nanoTime()
                val contentBuf = StringBuilder()
                val reasoningBuf = StringBuilder()
                val toolsMap = LinkedHashMap<String, ToolCallItem>()
                var reasoningStartNs = 0L
                var reasoningDurationMs = 0L
                var lastEmitNs = 0L

                fun buildSnapshot(streaming: Boolean, isError: Boolean = false): ChatMessage {
                    val elapsedMs = ((System.nanoTime() - streamStartNs) / 1_000_000L).coerceAtLeast(1L)
                    val approxTokens = estimateTokenCount(contentBuf.length + reasoningBuf.length)
                    val tps = if (elapsedMs >= 150L) approxTokens * 1000f / elapsedMs else 0f
                    return ChatMessage(
                        id = assistantId,
                        sessionId = sessionId,
                        role = MessageRole.ASSISTANT,
                        content = contentBuf.toString(),
                        reasoning = reasoningBuf.toString(),
                        reasoningDurationMs = reasoningDurationMs,
                        totalDurationMs = elapsedMs,
                        tokensPerSec = tps,
                        toolCalls = toolsMap.values.toList(),
                        isStreaming = streaming,
                        isError = isError,
                        createdAt = assistantStart,
                    )
                }

                liveStreamingMessage.value = buildSnapshot(streaming = true)

                try {
                    transport.streamChat(
                        config = provider,
                        history = workingHistory,
                        latestAttachments = if (round == 0) imageAttachments else emptyList(),
                        toolsJson = toolsJson,
                    ).collect { chunk ->
                        val nowNs = System.nanoTime()
                        when (chunk) {
                            is StreamChunk.ReasoningDelta -> {
                                if (reasoningStartNs == 0L) reasoningStartNs = nowNs
                                reasoningBuf.append(chunk.delta)
                                reasoningDurationMs = (nowNs - reasoningStartNs) / 1_000_000L
                            }
                            is StreamChunk.TextDelta -> {
                                contentBuf.append(chunk.delta)
                            }
                            is StreamChunk.ToolCallDelta -> {
                                val prev = toolsMap[chunk.id]
                                toolsMap[chunk.id] = ToolCallItem(
                                    id = chunk.id,
                                    name = chunk.name.ifBlank { prev?.name ?: "工具调用" },
                                    arguments = (prev?.arguments ?: "") + chunk.argumentsDelta,
                                    status = "pending",
                                )
                            }
                            StreamChunk.Done -> Unit
                        }

                        if (nowNs - lastEmitNs >= STREAM_COALESCE_NS || chunk is StreamChunk.Done) {
                            lastEmitNs = nowNs
                            liveStreamingMessage.value = buildSnapshot(streaming = chunk !is StreamChunk.Done)
                        }
                    }

                    // If model invoked tools, run them through Microkernel Tool Bus (with permission gate)
                    if (toolsMap.isNotEmpty() && round < MAX_AGENT_TOOL_ROUNDS - 1) {
                        val executedTools = mutableListOf<ToolCallItem>()
                        val resultSummary = StringBuilder()

                        for ((_, call) in toolsMap) {
                            // 只读模式：写类工具直接拒绝，不弹审批卡、不执行
                            if (toolBus.isDeniedInMode(call.name, settings.permissionMode)) {
                                val deniedCall = call.copy(
                                    output = "只读模式已拒绝写操作工具 ${call.name}（切换到请求批准或完全访问后可执行）",
                                    status = "denied",
                                )
                                executedTools += deniedCall
                                toolsMap[call.id] = deniedCall
                                resultSummary.appendLine("[工具 ${call.name} 被只读模式拒绝]\n${deniedCall.output}\n")
                                continue
                            }
                            val needsApproval = toolBus.requiresUserApproval(call.name, settings.permissionMode)
                            val approved = if (!needsApproval) {
                                true
                            } else {
                                val deferred = CompletableDeferred<Boolean>()
                                approvalDeferred = deferred
                                pendingApproval.value = PendingToolApproval(
                                    callId = call.id,
                                    toolName = call.name,
                                    arguments = call.arguments,
                                    reason = if (call.name == "shell_exec") "请求批准模式：终端命令需您确认后执行" else "请求批准模式：写操作工具需确认",
                                )
                                deferred.await()
                            }

                            val output = if (approved) {
                                toolBus.executeTool(
                                    name = call.name,
                                    argumentsJson = call.arguments,
                                    settings = settings,
                                    onAddTask = { t -> addTaskInternal(t) },
                                    onAddMemory = { t, c -> addMemoryNote(t, c) },
                                )
                            } else {
                                "用户拒绝执行工具 ${call.name}"
                            }

                            val completedCall = call.copy(
                                output = output,
                                status = if (approved) "done" else "denied",
                            )
                            executedTools += completedCall
                            toolsMap[call.id] = completedCall
                            resultSummary.appendLine("[工具 ${call.name} 返回结果]\n$output\n")
                        }

                        val intermediateMsg = buildSnapshot(streaming = false).copy(toolCalls = executedTools)
                        liveStreamingMessage.value = null
                        repository.upsertMessage(intermediateMsg)
                        repository.touchSession(sessionId, System.currentTimeMillis())

                        workingHistory += intermediateMsg
                        workingHistory += ChatMessage(
                            id = "tool_res_${UUID.randomUUID().toString().take(6)}",
                            sessionId = sessionId,
                            role = MessageRole.USER,
                            content = "以下是刚刚执行的工具返回结果，请结合结果继续用中文完成回答：\n\n$resultSummary",
                            createdAt = System.currentTimeMillis(),
                        )
                        continue
                    }

                    val finished = buildSnapshot(streaming = false)
                    liveStreamingMessage.value = null
                    repository.upsertMessage(finished)
                    repository.touchSession(sessionId, System.currentTimeMillis())
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val errText = if (contentBuf.isNotEmpty()) {
                        contentBuf.toString() + "\n\n[已中断：${t.message ?: t.javaClass.simpleName}]"
                    } else {
                        "请求失败：${t.message ?: t.javaClass.simpleName}"
                    }
                    contentBuf.clear()
                    contentBuf.append(errText)
                    val failed = buildSnapshot(streaming = false, isError = true)
                    liveStreamingMessage.value = null
                    repository.upsertMessage(failed)
                    repository.touchSession(sessionId, System.currentTimeMillis())
                    break
                }
            }
        }
    }

    private fun executeInlineShellInChat(cmd: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sid = ensureActiveSession(defaultTitle = "终端: ${cmd.take(24)}", now = now)
            repository.upsertMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    role = MessageRole.USER,
                    content = "/shell $cmd",
                    createdAt = now,
                )
            )
            val res = privilegeBridge.executeCommand(cmd, uiState.value.settings.privilegeMode)
            val tool = ToolCallItem(
                id = "shell_$now",
                name = "特权终端 (${res.usedChannel})",
                arguments = cmd,
                output = res.output,
                status = if (res.exitCode == 0) "done" else "error",
            )
            repository.upsertMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    role = MessageRole.ASSISTANT,
                    content = "```sh\n${res.output}\n```\n\n通道：`${res.usedChannel}` · 退出码：`${res.exitCode}` · 耗时：`${res.durationMs}ms`",
                    totalDurationMs = res.durationMs,
                    toolCalls = listOf(tool),
                    createdAt = System.currentTimeMillis(),
                )
            )
            repository.touchSession(sid, System.currentTimeMillis())
        }
    }

    private fun executeInlineWebFetchInChat(url: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sid = ensureActiveSession(defaultTitle = "网页: ${url.take(24)}", now = now)
            repository.upsertMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    role = MessageRole.USER,
                    content = "/fetch $url",
                    createdAt = now,
                )
            )
            val start = System.currentTimeMillis()
            val text = toolBus.fetchReadableWebPage(url)
            val dur = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val tool = ToolCallItem(
                id = "fetch_$now",
                name = "网页读取 (web_fetch)",
                arguments = url,
                output = text.take(1500),
                status = "done",
            )
            repository.upsertMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    role = MessageRole.ASSISTANT,
                    content = "已提取 `$url` 正文（前 2500 字）：\n\n${text.take(2500)}",
                    totalDurationMs = dur,
                    toolCalls = listOf(tool),
                    createdAt = System.currentTimeMillis(),
                )
            )
            repository.touchSession(sid, System.currentTimeMillis())
        }
    }

    private fun executeFindPluginInChat(query: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sid = ensureActiveSession(defaultTitle = "找插件: ${query.take(20)}", now = now)
            repository.upsertMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    role = MessageRole.USER,
                    content = "/find-plugin $query",
                    createdAt = now,
                )
            )
            val start = System.currentTimeMillis()
            val catalog = loadMarketCatalog(forceRefresh = false)
            val settings = uiState.value.settings
            val isLocal = settings.provider.baseUrl.contains("127.0.0.1") || settings.provider.baseUrl.contains("localhost")
            val useAi = settings.provider.apiKey.isNotBlank() || isLocal

            val recs = if (useAi && catalog.plugins.isNotEmpty()) {
                pluginEngine.aiSearchPlugins(query, settings.provider, transport)
                    .getOrElse {
                        SilkPluginEngine.preRankCandidates(catalog.plugins, query, limit = 6)
                            .map { AiPluginRecommendation(it, "关键词与热度匹配") }
                    }
            } else {
                SilkPluginEngine.preRankCandidates(catalog.plugins, query, limit = 6)
                    .map { AiPluginRecommendation(it, "关键词与热度匹配") }
            }

            val dur = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val md = if (recs.isEmpty()) {
                "在 DSH 社区目录（共 ${catalog.totalCount} 个插件）中暂未找到与「$query」直接匹配的插件。你可以打开右上角 **设置 → 插件市场** 按分类浏览。"
            } else {
                buildString {
                    appendLine("已从社区目录（共 **${catalog.totalCount}** 个插件）为你挑出最匹配的 **${recs.size}** 个插件：")
                    appendLine()
                    recs.forEachIndexed { i, rec ->
                        val p = rec.plugin
                        val caps = if (p.capabilities.isEmpty()) "无敏感权限" else p.capabilities.joinToString(" · ") { SilkPluginEngine.capabilityLabel(it) }
                        appendLine("### ${i + 1}. ${p.name} `★${p.stars}` · `${p.adapterBadge.label}`")
                        appendLine("- **推荐理由**：${rec.reason}")
                        appendLine("- **简介**：${p.displayDescription}")
                        appendLine("- **权限扫描**：$caps")
                        if (p.url.isNotBlank()) appendLine("- **源码**：${p.url}")
                        if (p.installCommand.isNotBlank()) appendLine("- **安装命令**：`${p.installCommand}`")
                        appendLine()
                    }
                    append("> 提示：打开 **设置 → 插件市场 → 发现** 搜索插件名即可一键直连下载并自动挂载（主题自动编译、Skill 自动注入）。")
                }
            }

            val tool = ToolCallItem(
                id = "find_plugin_$now",
                name = "插件市场检索 (/find-plugin)",
                arguments = query,
                output = "命中 ${recs.size} 个社区插件（目录总数 ${catalog.totalCount}）",
                status = "done",
            )
            repository.upsertMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sid,
                    role = MessageRole.ASSISTANT,
                    content = md,
                    totalDurationMs = dur,
                    toolCalls = listOf(tool),
                    createdAt = System.currentTimeMillis(),
                )
            )
            repository.touchSession(sid, System.currentTimeMillis())
        }
    }

    private fun buildEffectiveProvider(settings: AppSettings): ProviderConfig {
        val base = settings.provider
        val activeMemories = if (settings.enabledPlugins.contains(PluginIds.MEMORY_VAULT)) {
            settings.memories.take(8)
        } else {
            emptyList()
        }
        val activeSkills = settings.customPlugins.filter {
            settings.enabledPlugins.contains(it.id) && it.skillContent.isNotBlank()
        }.take(6)

        if (activeMemories.isEmpty() && activeSkills.isEmpty()) {
            return base
        }
        val mergedPrompt = buildString {
            append(base.systemPrompt)
            if (activeMemories.isNotEmpty()) {
                append("\n\n[本地长期记忆参考]\n")
                append(activeMemories.joinToString("\n") { "- ${it.title}: ${it.content}" })
            }
            if (activeSkills.isNotEmpty()) {
                append("\n\n[已挂载的扩展 Skill 能力]\n")
                for (sk in activeSkills) {
                    appendLine("## ${sk.name} (${sk.slashCommand.ifBlank { sk.id }})")
                    appendLine(sk.skillContent.take(1200))
                    appendLine()
                }
            }
        }
        return base.copy(systemPrompt = mergedPrompt)
    }

    private suspend fun ensureActiveSession(defaultTitle: String, now: Long): String {
        val current = activeSessionId.value
        if (current != null) return current
        val newId = UUID.randomUUID().toString()
        val settings = uiState.value.settings
        repository.upsertSession(
            ChatSession(
                id = newId,
                workspace = activeWorkspace.value,
                title = defaultTitle,
                model = settings.provider.model,
                createdAt = now,
                updatedAt = now,
            )
        )
        activeSessionId.value = newId
        return newId
    }

    private fun computeTelemetry(messages: List<ChatMessage>, settings: AppSettings): SessionTelemetry {
        val turns = messages.count { it.role == MessageRole.USER }
        val steps = messages.sumOf { 1 + it.toolCalls.size }
        val lastTps = messages.lastOrNull { it.role == MessageRole.ASSISTANT && it.tokensPerSec > 0f }?.tokensPerSec ?: 0f
        val totalChars = settings.provider.systemPrompt.length +
            messages.sumOf { it.content.length + it.reasoning.length }
        val estTokens = estimateTokenCount(totalChars)
        val pct = ((estTokens * 100L) / settings.contextWindowTokens.coerceAtLeast(1)).toInt().coerceIn(0, 100)
        return SessionTelemetry(
            turns = turns,
            steps = steps,
            tokensPerSec = lastTps,
            estimatedTokens = estTokens,
            contextUsagePercent = pct,
        )
    }

    private fun estimateTokenCount(chars: Int): Int {
        if (chars <= 0) return 0
        return (chars / 2.6f).toInt().coerceAtLeast(1)
    }

    private data class SystemBundle(
        val metrics: KernelMetrics,
        val priv: PrivilegeStatus,
        val snap: DeviceSnapshot?,
        val terminalLogs: List<Pair<String, CommandExecResult>>,
        val sshLogs: List<Pair<String, CommandExecResult>>,
    )

    private data class InteractiveBundle(
        val attachments: List<ChatAttachment>,
        val approval: PendingToolApproval?,
        val localServices: List<LocalPortService>,
        val catalog: MarketCatalogState,
    )

    companion object {
        private const val STREAM_COALESCE_NS = 32_000_000L
        private const val MAX_AGENT_TOOL_ROUNDS = 4

        fun factory(
            kernel: SilkMicroKernel,
            repository: ChatRepository,
            settingsStore: SettingsStore,
            transport: AgentTransport,
            privilegeBridge: PrivilegeBridge,
            toolBus: KernelToolBus,
            pluginEngine: SilkPluginEngine,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(kernel, repository, settingsStore, transport, privilegeBridge, toolBus, pluginEngine) as T
            }
        }
    }
}
