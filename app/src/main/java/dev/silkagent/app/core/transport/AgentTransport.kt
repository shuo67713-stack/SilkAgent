package dev.silkagent.app.core.transport

import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.StreamChunk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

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

internal enum class ProviderErrorCategory {
    AUTHENTICATION,
    ENDPOINT_PATH,
    MODEL_UNAVAILABLE,
    ENDPOINT_OR_MODEL,
    REQUEST_REJECTED,
    RATE_LIMITED,
    HTTP,
    NETWORK_TIMEOUT,
    DNS,
    TLS,
    NETWORK,
    STREAM_INTERRUPTED,
    UPSTREAM,
}

internal class ProviderTransportException(
    val category: ProviderErrorCategory,
    val statusCode: Int? = null,
    message: String,
) : IOException(message)

private fun structuredProviderErrorCode(response: Response): String? = runCatching {
    val body = response.peekBody(8L * 1024L).string()
    val root = Json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
    val error = root["error"] as? JsonObject
    sequenceOf(error?.get("code"), root["code"], error?.get("type"), root["type"])
        .filterNotNull()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT) }
        .firstOrNull()
}.getOrNull()

private fun httpFailure(response: Response): ProviderTransportException {
    if (response.code == 401 || response.code == 403) return httpFailure(response.code)
    val code = structuredProviderErrorCode(response)
    if (code in setOf("model_not_found", "model_not_available", "model_unavailable", "invalid_model")) {
        return ProviderTransportException(
            category = ProviderErrorCategory.MODEL_UNAVAILABLE,
            statusCode = response.code,
            message = "服务商明确报告所选模型不可用 (HTTP ${response.code})：核对模型 ID 并从该服务商目录重新选择。",
        )
    }
    if (code in setOf("endpoint_not_found", "route_not_found", "invalid_endpoint")) {
        return ProviderTransportException(
            category = ProviderErrorCategory.ENDPOINT_PATH,
            statusCode = response.code,
            message = "服务商明确报告接口路径不存在 (HTTP ${response.code})：检查 API 地址、协议和请求路径。",
        )
    }
    return httpFailure(response.code)
}

private fun httpFailure(statusCode: Int): ProviderTransportException = when (statusCode) {
    401, 403 -> ProviderTransportException(
        category = ProviderErrorCategory.AUTHENTICATION,
        statusCode = statusCode,
        message = "服务商鉴权失败 (HTTP $statusCode)：检查 API Key 和鉴权请求头。",
    )
    404 -> ProviderTransportException(
        category = ProviderErrorCategory.ENDPOINT_OR_MODEL,
        statusCode = statusCode,
        message = "服务商返回 HTTP 404：请检查协议、接口路径和模型 ID；仅凭 404 无法区分路径错误与模型不可用。",
    )
    400, 422 -> ProviderTransportException(
        category = ProviderErrorCategory.REQUEST_REJECTED,
        statusCode = statusCode,
        message = "服务商拒绝请求 (HTTP $statusCode)：请检查模型 ID、协议和请求参数。",
    )
    429 -> ProviderTransportException(
        category = ProviderErrorCategory.RATE_LIMITED,
        statusCode = statusCode,
        message = "服务商请求频率受限 (HTTP 429)：稍后再试或检查账户限额。",
    )
    else -> ProviderTransportException(
        category = ProviderErrorCategory.HTTP,
        statusCode = statusCode,
        message = "服务商返回 HTTP $statusCode。",
    )
}

