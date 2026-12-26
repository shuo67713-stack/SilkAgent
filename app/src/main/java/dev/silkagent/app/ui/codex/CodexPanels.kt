package dev.silkagent.app.ui.codex

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.BuildConfig
import dev.silkagent.app.core.codex.FileDiff
import dev.silkagent.app.core.codex.UnifiedDiffParser
import dev.silkagent.app.core.codex.WorkspaceFile
import dev.silkagent.app.core.codex.WorkspaceFiles
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SilkCode 的 Codex 式三面板：文件（浏览/编辑/新建/删除）/ Diff / 终端（受限真执行）。
 *
 * 全部限定在 APP 私有工作区 filesDir/workspace，路径校验走 [WorkspaceFiles]。
 * 终端边界：cwd 固定工作区、/system/bin/sh -c、15 秒超时、输出截断；
 * 只读模式拒绝、请求批准先确认、完全访问直接跑。不做 root、不做交互式会话。
 */

private const val MAX_PREVIEW_BYTES = 512 * 1024
private const val TERMINAL_TIMEOUT_SECONDS = 15L
private const val TERMINAL_MAX_OUTPUT_CHARS = 32 * 1024

private fun ensureWorkspace(context: Context): File =
    WorkspaceFiles.ensureWorkspace(File(context.filesDir, "workspace"))

/** 递归列文件：目录在前、名字排序，depth 供 FileTreeList 缩进。 */
private fun listWorkspaceFiles(root: File): List<WorkspaceFile> {
    val result = mutableListOf<WorkspaceFile>()
    fun walk(dir: File, depth: Int) {
        val children = dir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .orEmpty()
        for (child in children) {
            val relative = child.relativeTo(root).path
            result += WorkspaceFile(
                path = relative,
                name = child.name,
                isDirectory = child.isDirectory,
                depth = depth,
                sizeBytes = if (child.isFile) child.length() else null,
            )
            if (child.isDirectory) walk(child, depth + 1)
        }
    }
    walk(root, 0)
    return result
}

