package dev.silkagent.app.core.transport

import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.StreamChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Immutable
data class ConnectionProbeResult(
    val ok: Boolean,
    val latencyMs: Long,
    val statusCode: Int,
    val discoveredModels: List<String> = emptyList(),
    val message: String,
)

/**
 * Pluggable transport contract for LLM providers, relays, Codex, Antigravity, and local engines.
 */
interface AgentTransport {
    fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
        latestAttachments: List<ChatAttachment> = emptyList(),
        toolsJson: JsonArray? = null,
    ): Flow<StreamChunk>

    suspend fun fetchModels(config: ProviderConfig): Result<List<String>>
    suspend fun testConnection(config: ProviderConfig): ConnectionProbeResult
}

object EndpointResolver {
    fun resolveChatEndpoint(
        baseUrl: String,
        customPath: String,
        defaultSuffix: String,
    ): String {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return defaultSuffix
        val override = customPath.trim()
        if (override.isNotEmpty()) {
            return if (override.startsWith("http://") || override.startsWith("https://")) {
                override
            } else {
                base + if (override.startsWith("/")) override else "/$override"
            }
        }
        val lower = base.lowercase()
        if (lower.endsWith("/chat/completions") || lower.endsWith("/responses") || lower.endsWith("/messages")) {
            return base
        }
        return base + defaultSuffix
    }

    fun resolveModelsEndpoint(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        val cleaned = base
            .removeSuffix("/chat/completions")
            .removeSuffix("/responses")
            .removeSuffix("/messages")
            .trimEnd('/')
        return "$cleaned/models"
    }

    fun parseCustomHeaders(raw: String): List<Pair<String, String>> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains(":") }
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                val k = line.substring(0, idx).trim()
                val v = line.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) k to v else null
            }
            .toList()
    }
}

object SsePayloadParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseOpenAiLine(data: String): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") return listOf(StreamChunk.Done)

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        val choices = root["choices"] as? JsonArray ?: return emptyList()
        val first = choices.firstOrNull() as? JsonObject ?: return emptyList()
        val delta = first["delta"] as? JsonObject
            ?: first["message"] as? JsonObject
            ?: return emptyList()

        val chunks = mutableListOf<StreamChunk>()
        val reasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
            ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
            ?: delta["thought"]?.jsonPrimitive?.contentOrNull
        if (!reasoning.isNullOrEmpty()) {
            chunks += StreamChunk.ReasoningDelta(reasoning)
        }

        val content = delta["content"]?.jsonPrimitive?.contentOrNull
        if (!content.isNullOrEmpty()) {
            chunks += StreamChunk.TextDelta(content)
        }

        val toolCalls = delta["tool_calls"] as? JsonArray
        if (toolCalls != null) {
            for (item in toolCalls) {
                val obj = item as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "tool"
                val fn = obj["function"] as? JsonObject
                val name = fn?.get("name")?.jsonPrimitive?.contentOrNull ?: ""
                val args = fn?.get("arguments")?.jsonPrimitive?.contentOrNull ?: ""
                if (name.isNotEmpty() || args.isNotEmpty()) {
                    chunks += StreamChunk.ToolCallDelta(id = id, name = name, argumentsDelta = args)
                }
            }
        }
        return chunks
    }

    /**
     * Parses OpenAI Responses API (Codex) SSE events, with automatic fallback to Chat Completions.
     */
    fun parseResponsesLine(data: String): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") return listOf(StreamChunk.Done)

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        val type = root["type"]?.jsonPrimitive?.contentOrNull
        if (type != null) {
            return when (type) {
                "response.output_text.delta" -> {
                    val delta = root["delta"]?.jsonPrimitive?.contentOrNull
                    if (!delta.isNullOrEmpty()) listOf(StreamChunk.TextDelta(delta)) else emptyList()
                }
                "response.reasoning_summary_text.delta",
                "response.reasoning_text.delta",
                "response.reasoning.delta" -> {
                    val delta = root["delta"]?.jsonPrimitive?.contentOrNull
                    if (!delta.isNullOrEmpty()) listOf(StreamChunk.ReasoningDelta(delta)) else emptyList()
                }
                "response.function_call_arguments.delta" -> {
                    val itemId = root["item_id"]?.jsonPrimitive?.contentOrNull ?: "codex_tool"
                    val name = root["name"]?.jsonPrimitive?.contentOrNull ?: ""
                    val delta = root["delta"]?.jsonPrimitive?.contentOrNull ?: ""
                    if (name.isNotEmpty() || delta.isNotEmpty()) {
                        listOf(StreamChunk.ToolCallDelta(id = itemId, name = name, argumentsDelta = delta))
                    } else emptyList()
                }
                "response.completed", "response.done" -> listOf(StreamChunk.Done)
                else -> emptyList()
            }
        }
        // Fallback if a relay returns standard OpenAI chat chunks
        return parseOpenAiLine(trimmed)
    }

    fun parseAnthropicLine(data: String): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        val type = root["type"]?.jsonPrimitive?.contentOrNull ?: return emptyList()

        return when (type) {
            "content_block_delta" -> {
                val delta = root["delta"] as? JsonObject ?: return emptyList()
                when (delta["type"]?.jsonPrimitive?.contentOrNull) {
                    "text_delta" -> {
                        val text = delta["text"]?.jsonPrimitive?.contentOrNull
                        if (!text.isNullOrEmpty()) listOf(StreamChunk.TextDelta(text)) else emptyList()
                    }
                    "thinking_delta" -> {
                        val thinking = delta["thinking"]?.jsonPrimitive?.contentOrNull
                        if (!thinking.isNullOrEmpty()) listOf(StreamChunk.ReasoningDelta(thinking)) else emptyList()
                    }
                    else -> emptyList()
                }
            }
            "message_stop" -> listOf(StreamChunk.Done)
            else -> emptyList()
        }
    }

    /**
     * Parses Antigravity (agy / gateway) SSE lines, supporting OpenAI-compatible bridge,
     * Anthropic-compatible bridge, and native {thought/text/delta} event frames.
     */
    fun parseAntigravityLine(data: String): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") return listOf(StreamChunk.Done)

        val openAi = parseOpenAiLine(trimmed)
        if (openAi.isNotEmpty()) return openAi

        val anthropic = parseAnthropicLine(trimmed)
        if (anthropic.isNotEmpty()) return anthropic

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        val chunks = mutableListOf<StreamChunk>()
        val thought = root["thought"]?.jsonPrimitive?.contentOrNull
            ?: root["reasoning"]?.jsonPrimitive?.contentOrNull
        if (!thought.isNullOrEmpty()) chunks += StreamChunk.ReasoningDelta(thought)

        val text = root["text"]?.jsonPrimitive?.contentOrNull
            ?: root["content"]?.jsonPrimitive?.contentOrNull
            ?: root["delta"]?.jsonPrimitive?.contentOrNull
        if (!text.isNullOrEmpty()) chunks += StreamChunk.TextDelta(text)

        if (root["done"]?.jsonPrimitive?.contentOrNull == "true") {
            chunks += StreamChunk.Done
        }
        return chunks
    }

    fun parseModelsList(body: String): List<String> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val arr = (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: return emptyList()
        val seen = LinkedHashMap<String, String>()
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val raw = (obj["id"]?.jsonPrimitive?.contentOrNull
                ?: obj["name"]?.jsonPrimitive?.contentOrNull)?.trim().orEmpty()
            if (raw.isEmpty()) continue
            val key = raw.lowercase()
            if (!seen.containsKey(key)) {
                seen[key] = raw
            }
        }
        return seen.values.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
}

private fun Request.Builder.applyCustomHeaders(raw: String): Request.Builder {
    for ((k, v) in EndpointResolver.parseCustomHeaders(raw)) {
        header(k, v)
    }
    return this
}

