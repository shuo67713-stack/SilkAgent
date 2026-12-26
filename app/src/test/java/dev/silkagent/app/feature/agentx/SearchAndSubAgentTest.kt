package dev.silkagent.app.feature.agentx

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndSubAgentTest {

    @Test
    fun parseGenericSearchJson() {
        val body = """
            {"results":[
              {"title":"Kotlin 协程","url":"https://kotlinlang.org","snippet":"官方文档"},
              {"title":"无链接","snippet":"应被过滤"}
            ]}
        """.trimIndent()
        val results = WebSearchParsers.parseGenericJson(body, 6)
        assertEquals(1, results.size)
        assertEquals("Kotlin 协程", results[0].title)
    }

    @Test
    fun parseDuckInstant() {
        val body = """
            {"Heading":"协程","AbstractText":"协程是轻量级线程","AbstractURL":"https://example.com",
             "RelatedTopics":[{"Text":"结构化并发 - 说明","FirstURL":"https://example.com/2"}]}
        """.trimIndent()
        val results = WebSearchParsers.parseDuckInstant(body, 6)
        assertEquals(2, results.size)
        assertEquals("协程", results[0].title)
    }

    @Test
    fun parseDuckHtml() {
        val html = """
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa&amp;rut=x">示例 &amp; 标题</a>
            <a class="result__snippet" href="#">这是 <b>摘要</b></a>
        """.trimIndent()
        val results = WebSearchParsers.parseDuckHtml(html, 6)
        assertEquals(1, results.size)
        assertEquals("示例 & 标题", results[0].title)
        assertEquals("https://example.com/a", results[0].url)
        assertEquals("这是 摘要", results[0].snippet)
    }

    @Test
    fun subAgentParallelAndSummarize() {
        runBlocking {
        val runner = SubAgentRunner(
            llm = object : SubAgentLlm {
                override suspend fun complete(systemPrompt: String, task: String): Result<String> =
                    if (task.contains("失败")) {
                        Result.failure(RuntimeException("模型不可用"))
                    } else {
                        Result.success("结论：$task")
                    }
            },
            maxParallel = 2,
        )
        val results = runner.runAll(
            listOf(
                SubAgentTask(title = "调研", prompt = "查 A"),
                SubAgentTask(title = "坏任务", prompt = "会失败"),
            ),
        )
        assertEquals(2, results.size)
        assertTrue(results[0].ok)
        assertTrue(!results[1].ok)
        val summary = runner.summarize(results)
        assertTrue(summary.contains("1/2 成功"))
        assertTrue(summary.contains("模型不可用"))
        }
    }
}
