package dev.silkagent.app.feature.agentx

import dev.silkagent.app.core.kernel.KernelToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * MCP 客户端：Streamable HTTP 传输（JSON-RPC 2.0 over HTTP POST）。
 *
 * 实现：initialize（捕获 Mcp-Session-Id）-> notifications/initialized ->
 * tools/list -> tools/call。响应兼容纯 JSON 与 SSE（text/event-stream）两种回包。
 * 不实现：stdio 传输（安卓无子进程生态）、resources/prompts、服务端主动推送
 * （GET 长连接）、OAuth 授权流——需要鉴权的服务器由用户自填 header（如 Bearer）。
 *
 * 整合点：
 * 1. 设置里新增 MCP 服务器列表（用户自填 URL + header，存 DataStore；
 *    header 值可能含 Token，按 Key 同级对待：不进日志、不进源码）。
 *    数据类用 [McpServerConfig]，序列化由整合者在 SettingsStore 侧加。
 * 2. KernelToolBus.activeTools：对每个 enabled 服务器调 listTools()（需缓存，
 *    不要每次组装工具都发网络请求），用 [McpTool.toKernelToolSpec] 转成工具规格。
 * 3. KernelToolBus.executeTool：name 以 "mcp_" 开头时路由到对应
 *    [McpHttpClient.callTool]，argumentsJson 解析成 JsonObject 传入。
 * 4. 审批：MCP 工具副作用未知，整合者须把 isWriteTool 加上
 *    `toolName.startsWith("mcp_")`，让它走只读拒绝/请求批准闸门。
 *    本文件只提供 [isMcpToolName] 判定，不改现有文件。
 * 5. /mcp 斜杠命令列服务器与工具状态。
 *
 * JSON-RPC 编解码纯逻辑可单测（SkillsAndMcpTest）。
 */

data class McpServerConfig(
    val id: String,
    val name: String,
    /** MCP Streamable HTTP 端点，如 https://example.com/mcp。用户自填，不内置。 */
    val url: String,
    /** 额外请求头（用户自填，可能含鉴权 Token，不要打日志）。 */
    val headers: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
)

data class McpTool(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
)

data class McpCallResult(
    val contentText: String,
    val isError: Boolean,
)

/** 工具名加服务器前缀，避免多服务器同名冲突：mcp_<serverId>_<tool>。 */
fun mcpToolName(serverId: String, toolName: String): String {
    val cleanServer = serverId.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]"), "_").take(24)
    val cleanTool = toolName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]"), "_").take(40)
    return "mcp_${cleanServer}_$cleanTool"
}

fun isMcpToolName(toolName: String): Boolean = toolName.startsWith("mcp_")

fun McpTool.toKernelToolSpec(server: McpServerConfig): KernelToolSpec = KernelToolSpec(
    name = mcpToolName(server.id, name),
    description = "[MCP ${server.name}] $description".take(400),
    parametersJson = inputSchema,
    // 副作用未知，按特权对待，配合 isWriteTool 的 mcp_ 前缀走审批闸门
    isPrivileged = true,
)

object McpJsonRpc {
    private val json = Json { ignoreUnknownKeys = true }

    const val PROTOCOL_VERSION = "2025-03-26"