@Composable
private fun PanelHeader(title: String, subtitle: String, onRefresh: () -> Unit) {
    val palette = LocalSilkPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                color = palette.textMuted,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "刷新",
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SmallAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (danger) palette.surfaceGlass else palette.accentSoft,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (danger) palette.danger else palette.accent,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

private data class FilePreview(val text: String, val editable: Boolean, val note: String?)

private fun loadPreview(root: File, relativePath: String): FilePreview {
    val target = WorkspaceFiles.resolve(root, relativePath)
        ?: return FilePreview("（已拦截：路径不在工作区内）", false, null)
    if (!target.isFile) return FilePreview("（文件不存在或已被删除，点刷新重试）", false, null)
    val bytes = runCatching { target.readBytes() }.getOrElse {
        return FilePreview("（读取失败：${it.message ?: it.javaClass.simpleName}）", false, null)
    }
    if (bytes.take(8192).any { it.toInt() == 0 }) {
        return FilePreview("（二进制文件，${bytes.size} 字节，不预览/不编辑）", false, "二进制")
    }
    if (bytes.size > MAX_PREVIEW_BYTES) {
        val text = String(bytes.copyOf(MAX_PREVIEW_BYTES), Charsets.UTF_8)
        return FilePreview(
            text + "\n\n…（文件共 ${bytes.size} 字节，只预览前 $MAX_PREVIEW_BYTES 字节，过大不可编辑）",
            false,
            "过大",
        )
    }
    return FilePreview(String(bytes, Charsets.UTF_8), true, null)
}

@Composable
fun CodexFilesPanel(modifier: Modifier = Modifier) {
    val palette = LocalSilkPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPath by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var showNewDialog by remember { mutableStateOf(false) }
    var newPath by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val root = remember(context, refreshTick) { ensureWorkspace(context) }
    val files = remember(root, refreshTick) { listWorkspaceFiles(root) }

    Column(modifier = modifier.fillMaxSize().background(palette.canvas)) {
        PanelHeader(
            title = "文件",
            subtitle = root.absolutePath,
            onRefresh = { refreshTick++ },
        )
        status?.let { message ->
            Text(
                text = message,
                color = palette.textSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        val selected = selectedPath
        if (selected == null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallAction("＋ 新建文件") {
                    newPath = ""
                    showNewDialog = true
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                FileTreeList(
                    files = files,
                    onSelectFile = { file ->
                        if (!file.isDirectory) {
                            selectedPath = file.path.replace(File.separatorChar, '/')
                            draft = null
                            status = null
                        }
                    },
                )
            }
        } else {
            val preview = remember(root, selected, refreshTick) { loadPreview(root, selected) }
            val editingText = draft
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = {
                        selectedPath = null
                        draft = null
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = "返回文件列表",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = selected,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (editingText == null) {
                    if (preview.editable) {
                        SmallAction("编辑") { draft = preview.text }
                    }
                    SmallAction("删除", danger = true) { showDeleteDialog = true }
                } else {
                    SmallAction("取消") { draft = null }
                    SmallAction("保存") {
                        scope.launch {
                            val outcome = withContext(Dispatchers.IO) {
                                WorkspaceFiles.writeWithPatch(root, selected, editingText)
                            }
                            status = outcome.message
                            draft = null
                            refreshTick++
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.codeBackground),
            ) {
                if (editingText == null) {
                    Text(
                        text = preview.text.ifEmpty { "（空文件）" },
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                } else {
                    BasicTextField(
                        value = editingText,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(
                            color = palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
            }
        }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("新建文件") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "工作区相对路径，父目录自动建。例如 src/Main.kt",
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                    )
                    OutlinedTextField(
                        value = newPath,
                        onValueChange = { newPath = it },
                        label = { Text("相对路径") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val path = newPath.trim()
                        showNewDialog = false
                        if (path.isNotEmpty()) {
                            scope.launch {
                                val outcome = withContext(Dispatchers.IO) {
                                    WorkspaceFiles.writeWithPatch(root, path, "")
                                }
                                status = outcome.message
                                if (outcome.message.startsWith("已新建") ||
                                    outcome.message.startsWith("内容与现有")
                                ) {
                                    selectedPath = path
                                    draft = ""
                                }
                                refreshTick++
                            }
                        }
                    },
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("取消") }
            },
        )
    }

    if (showDeleteDialog && selectedPath != null) {
        val pathToDelete = selectedPath.orEmpty()
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除文件") },
            text = { Text("确定删除 $pathToDelete？删了不能恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        scope.launch {
                            status = withContext(Dispatchers.IO) {
                                WorkspaceFiles.deleteFile(root, pathToDelete)
                            }
                            selectedPath = null
                            draft = null
                            refreshTick++
                        }
                    },
                ) { Text("删除", color = palette.danger) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            },
        )
    }
}

private val SAMPLE_DIFF_TEXT = """
    diff --git a/README.md b/README.md
    --- a/README.md
    +++ b/README.md
    @@ -1,3 +1,4 @@
     # SilkCode 工作区
    -旧的一行说明
    +新的一行说明（示例 diff，仅演示渲染）
    +模型用 workspace_write 改文件后，这里显示真实变更
     其余内容不变
""".trimIndent()

@Composable
fun CodexDiffPanel(modifier: Modifier = Modifier) {
    val palette = LocalSilkPalette.current
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var showSample by remember { mutableStateOf(false) }
    var selectedIndex by remember { mutableIntStateOf(0) }

    val root = remember(context, refreshTick) { ensureWorkspace(context) }
    // 优先最近一次模型/编辑生成的 patch；没有再找工作区任意 .patch/.diff
    val patchFile = remember(root, refreshTick) {
        val lastChange = File(root, WorkspaceFiles.PATCH_RELATIVE_PATH)
        if (lastChange.isFile) {
            lastChange
        } else {
            root.walkTopDown()
                .filter { it.isFile && (it.extension == "patch" || it.extension == "diff") }
                .sortedBy { it.relativeTo(root).path }
                .firstOrNull()
        }
    }
    val diffs: List<FileDiff> = remember(patchFile, showSample, refreshTick) {
        when {
            patchFile != null -> runCatching {
                UnifiedDiffParser.parse(patchFile.readText())
            }.getOrDefault(emptyList())
            showSample -> UnifiedDiffParser.parse(SAMPLE_DIFF_TEXT)
            else -> emptyList()
        }
    }

    Column(modifier = modifier.fillMaxSize().background(palette.canvas)) {
        PanelHeader(
            title = "Diff",
            subtitle = when {
                patchFile != null -> patchFile.relativeTo(root).path
                showSample -> "示例 diff（非真实变更）"
                else -> "暂无变更（模型改文件后自动生成）"
            },
            onRefresh = { refreshTick++ },
        )
        if (diffs.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            ) {
                Text(
                    text = "模型用 workspace_write 改文件、或你在文件页签保存编辑后，变更 diff 会自动出现在这里。",
                    color = palette.textMuted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.accentSoft,
                    modifier = Modifier.clickable { showSample = true },
                ) {
                    Text(
                        text = "看示例 diff",
                        color = palette.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        } else {
            if (diffs.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    diffs.forEachIndexed { index, diff ->
                        val selected = index == selectedIndex.coerceIn(diffs.indices)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) palette.accentSoft else palette.surfaceGlass,
                            modifier = Modifier.clickable { selectedIndex = index },
                        ) {
                            Text(
                                text = diff.displayPath,
                                color = if (selected) palette.accent else palette.textSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                DiffViewer(fileDiff = diffs[selectedIndex.coerceIn(diffs.indices)])
            }
        }
    }
}

/** 受限命令执行：cwd=工作区，sh -c，超时杀进程，输出截断。返回展示文本。 */
private fun runWorkspaceCommand(root: File, command: String): String {
    val startedAt = System.currentTimeMillis()
    return runCatching {
        val process = ProcessBuilder("/system/bin/sh", "-c", command)
            .directory(root)
            .redirectErrorStream(true)
            .apply {
                environment()["HOME"] = root.absolutePath
                environment()["PWD"] = root.absolutePath
            }
            .start()
        val output = StringBuilder()
        // 独立线程读输出，防管道写满死锁；超过上限只读不存
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).use { stream ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        synchronized(output) {
                            if (output.length < TERMINAL_MAX_OUTPUT_CHARS) {
                                output.append(buffer, 0, read)
                            }
                        }
                    }
                }
            }
        }
        reader.isDaemon = true
        reader.start()
        val finished = process.waitFor(TERMINAL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
        }
        reader.join(1000)
        val elapsed = System.currentTimeMillis() - startedAt
        val body = synchronized(output) { output.toString() }
        val truncatedNote = if (body.length >= TERMINAL_MAX_OUTPUT_CHARS) {
            "\n…（输出超过 $TERMINAL_MAX_OUTPUT_CHARS 字符，已截断）"
        } else {
            ""
        }
        if (!finished) {
            "$body$truncatedNote\n[超时 ${TERMINAL_TIMEOUT_SECONDS} 秒，已终止进程 | ${elapsed}ms]"
        } else {
            "$body$truncatedNote\n[退出码 ${process.exitValue()} | ${elapsed}ms]"
        }
    }.getOrElse { error ->
        "执行失败：${error.message ?: error.javaClass.simpleName}"
    }
}

@Composable
fun CodexTerminalPanel(
    approvalMode: AgentPermissionMode,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var command by remember { mutableStateOf("") }
    var log by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<String?>(null) }

    val root = remember(context, refreshTick) { ensureWorkspace(context) }
    val stats = remember(root, refreshTick) {
        val all = root.walkTopDown().toList()
        val fileCount = all.count { it.isFile }
        val totalBytes = all.filter { it.isFile }.sumOf { it.length() }
        fileCount to totalBytes
    }

    fun execute(cmd: String) {
        if (running || cmd.isBlank()) return
        running = true
        log = (log + "\n$ $cmd\n").takeLast(TERMINAL_MAX_OUTPUT_CHARS)
        scope.launch {
            val result = withContext(Dispatchers.IO) { runWorkspaceCommand(root, cmd) }
            log = (log + result + "\n").takeLast(TERMINAL_MAX_OUTPUT_CHARS)
            running = false
            refreshTick++
        }
    }

    Column(modifier = modifier.fillMaxSize().background(palette.canvas)) {
        PanelHeader(
            title = "终端",
            subtitle = "cwd=${root.absolutePath} · 审批：${approvalMode.label}",
            onRefresh = { refreshTick++ },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.codeBackground)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            InfoLine("工作区", "${stats.first} 个文件，共 ${stats.second} 字节")
            InfoLine("APP 版本", "SilkCode v${BuildConfig.VERSION_NAME}（${context.packageName}）")
            Text(
                text = "受限执行：命令在工作区目录里以普通 APP 权限跑（/system/bin/sh），" +
                    "${TERMINAL_TIMEOUT_SECONDS} 秒超时、输出截断，不做 root、不支持交互式会话（vim/top 等用不了）。" +
                    "只读模式拒绝运行，请求批准先弹确认，完全访问直接跑。",
                color = palette.textMuted,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                label = { Text("命令，例如 ls -la") },
                singleLine = true,
                enabled = !running,
                modifier = Modifier.weight(1f),
            )
            SmallAction(if (running) "运行中…" else "运行") {
                val cmd = command.trim()
                if (cmd.isEmpty() || running) return@SmallAction
                when (approvalMode) {
                    AgentPermissionMode.READ_ONLY -> {
                        log = (log + "\n$ $cmd\n[只读模式已拒绝：切换到请求批准或完全访问后可运行]\n")
                            .takeLast(TERMINAL_MAX_OUTPUT_CHARS)
                    }
                    AgentPermissionMode.REQUIRE_APPROVAL -> pendingConfirm = cmd
                    AgentPermissionMode.FULL_ACCESS -> execute(cmd)
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.codeBackground),
        ) {
            Text(
                text = log.ifBlank { "（暂无输出）" },
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            )
        }
    }

    pendingConfirm?.let { cmd ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("批准运行命令？") },
            text = {
                Text(
                    "将在工作区目录执行：\n\n$cmd\n\n普通 APP 权限，${TERMINAL_TIMEOUT_SECONDS} 秒超时。",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingConfirm = null
                        execute(cmd)
                    },
                ) { Text("批准运行") }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val palette = LocalSilkPalette.current
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = palette.textMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.width(80.dp),
        )
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 12.5.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
    }
}