class OpenAiCompatibleTransport(
    private val client: OkHttpClient,
    private val antigravityMode: Boolean = false,
) {
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
        latestAttachments: List<ChatAttachment> = emptyList(),
        toolsJson: JsonArray? = null,
    ): Flow<StreamChunk> = flow {
        val endpoint = EndpointResolver.resolveChatEndpoint(
            baseUrl = config.baseUrl,
            customPath = config.customPath,
            defaultSuffix = "/chat/completions",
        )
        val lastUserIdx = history.indexOfLast { it.role == MessageRole.USER && !it.isError }
        val messagesJson = buildJsonArray {
            if (config.systemPrompt.isNotBlank()) {
                add(
                    buildJsonObject {
                        put("role", "system")
                        put("content", config.systemPrompt)
                    }
                )
            }
            history.forEachIndexed { idx, msg ->
                if (msg.isError || msg.content.isBlank()) return@forEachIndexed
                val role = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.SYSTEM -> "system"
                }
                val images = if (idx == lastUserIdx) latestAttachments.filter { it.kind == AttachmentKind.IMAGE } else emptyList()
                if (images.isNotEmpty()) {
                    add(
                        buildJsonObject {
                            put("role", role)
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", msg.content)
                                })
                                for (img in images) {
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject {
                                            put("url", "data:${img.mimeType};base64,${img.data}")
                                        })
                                    })
                                }
                            })
                        }
                    )
                } else {
                    add(
                        buildJsonObject {
                            put("role", role)
                            put("content", msg.content)
                        }
                    )
                }
            }
        }

        val payload = buildJsonObject {
            put("model", config.model)
            put("stream", true)
            if (!config.model.contains("reasoner", ignoreCase = true) &&
                !config.model.startsWith("o3") &&
                !config.model.startsWith("o4")
            ) {
                put("temperature", config.temperature.toDouble())
            }
            // 推理强度：仅对已知支持 reasoning_effort 的模型带参，其余不带（避免中转站 400）
            val effort = config.reasoningEffort.takeIf { it in setOf("low", "medium", "high") }
            val modelLower = config.model.lowercase()
            if (effort != null && (
                    modelLower.startsWith("o1") || modelLower.startsWith("o3") ||
                        modelLower.startsWith("o4") || modelLower.contains("gpt-5") ||
                        modelLower.contains("codex")
                    )
            ) {
                put("reasoning_effort", effort)
            }
            put("messages", messagesJson)
            if (toolsJson != null && toolsJson.isNotEmpty() && !config.model.contains("reasoner", ignoreCase = true)) {
                put("tools", toolsJson)
                put("tool_choice", "auto")
            }
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .header("Accept", "text/event-stream")
            .applyCustomHeaders(config.customHeaders)
            .post(payload.toString().toRequestBody(mediaType))

        if (config.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey}")
            if (antigravityMode) {
                reqBuilder.header("X-Antigravity-Token", config.apiKey)
            }
        }

        val call = client.newCall(reqBuilder.build())
        call.execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(400).orEmpty()
                throw IOException("接口返回 HTTP ${response.code}: ${errBody.ifBlank { response.message }}")
            }
            val source = response.body?.source() ?: throw IOException("响应体为空")
            while (currentCoroutineContext().isActive && !source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                val chunks = if (antigravityMode) {
                    SsePayloadParser.parseAntigravityLine(data)
                } else {
                    SsePayloadParser.parseOpenAiLine(data)
                }
                for (chunk in chunks) {
                    emit(chunk)
                    if (chunk is StreamChunk.Done) return@use
                }
            }
            emit(StreamChunk.Done)
        }
    }.flowOn(Dispatchers.IO)
}

