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
    fun parsesCodexResponsesApiDeltas() {
        val reasoning = """{"type":"response.reasoning_summary_text.delta","delta":"analyzing"}"""
        val text = """{"type":"response.output_text.delta","delta":"fn main() {}"}"""
        val done = """{"type":"response.completed"}"""

        assertEquals(listOf(StreamChunk.ReasoningDelta("analyzing")), SsePayloadParser.parseResponsesLine(reasoning))
        assertEquals(listOf(StreamChunk.TextDelta("fn main() {}")), SsePayloadParser.parseResponsesLine(text))
        assertTrue(SsePayloadParser.parseResponsesLine(done).single() is StreamChunk.Done)
    }

    @Test
    fun parsesAntigravityNativeAndBridgeFrames() {
        val nativeFrame = """{"thought":"checking","text":"ready","done":"true"}"""
        val chunks = SsePayloadParser.parseAntigravityLine(nativeFrame)
        assertEquals(3, chunks.size)
        assertEquals(StreamChunk.ReasoningDelta("checking"), chunks[0])
        assertEquals(StreamChunk.TextDelta("ready"), chunks[1])
        assertEquals(StreamChunk.Done, chunks[2])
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

    @Test
    fun resolvesCustomRelayEndpointsAndHeaders() {
        assertEquals(
            "https://relay.example.com/v1/chat/completions",
            EndpointResolver.resolveChatEndpoint("https://relay.example.com/v1/", "", "/chat/completions"),
        )
        assertEquals(
            "https://relay.example.com/v1/responses",
            EndpointResolver.resolveChatEndpoint("https://relay.example.com/v1", "/responses", "/chat/completions"),
        )
        assertEquals(
            "https://relay.example.com/v1/models",
            EndpointResolver.resolveModelsEndpoint("https://relay.example.com/v1/chat/completions"),
        )
        val headers = EndpointResolver.parseCustomHeaders("X-Title: SilkAgent\n# comment\nX-Org: team-1")
        assertEquals(listOf("X-Title" to "SilkAgent", "X-Org" to "team-1"), headers)
    }
}
