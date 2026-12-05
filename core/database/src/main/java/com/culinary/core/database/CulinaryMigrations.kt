package com.culinary.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.culinary.core.database.schema.CulinarySchemaExtras
import java.security.SecureRandom

/**
 * 数据库迁移。
 *
 * v1 → v2：新增计算记录，并为 recipe_version 增加 servings。
 * v2 → v3：只新增 kitchen_reference（烹饪技术 / 制作标准 / 储存标准），
 * 不改既有表、不移动既有数据。
 * v3 → v4：补充六库档案扩展字段、测试种子标记与档案关系表；旧行全部保持 null。
 * v4 → v5：酱汁编辑器所需的描述、难度、图注、步骤 JSON、原料名称覆盖与关系排序；
 * 只增加可空列或带默认值的列，不移动/重写既有数据。
 * v5 → v6：六库分类树/档案分类归属与参考资料专业内容行；新增表，不改旧表数据。
 * v7 → v8：酱汁/菜谱版本增加最小制作范围数值与单位；只加可空列，历史数据保持 null。
 * v8 → v9：库存档案/档案-商品关联、批次生产日期与冻结/回收/临时标记、冻结与库位转移记录、
 * 出库单与明细、打印任务、盘点单与明细；历史批次/流水按商品回填档案归属，不丢旧数据。
 */
internal object CulinaryMigrations {
    val MIGRATION_1_2: Migration = MIGRATION_1_2_IMPL

    val MIGRATION_2_3: Migration = MIGRATION_2_3_IMPL

    val MIGRATION_3_4: Migration = MIGRATION_3_4_IMPL

    val MIGRATION_4_5: Migration = MIGRATION_4_5_IMPL

    val MIGRATION_5_6: Migration = MIGRATION_5_6_IMPL
    val MIGRATION_6_7: Migration = MIGRATION_6_7_IMPL
    val MIGRATION_7_8: Migration = MIGRATION_7_8_IMPL
    val MIGRATION_8_9: Migration = MIGRATION_8_9_IMPL
    val MIGRATION_9_10: Migration = MIGRATION_9_10_IMPL
    val MIGRATION_10_11: Migration = MIGRATION_10_11_IMPL
    val MIGRATION_11_12: Migration = MIGRATION_11_12_IMPL
    val MIGRATION_12_13: Migration = MIGRATION_12_13_IMPL
    val MIGRATION_13_14: Migration = MIGRATION_13_14_IMPL
    val MIGRATION_14_15: Migration = MIGRATION_14_15_IMPL
    val MIGRATION_15_16: Migration = MIGRATION_15_16_IMPL
    val MIGRATION_16_17: Migration = MIGRATION_16_17_IMPL
    val MIGRATION_17_18: Migration = MIGRATION_17_18_IMPL
    val MIGRATION_18_19: Migration = MIGRATION_18_19_IMPL

    val MIGRATION_19_20: Migration = MIGRATION_19_20_IMPL
    val MIGRATION_20_21: Migration = IdentityMigrations.MIGRATION_20_21
    val MIGRATION_21_22: Migration = CHAT_MIGRATION_21_22
    val MIGRATION_22_23: Migration = KITCHEN_STUDIO_MIGRATION_22_23
    val MIGRATION_23_24: Migration = ISSUE_UNIT_MIGRATION_23_24
    val MIGRATION_24_25: Migration = STORAGE_LOCATION_ICON_MIGRATION_24_25

    /** v25 → v26：增加实际操作数量与单位快照，不改写历史流水。 */
    val MIGRATION_25_26: Migration = INVENTORY_LEDGER_OPERATION_SNAPSHOT_25_26

    /** v26 → v25：回退到旧版时重建流水表，保留 v25 全部字段与记录。 */
    val MIGRATION_26_25: Migration = INVENTORY_LEDGER_SNAPSHOT_DOWNGRADE_26_25

    val ALL: Array<Migration> =
        arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20,
            MIGRATION_20_21,
            MIGRATION_21_22,
            MIGRATION_22_23,
            MIGRATION_23_24,
            MIGRATION_24_25,
            MIGRATION_25_26,
            MIGRATION_26_25,
        )
}

private val MIGRATION_1_2_IMPL =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 先移除 v1 运行时创建、但不在 Room 导出 schema 中的部分索引；
            // 迁移校验通过后由 onOpen 按原定义重建。
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                "ALTER TABLE `recipe_version` ADD COLUMN `servings` INTEGER NOT NULL DEFAULT 1",
            )
            db.execSQL(CREATE_CALCULATION_RECORD)
            db.execSQL(CREATE_CALCULATION_RECORD_LINE)
            CREATE_INDICES.forEach(db::execSQL)
        }
    }

private val MIGRATION_2_3_IMPL =
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // v2 运行时同样会创建不在 Room 导出 schema 中的局部索引；
            // 迁移校验前移除，onOpen 会按原定义重建。
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(CREATE_KITCHEN_REFERENCE)
            CREATE_KITCHEN_REFERENCE_INDICES.forEach(db::execSQL)
        }
    }

private val MIGRATION_3_4_IMPL =
    object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // v3 打开时同样会重建运行时局部索引；Room v4 校验前必须先移除。
            CulinarySchemaExtras.dropPartialIndexes(db)
            SAUCE_V4_COLUMNS.forEach { db.execSQL("ALTER TABLE `sauce` ADD COLUMN $it") }
            INGREDIENT_V4_COLUMNS.forEach { db.execSQL("ALTER TABLE `ingredient` ADD COLUMN $it") }
            RECIPE_V4_COLUMNS.forEach { db.execSQL("ALTER TABLE `recipe` ADD COLUMN $it") }
            REFERENCE_V4_COLUMNS.forEach { db.execSQL("ALTER TABLE `kitchen_reference` ADD COLUMN $it") }
            V4_UNIQUE_SEED_INDICES.forEach(db::execSQL)
            db.execSQL(CREATE_KITCHEN_RELATION)
            CREATE_KITCHEN_RELATION_INDICES.forEach(db::execSQL)
        }
    }

private val MIGRATION_4_5_IMPL =
    object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // v4 连接打开时也会重建运行时局部索引；迁移校验前先移除。
            CulinarySchemaExtras.dropPartialIndexes(db)
            SAUCE_V5_COLUMNS.forEach { db.execSQL("ALTER TABLE `sauce` ADD COLUMN $it") }
            db.execSQL("ALTER TABLE `sauce_version` ADD COLUMN `steps_json` TEXT")
            SAUCE_COMPONENT_V5_COLUMNS.forEach {
                db.execSQL("ALTER TABLE `sauce_component` ADD COLUMN $it")
            }
            db.execSQL(
                "ALTER TABLE `kitchen_relation` ADD COLUMN `sort_order` INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

private val MIGRATION_5_6_IMPL =
    object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(CREATE_ARCHIVE_CATEGORY)
            db.execSQL(CREATE_ARCHIVE_CATEGORY_ASSIGNMENT)
            db.execSQL(CREATE_KITCHEN_REFERENCE_CONTENT)
            CREATE_ARCHIVE_CATEGORY_INDICES.forEach(db::execSQL)
            CREATE_ARCHIVE_CATEGORY_ASSIGNMENT_INDICES.forEach(db::execSQL)
            CREATE_KITCHEN_REFERENCE_CONTENT_INDICES.forEach(db::execSQL)
        }
    }

