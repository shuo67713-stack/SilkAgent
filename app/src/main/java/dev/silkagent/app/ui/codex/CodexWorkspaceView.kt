package dev.silkagent.app.ui.codex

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.codex.ApprovalMode
import dev.silkagent.app.core.codex.ApprovalRequest
import dev.silkagent.app.core.codex.ApprovalStatus
import dev.silkagent.app.core.codex.DiffLine
import dev.silkagent.app.core.codex.DiffLineKind
import dev.silkagent.app.core.codex.FileDiff
import dev.silkagent.app.core.codex.GitChangeKind
import dev.silkagent.app.core.codex.SampleCodexData
import dev.silkagent.app.core.codex.WorkspaceFile
import dev.silkagent.app.ui.theme.LocalSilkPalette

/**
 * Codex 工作区界面骨架（B 路）：文件树 / diff 查看 / 审批队列三页签。
 *
 * 本阶段独立成文件、未挂进 MainActivity 导航（其 WorkspaceViewTab +
 * 插件门控牵动侧边栏，先最小侵入）；数据全由参数注入，接线时由
 * ViewModel 从 WorkspaceRepository / Bridge 事件喂入。
 */

private enum class CodexTab(val label: String) {
    FILES("文件"),
    DIFF("Diff"),
    APPROVALS("审批"),
}

