package dev.silkagent.app.core.codex

import androidx.compose.runtime.Immutable

/**
 * Codex 芯数据模型（B 路 clean-room 骨架）。
 *
 * 设计借鉴（不抄代码）：
 * - 本地模式：文件树 / Git 状态 / unified diff / 审批，是类 Codex 工具的通用概念。
 * - 远程模式：事件形态对齐 Sozoro Bridge 的 WS JSON 协议概念
 *   （审批请求、git diff、file access、任务状态），后续远程客户端按该协议实现，
 *   Bridge 本体复用上游 TypeScript 实现，不在本仓库重写。
 */

/** Agent 对工作区的写权限档位。默认应为 [REQUIRE_APPROVAL]。 */
enum class ApprovalMode(val label: String, val desc: String) {
    READ_ONLY("只读", "只能看文件和 diff，写类工具直接拒绝（工具层已生效）"),
    REQUIRE_APPROVAL("请求批准", "写文件 / 跑命令 / 提交推送前，先弹审批卡（默认）"),
    AUTO("完全访问", "写操作直接执行，事后在轨迹里可查"),
}

enum class GitChangeKind(val label: String, val symbol: String) {
    MODIFIED("已修改", "M"),
    ADDED("新增", "A"),
    DELETED("已删除", "D"),
    RENAMED("已重命名", "R"),
    UNTRACKED("未跟踪", "U"),
    CONFLICTED("冲突", "!"),
}

/** 文件树节点。path 为相对工作区根的路径，目录以 isDirectory 标记。 */
@Immutable
data class WorkspaceFile(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val depth: Int = 0,
    val sizeBytes: Long? = null,
    val gitKind: GitChangeKind? = null,
)

@Immutable
data class GitStatusEntry(
    val path: String,
    val kind: GitChangeKind,
    val staged: Boolean,
    val additions: Int = 0,
    val deletions: Int = 0,
)

enum class DiffLineKind { CONTEXT, ADDITION, DELETION }

/** content 不含行首的 '+', '-', ' ' 标记；行号为 1-based，缺失侧为 null。 */
@Immutable
data class DiffLine(
    val kind: DiffLineKind,
    val content: String,
    val oldLineNo: Int? = null,
    val newLineNo: Int? = null,
)

@Immutable
data class DiffHunk(
    val oldStart: Int,
    val oldCount: Int,
    val newStart: Int,
    val newCount: Int,
    val section: String = "",
    val lines: List<DiffLine> = emptyList(),
) {
    val additions: Int get() = lines.count { it.kind == DiffLineKind.ADDITION }
    val deletions: Int get() = lines.count { it.kind == DiffLineKind.DELETION }
    val header: String
        get() = "@@ -$oldStart,$oldCount +$newStart,$newCount @@" +
            if (section.isBlank()) "" else " $section"
}

/** 单个文件的完整 diff。oldPath/newPath 任一为 null 表示新增/删除文件。 */
@Immutable
data class FileDiff(
    val oldPath: String?,
    val newPath: String?,
    val hunks: List<DiffHunk> = emptyList(),
    val isBinary: Boolean = false,
) {
    val displayPath: String get() = newPath ?: oldPath ?: "(unknown)"
    val additions: Int get() = hunks.sumOf { it.additions }
    val deletions: Int get() = hunks.sumOf { it.deletions }
}

enum class ApprovalKind(val label: String) {
    FILE_WRITE("写文件"),
    FILE_DELETE("删文件"),
    SHELL_COMMAND("执行命令"),
    GIT_COMMIT("Git 提交"),
    GIT_PUSH("Git 推送"),
}

enum class ApprovalStatus(val label: String) {
    PENDING("待审批"),
    APPROVED("已批准"),
    REJECTED("已拒绝"),
    EXPIRED("已过期"),
}

/**
 * 一次待批操作。本地模式由 agent tool loop 产生，远程模式由 Bridge 事件产生，
 * UI 只认这个模型，不区分来源。
 */
@Immutable
data class ApprovalRequest(
    val id: String,
    val taskId: String,
    val kind: ApprovalKind,
    val title: String,
    val detail: String = "",
    val command: String? = null,
    val fileDiff: FileDiff? = null,
    val createdAtEpochMs: Long = 0L,
    val status: ApprovalStatus = ApprovalStatus.PENDING,
)

