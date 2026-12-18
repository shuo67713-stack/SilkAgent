package dev.silkagent.app.ui.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MemoryNote
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SessionTelemetry
import dev.silkagent.app.core.model.SshHostConfig
import dev.silkagent.app.core.privilege.CommandExecResult
import dev.silkagent.app.core.privilege.DeviceSnapshot
import dev.silkagent.app.core.privilege.PrivilegeStatus
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val TRAJECTORY_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/**
 * Core view: Execution Trajectory timeline (推理耗时、速率与工具调用记录).
 */
@Composable
fun TrajectoryView(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current

    if (messages.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "暂无执行轨迹，发送消息后将在此记录每轮推理耗时与工具调用",
                color = palette.textMuted,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(messages, key = { "traj_${it.id}" }) { msg ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (msg.role == MessageRole.USER) palette.accent else palette.success),
                            )
                            Text(
                                text = if (msg.role == MessageRole.USER) "用户指令" else "助手响应",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = Instant.ofEpochMilli(msg.createdAt)
                                .atZone(ZoneId.systemDefault())
                                .format(TRAJECTORY_TIME_FORMATTER),
                            color = palette.textMuted,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    Text(
                        text = msg.content.ifBlank { "(仅思考过程)" },
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (msg.role == MessageRole.ASSISTANT) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (msg.totalDurationMs > 0L) {
                                Text("耗时 ${msg.totalDurationMs / 1000f} 秒", color = palette.textMuted, fontSize = 11.5.sp)
                            }
                            if (msg.tokensPerSec > 0f) {
                                Text(
                                    "${String.format(Locale.US, "%.1f", msg.tokensPerSec)} Token/s",
                                    color = palette.textMuted,
                                    fontSize = 11.5.sp,
                                )
                            }
                            if (msg.reasoning.isNotBlank()) {
                                Text("思考 ${msg.reasoning.length} 字", color = palette.textMuted, fontSize = 11.5.sp)
                            }
                        }
                    }

                    if (msg.toolCalls.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (tool in msg.toolCalls) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Build,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "${tool.name}(${tool.arguments.take(60)})",
                                        color = palette.accent,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Plugin view (plugin.context_insight): Context window budget & Markdown export.
 */
@Composable
fun ContextInsightView(
    messages: List<ChatMessage>,
    systemPrompt: String,
    telemetry: SessionTelemetry,
    contextWindow: Int,
    onToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current

    val stats = remember(messages) {
        var user = 0
        var assistant = 0
        var reasoning = 0
        for (m in messages) {
            if (m.role == MessageRole.USER) user += m.content.length
            else if (m.role == MessageRole.ASSISTANT) assistant += m.content.length
            reasoning += m.reasoning.length
        }
        Triple(user, assistant, reasoning)
    }
    val userChars = stats.first
    val assistantChars = stats.second
    val reasoningChars = stats.third

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "上下文窗口占用（插件）",
                            color = palette.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${telemetry.estimatedTokens} / $contextWindow Token (${telemetry.contextUsagePercent}%)",
                            color = palette.accent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    LinearProgressIndicator(
                        progress = { (telemetry.contextUsagePercent / 100f).coerceIn(0f, 1f) },
                        color = palette.accent,
                        trackColor = palette.surfaceHover,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )

                    ContextStatRow("系统提示词", "${systemPrompt.length} 字符")
                    ContextStatRow("用户输入", "$userChars 字符")
                    ContextStatRow("助手输出", "$assistantChars 字符")
                    ContextStatRow("思考链推理", "$reasoningChars 字符")
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "系统提示词预览",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val exported = buildString {
                                        appendLine("# SilkAgent 对话导出")
                                        appendLine()
                                        for (m in messages) {
                                            appendLine("## ${if (m.role == MessageRole.USER) "用户" else "助手"}")
                                            appendLine(m.content)
                                            appendLine()
                                        }
                                    }
                                    clipboard.setText(AnnotatedString(exported))
                                    onToast("已复制整段对话 Markdown")
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text("导出整段对话", color = palette.accent, fontSize = 12.sp)
                        }
                    }

                    Text(
                        text = systemPrompt.ifBlank { "(未设置系统提示词)" },
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextStatRow(label: String, value: String) {
    val palette = LocalSilkPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.textSecondary, fontSize = 13.sp)
        Text(value, color = palette.textPrimary, fontSize = 13.sp)
    }
}

