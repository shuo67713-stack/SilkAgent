package dev.silkagent.app.ui.chat

import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.ModelCatalogHelper
import dev.silkagent.app.core.model.ProviderModelGroup
import java.util.Locale

@Immutable
data class ViewportBottomMetrics(
    val totalItemsCount: Int,
    val lastVisibleIndex: Int,
    val lastVisibleEndOffsetPx: Int,
    val viewportEndOffsetPx: Int,
)

/**
 * Pixel-accurate bottom-tracking policy for long streaming chat messages (including tall code blocks).
 */
object ChatAutoScrollPolicy {
    fun isAtBottom(
        metrics: ViewportBottomMetrics,
        thresholdPx: Int,
    ): Boolean {
        if (metrics.totalItemsCount <= 0) return true
        if (metrics.lastVisibleIndex < metrics.totalItemsCount - 1) return false
        return (metrics.lastVisibleEndOffsetPx - metrics.viewportEndOffsetPx) <= thresholdPx
    }

    fun bottomOverflowPx(metrics: ViewportBottomMetrics): Int {
        if (metrics.totalItemsCount <= 0) return 0
        if (metrics.lastVisibleIndex < metrics.totalItemsCount - 1) return 0
        return (metrics.lastVisibleEndOffsetPx - metrics.viewportEndOffsetPx).coerceAtLeast(0)
    }

    fun nextFollowState(
        currentlyFollowing: Boolean,
        isUserScrolling: Boolean,
        isAtBottomNow: Boolean,
        newUserMessageArrived: Boolean,
    ): Boolean {
        if (newUserMessageArrived) return true
        if (isUserScrolling) return isAtBottomNow
        return currentlyFollowing
    }
}

/**
 * Pure sendability and draft-clearing rules for [SilkComposer].
 */
object ComposerSendPolicy {
    fun isBuiltInSlashCommand(trimmedText: String): Boolean {
        return trimmedText == "/new" ||
            trimmedText == "/find-plugin" ||
            trimmedText.startsWith("/task ") ||
            trimmedText.startsWith("/mem ") ||
            trimmedText.startsWith("/shell ") ||
            trimmedText.startsWith("/fetch ") ||
            trimmedText.startsWith("/find-plugin ")
    }

    fun canSubmit(text: CharSequence, attachmentCount: Int): Boolean {
        return text.isNotBlank() || attachmentCount > 0
    }

    fun shouldClearInputOnSend(
        trimmedText: String,
        canAcceptMessage: Boolean,
        clearTextOnSend: Boolean,
    ): Boolean {
        if (!clearTextOnSend) return false
        return canAcceptMessage || isBuiltInSlashCommand(trimmedText)
    }
}

@Immutable
sealed interface ModelPickerEntry {
    val stableKey: String

    @Immutable
    data class GroupHeader(
        val group: ProviderModelGroup,
        val matchedModelCount: Int,
        val showDivider: Boolean,
        override val stableKey: String,
    ) : ModelPickerEntry

    @Immutable
    data class ModelItem(
        val group: ProviderModelGroup,
        val modelId: String,
        val isActiveModel: Boolean,
        val isReasoning: Boolean,
        override val stableKey: String,
    ) : ModelPickerEntry
}

object ModelPickerCatalog {
    fun buildEntries(
        modelGroups: List<ProviderModelGroup>,
        query: String,
        activeModelBadge: String,
    ): List<ModelPickerEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val entries = ArrayList<ModelPickerEntry>()
        var visibleGroupIndex = 0

        for (group in modelGroups) {
            // Lazy-item keys may be saved by Compose. Keep endpoint URLs and headers out.
            val groupIdentity = "${group.channelId.length}:${group.channelId}"
            val providerMatched = q.isEmpty() ||
                group.providerName.lowercase(Locale.ROOT).contains(q) ||
                group.protocol.displayName.lowercase(Locale.ROOT).contains(q)
            val matchedModels = if (providerMatched) {
                group.models
            } else {
                group.models.filter { it.lowercase(Locale.ROOT).contains(q) }
            }
            if (matchedModels.isEmpty()) continue

            entries += ModelPickerEntry.GroupHeader(
                group = group,
                matchedModelCount = matchedModels.size,
                showDivider = visibleGroupIndex > 0,
                stableKey = "hdr:$groupIdentity",
            )
            for (modelId in matchedModels) {
                entries += ModelPickerEntry.ModelItem(
                    group = group,
                    modelId = modelId,
                    isActiveModel = group.isActiveProvider && modelId == activeModelBadge,
                    isReasoning = ModelCatalogHelper.isReasoningModel(modelId),
                    stableKey = "mdl:$groupIdentity:$modelId",
                )
            }
            visibleGroupIndex++
        }

        return entries
    }
}
