package dev.silkagent.app.core.transport

import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.SavedChannelProfile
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

    @Test
    fun parsesAndDeduplicatesModelsCaseInsensitivelyWithoutHardcodedPresets() {
        val raw = """{"data":[{"id":"deepseek-v4-pro"},{"id":"DeepSeek-V4-Flash"},{"id":"deepseek-v4-flash"},{"id":"deepseek-flash-1214"}]}"""
        val parsed = SsePayloadParser.parseModelsList(raw)
        assertEquals(
            listOf("deepseek-flash-1214", "DeepSeek-V4-Flash", "deepseek-v4-pro"),
            parsed,
        )

        // Verify presets have zero prefilled endpoints and zero pre-reserved models
        for (preset in ProviderPresets.all) {
            assertEquals("", preset.defaultBaseUrl)
            assertEquals("", preset.defaultModel)
            assertTrue(preset.suggestedModels.isEmpty())
        }

        // Verify per-provider grouping only exposes real provider models
        val ch1 = SavedChannelProfile(
            id = "ch_1",
            name = "1214",
            config = ProviderConfig(
                baseUrl = "https://ai.apioxa.com/v1",
                apiKey = "sk-test",
                model = "deepseek-v4-pro",
                models = listOf("deepseek-flash-1214", "deepseek-v4-pro", "deepseek-flash"),
            ),
        )
        val settings = AppSettings(
            provider = ch1.config,
            activeChannelId = ch1.id,
            savedChannels = listOf(ch1),
        )
        val groups = ModelCatalogHelper.buildModelGroups(settings)
        assertEquals(1, groups.size)
        assertEquals("1214", groups.first().providerName)
        assertEquals(listOf("deepseek-flash", "deepseek-flash-1214", "deepseek-v4-pro"), groups.first().models)
        assertEquals("1214", ModelCatalogHelper.activeProviderLabel(settings))
    }
}
