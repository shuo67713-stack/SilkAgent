package dev.silkagent.app.feature.agentx

import dev.silkagent.app.core.kernel.KernelToolSpec
import kotlinx.coroutines.Dispatchers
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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 联网搜索工具（web_search）：补现有 web_fetch「只抓已知网址」的缺口。
 *
 * 三种模式，诚实标注能力边界：
 * - USER_ENDPOINT：用户自填搜索 API 端点（POST {"query":..,"max_results":..}，
 *   期望返回 {"results":[{"title","url","snippet"}]} 或 Tavily 风格同名字段；
 *   apiKey 非空时以 Authorization: Bearer 发送）。效果取决于用户自己的服务。
 * - DUCKDUCKGO_INSTANT：DuckDuckGo Instant Answer 公开接口，免 Key，
 *   但只回即时答案/相关主题，不是完整网页搜索结果，中文覆盖弱。
 * - DUCKDUCKGO_HTML：抓 html.duckduckgo.com 结果页解析，免 Key、结果较全，
 *   但属页面抓取，可能被限流/验证码挡住，稳定性不保证（best-effort）。
 * 出厂不内置任何搜索 Key。默认模式 DUCKDUCKGO_HTML，用户可在设置切换。
 *
 * 整合点：
 * 1. 设置新增 WebSearchConfig 字段（模式/端点/Key），存 DataStore。
 * 2. KernelToolBus.activeTools 加 [webSearchToolSpec]（读类工具，不进 isWriteTool）；
 *    executeTool 的 "web_search" 分支调 [WebSearchClient.search]，
 *    用 [WebSearchClient.formatForModel] 转文本回给模型，
 *    模型再用现有 web_fetch 抓具体页面正文。
 * 3. /search <关键词> 斜杠命令走同一 client，结果渲染进会话。
 *
 * 解析部分纯逻辑可单测（SearchParserTest）。
 */

enum class WebSearchMode {
    USER_ENDPOINT,
    DUCKDUCKGO_INSTANT,
    DUCKDUCKGO_HTML,
}

data class WebSearchConfig(
    val mode: WebSearchMode = WebSearchMode.DUCKDUCKGO_HTML,
    /** USER_ENDPOINT 模式的端点 URL，用户自填。 */
    val endpointUrl: String = "",
    /** USER_ENDPOINT 模式的 Key，用户自填，不内置、不打日志。 */
    val apiKey: String = "",
    val maxResults: Int = 6,
)

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String = "",
)

fun webSearchToolSpec(): KernelToolSpec = KernelToolSpec(
    name = "web_search",
    description = "联网搜索关键词，返回标题/链接/摘要列表。需要正文时再用 web_fetch 抓具体链接。" +
        "查最新信息、文档、报错解法时先用它。",
    parametersJson = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("query", buildJsonObject {
                put("type", "string")
                put("description", "搜索关键词")
            })
        })
        put("required", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("query"))
        })
    },
    isPrivileged = false,
)

object WebSearchParsers {
    private val json = Json { ignoreUnknownKeys = true }

