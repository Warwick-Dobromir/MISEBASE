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

        val snapshot =
            IdentitySnapshot(
                profile,
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                session,
            )
        assertThat(snapshot.account.id).isEqualTo(snapshot.session.accountId)
    }
    @Test
    fun permissionProjectionUsesOnlyActiveRolesForSelectedWorkspace() {
        val account = AccountProfile(AccountId("account-1"), "Employee", createdAt = 1, updatedAt = 1)
        val organization =
            Organization(
                OrganizationId("org-1"),
                "Restaurant Group",
                "group",
                OrganizationStatus.ACTIVE,
                1,
                1,
            )
        val selectedStore = Store(StoreId("store-1"), organization.id, "Store One", "ONE", StoreStatus.ACTIVE, 1, 1)
        val otherStore = Store(StoreId("store-2"), organization.id, "Store Two", "TWO", StoreStatus.ACTIVE, 1, 1)
        val membership =
            OrganizationMembership(
                MembershipId("membership-1"),
                account.id,
                organization.id,
                selectedStore.id,
                MembershipStatus.ACTIVE,
                1,
                1,
            )
        val selectedRole =
            OrganizationRole(RoleId("role-1"), organization.id, selectedStore.id, "MANAGER", "Manager", true)
        val otherRole = OrganizationRole(RoleId("role-2"), organization.id, otherStore.id, "OTHER", "Other Store", true)
        val snapshot = IdentitySnapshot(
            account = account,
            organizations = listOf(organization),
            stores = listOf(selectedStore, otherStore),
            memberships = listOf(membership),
            roles = listOf(selectedRole, otherRole),
            membershipRoles =
                listOf(
                    MembershipRole(membership.id, selectedRole.id),
                    MembershipRole(membership.id, otherRole.id),
                ),
            permissionGrants = listOf(
                PermissionGrant(selectedRole.id, "inventory.read"),
                PermissionGrant(otherRole.id, "inventory.delete"),
            ),
            invitations = emptyList(),
            session = IdentitySession(account.id, organization.id, selectedStore.id, "server-session", 1, 1, 10),
        )

        assertThat(snapshot.hasPermission("inventory.read", nowEpochMillis = 2)).isTrue()
        assertThat(snapshot.hasPermission("inventory.delete", nowEpochMillis = 2)).isFalse()
        assertThat(snapshot.hasPermission("inventory.read", nowEpochMillis = 10)).isFalse()
    }

}
