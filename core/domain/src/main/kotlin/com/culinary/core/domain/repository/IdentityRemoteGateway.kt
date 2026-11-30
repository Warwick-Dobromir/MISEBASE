package com.culinary.core.domain.repository

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.EmployeeDirectoryEntry
import com.culinary.core.domain.model.EmployeeInvitation
import com.culinary.core.domain.model.InvitationId
import com.culinary.core.domain.model.MembershipId
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.RoleId
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.model.RemoteIdentitySession

/**
 * Provider-neutral hosted identity contract. A concrete adapter is intentionally not supplied
 * until the hosted provider and its server API are selected; local code must not emulate users.
 */
interface IdentityRemoteGateway {
    suspend fun initializeOrganization(
        organizationName: String,
        administratorDisplayName: String,
        loginIdentifier: String,
        secret: String,
        initialStoreName: String,
    ): Outcome<RemoteIdentitySession>

    suspend fun signIn(loginIdentifier: String, secret: String, deviceId: String): Outcome<RemoteIdentitySession>
    suspend fun refreshSession(refreshToken: String, deviceId: String): Outcome<RemoteIdentitySession>
    suspend fun signOut(serverSessionId: String): Outcome<Unit>

    suspend fun createInvitation(
        organizationId: OrganizationId,
        storeId: StoreId?,
        inviteeAddress: String,
        roleIds: Set<RoleId>,
        expiresAt: Long,
    ): Outcome<EmployeeInvitation>

    suspend fun acceptInvitation(invitationToken: String, displayName: String): Outcome<RemoteIdentitySession>
    suspend fun revokeInvitation(invitationId: InvitationId): Outcome<Unit>
    suspend fun listEmployees(organizationId: OrganizationId, storeId: StoreId?): Outcome<List<EmployeeDirectoryEntry>>
    suspend fun updateMembershipRoles(membershipId: MembershipId, roleIds: Set<RoleId>): Outcome<Unit>
    suspend fun setMembershipStatus(membershipId: MembershipId, status: MembershipStatus): Outcome<Unit>
    suspend fun updateProfile(displayName: String, avatarUrl: String?): Outcome<IdentitySnapshot>
    suspend fun refreshAuthorization(): Outcome<IdentitySnapshot>
}