    /** 通用 JSON 搜索结果：results/items/data 数组，字段 title/url|link/snippet|content|description。 */
    fun parseGenericJson(body: String, maxResults: Int): List<WebSearchResult> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return emptyList()
        val array = (root["results"] as? JsonArray)
            ?: (root["items"] as? JsonArray)
            ?: (root["data"] as? JsonArray)
            ?: return emptyList()
        return array.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val url = (obj["url"] ?: obj["link"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank() || url.isBlank()) return@mapNotNull null
            val snippet = (obj["snippet"] ?: obj["content"] ?: obj["description"])
                ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            WebSearchResult(title = title, url = url, snippet = snippet.take(400))
        }.take(maxResults)
    }

    /** DuckDuckGo Instant Answer：Abstract + RelatedTopics。 */
    fun parseDuckInstant(body: String, maxResults: Int): List<WebSearchResult> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return emptyList()
        val results = mutableListOf<WebSearchResult>()
        val abstractText = root["AbstractText"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val abstractUrl = root["AbstractURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val heading = root["Heading"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (abstractText.isNotBlank()) {
            results += WebSearchResult(
                title = heading.ifBlank { "即时答案" },
                url = abstractUrl,
                snippet = abstractText.take(400),
            )
        }
        val topics = root["RelatedTopics"] as? JsonArray
        if (topics != null) {
            for (elem in topics) {
                if (results.size >= maxResults) break
                val obj = elem as? JsonObject ?: continue
                val text = obj["Text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val url = obj["FirstURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (text.isBlank()) continue
                results += WebSearchResult(
                    title = text.substringBefore(" - ").take(80),
                    url = url,
                    snippet = text.take(400),
                )
            }
        }
        return results.take(maxResults)
    }

    private val RESULT_LINK = Regex(
        """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val RESULT_SNIPPET = Regex(
        """<a[^>]*class="result__snippet"[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val TAG = Regex("<[^>]+>")

    /** DuckDuckGo HTML 结果页解析（best-effort，页面改版即失效）。 */
    fun parseDuckHtml(html: String, maxResults: Int): List<WebSearchResult> {
        val snippets = RESULT_SNIPPET.findAll(html)
            .map { cleanHtmlText(it.groupValues[1]) }
            .toList()
        return RESULT_LINK.findAll(html).mapIndexedNotNull { index, match ->
            val title = cleanHtmlText(match.groupValues[2])
            val url = decodeDuckRedirect(match.groupValues[1])
            if (title.isBlank() || url.isBlank()) {
                null
            } else {
                WebSearchResult(
                    title = title,
                    url = url,
                    snippet = snippets.getOrNull(index).orEmpty().take(400),
                )
            }
        }.take(maxResults).toList()
    }

    /** DDG 跳转链接 //duckduckgo.com/l/?uddg=<encoded> 还原真实 URL。 */
    fun decodeDuckRedirect(href: String): String {
        val decoded = href.replace("&amp;", "&")
        val marker = "uddg="
        val idx = decoded.indexOf(marker)
        if (idx < 0) {
            return if (decoded.startsWith("//")) "https:$decoded" else decoded
        }
        val encoded = decoded.substring(idx + marker.length).substringBefore("&")
        return runCatching {
            java.net.URLDecoder.decode(encoded, Charsets.UTF_8.name())
        }.getOrDefault(decoded)
    }

    private fun cleanHtmlText(raw: String): String =
        raw.replace(TAG, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#x27;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
}

class WebSearchClient(
    private val config: WebSearchConfig = WebSearchConfig(),
    private val httpClient: OkHttpClient = defaultClient(),
) {

    suspend fun search(query: String): Result<List<WebSearchResult>> = withContext(Dispatchers.IO) {
        runCatching {
            require(query.isNotBlank()) { "搜索关键词为空" }
            val max = config.maxResults.coerceIn(1, 10)
            when (config.mode) {
                WebSearchMode.USER_ENDPOINT -> searchUserEndpoint(query, max)
                WebSearchMode.DUCKDUCKGO_INSTANT -> {
                    val url = "https://api.duckduckgo.com/?format=json&no_html=1&q=" +
                        URLEncoder.encode(query, Charsets.UTF_8.name())
                    WebSearchParsers.parseDuckInstant(getText(url), max)
                }
                WebSearchMode.DUCKDUCKGO_HTML -> {
                    val url = "https://html.duckduckgo.com/html/?q=" +
                        URLEncoder.encode(query, Charsets.UTF_8.name())
                    WebSearchParsers.parseDuckHtml(getText(url), max)
                }
            }
        }
    }

    fun formatForModel(query: String, results: List<WebSearchResult>): String {
        if (results.isEmpty()) {
            return "搜索「$query」无结果（模式 ${config.mode}）。" +
                "免 Key 模式能力有限，可在设置里配置自己的搜索端点。"
        }
        return buildString {
            appendLine("搜索「$query」结果 ${results.size} 条：")
            results.forEachIndexed { i, r ->
                appendLine("${i + 1}. ${r.title}")
                if (r.url.isNotBlank()) appendLine("   ${r.url}")
                if (r.snippet.isNotBlank()) appendLine("   ${r.snippet}")
            }
        }.trim()
    }

    private fun searchUserEndpoint(query: String, max: Int): List<WebSearchResult> {
        require(config.endpointUrl.startsWith("http://") || config.endpointUrl.startsWith("https://")) {
            "未配置搜索端点 URL"
        }
        val payload = buildJsonObject {
            put("query", query)
            put("max_results", max)
        }.toString()
        val builder = Request.Builder()
            .url(config.endpointUrl)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        if (config.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.apiKey}")
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "搜索端点 HTTP ${resp.code}：${text.take(200)}" }
            return WebSearchParsers.parseGenericJson(text, max)
        }
    }

    private fun getText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "SilkCode/0.2 (Android)")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val text = resp.body?.string()?.take(600_000).orEmpty()
            check(resp.isSuccessful) { "搜索请求 HTTP ${resp.code} ${resp.message}" }
            return text
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