/**
 * Plugin view (plugin.kanban): Interactive session task board.
 */
@Composable
fun TaskBoardView(
    tasks: List<SessionTaskItem>,
    onAddTask: (String) -> Unit,
    onToggleTask: (SessionTaskItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    var draft by remember { mutableStateOf("") }
    val doneCount = tasks.count { it.done }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 820.dp).fillMaxSize()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (draft.isEmpty()) {
                            Text("输入新任务并点击右侧添加（或在对话输入 /task 任务名）", color = palette.textMuted, fontSize = 13.5.sp)
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Surface(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onAddTask(draft)
                                draft = ""
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = palette.accent,
                        modifier = Modifier.moPressScale(),
                    ) {
                        Row(
                            modifier = Modifier.heightIn(min = 38.dp).padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "添加任务",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text("添加", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "当前会话任务清单 · $doneCount/${tasks.size} 已完成",
                color = palette.textSecondary,
                fontSize = 12.5.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (tasks.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "暂无任务，添加一个目标来追踪执行进度",
                        color = palette.textMuted,
                        fontSize = 13.5.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.settingsCard,
                            border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleTask(task) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (task.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (task.done) palette.success else palette.warning,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = task.title,
                                    color = if (task.done) palette.textMuted else palette.textPrimary,
                                    fontSize = 14.sp,
                                    textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onDeleteTask(task.id) },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除任务",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Plugin view (plugin.ssh_workspace): SSH remote host workspace & command runner.
 */
@Composable
fun SshWorkspaceView(
    hosts: List<SshHostConfig>,
    logs: List<Pair<String, CommandExecResult>>,
    onSaveHost: (SshHostConfig) -> Unit,
    onDeleteHost: (String) -> Unit,
    onRunCommand: (SshHostConfig, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    var selectedHostId by remember(hosts) { mutableStateOf(hosts.firstOrNull()?.id) }
    val activeHost = hosts.firstOrNull { it.id == selectedHostId } ?: hosts.firstOrNull()
    var cmdDraft by remember { mutableStateOf("uname -a && ls -la") }
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        AddSshHostDialog(
            onCreate = { host ->
                onSaveHost(host)
                selectedHostId = host.id
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Dns, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Text("SSH 远程工作区（插件）", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    modifier = Modifier.moPressScale(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("添加主机", fontSize = 13.sp)
                }
            }

            if (hosts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("尚未配置 SSH 主机", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = "点击右上角「添加主机」保存 Linux 服务器、VPS 或云主机，通过本机/Root/Termux 的 ssh 免密通道直连操作远程工作区。",
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (host in hosts) {
                        val selected = host.id == activeHost?.id
                        Surface(
                            onClick = { selectedHostId = host.id },
                            shape = RoundedCornerShape(11.dp),
                            color = if (selected) palette.settingsNavActiveBg else palette.settingsCard,
                            border = BorderStroke(
                                1.dp,
                                if (selected) palette.accent.copy(alpha = 0.7f) else palette.settingsCardBorder,
                            ),
                            modifier = Modifier.moPressScale(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column {
                                    Text(host.label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${host.user}@${host.host}:${host.port}", color = palette.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                }
                                IconButton(
                                    onClick = { onDeleteHost(host.id) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "移除主机",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeHost != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (cmdDraft.isEmpty()) Text("输入要在远程主机执行的命令…", color = palette.textMuted, fontSize = 13.sp)
                                BasicTextField(
                                    value = cmdDraft,
                                    onValueChange = { cmdDraft = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.5.sp, fontFamily = FontFamily.Monospace),
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Surface(
                                onClick = { if (cmdDraft.isNotBlank()) onRunCommand(activeHost, cmdDraft) },
                                shape = RoundedCornerShape(9.dp),
                                color = palette.accent,
                                modifier = Modifier.moPressScale(),
                            ) {
                                Row(modifier = Modifier.heightIn(min = 38.dp).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text("执行", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }

            val reversedSshLogs = remember(logs) { logs.asReversed() }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = reversedSshLogs,
                    key = { index, (cmd, res) -> "ssh_${logs.size - index}_${cmd.hashCode()}_${res.durationMs}" },
                ) { _, (cmd, res) ->
                    TerminalResultCard(title = cmd, result = res)
                }
            }
        }
    }
}

@Composable
private fun AddSshHostDialog(
    onCreate: (SshHostConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var label by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("root") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var path by remember { mutableStateOf("~") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = { Text("添加 SSH 远程主机", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceInputField(label, { label = it }, "名称", "例如：香港开发机")
                WorkspaceInputField(user, { user = it }, "用户名", "root")
                WorkspaceInputField(host, { host = it }, "主机地址 / IP", "192.168.1.100")
                WorkspaceInputField(port, { port = it }, "端口", "22")
                WorkspaceInputField(path, { path = it }, "默认工作目录", "~/workspace")
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val h = host.trim()
                    if (h.isNotEmpty()) {
                        onCreate(
                            SshHostConfig(
                                id = "ssh_${UUID.randomUUID().toString().take(8)}",
                                label = label.trim().ifBlank { h },
                                user = user.trim().ifBlank { "root" },
                                host = h,
                                port = port.toIntOrNull() ?: 22,
                                workspacePath = path.trim().ifBlank { "~" },
                            )
                        )
                    }
                },
            ) {
                Text("保存", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
        },
    )
}

/**
 * Plugin view (plugin.privilege_shell): Native Root / Shizuku terminal & device snapshot inspector.
 */
@Composable
fun PrivilegeTerminalView(
    privilegeStatus: PrivilegeStatus,
    snapshot: DeviceSnapshot?,
    logs: List<Pair<String, CommandExecResult>>,
    onRefreshDevice: () -> Unit,
    onRequestShizuku: () -> Unit,
    onRunCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    var command by remember { mutableStateOf("") }
    val quickCmds = remember {
        listOf(
            "身份检查" to "id && whoami",
            "内存状态" to "free -m",
            "存储空间" to "df -h /data",
            "系统内核" to "uname -a",
            "活跃端口" to "ss -tlnp 2>/dev/null || netstat -tlnp 2>/dev/null || cat /proc/net/tcp | head -n 15",
        )
    }

    LaunchedEffect(Unit) {
        if (snapshot == null) onRefreshDevice()
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp))
                            Text("当前通道：${privilegeStatus.activeChannelLabel}", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (privilegeStatus.shizukuBinderAlive && !privilegeStatus.shizukuGranted) {
                                Surface(
                                    onClick = onRequestShizuku,
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.accent,
                                    modifier = Modifier.moPressScale(),
                                ) {
                                    Text("授权 Shizuku", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp))
                                }
                            }
                            Surface(
                                onClick = onRefreshDevice,
                                shape = RoundedCornerShape(8.dp),
                                color = palette.settingsChipBg,
                                modifier = Modifier.moPressScale(),
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                                    Text("设备体检", color = palette.textPrimary, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Text("Root：${privilegeStatus.rootDetail}   ·   Shizuku：${privilegeStatus.shizukuDetail}", color = palette.textSecondary, fontSize = 12.sp)

                    if (snapshot != null) {
                        val portsText = if (snapshot.openLocalPorts.isEmpty()) "无" else snapshot.openLocalPorts.joinToString(", ")
                        Text(
                            text = "${snapshot.modelName} · ${snapshot.androidVersion} · 电量 ${snapshot.batteryPercent}% · 内存 ${snapshot.ramUsedMb}/${snapshot.ramTotalMb}MB · 可用存储 ${String.format(Locale.US, "%.1f", snapshot.storageFreeGb)}GB · 本机 AI 端口：$portsText",
                            color = palette.textMuted,
                            fontSize = 11.5.sp,
                        )
                    }
                }
            }

            // Quick commands bar
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for ((label, cmd) in quickCmds) {
                    Surface(
                        onClick = { onRunCommand(cmd) },
                        shape = RoundedCornerShape(8.dp),
                        color = palette.settingsChipBg,
                        modifier = Modifier.moPressScale(),
                    ) {
                        Text(label, color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }

            // Command input bar
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (command.isEmpty()) Text("输入 Shell 命令（也可在对话直接输入 /shell 命令）", color = palette.textMuted, fontSize = 13.sp)
                        BasicTextField(
                            value = command,
                            onValueChange = { command = it },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.5.sp, fontFamily = FontFamily.Monospace),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Surface(
                        onClick = {
                            if (command.isNotBlank()) {
                                onRunCommand(command)
                                command = ""
                            }
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = palette.accent,
                        modifier = Modifier.moPressScale(),
                    ) {
                        Text("运行", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }

            val reversedTermLogs = remember(logs) { logs.asReversed() }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = reversedTermLogs,
                    key = { index, (cmd, res) -> "term_${logs.size - index}_${cmd.hashCode()}_${res.durationMs}" },
                ) { _, (cmd, res) ->
                    TerminalResultCard(title = "$ $cmd", result = res)
                }
            }
        }
    }
}

@Composable
private fun TerminalResultCard(
    title: String,
    result: CommandExecResult,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.codeBackground,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${result.usedChannel} · 码 ${result.exitCode} · ${result.durationMs}ms",
                        color = if (result.exitCode == 0) palette.success else palette.danger,
                        fontSize = 11.sp,
                    )
                    IconButton(
                        onClick = { clipboard.setText(AnnotatedString(result.output)) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制输出",
                            tint = palette.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Text(
                text = result.output,
                color = palette.textPrimary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

/**
 * Plugin view (plugin.memory_vault): Persistent cross-session local Memory Vault inspired by DSH Go.
 */
@Composable
fun MemoryVaultView(
    memories: List<MemoryNote>,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    var titleDraft by remember { mutableStateOf("") }
    var contentDraft by remember { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 820.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp))
                        Text("长期记忆库（开启后自动注入每次对话）", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    WorkspaceInputField(titleDraft, { titleDraft = it }, "标题（可选）", "例如：我的设备配置 / 编码偏好")
                    WorkspaceInputField(contentDraft, { contentDraft = it }, "记忆内容", "例如：主力设备为一加平板 120Hz，偏好 Kotlin 与极简中文回复")
                    Button(
                        onClick = {
                            if (contentDraft.isNotBlank()) {
                                onAddMemory(titleDraft, contentDraft)
                                titleDraft = ""
                                contentDraft = ""
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        modifier = Modifier.moPressScale(),
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("写入长期记忆", fontSize = 13.sp)
                    }
                }
            }

            if (memories.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("暂无长期记忆，可在上方添加或在对话中输入 /mem 记住内容", color = palette.textMuted, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(memories, key = { it.id }) { note ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.settingsCard,
                            border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(note.title, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(note.content, color = palette.textSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                                IconButton(onClick = { onDeleteMemory(note.id) }, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除记忆", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
) {
    val palette = LocalSilkPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, color = palette.textMuted, fontSize = 12.5.sp) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.settingsCardBorder,
            focusedContainerColor = palette.canvas,
            unfocusedContainerColor = palette.canvas,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedLabelColor = palette.accent,
            unfocusedLabelColor = palette.textMuted,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
