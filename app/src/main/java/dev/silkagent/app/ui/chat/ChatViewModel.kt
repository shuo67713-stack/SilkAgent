package dev.silkagent.app.ui.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.silkagent.app.core.database.ChatDraft
import dev.silkagent.app.core.database.ChatRepository
import dev.silkagent.app.core.database.draftKey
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
import dev.silkagent.app.core.model.MarketIndexSource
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
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class SettingsProblem(val guidance: String) : IllegalStateException(guidance)

internal data class MarketRoute(val region: String, val sources: List<MarketIndexSource>)
internal fun AppSettings.marketRoute() = MarketRoute(marketRegion, marketSources)

// Keep only the affected setting names, never a failed transform or an old credential.
// A successful theme edit must not acknowledge a failed channel switch or revocation.
private fun protectedChanges(before: AppSettings, after: AppSettings): Set<String> = buildSet {
    val previous = before.provider
    val next = after.provider
    if (before.activeChannelId != after.activeChannelId || previous.protocol != next.protocol ||
        previous.baseUrl != next.baseUrl || previous.customPath != next.customPath ||
        previous.customHeaders != next.customHeaders || previous.apiKey != next.apiKey || previous.model != next.model) {
        add("模型渠道")
    }
    if (previous.systemPrompt != next.systemPrompt) add("系统提示词")
    if (before.permissionMode != after.permissionMode) add("审批模式")
    if (before.privilegeMode != after.privilegeMode) add("权限通道")
    if (before.marketRegion != after.marketRegion) add("市场线路")
    if (before.marketSources != after.marketSources) add("市场来源")
    if (before.sshHosts != after.sshHosts) add("远程主机")
    for (id in before.enabledPlugins - after.enabledPlugins) add("插件/$id")
    if (before.customPlugins != after.customPlugins) {
        for (old in before.customPlugins) {
            if (old.id in before.enabledPlugins && old !in after.customPlugins) add("插件/${old.id}")
        }
    }
}

internal class SettingsAccess(
    private val read: suspend () -> AppSettings,
    private val write: suspend ((AppSettings) -> AppSettings) -> Unit,
    private val displayed: () -> AppSettings = { AppSettings() },
) {
    private val lock = Mutex()
    private val failed = mutableSetOf<String>()

    private fun checkSaved(market: Boolean, execution: Boolean, remote: Boolean = false) {
        val affected = failed.firstOrNull {
            when (it) {
                "市场来源", "市场线路" -> market
                "远程主机" -> remote
                else -> execution || (market && it.startsWith("插件/"))
            }
        } ?: return
        val label = if (affected.startsWith("插件/")) "插件停用或卸载" else affected
        throw SettingsProblem("${label}未保存，请在设置中重新操作并保存后再试")
    }

    suspend fun latestSettings(
        market: Boolean = false, execution: Boolean = true, remote: Boolean = false,
    ): AppSettings = lock.withLock {
        checkSaved(market, execution, remote)
        try {
            read()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            throw SettingsProblem("读取设置失败，请检查存储空间后重试")
        }
    }

    suspend fun saveSettings(
        channelSelection: Boolean = false,
        installing: Boolean = false,
        transform: (AppSettings) -> AppSettings,
    ) = lock.withLock {
        if (installing) checkSaved(market = true, execution = false)
        var changes = if (channelSelection) setOf("模型渠道") else emptySet()
        var entered = false
        try {
            write { previous ->
                entered = true
                transform(previous).also { next -> changes = changes + protectedChanges(previous, next) }
            }
            failed.removeAll(changes)
            Unit
        } catch (ce: CancellationException) {
            // Propagate cancellation, but do not silently fall back to a channel
            // or permission the user already tried to replace.
            if (!installing) failed.addAll(changes)
            throw ce
        } catch (problem: SettingsProblem) {
            // Optimistic validation rejected stale input before a write was attempted.
            throw problem
        } catch (_: Exception) {
            // DataStore may fail opening the file before invoking the transform.
            // Classify that intent against the display only; never send or persist this fallback.
            if (!entered && !installing) {
                val before = displayed()
                changes = changes + runCatching { protectedChanges(before, transform(before)) }.getOrDefault(emptySet())
            }
            if (!installing) failed.addAll(changes)
            if (changes.isNotEmpty() && !installing) checkSaved(market = true, execution = true)
            throw SettingsProblem("设置保存失败，已保留原设置，请检查存储空间后重试")
        }
    }
}

internal fun mergeInstalledPlugin(
    started: AppSettings, current: AppSettings, result: PluginInstallResult,
): AppSettings {
    val spec = result.spec ?: return current
    if (!result.success) return current
    val original = started.customPlugins.firstOrNull { it.id == spec.id }
    val theme = result.compiledTheme
    if (started.marketRoute() != current.marketRoute() ||
        original != current.customPlugins.firstOrNull { it.id == spec.id } ||
        (spec.id in started.enabledPlugins) != (spec.id in current.enabledPlugins) ||
        (theme != null && started.customThemes.firstOrNull { it.id == theme.id } !=
            current.customThemes.firstOrNull { it.id == theme.id })) {
        throw SettingsProblem("市场来源或插件已变更，请刷新目录后重新确认安装")
    }
    return current.copy(
        customPlugins = current.customPlugins.filterNot { it.id == spec.id } + spec,
        enabledPlugins = if (original == null) current.enabledPlugins + spec.id else current.enabledPlugins,
        customThemes = if (theme == null) current.customThemes else current.customThemes.filterNot { it.id == theme.id } + theme,
        activeThemeId = if (theme != null && started.activeThemeId == current.activeThemeId &&
            (original == null || spec.id in current.enabledPlugins)) theme.id else current.activeThemeId,
    )
}

