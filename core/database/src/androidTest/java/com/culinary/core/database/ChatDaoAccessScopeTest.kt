package com.culinary.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.culinary.core.database.entity.ChatConversationEntity
import com.culinary.core.database.entity.ChatMessageEntity
import com.culinary.core.database.entity.ChatParticipantEntity
import com.culinary.core.database.entity.IdentityAccountEntity
import com.culinary.core.database.entity.IdentityMembershipEntity
import com.culinary.core.database.entity.IdentityOrganizationEntity
import com.culinary.core.database.entity.IdentityStoreEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatDaoAccessScopeTest {
    @Test
    fun directChatsRemainGlobalAndWorkspaceHistoryIsHiddenAfterMembershipEnds() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val database =
                Room
                    .inMemoryDatabaseBuilder(context, CulinaryDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()

            try {
                val identityDao = database.identityDao()
                val chatDao = database.chatDao()
                identityDao.putAccount(
                    IdentityAccountEntity(
                        accountId = "account-1",
                        displayName = "Test User",
                        email = null,
                        phone = null,
                        avatarUrl = null,
                        status = "ACTIVE",
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                )
                identityDao.putOrganizations(
                    listOf(
                        IdentityOrganizationEntity("org-a", "Org A", "org-a", "ACTIVE", 1, 1),
                        IdentityOrganizationEntity("org-b", "Org B", "org-b", "ACTIVE", 1, 1),
                    ),
                )
                identityDao.putStores(
                    listOf(
                        IdentityStoreEntity("store-a", "org-a", "Store A", "A", "ACTIVE", 1, 1),
                        IdentityStoreEntity("store-b", "org-a", "Store B", "B", "ACTIVE", 1, 1),
                        IdentityStoreEntity("store-b2", "org-b", "Store B2", "B2", "ACTIVE", 1, 1),
                    ),
                )
                identityDao.putMemberships(
                    listOf(
                        IdentityMembershipEntity(
                            membershipId = "membership-a",
                            accountId = "account-1",
                            organizationId = "org-a",
                            storeId = "store-a",
                            status = "ACTIVE",
                            joinedAt = 1,
                            updatedAt = 1,
                        ),
                    ),
                )

                val conversations =
                    listOf(
                        ChatConversationEntity(
                            "direct",
                            "DIRECT",
                            null,
                            null,
                            null,
                            "account-1",
                            1,
                            1,
                            "direct-key",
                        ),
                        ChatConversationEntity(
                            "org-a-global",
                            "WORKSPACE_GROUP",
                            "Org A",
                            "org-a",
                            null,
                            "account-1",
                            1,
                            1,
                            null,
                        ),
                        ChatConversationEntity(
                            "org-a-store-a",
                            "WORKSPACE_GROUP",
                            "Store A",
                            "org-a",
                            "store-a",
                            "account-1",
                            1,
                            1,
                            null,
                        ),
                        ChatConversationEntity(
                            "org-a-store-b",
                            "WORKSPACE_GROUP",
                            "Store B",
                            "org-a",
                            "store-b",
                            "account-1",
                            1,
                            1,
                            null,
                        ),
                        ChatConversationEntity(
                            "org-b-store-b2",
                            "WORKSPACE_GROUP",
                            "Org B",
                            "org-b",
                            "store-b2",
                            "account-1",
                            1,
                            1,
                            null,
                        ),
                    )
                conversations.forEach { conversation ->
                    chatDao.insertConversation(conversation)
                    chatDao.insertParticipants(
                        listOf(ChatParticipantEntity(conversation.conversationId, "account-1", 1)),
                    )
                }
                chatDao.insertMessage(
                    ChatMessageEntity(
                        messageId = "history-1",
                        conversationId = "org-a-global",
                        senderAccountId = "account-1",
                        body = "保留的历史消息",
                        createdAt = 2,
                        deliveryState = "SENT",
                        serverMessageId = "server-1",
                        sentAt = 2,
                        deliveredAt = null,
                        readAt = null,
                        failureCode = null,
                    ),
                )

                val storeAConversationIds =
                    chatDao
                        .observeConversations("account-1", "org-a", "store-a")
                        .first()
                        .map { it.conversation.conversationId }
                        .toSet()
                assertEquals(setOf("direct", "org-a-global", "org-a-store-a"), storeAConversationIds)

                val storeBConversationIds =
                    chatDao
                        .observeConversations("account-1", "org-a", "store-b")
                        .first()
                        .map { it.conversation.conversationId }
                        .toSet()
                assertEquals(setOf("direct", "org-a-global"), storeBConversationIds)

                val otherOrganizationIds =
                    chatDao
                        .observeConversations("account-1", "org-b", "store-b2")
                        .first()
                        .map { it.conversation.conversationId }
                        .toSet()
                assertEquals(setOf("direct"), otherOrganizationIds)

                identityDao.putMemberships(
                    listOf(
                        IdentityMembershipEntity(
                            membershipId = "membership-a",
                            accountId = "account-1",
                            organizationId = "org-a",
                            storeId = "store-a",
                            status = "LEFT",
                            joinedAt = 1,
                            updatedAt = 3,
                        ),
                    ),
                )

                val afterLeaving =
                    chatDao
                        .observeConversations("account-1", "org-a", "store-a")
                        .first()
                        .map { it.conversation.conversationId }
                        .toSet()
                assertEquals(setOf("direct"), afterLeaving)

                val hiddenGroupMessages =
                    chatDao
                        .observeMessages(
                            conversationId = "org-a-global",
                            accountId = "account-1",
                            organizationId = "org-a",
                            storeId = "store-a",
                        ).first()
                assertTrue(hiddenGroupMessages.isEmpty())
                assertNotNull("Group history remains stored after membership ends", chatDao.message("history-1"))
            } finally {
                database.close()
            }
        }
}