private fun safeNetworkFailure(error: Throwable): IOException {
    if (error is ProviderTransportException) return error
    val causes = generateSequence(error) { it.cause }.take(8).toList()
    return when {
        causes.any { it is SocketTimeoutException || (it is InterruptedIOException && it.message?.contains("timeout", ignoreCase = true) == true) } ->
            ProviderTransportException(
                category = ProviderErrorCategory.NETWORK_TIMEOUT,
                message = "网络请求超时：检查网络连接与服务商响应。",
            )
        causes.any { it is UnknownHostException } ->
            ProviderTransportException(
                category = ProviderErrorCategory.DNS,
                message = "无法解析服务商域名：检查接口地址和网络连接。",
            )
        causes.any { it is SSLException } ->
            ProviderTransportException(
                category = ProviderErrorCategory.TLS,
                message = "HTTPS/TLS 连接失败：检查证书和接口地址。",
            )
        else ->
            ProviderTransportException(
                category = ProviderErrorCategory.NETWORK,
                message = "网络连接失败：检查接口地址和网络连接。",
            )
    }
}

private fun upstreamStreamFailure(): ProviderTransportException = ProviderTransportException(
    category = ProviderErrorCategory.UPSTREAM,
    message = "服务商在流式响应中返回错误事件；请检查模型、服务商状态和请求参数。",
)

object EndpointResolver {
    private data class UrlParts(val path: String, val suffix: String)

    private fun splitSuffix(url: String): UrlParts {
        val boundary = url.indexOfAny(charArrayOf('?', '#'))
        return if (boundary < 0) {
            UrlParts(url, "")
        } else {
            UrlParts(url.substring(0, boundary), url.substring(boundary))
        }
    }

    private fun appendPath(basePath: String, suffixPath: String): String {
        val cleanBase = basePath.trimEnd('/')
        val cleanSuffix = suffixPath.trim().trim('/')
        if (cleanSuffix.isEmpty()) return cleanBase
        return "$cleanBase/$cleanSuffix"
    }

    fun resolveChatEndpoint(
        baseUrl: String,
        customPath: String,
        defaultSuffix: String,
    ): String {
        val base = baseUrl.trim()
        if (base.isEmpty()) return defaultSuffix
        val override = customPath.trim()
        if (override.startsWith("http://", ignoreCase = true) || override.startsWith("https://", ignoreCase = true)) {
            return override
        }

        val (basePath, baseSuffix) = splitSuffix(base)
        val normalizedPath = basePath.trimEnd('/')
        val lowerPath = normalizedPath.lowercase(Locale.ROOT)
        if (override.isEmpty() && (
                lowerPath.endsWith("/chat/completions") ||
                    lowerPath.endsWith("/responses") ||
                    lowerPath.endsWith("/messages")
            )
        ) {
            return normalizedPath + baseSuffix
        }

        val (overridePath, overrideSuffix) = splitSuffix(override.ifEmpty { defaultSuffix })
        val suffix = overrideSuffix.ifEmpty { baseSuffix }
        return appendPath(normalizedPath, overridePath) + suffix
    }

