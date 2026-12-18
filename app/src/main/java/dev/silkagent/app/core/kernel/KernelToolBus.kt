package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.privilege.PrivilegeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.suspendCancellableCoroutine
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
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.Reader
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LocalPortService(
    val port: Int,
    val label: String,
    val suggestedUrl: String,
)

data class KernelToolSpec(
    val name: String,
    val description: String,
    val parametersJson: JsonObject,
    val isPrivileged: Boolean,
)

/**
 * Microkernel Agent Tool Bus:
 * - Builds dynamic tool schemas strictly from currently enabled plugins
 * - Enforces permission mode (标准模式 / 创造模式 / 完全权限)
 * - Executes local tools (web_fetch, device_snapshot, shell_exec, task_add, memory_save)
 * - Scans local 127.0.0.1 AI engine ports in parallel
 */
class KernelToolBus(
    private val privilegeBridge: PrivilegeBridge?,
    private val httpClient: OkHttpClient = defaultFetchClient(),
) {
    internal constructor(httpClient: OkHttpClient) : this(null, httpClient)

    private val json = Json { ignoreUnknownKeys = true }

    private fun bridge(): PrivilegeBridge = requireNotNull(privilegeBridge) {
        "此工具执行需要 PrivilegeBridge"
    }

    fun activeTools(settings: AppSettings): List<KernelToolSpec> {
        val enabled = settings.enabledPlugins
        val list = mutableListOf<KernelToolSpec>()

        list += KernelToolSpec(
            name = "device_snapshot",
            description = "获取当前安卓设备的型号、系统版本、电量、内存占用、可用存储和本机开放 AI 端口。",
            parametersJson = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {})
            },
            isPrivileged = false,
        )

        if (enabled.contains(PluginIds.WEB_FETCH)) {
            list += KernelToolSpec(
                name = "web_fetch",
                description = "抓取并提取指定 HTTP/HTTPS 网页的可读正文内容（自动去脚本和标签）。",
                parametersJson = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("url", buildJsonObject {
                            put("type", "string")
                            put("description", "完整的网页地址，例如 https://example.com")
                        })
                    })
                    put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("url")) })
                },
                isPrivileged = false,
            )
        }

        if (enabled.contains(PluginIds.KANBAN)) {
            list += KernelToolSpec(
                name = "task_add",
                description = "在当前会话的任务看板中新增一条待办任务。",
                parametersJson = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("title", buildJsonObject {
                            put("type", "string")
                            put("description", "任务标题")
                        })
                    })
                    put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("title")) })
                },
                isPrivileged = false,
            )
        }

        if (enabled.contains(PluginIds.MEMORY_VAULT)) {
            list += KernelToolSpec(
                name = "memory_save",
                description = "将重要事实、用户偏好或项目约定写入本地长期记忆库。",
                parametersJson = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("title", buildJsonObject {
                            put("type", "string")
                            put("description", "简短标题")
                        })
                        put("content", buildJsonObject {
                            put("type", "string")
                            put("description", "记忆正文")
                        })
                    })
                    put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("content")) })
                },
                isPrivileged = false,
            )
        }

        if (enabled.contains(PluginIds.PRIVILEGE_SHELL)) {
            list += KernelToolSpec(
                name = "shell_exec",
                description = "在本机通过 Root / Shizuku / 普通终端执行一条 Shell 命令并返回输出。",
                parametersJson = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("command", buildJsonObject {
                            put("type", "string")
                            put("description", "要执行的 Shell 命令")
                        })
                    })
                    put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("command")) })
                },
                isPrivileged = true,
            )
        }

        // Dynamically mount installed community/custom HTTP & CLI tools!
        for (custom in settings.customPlugins) {
            if (!enabled.contains(custom.id)) continue
            val hasHttp = custom.endpointUrl.isNotBlank()
            val hasShell = custom.shellCommandTemplate.isNotBlank()
            if (!hasHttp && !hasShell) continue
            val toolName = pluginToolName(custom.id, isCli = hasShell)
            list += KernelToolSpec(
                name = toolName,
                description = "[扩展插件 ${custom.name}] ${custom.description}".take(240),
                parametersJson = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("input", buildJsonObject {
                            put("type", "string")
                            put("description", "传给插件的参数或查询内容")
                        })
                    })
                },
                isPrivileged = hasShell,
            )
        }

        return list
    }

    fun toOpenAiToolsJson(settings: AppSettings): JsonArray {
        val specs = activeTools(settings)
        return buildJsonArray {
            for (spec in specs) {
                add(
                    buildJsonObject {
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", spec.name)
                            put("description", spec.description)
                            put("parameters", spec.parametersJson)
                        })
                    }
                )
            }
        }
    }

    fun requiresUserApproval(toolName: String, mode: AgentPermissionMode): Boolean =
        Companion.requiresUserApproval(toolName, mode)

    suspend fun executeTool(
        name: String,
        argumentsJson: String,
        settings: AppSettings,
        onAddTask: suspend (String) -> Unit,
        onAddMemory: suspend (String, String) -> Unit,
        approvalGranted: Boolean = false,
    ): String {
        if (activeTools(settings).none { it.name == name }) {
            return "工具未启用或未注册，已拒绝执行：$name"
        }
        if (requiresUserApproval(name, settings.permissionMode) && !approvalGranted) {
            return "该工具需要用户批准，当前调用未获批准：$name"
        }
        val argsObj = runCatching { json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull()
            ?: return "工具参数格式无效，未执行"
        if (argsObj.values.any { it !is kotlinx.serialization.json.JsonPrimitive || !it.isString }) {
            return "工具参数必须是字符串，未执行"
        }
        return when (name) {
            "device_snapshot" -> {
                val snap = bridge().collectDeviceSnapshot()
                val priv = bridge().probeStatus(settings.privilegeMode)
                val ports = if (snap.openLocalPorts.isEmpty()) "无" else snap.openLocalPorts.joinToString(", ")
                "设备：${snap.modelName} | 系统：${snap.androidVersion} | 架构：${snap.abi} | 电量：${snap.batteryPercent}% | 内存：${snap.ramUsedMb}/${snap.ramTotalMb}MB | 可用存储：${String.format(Locale.US, "%.1f", snap.storageFreeGb)}GB | 权限通道：${priv.activeChannelLabel} | 本机开放端口：$ports"
            }

            "web_fetch" -> {
                val url = argsObj.get("url")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (url.isEmpty()) "缺少 url 参数" else fetchReadableWebPage(url)
            }

            "task_add" -> {
                val title = argsObj.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) {
                    "缺少 title 参数"
                } else {
                    onAddTask(title)
                    "已将任务「$title」添加到当前会话的任务看板"
                }
            }

            "memory_save" -> {
                val content = argsObj.get("content")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val title = argsObj.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (content.isEmpty()) {
                    "缺少 content 参数"
                } else {
                    onAddMemory(title.ifBlank { content.take(16) }, content)
                    "已写入长期记忆：${title.ifBlank { content.take(24) }}"
                }
            }

            "shell_exec" -> {
                val cmd = argsObj.get("command")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (cmd.isEmpty()) {
                    "缺少 command 参数"
                } else {
                    val res = bridge().executeCommand(cmd, settings.privilegeMode)
                    "[通道: ${res.usedChannel} | 退出码: ${res.exitCode} | ${res.durationMs}ms]\n${res.output.take(4000)}"
                }
            }

            else -> {
                val matchedCustom = settings.customPlugins.firstOrNull {
                    settings.enabledPlugins.contains(it.id) &&
                        pluginToolName(it.id, isCli = it.shellCommandTemplate.isNotBlank()) == name
                }
                if (matchedCustom != null) {
                    val inputVal = argsObj.get("input")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    executeCustomPluginTool(matchedCustom, inputVal, settings)
                } else {
                    "未注册的工具：$name"
                }
            }
        }
    }

    private suspend fun executeCustomPluginTool(
        plugin: dev.silkagent.app.core.model.CustomPluginSpec,
        input: String,
        settings: AppSettings,
    ): String {
        if (plugin.shellCommandTemplate.isNotBlank()) {
            val safeInput = input.replace("\"", "\\\"").replace("`", "")
            val cmd = plugin.shellCommandTemplate.replace("{{input}}", safeInput)
            val res = bridge().executeCommand(cmd, settings.privilegeMode)
            return "[插件 ${plugin.name} · ${res.usedChannel} · exit=${res.exitCode}]\n${res.output.take(4000)}"
        }
        if (plugin.endpointUrl.isNotBlank()) {
            return try {
                withContext(Dispatchers.IO) {
                    val encoded = URLEncoder.encode(input, "UTF-8")
                    val resolvedUrl = if (plugin.endpointUrl.contains("{{input}}")) {
                        plugin.endpointUrl.replace("{{input}}", encoded)
                    } else if (plugin.httpMethod.equals("GET", ignoreCase = true) && input.isNotBlank()) {
                        val sep = if (plugin.endpointUrl.contains("?")) "&" else "?"
                        "${plugin.endpointUrl}${sep}q=$encoded"
                    } else {
                        plugin.endpointUrl
                    }
                    val reqBuilder = Request.Builder()
                        .url(resolvedUrl)
                        .header("User-Agent", "SilkAgent/0.6 (Android)")
                    if (plugin.httpMethod.equals("POST", ignoreCase = true)) {
                        val payload = buildJsonObject { put("input", input) }.toString()
                        reqBuilder.post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    } else {
                        reqBuilder.get()
                    }
                    httpClient.newCall(reqBuilder.build()).awaitMappedResponse { resp ->
                        val body = resp.body?.charStream()?.use { it.readBounded(5000) }.orEmpty()
                        if (!resp.isSuccessful) "HTTP ${resp.code}: $body" else body.ifBlank { "调用成功（空响应）" }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                "插件请求异常：${t.message ?: t.javaClass.simpleName}"
            }
        }
        return "插件 ${plugin.name} 未声明可执行端点"
    }

    fun pluginToolName(pluginId: String, isCli: Boolean = false): String =
        Companion.pluginToolName(pluginId, isCli)

    suspend fun fetchReadableWebPage(rawUrl: String): String = withContext(Dispatchers.IO) {
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "SilkAgent/0.5 (Android)")
                .get()
                .build()
            httpClient.newCall(req).awaitMappedResponse { resp ->
                if (!resp.isSuccessful) {
                    "抓取失败：HTTP ${resp.code} ${resp.message}"
                } else {
                    val html = resp.body?.charStream()?.use { it.readBounded(180_000) }.orEmpty()
                    val text = stripHtmlToReadableText(html)
                    if (text.isBlank()) "网页可访问，但未提取到可读文本" else text.take(5500)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            "网页抓取异常：${t.message ?: t.javaClass.simpleName}"
        }
    }

    suspend fun scanLocalAiPorts(): List<LocalPortService> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            Triple(8787, "反重力 / Antigravity 网关", "http://127.0.0.1:8787/v1"),
            Triple(8080, "DSH / 本地代理网关", "http://127.0.0.1:8080/v1"),
            Triple(11434, "Ollama 本地推理", "http://127.0.0.1:11434/v1"),
            Triple(1234, "LM Studio / 本地 API", "http://127.0.0.1:1234/v1"),
            Triple(3000, "本地 Web / Agent 服务", "http://127.0.0.1:3000/v1"),
            Triple(3001, "DSH / 扩展服务", "http://127.0.0.1:3001/v1"),
            Triple(5000, "本地推理服务 (5000)", "http://127.0.0.1:5000/v1"),
            Triple(18789, "本地桥接网关 (18789)", "http://127.0.0.1:18789/v1"),
        )
        candidates.map { (port, label, url) ->
            async {
                val alive = runCatching {
                    Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 220) }
                    true
                }.getOrDefault(false)
                if (alive) LocalPortService(port, label, url) else null
            }
        }.awaitAll().filterNotNull()
    }

    companion object {
        fun pluginToolName(pluginId: String, isCli: Boolean = false): String {
            val clean = pluginId.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]"), "_").take(42)
            return if (isCli) "plugin_cli_$clean" else "plugin_http_$clean"
        }

        fun requiresUserApproval(toolName: String, mode: AgentPermissionMode): Boolean {
            val privileged = toolName == "shell_exec" || toolName.startsWith("plugin_cli_")
            return when (mode) {
                AgentPermissionMode.FULL -> false
                AgentPermissionMode.CREATOR -> privileged
                AgentPermissionMode.STANDARD -> true
            }
        }

        private val SCRIPT_STYLE_REGEX = Regex("<(script|style|noscript|svg)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
        private val TAG_REGEX = Regex("<[^>]+>")
        private val WHITESPACE_REGEX = Regex("[ \\t\\x0B\\f\\r]+")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

        fun stripHtmlToReadableText(html: String): String {
            val noScripts = SCRIPT_STYLE_REGEX.replace(html, "\n")
            val noTags = TAG_REGEX.replace(noScripts, "\n")
            val unescaped = noTags
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
            val normalized = WHITESPACE_REGEX.replace(unescaped, " ")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            return MULTI_NEWLINE_REGEX.replace(normalized, "\n\n").trim()
        }

        fun defaultFetchClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

private suspend fun <T> Call.awaitMappedResponse(transform: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val call = this
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) runCatching { continuation.resumeWithException(e) }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val value = response.use(transform)
                    if (continuation.isActive) runCatching { continuation.resume(value) }
                } catch (t: Throwable) {
                    if (continuation.isActive) runCatching { continuation.resumeWithException(t) }
                }
            }
        })
    }

private fun Reader.readBounded(maxChars: Int): String {
    val output = StringBuilder(minOf(maxChars, 8192))
    val buffer = CharArray(8192)
    while (output.length < maxChars) {
        val count = read(buffer, 0, minOf(buffer.size, maxChars - output.length))
        if (count < 0) break
        output.append(buffer, 0, count)
    }
    return output.toString()
}
