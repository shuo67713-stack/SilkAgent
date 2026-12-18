package dev.silkagent.app.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.silkagent.app.core.model.AttachmentKind
import dev.silkagent.app.core.model.ChatAttachment

// New chats have one draft per workspace. Separate prefixes keep message ids,
// existing sessions and workspace names in disjoint namespaces.
internal fun draftKey(sessionId: String?, workspace: String) =
    if (sessionId == null) "workspace:$workspace" else "session:$sessionId"

internal data class ChatDraft(val text: String = "", val attachments: List<ChatAttachment> = emptyList())

@Entity(tableName = "chat_drafts")
data class DraftEntity(@PrimaryKey val owner: String, val text: String)

// Large JPEG payloads must never be part of a messages query, or even a single
// CursorWindow row. Only read these on draft restore and explicit regeneration.
@Entity(tableName = "attachment_parts", primaryKeys = ["owner", "ordinal", "part"])
data class AttachmentPart(
    val owner: String,
    val ordinal: Int,
    val part: Int,
    val id: String,
    val name: String,
    val mimeType: String,
    val kind: String,
    val sizeBytes: Long,
    val payload: String,
)

internal fun ChatAttachment.parts(owner: String, ordinal: Int): Sequence<AttachmentPart> = sequence {
    var start = 0
    var part = 0
    do {
        var end = minOf(start + 96 * 1024, data.length)
        if (end < data.length && data[end - 1].isHighSurrogate()) end--
        yield(AttachmentPart(owner, ordinal, part++, id, name, mimeType, kind.name, sizeBytes, data.substring(start, end)))
        start = end
    } while (start < data.length)
}

internal fun List<AttachmentPart>.restoreAttachments(): List<ChatAttachment> =
    groupBy { it.ordinal }.values.map { parts ->
        val head = parts.first()
        check(parts.withIndex().all { (index, p) -> p.part == index && p.id == head.id })
        ChatAttachment(head.id, head.name, head.mimeType, AttachmentKind.valueOf(head.kind),
            parts.joinToString("") { it.payload }, head.sizeBytes)
    }

@Dao
interface DraftDao {
    @Query("SELECT * FROM chat_drafts WHERE owner = :owner")
    suspend fun get(owner: String): DraftEntity?

    @Upsert
    suspend fun put(draft: DraftEntity)

    @Query("DELETE FROM chat_drafts WHERE owner = :owner")
    suspend fun clear(owner: String)

    @Query("SELECT * FROM attachment_parts WHERE owner = :owner ORDER BY ordinal, part")
    suspend fun parts(owner: String): List<AttachmentPart>

    @Insert
    suspend fun insert(part: AttachmentPart)

    @Query("DELETE FROM attachment_parts WHERE owner = :owner")
    suspend fun clearParts(owner: String)

    @Query("DELETE FROM attachment_parts WHERE owner IN (SELECT 'message:' || id FROM messages WHERE sessionId = :sessionId)")
    suspend fun clearSessionParts(sessionId: String)
}

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN workspace TEXT NOT NULL DEFAULT '默认工作区'")
        db.execSQL("ALTER TABLE messages ADD COLUMN totalDurationMs INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE messages ADD COLUMN tokensPerSec REAL NOT NULL DEFAULT 0")
        db.execSQL("""CREATE TABLE session_tasks (id TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL,
            title TEXT NOT NULL, done INTEGER NOT NULL, createdAt INTEGER NOT NULL,
            FOREIGN KEY(sessionId) REFERENCES sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_session_tasks_sessionId_createdAt ON session_tasks(sessionId, createdAt)")
    }
}

internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE chat_drafts (owner TEXT NOT NULL PRIMARY KEY, text TEXT NOT NULL)")
        db.execSQL("""CREATE TABLE attachment_parts (owner TEXT NOT NULL, ordinal INTEGER NOT NULL,
            part INTEGER NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, mimeType TEXT NOT NULL,
            kind TEXT NOT NULL, sizeBytes INTEGER NOT NULL, payload TEXT NOT NULL,
            PRIMARY KEY(owner, ordinal, part))""")
    }
}
