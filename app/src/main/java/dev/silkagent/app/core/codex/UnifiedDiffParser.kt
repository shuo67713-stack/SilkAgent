package dev.silkagent.app.core.codex

/**
 * unified diff 文本解析器：git diff 输出 -> [FileDiff] 列表。
 * 纯 Kotlin、无 Android 依赖，可直接 JVM 单测（见 UnifiedDiffParserTest）。
 *
 * 覆盖：`diff --git` 分文件、`---/+++` 路径、rename from/to、
 * 新增/删除文件（/dev/null）、二进制文件、`@@` hunk 头（含省略计数）、
 * `\ No newline at end of file`。不处理合并冲突的 combined diff（`@@@`）。
 */
object UnifiedDiffParser {

    private val hunkHeader = Regex("""^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@ ?(.*)$""")

    fun parse(text: String): List<FileDiff> {
        if (text.isBlank()) return emptyList()
        val files = mutableListOf<FileDiff>()
        var current: FileBuilder? = null

        fun flush() {
            current?.let { files += it.build() }
            current = null
        }

        for (rawLine in text.lineSequence()) {
            val line = rawLine.removeSuffix("\r")
            when {
                line.startsWith("diff --git ") -> {
                    flush()
                    current = FileBuilder().apply { parseGitHeader(line) }
                }

                // 以下文件头只在 hunk 体外识别，避免把 hunk 内的 "--- x" 删除行误判
                line.startsWith("rename from ") && current?.inHunkBody() != true ->
                    current?.oldPath = line.removePrefix("rename from ").trim()

                line.startsWith("rename to ") && current?.inHunkBody() != true ->
                    current?.newPath = line.removePrefix("rename to ").trim()

                (line.startsWith("Binary files ") || line.startsWith("GIT binary patch")) &&
                    current?.inHunkBody() != true ->
                    current?.isBinary = true

                line.startsWith("--- ") && current?.inHunkBody() != true -> {
                    // 没有 diff --git 头的裸 unified diff 也能起一个文件
                    if (current == null) current = FileBuilder()
                    current?.oldPath = parsePathToken(line.removePrefix("--- "))
                }

                line.startsWith("+++ ") && current?.inHunkBody() != true ->
                    current?.newPath = parsePathToken(line.removePrefix("+++ "))

                else -> {
                    val match = hunkHeader.matchEntire(line)
                    if (match != null) {
                        if (current == null) current = FileBuilder()
                        current?.startHunk(match)
                    } else {
                        current?.addBodyLine(line)
                    }
                }
            }
        }
        flush()
        return files
    }

    /** `a/src/Main.kt` / `b/src/Main.kt` / `/dev/null` -> 相对路径或 null。 */
    private fun parsePathToken(token: String): String? {
        val path = token.trim().substringBefore('\t').trim().removeSurrounding("\"")
        if (path == "/dev/null") return null
        return path.removePrefix("a/").removePrefix("b/")
    }

    private class FileBuilder {
        var oldPath: String? = null
        var newPath: String? = null
        var isBinary: Boolean = false

        private val hunks = mutableListOf<DiffHunk>()
        private var hunk: HunkBuilder? = null

        fun parseGitHeader(line: String) {
            // diff --git a/<old> b/<new>（路径含空格时以 " b/" 为界，够用不求全）
            val rest = line.removePrefix("diff --git ").trim()
            val splitAt = rest.indexOf(" b/")
            if (splitAt > 0) {
                oldPath = parsePathToken(rest.substring(0, splitAt))
                newPath = parsePathToken(rest.substring(splitAt + 1))
            }
        }

        fun startHunk(match: MatchResult) {
            finishHunk()
            val (oldStart, oldCount, newStart, newCount, section) = match.destructured
            hunk = HunkBuilder(
                oldStart = oldStart.toInt(),
                oldCount = oldCount.toIntOrNull() ?: 1,
                newStart = newStart.toInt(),
                newCount = newCount.toIntOrNull() ?: 1,
                section = section.trim(),
            )
        }

        /** hunk 还没收满声明的行数时，正在 hunk 体内。 */
        fun inHunkBody(): Boolean = hunk?.isComplete() == false

        fun addBodyLine(line: String) {
            val builder = hunk ?: return
            if (builder.isComplete()) return
            when {
                line.startsWith("\\") -> Unit // "\ No newline at end of file"
                line.startsWith("+") -> builder.add(DiffLineKind.ADDITION, line.drop(1))
                line.startsWith("-") -> builder.add(DiffLineKind.DELETION, line.drop(1))
                line.startsWith(" ") -> builder.add(DiffLineKind.CONTEXT, line.drop(1))
                line.isEmpty() -> builder.add(DiffLineKind.CONTEXT, "")
                else -> Unit // index/mode 等元信息行，忽略
            }
        }

        private fun finishHunk() {
            hunk?.let { hunks += it.build() }
            hunk = null
        }

        fun build(): FileDiff {
            finishHunk()
            return FileDiff(
                oldPath = oldPath,
                newPath = newPath,
                hunks = hunks.toList(),
                isBinary = isBinary,
            )
        }
    }

    private class HunkBuilder(
        private val oldStart: Int,
        private val oldCount: Int,
        private val newStart: Int,
        private val newCount: Int,
        private val section: String,
    ) {
        private val lines = mutableListOf<DiffLine>()
        private var oldLineNo = oldStart
        private var newLineNo = newStart

        fun isComplete(): Boolean =
            oldLineNo - oldStart >= oldCount && newLineNo - newStart >= newCount

        fun add(kind: DiffLineKind, content: String) {
            lines += when (kind) {
                DiffLineKind.CONTEXT -> DiffLine(kind, content, oldLineNo++, newLineNo++)
                DiffLineKind.ADDITION -> DiffLine(kind, content, null, newLineNo++)
                DiffLineKind.DELETION -> DiffLine(kind, content, oldLineNo++, null)
            }
        }

        fun build(): DiffHunk = DiffHunk(
            oldStart = oldStart,
            oldCount = oldCount,
            newStart = newStart,
            newCount = newCount,
            section = section,
            lines = lines.toList(),
        )
    }
}
