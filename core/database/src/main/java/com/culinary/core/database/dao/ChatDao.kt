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
    @Query(
        """
        SELECT c.* FROM chat_conversation c
        INNER JOIN chat_participant p ON p.conversation_id = c.conversation_id
        WHERE p.account_id = :accountId
          AND (
            c.kind = 'DIRECT'
            OR (
              c.organization_id = :organizationId
              AND (c.store_id IS NULL OR c.store_id = :storeId)
              AND EXISTS (
                SELECT 1
                FROM identity_membership m
                INNER JOIN identity_organization o ON o.organization_id = m.organization_id
                INNER JOIN identity_account a ON a.account_id = m.account_id
                WHERE m.account_id = :accountId
                  AND m.organization_id = c.organization_id
                  AND m.status = 'ACTIVE'
                  AND o.status = 'ACTIVE'
                  AND a.status = 'ACTIVE'
                  AND (c.store_id IS NULL OR m.store_id IS NULL OR m.store_id = :storeId)
                  AND (
                    c.store_id IS NULL
                    OR EXISTS (
                      SELECT 1 FROM identity_store s
                      WHERE s.store_id = c.store_id
                        AND s.organization_id = c.organization_id
                        AND s.status = 'ACTIVE'
                    )
                  )
              )
            )
          )
        ORDER BY c.updated_at DESC
    """,
    )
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

    @Query(
        "SELECT EXISTS(SELECT 1 FROM chat_participant WHERE conversation_id = :conversationId AND account_id = :accountId)",
    )
    suspend fun hasParticipant(
        conversationId: String,
        accountId: String,
    ): Boolean

    @Query(
        """
        SELECT m.* FROM chat_message m
        INNER JOIN chat_conversation c ON c.conversation_id = m.conversation_id
        WHERE c.conversation_id = :conversationId
          AND EXISTS (
            SELECT 1 FROM chat_participant p
            WHERE p.conversation_id = c.conversation_id AND p.account_id = :accountId
          )
          AND (
            c.kind = 'DIRECT'
            OR (
              c.organization_id = :organizationId
              AND (c.store_id IS NULL OR c.store_id = :storeId)
              AND EXISTS (
                SELECT 1
                FROM identity_membership membership
                INNER JOIN identity_organization organization
                  ON organization.organization_id = membership.organization_id
                INNER JOIN identity_account account
                  ON account.account_id = membership.account_id
                WHERE membership.account_id = :accountId
                  AND membership.organization_id = c.organization_id
                  AND membership.status = 'ACTIVE'
                  AND organization.status = 'ACTIVE'
                  AND account.status = 'ACTIVE'
                  AND (c.store_id IS NULL OR membership.store_id IS NULL OR membership.store_id = :storeId)
                  AND (
                    c.store_id IS NULL
                    OR EXISTS (
                      SELECT 1 FROM identity_store selected_store
                      WHERE selected_store.store_id = c.store_id
                        AND selected_store.organization_id = c.organization_id
                        AND selected_store.status = 'ACTIVE'
                    )
                  )
              )
            )
          )
        ORDER BY m.created_at ASC, m.message_id ASC
    """,
    )
    fun observeMessages(
        conversationId: String,
        accountId: String,
        organizationId: String?,
        storeId: String?,
    ): Flow<List<ChatMessageEntity>>

    @Query(
        """
        SELECT m.* FROM chat_message m
        INNER JOIN chat_conversation c ON c.conversation_id = m.conversation_id
        WHERE c.conversation_id = :conversationId
          AND EXISTS (
            SELECT 1 FROM chat_participant p
            WHERE p.conversation_id = c.conversation_id AND p.account_id = :accountId
          )
          AND (
            c.kind = 'DIRECT'
            OR (
              c.organization_id = :organizationId
              AND (c.store_id IS NULL OR c.store_id = :storeId)
              AND EXISTS (
                SELECT 1
                FROM identity_membership membership
                INNER JOIN identity_organization organization
                  ON organization.organization_id = membership.organization_id
                INNER JOIN identity_account account
                  ON account.account_id = membership.account_id
                WHERE membership.account_id = :accountId
                  AND membership.organization_id = c.organization_id
                  AND membership.status = 'ACTIVE'
                  AND organization.status = 'ACTIVE'
                  AND account.status = 'ACTIVE'
                  AND (c.store_id IS NULL OR membership.store_id IS NULL OR membership.store_id = :storeId)
                  AND (
                    c.store_id IS NULL
                    OR EXISTS (
                      SELECT 1 FROM identity_store selected_store
                      WHERE selected_store.store_id = c.store_id
                        AND selected_store.organization_id = c.organization_id
                        AND selected_store.status = 'ACTIVE'
                    )
                  )
              )
            )
          )
          AND (:beforeCreatedAt IS NULL OR m.created_at < :beforeCreatedAt)
        ORDER BY m.created_at DESC, m.message_id DESC
        LIMIT :limit
    """,
    )
    suspend fun messages(
        conversationId: String,
        accountId: String,
        organizationId: String?,
        storeId: String?,
        beforeCreatedAt: Long?,
        limit: Int,
    ): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_message WHERE message_id = :messageId LIMIT 1")
    suspend fun message(messageId: String): ChatMessageEntity?

    @Query(
        "SELECT * FROM chat_message WHERE sender_account_id = :accountId AND delivery_state IN ('PENDING', 'FAILED') ORDER BY created_at ASC",
    )
    suspend fun pendingMessages(accountId: String): List<ChatMessageEntity>

    @androidx.room.Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateMessage(value: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertConversation(value: ChatConversationEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertParticipants(values: List<ChatParticipantEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(value: ChatMessageEntity): Long

    @Query(
        "UPDATE chat_conversation SET updated_at = MAX(updated_at, :updatedAt) WHERE conversation_id = :conversationId",
    )
    suspend fun updateConversationTimestamp(
        conversationId: String,
        updatedAt: Long,
    )
}
