package dev.silkagent.app.feature.git

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/**
 * Git 面板（自包含，整合者接导航）：状态列表 / 分支 / 暂存 / 提交 /
 * 推送 / 拉取 / 克隆 / 创建 PR。
 *
 * 整合点：
 * - 传入工作区目录（filesDir/workspace）与当前审批模式即可挂进页签；
 *   MainActivity 加一个页签分支调用本 Composable，不需要改本文件。
 * - 审批语义与工具层一致：只读拒绝写操作、请求批准弹确认框（本面板内实现）、
 *   完全访问直接执行。判定走 [GitApprovalPolicy]，执行前闸门在 GitRepository。
 * - token 只存在面板内存状态里（密码框），不落盘、不进日志；离开面板即消失。
 *   后续要持久化应走加密存储并由整合者在设置层接，不在本面板私自存。
 */
@Composable
fun GitPanel(
    workspaceDir: File,
    approvalMode: AgentPermissionMode,
    modifier: Modifier = Modifier,
    onOpenUrl: (String) -> Unit = {},
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()

    // 审批确认框的挂起桥：闸门回调挂起等用户点批准/拒绝
    val approvalHolder = remember { ApprovalHolder() }
    val pendingApproval by approvalHolder.requestState

    val gate = remember(approvalMode) {
        GitApprovalGate { request ->
            when (GitApprovalPolicy.decision(approvalMode)) {
                GitApprovalDecision.DENY -> false
                GitApprovalDecision.ALLOW -> true
                GitApprovalDecision.ASK -> approvalHolder.ask(request)
            }
        }
    }
    val repository = remember(workspaceDir, gate) { GitRepository(workspaceDir, gate) }
    val gitHubApi = remember(gate) { GitHubApi(gate) }

    var repoDir by remember(workspaceDir) {
        mutableStateOf(repository.findRepositories().firstOrNull())
    }
    var snapshot by remember { mutableStateOf<GitRepoSnapshot?>(null) }
    var diffText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    var cloneUrl by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var commitMessage by remember { mutableStateOf("") }
    var authorName by remember { mutableStateOf("") }
    var authorEmail by remember { mutableStateOf("") }
    var newBranch by remember { mutableStateOf("") }
    var prTitle by remember { mutableStateOf("") }
    var prBody by remember { mutableStateOf("") }
    var prBase by remember { mutableStateOf("main") }
    var prUrl by remember { mutableStateOf<String?>(null) }

    fun credentials() = GitCredentials(token = token.trim())

    fun runAction(successText: (String) -> String = { it }, block: suspend () -> String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                message = successText(block())
                refreshTick++
            } catch (e: GitApprovalDeniedException) {
                message = if (approvalMode == AgentPermissionMode.READ_ONLY) {
                    "只读模式：写操作已拒绝，切到「请求批准」或「完全访问」再试"
                } else {
                    "已取消：${e.request.operation.label}"
                }
            } catch (e: Exception) {
                message = "失败：${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(repoDir, refreshTick) {
        val dir = repoDir ?: run {
            snapshot = null
            return@LaunchedEffect
        }
        snapshot = runCatching { repository.snapshot(dir) }
            .onFailure { message = "读取仓库失败：${it.message}" }
            .getOrNull()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Git", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = snapshot?.let {
                        "${it.currentBranch ?: "(无分支)"} · ${it.remoteUrl ?: "无远程"}"
                    } ?: "工作区还没有仓库",
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GitActionChip("刷新", enabled = !busy) { refreshTick++ }
        }

        message?.let {
            Text(it, color = palette.textSecondary, fontSize = 12.5.sp)
        }

        val dir = repoDir
        if (dir == null) {
            // 无仓库：克隆公开/私有仓，或就地初始化
            OutlinedTextField(
                value = cloneUrl,
                onValueChange = { cloneUrl = it },
                label = { Text("克隆地址（https://github.com/owner/repo.git）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TokenField(token) { token = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GitActionChip("克隆", enabled = !busy && cloneUrl.isNotBlank()) {
                    runAction {
                        val cloned = repository.clone(cloneUrl.trim(), credentials())
                        repoDir = cloned
                        "已克隆到 ${cloned.name}"
                    }
                }
                GitActionChip("初始化空仓库", enabled = !busy) {
                    runAction {
                        repository.init(workspaceDir)
                        repoDir = workspaceDir
                        "已在工作区初始化 Git 仓库"
                    }
                }
            }
        } else {
            val snap = snapshot
            // 分支行：本地分支点选切换，新建分支输入
            if (snap != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    snap.branches.filter { !it.isRemote }.take(6).forEach { branch ->
                        GitActionChip(
                            label = (if (branch.isCurrent) "● " else "") + branch.name,
                            enabled = !busy && !branch.isCurrent,
                        ) {
                            runAction {
                                repository.checkout(dir, branch.name)
                                "已切换到 ${branch.name}"
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newBranch,
                        onValueChange = { newBranch = it },
                        label = { Text("新分支名") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    GitActionChip("新建并切换", enabled = !busy && newBranch.isNotBlank()) {
                        runAction {
                            repository.createBranch(dir, newBranch.trim())
                            val created = newBranch.trim()
                            newBranch = ""
                            "已新建并切换到 $created"
                        }
                    }
                }

                // 状态列表
                Text(
                    text = if (snap.isClean) {
                        "工作区干净，没有变更" +
                            listOfNotNull(
                                snap.ahead?.takeIf { it > 0 }?.let { "领先 $it" },
                                snap.behind?.takeIf { it > 0 }?.let { "落后 $it" },
                            ).joinToString(" · ", prefix = " · ").takeIf { it.length > 3 }.orEmpty()
                    } else {
                        "变更 ${snap.entries.size} 项"
                    },
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                )
                snap.entries.forEach { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = entry.kind.symbol,
                            color = when (entry.kind.name) {
                                "CONFLICTED", "DELETED" -> palette.danger
                                "UNTRACKED", "ADDED" -> palette.success
                                else -> palette.warning
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                        Text(
                            text = entry.path,
                            color = palette.textPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (entry.staged) "已暂存" else entry.kind.label,
                            color = palette.textMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GitActionChip("暂存全部", enabled = !busy) {
                    runAction { repository.addAll(dir); "已暂存全部变更" }
                }
                GitActionChip("看 Diff", enabled = !busy) {
                    runAction {
                        val (text, _) = repository.diff(dir, staged = false)
                        val (stagedText, _) = repository.diff(dir, staged = true)
                        diffText = listOf(stagedText, text)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                            .ifBlank { "（没有可显示的 diff，未跟踪文件不在 diff 内）" }
                        "Diff 已更新"
                    }
                }
                GitActionChip("拉取", enabled = !busy) {
                    runAction { repository.pull(dir, credentials()).detail }
                }
                GitActionChip("推送", enabled = !busy) {
                    runAction {
                        val outcome = repository.push(dir, credentials())
                        "已推送 ${outcome.branch} 到 ${outcome.remote}：" +
                            outcome.updates.joinToString("；")
                    }
                }
            }

            if (diffText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.codeBackground,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = diffText.take(20_000),
                        color = palette.textSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            OutlinedTextField(
                value = commitMessage,
                onValueChange = { commitMessage = it },
                label = { Text("提交信息") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = authorName,
                    onValueChange = { authorName = it },
                    label = { Text("作者名（可空）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = authorEmail,
                    onValueChange = { authorEmail = it },
                    label = { Text("作者邮箱（可空）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            GitActionChip("提交", enabled = !busy && commitMessage.isNotBlank()) {
                runAction {
                    val commit = repository.commit(
                        dir, commitMessage, authorName.trim(), authorEmail.trim(),
                    )
                    commitMessage = ""
                    "已提交 ${commit.shortSha}：${commit.message}"
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text("Pull Request（GitHub）", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            TokenField(token) { token = it }
            OutlinedTextField(
                value = prTitle,
                onValueChange = { prTitle = it },
                label = { Text("PR 标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = prBody,
                onValueChange = { prBody = it },
                label = { Text("PR 说明（可空）") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = prBase,
                onValueChange = { prBase = it },
                label = { Text("目标分支") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            GitActionChip("创建 PR", enabled = !busy && prTitle.isNotBlank()) {
                runAction {
                    val ref = GitLogic.parseGitHubRemote(snapshot?.remoteUrl)
                        ?: throw IllegalStateException("远程地址不是 GitHub 仓库，无法创建 PR")
                    val head = snapshot?.currentBranch
                        ?: throw IllegalStateException("当前不在任何分支上")
                    val outcome = gitHubApi.createPullRequest(
                        repo = ref,
                        token = token.trim(),
                        title = prTitle,
                        body = prBody,
                        head = head,
                        base = prBase.trim().ifBlank { "main" },
                    )
                    prUrl = outcome.htmlUrl
                    "PR #${outcome.number} 已创建：${outcome.htmlUrl}"
                }
            }
            prUrl?.let { url ->
                Text(
                    text = url,
                    color = palette.accent,
                    fontSize = 12.5.sp,
                    modifier = Modifier.clickable { onOpenUrl(url) },
                )
            }
        }
    }

    pendingApproval?.let { request ->
        AlertDialog(
            onDismissRequest = { approvalHolder.answer(false) },
            title = { Text(request.operation.label) },
            text = {
                Text(
                    text = request.title +
                        if (request.detail.isNotBlank()) "\n${request.detail}" else "",
                )
            },
            confirmButton = {
                TextButton(onClick = { approvalHolder.answer(true) }) { Text("批准") }
            },
            dismissButton = {
                TextButton(onClick = { approvalHolder.answer(false) }) { Text("拒绝") }
            },
        )
    }
}

/** 审批挂起桥：闸门回调挂起，用户在确认框点了才返回。 */
private class ApprovalHolder {
    val requestState = mutableStateOf<GitWriteRequest?>(null)
    private var deferred: CompletableDeferred<Boolean>? = null

    suspend fun ask(request: GitWriteRequest): Boolean {
        val pending = CompletableDeferred<Boolean>()
        deferred = pending
        requestState.value = request
        return try {
            pending.await()
        } finally {
            requestState.value = null
            deferred = null
        }
    }

    fun answer(approved: Boolean) {
        deferred?.complete(approved)
    }
}

@Composable
private fun TokenField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("GitHub token（私有仓/PR 用，只存内存）") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GitActionChip(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (enabled) palette.accentSoft else palette.surfaceGlass,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (enabled) palette.textPrimary else palette.textMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
