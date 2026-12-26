package dev.silkagent.app.feature.agentx

import dev.silkagent.app.core.kernel.KernelToolSpec
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.StreamChunk
import dev.silkagent.app.core.transport.AgentTransport
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * 子代理运行器：把独立子任务派给子代理并行跑，汇总结果回主会话。
 *
 * 设计：核心是回调注入的 [SubAgentLlm]（一次完整问答），
 * [TransportSubAgentLlm] 是基于现有 AgentTransport 的现成适配器——
 * 收集流式 TextDelta 拼成完整回复。子代理不带工具（纯推理/写作/审查），
 * 避免子代理绕过审批闸门做写操作；需要工具的子任务等整合者另行设计。
 *
 * 整合点：
 * 1. ChatViewModel 构造 `SubAgentRunner(TransportSubAgentLlm(transport, provider))`，
 *    transport 用现有按协议选出的实例，provider 用 buildEffectiveProvider 结果
 *    （或单独给子代理配便宜模型，ProviderConfig.copy(model=...) 即可）。
 * 2. 工具注册：KernelToolBus.activeTools 加 [subAgentToolSpec]；
 *    executeTool 的 "subagent_run" 分支解析 title/prompt 调 runner.runAll，
 *    把 [SubAgentRunner.summarize] 的结果作为工具输出回给主模型。
 *    子代理本身无副作用，但会消耗额度：整合者建议把 "subagent_run"
 *    加入 isWriteTool 走请求批准，或至少在 UI 时间线明示。
 * 3. /agent <子任务> 斜杠命令直接调 runner，汇总结果作为一条助手消息入会话。
 * 4. 并行上限默认 3，防免费线路限流；单子任务失败不影响其他，结果里标注错误。
 */

interface SubAgentLlm {
    /** 一次完整问答：给系统提示与任务，返回完整文本。 */
    suspend fun complete(systemPrompt: String, task: String): Result<String>
}

data class SubAgentTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
) {
    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "你是 SilkCode 的子代理，只负责完成分配给你的子任务。" +
                "直接给出结论与依据，不要寒暄，不要提及你是子代理；" +
                "信息不足时明确说缺什么，不要编造。"
    }
}

data class SubAgentResult(
    val task: SubAgentTask,
    val output: String,
    val error: String? = null,
    val durationMs: Long = 0,
) {
    val ok: Boolean get() = error == null
}

class SubAgentRunner(
    private val llm: SubAgentLlm,
    private val maxParallel: Int = 3,
) {

    suspend fun runOne(task: SubAgentTask): SubAgentResult {
        val start = System.currentTimeMillis()
        val result = runCatching { llm.complete(task.systemPrompt, task.prompt) }
            .getOrElse { Result.failure(it) }
        val duration = System.currentTimeMillis() - start
        return result.fold(
            onSuccess = { text ->
                SubAgentResult(task = task, output = text.trim(), durationMs = duration)
            },
            onFailure = { t ->
                SubAgentResult(
                    task = task,
                    output = "",
                    error = t.message ?: t.javaClass.simpleName,
                    durationMs = duration,
                )
            },
        )
    }

    /** 并行跑多个子任务，结果顺序与输入一致。 */
    suspend fun runAll(tasks: List<SubAgentTask>): List<SubAgentResult> {
        if (tasks.isEmpty()) return emptyList()
        val semaphore = Semaphore(maxParallel.coerceAtLeast(1))
        return coroutineScope {
            tasks.map { task ->
                async { semaphore.withPermit { runOne(task) } }
            }.awaitAll()
        }
    }

    /** 汇总成 Markdown，供主模型阅读或直接展示。 */
    fun summarize(results: List<SubAgentResult>): String {
        if (results.isEmpty()) return "（无子任务）"
        return buildString {
            appendLine("子代理结果（${results.count { it.ok }}/${results.size} 成功）：")
            for (r in results) {
                appendLine()
                appendLine("## ${r.task.title}（${r.durationMs / 1000}s）")
                if (r.ok) {
                    appendLine(r.output.ifBlank { "（子代理无输出）" })
                } else {
                    appendLine("失败：${r.error}")
                }
            }
        }.trim()
    }
}

/**
 * 基于现有 AgentTransport 的适配器：system+user 两条消息，收集文本增量。
 * 注意：ProviderConfig.systemPrompt 会被 transport 拼进请求，
 * 这里把子代理系统提示覆盖进去，任务正文作 user 消息。
 */
class TransportSubAgentLlm(
    private val transport: AgentTransport,
    private val config: ProviderConfig,
) : SubAgentLlm {

    override suspend fun complete(systemPrompt: String, task: String): Result<String> {
        val now = System.currentTimeMillis()
        val history = listOf(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = "subagent",
                role = MessageRole.USER,
                content = task,
                createdAt = now,
            ),
        )
        val effectiveConfig = config.copy(systemPrompt = systemPrompt)
        val buf = StringBuilder()
        return runCatching {
            transport.streamChat(effectiveConfig, history).collect { chunk ->
                if (chunk is StreamChunk.TextDelta) buf.append(chunk.delta)
            }
            buf.toString()
        }
    }
}

/** 给主模型用的子代理工具规格（整合者注册进 KernelToolBus.activeTools）。 */
fun subAgentToolSpec(): KernelToolSpec = KernelToolSpec(
    name = "subagent_run",
    description = "派一个子代理独立完成子任务（纯推理/写作/审查，不带工具），返回其结论。" +
        "适合并行调研、独立审查、起草文案等与主线可分离的工作。",
    parametersJson = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("title", buildJsonObject {
                put("type", "string")
                put("description", "子任务短标题")
            })
            put("prompt", buildJsonObject {
                put("type", "string")
                put("description", "子任务完整描述，含必要上下文与期望输出格式")
            })
        })
        put("required", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("prompt"))
        })
    },
    isPrivileged = false,
)