    fun buildRequest(id: Long, method: String, params: JsonObject): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }.toString()

    fun buildNotification(method: String, params: JsonObject = buildJsonObject {}): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
            put("params", params)
        }.toString()

    fun initializeParams(clientName: String = "SilkCode", clientVersion: String = "0.2.0"): JsonObject =
        buildJsonObject {
            put("protocolVersion", PROTOCOL_VERSION)
            put("capabilities", buildJsonObject {})
            put("clientInfo", buildJsonObject {
                put("name", clientName)
                put("version", clientVersion)
            })
        }

    /**
     * 解析响应体：可能是单个 JSON 对象，也可能是 SSE 流（多行 data:）。
     * 返回 result 对象；error 时抛 [McpException]；无有效响应返回 null。
     */
    fun parseResult(body: String): JsonObject? {
        val candidates = extractJsonPayloads(body)
        var lastResult: JsonObject? = null
        for (payload in candidates) {
            val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: continue
            val error = root["error"] as? JsonObject
            if (error != null) {
                val code = error["code"]?.jsonPrimitive?.contentOrNull ?: "?"
                val message = error["message"]?.jsonPrimitive?.contentOrNull ?: "未知错误"
                throw McpException("MCP 错误 $code：$message")
            }
            val result = root["result"] as? JsonObject
            if (result != null) lastResult = result
        }
        return lastResult
    }

    /** 从纯 JSON 或 SSE 文本里抽出 JSON 载荷列表。 */
    fun extractJsonPayloads(body: String): List<String> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("{")) return listOf(trimmed)
        val payloads = mutableListOf<String>()
        for (line in trimmed.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("data:")) {
                val data = t.removePrefix("data:").trim()
                if (data.isNotEmpty() && data != "[DONE]") payloads += data
            }
        }
        return payloads
    }

    fun parseToolsList(result: JsonObject): List<McpTool> {
        val tools = result["tools"] as? JsonArray ?: return emptyList()
        return tools.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            McpTool(
                name = name,
                description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                inputSchema = (obj["inputSchema"] as? JsonObject) ?: buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {})
                },
            )
        }
    }

    /** tools/call 结果：拼接 content 里 type=text 的文本；isError 透传。 */
    fun parseCallResult(result: JsonObject): McpCallResult {
        val isError = result["isError"]?.jsonPrimitive?.contentOrNull == "true"
        val content = result["content"] as? JsonArray
        val text = buildString {
            if (content != null) {
                for (elem in content) {
                    val obj = elem as? JsonObject ?: continue
                    when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                        "text" -> appendLine(obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                        else -> appendLine("[${obj["type"]?.jsonPrimitive?.contentOrNull ?: "未知"} 内容，已省略]")
                    }
                }
            }
        }.trim()
        return McpCallResult(
            contentText = text.ifBlank { if (isError) "MCP 工具返回错误（无文本）" else "（无文本输出）" },
            isError = isError,
        )
    }
}

class McpException(message: String) : Exception(message)

class McpHttpClient(
    private val config: McpServerConfig,
    private val httpClient: OkHttpClient = defaultClient(),
) {
    private val nextId = AtomicLong(1)

    @Volatile
    private var sessionId: String? = null

    @Volatile
    private var initialized: Boolean = false

    /** initialize + notifications/initialized。重复调用直接返回成功。 */
    suspend fun initialize(): Result<Unit> = withContext(Dispatchers.IO) {
        if (initialized) return@withContext Result.success(Unit)
        runCatching {
            val result = post(
                McpJsonRpc.buildRequest(nextId.getAndIncrement(), "initialize", McpJsonRpc.initializeParams()),
            )
            check(result != null) { "initialize 无响应" }
            // 通知无响应体要求，失败不阻断（部分服务器不接受通知也照常工作）
            runCatching { post(McpJsonRpc.buildNotification("notifications/initialized"), expectResult = false) }
            initialized = true
        }
    }

    suspend fun listTools(): Result<List<McpTool>> = withContext(Dispatchers.IO) {
        runCatching {
            initialize().getOrThrow()
            val result = post(
                McpJsonRpc.buildRequest(nextId.getAndIncrement(), "tools/list", buildJsonObject {}),
            ) ?: error("tools/list 无响应")
            McpJsonRpc.parseToolsList(result)
        }
    }

    suspend fun callTool(toolName: String, arguments: JsonObject): Result<McpCallResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                initialize().getOrThrow()
                val params = buildJsonObject {
                    put("name", toolName)
                    put("arguments", arguments)
                }
                val result = post(
                    McpJsonRpc.buildRequest(nextId.getAndIncrement(), "tools/call", params),
                ) ?: error("tools/call 无响应")
                McpJsonRpc.parseCallResult(result)
            }
        }

    /** 便捷重载：arguments 传 JSON 字符串（KernelToolBus 的 argumentsJson 直通）。 */
    suspend fun callTool(toolName: String, argumentsJson: String): Result<McpCallResult> {
        val args = runCatching {
            Json { ignoreUnknownKeys = true }.parseToJsonElement(argumentsJson).jsonObject
        }.getOrElse { buildJsonObject {} }
        return callTool(toolName, args)
    }

    private fun post(body: String, expectResult: Boolean = true): JsonObject? {
        require(config.url.startsWith("http://") || config.url.startsWith("https://")) {
            "MCP 服务器 URL 必须以 http:// 或 https:// 开头"
        }
        val builder = Request.Builder()
            .url(config.url)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .header("MCP-Protocol-Version", McpJsonRpc.PROTOCOL_VERSION)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
        sessionId?.let { builder.header("Mcp-Session-Id", it) }
        for ((k, v) in config.headers) {
            if (k.isNotBlank()) builder.header(k, v)
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            resp.header("Mcp-Session-Id")?.let { sessionId = it }
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                // 202 Accepted 是通知的正常回包
                if (resp.code == 202 && !expectResult) return null
                throw McpException("MCP HTTP ${resp.code} ${resp.message}：${text.take(300)}")
            }
            if (!expectResult) return null
            return McpJsonRpc.parseResult(text)
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
