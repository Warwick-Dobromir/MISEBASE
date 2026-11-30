package com.culinary.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "chat_conversation",
    indices = [
        Index(value = ["kind"]),
        Index(value = ["organization_id", "store_id"]),
        Index(value = ["updated_at"]),
        Index(value = ["direct_key"], unique = true),
    ],
)
data class ChatConversationEntity(
    @PrimaryKey
    @ColumnInfo(name = "conversation_id")
    val conversationId: String,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "title")
    val title: String?,
    @ColumnInfo(name = "organization_id")
    val organizationId: String?,
    @ColumnInfo(name = "store_id")
    val storeId: String?,
    @ColumnInfo(name = "created_by_account_id")
    val createdByAccountId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "direct_key")
    val directKey: String?,
)

@Entity(
    tableName = "chat_participant",
    primaryKeys = ["conversation_id", "account_id"],
    foreignKeys = [
        ForeignKey(
            entity = ChatConversationEntity::class,
            parentColumns = ["conversation_id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["account_id"])],
)
data class ChatParticipantEntity(
    @ColumnInfo(name = "conversation_id")
    val conversationId: String,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "joined_at")
    val joinedAt: Long,
)

@Entity(
    tableName = "chat_message",
    foreignKeys = [
        ForeignKey(
            entity = ChatConversationEntity::class,
            parentColumns = ["conversation_id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["conversation_id", "created_at"]),
        Index(value = ["delivery_state", "created_at"]),
        Index(value = ["server_message_id"], unique = true),
    ],
)
data class ChatMessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "message_id")
    val messageId: String,
    @ColumnInfo(name = "conversation_id")
    val conversationId: String,
    @ColumnInfo(name = "sender_account_id")
    val senderAccountId: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "delivery_state")
    val deliveryState: String,
    @ColumnInfo(name = "server_message_id")
    val serverMessageId: String?,
    @ColumnInfo(name = "sent_at")
    val sentAt: Long?,
    @ColumnInfo(name = "delivered_at")
    val deliveredAt: Long?,
    @ColumnInfo(name = "read_at")
    val readAt: Long?,
    @ColumnInfo(name = "failure_code")
    val failureCode: String?,
)

data class ChatConversationWithParticipants(
    @Embedded
    val conversation: ChatConversationEntity,
    @Relation(
        parentColumn = "conversation_id",
        entityColumn = "conversation_id",
    )
    val participants: List<ChatParticipantEntity>,
)