/**
 * v7：菜谱步骤结构化。只加可空列，不重建表、不改既有数据；
 * 读取端在 `steps_json` 为空时回退 `instructions_md`，历史菜谱步骤不丢失。
 */
private val MIGRATION_6_7_IMPL =
    object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `recipe_version` ADD COLUMN `steps_json` TEXT")
        }
    }

/**
 * v8：最小制作范围。只加可空列，不重建表、不改既有产量/难度/步骤数据；
 * 旧版本两列保持 null，UI 显示为未设置。
 */
private val MIGRATION_7_8_IMPL =
    object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `sauce_version` ADD COLUMN `min_range_qty` REAL")
            db.execSQL("ALTER TABLE `sauce_version` ADD COLUMN `min_range_unit_id` TEXT")
            db.execSQL("ALTER TABLE `recipe_version` ADD COLUMN `min_range_qty` REAL")
            db.execSQL("ALTER TABLE `recipe_version` ADD COLUMN `min_range_unit_id` TEXT")
            db.execSQL("ALTER TABLE `recipe` ADD COLUMN `notes` TEXT")
        }
    }

private const val CREATE_ARCHIVE_CATEGORY = """
    CREATE TABLE IF NOT EXISTS `archive_category` (
        `id` TEXT NOT NULL,
        `library` TEXT NOT NULL,
        `parent_id` TEXT,
        `name` TEXT NOT NULL,
        `normalized_name` TEXT NOT NULL,
        `english_name` TEXT,
        `sort_order` INTEGER NOT NULL,
        `status` TEXT NOT NULL,
        `test_batch` TEXT,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        `revision` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`parent_id`) REFERENCES `archive_category`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private val CREATE_ARCHIVE_CATEGORY_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_archive_category_library_parent_id_sort_order` " +
            "ON `archive_category` (`library`, `parent_id`, `sort_order`)",
        "CREATE INDEX IF NOT EXISTS `index_archive_category_test_batch` " +
            "ON `archive_category` (`test_batch`)",
    )

private const val CREATE_ARCHIVE_CATEGORY_ASSIGNMENT = """
    CREATE TABLE IF NOT EXISTS `archive_category_assignment` (
        `id` TEXT NOT NULL,
        `record_kind` TEXT NOT NULL,
        `record_id` TEXT NOT NULL,
        `category_id` TEXT NOT NULL,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`category_id`) REFERENCES `archive_category`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private val CREATE_ARCHIVE_CATEGORY_ASSIGNMENT_INDICES =
    listOf(
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_archive_category_assignment_record_kind_record_id` " +
            "ON `archive_category_assignment` (`record_kind`, `record_id`)",
        "CREATE INDEX IF NOT EXISTS `index_archive_category_assignment_category_id` " +
            "ON `archive_category_assignment` (`category_id`)",
    )

private const val CREATE_KITCHEN_REFERENCE_CONTENT = """
    CREATE TABLE IF NOT EXISTS `kitchen_reference_content` (
        `id` TEXT NOT NULL,
        `reference_id` TEXT NOT NULL,
        `section` TEXT NOT NULL,
        `label` TEXT,
        `value` TEXT NOT NULL,
        `sort_order` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`reference_id`) REFERENCES `kitchen_reference`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE
    )
"""

private val CREATE_KITCHEN_REFERENCE_CONTENT_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_kitchen_reference_content_reference_id_section_sort_order` " +
            "ON `kitchen_reference_content` (`reference_id`, `section`, `sort_order`)",
        "CREATE INDEX IF NOT EXISTS `index_kitchen_reference_content_reference_id` " +
            "ON `kitchen_reference_content` (`reference_id`)",
    )

private val SAUCE_V5_COLUMNS =
    listOf(
        "`description` TEXT",
        "`difficulty` TEXT",
        "`hero_caption` TEXT",
    )

private val SAUCE_COMPONENT_V5_COLUMNS =
    listOf(
        "`label_override` TEXT",
        "`label_override_en` TEXT",
    )

private val SAUCE_V4_COLUMNS =
    listOf(
        "`english_name` TEXT",
        "`main_ingredients` TEXT",
        "`preparation_summary` TEXT",
        "`key_parameters` TEXT",
        "`adjustable_notes` TEXT",
        "`seed_note` TEXT",
        "`seed_id` TEXT",
        "`seed_version` TEXT",
    )

private val INGREDIENT_V4_COLUMNS =
    listOf(
        "`english_name` TEXT",
        "`example_products` TEXT",
        "`seed_note` TEXT",
        "`seed_id` TEXT",
        "`seed_version` TEXT",
    )

private val RECIPE_V4_COLUMNS =
    listOf(
        "`english_name` TEXT",
        "`allergen_notes` TEXT",
        "`seed_note` TEXT",
        "`seed_id` TEXT",
        "`seed_version` TEXT",
    )

private val REFERENCE_V4_COLUMNS =
    listOf(
        "`english_name` TEXT",
        "`seed_note` TEXT",
        "`seed_id` TEXT",
        "`seed_version` TEXT",
    )

private val V4_UNIQUE_SEED_INDICES =
    listOf(
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_sauce_seed_id` ON `sauce` (`seed_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_ingredient_seed_id` ON `ingredient` (`seed_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_recipe_seed_id` ON `recipe` (`seed_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_kitchen_reference_seed_id` " +
            "ON `kitchen_reference` (`seed_id`)",
    )

private const val CREATE_KITCHEN_RELATION = """
    CREATE TABLE IF NOT EXISTS `kitchen_relation` (
        `id` TEXT NOT NULL,
        `source_record_id` TEXT NOT NULL,
        `source_kind` TEXT NOT NULL,
        `target_record_id` TEXT NOT NULL,
        `target_kind` TEXT NOT NULL,
        `target_label` TEXT NOT NULL,
        `relation_label` TEXT NOT NULL,
        `seed_version` TEXT,
        `created_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`)
    )
"""

private val CREATE_KITCHEN_RELATION_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_kitchen_relation_source_record_id` " +
            "ON `kitchen_relation` (`source_record_id`)",
        "CREATE INDEX IF NOT EXISTS `index_kitchen_relation_target_record_id` " +
            "ON `kitchen_relation` (`target_record_id`)",
        "CREATE INDEX IF NOT EXISTS `index_kitchen_relation_seed_version` " +
            "ON `kitchen_relation` (`seed_version`)",
    )

private const val CREATE_KITCHEN_REFERENCE = """
    CREATE TABLE IF NOT EXISTS `kitchen_reference` (
        `id` TEXT NOT NULL,
        `kind` TEXT NOT NULL,
        `name` TEXT NOT NULL,
        `normalized_name` TEXT NOT NULL,
        `category` TEXT,
        `description` TEXT,
        `status` TEXT NOT NULL,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        `deleted_at` INTEGER,
        `revision` INTEGER NOT NULL,
        PRIMARY KEY(`id`)
    )
"""

private val CREATE_KITCHEN_REFERENCE_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_kitchen_reference_kind` " +
            "ON `kitchen_reference` (`kind`)",
        "CREATE INDEX IF NOT EXISTS `index_kitchen_reference_status` " +
            "ON `kitchen_reference` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_kitchen_reference_kind_normalized_name` " +
            "ON `kitchen_reference` (`kind`, `normalized_name`)",
    )

