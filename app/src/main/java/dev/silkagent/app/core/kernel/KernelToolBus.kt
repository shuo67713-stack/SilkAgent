package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.codex.WorkspaceFiles
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.privilege.PrivilegeBridge
import dev.silkagent.app.feature.agentx.IntegrationConfig
import dev.silkagent.app.feature.agentx.McpHttpClient
import dev.silkagent.app.feature.agentx.McpServerConfig
import dev.silkagent.app.feature.agentx.WebSearchClient
import dev.silkagent.app.feature.agentx.isMcpToolName
import dev.silkagent.app.feature.agentx.mcpToolName
import dev.silkagent.app.feature.agentx.subAgentToolSpec
import dev.silkagent.app.feature.agentx.toKernelToolSpec
import dev.silkagent.app.feature.agentx.webSearchToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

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
 * - Enforces permission mode (只读 / 请求批准 / 完全访问)
 * - Executes local tools (workspace_list/read/write, web_fetch, device_snapshot,
 *   shell_exec, task_add, memory_save)
 * - Scans local 127.0.0.1 AI engine ports in parallel
 */
class KernelToolBus(
    private val privilegeBridge: PrivilegeBridge,
    val workspaceDir: File? = null,
    private val httpClient: OkHttpClient = defaultFetchClient(),
) {

    /** 工作区 AGENTS.md 项目指令（不存在/为空返回 null），供系统提示拼装。 */
    fun readAgentsMd(): String? {
        val dir = workspaceDir ?: return null
        val file = WorkspaceFiles.resolve(dir, "AGENTS.md") ?: return null
        if (!file.isFile) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.trim().orEmpty()
        return text.takeIf { it.isNotEmpty() }?.take(8000)
    }
    private val json = Json { ignoreUnknownKeys = true }

    // MCP 工具缓存：activeTools 是同步组装，网络拉取在 refreshMcpTools 里做
    @Volatile
    private var mcpToolSpecs: List<KernelToolSpec> = emptyList()
    @Volatile
    private var mcpRoutes: Map<String, Pair<McpServerConfig, String>> = emptyMap()

    /** 拉取已配置 MCP 服务器的工具列表并缓存；配置为空直接清空，不报错。 */
    suspend fun refreshMcpTools(settings: AppSettings) {
        val servers = IntegrationConfig.parseMcpServers(settings.mcpServersJson)
            .filter { it.enabled }
        if (servers.isEmpty()) {
            mcpToolSpecs = emptyList()
            mcpRoutes = emptyMap()
            return
        }
        val specs = mutableListOf<KernelToolSpec>()
        val routes = mutableMapOf<String, Pair<McpServerConfig, String>>()
        for (server in servers) {
            val tools = McpHttpClient(server).listTools().getOrNull() ?: continue
            for (tool in tools) {
                specs += tool.toKernelToolSpec(server)
                routes[mcpToolName(server.id, tool.name)] = server to tool.name
            }
        }
        mcpToolSpecs = specs
        mcpRoutes = routes
    }

    fun mcpToolCount(): Int = mcpToolSpecs.size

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

        // SilkCode 工作区文件工具：核心功能，不挂插件开关；write 走审批三档闸门
        list += KernelToolSpec(
            name = "workspace_list",
            description = "列出 APP 工作区（filesDir/workspace）的文件树。改代码前先用它看项目结构。path 为空列全部，也可传子目录相对路径。",
            parametersJson = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("path", buildJsonObject {
                        put("type", "string")
                        put("description", "工作区相对子目录路径，可选，例如 src")
                    })
                })
            },
            isPrivileged = false,
        )
        list += KernelToolSpec(
            name = "workspace_read",
            description = "读取工作区内一个文本文件的完整内容（超 256KB 截断）。改文件前必须先读。",
            parametersJson = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("path", buildJsonObject {
                        put("type", "string")
                        put("description", "工作区相对路径，例如 src/Main.kt")
                    })
                })
                put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("path")) })
            },
            isPrivileged = false,
        )
        list += KernelToolSpec(
            name = "workspace_write",
            description = "在工作区内新建或覆盖一个文本文件（父目录自动建，单文件上限 1MB）。这是写操作：只读模式会被拒绝，请求批准模式需用户批准。写入后自动生成 unified diff 存到 .silkcode/last-change.patch，用户可在 Diff 页签审查。覆盖已有文件时请传完整新内容，不要传 diff。",
            parametersJson = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("path", buildJsonObject {
                        put("type", "string")
                        put("description", "工作区相对路径，例如 src/Main.kt")
                    })
                    put("content", buildJsonObject {
                        put("type", "string")
                        put("description", "文件完整文本内容")
                    })
                })
                put("required", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive("path"))
                    add(kotlinx.serialization.json.JsonPrimitive("content"))
                })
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

        // 联网搜索 + 子代理（核心工具，不挂插件开关）
        list += webSearchToolSpec()
        list += subAgentToolSpec()
        // MCP 工具（refreshMcpTools 缓存；未配置时为空）
        list += mcpToolSpecs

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

    fun isDeniedInMode(toolName: String, mode: AgentPermissionMode): Boolean =
        Companion.isDeniedInMode(toolName, mode)

    suspend fun executeTool(
        name: String,
        argumentsJson: String,
        settings: AppSettings,
        onAddTask: suspend (String) -> Unit,
        onAddMemory: suspend (String, String) -> Unit,
        onSubAgent: (suspend (title: String, prompt: String) -> String)? = null,
    ): String {
        val argsObj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
        return when (name) {
            "device_snapshot" -> {
                val snap = privilegeBridge.collectDeviceSnapshot()
                val priv = privilegeBridge.probeStatus(settings.privilegeMode)
                val ports = if (snap.openLocalPorts.isEmpty()) "无" else snap.openLocalPorts.joinToString(", ")
                "设备：${snap.modelName} | 系统：${snap.androidVersion} | 架构：${snap.abi} | 电量：${snap.batteryPercent}% | 内存：${snap.ramUsedMb}/${snap.ramTotalMb}MB | 可用存储：${String.format(Locale.US, "%.1f", snap.storageFreeGb)}GB | 权限通道：${priv.activeChannelLabel} | 本机开放端口：$ports"
            }

            "workspace_list" -> {
                val dir = workspaceDir
                if (dir == null) {
                    "工作区未初始化"
                } else {
                    val path = argsObj?.get("path")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    withContext(Dispatchers.IO) { WorkspaceFiles.listText(dir, path) }
                }
            }

            "workspace_read" -> {
                val dir = workspaceDir
                val path = argsObj?.get("path")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                when {
                    dir == null -> "工作区未初始化"
                    path.isEmpty() -> "缺少 path 参数"
                    else -> withContext(Dispatchers.IO) { WorkspaceFiles.readText(dir, path) }
                }
            }

            "workspace_write" -> {
                val dir = workspaceDir
                val path = argsObj?.get("path")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val content = argsObj?.get("content")?.jsonPrimitive?.contentOrNull
                when {
                    dir == null -> "工作区未初始化"
                    path.isEmpty() -> "缺少 path 参数"
                    content == null -> "缺少 content 参数"
                    else -> withContext(Dispatchers.IO) {
                        WorkspaceFiles.writeWithPatch(dir, path, content).message
                    }
                }
            }

            "web_search" -> {
                val query = argsObj?.get("query")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (query.isEmpty()) {
                    "缺少 query 参数"
                } else {
                    val client = WebSearchClient(IntegrationConfig.parseWebSearch(settings.webSearchJson))
                    client.search(query).fold(
                        onSuccess = { client.formatForModel(query, it) },
                        onFailure = { "联网搜索失败：${it.message ?: it.javaClass.simpleName}" },
                    )
                }
            }

            "subagent_run" -> {
                val prompt = argsObj?.get("prompt")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val title = argsObj?.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                when {
                    prompt.isEmpty() -> "缺少 prompt 参数"
                    onSubAgent == null -> "子代理未接线（无可用模型通道）"
                    else -> onSubAgent(title.ifBlank { "子任务" }, prompt)
                }
            }

            "web_fetch" -> {
                val url = argsObj?.get("url")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (url.isEmpty()) "缺少 url 参数" else fetchReadableWebPage(url)
            }

            "task_add" -> {
                val title = argsObj?.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) {
                    "缺少 title 参数"
                } else {
                    onAddTask(title)
                    "已将任务「$title」添加到当前会话的任务看板"
                }
            }

            "memory_save" -> {
                val content = argsObj?.get("content")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val title = argsObj?.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (content.isEmpty()) {
                    "缺少 content 参数"
                } else {
                    onAddMemory(title.ifBlank { content.take(16) }, content)
                    "已写入长期记忆：${title.ifBlank { content.take(24) }}"
                }
            }

            "shell_exec" -> {
                val cmd = argsObj?.get("command")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (cmd.isEmpty()) {
                    "缺少 command 参数"
                } else {
                    val res = privilegeBridge.executeCommand(cmd, settings.privilegeMode)
                    "[通道: ${res.usedChannel} | 退出码: ${res.exitCode} | ${res.durationMs}ms]\n${res.output.take(4000)}"
                }
            }

            else -> {
                if (isMcpToolName(name)) {
                    val route = mcpRoutes[name]
                        ?: return "MCP 工具 $name 未找到（服务器未配置或工具列表未刷新）"
                    val (server, toolName) = route
                    return McpHttpClient(server).callTool(toolName, argumentsJson).fold(
                        onSuccess = { r ->
                            if (r.isError) "MCP 工具返回错误：${r.contentText}" else r.contentText
                        },
                        onFailure = { "MCP 调用失败：${it.message ?: it.javaClass.simpleName}" },
                    )
                }
                val matchedCustom = settings.customPlugins.firstOrNull {
                    settings.enabledPlugins.contains(it.id) &&
                        pluginToolName(it.id, isCli = it.shellCommandTemplate.isNotBlank()) == name
                }
                if (matchedCustom != null) {
                    val inputVal = argsObj?.get("input")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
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
            val res = privilegeBridge.executeCommand(cmd, settings.privilegeMode)
            return "[插件 ${plugin.name} · ${res.usedChannel} · exit=${res.exitCode}]\n${res.output.take(4000)}"
        }
        if (plugin.endpointUrl.isNotBlank()) {
            return withContext(Dispatchers.IO) {
                runCatching {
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
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        val body = resp.body?.string()?.take(5000).orEmpty()
                        if (!resp.isSuccessful) "HTTP ${resp.code}: $body" else body.ifBlank { "调用成功（空响应）" }
                    }
                }.getOrElse { t -> "插件请求异常：${t.message ?: t.javaClass.simpleName}" }
            }
        }
        return "插件 ${plugin.name} 未声明可执行端点"
    }

    fun pluginToolName(pluginId: String, isCli: Boolean = false): String =
        Companion.pluginToolName(pluginId, isCli)

    suspend fun fetchReadableWebPage(rawUrl: String): String = withContext(Dispatchers.IO) {
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "SilkAgent/0.5 (Android)")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use "抓取失败：HTTP ${resp.code} ${resp.message}"
                }
                val html = resp.body?.string()?.take(180_000).orEmpty()
                val text = stripHtmlToReadableText(html)
                if (text.isBlank()) "网页可访问，但未提取到可读文本" else text.take(5500)
            }
        }.getOrElse { t ->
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

        /** 写类工具：改设备/文件/记忆/任务，或执行命令。读类工具不在此列。 */
        fun isWriteTool(toolName: String): Boolean =
            toolName == "workspace_write" ||
                toolName == "shell_exec" ||
                toolName == "task_add" ||
                toolName == "memory_save" ||
                toolName.startsWith("plugin_cli_") ||
                toolName.startsWith("mcp_") ||
                toolName == "subagent_run"

        /** 只读模式直接拒绝写类工具（不弹审批卡）；其余模式不拒绝。 */
        fun isDeniedInMode(toolName: String, mode: AgentPermissionMode): Boolean =
            mode == AgentPermissionMode.READ_ONLY && isWriteTool(toolName)

        /** 请求批准模式对写类工具弹审批卡；只读已拒绝、完全访问不拦截。 */
        fun requiresUserApproval(toolName: String, mode: AgentPermissionMode): Boolean =
            mode == AgentPermissionMode.REQUIRE_APPROVAL && isWriteTool(toolName)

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
