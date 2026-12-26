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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.BuildConfig
import dev.silkagent.app.core.codex.FileDiff
import dev.silkagent.app.core.codex.UnifiedDiffParser
import dev.silkagent.app.core.codex.WorkspaceFile
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.io.File

/**
 * SilkCode v0.1 的 Codex 式三面板：文件 / Diff / 终端信息。
 *
 * 真实部分：读 APP 私有工作区 filesDir/workspace 的真实文件与 .patch。
 * 待接部分：终端只展示只读信息，不执行任意 shell（见 CodexTerminalInfoPanel）。
 */

private const val MAX_PREVIEW_BYTES = 512 * 1024

/** 首次打开时建工作区，并放一个 README 示例文件（只在目录为空时写）。 */
private fun ensureWorkspace(context: Context): File {
    val dir = File(context.filesDir, "workspace")
    if (!dir.exists()) dir.mkdirs()
    val children = dir.listFiles()
    if (children.isNullOrEmpty()) {
        runCatching {
            File(dir, "README.md").writeText(
                """
                # SilkCode 工作区

                这是 SilkCode 的 APP 私有工作区（filesDir/workspace）。

                - 「文件」页签列这里的真实文件，点开可看文本内容。
                - 把 unified diff 保存成 .patch 文件放进这里，「Diff」页签会自动解析渲染。
                - v0.1 还不能在这里直接编辑文件或跑终端命令，后续版本再接。
                """.trimIndent() + "\n",
            )
        }
    }
    return dir
}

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
fun CodexFilesPanel(modifier: Modifier = Modifier) {
    val palette = LocalSilkPalette.current
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedPath by remember { mutableStateOf<String?>(null) }

    val root = remember(context, refreshTick) { ensureWorkspace(context) }
    val files = remember(root, refreshTick) { listWorkspaceFiles(root) }

    Column(modifier = modifier.fillMaxSize().background(palette.canvas)) {
        PanelHeader(
            title = "文件",
            subtitle = root.absolutePath,
            onRefresh = { refreshTick++ },
        )
        val selected = selectedPath
        if (selected == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                FileTreeList(
                    files = files,
                    onSelectFile = { file ->
                        if (!file.isDirectory) selectedPath = file.path
                    },
                )
            }
        } else {
            val content = remember(root, selected, refreshTick) {
                val target = File(root, selected)
                // 路径穿越防护：只允许读工作区内的文件
                val canonicalRoot = root.canonicalPath
                if (!target.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                    "（已拦截：路径不在工作区内）"
                } else if (!target.isFile) {
                    "（文件不存在或已被删除，点刷新重试）"
                } else {
                    val bytes = target.readBytes()
                    val preview = if (bytes.size > MAX_PREVIEW_BYTES) {
                        bytes.copyOf(MAX_PREVIEW_BYTES)
                    } else {
                        bytes
                    }
                    val text = String(preview, Charsets.UTF_8)
                    if (bytes.size > MAX_PREVIEW_BYTES) {
                        text + "\n\n…（文件共 ${bytes.size} 字节，只预览前 $MAX_PREVIEW_BYTES 字节）"
                    } else {
                        text
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            ) {
                IconButton(onClick = { selectedPath = null }, modifier = Modifier.size(32.dp)) {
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
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.codeBackground),
            ) {
                Text(
                    text = content.ifEmpty { "（空文件）" },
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
    +把真实 .patch 放进工作区后，这里会显示真实变更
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
    // 真实 .patch / .diff 优先；没有就空状态 + 示例按钮（示例明确标注）
    val patchFile = remember(root, refreshTick) {
        root.walkTopDown()
            .filter { it.isFile && (it.extension == "patch" || it.extension == "diff") }
            .sortedBy { it.relativeTo(root).path }
            .firstOrNull()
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
                else -> "工作区暂无 .patch 文件"
            },
            onRefresh = { refreshTick++ },
        )
        if (diffs.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            ) {
                Text(
                    text = "把 unified diff 保存成 .patch 文件放进工作区（文件页签可看路径），这里会自动解析渲染。",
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

@Composable
fun CodexTerminalInfoPanel(
    approvalModeLabel: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val root = remember(context, refreshTick) { ensureWorkspace(context) }
    val stats = remember(root, refreshTick) {
        val all = root.walkTopDown().toList()
        val fileCount = all.count { it.isFile }
        val totalBytes = all.filter { it.isFile }.sumOf { it.length() }
        fileCount to totalBytes
    }

    Column(modifier = modifier.fillMaxSize().background(palette.canvas)) {
        PanelHeader(
            title = "终端",
            subtitle = "v0.1 只读信息面板",
            onRefresh = { refreshTick++ },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.codeBackground)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InfoLine("工作区路径", root.absolutePath)
            InfoLine("文件数", "${stats.first} 个文件，共 ${stats.second} 字节")
            InfoLine("APP 版本", "SilkCode v${BuildConfig.VERSION_NAME}")
            InfoLine("包名", context.packageName)
            InfoLine("当前审批模式", approvalModeLabel)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "终端命令执行待接：v0.1 不在这里跑任意 shell。后续版本会接审批后的受限命令通道（只读/请求批准/完全访问三档闸门已在工具层生效）。",
                color = palette.textMuted,
                fontSize = 12.5.sp,
            )
        }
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
            modifier = Modifier.width(96.dp),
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
