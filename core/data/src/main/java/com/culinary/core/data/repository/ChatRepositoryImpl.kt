package com.culinary.core.data.repository

import androidx.room.withTransaction
import com.culinary.core.common.Clock
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.ErrorCode
import com.culinary.core.common.Outcome
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.dao.ChatDao
import com.culinary.core.database.dao.IdentityDao
import com.culinary.core.database.entity.ChatConversationEntity
import com.culinary.core.database.entity.ChatConversationWithParticipants
import com.culinary.core.database.entity.ChatMessageEntity
import com.culinary.core.database.entity.ChatParticipantEntity
import com.culinary.core.domain.model.AccountId
import com.culinary.core.domain.model.ChatConversation
import com.culinary.core.domain.model.ChatMessage
import com.culinary.core.domain.model.ConversationId
import com.culinary.core.domain.model.ConversationKind
import com.culinary.core.domain.model.MessageDeliveryState
import com.culinary.core.domain.model.MessageId
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.repository.ChatRepository
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Durable local chat cache and outbox.
 * Network delivery is intentionally not simulated: only a configured server adapter may
 * advance a message beyond PENDING.
 */
class ChatRepositoryImpl @Inject constructor(
    private val database: CulinaryDatabase,
    private val dao: ChatDao,
    private val identityDao: IdentityDao,
    private val clock: Clock,
) : ChatRepository {
    override fun observeConversations(
        accountId: String,
        organizationId: String?,
        storeId: String?,
    ): Flow<List<ChatConversation>> =
        dao.observeConversations(accountId, organizationId, storeId).map { rows ->
            rows.map { it.toDomain() }
        }

    override fun observeMessages(
        conversationId: ConversationId,
        accountId: String,
        organizationId: String?,
        storeId: String?,
    ): Flow<List<ChatMessage>> =
        dao.observeMessages(conversationId.value, accountId, organizationId, storeId)
            .map { rows -> rows.map { it.toDomain() } }

    override suspend fun getCachedMessages(
        conversationId: ConversationId,
        accountId: String,
        organizationId: String?,
        storeId: String?,
        beforeCreatedAt: Long?,
        limit: Int,
    ): List<ChatMessage> {
        require(limit in 1..200)
        return dao.messages(conversationId.value, accountId, organizationId, storeId, beforeCreatedAt, limit)
            .asReversed()
            .map { it.toDomain() }
    }

    override suspend fun createConversation(conversation: ChatConversation): Outcome<ChatConversation> =
        runCatching {
            database.withTransaction {
                if (!hasCurrentAccount(conversation.createdBy.value)) {
                    return@withTransaction Outcome.Failure(
                        CulinaryError.Data("当前账号无权创建会话", ErrorCode.CHAT_001, retryable = false),
                    )
                }
                if (conversation.kind == ConversationKind.WORKSPACE_GROUP &&
                    !hasWorkspaceAccess(
                        conversation.createdBy.value,
                        conversation.organizationId?.value,
                        conversation.storeId?.value,
                    )
                ) {
                    return@withTransaction Outcome.Failure(
                        CulinaryError.Data("当前账号已无权访问该组织或门店", ErrorCode.CHAT_001, retryable = false),
                    )
                }
                val entity = conversation.toEntity()
                val existing = entity.directKey?.let { dao.directConversation(it) }
                    ?: dao.conversation(conversation.id.value)?.conversation
                if (existing != null) {
                    val existingParticipants = dao.conversation(existing.conversationId)
                        ?.participants?.map { it.accountId }?.toSet().orEmpty()
                    val requestedParticipants = conversation.participantAccountIds.map { it.value }.toSet()
                    val sameDirectIdentity = conversation.kind == ConversationKind.DIRECT &&
                        existing.directKey == entity.directKey &&
                        existingParticipants == requestedParticipants
                    if (sameDirectIdentity) {
                        return@withTransaction Outcome.Success(existing.toDomain(existingParticipants))
                    }
                    if (existing != entity || existingParticipants != requestedParticipants) {
                        return@withTransaction Outcome.Failure(
                            CulinaryError.Conflict(entity = "chat_conversation"),
                        )
                    }
                    return@withTransaction Outcome.Success(existing.toDomain(existingParticipants))
                }
                dao.insertConversation(entity)
                dao.insertParticipants(
                    conversation.participantAccountIds.map { participant ->
                        ChatParticipantEntity(
                            conversationId = conversation.id.value,
                            accountId = participant.value,
                            joinedAt = conversation.createdAt,
                        )
                    },
                )
                Outcome.Success(conversation)
            }
        }.getOrElse { error ->
            Outcome.Failure(CulinaryError.Data("无法保存会话", ErrorCode.DB_001, cause = error))
        }

    override suspend fun enqueueMessage(message: ChatMessage): Outcome<ChatMessage> {
        if (message.state != MessageDeliveryState.PENDING) {
            return Outcome.Failure(
                CulinaryError.Data(
                    message = "本地新消息必须先进入待发送状态",
                    code = ErrorCode.CHAT_001,
                    retryable = false,
                ),
            )
        }
        return runCatching {
            database.withTransaction {
                if (!hasCurrentAccount(message.senderAccountId.value)) {
                    return@withTransaction Outcome.Failure(
                        CulinaryError.Data("当前账号未通过身份校验，消息未入队", ErrorCode.CHAT_001, retryable = false),
                    )
                }
                val conversation = dao.conversation(message.conversationId.value)
                    ?: return@withTransaction Outcome.Failure(
                        CulinaryError.NotFound("chat_conversation", message.conversationId.value),
                    )
                if (conversation.participants.none { it.accountId == message.senderAccountId.value }) {
                    return@withTransaction Outcome.Failure(
                        CulinaryError.Data(
                            message = "发送者不是该会话成员",
                            code = ErrorCode.CHAT_001,
                            retryable = false,
                        ),
                    )
                }
                if (conversation.conversation.kind == ConversationKind.WORKSPACE_GROUP.name &&
                    !hasWorkspaceAccess(
                        message.senderAccountId.value,
                        conversation.conversation.organizationId,
                        conversation.conversation.storeId,
                    )
                ) {
                    return@withTransaction Outcome.Failure(
                        CulinaryError.Data("该账号已不属于当前工作空间，消息未入队", ErrorCode.CHAT_001, retryable = false),
                    )
                }
                val existing = dao.message(message.id.value)
                if (existing != null) {
                    val samePayload = existing.conversationId == message.conversationId.value &&
                        existing.senderAccountId == message.senderAccountId.value &&
                        existing.body == message.body &&
                        existing.createdAt == message.createdAt
                    return@withTransaction if (samePayload) {
                        Outcome.Success(existing.toDomain())
                    } else {
                        Outcome.Failure(CulinaryError.Conflict(entity = "chat_message"))
                    }
                }
                dao.insertMessage(message.toEntity())
                dao.updateConversationTimestamp(message.conversationId.value, message.createdAt)
                Outcome.Success(message)
            }
        }.getOrElse { error ->
            Outcome.Failure(CulinaryError.Data("无法将消息写入本地待发送队列", ErrorCode.DB_001, cause = error))
        }
    }

    override suspend fun retryPendingMessages(): Outcome<Int> =
        if (dao.pendingMessageCount() == 0) Outcome.Success(0) else transportUnavailable()

    override suspend fun refreshConversation(conversationId: ConversationId): Outcome<Unit> =
        transportUnavailable()

    override suspend fun markConversationRead(conversationId: ConversationId): Outcome<Unit> =
        transportUnavailable()

    override suspend fun findMessage(messageId: MessageId): ChatMessage? =
        dao.message(messageId.value)?.toDomain()

    private suspend fun hasCurrentAccount(accountId: String): Boolean {
        val session = identityDao.activeSession() ?: return false
        val account = identityDao.account(accountId) ?: return false
        return session.accountId == accountId && account.status == "ACTIVE"
    }

    private suspend fun hasWorkspaceAccess(
        accountId: String,
        organizationId: String?,
        storeId: String?,
    ): Boolean {
        if (organizationId.isNullOrBlank()) return false
        val session = identityDao.activeSession() ?: return false
        val now = clock.now().toEpochMilli()
        if (session.accountId != accountId ||
            session.organizationId != organizationId ||
            (storeId != null && session.storeId != storeId) ||
            now < session.lastVerifiedAt ||
            now >= session.leaseExpiresAt
        ) return false
        val account = identityDao.account(accountId) ?: return false
        if (account.status != "ACTIVE") return false
        return if (storeId == null) {
            identityDao.hasActiveOrganizationMembership(accountId, organizationId)
        } else {
            identityDao.hasActiveMembership(accountId, organizationId, storeId)
        }
    }

    private fun transportUnavailable(): Outcome.Failure =
        Outcome.Failure(
            CulinaryError.Data(
                message = "聊天网络服务尚未配置；本地消息和历史记录会保留，不会伪装成已发送。",
                code = ErrorCode.CHAT_001,
                retryable = false,
            ),
        )
}

