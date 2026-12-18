package dev.silkagent.app.ui.chat

import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderModelGroup
import dev.silkagent.app.core.model.ProviderProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatUiHelpersTest {

    @Test
    fun autoScrollDetectsTallLastMessageNotAtBottom() {
        // Last item (index 3 of 4) is 2400px tall, viewport is 800px tall, user scrolled up near its top
        val scrolledUpInTallItem = ViewportBottomMetrics(
            totalItemsCount = 4,
            lastVisibleIndex = 3,
            lastVisibleEndOffsetPx = 2200,
            viewportEndOffsetPx = 800,
        )
        assertFalse(ChatAutoScrollPolicy.isAtBottom(scrolledUpInTallItem, thresholdPx = 120))
        assertEquals(1400, ChatAutoScrollPolicy.bottomOverflowPx(scrolledUpInTallItem))

        // User scrolls up during streaming -> must stop following bottom
        val followAfterUserDragUp = ChatAutoScrollPolicy.nextFollowState(
            currentlyFollowing = true,
            isUserScrolling = true,
            isAtBottomNow = false,
            newUserMessageArrived = false,
        )
        assertFalse(followAfterUserDragUp)

        // While not scrolling, next token must NOT yank user back
        val followOnNextToken = ChatAutoScrollPolicy.nextFollowState(
            currentlyFollowing = false,
            isUserScrolling = false,
            isAtBottomNow = false,
            newUserMessageArrived = false,
        )
        assertFalse(followOnNextToken)

        // User returns within bottom threshold -> resumes following bottom
        val nearBottom = ViewportBottomMetrics(
            totalItemsCount = 4,
            lastVisibleIndex = 3,
            lastVisibleEndOffsetPx = 860,
            viewportEndOffsetPx = 800,
        )
        assertTrue(ChatAutoScrollPolicy.isAtBottom(nearBottom, thresholdPx = 120))
        val followAfterReturning = ChatAutoScrollPolicy.nextFollowState(
            currentlyFollowing = false,
            isUserScrolling = true,
            isAtBottomNow = true,
            newUserMessageArrived = false,
        )
        assertTrue(followAfterReturning)

        // Sending a new user message always re-engages bottom follow
        assertTrue(
            ChatAutoScrollPolicy.nextFollowState(
                currentlyFollowing = false,
                isUserScrolling = false,
                isAtBottomNow = false,
                newUserMessageArrived = true,
            )
        )
    }

    @Test
    fun composerAllowsPureAttachmentsAndPreservesDraftWhenUnconfigured() {
        assertFalse(ComposerSendPolicy.canSubmit("", attachmentCount = 0))
        assertFalse(ComposerSendPolicy.canSubmit("   \n ", attachmentCount = 0))
        assertTrue(ComposerSendPolicy.canSubmit("", attachmentCount = 1))
        assertTrue(ComposerSendPolicy.canSubmit("hello", attachmentCount = 0))

        // Missing config preserves normal prompt
        assertFalse(
            ComposerSendPolicy.shouldClearInputOnSend(
                trimmedText = "帮我分析日志",
                canAcceptMessage = false,
                clearTextOnSend = true,
            )
        )
        // Built-in slash commands still clear when composer owns clearing
        assertTrue(
            ComposerSendPolicy.shouldClearInputOnSend(
                trimmedText = "/task 整理发布清单",
                canAcceptMessage = false,
                clearTextOnSend = true,
            )
        )
        assertTrue(
            ComposerSendPolicy.shouldClearInputOnSend(
                trimmedText = "/new",
                canAcceptMessage = false,
                clearTextOnSend = true,
            )
        )
        // When VM owns clearing (clearTextOnSend=false), composer never clears manually
        assertFalse(
            ComposerSendPolicy.shouldClearInputOnSend(
                trimmedText = "正常消息",
                canAcceptMessage = true,
                clearTextOnSend = false,
            )
        )
    }

    @Test
    fun modelPickerFiltersGroupsAndUniquelyMarksActiveModelAcrossDuplicateNames() {
        val sharedModel = "gpt-4o"
        val groupA = ProviderModelGroup(
            channelId = "ch_a",
            providerName = "Relay Alpha",
            protocol = ProviderProtocol.OPENAI_COMPATIBLE,
            isConfigured = true,
            isActiveProvider = true,
            models = listOf(sharedModel, "o3-mini"),
            config = ProviderConfig(baseUrl = "https://relay.example.com/v1", apiKey = "k1", model = sharedModel),
        )
        val groupB = ProviderModelGroup(
            channelId = "ch_b",
            providerName = "Relay Beta",
            protocol = ProviderProtocol.OPENAI_RESPONSES,
            isConfigured = true,
            isActiveProvider = false,
            models = listOf(sharedModel, "claude-3-7-sonnet"),
            config = ProviderConfig(baseUrl = "https://relay.example.com/v1", apiKey = "k2", model = sharedModel),
        )

        val allEntries = ModelPickerCatalog.buildEntries(
            modelGroups = listOf(groupA, groupB),
            query = "",
            activeModelBadge = sharedModel,
        )
        val activeItems = allEntries.filterIsInstance<ModelPickerEntry.ModelItem>().filter { it.isActiveModel }
        assertEquals(1, activeItems.size)
        assertEquals("ch_a", activeItems.single().group.channelId)

        // Searching by provider name keeps all models in that provider group
        val filteredByProvider = ModelPickerCatalog.buildEntries(
            modelGroups = listOf(groupA, groupB),
            query = "beta",
            activeModelBadge = sharedModel,
        )
        val headers = filteredByProvider.filterIsInstance<ModelPickerEntry.GroupHeader>()
        assertEquals(1, headers.size)
        assertEquals("ch_b", headers.single().group.channelId)
        assertEquals(2, headers.single().matchedModelCount)

        // Stable keys are unique across entries
        val keys = allEntries.map { it.stableKey }
        assertEquals(keys.size, keys.toSet().size)
    }
}