private const val CREATE_CALCULATION_RECORD = """
    CREATE TABLE IF NOT EXISTS `calculation_record` (
        `id` TEXT NOT NULL,
        `recipe_version_id` TEXT NOT NULL,
        `servings` REAL NOT NULL,
        `engine_version` TEXT NOT NULL,
        `payload_hash` TEXT NOT NULL,
        `status` TEXT NOT NULL,
        `created_at` INTEGER NOT NULL,
        `confirmed_at` INTEGER,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`recipe_version_id`) REFERENCES `recipe_version`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private const val CREATE_CALCULATION_RECORD_LINE = """
    CREATE TABLE IF NOT EXISTS `calculation_record_line` (
        `id` TEXT NOT NULL,
        `calculation_record_id` TEXT NOT NULL,
        `line_no` INTEGER NOT NULL,
        `ingredient_id` TEXT NOT NULL,
        `quantity` REAL NOT NULL,
        `unit_id` TEXT NOT NULL,
        `is_optional` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`calculation_record_id`) REFERENCES `calculation_record`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE,
        FOREIGN KEY(`ingredient_id`) REFERENCES `ingredient`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`unit_id`) REFERENCES `unit`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private val CREATE_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_calculation_record_recipe_version_id` " +
            "ON `calculation_record` (`recipe_version_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_calculation_record_payload_hash` " +
            "ON `calculation_record` (`payload_hash`)",
        "CREATE INDEX IF NOT EXISTS `index_calculation_record_recipe_version_id_created_at` " +
            "ON `calculation_record` (`recipe_version_id`, `created_at`)",
        "CREATE INDEX IF NOT EXISTS `index_calculation_record_status` " +
            "ON `calculation_record` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_calculation_record_line_calculation_record_id` " +
            "ON `calculation_record_line` (`calculation_record_id`)",
        "CREATE INDEX IF NOT EXISTS `index_calculation_record_line_ingredient_id` " +
            "ON `calculation_record_line` (`ingredient_id`)",
        "CREATE INDEX IF NOT EXISTS `index_calculation_record_line_unit_id` " +
            "ON `calculation_record_line` (`unit_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS " +
            "`index_calculation_record_line_calculation_record_id_line_no` " +
            "ON `calculation_record_line` (`calculation_record_id`, `line_no`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS " +
            "`index_calculation_record_line_calculation_record_id_ingredient_id_unit_id` " +
            "ON `calculation_record_line` (`calculation_record_id`, `ingredient_id`, `unit_id`)",
    )

// ---------------------------------------------------------------------------
// v8 → v9：库存档案化（MB-INV 任务书 §22）
// ---------------------------------------------------------------------------

private val MIGRATION_8_9_IMPL =
    object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Room 只校验表/列/索引/外键，不校验触发器；部分索引必须先移除，
            // 由 onOpen 的 CulinarySchemaExtras.apply 按原定义重建。
            CulinarySchemaExtras.dropPartialIndexes(db)

            // product_id 在 v9 变为可空（酱汁现货批次没有采购商品），
            // SQLite 无法直接放宽 NOT NULL，只能重建表；defer_foreign_keys
            // 让"建新表→搬数据→删旧表→改名"在提交时一次性校验外键。
            db.execSQL("PRAGMA defer_foreign_keys = 1")
            db.execSQL(CREATE_INVENTORY_BATCH_V9)
            db.execSQL(COPY_INVENTORY_BATCH_V9)
            db.execSQL(CREATE_INVENTORY_LEDGER_V9)
            db.execSQL(COPY_INVENTORY_LEDGER_V9)
            db.execSQL("DROP TABLE `inventory_ledger`")
            db.execSQL("DROP TABLE `inventory_batch`")
            db.execSQL("ALTER TABLE `inventory_batch_v9` RENAME TO `inventory_batch`")
            db.execSQL("ALTER TABLE `inventory_ledger_v9` RENAME TO `inventory_ledger`")
            V9_BATCH_LEDGER_INDICES.forEach(db::execSQL)

            db.execSQL(CREATE_INVENTORY_ARCHIVE)
            db.execSQL(CREATE_INVENTORY_ARCHIVE_PRODUCT)
            db.execSQL(CREATE_INVENTORY_FREEZE_RECORD)
            db.execSQL(CREATE_INVENTORY_LOCATION_TRANSFER)
            db.execSQL(CREATE_INVENTORY_ISSUE_SLIP)
            db.execSQL(CREATE_INVENTORY_ISSUE_SLIP_LINE)
            db.execSQL(CREATE_INVENTORY_PRINT_JOB)
            db.execSQL(CREATE_INVENTORY_STOCKTAKE)
            db.execSQL(CREATE_INVENTORY_STOCKTAKE_LINE)
            V9_INDICES.forEach(db::execSQL)
            V9_ARCHIVE_BACKFILL.forEach(db::execSQL)

            // CHECK 与 append-only 触发器随旧表删除；onOpen 的 CulinarySchemaExtras.apply
            // 会用新谓词重建，旧状态约束不会再拦住 FROZEN/RECYCLED。
        }
    }

/** v10 → v11：增加食材烹饪用途与可食用部分，旧档案和历史快照数据保持不变。 */
private val MIGRATION_10_11_IMPL =
    object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `ingredient` ADD COLUMN `culinary_use` TEXT")
            db.execSQL("ALTER TABLE `ingredient` ADD COLUMN `edible_parts` TEXT")
            db.execSQL("ALTER TABLE `ingredient_version` ADD COLUMN `culinary_use` TEXT")
            db.execSQL("ALTER TABLE `ingredient_version` ADD COLUMN `edible_parts` TEXT")
        }
    }

/** v11 → v12：库存档案字段独立持久化。 */
private val MIGRATION_11_12_IMPL =
    object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `brand` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `product_specification` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `product_code` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `barcode` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `purchase_unit_id` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `purchase_specification` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `unit_conversion` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `measurement_precision` INTEGER")
            db.execSQL(
                "ALTER TABLE `inventory_archive` ADD COLUMN `batch_management_enabled` INTEGER NOT NULL DEFAULT 1",
            )
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `shelf_life_enabled` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `shelf_life_calculation_method` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `shelf_life_days` INTEGER")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `opened_shelf_life_days` INTEGER")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `track_opened_date` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `supplier_name` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `purchase_price_minor` INTEGER")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `purchase_price_unit` TEXT")
            db.execSQL(
                "UPDATE `inventory_archive` SET `brand` = (SELECT p.`brand` FROM `inventory_archive_product` ap JOIN `product` p ON p.`id` = ap.`product_id` WHERE ap.`archive_id` = `inventory_archive`.`id` ORDER BY ap.`is_default` DESC, ap.`created_at` ASC LIMIT 1)",
            )
            db.execSQL(
                "UPDATE `inventory_archive` SET `product_specification` = (SELECT p.`package_label` FROM `inventory_archive_product` ap JOIN `product` p ON p.`id` = ap.`product_id` WHERE ap.`archive_id` = `inventory_archive`.`id` ORDER BY ap.`is_default` DESC, ap.`created_at` ASC LIMIT 1)",
            )
            db.execSQL(
                "UPDATE `inventory_archive` SET `product_code` = (SELECT p.`sku` FROM `inventory_archive_product` ap JOIN `product` p ON p.`id` = ap.`product_id` WHERE ap.`archive_id` = `inventory_archive`.`id` ORDER BY ap.`is_default` DESC, ap.`created_at` ASC LIMIT 1)",
            )
            db.execSQL(
                "UPDATE `inventory_archive` SET `supplier_name` = (SELECT s.`name` FROM `inventory_archive_product` ap JOIN `product` p ON p.`id` = ap.`product_id` LEFT JOIN `supplier` s ON s.`id` = p.`supplier_id` WHERE ap.`archive_id` = `inventory_archive`.`id` ORDER BY ap.`is_default` DESC, ap.`created_at` ASC LIMIT 1)",
            )
            db.execSQL(
                "UPDATE `inventory_archive` SET `shelf_life_days` = (SELECT p.`shelf_life_days` FROM `inventory_archive_product` ap JOIN `product` p ON p.`id` = ap.`product_id` WHERE ap.`archive_id` = `inventory_archive`.`id` ORDER BY ap.`is_default` DESC, ap.`created_at` ASC LIMIT 1)",
            )
            db.execSQL(
                "UPDATE `inventory_archive` SET `purchase_price_minor` = (SELECT p.`last_unit_price_minor` FROM `inventory_archive_product` ap JOIN `product` p ON p.`id` = ap.`product_id` WHERE ap.`archive_id` = `inventory_archive`.`id` ORDER BY ap.`is_default` DESC, ap.`created_at` ASC LIMIT 1)",
            )
            db.execSQL(
                "UPDATE `inventory_archive` SET `shelf_life_enabled` = CASE WHEN `shelf_life_days` IS NOT NULL THEN 1 ELSE 0 END",
            )
        }
    }