enum class AgentTaskStatus(val label: String) {
    QUEUED("排队中"),
    RUNNING("执行中"),
    WAITING_APPROVAL("等审批"),
    SUCCEEDED("已完成"),
    FAILED("失败"),
    CANCELLED("已取消"),
    ;

    val isTerminal: Boolean
        get() = this == SUCCEEDED || this == FAILED || this == CANCELLED
}

/** Agent 任务状态机：合法迁移集中在一处，非法迁移直接抛错，避免 UI 各写一套。 */
object AgentTaskStateMachine {
    private val allowed: Map<AgentTaskStatus, Set<AgentTaskStatus>> = mapOf(
        AgentTaskStatus.QUEUED to setOf(
            AgentTaskStatus.RUNNING,
            AgentTaskStatus.CANCELLED,
        ),
        AgentTaskStatus.RUNNING to setOf(
            AgentTaskStatus.WAITING_APPROVAL,
            AgentTaskStatus.SUCCEEDED,
            AgentTaskStatus.FAILED,
            AgentTaskStatus.CANCELLED,
        ),
        AgentTaskStatus.WAITING_APPROVAL to setOf(
            AgentTaskStatus.RUNNING,
            AgentTaskStatus.FAILED,
            AgentTaskStatus.CANCELLED,
        ),
        AgentTaskStatus.SUCCEEDED to emptySet(),
        AgentTaskStatus.FAILED to setOf(AgentTaskStatus.QUEUED),
        AgentTaskStatus.CANCELLED to setOf(AgentTaskStatus.QUEUED),
    )

    fun canTransition(from: AgentTaskStatus, to: AgentTaskStatus): Boolean =
        to in allowed[from].orEmpty()
}

@Immutable
data class AgentTask(
    val id: String,
    val title: String,
    val prompt: String,
    val workspacePath: String,
    val approvalMode: ApprovalMode = ApprovalMode.REQUIRE_APPROVAL,
    val status: AgentTaskStatus = AgentTaskStatus.QUEUED,
    val createdAtEpochMs: Long = 0L,
    val summary: String? = null,
) {
    fun transitionTo(next: AgentTaskStatus): AgentTask {
        check(AgentTaskStateMachine.canTransition(status, next)) {
            "非法任务状态迁移: $status -> $next (task=$id)"
        }
        return copy(status = next)
    }
}

/** 远程 Bridge 连接状态（Sozoro 式：手机直连电脑上的 Bridge WebSocket）。 */
enum class BridgeConnectionState(val label: String) {
    DISCONNECTED("未连接"),
    CONNECTING("连接中"),
    PAIRING("配对中"),
    CONNECTED("已连接"),
    ERROR("连接出错"),
}

/**
 * Bridge 端点。默认端口 8765 与上游一致；局域网 ws:// 明文只作兜底，
 * 正式版应默认引导 Tailscale / wss。配对 secret 与 BRIDGE_API_KEY
 * 只进加密存储，绝不进本模型、日志或聊天。
 */
@Immutable
data class BridgeEndpoint(
    val host: String,
    val port: Int = DEFAULT_PORT,
    val useTls: Boolean = false,
) {
    val webSocketUrl: String
        get() = "${if (useTls) "wss" else "ws"}://$host:$port"

    companion object {
        const val DEFAULT_PORT: Int = 8765

        /** 与 Bridge 做版本协商时上报；具体数值待对齐上游协议契约后定。 */
        const val PROTOCOL_VERSION: Int = 1
    }
}

/**
 * Bridge / 本地 agent 向 UI 推送的事件，形态对齐 Bridge 协议的
 * 审批请求、git diff、file access、任务状态四类消息。
 */
sealed interface CodexEvent {
    data class ApprovalRequested(val request: ApprovalRequest) : CodexEvent
    data class DiffUpdated(val taskId: String, val diffs: List<FileDiff>) : CodexEvent
    data class TaskStatusChanged(val taskId: String, val status: AgentTaskStatus) : CodexEvent
    data class FileAccessed(val taskId: String, val path: String, val write: Boolean) : CodexEvent
    data class BridgeStateChanged(val state: BridgeConnectionState) : CodexEvent
}
