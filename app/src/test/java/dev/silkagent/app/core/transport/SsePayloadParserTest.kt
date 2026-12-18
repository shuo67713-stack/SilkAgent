package dev.silkagent.app.core.transport

import dev.silkagent.app.core.model.StreamChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SsePayloadParserTest {

    @Test
    fun parsesDeepSeekReasoningAndContentDeltas() {
        val line = """{"choices":[{"delta":{"reasoning_content":"step 1","content":"answer"}}]}"""
        val chunks = SsePayloadParser.parseOpenAiLine(line)
        assertEquals(2, chunks.size)
        assertEquals(StreamChunk.ReasoningDelta("step 1"), chunks[0])
        assertEquals(StreamChunk.TextDelta("answer"), chunks[1])
    }

    @Test
    fun parsesOpenAiDoneSentinel() {
        val chunks = SsePayloadParser.parseOpenAiLine("[DONE]")
        assertEquals(listOf(StreamChunk.Done), chunks)
    }

    @Test
    fun parsesAnthropicThinkingAndTextDeltas() {
        val thinkingLine = """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"hmm"}}"""
        val textLine = """{"type":"content_block_delta","delta":{"type":"text_delta","text":"hello"}}"""
        val stopLine = """{"type":"message_stop"}"""

        assertEquals(listOf(StreamChunk.ReasoningDelta("hmm")), SsePayloadParser.parseAnthropicLine(thinkingLine))
        assertEquals(listOf(StreamChunk.TextDelta("hello")), SsePayloadParser.parseAnthropicLine(textLine))
        assertTrue(SsePayloadParser.parseAnthropicLine(stopLine).single() is StreamChunk.Done)
    }
}