/** v12 → v13：为库存档案增加独立的默认保质期数值与单位，不触碰既有期限/批次数据。 */
private val MIGRATION_12_13_IMPL =
    object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `default_shelf_life_value` INTEGER")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `default_shelf_life_unit` TEXT")
        }
    }

private const val CREATE_INVENTORY_ARCHIVE = """
    CREATE TABLE IF NOT EXISTS `inventory_archive` (
        `id` TEXT NOT NULL,
        `name` TEXT NOT NULL,
        `normalized_name` TEXT NOT NULL,
        `english_name` TEXT,
        `category_id` TEXT,
        `archive_kind` TEXT NOT NULL,
        `sauce_id` TEXT,
        `stock_unit_id` TEXT NOT NULL,
        `minimum_stock` REAL,
        `target_stock` REAL,
        `image_uri` TEXT,
        `storage_method` TEXT,
        `storage_temperature` TEXT,
        `default_location_id` TEXT,
        `description` TEXT,
        `status` TEXT NOT NULL,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        `deleted_at` INTEGER,
        `revision` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`category_id`) REFERENCES `archive_category`(`id`)
            ON UPDATE NO ACTION ON DELETE SET NULL,
        FOREIGN KEY(`sauce_id`) REFERENCES `sauce`(`id`)
            ON UPDATE NO ACTION ON DELETE SET NULL,
        FOREIGN KEY(`stock_unit_id`) REFERENCES `unit`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`default_location_id`) REFERENCES `storage_location`(`id`)
            ON UPDATE NO ACTION ON DELETE SET NULL
    )
"""

private const val CREATE_INVENTORY_ARCHIVE_PRODUCT = """
    CREATE TABLE IF NOT EXISTS `inventory_archive_product` (
        `id` TEXT NOT NULL,
        `archive_id` TEXT NOT NULL,
        `product_id` TEXT NOT NULL,
        `conversion_ratio` REAL NOT NULL,
        `is_default` INTEGER NOT NULL,
        `created_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`archive_id`) REFERENCES `inventory_archive`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE,
        FOREIGN KEY(`product_id`) REFERENCES `product`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private const val CREATE_INVENTORY_FREEZE_RECORD = """
    CREATE TABLE IF NOT EXISTS `inventory_freeze_record` (
        `id` TEXT NOT NULL,
        `batch_id` TEXT NOT NULL,
        `action` TEXT NOT NULL,
        `reason` TEXT NOT NULL,
        `operator` TEXT,
        `occurred_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`batch_id`) REFERENCES `inventory_batch`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private const val CREATE_INVENTORY_LOCATION_TRANSFER = """
    CREATE TABLE IF NOT EXISTS `inventory_location_transfer` (
        `id` TEXT NOT NULL,
        `batch_id` TEXT NOT NULL,
        `from_location_id` TEXT NOT NULL,
        `to_location_id` TEXT NOT NULL,
        `quantity` REAL NOT NULL,
        `note` TEXT,
        `occurred_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`batch_id`) REFERENCES `inventory_batch`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`from_location_id`) REFERENCES `storage_location`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`to_location_id`) REFERENCES `storage_location`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private const val CREATE_INVENTORY_ISSUE_SLIP = """
    CREATE TABLE IF NOT EXISTS `inventory_issue_slip` (
        `id` TEXT NOT NULL,
        `slip_no` TEXT NOT NULL,
        `type` TEXT NOT NULL,
        `status` TEXT NOT NULL,
        `recipe_version_id` TEXT,
        `recipe_name` TEXT,
        `total_lines` INTEGER NOT NULL,
        `idempotency_key` TEXT NOT NULL,
        `note` TEXT,
        `operator` TEXT,
        `occurred_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`)
    )
"""

private const val CREATE_INVENTORY_ISSUE_SLIP_LINE = """
    CREATE TABLE IF NOT EXISTS `inventory_issue_slip_line` (
        `id` TEXT NOT NULL,
        `slip_id` TEXT NOT NULL,
        `line_no` INTEGER NOT NULL,
        `archive_id` TEXT NOT NULL,
        `archive_name` TEXT NOT NULL,
        `batch_id` TEXT NOT NULL,
        `batch_code` TEXT,
        `location_id` TEXT NOT NULL,
        `location_name` TEXT,
        `quantity` REAL NOT NULL,
        `unit_id` TEXT NOT NULL,
        `unit_symbol` TEXT NOT NULL,
        `role` TEXT NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`slip_id`) REFERENCES `inventory_issue_slip`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE
    )
"""

private const val CREATE_INVENTORY_PRINT_JOB = """
    CREATE TABLE IF NOT EXISTS `inventory_print_job` (
        `id` TEXT NOT NULL,
        `kind` TEXT NOT NULL,
        `ref_type` TEXT NOT NULL,
        `ref_id` TEXT NOT NULL,
        `status` TEXT NOT NULL,
        `attempts` INTEGER NOT NULL,
        `reprint_count` INTEGER NOT NULL,
        `last_error` TEXT,
        `paper_width_mm` INTEGER NOT NULL,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        `printed_at` INTEGER,
        PRIMARY KEY(`id`)
    )
"""

private const val CREATE_INVENTORY_STOCKTAKE = """
    CREATE TABLE IF NOT EXISTS `inventory_stocktake` (
        `id` TEXT NOT NULL,
        `scope_type` TEXT NOT NULL,
        `scope_ref` TEXT,
        `scope_label` TEXT,
        `status` TEXT NOT NULL,
        `note` TEXT,
        `line_count` INTEGER NOT NULL,
        `diff_count` INTEGER NOT NULL,
        `created_at` INTEGER NOT NULL,
        `confirmed_at` INTEGER,
        PRIMARY KEY(`id`)
    )
"""

private const val CREATE_INVENTORY_STOCKTAKE_LINE = """
    CREATE TABLE IF NOT EXISTS `inventory_stocktake_line` (
        `id` TEXT NOT NULL,
        `stocktake_id` TEXT NOT NULL,
        `line_no` INTEGER NOT NULL,
        `archive_id` TEXT NOT NULL,
        `archive_name` TEXT NOT NULL,
        `batch_id` TEXT NOT NULL,
        `batch_code` TEXT,
        `location_name` TEXT,
        `book_qty` REAL NOT NULL,
        `counted_qty` REAL NOT NULL,
        `unit_id` TEXT NOT NULL,
        `unit_symbol` TEXT NOT NULL,
        `frozen` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`stocktake_id`) REFERENCES `inventory_stocktake`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE
    )
"""

