package com.culinary.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.culinary.core.database.converter.CoreConverters
import com.culinary.core.database.converter.CrossCuttingConverters
import com.culinary.core.database.converter.InventoryConverters
import com.culinary.core.database.converter.PlanConverters
import com.culinary.core.database.converter.ProcurementConverters
import com.culinary.core.database.dao.AppMetadataDao
import com.culinary.core.database.dao.ArchiveCategoryAssignmentDao
import com.culinary.core.database.dao.ArchiveCategoryDao
import com.culinary.core.database.dao.BackupRecordDao
import com.culinary.core.database.dao.BarcodeDao
import com.culinary.core.database.dao.CalculationRecordDao
import com.culinary.core.database.dao.ChangeLogDao
import com.culinary.core.database.dao.ChatDao
import com.culinary.core.database.dao.GoodsReceiptDao
import com.culinary.core.database.dao.GoodsReceiptItemDao
import com.culinary.core.database.dao.IdentityDao
import com.culinary.core.database.dao.ImageAssetDao
import com.culinary.core.database.dao.IngredientAliasDao
import com.culinary.core.database.dao.IngredientDao
import com.culinary.core.database.dao.IngredientUnitConversionDao
import com.culinary.core.database.dao.IngredientVersionDao
import com.culinary.core.database.dao.InventoryArchiveDao
import com.culinary.core.database.dao.InventoryArchiveProductDao
import com.culinary.core.database.dao.InventoryBatchDao
import com.culinary.core.database.dao.InventoryCapacityDao
import com.culinary.core.database.dao.InventoryIssueDao
import com.culinary.core.database.dao.InventoryLedgerDao
import com.culinary.core.database.dao.InventoryLifecycleDao
import com.culinary.core.database.dao.InventoryReservationDao
import com.culinary.core.database.dao.InventoryStocktakeDao
import com.culinary.core.database.dao.KitchenReferenceContentDao
import com.culinary.core.database.dao.KitchenReferenceDao
import com.culinary.core.database.dao.KitchenRelationDao
import com.culinary.core.database.dao.KitchenStudioRecordDao
import com.culinary.core.database.dao.MaterialRequirementDao
import com.culinary.core.database.dao.MaterialRequirementSourceDao
import com.culinary.core.database.dao.PendingStockDao
import com.culinary.core.database.dao.PlanSnapshotDao
import com.culinary.core.database.dao.ProcurementRequirementDao
import com.culinary.core.database.dao.ProductDao
import com.culinary.core.database.dao.ProductionPlanDao
import com.culinary.core.database.dao.ProductionPlanItemDao
import com.culinary.core.database.dao.PurchaseOrderDao
import com.culinary.core.database.dao.PurchaseOrderItemDao
import com.culinary.core.database.dao.RecipeComponentDao
import com.culinary.core.database.dao.RecipeDao
import com.culinary.core.database.dao.RecipeVersionDao
import com.culinary.core.database.dao.SauceComponentDao
import com.culinary.core.database.dao.SauceDao
import com.culinary.core.database.dao.SauceVersionDao
import com.culinary.core.database.dao.StorageLocationDao
import com.culinary.core.database.dao.SupplierDao
import com.culinary.core.database.dao.TemporaryBarcodeDao
import com.culinary.core.database.dao.UnitDao
import com.culinary.core.database.dao.WorkPlanDao
import com.culinary.core.database.entity.ActiveIdentitySessionEntity
import com.culinary.core.database.entity.AppMetadataEntity
import com.culinary.core.database.entity.ArchiveCategoryAssignmentEntity
import com.culinary.core.database.entity.ArchiveCategoryEntity
import com.culinary.core.database.entity.BackupRecordEntity
import com.culinary.core.database.entity.BarcodeEntity
import com.culinary.core.database.entity.CalculationRecordEntity
import com.culinary.core.database.entity.CalculationRecordLineEntity
import com.culinary.core.database.entity.ChangeLogEntity
import com.culinary.core.database.entity.ChatConversationEntity
import com.culinary.core.database.entity.ChatMessageEntity
import com.culinary.core.database.entity.ChatParticipantEntity
import com.culinary.core.database.entity.GoodsReceiptEntity
import com.culinary.core.database.entity.GoodsReceiptItemEntity
import com.culinary.core.database.entity.IdentityAccountEntity
import com.culinary.core.database.entity.IdentityInvitationEntity
import com.culinary.core.database.entity.IdentityMembershipEntity
import com.culinary.core.database.entity.IdentityMembershipRoleEntity
import com.culinary.core.database.entity.IdentityOrganizationEntity
import com.culinary.core.database.entity.IdentityRoleEntity
import com.culinary.core.database.entity.IdentityRolePermissionEntity
import com.culinary.core.database.entity.IdentityStoreEntity
import com.culinary.core.database.entity.ImageAssetEntity
import com.culinary.core.database.entity.IngredientAliasEntity
import com.culinary.core.database.entity.IngredientEntity
import com.culinary.core.database.entity.IngredientUnitConversionEntity
import com.culinary.core.database.entity.IngredientVersionEntity
import com.culinary.core.database.entity.InventoryArchiveEntity
import com.culinary.core.database.entity.InventoryArchiveProductEntity
import com.culinary.core.database.entity.InventoryBatchCapacityAllocationEntity
import com.culinary.core.database.entity.InventoryBatchEntity
import com.culinary.core.database.entity.InventoryCapacityCellEntity
import com.culinary.core.database.entity.InventoryFreezeRecordEntity
import com.culinary.core.database.entity.InventoryIssueSlipEntity
import com.culinary.core.database.entity.InventoryIssueSlipLineEntity
import com.culinary.core.database.entity.InventoryLedgerEntity
import com.culinary.core.database.entity.InventoryLocationTransferEntity
import com.culinary.core.database.entity.InventoryPrintJobEntity
import com.culinary.core.database.entity.InventoryReservationEntity
import com.culinary.core.database.entity.InventoryStocktakeEntity
import com.culinary.core.database.entity.InventoryStocktakeLineEntity
import com.culinary.core.database.entity.KitchenReferenceContentEntity
import com.culinary.core.database.entity.KitchenReferenceEntity
import com.culinary.core.database.entity.KitchenRelationEntity
import com.culinary.core.database.entity.KitchenStudioRecordEntity
import com.culinary.core.database.entity.MaterialRequirementEntity
import com.culinary.core.database.entity.MaterialRequirementSourceEntity
import com.culinary.core.database.entity.PendingStockDateAllocationEntity
import com.culinary.core.database.entity.PendingStockItemEntity
import com.culinary.core.database.entity.ProcurementRequirementEntity
import com.culinary.core.database.entity.ProductEntity
import com.culinary.core.database.entity.ProductionPlanEntity
import com.culinary.core.database.entity.ProductionPlanItemEntity
import com.culinary.core.database.entity.ProductionPlanSnapshotEntity
import com.culinary.core.database.entity.PurchaseOrderEntity
import com.culinary.core.database.entity.PurchaseOrderItemEntity
import com.culinary.core.database.entity.RecipeComponentEntity
import com.culinary.core.database.entity.RecipeEntity
import com.culinary.core.database.entity.RecipeVersionEntity
import com.culinary.core.database.entity.SauceComponentEntity
import com.culinary.core.database.entity.SauceEntity
import com.culinary.core.database.entity.SauceVersionEntity
import com.culinary.core.database.entity.StorageLocationEntity
import com.culinary.core.database.entity.SupplierEntity
import com.culinary.core.database.entity.TemporaryBarcodeEntity
import com.culinary.core.database.entity.TemporaryBarcodeHistoryEntity
import com.culinary.core.database.entity.UnitEntity
import com.culinary.core.database.entity.WorkPlanEntity

