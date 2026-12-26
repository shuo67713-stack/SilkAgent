package dev.silkagent.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Mic
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import dev.silkagent.app.feature.agentx.SlashCommandParser
import dev.silkagent.app.feature.platform.VoiceInputController
import dev.silkagent.app.feature.platform.VoiceInputState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatLayoutStyle
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.PendingToolApproval
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderModelGroup
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.SessionTelemetry
import dev.silkagent.app.core.model.ToolCallItem
import dev.silkagent.app.ui.markdown.SilkMarkdownView
import dev.silkagent.app.ui.motion.LocalSilkMotionEnabled
import dev.silkagent.app.ui.motion.SilkMotion
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.motion.moRingPulse
import dev.silkagent.app.ui.motion.moRiseIn
import dev.silkagent.app.ui.motion.moTickBounce
import dev.silkagent.app.ui.motion.rememberSilkShimmerBrush
import dev.silkagent.app.ui.theme.LocalSilkPalette
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SilkChatList(
    messages: List<ChatMessage>,
    modelName: String,
    chatLayoutStyle: ChatLayoutStyle = ChatLayoutStyle.DOCUMENT,
    showMinimapRail: Boolean,
    onStarterClick: (String) -> Unit,
    onRegenerateLast: () -> Unit = {},
    onToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val isNearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    val activeVisibleIndex by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }
    }

    val lastMsg = messages.lastOrNull()
    val tailKey = lastMsg?.let { "${it.id}:${it.content.length}:${it.reasoning.length}" }

    LaunchedEffect(messages.size, tailKey) {
        if (messages.isNotEmpty() && isNearBottom) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (messages.isEmpty()) {
            EmptyHeroView(
                modelName = modelName,
                onStarterClick = onStarterClick,
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .widthIn(max = 820.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 26.dp,
                    end = if (showMinimapRail) 42.dp else 26.dp,
                    top = 18.dp,
                    bottom = 26.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                items(
                    items = messages,
                    key = { it.id },
                    contentType = { it.role },
                ) { message ->
                    ChatMessageRow(
                        message = message,
                        isLastAssistant = message.id == messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id,
                        chatLayoutStyle = chatLayoutStyle,
                        onRegenerate = onRegenerateLast,
                        onToast = onToast,
                    )
                }
            }

            // Right-edge Turn Minimap Rail (signature desktop workstation detail)
            if (showMinimapRail && messages.size >= 2) {
                TurnMinimapRail(
                    totalItems = messages.size,
                    activeIndex = activeVisibleIndex.coerceIn(0, messages.lastIndex),
                    onJumpTo = { idx ->
                        scope.launch { listState.animateScrollToItem(idx) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp, top = 16.dp, bottom = 16.dp),
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isNearBottom,
                enter = SilkMotion.popEnter(motionEnabled),
                exit = SilkMotion.popExit(motionEnabled),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = if (showMinimapRail) 36.dp else 20.dp, bottom = 12.dp),
            ) {
                Surface(
                    onClick = {
                        scope.launch {
                            if (messages.isNotEmpty()) {
                                listState.animateScrollToItem(messages.lastIndex)
                            }
                        }
                    },
                    shape = CircleShape,
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.5.dp, palette.glassBorder),
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(36.dp).moPressScale(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "回到底部",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnMinimapRail(
    totalItems: Int,
    activeIndex: Int,
    onJumpTo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val maxTicks = 28
    val step = if (totalItems <= maxTicks) 1 else (totalItems + maxTicks - 1) / maxTicks
    val indices = remember(totalItems) {
        (0 until totalItems step step).toList()
    }

    Column(
        modifier = modifier.width(20.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (idx in indices) {
            val isActive = activeIndex >= idx && activeIndex < (idx + step)
            Box(
                modifier = Modifier
                    .clickable { onJumpTo(idx) }
                    .padding(vertical = 1.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (isActive) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = palette.surfaceHover,
                        border = BorderStroke(0.5.dp, palette.glassBorder),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 5.dp, vertical = 6.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(palette.accent),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(palette.textMuted.copy(alpha = 0.42f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHeroView(
    modelName: String,
    onStarterClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val starters = remember {
        listOf(
            "读懂报错：请帮我分析一段报错日志的根因、修法和验证方式",
            "任务拆解：把今天的开发需求拆解成可执行步骤并给出优先级",
            "代码审查：检查以下代码的并发安全、性能瓶颈与边界条件",
            "设备巡检：/shell id && uname -a && free -m",
        )
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = "SilkAgent",
                color = palette.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (modelName.isNotBlank()) "120Hz 原生 AI 工作台 · $modelName" else "120Hz 原生 AI 工作台 · 请先配置服务商与模型",
            color = palette.textSecondary,
            fontSize = 12.5.sp,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        ) {
            starters.forEachIndexed { idx, prompt ->
                Surface(
                    onClick = { onStarterClick(prompt) },
                    shape = RoundedCornerShape(11.dp),
                    color = palette.surfaceGlass,
                    border = BorderStroke(0.5.dp, palette.glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .moRiseIn(key = "starter_$idx", staggerIndex = idx, offsetDp = 12.dp)
                        .moPressScale(),
                ) {
                    Text(
                        text = prompt,
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageRow(
    message: ChatMessage,
    isLastAssistant: Boolean,
    chatLayoutStyle: ChatLayoutStyle,
    onRegenerate: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    var copyTick by remember { mutableIntStateOf(0) }
    val timeLabel = remember(message.createdAt) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.createdAt))
    }

    if (message.role == MessageRole.USER) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .moRiseIn(key = message.id, offsetDp = 10.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 14.dp,
                    topEnd = 14.dp,
                    bottomStart = 14.dp,
                    bottomEnd = 4.dp,
                ),
                color = palette.userBubble,
                border = BorderStroke(0.5.dp, palette.glassBorder),
                modifier = Modifier.widthIn(max = 600.dp),
            ) {
                Text(
                    text = message.content,
                    color = palette.userBubbleText,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = timeLabel,
                    color = palette.textMuted,
                    fontSize = 11.sp,
                )
                IconButton(
                    onClick = {
                        copyTick++
                        clipboard.setText(AnnotatedString(message.content))
                        onToast("已复制到剪贴板")
                    },
                    modifier = Modifier.size(22.dp).moTickBounce(copyTick),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "复制",
                        tint = palette.textMuted,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .moRiseIn(key = message.id, offsetDp = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Signature workstation status header: "已完成，用时 1分45秒 v" / "思考中..."
            if (message.reasoning.isNotBlank() || message.totalDurationMs > 0L || message.isStreaming) {
                ThinkingStatusHeader(
                    reasoning = message.reasoning,
                    durationMs = if (message.totalDurationMs > 0L) message.totalDurationMs else message.reasoningDurationMs,
                    isStreaming = message.isStreaming,
                )
            }

            if (message.toolCalls.isNotEmpty()) {
                ToolTraceRow(toolCalls = message.toolCalls)
            }

            if (message.content.isNotBlank()) {
                if (message.isError) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.danger.copy(alpha = 0.12f),
                        border = BorderStroke(0.5.dp, palette.danger.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = message.content,
                            color = palette.danger,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else if (chatLayoutStyle == ChatLayoutStyle.BUBBLE) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 4.dp,
                            topEnd = 16.dp,
                            bottomStart = 16.dp,
                            bottomEnd = 16.dp,
                        ),
                        color = palette.surfaceGlass,
                        border = BorderStroke(0.5.dp, palette.glassBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SilkMarkdownView(
                            markdown = message.content,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    SilkMarkdownView(
                        markdown = message.content,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (message.isStreaming && message.reasoning.isBlank()) {
                Text(
                    text = "正在生成回复…",
                    color = palette.textMuted,
                    fontSize = 13.sp,
                )
            }

            if (!message.isStreaming && message.content.isNotBlank() && !message.isError) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = {
                            copyTick++
                            clipboard.setText(AnnotatedString(message.content))
                            onToast("已复制回复内容")
                        },
                        modifier = Modifier.size(26.dp).moTickBounce(copyTick),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制回复",
                            tint = palette.textMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (isLastAssistant) {
                        IconButton(
                            onClick = onRegenerate,
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重新生成",
                                tint = palette.textMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        text = timeLabel,
                        color = palette.textMuted,
                        fontSize = 11.sp,
                    )
                    if (message.tokensPerSec > 0f) {
                        Text(
                            text = "${String.format(Locale.US, "%.0f", message.tokensPerSec)} Token/s",
                            color = palette.textMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingStatusHeader(
    reasoning: String,
    durationMs: Long,
    isStreaming: Boolean,
) {
    val palette = LocalSilkPalette.current
    var expanded by remember(isStreaming) { mutableStateOf(isStreaming && reasoning.isNotBlank()) }
    val durationLabel = formatDurationCn(durationMs)
    val label = if (isStreaming) {
        if (durationMs > 0L) "正在思考，已用时 $durationLabel" else "正在思考…"
    } else {
        if (durationMs > 0L) "已完成，用时 $durationLabel" else "已完成"
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = reasoning.isNotBlank()) { expanded = !expanded }
                .padding(vertical = 2.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isStreaming) {
                val shimmerBrush = rememberSilkShimmerBrush(
                    baseColor = palette.textMuted,
                    highlightColor = palette.textPrimary,
                )
                Text(
                    text = label,
                    style = TextStyle(
                        brush = shimmerBrush,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            } else {
                Text(
                    text = label,
                    color = palette.textMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
            if (reasoning.isNotBlank()) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "展开思考过程",
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = expanded && reasoning.isNotBlank(),
            enter = expandVertically(SilkMotion.springTween(SilkMotion.SpringPreset.SOFT)) + fadeIn(),
            exit = shrinkVertically(SilkMotion.springTween(SilkMotion.SpringPreset.SOFT)) + fadeOut(),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.thinkingBg,
                border = BorderStroke(0.5.dp, palette.glassBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = reasoning,
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(13.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolTraceRow(toolCalls: List<ToolCallItem>) {
    val palette = LocalSilkPalette.current
    var expanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Build,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "已调用工具 (${toolCalls.size})",
                color = palette.textSecondary,
                fontSize = 13.sp,
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(15.dp),
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tool in toolCalls) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.surfaceGlass,
                        border = BorderStroke(0.5.dp, palette.glassBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = tool.name,
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            )
                            if (tool.arguments.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = tool.arguments,
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 4,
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

/**
 * Floating collapsible task dock right above the composer (matches workstation checklist overlay).
 */
@Composable
fun FloatingTaskDock(
    tasks: List<SessionTaskItem>,
    onToggleTask: (SessionTaskItem) -> Unit,
    onOpenTasksTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tasks.isEmpty()) return
    val palette = LocalSilkPalette.current
    var expanded by remember { mutableStateOf(true) }
    val doneCount = tasks.count { it.done }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.surfaceGlass,
            border = BorderStroke(0.5.dp, palette.glassBorder),
            modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "任务  $doneCount/${tasks.size} 已完成",
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "管理",
                            color = palette.accent,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenTasksTab)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = "折叠任务",
                            tint = palette.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (task in tasks.take(6)) {
                            var tickCount by remember(task.id) { mutableIntStateOf(0) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .moRingPulse(tickCount, palette.success, 6.dp)
                                    .clickable {
                                        tickCount++
                                        onToggleTask(task)
                                    }
                                    .padding(vertical = 2.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .moTickBounce(tickCount)
                                        .clip(CircleShape)
                                        .background(if (task.done) palette.success else palette.warning),
                                )
                                Text(
                                    text = task.title,
                                    color = if (task.done) palette.textSecondary else palette.textPrimary,
                                    fontSize = 13.sp,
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

/**
 * In-chat microkernel tool authorization card (appears when AI invokes privileged/gated tools).
 */
@Composable
fun ToolApprovalDock(
    approval: PendingToolApproval?,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current

    AnimatedVisibility(
        visible = approval != null,
        enter = SilkMotion.popEnter(motionEnabled),
        exit = SilkMotion.popExit(motionEnabled),
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
    ) {
        if (approval != null) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                    modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "智能体请求调用工具：${approval.toolName}",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(text = approval.reason, color = palette.textSecondary, fontSize = 12.sp)
                        if (approval.arguments.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.codeBackground,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = approval.arguments.take(300),
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = onDeny,
                                shape = RoundedCornerShape(9.dp),
                                color = palette.settingsChipBg,
                                modifier = Modifier.moPressScale(),
                            ) {
                                Text("拒绝", color = palette.textSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                onClick = onApprove,
                                shape = RoundedCornerShape(9.dp),
                                color = palette.accent,
                                modifier = Modifier.moPressScale(),
                            ) {
                                Text("允许执行", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Zero-recomposition 120Hz workstation composer with multimodal attachments,
 * smart slash command popup, mode/model pills and live telemetry footer.
 */
@Composable
fun SilkComposer(
    isStreaming: Boolean,
    modelBadge: String,
    modelGroups: List<ProviderModelGroup>,
    pendingAttachments: List<ChatAttachment> = emptyList(),
    permissionMode: AgentPermissionMode,
    telemetry: SessionTelemetry,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onPickImage: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onCyclePermission: () -> Unit,
    reasoningEffort: String = "",
    onCycleReasoningEffort: () -> Unit = {},
    onSelectModelFromGroup: (channelId: String, config: ProviderConfig, modelId: String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onOpenTasks: () -> Unit,
    planActive: Boolean = false,
    onTogglePlan: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    val textFieldState = rememberTextFieldState()
    val hasText by remember { derivedStateOf { textFieldState.text.isNotBlank() || pendingAttachments.isNotEmpty() } }
    val slashMode by remember {
        derivedStateOf {
            val s = textFieldState.text.toString()
            s.startsWith("/") && !s.contains(" ") && s.length <= 16
        }
    }
    var showModelMenu by remember { mutableStateOf(false) }
    var modelSearchQuery by remember { mutableStateOf("") }
    var showPlusMenu by remember { mutableStateOf(false) }
    val totalModels = remember(modelGroups) { modelGroups.sumOf { it.models.size } }
    val slashCommands = remember {
        SlashCommandParser.catalog.map { spec ->
            val insert = if (spec.usage.contains(" ")) "/${spec.name} " else "/${spec.name}"
            insert to spec.description
        }
    }
    // 语音输入：识别文本追加进输入框
    val composerContext = LocalContext.current
    var voiceState by remember { mutableStateOf(VoiceInputState.IDLE) }
    val voiceController = remember {
        VoiceInputController(
            context = composerContext,
            onResult = { text ->
                if (text.isNotBlank()) {
                    val current = textFieldState.text.toString()
                    val sep = if (current.isEmpty() || current.endsWith(" ")) "" else " "
                    textFieldState.edit {
                        replace(length, length, sep + text)
                    }
                }
            },
            onStateChanged = { voiceState = it },
        )
    }
    DisposableEffect(voiceController) {
        onDispose { voiceController.destroy() }
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) voiceController.start()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Smart Slash Command Palette (MO POP spring)
        AnimatedVisibility(
            visible = slashMode,
            enter = SilkMotion.popEnter(motionEnabled),
            exit = SilkMotion.popExit(motionEnabled),
            modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth().padding(bottom = 6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                shadowElevation = 8.dp,
            ) {
                Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val typed = textFieldState.text.toString()
                    for ((cmd, desc) in slashCommands.filter { it.first.startsWith(typed) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    textFieldState.edit {
                                        replace(0, length, cmd)
                                    }
                                    if (cmd == "/new") {
                                        textFieldState.clearText()
                                        onSend("/new")
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(cmd.trim(), color = palette.accent, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                            Text(desc, color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Multimodal Attachment Preview Strip
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (att in pendingAttachments) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (att.kind == AttachmentKind.IMAGE) Icons.Rounded.Image else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = att.name,
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 140.dp),
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "移除附件",
                                tint = palette.textMuted,
                                modifier = Modifier.size(14.dp).clickable { onRemoveAttachment(att.id) },
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surfaceGlass,
            border = BorderStroke(0.8.dp, palette.glassBorder),
            modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                BasicTextField(
                    state = textFieldState,
                    textStyle = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 6),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                    decorator = TextFieldDecorator { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (textFieldState.text.isEmpty()) {
                                Text(
                                    text = "输入消息，或用 /task 记任务、/shell 跑命令、/mem 存记忆",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Left control group: + button, permission pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box {
                            Surface(
                                onClick = { showPlusMenu = true },
                                shape = CircleShape,
                                color = palette.surfaceHover,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "快捷指令",
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showPlusMenu,
                                onDismissRequest = { showPlusMenu = false },
                                containerColor = palette.settingsCard,
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) },
                                    text = { Text("添加图片（识图）", color = palette.textPrimary, fontSize = 12.5.sp) },
                                    onClick = {
                                        showPlusMenu = false
                                        onPickImage()
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) },
                                    text = { Text("添加代码 / 文本文件", color = palette.textPrimary, fontSize = 12.5.sp) },
                                    onClick = {
                                        showPlusMenu = false
                                        onPickFile()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("插件市场", color = palette.textPrimary, fontSize = 12.5.sp) },
                                    onClick = {
                                        showPlusMenu = false
                                        onOpenMarketplace()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("任务清单", color = palette.textPrimary, fontSize = 12.5.sp) },
                                    onClick = {
                                        showPlusMenu = false
                                        onOpenTasks()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("模型与服务商配置", color = palette.textPrimary, fontSize = 12.5.sp) },
                                    onClick = {
                                        showPlusMenu = false
                                        onOpenSettings()
                                    },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onCyclePermission)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(13.5.dp),
                            )
                            Text(
                                text = permissionMode.label,
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(13.5.dp),
                            )
                        }

                        // 推理强度轮换 chip：默认(不带参)/低/中/高
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onCycleReasoningEffort)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = when (reasoningEffort) {
                                    "low" -> "推理·低"
                                    "medium" -> "推理·中"
                                    "high" -> "推理·高"
                                    else -> "推理·默认"
                                },
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "切换推理强度",
                                tint = palette.textMuted,
                                modifier = Modifier.size(13.5.dp),
                            )
                        }

                        // 计划模式开关
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (planActive) palette.accentSoft else Color.Transparent)
                                .clickable(onClick = onTogglePlan)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = "计划模式",
                                tint = if (planActive) palette.accent else palette.textSecondary,
                                modifier = Modifier.size(13.5.dp),
                            )
                            Text(
                                text = if (planActive) "计划·开" else "计划",
                                color = if (planActive) palette.accent else palette.textSecondary,
                                fontSize = 12.sp,
                            )
                        }

                        // 语音输入
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (voiceState == VoiceInputState.LISTENING) {
                                        voiceController.stop()
                                    } else if (voiceController.hasMicPermission()) {
                                        voiceController.start()
                                    } else {
                                        micPermissionLauncher.launch(
                                            android.Manifest.permission.RECORD_AUDIO,
                                        )
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "语音输入",
                                tint = if (voiceState == VoiceInputState.LISTENING) {
                                    palette.danger
                                } else {
                                    palette.textSecondary
                                },
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    // Right control group: intuitive provider-grouped model switcher + send/stop button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        modelSearchQuery = ""
                                        showModelMenu = true
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = modelBadge.ifBlank { "选择模型" },
                                    color = if (modelBadge.isBlank()) palette.textMuted else palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 180.dp),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "切换模型",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = showModelMenu,
                                onDismissRequest = { showModelMenu = false },
                                containerColor = palette.settingsCard,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, palette.settingsCardBorder),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .widthIn(min = 264.dp, max = 320.dp)
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                ) {
                                    if (totalModels >= 8) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = palette.canvas,
                                            border = BorderStroke(0.6.dp, palette.settingsCardBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                                .height(32.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(13.dp))
                                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                                    if (modelSearchQuery.isEmpty()) {
                                                        Text("筛选模型…", color = palette.textMuted, fontSize = 11.5.sp)
                                                    }
                                                    BasicTextField(
                                                        value = modelSearchQuery,
                                                        onValueChange = { modelSearchQuery = it },
                                                        singleLine = true,
                                                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 12.sp),
                                                        cursorBrush = SolidColor(palette.accent),
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val q = modelSearchQuery.trim().lowercase(Locale.ROOT)
                                    val filteredGroups = modelGroups.mapNotNull { g ->
                                        val ms = if (q.isEmpty()) g.models else g.models.filter {
                                            it.lowercase(Locale.ROOT).contains(q) || g.providerName.lowercase(Locale.ROOT).contains(q)
                                        }
                                        if (ms.isEmpty()) null else g.copy(models = ms)
                                    }

                                    if (filteredGroups.isEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 14.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = if (totalModels == 0) "尚未添加可用模型" else "未找到匹配模型",
                                                color = palette.textSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            if (totalModels == 0) {
                                                Text(
                                                    text = "点击下方「管理服务商与模型」获取或添加",
                                                    color = palette.textMuted,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 320.dp)
                                                .verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            filteredGroups.forEachIndexed { gIdx, group ->
                                                if (gIdx > 0) {
                                                    HorizontalDivider(
                                                        color = palette.divider,
                                                        thickness = 0.5.dp,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                    )
                                                }
                                                // Provider group header
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(5.5.dp)
                                                                .clip(CircleShape)
                                                                .background(if (group.isConfigured) palette.success else palette.warning),
                                                        )
                                                        Text(
                                                            text = group.providerName,
                                                            color = palette.textMuted,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Text(
                                                        text = "${group.models.size}",
                                                        color = palette.textMuted,
                                                        fontSize = 10.5.sp,
                                                    )
                                                }

                                                for (m in group.models) {
                                                    val isActiveModel = group.isActiveProvider && m == modelBadge
                                                    val isReasoning = ModelCatalogHelper.isReasoningModel(m)
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(7.dp))
                                                            .background(if (isActiveModel) palette.accentSoft else Color.Transparent)
                                                            .clickable {
                                                                showModelMenu = false
                                                                onSelectModelFromGroup(group.channelId, group.config, m)
                                                            }
                                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Text(
                                                            text = m,
                                                            color = if (isActiveModel) palette.accent else palette.textPrimary,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = if (isActiveModel) FontWeight.SemiBold else FontWeight.Normal,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                        ) {
                                                            if (isReasoning) {
                                                                Surface(
                                                                    shape = RoundedCornerShape(4.dp),
                                                                    color = palette.settingsChipBg,
                                                                ) {
                                                                    Text(
                                                                        text = "推理",
                                                                        color = palette.textMuted,
                                                                        fontSize = 10.sp,
                                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                                    )
                                                                }
                                                            }
                                                            if (isActiveModel) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Check,
                                                                    contentDescription = "当前模型",
                                                                    tint = palette.accent,
                                                                    modifier = Modifier.size(14.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(
                                        color = palette.divider,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable {
                                                showModelMenu = false
                                                onOpenSettings()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "管理服务商与模型…",
                                            color = palette.accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }

                        if (isStreaming) {
                            Surface(
                                onClick = onStop,
                                shape = CircleShape,
                                color = palette.danger,
                                modifier = Modifier.size(31.dp).moPressScale(),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "停止生成",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                onClick = {
                                    val text = textFieldState.text.toString().trim()
                                    if (text.isNotEmpty() || pendingAttachments.isNotEmpty()) {
                                        textFieldState.clearText()
                                        onSend(text)
                                    }
                                },
                                enabled = hasText,
                                shape = CircleShape,
                                color = if (hasText) palette.accent else palette.accent.copy(alpha = 0.35f),
                                modifier = Modifier.size(31.dp).moPressScale(),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "发送",
                                        tint = Color.White.copy(alpha = if (hasText) 1f else 0.7f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Workstation bottom telemetry strip (turns, speed, tokens, context %)
        Spacer(modifier = Modifier.height(7.dp))
        Row(
            modifier = Modifier.widthIn(max = 800.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(12.dp),
                )
                val speedPart = if (telemetry.tokensPerSec > 0f) {
                    " · ${String.format(Locale.US, "%.0f", telemetry.tokensPerSec)} Token/s"
                } else ""
                Text(
                    text = "${telemetry.turns} 轮 ${telemetry.steps} 步$speedPart",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = "${formatTokenCount(telemetry.estimatedTokens)} Token",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                )
            }

            Text(
                text = "上下文 ${telemetry.contextUsagePercent}%",
                color = palette.textMuted,
                fontSize = 11.sp,
            )
        }
    }
}

private fun formatDurationCn(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(1L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return if (mins > 0L) "${mins}分${secs}秒" else "${secs}秒"
}

private fun formatTokenCount(tokens: Int): String {
    return when {
        tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000f)
        tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000f)
        else -> tokens.toString()
    }
}