internal suspend fun SettingsAccess.installPlugin(
    download: suspend (AppSettings) -> PluginInstallResult,
): PluginInstallResult = try {
    val started = latestSettings(market = true, execution = false)
    // No settings lock across network, extraction, or progress callbacks.
    val result = download(started)
    if (result.success && result.spec != null) {
        currentCoroutineContext().ensureActive()
        saveSettings(installing = true) { current -> mergeInstalledPlugin(started, current, result) }
    }
    result
} catch (ce: CancellationException) {
    throw ce
} catch (problem: SettingsProblem) {
    PluginInstallResult(false, message = problem.guidance)
} catch (_: Exception) {
    PluginInstallResult(false, message = "安装未完成，请检查网络和本地存储后重试")
}

internal fun mergeTimeline(
    stored: List<ChatMessage>, pending: Map<String, ChatMessage>, sessionId: String?,
    storedIds: Set<String> = stored.mapTo(HashSet()) { it.id },
): List<ChatMessage> {
    val extras = pending.values.filter { it.sessionId == sessionId && it.id !in storedIds }
    if (extras.isEmpty()) return stored
    // A streamed frame only replaces the short suffix. Avoid copying every
    // persisted message reference into another list on each 32 ms update.
    return object : AbstractList<ChatMessage>(), RandomAccess {
        override val size = stored.size + extras.size
        override fun get(index: Int) = if (index < stored.size) stored[index] else extras[index - stored.size]
    }
}

internal fun remainingDraft(draft: ChatDraft, sentText: String, sent: List<ChatAttachment>) = ChatDraft(
    text = if (draft.text.trim() == sentText.trim()) "" else draft.text,
    attachments = draft.attachments.filterNot { file -> sent.any { it.id == file.id } },
)

internal fun regenerationHistory(stored: List<ChatMessage>): List<ChatMessage> =
    stored.take(stored.indexOfLast { it.role == MessageRole.USER } + 1)

internal fun toolTaskId(user: ChatMessage, callId: String): String = UUID.nameUUIDFromBytes(
    "${user.sessionId}\u0000${user.id}\u0000$callId".toByteArray(),
).toString()

internal fun composeUserText(prompt: String, files: List<ChatAttachment>): String = buildString {
    append(prompt.ifBlank { "请分析我附加的图片或文件内容。" })
    for (file in files) if (file.kind == AttachmentKind.TEXT_FILE) {
        append("\n\n<附件 文件名=\"${file.name}\">\n")
        append(file.data)
        append("\n</附件>")
    }
    val images = files.filter { it.kind == AttachmentKind.IMAGE }
    if (images.isNotEmpty()) append("\n\n[已附带 ${images.size} 张图片: ${images.joinToString(", ") { it.name }}]")
}

private fun estimateTokenCount(chars: Int): Int = if (chars <= 0) 0 else (chars / 2.6f).toInt().coerceAtLeast(1)

/** One writer per round. Frame throttling must never throttle persistence. */
internal class ReplyBuffer(private val sessionId: String, private val clock: () -> Long = System::nanoTime) {
    val id = UUID.randomUUID().toString()
    private val createdAt = System.currentTimeMillis()
    private val start = clock()
    private var lastEmit = start
    private var reasoningStart: Long? = null
    private var reasoningMs = 0L
    private val content = StringBuilder()
    private val reasoning = StringBuilder()
    private val tools = linkedMapOf<String, ToolCallItem>()
    private val arguments = mutableMapOf<String, StringBuilder>()
    val hasOutput get() = content.isNotEmpty() || reasoning.isNotEmpty() || tools.isNotEmpty()

    fun accept(chunk: StreamChunk): Boolean {
        val now = clock()
        when (chunk) {
            is StreamChunk.TextDelta -> content.append(chunk.delta)
            is StreamChunk.ReasoningDelta -> {
                if (reasoningStart == null) reasoningStart = now
                reasoning.append(chunk.delta)
                reasoningMs = (now - (reasoningStart ?: now)) / 1_000_000L
            }
            is StreamChunk.ToolCallDelta -> {
                val name = chunk.name.ifBlank { tools[chunk.id]?.name ?: "工具调用" }
                tools[chunk.id] = ToolCallItem(chunk.id, name, status = "pending")
                arguments.getOrPut(chunk.id) { StringBuilder() }.append(chunk.argumentsDelta)
            }
            StreamChunk.Done -> Unit
        }
        if (now - lastEmit < 32_000_000L && chunk != StreamChunk.Done) return false
        lastEmit = now
        return true
    }

    fun calls(): List<ToolCallItem> = tools.values.map { call ->
        val args = arguments[call.id]
        if (args == null) call else call.copy(arguments = args.toString())
    }

    fun complete(call: ToolCallItem) {
        tools[call.id] = call
        arguments.remove(call.id)
    }

    fun failure(reason: String): ChatMessage {
        if (content.isEmpty()) content.append("请求失败：$reason") else content.append("\n\n[已中断：$reason]")
        return snapshot(streaming = false).copy(isError = true)
    }

    fun snapshot(streaming: Boolean): ChatMessage {
        val elapsed = ((clock() - start) / 1_000_000L).coerceAtLeast(1L)
        val tokens = estimateTokenCount(content.length + reasoning.length)
        return ChatMessage(
            id = id, sessionId = sessionId, role = MessageRole.ASSISTANT,
            content = content.toString(), reasoning = reasoning.toString(),
            reasoningDurationMs = reasoningMs, totalDurationMs = elapsed,
            tokensPerSec = if (elapsed >= 150) tokens * 1000f / elapsed else 0f,
            toolCalls = calls().map { if (!streaming && it.status == "pending") it.copy(status = "cancelled") else it },
            isStreaming = streaming, createdAt = createdAt,
        )
    }
}

