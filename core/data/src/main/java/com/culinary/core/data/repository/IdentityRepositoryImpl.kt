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
class IdentityRepositoryImpl
    @Inject
    constructor(
        private val database: CulinaryDatabase,
        private val dao: IdentityDao,
    ) : IdentityRepository {
        override fun observeActiveSnapshot(): Flow<IdentitySnapshot?> =
            flow {
                dao.observeActiveSession().collect { session ->
                    emit(session?.let { loadSnapshot(it) })
                }
            }

        override suspend fun getActiveSnapshot(): IdentitySnapshot? = dao.activeSession()?.let { loadSnapshot(it) }

        override suspend fun replaceVerifiedSnapshot(snapshot: IdentitySnapshot) {
            database.withTransaction {
                val previousSession = dao.activeSession()
                val selectedOrganizationId = previousSession?.organizationId
                val selectedStoreId = previousSession?.storeId
                val preserveWorkspace =
                    previousSession?.accountId == snapshot.account.id.value &&
                        selectedOrganizationId != null &&
                        snapshot.organizations.any {
                            it.id.value == selectedOrganizationId && it.status == OrganizationStatus.ACTIVE
                        } &&
                        (
                            selectedStoreId == null ||
                                snapshot.stores.any {
                                    it.id.value == selectedStoreId &&
                                        it.organizationId.value == selectedOrganizationId &&
                                        it.status == StoreStatus.ACTIVE
                                }
                        ) &&
                        snapshot.memberships.any {
                            it.accountId == snapshot.account.id &&
                                it.organizationId.value == selectedOrganizationId &&
                                it.status == MembershipStatus.ACTIVE &&
                                it.storeId?.value.let { membershipStoreId ->
                                    membershipStoreId == null || membershipStoreId == selectedStoreId
                                }
                        }
                val verifiedSession =
                    if (preserveWorkspace) {
                        snapshot.session.copy(
                            organizationId = selectedOrganizationId?.let(::OrganizationId),
                            storeId = selectedStoreId?.let(::StoreId),
                        )
                    } else {
                        snapshot.session
                    }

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
                dao.putSession(verifiedSession.toEntity())
            }
        }

        override suspend fun selectWorkspace(
            organizationId: String,
            storeId: String?,
        ): Boolean {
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
            val account = dao.account(session.accountId)?.toDomain() ?: return null
            return IdentitySnapshot(
                account = account,
                organizations = dao.organizations().map { it.toDomain() },
                stores = dao.stores().map { it.toDomain() },
                memberships = dao.memberships(session.accountId).map { it.toDomain() },
                roles = dao.roles().map { it.toDomain() },
                membershipRoles = dao.membershipRoles().map { it.toDomain() },
                permissionGrants = dao.rolePermissions().map { it.toDomain() },
                invitations = dao.invitations().map { it.toDomain() },
                session = session.toDomain(),
            )
        }

        private fun IdentityAccountEntity.toDomain() =
            AccountProfile(
                id = AccountId(accountId),
                displayName = displayName,
                email = email,
                phone = phone,
                avatarUrl = avatarUrl,
                status = AccountStatus.valueOf(status),
                createdAt = createdAt,
                updatedAt = updatedAt,
            )

        private fun IdentityOrganizationEntity.toDomain() =
            Organization(
                id = OrganizationId(organizationId),
                name = name,
                slug = slug,
                status = OrganizationStatus.valueOf(status),
                createdAt = createdAt,
                updatedAt = updatedAt,
            )

        private fun IdentityStoreEntity.toDomain() =
            Store(
                id = StoreId(storeId),
                organizationId = OrganizationId(organizationId),
                name = name,
                code = storeCode,
                status = StoreStatus.valueOf(status),
                createdAt = createdAt,
                updatedAt = updatedAt,
            )

        private fun IdentityMembershipEntity.toDomain() =
            OrganizationMembership(
                id = MembershipId(membershipId),
                accountId = AccountId(accountId),
                organizationId = OrganizationId(organizationId),
                storeId = storeId?.let(::StoreId),
                status = MembershipStatus.valueOf(status),
                joinedAt = joinedAt,
                updatedAt = updatedAt,
            )

        private fun IdentityRoleEntity.toDomain() =
            OrganizationRole(
                id = RoleId(roleId),
                organizationId = OrganizationId(organizationId),
                storeId = storeId?.let(::StoreId),
                code = roleCode,
                name = name,
                active = isActive,
            )

        private fun IdentityMembershipRoleEntity.toDomain() =
            MembershipRole(
                membershipId = MembershipId(membershipId),
                roleId = RoleId(roleId),
            )

        private fun IdentityRolePermissionEntity.toDomain() =
            PermissionGrant(
                roleId = RoleId(roleId),
                permissionCode = permissionCode,
            )

        private fun IdentityInvitationEntity.toDomain() =
            EmployeeInvitation(
                id = InvitationId(invitationId),
                organizationId = OrganizationId(organizationId),
                storeId = storeId?.let(::StoreId),
                inviteeAddress = inviteeAddress,
                invitedBy = AccountId(invitedByAccountId),
                status = InvitationStatus.valueOf(status),
                createdAt = createdAt,
                expiresAt = expiresAt,
                acceptedAt = acceptedAt,
            )

        private fun ActiveIdentitySessionEntity.toDomain() =
            IdentitySession(
                accountId = AccountId(accountId),
                organizationId = organizationId?.let(::OrganizationId),
                storeId = storeId?.let(::StoreId),
                serverSessionId = serverSessionId,
                issuedAt = issuedAt,
                lastVerifiedAt = lastVerifiedAt,
                leaseExpiresAt = leaseExpiresAt,
            )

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

        private fun MembershipRole.toEntity() = IdentityMembershipRoleEntity(membershipId.value, roleId.value)

        private fun PermissionGrant.toEntity() = IdentityRolePermissionEntity(roleId.value, permissionCode)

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
