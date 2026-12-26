package dev.silkagent.app.core.codex

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceFilesTest {

    private fun tempRoot(): File = Files.createTempDirectory("silkcode-ws").toFile()

    @Test
    fun resolveRejectsTraversalAndAbsolutePaths() {
        val root = tempRoot()
        assertNull(WorkspaceFiles.resolve(root, "../outside.txt"))
        assertNull(WorkspaceFiles.resolve(root, "a/../../outside.txt"))
        assertNull(WorkspaceFiles.resolve(root, "/etc/passwd"))
        assertNotNull(WorkspaceFiles.resolve(root, "src/Main.kt"))
        assertNotNull(WorkspaceFiles.resolve(root, ""))
    }

    @Test
    fun writeCreatesFileAndPatchThenOverwriteUpdatesPatch() {
        val root = tempRoot()
        val created = WorkspaceFiles.writeWithPatch(root, "src/Main.kt", "fun main() {}\n")
        assertTrue(created.message.startsWith("已新建"))
        assertEquals(WorkspaceFiles.PATCH_RELATIVE_PATH, created.patchRelativePath)
        assertEquals("fun main() {}\n", File(root, "src/Main.kt").readText())
        val patch = File(root, WorkspaceFiles.PATCH_RELATIVE_PATH).readText()
        assertTrue(patch.contains("--- /dev/null"))
        assertTrue(patch.contains("+fun main() {}"))

        val overwritten = WorkspaceFiles.writeWithPatch(root, "src/Main.kt", "fun main() { println(1) }\n")
        assertTrue(overwritten.message.startsWith("已覆盖"))
        val patch2 = File(root, WorkspaceFiles.PATCH_RELATIVE_PATH).readText()
        assertTrue(patch2.contains("-fun main() {}"))
        assertTrue(patch2.contains("+fun main() { println(1) }"))

        val unchanged = WorkspaceFiles.writeWithPatch(root, "src/Main.kt", "fun main() { println(1) }\n")
        assertTrue(unchanged.message.contains("未改动"))
        assertNull(unchanged.patchRelativePath)
    }

    @Test
    fun writeOutsideWorkspaceIsBlocked() {
        val root = tempRoot()
        val outcome = WorkspaceFiles.writeWithPatch(root, "../evil.txt", "x")
        assertTrue(outcome.message.contains("已拦截"))
        assertFalse(File(root.parentFile, "evil.txt").exists())
    }

    @Test
    fun readAndListAndDeleteWork() {
        val root = tempRoot()
        WorkspaceFiles.writeWithPatch(root, "notes/a.md", "# hi\n")
        assertEquals("# hi\n", WorkspaceFiles.readText(root, "notes/a.md"))
        assertTrue(WorkspaceFiles.listText(root).contains("a.md"))
        assertTrue(WorkspaceFiles.readText(root, "missing.txt").contains("不存在"))
        assertTrue(WorkspaceFiles.deleteFile(root, "notes/a.md").startsWith("已删除"))
        assertFalse(File(root, "notes/a.md").exists())
        assertTrue(WorkspaceFiles.deleteFile(root, "../x").contains("已拦截"))
    }

    @Test
    fun ensureWorkspaceSeedsReadmeOnce() {
        val root = File(tempRoot(), "workspace")
        WorkspaceFiles.ensureWorkspace(root)
        assertTrue(File(root, "README.md").isFile)
        File(root, "README.md").writeText("mine")
        WorkspaceFiles.ensureWorkspace(root)
        assertEquals("mine", File(root, "README.md").readText())
    }
}