private fun ChatConversation.toEntity(): ChatConversationEntity {
    val directKey = if (kind == ConversationKind.DIRECT) {
        participantAccountIds.map { it.value }.sorted().joinToString("|").sha256()
    } else {
        null
    }
    return ChatConversationEntity(
        conversationId = id.value,
        kind = kind.name,
        title = title,
        organizationId = organizationId?.value,
        storeId = storeId?.value,
        createdByAccountId = createdBy.value,
        createdAt = createdAt,
        updatedAt = updatedAt,
        directKey = directKey,
    )
}

private fun ChatConversationWithParticipants.toDomain(): ChatConversation =
    conversation.toDomain(participants.map { it.accountId }.toSet())

private fun ChatConversationEntity.toDomain(participantIds: Set<String>): ChatConversation =
    ChatConversation(
        id = ConversationId(conversationId),
        kind = ConversationKind.valueOf(kind),
        title = title,
        participantAccountIds = participantIds.map { AccountId(it) }.toSet(),
        organizationId = organizationId?.let { OrganizationId(it) },
        storeId = storeId?.let { StoreId(it) },
        createdBy = AccountId(createdByAccountId),
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

private fun ChatMessage.toEntity() =
    ChatMessageEntity(
        messageId = id.value,
        conversationId = conversationId.value,
        senderAccountId = senderAccountId.value,
        body = body,
        createdAt = createdAt,
        deliveryState = state.name,
        serverMessageId = serverMessageId,
        sentAt = sentAt,
        deliveredAt = deliveredAt,
        readAt = readAt,
        failureCode = failureCode,
    )

private fun ChatMessageEntity.toDomain() =
    ChatMessage(
        id = MessageId(messageId),
        conversationId = ConversationId(conversationId),
        senderAccountId = AccountId(senderAccountId),
        body = body,
        createdAt = createdAt,
        state = MessageDeliveryState.valueOf(deliveryState),
        serverMessageId = serverMessageId,
        sentAt = sentAt,
        deliveredAt = deliveredAt,
        readAt = readAt,
        failureCode = failureCode,
    )

private fun String.sha256(): String =
    MessageDigest.getInstance("SHA-256")
        .digest(toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
