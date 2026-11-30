package com.culinary.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChatModelsTest {
    @Test
    fun directConversationIsGlobalAndContainsExactlyTwoAccounts() {
        val conversation = ChatConversation(
            id = ConversationId("direct-1"),
            kind = ConversationKind.DIRECT,
            title = null,
            participantAccountIds = setOf(AccountId("account-a"), AccountId("account-b")),
            createdBy = AccountId("account-a"),
            createdAt = 1,
            updatedAt = 1,
        )

        assertThat(conversation.organizationId).isNull()
        assertThat(conversation.storeId).isNull()
        assertThat(conversation.participantAccountIds).hasSize(2)
    }

    @Test
    fun groupConversationRequiresOrganizationScope() {
        val conversation = ChatConversation(
            id = ConversationId("group-1"),
            kind = ConversationKind.WORKSPACE_GROUP,
            title = "Kitchen Team",
            participantAccountIds = setOf(AccountId("account-a"), AccountId("account-b")),
            organizationId = OrganizationId("org-1"),
            storeId = StoreId("store-1"),
            createdBy = AccountId("account-a"),
            createdAt = 1,
            updatedAt = 1,
        )

        assertThat(conversation.organizationId?.value).isEqualTo("org-1")
        assertThat(conversation.storeId?.value).isEqualTo("store-1")
    }

    @Test
    fun messageUsesStableClientIdAndDistinctDeliveryStates() {
        val message = ChatMessage(
            id = MessageId("client-generated-uuid"),
            conversationId = ConversationId("direct-1"),
            senderAccountId = AccountId("account-a"),
            body = "Ready for service",
            createdAt = 10,
            state = MessageDeliveryState.PENDING,
        )

        assertThat(message.id.value).isEqualTo("client-generated-uuid")
        assertThat(MessageDeliveryState.values().map { it.name }).containsExactly(
            "PENDING", "SENT", "DELIVERED", "READ", "FAILED",
        ).inOrder()
    }

    @Test(expected = IllegalArgumentException::class)
    fun directConversationCannotBeBoundToAStore() {
        ChatConversation(
            id = ConversationId("invalid"),
            kind = ConversationKind.DIRECT,
            title = null,
            participantAccountIds = setOf(AccountId("account-a"), AccountId("account-b")),
            organizationId = OrganizationId("org-1"),
            createdBy = AccountId("account-a"),
            createdAt = 1,
            updatedAt = 1,
        )
    }
}
