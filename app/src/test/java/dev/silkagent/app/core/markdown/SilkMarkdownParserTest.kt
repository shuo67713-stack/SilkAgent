package dev.silkagent.app.core.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SilkMarkdownParserTest {

    @Test
    fun parsesHeadingsParagraphsListsAndCodeBlocks() {
        val sample = """
            # SilkAgent Title
            
            Hello **world** with `inlineCode`.
            
            - First item
            - Second item
            
            ```kotlin
            fun greet() = println("hi")
            ```
        """.trimIndent()

        val blocks = SilkMarkdownParser.parseBlocks(sample)
        assertEquals(4, blocks.size)
        assertEquals(MarkdownBlock.Heading(1, "SilkAgent Title"), blocks[0])
        assertEquals(MarkdownBlock.Paragraph("Hello **world** with `inlineCode`."), blocks[1])
        assertEquals(MarkdownBlock.BulletList(listOf("First item", "Second item")), blocks[2])
        val code = blocks[3] as MarkdownBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("fun greet() = println(\"hi\")", code.code)
        assertTrue(code.closed)
    }

    @Test
    fun handlesUnclosedCodeFenceDuringStreaming() {
        val streaming = "```python\nprint('streaming')\n"
        val blocks = SilkMarkdownParser.parseBlocks(streaming)
        assertEquals(1, blocks.size)
        val code = blocks[0] as MarkdownBlock.CodeBlock
        assertEquals("python", code.language)
        assertFalse(code.closed)
    }

    @Test
    fun parsesInlineTokensAccurately() {
        val tokens = SilkMarkdownParser.parseInline("Use **bold**, *italic*, `code`, ~~old~~, and [Docs](https://example.com).")
        assertTrue(tokens.contains(InlineToken.Bold("bold")))
        assertTrue(tokens.contains(InlineToken.Italic("italic")))
        assertTrue(tokens.contains(InlineToken.Code("code")))
        assertTrue(tokens.contains(InlineToken.Strike("old")))
        assertTrue(tokens.contains(InlineToken.Link("Docs", "https://example.com")))
    }

    @Test
    fun incrementalStreamingMatchesFullParseAtEverySingleCharacterBoundary() {
        val document = listOf(
            "# Streaming Architecture",
            "",
            "First paragraph line 1",
            "---not-a-divider-after-extension",
            "",
            "> Quoted line 1",
            "> Quoted line 2",
            "",
            "- Bullet A",
            "- Bullet B",
            "",
            "1. Step one",
            "2. Step two",
            "",
            "---",
            "",
            "```kotlin",
            "fun compute(n: Int): Int {",
            "    var sum = 0",
            "    for (i in 1..n) sum += i",
            "    return sum",
            "}",
            "```",
            "",
            "Final summary with **bold** and `code`.",
        ).joinToString("\r\n")

        var doc = StreamingMarkdownDocument.EMPTY
        for (len in 1..document.length) {
            val prefix = document.substring(0, len)
            doc = SilkMarkdownParser.parseIncremental(doc, prefix)
            val expected = SilkMarkdownParser.parseBlocks(prefix)
            assertEquals("Mismatch at streaming length=$len", expected, doc.blocks)
        }
        assertTrue(doc.stableBlocks.size >= 5)
    }

    @Test
    fun incrementalStreamingPreservesStableBlockInstancesWhileCodeBlockGrows() {
        val prefix = "# Header\n\nIntro paragraph.\n\n```kotlin\nval a = 1"
        val doc1 = SilkMarkdownParser.parseIncremental(StreamingMarkdownDocument.EMPTY, prefix)
        assertEquals(2, doc1.stableBlocks.size)
        assertEquals(1, doc1.tailBlocks.size)

        val extended = prefix + "\nval b = 2\nval c = a + b"
        val doc2 = SilkMarkdownParser.parseIncremental(doc1, extended)

        // Stable prefix list reference is untouched while tail code block streams tokens
        assertSame(doc1.stableBlocks, doc2.stableBlocks)
        assertEquals(doc1.stablePrefixLength, doc2.stablePrefixLength)
        val tailCode = doc2.tailBlocks.single() as MarkdownBlock.CodeBlock
        assertFalse(tailCode.closed)
        assertTrue(tailCode.code.contains("val c = a + b"))
    }

    @Test
    fun incrementalParserResetsCleanlyWhenTextChangesNonMonotonically() {
        val doc1 = SilkMarkdownParser.parseIncremental(
            StreamingMarkdownDocument.EMPTY,
            "# First\n\nBody one\n\nBody two",
        )
        assertTrue(doc1.stableBlocks.isNotEmpty())

        val doc2 = SilkMarkdownParser.parseIncremental(doc1, "Completely different message")
        assertEquals(listOf(MarkdownBlock.Paragraph("Completely different message")), doc2.blocks)
        assertEquals(0, doc2.stablePrefixLength)
    }
}