private val V9_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_category_id` ON `inventory_archive` (`category_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_archive_kind` ON `inventory_archive` (`archive_kind`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_status` ON `inventory_archive` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_sauce_id` ON `inventory_archive` (`sauce_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_stock_unit_id` ON `inventory_archive` (`stock_unit_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_default_location_id` " +
            "ON `inventory_archive` (`default_location_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_normalized_name` " +
            "ON `inventory_archive` (`normalized_name`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_archive_product_archive_id_product_id` " +
            "ON `inventory_archive_product` (`archive_id`, `product_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_archive_product_product_id` " +
            "ON `inventory_archive_product` (`product_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_freeze_record_batch_id_occurred_at` " +
            "ON `inventory_freeze_record` (`batch_id`, `occurred_at`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_freeze_record_action` " +
            "ON `inventory_freeze_record` (`action`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_location_transfer_batch_id_occurred_at` " +
            "ON `inventory_location_transfer` (`batch_id`, `occurred_at`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_location_transfer_from_location_id` " +
            "ON `inventory_location_transfer` (`from_location_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_location_transfer_to_location_id` " +
            "ON `inventory_location_transfer` (`to_location_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_issue_slip_slip_no` " +
            "ON `inventory_issue_slip` (`slip_no`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_issue_slip_idempotency_key` " +
            "ON `inventory_issue_slip` (`idempotency_key`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_issue_slip_occurred_at` " +
            "ON `inventory_issue_slip` (`occurred_at`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_issue_slip_recipe_version_id` " +
            "ON `inventory_issue_slip` (`recipe_version_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_issue_slip_line_slip_id_line_no` " +
            "ON `inventory_issue_slip_line` (`slip_id`, `line_no`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_issue_slip_line_batch_id` " +
            "ON `inventory_issue_slip_line` (`batch_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_issue_slip_line_archive_id` " +
            "ON `inventory_issue_slip_line` (`archive_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_print_job_ref_type_ref_id` " +
            "ON `inventory_print_job` (`ref_type`, `ref_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_print_job_status` " +
            "ON `inventory_print_job` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_print_job_kind` " +
            "ON `inventory_print_job` (`kind`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_stocktake_status` " +
            "ON `inventory_stocktake` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_stocktake_created_at` " +
            "ON `inventory_stocktake` (`created_at`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_stocktake_line_stocktake_id_line_no` " +
            "ON `inventory_stocktake_line` (`stocktake_id`, `line_no`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_stocktake_line_batch_id` " +
            "ON `inventory_stocktake_line` (`batch_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_stocktake_line_archive_id` " +
            "ON `inventory_stocktake_line` (`archive_id`)",
    )

private const val CREATE_INVENTORY_BATCH_V9 = """
    CREATE TABLE IF NOT EXISTS `inventory_batch_v9` (
        `id` TEXT NOT NULL,
        `product_id` TEXT,
        `archive_id` TEXT,
        `location_id` TEXT NOT NULL,
        `batch_code` TEXT,
        `received_at` INTEGER NOT NULL,
        `production_date` TEXT,
        `expiry_date` TEXT,
        `quantity_on_hand` REAL NOT NULL,
        `quantity_reserved` REAL NOT NULL,
        `stock_unit_id` TEXT NOT NULL,
        `unit_cost_minor` INTEGER,
        `currency_code` TEXT NOT NULL,
        `source_type` TEXT,
        `source_id` TEXT,
        `status` TEXT NOT NULL,
        `frozen_at` INTEGER,
        `frozen_reason` TEXT,
        `recycled_at` INTEGER,
        `is_temporary` INTEGER NOT NULL DEFAULT 0,
        `temporary_since` INTEGER,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        `revision` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`product_id`) REFERENCES `product`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`location_id`) REFERENCES `storage_location`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`stock_unit_id`) REFERENCES `unit`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private const val COPY_INVENTORY_BATCH_V9 = """
    INSERT INTO `inventory_batch_v9` (
        `id`, `product_id`, `archive_id`, `location_id`, `batch_code`, `received_at`,
        `production_date`, `expiry_date`, `quantity_on_hand`, `quantity_reserved`,
        `stock_unit_id`, `unit_cost_minor`, `currency_code`, `source_type`, `source_id`,
        `status`, `frozen_at`, `frozen_reason`, `recycled_at`, `is_temporary`,
        `temporary_since`, `created_at`, `updated_at`, `revision`)
    SELECT
        `id`, `product_id`, 'arch_' || `product_id`, `location_id`, `batch_code`,
        `received_at`, NULL, `expiry_date`, `quantity_on_hand`, `quantity_reserved`,
        `stock_unit_id`, `unit_cost_minor`, `currency_code`, `source_type`, `source_id`,
        `status`, NULL, NULL, NULL, 0, NULL, `created_at`, `updated_at`, `revision`
    FROM `inventory_batch`
"""

private const val CREATE_INVENTORY_LEDGER_V9 = """
    CREATE TABLE IF NOT EXISTS `inventory_ledger_v9` (
        `id` TEXT NOT NULL,
        `batch_id` TEXT NOT NULL,
        `product_id` TEXT,
        `archive_id` TEXT,
        `location_id` TEXT NOT NULL,
        `type` TEXT NOT NULL,
        `on_hand_delta` REAL NOT NULL,
        `reserved_delta` REAL NOT NULL,
        `stock_unit_id` TEXT NOT NULL,
        `on_hand_after` REAL NOT NULL,
        `reserved_after` REAL NOT NULL,
        `from_location_id` TEXT,
        `to_location_id` TEXT,
        `reference_type` TEXT,
        `reference_id` TEXT,
        `idempotency_key` TEXT NOT NULL,
        `note` TEXT,
        `operator` TEXT,
        `print_job_id` TEXT,
        `occurred_at` INTEGER NOT NULL,
        `created_at` INTEGER NOT NULL,
        PRIMARY KEY(`id`),
        FOREIGN KEY(`batch_id`) REFERENCES `inventory_batch`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`product_id`) REFERENCES `product`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`location_id`) REFERENCES `storage_location`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT,
        FOREIGN KEY(`stock_unit_id`) REFERENCES `unit`(`id`)
            ON UPDATE NO ACTION ON DELETE RESTRICT
    )
"""

private const val COPY_INVENTORY_LEDGER_V9 = """
    INSERT INTO `inventory_ledger_v9` (
        `id`, `batch_id`, `product_id`, `archive_id`, `location_id`, `type`,
        `on_hand_delta`, `reserved_delta`, `stock_unit_id`, `on_hand_after`,
        `reserved_after`, `from_location_id`, `to_location_id`, `reference_type`,
        `reference_id`, `idempotency_key`, `note`, `operator`, `print_job_id`,
        `occurred_at`, `created_at`)
    SELECT
        `id`, `batch_id`, `product_id`, 'arch_' || `product_id`, `location_id`, `type`,
        `on_hand_delta`, `reserved_delta`, `stock_unit_id`, `on_hand_after`,
        `reserved_after`, `from_location_id`, `to_location_id`, `reference_type`,
        `reference_id`, `idempotency_key`, `note`, NULL, NULL,
        `occurred_at`, `created_at`
    FROM `inventory_ledger`
