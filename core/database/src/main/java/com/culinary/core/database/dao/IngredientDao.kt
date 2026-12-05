package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.culinary.core.database.entity.IngredientEntity
import kotlinx.coroutines.flow.Flow

/** 食材读写；软删除是业务默认，硬删除只用于测试与维护。 */
@Dao
interface IngredientDao {
    @Insert
    suspend fun insert(entity: IngredientEntity)

    @Update
    suspend fun update(entity: IngredientEntity)

    @Query("SELECT * FROM ingredient WHERE id = :id")
    suspend fun findById(id: String): IngredientEntity?

    @Query("SELECT * FROM ingredient WHERE status = 'ARCHIVED' OR deleted_at IS NOT NULL ORDER BY updated_at DESC")
    fun observeArchived(): Flow<List<IngredientEntity>>

    @Query(
        "UPDATE ingredient SET status = 'ACTIVE', deleted_at = NULL, updated_at = :at, revision = revision + 1 WHERE id = :id",
    )
    suspend fun restore(
        id: String,
        at: Long,
    ): Int

    @Query("SELECT * FROM ingredient WHERE deleted_at IS NULL AND status = 'ACTIVE' ORDER BY normalized_name")
    suspend fun allActive(): List<IngredientEntity>

    @Query("SELECT * FROM ingredient WHERE deleted_at IS NULL AND status = 'ACTIVE' ORDER BY normalized_name")
    fun observeActive(): Flow<List<IngredientEntity>>

    @Query("SELECT * FROM ingredient WHERE normalized_name = :normalizedName AND deleted_at IS NULL")
    suspend fun findActiveByNormalizedName(normalizedName: String): IngredientEntity?

    @Query(
        "UPDATE ingredient SET deleted_at = :at, updated_at = :at, revision = revision + 1 " +
            "WHERE id = :id",
    )
    suspend fun softDelete(
        id: String,
        at: Long,
    )

    @Query(
        "UPDATE ingredient SET status = 'ARCHIVED', updated_at = :at, revision = revision + 1 " +
            "WHERE id = :id",
    )
    suspend fun archive(
        id: String,
        at: Long,
    ): Int

    @Query("DELETE FROM ingredient WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ingredient WHERE seed_version = :seedVersion")
    suspend fun deleteSeed(seedVersion: String): Int

    @Query("DELETE FROM ingredient WHERE seed_version IS NOT NULL")
    suspend fun deleteAllSeed(): Int

    @Query("SELECT COUNT(*) FROM ingredient WHERE seed_version = :seedVersion")
    suspend fun countSeed(seedVersion: String): Int

    @Query("SELECT COUNT(*) FROM ingredient")
    suspend fun count(): Int
}
