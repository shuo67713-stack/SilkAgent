package dev.silkagent.app.feature.git

import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.codex.GitStatusEntry
import dev.silkagent.app.core.model.AgentPermissionMode

/**
 * SilkCode Git 模块数据模型与审批接口（功能全量并行开发：Git 全套）。
 *
 * 设计约定（与现有代码对齐）：
 * - 工作区根 = filesDir/workspace，所有仓库目录必须落在根内（防路径穿越）。
 * - 状态条目复用 core.codex 的 [GitStatusEntry] / GitChangeKind，UI 不另造一套。
 * - 审批三档复用 [AgentPermissionMode]（只读 / 请求批准 / 完全访问），
 *   写操作一律先过 [GitApprovalGate]，整合点见 GitRepository 各写方法注释。
 * - token 只以参数传入、只进内存，绝不落日志、绝不进本文件任何模型的 toString。
 */

/** Git 写操作种类。读操作（status/diff/log/branchList）不在此列，不拦截。 */
enum class GitWriteOperation(val label: String) {
    INIT("初始化仓库"),
    CLONE("克隆仓库"),
    ADD("暂存变更"),
    COMMIT("Git 提交"),
    PUSH("Git 推送"),
    PULL("Git 拉取"),
    CHECKOUT("切换分支"),
    CREATE_BRANCH("新建分支"),
    CREATE_PR("创建 Pull Request"),
}

/** 一次待批的 Git 写操作，detail 给审批卡展示（命令等价物 / 目标 / 分支）。 */
@Immutable
data class GitWriteRequest(
    val operation: GitWriteOperation,
    val title: String,
    val detail: String = "",
)

/**
 * 审批闸门回调。整合点：
 * - UI 面板（GitPanel）按当前 AgentPermissionMode 构造：只读直接 false、
 *   请求批准弹确认框、完全访问直接 true（见 [GitApprovalPolicy]）。
 * - Agent 工具层（KernelToolBus 后续加 git_* 工具时）应把工具名登记为写类工具，
 *   并用同一闸门语义：isDeniedInMode 拒绝、requiresUserApproval 弹审批卡后回 true/false。
 * 返回 false = 拒绝执行，GitRepository 抛 [GitApprovalDeniedException]，不产生副作用。
 */
fun interface GitApprovalGate {
    suspend fun approve(request: GitWriteRequest): Boolean
}

class GitApprovalDeniedException(val request: GitWriteRequest) :
    Exception("审批未通过，已取消：${request.operation.label}（${request.title}）")

enum class GitApprovalDecision { ALLOW, DENY, ASK }

/** 三档审批的纯逻辑判定，可单测；UI 与工具层共用，避免各写一套。 */
object GitApprovalPolicy {
    fun decision(mode: AgentPermissionMode): GitApprovalDecision = when (mode) {
        AgentPermissionMode.READ_ONLY -> GitApprovalDecision.DENY
        AgentPermissionMode.REQUIRE_APPROVAL -> GitApprovalDecision.ASK
        AgentPermissionMode.FULL_ACCESS -> GitApprovalDecision.ALLOW
    }
}

/**
 * HTTPS 凭据。GitHub 用 token 时 username 可留空（内部按 x-access-token 处理）。
 * toString 只打码，防误入日志。
 */
class GitCredentials(
    val username: String = "",
    val token: String = "",
) {
    val hasToken: Boolean get() = token.isNotBlank()
    override fun toString(): String =
        "GitCredentials(username=$username, token=${if (hasToken) "***" else "(空)"})"
}

@Immutable
data class GitBranchInfo(
    val name: String,
    val isCurrent: Boolean,
    val isRemote: Boolean,
)

@Immutable
data class GitCommitInfo(
    val sha: String,
    val shortSha: String,
    val message: String,
    val authorName: String,
    val authorEmail: String,
    val epochSeconds: Long,
)

/** 仓库快照：面板一次刷新拿全，避免 UI 多次往返。 */
@Immutable
data class GitRepoSnapshot(
    val repoPath: String,
    val currentBranch: String?,
    val remoteUrl: String?,
    val isClean: Boolean,
    val entries: List<GitStatusEntry>,
    val branches: List<GitBranchInfo>,
    val ahead: Int? = null,
    val behind: Int? = null,
    val headSha: String? = null,
)

@Immutable
data class GitPushOutcome(
    val branch: String,
    val remote: String,
    /** 每条 ref 更新结果的人话描述，如 "refs/heads/main: OK"。 */
    val updates: List<String>,
    val messages: String = "",
)

@Immutable
data class GitPullOutcome(
    val successful: Boolean,
    val detail: String,
)

@Immutable
data class GitHubRepoRef(
    val owner: String,
    val repo: String,
) {
    val fullName: String get() = "$owner/$repo"
}

@Immutable
data class GitHubPrOutcome(
    val number: Int,
    val htmlUrl: String,
    val title: String,
    val state: String,
)
