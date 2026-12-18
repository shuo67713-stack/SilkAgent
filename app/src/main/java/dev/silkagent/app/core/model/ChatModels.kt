package dev.silkagent.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class ProviderProtocol(val displayName: String) {
    OPENAI_COMPATIBLE("中转站 / OpenAI 兼容"),
    OPENAI_RESPONSES("Codex / Responses 协议"),
    ANTHROPIC("Claude 协议"),
    ANTIGRAVITY_GATEWAY("反重力 (Antigravity) 网关"),
}

enum class ThemeMode(val label: String) {
    DARK("深炭黑"),
    LIGHT("柔光白"),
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

enum class PrivilegeMode(val label: String, val desc: String) {
    AUTO("自动协商", "优先 Root，其次 Shizuku，最后普通终端"),
    ROOT("Root (su)", "通过 Magisk / KernelSU / APatch 超级用户执行"),
    SHIZUKU("Shizuku", "免 Root 调用 ADB 级系统权限执行"),
    NORMAL("普通权限", "仅使用应用沙盒标准 Shell"),
}

enum class WorkspaceViewTab(
    val label: String,
    val requiredPluginId: String? = null,
) {
    CHAT("对话", null),
    TRAJECTORY("轨迹", null),
    TASKS("任务", PluginIds.KANBAN),
    CONTEXT("上下文", PluginIds.CONTEXT_INSIGHT),
    SSH("远程", PluginIds.SSH_WORKSPACE),
    TERMINAL("终端", PluginIds.PRIVILEGE_SHELL),
    MEMORY("记忆", PluginIds.MEMORY_VAULT),
}

object PluginIds {
    const val AGENT_TEAMS = "plugin.agent_teams"
    const val RELAY_HUB = "plugin.relay_hub"
    const val ENGINE_ANTIGRAVITY = "plugin.engine_antigravity"
    const val ENGINE_CODEX = "plugin.engine_codex"
    const val KANBAN = "plugin.kanban"
    const val CONTEXT_INSIGHT = "plugin.context_insight"
    const val SSH_WORKSPACE = "plugin.ssh_workspace"
    const val PRIVILEGE_SHELL = "plugin.privilege_shell"
    const val MEMORY_VAULT = "plugin.memory_vault"
    const val WEB_FETCH = "plugin.web_fetch"

    /** Lightweight microkernel default set: Context Insight, SSH, Terminal, Memory stay opt-in via Marketplace! */
    val defaultEnabled: Set<String> = setOf(
        AGENT_TEAMS,
        RELAY_HUB,
        ENGINE_ANTIGRAVITY,
        ENGINE_CODEX,
        KANBAN,
        WEB_FETCH,
    )
}

enum class AgentPermissionMode(val label: String) {
    STANDARD("标准模式"),
    CREATOR("创造模式"),
    FULL("完全权限"),
}

@Immutable
@Serializable
data class AgentBotPreset(
    val id: String,
    val name: String,
    val model: String,
    val presetId: String = "deepseek",
    val systemPrompt: String = "你是 SilkAgent，一个高效、精准、善于拆解任务的原生中文 AI 助手。",
    val avatarColorHex: Long = 0xFF6B8AFF,
    val avatarIcon: String = "whale",
    val isFeatured: Boolean = false,
)

object DefaultBotPresets {
    val chief = AgentBotPreset(
        id = "bot_chief",
        name = "总控助手",
        model = "deepseek-reasoner",
        presetId = "deepseek",
        systemPrompt = "你是 SilkAgent 总控助手，擅长架构设计、深度推理与多步骤任务编排，始终使用简洁清晰的中文回复。",
        avatarColorHex = 0xFF6E8BFF,
        avatarIcon = "whale",
        isFeatured = true,
    )

    val silkCode = AgentBotPreset(
        id = "bot_silkcode",
        name = "代码搭档",
        model = "gpt-5-codex",
        presetId = "codex",
        systemPrompt = "你是代码搭档，专注高质量工程代码、排错分析与性能优化，回答直接可落地。",
        avatarColorHex = 0xFFEF476F,
        avatarIcon = "flower",
        isFeatured = false,
    )

