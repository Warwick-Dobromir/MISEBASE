package com.culinary.core.domain.model

import java.util.UUID

@JvmInline
value class ConversationId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class MessageId(val value: String) {
    init { require(value.isNotBlank()) }
}

enum class ConversationKind {
    DIRECT,
    WORKSPACE_GROUP,
}

enum class MessageDeliveryState {
    PENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED,
}

/**
 * Direct conversations are global to the two account IDs.
 * Group conversations must be scoped to exactly one organization and may optionally target one store.
 */
data class ChatConversation(
    val id: ConversationId,
    val kind: ConversationKind,
    val title: String?,
    val participantAccountIds: Set<AccountId>,
    val organizationId: OrganizationId? = null,
    val storeId: StoreId? = null,
    val createdBy: AccountId,
    val createdAt: Long,
    val updatedAt: Long,
) {
    init {
        require(participantAccountIds.isNotEmpty())
        require(createdBy in participantAccountIds)
        require(createdAt >= 0 && updatedAt >= createdAt)
        when (kind) {
            ConversationKind.DIRECT -> {
                require(participantAccountIds.size == 2)
                require(organizationId == null && storeId == null)
            }
            ConversationKind.WORKSPACE_GROUP -> {
                require(organizationId != null)
                require(title?.isNotBlank() == true)
            }
        }
        require(storeId == null || organizationId != null)
    }
}

/** Client-generated UUID is the idempotency key for offline retry. */
data class ChatMessage(
    val id: MessageId = MessageId(UUID.randomUUID().toString()),
    val conversationId: ConversationId,
    val senderAccountId: AccountId,
    val body: String,
    val createdAt: Long,
    val state: MessageDeliveryState,
    val serverMessageId: String? = null,
    val sentAt: Long? = null,
    val deliveredAt: Long? = null,
    val readAt: Long? = null,
    val failureCode: String? = null,
) {
    init {
        require(body.isNotBlank())
        require(createdAt >= 0)
        require(serverMessageId == null || serverMessageId.isNotBlank())
        require(state != MessageDeliveryState.SENT || sentAt != null)
        require(state != MessageDeliveryState.DELIVERED || deliveredAt != null)
        require(state != MessageDeliveryState.READ || readAt != null)
    }
}


data class ChatPerson(
    val accountId: AccountId,
    val displayName: String,
    val avatarUrl: String?,
    val roles: List<String>,
)


data class ChatSearchResult(
    val messageId: MessageId,
    val conversationId: ConversationId,
    val senderAccountId: AccountId,
    val body: String,
    val createdAt: Long,
    val conversationTitle: String?,
)
