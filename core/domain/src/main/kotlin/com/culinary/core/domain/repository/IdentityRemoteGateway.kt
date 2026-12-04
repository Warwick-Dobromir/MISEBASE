package com.culinary.core.domain.repository

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.AccountId
import com.culinary.core.domain.model.EmployeeDirectoryEntry
import com.culinary.core.domain.model.EmployeeInvitation
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.model.InvitationId
import com.culinary.core.domain.model.InvitationStatus
import com.culinary.core.domain.model.MembershipId
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.RemoteIdentitySession
import com.culinary.core.domain.model.RoleDefinition
import com.culinary.core.domain.model.RoleId
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.model.StoreStatus

/** Remote identity contract. Authorization is always enforced by the hosted service. */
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

    suspend fun createOrganization(organizationName: String, initialStoreName: String): Outcome<IdentitySnapshot>
    suspend fun updateOrganization(organizationId: OrganizationId, name: String): Outcome<IdentitySnapshot>
    suspend fun createStore(organizationId: OrganizationId, name: String): Outcome<IdentitySnapshot>
    suspend fun updateStore(storeId: StoreId, name: String, status: StoreStatus): Outcome<IdentitySnapshot>

    suspend fun createInvitation(
        organizationId: OrganizationId,
        storeId: StoreId?,
        inviteeAddress: String,
        roleIds: Set<RoleId>,
        expiresAt: Long,
    ): Outcome<EmployeeInvitation>

    suspend fun acceptInvitation(invitationToken: String, displayName: String): Outcome<RemoteIdentitySession>
    suspend fun revokeInvitation(invitationId: InvitationId): Outcome<Unit>
    suspend fun listInvitations(
        organizationId: OrganizationId,
        status: InvitationStatus? = null,
    ): Outcome<List<EmployeeInvitation>>
    suspend fun listEmployees(organizationId: OrganizationId, storeId: StoreId?): Outcome<List<EmployeeDirectoryEntry>>
    suspend fun addEmployeeToStore(
        organizationId: OrganizationId,
        storeId: StoreId,
        accountId: AccountId,
        roleIds: Set<RoleId>,
    ): Outcome<Unit>
    suspend fun listRoles(organizationId: OrganizationId, storeId: StoreId?): Outcome<List<RoleDefinition>>
    suspend fun createRole(
        organizationId: OrganizationId,
        storeId: StoreId?,
        code: String,
        name: String,
        permissionCodes: Set<String>,
    ): Outcome<RoleDefinition>
    suspend fun updateRolePermissions(roleId: RoleId, permissionCodes: Set<String>): Outcome<Unit>
    suspend fun updateMembershipRoles(membershipId: MembershipId, roleIds: Set<RoleId>): Outcome<Unit>
    suspend fun setMembershipStatus(membershipId: MembershipId, status: MembershipStatus): Outcome<Unit>

    suspend fun uploadAvatar(fileExtension: String, contentType: String, bytes: ByteArray): Outcome<String>
    suspend fun updateProfile(displayName: String, avatarUrl: String?): Outcome<IdentitySnapshot>
    suspend fun refreshAuthorization(): Outcome<IdentitySnapshot>
}
