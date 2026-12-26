package dev.silkagent.app.core.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedDiffGeneratorTest {

    @Test
    fun identicalTextProducesEmptyDiff() {
        assertEquals("", UnifiedDiffGenerator.generate("a.txt", "x\ny\n", "x\ny\n"))
    }

    @Test
    fun modifiedFileRoundTripsThroughParser() {
        val diff = UnifiedDiffGenerator.generate(
            path = "src/Main.kt",
            oldText = "fun main() {\n    println(\"hello\")\n}\n",
            newText = "fun main() {\n    println(\"hello, codex\")\n    println(\"diff works\")\n}\n",
        )
        val parsed = UnifiedDiffParser.parse(diff)
        assertEquals(1, parsed.size)
        assertEquals("src/Main.kt", parsed[0].oldPath)
        assertEquals("src/Main.kt", parsed[0].newPath)
        assertEquals(2, parsed[0].additions)
        assertEquals(1, parsed[0].deletions)
    }

    @Test
    fun newFileUsesDevNullAndZeroOldStart() {
        val diff = UnifiedDiffGenerator.generate("new.txt", null, "hello\nworld\n")
        assertTrue(diff.contains("--- /dev/null"))
        assertTrue(diff.contains("@@ -0,0 +1,2 @@"))
        val parsed = UnifiedDiffParser.parse(diff)
        assertEquals(1, parsed.size)
        assertEquals(null, parsed[0].oldPath)
        assertEquals(2, parsed[0].additions)
        assertEquals(0, parsed[0].deletions)
    }

    @Test
    fun distantChangesSplitIntoTwoHunksWithCorrectStarts() {
        val oldLines = (1..30).map { "line $it" }
        val newLines = oldLines.toMutableList().apply {
            this[1] = "changed 2"
            this[27] = "changed 28"
        }
        val diff = UnifiedDiffGenerator.generate(
            "big.txt",
            oldLines.joinToString("\n") + "\n",
            newLines.joinToString("\n") + "\n",
        )
        val parsed = UnifiedDiffParser.parse(diff)
        assertEquals(1, parsed.size)
        assertEquals(2, parsed[0].hunks.size)
        assertEquals(2, parsed[0].additions)
        assertEquals(2, parsed[0].deletions)
        // 第二个 hunk 应从第 25 行附近开始（28 - 3 上下文）
        assertEquals(25, parsed[0].hunks[1].oldStart)
    }

    @Test
    fun emptyNewTextDeletesAllLines() {
        val diff = UnifiedDiffGenerator.generate("a.txt", "x\ny\n", "")
        val parsed = UnifiedDiffParser.parse(diff)
        assertEquals(0, parsed[0].additions)
        assertEquals(2, parsed[0].deletions)
    }
}
