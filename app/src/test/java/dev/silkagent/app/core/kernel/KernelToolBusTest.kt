package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.model.AgentPermissionMode
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.PluginIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
    fun disabledOrUnapprovedToolIsRejectedBeforeNetworkCall() = runBlocking {
        val requests = AtomicInteger()
        val client = OkHttpClient.Builder()
            .addInterceptor {
                requests.incrementAndGet()
                throw IOException("unexpected request")
            }
            .build()
        val bus = KernelToolBus(client)
        val noPlugins = AppSettings(enabledPlugins = emptySet(), permissionMode = AgentPermissionMode.FULL)
        val disabled = bus.executeTool(
            name = "web_fetch",
            argumentsJson = "{\"url\":\"https://example.invalid\"}",
            settings = noPlugins,
            onAddTask = {},
            onAddMemory = { _, _ -> },
            approvalGranted = true,
        )
        assertTrue(disabled.contains("未启用或未注册"))

        val standard = AppSettings(
            enabledPlugins = setOf(PluginIds.WEB_FETCH),
            permissionMode = AgentPermissionMode.STANDARD,
        )
        val unapproved = bus.executeTool(
            name = "web_fetch",
            argumentsJson = "{\"url\":\"https://example.invalid\"}",
            settings = standard,
            onAddTask = {},
            onAddMemory = { _, _ -> },
        )
        assertTrue(unapproved.contains("需要用户批准"))
        assertEquals(0, requests.get())
    }

    @Test
    fun malformedOrRevokedToolsNeverInvokeCallbacks() = runBlocking {
        val bus = KernelToolBus(OkHttpClient())
        val settings = AppSettings(enabledPlugins = setOf(PluginIds.KANBAN), permissionMode = AgentPermissionMode.STANDARD)
        var writes = 0
        suspend fun submit(args: String, current: AppSettings) = bus.executeTool(
            "task_add", args, current, onAddTask = { writes++ }, onAddMemory = { _, _ -> writes++ }, approvalGranted = true,
        )
        submit("{", settings)
        submit("""{"title":[]} """, settings)
        submit("""{"title":"fixture"}""", settings.copy(enabledPlugins = emptySet()))
        assertEquals(0, writes)
        submit("""{"title":"fixture"}""", settings)
        assertEquals(1, writes)
    }

    @Test
    fun cancellingCustomHttpToolClosesItsSocket() = runBlocking {
        val server = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 3_000
        val requestReceived = CountDownLatch(1)
        val clientDisconnected = CountDownLatch(1)
        val serverThread = Thread {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val input = socket.getInputStream()
                    val reader = input.bufferedReader()
                    if (reader.readLine() != null) {
                        while (reader.readLine()?.isNotEmpty() == true) Unit
                        requestReceived.countDown()
                        try {
                            while (input.read() != -1) Unit
                        } catch (_: java.net.SocketException) {
                            // Reset as well as EOF is a valid client close.
                        }
                        clientDisconnected.countDown()
                    }
                }
            } catch (_: IOException) {
                // Never count an accept or read timeout as a successful disconnect.
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            val plugin = CustomPluginSpec(
                id = "test-http-plugin",
                name = "Local test endpoint",
                description = "Mock endpoint for cancellation coverage",
                endpointUrl = "http://127.0.0.1:${server.localPort}/wait",
            )
            val settings = AppSettings(
                enabledPlugins = setOf(plugin.id),
                customPlugins = listOf(plugin),
                permissionMode = AgentPermissionMode.STANDARD,
            )
            val bus = KernelToolBus(OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build())
            val call = launch(Dispatchers.Default) {
                bus.executeTool(
                    name = KernelToolBus.pluginToolName(plugin.id),
                    argumentsJson = "{\"input\":\"hold\"}",
                    settings = settings,
                    onAddTask = {},
                    onAddMemory = { _, _ -> },
                    approvalGranted = true,
                )
            }
            assertTrue(withContext(Dispatchers.IO) { requestReceived.await(3, TimeUnit.SECONDS) })
            call.cancelAndJoin()
            assertTrue(withContext(Dispatchers.IO) { clientDisconnected.await(3, TimeUnit.SECONDS) })
        } finally {
            server.close()
            serverThread.join(500)
        }
    }
}