    fun resolveModelsEndpoint(baseUrl: String): String {
        val (basePath, suffix) = splitSuffix(baseUrl.trim())
        val path = basePath.trimEnd('/')
        val lower = path.lowercase(Locale.ROOT)
        val cleaned = when {
            lower.endsWith("/chat/completions") -> path.dropLast("/chat/completions".length)
            lower.endsWith("/responses") -> path.dropLast("/responses".length)
            lower.endsWith("/messages") -> path.dropLast("/messages".length)
            lower.endsWith("/models") -> return path + suffix
            else -> path
        }
        return appendPath(cleaned, "models") + suffix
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

    fun parseOpenAiLine(data: String): List<StreamChunk> = parseOpenAiLine(data, mutableMapOf())

    internal fun parseOpenAiLine(data: String, toolIds: MutableMap<Int, String>): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") return listOf(StreamChunk.Done)

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        if (root["error"] != null) throw upstreamStreamFailure()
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
            for ((position, item) in toolCalls.withIndex()) {
                val obj = item as? JsonObject ?: continue
                // OpenAI sends the ID on the first fragment only. ReplyBuffer keys by ID.
                val index = obj["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: position
                val suppliedId = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val id = suppliedId ?: toolIds[index] ?: "tool_index_$index"
                toolIds[index] = id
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
    fun parseResponsesLine(data: String): List<StreamChunk> = parseResponsesLine(data, mutableMapOf())

    internal fun parseResponsesLine(data: String, toolIds: MutableMap<Int, String>): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") return listOf(StreamChunk.Done)

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        val type = root["type"]?.jsonPrimitive?.contentOrNull
        if (root["error"] != null || type == "error" || type == "response.failed" || type == "response.incomplete") {
            throw upstreamStreamFailure()
        }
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
        return parseOpenAiLine(trimmed, toolIds)
    }

    fun parseAnthropicLine(data: String): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
        val type = root["type"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
        if (type == "error" || root["error"] != null) throw upstreamStreamFailure()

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
    fun parseAntigravityLine(data: String): List<StreamChunk> = parseAntigravityLine(data, mutableMapOf())

    internal fun parseAntigravityLine(data: String, toolIds: MutableMap<Int, String>): List<StreamChunk> {
        val trimmed = data.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed == "[DONE]") return listOf(StreamChunk.Done)

        val openAi = parseOpenAiLine(trimmed, toolIds)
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
        return ModelCatalogHelper.cleanModelList(
            arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                (obj["id"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
        )
    }
}

private inline fun safeProviderRequest(build: () -> Request): Request = try {
    build()
} catch (error: Exception) {
    throw safeNetworkFailure(error)
}

private fun OkHttpClient.forProviderStream(): OkHttpClient = newBuilder()
    .retryOnConnectionFailure(false)
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

@OptIn(ExperimentalCoroutinesApi::class)
private fun streamSse(
    client: OkHttpClient,
    request: Request,
    parse: (String, MutableMap<Int, String>) -> List<StreamChunk>,
): Flow<StreamChunk> = callbackFlow<StreamChunk> {
    val producer = this
    val toolIds = mutableMapOf<Int, String>()
    val call = try {
        client.newCall(request)
    } catch (error: Exception) {
        close(safeNetworkFailure(error))
        return@callbackFlow
    }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            // OkHttp also marks the call canceled on timeout. Closing twice is safe.
            producer.close(safeNetworkFailure(error))
        }

        override fun onResponse(call: Call, response: Response) {
            response.use { received ->
                if (!received.isSuccessful) {
                    producer.close(httpFailure(received))
                    return
                }
                val source = received.body?.source()
                if (source == null) {
                    producer.close(IOException("服务商返回空响应体。"))
                    return
                }

                try {
                    while (!call.isCanceled()) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        for (chunk in parse(data, toolIds)) {
                            // Wait on the OkHttp callback thread only. Collector cancellation
                            // cancels this channel and wakes a sender waiting for capacity.
                            if (producer.trySendBlocking(chunk).isFailure) return
                            if (chunk is StreamChunk.Done) {
                                producer.close()
                                return
                            }
                        }
                    }
                    producer.close(
                        ProviderTransportException(
                            category = ProviderErrorCategory.STREAM_INTERRUPTED,
                            message = "流式响应意外结束：未收到协议规定的结束标记。",
                        )
                    )
                } catch (error: Exception) {
                    producer.close(safeNetworkFailure(error))
                }
            }
        }
    })
    awaitClose { call.cancel() }
}.buffer(capacity = 32)

private fun Request.Builder.applyCustomHeaders(raw: String): Request.Builder {
    for ((k, v) in EndpointResolver.parseCustomHeaders(raw)) {
        header(k, v)
    }
    return this
}

class OpenAiCompatibleTransport(
    client: OkHttpClient,
    private val antigravityMode: Boolean = false,
) {
    private val client = client.forProviderStream()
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
            put("messages", messagesJson)
            if (toolsJson != null && toolsJson.isNotEmpty() && !config.model.contains("reasoner", ignoreCase = true)) {
                put("tools", toolsJson)
                put("tool_choice", "auto")
            }
        }

        val request = safeProviderRequest {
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
            reqBuilder.build()
        }
        streamSse(client, request) { data, toolIds ->
            if (antigravityMode) SsePayloadParser.parseAntigravityLine(data, toolIds)
            else SsePayloadParser.parseOpenAiLine(data, toolIds)
        }.collect { emit(it) }
    }.flowOn(Dispatchers.IO)
}

