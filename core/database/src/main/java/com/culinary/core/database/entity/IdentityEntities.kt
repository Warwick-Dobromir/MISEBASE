package com.culinary.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "identity_account")
data class IdentityAccountEntity(
    @PrimaryKey
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "email")
    val email: String?,
    @ColumnInfo(name = "phone")
    val phone: String?,
    @ColumnInfo(name = "avatar_url")
    val avatarUrl: String?,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(tableName = "identity_organization")
data class IdentityOrganizationEntity(
    @PrimaryKey
    @ColumnInfo(name = "organization_id")
    val organizationId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "slug")
    val slug: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(
    tableName = "identity_store",
    foreignKeys = [
        ForeignKey(
            entity = IdentityOrganizationEntity::class,
            parentColumns = ["organization_id"],
            childColumns = ["organization_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["organization_id"]),
        Index(value = ["organization_id", "store_code"], unique = true),
    ],
)
data class IdentityStoreEntity(
    @PrimaryKey
    @ColumnInfo(name = "store_id")
    val storeId: String,
    @ColumnInfo(name = "organization_id")
    val organizationId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "store_code")
    val storeCode: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(
    tableName = "identity_membership",
    foreignKeys = [
        ForeignKey(
            entity = IdentityAccountEntity::class,
            parentColumns = ["account_id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdentityOrganizationEntity::class,
            parentColumns = ["organization_id"],
            childColumns = ["organization_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdentityStoreEntity::class,
            parentColumns = ["store_id"],
            childColumns = ["store_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["account_id"]),
        Index(value = ["organization_id"]),
        Index(value = ["store_id"]),
        Index(value = ["account_id", "organization_id", "store_id"], unique = true),
    ],
)
data class IdentityMembershipEntity(
    @PrimaryKey
    @ColumnInfo(name = "membership_id")
    val membershipId: String,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "organization_id")
    val organizationId: String,
    @ColumnInfo(name = "store_id")
    val storeId: String?,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "joined_at")
    val joinedAt: Long?,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(
    tableName = "identity_role",
    foreignKeys = [
        ForeignKey(
            entity = IdentityOrganizationEntity::class,
            parentColumns = ["organization_id"],
            childColumns = ["organization_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdentityStoreEntity::class,
            parentColumns = ["store_id"],
            childColumns = ["store_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["organization_id"]),
        Index(value = ["store_id"]),
        Index(value = ["organization_id", "store_id", "role_code"], unique = true),
    ],
)
data class IdentityRoleEntity(
    @PrimaryKey
    @ColumnInfo(name = "role_id")
    val roleId: String,
    @ColumnInfo(name = "organization_id")
    val organizationId: String,
    @ColumnInfo(name = "store_id")
    val storeId: String?,
    @ColumnInfo(name = "role_code")
    val roleCode: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "is_active")
    val isActive: Boolean,
)

@Entity(
    tableName = "identity_membership_role",
    primaryKeys = ["membership_id", "role_id"],
    foreignKeys = [
        ForeignKey(
            entity = IdentityMembershipEntity::class,
            parentColumns = ["membership_id"],
            childColumns = ["membership_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdentityRoleEntity::class,
            parentColumns = ["role_id"],
            childColumns = ["role_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["role_id"])],
)
data class IdentityMembershipRoleEntity(
    @ColumnInfo(name = "membership_id")
    val membershipId: String,
    @ColumnInfo(name = "role_id")
    val roleId: String,
)

@Entity(
    tableName = "identity_role_permission",
    primaryKeys = ["role_id", "permission_code"],
    foreignKeys = [
        ForeignKey(
            entity = IdentityRoleEntity::class,
            parentColumns = ["role_id"],
            childColumns = ["role_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["permission_code"])],
)
data class IdentityRolePermissionEntity(
    @ColumnInfo(name = "role_id")
    val roleId: String,
    @ColumnInfo(name = "permission_code")
    val permissionCode: String,
)

@Entity(
    tableName = "identity_invitation",
    foreignKeys = [
        ForeignKey(
            entity = IdentityOrganizationEntity::class,
            parentColumns = ["organization_id"],
            childColumns = ["organization_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdentityStoreEntity::class,
            parentColumns = ["store_id"],
            childColumns = ["store_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["organization_id"]),
        Index(value = ["store_id"]),
        Index(value = ["status", "expires_at"]),
    ],
)
data class IdentityInvitationEntity(
    @PrimaryKey
    @ColumnInfo(name = "invitation_id")
    val invitationId: String,
    @ColumnInfo(name = "organization_id")
    val organizationId: String,
    @ColumnInfo(name = "store_id")
    val storeId: String?,
    @ColumnInfo(name = "invitee_address")
    val inviteeAddress: String,
    @ColumnInfo(name = "invited_by_account_id")
    val invitedByAccountId: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long,
    @ColumnInfo(name = "accepted_at")
    val acceptedAt: Long?,
)

@Entity(
    tableName = "active_identity_session",
    foreignKeys = [
        ForeignKey(
            entity = IdentityAccountEntity::class,
            parentColumns = ["account_id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdentityOrganizationEntity::class,
            parentColumns = ["organization_id"],
            childColumns = ["organization_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = IdentityStoreEntity::class,
            parentColumns = ["store_id"],
            childColumns = ["store_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["account_id"]),
        Index(value = ["organization_id"]),
        Index(value = ["store_id"]),
    ],
)
data class ActiveIdentitySessionEntity(
    @PrimaryKey
    @ColumnInfo(name = "session_key")
    val sessionKey: String = ACTIVE_SESSION_KEY,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "organization_id")
    val organizationId: String?,
    @ColumnInfo(name = "store_id")
    val storeId: String?,
    @ColumnInfo(name = "server_session_id")
    val serverSessionId: String,
    @ColumnInfo(name = "issued_at")
    val issuedAt: Long,
    @ColumnInfo(name = "last_verified_at")
    val lastVerifiedAt: Long,
    @ColumnInfo(name = "lease_expires_at")
    val leaseExpiresAt: Long,
) {
    companion object {
        const val ACTIVE_SESSION_KEY = "active"
    }
}
