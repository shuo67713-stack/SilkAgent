package dev.silkagent.app.feature.platform

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 检查点 / 撤销：把工作区整目录打成 zip 快照，可列表、恢复、删除。
 *
 * 整合点（整合者照做，本文件不改现有文件）：
 * 1. 构造：`WorkspaceCheckpointStore(context.filesDir)`，默认工作区
 *    `filesDir/workspace`、快照目录 `filesDir/checkpoints`。
 * 2. 导航：在文件页签或任务页加「检查点」入口，调用 [create] / [list] /
 *    [restore] / [delete]；这些是同步 IO，必须在 Dispatchers.IO 调用。
 * 3. 建议触发时机：Agent 写文件批次开始前、Git 提交前、用户手动点
 *    「打检查点」时。[restore] 内部会先自动快照当前状态，可再撤销回来。
 * 4. 无需 Manifest 权限（全部在应用私有目录内）。
 *
 * 安全：快照 id 只接受内部生成的格式；解压逐条校验 zip-slip（条目路径
 * 必须落在工作区内）；条目数与解压总量设上限防 zip 炸弹；打包时跳过
 * 指向工作区外的符号链接目标。
 */
data class CheckpointInfo(
    val id: String,
    val createdAtMillis: Long,
    val note: String,
    val fileCount: Int,
    val sizeBytes: Long,
)

