package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.culinary.core.database.entity.ChatConversationEntity
import com.culinary.core.database.entity.ChatConversationWithParticipants
import com.culinary.core.database.entity.ChatMessageEntity
import com.culinary.core.database.entity.ChatParticipantEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Transaction
    @Query("""
        SELECT c.* FROM chat_conversation c
        INNER JOIN chat_participant p ON p.conversation_id = c.conversation_id
        WHERE p.account_id = :accountId
          AND (
            c.kind = 'DIRECT'
            OR (
              c.organization_id = :organizationId
              AND (c.store_id IS NULL OR c.store_id = :storeId)
            )
          )
        ORDER BY c.updated_at DESC
    """)
    fun observeConversations(
        accountId: String,
        organizationId: String?,
        storeId: String?,
    ): Flow<List<ChatConversationWithParticipants>>

    @Transaction
    @Query("SELECT * FROM chat_conversation WHERE conversation_id = :conversationId")
    suspend fun conversation(conversationId: String): ChatConversationWithParticipants?

    @Query("SELECT * FROM chat_conversation WHERE direct_key = :directKey LIMIT 1")
    suspend fun directConversation(directKey: String): ChatConversationEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM chat_participant WHERE conversation_id = :conversationId AND account_id = :accountId)")
    suspend fun hasParticipant(conversationId: String, accountId: String): Boolean

    @Query("SELECT * FROM chat_message WHERE conversation_id = :conversationId ORDER BY created_at ASC, message_id ASC")
    fun observeMessages(conversationId: String): Flow<List<ChatMessageEntity>>

    @Query("""
        SELECT * FROM chat_message
        WHERE conversation_id = :conversationId
          AND (:beforeCreatedAt IS NULL OR created_at < :beforeCreatedAt)
        ORDER BY created_at DESC, message_id DESC
        LIMIT :limit
    """)
    suspend fun messages(
        conversationId: String,
        beforeCreatedAt: Long?,
        limit: Int,
    ): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_message WHERE message_id = :messageId LIMIT 1")
    suspend fun message(messageId: String): ChatMessageEntity?

    @Query("SELECT COUNT(*) FROM chat_message WHERE delivery_state IN ('PENDING', 'FAILED')")
    suspend fun pendingMessageCount(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertConversation(value: ChatConversationEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertParticipants(values: List<ChatParticipantEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(value: ChatMessageEntity): Long

    @Query("UPDATE chat_conversation SET updated_at = MAX(updated_at, :updatedAt) WHERE conversation_id = :conversationId")
    suspend fun updateConversationTimestamp(conversationId: String, updatedAt: Long)
}
