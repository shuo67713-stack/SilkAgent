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

/**
 * Lightweight, allocation-conscious Markdown parser optimized for 120Hz streaming chat.
 * Handles unclosed fenced code blocks gracefully while tokens are still arriving.
 */
object SilkMarkdownParser {

    private val orderedRegex = Regex("^\\s*(\\d+)\\.\\s+(.*)$")
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val dividerRegex = Regex("^\\s*(?:---+|\\*\\*\\*+|___+)\\s*$")

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block (supports unclosed fences during streaming)
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                var closed = false
                while (i < lines.size) {
                    if (lines[i].trim().startsWith("```")) {
                        closed = true
                        i++
                        break
                    }
                    codeLines += lines[i]
                    i++
                }
                blocks += MarkdownBlock.CodeBlock(
                    language = lang,
                    code = codeLines.joinToString("\n"),
                    closed = closed,
                )
                continue
            }

            // Horizontal divider
            if (dividerRegex.matches(trimmed)) {
                blocks += MarkdownBlock.Divider
                i++
                continue
            }

            // Heading
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                blocks += MarkdownBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2].trim(),
                )
                i++
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines += lines[i].trim().removePrefix(">").trimStart()
                    i++
                }
                blocks += MarkdownBlock.Quote(quoteLines.joinToString("\n"))
                continue
            }

            // Unordered list
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    if (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("+ ")) {
                        items += t.substring(2).trim()
                        i++
                    } else {
                        break
                    }
                }
                blocks += MarkdownBlock.BulletList(items)
                continue
            }

            // Ordered list
            val firstOrdered = orderedRegex.matchEntire(line)
            if (firstOrdered != null) {
                val items = mutableListOf<Pair<Int, String>>()
                while (i < lines.size) {
                    val m = orderedRegex.matchEntire(lines[i]) ?: break
                    val num = m.groupValues[1].toIntOrNull() ?: (items.size + 1)
                    items += num to m.groupValues[2].trim()
                    i++
                }
                blocks += MarkdownBlock.OrderedList(items)
                continue
            }

            // Paragraph
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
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
                blocks += MarkdownBlock.Paragraph(paraLines.joinToString("\n"))
            } else {
                // Fallback safety to guarantee forward progress
                blocks += MarkdownBlock.Paragraph(line)
                i++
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
