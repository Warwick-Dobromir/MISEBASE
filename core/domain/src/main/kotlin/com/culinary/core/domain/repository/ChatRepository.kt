package com.culinary.core.domain.repository

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.ChatConversation
import com.culinary.core.domain.model.ChatMessage
import com.culinary.core.domain.model.ChatPerson
import com.culinary.core.domain.model.ChatSearchResult
import com.culinary.core.domain.model.ConversationId
import com.culinary.core.domain.model.MessageId
import kotlinx.coroutines.flow.Flow

/**
 * Conversation/message port. Implementations cache history locally and enqueue offline sends.
 * Server authorization and delivery/read receipts remain authoritative.
 */
interface ChatRepository {
    suspend fun createConversation(conversation: ChatConversation): Outcome<ChatConversation>
    suspend fun refreshConversations(accountId: String, organizationId: String?, storeId: String?): Outcome<Int>
    suspend fun searchPeople(organizationId: String, storeId: String?, query: String): Outcome<List<ChatPerson>>
    suspend fun searchMessages(organizationId: String, storeId: String?, query: String): Outcome<List<ChatSearchResult>>
    fun observeConversations(accountId: String, organizationId: String?, storeId: String?): Flow<List<ChatConversation>>
    fun observeMessages(conversationId: ConversationId, accountId: String, organizationId: String?, storeId: String?): Flow<List<ChatMessage>>
    suspend fun getCachedMessages(conversationId: ConversationId, accountId: String, organizationId: String?, storeId: String?, beforeCreatedAt: Long? = null, limit: Int = 50): List<ChatMessage>
    suspend fun enqueueMessage(message: ChatMessage): Outcome<ChatMessage>
    suspend fun retryPendingMessages(): Outcome<Int>
    suspend fun refreshConversation(conversationId: ConversationId): Outcome<Unit>
    suspend fun markConversationRead(conversationId: ConversationId): Outcome<Unit>
    suspend fun findMessage(messageId: MessageId): ChatMessage?
}
