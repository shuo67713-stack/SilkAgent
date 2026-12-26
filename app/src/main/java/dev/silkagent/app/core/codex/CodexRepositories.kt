package dev.silkagent.app.core.codex

import kotlinx.coroutines.flow.Flow

/**
 * Codex 芯接口层（B 路骨架）：只定接口，不接真 Git / 真终端 / 真 Bridge。
 * UI 与 ViewModel 只依赖这里，实现可替换：本地 JGit、远程 Bridge、测试假数据。
 */

/**
 * 本地工作区：文件树 + Git 状态 + diff。
 *
 * TODO(B路下一步): 用 JGit 实现（status / diff / commit），工作区根目录走
 * SAF 授权或应用私有目录导入；所有路径做根目录内校验，防 ../ 穿越。
 * 砍掉本地 Linux 终端路线：命令执行只经审批后的受限通道，不做完整 shell。
 */
interface WorkspaceRepository {
    suspend fun listFiles(workspacePath: String): List<WorkspaceFile>
    suspend fun readFile(workspacePath: String, relativePath: String): String
    suspend fun gitStatus(workspacePath: String): List<GitStatusEntry>

    /** 单文件 diff；无变更返回 hunks 为空的 [FileDiff]。 */
    suspend fun diffFor(workspacePath: String, relativePath: String): FileDiff
}

/**
 * 本地 BYOK agent：朋友自带 Key（加密存储），tool loop 在手机内跑。
 *
 * TODO(B路下一步): 接现有 AgentTransport 的 SSE 流式 + 工具调用循环
 * （read_file / write_file / git_diff / git_commit），写类工具先过
 * [ApprovalMode] 闸门：READ_ONLY 直接拒，REQUIRE_APPROVAL 发
 * [CodexEvent.ApprovalRequested] 等 UI 回 [respondApproval]。
 */
interface LocalAgentRepository {
    fun events(): Flow<CodexEvent>
    suspend fun startTask(task: AgentTask)
    suspend fun cancelTask(taskId: String)
    suspend fun respondApproval(requestId: String, approved: Boolean)
}

/**
 * 远程 Bridge 客户端（Sozoro 式）：手机直连朋友电脑上的 Bridge WebSocket
 * （默认 8765，JSON 协议 + 版本协商），Bridge 驱动本机 Codex/Claude CLI。
 * Bridge 本体复用上游 TypeScript 实现，本仓库只写客户端，不重写 Bridge。
 *
 * TODO(B路下一步): OkHttp WebSocket 实现 JSON 协议与契约对齐；配对走
 * QR + 32 字节随机 secret（加密存储，不进日志）；BRIDGE_API_KEY 默认开启；
 * 局域网 ws:// 明文只作兜底，默认引导 Tailscale / wss；
 * BRIDGE_ALLOWED_DIRS 收紧到项目目录，不用默认 $HOME。
 */
interface RemoteBridgeClient {
    val connectionState: Flow<BridgeConnectionState>
    fun events(): Flow<CodexEvent>

    /** pairingSecretRef 只传加密存储的引用名，明文 secret 不穿过 UI 层。 */
    suspend fun connect(endpoint: BridgeEndpoint, pairingSecretRef: String)
    suspend fun disconnect()
    suspend fun respondApproval(requestId: String, approved: Boolean)
}

/**
 * 骨架演示数据：只供 Compose Preview 与界面走查，不接真 Git、不读真文件。
 * 正式接线后删除本对象，UI 改吃 Repository 的真实数据。
 */
object SampleCodexData {

    val files: List<WorkspaceFile> = listOf(
        WorkspaceFile("app", "app", isDirectory = true, depth = 0),
        WorkspaceFile("app/src", "src", isDirectory = true, depth = 1),
        WorkspaceFile(
            "app/src/Main.kt", "Main.kt", isDirectory = false, depth = 2,
            sizeBytes = 4_096, gitKind = GitChangeKind.MODIFIED,
        ),
        WorkspaceFile(
            "app/src/Notes.kt", "Notes.kt", isDirectory = false, depth = 2,
            sizeBytes = 1_024, gitKind = GitChangeKind.UNTRACKED,
        ),
        WorkspaceFile("README.md", "README.md", isDirectory = false, depth = 0, sizeBytes = 512),
    )

    val gitStatus: List<GitStatusEntry> = listOf(
        GitStatusEntry("app/src/Main.kt", GitChangeKind.MODIFIED, staged = false, additions = 2, deletions = 1),
        GitStatusEntry("app/src/Notes.kt", GitChangeKind.UNTRACKED, staged = false, additions = 12),
    )

    val fileDiff: FileDiff = UnifiedDiffParser.parse(
        """
        diff --git a/app/src/Main.kt b/app/src/Main.kt
        --- a/app/src/Main.kt
        +++ b/app/src/Main.kt
        @@ -1,3 +1,4 @@ fun main()
         fun main() {
        -    println("hello")
        +    println("hello, codex")
        +    println("diff works")
         }
        """.trimIndent(),
    ).first()

    val approvals: List<ApprovalRequest> = listOf(
        ApprovalRequest(
            id = "sample-approval-1",
            taskId = "sample-task-1",
            kind = ApprovalKind.FILE_WRITE,
            title = "修改 app/src/Main.kt",
            detail = "把问候语改成带 codex 的版本，并加一行输出。",
            fileDiff = fileDiff,
        ),
        ApprovalRequest(
            id = "sample-approval-2",
            taskId = "sample-task-1",
            kind = ApprovalKind.SHELL_COMMAND,
            title = "运行单元测试",
            detail = "在工作区根目录执行测试命令。",
            command = "./gradlew testDebugUnitTest",
        ),
    )
}
