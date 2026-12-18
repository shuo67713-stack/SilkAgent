package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.privilege.PrivilegeBridge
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
    fun dynamicallyMountsCommunityHttpAndCliToolsAndEnforcesCliApproval() {
        val bus = KernelToolBus(PrivilegeBridge())
        val httpPlugin = CustomPluginSpec(
            id = "community/weather-api",
            name = "天气查询",
            description = "实时天气接口",
            endpointUrl = "https://example.com/weather?city={{input}}",
        )
        val cliPlugin = CustomPluginSpec(
            id = "community/net-diag",
            name = "网络诊断",
            description = "本机网络巡检",
            shellCommandTemplate = "ping -c 1 {{input}}",
        )
        val settings = AppSettings(
            enabledPlugins = setOf(httpPlugin.id, cliPlugin.id),
            customPlugins = listOf(httpPlugin, cliPlugin),
        )
        val tools = bus.activeTools(settings)
        val httpToolName = bus.pluginToolName(httpPlugin.id, isCli = false)
        val cliToolName = bus.pluginToolName(cliPlugin.id, isCli = true)
        assertTrue(tools.any { it.name == httpToolName && !it.isPrivileged })
        assertTrue(tools.any { it.name == cliToolName && it.isPrivileged })
        assertFalse(bus.requiresUserApproval(httpToolName, AgentPermissionMode.CREATOR))
        assertTrue(bus.requiresUserApproval(cliToolName, AgentPermissionMode.CREATOR))
        assertFalse(bus.requiresUserApproval(cliToolName, AgentPermissionMode.FULL))
    }
}
