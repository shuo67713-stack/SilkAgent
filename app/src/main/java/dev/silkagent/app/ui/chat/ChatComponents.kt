package dev.silkagent.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ToolCallItem
import dev.silkagent.app.ui.markdown.SilkMarkdownView
import dev.silkagent.app.ui.theme.LocalSilkPalette
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SilkChatList(
    messages: List<ChatMessage>,
    modelName: String,
    onStarterClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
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

    val lastMsg = messages.lastOrNull()
    val tailKey = lastMsg?.let { "${it.id}:${it.content.length}:${it.reasoning.length}" }

    LaunchedEffect(messages.size, tailKey) {
        if (messages.isNotEmpty() && isNearBottom) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (messages.isEmpty()) {
            EmptyHeroView(
                modelName = modelName,
                onStarterClick = onStarterClick,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .padding(horizontal = 24.dp),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(
                    items = messages,
                    key = { it.id },
                    contentType = { it.role },
                ) { message ->
                    ChatMessageRow(message = message)
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isNearBottom,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 14.dp),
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
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "Scroll to bottom",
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
private fun EmptyHeroView(
    modelName: String,
    onStarterClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val starters = remember {
        listOf(
            "帮我设计一个 120Hz 原生 Android 架构方案",
            "Write a clean Kotlin coroutine rate limiter",
            "总结如何排查 Android 渲染掉帧与内存问题",
        )
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.accentSoft,
            border = BorderStroke(0.5.dp, palette.glassBorder),
            modifier = Modifier.size(54.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "SilkAgent",
            color = palette.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.4).sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Native 120Hz AI & Agent Workspace · $modelName",
            color = palette.textSecondary,
            fontSize = 13.sp,
        )
        Spacer(modifier = Modifier.height(26.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        ) {
            for (prompt in starters) {
                Surface(
                    onClick = { onStarterClick(prompt) },
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceGlass,
                    border = BorderStroke(0.5.dp, palette.glassBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = prompt,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageRow(message: ChatMessage) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current

    if (message.role == MessageRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = 20.dp,
                    bottomEnd = 6.dp,
                ),
                color = palette.userBubble,
                border = BorderStroke(0.5.dp, palette.glassBorder),
                modifier = Modifier.widthIn(max = 620.dp),
            ) {
                Text(
                    text = message.content,
                    color = palette.userBubbleText,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (message.reasoning.isNotBlank()) {
                ThinkingCard(
                    reasoning = message.reasoning,
                    durationMs = message.reasoningDurationMs,
                    isStreaming = message.isStreaming && message.content.isBlank(),
                )
            }

            if (message.toolCalls.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (tool in message.toolCalls) {
                        ToolCallCard(tool = tool)
                    }
                }
            }

            if (message.content.isNotBlank()) {
                if (message.isError) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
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
                } else {
                    SilkMarkdownView(
                        markdown = message.content,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (message.isStreaming && message.reasoning.isBlank()) {
                Text(
                    text = "Thinking…",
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
                        onClick = { clipboard.setText(AnnotatedString(message.content)) },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy response",
                            tint = palette.textMuted,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingCard(
    reasoning: String,
    durationMs: Long,
    isStreaming: Boolean,
) {
    val palette = LocalSilkPalette.current
    var expanded by remember(isStreaming) { mutableStateOf(isStreaming) }
    val seconds = (durationMs / 1000.0).coerceAtLeast(0.1)
    val title = if (isStreaming) {
        "Thinking… (${String.format(Locale.US, "%.1f", seconds)}s)"
    } else if (durationMs > 0L) {
        "Thought for ${String.format(Locale.US, "%.1f", seconds)}s"
    } else {
        "Thought process"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.thinkingBg,
        border = BorderStroke(0.5.dp, palette.glassBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = title,
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle reasoning",
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Text(
                    text = reasoning,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolCallCard(tool: ToolCallItem) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceGlass,
        border = BorderStroke(0.5.dp, palette.glassBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Build,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tool.name,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                )
            }
            if (tool.arguments.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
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

/**
 * Zero-recomposition 120Hz composer:
 * Uses TextFieldState directly so typing characters NEVER recomposes the surrounding chat tree.
 */
@Composable
fun SilkComposer(
    isStreaming: Boolean,
    modelBadge: String,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val textFieldState = rememberTextFieldState()
    val hasText by remember { derivedStateOf { textFieldState.text.isNotBlank() } }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.surfaceGlass,
            border = BorderStroke(0.5.dp, palette.glassBorder),
            shadowElevation = 2.dp,
            modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                BasicTextField(
                    state = textFieldState,
                    textStyle = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 6),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    decorator = TextFieldDecorator { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (textFieldState.text.isEmpty()) {
                                Text(
                                    text = "Message SilkAgent…",
                                    color = palette.textMuted,
                                    fontSize = 15.sp,
                                )
                            }
                            innerTextField()
                        }
                    },
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(10.dp),
                        color = palette.accentSoft,
                    ) {
                        Text(
                            text = modelBadge,
                            color = palette.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }

                    if (isStreaming) {
                        Surface(
                            onClick = onStop,
                            shape = CircleShape,
                            color = palette.danger,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = {
                                val text = textFieldState.text.toString().trim()
                                if (text.isNotEmpty()) {
                                    textFieldState.clearText()
                                    onSend(text)
                                }
                            },
                            enabled = hasText,
                            shape = CircleShape,
                            color = if (hasText) palette.accent else palette.textMuted.copy(alpha = 0.25f),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Send",
                                    tint = if (hasText) Color.White else palette.textMuted,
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
