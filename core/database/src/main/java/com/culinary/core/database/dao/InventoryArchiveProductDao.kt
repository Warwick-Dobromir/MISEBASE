package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.culinary.core.database.entity.InventoryArchiveProductEntity

/** 库存档案 ↔ 采购商品（v9）。 */
@Dao
interface InventoryArchiveProductDao {
    @Insert
    suspend fun insert(entity: InventoryArchiveProductEntity)

    @Update
    suspend fun update(entity: InventoryArchiveProductEntity)

    @Query("SELECT * FROM inventory_archive_product WHERE archive_id = :archiveId ORDER BY is_default DESC, created_at")
    suspend fun listByArchive(archiveId: String): List<InventoryArchiveProductEntity>

    @Query("SELECT * FROM inventory_archive_product WHERE product_id = :productId LIMIT 1")
    suspend fun findByProduct(productId: String): InventoryArchiveProductEntity?

    @Query("SELECT * FROM inventory_archive_product WHERE archive_id = :archiveId AND product_id = :productId")
    suspend fun find(
        archiveId: String,
        productId: String,
    ): InventoryArchiveProductEntity?

    /** 按食材反查全部档案；同一标准食材可能对应多个真实采购档案。 */
    @Query(
        "SELECT DISTINCT ap.archive_id FROM inventory_archive_product ap " +
            "INNER JOIN product p ON p.id = ap.product_id " +
            "WHERE p.ingredient_id = :ingredientId " +
            "ORDER BY ap.archive_id",
    )
    suspend fun listArchiveIdsByIngredient(ingredientId: String): List<String>

    @Query("SELECT * FROM inventory_archive_product WHERE product_id = :productId")
    suspend fun listByProduct(productId: String): List<InventoryArchiveProductEntity>

    @Query("SELECT COUNT(*) FROM inventory_archive_product WHERE archive_id = :archiveId")
    suspend fun countByArchive(archiveId: String): Int

    @Query("DELETE FROM inventory_archive_product WHERE archive_id = :archiveId AND product_id = :productId")
    suspend fun delete(
        archiveId: String,
        productId: String,
    )
}
