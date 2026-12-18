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
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ToolCallItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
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
    val toolCallsJson: String = "[]",
    val isError: Boolean = false,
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
        WHERE s.title LIKE '%' || :query || '%' OR m.content LIKE '%' || :query || '%'
        ORDER BY s.pinned DESC, s.updatedAt DESC
        """
    )
    fun search(query: String): Flow<List<SessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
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
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun observeBySession(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun listBySession(sessionId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

@Database(
    entities = [SessionEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class SilkDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile
        private var instance: SilkDatabase? = null

        fun getInstance(context: Context): SilkDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SilkDatabase::class.java,
                    "silk_agent.db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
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
    }

    suspend fun getMessages(sessionId: String): List<ChatMessage> {
        return db.messageDao().listBySession(sessionId).map { it.toModel(json) }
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

    suspend fun deleteSession(sessionId: String) {
        db.sessionDao().deleteById(sessionId)
    }

    suspend fun upsertMessage(message: ChatMessage) {
        db.messageDao().upsert(message.toEntity(json))
    }

    private fun SessionEntity.toModel() = ChatSession(
        id = id,
        title = title,
        model = model,
        createdAt = createdAt,
        updatedAt = updatedAt,
        pinned = pinned,
    )

    private fun ChatSession.toEntity() = SessionEntity(
        id = id,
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
        toolCallsJson = runCatching { json.encodeToString(toolCalls) }.getOrDefault("[]"),
        isError = isError,
        createdAt = createdAt,
    )
}
