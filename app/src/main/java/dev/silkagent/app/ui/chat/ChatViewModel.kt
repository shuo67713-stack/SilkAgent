package dev.silkagent.app.ui.chat

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.silkagent.app.core.database.ChatRepository
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.StreamChunk
import dev.silkagent.app.core.model.ToolCallItem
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
    val messages: List<ChatMessage> = emptyList(),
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
    private val liveStreamingMessage = MutableStateFlow<ChatMessage?>(null)
    private val bannerMessage = MutableStateFlow<String?>(null)

    private var streamJob: Job? = null

    private val sessionsFlow = searchQuery.flatMapLatest { q ->
        repository.observeSessions(q)
    }

    private val dbMessagesFlow = activeSessionId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        sessionsFlow,
        activeSessionId,
        dbMessagesFlow,
        liveStreamingMessage,
        settingsStore.settingsFlow,
        searchQuery,
        bannerMessage,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sessions = values[0] as List<ChatSession>
        val activeId = values[1] as String?
        @Suppress("UNCHECKED_CAST")
        val persisted = values[2] as List<ChatMessage>
        val live = values[3] as ChatMessage?
        val settings = values[4] as AppSettings
        val query = values[5] as String
        val banner = values[6] as String?

        val mergedMessages = if (live != null && live.sessionId == activeId) {
            val filtered = persisted.filterNot { it.id == live.id }
            filtered + live
        } else {
            persisted
        }

        ChatUiState(
            sessions = sessions,
            activeSessionId = activeId,
            messages = mergedMessages,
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

    fun selectSession(sessionId: String) {
        if (activeSessionId.value == sessionId) return
        activeSessionId.value = sessionId
    }

    fun createNewSession() {
        stopGeneration()
        activeSessionId.value = null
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

    fun dismissBanner() {
        bannerMessage.value = null
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(transform)
        }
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

        val settings = uiState.value.settings
        val provider = settings.provider
        val isLocal = provider.baseUrl.contains("127.0.0.1") || provider.baseUrl.contains("localhost")
        if (provider.apiKey.isBlank() && !isLocal) {
            bannerMessage.value = "Please configure your API Key in Settings first."
            return
        }

        bannerMessage.value = null
        stopGeneration()

        streamJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sessionId = activeSessionId.value ?: UUID.randomUUID().toString().also { newId ->
                val title = prompt.lineSequence().firstOrNull().orEmpty().take(36).ifBlank { "New Chat" }
                repository.upsertSession(
                    ChatSession(
                        id = newId,
                        title = title,
                        model = provider.model,
                        createdAt = now,
                        updatedAt = now,
                    )
                )
                activeSessionId.value = newId
            }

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
                val title = prompt.lineSequence().firstOrNull().orEmpty().take(36).ifBlank { "New Chat" }
                repository.updateSessionTitle(sessionId, title, now)
            } else {
                repository.touchSession(sessionId, now)
            }

            val assistantId = UUID.randomUUID().toString()
            val assistantStart = System.currentTimeMillis()
            val contentBuf = StringBuilder()
            val reasoningBuf = StringBuilder()
            val toolsMap = LinkedHashMap<String, ToolCallItem>()
            var reasoningStartNs = 0L
            var reasoningDurationMs = 0L
            var lastEmitNs = 0L

            fun buildSnapshot(streaming: Boolean, isError: Boolean = false): ChatMessage {
                return ChatMessage(
                    id = assistantId,
                    sessionId = sessionId,
                    role = MessageRole.ASSISTANT,
                    content = contentBuf.toString(),
                    reasoning = reasoningBuf.toString(),
                    reasoningDurationMs = reasoningDurationMs,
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
                                status = "running",
                            )
                        }
                        StreamChunk.Done -> {
                            // Final flush happens below
                        }
                    }

                    // 32ms coalescing window: keeps 120Hz scrolling & touch buttery smooth during fast SSE streams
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
                    contentBuf.toString() + "\n\n[Interrupted: ${t.message ?: t.javaClass.simpleName}]"
                } else {
                    "Request failed: ${t.message ?: t.javaClass.simpleName}"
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

    companion object {
        private const val STREAM_COALESCE_NS = 32_000_000L // ~32ms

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
