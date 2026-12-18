package dev.silkagent.app.ui.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SessionTelemetry
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrajectoryView(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (messages.isEmpty()) {
            Text(
                text = "当前会话暂无执行轨迹",
                color = palette.textMuted,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            LazyColumn(
                modifier = Modifier.widthIn(max = 800.dp).fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.surfaceGlass,
                        border = BorderStroke(0.5.dp, palette.glassBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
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
                                        text = "#${index + 1} · ${if (msg.role == MessageRole.USER) "用户指令" else "助手响应"}",
                                        color = palette.textPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                Text(
                                    text = fmt.format(Date(msg.createdAt)),
                                    color = palette.textMuted,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }

                            Text(
                                text = msg.content.ifBlank { msg.reasoning.ifBlank { "(空)" } },
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )

                            if (msg.role == MessageRole.ASSISTANT) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (msg.totalDurationMs > 0L) {
                                        Text(
                                            text = "耗时 ${String.format(Locale.US, "%.1fs", msg.totalDurationMs / 1000f)}",
                                            color = palette.textMuted,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                    if (msg.tokensPerSec > 0f) {
                                        Text(
                                            text = "${String.format(Locale.US, "%.0f", msg.tokensPerSec)} tok/s",
                                            color = palette.textMuted,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                    if (msg.toolCalls.isNotEmpty()) {
                                        Text(
                                            text = "工具调用 ${msg.toolCalls.size} 次",
                                            color = palette.accent,
                                            fontSize = 11.5.sp,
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
}

@Composable
fun ContextInsightView(
    messages: List<ChatMessage>,
    systemPrompt: String,
    telemetry: SessionTelemetry,
    contextWindow: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    val userChars = remember(messages) { messages.filter { it.role == MessageRole.USER }.sumOf { it.content.length } }
    val assistantChars = remember(messages) { messages.filter { it.role == MessageRole.ASSISTANT }.sumOf { it.content.length } }
    val reasoningChars = remember(messages) { messages.sumOf { it.reasoning.length } }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceGlass,
                border = BorderStroke(0.5.dp, palette.glassBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "上下文窗口占用",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${telemetry.estimatedTokens} / $contextWindow tok (${telemetry.contextUsagePercent}%)",
                            color = palette.accent,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (telemetry.contextUsagePercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = palette.accent,
                        trackColor = palette.surfaceHover,
                    )
                    ContextStatRow("System Prompt", "${systemPrompt.length} 字符")
                    ContextStatRow("用户输入", "$userChars 字符")
                    ContextStatRow("助手输出", "$assistantChars 字符")
                    ContextStatRow("思考链（Reasoning）", "$reasoningChars 字符")
                }
            }

            Button(
                onClick = {
                    val md = buildString {
                        for (m in messages) {
                            append(if (m.role == MessageRole.USER) "## User\n\n" else "## Assistant\n\n")
                            if (m.reasoning.isNotBlank()) {
                                append("> Thinking:\n> ${m.reasoning.replace("\n", "\n> ")}\n\n")
                            }
                            append(m.content)
                            append("\n\n---\n\n")
                        }
                    }
                    clipboard.setText(AnnotatedString(md))
                },
                enabled = messages.isNotEmpty(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text("导出整段对话为 Markdown")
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
        Text(text = label, color = palette.textSecondary, fontSize = 13.sp)
        Text(text = value, color = palette.textPrimary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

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

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("新增任务条目（同步显示在聊天输入框上方）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onAddTask(draft)
                            draft = ""
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = palette.accent,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "添加任务",
                            tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                }
            }

            if (tasks.isEmpty()) {
                Text(
                    text = "暂无任务。可在上方新增，或在聊天框输入 `/task 任务名` 快速创建。",
                    color = palette.textMuted,
                    fontSize = 13.5.sp,
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(tasks, key = { _, t -> t.id }) { _, task ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surfaceGlass,
                            border = BorderStroke(0.5.dp, palette.glassBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleTask(task) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(if (task.done) palette.success else palette.warning),
                                )
                                Spacer(modifier = Modifier.size(12.dp))
                                Text(
                                    text = task.title,
                                    color = if (task.done) palette.textSecondary else palette.textPrimary,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onDeleteTask(task.id) },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除任务",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(16.dp),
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
