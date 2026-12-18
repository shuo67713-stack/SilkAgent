package dev.silkagent.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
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
import dev.silkagent.app.core.model.PendingToolApproval
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderModelGroup
import dev.silkagent.app.core.model.ProviderProtocol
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MESSAGE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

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
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val bottomThresholdPx = remember(density) { with(density) { 72.dp.roundToPx() } }

    val bottomMetrics by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            ViewportBottomMetrics(
                totalItemsCount = info.totalItemsCount,
                lastVisibleIndex = lastVisible?.index ?: -1,
                lastVisibleEndOffsetPx = lastVisible?.let { it.offset + it.size } ?: 0,
                viewportEndOffsetPx = info.viewportEndOffset,
            )
        }
    }

    val isAtBottom by remember(bottomThresholdPx) {
        derivedStateOf { ChatAutoScrollPolicy.isAtBottom(bottomMetrics, bottomThresholdPx) }
    }

    val activeVisibleIndex by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }
    }

    var isFollowingBottom by remember { mutableStateOf(true) }
    var lastObservedUserMsgId by remember { mutableStateOf<String?>(null) }

    // Precompute O(N) once per message list update instead of O(N^2) inside LazyColumn items.
    val lastAssistantId = remember(messages) {
        messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id
    }
    val latestUserId = remember(messages) {
        messages.lastOrNull { it.role == MessageRole.USER }?.id
    }
    val seenMessageIds = remember { HashSet<String>() }
    val lastMsg = messages.lastOrNull()
    val tailKey = lastMsg?.let { "${it.id}:${it.content.length}:${it.reasoning.length}:${it.toolCalls.size}:${it.isStreaming}" }

    // Track user drag gestures accurately so scrolling up inside a long streaming message never yanks back.
    LaunchedEffect(listState, bottomThresholdPx) {
        snapshotFlow { listState.isScrollInProgress to isAtBottom }
            .distinctUntilChanged()
            .collect { (scrolling, atBottom) ->
                isFollowingBottom = ChatAutoScrollPolicy.nextFollowState(
                    currentlyFollowing = isFollowingBottom,
                    isUserScrolling = scrolling,
                    isAtBottomNow = atBottom,
                    newUserMessageArrived = false,
                )
            }
    }

    LaunchedEffect(messages.size, tailKey) {
        if (messages.isEmpty()) {
            isFollowingBottom = true
            return@LaunchedEffect
        }
        val latestUserMsgId = latestUserId
        val newUserArrived = latestUserMsgId != null && latestUserMsgId != lastObservedUserMsgId
        if (newUserArrived) {
            lastObservedUserMsgId = latestUserMsgId
            isFollowingBottom = ChatAutoScrollPolicy.nextFollowState(
                currentlyFollowing = isFollowingBottom,
                isUserScrolling = listState.isScrollInProgress,
                isAtBottomNow = isAtBottom,
                newUserMessageArrived = true,
            )
        }

        if (isFollowingBottom && !listState.isScrollInProgress) {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            if (lastVisible == null || lastVisible.index < messages.lastIndex) {
                listState.scrollToItem(messages.lastIndex)
                val afterInfo = listState.layoutInfo
                val afterLast = afterInfo.visibleItemsInfo.lastOrNull()
                if (afterLast != null && afterLast.index == messages.lastIndex) {
                    val overflow = (afterLast.offset + afterLast.size) - afterInfo.viewportEndOffset
                    if (overflow > 0) {
                        listState.scrollBy(overflow.toFloat())
                    }
                }
            } else {
                val overflow = ChatAutoScrollPolicy.bottomOverflowPx(
                    ViewportBottomMetrics(
                        totalItemsCount = info.totalItemsCount,
                        lastVisibleIndex = lastVisible.index,
                        lastVisibleEndOffsetPx = lastVisible.offset + lastVisible.size,
                        viewportEndOffsetPx = info.viewportEndOffset,
                    )
                )
                if (overflow > 0) {
                    listState.scrollBy(overflow.toFloat())
                }
            }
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (showMinimapRail) 24.dp else 16.dp, vertical = 12.dp),
            )
        } else {
            val horizontalStart = if (showMinimapRail) 26.dp else 16.dp
            val horizontalEnd = if (showMinimapRail) 42.dp else 16.dp

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .widthIn(max = 820.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = horizontalStart,
                    end = horizontalEnd,
                    top = 16.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                items(
                    items = messages,
                    key = { it.id },
                    contentType = { it.role },
                ) { message ->
                    val shouldAnimate = remember(message.id) {
                        val isNewTail = message.id == lastMsg?.id && !seenMessageIds.contains(message.id)
                        seenMessageIds.add(message.id)
                        isNewTail
                    }
                    ChatMessageRow(
                        message = message,
                        isLastAssistant = message.id == lastAssistantId,
                        chatLayoutStyle = chatLayoutStyle,
                        animateEntrance = shouldAnimate,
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
                        isFollowingBottom = idx == messages.lastIndex
                        scope.launch { listState.animateScrollToItem(idx) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp, top = 16.dp, bottom = 16.dp),
                )
            }

            AnimatedVisibility(
                visible = !isAtBottom,
                enter = SilkMotion.popEnter(motionEnabled),
                exit = SilkMotion.popExit(motionEnabled),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = if (showMinimapRail) 36.dp else 16.dp, bottom = 12.dp),
            ) {
                Surface(
                    onClick = {
                        isFollowingBottom = true
                        scope.launch {
                            if (messages.isNotEmpty()) {
                                val info = listState.layoutInfo
                                val lastVisible = info.visibleItemsInfo.lastOrNull()
                                if (lastVisible == null || lastVisible.index < messages.lastIndex) {
                                    listState.animateScrollToItem(messages.lastIndex)
                                }
                                val afterInfo = listState.layoutInfo
                                val afterLast = afterInfo.visibleItemsInfo.lastOrNull()
                                if (afterLast != null && afterLast.index == messages.lastIndex) {
                                    val overflow = (afterLast.offset + afterLast.size) - afterInfo.viewportEndOffset
                                    if (overflow > 0) {
                                        listState.animateScrollBy(overflow.toFloat())
                                    }
                                }
                            }
                        }
                    },
                    shape = CircleShape,
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.8.dp, palette.glassBorder),
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(42.dp).moPressScale(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "回到底部",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp),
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
        modifier = modifier.width(22.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (idx in indices) {
            val isActive = activeIndex >= idx && activeIndex < (idx + step)
            Box(
                modifier = Modifier
                    .clickable { onJumpTo(idx) }
                    .padding(vertical = 2.dp),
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
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        ) {
            starters.forEachIndexed { idx, prompt ->
                Surface(
                    onClick = { onStarterClick(prompt) },
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surfaceGlass,
                    border = BorderStroke(0.5.dp, palette.glassBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .moRiseIn(key = "starter_$idx", staggerIndex = idx, offsetDp = 12.dp)
                        .moPressScale(),
                ) {
                    Text(
                        text = prompt,
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        lineHeight = 20.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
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
    animateEntrance: Boolean,
    onRegenerate: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    var copyTick by remember { mutableIntStateOf(0) }
    val timeLabel = remember(message.createdAt) {
        Instant.ofEpochMilli(message.createdAt)
            .atZone(ZoneId.systemDefault())
            .format(MESSAGE_TIME_FORMATTER)
    }

    val rowModifier = if (animateEntrance) {
        Modifier.fillMaxWidth().moRiseIn(key = message.id, offsetDp = 10.dp)
    } else {
        Modifier.fillMaxWidth()
    }

    if (message.role == MessageRole.USER) {
        Column(
            modifier = rowModifier,
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 15.dp,
                    topEnd = 15.dp,
                    bottomStart = 15.dp,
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
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                    modifier = Modifier.size(34.dp).moTickBounce(copyTick),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "复制",
                        tint = palette.textMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    } else {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                            lineHeight = 22.sp,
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
                            isStreaming = message.isStreaming,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    SilkMarkdownView(
                        markdown = message.content,
                        isStreaming = message.isStreaming,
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
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            copyTick++
                            clipboard.setText(AnnotatedString(message.content))
                            onToast("已复制回复内容")
                        },
                        modifier = Modifier.size(36.dp).moTickBounce(copyTick),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制回复",
                            tint = palette.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (isLastAssistant) {
                        IconButton(
                            onClick = onRegenerate,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重新生成",
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = timeLabel,
                        color = palette.textMuted,
                        fontSize = 11.sp,
                    )
                    if (message.tokensPerSec > 0f) {
                        Spacer(modifier = Modifier.width(6.dp))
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
                .padding(vertical = 6.dp, horizontal = 4.dp),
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
                    modifier = Modifier.size(17.dp),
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
                    lineHeight = 21.sp,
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
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Build,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(14.dp),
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
                modifier = Modifier.size(16.dp),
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
                        Column(modifier = Modifier.padding(11.dp)) {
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
                                    lineHeight = 18.sp,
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
    compactMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (tasks.isEmpty()) return
    val palette = LocalSilkPalette.current
    var expanded by remember { mutableStateOf(!compactMode) }
    LaunchedEffect(compactMode) {
        if (compactMode) expanded = false
    }
    val doneCount = tasks.count { it.done }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 12.dp else 16.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.surfaceGlass,
            border = BorderStroke(0.5.dp, palette.glassBorder),
            modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = if (compactMode) 6.dp else 8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 34.dp)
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
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "任务  $doneCount/${tasks.size} 已完成",
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "管理",
                            color = palette.accent,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenTasksTab)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = "折叠任务",
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .heightIn(max = if (compactMode) 96.dp else 184.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (task in tasks.take(6)) {
                            var tickCount by remember(task.id) { mutableIntStateOf(0) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .moRingPulse(tickCount, palette.success, 6.dp)
                                    .clickable {
                                        tickCount++
                                        onToggleTask(task)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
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
    compactMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current

    AnimatedVisibility(
        visible = approval != null,
        enter = SilkMotion.popEnter(motionEnabled),
        exit = SilkMotion.popExit(motionEnabled),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 12.dp else 16.dp, vertical = if (compactMode) 2.dp else 4.dp),
    ) {
        if (approval != null) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                    modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(if (compactMode) 10.dp else 14.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 8.dp),
                    ) {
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (approval.reason.isNotBlank()) {
                            Text(
                                text = approval.reason,
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                maxLines = if (compactMode) 2 else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (approval.arguments.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.codeBackground,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = if (compactMode) 64.dp else 132.dp),
                            ) {
                                Text(
                                    text = approval.arguments,
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(10.dp),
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
                                modifier = Modifier.heightIn(min = 38.dp).moPressScale(),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                    Text("拒绝", color = palette.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                onClick = onApprove,
                                shape = RoundedCornerShape(9.dp),
                                color = palette.accent,
                                modifier = Modifier.heightIn(min = 38.dp).moPressScale(),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                    Text("允许执行", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
 * Workstation composer with multimodal attachments,
 * smart slash command popup, virtualized provider-grouped model picker, and live telemetry footer.
 */
@Composable
fun SilkComposer(
    isStreaming: Boolean,
    modelBadge: String,
    modelGroups: List<ProviderModelGroup>,
    pendingAttachments: List<ChatAttachment> = emptyList(),
    permissionMode: AgentPermissionMode,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onPickImage: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onCyclePermission: () -> Unit,
    onSelectModelFromGroup: (channelId: String, config: ProviderConfig, modelId: String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onOpenTasks: () -> Unit,
    textFieldState: TextFieldState = rememberTextFieldState(),
    canAcceptMessage: Boolean = true,
    clearTextOnSend: Boolean = true,
    compactMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val motionEnabled = LocalSilkMotionEnabled.current
    val hasTextInput by remember(textFieldState) {
        derivedStateOf { textFieldState.text.isNotBlank() }
    }
    val canSend = hasTextInput || pendingAttachments.isNotEmpty()
    val slashMode by remember(textFieldState) {
        derivedStateOf {
            val s = textFieldState.text
            s.length <= 16 && s.startsWith("/") && !s.contains(' ')
        }
    }
    var showModelMenu by remember { mutableStateOf(false) }
    var modelSearchQuery by remember { mutableStateOf("") }
    var showPlusMenu by remember { mutableStateOf(false) }
    val totalModels = remember(modelGroups) { modelGroups.sumOf { it.models.size } }
    val pickerEntries = remember(modelGroups, modelSearchQuery, modelBadge) {
        ModelPickerCatalog.buildEntries(
            modelGroups = modelGroups,
            query = modelSearchQuery,
            activeModelBadge = modelBadge,
        )
    }
    val slashCommands = remember {
        listOf(
            "/find-plugin " to "AI 检索 16,000+ 社区插件与主题",
            "/task " to "添加任务到看板",
            "/shell " to "执行 Root/Shizuku 终端命令",
            "/fetch " to "读取并总结网页正文",
            "/mem " to "写入本地长期记忆",
            "/new" to "开启全新对话",
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (compactMode) 12.dp else 16.dp,
                vertical = if (compactMode) 4.dp else 8.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Measure controls first. Suggestions and attachments share the remaining height.
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = slashMode,
                enter = SilkMotion.popEnter(motionEnabled),
                exit = SilkMotion.popExit(motionEnabled),
                modifier = Modifier.widthIn(max = 800.dp).fillMaxWidth().padding(bottom = 6.dp),
            ) {
                val typed = textFieldState.text.toString()
                val matchedSlash = slashCommands.filter { it.first.startsWith(typed) }
                if (matchedSlash.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.settingsCard,
                        border = BorderStroke(1.dp, palette.settingsCardBorder),
                        shadowElevation = 8.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .heightIn(max = if (compactMode) 116.dp else 220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for ((cmd, desc) in matchedSlash) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (cmd == "/new") {
                                                textFieldState.edit {
                                                    replace(0, length, "/new")
                                                }
                                                if (clearTextOnSend) {
                                                    textFieldState.clearText()
                                                }
                                                onSend("/new")
                                            } else {
                                                textFieldState.edit {
                                                    replace(0, length, cmd)
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = cmd.trim(),
                                        color = palette.accent,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = desc,
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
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
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (att.kind == AttachmentKind.IMAGE) Icons.Rounded.Image else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = att.name,
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 150.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { onRemoveAttachment(att.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "移除附件",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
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
            Column(
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = if (compactMode) 8.dp else 11.dp,
                ),
            ) {
                BasicTextField(
                    state = textFieldState,
                    textStyle = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 13.5.sp,
                        lineHeight = 22.sp,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    lineLimits = TextFieldLineLimits.MultiLine(
                        minHeightInLines = 1,
                        maxHeightInLines = if (compactMode) 3 else 6,
                    ),
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                    decorator = TextFieldDecorator { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (textFieldState.text.isEmpty()) {
                                Text(
                                    text = "输入消息，或用 /task 记任务、/shell 跑命令、/mem 存记忆",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 21.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )

                Spacer(modifier = Modifier.height(if (compactMode) 6.dp else 10.dp))

                // Action bar: Left fixed tools + flexible weighted Model Switcher + Right fixed Send/Stop button.
                // Long model names strictly truncate inside weight(1f) and can NEVER squeeze the Send/Stop button.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        Surface(
                            onClick = { showPlusMenu = true },
                            shape = CircleShape,
                            color = palette.surfaceHover,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "快捷指令与附件",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showPlusMenu,
                            onDismissRequest = { showPlusMenu = false },
                            containerColor = palette.settingsCard,
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp)) },
                                text = { Text("添加图片（识图）", color = palette.textPrimary, fontSize = 13.sp) },
                                onClick = {
                                    showPlusMenu = false
                                    onPickImage()
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp)) },
                                text = { Text("添加代码 / 文本文件", color = palette.textPrimary, fontSize = 12.sp) },
                                onClick = {
                                    showPlusMenu = false
                                    onPickFile()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("插件市场", color = palette.textPrimary, fontSize = 13.sp) },
                                onClick = {
                                    showPlusMenu = false
                                    onOpenMarketplace()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("任务清单", color = palette.textPrimary, fontSize = 13.sp) },
                                onClick = {
                                    showPlusMenu = false
                                    onOpenTasks()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("模型与服务商配置", color = palette.textPrimary, fontSize = 13.sp) },
                                onClick = {
                                    showPlusMenu = false
                                    onOpenSettings()
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCyclePermission)
                            .padding(horizontal = 7.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "切换权限模式",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = permissionMode.label,
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }

                    // Flexible middle-right slot for provider-grouped model switcher
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        modelSearchQuery = ""
                                        showModelMenu = true
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = modelBadge.ifBlank { "选择模型" },
                                    color = if (modelBadge.isBlank()) palette.textMuted else palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "切换模型",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(15.dp),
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
                                        .widthIn(min = 276.dp, max = 332.dp)
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                ) {
                                    if (totalModels >= 5 || modelGroups.size >= 2) {
                                        Surface(
                                            shape = RoundedCornerShape(9.dp),
                                            color = palette.canvas,
                                            border = BorderStroke(0.8.dp, palette.settingsCardBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                                .height(38.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
                                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                                    if (modelSearchQuery.isEmpty()) {
                                                        Text("按服务商、协议或模型名筛选…", color = palette.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                                if (modelSearchQuery.isNotEmpty()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .clickable { modelSearchQuery = "" },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (pickerEntries.isEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 16.dp),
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
                                        // DropdownMenu queries intrinsic width; lazy layouts cannot supply it.
                                        // Explicit width AND height intercept those queries before LazyColumn.
                                        val listHeight = (pickerEntries.size * 44).coerceIn(88, 308).dp
                                        LazyColumn(
                                            modifier = Modifier
                                                .width(308.dp)
                                                .height(listHeight),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            items(
                                                items = pickerEntries,
                                                key = { it.stableKey },
                                                contentType = { entry ->
                                                    when (entry) {
                                                        is ModelPickerEntry.GroupHeader -> "header"
                                                        is ModelPickerEntry.ModelItem -> "model"
                                                    }
                                                },
                                            ) { entry ->
                                                when (entry) {
                                                    is ModelPickerEntry.GroupHeader -> {
                                                        val group = entry.group
                                                        Column(modifier = Modifier.fillMaxWidth()) {
                                                            if (entry.showDivider) {
                                                                HorizontalDivider(
                                                                    color = palette.divider,
                                                                    thickness = 0.5.dp,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                                )
                                                            }
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                            ) {
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                    modifier = Modifier.weight(1f),
                                                                ) {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .size(6.dp)
                                                                            .clip(CircleShape)
                                                                            .background(if (group.isConfigured) palette.accent else palette.warning),
                                                                    )
                                                                    Text(
                                                                        text = group.providerName,
                                                                        color = palette.textSecondary,
                                                                        fontSize = 11.5.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                        modifier = Modifier.weight(1f, fill = false),
                                                                    )
                                                                    Surface(
                                                                        shape = RoundedCornerShape(4.dp),
                                                                        color = palette.settingsChipBg,
                                                                    ) {
                                                                        Text(
                                                                            text = shortProtocolLabel(group.protocol),
                                                                            color = palette.textMuted,
                                                                            fontSize = 10.sp,
                                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                                        )
                                                                    }
                                                                }
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text(
                                                                    text = "${if (group.isConfigured) "已配置" else "未配置"} · ${entry.matchedModelCount}",
                                                                    color = if (group.isConfigured) palette.textMuted else palette.warning,
                                                                    fontSize = 10.5.sp,
                                                                )
                                                            }
                                                        }
                                                    }

                                                    is ModelPickerEntry.ModelItem -> {
                                                        val group = entry.group
                                                        val isActiveModel = entry.isActiveModel
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .heightIn(min = 40.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .background(if (isActiveModel) palette.accentSoft else Color.Transparent)
                                                                .clickable {
                                                                    showModelMenu = false
                                                                    onSelectModelFromGroup(group.channelId, group.config, entry.modelId)
                                                                }
                                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .width(3.dp)
                                                                    .height(16.dp)
                                                                    .clip(RoundedCornerShape(2.dp))
                                                                    .background(if (isActiveModel) palette.accent else Color.Transparent),
                                                            )
                                                            Text(
                                                                text = entry.modelId,
                                                                color = if (isActiveModel) palette.accent else palette.textPrimary,
                                                                fontSize = 13.sp,
                                                                fontWeight = if (isActiveModel) FontWeight.SemiBold else FontWeight.Normal,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                            ) {
                                                                if (entry.isReasoning) {
                                                                    Surface(
                                                                        shape = RoundedCornerShape(4.dp),
                                                                        color = palette.settingsChipBg,
                                                                    ) {
                                                                        Text(
                                                                            text = "推理",
                                                                            color = palette.textMuted,
                                                                            fontSize = 10.5.sp,
                                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                                        )
                                                                    }
                                                                }
                                                                if (isActiveModel) {
                                                                    Icon(
                                                                        imageVector = Icons.Rounded.Check,
                                                                        contentDescription = "当前模型",
                                                                        tint = palette.accent,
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

                                    HorizontalDivider(
                                        color = palette.divider,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 40.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                showModelMenu = false
                                                onOpenSettings()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(15.dp),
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
                    }

                    // Far-right fixed Send / Stop button
                    if (isStreaming) {
                        Surface(
                            onClick = onStop,
                            shape = CircleShape,
                            color = palette.danger,
                            modifier = Modifier.size(44.dp).moPressScale(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "停止生成",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = {
                                val text = textFieldState.text.toString().trim()
                                if (ComposerSendPolicy.canSubmit(text, pendingAttachments.size)) {
                                    if (ComposerSendPolicy.shouldClearInputOnSend(
                                            trimmedText = text,
                                            canAcceptMessage = canAcceptMessage,
                                            clearTextOnSend = clearTextOnSend,
                                        )
                                    ) {
                                        textFieldState.clearText()
                                    }
                                    onSend(text)
                                }
                            },
                            enabled = canSend,
                            shape = CircleShape,
                            color = if (canSend) palette.accent else palette.accent.copy(alpha = 0.35f),
                            modifier = Modifier.size(44.dp).moPressScale(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "发送",
                                    tint = Color.White.copy(alpha = if (canSend) 1f else 0.7f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Workstation bottom telemetry strip is rendered by SilkTelemetryStrip
        // outside SilkComposer so streaming telemetry updates never recompose the composer.
    }
}

/**
 * Live telemetry footer (turns/steps/speed, token count, context usage).
 * Kept outside SilkComposer so 32ms streaming updates only invalidate this strip.
 */
@Composable
fun SilkTelemetryStrip(
    telemetry: SessionTelemetry,
    compactMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (compactMode) return
    val palette = LocalSilkPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 12.dp else 16.dp, vertical = if (compactMode) 4.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .widthIn(max = 800.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(13.dp),
                )
                val speedPart = if (telemetry.tokensPerSec > 0f) {
                    " · ${String.format(Locale.US, "%.0f", telemetry.tokensPerSec)} Token/s"
                } else ""
                Text(
                    text = "${telemetry.turns} 轮 ${telemetry.steps} 步$speedPart",
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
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
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "${formatTokenCount(telemetry.estimatedTokens)} Token",
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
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

private fun shortProtocolLabel(protocol: ProviderProtocol): String = when (protocol) {
    ProviderProtocol.OPENAI_COMPATIBLE -> "OpenAI"
    ProviderProtocol.OPENAI_RESPONSES -> "Responses"
    ProviderProtocol.ANTHROPIC -> "Claude"
    ProviderProtocol.ANTIGRAVITY_GATEWAY -> "AGY"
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
