package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.culinary.core.database.entity.KitchenStudioRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface KitchenStudioRecordDao {
    @Query(
        "SELECT * FROM kitchen_studio_record WHERE kind = :kind AND status = 'ACTIVE' " +
            "ORDER BY sort_order, name COLLATE NOCASE",
    )
    fun observeByKind(kind: String): Flow<List<KitchenStudioRecordEntity>>

    @Query("SELECT * FROM kitchen_studio_record WHERE kind = :kind AND id = :id LIMIT 1")
    suspend fun find(
        kind: String,
        id: String,
    ): KitchenStudioRecordEntity?

    @Query("SELECT * FROM kitchen_studio_record WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): KitchenStudioRecordEntity?

    @Query("SELECT * FROM kitchen_studio_record WHERE kind = :kind AND id = :id LIMIT 1")
    fun observeRecord(
        kind: String,
        id: String,
    ): Flow<KitchenStudioRecordEntity?>

    @Query(
        "SELECT * FROM kitchen_studio_record WHERE kind = :kind AND status = 'ACTIVE' " +
            "ORDER BY sort_order, name COLLATE NOCASE",
    )
    suspend fun listByKind(kind: String): List<KitchenStudioRecordEntity>

    @Query(
        "SELECT * FROM kitchen_studio_record " +
            "WHERE kind IN ('COCKTAIL', 'SEASONAL_MENU', 'HISTORICAL_MENU') AND status = 'ACTIVE' " +
            "ORDER BY kind, CASE WHEN kind = 'HISTORICAL_MENU' THEN archived_at END DESC, sort_order, name COLLATE NOCASE",
    )
    fun observeAll(): Flow<List<KitchenStudioRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: KitchenStudioRecordEntity)

    @Query(
        "UPDATE kitchen_studio_record SET name = :name, english_name = :englishName, subtitle = :subtitle, " +
            "description = :description, image_uri = :imageUri, " +
            "category_id = :categoryId, details_json = :detailsJson, " +
            "price_minor = :priceMinor, sort_order = :sortOrder, source_id = :sourceId, " +
            "effective_from = :effectiveFrom, effective_to = :effectiveTo, " +
            "updated_at = :updatedAt, revision = revision + 1 " +
            "WHERE id = :id AND kind = :kind AND kind != 'HISTORICAL_MENU' AND status = 'ACTIVE'",
    )
    suspend fun updateMutable(
        id: String,
        kind: String,
        name: String,
        englishName: String?,
        subtitle: String?,
        description: String?,
        imageUri: String?,
        categoryId: String?,
        detailsJson: String,
        priceMinor: Long?,
        sortOrder: Int,
        sourceId: String?,
        effectiveFrom: Long?,
        effectiveTo: Long?,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE kitchen_studio_record SET image_uri = :imageUri, details_json = :detailsJson, " +
            "updated_at = :updatedAt, revision = revision + 1 " +
            "WHERE id = :id AND kind = 'COCKTAIL' AND image_uri IS NULL",
    )
    suspend fun updateSeedImageIfMissing(
        id: String,
        imageUri: String,
        detailsJson: String,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE kitchen_studio_record SET image_uri = :imageUri, details_json = :detailsJson, " +
            "updated_at = :updatedAt, revision = revision + 1 " +
            "WHERE id = :id AND kind = 'COCKTAIL' AND image_uri = :expectedImageUri",
    )
    suspend fun updateSeedImageIfMatches(
        id: String,
        expectedImageUri: String,
        imageUri: String,
        detailsJson: String,
        updatedAt: Long,
    ): Int

    @Query(
        "UPDATE kitchen_studio_record SET status = 'ARCHIVED', updated_at = :at, " +
            "revision = revision + 1 WHERE id = :id AND kind != 'HISTORICAL_MENU'",
    )
    suspend fun archiveMutable(
        id: String,
        at: Long,
    ): Int

    @Query("DELETE FROM kitchen_studio_record WHERE id = :id AND kind != 'HISTORICAL_MENU'")
    suspend fun deleteMutable(id: String): Int

    @Query("SELECT MAX(sort_order) FROM kitchen_studio_record WHERE kind = :kind AND status = 'ACTIVE'")
    suspend fun maxSortOrder(kind: String): Int?

    @Query("SELECT COUNT(*) FROM kitchen_studio_record WHERE kind = 'HISTORICAL_MENU' AND source_id = :sourceMenuId")
    suspend fun countSnapshotsFor(sourceMenuId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSnapshot(snapshot: KitchenStudioRecordEntity)

    /** 快照只允许插入；不存在 update/delete 历史记录的 DAO 方法。 */
    @Transaction
    suspend fun archiveMenuAndSnapshot(
        menu: KitchenStudioRecordEntity,
        snapshot: KitchenStudioRecordEntity,
    ) {
        check(menu.kind == "SEASONAL_MENU")
        check(snapshot.kind == "HISTORICAL_MENU")
        check(countSnapshotsFor(menu.id) == 0)
        insertSnapshot(snapshot)
        check(archiveMutable(menu.id, snapshot.archivedAt ?: snapshot.createdAt) == 1)
    }
}
