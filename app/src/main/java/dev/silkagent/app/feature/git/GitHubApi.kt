package dev.silkagent.app.feature.git

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * GitHub REST API 最小客户端：只做创建 PR（Codex 的 PR 流程等价物）。
 *
 * - token 由用户自填（面板密码框 / 设置），只进 Authorization 头内存，
 *   不落盘、不打日志、错误信息里不回显。
 * - 创建 PR 是写操作，过 [GitApprovalGate]（与 GitRepository 同一闸门语义）。
 * - JSON 拼装/解析是纯函数（companion），可 JVM 单测；网络走已有 OkHttp 依赖。
 */
class GitHubApi(
    private val gate: GitApprovalGate,
    private val httpClient: OkHttpClient = defaultClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * 创建 Pull Request。head/base 为分支名（同仓）；
     * 跨 fork 时 head 传 "owner:branch" 形式（GitHub API 约定）。
     */
    suspend fun createPullRequest(
        repo: GitHubRepoRef,
        token: String,
        title: String,
        body: String,
        head: String,
        base: String,
        draft: Boolean = false,
    ): GitHubPrOutcome {
        require(token.isNotBlank()) { "需要 GitHub token 才能创建 PR（在面板里填，只存内存）" }
        require(title.isNotBlank()) { "PR 标题不能为空" }
        require(head.isNotBlank() && base.isNotBlank()) { "源分支与目标分支不能为空" }
        val request = GitWriteRequest(
            operation = GitWriteOperation.CREATE_PR,
            title = "在 ${repo.fullName} 创建 PR：$title",
            detail = "$head → $base" + if (draft) "（草稿）" else "",
        )
        if (!gate.approve(request)) throw GitApprovalDeniedException(request)

        return withContext(ioDispatcher) {
            val payload = buildPrJson(title, body, head, base, draft)
            val httpRequest = Request.Builder()
                .url("https://api.github.com/repos/${repo.owner}/${repo.repo}/pulls")
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(
                        "创建 PR 失败（HTTP ${response.code}）：${extractErrorMessage(text)}",
                    )
                }
                parsePrResponse(text)
            }
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        /** 纯函数：拼 PR 请求体。body 为空时不带该字段（GitHub 接受缺省）。 */
        fun buildPrJson(
            title: String,
            body: String,
            head: String,
            base: String,
            draft: Boolean = false,
        ): String = buildJsonObject {
            put("title", title.trim())
            if (body.isNotBlank()) put("body", body)
            put("head", head.trim())
            put("base", base.trim())
            if (draft) put("draft", true)
        }.toString()

        /** 纯函数：解析创建 PR 成功响应（201）。字段缺失抛错，不编造链接。 */
        fun parsePrResponse(text: String): GitHubPrOutcome {
            val obj: JsonObject = json.parseToJsonElement(text).jsonObject
            val number = obj["number"]?.jsonPrimitive?.intOrNull
                ?: throw IllegalStateException("GitHub 响应缺少 PR 编号")
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("GitHub 响应缺少 PR 链接")
            return GitHubPrOutcome(
                number = number,
                htmlUrl = htmlUrl,
                title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                state = obj["state"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }

        /** 纯函数：从错误响应提取 message；解析不了就给截断原文（不含 token）。 */
        fun extractErrorMessage(text: String): String {
            val message = runCatching {
                json.parseToJsonElement(text).jsonObject["message"]
                    ?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            return message?.takeIf { it.isNotBlank() } ?: text.take(300).ifBlank { "无详情" }
        }
    }
}