@Composable
fun CodexWorkspaceView(
    files: List<WorkspaceFile>,
    fileDiff: FileDiff?,
    approvals: List<ApprovalRequest>,
    approvalMode: ApprovalMode,
    onApprovalModeChange: (ApprovalMode) -> Unit,
    onSelectFile: (WorkspaceFile) -> Unit,
    onApprove: (ApprovalRequest) -> Unit,
    onReject: (ApprovalRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    var tab by remember { mutableStateOf(CodexTab.FILES) }
    val pendingCount = approvals.count { it.status == ApprovalStatus.PENDING }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        ApprovalModeSelector(
            mode = approvalMode,
            onModeChange = onApprovalModeChange,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CodexTab.entries.forEach { item ->
                val selected = item == tab
                val label = if (item == CodexTab.APPROVALS && pendingCount > 0) {
                    "${item.label} ($pendingCount)"
                } else {
                    item.label
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) palette.accentSoft else palette.surfaceGlass,
                    modifier = Modifier.clickable { tab = item },
                ) {
                    Text(
                        text = label,
                        color = if (selected) palette.accent else palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when (tab) {
            CodexTab.FILES -> FileTreeList(files = files, onSelectFile = onSelectFile)
            CodexTab.DIFF -> DiffViewer(fileDiff = fileDiff)
            CodexTab.APPROVALS -> ApprovalQueue(
                approvals = approvals,
                onApprove = onApprove,
                onReject = onReject,
            )
        }
    }
}

@Composable
private fun ApprovalModeSelector(
    mode: ApprovalMode,
    onModeChange: (ApprovalMode) -> Unit,
) {
    val palette = LocalSilkPalette.current
    Column {
        Text(
            text = "审批模式",
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = mode.desc,
            color = palette.textMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ApprovalMode.entries.forEach { item ->
                val selected = item == mode
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) palette.accentSoft else palette.surfaceGlass,
                    modifier = Modifier.clickable { onModeChange(item) },
                ) {
                    Text(
                        text = item.label,
                        color = if (selected) palette.accent else palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun FileTreeList(
    files: List<WorkspaceFile>,
    onSelectFile: (WorkspaceFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    if (files.isEmpty()) {
        EmptyHint("工作区还没有文件，先导入或克隆一个项目。")
        return
    }
    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(files, key = { it.path }) { file ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelectFile(file) }
                    .padding(
                        start = (8 + file.depth * 18).dp,
                        end = 8.dp,
                        top = 7.dp,
                        bottom = 7.dp,
                    ),
            ) {
                Icon(
                    imageVector = if (file.isDirectory) {
                        Icons.Rounded.FolderOpen
                    } else {
                        Icons.Rounded.Description
                    },
                    contentDescription = null,
                    tint = if (file.isDirectory) palette.accent else palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = file.name,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                file.gitKind?.let { kind ->
                    Text(
                        text = kind.symbol,
                        color = gitKindColor(kind),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun gitKindColor(kind: GitChangeKind) = with(LocalSilkPalette.current) {
    when (kind) {
        GitChangeKind.ADDED, GitChangeKind.UNTRACKED -> success
        GitChangeKind.DELETED, GitChangeKind.CONFLICTED -> danger
        GitChangeKind.MODIFIED, GitChangeKind.RENAMED -> warning
    }
}

@Composable
fun DiffViewer(
    fileDiff: FileDiff?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    if (fileDiff == null) {
        EmptyHint("选一个有变更的文件，这里看 diff。")
        return
    }
    Column(modifier = modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = fileDiff.displayPath,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "+${fileDiff.additions}",
                color = palette.success,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "-${fileDiff.deletions}",
                color = palette.danger,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (fileDiff.isBinary) {
            EmptyHint("二进制文件，不展示文本 diff。")
            return
        }
        if (fileDiff.hunks.isEmpty()) {
            EmptyHint("这个文件没有变更。")
            return
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.codeBackground)
                .padding(vertical = 8.dp),
        ) {
            fileDiff.hunks.forEach { hunk ->
                item(key = "hunk-${hunk.oldStart}-${hunk.newStart}") {
                    Text(
                        text = hunk.header,
                        color = palette.textMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                itemsIndexed(
                    hunk.lines,
                    key = { index, _ -> "line-${hunk.oldStart}-${hunk.newStart}-$index" },
                ) { _, line ->
                    DiffLineRow(line)
                }
            }
        }
    }
}

@Composable
private fun DiffLineRow(line: DiffLine) {
    val palette = LocalSilkPalette.current
    val (sign, background, textColor) = when (line.kind) {
        DiffLineKind.ADDITION -> Triple("+", palette.successSoft, palette.textPrimary)
        DiffLineKind.DELETION -> Triple("-", palette.danger.copy(alpha = 0.14f), palette.textPrimary)
        DiffLineKind.CONTEXT -> Triple(" ", palette.codeBackground, palette.textSecondary)
    }
    Row(
        modifier = Modifier
            .background(background)
            .padding(horizontal = 12.dp, vertical = 1.dp),
    ) {
        Text(
            text = (line.oldLineNo?.toString() ?: "").padStart(4),
            color = palette.textMuted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            softWrap = false,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = (line.newLineNo?.toString() ?: "").padStart(4),
            color = palette.textMuted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            softWrap = false,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$sign ${line.content}",
            color = textColor,
            fontSize = 12.5.sp,
            fontFamily = FontFamily.Monospace,
            softWrap = false,
        )
    }
}

@Composable
fun ApprovalQueue(
    approvals: List<ApprovalRequest>,
    onApprove: (ApprovalRequest) -> Unit,
    onReject: (ApprovalRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (approvals.isEmpty()) {
        EmptyHint("没有待审批的操作。")
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(approvals, key = { it.id }) { request ->
            ApprovalCard(
                request = request,
                onApprove = { onApprove(request) },
                onReject = { onReject(request) },
            )
        }
    }
}

@Composable
fun ApprovalCard(
    request: ApprovalRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceGlass,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = palette.accentSoft,
                ) {
                    Text(
                        text = request.kind.label,
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = request.title,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (request.detail.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = request.detail,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
            }
            request.command?.let { command ->
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.codeBackground)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "$ $command",
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                    )
                }
            }
            request.fileDiff?.let { diff ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${diff.displayPath}  +${diff.additions} -${diff.deletions}",
                    color = palette.textMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (request.status == ApprovalStatus.PENDING) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onApprove,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("批准")
                    }
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("拒绝", color = palette.danger)
                    }
                }
            } else {
                Text(
                    text = request.status.label,
                    color = when (request.status) {
                        ApprovalStatus.APPROVED -> palette.success
                        ApprovalStatus.REJECTED -> palette.danger
                        else -> palette.textMuted
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = LocalSilkPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
    ) {
        Text(
            text = text,
            color = palette.textMuted,
            fontSize = 13.sp,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CodexWorkspaceViewPreview() {
    var mode by remember { mutableStateOf(ApprovalMode.REQUIRE_APPROVAL) }
    CodexWorkspaceView(
        files = SampleCodexData.files,
        fileDiff = SampleCodexData.fileDiff,
        approvals = SampleCodexData.approvals,
        approvalMode = mode,
        onApprovalModeChange = { mode = it },
        onSelectFile = {},
        onApprove = {},
        onReject = {},
    )
}
