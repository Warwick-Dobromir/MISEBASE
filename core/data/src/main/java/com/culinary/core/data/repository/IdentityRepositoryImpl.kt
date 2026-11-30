package com.culinary.core.data.repository

import androidx.room.withTransaction
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.dao.IdentityDao
import com.culinary.core.database.entity.ActiveIdentitySessionEntity
import com.culinary.core.database.entity.IdentityAccountEntity
import com.culinary.core.database.entity.IdentityInvitationEntity
import com.culinary.core.database.entity.IdentityMembershipEntity
import com.culinary.core.database.entity.IdentityMembershipRoleEntity
import com.culinary.core.database.entity.IdentityOrganizationEntity
import com.culinary.core.database.entity.IdentityRoleEntity
import com.culinary.core.database.entity.IdentityRolePermissionEntity
import com.culinary.core.database.entity.IdentityStoreEntity
import com.culinary.core.domain.model.AccountId
import com.culinary.core.domain.model.AccountProfile
import com.culinary.core.domain.model.AccountStatus
import com.culinary.core.domain.model.EmployeeInvitation
import com.culinary.core.domain.model.IdentitySession
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.model.InvitationId
import com.culinary.core.domain.model.InvitationStatus
import com.culinary.core.domain.model.MembershipId
import com.culinary.core.domain.model.MembershipRole
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.model.Organization
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.OrganizationMembership
import com.culinary.core.domain.model.OrganizationRole
import com.culinary.core.domain.model.OrganizationStatus
import com.culinary.core.domain.model.PermissionGrant
import com.culinary.core.domain.model.RoleId
import com.culinary.core.domain.model.Store
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.model.StoreStatus
import com.culinary.core.domain.repository.IdentityRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** Transactional local cache of server-verified account and authorization snapshots. */
class IdentityRepositoryImpl @Inject constructor(
    private val database: CulinaryDatabase,
    private val dao: IdentityDao,
) : IdentityRepository {
    override fun observeActiveSnapshot(): Flow<IdentitySnapshot?> = flow {
        dao.observeActiveSession().collect { session ->
            emit(session?.let { loadSnapshot(it) })
        }
    }

    override suspend fun getActiveSnapshot(): IdentitySnapshot? =
        dao.activeSession()?.let { loadSnapshot(it) }

    override suspend fun replaceVerifiedSnapshot(snapshot: IdentitySnapshot) {
        database.withTransaction {
            dao.deleteSession()
            dao.deleteRolePermissions()
            dao.deleteMembershipRoles()
            dao.deleteInvitations()
            dao.deleteRoles()
            dao.deleteMemberships()
            dao.deleteStores()
            dao.deleteOrganizations()
            dao.deleteAccounts()

            dao.putAccount(snapshot.account.toEntity())
            dao.putOrganizations(snapshot.organizations.map { it.toEntity() })
            dao.putStores(snapshot.stores.map { it.toEntity() })
            dao.putMemberships(snapshot.memberships.map { it.toEntity() })
            dao.putRoles(snapshot.roles.map { it.toEntity() })
            dao.putMembershipRoles(snapshot.membershipRoles.map { it.toEntity() })
            dao.putRolePermissions(snapshot.permissionGrants.map { it.toEntity() })
            dao.putInvitations(snapshot.invitations.map { it.toEntity() })
            dao.putSession(snapshot.session.toEntity())
        }
    }

    override suspend fun selectWorkspace(organizationId: String, storeId: String?): Boolean {
        val session = dao.activeSession() ?: return false
        if (!dao.hasActiveMembership(session.accountId, organizationId, storeId)) return false
        dao.updateWorkspace(organizationId, storeId)
        return true
    }

    override suspend fun clearActiveSession() {
        dao.deleteSession()
    }

    override suspend fun allowsOfflineAccess(nowEpochMillis: Long): Boolean {
        val session = dao.activeSession() ?: return false
        if (nowEpochMillis < session.lastVerifiedAt || nowEpochMillis >= session.leaseExpiresAt) return false
        val account = dao.account(session.accountId) ?: return false
        if (account.status != AccountStatus.ACTIVE.name) return false
        val organizationId = session.organizationId ?: return false
        return dao.hasActiveMembership(session.accountId, organizationId, session.storeId)
    }

    private suspend fun loadSnapshot(session: ActiveIdentitySessionEntity): IdentitySnapshot? {
        val account = dao.account(session.accountId) ?: return null
        val organizations = dao.organizations().map {
            Organization(OrganizationId(it.organizationId), it.name, it.slug, OrganizationStatus.valueOf(it.status), it.createdAt, it.updatedAt)
        }
        val stores = dao.stores().map {
            Store(StoreId(it.storeId), OrganizationId(it.organizationId), it.name, it.storeCode, StoreStatus.valueOf(it.status), it.createdAt, it.updatedAt)
        }
        val memberships = dao.memberships(session.accountId).map {
            OrganizationMembership(MembershipId(it.membershipId), AccountId(it.accountId), OrganizationId(it.organizationId), it.storeId?.let(::StoreId), MembershipStatus.valueOf(it.status), it.joinedAt, it.updatedAt)
        }
        val roles = dao.roles().map {
            OrganizationRole(RoleId(it.roleId), OrganizationId(it.organizationId), it.storeId?.let(::StoreId), it.roleCode, it.name, it.isActive)
        }
        val membershipRoles = dao.membershipRoles().map { MembershipRole(MembershipId(it.membershipId), RoleId(it.roleId)) }
        val grants = dao.rolePermissions().map { PermissionGrant(RoleId(it.roleId), it.permissionCode) }
        val invitations = dao.invitations().map {
            EmployeeInvitation(InvitationId(it.invitationId), OrganizationId(it.organizationId), it.storeId?.let(::StoreId), it.inviteeAddress, AccountId(it.invitedByAccountId), InvitationStatus.valueOf(it.status), it.createdAt, it.expiresAt, it.acceptedAt)
        }
        val profile = AccountProfile(AccountId(account.accountId), account.displayName, account.email, account.phone, account.avatarUrl, AccountStatus.valueOf(account.status), account.createdAt, account.updatedAt)
        val activeSession = IdentitySession(AccountId(session.accountId), session.organizationId?.let(::OrganizationId), session.storeId?.let(::StoreId), session.serverSessionId, session.issuedAt, session.lastVerifiedAt, session.leaseExpiresAt)
        return IdentitySnapshot(profile, organizations, stores, memberships, roles, membershipRoles, grants, invitations, activeSession)
    }

    private fun AccountProfile.toEntity() = IdentityAccountEntity(id.value, displayName, email, phone, avatarUrl, status.name, createdAt, updatedAt)
    private fun Organization.toEntity() = IdentityOrganizationEntity(id.value, name, slug, status.name, createdAt, updatedAt)
    private fun Store.toEntity() = IdentityStoreEntity(id.value, organizationId.value, name, code, status.name, createdAt, updatedAt)
    private fun OrganizationMembership.toEntity() = IdentityMembershipEntity(id.value, accountId.value, organizationId.value, storeId?.value, status.name, joinedAt, updatedAt)
    private fun OrganizationRole.toEntity() = IdentityRoleEntity(id.value, organizationId.value, storeId?.value, code, name, active)
    private fun MembershipRole.toEntity() = IdentityMembershipRoleEntity(membershipId.value, roleId.value)
    private fun PermissionGrant.toEntity() = IdentityRolePermissionEntity(roleId.value, permissionCode)
    private fun EmployeeInvitation.toEntity() = IdentityInvitationEntity(id.value, organizationId.value, storeId?.value, inviteeAddress, invitedBy.value, status.name, createdAt, expiresAt, acceptedAt)
    private fun IdentitySession.toEntity() = ActiveIdentitySessionEntity(
        accountId = accountId.value,
        organizationId = organizationId?.value,
        storeId = storeId?.value,
        serverSessionId = serverSessionId,
        issuedAt = issuedAt,
        lastVerifiedAt = lastVerifiedAt,
        leaseExpiresAt = leaseExpiresAt,
    )
}
