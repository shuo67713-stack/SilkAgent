package dev.silkagent.app.core.codex

/**
 * unified diff 生成器：旧文本 + 新文本 -> 可被 [UnifiedDiffParser] 解析的 diff 文本。
 * 纯 Kotlin、无 Android 依赖，可直接 JVM 单测（见 UnifiedDiffGeneratorTest）。
 *
 * 实现：行级 LCS 动态规划求编辑脚本，再按上下文行数切 hunk。
 * 两边行数乘积超过 [MAX_LCS_CELLS] 时退化为整文件替换（删光旧行、加光新行），
 * 仍是合法 unified diff，只是没有上下文——避免大文件把内存打爆。
 */
object UnifiedDiffGenerator {

    private const val CONTEXT_LINES = 3
    private const val MAX_LCS_CELLS = 4_000_000

    private enum class Op { CONTEXT, DELETE, INSERT }

    private data class Edit(val op: Op, val text: String)

    /**
     * @param path 工作区相对路径，写进 diff --git 与 ---/+++ 头。
     * @param oldText 旧内容；null 表示新建文件（--- /dev/null）。
     * @param newText 新内容。
     * @return diff 文本；新旧完全相同时返回空字符串。
     */
    fun generate(path: String, oldText: String?, newText: String): String {
        if (oldText != null && oldText == newText) return ""
        val oldLines = oldText?.let { splitLines(it) } ?: emptyList()
        val newLines = splitLines(newText)
        val edits = editScript(oldLines, newLines)
        if (edits.all { it.op == Op.CONTEXT }) return ""

        val out = StringBuilder()
        out.appendLine("diff --git a/$path b/$path")
        out.appendLine(if (oldText == null) "--- /dev/null" else "--- a/$path")
        out.appendLine("+++ b/$path")
        for (range in hunkRanges(edits)) {
            val hunk = edits.subList(range.first, range.last + 1)
            val oldCount = hunk.count { it.op != Op.INSERT }
            val newCount = hunk.count { it.op != Op.DELETE }
            // hunk 起始行号：该 hunk 之前已消费的旧/新行数 + 1；
            // 计数为 0 时按 unified diff 惯例写起始为 0（如新文件 @@ -0,0 +1,N @@）。
            val oldBefore = edits.subList(0, range.first).count { it.op != Op.INSERT }
            val newBefore = edits.subList(0, range.first).count { it.op != Op.DELETE }
            val oldStart = if (oldCount == 0) 0 else oldBefore + 1
            val newStart = if (newCount == 0) 0 else newBefore + 1
            out.appendLine("@@ -$oldStart,$oldCount +$newStart,$newCount @@")
            for (edit in hunk) {
                val prefix = when (edit.op) {
                    Op.CONTEXT -> " "
                    Op.DELETE -> "-"
                    Op.INSERT -> "+"
                }
                out.appendLine(prefix + edit.text)
            }
        }
        return out.toString()
    }

    /** 按 \n 切行；末尾换行不产生空行，\r\n 的 \r 去掉。 */
    private fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val normalized = text.replace("\r\n", "\n")
        val lines = normalized.split("\n")
        return if (normalized.endsWith("\n")) lines.dropLast(1) else lines
    }

    private fun editScript(oldLines: List<String>, newLines: List<String>): List<Edit> {
        if (oldLines.isEmpty()) return newLines.map { Edit(Op.INSERT, it) }
        if (newLines.isEmpty()) return oldLines.map { Edit(Op.DELETE, it) }
        if (oldLines.size.toLong() * newLines.size.toLong() > MAX_LCS_CELLS) {
            return oldLines.map { Edit(Op.DELETE, it) } + newLines.map { Edit(Op.INSERT, it) }
        }
        // LCS 长度表（行优先一维滚动不够回溯，这里用完整二维表，上限已由 MAX_LCS_CELLS 卡住）
        val n = oldLines.size
        val m = newLines.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }
        val edits = mutableListOf<Edit>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                oldLines[i] == newLines[j] -> {
                    edits += Edit(Op.CONTEXT, oldLines[i]); i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    edits += Edit(Op.DELETE, oldLines[i]); i++
                }
                else -> {
                    edits += Edit(Op.INSERT, newLines[j]); j++
                }
            }
        }
        while (i < n) { edits += Edit(Op.DELETE, oldLines[i]); i++ }
        while (j < m) { edits += Edit(Op.INSERT, newLines[j]); j++ }
        return edits
    }

    /** 把编辑脚本切成 hunk：变更行前后保留 [CONTEXT_LINES] 行上下文，相邻变更合并。 */
    private fun hunkRanges(edits: List<Edit>): List<IntRange> {
        val changeIndexes = edits.indices.filter { edits[it].op != Op.CONTEXT }
        if (changeIndexes.isEmpty()) return emptyList()
        val ranges = mutableListOf<IntRange>()
        var start = maxOf(0, changeIndexes.first() - CONTEXT_LINES)
        var end = minOf(edits.lastIndex, changeIndexes.first() + CONTEXT_LINES)
        for (index in changeIndexes.drop(1)) {
            val nextStart = maxOf(0, index - CONTEXT_LINES)
            val nextEnd = minOf(edits.lastIndex, index + CONTEXT_LINES)
            if (nextStart <= end + 1) {
                end = maxOf(end, nextEnd)
            } else {
                ranges += start..end
                start = nextStart
                end = nextEnd
            }
        }
        ranges += start..end
        return ranges
    }
}