class OpenAiResponsesTransport(
    client: OkHttpClient,
) {
    private val client = client.forProviderStream()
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
            put("input", inputArray)
        }

        val request = safeProviderRequest {
            val reqBuilder = Request.Builder()
                .url(endpoint)
                .header("Accept", "text/event-stream")
                .applyCustomHeaders(config.customHeaders)
                .post(payload.toString().toRequestBody(mediaType))

            if (config.apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${config.apiKey}")
            }
            reqBuilder.build()
        }
        streamSse(client, request, SsePayloadParser::parseResponsesLine).collect { emit(it) }
    }.flowOn(Dispatchers.IO)
}

class AnthropicTransport(
    client: OkHttpClient,
) {
    private val client = client.forProviderStream()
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

        val request = safeProviderRequest {
            Request.Builder()
                .url(endpoint)
                .header("Accept", "text/event-stream")
                .header("anthropic-version", "2023-06-01")
                .header("x-api-key", config.apiKey)
                .applyCustomHeaders(config.customHeaders)
                .post(payload.toString().toRequestBody(mediaType))
                .build()
        }
        streamSse(client, request) { data, _ -> SsePayloadParser.parseAnthropicLine(data) }.collect { emit(it) }
    }.flowOn(Dispatchers.IO)
}

class TransportRegistry(
    client: OkHttpClient = defaultOkHttpClient(),
) : AgentTransport {
    private val client = client.newBuilder()
        .retryOnConnectionFailure(false)
        .followSslRedirects(false)
        .build()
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
        if (config.baseUrl.isBlank()) {
            return@withContext Result.failure(IOException("请先填写接口地址。"))
        }
        try {
            val url = EndpointResolver.resolveModelsEndpoint(config.baseUrl)
            val req = safeProviderRequest {
                Request.Builder()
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
            }
            val models = client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) throw httpFailure(response)
                val parsed = SsePayloadParser.parseModelsList(response.body?.string().orEmpty())
                if (parsed.isEmpty()) {
                    throw ProviderTransportException(
                        category = ProviderErrorCategory.UPSTREAM,
                        message = "接口已响应，但未返回可识别的模型列表。",
                    )
                }
                parsed
            }
            Result.success(models)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(safeNetworkFailure(error))
        }
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionProbeResult = withContext(Dispatchers.IO) {
        if (config.baseUrl.isBlank()) {
            return@withContext ConnectionProbeResult(
                ok = false,
                latencyMs = 0L,
                statusCode = 0,
                message = "请先填写接口地址。",
            )
        }
        val startMs = System.currentTimeMillis()
        try {
            val url = EndpointResolver.resolveModelsEndpoint(config.baseUrl)
            val request = safeProviderRequest {
                Request.Builder()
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
            }
            client.newCall(request).execute().use { response ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val models = if (response.isSuccessful) {
                    SsePayloadParser.parseModelsList(response.body?.string().orEmpty())
                } else {
                    emptyList()
                }
                val message = when {
                    response.isSuccessful && models.isNotEmpty() -> "连接正常 (${latency}ms)，发现 ${models.size} 个可用模型"
                    response.isSuccessful -> "接口可达 (${latency}ms)，但未返回可识别的模型列表"
                    response.code == 405 -> "接口可达 (${latency}ms)，但不支持 GET /models (HTTP 405)：请检查模型目录路径和协议"
                    else -> "${httpFailure(response).message} (${latency}ms)"
                }
                ConnectionProbeResult(
                    ok = response.isSuccessful,
                    latencyMs = latency,
                    statusCode = response.code,
                    discoveredModels = models,
                    message = message,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            ConnectionProbeResult(
                ok = false,
                latencyMs = latency,
                statusCode = 0,
                message = safeNetworkFailure(error).message ?: "网络连接失败。",
            )
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followSslRedirects(false)
            .build()
    }
}
