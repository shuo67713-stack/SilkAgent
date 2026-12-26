package dev.silkagent.app.feature.git

import dev.silkagent.app.core.codex.FileDiff
import dev.silkagent.app.core.codex.GitChangeKind
import dev.silkagent.app.core.codex.GitStatusEntry
import dev.silkagent.app.core.codex.UnifiedDiffParser
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ListBranchCommand
import org.eclipse.jgit.api.errors.GitAPIException
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.BranchTrackingStatus
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.transport.PushResult
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider

/**
 * Git 仓库操作实现（JGit 路线，纯 Java，无需系统 git 二进制，安卓可用）。
 *
 * 依赖（整合者加进 app/build.gradle.kts，本模块不改 gradle）：
 *   implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.0.202406032230-r")
 * 选 6.10 的理由：6.x 以 Java 11 为基线，与安卓 API 26+ 运行时兼容性最好；
 * 7.x 起要求 Java 17 字节码/新 API，安卓 ART 上风险高。传递依赖 JavaEWAH、
 * slf4j-api 均可直接进 APK；SSH（org.eclipse.jgit.ssh.jsch）与 GPG 签名是
 * 可选依赖，本模块只走 HTTPS，不引入。
 *
 * 审批整合点：所有写方法（init/clone/add/commit/push/pull/checkout/
 * createBranch）执行前先调 [ensureApproved] 过 [gate]；拒绝抛
 * [GitApprovalDeniedException] 且不产生副作用。读方法不拦截。
 * Agent 工具层接入时，把 git_commit/git_push 等登记为 KernelToolBus 写类工具，
 * 闸门回调接现有审批卡即可，语义与 workspace_write 一致。
 *
 * 线程：全部 suspend + IO 调度；JGit 对象用完即关，不跨线程持有。
 * 凭据：token 只进 UsernamePasswordCredentialsProvider 内存，不落盘不打日志。
 */