class WorkspaceCheckpointStore(
    filesDir: File,
    private val workspaceDir: File = File(filesDir, "workspace"),
    private val checkpointDir: File = File(filesDir, "checkpoints"),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    /** 打一个快照。工作区不存在时按空目录处理（生成空快照）。 */
    fun create(note: String): CheckpointInfo {
        checkpointDir.mkdirs()
        workspaceDir.mkdirs()
        val now = clock()
        // 同一毫秒内多次打快照（含 restore 的自动快照）不能撞 id 互相覆盖。
        var suffix = (now % 100_000).toInt()
        var id = "cp-$now-${suffix.toString().padStart(5, '0')}"
        while (archiveFile(id).exists() || metaFile(id).exists()) {
            suffix++
            id = "cp-$now-${suffix.toString().padStart(5, '0')}"
        }
        val archive = archiveFile(id)
        var fileCount = 0
        ZipOutputStream(FileOutputStream(archive)).use { zip ->
            val root = workspaceDir.canonicalFile
            workspaceDir.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.path }
                .forEach { file ->
                    val canonical = file.canonicalFile
                    // 跳过符号链接逃逸到工作区外的文件。
                    if (!canonical.path.startsWith(root.path + File.separator)) return@forEach
                    val relative = canonical.relativeTo(root).path.replace(File.separatorChar, '/')
                    zip.putNextEntry(ZipEntry(relative))
                    FileInputStream(canonical).use { it.copyTo(zip) }
                    zip.closeEntry()
                    fileCount++
                }
        }
        val info = CheckpointInfo(
            id = id,
            createdAtMillis = now,
            note = note,
            fileCount = fileCount,
            sizeBytes = archive.length(),
        )
        metaFile(id).writeText(encodeMeta(info), Charsets.UTF_8)
        return info
    }

    /** 全部快照，按创建时间倒序（新在前）。元数据损坏的条目跳过。 */
    fun list(): List<CheckpointInfo> {
        val metas = checkpointDir.listFiles { f -> f.name.endsWith(META_SUFFIX) } ?: return emptyList()
        return metas.mapNotNull { decodeMeta(it) }
            .filter { archiveFile(it.id).isFile }
            .sortedByDescending { it.createdAtMillis }
    }

    /**
     * 恢复到指定快照。恢复前自动给当前工作区打一个快照（note 标明），
     * 因此恢复本身也可撤销。返回自动快照的信息。
     */
    fun restore(id: String): CheckpointInfo {
        requireValidId(id)
        val archive = archiveFile(id)
        require(archive.isFile) { "检查点不存在: $id" }
        val autoSnapshot = create("恢复 $id 前自动快照")
        // 清空工作区（只删子项，保留目录本身）。
        workspaceDir.mkdirs()
        workspaceDir.listFiles()?.forEach { it.deleteRecursively() }
        unzipInto(archive, workspaceDir)
        return autoSnapshot
    }

    /** 删除快照（zip + 元数据）。不存在返回 false。 */
    fun delete(id: String): Boolean {
        requireValidId(id)
        val archiveDeleted = archiveFile(id).delete()
        val metaDeleted = metaFile(id).delete()
        return archiveDeleted || metaDeleted
    }

    private fun unzipInto(archive: File, targetDir: File) {
        val root = targetDir.canonicalFile
        var entryCount = 0
        var totalBytes = 0L
        ZipInputStream(FileInputStream(archive)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "检查点条目过多，疑似损坏" }
                val target = safeResolve(root, entry.name)
                if (target != null) {
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            while (true) {
                                val read = zip.read(buffer)
                                if (read < 0) break
                                totalBytes += read
                                require(totalBytes <= MAX_UNCOMPRESSED_BYTES) {
                                    "检查点解压总量超限，疑似 zip 炸弹"
                                }
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                }
                // target == null 的条目（路径穿越）直接跳过，不中断整次恢复。
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private fun archiveFile(id: String): File = File(checkpointDir, "$id$ARCHIVE_SUFFIX")

    private fun metaFile(id: String): File = File(checkpointDir, "$id$META_SUFFIX")

    private fun requireValidId(id: String) {
        require(ID_REGEX.matches(id)) { "非法检查点 id: $id" }
    }

    private fun encodeMeta(info: CheckpointInfo): String {
        val note64 = Base64.getEncoder().encodeToString(info.note.toByteArray(Charsets.UTF_8))
        return listOf(
            "id=${info.id}",
            "createdAtMillis=${info.createdAtMillis}",
            "fileCount=${info.fileCount}",
            "sizeBytes=${info.sizeBytes}",
            "note64=$note64",
        ).joinToString("\n")
    }

    private fun decodeMeta(file: File): CheckpointInfo? {
        return try {
            val map = file.readLines(Charsets.UTF_8)
                .mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
                }
                .toMap()
            val id = map["id"] ?: return null
            if (!ID_REGEX.matches(id)) return null
            CheckpointInfo(
                id = id,
                createdAtMillis = map["createdAtMillis"]?.toLongOrNull() ?: return null,
                note = map["note64"]?.let {
                    String(Base64.getDecoder().decode(it), Charsets.UTF_8)
                } ?: "",
                fileCount = map["fileCount"]?.toIntOrNull() ?: 0,
                sizeBytes = map["sizeBytes"]?.toLongOrNull() ?: 0L,
            )
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val ARCHIVE_SUFFIX = ".zip"
        private const val META_SUFFIX = ".meta"
        private const val BUFFER_SIZE = 32 * 1024
        private const val MAX_ENTRIES = 20_000
        private const val MAX_UNCOMPRESSED_BYTES = 512L * 1024 * 1024
        private val ID_REGEX = Regex("cp-\\d+-\\d+")

        /**
         * 纯逻辑：相对路径是否安全（不绝对、无 `..` 段、无反斜杠、无空段）。
         * 供解压与上层校验复用，可单测。
         */
        fun isSafeRelativePath(path: String): Boolean {
            if (path.isBlank()) return false
            if (path.startsWith("/") || path.startsWith("\\")) return false
            if (path.contains('\\')) return false
            if (path.length >= 2 && path[1] == ':') return false // Windows 盘符
            return path.split('/').all { it.isNotEmpty() && it != "." && it != ".." }
        }

        /** 把相对路径解析到 [root] 内；穿越或非法返回 null。 */
        fun safeResolve(root: File, relativePath: String): File? {
            val normalized = relativePath.trimEnd('/')
            if (!isSafeRelativePath(normalized)) return null
            val rootCanonical = root.canonicalFile
            val target = File(rootCanonical, normalized).canonicalFile
            return if (target.path == rootCanonical.path ||
                target.path.startsWith(rootCanonical.path + File.separator)
            ) {
                target
            } else {
                null
            }
        }
    }
}
