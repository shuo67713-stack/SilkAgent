package dev.silkagent.app.ui.settings

import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.SavedChannelProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsProviderHelpersTest {

    @Test
    fun sameBaseUrlAndProtocolSelectsOnlyActiveChannelId() {
        val cfgA = ProviderConfig(
            displayName = "Relay A",
            protocol = ProviderProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://api.relay.example/v1",
            customPath = "/chat/completions",
            customHeaders = "X-Route: alpha",
            apiKey = "sk-a",
            model = "gpt-4o",
            models = listOf("gpt-4o", "model-a"),
        )
        val cfgB = ProviderConfig(
            displayName = "Relay B",
            protocol = ProviderProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://api.relay.example/v1",
            customPath = "/v2/chat/completions",
            customHeaders = "X-Route: beta",
            apiKey = "sk-b",
            model = "gpt-4o",
            models = listOf("gpt-4o", "model-b"),
        )
        val chA = SavedChannelProfile(id = "ch_a", name = "Relay A", config = cfgA)
        val chB = SavedChannelProfile(id = "ch_b", name = "Relay B", config = cfgB)
        val settings = AppSettings(
            activeChannelId = "ch_b",
            provider = cfgB.copy(models = listOf("gpt-4o", "model-b", "runtime-b")),
            savedChannels = listOf(chA, chB),
        )

        val currentRowId = SettingsProviderHelpers.resolveCurrentRowId(settings, hasUnsavedActiveRow = false)
        assertEquals("ch_b", currentRowId)

        // Runtime models on active channel B must NOT leak into channel A
        val effectiveA = SettingsProviderHelpers.effectiveConfigForChannel(settings, chA)
        val effectiveB = SettingsProviderHelpers.effectiveConfigForChannel(settings, chB)
        assertEquals(listOf("gpt-4o", "model-a"), effectiveA.models)
        assertTrue(effectiveB.models.contains("runtime-b"))
    }

    @Test
    fun blankActiveChannelIdMatchesOnlyFullIdentityAndNeverDuplicates() {
        val cfgA = ProviderConfig(
            protocol = ProviderProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://api.relay.example/v1/",
            customPath = "/route-a",
            apiKey = "sk-a",
        )
        val cfgB = ProviderConfig(
            protocol = ProviderProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://api.relay.example/v1",
            customPath = "/route-b",
            apiKey = "sk-b",
        )
        val settings = AppSettings(
            activeChannelId = "",
            provider = cfgB,
            savedChannels = listOf(
                SavedChannelProfile("ch_a", "A", cfgA),
                SavedChannelProfile("ch_b", "B", cfgB),
            ),
        )

        assertEquals("ch_b", SettingsProviderHelpers.resolveActiveSavedChannelId(settings))

        // Unmatched active provider falls back to unsaved row rather than falsely selecting channel A or B
        val unmatchedSettings = settings.copy(
            provider = cfgB.copy(apiKey = "sk-other"),
        )
        assertNull(SettingsProviderHelpers.resolveActiveSavedChannelId(unmatchedSettings))
        assertEquals(
            SettingsProviderHelpers.UNSAVED_ACTIVE_ROW_ID,
            SettingsProviderHelpers.resolveCurrentRowId(unmatchedSettings, hasUnsavedActiveRow = true),
        )
    }

    @Test
    fun statusLabelsDistinguishConfiguredFromOnlineReachability() {
        val unconfigured = SettingsProviderHelpers.buildStatusLabels(isConfigured = false, probe = null)
        assertFalse(unconfigured.isConfigured)
        assertEquals("未配置", unconfigured.configLabel)
        assertEquals("待配置", unconfigured.onlineLabel)
        assertNull(unconfigured.isOnline)

        val configuredUnprobed = SettingsProviderHelpers.buildStatusLabels(isConfigured = true, probe = null)
        assertTrue(configuredUnprobed.isConfigured)
        assertEquals("已配置", configuredUnprobed.configLabel)
        assertEquals("未测速", configuredUnprobed.onlineLabel)
        assertNull(configuredUnprobed.isOnline)

        val online = SettingsProviderHelpers.buildStatusLabels(
            isConfigured = true,
            probe = ProviderProbeRecord(reachable = true, latencyMs = 48L, message = "OK"),
        )
        assertEquals("已配置", online.configLabel)
        assertEquals("在线 48ms", online.onlineLabel)
        assertEquals(true, online.isOnline)

        val offline = SettingsProviderHelpers.buildStatusLabels(
            isConfigured = true,
            probe = ProviderProbeRecord(reachable = false, latencyMs = 0L, message = "HTTP 401"),
        )
        assertEquals("已配置", offline.configLabel)
        assertEquals("不可达", offline.onlineLabel)
        assertEquals(false, offline.isOnline)
    }

    @Test
    fun editedEndpointAndUnsavedDraftDoNotInheritOnlineStatus() {
        val saved = ProviderConfig(baseUrl = "https://relay.example/v1", model = "first", apiKey = "test")
        val online = ProviderProbeRecord(reachable = true, latencyMs = 12L)
        val snapshot = ProviderProbeSnapshot(saved, online)
        assertEquals(online, snapshot.resultFor(saved.copy(displayName = "Renamed")))
        for (draft in listOf(
            saved.copy(baseUrl = "https://relay.example/V1"),
            saved.copy(apiKey = "changed"),
            saved.copy(model = "second"),
            saved.copy(protocol = ProviderProtocol.OPENAI_RESPONSES),
            saved.copy(customHeaders = "X-Route: test"),
            saved.copy(customPath = "/other"),
        )) {
            assertNull(snapshot.resultFor(draft))
            assertNull(ProviderProbeSnapshot(draft, online).resultFor(saved))
        }
    }

    @Test
    fun newerProviderRequestMakesOutOfOrderCompletionStale() {
        val generation = SettingsRequestGeneration()
        val firstRequest = generation.begin()
        val secondRequest = generation.begin()

        assertFalse(generation.isCurrent(firstRequest))
        assertTrue(generation.isCurrent(secondRequest))
    }

    @Test
    fun staleSuccessErrorAndFinallyCannotOverwriteNewRequest() {
        val generation = SettingsRequestGeneration()
        var candidates = listOf("current")
        var feedback = "new request"
        var busy = true
        val old = generation.begin()
        val current = generation.begin()

        // Mirrors all three guarded completion paths in both provider editors.
        if (generation.isCurrent(old)) candidates = listOf("stale")
        if (generation.isCurrent(old)) feedback = "stale error"
        if (generation.isCurrent(old)) busy = false
        assertEquals(listOf("current"), candidates)
        assertEquals("new request", feedback)
        assertTrue(busy)

        if (generation.isCurrent(current)) candidates = listOf("fresh")
        if (generation.isCurrent(current)) busy = false
        assertEquals(listOf("fresh"), candidates)
        assertFalse(busy)
    }

    @Test
    fun switchingAwayAndBackDoesNotReviveOldRequest() {
        val generation = SettingsRequestGeneration()
        val firstVisit = generation.begin()
        generation.invalidate() // Switch channel, edit configuration, or dismiss.
        val secondVisit = generation.begin()
        assertFalse(generation.isCurrent(firstVisit))
        assertTrue(generation.isCurrent(secondVisit))
        generation.invalidate() // Close while the replacement request is pending.
        assertFalse(generation.isCurrent(secondVisit))
    }

    @Test
    fun providerConfigChangeAndDialogCloseInvalidatePendingRequest() {
        val generation = SettingsRequestGeneration()
        val pendingRequest = generation.begin()

        generation.invalidate() // Configuration/channel changed.
        assertFalse(generation.isCurrent(pendingRequest))

        val requestAfterEdit = generation.begin()
        generation.invalidate() // The editor was closed or removed.
        assertFalse(generation.isCurrent(requestAfterEdit))
    }
}
