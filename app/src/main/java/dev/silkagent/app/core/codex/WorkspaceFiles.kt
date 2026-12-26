package dev.silkagent.app.core.codex

import java.io.File

/**
 * APP 私有工作区（filesDir/workspace）的文件层：模型工具与文件页签共用。
 * 只依赖 java.io.File、无 Android 依赖，可直接 JVM 单测（见 WorkspaceFilesTest）。
 *
 * 安全边界：所有相对路径都经 [resolve] 做 canonical 校验，绝对路径、
 * `..` 穿越、符号链接跳出工作区一律拒绝。写文件自动生成 unified diff
 * 存到 `.silkcode/last-change.patch`，Diff 页签直接能看最近一次变更。
 */
object WorkspaceFiles {

    const val PATCH_RELATIVE_PATH = ".silkcode/last-change.patch"
    private const val MAX_READ_BYTES = 256 * 1024
    private const val MAX_WRITE_BYTES = 1024 * 1024
    private const val MAX_LIST_ENTRIES = 500

    /** 建工作区目录；为空时放一个 README 示例（只写一次）。返回工作区根目录。 */
    fun ensureWorkspace(root: File): File {
        if (!root.exists()) root.mkdirs()
        if (root.listFiles().isNullOrEmpty()) {
            runCatching {
                File(root, "README.md").writeText(
                    """
                    # SilkCode 工作区

                    这是 SilkCode 的 APP 私有工作区（filesDir/workspace）。

                    - 对话里让模型用 workspace_list / workspace_read / workspace_write 工具在这里建改文件。
                    - 「文件」页签可浏览、编辑、新建、删除这里的文件。
                    - 模型每次写文件自动生成 diff 到 .silkcode/last-change.patch，「Diff」页签可看。
                    - 「终端」页签可在工作区目录里跑受限命令（审批模式联动，15 秒超时）。
                    """.trimIndent() + "\n",
                )
            }
        }
        return root
    }

    /**
     * 把工作区相对路径解析成真实文件；越界返回 null。
     * 空路径 / "." 表示工作区根目录本身（供 list 用），写操作另行拒绝根目录。
     */
    fun resolve(root: File, relativePath: String): File? {
        val cleaned = relativePath.trim().replace('\\', '/')
        if (cleaned.isEmpty() || cleaned == ".") return root.canonicalFile
        if (cleaned.startsWith("/") || cleaned.contains('\u0000')) return null
        val canonicalRoot = root.canonicalFile
        val target = File(canonicalRoot, cleaned).canonicalFile
        val rootPath = canonicalRoot.path
        return if (target.path == rootPath || target.path.startsWith(rootPath + File.separator)) {
            target
        } else {
            null
        }
    }

