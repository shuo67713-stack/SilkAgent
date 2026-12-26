package dev.silkagent.app.feature.platform

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceCheckpointTest {

    private fun tempStore(clock: () -> Long = { 1_700_000_000_000L }): Pair<File, WorkspaceCheckpointStore> {
        val filesDir = Files.createTempDirectory("silkcode-checkpoint-test").toFile()
        return filesDir to WorkspaceCheckpointStore(filesDir, clock = clock)
    }

    @Test
    fun createListRestoreDelete() {
        val (filesDir, store) = tempStore()
        val workspace = File(filesDir, "workspace").apply { mkdirs() }
        File(workspace, "a.txt").writeText("hello")
        File(workspace, "sub").mkdirs()
        File(workspace, "sub/b.txt").writeText("world")

        val info = store.create("第一版")
        assertEquals(2, info.fileCount)
        assertEquals(listOf(info.id), store.list().map { it.id })
        assertEquals("第一版", store.list().first().note)

        // 改动工作区后恢复，应回到快照内容，且恢复前自动快照可查。
        File(workspace, "a.txt").writeText("changed")
        File(workspace, "extra.txt").writeText("extra")
        val auto = store.restore(info.id)
        assertEquals("hello", File(workspace, "a.txt").readText())
        assertFalse(File(workspace, "extra.txt").exists())
        assertTrue(store.list().any { it.id == auto.id })

        assertTrue(store.delete(info.id))
        assertFalse(store.list().any { it.id == info.id })
    }

    @Test
    fun sameMillisecondSnapshotsDoNotOverwrite() {
        val (filesDir, store) = tempStore()
        File(filesDir, "workspace").mkdirs()
        val first = store.create("一")
        val second = store.create("二")
        assertTrue(first.id != second.id)
        assertEquals(2, store.list().size)
    }

    @Test
    fun restoreSkipsZipSlipEntries() {
        val (filesDir, store) = tempStore()
        val workspace = File(filesDir, "workspace").apply { mkdirs() }
        File(workspace, "keep.txt").writeText("keep")
        val info = store.create("正常")

        // 手工往快照 zip 里塞一个穿越条目，再恢复：不得写到工作区外。
        val archive = File(filesDir, "checkpoints/${info.id}.zip")
        val evil = File(filesDir, "checkpoints/evil.zip")
        ZipOutputStream(evil.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("ok.txt"))
            zip.write("ok".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("../escaped.txt"))
            zip.write("escaped".toByteArray())
            zip.closeEntry()
        }
        evil.copyTo(archive, overwrite = true)

        store.restore(info.id)
        assertEquals("ok", File(workspace, "ok.txt").readText())
        assertFalse(File(filesDir, "escaped.txt").exists())
    }

    @Test
    fun safeRelativePathRules() {
        assertTrue(WorkspaceCheckpointStore.isSafeRelativePath("a/b.txt"))
        assertFalse(WorkspaceCheckpointStore.isSafeRelativePath("../a.txt"))
        assertFalse(WorkspaceCheckpointStore.isSafeRelativePath("a/../b.txt"))
        assertFalse(WorkspaceCheckpointStore.isSafeRelativePath("/etc/passwd"))
        assertFalse(WorkspaceCheckpointStore.isSafeRelativePath("a\\b.txt"))
        assertFalse(WorkspaceCheckpointStore.isSafeRelativePath(""))
        assertFalse(WorkspaceCheckpointStore.isSafeRelativePath("C:/windows"))
    }
}