class OpenAiResponsesTransport(
    private val client: OkHttpClient,
) {
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
        latestAttachments: List<ChatAttachment> = emptyList(),
    ): Flow<StreamChunk> = flow {
        val endpoint = EndpointResolver.resolveChatEndpoint(
            baseUrl = config.baseUrl,
            customPath = config.customPath,
            defaultSuffix = "/responses",
        )
        val lastUserIdx = history.indexOfLast { it.role == MessageRole.USER && !it.isError }
        val inputArray = buildJsonArray {
            history.forEachIndexed { idx, msg ->
                if (msg.isError || msg.content.isBlank() || msg.role == MessageRole.SYSTEM) return@forEachIndexed
                val images = if (idx == lastUserIdx) latestAttachments.filter { it.kind == AttachmentKind.IMAGE } else emptyList()
                if (images.isNotEmpty()) {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "input_text")
                                    put("text", msg.content)
                                })
                                for (img in images) {
                                    add(buildJsonObject {
                                        put("type", "input_image")
                                        put("image_url", "data:${img.mimeType};base64,${img.data}")
                                    })
                                }
                            })
                        }
                    )
                } else {
                    add(
                        buildJsonObject {
                            put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                            put("content", msg.content)
                        }
                    )
                }
            }
        }

        val payload = buildJsonObject {
            put("model", config.model)
            put("stream", true)
            if (config.systemPrompt.isNotBlank()) {
                put("instructions", config.systemPrompt)
            }
            val effort = config.reasoningEffort.takeIf { it in setOf("low", "medium", "high") }
            if (effort != null) {
                put("reasoning", buildJsonObject { put("effort", effort) })
            }
            put("input", inputArray)
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .header("Accept", "text/event-stream")
            .applyCustomHeaders(config.customHeaders)
            .post(payload.toString().toRequestBody(mediaType))

        if (config.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey}")
        }

        val call = client.newCall(reqBuilder.build())
        call.execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(400).orEmpty()
                throw IOException("Codex / Responses 接口返回 HTTP ${response.code}: ${errBody.ifBlank { response.message }}")
            }
            val source = response.body?.source() ?: throw IOException("响应体为空")
            while (currentCoroutineContext().isActive && !source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                val chunks = SsePayloadParser.parseResponsesLine(data)
                for (chunk in chunks) {
                    emit(chunk)
                    if (chunk is StreamChunk.Done) return@use
                }
            }
            emit(StreamChunk.Done)
        }
    }.flowOn(Dispatchers.IO)
}

class AnthropicTransport(
    private val client: OkHttpClient,
) {
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
        latestAttachments: List<ChatAttachment> = emptyList(),
    ): Flow<StreamChunk> = flow {
        val endpoint = EndpointResolver.resolveChatEndpoint(
            baseUrl = config.baseUrl,
            customPath = config.customPath,
            defaultSuffix = "/messages",
        )
        val lastUserIdx = history.indexOfLast { it.role == MessageRole.USER && !it.isError }
        val messagesJson = buildJsonArray {
            history.forEachIndexed { idx, msg ->
                if (msg.isError || msg.content.isBlank() || msg.role == MessageRole.SYSTEM) return@forEachIndexed
                val images = if (idx == lastUserIdx) latestAttachments.filter { it.kind == AttachmentKind.IMAGE } else emptyList()
                if (images.isNotEmpty()) {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                for (img in images) {
                                    add(buildJsonObject {
                                        put("type", "image")
                                        put("source", buildJsonObject {
                                            put("type", "base64")
                                            put("media_type", img.mimeType)
                                            put("data", img.data)
                                        })
                                    })
                                }
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", msg.content)
                                })
                            })
                        }
                    )
                } else {
                    add(
                        buildJsonObject {
                            put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                            put("content", msg.content)
                        }
                    )
                }
            }
        }

        val payload = buildJsonObject {
            put("model", config.model)
            put("max_tokens", 8192)
            put("stream", true)
            if (config.systemPrompt.isNotBlank()) {
                put("system", config.systemPrompt)
            }
            put("messages", messagesJson)
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("Accept", "text/event-stream")
            .header("anthropic-version", "2023-06-01")
            .header("x-api-key", config.apiKey)
            .applyCustomHeaders(config.customHeaders)
            .post(payload.toString().toRequestBody(mediaType))
            .build()

        val call = client.newCall(request)
        call.execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(400).orEmpty()
                throw IOException("Claude 接口返回 HTTP ${response.code}: ${errBody.ifBlank { response.message }}")
            }
            val source = response.body?.source() ?: throw IOException("响应体为空")
            while (currentCoroutineContext().isActive && !source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                val chunks = SsePayloadParser.parseAnthropicLine(data)
                for (chunk in chunks) {
                    emit(chunk)
                    if (chunk is StreamChunk.Done) return@use
                }
            }
            emit(StreamChunk.Done)
        }
    }.flowOn(Dispatchers.IO)
}

