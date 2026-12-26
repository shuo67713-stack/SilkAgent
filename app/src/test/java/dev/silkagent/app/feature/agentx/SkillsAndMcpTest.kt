package dev.silkagent.app.feature.agentx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SkillsAndMcpTest {

    @Test
    fun parseSkillWithFrontMatter() {
        val skill = SkillMdParser.parse(
            content = """
                ---
                name: 代码审查
                description: 审查 diff 时使用
                ---
                # 代码审查
                先看正确性，再看安全。
            """.trimIndent(),
            fallbackName = "review",
            dirName = "review",
            relativePath = ".silk/skills/review/SKILL.md",
        )
        assertEquals("代码审查", skill.name)
        assertEquals("审查 diff 时使用", skill.description)
        assertTrue(skill.body.contains("先看正确性"))
    }

    @Test
    fun parseSkillWithoutFrontMatter() {
        val skill = SkillMdParser.parse(
            content = "# 写周报\n汇总本周提交，输出三段。\n",
            fallbackName = "weekly",
            dirName = "weekly",
            relativePath = ".silk/skills/weekly/SKILL.md",
        )
        assertEquals("写周报", skill.name)
        assertEquals("汇总本周提交，输出三段。", skill.description)
    }

    @Test
    fun scanWorkspaceSkills() {
        val root = Files.createTempDirectory("silk-skills").toFile()
        try {
            val dir = File(root, ".silk/skills/review")
            dir.mkdirs()
            File(dir, "SKILL.md").writeText("---\nname: 审查\ndescription: 代码审查\n---\n正文")
            val empty = File(root, ".silk/skills/empty")
            empty.mkdirs()
            val loader = WorkspaceSkillLoader(root)
            val skills = loader.loadAll()
            assertEquals(1, skills.size)
            assertEquals("审查", skills[0].name)

            val relevant = loader.selectRelevant("帮我做代码审查", skills)
            assertEquals(1, relevant.size)
            assertTrue(loader.selectRelevant("今天天气", skills).isEmpty())

            val section = loader.promptSection(skills, relevant)
            assertTrue(section.contains("可用技能"))
            assertTrue(section.contains("正文"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun mcpJsonRpcRoundTrip() {
        val req = McpJsonRpc.buildRequest(7, "tools/list", McpJsonRpc.initializeParams())
        assertTrue(req.contains("\"jsonrpc\":\"2.0\""))
        assertTrue(req.contains("\"id\":7"))
        assertTrue(req.contains("tools/list"))

        val result = McpJsonRpc.parseResult(
            """{"jsonrpc":"2.0","id":7,"result":{"tools":[{"name":"echo","description":"回声","inputSchema":{"type":"object"}}]}}""",
        )
        val tools = McpJsonRpc.parseToolsList(result!!)
        assertEquals(1, tools.size)
        assertEquals("echo", tools[0].name)
    }

    @Test
    fun mcpSseResponseAndError() {
        val sse = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"ok\":true}}\n\n"
        val result = McpJsonRpc.parseResult(sse)
        assertEquals("true", result!!["ok"].toString())

        try {
            McpJsonRpc.parseResult("""{"jsonrpc":"2.0","id":1,"error":{"code":-32601,"message":"方法不存在"}}""")
            fail("应抛 McpException")
        } catch (e: McpException) {
            assertTrue(e.message!!.contains("方法不存在"))
        }
    }

    @Test
    fun mcpCallResultAndToolName() {
        val parsed = McpJsonRpc.parseResult(
            """{"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"你好"}],"isError":false}}""",
        )
        val call = McpJsonRpc.parseCallResult(parsed!!)
        assertEquals("你好", call.contentText)
        assertFalse(call.isError)

        assertEquals("mcp_my_server_echo_tool", mcpToolName("My-Server", "echo.tool"))
        assertTrue(isMcpToolName("mcp_my_server_echo_tool"))
        assertFalse(isMcpToolName("web_fetch"))
    }
}
