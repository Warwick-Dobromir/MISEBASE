package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.culinary.core.database.entity.PurchaseOrderItemEntity

/** 采购明细读写。 */
@Dao
interface PurchaseOrderItemDao {
    @Insert
    suspend fun insert(entity: PurchaseOrderItemEntity)

    @Insert
    suspend fun insertAll(entities: List<PurchaseOrderItemEntity>)

    @Update
    suspend fun update(entity: PurchaseOrderItemEntity)

    @Query("SELECT * FROM purchase_order_item WHERE purchase_order_id = :orderId ORDER BY created_at, id")
    suspend fun listByOrder(orderId: String): List<PurchaseOrderItemEntity>

    @Query("SELECT COUNT(*) FROM purchase_order_item")
    suspend fun count(): Int

    @Query("DELETE FROM purchase_order_item WHERE id = :id")
    suspend fun deleteById(id: String)
}
