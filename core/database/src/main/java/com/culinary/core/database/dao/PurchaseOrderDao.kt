package com.culinary.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.culinary.core.database.entity.PurchaseOrderEntity

/** 采购单读写。 */
@Dao
interface PurchaseOrderDao {
    @Insert
    suspend fun insert(entity: PurchaseOrderEntity)

    @Update
    suspend fun update(entity: PurchaseOrderEntity)

    @Query("SELECT * FROM purchase_order ORDER BY created_at DESC, id DESC")
    suspend fun listAll(): List<PurchaseOrderEntity>

    @Query("SELECT * FROM purchase_order WHERE status = :status ORDER BY created_at DESC, id DESC")
    suspend fun listByStatus(status: String): List<PurchaseOrderEntity>

    @Query("SELECT * FROM purchase_order WHERE id = :id")
    suspend fun findById(id: String): PurchaseOrderEntity?

    @Query("SELECT * FROM purchase_order WHERE code = :code")
    suspend fun findByCode(code: String): PurchaseOrderEntity?

    @Query("SELECT COUNT(*) FROM purchase_order")
    suspend fun count(): Int

    @Query("DELETE FROM purchase_order WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM purchase_order WHERE code LIKE 'TST-PO-%'")
    suspend fun deleteTestSeedOrders()
}
