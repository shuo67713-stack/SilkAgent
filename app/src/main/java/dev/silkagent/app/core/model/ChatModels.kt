package dev.silkagent.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class ProviderProtocol(val displayName: String) {
    OPENAI_COMPATIBLE("OpenAI Compatible"),
    ANTHROPIC("Anthropic Claude"),
}

enum class ThemeMode(val label: String) {
    DARK("深色"),
    LIGHT("浅色"),
    SYSTEM("跟随系统"),
}

enum class MotionMode(val label: String) {
    AUTO("跟随系统"),
    ON("开启"),
    OFF("关闭"),
}

enum class ChatLayoutStyle(val label: String) {
    DOCUMENT("文档流"),
    BUBBLE("气泡"),
}

@Immutable
@Serializable
data class AgentBotPreset(
    val id: String,
    val name: String,
    val model: String,
    val presetId: String = "deepseek",
    val systemPrompt: String = "你是 SilkAgent，一个高效、精准、善于拆解任务的原生 AI 助手。",
    val avatarColorHex: Long = 0xFF6B8AFF,
    val avatarIcon: String = "spark",
    val isFeatured: Boolean = false,
)

object DefaultBotPresets {
    val chief = AgentBotPreset(
        id = "bot_chief",
        name = "Chief",
        model = "deepseek-reasoner",
        presetId = "deepseek",
        systemPrompt = "你是 Chief，SilkAgent 旗舰总控助手，擅长架构设计、深度推理与多步骤任务编排。",
        avatarColorHex = 0xFF6E8BFF,
        avatarIcon = "whale",
        isFeatured = true,
    )

    val silkCode = AgentBotPreset(
        id = "bot_silkcode",
        name = "SilkCode",
        model = "claude-sonnet-4-20250514",
        presetId = "anthropic",
        systemPrompt = "你是 SilkCode，专注原生 Kotlin、系统性能调优与极简高质量工程代码的研发搭档。",
        avatarColorHex = 0xFFEF476F,
        avatarIcon = "flower",
        isFeatured = false,
    )

    val defaults: List<AgentBotPreset> = listOf(chief, silkCode)
}

enum class WorkspaceViewTab(val label: String) {
    CHAT("对话"),
    TRAJECTORY("轨迹"),
    CONTEXT("上下文"),
    TASKS("任务"),
}

enum class AgentPermissionMode(val label: String) {
    STANDARD("标准模式"),
    CREATOR("创造模式"),
    FULL("完全权限"),
}

@Immutable
data class ProviderPreset(
    val id: String,
    val name: String,
    val protocol: ProviderProtocol,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
)

object ProviderPresets {
    val deepSeek = ProviderPreset(
        id = "deepseek",
        name = "DeepSeek",
        protocol = ProviderProtocol.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-reasoner",
        suggestedModels = listOf("deepseek-reasoner", "deepseek-chat"),
    )

    val openAi = ProviderPreset(
        id = "openai",
        name = "OpenAI",
        protocol = ProviderProtocol.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o",
        suggestedModels = listOf("gpt-4o", "gpt-4o-mini", "o3-mini"),
    )

    val anthropic = ProviderPreset(
        id = "anthropic",
        name = "Claude",
        protocol = ProviderProtocol.ANTHROPIC,
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-20250514",
        suggestedModels = listOf("claude-sonnet-4-20250514", "claude-3-7-sonnet-latest"),
    )

    val localEngine = ProviderPreset(
        id = "local",
        name = "Local / Engine",
        protocol = ProviderProtocol.OPENAI_COMPATIBLE,
        defaultBaseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "qwen2.5:14b",
        suggestedModels = listOf("qwen2.5:14b", "deepseek-r1:14b", "llama3.3"),
    )

    val all: List<ProviderPreset> = listOf(deepSeek, openAi, anthropic, localEngine)

    fun byId(id: String): ProviderPreset = all.firstOrNull { it.id == id } ?: deepSeek
}

@Immutable
data class ProviderConfig(
    val presetId: String = ProviderPresets.deepSeek.id,
    val protocol: ProviderProtocol = ProviderProtocol.OPENAI_COMPATIBLE,
    val baseUrl: String = ProviderPresets.deepSeek.defaultBaseUrl,
    val apiKey: String = "",
    val model: String = ProviderPresets.deepSeek.defaultModel,
    val systemPrompt: String = "你是 SilkAgent，一个高效、精准、善于拆解任务的原生 AI 助手。",
    val temperature: Float = 0.7f,
)

@Immutable
data class AppSettings(
    val provider: ProviderConfig = ProviderConfig(),
    val themeMode: ThemeMode = ThemeMode.DARK,
    val motionMode: MotionMode = MotionMode.ON,
    val chatLayoutStyle: ChatLayoutStyle = ChatLayoutStyle.DOCUMENT,
    val permissionMode: AgentPermissionMode = AgentPermissionMode.CREATOR,
    val enableFrostedGlass: Boolean = true,
    val contextWindowTokens: Int = 128_000,
    val activeBotId: String = DefaultBotPresets.chief.id,
    val bots: List<AgentBotPreset> = DefaultBotPresets.defaults,
)

@Immutable
data class ChatSession(
    val id: String,
    val workspace: String = "默认工作区",
    val title: String,
    val model: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
)

@Immutable
data class SessionTaskItem(
    val id: String,
    val sessionId: String,
    val title: String,
    val done: Boolean = false,
    val createdAt: Long,
)

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

@Immutable
@Serializable
data class ToolCallItem(
    val id: String,
    val name: String,
    val arguments: String = "",
    val output: String = "",
    val status: String = "done",
)

@Immutable
data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: MessageRole,
    val content: String,
    val reasoning: String = "",
    val reasoningDurationMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val tokensPerSec: Float = 0f,
    val toolCalls: List<ToolCallItem> = emptyList(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val createdAt: Long,
)

@Immutable
data class SessionTelemetry(
    val turns: Int = 0,
    val steps: Int = 0,
    val tokensPerSec: Float = 0f,
    val estimatedTokens: Int = 0,
    val contextUsagePercent: Int = 0,
)

sealed interface StreamChunk {
    data class TextDelta(val delta: String) : StreamChunk
    data class ReasoningDelta(val delta: String) : StreamChunk
    data class ToolCallDelta(
        val id: String,
        val name: String,
        val argumentsDelta: String,
    ) : StreamChunk
    data object Done : StreamChunk
}
