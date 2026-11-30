package com.culinary.core.domain.repository

import com.culinary.core.domain.model.IdentitySnapshot
import kotlinx.coroutines.flow.Flow

/** Local offline-readable cache of server-verified identity state; never creates local users. */
interface IdentityRepository {
    fun observeActiveSnapshot(): Flow<IdentitySnapshot?>
    suspend fun getActiveSnapshot(): IdentitySnapshot?
    suspend fun replaceVerifiedSnapshot(snapshot: IdentitySnapshot)
    suspend fun selectWorkspace(organizationId: String, storeId: String?): Boolean
    suspend fun clearActiveSession()
    suspend fun allowsOfflineAccess(nowEpochMillis: Long): Boolean
}
