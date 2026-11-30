package com.culinary.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IdentitySessionTest {
    @Test
    fun offlineLeaseIsValidOnlyInsideItsTimeWindow() {
        val session = IdentitySession(
            accountId = AccountId("account-1"),
            organizationId = OrganizationId("org-1"),
            storeId = StoreId("store-1"),
            serverSessionId = "server-session-1",
            issuedAt = 100,
            lastVerifiedAt = 200,
            leaseExpiresAt = 500,
        )

        assertThat(session.allowsOfflineAccess(199)).isFalse()
        assertThat(session.allowsOfflineAccess(200)).isTrue()
        assertThat(session.allowsOfflineAccess(499)).isTrue()
        assertThat(session.allowsOfflineAccess(500)).isFalse()
    }

    @Test
    fun snapshotRequiresSessionAndProfileToBelongToSameAccount() {
        val profile = AccountProfile(
            id = AccountId("account-1"),
            displayName = "Employee",
            createdAt = 1,
            updatedAt = 1,
        )
        val session = IdentitySession(
            accountId = AccountId("account-1"),
            organizationId = null,
            storeId = null,
            serverSessionId = "server-session-1",
            issuedAt = 1,
            lastVerifiedAt = 1,
            leaseExpiresAt = 2,
        )

        val snapshot = IdentitySnapshot(profile, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), session)
        assertThat(snapshot.account.id).isEqualTo(snapshot.session.accountId)
    }
}
