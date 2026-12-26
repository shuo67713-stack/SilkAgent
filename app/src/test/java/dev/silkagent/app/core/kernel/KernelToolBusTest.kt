package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.model.AgentPermissionMode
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

    @Test
    fun pluginToolNamingAndCliApprovalGuardWorkCorrectly() {
        val httpToolName = KernelToolBus.pluginToolName("community/weather-api", isCli = false)
        val cliToolName = KernelToolBus.pluginToolName("community/net-diag", isCli = true)
        assertTrue(httpToolName.startsWith("plugin_http_"))
        assertTrue(cliToolName.startsWith("plugin_cli_"))
        // 请求批准：写类（CLI）弹卡，读类（HTTP）不弹
        assertFalse(KernelToolBus.requiresUserApproval(httpToolName, AgentPermissionMode.REQUIRE_APPROVAL))
        assertTrue(KernelToolBus.requiresUserApproval(cliToolName, AgentPermissionMode.REQUIRE_APPROVAL))
        assertTrue(KernelToolBus.requiresUserApproval("shell_exec", AgentPermissionMode.REQUIRE_APPROVAL))
        // 完全访问：不拦截
        assertFalse(KernelToolBus.requiresUserApproval(cliToolName, AgentPermissionMode.FULL_ACCESS))
        assertFalse(KernelToolBus.isDeniedInMode(cliToolName, AgentPermissionMode.FULL_ACCESS))
        // 只读：写类直接拒绝，读类放行
        assertTrue(KernelToolBus.isDeniedInMode(cliToolName, AgentPermissionMode.READ_ONLY))
        assertTrue(KernelToolBus.isDeniedInMode("memory_save", AgentPermissionMode.READ_ONLY))
        assertFalse(KernelToolBus.isDeniedInMode(httpToolName, AgentPermissionMode.READ_ONLY))
        assertFalse(KernelToolBus.requiresUserApproval(cliToolName, AgentPermissionMode.READ_ONLY))
    }

    @Test
    fun workspaceWriteIsGatedButListAndReadAreNot() {
        // workspace_write 是写类：只读拒绝、请求批准弹卡、完全访问放行
        assertTrue(KernelToolBus.isDeniedInMode("workspace_write", AgentPermissionMode.READ_ONLY))
        assertTrue(KernelToolBus.requiresUserApproval("workspace_write", AgentPermissionMode.REQUIRE_APPROVAL))
        assertFalse(KernelToolBus.isDeniedInMode("workspace_write", AgentPermissionMode.FULL_ACCESS))
        assertFalse(KernelToolBus.requiresUserApproval("workspace_write", AgentPermissionMode.FULL_ACCESS))
        // list/read 是读类：三档都放行
        for (mode in AgentPermissionMode.entries) {
            assertFalse(KernelToolBus.isDeniedInMode("workspace_list", mode))
            assertFalse(KernelToolBus.isDeniedInMode("workspace_read", mode))
            assertFalse(KernelToolBus.requiresUserApproval("workspace_list", mode))
            assertFalse(KernelToolBus.requiresUserApproval("workspace_read", mode))
        }
    }
}
