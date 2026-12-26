package dev.silkagent.app.core.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedDiffParserTest {

    @Test
    fun parsesSingleFileDiffWithLineNumbers() {
        val diffs = UnifiedDiffParser.parse(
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
        )

        assertEquals(1, diffs.size)
        val diff = diffs[0]
        assertEquals("app/src/Main.kt", diff.oldPath)
        assertEquals("app/src/Main.kt", diff.newPath)
        assertEquals(2, diff.additions)
        assertEquals(1, diff.deletions)
        assertFalse(diff.isBinary)

        val hunk = diff.hunks.single()
        assertEquals("fun main()", hunk.section)
        assertEquals(5, hunk.lines.size)
        assertEquals(DiffLine(DiffLineKind.CONTEXT, "fun main() {", 1, 1), hunk.lines[0])
        assertEquals(DiffLineKind.DELETION, hunk.lines[1].kind)
        assertEquals(2, hunk.lines[1].oldLineNo)
        assertNull(hunk.lines[1].newLineNo)
        assertEquals(DiffLineKind.ADDITION, hunk.lines[2].kind)
        assertNull(hunk.lines[2].oldLineNo)
        assertEquals(2, hunk.lines[2].newLineNo)
    }

    @Test
    fun parsesNewAndDeletedFiles() {
        val diffs = UnifiedDiffParser.parse(
            """
            diff --git a/new.txt b/new.txt
            new file mode 100644
            --- /dev/null
            +++ b/new.txt
            @@ -0,0 +1 @@
            +hello
            diff --git a/old.txt b/old.txt
            deleted file mode 100644
            --- a/old.txt
            +++ /dev/null
            @@ -1 +0,0 @@
            -bye
            """.trimIndent(),
        )

        assertEquals(2, diffs.size)
        assertNull(diffs[0].oldPath)
        assertEquals("new.txt", diffs[0].newPath)
        assertEquals(1, diffs[0].additions)
        assertEquals("old.txt", diffs[1].oldPath)
        assertNull(diffs[1].newPath)
        assertEquals(1, diffs[1].deletions)
    }

    @Test
    fun parsesRenameAndBinary() {
        val diffs = UnifiedDiffParser.parse(
            """
            diff --git a/before.kt b/after.kt
            similarity index 90%
            rename from before.kt
            rename to after.kt
            diff --git a/logo.png b/logo.png
            Binary files a/logo.png and b/logo.png differ
            """.trimIndent(),
        )

        assertEquals(2, diffs.size)
        assertEquals("before.kt", diffs[0].oldPath)
        assertEquals("after.kt", diffs[0].newPath)
        assertTrue(diffs[1].isBinary)
        assertEquals("logo.png", diffs[1].displayPath)
    }

    @Test
    fun deletedLineLookingLikeFileHeaderStaysInHunk() {
        val diffs = UnifiedDiffParser.parse(
            """
            diff --git a/doc.md b/doc.md
            --- a/doc.md
            +++ b/doc.md
            @@ -1,2 +1,1 @@
            --- not a header
             keep
            """.trimIndent(),
        )

        val diff = diffs.single()
        assertEquals("doc.md", diff.oldPath)
        assertEquals(1, diff.deletions)
        assertEquals("-- not a header", diff.hunks.single().lines[0].content)
    }

    @Test
    fun emptyInputParsesToEmptyList() {
        assertTrue(UnifiedDiffParser.parse("").isEmpty())
        assertTrue(UnifiedDiffParser.parse("  \n ").isEmpty())
    }
}

class AgentTaskStateMachineTest {

    private fun task(status: AgentTaskStatus) = AgentTask(
        id = "t1",
        title = "改问候语",
        prompt = "把 hello 改成 hello, codex",
        workspacePath = "/workspace/demo",
        status = status,
    )

    @Test
    fun happyPathQueuedToSucceededViaApproval() {
        val done = task(AgentTaskStatus.QUEUED)
            .transitionTo(AgentTaskStatus.RUNNING)
            .transitionTo(AgentTaskStatus.WAITING_APPROVAL)
            .transitionTo(AgentTaskStatus.RUNNING)
            .transitionTo(AgentTaskStatus.SUCCEEDED)
        assertTrue(done.status.isTerminal)
    }

    @Test(expected = IllegalStateException::class)
    fun terminalTaskCannotRunAgain() {
        task(AgentTaskStatus.SUCCEEDED).transitionTo(AgentTaskStatus.RUNNING)
    }

    @Test
    fun failedTaskCanBeRequeued() {
        val requeued = task(AgentTaskStatus.FAILED).transitionTo(AgentTaskStatus.QUEUED)
        assertEquals(AgentTaskStatus.QUEUED, requeued.status)
        assertFalse(requeued.status.isTerminal)
    }
}
