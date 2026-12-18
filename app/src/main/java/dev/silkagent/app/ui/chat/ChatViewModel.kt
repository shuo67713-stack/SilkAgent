package dev.silkagent.app.ui.chat

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.silkagent.app.core.database.ChatRepository
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SessionTelemetry
import dev.silkagent.app.core.model.StreamChunk
import dev.silkagent.app.core.model.ToolCallItem
import dev.silkagent.app.core.model.WorkspaceViewTab
import dev.silkagent.app.core.settings.SettingsStore
import dev.silkagent.app.core.transport.AgentTransport
import kotlinx.coroutines.CancellationException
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
    val messages: List<ChatMessage> = emptyList(),
    val tasks: List<SessionTaskItem> = emptyList(),
    val telemetry: SessionTelemetry = SessionTelemetry(),
    val isStreaming: Boolean = false,
    val searchQuery: String = "",
    val settings: AppSettings = AppSettings(),
    val bannerMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val repository: ChatRepository,
    private val settingsStore: SettingsStore,
    private val transport: AgentTransport,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeSessionId = MutableStateFlow<String?>(null)
    private val activeWorkspace = MutableStateFlow("默认工作区")
    private val activeTab = MutableStateFlow(WorkspaceViewTab.CHAT)
    private val liveStreamingMessage = MutableStateFlow<ChatMessage?>(null)
    private val bannerMessage = MutableStateFlow<String?>(null)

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
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sessions = values[0] as List<ChatSession>
        val activeId = values[1] as String?
        val workspace = values[2] as String
        val tab = values[3] as WorkspaceViewTab
        @Suppress("UNCHECKED_CAST")
        val persisted = values[4] as List<ChatMessage>
        @Suppress("UNCHECKED_CAST")
        val tasks = values[5] as List<SessionTaskItem>
        val live = values[6] as ChatMessage?
        val settings = values[7] as AppSettings
        val query = values[8] as String
        val banner = values[9] as String?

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
            activeTab = tab,
            messages = mergedMessages,
            tasks = tasks,
            telemetry = telemetry,
            isStreaming = live != null && live.isStreaming,
            searchQuery = query,
            settings = settings,
            bannerMessage = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(),
    )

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

    fun addTask(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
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
        }
    }

    fun cyclePermissionMode() {
        val modes = AgentPermissionMode.entries
        val current = uiState.value.settings.permissionMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        updateSettings { it.copy(permissionMode = next) }
    }

    fun selectQuickModel(modelId: String) {
        updateSettings { it.copy(provider = it.provider.copy(model = modelId)) }
    }

    fun stopGeneration() {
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

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        // Built-in quick slash commands
        if (prompt.startsWith("/task ")) {
            addTask(prompt.removePrefix("/task ").trim())
            return
        }
        if (prompt == "/new") {
            createNewSession()
            return
        }

        val settings = uiState.value.settings
        val provider = settings.provider
        val isLocal = provider.baseUrl.contains("127.0.0.1") || provider.baseUrl.contains("localhost")
        if (provider.apiKey.isBlank() && !isLocal) {
            bannerMessage.value = "请先点击这里或右下角模型名称，配置你的 API Key"
            return
        }

        bannerMessage.value = null
        activeTab.value = WorkspaceViewTab.CHAT
        stopGeneration()

        streamJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val title = prompt.lineSequence().firstOrNull().orEmpty().take(36).ifBlank { "新会话" }
            val sessionId = ensureActiveSession(defaultTitle = title, now = now)

            val existing = repository.getMessages(sessionId)
            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = MessageRole.USER,
                content = prompt,
                createdAt = now,
            )
            repository.upsertMessage(userMsg)
            if (existing.isEmpty()) {
                repository.updateSessionTitle(sessionId, title, now)
            } else {
                repository.touchSession(sessionId, now)
            }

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
                val history = existing + userMsg
                transport.streamChat(provider, history).collect { chunk ->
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
                                name = chunk.name.ifBlank { prev?.name ?: "tool" },
                                arguments = (prev?.arguments ?: "") + chunk.argumentsDelta,
                                status = "done",
                            )
                        }
                        StreamChunk.Done -> Unit
                    }

                    if (nowNs - lastEmitNs >= STREAM_COALESCE_NS || chunk is StreamChunk.Done) {
                        lastEmitNs = nowNs
                        liveStreamingMessage.value = buildSnapshot(streaming = chunk !is StreamChunk.Done)
                    }
                }

                val finished = buildSnapshot(streaming = false)
                liveStreamingMessage.value = null
                repository.upsertMessage(finished)
                repository.touchSession(sessionId, System.currentTimeMillis())
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val errText = if (contentBuf.isNotEmpty()) {
                    contentBuf.toString() + "\n\n[已中断: ${t.message ?: t.javaClass.simpleName}]"
                } else {
                    "请求失败: ${t.message ?: t.javaClass.simpleName}"
                }
                contentBuf.clear()
                contentBuf.append(errText)
                val failed = buildSnapshot(streaming = false, isError = true)
                liveStreamingMessage.value = null
                repository.upsertMessage(failed)
                repository.touchSession(sessionId, System.currentTimeMillis())
            }
        }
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
        // Balanced heuristic across CJK (~1.5 chars/token) & Latin (~4 chars/token)
        return (chars / 2.6f).toInt().coerceAtLeast(1)
    }

    companion object {
        private const val STREAM_COALESCE_NS = 32_000_000L

        fun factory(
            repository: ChatRepository,
            settingsStore: SettingsStore,
            transport: AgentTransport,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(repository, settingsStore, transport) as T
            }
        }
    }
}
