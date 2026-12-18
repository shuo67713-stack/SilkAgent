package dev.silkagent.app.core.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
