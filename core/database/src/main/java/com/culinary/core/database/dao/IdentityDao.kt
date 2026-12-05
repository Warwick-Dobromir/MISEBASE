package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.culinary.core.database.entity.ActiveIdentitySessionEntity
import com.culinary.core.database.entity.IdentityAccountEntity
import com.culinary.core.database.entity.IdentityInvitationEntity
import com.culinary.core.database.entity.IdentityMembershipEntity
import com.culinary.core.database.entity.IdentityMembershipRoleEntity
import com.culinary.core.database.entity.IdentityOrganizationEntity
import com.culinary.core.database.entity.IdentityRoleEntity
import com.culinary.core.database.entity.IdentityRolePermissionEntity
import com.culinary.core.database.entity.IdentityStoreEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface IdentityDao {
    @Query("SELECT * FROM active_identity_session WHERE session_key = 'active'")
    fun observeActiveSession(): Flow<ActiveIdentitySessionEntity?>

    @Query("SELECT * FROM active_identity_session WHERE session_key = 'active'")
    suspend fun activeSession(): ActiveIdentitySessionEntity?

    @Query("SELECT * FROM identity_account WHERE account_id = :id")
    suspend fun account(id: String): IdentityAccountEntity?

    @Query("SELECT * FROM identity_organization ORDER BY name")
    suspend fun organizations(): List<IdentityOrganizationEntity>

    @Query("SELECT * FROM identity_store ORDER BY name")
    suspend fun stores(): List<IdentityStoreEntity>

    @Query("SELECT * FROM identity_membership WHERE account_id = :accountId ORDER BY organization_id, store_id")
    suspend fun memberships(accountId: String): List<IdentityMembershipEntity>

    @Query("SELECT * FROM identity_role ORDER BY name")
    suspend fun roles(): List<IdentityRoleEntity>

    @Query("SELECT * FROM identity_membership_role")
    suspend fun membershipRoles(): List<IdentityMembershipRoleEntity>

    @Query("SELECT * FROM identity_role_permission")
    suspend fun rolePermissions(): List<IdentityRolePermissionEntity>

    @Query("SELECT * FROM identity_invitation ORDER BY created_at DESC")
    suspend fun invitations(): List<IdentityInvitationEntity>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM identity_membership m
            INNER JOIN identity_organization o ON o.organization_id = m.organization_id
            WHERE m.account_id = :accountId
              AND m.organization_id = :organizationId
              AND m.status = 'ACTIVE'
              AND o.status = 'ACTIVE'
        )
    """,
    )
    suspend fun hasActiveOrganizationMembership(
        accountId: String,
        organizationId: String,
    ): Boolean

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM identity_membership m
            INNER JOIN identity_organization o ON o.organization_id = m.organization_id
            LEFT JOIN identity_store s ON s.store_id = m.store_id
            WHERE m.account_id = :accountId
              AND m.organization_id = :organizationId
              AND (m.store_id IS :storeId OR m.store_id IS NULL)
              AND m.status = 'ACTIVE'
              AND o.status = 'ACTIVE'
              AND (:storeId IS NULL OR EXISTS(
                  SELECT 1 FROM identity_store selected_store
                  WHERE selected_store.store_id = :storeId
                    AND selected_store.organization_id = :organizationId
                    AND selected_store.status = 'ACTIVE'
              ))
        )
    """,
    )
    suspend fun hasActiveMembership(
        accountId: String,
        organizationId: String,
        storeId: String?,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAccount(value: IdentityAccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOrganizations(values: List<IdentityOrganizationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStores(values: List<IdentityStoreEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMemberships(values: List<IdentityMembershipEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putRoles(values: List<IdentityRoleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMembershipRoles(values: List<IdentityMembershipRoleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putRolePermissions(values: List<IdentityRolePermissionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putInvitations(values: List<IdentityInvitationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSession(value: ActiveIdentitySessionEntity)

    @Query(
        "UPDATE active_identity_session SET organization_id = :organizationId, " +
            "store_id = :storeId WHERE session_key = 'active'",
    )
    suspend fun updateWorkspace(
        organizationId: String,
        storeId: String?,
    )

    @Query("DELETE FROM active_identity_session WHERE session_key = 'active'")
    suspend fun deleteSession()

    @Query("DELETE FROM identity_role_permission")
    suspend fun deleteRolePermissions()

    @Query("DELETE FROM identity_membership_role")
    suspend fun deleteMembershipRoles()

    @Query("DELETE FROM identity_invitation")
    suspend fun deleteInvitations()

    @Query("DELETE FROM identity_role")
    suspend fun deleteRoles()

    @Query("DELETE FROM identity_membership")
    suspend fun deleteMemberships()

    @Query("DELETE FROM identity_store")
    suspend fun deleteStores()

    @Query("DELETE FROM identity_organization")
    suspend fun deleteOrganizations()

    @Query("DELETE FROM identity_account")
    suspend fun deleteAccounts()
}
