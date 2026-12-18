package dev.silkagent.app.core.kernel

import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.WorkspaceViewTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class KernelLane {
    STREAM_TRANSPORT,
    TOOL_EXEC,
    BACKGROUND,
}

enum class PluginCategory(val label: String) {
    ENGINE("引擎接入"),
    WORKSPACE("工作区扩展"),
    PRIVILEGE("系统与权限"),
    EFFICIENCY("效率插件"),
    THIRD_PARTY("第三方扩展"),
}

enum class PluginSlot(val label: String) {
    WORKSPACE_TAB("工作区标签"),
    ENGINE_ADAPTER("模型引擎"),
    AGENT_TOOL("工具执行"),
    PROMPT_INJECTOR("提示词增强"),
}

@Immutable
data class SilkPluginManifest(
    val id: String,
    val name: String,
    val summary: String,
    val version: String,
    val author: String,
    val category: PluginCategory,
    val slots: List<PluginSlot>,
    val builtIn: Boolean = true,
    val endpointUrl: String = "",
)

@Immutable
data class KernelMetrics(
    val activeJobs: Int = 0,
    val completedJobs: Int = 0,
    val failedJobs: Int = 0,
    val activePluginCount: Int = 0,
)

/**
 * Built-in catalog of SilkAgent's microkernel plugin marketplace.
 * Core stays minimal (Chat + Trajectory); every extra view, third-party engine,
 * privilege shell, SSH workspace, or memory bank mounts cleanly as a plugin.
 */
object SilkPluginCatalog {
    val official: List<SilkPluginManifest> = listOf(
        SilkPluginManifest(
            id = PluginIds.ENGINE_ANTIGRAVITY,
            name = "反重力 (Antigravity) 接入",
            summary = "直连本机 agy / Antigravity 网关或中转通道，支持流式推理与多模型对话",
            version = "1.2.0",
            author = "SilkAgent 官方",
            category = PluginCategory.ENGINE,
            slots = listOf(PluginSlot.ENGINE_ADAPTER),
        ),
        SilkPluginManifest(
            id = PluginIds.ENGINE_CODEX,
            name = "Codex 引擎接入",
            summary = "原生支持 OpenAI Responses 协议与 Chat 协议，适配 gpt-5-codex / o4-mini",
            version = "1.1.0",
            author = "SilkAgent 官方",
            category = PluginCategory.ENGINE,
            slots = listOf(PluginSlot.ENGINE_ADAPTER),
        ),
        SilkPluginManifest(
            id = PluginIds.RELAY_HUB,
            name = "全协议中转站路由",
            summary = "支持任意 OpenAI / Claude 中转站、自定义路径与请求头、自动拉取模型列表与测速",
            version = "1.3.0",
            author = "SilkAgent 官方",
            category = PluginCategory.ENGINE,
            slots = listOf(PluginSlot.ENGINE_ADAPTER),
        ),
        SilkPluginManifest(
            id = PluginIds.AGENT_TEAMS,
            name = "多智能体团队",
            summary = "管理多套智能体人设、徽章与专属模型，支持在设置概览一键切换",
            version = "1.0.0",
            author = "SilkAgent 官方",
            category = PluginCategory.EFFICIENCY,
            slots = listOf(PluginSlot.PROMPT_INJECTOR),
        ),
        SilkPluginManifest(
            id = PluginIds.KANBAN,
            name = "任务看板",
            summary = "挂载「任务」标签页与输入框上方浮空清单，支持 /task 快捷创建与进度勾选",
            version = "1.0.0",
            author = "SilkAgent 官方",
            category = PluginCategory.WORKSPACE,
            slots = listOf(PluginSlot.WORKSPACE_TAB),
        ),
        SilkPluginManifest(
            id = PluginIds.CONTEXT_INSIGHT,
            name = "上下文洞察",
            summary = "按需挂载「上下文」视图，实时分析 Token 占用比例并支持一键导出整段 Markdown",
            version = "1.0.0",
            author = "SilkAgent 官方",
            category = PluginCategory.WORKSPACE,
            slots = listOf(PluginSlot.WORKSPACE_TAB),
        ),
        SilkPluginManifest(
            id = PluginIds.SSH_WORKSPACE,
            name = "SSH 远程工作区",
            summary = "挂载「远程」工作区，保存多台 Linux / 服务器主机并直连执行远程命令",
            version = "0.9.0",
            author = "SilkAgent 官方",
            category = PluginCategory.WORKSPACE,
            slots = listOf(PluginSlot.WORKSPACE_TAB, PluginSlot.AGENT_TOOL),
        ),
        SilkPluginManifest(
            id = PluginIds.PRIVILEGE_SHELL,
            name = "Root / Shizuku 特权终端",
            summary = "接入 Magisk/KernelSU Root 与 Shizuku 免 Root 权限，支持 /shell 指令与设备体检",
            version = "1.0.0",
            author = "SilkAgent 官方",
            category = PluginCategory.PRIVILEGE,
            slots = listOf(PluginSlot.WORKSPACE_TAB, PluginSlot.AGENT_TOOL),
        ),
        SilkPluginManifest(
            id = PluginIds.MEMORY_VAULT,
            name = "长期记忆库",
            summary = "跨会话本地持久化记忆，支持 /mem 快捷记录并在对话时自动注入上下文",
            version = "0.9.5",
            author = "SilkAgent 官方",
            category = PluginCategory.EFFICIENCY,
            slots = listOf(PluginSlot.WORKSPACE_TAB, PluginSlot.PROMPT_INJECTOR),
        ),
        SilkPluginManifest(
            id = PluginIds.WEB_FETCH,
            name = "网页读取与联网抓取",
            summary = "赋予智能体直接读取任意网页正文的能力，也支持对话内输入 /fetch 链接 快速总结",
            version = "1.0.0",
            author = "SilkAgent 官方",
            category = PluginCategory.EFFICIENCY,
            slots = listOf(PluginSlot.AGENT_TOOL),
        ),
    )

