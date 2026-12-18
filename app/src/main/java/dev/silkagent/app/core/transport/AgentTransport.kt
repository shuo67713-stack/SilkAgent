package dev.silkagent.app.core.transport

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

/**
 * Pluggable transport contract for LLM providers, local engines, and future MCP / Agent bridges.
 */
interface AgentTransport {
    fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
    ): Flow<StreamChunk>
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
        val delta = first["delta"] as? JsonObject ?: return emptyList()

        val chunks = mutableListOf<StreamChunk>()
        val reasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
            ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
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
}

class OpenAiCompatibleTransport(
    private val client: OkHttpClient,
) : AgentTransport {

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    override fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
    ): Flow<StreamChunk> = flow {
        val endpoint = config.baseUrl.trimEnd('/') + "/chat/completions"
        val messagesJson = buildJsonArray {
            if (config.systemPrompt.isNotBlank()) {
                add(
                    buildJsonObject {
                        put("role", "system")
                        put("content", config.systemPrompt)
                    }
                )
            }
            for (msg in history) {
                if (msg.isError || msg.content.isBlank()) continue
                val role = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.SYSTEM -> "system"
                }
                add(
                    buildJsonObject {
                        put("role", role)
                        put("content", msg.content)
                    }
                )
            }
        }

        val payload = buildJsonObject {
            put("model", config.model)
            put("stream", true)
            if (!config.model.contains("reasoner", ignoreCase = true) && !config.model.startsWith("o3")) {
                put("temperature", config.temperature.toDouble())
            }
            put("messages", messagesJson)
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(mediaType))

        if (config.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey}")
        }

        val call = client.newCall(reqBuilder.build())
        call.execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(400).orEmpty()
                throw IOException("HTTP ${response.code}: ${errBody.ifBlank { response.message }}")
            }
            val source = response.body?.source() ?: throw IOException("Empty response body")
            while (currentCoroutineContext().isActive && !source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                val chunks = SsePayloadParser.parseOpenAiLine(data)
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
) : AgentTransport {

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    override fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
    ): Flow<StreamChunk> = flow {
        val endpoint = config.baseUrl.trimEnd('/') + "/messages"
        val messagesJson = buildJsonArray {
            for (msg in history) {
                if (msg.isError || msg.content.isBlank() || msg.role == MessageRole.SYSTEM) continue
                add(
                    buildJsonObject {
                        put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                        put("content", msg.content)
                    }
                )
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
            .post(payload.toString().toRequestBody(mediaType))
            .build()

        val call = client.newCall(request)
        call.execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(400).orEmpty()
                throw IOException("HTTP ${response.code}: ${errBody.ifBlank { response.message }}")
            }
            val source = response.body?.source() ?: throw IOException("Empty response body")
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
    client: OkHttpClient = defaultOkHttpClient(),
) : AgentTransport {
    private val openAi = OpenAiCompatibleTransport(client)
    private val anthropic = AnthropicTransport(client)

    override fun streamChat(
        config: ProviderConfig,
        history: List<ChatMessage>,
    ): Flow<StreamChunk> {
        return when (config.protocol) {
            ProviderProtocol.OPENAI_COMPATIBLE -> openAi.streamChat(config, history)
            ProviderProtocol.ANTHROPIC -> anthropic.streamChat(config, history)
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS) // Required for long-lived SSE streams
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
