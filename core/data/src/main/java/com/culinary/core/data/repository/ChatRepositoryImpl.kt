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
import com.culinary.core.domain.model.ChatPerson
import com.culinary.core.domain.model.ChatSearchResult
import com.culinary.core.domain.model.ConversationId
import com.culinary.core.domain.model.ConversationKind
import com.culinary.core.domain.model.MessageDeliveryState
import com.culinary.core.domain.model.MessageId
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.platform.CredentialVault
import com.culinary.core.domain.repository.ChatRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject

/**
 * Durable local chat cache and outbox.
 * Network delivery is intentionally not simulated: only a configured server adapter may
 * advance a message beyond PENDING.
 */
class ChatRepositoryImpl
    @Inject
    constructor(
        private val database: CulinaryDatabase,
        private val dao: ChatDao,
        private val identityDao: IdentityDao,
        private val clock: Clock,
        private val vault: CredentialVault,
    ) : ChatRepository {
        override suspend fun refreshConversations(
            accountId: String,
            organizationId: String?,
            storeId: String?,
        ): Outcome<Int> =
            runCatching {
                val token = vault.accessToken() ?: error("请先登录")
                val rows =
                    rpcArray(
                        "list_chat_conversations",
                        JSONObject()
                            .put("p_organization_id", organizationId ?: JSONObject.NULL)
                            .put("p_store_id", storeId ?: JSONObject.NULL)
                            .put("p_limit", 200),
                        token,
                    )
                database.withTransaction {
                    rows.forEach { row ->
                        val members = row.optJSONArray("participantAccountIds") ?: JSONArray()
                        val ids = (0 until members.length()).map { members.getString(it) }
                        val conversation =
                            ChatConversation(
                                id = ConversationId(row.getString("id")),
                                kind = ConversationKind.valueOf(row.getString("kind")),
                                title = row.nullString("title"),
                                participantAccountIds = ids.map(::AccountId).toSet(),
                                organizationId = row.nullString("organizationId")?.let(::OrganizationId),
                                storeId = row.nullString("storeId")?.let(::StoreId),
                                createdBy = AccountId(row.getString("createdBy")),
                                createdAt = row.getLong("createdAt"),
                                updatedAt = row.getLong("updatedAt"),
                            )
                        dao.insertConversation(conversation.toEntity())
                        dao.insertParticipants(
                            ids.map { id ->
                                ChatParticipantEntity(conversation.id.value, id, conversation.createdAt)
                            },
                        )
                    }
                }
                Outcome.Success(rows.size)
            }.getOrElse { error ->
                Outcome.Failure(
                    CulinaryError.Data(error.message ?: "会话列表同步失败", ErrorCode.DB_001, retryable = true, cause = error),
                )
            }

        override suspend fun searchMessages(
            organizationId: String,
            storeId: String?,
            query: String,
        ): Outcome<List<ChatSearchResult>> =
            runCatching {
                val rows =
                    rpcArray(
                        "search_chat_messages",
                        JSONObject()
                            .put("p_organization_id", organizationId)
                            .put("p_store_id", storeId ?: JSONObject.NULL)
                            .put("p_query", query.trim())
                            .put("p_limit", 100),
                        vault.accessToken() ?: error("请先登录"),
                    )
                Outcome.Success(
                    rows.map { row ->
                        ChatSearchResult(
                            messageId = MessageId(row.getString("id")),
                            conversationId = ConversationId(row.getString("conversationId")),
                            senderAccountId = AccountId(row.getString("senderAccountId")),
                            body = row.getString("body"),
                            createdAt = row.getLong("createdAt"),
                            conversationTitle = row.nullString("conversationTitle"),
                        )
                    },
                )
            }.getOrElse { error ->
                Outcome.Failure(
                    CulinaryError.Data(error.message ?: "消息搜索失败", ErrorCode.DB_001, retryable = true, cause = error),
                )
            }

        override suspend fun searchPeople(
            organizationId: String,
            storeId: String?,
            query: String,
        ): Outcome<List<ChatPerson>> =
            runCatching {
                val rows =
                    rpcArray(
                        "search_chat_people",
                        JSONObject()
                            .put("p_organization_id", organizationId)
                            .put("p_store_id", storeId ?: JSONObject.NULL)
                            .put("p_query", query.trim()),
                        vault.accessToken() ?: error("请先登录"),
                    )
                Outcome.Success(
                    rows.map { row ->
                        val roles = row.optJSONArray("roles") ?: JSONArray()
                        ChatPerson(
                            accountId = AccountId(row.getString("accountId")),
                            displayName = row.getString("displayName"),
                            avatarUrl = row.nullString("avatarUrl"),
                            roles = (0 until roles.length()).map { roles.getString(it) },
                        )
                    },
                )
            }.getOrElse { error ->
                Outcome.Failure(
                    CulinaryError.Data(error.message ?: "员工搜索失败", ErrorCode.DB_001, retryable = true, cause = error),
                )
            }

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
            dao
                .observeMessages(conversationId.value, accountId, organizationId, storeId)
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
            return dao
                .messages(conversationId.value, accountId, organizationId, storeId, beforeCreatedAt, limit)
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
                    val session =
                        identityDao.activeSession() ?: return@withTransaction Outcome.Failure(
                            CulinaryError.Data("登录会话已失效", ErrorCode.CHAT_001, retryable = false),
                        )
                    val access =
                        vault.accessToken() ?: return@withTransaction Outcome.Failure(
                            CulinaryError.Data("登录凭据不存在，请重新登录", ErrorCode.CHAT_001, retryable = false),
                        )
                    val server =
                        rpc(
                            "create_chat_conversation",
                            JSONObject()
                                .put("p_kind", conversation.kind.name)
                                .put("p_title", conversation.title ?: JSONObject.NULL)
                                .put(
                                    "p_participant_ids",
                                    JSONArray(
                                        conversation.participantAccountIds
                                            .filterNot { it == conversation.createdBy }
                                            .map { it.value },
                                    ),
                                ).put("p_organization_id", session.organizationId ?: JSONObject.NULL)
                                .put("p_store_id", session.storeId ?: JSONObject.NULL),
                            access,
                        )
                    val canonical = conversation.copy(id = ConversationId(server.getString("id")))
                    val entity = canonical.toEntity()
                    val existing =
                        entity.directKey?.let { dao.directConversation(it) }
                            ?: dao.conversation(canonical.id.value)?.conversation
                    if (existing != null) {
                        val existingParticipants =
                            dao
                                .conversation(existing.conversationId)
                                ?.participants
                                ?.map { it.accountId }
                                ?.toSet()
                                .orEmpty()
                        val requestedParticipants = conversation.participantAccountIds.map { it.value }.toSet()
                        val sameDirectIdentity =
                            conversation.kind == ConversationKind.DIRECT &&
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
                                conversationId = canonical.id.value,
                                accountId = participant.value,
                                joinedAt = conversation.createdAt,
                            )
                        },
                    )
                    Outcome.Success(canonical)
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
                    val conversation =
                        dao.conversation(message.conversationId.value)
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
                        val samePayload =
                            existing.conversationId == message.conversationId.value &&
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
            runCatching {
                val token = vault.accessToken() ?: error("请先登录")
                val accountId = identityDao.activeSession()?.accountId ?: error("请先登录")
                val pending = dao.pendingMessages(accountId)
                var sent = 0
                pending.forEach { message ->
                    val response =
                        rpc(
                            "send_chat_message",
                            JSONObject()
                                .put("p_conversation_id", message.conversationId)
                                .put("p_client_message_id", message.messageId)
                                .put("p_body", message.body),
                            token,
                        )
                    val sentAt = response.optLong("createdAt", clock.now().toEpochMilli())
                    dao.updateMessage(
                        message.copy(
                            deliveryState = MessageDeliveryState.SENT.name,
                            serverMessageId = response.optString("id"),
                            sentAt = sentAt,
                            failureCode = null,
                        ),
                    )
                    dao.updateConversationTimestamp(message.conversationId, sentAt)
                    sent++
                }
                Outcome.Success(sent)
            }.getOrElse { error ->
                Outcome.Failure(
                    CulinaryError.Data(
                        error.message ?: "消息同步失败，已保留在待发送队列",
                        ErrorCode.DB_001,
                        retryable = true,
                        cause = error,
                    ),
                )
            }

        override suspend fun refreshConversation(conversationId: ConversationId): Outcome<Unit> =
            runCatching {
                val token = vault.accessToken() ?: error("请先登录")
                val rows =
                    rpcArray(
                        "list_chat_messages",
                        JSONObject()
                            .put("p_conversation_id", conversationId.value)
                            .put("p_before", JSONObject.NULL)
                            .put("p_limit", 200),
                        token,
                    )
                rows.forEach { row ->
                    val clientId = row.optString("clientMessageId").takeIf { it.isNotBlank() } ?: row.getString("id")
                    val createdAt = row.getLong("createdAt")
                    dao.updateMessage(
                        ChatMessageEntity(
                            messageId = clientId,
                            conversationId = row.getString("conversationId"),
                            senderAccountId = row.getString("senderAccountId"),
                            body = row.getString("body"),
                            createdAt = createdAt,
                            deliveryState = row.optString("state", "DELIVERED"),
                            serverMessageId = row.getString("id"),
                            sentAt = createdAt,
                            deliveredAt = if (row.optString("state") == "DELIVERED") createdAt else null,
                            readAt = if (row.optString("state") == "READ") createdAt else null,
                            failureCode = null,
                        ),
                    )
                }
                Outcome.Success(Unit)
            }.getOrElse { error ->
                Outcome.Failure(
                    CulinaryError.Data(error.message ?: "消息同步失败", ErrorCode.DB_001, retryable = true, cause = error),
                )
            }

        override suspend fun markConversationRead(conversationId: ConversationId): Outcome<Unit> =
            runCatching {
                rpc(
                    "mark_chat_conversation_read",
                    JSONObject().put("p_conversation_id", conversationId.value),
                    vault.accessToken() ?: error("请先登录"),
                )
                Outcome.Success(Unit)
            }.getOrElse { error ->
                Outcome.Failure(
                    CulinaryError.Data(error.message ?: "已读状态同步失败", ErrorCode.DB_001, retryable = true, cause = error),
                )
            }

        override suspend fun findMessage(messageId: MessageId): ChatMessage? = dao.message(messageId.value)?.toDomain()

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
            ) {
                return false
            }
            val account = identityDao.account(accountId) ?: return false
            if (account.status != "ACTIVE") return false
            return if (storeId == null) {
                identityDao.hasActiveOrganizationMembership(accountId, organizationId)
            } else {
                identityDao.hasActiveMembership(accountId, organizationId, storeId)
            }
        }

        private fun JSONObject.nullString(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

        private suspend fun rpc(
            name: String,
            body: JSONObject,
            token: String,
        ): JSONObject = request(name, body, token) as? JSONObject ?: JSONObject()

        private suspend fun rpcArray(
            name: String,
            body: JSONObject,
            token: String,
        ): List<JSONObject> {
            val array = request(name, body, token) as? JSONArray ?: JSONArray()
            return (0 until array.length()).map { array.getJSONObject(it) }
        }

        private suspend fun request(
            name: String,
            body: JSONObject,
            token: String,
        ): Any =
            withContext(Dispatchers.IO) {
                val connection =
                    (URL("$PROJECT_URL/rest/v1/rpc/$name").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 20000
                        doOutput = true
                        setRequestProperty("apikey", PUBLISHABLE_KEY)
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                    }
                try {
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val payload = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        val detail =
                            runCatching {
                                val json = JSONObject(payload)
                                json
                                    .optString(
                                        "message",
                                    ).ifBlank { json.optString("details").ifBlank { json.optString("error") } }
                            }.getOrDefault("")
                        error(detail.ifBlank { "通讯服务请求失败（HTTP $status）" })
                    }
                    if (payload.isBlank()) {
                        JSONObject()
                    } else if (payload.trimStart().startsWith("[")) {
                        JSONArray(payload)
                    } else {
                        JSONObject(payload)
                    }
                } finally {
                    connection.disconnect()
                }
            }

        private companion object {
            const val PROJECT_URL = "https://ugixnlvkisfpngucvilr.supabase.co"
            const val PUBLISHABLE_KEY = "sb_publishable_urouB0mcRoBvmBHLJlgJRw_mjswgydI"
        }
    }

private fun ChatConversation.toEntity(): ChatConversationEntity {
    val directKey =
        if (kind == ConversationKind.DIRECT) {
            participantAccountIds
                .map { it.value }
                .sorted()
                .joinToString("|")
                .sha256()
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
    MessageDigest
        .getInstance("SHA-256")
        .digest(toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
