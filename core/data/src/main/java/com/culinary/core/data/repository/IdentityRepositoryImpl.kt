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
        val organizations = dao.organizations().map { entity ->
            Organization(
                id = OrganizationId(entity.organizationId),
                name = entity.name,
                slug = entity.slug,
                status = OrganizationStatus.valueOf(entity.status),
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }
        val stores = dao.stores().map { entity ->
            Store(
                id = StoreId(entity.storeId),
                organizationId = OrganizationId(entity.organizationId),
                name = entity.name,
                code = entity.storeCode,
                status = StoreStatus.valueOf(entity.status),
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }
        val memberships = dao.memberships(session.accountId).map { entity ->
            OrganizationMembership(
                id = MembershipId(entity.membershipId),
                accountId = AccountId(entity.accountId),
                organizationId = OrganizationId(entity.organizationId),
                storeId = entity.storeId?.let(::StoreId),
                status = MembershipStatus.valueOf(entity.status),
                joinedAt = entity.joinedAt,
                updatedAt = entity.updatedAt,
            )
        }
        val roles = dao.roles().map { entity ->
            OrganizationRole(
                id = RoleId(entity.roleId),
                organizationId = OrganizationId(entity.organizationId),
                storeId = entity.storeId?.let(::StoreId),
                code = entity.roleCode,
                name = entity.name,
                active = entity.isActive,
            )
        }
        val membershipRoles = dao.membershipRoles().map { entity ->
            MembershipRole(MembershipId(entity.membershipId), RoleId(entity.roleId))
        }
        val grants = dao.rolePermissions().map { entity ->
            PermissionGrant(RoleId(entity.roleId), entity.permissionCode)
        }
        val invitations = dao.invitations().map { entity ->
            EmployeeInvitation(
                id = InvitationId(entity.invitationId),
                organizationId = OrganizationId(entity.organizationId),
                storeId = entity.storeId?.let(::StoreId),
                inviteeAddress = entity.inviteeAddress,
                invitedBy = AccountId(entity.invitedByAccountId),
                status = InvitationStatus.valueOf(entity.status),
                createdAt = entity.createdAt,
                expiresAt = entity.expiresAt,
                acceptedAt = entity.acceptedAt,
            )
        }
        val profile = AccountProfile(
            id = AccountId(account.accountId),
            displayName = account.displayName,
            email = account.email,
            phone = account.phone,
            avatarUrl = account.avatarUrl,
            status = AccountStatus.valueOf(account.status),
            createdAt = account.createdAt,
            updatedAt = account.updatedAt,
        )
        val activeSession = IdentitySession(
            accountId = AccountId(session.accountId),
            organizationId = session.organizationId?.let(::OrganizationId),
            storeId = session.storeId?.let(::StoreId),
            serverSessionId = session.serverSessionId,
            issuedAt = session.issuedAt,
            lastVerifiedAt = session.lastVerifiedAt,
            leaseExpiresAt = session.leaseExpiresAt,
        )
        return IdentitySnapshot(
            account = profile,
            organizations = organizations,
            stores = stores,
            memberships = memberships,
            roles = roles,
            membershipRoles = membershipRoles,
            permissionGrants = grants,
            invitations = invitations,
            session = activeSession,
        )
    }

    private fun AccountProfile.toEntity() =
        IdentityAccountEntity(id.value, displayName, email, phone, avatarUrl, status.name, createdAt, updatedAt)

    private fun Organization.toEntity() =
        IdentityOrganizationEntity(id.value, name, slug, status.name, createdAt, updatedAt)

    private fun Store.toEntity() =
        IdentityStoreEntity(id.value, organizationId.value, name, code, status.name, createdAt, updatedAt)

    private fun OrganizationMembership.toEntity() =
        IdentityMembershipEntity(
            id.value,
            accountId.value,
            organizationId.value,
            storeId?.value,
            status.name,
            joinedAt,
            updatedAt,
        )

    private fun OrganizationRole.toEntity() =
        IdentityRoleEntity(id.value, organizationId.value, storeId?.value, code, name, active)

    private fun MembershipRole.toEntity() =
        IdentityMembershipRoleEntity(membershipId.value, roleId.value)

    private fun PermissionGrant.toEntity() =
        IdentityRolePermissionEntity(roleId.value, permissionCode)

    private fun EmployeeInvitation.toEntity() =
        IdentityInvitationEntity(
            id.value,
            organizationId.value,
            storeId?.value,
            inviteeAddress,
            invitedBy.value,
            status.name,
            createdAt,
            expiresAt,
            acceptedAt,
        )

    private fun IdentitySession.toEntity() =
        ActiveIdentitySessionEntity(
            accountId = accountId.value,
            organizationId = organizationId?.value,
            storeId = storeId?.value,
            serverSessionId = serverSessionId,
            issuedAt = issuedAt,
            lastVerifiedAt = lastVerifiedAt,
            leaseExpiresAt = leaseExpiresAt,
        )
}
