package dev.silkagent.app.feature.platform

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallelWorkspaceTest {

    @Test
    fun copyMergeNewAndUnchanged() {
        val filesDir = Files.createTempDirectory("silkcode-parallel-test").toFile()
        val main = File(filesDir, "workspace").apply { mkdirs() }
        File(main, "a.txt").writeText("main-a")
        val store = ParallelWorkspaceStore(filesDir)

        val copy = store.createCopy("task1")
        assertEquals(1, copy.fileCount)
        assertEquals(listOf("task1"), store.list().map { it.name })

        val copyDir = store.resolve("task1")!!
        File(copyDir, "new.txt").writeText("from-copy")

        val report = store.mergeBack("task1")
        assertEquals(listOf("new.txt"), report.copied)
        assertEquals(1, report.unchangedCount)
        assertFalse(report.hasConflicts)
        assertEquals("from-copy", File(main, "new.txt").readText())
        assertEquals("main-a", File(main, "a.txt").readText())

        assertTrue(store.delete("task1"))
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun mergeConflictKeepsBothVersions() {
        val filesDir = Files.createTempDirectory("silkcode-parallel-conflict").toFile()
        val main = File(filesDir, "workspace").apply { mkdirs() }
        File(main, "a.txt").writeText("main-version")
        val store = ParallelWorkspaceStore(filesDir)
        store.createCopy("task2")

        // 副本和主工作区同时改同一文件。
        File(store.resolve("task2")!!, "a.txt").writeText("copy-version")
        File(main, "a.txt").writeText("main-edited")

        val report = store.mergeBack("task2")
        assertTrue(report.hasConflicts)
        assertEquals(1, report.conflicts.size)
        assertEquals("a.txt", report.conflicts[0].relativePath)
        // 原文件不被覆盖，副本版本另存。
        assertEquals("main-edited", File(main, "a.txt").readText())
        val kept = File(main, report.conflicts[0].keptCopyRelativePath)
        assertEquals("copy-version", kept.readText())
    }

    @Test(expected = IllegalArgumentException::class)
    fun illegalCopyNameRejected() {
        val filesDir = Files.createTempDirectory("silkcode-parallel-name").toFile()
        ParallelWorkspaceStore(filesDir).createCopy("../escape")
    }
}
