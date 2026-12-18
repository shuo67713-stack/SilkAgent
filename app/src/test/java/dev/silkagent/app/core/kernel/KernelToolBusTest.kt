package dev.silkagent.app.core.kernel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KernelToolBusTest {

    @Test
    fun stripsScriptsAndTagsIntoReadableText() {
        val html = """
            <html><head><style>body{color:red}</style><script>alert(1)</script></head>
            <body><h1>SilkAgent</h1><p>Hello &amp; welcome to <b>120Hz</b> native UI.</p></body></html>
        """.trimIndent()
        val text = KernelToolBus.stripHtmlToReadableText(html)
        assertTrue(text.contains("SilkAgent"))
        assertTrue(text.contains("Hello & welcome"))
        assertTrue(text.contains("120Hz"))
        assertFalse(text.contains("alert(1)"))
        assertFalse(text.contains("<h1>"))
        assertEquals(false, text.contains("color:red"))
    }
}
