package dev.silkagent.app.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import dev.silkagent.app.core.model.ChatAttachment
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.SessionTaskItem
import dev.silkagent.app.core.model.ToolCallItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val workspace: String = "默认工作区",
    val title: String,
    val model: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "createdAt"])],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val reasoning: String = "",
    val reasoningDurationMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val tokensPerSec: Float = 0f,
    val toolCallsJson: String = "[]",
    val isError: Boolean = false,
    val createdAt: Long,
)

@Entity(
    tableName = "session_tasks",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "createdAt"])],
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val title: String,
    val done: Boolean = false,
    val createdAt: Long,
)

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query(
        """
        SELECT DISTINCT s.* FROM sessions s
        LEFT JOIN messages m ON m.sessionId = s.id
        WHERE s.title LIKE '%' || :query || '%'
           OR s.workspace LIKE '%' || :query || '%'
           OR m.content LIKE '%' || :query || '%'
        ORDER BY s.pinned DESC, s.updatedAt DESC
        """
    )
    fun search(query: String): Flow<List<SessionEntity>>

    @Upsert
    suspend fun upsert(session: SessionEntity)

    @Query("UPDATE sessions SET title = :title, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateTitle(sessionId: String, title: String, updatedAt: Long)

    @Query("UPDATE sessions SET updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun touch(sessionId: String, updatedAt: Long)

    @Query("UPDATE sessions SET pinned = :pinned WHERE id = :sessionId")
    suspend fun setPinned(sessionId: String, pinned: Boolean)

    @Query("DELETE FROM sessions WHERE id = :sessionId")
    suspend fun deleteById(sessionId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, rowid ASC")
    fun observeBySession(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, rowid ASC")
    suspend fun listBySession(sessionId: String): List<MessageEntity>

    @Upsert
    suspend fun upsert(message: MessageEntity)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM session_tasks WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun observeBySession(sessionId: String): Flow<List<TaskEntity>>

    @Upsert
    suspend fun upsert(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOnce(task: TaskEntity)

    @Query("UPDATE session_tasks SET done = :done WHERE id = :taskId")
    suspend fun setDone(taskId: String, done: Boolean)

    @Query("DELETE FROM session_tasks WHERE id = :taskId")
    suspend fun deleteById(taskId: String)
}

@Database(
    entities = [SessionEntity::class, MessageEntity::class, TaskEntity::class, DraftEntity::class, AttachmentPart::class],
    version = 3,
    exportSchema = false,
)
abstract class SilkDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun taskDao(): TaskDao
    abstract fun draftDao(): DraftDao

    companion object {
        @Volatile
        private var instance: SilkDatabase? = null

        fun getInstance(context: Context): SilkDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SilkDatabase::class.java,
                    "silk_agent.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
        }
    }
}

class ChatRepository(private val db: SilkDatabase) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeSessions(query: String = ""): Flow<List<ChatSession>> {
        val source = if (query.isBlank()) db.sessionDao().observeAll() else db.sessionDao().search(query.trim())
        return source.map { list -> list.map { it.toModel() } }
    }

    fun observeMessages(sessionId: String): Flow<List<ChatMessage>> {
        return db.messageDao().observeBySession(sessionId).map { list -> list.map { it.toModel(json) } }
            .flowOn(Dispatchers.Default)
    }

    fun observeTasks(sessionId: String): Flow<List<SessionTaskItem>> {
        return db.taskDao().observeBySession(sessionId).map { list -> list.map { it.toModel() } }
    }

    suspend fun getMessages(sessionId: String): List<ChatMessage> = withContext(Dispatchers.Default) {
        db.messageDao().listBySession(sessionId).map { it.toModel(json) }
    }

    internal suspend fun loadDraft(key: String): ChatDraft = db.withTransaction {
        ChatDraft(db.draftDao().get(key)?.text.orEmpty(), db.draftDao().parts(key).restoreAttachments())
    }

    internal suspend fun loadAttachments(messageId: String): List<ChatAttachment> = withContext(Dispatchers.Default) {
        db.draftDao().parts("message:$messageId").restoreAttachments()
    }

    private suspend fun storeAttachments(owner: String, attachments: List<ChatAttachment>) {
        db.draftDao().clearParts(owner)
        attachments.forEachIndexed { index, attachment ->
            for (part in attachment.parts(owner, index)) db.draftDao().insert(part)
        }
    }

    internal suspend fun saveDraft(key: String, draft: ChatDraft, filesChanged: Boolean) = db.withTransaction {
        if (draft.text.isEmpty()) db.draftDao().clear(key) else db.draftDao().put(DraftEntity(key, draft.text))
        if (filesChanged) storeAttachments(key, draft.attachments)
    }

    // Sending consumes only the captured draft. A failed transaction must leave
    // it recoverable and must not create a session or dispatch a network request.
    internal suspend fun appendUser(
        message: ChatMessage,
        newSession: ChatSession?,
        attachments: List<ChatAttachment>,
        key: String,
        remaining: ChatDraft,
    ) = db.withTransaction {
        if (newSession != null) db.sessionDao().upsert(newSession.toEntity())
        db.messageDao().upsert(message.toEntity(json))
        if (attachments.isNotEmpty()) storeAttachments("message:${message.id}", attachments)
        db.sessionDao().touch(message.sessionId, message.createdAt)
        if (newSession != null) saveDraft(key, ChatDraft(), filesChanged = true)
        saveDraft(draftKey(message.sessionId, ""), remaining, filesChanged = true)
    }

    internal suspend fun createWithDraft(session: ChatSession, oldKey: String, draft: ChatDraft) = db.withTransaction {
        db.sessionDao().upsert(session.toEntity())
        saveDraft(oldKey, ChatDraft(), filesChanged = true)
        saveDraft(draftKey(session.id, ""), draft, filesChanged = true)
    }

    internal suspend fun appendReply(message: ChatMessage) = db.withTransaction {
        db.messageDao().upsert(message.toEntity(json))
        db.sessionDao().touch(message.sessionId, System.currentTimeMillis())
    }

    internal suspend fun insertTaskOnce(task: SessionTaskItem) {
        db.taskDao().insertOnce(task.toEntity())
    }

    suspend fun upsertSession(session: ChatSession) {
        db.sessionDao().upsert(session.toEntity())
    }

    suspend fun updateSessionTitle(sessionId: String, title: String, updatedAt: Long) {
        db.sessionDao().updateTitle(sessionId, title, updatedAt)
    }

    suspend fun touchSession(sessionId: String, updatedAt: Long) {
        db.sessionDao().touch(sessionId, updatedAt)
    }

    suspend fun togglePin(sessionId: String, pinned: Boolean) {
        db.sessionDao().setPinned(sessionId, pinned)
    }

    suspend fun deleteSession(sessionId: String) = db.withTransaction {
        val owner = draftKey(sessionId, "")
        db.draftDao().clear(owner)
        db.draftDao().clearParts(owner)
        db.draftDao().clearSessionParts(sessionId)
        db.sessionDao().deleteById(sessionId)
    }

    suspend fun upsertMessage(message: ChatMessage) {
        db.messageDao().upsert(message.toEntity(json))
    }

    suspend fun upsertTask(task: SessionTaskItem) {
        db.taskDao().upsert(task.toEntity())
    }

    suspend fun toggleTask(taskId: String, done: Boolean) {
        db.taskDao().setDone(taskId, done)
    }

    suspend fun deleteTask(taskId: String) {
        db.taskDao().deleteById(taskId)
    }

    private fun SessionEntity.toModel() = ChatSession(
        id = id,
        workspace = workspace,
        title = title,
        model = model,
        createdAt = createdAt,
        updatedAt = updatedAt,
        pinned = pinned,
    )

    private fun ChatSession.toEntity() = SessionEntity(
        id = id,
        workspace = workspace,
        title = title,
        model = model,
        createdAt = createdAt,
        updatedAt = updatedAt,
        pinned = pinned,
    )

    private fun MessageEntity.toModel(json: Json) = ChatMessage(
        id = id,
        sessionId = sessionId,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.ASSISTANT),
        content = content,
        reasoning = reasoning,
        reasoningDurationMs = reasoningDurationMs,
        totalDurationMs = totalDurationMs,
        tokensPerSec = tokensPerSec,
        toolCalls = runCatching { json.decodeFromString<List<ToolCallItem>>(toolCallsJson) }.getOrDefault(emptyList()),
        isStreaming = false,
        isError = isError,
        createdAt = createdAt,
    )

    private fun ChatMessage.toEntity(json: Json) = MessageEntity(
        id = id,
        sessionId = sessionId,
        role = role.name,
        content = content,
        reasoning = reasoning,
        reasoningDurationMs = reasoningDurationMs,
        totalDurationMs = totalDurationMs,
        tokensPerSec = tokensPerSec,
        toolCallsJson = runCatching { json.encodeToString(toolCalls) }.getOrDefault("[]"),
        isError = isError,
        createdAt = createdAt,
    )

    private fun TaskEntity.toModel() = SessionTaskItem(
        id = id,
        sessionId = sessionId,
        title = title,
        done = done,
        createdAt = createdAt,
    )

    private fun SessionTaskItem.toEntity() = TaskEntity(
        id = id,
        sessionId = sessionId,
        title = title,
        done = done,
        createdAt = createdAt,
    )
}