    val defaults: List<AgentBotPreset> = listOf(chief, silkCode)
}

@Immutable
data class ProviderPreset(
    val id: String,
    val name: String,
    val protocol: ProviderProtocol,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val requiredPluginId: String? = null,
    val defaultPath: String = "",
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

    val customRelay = ProviderPreset(
        id = "relay",
        name = "通用中转站",
        protocol = ProviderProtocol.OPENAI_COMPATIBLE,
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o",
        suggestedModels = listOf("gpt-4o", "claude-sonnet-4-20250514", "gemini-2.5-pro", "deepseek-r1"),
        requiredPluginId = PluginIds.RELAY_HUB,
    )

    val codex = ProviderPreset(
        id = "codex",
        name = "Codex 引擎",
        protocol = ProviderProtocol.OPENAI_RESPONSES,
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-5-codex",
        suggestedModels = listOf("gpt-5-codex", "codex-mini-latest", "o4-mini", "gpt-4.1"),
        requiredPluginId = PluginIds.ENGINE_CODEX,
        defaultPath = "/responses",
    )

    val antigravity = ProviderPreset(
        id = "antigravity",
        name = "反重力引擎",
        protocol = ProviderProtocol.ANTIGRAVITY_GATEWAY,
        defaultBaseUrl = "http://127.0.0.1:8787/v1",
        defaultModel = "gemini-2.5-pro",
        suggestedModels = listOf("gemini-2.5-pro", "gemini-2.5-flash", "claude-sonnet-4-5", "gpt-5-codex"),
        requiredPluginId = PluginIds.ENGINE_ANTIGRAVITY,
    )

    val anthropic = ProviderPreset(
        id = "anthropic",
        name = "Claude 官方",
        protocol = ProviderProtocol.ANTHROPIC,
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-20250514",
        suggestedModels = listOf("claude-sonnet-4-20250514", "claude-3-7-sonnet-latest"),
    )

    val localEngine = ProviderPreset(
        id = "local",
        name = "本地引擎",
        protocol = ProviderProtocol.OPENAI_COMPATIBLE,
        defaultBaseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "qwen2.5:14b",
        suggestedModels = listOf("qwen2.5:14b", "deepseek-r1:14b", "llama3.3"),
    )

    val all: List<ProviderPreset> = listOf(
        deepSeek,
        customRelay,
        codex,
        antigravity,
        anthropic,
        localEngine,
    )

    fun byId(id: String): ProviderPreset = all.firstOrNull { it.id == id } ?: deepSeek
}

@Immutable
@Serializable
data class ProviderConfig(
    val presetId: String = ProviderPresets.deepSeek.id,
    val protocol: ProviderProtocol = ProviderProtocol.OPENAI_COMPATIBLE,
    val baseUrl: String = ProviderPresets.deepSeek.defaultBaseUrl,
    val customPath: String = "",
    val customHeaders: String = "",
    val apiKey: String = "",
    val model: String = ProviderPresets.deepSeek.defaultModel,
    val systemPrompt: String = "你是 SilkAgent，一个高效、精准、善于拆解任务的原生中文 AI 助手。",
    val temperature: Float = 0.7f,
)

@Immutable
@Serializable
data class SavedChannelProfile(
    val id: String,
    val name: String,
    val config: ProviderConfig,
)

@Immutable
@Serializable
data class CustomPluginSpec(
    val id: String,
    val name: String,
    val description: String,
    val version: String = "1.0.0",
    val author: String = "社区扩展",
    val category: String = "tools",
    val endpointUrl: String = "",
    val kind: String = "skill", // skill | http_tool | shell_tool | theme | dsh_package
    val sourceUrl: String = "",
    val npmPackage: String = "",
    val localPath: String = "",
    val skillContent: String = "",
    val slashCommand: String = "",
    val httpMethod: String = "GET",
    val shellCommandTemplate: String = "",
    val capabilities: List<String> = emptyList(),
    val mountedAdapters: List<String> = emptyList(),
    val themeId: String = "",
    val installedAt: Long = 0L,
)

@Immutable
@Serializable
data class CustomThemePack(
    val id: String,
    val name: String,
    val author: String = "SilkAgent",
    val description: String = "",
    val isDark: Boolean = true,
    val canvasHex: Long,
    val sidebarHex: Long,
    val surfaceHex: Long,
    val cardHex: Long,
    val borderHex: Long,
    val accentHex: Long,
    val textPrimaryHex: Long,
    val textSecondaryHex: Long,
    val sourcePluginId: String = "",
)

@Immutable
@Serializable
data class MarketIndexSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
)

@Immutable
@Serializable
data class SshHostConfig(
    val id: String,
    val label: String,
    val user: String,
    val host: String,
    val port: Int = 22,
    val workspacePath: String = "~",
    val extraArgs: String = "",
)

@Immutable
@Serializable
data class MemoryNote(
    val id: String,
    val title: String,
    val content: String,
    val createdAt: Long,
)

@Immutable
data class AppSettings(
    val provider: ProviderConfig = ProviderConfig(),
    val savedChannels: List<SavedChannelProfile> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.DARK,
    val activeThemeId: String = "auto",
    val customThemes: List<CustomThemePack> = emptyList(),
    val motionMode: MotionMode = MotionMode.ON,
    val chatLayoutStyle: ChatLayoutStyle = ChatLayoutStyle.DOCUMENT,
    val permissionMode: AgentPermissionMode = AgentPermissionMode.CREATOR,
    val privilegeMode: PrivilegeMode = PrivilegeMode.AUTO,
    val enableFrostedGlass: Boolean = true,
    val contextWindowTokens: Int = 128_000,
    val activeBotId: String = DefaultBotPresets.chief.id,
    val bots: List<AgentBotPreset> = DefaultBotPresets.defaults,
    val enabledPlugins: Set<String> = PluginIds.defaultEnabled,
    val customPlugins: List<CustomPluginSpec> = emptyList(),
    val favoritePluginIds: Set<String> = emptySet(),
    val pluginNotes: Map<String, String> = emptyMap(),
    val pluginGroups: Map<String, String> = emptyMap(),
    val marketRegion: String = "china",
    val aiSearchEnabled: Boolean = false,
    val marketSources: List<MarketIndexSource> = emptyList(),
    val sshHosts: List<SshHostConfig> = emptyList(),
    val memories: List<MemoryNote> = emptyList(),
    val discoveredModels: List<String> = emptyList(),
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

enum class AttachmentKind {
    IMAGE,
    TEXT_FILE,
}

@Immutable
data class ChatAttachment(
    val id: String,
    val name: String,
    val mimeType: String,
    val kind: AttachmentKind,
    val data: String, // base64 for IMAGE, utf-8 text excerpt for TEXT_FILE
    val sizeBytes: Long = 0L,
)

@Immutable
data class PendingToolApproval(
    val callId: String,
    val toolName: String,
    val arguments: String,
    val reason: String,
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
