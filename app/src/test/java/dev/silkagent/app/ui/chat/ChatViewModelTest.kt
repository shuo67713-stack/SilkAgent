package dev.silkagent.app.ui.chat

import dev.silkagent.app.core.database.ChatDraft
import dev.silkagent.app.core.market.PluginInstallResult
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.MarketIndexSource
import dev.silkagent.app.core.model.PluginIds
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.StreamChunk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatViewModelTest {
    private val user = ChatMessage("user", "a", MessageRole.USER, "hello", createdAt = 1)
    private val image = ChatAttachment("img", "image.jpg", "image/jpeg", AttachmentKind.IMAGE, "aGVsbG8=")

    private class SettingsFixture(initial: AppSettings = AppSettings()) {
        var stored = initial
        var failure: Exception? = null
        var writes = 0
        val access = SettingsAccess(
            read = { stored },
            write = { change ->
                val next = change(stored)
                failure?.let { throw it }
                stored = next
                writes++
            },
        )
    }

    @Test fun cancelledAndNoncriticalWritesDoNotBlockTheNextSend() = runTest {
        val fixture = SettingsFixture()
        fixture.failure = CancellationException("cancelled")
        val cancelled = runCatching { fixture.access.saveSettings { it.copy(activeThemeId = "other") } }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        fixture.failure = IOException("simulated disk failure")
        val failed = runCatching { fixture.access.saveSettings { it.copy(pluginNotes = mapOf("a" to "demo")) } }
        assertTrue(failed.exceptionOrNull() is SettingsProblem)
        assertEquals(fixture.stored, fixture.access.latestSettings())
        assertEquals(0, fixture.writes)
    }

    @Test fun failedChannelSwitchBlocksOldRouteUntilExplicitRetry() = runTest {
        val fixture = SettingsFixture(AppSettings(activeChannelId = "old"))
        val select: (AppSettings) -> AppSettings = { it.copy(activeChannelId = "new") }
        fixture.failure = IOException("simulated disk failure")
        runCatching { fixture.access.saveSettings(transform = select) }
        fixture.failure = null
        fixture.access.saveSettings { it.copy(activeThemeId = "unrelated") }
        val blocked = runCatching { fixture.access.latestSettings() }
        assertTrue(blocked.exceptionOrNull()?.message.orEmpty().contains("模型渠道"))
        assertEquals("old", fixture.stored.activeChannelId)
        fixture.access.saveSettings(transform = select)
        assertEquals("new", fixture.access.latestSettings().activeChannelId)
    }

    @Test fun cancelledChannelChangeRequiresConfirmationButMarketReadsRemainAvailable() = runTest {
        val fixture = SettingsFixture(AppSettings(activeChannelId = "old"))
        fixture.failure = CancellationException("cancelled")
        val cancelled = runCatching { fixture.access.saveSettings { it.copy(activeChannelId = "new") } }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { fixture.access.latestSettings() }.exceptionOrNull() is SettingsProblem)
        assertEquals(fixture.stored, fixture.access.latestSettings(market = true, execution = false))
        fixture.failure = null
        fixture.access.saveSettings(channelSelection = true) { it.copy(activeChannelId = "old") }
        assertEquals("old", fixture.access.latestSettings().activeChannelId)
    }

    @Test fun failedMarketSourceWriteBlocksDownloadsButLeavesChatUsable() = runTest {
        val fixture = SettingsFixture()
        val source = MarketIndexSource("test", "fixture", "https://example.invalid/catalog")
        fixture.failure = IOException("simulated failure")
        runCatching { fixture.access.saveSettings { it.copy(marketSources = listOf(source)) } }
        assertEquals(fixture.stored, fixture.access.latestSettings())
        var contacted = false
        val result = fixture.access.installPlugin {
            contacted = true
            PluginInstallResult(false, message = "unexpected download")
        }
        assertFalse(result.success)
        assertFalse(contacted)
        fixture.failure = null
        fixture.access.saveSettings { it.copy(marketSources = listOf(source)) }
        assertEquals(listOf(source), fixture.access.latestSettings(market = true).marketSources)
    }

    @Test fun failedRevocationCannotBeClearedByAnotherPluginChange() = runTest {
        val fixture = SettingsFixture(AppSettings(enabledPlugins = setOf(PluginIds.KANBAN, PluginIds.WEB_FETCH)))
        val revoke: (AppSettings) -> AppSettings = { it.copy(enabledPlugins = it.enabledPlugins - PluginIds.WEB_FETCH) }
        fixture.failure = IOException("disk full")
        runCatching { fixture.access.saveSettings(transform = revoke) }
        fixture.failure = null
        fixture.access.saveSettings { it.copy(enabledPlugins = it.enabledPlugins - PluginIds.KANBAN) }
        assertTrue(runCatching { fixture.access.latestSettings() }.exceptionOrNull() is SettingsProblem)
        fixture.access.saveSettings(transform = revoke)
        assertTrue(fixture.access.latestSettings().enabledPlugins.isEmpty())
    }

    @Test fun marketWaitsForPendingSaveAndRejectsSourceChangesDuringDownload() = runTest {
        val committed = CompletableDeferred<Unit>()
        val downloading = CompletableDeferred<AppSettings>()
        val finished = CompletableDeferred<Unit>()
        var settings = AppSettings()
        val access = SettingsAccess(read = { settings }, write = { change ->
            val next = change(settings)
            committed.await()
            settings = next
        })
        val source = MarketIndexSource("test", "fixture", "https://example.invalid/catalog")
        val write = launch(start = CoroutineStart.UNDISPATCHED) {
            access.saveSettings { it.copy(marketRegion = "global", marketSources = listOf(source)) }
        }
        val install = async(start = CoroutineStart.UNDISPATCHED) {
            access.installPlugin { current ->
                downloading.complete(current)
                finished.await()
                PluginInstallResult(true, CustomPluginSpec("sample", "demo", "fixture"), message = "ok")
            }
        }
        assertFalse(downloading.isCompleted)
        committed.complete(Unit)
        write.join()
        assertEquals(MarketRoute("global", listOf(source)), downloading.await().marketRoute())
        // This save must not wait for the download, and must invalidate its result.
        access.saveSettings { it.copy(marketSources = emptyList()) }
        finished.complete(Unit)
        assertFalse(install.await().success)
        assertTrue(settings.customPlugins.isEmpty())
        assertTrue(settings.marketSources.isEmpty())
    }

    @Test fun disabledPluginUpdatePreservesNewerPreferencesAndDoesNotReactivateIt() = runTest {
        val existing = CustomPluginSpec("fixture", "original", "demo")
        val fixture = SettingsFixture(AppSettings(customPlugins = listOf(existing), enabledPlugins = emptySet()))
        val updated = existing.copy(version = "2.0")
        val result = fixture.access.installPlugin {
            fixture.access.saveSettings { it.copy(activeThemeId = "other", pluginNotes = mapOf(existing.id to "new")) }
            PluginInstallResult(true, updated, message = "ok")
        }
        assertTrue(result.success)
        assertEquals(updated, fixture.stored.customPlugins.single())
        assertFalse(existing.id in fixture.stored.enabledPlugins)
        assertEquals("new", fixture.stored.pluginNotes[existing.id])
        assertEquals("other", fixture.stored.activeThemeId)
    }

    @Test fun failedDownloadAndConcurrentUninstallCannotRestoreAPlugin() = runTest {
        val plugin = CustomPluginSpec("fixture", "original", "demo")
        val fixture = SettingsFixture(AppSettings(customPlugins = listOf(plugin), enabledPlugins = setOf(plugin.id)))
        fixture.access.installPlugin { PluginInstallResult(false, message = "offline") }
        assertEquals(0, fixture.writes)
        val outcome = fixture.access.installPlugin {
            fixture.access.saveSettings { it.copy(customPlugins = emptyList(), enabledPlugins = emptySet()) }
            PluginInstallResult(true, plugin.copy(version = "2.0"), message = "ok")
        }
        assertFalse(outcome.success)
        assertTrue(fixture.stored.customPlugins.isEmpty())
        assertEquals(1, fixture.writes)
    }

    @Test fun stopBetweenFramesIncludesUnpublishedTextReasoningAndCalls() {
        var clock = 0L
        val buffer = ReplyBuffer("a") { clock }
        clock = 32_000_000
        assertTrue(buffer.accept(StreamChunk.TextDelta("first")))
        val shown = buffer.snapshot(streaming = true)
        clock += 2_000_000
        assertFalse(buffer.accept(StreamChunk.TextDelta(" last")))
        assertFalse(buffer.accept(StreamChunk.ReasoningDelta("thinking")))
        assertFalse(buffer.accept(StreamChunk.ToolCallDelta("one", "task_add", "{")))
        val final = buffer.snapshot(streaming = false)
        assertEquals(shown.id, final.id)
        assertEquals("first", shown.content)
        assertEquals("first last", final.content)
        assertEquals("thinking", final.reasoning)
        assertEquals("cancelled", final.toolCalls.single().status)
        assertFalse(final.isStreaming)
    }

    @Test fun cancellingDuringApprovalWaitPersistsTheUnpublishedTailOnce() = runTest {
        val buffer = ReplyBuffer("a") { 0L }
        val started = CompletableDeferred<Unit>()
        val writes = mutableListOf<ChatMessage?>()
        val job = launch {
            collectRound(buffer, persist = {
                delay(10) // A cancellable write would never finish here.
                writes += it
            }) {
                buffer.accept(StreamChunk.TextDelta("tail"))
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertEquals("tail", writes.single()?.content)
        assertEquals(false, writes.single()?.isStreaming)
    }

    @Test fun failedDatabaseWriteIsNotRetriedAsATransportError() = runTest {
        val buffer = ReplyBuffer("a")
        var writes = 0
        val failure = runCatching {
            collectRound(buffer, persist = {
                writes++
                error("storage full")
            }) { buffer.accept(StreamChunk.TextDelta("ok")) }
        }
        assertEquals("storage full", failure.exceptionOrNull()?.message)
        assertEquals(1, writes)
    }

    @Test fun interleavedCallsStayDistinctAndAnInterruptedStreamRetainsText() {
        val buffer = ReplyBuffer("a") { 1L }
        buffer.accept(StreamChunk.ToolCallDelta("one", "task_add", "{\"title\":"))
        buffer.accept(StreamChunk.ToolCallDelta("two", "web_fetch", "{}"))
        buffer.accept(StreamChunk.ToolCallDelta("one", "", "\"demo\"}"))
        assertEquals(listOf("{\"title\":\"demo\"}", "{}"), buffer.calls().map { it.arguments })
        buffer.complete(buffer.calls().first().copy(output = "ok", status = "done"))
        buffer.accept(StreamChunk.TextDelta("partial"))
        val failed = buffer.failure("EOF")
        assertTrue(failed.content.startsWith("partial"))
        assertTrue(failed.isError)
        assertEquals(listOf("done", "cancelled"), failed.toolCalls.map { it.status })
    }

    @Test fun pendingReplyIsVisibleUntilRoomAcknowledgesItAndNeverLeaksToB() {
        val reply = user.copy(id = "reply", role = MessageRole.ASSISTANT, content = "final")
        val pending = mapOf(reply.id to reply)
        val expected = listOf(user, reply)
        assertEquals(expected, mergeTimeline(listOf(user), pending, "a"))
        assertEquals(expected, mergeTimeline(expected, pending, "a"))
        assertTrue(mergeTimeline(emptyList(), pending, "b").isEmpty())
        assertTrue(mergeTimeline(emptyList(), pending, null).isEmpty())
    }

    @Test fun regenerateUsesOriginalUserAndNotTheRepliesOrAnotherUserCopy() {
        val reply = user.copy(id = "reply", role = MessageRole.ASSISTANT)
        val history = listOf(user, reply, user.copy(id = "next"))
        assertEquals(history, regenerationHistory(history + reply + reply.copy(id = "more")))
        assertTrue(regenerationHistory(listOf(reply)).isEmpty())
    }

    @Test fun taskIdentityIsStableForRepeatedToolCallsWithinTheSameTurnOnly() {
        val id = toolTaskId(user, "same-call")
        assertEquals(id, toolTaskId(user.copy(), "same-call"))
        assertNotEquals(id, toolTaskId(user, "other-call"))
        assertNotEquals(id, toolTaskId(user.copy(sessionId = "b"), "same-call"))
        assertNotEquals(id, toolTaskId(user.copy(id = "next"), "same-call"))
    }

    @Test fun consumingOneDraftSnapshotPreservesNewTypingAndNewAttachments() {
        val other = image.copy(id = "other")
        val draft = ChatDraft("  hello\n", listOf(image))
        assertEquals(ChatDraft(), remainingDraft(draft, "hello", listOf(image)))
        val edited = ChatDraft("new", listOf(image, other))
        assertEquals(ChatDraft("new", listOf(other)), remainingDraft(edited, "hello", listOf(image)))
        assertEquals(edited, remainingDraft(edited, "starter", emptyList()))
    }

    @Test fun attachmentOnlyTurnIncludesCompleteTextExcerptWithoutEmbeddingBase64InMessage() {
        val text = ChatAttachment("text", "a.txt", "text/plain", AttachmentKind.TEXT_FILE, "x".repeat(30_000) + "tail")
        val content = composeUserText("", listOf(image, text))
        assertTrue(content.contains(text.data))
        assertTrue(content.contains(image.name))
        assertFalse(content.contains(image.data))
    }
}
