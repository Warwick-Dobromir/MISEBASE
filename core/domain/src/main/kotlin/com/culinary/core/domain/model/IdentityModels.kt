package com.culinary.core.domain.model

@JvmInline
value class AccountId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class OrganizationId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class StoreId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class MembershipId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class RoleId(val value: String) {
    init { require(value.isNotBlank()) }
}

@JvmInline
value class InvitationId(val value: String) {
    init { require(value.isNotBlank()) }
}

enum class AccountStatus {
    ACTIVE,
    SUSPENDED,
    DELETED,
}

enum class OrganizationStatus {
    ACTIVE,
    SUSPENDED,
    CLOSED,
}

enum class StoreStatus {
    ACTIVE,
    SUSPENDED,
    CLOSED,
}

enum class MembershipStatus {
    INVITED,
    ACTIVE,
    SUSPENDED,
    LEFT,
}

enum class InvitationStatus {
    PENDING,
    ACCEPTED,
    REVOKED,
    EXPIRED,
}

data class AccountProfile(
    val id: AccountId,
    val displayName: String,
    val email: String? = null,
    val phone: String? = null,
    val avatarUrl: String? = null,
    val status: AccountStatus = AccountStatus.ACTIVE,
    val createdAt: Long,
    val updatedAt: Long,
) {
    init {
        require(displayName.isNotBlank())
        require(createdAt >= 0 && updatedAt >= createdAt)
    }
}

data class Organization(
    val id: OrganizationId,
    val name: String,
    val slug: String,
    val status: OrganizationStatus,
    val createdAt: Long,
    val updatedAt: Long,
) {
    init {
        require(name.isNotBlank() && slug.isNotBlank())
    }
}

data class Store(
    val id: StoreId,
    val organizationId: OrganizationId,
    val name: String,
    val code: String,
    val status: StoreStatus,
    val createdAt: Long,
    val updatedAt: Long,
) {
    init {
        require(name.isNotBlank() && code.isNotBlank())
    }
}

data class OrganizationMembership(
    val id: MembershipId,
    val accountId: AccountId,
    val organizationId: OrganizationId,
    val storeId: StoreId?,
    val status: MembershipStatus,
    val joinedAt: Long?,
    val updatedAt: Long,
)

data class OrganizationRole(
    val id: RoleId,
    val organizationId: OrganizationId,
    val storeId: StoreId?,
    val code: String,
    val name: String,
    val active: Boolean,
) {
    init {
        require(code.isNotBlank() && name.isNotBlank())
    }
}

/** A configurable role and its permission grants, returned by role administration RPCs. */
data class RoleDefinition(
    val role: OrganizationRole,
    val permissionCodes: Set<String>,
)

data class PermissionGrant(
    val roleId: RoleId,
    val permissionCode: String,
) {
    init {
        require(permissionCode.isNotBlank())
    }
}

data class MembershipRole(
    val membershipId: MembershipId,
    val roleId: RoleId,
)

/** A directory row is scoped to a membership; the same person may appear in multiple stores. */
data class EmployeeDirectoryEntry(
    val account: AccountProfile,
    val membership: OrganizationMembership,
    val roles: List<OrganizationRole>,
)

data class EmployeeInvitation(
    val id: InvitationId,
    val organizationId: OrganizationId,
    val storeId: StoreId?,
    val inviteeAddress: String,
    val invitedBy: AccountId,
    val status: InvitationStatus,
    val createdAt: Long,
    val expiresAt: Long,
    val acceptedAt: Long? = null,
) {
    init {
        require(inviteeAddress.isNotBlank())
        require(expiresAt > createdAt)
    }
}

/** A bounded offline authorization lease; server-side authorization remains authoritative. */
data class IdentitySession(
    val accountId: AccountId,
    val organizationId: OrganizationId?,
    val storeId: StoreId?,
    val serverSessionId: String,
    val issuedAt: Long,
    val lastVerifiedAt: Long,
    val leaseExpiresAt: Long,
) {
    init {
        require(serverSessionId.isNotBlank())
        require(issuedAt >= 0 && lastVerifiedAt >= issuedAt && leaseExpiresAt >= lastVerifiedAt)
    }
    fun allowsOfflineAccess(nowEpochMillis: Long): Boolean =
        nowEpochMillis >= lastVerifiedAt && nowEpochMillis < leaseExpiresAt
}

/** Atomic server-verified snapshot cached for offline identity display and bounded authorization. */
data class IdentitySnapshot(
    val account: AccountProfile,
    val organizations: List<Organization>,
    val stores: List<Store>,
    val memberships: List<OrganizationMembership>,
    val roles: List<OrganizationRole>,
    val membershipRoles: List<MembershipRole>,
    val permissionGrants: List<PermissionGrant>,
    val invitations: List<EmployeeInvitation>,
    val session: IdentitySession,
) {
    init {
        require(account.id == session.accountId)
    }

    /** Local permission projection for UI gating; server endpoints must still authorize every request. */
    fun permissionsForCurrentWorkspace(nowEpochMillis: Long): Set<String> {
        if (account.status != AccountStatus.ACTIVE) return emptySet()
        if (!session.allowsOfflineAccess(nowEpochMillis)) return emptySet()
        val organizationId = session.organizationId ?: return emptySet()
        if (organizations.none { it.id == organizationId && it.status == OrganizationStatus.ACTIVE }) return emptySet()
        val storeId = session.storeId
        if (
            storeId != null &&
            stores.none {
                it.id == storeId && it.organizationId == organizationId && it.status == StoreStatus.ACTIVE
            }
        ) {
            return emptySet()
        }
        val activeMembershipIds = memberships.asSequence()
            .filter {
                it.accountId == account.id &&
                    it.organizationId == organizationId &&
                    it.status == MembershipStatus.ACTIVE &&
                    (it.storeId == null || it.storeId == storeId)
            }
            .map { it.id }
            .toSet()
        if (activeMembershipIds.isEmpty()) return emptySet()
        val assignedRoleIds = membershipRoles.asSequence()
            .filter { it.membershipId in activeMembershipIds }
            .map { it.roleId }
            .toSet()
        val applicableRoleIds = roles.asSequence()
            .filter {
                it.id in assignedRoleIds &&
                    it.organizationId == organizationId &&
                    it.active &&
                    (it.storeId == null || it.storeId == storeId)
            }
            .map { it.id }
            .toSet()
        return permissionGrants.asSequence()
            .filter { it.roleId in applicableRoleIds }
            .map { it.permissionCode }
            .toSet()
    }

    fun hasPermission(permissionCode: String, nowEpochMillis: Long): Boolean =
        permissionCode in permissionsForCurrentWorkspace(nowEpochMillis)
}

/** Tokens are transient transport data and must only be persisted by CredentialVault. */
data class RemoteIdentitySession(
    val snapshot: IdentitySnapshot,
    val accessToken: String,
    val refreshToken: String,
) {
    init {
        require(accessToken.isNotBlank() && refreshToken.isNotBlank())
    }
}