/** Single source of truth for Room and startup compatibility checks. */
const val CULINARY_DATABASE_SCHEMA_VERSION: Int = 26

/**
 * CULINARY 数据库（schema v21）。
 *
 * `exportSchema = true`：每个版本必须提交 `schemas/` JSON，迁移测试依赖它。
 * v2 新增计算记录与 recipe_version.servings；v3 新增 kitchen_reference；
 * v4 补充六库档案的扩展展示字段、测试种子标记和厨房关系表；
 * v5 增加酱汁编辑器的描述/难度/图注、步骤 JSON、原料名称覆盖与关系排序；
 * v6 新增六库分类树/档案分类归属与参考资料专业内容行；
 * v7 新增 recipe_version.steps_json（菜谱步骤标题/说明/时间，与酱汁同构）；
 * v8 新增 sauce_version/recipe_version 的最小制作范围数值与单位（可空，历史数据保持 null）。
 * v9 新增库存档案与档案-商品关联、批次生产日期/冻结/回收/临时标记、冻结与库位转移记录、
 * 出库单与明细、打印任务、盘点单与明细，并为批次/流水补充档案归属；历史数据按商品回填；
 * v10 新增独立食材历史快照表，旧食材按当前档案回填为 v01。
 * v12 为库存档案补齐独立商品身份、计量、批次、保质期及采购字段。
 * v13 新增库存档案默认保质期的数值与单位，供后续批次保质期计算使用；
 * v20 为每个库存批次增加独立、永久且唯一的 8 位批次标签编码；
 * v21 新增账号身份、组织/门店成员关系、岗位权限、管理员邀请与本机离线授权租约缓存；
 * v22 新增隔离的本地会话、参与者、消息缓存与离线待发送队列。
 */
