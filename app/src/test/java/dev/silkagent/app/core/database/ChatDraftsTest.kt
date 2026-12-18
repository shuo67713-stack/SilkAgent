package dev.silkagent.app.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDraftsTest {
    @Test fun draftKeysCannotAliasOtherSessionsWorkspacesOrMessageOwners() {
        assertNotEquals(draftKey("a", "w"), draftKey("b", "w"))
        assertNotEquals(draftKey(null, "a"), draftKey(null, "b"))
        assertNotEquals(draftKey(null, "a"), draftKey("a", "w"))
        assertNotEquals(draftKey(null, "message:a"), "message:a")
        assertEquals(draftKey("a", "w"), draftKey("a", "changed"))
    }

    @Test fun largeImagesEmptyFilesAndSplitSurrogatePairsRoundTrip() {
        val inputs = listOf(
            ChatAttachment("img", "x.jpg", "image/jpeg", AttachmentKind.IMAGE, "AAAA".repeat(600_000), 1_800_000),
            ChatAttachment("empty", "a.txt", "text/plain", AttachmentKind.TEXT_FILE, ""),
            ChatAttachment("utf", "b.txt", "text/plain", AttachmentKind.TEXT_FILE, "x".repeat(96 * 1024 - 1) + "😀end"),
        )
        val parts = inputs.flatMapIndexed { ordinal, input -> input.parts("message:id", ordinal).toList() }
        assertTrue(parts.all { it.payload.length <= 96 * 1024 })
        val encoded = parts.map { it.copy(payload = String(it.payload.toByteArray(), Charsets.UTF_8)) }
        assertEquals(inputs, encoded.restoreAttachments())
    }

    @Test(expected = IllegalStateException::class)
    fun missingMiddlePartFailsInsteadOfSilentlySendingCorruptImage() {
        val image = ChatAttachment("img", "x.jpg", "image/jpeg", AttachmentKind.IMAGE, "A".repeat(300_000))
        image.parts("message:id", 0).filterNot { it.part == 1 }.toList().restoreAttachments()
    }

    @Test fun migrationChainOnlyAddsColumnsAndNewTablesWithoutRewritingHistory() {
        val statements = mutableListOf<String>()
        val db = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)) { _, method, args ->
            check(method.name == "execSQL")
            statements.add(args!![0] as String)
            null
        } as SupportSQLiteDatabase
        assertEquals(1, MIGRATION_1_2.startVersion)
        assertEquals(MIGRATION_1_2.endVersion, MIGRATION_2_3.startVersion)
        assertEquals(3, MIGRATION_2_3.endVersion)
        MIGRATION_1_2.migrate(db)
        assertTrue(statements.any { it.startsWith("CREATE TABLE session_tasks") })
        assertTrue(statements.any { it.contains("workspace TEXT NOT NULL DEFAULT") })
        assertTrue(statements.all { it.startsWith("CREATE ") || it.contains(" ADD COLUMN ") })
        statements.clear()
        MIGRATION_2_3.migrate(db)
        assertEquals(listOf("chat_drafts", "attachment_parts"), statements.map { it.substringAfter("CREATE TABLE ").substringBefore(' ') })
    }
}
