package com.culinary.core.data.kitchen

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.culinary.core.common.Clock
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.Outcome
import com.culinary.core.database.CulinaryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 分类正式数据初始化与历史测试分类清理。
 *
 * 正式分类从现有档案分类字符串生成；升级启动时删除遗留测试分类及其测试档案，
 * 并保留所有正式档案与非测试分类。
 */
@Singleton
class ArchiveCategorySeeder
    @Inject
    constructor(
        private val databaseProvider: Provider<CulinaryDatabase>,
        private val clock: Clock,
    ) {
        suspend fun ensureSeeded(): Outcome<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val db = databaseProvider.get().openHelper.writableDatabase
                    db.beginTransaction()
                    try {
                        seedFormalCategories(db)
                        // 正式启动时清除历史测试分类及其测试档案，且不再自动回填。
                        deleteTestData(db)
                        putMetadata(db, TEST_STATE_KEY, TEST_STATE_DISABLED)
                        db.setTransactionSuccessful()
                        Outcome.success(Unit)
                    } finally {
                        db.endTransaction()
                    }
                }.getOrElse {
                    Outcome.failure(
                        CulinaryError.Data(
                            message = "archive category seed failed",
                            cause = it,
                        ),
                    )
                }
            }

        suspend fun clearTestData(): Outcome<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val db = databaseProvider.get().openHelper.writableDatabase
                    db.beginTransaction()
                    try {
                        deleteTestData(db)
                        putMetadata(db, TEST_STATE_KEY, TEST_STATE_DISABLED)
                        db.setTransactionSuccessful()
                        Outcome.success(Unit)
                    } finally {
                        db.endTransaction()
                    }
                }.getOrElse {
                    Outcome.failure(CulinaryError.Data(message = "category test cleanup failed", cause = it))
                }
            }

        private fun seedFormalCategories(db: SupportSQLiteDatabase) {
            seedLibrary(
                db = db,
                library = "SAUCE",
                query =
                    "SELECT family, MIN(rowid) AS first_row FROM sauce " +
                        "WHERE family IS NOT NULL AND trim(family) <> '' " +
                        "AND (seed_version IS NULL OR seed_version <> '$TEST_BATCH') " +
                        "GROUP BY family ORDER BY first_row",
                recordQuery =
                    "SELECT id, family FROM sauce WHERE family IS NOT NULL " +
                        "AND (seed_version IS NULL OR seed_version <> '$TEST_BATCH')",
                recordKind = "SAUCE",
                categoryValueIndex = 1,
            )
            seedLibrary(
                db = db,
                library = "INGREDIENT",
                query =
                    "SELECT category, MIN(rowid) AS first_row FROM ingredient " +
                        "WHERE category IS NOT NULL AND trim(category) <> '' " +
                        "AND (seed_version IS NULL OR seed_version <> '$TEST_BATCH') " +
                        "GROUP BY category ORDER BY first_row",
                recordQuery =
                    "SELECT id, category FROM ingredient WHERE category IS NOT NULL " +
                        "AND (seed_version IS NULL OR seed_version <> '$TEST_BATCH')",
                recordKind = "INGREDIENT",
                categoryValueIndex = 1,
            )
            seedRecipeCategories(db)
            seedInventoryPresetCategories(db)
            seedReferenceCategories(db)
            seedThreeLevelLibraryCategories(db)
        }


        /**
         * 将六个可见厨房资料库统一整理为三级分类。
         *
         * 只迁移能够识别的旧分类及其档案归属；未知分类与用户自建分类保持原样。
         * 稳定路径 ID 使重复启动幂等，不覆盖用户后续的分类编辑。
         */
        private fun seedThreeLevelLibraryCategories(db: SupportSQLiteDatabase) {
            data class Path(val root: String, val middle: String, val leaf: String)

            fun pathFor(library: String, raw: String): Path? {
                // 已属于规范分类树的一级节点不能再次按“旧档案分类”迁移，
                // 否则重复启动时会把规范根节点本身归档。
                val canonicalRoots = when (library) {
                    "SAUCE" -> setOf("基础酱汁", "冷制与调味酱汁", "复合酱汁")
                    "INGREDIENT" -> setOf("植物性食材", "动物性食材", "饮品原料", "基础干货与调味")
                    "RECIPE" -> setOf("基础制备", "菜品组成", "完整菜品", "其他菜谱")
                    "COCKTAIL" -> setOf("含酒精饮品", "无酒精饮品")
                    "SEASONAL_MENU" -> setOf("年度菜单")
                    "HISTORICAL_MENU" -> setOf("历史归档")
                    else -> emptySet()
                }
                if (raw in canonicalRoots) return null
                return when (library) {
                    "SAUCE" -> when (raw) {
                        "乳化酱汁", "蛋黄乳化酱", "基础母酱", "棕色基础酱汁" -> Path("基础酱汁", "基础母酱", if (raw == "基础母酱") "其他母酱" else raw)
                        "冷制酱汁", "冷制调味汁", "冷制乳化酱汁", "冷制调味油" -> Path("冷制与调味酱汁", "冷制酱汁", if (raw == "冷制酱汁") "其他冷制酱汁" else raw)
                        "复合酱汁", "复合热酱汁", "番茄复合酱汁", "热制黄油酱汁" -> Path("复合酱汁", "复合热酱汁", if (raw == "复合酱汁") "复合热酱汁档案" else raw)
                        else -> null
                    }
                    "INGREDIENT" -> {
                        if (raw == "食材") return null
                        val isDairyOrEgg = raw.contains("乳") || raw.contains("蛋") || raw.contains("奶") || raw.contains("芝士") || raw.contains("黄油")
                        val isMeatOrSeafood = raw.contains("肉") || raw.contains("禽") || raw.contains("水产") || raw.contains("海鲜")
                        val isPlant = raw.contains("蔬") || raw.contains("水果") || raw.contains("香草") || raw.contains("菌")
                        val isBeverage = raw.contains("酒") || raw.contains("饮品") || raw.contains("咖啡") || raw.contains("茶")
                        val isDryGoods = listOf("粮", "干货", "调味", "香料", "豆类", "谷物", "淀粉", "面粉", "坚果")
                            .any(raw::contains)
                        if (!isDairyOrEgg && !isMeatOrSeafood && !isPlant && !isBeverage && !isDryGoods) return null
                        val root = when {
                            isDairyOrEgg || isMeatOrSeafood -> "动物性食材"
                            isPlant -> "植物性食材"
                            isBeverage -> "饮品原料"
                            else -> "基础干货与调味"
                        }
                        val middle = when {
                            isDairyOrEgg -> "乳制品与蛋类"
                            isMeatOrSeafood -> "肉类与水产"
                            isPlant -> "蔬果与香草"
                            isBeverage -> "酒水与调饮原料"
                            else -> "粮食、干货与调味"
                        }
                        val leaf = if (raw == middle && middle == "酒水与调饮原料") "调酒基底与辅料" else if (raw == middle) "其他" else raw
                        Path(root, middle, leaf)
                    }
                    "RECIPE" -> when (raw) {
                        "菜谱" -> null
                        "STOCK", "汤底 / 高汤" -> Path("基础制备", "汤底与高汤", "汤底 / 高汤")
                        "PREP", "预制件" -> Path("基础制备", "预制件", "预制件档案")
                        "COMPONENT", "组件" -> Path("菜品组成", "组件", "组件档案")
                        "DISH", "菜品" -> Path("完整菜品", "菜品", "菜品档案")
                        "OTHER", "其他" -> Path("其他菜谱", "其他", "其他档案")
                        else -> null
                    }
                    "COCKTAIL" -> when (raw) {
                        "含酒精饮品", "无酒精饮品" -> null
                        "经典搅拌酒", "酸味鸡尾酒", "气泡长饮", "咖啡鸡尾酒" ->
                            Path("含酒精饮品", "经典与原创", raw)
                        "气泡与果饮", "无酒精特调" -> Path("无酒精饮品", "无酒精特调", raw)
                        else -> null
                    }
                    "SEASONAL_MENU" -> when {
                        raw == "当季菜单" || raw == "年度菜单" -> null
                        raw.matches(Regex("\\d{4}")) -> Path("年度菜单", raw, "季节菜单")
                        raw in setOf("春季", "夏季", "秋季", "冬季") -> Path("年度菜单", "未指定年份", raw)
                        else -> null
                    }
                    "HISTORICAL_MENU" -> when {
                        raw == "历史菜单" || raw == "历史归档" -> null
                        raw.matches(Regex("\\d{4}")) -> Path("历史归档", raw, "季节菜单")
                        raw in setOf("春季", "夏季", "秋季", "冬季") -> Path("历史归档", "未指定年份", raw)
                        else -> null
                    }
                    else -> null
                }
            }

            fun ensureNode(
                library: String,
                parentId: String?,
                name: String,
                sortOrder: Int,
                pathKey: String,
            ): String {
                val normalized = normalize(name)
                val existing = db.query(
                    "SELECT id, status FROM archive_category WHERE library = ? AND parent_id IS ? " +
                        "AND normalized_name = ? ORDER BY id LIMIT 1",
                    arrayOf(library, parentId, normalized),
                ).useRows { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null
                }
                if (existing != null) {
                    if (existing.second != "ACTIVE") {
                        db.execSQL(
                            "UPDATE archive_category SET status = 'ACTIVE', updated_at = ?, revision = revision + 1 WHERE id = ?",
                            arrayOf(clock.now().toEpochMilli(), existing.first),
                        )
                    }
                    return existing.first
                }
                val id = categoryPathId(library, pathKey)
                insertCategory(
                    db = db,
                    id = id,
                    library = library,
                    parentId = parentId,
                    name = name,
                    normalizedName = normalized,
                    englishName = null,
                    sortOrder = sortOrder,
                )
                return db.query(
                    "SELECT id FROM archive_category WHERE library = ? AND parent_id IS ? " +
                        "AND normalized_name = ? AND status = 'ACTIVE' ORDER BY id LIMIT 1",
                    arrayOf(library, parentId, normalized),
                ).useRows { cursor ->
                    check(cursor.moveToFirst()) { "category node insert failed: $library/$pathKey" }
                    cursor.getString(0)
                }
            }

            val libraryEntryNames = mapOf(
                "SAUCE" to "酱汁",
                "INGREDIENT" to "食材",
                "RECIPE" to "菜谱",
                "SEASONAL_MENU" to "当季菜单",
                "HISTORICAL_MENU" to "历史菜单",
                "COCKTAIL" to "调酒",
            )

            val now = clock.now().toEpochMilli()

            fun ensurePath(library: String, path: Path, sortOrder: Int): String {
                val libraryEntry = when (library) {
                    "SAUCE" -> "酱汁"
                    "INGREDIENT" -> "食材"
                    "RECIPE" -> "菜谱"
                    "SEASONAL_MENU" -> "当季菜单"
                    "HISTORICAL_MENU" -> "历史菜单"
                    else -> null
                }
                val nodes = if (path.root == libraryEntry) listOf(path.middle, path.leaf) else listOf(path.root, path.middle, path.leaf)
                var parentId: String? = null
                nodes.forEachIndexed { index, name ->
                    parentId = ensureNode(
                        library = library,
                        parentId = parentId,
                        name = name,
                        sortOrder = sortOrder + index,
                        pathKey = nodes.take(index + 1).joinToString("/"),
                    )
                }
                return requireNotNull(parentId)
            }

            fun mergeCategoryTree(oldId: String, targetId: String) {
                db.execSQL(
                    "UPDATE archive_category_assignment SET category_id = ?, updated_at = ? WHERE category_id = ?",
                    arrayOf(targetId, now, oldId),
                )
                db.execSQL(
                    "UPDATE kitchen_studio_record SET category_id = ?, updated_at = ? WHERE category_id = ?",
                    arrayOf(targetId, now, oldId),
                )
                val oldChildren = db.query(
                    "SELECT id, normalized_name FROM archive_category WHERE parent_id = ? AND status = 'ACTIVE' ORDER BY sort_order, id",
                    arrayOf(oldId),
                ).useRows { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1))
                    }
                }
                oldChildren.forEach { (childId, normalizedName) ->
                    val matchingTarget = findCategoryIdByNormalized(
                        library = db.query(
                            "SELECT library FROM archive_category WHERE id = ?",
                            arrayOf(targetId),
                        ).useRows { cursor -> check(cursor.moveToFirst()); cursor.getString(0) },
                        parentId = targetId,
                        normalizedName = normalizedName,
                    )
                    if (matchingTarget == null) {
                        db.execSQL(
                            "UPDATE archive_category SET parent_id = ?, updated_at = ?, revision = revision + 1 WHERE id = ?",
                            arrayOf(targetId, now, childId),
                        )
                    } else {
                        mergeCategoryTree(childId, matchingTarget)
                        var archiveParentId = matchingTarget
                        // A duplicate node can itself collide with a same-named child under
                        // its canonical counterpart. Walk down that chain before archiving it.
                        while (true) {
                            val nestedMatch = findCategoryIdByNormalized(
                                library = db.query(
                                    "SELECT library FROM archive_category WHERE id = ?",
                                    arrayOf(archiveParentId),
                                ).useRows { cursor -> check(cursor.moveToFirst()); cursor.getString(0) },
                                parentId = archiveParentId,
                                normalizedName = normalizedName,
                                excludeId = childId,
                            ) ?: break
                            mergeCategoryTree(childId, nestedMatch)
                            archiveParentId = nestedMatch
                        }
                        db.execSQL(
                            "UPDATE archive_category SET parent_id = ?, status = 'ARCHIVED', updated_at = ?, revision = revision + 1 WHERE id = ?",
                            arrayOf(archiveParentId, now, childId),
                        )
                    }
                }
            }

            fun findCategoryIdByNormalized(
                library: String,
                parentId: String?,
                normalizedName: String,
                excludeId: String? = null,
            ): String? =
                db.query(
                    "SELECT id FROM archive_category WHERE library = ? AND parent_id IS ? " +
                        "AND normalized_name = ? AND id <> COALESCE(?, '') " +
                        "ORDER BY CASE status WHEN 'ACTIVE' THEN 0 ELSE 1 END, id LIMIT 1",
                    arrayOf(library, parentId, normalizedName, excludeId),
                ).useRows { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

            fun findCategoryId(library: String, parentId: String?, name: String): String? =
                findCategoryIdByNormalized(library, parentId, normalize(name))

            fun removeDuplicateLibraryEntry(library: String, entryName: String) {
                val duplicateRoots = db.query(
                    "SELECT id FROM archive_category WHERE library = ? AND parent_id IS NULL " +
                        "AND normalized_name = ? AND status = 'ACTIVE'",
                    arrayOf(library, normalize(entryName)),
                ).useRows { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
                duplicateRoots.forEach { duplicateRootId ->
                    val children = db.query(
                        "SELECT id, name, normalized_name FROM archive_category WHERE parent_id = ? AND status = 'ACTIVE' ORDER BY sort_order, id",
                        arrayOf(duplicateRootId),
                    ).useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                            }
                        }
                    }
                    children.forEach { (childId, childName, childNormalizedName) ->
                        val seasonalLibrary = library in listOf("SEASONAL_MENU", "HISTORICAL_MENU")
                        val target = when (library) {
                            "SAUCE" -> {
                                val targetPath = when (childName) {
                                    "基础母酱" -> "基础酱汁" to "基础母酱"
                                    "冷制酱汁" -> "冷制与调味酱汁" to "冷制酱汁"
                                    "复合酱汁" -> "复合酱汁" to "复合热酱汁"
                                    else -> null
                                }
                                val targetRootId = targetPath?.first?.let { findCategoryId(library, null, it) }
                                if (targetRootId != null && targetPath != null) {
                                    findCategoryId(library, targetRootId, targetPath.second)
                                } else null
                            }
                            "INGREDIENT" -> {
                                val targetRootName = when (childName) {
                                    "蔬果与香草" -> "植物性食材"
                                    "肉类与水产", "乳制品与蛋类" -> "动物性食材"
                                    "粮食、干货与调味" -> "基础干货与调味"
                                    "饮品与酒水原料" -> "饮品原料"
                                    else -> null
                                }
                                val targetRootId = targetRootName?.let { findCategoryId(library, null, it) }
                                targetRootId?.let { findCategoryId(library, it, childName) }
                            }
                            "RECIPE" -> findCategoryId(library, null, childName)
                            "SEASONAL_MENU" -> findCategoryId(library, null, "年度菜单")
                            "HISTORICAL_MENU" -> findCategoryId(library, null, "历史归档")
                            else -> findCategoryId(library, null, childName)
                        }
                        // Compare using the persisted normalized_name. Re-normalizing display text
                        // with the legacy helper can miss NFKC/whitespace-equivalent siblings.
                        val seasonalTarget = if (seasonalLibrary && target != null) {
                            findCategoryIdByNormalized(library, target, childNormalizedName) ?: target
                        } else target
                        if (seasonalLibrary && target != null && seasonalTarget == target) {
                            db.execSQL(
                                "UPDATE archive_category SET parent_id = ?, updated_at = ?, revision = revision + 1 WHERE id = ?",
                                arrayOf(target, now, childId),
                            )
                        } else if (seasonalTarget != null && seasonalTarget != childId) {
                            mergeCategoryTree(childId, seasonalTarget)
                            db.execSQL(
                                "UPDATE archive_category SET parent_id = ?, status = 'ARCHIVED', updated_at = ?, revision = revision + 1 WHERE id = ?",
                                arrayOf(seasonalTarget, now, childId),
                            )
                        } else {
                            // 未识别的旧分支优先提升为根分类；若同名根节点已存在，
                            // 则合并到该节点，不能直接 parent_id=NULL，否则触发
                            // ux_archive_category_sibling_name（该索引也包含已归档节点）。
                            val matchingRoot = findCategoryIdByNormalized(library, null, childNormalizedName, childId)
                            if (matchingRoot != null) {
                                mergeCategoryTree(childId, matchingRoot)
                                var archiveParentId = matchingRoot
                                while (true) {
                                    val nestedMatch = findCategoryIdByNormalized(
                                        library,
                                        archiveParentId,
                                        childNormalizedName,
                                        childId,
                                    ) ?: break
                                    mergeCategoryTree(childId, nestedMatch)
                                    archiveParentId = nestedMatch
                                }
                                db.execSQL(
                                    "UPDATE archive_category SET parent_id = ?, status = 'ARCHIVED', " +
                                        "updated_at = ?, revision = revision + 1 WHERE id = ?",
                                    arrayOf(archiveParentId, now, childId),
                                )
                            } else {
                                db.execSQL(
                                    "UPDATE archive_category SET parent_id = NULL, updated_at = ?, revision = revision + 1 WHERE id = ?",
                                    arrayOf(now, childId),
                                )
                            }
                        }
                    }
                    db.execSQL(
                        "UPDATE archive_category SET status = 'ARCHIVED', updated_at = ?, revision = revision + 1 WHERE id = ?",
                        arrayOf(now, duplicateRootId),
                    )
                }
            }

            val libraries = listOf("SAUCE", "INGREDIENT", "RECIPE", "COCKTAIL", "SEASONAL_MENU", "HISTORICAL_MENU")
            val existing = db.query(
                "SELECT id, library, name FROM archive_category WHERE status = 'ACTIVE' AND parent_id IS NULL",
            ).useRows { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                    }
                }
            }
            libraries.forEach { library ->
                val paths = when (library) {
                    "SAUCE" -> listOf(
                        Path("基础酱汁", "基础母酱", "乳化酱汁"),
                        Path("基础酱汁", "基础母酱", "蛋黄乳化酱"),
                        Path("冷制与调味酱汁", "冷制酱汁", "冷制调味汁"),
                        Path("复合酱汁", "复合热酱汁", "复合热酱汁档案"),
                    )
                    "INGREDIENT" -> listOf(
                        Path("植物性食材", "蔬果与香草", "蔬菜"),
                        Path("动物性食材", "肉类与水产", "肉类"),
                        Path("动物性食材", "乳制品与蛋类", "乳制品"),
                        Path("基础干货与调味", "粮食、干货与调味", "干货与调味"),
                        Path("饮品原料", "酒水与调饮原料", "调酒基底与辅料"),
                    )
                    "RECIPE" -> listOf(
                        Path("基础制备", "汤底与高汤", "汤底 / 高汤"),
                        Path("基础制备", "预制件", "预制件档案"),
                        Path("菜品组成", "组件", "组件档案"),
                        Path("完整菜品", "菜品", "菜品档案"),
                        Path("其他菜谱", "其他", "其他档案"),
                    )
                    "COCKTAIL" -> listOf(
                        Path("含酒精饮品", "经典与原创", "经典搅拌酒"),
                        Path("含酒精饮品", "经典与原创", "酸味鸡尾酒"),
                        Path("含酒精饮品", "经典与原创", "气泡长饮"),
                        Path("含酒精饮品", "经典与原创", "咖啡鸡尾酒"),
                        Path("无酒精饮品", "无酒精特调", "气泡与果饮"),
                    )
                    "SEASONAL_MENU" -> listOf(
                        Path("年度菜单", "2026", "冬季"),
                        Path("年度菜单", "2027", "春季"),
                        Path("年度菜单", "2027", "夏季"),
                        Path("年度菜单", "2027", "秋季"),
                    )
                    else -> listOf(
                        Path("历史归档", "2026", "冬季"),
                        Path("历史归档", "2027", "春季"),
                        Path("历史归档", "2027", "夏季"),
                        Path("历史归档", "2027", "秋季"),
                    )
                }

                paths.forEachIndexed { index, path -> ensurePath(library, path, index) }

                existing.filter { it.second == library }.forEach { (oldId, _, oldName) ->
                    val target = pathFor(library, oldName) ?: return@forEach
                    val targetLeafId = ensurePath(library, target, 0)
                    db.execSQL(
                        "UPDATE archive_category_assignment SET category_id = ?, updated_at = ? WHERE category_id = ?",
                        arrayOf(targetLeafId, now, oldId),
                    )
                    db.execSQL(
                        "UPDATE kitchen_studio_record SET category_id = ?, updated_at = ? WHERE category_id = ?",
                        arrayOf(targetLeafId, now, oldId),
                    )
                    if (oldId != targetLeafId) {
                        db.execSQL(
                            "UPDATE archive_category SET status = 'ARCHIVED', updated_at = ?, " +
                                "revision = revision + 1 WHERE id = ?",
                            arrayOf(now, oldId),
                        )
                    }
                }
                libraryEntryNames[library]?.let { entryName ->
                    removeDuplicateLibraryEntry(library, entryName)
                }
            }
        }

        private fun categoryPathId(library: String, path: String): String =
            UUID.nameUUIDFromBytes("MISEBASE-CATEGORY-PATH:$library:${normalize(path)}".toByteArray()).toString()

        /**
         * 库存预设目录只执行一次。稳定 ID + 元数据标记保证重复启动不覆盖用户后续新增/调整的分类。
         * 只迁移能够明确识别的旧分类；未知自建分类与未分类档案均原样保留。
         */
        private fun seedInventoryPresetCategories(db: SupportSQLiteDatabase) {
            val seeded = db.query(
                "SELECT value FROM app_metadata WHERE key = ?",
                arrayOf(INVENTORY_PRESET_KEY),
            ).useRows { it.moveToFirst() && it.getString(0) == INVENTORY_PRESET_VERSION }
            if (seeded) return

            val roots = inventoryPreset()
            val rootIds = linkedMapOf<String, String>()
            val presetNodeIds = linkedMapOf<String, String>()
            roots.forEachIndexed { index, root ->
                // 同名同级分类可能已由旧版初始化或用户创建；复用其真实 ID，避免
                // INSERT OR IGNORE 静默忽略后，子节点却引用不存在的确定性 ID。
                val rootId = insertInventoryPresetNode(
                    db = db,
                    node = root,
                    parentId = null,
                    sortOrder = index,
                    path = root.name,
                    persistedIds = presetNodeIds,
                ) ?: return@forEachIndexed
                rootIds[root.name] = rootId
                val otherGroup = node("其他类别", node("其他"))
                insertInventoryPresetNode(
                    db = db,
                    node = otherGroup,
                    parentId = rootId,
                    sortOrder = root.children.size,
                    path = root.name + "/其他类别",
                    persistedIds = presetNodeIds,
                )
            }

            // 只处理可识别的旧一级分类：档案归入对应“其他”叶节点，旧子分类整体保留并迁入新根。
            // 无法识别的自建分类以及原本未分类的档案完全不动。
            val aliases = inventoryLegacyAliases()
            val existing = db.query(
                "SELECT id, parent_id, normalized_name FROM archive_category " +
                    "WHERE library = 'INVENTORY' AND status = 'ACTIVE'",
            ).useRows { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                    }
                }
            }
            existing.forEach { (oldId, parentId, normalized) ->
                if (parentId != null) return@forEach
                val rootName = aliases[normalized] ?: return@forEach
                val targetRootId = rootIds[rootName] ?: return@forEach
                // 必须使用数据库中实际存在的叶节点 ID；它可能是复用的旧 ID，
                // 不能假定与本版预设生成的确定性 ID 相同。
                val targetLeafId = presetNodeIds[rootName + "/其他类别/其他"] ?: return@forEach
                val now = clock.now().toEpochMilli()
                db.execSQL(
                    "UPDATE inventory_archive SET category_id = ?, updated_at = ?, revision = revision + 1 " +
                        "WHERE category_id = ? AND deleted_at IS NULL",
                    arrayOf(targetLeafId, now, oldId),
                )
                if (oldId != targetRootId) {
                    // 旧分类的子节点迁入预设根时，可能与预设目录中已有的同名兄弟节点冲突。
                    // 只迁移不会触发唯一索引的节点；冲突节点及其子树留在原根下，
                    // 并保留原根为 ACTIVE，避免丢分类或让整个启动事务回滚。
                    // 逐条迁移而不是批量 UPDATE：同一批次的不同旧根可能包含同名子节点。
                    // 每次更新后重新查询目标父级，确保后续行能看到刚迁入的节点。
                    val legacyChildren = db.query(
                        "SELECT id, normalized_name FROM archive_category " +
                            "WHERE parent_id = ? AND status = 'ACTIVE' ORDER BY sort_order, id",
                        arrayOf(oldId),
                    ).useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(cursor.getString(0) to cursor.getString(1))
                            }
                        }
                    }
                    legacyChildren.forEach { (childId, childNormalizedName) ->
                        val nameAlreadyUsed = db.query(
                            "SELECT 1 FROM archive_category " +
                                "WHERE library = 'INVENTORY' AND parent_id = ? " +
                                "AND normalized_name = ? AND id <> ? LIMIT 1",
                            arrayOf(targetRootId, childNormalizedName, childId),
                        ).useRows { it.moveToFirst() }
                        if (!nameAlreadyUsed) {
                            db.execSQL(
                                "UPDATE archive_category SET parent_id = ?, updated_at = ?, " +
                                    "revision = revision + 1 WHERE id = ? AND parent_id = ? AND status = 'ACTIVE'",
                                arrayOf(targetRootId, now, childId, oldId),
                            )
                        }
                    }
                    val hasRemainingChildren = db.query(
                        "SELECT 1 FROM archive_category WHERE parent_id = ? AND status = 'ACTIVE' LIMIT 1",
                        arrayOf(oldId),
                    ).useRows { it.moveToFirst() }
                    if (!hasRemainingChildren) {
                        db.execSQL(
                            "UPDATE archive_category SET status = 'ARCHIVED', updated_at = ?, revision = revision + 1 " +
                                "WHERE id = ?",
                            arrayOf(now, oldId),
                        )
                    }
                }
            }
            putMetadata(db, INVENTORY_PRESET_KEY, INVENTORY_PRESET_VERSION)
        }

        private data class InventoryPresetNode(
            val name: String,
            val children: List<InventoryPresetNode> = emptyList(),
        )

        private fun node(name: String, vararg children: InventoryPresetNode) =
            InventoryPresetNode(name, children.toList())

        private fun inventoryPreset(): List<InventoryPresetNode> = listOf(
            node("蔬菜与菌菇",
                node("叶菜类", node("生食叶菜"), node("烹饪叶菜")),
                node("根茎类", node("块根类"), node("鳞茎类")),
                node("瓜果类", node("茄果类"), node("瓜类")),
                node("豆荚与芽苗", node("鲜豆类"), node("芽苗类")),
                node("菌菇类", node("鲜菌菇"), node("干菌菇")),
                node("香草与鲜香料", node("鲜香草"), node("可食花卉")),
            ),
            node("水果",
                node("仁果与核果", node("仁果类"), node("核果类")),
                node("柑橘类", node("柑橘鲜果"), node("柑橘果皮")),
                node("浆果与小型水果", node("浆果类"), node("藤本小果")),
                node("热带与亚热带水果", node("热带水果"), node("瓜类水果")),
                node("干制水果", node("果干"), node("蜜饯水果")),
            ),
            node("肉类与禽类",
                node("牛肉", node("牛肉整切"), node("牛肉分割与加工")),
                node("猪肉", node("猪肉整切"), node("猪肉分割与加工")),
                node("羊肉", node("羊肉整切"), node("羊肉分割与加工")),
                node("禽肉", node("鸡肉"), node("鸭肉与其他禽肉")),
                node("其他肉类", node("内脏与副产品"), node("其他畜肉")),
                node("肉类加工品", node("腌制肉品"), node("熟制肉品")),
            ),
            node("水产与贝类",
                node("鱼类", node("海水鱼"), node("淡水鱼")),
                node("甲壳类", node("虾类"), node("蟹类")),
                node("贝类", node("双壳贝类"), node("单壳贝类")),
                node("头足类", node("鱿鱼"), node("章鱼与墨鱼")),
                node("其他水产", node("海藻与海菜"), node("其他水产食材")),
                node("水产加工品", node("冷冻水产"), node("干制水产")),
            ),
            node("乳制品与蛋类",
                node("牛奶与液态乳", node("鲜奶"), node("发酵乳")),
                node("奶油与乳脂", node("稀奶油"), node("酸奶油与其他乳脂")),
                node("黄油与乳酪", node("黄油"), node("软质与硬质奶酪")),
                node("蛋类", node("鸡蛋"), node("其他禽蛋")),
                node("其他乳制品", node("乳粉"), node("炼乳与乳制甜品")),
            ),
            node("粮食与淀粉",
                node("谷物", node("大米"), node("小麦与其他谷物")),
                node("面粉与粉类", node("小麦粉"), node("其他谷物粉")),
                node("面食与面制品", node("鲜面"), node("干面与面皮")),
                node("淀粉与增稠粉", node("淀粉"), node("凝胶与增稠材料")),
                node("豆类与豆制品", node("干豆"), node("豆腐与豆制品")),
                node("薯类与其他主食", node("薯类"), node("其他主食原料")),
            ),
            node("调味品与干货",
                node("盐与糖", node("食盐"), node("糖与甜味剂")),
                node("香辛料", node("单一香辛料"), node("复合香辛料")),
                node("酱料与调味汁", node("发酵酱料"), node("复合调味汁")),
                node("醋与烹饪酒", node("食醋"), node("料酒与烹饪酒")),
                node("油脂与食用油", node("植物油"), node("动物油脂")),
                node("干货与汤料", node("干制蔬菜菌菇"), node("高汤与汤料干货")),
            ),
            node("预包装与加工食品",
                node("罐头与瓶装食品", node("蔬果罐头"), node("肉类与水产罐头")),
                node("冷冻加工食品", node("冷冻半成品"), node("冷冻即食食品")),
                node("熟食与即食食品", node("熟制食品"), node("即食食品")),
                node("烘焙与糕点", node("面包糕点"), node("预拌粉与烘焙辅料")),
                node("零食与其他加工食品", node("咸味零食"), node("甜味零食")),
            ),
            node("饮品与甜品原料",
                node("咖啡与可可", node("咖啡豆与咖啡粉"), node("可可与巧克力")),
                node("茶与植物饮品原料", node("茶叶"), node("花草与植物饮品")),
                node("糖浆与甜味基底", node("风味糖浆"), node("果糖与甜味基底")),
                node("果泥与饮品基底", node("果泥与果汁浓缩物"), node("饮品复配基底")),
                node("甜品专用原料", node("烘焙甜品原料"), node("冰品与冷甜品原料")),
            ),
            node("酒水",
                node("啤酒与发酵酒", node("啤酒"), node("苹果酒与其他发酵酒")),
                node("葡萄酒", node("红葡萄酒"), node("白葡萄酒与桃红")),
                node("烈酒与蒸馏酒", node("威士忌与白兰地"), node("伏特加朗姆金酒等")),
                node("利口酒与开胃酒", node("利口酒"), node("开胃酒与苦味酒")),
                node("无酒精饮品", node("无酒精啤酒与葡萄酒"), node("其他无酒精替代饮品")),
                node("瓶装与即饮饮料", node("软饮料"), node("瓶装水与即饮茶咖啡")),
            ),
            node("非食品耗材",
                node("食品接触耗材", node("保鲜膜与铝箔"), node("食品袋与包装材料")),
                node("一次性用品", node("餐具与杯具"), node("纸品与清洁湿巾")),
                node("清洁与洗涤用品", node("厨房清洁剂"), node("洗涤与消毒用品")),
                node("厨房操作耗材", node("手套与防护用品"), node("标签与打印耗材")),
                node("垃圾处理用品", node("垃圾袋"), node("分类与回收耗材")),
            ),
            node("生活与杂项",
                node("家居与生活用品",
                    node("家居用品", node("收纳用品"), node("家居日用")),
                    node("清洁与洗护", node("家居清洁"), node("衣物洗护")),
                    node("生活纸品", node("纸巾"), node("卫生纸品")),
                ),
                node("个人用品",
                    node("个人护理", node("口腔护理"), node("身体与头发护理")),
                    node("个人日用品", node("随身用品"), node("其他个人用品")),
                ),
                node("工具与配件",
                    node("厨房工具", node("手动工具"), node("小型器具配件")),
                    node("设备配件", node("电器配件"), node("维修与安装配件")),
                ),
                node("健康与医疗用品",
                    node("药品", node("处方药"), node("非处方药"), node("外用药"), node("中成药及其他")),
                    node("医疗耗材", node("敷料与消毒用品"), node("测量与护理耗材")),
                    node("急救用品", node("急救包与基础用品"), node("应急防护用品")),
                ),
                node("杂项与其他",
                    node("有保质期的非食品物品", node("日化与护理"), node("其他效期物品")),
                    node("其他生活杂项", node("暂未细分物品"), node("其他非食品物品")),
                ),
            ),
        )

        private fun insertInventoryPresetNode(
            db: SupportSQLiteDatabase,
            node: InventoryPresetNode,
            parentId: String?,
            sortOrder: Int,
            path: String,
            persistedIds: MutableMap<String, String>,
        ): String? {
            val normalizedName = normalize(node.name)
            val existing = db.query(
                "SELECT id, status FROM archive_category " +
                    "WHERE library = ? AND parent_id IS ? AND normalized_name = ? LIMIT 1",
                arrayOf("INVENTORY", parentId, normalizedName),
            ).useRows { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null
            }

            // 用户已归档的同名节点视为主动删除，不擅自恢复，也不在其下生成孤立子节点。
            if (existing?.second == "ARCHIVED") return null
            val id = existing?.first ?: if (parentId == null) {
                categoryId("INVENTORY", node.name)
            } else {
                inventoryPresetId(path)
            }

            if (existing == null) {
                insertCategory(
                    db = db,
                    id = id,
                    library = "INVENTORY",
                    parentId = parentId,
                    name = node.name,
                    normalizedName = normalizedName,
                    englishName = null,
                    sortOrder = sortOrder,
                )
                val inserted = db.query(
                    "SELECT id FROM archive_category WHERE id = ? AND status = 'ACTIVE'",
                    arrayOf(id),
                ).useRows { it.moveToFirst() }
                check(inserted) { "inventory preset category was not persisted: $path" }
            }

            persistedIds[path] = id
            node.children.forEachIndexed { index, child ->
                insertInventoryPresetNode(
                    db = db,
                    node = child,
                    parentId = id,
                    sortOrder = index,
                    path = path + "/" + child.name,
                    persistedIds = persistedIds,
                )
            }
            return id
        }

        private fun inventoryPresetId(path: String): String =
            UUID.nameUUIDFromBytes("MISEBASE-INVENTORY-PRESET-V1:$path".toByteArray()).toString()

        private fun inventoryLegacyAliases(): Map<String, String> {
            val mapping = linkedMapOf<String, String>()
            fun add(path: String, vararg names: String) {
                names.forEach { mapping[normalize(it)] = path }
            }
            add("蔬菜与菌菇", "蔬菜与菌菇", "蔬菜", "菌菇", "蔬菜菌菇")
            add("水果", "水果", "鲜果", "水果类")
            add("肉类与禽类", "肉类与禽类", "肉类", "肉类禽类", "禽肉")
            add("水产与贝类", "水产与贝类", "水产", "海鲜", "鱼类贝类")
            add("乳制品与蛋类", "乳制品与蛋类", "乳制品", "奶制品", "蛋类")
            add("粮食与淀粉", "粮食与淀粉", "粮食", "主食", "淀粉")
            add("调味品与干货", "调味品与干货", "调味品", "调味料", "干货")
            add("预包装与加工食品", "预包装与加工食品", "加工食品", "预包装食品", "即食食品")
            add("饮品与甜品原料", "饮品与甜品原料", "饮品原料", "甜品原料", "咖啡茶饮")
            add("酒水", "酒水", "酒类", "酒水饮料", "饮酒")
            add("非食品耗材", "非食品耗材", "耗材", "非食品", "厨房耗材")
            add("生活与杂项", "生活与杂项", "生活用品", "杂项", "日用品")
            return mapping
        }

        private fun seedRecipeCategories(db: SupportSQLiteDatabase) {
            val rows =
                db
                    .query(
                        "SELECT category, MIN(rowid) AS first_row FROM recipe " +
                            "WHERE (seed_version IS NULL OR seed_version <> '$TEST_BATCH') " +
                            "GROUP BY category ORDER BY first_row",
                    ).useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(cursor.getString(0) to cursor.getLong(1))
                            }
                        }
                    }
            val categoryIds = linkedMapOf<String, String>()
            rows.forEachIndexed { index, (raw, _) ->
                val id = categoryId("RECIPE", raw)
                categoryIds[raw] = id
                insertCategory(
                    db = db,
                    id = id,
                    library = "RECIPE",
                    parentId = null,
                    name = recipeCategoryLabel(raw),
                    normalizedName = normalize(raw),
                    englishName = raw,
                    sortOrder = index,
                )
            }
            db
                .query(
                    "SELECT id, category FROM recipe " +
                        "WHERE (seed_version IS NULL OR seed_version <> '$TEST_BATCH')",
                ).useRows { cursor ->
                    while (cursor.moveToNext()) {
                        val kind = "RECIPE"
                        val recordId = cursor.getString(0)
                        val categoryId = categoryIds[cursor.getString(1)] ?: continue
                        insertAssignment(db, kind, recordId, categoryId)
                    }
                }
        }

        private fun seedReferenceCategories(db: SupportSQLiteDatabase) {
            val rows =
                db
                    .query(
                        "SELECT kind, category, MIN(rowid) AS first_row FROM kitchen_reference " +
                            "WHERE category IS NOT NULL AND trim(category) <> '' " +
                            "AND (seed_version IS NULL OR seed_version <> '$TEST_BATCH') " +
                            "GROUP BY kind, category ORDER BY first_row",
                    ).useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(Triple(cursor.getString(0), cursor.getString(1), cursor.getLong(2)))
                            }
                        }
                    }
            val categoryIds = mutableMapOf<Pair<String, String>, String>()
            rows.forEachIndexed { index, (kind, name, _) ->
                val id = categoryId(kind, name)
                categoryIds[kind to name] = id
                insertCategory(
                    db = db,
                    id = id,
                    library = kind,
                    parentId = null,
                    name = name,
                    normalizedName = normalize(name),
                    englishName = null,
                    sortOrder = index,
                )
            }
            db
                .query(
                    "SELECT id, kind, category FROM kitchen_reference " +
                        "WHERE category IS NOT NULL " +
                        "AND (seed_version IS NULL OR seed_version <> '$TEST_BATCH')",
                ).useRows { cursor ->
                    while (cursor.moveToNext()) {
                        val recordId = cursor.getString(0)
                        val kind = cursor.getString(1)
                        val category = cursor.getString(2)
                        val categoryId = categoryIds[kind to category] ?: continue
                        insertAssignment(db, kind, recordId, categoryId)
                    }
                }
        }

        private fun seedLibrary(
            db: SupportSQLiteDatabase,
            library: String,
            query: String,
            recordQuery: String,
            recordKind: String,
            categoryValueIndex: Int,
        ) {
            val rows =
                db.query(query).useRows { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(cursor.getString(0) to cursor.getLong(1))
                        }
                    }
                }
            val categoryIds = linkedMapOf<String, String>()
            rows.forEachIndexed { index, (name, _) ->
                val id = categoryId(library, name)
                categoryIds[name] = id
                insertCategory(
                    db = db,
                    id = id,
                    library = library,
                    parentId = null,
                    name = name,
                    normalizedName = normalize(name),
                    englishName = null,
                    sortOrder = index,
                )
            }
            db.query(recordQuery).useRows { cursor ->
                while (cursor.moveToNext()) {
                    val recordId = cursor.getString(0)
                    val category = cursor.getString(categoryValueIndex)
                    val categoryId = categoryIds[category] ?: continue
                    insertAssignment(db, recordKind, recordId, categoryId)
                }
            }
        }

        private fun deleteTestData(db: SupportSQLiteDatabase) {
            val sauceIds =
                db
                    .query("SELECT id FROM sauce WHERE seed_version = ?", arrayOf(TEST_BATCH))
                    .useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) add(cursor.getString(0))
                        }
                    }
            sauceIds.forEach { id ->
                db.execSQL("DELETE FROM sauce WHERE id = ?", arrayOf(id))
                db.execSQL(
                    "DELETE FROM archive_category_assignment WHERE record_kind = 'SAUCE' AND record_id = ?",
                    arrayOf(id),
                )
            }
            db.execSQL(
                "DELETE FROM archive_category_assignment WHERE category_id IN " +
                    "(SELECT id FROM archive_category WHERE test_batch = ?)",
                arrayOf(TEST_BATCH),
            )
            // 按叶节点自底向上删除测试树。不能把整棵树一次性 parent_id=NULL：
            // sibling 唯一索引也约束已归档节点，不同分支的同名子分类会因此冲突。
            deleteTestBatchCategories(db)
            deleteCategoriesWithTestPrefix(db)
        }

        /**
         * 自底向上清理指定批次的分类。
         * 若测试节点仍承载非测试子分类，则保留该节点并解除测试批次标记，
         * 防止清理测试数据时移动或丢失正式分类。
         */
        private fun deleteTestBatchCategories(db: SupportSQLiteDatabase) {
            while (true) {
                val leaves = db.query(
                    "SELECT category.id FROM archive_category category " +
                        "WHERE category.test_batch = ? AND NOT EXISTS (" +
                        "SELECT 1 FROM archive_category child WHERE child.parent_id = category.id)",
                    arrayOf(TEST_BATCH),
                ).useRows { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.getString(0))
                    }
                }
                if (leaves.isNotEmpty()) {
                    leaves.forEach { id ->
                        db.execSQL("DELETE FROM archive_category WHERE id = ?", arrayOf(id))
                    }
                    continue
                }

                // 无可删除叶节点时，剩余测试节点必然承载非测试后代。
                // 将这些节点转为普通分类容器；不改变名称、父级、状态及其档案关联。
                val preserved = db.query(
                    "SELECT DISTINCT category.id FROM archive_category category " +
                        "JOIN archive_category child ON child.parent_id = category.id " +
                        "WHERE category.test_batch = ? AND child.test_batch IS NOT ?",
                    arrayOf(TEST_BATCH),
                ).useRows { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.getString(0))
                    }
                }
                if (preserved.isEmpty()) break
                preserved.forEach { id ->
                    db.execSQL(
                        "UPDATE archive_category SET test_batch = NULL, updated_at = ?, " +
                            "revision = revision + 1 WHERE id = ?",
                        arrayOf(clock.now().toEpochMilli(), id),
                    )
                }
            }
        }

        /**
         * 清除历史遗留的“测试…”分类（不限于当前 test_batch）。
         * 若测试分类下意外存在正式子分类，先将其逐级提升到最近的非测试祖先，
         * 不删除正式分类，也不触碰其档案本身。
         */
        private fun deleteCategoriesWithTestPrefix(db: SupportSQLiteDatabase) {
            db.execSQL(
                "DELETE FROM archive_category_assignment WHERE category_id IN " +
                    "(SELECT id FROM archive_category WHERE name LIKE '测试%')",
            )

            // 历史测试分类下可能残留正式子分类。逐条提升，并按唯一索引的完整键检查
            // 目标父级（包括已归档节点）；同名冲突时保留原父子关系，绝不批量 UPDATE。
            val testParents = db.query(
                "SELECT id, library, parent_id FROM archive_category WHERE name LIKE '测试%'",
            ).useRows { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                    }
                }
            }
            testParents.forEach { (testParentId, library, targetParentId) ->
                val children = db.query(
                    "SELECT id, normalized_name FROM archive_category " +
                        "WHERE parent_id = ? AND name NOT LIKE '测试%' ORDER BY sort_order, id",
                    arrayOf(testParentId),
                ).useRows { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(cursor.getString(0) to cursor.getString(1))
                        }
                    }
                }
                children.forEach { (childId, normalizedName) ->
                    val collision = db.query(
                        "SELECT 1 FROM archive_category WHERE library = ? AND parent_id IS ? " +
                            "AND normalized_name = ? AND id <> ? LIMIT 1",
                        arrayOf(library, targetParentId, normalizedName, childId),
                    ).useRows { it.moveToFirst() }
                    if (!collision) {
                        db.execSQL(
                            "UPDATE archive_category SET parent_id = ?, updated_at = ?, " +
                                "revision = revision + 1 WHERE id = ? AND parent_id = ?",
                            arrayOf(targetParentId, clock.now().toEpochMilli(), childId, testParentId),
                        )
                    }
                }
            }

            // 只删除已经没有任何子节点的测试分类。仍承载正式分类的测试祖先保留，
            // 避免为清理测试数据而丢失正式分类或触发同级唯一索引。
            while (true) {
                val deleted = db.query(
                    "SELECT id FROM archive_category test WHERE name LIKE '测试%' " +
                        "AND NOT EXISTS (SELECT 1 FROM archive_category child WHERE child.parent_id = test.id)",
                ).useRows { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.getString(0))
                    }
                }
                if (deleted.isEmpty()) break
                deleted.forEach { id ->
                    db.execSQL("DELETE FROM archive_category WHERE id = ?", arrayOf(id))
                }
            }
        }

        private fun insertCategory(
            db: SupportSQLiteDatabase,
            id: String,
            library: String,
            parentId: String?,
            name: String,
            normalizedName: String,
            englishName: String?,
            sortOrder: Int,
            testBatch: String? = null,
            now: Long = clock.now().toEpochMilli(),
        ) {
            db.execSQL(
                "INSERT OR IGNORE INTO archive_category " +
                    "(id,library,parent_id,name,normalized_name,english_name,sort_order,status," +
                    "test_batch,created_at,updated_at,revision) " +
                    "VALUES (?,?,?,?,?,?,?,'ACTIVE',?,?,?,1)",
                arrayOf(
                    id,
                    library,
                    parentId,
                    name,
                    normalizedName,
                    englishName,
                    sortOrder,
                    testBatch,
                    now,
                    now,
                ),
            )
        }

        private fun insertAssignment(
            db: SupportSQLiteDatabase,
            recordKind: String,
            recordId: String,
            categoryId: String,
        ) {
            val now = clock.now().toEpochMilli()
            val id =
                UUID
                    .nameUUIDFromBytes("MISEBASE-CATEGORY-ASSIGN:$recordKind:$recordId".toByteArray())
                    .toString()
            db.execSQL(
                "INSERT OR IGNORE INTO archive_category_assignment " +
                    "(id,record_kind,record_id,category_id,created_at,updated_at) VALUES (?,?,?,?,?,?)",
                arrayOf(id, recordKind, recordId, categoryId, now, now),
            )
        }

        private fun categoryId(
            library: String,
            value: String,
        ): String = UUID.nameUUIDFromBytes("MISEBASE-CATEGORY:$library:${normalize(value)}".toByteArray()).toString()

        private fun normalize(value: String): String = value.trim().lowercase(Locale.ROOT)

        private fun recipeCategoryLabel(raw: String): String =
            when (raw) {
                "STOCK" -> "汤底 / 高汤"
                "PREP" -> "预制件"
                "COMPONENT" -> "组件"
                "DISH" -> "菜品"
                "OTHER" -> "其他"
                else -> raw
            }

        private fun putMetadata(
            db: SupportSQLiteDatabase,
            key: String,
            value: String,
        ) {
            db.execSQL(
                "INSERT OR REPLACE INTO app_metadata (key,value,updated_at) VALUES (?,?,?)",
                arrayOf(key, value, clock.now().toEpochMilli()),
            )
        }

        private fun <T> Cursor.useRows(block: (Cursor) -> T): T = use(block)

        private companion object {
            const val INVENTORY_PRESET_KEY = "inventory_category_preset_version"
            const val INVENTORY_PRESET_VERSION = "1"
            const val TEST_BATCH = "UI-CATEGORY-TEST-V1"
            const val TEST_STATE_KEY = "archive_category_test_state"
            const val TEST_STATE_DISABLED = "disabled"
        }
    }
