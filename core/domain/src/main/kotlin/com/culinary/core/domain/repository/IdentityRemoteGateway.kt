package com.culinary.core.domain.repository

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.EmployeeDirectoryEntry
import com.culinary.core.domain.model.EmployeeInvitation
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
        organizationId: String,
        storeId: String?,
        inviteeAddress: String,
        roleIds: Set<String>,
        expiresAt: Long,
    ): Outcome<EmployeeInvitation>

    suspend fun acceptInvitation(invitationToken: String, displayName: String): Outcome<RemoteIdentitySession>
    suspend fun revokeInvitation(invitationId: String): Outcome<Unit>
    suspend fun listEmployees(organizationId: String, storeId: String?): Outcome<List<EmployeeDirectoryEntry>>
    suspend fun updateMembershipRoles(membershipId: String, roleIds: Set<String>): Outcome<Unit>
    suspend fun setMembershipStatus(membershipId: String, status: String): Outcome<Unit>
    suspend fun refreshAuthorization(): Outcome<IdentitySnapshot>
}
