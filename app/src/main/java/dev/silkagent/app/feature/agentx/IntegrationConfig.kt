package dev.silkagent.app.feature.agentx

import dev.silkagent.app.feature.platform.AutomationRepeat
import dev.silkagent.app.feature.platform.AutomationTask
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * v1.0 整合层配置编解码：MCP 服务器 / 联网搜索 / 自动化任务以简单 JSON
 * 字符串存进 AppSettings（DataStore）。解析失败一律回落空配置，不崩溃。
 * 凭据字段（header、apiKey、配对码）只存本机，不打日志。
 */
object IntegrationConfig {

    private val json = Json { ignoreUnknownKeys = true }

    // ---------- MCP 服务器列表 ----------

    fun parseMcpServers(raw: String): List<McpServerConfig> {
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
            ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (url.isEmpty()) return@mapNotNull null
            val headers = obj["headers"]?.let { h ->
                runCatching {
                    h.jsonObject.entries.associate { (k, v) ->
                        k to (v.jsonPrimitive.contentOrNull ?: "")
                    }
                }.getOrNull()
            } ?: emptyMap()
            McpServerConfig(
                id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "mcp${url.hashCode()}",
                name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "MCP 服务器",
                url = url,
                headers = headers,
                enabled = obj["enabled"]?.jsonPrimitive?.contentOrNull != "false",
            )
        }
    }

    fun encodeMcpServers(servers: List<McpServerConfig>): String = buildJsonArray {
        for (s in servers) {
            add(buildJsonObject {
                put("id", s.id)
                put("name", s.name)
                put("url", s.url)
                put("enabled", s.enabled.toString())
                put("headers", buildJsonObject {
                    for ((k, v) in s.headers) put(k, v)
                })
            })
        }
    }.toString()

    // ---------- 联网搜索 ----------

    fun parseWebSearch(raw: String): WebSearchConfig {
        if (raw.isBlank()) return WebSearchConfig()
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return WebSearchConfig()
        val mode = obj["mode"]?.jsonPrimitive?.contentOrNull
            ?.let { runCatching { WebSearchMode.valueOf(it) }.getOrNull() }
            ?: WebSearchMode.DUCKDUCKGO_HTML
        return WebSearchConfig(
            mode = mode,
            endpointUrl = obj["endpointUrl"]?.jsonPrimitive?.contentOrNull ?: "",
            apiKey = obj["apiKey"]?.jsonPrimitive?.contentOrNull ?: "",
            maxResults = obj["maxResults"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 10) ?: 6,
        )
    }

    fun encodeWebSearch(config: WebSearchConfig): String = buildJsonObject {
        put("mode", config.mode.name)
        put("endpointUrl", config.endpointUrl)
        put("apiKey", config.apiKey)
        put("maxResults", config.maxResults)
    }.toString()

    // ---------- 自动化任务 ----------

    fun parseAutomations(raw: String): List<AutomationTask> {
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
            ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            AutomationTask(
                id = id,
                title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "",
                prompt = obj["prompt"]?.jsonPrimitive?.contentOrNull ?: "",
                enabled = obj["enabled"]?.jsonPrimitive?.contentOrNull != "false",
                repeat = obj["repeat"]?.jsonPrimitive?.contentOrNull
                    ?.let { runCatching { AutomationRepeat.valueOf(it) }.getOrNull() }
                    ?: AutomationRepeat.DAILY,
                hour = obj["hour"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 23) ?: 9,
                minute = obj["minute"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 59) ?: 0,
                weekdays = obj["weekdays"]?.let { w ->
                    runCatching {
                        w.jsonArray.mapNotNull { it.jsonPrimitive.intOrNull }.toSet()
                    }.getOrNull()
                } ?: emptySet(),
                intervalMinutes = obj["intervalMinutes"]?.jsonPrimitive?.longOrNull ?: 60,
                scheduledAtMillis = obj["scheduledAtMillis"]?.jsonPrimitive?.longOrNull ?: 0,
                createdAtMillis = obj["createdAtMillis"]?.jsonPrimitive?.longOrNull ?: 0,
                lastRunAtMillis = obj["lastRunAtMillis"]?.jsonPrimitive?.longOrNull,
            )
        }
    }

    fun encodeAutomations(tasks: List<AutomationTask>): String = buildJsonArray {
        for (t in tasks) {
            add(buildJsonObject {
                put("id", t.id)
                put("title", t.title)
                put("prompt", t.prompt)
                put("enabled", t.enabled.toString())
                put("repeat", t.repeat.name)
                put("hour", t.hour)
                put("minute", t.minute)
                put("weekdays", buildJsonArray { for (d in t.weekdays) add(d) })
                put("intervalMinutes", t.intervalMinutes)
                put("scheduledAtMillis", t.scheduledAtMillis)
                put("createdAtMillis", t.createdAtMillis)
                t.lastRunAtMillis?.let { put("lastRunAtMillis", it) }
            })
        }
    }.toString()
}
