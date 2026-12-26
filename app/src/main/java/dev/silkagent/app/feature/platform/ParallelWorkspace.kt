package dev.silkagent.app.feature.platform

import java.io.File
import java.security.MessageDigest

/**
 * 并行工作区（Codex worktree 的移动端等价物）：把主工作区复制成独立
 * 副本目录，多个任务各改各的，完事再文件级合并回主工作区。
 *
 * 整合点：
 * 1. 构造：`ParallelWorkspaceStore(context.filesDir)`，副本在
 *    `filesDir/workspaces-parallel/<name>`。
 * 2. 任务启动时可选「在副本里跑」：[createCopy] 后把副本目录作为该
 *    任务的工作区根传给 Agent 工具层；任务结束调 [mergeBack] 并把
 *    [MergeReport] 展示给用户（冲突文件保留两份，绝不静默覆盖）。
 * 3. 全部同步 IO，Dispatchers.IO 调用；无需 Manifest 权限。
 *
 * 合并策略（文件级）：
 * - 副本新增文件 -> 复制到主工作区；
 * - 两边内容相同（SHA-256 一致）-> 不动，计入 unchanged；
 * - 两边内容不同 -> 主工作区原文件保留，副本版本写为
 *   `<原名>.conflict-<副本名>`（再撞名加序号），计入 conflicts 报告；
 * - 副本里删掉的文件不向主工作区传播删除（防误删，报告里注明）。
 */
data class ParallelWorkspaceInfo(
    val name: String,
    val dir: File,
    val fileCount: Int,
    val sizeBytes: Long,
)

data class MergeConflict(
    val relativePath: String,
    /** 副本版本在主工作区里的落点（相对路径），原文件未被覆盖。 */
    val keptCopyRelativePath: String,
)

data class MergeReport(
    val copied: List<String>,
    val conflicts: List<MergeConflict>,
    val unchangedCount: Int,
) {
    val hasConflicts: Boolean get() = conflicts.isNotEmpty()
}

class ParallelWorkspaceStore(
    filesDir: File,
    private val mainWorkspaceDir: File = File(filesDir, "workspace"),
    private val copiesRootDir: File = File(filesDir, "workspaces-parallel"),
) {

    /** 复制主工作区为名为 [name] 的独立副本。重名抛 IllegalArgumentException。 */
    fun createCopy(name: String): ParallelWorkspaceInfo {
        val dir = copyDir(name)
        require(!dir.exists()) { "并行工作区已存在: $name" }
        dir.mkdirs()
        mainWorkspaceDir.mkdirs()
        copyTree(mainWorkspaceDir, dir)
        return infoOf(name, dir)
    }

    fun list(): List<ParallelWorkspaceInfo> {
        val dirs = copiesRootDir.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.filter { NAME_REGEX.matches(it.name) }
            .map { infoOf(it.name, it) }
            .sortedBy { it.name }
    }

    /** 副本目录（供任务工具层当工作区根）。不存在返回 null。 */
    fun resolve(name: String): File? {
        val dir = copyDir(name)
        return if (dir.isDirectory) dir else null
    }

    fun delete(name: String): Boolean {
        val dir = copyDir(name)
        if (!dir.exists()) return false
        return dir.deleteRecursively()
    }

    /** 把副本合并回主工作区，策略见文件头。副本本身保留，删不删由调用方定。 */
    fun mergeBack(name: String): MergeReport {
        val copyRoot = copyDir(name)
        require(copyRoot.isDirectory) { "并行工作区不存在: $name" }
        mainWorkspaceDir.mkdirs()
        val copied = mutableListOf<String>()
        val conflicts = mutableListOf<MergeConflict>()
        var unchanged = 0

        val copyCanonical = copyRoot.canonicalFile
        copyRoot.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.path }
            .forEach { file ->
                val canonical = file.canonicalFile
                if (!canonical.path.startsWith(copyCanonical.path + File.separator)) {
                    return@forEach // 符号链接逃逸，跳过
                }
                val relative = canonical.relativeTo(copyCanonical).path
                    .replace(File.separatorChar, '/')
                val target = WorkspaceCheckpointStore.safeResolve(mainWorkspaceDir, relative)
                    ?: return@forEach
                when {
                    !target.exists() -> {
                        target.parentFile?.mkdirs()
                        canonical.copyTo(target, overwrite = false)
                        copied += relative
                    }
                    sha256(canonical) == sha256(target) -> unchanged++
                    else -> {
                        val kept = conflictTarget(target, name)
                        kept.parentFile?.mkdirs()
                        canonical.copyTo(kept, overwrite = false)
                        conflicts += MergeConflict(
                            relativePath = relative,
                            keptCopyRelativePath = kept.relativeTo(
                                mainWorkspaceDir.canonicalFile,
                            ).path.replace(File.separatorChar, '/'),
                        )
                    }
                }
            }
        return MergeReport(copied = copied, conflicts = conflicts, unchangedCount = unchanged)
    }

    private fun conflictTarget(target: File, copyName: String): File {
        var candidate = File(target.parentFile, "${target.name}.conflict-$copyName")
        var seq = 2
        while (candidate.exists()) {
            candidate = File(target.parentFile, "${target.name}.conflict-$copyName-$seq")
            seq++
        }
        return candidate
    }

    private fun copyTree(source: File, dest: File) {
        val sourceCanonical = source.canonicalFile
        source.walkTopDown().forEach { file ->
            val canonical = file.canonicalFile
            if (canonical.path != sourceCanonical.path &&
                !canonical.path.startsWith(sourceCanonical.path + File.separator)
            ) {
                return@forEach
            }
            val relative = canonical.relativeTo(sourceCanonical).path
            if (relative.isEmpty()) return@forEach
            val target = File(dest, relative)
            if (canonical.isDirectory) {
                target.mkdirs()
            } else if (canonical.isFile) {
                target.parentFile?.mkdirs()
                canonical.copyTo(target, overwrite = false)
            }
        }
    }

    private fun infoOf(name: String, dir: File): ParallelWorkspaceInfo {
        var count = 0
        var size = 0L
        dir.walkTopDown().filter { it.isFile }.forEach {
            count++
            size += it.length()
        }
        return ParallelWorkspaceInfo(name = name, dir = dir, fileCount = count, sizeBytes = size)
    }

    private fun copyDir(name: String): File {
        require(NAME_REGEX.matches(name)) {
            "非法并行工作区名（只允许字母数字、-、_，1-40 位）: $name"
        }
        return File(copiesRootDir, name)
    }

    companion object {
        private val NAME_REGEX = Regex("[A-Za-z0-9_-]{1,40}")

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