class GitRepository(
    private val workspaceRoot: File,
    private val gate: GitApprovalGate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    // ---------- 读操作（不拦截） ----------

    /** 目录是否已是 Git 仓库（.git 存在且能打开）。 */
    fun isRepository(dir: File): Boolean =
        File(dir, ".git").exists() && GitLogic.isInsideRoot(workspaceRoot, dir)

    /** 工作区根或其一级子目录里找仓库，供面板自动定位。 */
    fun findRepositories(): List<File> {
        val found = mutableListOf<File>()
        if (File(workspaceRoot, ".git").exists()) found += workspaceRoot
        workspaceRoot.listFiles()
            ?.filter { it.isDirectory && File(it, ".git").exists() }
            ?.sortedBy { it.name.lowercase() }
            ?.let { found += it }
        return found
    }

    suspend fun snapshot(repoDir: File): GitRepoSnapshot = withContext(ioDispatcher) {
        openGit(repoDir).use { git ->
            val repo = git.repository
            val status = git.status().call()
            val branch = repo.branch
            val tracking = branch?.let { BranchTrackingStatus.of(repo, it) }
            GitRepoSnapshot(
                repoPath = repoDir.canonicalPath,
                currentBranch = branch,
                remoteUrl = repo.config.getString("remote", "origin", "url"),
                isClean = status.isClean,
                entries = statusEntries(status),
                branches = branchInfos(git),
                ahead = tracking?.aheadCount,
                behind = tracking?.behindCount,
                headSha = repo.resolve("HEAD")?.name,
            )
        }
    }

    suspend fun status(repoDir: File): List<GitStatusEntry> = withContext(ioDispatcher) {
        openGit(repoDir).use { git -> statusEntries(git.status().call()) }
    }

    /**
     * unified diff 文本 + 解析后的 FileDiff 列表（复用现有 UnifiedDiffParser，
     * Diff 页签可直接渲染）。staged=true 看已暂存区，否则看工作区未暂存。
     * 注意：未跟踪文件不进 git diff（与桌面 git 一致），面板在状态列表里单独标 U。
     */
    suspend fun diff(repoDir: File, staged: Boolean = false): Pair<String, List<FileDiff>> =
        withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                val entries: List<DiffEntry> = git.diff().setCached(staged).call()
                if (entries.isEmpty()) return@withContext "" to emptyList()
                val out = ByteArrayOutputStream()
                DiffFormatter(out).use { formatter ->
                    formatter.setRepository(git.repository)
                    formatter.format(entries)
                }
                val text = out.toString(Charsets.UTF_8.name())
                val capped = if (text.length > MAX_DIFF_CHARS) {
                    text.take(MAX_DIFF_CHARS) + "\n…（diff 过长，已截断）\n"
                } else {
                    text
                }
                capped to UnifiedDiffParser.parse(capped)
            }
        }

    suspend fun branches(repoDir: File): List<GitBranchInfo> = withContext(ioDispatcher) {
        openGit(repoDir).use { git -> branchInfos(git) }
    }

    suspend fun log(repoDir: File, maxCount: Int = 30): List<GitCommitInfo> =
        withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                if (git.repository.resolve("HEAD") == null) return@withContext emptyList()
                git.log().setMaxCount(maxCount.coerceIn(1, 200)).call().map { commit ->
                    GitCommitInfo(
                        sha = commit.name,
                        shortSha = commit.name.take(8),
                        message = commit.shortMessage.orEmpty(),
                        authorName = commit.authorIdent?.name.orEmpty(),
                        authorEmail = commit.authorIdent?.emailAddress.orEmpty(),
                        epochSeconds = commit.commitTime.toLong(),
                    )
                }
            }
        }

    // ---------- 写操作（全部过审批闸门） ----------

    suspend fun init(repoDir: File): File {
        ensureApproved(GitWriteOperation.INIT, "在 ${repoDir.name} 初始化 Git 仓库", repoDir.path)
        return withContext(ioDispatcher) {
            requireInsideRoot(repoDir)
            repoDir.mkdirs()
            Git.init().setDirectory(repoDir).call().close()
            repoDir
        }
    }

    /**
     * 克隆到工作区根下的子目录（目录名由地址推导或显式给）。
     * 公开仓可无凭据；私有仓传 token。目标已存在且非空直接报错，不覆盖。
     */
    suspend fun clone(
        url: String,
        credentials: GitCredentials = GitCredentials(),
        dirName: String? = null,
    ): File {
        val name = dirName?.let { GitLogic.sanitizeDirName(it) }
            ?: GitLogic.repoDirNameFromUrl(url)
        val target = File(workspaceRoot, name)
        ensureApproved(
            GitWriteOperation.CLONE,
            "克隆 $url",
            "目标目录：${target.path}" + if (credentials.hasToken) "（带 token）" else "（公开仓）",
        )
        return withContext(ioDispatcher) {
            requireInsideRoot(target)
            check(!target.exists() || target.listFiles().isNullOrEmpty()) {
                "目标目录已存在且非空：${target.path}"
            }
            target.mkdirs()
            try {
                Git.cloneRepository()
                    .setURI(url.trim())
                    .setDirectory(target)
                    .setCredentialsProvider(credentialsProvider(credentials))
                    .call()
                    .close()
            } catch (e: GitAPIException) {
                throw IllegalStateException("克隆失败：${e.message}", e)
            }
            target
        }
    }

    /** 暂存全部变更（含已跟踪文件的删除）。paths 非空时只暂存指定路径。 */
    suspend fun addAll(repoDir: File, paths: List<String> = emptyList()) {
        ensureApproved(
            GitWriteOperation.ADD,
            if (paths.isEmpty()) "暂存全部变更" else "暂存 ${paths.size} 个文件",
            paths.joinToString("\n").ifBlank { repoDir.path },
        )
        withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                val patterns = paths.ifEmpty { listOf(".") }
                git.add().apply { patterns.forEach { addFilepattern(it) } }.call()
                // setUpdate=true 才能把已跟踪文件的删除也暂存进去
                git.add().setUpdate(true).apply {
                    patterns.forEach { addFilepattern(it) }
                }.call()
            }
        }
    }

    /**
     * 提交已暂存变更。authorName/authorEmail 留空时读仓库 config，
     * 再空则用 SilkCode 占位身份（面板应引导用户填自己的）。
     * 返回新提交信息。无暂存变更时抛错，不产生空提交。
     */
    suspend fun commit(
        repoDir: File,
        message: String,
        authorName: String = "",
        authorEmail: String = "",
    ): GitCommitInfo {
        GitLogic.validateCommitMessage(message)?.let { throw IllegalArgumentException(it) }
        ensureApproved(GitWriteOperation.COMMIT, "提交：${message.trim().lineSequence().first()}", repoDir.path)
        return withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                val status = git.status().call()
                val stagedCount = status.added.size + status.changed.size + status.removed.size
                check(stagedCount > 0) { "没有已暂存的变更，先暂存再提交" }
                val config = git.repository.config
                val name = authorName.ifBlank { config.getString("user", null, "name").orEmpty() }
                    .ifBlank { "SilkCode" }
                val email = authorEmail.ifBlank { config.getString("user", null, "email").orEmpty() }
                    .ifBlank { "silkcode@localhost" }
                val commit = git.commit()
                    .setMessage(message.trim())
                    .setAuthor(name, email)
                    .setCommitter(name, email)
                    .call()
                GitCommitInfo(
                    sha = commit.name,
                    shortSha = commit.name.take(8),
                    message = commit.shortMessage.orEmpty(),
                    authorName = name,
                    authorEmail = email,
                    epochSeconds = commit.commitTime.toLong(),
                )
            }
        }
    }

    suspend fun checkout(repoDir: File, branch: String) {
        ensureApproved(GitWriteOperation.CHECKOUT, "切换到分支 $branch", repoDir.path)
        withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                // 远程分支 origin/xxx：本地没有时建跟踪分支
                val localName = branch.removePrefix("origin/")
                val existsLocal = git.branchList().call()
                    .any { Repository.shortenRefName(it.name) == localName }
                git.checkout()
                    .setName(localName)
                    .setCreateBranch(!existsLocal && branch.startsWith("origin/"))
                    .apply {
                        if (!existsLocal && branch.startsWith("origin/")) {
                            setStartPoint(branch)
                            setUpstreamMode(
                                org.eclipse.jgit.api.CreateBranchCommand.SetupUpstreamMode.TRACK,
                            )
                        }
                    }
                    .call()
            }
        }
    }

    suspend fun createBranch(repoDir: File, branch: String, checkoutAfter: Boolean = true) {
        require(GitLogic.isValidBranchName(branch)) { "分支名不合法：$branch" }
        ensureApproved(GitWriteOperation.CREATE_BRANCH, "新建分支 $branch", repoDir.path)
        withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                if (checkoutAfter) {
                    git.checkout().setCreateBranch(true).setName(branch.trim()).call()
                } else {
                    git.branchCreate().setName(branch.trim()).call()
                }
            }
        }
    }

    /** 推送当前分支到 origin。被拒（non-fast-forward 等）在结果里明示，不吞。 */
    suspend fun push(
        repoDir: File,
        credentials: GitCredentials = GitCredentials(),
        remote: String = "origin",
    ): GitPushOutcome {
        ensureApproved(GitWriteOperation.PUSH, "推送到 $remote", repoDir.path)
        return withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                val branch = git.repository.branch
                    ?: throw IllegalStateException("当前不在任何分支上（detached HEAD），不能推送")
                val results: Iterable<PushResult> = git.push()
                    .setRemote(remote)
                    .setCredentialsProvider(credentialsProvider(credentials))
                    .setRefSpecs(RefSpec("refs/heads/$branch:refs/heads/$branch"))
                    .call()
                val updates = mutableListOf<String>()
                val messages = StringBuilder()
                for (result in results) {
                    if (result.messages.isNotBlank()) messages.appendLine(result.messages.trim())
                    for (update in result.remoteUpdates) {
                        updates += "${update.remoteName}: ${update.status}" +
                            (update.message?.let { "（$it）" } ?: "")
                        check(
                            update.status == RemoteRefUpdate.Status.OK ||
                                update.status == RemoteRefUpdate.Status.UP_TO_DATE,
                        ) { "推送被拒：${update.remoteName} ${update.status} ${update.message.orEmpty()}" }
                    }
                }
                GitPushOutcome(branch, remote, updates, messages.toString().trim())
            }
        }
    }

    /** 拉取当前分支。冲突时 successful=false 并在 detail 说明，不自动解冲突。 */
    suspend fun pull(
        repoDir: File,
        credentials: GitCredentials = GitCredentials(),
        remote: String = "origin",
    ): GitPullOutcome {
        ensureApproved(GitWriteOperation.PULL, "从 $remote 拉取", repoDir.path)
        return withContext(ioDispatcher) {
            openGit(repoDir).use { git ->
                val result = git.pull()
                    .setRemote(remote)
                    .setCredentialsProvider(credentialsProvider(credentials))
                    .call()
                val detail = when {
                    result.isSuccessful -> "拉取成功（${result.mergeResult?.mergeStatus ?: "已是最新"}）"
                    result.mergeResult != null ->
                        "合并未完成：${result.mergeResult.mergeStatus}，冲突文件：" +
                            (result.mergeResult.conflicts?.keys?.joinToString(", ") ?: "无")
                    result.rebaseResult != null -> "变基未完成：${result.rebaseResult.status}"
                    else -> "拉取未成功，详情见仓库状态"
                }
                GitPullOutcome(result.isSuccessful, detail)
            }
        }
    }

    // ---------- 内部 ----------

    private suspend fun ensureApproved(op: GitWriteOperation, title: String, detail: String) {
        val request = GitWriteRequest(op, title, detail)
        if (!gate.approve(request)) throw GitApprovalDeniedException(request)
    }

    private fun requireInsideRoot(dir: File) {
        require(GitLogic.isInsideRoot(workspaceRoot, dir)) {
            "仓库目录必须在工作区内：${dir.path}"
        }
    }

    private fun openGit(repoDir: File): Git {
        requireInsideRoot(repoDir)
        check(File(repoDir, ".git").exists()) { "不是 Git 仓库：${repoDir.path}" }
        return Git.open(repoDir)
    }

    private fun credentialsProvider(
        credentials: GitCredentials,
    ): UsernamePasswordCredentialsProvider? {
        if (!credentials.hasToken) return null
        // GitHub HTTPS token 约定：用户名任意，x-access-token 为官方推荐
        val user = credentials.username.ifBlank { "x-access-token" }
        return UsernamePasswordCredentialsProvider(user, credentials.token)
    }

    private fun branchInfos(git: Git): List<GitBranchInfo> {
        val current = git.repository.branch
        return git.branchList().setListMode(ListBranchCommand.ListMode.ALL).call()
            .map { ref ->
                val short = Repository.shortenRefName(ref.name)
                GitBranchInfo(
                    name = short,
                    isCurrent = short == current,
                    isRemote = ref.name.startsWith("refs/remotes/"),
                )
            }
            .sortedWith(compareByDescending<GitBranchInfo> { it.isCurrent }.thenBy { it.name })
    }

    /** JGit Status 的各集合映射到现有 GitStatusEntry（staged 区分暂存/工作区）。 */
    private fun statusEntries(status: org.eclipse.jgit.api.Status): List<GitStatusEntry> {
        val entries = mutableListOf<GitStatusEntry>()
        status.added.forEach { entries += GitStatusEntry(it, GitChangeKind.ADDED, staged = true) }
        status.changed.forEach { entries += GitStatusEntry(it, GitChangeKind.MODIFIED, staged = true) }
        status.removed.forEach { entries += GitStatusEntry(it, GitChangeKind.DELETED, staged = true) }
        status.modified.forEach { entries += GitStatusEntry(it, GitChangeKind.MODIFIED, staged = false) }
        status.missing.forEach { entries += GitStatusEntry(it, GitChangeKind.DELETED, staged = false) }
        status.untracked.forEach { entries += GitStatusEntry(it, GitChangeKind.UNTRACKED, staged = false) }
        status.conflicting.forEach {
            entries += GitStatusEntry(it, GitChangeKind.CONFLICTED, staged = false)
        }
        return entries.sortedWith(compareBy({ it.path }, { !it.staged }))
    }

    private companion object {
        const val MAX_DIFF_CHARS = 512 * 1024
    }
}
