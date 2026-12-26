package dev.silkagent.app.feature.git

import java.io.File

/**
 * Git 模块纯逻辑：不依赖 JGit / Android，可直接 JVM 单测。
 * 远程地址解析、目录名清洗、路径围栏都在这里，Repository 与面板共用。
 */
object GitLogic {

    private val SCP_LIKE = Regex("""^(?:[^@/]+@)?([^:/]+):(.+)$""")

    /**
     * 从远程地址解析 GitHub owner/repo。支持：
     * - https://github.com/owner/repo(.git)
     * - git@github.com:owner/repo(.git)
     * - ssh://git@github.com/owner/repo(.git)
     * 非 github.com 主机或格式不符返回 null（PR 功能只对 GitHub 开放）。
     */
    fun parseGitHubRemote(url: String?): GitHubRepoRef? {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val path: String = when {
            raw.contains("://") -> {
                val afterScheme = raw.substringAfter("://")
                val hostAndPath = afterScheme.substringAfter('@', afterScheme)
                val host = hostAndPath.substringBefore('/')
                if (!host.equals("github.com", ignoreCase = true)) return null
                hostAndPath.substringAfter('/', "")
            }
            else -> {
                val match = SCP_LIKE.matchEntire(raw) ?: return null
                if (!match.groupValues[1].equals("github.com", ignoreCase = true)) return null
                match.groupValues[2]
            }
        }
        val parts = path.trim('/').removeSuffix(".git").split('/').filter { it.isNotBlank() }
        if (parts.size != 2) return null
        val (owner, repo) = parts
        if (owner.isBlank() || repo.isBlank()) return null
        return GitHubRepoRef(owner, repo)
    }

    /** 从克隆地址推导本地目录名：取最后一段、去 .git、只留安全字符。 */
    fun repoDirNameFromUrl(url: String): String {
        val tail = url.trim().trimEnd('/').substringAfterLast('/').substringAfterLast(':')
        val cleaned = tail.removeSuffix(".git")
            .replace(Regex("""[^A-Za-z0-9._-]"""), "-")
            .trim('.', '-')
        return cleaned.ifBlank { "repo" }
    }

    /** 清洗用户给的目录名，杜绝分隔符与 .. 穿越；非法返回 null。 */
    fun sanitizeDirName(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
        if (trimmed.contains('/') || trimmed.contains('\\')) return null
        val cleaned = trimmed.replace(Regex("""[^A-Za-z0-9._-]"""), "-").trim('.', '-')
        return cleaned.ifBlank { null }
    }

    /**
     * 路径围栏：target 规范化后必须在 root 内（含 root 本身）。
     * 与 WorkspaceFiles.resolve 同语义，Git 模块自带一份避免跨包耦合细节。
     */
    fun isInsideRoot(root: File, target: File): Boolean {
        val rootPath = root.canonicalFile.path
        val targetPath = target.canonicalFile.path
        return targetPath == rootPath || targetPath.startsWith(rootPath + File.separator)
    }

    /** 分支名基本校验：拒绝空白、..、首尾斜杠、控制字符等明显非法输入。 */
    fun isValidBranchName(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || n.length > 200) return false
        if (n.startsWith("/") || n.endsWith("/") || n.endsWith(".lock")) return false
        if (n.contains("..") || n.contains("//") || n.contains("@{")) return false
        return n.none { it.isWhitespace() || it.isISOControl() || it in "~^:?*[\\" }
    }

    /** 提交信息校验：非空、首行不过长（只提醒不硬拦长正文）。 */
    fun validateCommitMessage(message: String): String? {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return "提交信息不能为空"
        if (trimmed.length > 10_000) return "提交信息过长"
        return null
    }
}
