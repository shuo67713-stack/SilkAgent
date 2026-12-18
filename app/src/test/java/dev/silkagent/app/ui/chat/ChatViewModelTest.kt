package dev.silkagent.app.ui.chat

import dev.silkagent.app.core.database.ChatDraft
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