class TransportRegistry(
    private val client: OkHttpClient = defaultOkHttpClient(),
) : AgentTransport {
    private val openAi = OpenAiCompatibleTransport(client, antigravityMode = false)
    private val antigravity = OpenAiCompatibleTransport(client, antigravityMode = true)
    private val responses = OpenAiResponsesTransport(client)
    private val anthropic = AnthropicTransport(client)

    override fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
        latestAttachments: List<ChatAttachment>,
        toolsJson: JsonArray?,
    ): Flow<StreamChunk> {
        if (config.baseUrl.isBlank()) {
            return flow { throw IOException("请先在模型设置中填写接口地址") }
        }
        if (config.model.isBlank()) {
            return flow { throw IOException("请先获取或添加至少一个模型后再对话") }
        }
        return when (config.protocol) {
            ProviderProtocol.OPENAI_COMPATIBLE -> openAi.streamChat(config, history, latestAttachments, toolsJson)
            ProviderProtocol.OPENAI_RESPONSES -> responses.streamChat(config, history, latestAttachments)
            ProviderProtocol.ANTHROPIC -> anthropic.streamChat(config, history, latestAttachments)
            ProviderProtocol.ANTIGRAVITY_GATEWAY -> antigravity.streamChat(config, history, latestAttachments, toolsJson)
        }
    }

    override suspend fun fetchModels(config: ProviderConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            if (config.baseUrl.isBlank()) {
                throw IOException("请先填写接口地址")
            }
            val url = EndpointResolver.resolveModelsEndpoint(config.baseUrl)
            val req = Request.Builder()
                .url(url)
                .applyCustomHeaders(config.customHeaders)
                .apply {
                    if (config.apiKey.isNotBlank()) {
                        if (config.protocol == ProviderProtocol.ANTHROPIC) {
                            header("x-api-key", config.apiKey)
                            header("anthropic-version", "2023-06-01")
                        } else {
                            header("Authorization", "Bearer ${config.apiKey}")
                        }
                    }
                }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("拉取模型失败 (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty()
                val parsed = SsePayloadParser.parseModelsList(body)
                if (parsed.isEmpty()) throw IOException("接口连通成功，但未返回标准模型列表")
                parsed
            }
        }
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionProbeResult = withContext(Dispatchers.IO) {
        if (config.baseUrl.isBlank()) {
            return@withContext ConnectionProbeResult(
                ok = false,
                latencyMs = 0L,
                statusCode = 0,
                message = "请先填写接口地址",
            )
        }
        val startMs = System.currentTimeMillis()
        try {
            val url = EndpointResolver.resolveModelsEndpoint(config.baseUrl)
            val req = Request.Builder()
                .url(url)
                .applyCustomHeaders(config.customHeaders)
                .apply {
                    if (config.apiKey.isNotBlank()) {
                        if (config.protocol == ProviderProtocol.ANTHROPIC) {
                            header("x-api-key", config.apiKey)
                            header("anthropic-version", "2023-06-01")
                        } else {
                            header("Authorization", "Bearer ${config.apiKey}")
                        }
                    }
                }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                val models = if (resp.isSuccessful) SsePayloadParser.parseModelsList(body) else emptyList()
                val ok = resp.isSuccessful || resp.code in listOf(401, 403, 405)
                val msg = when {
                    resp.isSuccessful && models.isNotEmpty() -> "连接正常 (${latency}ms)，发现 ${models.size} 个可用模型"
                    resp.isSuccessful -> "连接正常 (${latency}ms)"
                    resp.code == 401 || resp.code == 403 -> "服务器已连通 (${latency}ms)，但接口密钥鉴权未通过 (HTTP ${resp.code})"
                    else -> "连接异常：HTTP ${resp.code} (${latency}ms)"
                }
                ConnectionProbeResult(
                    ok = resp.isSuccessful,
                    latencyMs = latency,
                    statusCode = resp.code,
                    discoveredModels = models,
                    message = if (ok && !resp.isSuccessful) msg else msg,
                )
            }
        } catch (t: Throwable) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            ConnectionProbeResult(
                ok = false,
                latencyMs = latency,
                statusCode = 0,
                message = "无法连接：${t.message ?: t.javaClass.simpleName}",
            )
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