/** Finalize exactly once; persistence errors are not new transport errors. */
internal suspend fun collectRound(
    buffer: ReplyBuffer,
    persist: suspend (ChatMessage?) -> Unit,
    collect: suspend () -> Unit,
): ChatMessage {
    val finished = try {
        collect()
        buffer.snapshot(streaming = false)
    } catch (ce: CancellationException) {
        withContext(NonCancellable) {
            persist(if (buffer.hasOutput) buffer.snapshot(streaming = false) else null)
        }
        throw ce
    } catch (e: Exception) {
        buffer.failure(e.message ?: "网络或工具异常")
    }
    withContext(NonCancellable) { persist(finished) }
    return finished
}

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
    val draftField: TextFieldState = TextFieldState(),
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
    // Slot identity survives the first insert (null -> real id). All writes and
    // callbacks keep their original slot even if the user navigates elsewhere.
    private class Slot(id: String?, val workspace: String) {
        val session = MutableStateFlow(id)
        val key get() = draftKey(session.value, workspace)
        val field = TextFieldState()
        val files = MutableStateFlow<List<ChatAttachment>>(emptyList())
        val approval = MutableStateFlow<PendingToolApproval?>(null)
        var decision: CompletableDeferred<Boolean>? = null
        val running = MutableStateFlow(false)
        val overlay = MutableStateFlow<Map<String, ChatMessage>>(emptyMap())
        var turn: Job? = null
        var watcher: Job? = null
        var saved: ChatDraft? = null
        var unsavedReply: ChatMessage? = null
        var deleted = false
        val draftLock = Mutex()
        fun draft() = ChatDraft(field.text.toString(), files.value)
    }

    private val active = MutableStateFlow(Slot(null, "默认工作区"))
    private val slots = mutableMapOf(active.value.key to active.value)
    private val settingsAccess = SettingsAccess(
        read = { withContext(Dispatchers.Default) { settingsStore.settingsFlow.first() } },
        write = settingsStore::updateSettings,
        displayed = ::displayedSettings,
    )
    private fun displayedSettings() = uiState.value.settings
    private val activeTab = MutableStateFlow(WorkspaceViewTab.CHAT)
    private val bannerMessage = MutableStateFlow<String?>(null)
    private val privilegeStatus = MutableStateFlow(PrivilegeStatus())
    private val deviceSnapshot = MutableStateFlow<DeviceSnapshot?>(null)
    private val terminalLogs = MutableStateFlow<List<Pair<String, CommandExecResult>>>(emptyList())
    private val sshLogs = MutableStateFlow<List<Pair<String, CommandExecResult>>>(emptyList())
    private val discoveredLocalServices = MutableStateFlow<List<LocalPortService>>(emptyList())
    private data class CatalogView(val route: MarketRoute?, val state: MarketCatalogState, val request: Any? = null)
    private val market = MutableStateFlow(CatalogView(null, MarketCatalogState()))

    private val sessionsFlow = searchQuery.flatMapLatest { q ->
        repository.observeSessions(q)
    }

    // Switch the entire timeline atomically. Independent flatMapLatest streams
    // would let combine pair B's header with A's last messages/tasks/approval.
    private val conversation = active.flatMapLatest { slot ->
        slot.session.flatMapLatest { sid ->
            val history = if (sid == null) flowOf(emptyList<ChatMessage>()) else
                repository.observeMessages(sid).onStart { emit(emptyList()) }
            val tasks = if (sid == null) flowOf(emptyList<SessionTaskItem>()) else
                repository.observeTasks(sid).onStart { emit(emptyList()) }
            val indexed = history.map { rows ->
                Triple(rows, rows.mapTo(HashSet()) { it.id }, Totals().including(rows))
            }
            val messages = combine(indexed, slot.overlay) { (stored, ids, totals), pending ->
                val merged = mergeTimeline(stored, pending, sid, ids)
                // Acknowledge by id only after this collector has seen the Room row.
                val acknowledged = pending.keys.filter { it in ids }
                if (acknowledged.isNotEmpty()) slot.overlay.update { it - acknowledged }
                Timeline(merged, totals.including(merged, from = stored.size))
            }
            val controls = combine(slot.files, slot.approval, slot.running) { files, approval, running ->
                Controls(files, approval, running)
            }
            combine(messages, tasks, controls) { list, board, controlsState ->
                Conversation(sid, slot.workspace, slot.field, list, board, controlsState)
            }.catch {
                bannerMessage.value = "读取会话失败，未清除本地数据，请稍后重试"
                emit(Conversation(sid, slot.workspace, slot.field, Timeline(emptyList(), Totals()), emptyList(), Controls()))
            }
        }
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

    val uiState: StateFlow<ChatUiState> = combine(
        sessionsFlow.catch {
            bannerMessage.value = "读取会话列表失败，请稍后重试"
            emit(emptyList())
        },
        conversation,
        activeTab,
        settingsStore.settingsFlow,
        searchQuery,
        bannerMessage,
        systemStateFlow,
        discoveredLocalServices,
        market,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sessions = values[0] as List<ChatSession>
        val chat = values[1] as Conversation
        val requestedTab = values[2] as WorkspaceViewTab
        val settings = values[3] as AppSettings
        val query = values[4] as String
        val banner = values[5] as String?
        val sys = values[6] as SystemBundle
        @Suppress("UNCHECKED_CAST")
        val locals = values[7] as List<LocalPortService>
        val (catalogRoute, published) = values[8] as CatalogView
        val catalog = if (catalogRoute == settings.marketRoute()) published else MarketCatalogState()

        kernel.updateActivePluginCount(settings.enabledPlugins.size)
        val visibleTabs = SilkPluginCatalog.visibleTabs(settings.enabledPlugins)
        val effectiveTab = if (requestedTab in visibleTabs) requestedTab else WorkspaceViewTab.CHAT

        val telemetry = computeTelemetry(chat.timeline.totals, settings)

        ChatUiState(
            sessions = sessions,
            activeSessionId = chat.id,
            activeWorkspace = chat.workspace,
            activeTab = effectiveTab,
            visibleTabs = visibleTabs,
            messages = chat.timeline.messages,
            tasks = chat.tasks,
            telemetry = telemetry,
            isStreaming = chat.controls.running,
            searchQuery = query,
            settings = settings,
            kernelMetrics = sys.metrics,
            privilegeStatus = sys.priv,
            deviceSnapshot = sys.snap,
            terminalLogs = sys.terminalLogs,
            sshLogs = sys.sshLogs,
            draftField = chat.field,
            pendingAttachments = chat.controls.files,
            pendingApproval = chat.controls.approval,
            discoveredLocalServices = locals,
            marketCatalog = catalog,
            bannerMessage = banner,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(draftField = active.value.field),
    )

    init {
        watchDraft(active.value)
        refreshPrivilegeStatus()
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectTab(tab: WorkspaceViewTab) {
        activeTab.value = tab
    }

    private fun launchChecked(failure: String, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (problem: SettingsProblem) {
            bannerMessage.value = problem.guidance
        } catch (_: Exception) {
            bannerMessage.value = failure
        }
    }

    // Called under draftLock. An initial empty field is not a write: never wipe a
    // stored draft before its first read completes, even on rapid A/B/A switches.
    private suspend fun Slot.restore() {
        if (saved != null) return
        val stored = repository.loadDraft(key)
        // Never turn a newly typed message into an old slash command when
        // restoring a slow draft. The current editor wins if it was already used.
        if (stored.text.isNotEmpty() && field.text.isEmpty()) field.setTextAndPlaceCursorAtEnd(stored.text)
        files.value = stored.attachments
        saved = stored
    }

    private suspend fun Slot.flush() = draftLock.withLock {
        if (deleted) return@withLock
        restore()
        val current = draft()
        if (saved != current) {
            repository.saveDraft(key, current, saved?.attachments != current.attachments)
            saved = current
        }
    }

    private fun watchDraft(slot: Slot) {
        slot.watcher = launchChecked("草稿读取或保存失败，请保留输入并重试") {
            try {
                slot.flush()
                snapshotFlow { slot.field.text.toString() }.collectLatest {
                    delay(250)
                    try {
                        slot.flush()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        bannerMessage.value = "草稿保存失败，请检查存储空间"
                    }
                }
            } finally {
                // Flush a pending debounce on normal ViewModel disposal. A hard
                // process kill can only restore the most recent committed draft.
                if (slot === active.value && slot.saved != null) withContext(NonCancellable) { slot.flush() }
            }
        }
    }

    private fun releaseIfIdle(slot: Slot) {
        if (active.value !== slot && slot.turn == null && slot.unsavedReply == null &&
            slot.saved == slot.draft() && !slot.draftLock.isLocked) {
            slots.remove(slot.key, slot)
        }
    }

    private fun switchTo(sid: String?, workspace: String) {
        activeTab.value = WorkspaceViewTab.CHAT
        val previous = active.value
        val next = slots.getOrPut(draftKey(sid, workspace)) { Slot(sid, workspace) }
        if (previous === next || next.deleted) return
        active.value = next
        previous.watcher?.cancel()
        bannerMessage.value = null
        watchDraft(next)
        launchChecked("上个会话的草稿尚未保存") {
            previous.flush()
            releaseIfIdle(previous)
        }
    }

    fun selectSession(sessionId: String) {
        val target = uiState.value.sessions.firstOrNull { it.id == sessionId }
        switchTo(sessionId, target?.workspace ?: active.value.workspace)
    }

    fun createNewSession(workspace: String = active.value.workspace) {
        if (active.value.session.value == null) stopGeneration()
        switchTo(null, workspace)
    }

    fun renameActiveSession(newTitle: String) {
        val sid = active.value.session.value ?: return
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        launchChecked("重命名失败") {
            repository.updateSessionTitle(sid, clean, System.currentTimeMillis())
        }
    }

    fun togglePin(session: ChatSession) {
        launchChecked("更新置顶失败") {
            repository.togglePin(session.id, !session.pinned)
        }
    }

    fun deleteSession(sessionId: String) {
        val key = draftKey(sessionId, "")
        val slot = slots.getOrPut(key) { Slot(sessionId, active.value.workspace) }
        if (slot.deleted) return
        slot.deleted = true
        slot.turn?.cancel()
        if (active.value === slot) switchTo(null, slot.workspace)
        launchChecked("会话删除失败，请稍后重试") {
            try {
                slot.turn?.join()
                slot.draftLock.withLock { repository.deleteSession(sessionId) }
                slots.remove(key, slot)
            } catch (e: Exception) {
                slot.deleted = false
                throw e
            }
        }
    }

    fun addAttachment(attachment: ChatAttachment) = addAttachment(attachment, active.value.session.value)

    fun addAttachment(attachment: ChatAttachment, sessionId: String?) {
        val slot = active.value
        if (sessionId != slot.session.value || slot.deleted) {
            bannerMessage.value = "会话已切换，附件未加入；请在原会话重新选择"
            return
        }
        launchChecked("无法保存附件，请检查存储空间") {
            slot.draftLock.withLock {
                if (slot.deleted) return@launchChecked
                slot.restore()
                if (slot.files.value.size >= 6) {
                    bannerMessage.value = "每条消息最多附加 6 个文件"
                    return@launchChecked
                }
                slot.files.value += attachment
            }
            slot.flush()
        }
    }

    fun removeAttachment(id: String) {
        val slot = active.value
        slot.files.value = slot.files.value.filterNot { it.id == id }
        launchChecked("附件列表保存失败") { slot.flush() }
    }

    fun resolveToolApproval(approved: Boolean) {
        val slot = active.value
        if (slot.approval.value !== uiState.value.pendingApproval) return
        slot.decision?.complete(approved)
    }

    fun addTask(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val slot = active.value
        launchChecked("添加任务失败，请检查存储空间") { addLocalTask(slot, clean) }
    }

    private suspend fun addLocalTask(slot: Slot, title: String) {
        val sid = slot.draftLock.withLock {
            check(!slot.deleted)
            slot.restore()
            slot.session.value ?: run {
                val session = newSession(slot, title.take(28), latestSettings())
                val draft = slot.draft()
                repository.createWithDraft(session, slot.key, draft)
                slot.bind(session.id)
                slot.saved = draft
                session.id
            }
        }
        repository.upsertTask(SessionTaskItem(UUID.randomUUID().toString(), sid, title, createdAt = System.currentTimeMillis()))
    }

    fun toggleTask(task: SessionTaskItem) {
        launchChecked("更新任务失败") {
            repository.toggleTask(task.id, !task.done)
        }
    }

    fun deleteTask(taskId: String) {
        launchChecked("删除任务失败") {
            repository.deleteTask(taskId)
        }
    }

    fun dismissBanner() {
        bannerMessage.value = null
    }

    private suspend fun latestSettings() = settingsAccess.latestSettings()

    fun updateSettings(transform: (AppSettings) -> AppSettings) = enqueueSettings(false, transform)

    private fun enqueueSettings(channelSelection: Boolean, transform: (AppSettings) -> AppSettings) {
        launchChecked("设置保存失败，请重新保存") {
            settingsAccess.saveSettings(channelSelection = channelSelection, transform = transform)
            refreshPrivilegeStatus()
        }
    }

    fun cyclePermissionMode() {
        val modes = AgentPermissionMode.entries
        updateSettings { it.copy(permissionMode = modes[(modes.indexOf(it.permissionMode) + 1) % modes.size]) }
    }

    fun selectQuickModel(modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        enqueueSettings(channelSelection = true) { prev ->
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
        enqueueSettings(channelSelection = true) { prev ->
            val target = if (channelId.isBlank()) config else {
                val channel = checkNotNull(prev.savedChannels.firstOrNull { it.id == channelId })
                ModelCatalogHelper.effectiveChannelConfig(prev, channel)
            }
            val nextModels = ModelCatalogHelper.cleanModelList(target.models + clean)
            val nextProvider = target.copy(model = clean, models = nextModels)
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
        launchChecked("无法执行终端命令，请检查插件设置") {
            val settings = latestSettings()
            check(PluginIds.PRIVILEGE_SHELL in settings.enabledPlugins)
            val res = privilegeBridge.executeCommand(clean, settings.privilegeMode)
            terminalLogs.value = (terminalLogs.value + (clean to res)).takeLast(30)
        }
    }

    fun runSshCommand(host: SshHostConfig, command: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        launchChecked("无法执行远程命令，请检查插件设置") {
            val settings = settingsAccess.latestSettings(remote = true)
            check(PluginIds.SSH_WORKSPACE in settings.enabledPlugins)
            val res = privilegeBridge.executeSshCommand(host, clean, settings.privilegeMode)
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
        val route = try {
            settingsAccess.latestSettings(market = true, execution = false).marketRoute()
        } catch (problem: SettingsProblem) {
            bannerMessage.value = problem.guidance
            return MarketCatalogState(errorMessage = problem.guidance)
        }
        val prior = market.value.takeIf { it.route == route }?.state?.copy(isLoading = false) ?: MarketCatalogState()
        val loading = CatalogView(route, prior.copy(isLoading = true, errorMessage = null), Any())
        market.value = loading
        var published = prior
        try {
            val result = pluginEngine.loadCatalog(route.region, route.sources, forceRefresh)
            if (route != settingsAccess.latestSettings(market = true, execution = false).marketRoute()) {
                return MarketCatalogState(errorMessage = "市场来源已变更，请刷新目录")
            }
            published = result
        } catch (ce: CancellationException) {
            throw ce
        } catch (problem: SettingsProblem) {
            published = prior.copy(errorMessage = problem.guidance)
        } catch (_: Exception) {
            published = prior.copy(errorMessage = "目录加载失败，请检查网络并刷新")
        } finally {
            market.compareAndSet(loading, CatalogView(route, published))
        }
        return published
    }

    private fun requireCurrentEntry(entry: CommunityPluginEntry, settings: AppSettings) {
        val (route, catalog) = market.value
        if (settings.marketRoute() != route || catalog.isLoading || entry !in catalog.plugins) {
            throw SettingsProblem("目录已更新，请刷新并重新选择插件")
        }
    }

    suspend fun installCommunityPlugin(
        entry: CommunityPluginEntry,
        onProgress: (String) -> Unit = {},
    ): PluginInstallResult = settingsAccess.installPlugin { settings ->
        requireCurrentEntry(entry, settings)
        pluginEngine.installCommunityPlugin(entry, settings.marketRegion, onProgress).also { result ->
            if (result.success) requireCurrentEntry(entry, settings)
        }
    }

    suspend fun installPluginFromDirectInput(
        rawInput: String,
        onProgress: (String) -> Unit = {},
    ): PluginInstallResult = settingsAccess.installPlugin { settings ->
        pluginEngine.installFromDirectInput(rawInput, settings.marketRegion, onProgress)
    }

    fun uninstallCustomPlugin(pluginId: String) {
        launchChecked("插件卸载未完成，请检查本地存储") {
            var removed: dev.silkagent.app.core.model.CustomPluginSpec? = null
            settingsAccess.saveSettings { prev ->
                removed = prev.customPlugins.firstOrNull { it.id == pluginId }
                val removedThemeId = removed?.themeId.orEmpty()
                prev.copy(
                    customPlugins = prev.customPlugins.filterNot { it.id == pluginId },
                    enabledPlugins = prev.enabledPlugins - pluginId,
                    pluginNotes = prev.pluginNotes - pluginId,
                    pluginGroups = prev.pluginGroups - pluginId,
                    customThemes = if (removedThemeId.isNotBlank()) prev.customThemes.filterNot { it.id == removedThemeId } else prev.customThemes,
                    activeThemeId = if (removedThemeId.isNotBlank() && prev.activeThemeId == removedThemeId) "auto" else prev.activeThemeId,
                )
            }
            removed?.let { withContext(Dispatchers.IO) { pluginEngine.removePluginFiles(it) } }
        }
    }

    suspend fun bridgeInstallToLocalDsh(entry: CommunityPluginEntry): String = try {
        val settings = settingsAccess.latestSettings(market = true)
        requireCurrentEntry(entry, settings)
        pluginEngine.bridgeInstallToLocalDsh(entry, settings)
    } catch (problem: SettingsProblem) {
        problem.guidance
    }

    private suspend fun marketAI(
        request: suspend (AppSettings) -> Result<List<AiPluginRecommendation>>,
    ): Result<List<AiPluginRecommendation>> = try {
        val catalog = loadMarketCatalog()
        val settings = settingsAccess.latestSettings(market = true)
        if (catalog.plugins.isEmpty() || market.value.route != settings.marketRoute() ||
            pluginEngine.catalogState.value != catalog) {
            Result.failure(SettingsProblem(catalog.errorMessage ?: "请刷新插件目录后重试"))
        } else request(settings)
    } catch (problem: SettingsProblem) {
        Result.failure(problem)
    }

    suspend fun aiSearchMarket(query: String) = marketAI { settings ->
        pluginEngine.aiSearchPlugins(query, settings.provider, transport)
    }

    suspend fun aiRecommendMarket(excludeIds: Set<String> = emptySet()) = marketAI { settings ->
        pluginEngine.aiRecommendPlugins(settings, transport, excludeIds)
    }

    fun exportMarketBackup(): String = pluginEngine.exportBackupJson(uiState.value.settings)

    suspend fun importMarketBackup(rawJson: String): Result<String> {
        val parsed = pluginEngine.parseBackupJson(rawJson)
        val payload = parsed.getOrElse { return Result.failure(it) }
        try {
            settingsAccess.saveSettings { prev ->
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
        } catch (problem: SettingsProblem) {
            return Result.failure(problem)
        }
        return Result.success("已合并恢复 ${payload.enabledPlugins.size} 个启用项、${payload.customPlugins.size} 个扩展与 ${payload.favoritePluginIds.size} 个收藏")
    }

    suspend fun runMarketDiagnostics(): MarketDiagnosticsReport {
        return try {
            pluginEngine.runDiagnostics(settingsAccess.latestSettings(market = true))
        } catch (problem: SettingsProblem) {
            MarketDiagnosticsReport(problem.guidance, 0, "未运行", 0, 0, 0, 0L, null, null, emptyList(), problem.guidance)
        }
    }

    fun stopGeneration() {
        // Keep ownership until the producer has saved its real buffers, including
        // deltas received since the last frame. No second writer or detached job.
        active.value.turn?.cancel()
    }

    fun regenerateLastReply() = startTurn(null)

    fun sendMessage(rawPrompt: String) {
        if (rawPrompt.trim() == "/new") {
            val slot = active.value
            if (slot.field.text.toString().trim() == "/new") slot.field.clearText()
            createNewSession()
        } else startTurn(rawPrompt)
    }

    private fun startTurn(rawPrompt: String?) {
        val slot = active.value
        if (slot.turn != null || slot.deleted || uiState.value.draftField !== slot.field) return
        val files = if (rawPrompt == null) emptyList() else slot.files.value
        if (rawPrompt != null && uiState.value.pendingAttachments != files) {
            bannerMessage.value = "附件刚刚发生变化，请确认后再发送"
            return
        }
        if (rawPrompt != null && rawPrompt.isBlank() && files.isEmpty()) return
        bannerMessage.value = null
        activeTab.value = WorkspaceViewTab.CHAT
        slot.running.value = true
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                slot.unsavedReply?.let { finishReply(slot, it) }
                val settings = latestSettings()
                val prompt = rawPrompt?.trim()
                if (prompt != null && (prompt.startsWith("/task ") || prompt.startsWith("/mem "))) {
                    val task = prompt.startsWith("/task ")
                    val plugin = if (task) PluginIds.KANBAN else PluginIds.MEMORY_VAULT
                    if (plugin !in settings.enabledPlugins) {
                        bannerMessage.value = "对应插件未启用，请先在设置中启用"
                        return@launch
                    }
                    val body = prompt.substringAfter(' ').trim()
                    if (task) addLocalTask(slot, body) else storeMemory(body.take(18), body)
                    if (slot.field.text.toString().trim() == prompt) slot.field.clearText()
                    slot.flush()
                    return@launch
                }
                val inline = prompt != null && isInlineCommand(prompt)
                if (!inline && !validateProvider(settings.provider)) return@launch
                val turn = if (prompt == null) {
                    val sid = slot.session.value ?: return@launch
                    val history = regenerationHistory(repository.getMessages(sid))
                    val user = history.lastOrNull() ?: return@launch
                    if (isInlineCommand(user.content)) {
                        bannerMessage.value = "为避免重复执行工具，请手动重新发送命令"
                        return@launch
                    }
                    Turn(history, repository.loadAttachments(user.id))
                } else {
                    prepareTurn(slot, settings, checkNotNull(rawPrompt), if (inline) emptyList() else files, inline)
                }
                currentCoroutineContext().ensureActive()
                if (inline) runInline(slot, turn.history.last(), settings)
                else streamReply(slot, turn, settings)
            } catch (ce: CancellationException) {
                throw ce
            } catch (problem: SettingsProblem) {
                bannerMessage.value = problem.guidance
            } catch (_: Exception) {
                bannerMessage.value = "操作未完成，请检查本地存储和设置；不会自动重发"
            } finally {
                slot.approval.value = null
                slot.decision = null
                slot.running.value = false
                slot.turn = null
                releaseIfIdle(slot)
            }
        }
        slot.turn = job
        job.start()
    }

    private fun validateProvider(provider: ProviderConfig): Boolean {
        bannerMessage.value = when {
            provider.baseUrl.isBlank() -> "请先点击这里或右下角模型按钮，添加服务商并填写接口地址"
            provider.apiKey.isBlank() && !ModelCatalogHelper.isLocalUrl(provider.baseUrl) -> "请先点击这里或右下角模型按钮，填写服务商 API Key"
            provider.model.isBlank() -> "请先获取模型列表或手动添加一个模型后再开始对话"
            else -> return true
        }
        return false
    }

    private data class Turn(val history: List<ChatMessage>, val files: List<ChatAttachment>)

    private fun Slot.bind(id: String) {
        slots.remove(key, this)
        session.value = id
        slots[key] = this
    }

    private fun newSession(slot: Slot, title: String, settings: AppSettings): ChatSession {
        val now = System.currentTimeMillis()
        return ChatSession(UUID.randomUUID().toString(), slot.workspace, title, settings.provider.model, now, now)
    }

    private suspend fun prepareTurn(
        slot: Slot, settings: AppSettings, rawPrompt: String, files: List<ChatAttachment>, inline: Boolean,
    ): Turn {
        val prompt = rawPrompt.trim()
        val text = withContext(Dispatchers.Default) { composeUserText(prompt, files) }
        return slot.draftLock.withLock {
            slot.restore()
            check(!slot.deleted)
            val title = prompt.ifBlank { files.firstOrNull()?.name.orEmpty() }
                .lineSequence().firstOrNull().orEmpty().take(36).ifBlank { "新会话" }
            val new = if (slot.session.value == null) newSession(slot, title, settings) else null
            val sid = new?.id ?: checkNotNull(slot.session.value)
            val existing = if (new == null && !inline) repository.getMessages(sid) else emptyList()
            val user = ChatMessage(UUID.randomUUID().toString(), sid, MessageRole.USER, text, createdAt = System.currentTimeMillis())
            val remaining = remainingDraft(slot.draft(), rawPrompt, files)
            currentCoroutineContext().ensureActive()
            // Keep commit and local acknowledgement together even if Stop races
            // the transaction. No network or tool invocation is non-cancellable.
            withContext(NonCancellable) {
                repository.appendUser(user, new, files, slot.key, remaining)
                if (new != null) slot.bind(sid)
                val after = remainingDraft(slot.draft(), rawPrompt, files)
                if (after.text.isEmpty()) slot.field.clearText()
                slot.files.value = after.attachments
                slot.saved = remaining
                slot.publish(user)
            }
            Turn(existing + user, files)
        }
    }

    private fun Slot.publish(message: ChatMessage) {
        overlay.update { it + (message.id to message) }
    }

    private suspend fun finishReply(slot: Slot, reply: ChatMessage) = withContext(NonCancellable) {
        slot.publish(reply)
        slot.unsavedReply = reply
        repository.appendReply(reply)
        slot.unsavedReply = null
    }

    private suspend fun streamReply(slot: Slot, turn: Turn, settings: AppSettings) {
        val working = turn.history.toMutableList()
        val user = working.last()
        val images = turn.files.filter { it.kind == AttachmentKind.IMAGE }
        for (round in 0 until MAX_AGENT_TOOL_ROUNDS) {
            currentCoroutineContext().ensureActive()
            val buffer = ReplyBuffer(user.sessionId)
            slot.publish(buffer.snapshot(streaming = true))
            val summary = StringBuilder()
            var followUp = false
            val finished = collectRound(buffer, persist = { reply ->
                if (reply == null) slot.overlay.update { it - buffer.id }
                else finishReply(slot, reply)
            }) {
                val current = latestSettings().copy(provider = settings.provider)
                withContext(Dispatchers.Default) {
                    transport.streamChat(
                        config = buildEffectiveProvider(current),
                        history = working,
                        latestAttachments = if (round == 0) images else emptyList(),
                        toolsJson = toolBus.toOpenAiToolsJson(current),
                    ).collect { chunk ->
                        currentCoroutineContext().ensureActive()
                        if (buffer.accept(chunk)) slot.publish(buffer.snapshot(streaming = true))
                    }
                }
                if (round < MAX_AGENT_TOOL_ROUNDS - 1) {
                    for (call in buffer.calls()) {
                        val executed = executeCall(slot, user, call, current)
                        buffer.complete(executed)
                        slot.publish(buffer.snapshot(streaming = true))
                        summary.appendLine("[工具 ${call.name} 返回结果]\n${executed.output}\n")
                        followUp = true
                    }
                }
            }
            if (!followUp || finished.isError) return
            working += finished
            working += ChatMessage(
                id = "tool_res_" + finished.id,
                sessionId = user.sessionId,
                role = MessageRole.USER,
                content = "以下是刚刚执行的工具返回结果，请结合结果继续用中文完成回答：\n\n" + summary,
                createdAt = System.currentTimeMillis(),
            )
        }
    }

    private suspend fun storeMemory(title: String, body: String) {
        val note = MemoryNote(id = "mem_" + UUID.randomUUID(), title = title, content = body, createdAt = System.currentTimeMillis())
        settingsAccess.saveSettings { prev ->
            if (PluginIds.MEMORY_VAULT !in prev.enabledPlugins) throw SettingsProblem("记忆插件已停用，未写入")
            prev.copy(memories = listOf(note) + prev.memories)
        }
    }

    private suspend fun executeCall(
        slot: Slot, user: ChatMessage, call: ToolCallItem, advertised: AppSettings,
    ): ToolCallItem {
        fun denied(reason: String) = call.copy(output = reason, status = "denied")
        fun available(settings: AppSettings) = toolBus.activeTools(settings).any { it.name == call.name }
        val before = latestSettings()
        if (!available(advertised) || !available(before) || advertised.customPlugins != before.customPlugins) {
            return denied("工具未启用或配置已变更")
        }
        val needsApproval = toolBus.requiresUserApproval(call.name, before.permissionMode)
        val explicitlyApproved = if (needsApproval) {
            val deferred = CompletableDeferred<Boolean>()
            slot.decision = deferred
            slot.approval.value = PendingToolApproval(
                call.id, call.name, call.arguments,
                if (call.name == "shell_exec") "特权终端命令需您确认后执行" else "当前模式下工具调用需确认",
            )
            try {
                deferred.await()
            } finally {
                slot.decision = null
                slot.approval.value = null
            }
        } else false
        if (needsApproval && !explicitlyApproved) return denied("用户拒绝执行工具 ${call.name}")
        val latest = latestSettings()
        if (!available(latest) || before.customPlugins != latest.customPlugins ||
            before.privilegeMode != latest.privilegeMode || before.permissionMode != latest.permissionMode) {
            return denied("工具或权限已变更，未执行")
        }
        currentCoroutineContext().ensureActive()
        val output = toolBus.executeTool(
            name = call.name,
            argumentsJson = call.arguments,
            settings = latest,
            approvalGranted = explicitlyApproved,
            onAddTask = { title ->
                repository.insertTaskOnce(SessionTaskItem(
                    id = toolTaskId(user, call.id), sessionId = user.sessionId,
                    title = title, createdAt = System.currentTimeMillis(),
                ))
            },
            onAddMemory = { title, body -> storeMemory(title, body) },
        )
        return call.copy(output = output, status = "done")
    }

    private fun isInlineCommand(prompt: String) = prompt.startsWith("/shell ") || prompt.startsWith("/fetch ") ||
        prompt.startsWith("/find-plugin ") || prompt == "/find-plugin"

    private suspend fun runInline(slot: Slot, user: ChatMessage, settings: AppSettings) {
        val prompt = user.content
        val argument = prompt.substringAfter(' ', "").trim()
        if (prompt.startsWith("/find-plugin")) {
            executeFindPluginInChat(slot, user.sessionId, argument.ifBlank { "效率 工具 记忆 主题" }, settings)
            return
        }
        val shell = prompt.startsWith("/shell ")
        val args = buildJsonObject { put(if (shell) "command" else "url", argument) }
        val call = ToolCallItem(user.id, if (shell) "shell_exec" else "web_fetch", args.toString(), status = "pending")
        val start = System.currentTimeMillis()
        val completed = executeCall(slot, user, call, settings)
        val output = completed.output
        val content = when {
            completed.status == "denied" -> output
            shell -> "~~~sh\n" + output + "\n~~~"
            else -> "已提取网页正文（前 2500 字）：\n\n" + output.take(2500)
        }
        finishReply(slot, ChatMessage(
            id = UUID.randomUUID().toString(), sessionId = user.sessionId, role = MessageRole.ASSISTANT,
            content = content, totalDurationMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
            toolCalls = listOf(completed), createdAt = System.currentTimeMillis(),
        ))
    }

    private suspend fun executeFindPluginInChat(slot: Slot, sid: String, query: String, settings: AppSettings) {
        val start = System.currentTimeMillis()
        val catalog = loadMarketCatalog(forceRefresh = false)
        val current = settingsAccess.latestSettings(market = true)
        if (current.marketRoute() != settings.marketRoute() || current.provider != settings.provider ||
            current.activeChannelId != settings.activeChannelId || market.value.route != current.marketRoute()) {
            throw SettingsProblem("市场来源或模型渠道已变更，请重新发起搜索")
        }
        val useAi = ModelCatalogHelper.isConfigured(current.provider)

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
            id = "find_plugin_$start",
            name = "插件市场检索 (/find-plugin)",
            arguments = query,
            output = "命中 ${recs.size} 个社区插件（目录总数 ${catalog.totalCount}）",
            status = "done",
        )
        finishReply(slot,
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

    private data class Timeline(val messages: List<ChatMessage>, val totals: Totals)

    private data class Totals(val turns: Int = 0, val steps: Int = 0, val chars: Int = 0, val tps: Float = 0f) {
        fun including(rows: List<ChatMessage>, from: Int = 0): Totals {
            if (from >= rows.size) return this
            var turnCount = turns
            var stepCount = steps
            var charCount = chars
            var lastTps = tps
            for (index in from until rows.size) {
                val row = rows[index]
                if (row.role == MessageRole.USER) turnCount++
                stepCount += 1 + row.toolCalls.size
                charCount += row.content.length + row.reasoning.length
                if (row.role == MessageRole.ASSISTANT && row.tokensPerSec > 0f) lastTps = row.tokensPerSec
            }
            return Totals(turnCount, stepCount, charCount, lastTps)
        }
    }

    private fun computeTelemetry(totals: Totals, settings: AppSettings): SessionTelemetry {
        val estTokens = estimateTokenCount(settings.provider.systemPrompt.length + totals.chars)
        val pct = ((estTokens * 100L) / settings.contextWindowTokens.coerceAtLeast(1)).toInt().coerceIn(0, 100)
        return SessionTelemetry(
            turns = totals.turns,
            steps = totals.steps,
            tokensPerSec = totals.tps,
            estimatedTokens = estTokens,
            contextUsagePercent = pct,
        )
    }

    private data class SystemBundle(
        val metrics: KernelMetrics,
        val priv: PrivilegeStatus,
        val snap: DeviceSnapshot?,
        val terminalLogs: List<Pair<String, CommandExecResult>>,
        val sshLogs: List<Pair<String, CommandExecResult>>,
    )

    private data class Controls(
        val files: List<ChatAttachment> = emptyList(),
        val approval: PendingToolApproval? = null,
        val running: Boolean = false,
    )

    private data class Conversation(
        val id: String?,
        val workspace: String,
        val field: TextFieldState,
        val timeline: Timeline,
        val tasks: List<SessionTaskItem>,
        val controls: Controls,
    )

    companion object {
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