@Suppress("TooManyFunctions")
@Database(
    entities = [
        UnitEntity::class,
        IngredientEntity::class,
        IngredientVersionEntity::class,
        IngredientAliasEntity::class,
        IngredientUnitConversionEntity::class,
        SauceEntity::class,
        SauceVersionEntity::class,
        SauceComponentEntity::class,
        RecipeEntity::class,
        RecipeVersionEntity::class,
        RecipeComponentEntity::class,
        SupplierEntity::class,
        ProductEntity::class,
        BarcodeEntity::class,
        StorageLocationEntity::class,
        InventoryBatchEntity::class,
        InventoryLedgerEntity::class,
        ProductionPlanEntity::class,
        ProductionPlanItemEntity::class,
        ProductionPlanSnapshotEntity::class,
        MaterialRequirementEntity::class,
        MaterialRequirementSourceEntity::class,
        InventoryReservationEntity::class,
        ProcurementRequirementEntity::class,
        PurchaseOrderEntity::class,
        PurchaseOrderItemEntity::class,
        GoodsReceiptEntity::class,
        GoodsReceiptItemEntity::class,
        ImageAssetEntity::class,
        ChangeLogEntity::class,
        BackupRecordEntity::class,
        AppMetadataEntity::class,
        CalculationRecordEntity::class,
        CalculationRecordLineEntity::class,
        KitchenReferenceEntity::class,
        KitchenReferenceContentEntity::class,
        KitchenRelationEntity::class,
        ArchiveCategoryEntity::class,
        ArchiveCategoryAssignmentEntity::class,
        InventoryArchiveEntity::class,
        InventoryArchiveProductEntity::class,
        InventoryFreezeRecordEntity::class,
        InventoryLocationTransferEntity::class,
        InventoryIssueSlipEntity::class,
        InventoryIssueSlipLineEntity::class,
        InventoryPrintJobEntity::class,
        InventoryStocktakeEntity::class,
        InventoryStocktakeLineEntity::class,
        PendingStockItemEntity::class,
        PendingStockDateAllocationEntity::class,
        InventoryCapacityCellEntity::class,
        InventoryBatchCapacityAllocationEntity::class,
        TemporaryBarcodeEntity::class,
        TemporaryBarcodeHistoryEntity::class,
        WorkPlanEntity::class,
        IdentityAccountEntity::class,
        IdentityOrganizationEntity::class,
        IdentityStoreEntity::class,
        IdentityMembershipEntity::class,
        IdentityRoleEntity::class,
        IdentityMembershipRoleEntity::class,
        IdentityRolePermissionEntity::class,
        IdentityInvitationEntity::class,
        ActiveIdentitySessionEntity::class,
        ChatConversationEntity::class,
        ChatParticipantEntity::class,
        ChatMessageEntity::class,
        KitchenStudioRecordEntity::class,
    ],
    version = CULINARY_DATABASE_SCHEMA_VERSION,
    exportSchema = true,
)
@TypeConverters(
    CoreConverters::class,
    InventoryConverters::class,
    PlanConverters::class,
    ProcurementConverters::class,
    CrossCuttingConverters::class,
)
abstract class CulinaryDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    abstract fun identityDao(): IdentityDao

    abstract fun unitDao(): UnitDao

    abstract fun ingredientDao(): IngredientDao

    abstract fun ingredientVersionDao(): IngredientVersionDao

    abstract fun ingredientAliasDao(): IngredientAliasDao

    abstract fun ingredientUnitConversionDao(): IngredientUnitConversionDao

    abstract fun sauceDao(): SauceDao

    abstract fun sauceVersionDao(): SauceVersionDao

    abstract fun sauceComponentDao(): SauceComponentDao

    abstract fun recipeDao(): RecipeDao

    abstract fun recipeVersionDao(): RecipeVersionDao

    abstract fun recipeComponentDao(): RecipeComponentDao

    abstract fun supplierDao(): SupplierDao

    abstract fun productDao(): ProductDao

    abstract fun barcodeDao(): BarcodeDao

    abstract fun storageLocationDao(): StorageLocationDao

    abstract fun inventoryBatchDao(): InventoryBatchDao

    abstract fun temporaryBarcodeDao(): TemporaryBarcodeDao

    abstract fun inventoryCapacityDao(): InventoryCapacityDao

    abstract fun inventoryLedgerDao(): InventoryLedgerDao

    abstract fun inventoryArchiveDao(): InventoryArchiveDao

    abstract fun inventoryArchiveProductDao(): InventoryArchiveProductDao

    abstract fun inventoryLifecycleDao(): InventoryLifecycleDao

    abstract fun inventoryIssueDao(): InventoryIssueDao

    abstract fun inventoryStocktakeDao(): InventoryStocktakeDao

    abstract fun pendingStockDao(): PendingStockDao

    abstract fun productionPlanDao(): ProductionPlanDao

    abstract fun workPlanDao(): WorkPlanDao

    abstract fun productionPlanItemDao(): ProductionPlanItemDao

    abstract fun planSnapshotDao(): PlanSnapshotDao

    abstract fun materialRequirementDao(): MaterialRequirementDao

    abstract fun materialRequirementSourceDao(): MaterialRequirementSourceDao

    abstract fun inventoryReservationDao(): InventoryReservationDao

    abstract fun procurementRequirementDao(): ProcurementRequirementDao

    abstract fun purchaseOrderDao(): PurchaseOrderDao

    abstract fun purchaseOrderItemDao(): PurchaseOrderItemDao

    abstract fun goodsReceiptDao(): GoodsReceiptDao

    abstract fun goodsReceiptItemDao(): GoodsReceiptItemDao

    abstract fun imageAssetDao(): ImageAssetDao

    abstract fun changeLogDao(): ChangeLogDao

    abstract fun backupRecordDao(): BackupRecordDao

    abstract fun appMetadataDao(): AppMetadataDao

    abstract fun calculationRecordDao(): CalculationRecordDao

    abstract fun kitchenReferenceDao(): KitchenReferenceDao

    abstract fun kitchenReferenceContentDao(): KitchenReferenceContentDao

    abstract fun kitchenStudioRecordDao(): KitchenStudioRecordDao

    abstract fun kitchenRelationDao(): KitchenRelationDao

    abstract fun archiveCategoryDao(): ArchiveCategoryDao

    abstract fun archiveCategoryAssignmentDao(): ArchiveCategoryAssignmentDao

    companion object {
        const val DATABASE_NAME: String = "culinary.db"
    }
}
