package com.culinary.core.domain.usecase.identity

import com.culinary.core.common.Clock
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
import com.culinary.core.domain.platform.CredentialVault
import com.culinary.core.domain.repository.IdentityRemoteGateway
import com.culinary.core.domain.repository.IdentityRepository

/**
 * Coordinates remote authentication with the local verified snapshot.
 * No local account creation is provided; only server-issued snapshots can activate a session.
 */
class IdentitySessionCoordinator(
    private val gateway: IdentityRemoteGateway,
    private val repository: IdentityRepository,
    private val credentialVault: CredentialVault,
    private val clock: Clock,
) {
    suspend fun initializeOrganization(
        organizationName: String,
        administratorDisplayName: String,
        loginIdentifier: String,
        secret: String,
        initialStoreName: String,
    ): Outcome<IdentitySnapshot> =
        persist(
            gateway.initializeOrganization(
                organizationName,
                administratorDisplayName,
                loginIdentifier,
                secret,
                initialStoreName,
            ),
        )

    suspend fun signIn(loginIdentifier: String, secret: String, deviceId: String): Outcome<IdentitySnapshot> =
        persist(gateway.signIn(loginIdentifier, secret, deviceId))

    suspend fun createOrganization(organizationName: String, initialStoreName: String): Outcome<IdentitySnapshot> =
        persistSnapshot(gateway.createOrganization(organizationName, initialStoreName))

    suspend fun updateOrganization(organizationId: OrganizationId, name: String): Outcome<IdentitySnapshot> =
        persistSnapshot(gateway.updateOrganization(organizationId, name))

    suspend fun createStore(organizationId: OrganizationId, name: String): Outcome<IdentitySnapshot> =
        persistSnapshot(gateway.createStore(organizationId, name))

    suspend fun updateStore(storeId: StoreId, name: String, status: StoreStatus): Outcome<IdentitySnapshot> =
        persistSnapshot(gateway.updateStore(storeId, name, status))

    suspend fun acceptInvitation(invitationToken: String, displayName: String): Outcome<IdentitySnapshot> =
        persist(gateway.acceptInvitation(invitationToken, displayName))

    suspend fun restoreSession(deviceId: String): IdentitySnapshot? {
        val refreshToken = credentialVault.refreshToken()
        if (refreshToken.isNullOrBlank()) return cachedIfLeaseValid()

        return when (val result = gateway.refreshSession(refreshToken, deviceId)) {
            is Outcome.Success -> {
                persistSession(result.value)
                repository.getActiveSnapshot()
            }
            is Outcome.Failure -> {
                if (result.error.retryable && repository.allowsOfflineAccess(clock.now().toEpochMilli())) {
                    repository.getActiveSnapshot()
                } else {
                    if (!result.error.retryable) {
                        credentialVault.clear()
                        repository.clearActiveSession()
                    }
                    null
                }
            }
        }
    }

    suspend fun refreshAuthorization(): Outcome<IdentitySnapshot> =
        persistSnapshot(gateway.refreshAuthorization())

    suspend fun selectWorkspace(organizationId: String, storeId: String?): Boolean =
        repository.selectWorkspace(organizationId, storeId)

    suspend fun createInvitation(
        organizationId: OrganizationId,
        storeId: StoreId?,
        inviteeAddress: String,
        roleIds: Set<RoleId>,
        expiresAt: Long,
    ): Outcome<EmployeeInvitation> =
        gateway.createInvitation(organizationId, storeId, inviteeAddress, roleIds, expiresAt)

    suspend fun revokeInvitation(invitationId: InvitationId): Outcome<Unit> =
        gateway.revokeInvitation(invitationId)

    suspend fun listInvitations(
        organizationId: OrganizationId, status: InvitationStatus? = null,
    ): Outcome<List<EmployeeInvitation>> = gateway.listInvitations(organizationId, status)

    suspend fun addEmployeeToStore(
        organizationId: OrganizationId, storeId: StoreId, accountId: AccountId, roleIds: Set<RoleId>,
    ): Outcome<Unit> = gateway.addEmployeeToStore(organizationId, storeId, accountId, roleIds)

    suspend fun listRoles(organizationId: OrganizationId, storeId: StoreId?): Outcome<List<RoleDefinition>> =
        gateway.listRoles(organizationId, storeId)

    suspend fun createRole(
        organizationId: OrganizationId, storeId: StoreId?, code: String, name: String,
        permissionCodes: Set<String>,
    ): Outcome<RoleDefinition> = gateway.createRole(organizationId, storeId, code, name, permissionCodes)

    suspend fun updateRolePermissions(roleId: RoleId, permissionCodes: Set<String>): Outcome<Unit> =
        gateway.updateRolePermissions(roleId, permissionCodes)

    suspend fun uploadAvatar(fileExtension: String, contentType: String, bytes: ByteArray): Outcome<String> =
        gateway.uploadAvatar(fileExtension, contentType, bytes)

    suspend fun updateProfile(displayName: String, avatarUrl: String?): Outcome<IdentitySnapshot> =
        persistSnapshot(gateway.updateProfile(displayName, avatarUrl))

    suspend fun listEmployees(
        organizationId: OrganizationId,
        storeId: StoreId?,
    ): Outcome<List<EmployeeDirectoryEntry>> =
        gateway.listEmployees(organizationId, storeId)

    suspend fun updateMembershipRoles(membershipId: MembershipId, roleIds: Set<RoleId>): Outcome<Unit> =
        gateway.updateMembershipRoles(membershipId, roleIds)

    suspend fun setMembershipStatus(membershipId: MembershipId, status: MembershipStatus): Outcome<Unit> =
        gateway.setMembershipStatus(membershipId, status)

    /** Local sign-out always happens, even when the server cannot be reached. */
    suspend fun signOut(): Outcome<Unit> {
        val sessionId = repository.getActiveSnapshot()?.session?.serverSessionId
        val remoteResult = if (sessionId == null) {
            Outcome.success(Unit)
        } else {
            gateway.signOut(sessionId)
        }
        credentialVault.clear()
        repository.clearActiveSession()
        return remoteResult
    }

    private suspend fun cachedIfLeaseValid(): IdentitySnapshot? =
        if (repository.allowsOfflineAccess(clock.now().toEpochMilli())) repository.getActiveSnapshot() else null

    private suspend fun persistSnapshot(result: Outcome<IdentitySnapshot>): Outcome<IdentitySnapshot> =
        when (result) {
            is Outcome.Success -> {
                repository.replaceVerifiedSnapshot(result.value)
                Outcome.success(repository.getActiveSnapshot() ?: result.value)
            }
            is Outcome.Failure -> result
        }

    private suspend fun persist(
        result: Outcome<RemoteIdentitySession>,
    ): Outcome<IdentitySnapshot> =
        when (result) {
            is Outcome.Success -> persistSession(result.value)
            is Outcome.Failure -> result
        }

    private suspend fun persistSession(remote: RemoteIdentitySession): Outcome<IdentitySnapshot> {
        credentialVault.save(remote.accessToken, remote.refreshToken)
        repository.replaceVerifiedSnapshot(remote.snapshot)
        return Outcome.success(repository.getActiveSnapshot() ?: remote.snapshot)
    }
}
