package dev.silkagent.app.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.markdown.InlineToken
import dev.silkagent.app.core.markdown.MarkdownBlock
import dev.silkagent.app.core.markdown.SilkMarkdownParser
import dev.silkagent.app.ui.theme.LocalSilkPalette
import dev.silkagent.app.ui.theme.SilkPalette
import kotlinx.coroutines.delay

@Composable
fun SilkMarkdownView(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val blocks = remember(markdown) { SilkMarkdownParser.parseBlocks(markdown) }

    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (block in blocks) {
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 17.5.sp
                            2 -> 15.5.sp
                            3 -> 14.5.sp
                            else -> 13.5.sp
                        }
                        Text(
                            text = rememberInlineAnnotated(block.text, palette),
                            color = palette.textPrimary,
                            fontSize = size,
                            lineHeight = size * 1.45f,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    is MarkdownBlock.Paragraph -> {
                        Text(
                            text = rememberInlineAnnotated(block.text, palette),
                            color = palette.textPrimary,
                            fontSize = 13.5.sp,
                            lineHeight = 23.sp,
                            letterSpacing = 0.1.sp,
                        )
                    }

                    is MarkdownBlock.CodeBlock -> {
                        CodeBlockCard(language = block.language, code = block.code)
                    }

                    is MarkdownBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.thinkingBg)
                                .padding(horizontal = 13.dp, vertical = 10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.accent),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = rememberInlineAnnotated(block.text, palette),
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                lineHeight = 21.sp,
                            )
                        }
                    }

                    is MarkdownBlock.BulletList -> {
                        Column(
                            modifier = Modifier.padding(start = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (item in block.items) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "•",
                                        color = palette.textMuted,
                                        fontSize = 13.5.sp,
                                        lineHeight = 23.sp,
                                        modifier = Modifier.padding(end = 10.dp),
                                    )
                                    Text(
                                        text = rememberInlineAnnotated(item, palette),
                                        color = palette.textPrimary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 23.sp,
                                        letterSpacing = 0.1.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    is MarkdownBlock.OrderedList -> {
                        Column(
                            modifier = Modifier.padding(start = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for ((num, item) in block.items) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "$num.",
                                        color = palette.textSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 23.sp,
                                        modifier = Modifier.padding(end = 9.dp),
                                    )
                                    Text(
                                        text = rememberInlineAnnotated(item, palette),
                                        color = palette.textPrimary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 23.sp,
                                        letterSpacing = 0.1.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    MarkdownBlock.Divider -> {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = palette.divider,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
) {
    val palette = LocalSilkPalette.current
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.codeBackground,
        border = BorderStroke(0.5.dp, palette.glassBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.codeHeader)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    color = palette.textSecondary,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy code",
                        tint = if (copied) palette.success else palette.textSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text(
                    text = code,
                    color = palette.textPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun rememberInlineAnnotated(
    text: String,
    palette: SilkPalette,
): AnnotatedString = remember(text, palette.isDark) {
    val tokens = SilkMarkdownParser.parseInline(text)
    buildAnnotatedString {
        for (token in tokens) {
            when (token) {
                is InlineToken.Plain -> append(token.text)
                is InlineToken.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(token.text)
                }
                is InlineToken.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(token.text)
                }
                is InlineToken.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(token.text)
                }
                is InlineToken.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        background = palette.inlineCodeBg,
                        color = palette.textPrimary,
                    )
                ) {
                    append(" ${token.text} ")
                }
                is InlineToken.Link -> withStyle(
                    SpanStyle(
                        color = palette.accent,
                        textDecoration = TextDecoration.Underline,
                    )
                ) {
                    append(token.label)
                }
            }
        }
    }
}
