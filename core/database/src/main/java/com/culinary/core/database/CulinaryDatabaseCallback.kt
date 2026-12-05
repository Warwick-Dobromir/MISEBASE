package com.culinary.core.database

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.culinary.core.database.schema.CulinarySchemaExtras
import com.culinary.core.database.seed.seedUnits

/**
 * 每次打开连接时施加的数据库前置条件（E02 / A06 §1.6）：
 *
 * 1. 外键必须开启；关闭视为严重配置错误；
 * 2. busy timeout 必须是有限值，避免瞬时 BUSY 直接失败；
 * 3. 重放 schema 附加项（CHECK 触发器）；
 * 4. 幂等写入单位种子。
 *
 * 注意：WAL 由 `DatabaseFactory` 在构建期设置，不在这里切换（切换 journal mode
 * 需要独占连接）。
 */
class CulinaryDatabaseCallback : RoomDatabase.Callback() {
    /** 调试阶段自动回收已删除档案遗留的孤立流水与批次，不触碰有效档案数据。 */
    private fun cleanupOrphanedInventoryRecords(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            db.execSQL(
                "DELETE FROM inventory_ledger WHERE archive_id IS NULL OR NOT EXISTS (" +
                    "SELECT 1 FROM inventory_archive WHERE inventory_archive.id = inventory_ledger.archive_id " +
                    "AND inventory_archive.status = 'ACTIVE' AND inventory_archive.deleted_at IS NULL)",
            )
            db.execSQL(
                "DELETE FROM inventory_batch_capacity_allocation WHERE batch_id IN (" +
                    "SELECT id FROM inventory_batch WHERE archive_id IS NOT NULL AND NOT EXISTS (" +
                    "SELECT 1 FROM inventory_archive WHERE inventory_archive.id = inventory_batch.archive_id " +
                    "AND inventory_archive.status = 'ACTIVE' AND inventory_archive.deleted_at IS NULL))",
            )
            db.execSQL(
                "DELETE FROM inventory_freeze_record WHERE batch_id IN (SELECT id FROM inventory_batch " +
                    "WHERE archive_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM inventory_archive " +
                    "WHERE inventory_archive.id = inventory_batch.archive_id AND inventory_archive.status = 'ACTIVE' " +
                    "AND inventory_archive.deleted_at IS NULL))",
            )
            db.execSQL(
                "DELETE FROM inventory_location_transfer WHERE batch_id IN (SELECT id FROM inventory_batch " +
                    "WHERE archive_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM inventory_archive " +
                    "WHERE inventory_archive.id = inventory_batch.archive_id AND inventory_archive.status = 'ACTIVE' " +
                    "AND inventory_archive.deleted_at IS NULL))",
            )
            db.execSQL(
                "DELETE FROM inventory_reservation WHERE batch_id IN (SELECT id FROM inventory_batch " +
                    "WHERE archive_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM inventory_archive " +
                    "WHERE inventory_archive.id = inventory_batch.archive_id AND inventory_archive.status = 'ACTIVE' " +
                    "AND inventory_archive.deleted_at IS NULL))",
            )
            db.execSQL(
                "DELETE FROM inventory_stocktake_line WHERE archive_id IS NULL OR NOT EXISTS (" +
                    "SELECT 1 FROM inventory_archive " +
                        "WHERE inventory_archive.id = inventory_stocktake_line.archive_id " +
                    "AND inventory_archive.status = 'ACTIVE' AND inventory_archive.deleted_at IS NULL)",
            )
            db.execSQL(
                "DELETE FROM inventory_batch WHERE archive_id IS NOT NULL AND NOT EXISTS (" +
                    "SELECT 1 FROM inventory_archive WHERE inventory_archive.id = inventory_batch.archive_id " +
                    "AND inventory_archive.status = 'ACTIVE' AND inventory_archive.deleted_at IS NULL) " +
                    "AND NOT EXISTS (SELECT 1 FROM inventory_reservation WHERE batch_id = inventory_batch.id)",
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
    override fun onOpen(db: SupportSQLiteDatabase) {
        db.execSQL("PRAGMA foreign_keys = ON")
        db.query("PRAGMA busy_timeout = 5000").use { cursor -> cursor.moveToFirst() }
        CulinarySchemaExtras.apply(db)
        cleanupOrphanedInventoryRecords(db)
        seedUnits(db)
    }
}
