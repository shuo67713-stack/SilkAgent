package dev.silkagent.app.ui.settings

import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.SavedChannelProfile

@Immutable
data class ProviderProbeRecord(
    val reachable: Boolean,
    val latencyMs: Long = 0L,
    val message: String = "",
)

// In-memory only. Do not serialize the tested configuration or include it in a UI key.
internal class ProviderProbeSnapshot(
    private val tested: ProviderConfig,
    private val record: ProviderProbeRecord,
) {
    fun resultFor(current: ProviderConfig): ProviderProbeRecord? = record.takeIf {
        tested.baseUrl.trim() == current.baseUrl.trim() &&
            tested.protocol == current.protocol &&
            tested.customPath.trim() == current.customPath.trim() &&
            tested.customHeaders.trim() == current.customHeaders.trim() &&
            tested.apiKey == current.apiKey && tested.model.trim() == current.model.trim()
    }
}

internal class SettingsRequestGeneration {
    private var generation = 0L

    fun begin(): Long {
        generation += 1L
        return generation
    }

    fun invalidate() {
        generation += 1L
    }

    fun isCurrent(requestGeneration: Long): Boolean = requestGeneration == generation
}

@Immutable
data class ProviderStatusLabels(
    val configLabel: String,
    val isConfigured: Boolean,
    val onlineLabel: String,
    val isOnline: Boolean?,
)

/**
 * Pure, unit-testable provider channel selection and status resolution helpers for Settings UI.
 * Prevents duplicate selection when multiple channels share the same baseUrl and protocol,
 * and strictly distinguishes local configuration ("已配置") from verified online reachability ("在线").
 */
object SettingsProviderHelpers {
    const val UNSAVED_ACTIVE_ROW_ID = "__active__"

    /**
     * Resolves at most ONE saved channel id as active.
     * - When [AppSettings.activeChannelId] is set, only an exact id match is active.
     * - When [AppSettings.activeChannelId] is blank, only an exact full-identity match
     *   (baseUrl + protocol + customPath + customHeaders + apiKey) is accepted.
     */
    fun resolveActiveSavedChannelId(settings: AppSettings): String? =
        ModelCatalogHelper.resolveActiveSavedChannelId(settings)

    fun matchesFullIdentity(a: ProviderConfig, b: ProviderConfig): Boolean =
        ModelCatalogHelper.hasSameProviderIdentity(a, b)

    /**
     * Returns the effective config for [channel] by delegating to [ModelCatalogHelper.effectiveChannelConfig],
     * ensuring global runtime models never leak into non-active channels.
     */
    fun effectiveConfigForChannel(
        settings: AppSettings,
        channel: SavedChannelProfile,
        activeSavedChannelId: String? = resolveActiveSavedChannelId(settings),
    ): ProviderConfig {
        if (activeSavedChannelId == null || channel.id != activeSavedChannelId) {
            return channel.config
        }
        return ModelCatalogHelper.effectiveChannelConfig(settings, channel)
    }

    /**
     * Resolves the single provider row id that should display the "当前" selection badge.
     */
    fun resolveCurrentRowId(
        settings: AppSettings,
        hasUnsavedActiveRow: Boolean,
    ): String? {
        val savedId = resolveActiveSavedChannelId(settings)
        if (savedId != null) return savedId
        return if (hasUnsavedActiveRow) UNSAVED_ACTIVE_ROW_ID else null
    }

    fun buildStatusLabels(
        isConfigured: Boolean,
        probe: ProviderProbeRecord?,
    ): ProviderStatusLabels {
        val configLabel = if (isConfigured) "已配置" else "未配置"
        val onlineLabel = when {
            !isConfigured -> "待配置"
            probe == null -> "未测速"
            probe.reachable -> if (probe.latencyMs > 0L) "在线 ${probe.latencyMs}ms" else "在线"
            else -> "不可达"
        }
        return ProviderStatusLabels(
            configLabel = configLabel,
            isConfigured = isConfigured,
            onlineLabel = onlineLabel,
            isOnline = if (!isConfigured) null else probe?.reachable,
        )
    }
}