"""

private val V9_BATCH_LEDGER_INDICES =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_inventory_batch_product_id_status` " +
            "ON `inventory_batch` (`product_id`, `status`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_batch_expiry_date` " +
            "ON `inventory_batch` (`expiry_date`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_batch_location_id` " +
            "ON `inventory_batch` (`location_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_batch_stock_unit_id` " +
            "ON `inventory_batch` (`stock_unit_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_batch_id_occurred_at` " +
            "ON `inventory_ledger` (`batch_id`, `occurred_at`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_product_id_occurred_at` " +
            "ON `inventory_ledger` (`product_id`, `occurred_at`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_reference_type_reference_id` " +
            "ON `inventory_ledger` (`reference_type`, `reference_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_location_id` " +
            "ON `inventory_ledger` (`location_id`)",
        "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_stock_unit_id` " +
            "ON `inventory_ledger` (`stock_unit_id`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_ledger_idempotency_key` " +
            "ON `inventory_ledger` (`idempotency_key`)",
    )

/**
 * 回填：每个采购商品生成一个同名库存档案（`arch_<product_id>`），
 * 旧批次与旧流水已在重建表时按商品挂到档案上。旧数据一行不丢。
 */
private val V9_ARCHIVE_BACKFILL =
    listOf(
        "INSERT OR IGNORE INTO `inventory_archive` (" +
            "`id`, `name`, `normalized_name`, `archive_kind`, `stock_unit_id`, " +
            "`default_location_id`, `status`, `created_at`, `updated_at`, `revision`) " +
            "SELECT 'arch_' || `id`, `name`, `normalized_name`, 'INGREDIENT', `stock_unit_id`, " +
            "`default_location_id`, 'ACTIVE', `created_at`, `updated_at`, 1 FROM `product`",
        "INSERT OR IGNORE INTO `inventory_archive_product` (" +
            "`id`, `archive_id`, `product_id`, `conversion_ratio`, `is_default`, `created_at`) " +
            "SELECT 'ap_' || `id`, 'arch_' || `id`, `id`, 1.0, 1, `created_at` FROM `product`",
    )

/** v9 → v10：新增食材专属不可变历史快照表，不修改现有档案及其他库。 */
private val MIGRATION_9_10_IMPL =
    object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ingredient_version` (
                    `id` TEXT NOT NULL,
                    `ingredient_id` TEXT NOT NULL,
                    `version_no` INTEGER NOT NULL,
                    `name` TEXT NOT NULL,
                    `normalized_name` TEXT NOT NULL,
                    `scientific_name` TEXT,
                    `category` TEXT,
                    `description` TEXT,
                    `flavor_profile` TEXT,
                    `seasonality` TEXT,
                    `origin` TEXT,
                    `selection_notes` TEXT,
                    `storage_notes` TEXT,
                    `prep_notes` TEXT,
                    `allergen_notes` TEXT,
                    `default_unit_id` TEXT,
                    `english_name` TEXT,
                    `example_products` TEXT,
                    `seed_note` TEXT,
                    `seed_id` TEXT,
                    `seed_version` TEXT,
                    `ingredient_status` TEXT NOT NULL,
                    `source_created_at` INTEGER NOT NULL,
                    `source_updated_at` INTEGER NOT NULL,
                    `source_deleted_at` INTEGER,
                    `source_revision` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_ingredient_version_ingredient_id_version_no` " +
                    "ON `ingredient_version` (`ingredient_id`, `version_no`)",
            )
            // 迁移时为既有食材建立真实 v01 快照，避免老档案出现空历史。
            db.execSQL(
                """
                INSERT INTO `ingredient_version` (
                    `id`, `ingredient_id`, `version_no`, `name`, `normalized_name`,
                    `scientific_name`, `category`, `description`, `flavor_profile`,
                    `seasonality`, `origin`, `selection_notes`, `storage_notes`,
                    `prep_notes`, `allergen_notes`, `default_unit_id`, `english_name`,
                    `example_products`, `seed_note`, `seed_id`, `seed_version`, `ingredient_status`,
                    `source_created_at`, `source_updated_at`, `source_deleted_at`, `source_revision`,
                    `status`, `created_at`
                )
                SELECT
                    `id` || '-v01', `id`, 1, `name`, `normalized_name`,
                    `scientific_name`, `category`, `description`, `flavor_profile`,
                    `seasonality`, `origin`, `selection_notes`, `storage_notes`,
                    `prep_notes`, `allergen_notes`, `default_unit_id`, `english_name`,
                    `example_products`, `seed_note`, `seed_id`, `seed_version`, `status`,
                    `created_at`, `updated_at`, `deleted_at`, `revision`, 'PUBLISHED', `updated_at`
                FROM `ingredient`
                """.trimIndent(),
            )
        }
    }

/**
 * v13 → v14：独立扫码待入库清单与生产日期分组。
 * 待入库数据不写正式批次/库存流水；仅在用户确认入库时转为正式库存。
 */
private val MIGRATION_13_14_IMPL =
    object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pending_stock_item` (
                    `id` TEXT NOT NULL,
                    `archive_id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `brand` TEXT,
                    `category_name` TEXT,
                    `specification` TEXT,
                    `image_uri` TEXT,
                    `stock_unit_id` TEXT NOT NULL,
                    `source_product_id` TEXT,
                    `quantity` REAL NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`archive_id`) REFERENCES `inventory_archive`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`stock_unit_id`) REFERENCES `unit`(`id`)
                        ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`source_product_id`) REFERENCES `product`(`id`)
                        ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pending_stock_date_allocation` (
                    `id` TEXT NOT NULL,
                    `item_id` TEXT NOT NULL,
                    `production_date` TEXT NOT NULL,
                    `quantity` REAL NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`item_id`) REFERENCES `pending_stock_item`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pending_stock_item_archive_id` ON `pending_stock_item` (`archive_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pending_stock_item_sort_order` ON `pending_stock_item` (`sort_order`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pending_stock_item_stock_unit_id` ON `pending_stock_item` (`stock_unit_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pending_stock_item_source_product_id` ON `pending_stock_item` (`source_product_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pending_stock_date_allocation_item_id` ON `pending_stock_date_allocation` (`item_id`)",
            )
        }
    }

/** v14 → v15：为待入库的每个生产日期分组单独保存库位；历史行保持 null，要求用户显式选择。 */
private val MIGRATION_14_15_IMPL =
    object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                "ALTER TABLE `pending_stock_date_allocation` " +
                    "ADD COLUMN `location_id` TEXT REFERENCES `storage_location`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE RESTRICT",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pending_stock_date_allocation_location_id` " +
                    "ON `pending_stock_date_allocation` (`location_id`)",
            )
        }
    }

/** v15 → v16：增加库存档案 CU 系数及独立逻辑容量格/批次分配表。 */
private val MIGRATION_15_16_IMPL =
    object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                "ALTER TABLE `inventory_archive` ADD COLUMN `capacity_unit_per_stock_unit` REAL NOT NULL DEFAULT 1.0",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `inventory_capacity_cell` (
                    `id` TEXT NOT NULL, `base_location_id` TEXT NOT NULL,
                    `expiry_zone` TEXT NOT NULL, `sequence` INTEGER NOT NULL,
                    `capacity_cu` REAL NOT NULL, `occupied_cu` REAL NOT NULL,
                    `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`base_location_id`) REFERENCES `storage_location`(`id`)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_capacity_cell_base_location_id_expiry_zone_sequence` ON `inventory_capacity_cell` (`base_location_id`, `expiry_zone`, `sequence`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `inventory_batch_capacity_allocation` (
                    `id` TEXT NOT NULL, `batch_id` TEXT NOT NULL, `cell_id` TEXT NOT NULL,
                    `quantity` REAL NOT NULL, `occupied_cu` REAL NOT NULL,
                    `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`batch_id`) REFERENCES `inventory_batch`(`id`)
                        ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`cell_id`) REFERENCES `inventory_capacity_cell`(`id`)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_batch_capacity_allocation_batch_id_cell_id` ON `inventory_batch_capacity_allocation` (`batch_id`, `cell_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_batch_capacity_allocation_cell_id` ON `inventory_batch_capacity_allocation` (`cell_id`)",
            )
        }
    }

private val MIGRATION_16_17_IMPL =
    object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `temporary_barcode` (`id` TEXT NOT NULL, `barcode` TEXT NOT NULL, `status` TEXT NOT NULL DEFAULT 'FREE', `batch_id` TEXT, `allocated_at` INTEGER, `released_at` INTEGER, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_temporary_barcode_barcode` ON `temporary_barcode` (`barcode`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_temporary_barcode_status_updated_at` ON `temporary_barcode` (`status`, `updated_at`)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_temporary_barcode_batch_id` ON `temporary_barcode` (`batch_id`)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `temporary_barcode_history` (`id` TEXT NOT NULL, `barcode_id` TEXT NOT NULL, `barcode` TEXT NOT NULL, `batch_id` TEXT NOT NULL, `action` TEXT NOT NULL, `occurred_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_temporary_barcode_history_barcode_id_occurred_at` " +
                    "ON `temporary_barcode_history` (`barcode_id`, `occurred_at`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_temporary_barcode_history_batch_id_occurred_at` " +
                    "ON `temporary_barcode_history` (`batch_id`, `occurred_at`)",
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS `release_temporary_barcode_on_batch_close` " +
                    "AFTER UPDATE OF `status` ON `inventory_batch` " +
                    "WHEN NEW.`status` IN ('DEPLETED','EXPIRED','DISCARDED','RECYCLED') " +
                    "AND OLD.`status` NOT IN ('DEPLETED','EXPIRED','DISCARDED','RECYCLED') " +
                    "BEGIN " +
                    "INSERT INTO `temporary_barcode_history` " +
                    "(`id`,`barcode_id`,`barcode`,`batch_id`,`action`,`occurred_at`) " +
                    "SELECT lower(hex(randomblob(16))), `id`, `barcode`, NEW.`id`, 'RELEASED', " +
                    "CAST(strftime('%s','now') AS INTEGER)*1000 FROM `temporary_barcode` " +
                    "WHERE `batch_id`=NEW.`id` AND `status`='ALLOCATED'; " +
                    "UPDATE `temporary_barcode` SET `status`='FREE', `batch_id`=NULL, " +
                    "`released_at`=CAST(strftime('%s','now') AS INTEGER)*1000, " +
                    "`updated_at`=CAST(strftime('%s','now') AS INTEGER)*1000 " +
                    "WHERE `batch_id`=NEW.`id` AND `status`='ALLOCATED'; " +
                    "END",
            )
        }
    }

/** v18：工作计划独立持久化，与制作计划表分离。 */
private val MIGRATION_17_18_IMPL =
    object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS work_plan (
                    id TEXT NOT NULL,
                    title TEXT NOT NULL,
                    description TEXT,
                    planned_date TEXT,
                    status TEXT NOT NULL DEFAULT 'OPEN',
                    completed_at INTEGER,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    PRIMARY KEY(id)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_work_plan_status_planned_date " +
                    "ON work_plan (status, planned_date)",
            )
        }
    }

/** v19：为制作计划与工作计划增加可清理的厨房测试种子标记。 */
private val MIGRATION_18_19_IMPL =
    object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `production_plan` ADD COLUMN `seed_id` TEXT")
            db.execSQL("ALTER TABLE `production_plan` ADD COLUMN `seed_version` TEXT")
            db.execSQL("ALTER TABLE `work_plan` ADD COLUMN `seed_id` TEXT")
            db.execSQL("ALTER TABLE `work_plan` ADD COLUMN `seed_version` TEXT")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_production_plan_seed_version` ON `production_plan` (`seed_version`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_work_plan_seed_version` ON `work_plan` (`seed_version`)")
        }
    }

/**
 * v20：为每个库存批次增加独立的永久 8 位批次标签编码。
 * 供应商批号 batch_code 与商品原生条码保持原样；历史批次逐条补发新编码。
 */
private val MIGRATION_19_20_IMPL =
    object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            // 旧临时码保留为历史别名，但从此不再释放回池，避免旧实体标签被重新指向其他批次。
            db.execSQL("DROP TRIGGER IF EXISTS `release_temporary_barcode_on_batch_close`")
            db.execSQL("ALTER TABLE `inventory_batch` ADD COLUMN `batch_label_code` TEXT")
            val random = SecureRandom()
            val alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
            db.query("SELECT `id` FROM `inventory_batch` ORDER BY `received_at`, `id`").use { cursor ->
                while (cursor.moveToNext()) {
                    val batchId = cursor.getString(0)
                    var candidate: String
                    do {
                        candidate =
                            buildString(8) {
                                repeat(8) { append(alphabet[random.nextInt(alphabet.length)]) }
                            }
                        db
                            .query(
                                "SELECT 1 FROM `inventory_batch` WHERE `batch_label_code` = ? " +
                                    "UNION ALL SELECT 1 FROM `inventory_archive` WHERE `barcode` = ? " +
                                    "UNION ALL SELECT 1 FROM `temporary_barcode` WHERE `barcode` = ? " +
                                    "UNION ALL SELECT 1 FROM `temporary_barcode_history` WHERE `barcode` = ? LIMIT 1",
                                arrayOf(candidate, candidate, candidate, candidate),
                            ).use { collision ->
                                if (collision.moveToFirst()) candidate = ""
                            }
                    } while (candidate.isEmpty())
                    db.execSQL(
                        "UPDATE `inventory_batch` SET `batch_label_code` = ? WHERE `id` = ?",
                        arrayOf(candidate, batchId),
                    )
                }
            }
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_batch_batch_label_code` " +
                    "ON `inventory_batch` (`batch_label_code`)",
            )
        }
    }

private val CHAT_MIGRATION_21_22 =
    object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS `chat_conversation` (
                    `conversation_id` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `title` TEXT,
                    `organization_id` TEXT,
                    `store_id` TEXT,
                    `created_by_account_id` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    `direct_key` TEXT,
                    PRIMARY KEY(`conversation_id`)
                )""",
            )
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS `chat_participant` (
                    `conversation_id` TEXT NOT NULL,
                    `account_id` TEXT NOT NULL,
                    `joined_at` INTEGER NOT NULL,
                    PRIMARY KEY(`conversation_id`, `account_id`),
                    FOREIGN KEY(`conversation_id`) REFERENCES `chat_conversation`(`conversation_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
                )""",
            )
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS `chat_message` (
                    `message_id` TEXT NOT NULL,
                    `conversation_id` TEXT NOT NULL,
                    `sender_account_id` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    `delivery_state` TEXT NOT NULL,
                    `server_message_id` TEXT,
                    `sent_at` INTEGER,
                    `delivered_at` INTEGER,
                    `read_at` INTEGER,
                    `failure_code` TEXT,
                    PRIMARY KEY(`message_id`),
                    FOREIGN KEY(`conversation_id`) REFERENCES `chat_conversation`(`conversation_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
                )""",
            )
            listOf(
                "CREATE INDEX IF NOT EXISTS `index_chat_conversation_kind` ON `chat_conversation` (`kind`)",
                "CREATE INDEX IF NOT EXISTS `index_chat_conversation_organization_id_store_id` ON `chat_conversation` (`organization_id`, `store_id`)",
                "CREATE INDEX IF NOT EXISTS `index_chat_conversation_updated_at` ON `chat_conversation` (`updated_at`)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_conversation_direct_key` ON `chat_conversation` (`direct_key`)",
                "CREATE INDEX IF NOT EXISTS `index_chat_participant_account_id` ON `chat_participant` (`account_id`)",
                "CREATE INDEX IF NOT EXISTS `index_chat_message_conversation_id_created_at` ON `chat_message` (`conversation_id`, `created_at`)",
                "CREATE INDEX IF NOT EXISTS `index_chat_message_delivery_state_created_at` ON `chat_message` (`delivery_state`, `created_at`)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_message_server_message_id` ON `chat_message` (`server_message_id`)",
            ).forEach(db::execSQL)
        }
    }

/**
 * v23：新增调酒、当季菜单与历史菜单统一记录表。
 * 不触碰现有六库、库存或身份数据；历史菜单快照通过 DAO 的只插入接口保持不可变。
 */
private val KITCHEN_STUDIO_MIGRATION_22_23 =
    object : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS `kitchen_studio_record` (
                    `id` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `category_id` TEXT,
                    `name` TEXT NOT NULL,
                    `english_name` TEXT,
                    `subtitle` TEXT,
                    `description` TEXT,
                    `image_uri` TEXT,
                    `details_json` TEXT NOT NULL,
                    `price_minor` INTEGER,
                    `sort_order` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `source_id` TEXT,
                    `snapshot_json` TEXT,
                    `effective_from` INTEGER,
                    `effective_to` INTEGER,
                    `archived_at` INTEGER,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    `revision` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )""",
            )
            listOf(
                "CREATE INDEX IF NOT EXISTS `index_kitchen_studio_record_kind_status_sort_order` " +
                    "ON `kitchen_studio_record` (`kind`, `status`, `sort_order`)",
                "CREATE INDEX IF NOT EXISTS `index_kitchen_studio_record_source_id` " +
                    "ON `kitchen_studio_record` (`source_id`)",
                "CREATE INDEX IF NOT EXISTS `index_kitchen_studio_record_category_id` " +
                    "ON `kitchen_studio_record` (`category_id`)",
            ).forEach(db::execSQL)
        }
    }