    /** 列工作区文件树（文本格式回给模型）。subPath 为空列全部。 */
    fun listText(root: File, subPath: String = ""): String {
        ensureWorkspace(root)
        val start = resolve(root, subPath) ?: return "已拦截：路径不在工作区内：$subPath"
        if (!start.exists()) return "路径不存在：${subPath.ifBlank { "." }}"
        if (start.isFile) return "${relativeOf(root, start)}（文件，${start.length()} 字节）"
        val lines = mutableListOf<String>()
        var truncated = false
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles()
                ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                .orEmpty()
            for (child in children) {
                if (lines.size >= MAX_LIST_ENTRIES) {
                    truncated = true
                    return
                }
                val indent = "  ".repeat(depth)
                lines += if (child.isDirectory) {
                    "$indent${child.name}/"
                } else {
                    "$indent${child.name}（${child.length()} 字节）"
                }
                if (child.isDirectory) walk(child, depth + 1)
            }
        }
        walk(start, 0)
        if (lines.isEmpty()) return "工作区为空（${root.absolutePath}）"
        val header = "工作区 ${root.absolutePath}" +
            if (subPath.isNotBlank()) " 下的 $subPath" else ""
        return header + "：\n" + lines.joinToString("\n") +
            if (truncated) "\n…（超过 $MAX_LIST_ENTRIES 项，已截断）" else ""
    }

    /** 读文本文件回给模型；二进制拒绝、超限截断并注明。 */
    fun readText(root: File, relativePath: String): String {
        ensureWorkspace(root)
        val target = resolve(root, relativePath) ?: return "已拦截：路径不在工作区内：$relativePath"
        if (!target.isFile) return "文件不存在：$relativePath（先用 workspace_list 看有哪些文件）"
        val bytes = runCatching { target.readBytes() }
            .getOrElse { return "读取失败：${it.message ?: it.javaClass.simpleName}" }
        if (bytes.take(8192).any { it.toInt() == 0 }) {
            return "二进制文件，不返回文本内容：$relativePath（${bytes.size} 字节）"
        }
        val text = String(bytes.copyOf(minOf(bytes.size, MAX_READ_BYTES)), Charsets.UTF_8)
        return if (bytes.size > MAX_READ_BYTES) {
            text + "\n…（文件共 ${bytes.size} 字节，只返回前 $MAX_READ_BYTES 字节）"
        } else {
            text.ifEmpty { "（空文件）" }
        }
    }

    data class WriteOutcome(val message: String, val patchRelativePath: String?)

    /**
     * 写文本文件（新建或覆盖，父目录自动建）。覆盖/新建都生成 unified diff
     * 存到 [PATCH_RELATIVE_PATH]；内容无变化时不写 patch。
     */
    fun writeWithPatch(root: File, relativePath: String, content: String): WriteOutcome {
        ensureWorkspace(root)
        val target = resolve(root, relativePath)
            ?: return WriteOutcome("已拦截：路径不在工作区内：$relativePath", null)
        if (target.path == root.canonicalFile.path) {
            return WriteOutcome("路径不能为空或指向工作区根目录", null)
        }
        if (target.isDirectory) {
            return WriteOutcome("目标是目录，不能写文件：$relativePath", null)
        }
        val contentBytes = content.toByteArray(Charsets.UTF_8)
        if (contentBytes.size > MAX_WRITE_BYTES) {
            return WriteOutcome("内容过大（${contentBytes.size} 字节，上限 $MAX_WRITE_BYTES），未写入", null)
        }
        val existed = target.isFile
        val oldText = if (existed) {
            runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
        } else {
            null
        }
        if (existed && oldText == content) {
            return WriteOutcome("内容与现有文件相同，未改动：$relativePath", null)
        }
        val rel = relativeOf(root, target)
        val writeError = runCatching {
            target.parentFile?.mkdirs()
            target.writeBytes(contentBytes)
        }.exceptionOrNull()
        if (writeError != null) {
            return WriteOutcome("写入失败：${writeError.message ?: writeError.javaClass.simpleName}", null)
        }
        // 生成 diff 存 patch；patch 写失败不回滚文件本身，如实注明
        val diff = UnifiedDiffGenerator.generate(rel, oldText, content)
        var patchPath: String? = null
        var patchNote = ""
        if (diff.isNotEmpty()) {
            val patchFile = File(root, PATCH_RELATIVE_PATH)
            val patchError = runCatching {
                patchFile.parentFile?.mkdirs()
                patchFile.writeText(diff, Charsets.UTF_8)
            }.exceptionOrNull()
            if (patchError == null) {
                patchPath = PATCH_RELATIVE_PATH
            } else {
                patchNote = "（diff 生成成功但 patch 保存失败：${patchError.message}）"
            }
        }
        val action = if (existed) "已覆盖" else "已新建"
        val patchHint = if (patchPath != null) "，变更 diff 已存 $patchPath（Diff 页签可看）" else patchNote
        return WriteOutcome("$action $rel（${contentBytes.size} 字节）$patchHint", patchPath)
    }

    /** 删除工作区内文件（不删目录、不删根）。返回给 UI 的结果文案。 */
    fun deleteFile(root: File, relativePath: String): String {
        val target = resolve(root, relativePath) ?: return "已拦截：路径不在工作区内"
        if (target.path == root.canonicalFile.path) return "不能删除工作区根目录"
        if (!target.isFile) return "文件不存在或不是文件：$relativePath"
        return if (target.delete()) "已删除 $relativePath" else "删除失败：$relativePath"
    }

    fun relativeOf(root: File, file: File): String =
        file.canonicalFile.relativeTo(root.canonicalFile).path.replace(File.separatorChar, '/')
}
