package dev.silkagent.app.core.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogHelperTest {

    @Test
    fun sameModelIdRemainsScopedToEachSavedProvider() {
        val first = SavedChannelProfile(
            id = "channel-alpha",
            name = "Alpha",
            config = ProviderConfig(
                baseUrl = "https://alpha.example/v1",
                apiKey = "test-key-alpha",
                model = "shared-model",
                models = listOf("alpha-only", "shared-model"),
            ),
        )
        val second = SavedChannelProfile(
            id = "channel-beta",
            name = "Beta",
            config = ProviderConfig(
                baseUrl = "https://beta.example/v1",
                apiKey = "test-key-beta",
                model = "beta-selected",
                models = listOf("beta-only", "shared-model", "beta-selected"),
            ),
        )
        val settings = AppSettings(
            activeChannelId = second.id,
            // Simulates a stale runtime snapshot arriving while the channel selection changes.
            provider = first.config,
            savedChannels = listOf(first, second),
        )

        val groups = ModelCatalogHelper.buildModelGroups(settings).associateBy { it.channelId }

        assertEquals(listOf("alpha-only", "shared-model"), groups.getValue(first.id).models)
        assertEquals(listOf("beta-only", "beta-selected", "shared-model"), groups.getValue(second.id).models)
        assertEquals("beta-selected", groups.getValue(second.id).config.model)
        assertTrue(groups.getValue(second.id).isActiveProvider)
        assertFalse(groups.getValue(first.id).isActiveProvider)
        assertEquals("Beta", ModelCatalogHelper.activeProviderLabel(settings))
    }

    @Test
    fun fallbackSelectionMatchesCredentialsAndPathNotJustHost() {
        val alpha = SavedChannelProfile(
            id = "channel-alpha",
            name = "Alpha",
            config = ProviderConfig(
                baseUrl = "https://same.example/v1",
                apiKey = "test-key-alpha",
                model = "alpha-model",
                models = listOf("alpha-model"),
            ),
        )
        val beta = SavedChannelProfile(
            id = "channel-beta",
            name = "Beta",
            config = ProviderConfig(
                baseUrl = "https://SAME.example/v1/",
                apiKey = "test-key-beta",
                model = "beta-model",
                models = listOf("beta-model"),
            ),
        )
        val settings = AppSettings(provider = beta.config, savedChannels = listOf(alpha, beta))

        val groups = ModelCatalogHelper.buildModelGroups(settings)

        assertEquals("Beta", ModelCatalogHelper.activeProviderLabel(settings))
        assertEquals(listOf("Beta"), groups.filter { it.isActiveProvider }.map { it.providerName })
        assertEquals(listOf("alpha-model"), groups.first { it.channelId == alpha.id }.models)
        assertEquals(listOf("beta-model"), groups.first { it.channelId == beta.id }.models)
    }

    @Test
    fun legacyDuplicateIdentityActivatesOnlyFirstMatchAndKeepsOtherCatalogsUntouched() {
        val runtime = ProviderConfig(
            baseUrl = "https://RELAY.example/Case/?tenant=A",
            apiKey = "test-only",
            model = "shared",
            models = listOf("runtime-only"),
        )
        val first = SavedChannelProfile("first", "First", runtime.copy(
            baseUrl = "https://relay.example/Case?tenant=A", models = listOf("first-only"),
        ))
        val second = SavedChannelProfile("second", "Second", runtime.copy(models = listOf("second-only")))
        val differentPath = SavedChannelProfile("other", "Other", runtime.copy(
            baseUrl = "https://relay.example/case?tenant=A", models = listOf("other-only"),
        ))
        val settings = AppSettings(provider = runtime, savedChannels = listOf(differentPath, first, second))
        val groups = ModelCatalogHelper.buildModelGroups(settings)
        assertEquals(first.id, ModelCatalogHelper.resolveActiveSavedChannelId(settings))
        assertEquals(first.name, ModelCatalogHelper.activeProviderLabel(settings))
        assertEquals(first.id, groups.single { it.isActiveProvider }.channelId)
        assertEquals(listOf("first-only", "runtime-only", "shared"), groups.first().models)
        assertEquals(second.config, ModelCatalogHelper.effectiveChannelConfig(settings, second))
        assertEquals(differentPath.config, groups.single { it.channelId == differentPath.id }.config)

        val selected = settings.copy(activeChannelId = second.id)
        assertEquals(second.id, ModelCatalogHelper.buildModelGroups(selected).single { it.isActiveProvider }.channelId)
        assertEquals(first.config, ModelCatalogHelper.effectiveChannelConfig(selected, first))
    }

    @Test
    fun modelCatalogTrimsDeduplicatesAndSortsDeterministically() {
        assertEquals(
            listOf("Alpha", "beta", "zeta"),
            ModelCatalogHelper.cleanModelList(listOf(" zeta ", "beta", "Alpha", "ALPHA", "", "  ")),
        )
    }

    @Test
    fun legacyProviderConfigWithoutCatalogFieldsStillLoadsSelectedModel() {
        val legacyJson = """
            {
              "presetId":"relay",
              "protocol":"OPENAI_COMPATIBLE",
              "baseUrl":"https://legacy.example/v1",
              "model":"legacy-model"
            }
        """.trimIndent()

        val legacy = Json { ignoreUnknownKeys = true }.decodeFromString<ProviderConfig>(legacyJson)

        assertEquals("https://legacy.example/v1", legacy.baseUrl)
        assertEquals("legacy-model", legacy.model)
        assertTrue(legacy.models.isEmpty())
        assertEquals(listOf("legacy-model"), ModelCatalogHelper.modelsForConfig(legacy))

        val legacyChannelJson = """
            {
              "id":"legacy-channel",
              "name":"Legacy",
              "config":{
                "presetId":"relay",
                "protocol":"OPENAI_COMPATIBLE",
                "baseUrl":"https://legacy.example/v1",
                "model":"legacy-model"
              }
            }
        """.trimIndent()
        val channel = Json { ignoreUnknownKeys = true }.decodeFromString<SavedChannelProfile>(legacyChannelJson)
        assertEquals("legacy-channel", channel.id)
        assertEquals("legacy-model", channel.config.model)
        assertEquals(listOf("legacy-model"), ModelCatalogHelper.modelsForConfig(channel.config))
    }
}