/** v24: optional archive-level third-tier issue unit and exact package conversion. */
private val ISSUE_UNIT_MIGRATION_23_24 =
    object : Migration(23, 24) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `issue_unit_id` TEXT")
            db.execSQL("ALTER TABLE `inventory_archive` ADD COLUMN `issue_units_per_stock_unit` REAL")
            db.execSQL("ALTER TABLE `inventory_issue_slip_line` ADD COLUMN `entered_quantity` REAL")
            db.execSQL("ALTER TABLE `inventory_issue_slip_line` ADD COLUMN `entered_unit_id` TEXT")
            db.execSQL("ALTER TABLE `inventory_issue_slip_line` ADD COLUMN `entered_unit_symbol` TEXT")
        }
    }

/** v26：记录库存操作当时的数量与单位，避免三级领用流水被库存单位小数化。 */
private val INVENTORY_LEDGER_OPERATION_SNAPSHOT_25_26 =
    object : Migration(25, 26) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `inventory_ledger` ADD COLUMN `operation_quantity` REAL")
            db.execSQL("ALTER TABLE `inventory_ledger` ADD COLUMN `operation_unit_symbol` TEXT")
        }
    }

/**
 * v26 → v25：旧版客户端无法读取领用操作快照列。
 *
 * 只重建 inventory_ledger 为 v25 的精确结构；所有 v25 字段、流水行、
 * 外键和索引均保留。仅丢弃 v26 新增的 operationQuantity /
 * operationUnitSymbol 快照列，不触碰批次余额、库存档案或其他业务表。
 */