    fun allPlugins(customs: List<CustomPluginSpec>): List<SilkPluginManifest> {
        val customManifests = customs.map { c ->
            SilkPluginManifest(
                id = c.id,
                name = c.name,
                summary = c.description.ifBlank { "第三方自定义扩展插件" },
                version = c.version,
                author = c.author,
                category = PluginCategory.THIRD_PARTY,
                slots = listOf(PluginSlot.AGENT_TOOL),
                builtIn = false,
                endpointUrl = c.endpointUrl,
            )
        }
        return official + customManifests
    }

    fun visibleTabs(enabledPlugins: Set<String>): List<WorkspaceViewTab> {
        return WorkspaceViewTab.entries.filter { tab ->
            val req = tab.requiredPluginId
            req == null || enabledPlugins.contains(req)
        }
    }
}

/**
 * Lightweight Microkernel core scheduler:
 * - Bounded lane dispatchers so background tasks never starve 120Hz UI frames
 * - Tracked cancellable jobs with timeout guardrails
 * - Live telemetry metrics for Settings / Kernel inspector
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SilkMicroKernel {
    private val rootJob = SupervisorJob()
    private val kernelScope = CoroutineScope(rootJob + Dispatchers.Default)

    val streamDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(4)
    val toolDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(2)
    val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2)

    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val jobsLock = Any()
    private val completedCount = AtomicInteger(0)
    private val failedCount = AtomicInteger(0)

    private val _metrics = MutableStateFlow(KernelMetrics())
    val metrics: StateFlow<KernelMetrics> = _metrics.asStateFlow()

    fun updateActivePluginCount(count: Int) {
        synchronized(jobsLock) {
            _metrics.value = _metrics.value.copy(activePluginCount = count)
        }
    }

    fun schedule(
        taskId: String,
        lane: KernelLane = KernelLane.TOOL_EXEC,
        timeoutMs: Long = 30_000L,
        block: suspend () -> Unit,
    ): Job {
        val dispatcher = when (lane) {
            KernelLane.STREAM_TRANSPORT -> streamDispatcher
            KernelLane.TOOL_EXEC -> toolDispatcher
            KernelLane.BACKGROUND -> backgroundDispatcher
        }
        val job = kernelScope.launch(dispatcher, start = CoroutineStart.LAZY) {
            try {
                withTimeout(timeoutMs) { block() }
                completedCount.incrementAndGet()
            } catch (_: TimeoutCancellationException) {
                failedCount.incrementAndGet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                failedCount.incrementAndGet()
            }
        }
        // Also retire jobs cancelled by the caller before their first dispatch.
        job.invokeOnCompletion {
            synchronized(jobsLock) {
                runningJobs.remove(taskId, job)
                publishMetrics()
            }
        }
        synchronized(jobsLock) {
            runningJobs.put(taskId, job)?.cancel()
            job.start()
            publishMetrics()
        }
        return job
    }

    fun cancelTask(taskId: String) {
        synchronized(jobsLock) {
            runningJobs.remove(taskId)?.cancel()
            publishMetrics()
        }
    }

    private fun publishMetrics() {
        synchronized(jobsLock) {
            _metrics.value = _metrics.value.copy(
                activeJobs = runningJobs.size,
                completedJobs = completedCount.get(),
                failedJobs = failedCount.get(),
            )
        }
    }
}
