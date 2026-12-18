package dev.silkagent.app.core.markdown

import androidx.compose.runtime.Immutable

@Immutable
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String, val closed: Boolean) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class OrderedList(val items: List<Pair<Int, String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

@Immutable
sealed interface InlineToken {
    data class Plain(val text: String) : InlineToken
    data class Bold(val text: String) : InlineToken
    data class Italic(val text: String) : InlineToken
    data class Strike(val text: String) : InlineToken
    data class Code(val text: String) : InlineToken
    data class Link(val label: String, val url: String) : InlineToken
}

@Immutable
data class StreamingMarkdownDocument(
    val rawText: String,
    val stablePrefixLength: Int,
    val stableBlocks: List<MarkdownBlock>,
    val tailBlocks: List<MarkdownBlock>,
) {
    val blocks: List<MarkdownBlock>
        get() = when {
            stableBlocks.isEmpty() -> tailBlocks
            tailBlocks.isEmpty() -> stableBlocks
            else -> stableBlocks + tailBlocks
        }

    companion object {
        val EMPTY = StreamingMarkdownDocument(
            rawText = "",
            stablePrefixLength = 0,
            stableBlocks = emptyList(),
            tailBlocks = emptyList(),
        )
    }
}

/**
 * Lightweight, allocation-conscious Markdown parser optimized for 120Hz streaming chat.
 * Handles unclosed fenced code blocks gracefully while tokens are still arriving, and
 * supports prefix-stable incremental parsing so completed blocks are never re-parsed.
 */
object SilkMarkdownParser {

    private val orderedRegex = Regex("^\\s*(\\d+)\\.\\s+(.*)$")
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val dividerRegex = Regex("^\\s*(?:---+|\\*\\*\\*+|___+)\\s*$")

    private data class LineSlice(
        val text: String,
        val startOffset: Int,
        val hasTrailingNewline: Boolean,
    )

    private data class BlockSlice(
        val block: MarkdownBlock,
        val firstLineIndex: Int,
        val endLineIndex: Int, // exclusive
        val startOffset: Int,
    )

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        val lines = splitLinesWithOffsets(markdown)
        return parseBlockSlices(lines).map { it.block }
    }

    /**
     * Incrementally parses [markdown] by reusing [previous.stableBlocks] whenever [markdown]
     * extends [previous.rawText]. Completed blocks separated by a finalized boundary are
     * frozen into [StreamingMarkdownDocument.stableBlocks] so only the trailing block is
     * re-parsed during streaming.
     */
    fun parseIncremental(
        previous: StreamingMarkdownDocument,
        markdown: String,
    ): StreamingMarkdownDocument {
        if (markdown.isEmpty()) return StreamingMarkdownDocument.EMPTY
        if (markdown == previous.rawText) return previous

        val canReusePrefix = previous.stablePrefixLength > 0 &&
            previous.stablePrefixLength <= markdown.length &&
            markdown.startsWith(previous.rawText)

        val basePrefixLength = if (canReusePrefix) previous.stablePrefixLength else 0
        val baseStableBlocks = if (canReusePrefix) previous.stableBlocks else emptyList()
        val tailSource = if (basePrefixLength == 0) markdown else markdown.substring(basePrefixLength)

        val lines = splitLinesWithOffsets(tailSource)
        val slices = parseBlockSlices(lines)
        if (slices.isEmpty()) {
            return StreamingMarkdownDocument(
                rawText = markdown,
                stablePrefixLength = basePrefixLength,
                stableBlocks = baseStableBlocks,
                tailBlocks = emptyList(),
            )
        }

        // Find the furthest block boundary that is guaranteed immutable under future appends.
        var stableCutIndex = 0
        for (idx in 1 until slices.size) {
            val prev = slices[idx - 1]
            val next = slices[idx]
            val separatedByBlankLine = next.firstLineIndex > prev.endLineIndex
            val nextLineFinalized = lines[next.firstLineIndex].hasTrailingNewline
            if (separatedByBlankLine || nextLineFinalized) {
                stableCutIndex = idx
            }
        }

        if (stableCutIndex == 0) {
            return StreamingMarkdownDocument(
                rawText = markdown,
                stablePrefixLength = basePrefixLength,
                stableBlocks = baseStableBlocks,
                tailBlocks = slices.map { it.block },
            )
        }

        val newlyStable = ArrayList<MarkdownBlock>(baseStableBlocks.size + stableCutIndex)
        newlyStable.addAll(baseStableBlocks)
        for (i in 0 until stableCutIndex) {
            newlyStable.add(slices[i].block)
        }
        val remainingTail = ArrayList<MarkdownBlock>(slices.size - stableCutIndex)
        for (i in stableCutIndex until slices.size) {
            remainingTail.add(slices[i].block)
        }

        return StreamingMarkdownDocument(
            rawText = markdown,
            stablePrefixLength = basePrefixLength + slices[stableCutIndex].startOffset,
            stableBlocks = newlyStable,
            tailBlocks = remainingTail,
        )
    }

    private fun splitLinesWithOffsets(source: String): List<LineSlice> {
        val result = ArrayList<LineSlice>()
        val n = source.length
        var lineStart = 0
        var i = 0
        while (i < n) {
            if (source[i] == '\n') {
                val contentEnd = if (i > lineStart && source[i - 1] == '\r') i - 1 else i
                result.add(
                    LineSlice(
                        text = source.substring(lineStart, contentEnd),
                        startOffset = lineStart,
                        hasTrailingNewline = true,
                    )
                )
                lineStart = i + 1
            }
            i++
        }
        val contentEnd = if (n > lineStart && source[n - 1] == '\r') n - 1 else n
        result.add(
            LineSlice(
                text = source.substring(lineStart, contentEnd),
                startOffset = lineStart,
                hasTrailingNewline = false,
            )
        )
        return result
    }

    private fun parseBlockSlices(lines: List<LineSlice>): List<BlockSlice> {
        val blocks = mutableListOf<BlockSlice>()
        var i = 0

        while (i < lines.size) {
            val lineSlice = lines[i]
            val line = lineSlice.text
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            val blockStartLine = i
            val blockStartOffset = lineSlice.startOffset

            // Fenced code block (supports unclosed fences during streaming)
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                var closed = false
                while (i < lines.size) {
                    if (lines[i].text.trim().startsWith("```")) {
                        closed = true
                        i++
                        break
                    }
                    codeLines += lines[i].text
                    i++
                }
                blocks += BlockSlice(
                    block = MarkdownBlock.CodeBlock(
                        language = lang,
                        code = codeLines.joinToString("\n"),
                        closed = closed,
                    ),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
                continue
            }

            // Horizontal divider
            if (dividerRegex.matches(trimmed)) {
                i++
                blocks += BlockSlice(
                    block = MarkdownBlock.Divider,
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
                continue
            }

            // Heading
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                i++
                blocks += BlockSlice(
                    block = MarkdownBlock.Heading(
                        level = headingMatch.groupValues[1].length,
                        text = headingMatch.groupValues[2].trim(),
                    ),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].text.trim().startsWith(">")) {
                    quoteLines += lines[i].text.trim().removePrefix(">").trimStart()
                    i++
                }
                blocks += BlockSlice(
                    block = MarkdownBlock.Quote(quoteLines.joinToString("\n")),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
                continue
            }

            // Unordered list
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t = lines[i].text.trim()
                    if (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("+ ")) {
                        items += t.substring(2).trim()
                        i++
                    } else {
                        break
                    }
                }
                blocks += BlockSlice(
                    block = MarkdownBlock.BulletList(items),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
                continue
            }

            // Ordered list
            val firstOrdered = orderedRegex.matchEntire(line)
            if (firstOrdered != null) {
                val items = mutableListOf<Pair<Int, String>>()
                while (i < lines.size) {
                    val m = orderedRegex.matchEntire(lines[i].text) ?: break
                    val num = m.groupValues[1].toIntOrNull() ?: (items.size + 1)
                    items += num to m.groupValues[2].trim()
                    i++
                }
                blocks += BlockSlice(
                    block = MarkdownBlock.OrderedList(items),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
                continue
            }

            // Paragraph
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i].text
                val curTrim = cur.trim()
                if (curTrim.isEmpty() ||
                    curTrim.startsWith("```") ||
                    curTrim.startsWith(">") ||
                    curTrim.startsWith("- ") ||
                    curTrim.startsWith("* ") ||
                    curTrim.startsWith("+ ") ||
                    headingRegex.matches(curTrim) ||
                    dividerRegex.matches(curTrim) ||
                    orderedRegex.matches(cur)
                ) {
                    break
                }
                paraLines += cur
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks += BlockSlice(
                    block = MarkdownBlock.Paragraph(paraLines.joinToString("\n")),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
            } else {
                // Fallback safety to guarantee forward progress
                i++
                blocks += BlockSlice(
                    block = MarkdownBlock.Paragraph(line),
                    firstLineIndex = blockStartLine,
                    endLineIndex = i,
                    startOffset = blockStartOffset,
                )
            }
        }
        return blocks
    }

    fun parseInline(text: String): List<InlineToken> {
        if (text.isEmpty()) return emptyList()
        val tokens = mutableListOf<InlineToken>()
        val plain = StringBuilder()
        var i = 0
        val n = text.length

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                tokens += InlineToken.Plain(plain.toString())
                plain.clear()
            }
        }

        while (i < n) {
            val ch = text[i]

            // Inline code: `...`
            if (ch == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    tokens += InlineToken.Code(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            // Bold: **...**
            if (ch == '*' && i + 1 < n && text[i + 1] == '*') {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flushPlain()
                    tokens += InlineToken.Bold(text.substring(i + 2, end))
                    i = end + 2
                    continue
                }
            }

            // Strikethrough: ~~...~~
            if (ch == '~' && i + 1 < n && text[i + 1] == '~') {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flushPlain()
                    tokens += InlineToken.Strike(text.substring(i + 2, end))
                    i = end + 2
                    continue
                }
            }

            // Italic: *...*
            if (ch == '*' && (i + 1 < n && text[i + 1] != '*')) {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    tokens += InlineToken.Italic(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            // Link: [label](url)
            if (ch == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        flushPlain()
                        tokens += InlineToken.Link(
                            label = text.substring(i + 1, closeBracket),
                            url = text.substring(closeBracket + 2, closeParen),
                        )
                        i = closeParen + 1
                        continue
                    }
                }
            }

            plain.append(ch)
            i++
        }

        flushPlain()
        return tokens
    }
}