private val INVENTORY_LEDGER_SNAPSHOT_DOWNGRADE_26_25 =
    object : Migration(26, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("PRAGMA defer_foreign_keys = 1")
            db.execSQL(
                """
                CREATE TABLE `inventory_ledger_v25` (
                    `id` TEXT NOT NULL,
                    `batch_id` TEXT NOT NULL,
                    `product_id` TEXT,
                    `location_id` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `archive_id` TEXT,
                    `on_hand_delta` REAL NOT NULL,
                    `reserved_delta` REAL NOT NULL,
                    `stock_unit_id` TEXT NOT NULL,
                    `on_hand_after` REAL NOT NULL,
                    `reserved_after` REAL NOT NULL,
                    `from_location_id` TEXT,
                    `to_location_id` TEXT,
                    `reference_type` TEXT,
                    `reference_id` TEXT,
                    `idempotency_key` TEXT NOT NULL,
                    `note` TEXT,
                    `operator` TEXT,
                    `print_job_id` TEXT,
                    `occurred_at` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`batch_id`) REFERENCES `inventory_batch`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`product_id`) REFERENCES `product`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`location_id`) REFERENCES `storage_location`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`stock_unit_id`) REFERENCES `unit`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `inventory_ledger_v25` (
                    `id`, `batch_id`, `product_id`, `location_id`, `type`,
                    `archive_id`, `on_hand_delta`, `reserved_delta`, `stock_unit_id`,
                    `on_hand_after`, `reserved_after`, `from_location_id`,
                    `to_location_id`, `reference_type`, `reference_id`,
                    `idempotency_key`, `note`, `operator`, `print_job_id`,
                    `occurred_at`, `created_at`
                )
                SELECT
                    `id`, `batch_id`, `product_id`, `location_id`, `type`,
                    `archive_id`, `on_hand_delta`, `reserved_delta`, `stock_unit_id`,
                    `on_hand_after`, `reserved_after`, `from_location_id`,
                    `to_location_id`, `reference_type`, `reference_id`,
                    `idempotency_key`, `note`, `operator`, `print_job_id`,
                    `occurred_at`, `created_at`
                FROM `inventory_ledger`
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE `inventory_ledger`")
            db.execSQL("ALTER TABLE `inventory_ledger_v25` RENAME TO `inventory_ledger`")
            listOf(
                "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_batch_id_occurred_at` ON `inventory_ledger` (`batch_id`, `occurred_at`)",
                "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_product_id_occurred_at` ON `inventory_ledger` (`product_id`, `occurred_at`)",
                "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_reference_type_reference_id` ON `inventory_ledger` (`reference_type`, `reference_id`)",
                "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_location_id` ON `inventory_ledger` (`location_id`)",
                "CREATE INDEX IF NOT EXISTS `index_inventory_ledger_stock_unit_id` ON `inventory_ledger` (`stock_unit_id`)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_inventory_ledger_idempotency_key` ON `inventory_ledger` (`idempotency_key`)",
            ).forEach(db::execSQL)
        }
    }

/** v25: persist the selected root-location icon independently of notes. */
private val STORAGE_LOCATION_ICON_MIGRATION_24_25 =
    object : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            CulinarySchemaExtras.dropPartialIndexes(db)
            db.execSQL("ALTER TABLE `storage_location` ADD COLUMN `icon_key` TEXT")
        }
    }
