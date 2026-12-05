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
            data class Path(
                val root: String,
                val middle: String,
                val leaf: String,
            )

            fun pathFor(
                library: String,
                raw: String,
            ): Path? {
                // 已属于规范分类树的一级节点不能再次按“旧档案分类”迁移，
                // 否则重复启动时会把规范根节点本身归档。
                val canonicalRoots =
                    when (library) {
                        "SAUCE" -> setOf("基础酱汁", "冷制与调味酱汁", "复合酱汁")
                        "INGREDIENT" -> setOf("植物性食材", "动物性食材", "饮品原料", "基础干货与调味")
                        "RECIPE" -> setOf("基础制备", "菜品组成", "完整菜单", "世界菜谱")
                        "COCKTAIL" -> setOf("含酒精饮品", "无酒精饮品")
                        "SEASONAL_MENU" -> setOf("年度菜单")
                        "HISTORICAL_MENU" -> setOf("历史归档")
                        else -> emptySet()
                    }
                if (raw in canonicalRoots) return null
                return when (library) {
                    "SAUCE" ->
                        when (raw) {
                            "乳化酱汁", "蛋黄乳化酱", "基础母酱", "棕色基础酱汁" ->
                                Path(
                                    "基础酱汁",
                                    "基础母酱",
                                    if (raw ==
                                        "基础母酱"
                                    ) {
                                        "其他母酱"
                                    } else {
                                        raw
                                    },
                                )
                            "冷制酱汁", "冷制调味汁", "冷制乳化酱汁", "冷制调味油" ->
                                Path(
                                    "冷制与调味酱汁",
                                    "冷制酱汁",
                                    if (raw ==
                                        "冷制酱汁"
                                    ) {
                                        "其他冷制酱汁"
                                    } else {
                                        raw
                                    },
                                )
                            "复合酱汁", "复合热酱汁", "番茄复合酱汁", "热制黄油酱汁" ->
                                Path(
                                    "复合酱汁",
                                    "复合热酱汁",
                                    if (raw ==
                                        "复合酱汁"
                                    ) {
                                        "复合热酱汁档案"
                                    } else {
                                        raw
                                    },
                                )
                            else -> null
                        }
                    "INGREDIENT" -> {
                        if (raw == "食材") return null
                        val isDairyOrEgg =
                            raw.contains("乳") ||
                                raw.contains("蛋") ||
                                raw.contains("奶") ||
                                raw.contains("芝士") ||
                                raw.contains("黄油")
                        val isMeatOrSeafood =
                            raw.contains("肉") || raw.contains("禽") || raw.contains("水产") || raw.contains("海鲜")
                        val isPlant = raw.contains("蔬") || raw.contains("水果") || raw.contains("香草") || raw.contains("菌")
                        val isBeverage =
                            raw.contains("酒") || raw.contains("饮品") || raw.contains("咖啡") || raw.contains("茶")
                        val isDryGoods =
                            listOf("粮", "干货", "调味", "香料", "豆类", "谷物", "淀粉", "面粉", "坚果")
                                .any(raw::contains)
                        if (!isDairyOrEgg && !isMeatOrSeafood && !isPlant && !isBeverage && !isDryGoods) return null
                        val root =
                            when {
                                isDairyOrEgg || isMeatOrSeafood -> "动物性食材"
                                isPlant -> "植物性食材"
                                isBeverage -> "饮品原料"
                                else -> "基础干货与调味"
                            }
                        val middle =
                            when {
                                isDairyOrEgg -> "乳制品与蛋类"
                                isMeatOrSeafood -> "肉类与水产"
                                isPlant -> "蔬果与香草"
                                isBeverage -> "酒水与调饮原料"
                                else -> "粮食、干货与调味"
                            }
                        val leaf =
                            if (raw == middle &&
                                middle == "酒水与调饮原料"
                            ) {
                                "调酒基底与辅料"
                            } else if (raw == middle) {
                                "其他"
                            } else {
                                raw
                            }
                        Path(root, middle, leaf)
                    }
                    "RECIPE" ->
                        when (raw) {
                            "菜谱" -> null
                            "STOCK", "汤底 / 高汤" -> Path("基础制备", "汤底与高汤", "汤底 / 高汤")
                            "PREP", "预制件" -> Path("基础制备", "预制件", "预制件档案")
                            "COMPONENT", "组件" -> Path("菜品组成", "组件", "组件档案")
                            "DISH", "菜品" -> Path("完整菜单", "其他完整菜品", "菜品档案")
                            "OTHER", "其他" -> Path("世界菜谱", "现代原创料理", "待归类料理")
                            else -> null
                        }
                    "COCKTAIL" ->
                        when (raw) {
                            "含酒精饮品", "无酒精饮品" -> null
                            "经典搅拌酒", "酸味鸡尾酒", "气泡长饮", "咖啡鸡尾酒" ->
                                Path("含酒精饮品", "经典与原创", raw)
                            "气泡与果饮", "无酒精特调" -> Path("无酒精饮品", "无酒精特调", raw)
                            else -> null
                        }
                    "SEASONAL_MENU" ->
                        when {
                            raw == "当季菜单" || raw == "年度菜单" -> null
                            raw.matches(Regex("\\d{4}")) -> Path("年度菜单", raw, "季节菜单")
                            raw in setOf("春季", "夏季", "秋季", "冬季") -> Path("年度菜单", "未指定年份", raw)
                            else -> null
                        }
                    "HISTORICAL_MENU" ->
                        when {
                            raw == "历史菜单" || raw == "历史归档" -> null
                            raw.matches(Regex("\\d{4}")) -> Path("历史归档", raw, "季节菜单")
                            raw in setOf("春季", "夏季", "秋季", "冬季") -> Path("历史归档", "未指定年份", raw)
                            else -> null
                        }
                    else -> null
                }
            }

            var applyRecipeSeedOrdering = false

            fun ensureNode(
                library: String,
                parentId: String?,
                name: String,
                sortOrder: Int,
                pathKey: String,
            ): String {
                val normalized = normalize(name)
                val existing =
                    db
                        .query(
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
                    if (applyRecipeSeedOrdering) {
                        db.execSQL(
                            "UPDATE archive_category SET sort_order = ?, updated_at = ?, revision = revision + 1 " +
                                "WHERE id = ? AND sort_order <> ?",
                            arrayOf(sortOrder, clock.now().toEpochMilli(), existing.first, sortOrder),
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
                return db
                    .query(
                        "SELECT id FROM archive_category WHERE library = ? AND parent_id IS ? " +
                            "AND normalized_name = ? AND status = 'ACTIVE' ORDER BY id LIMIT 1",
                        arrayOf(library, parentId, normalized),
                    ).useRows { cursor ->
                        check(cursor.moveToFirst()) { "category node insert failed: $library/$pathKey" }
                        cursor.getString(0)
                    }
            }

            val libraryEntryNames =
                mapOf(
                    "SAUCE" to "酱汁",
                    "INGREDIENT" to "食材",
                    "RECIPE" to "菜谱",
                    "SEASONAL_MENU" to "当季菜单",
                    "HISTORICAL_MENU" to "历史菜单",
                    "COCKTAIL" to "调酒",
                )

            val now = clock.now().toEpochMilli()

            fun ensurePath(
                library: String,
                path: Path,
                sortOrder: Int,
            ): String {
                val libraryEntry =
                    when (library) {
                        "SAUCE" -> "酱汁"
                        "INGREDIENT" -> "食材"
                        "RECIPE" -> "菜谱"
                        "SEASONAL_MENU" -> "当季菜单"
                        "HISTORICAL_MENU" -> "历史菜单"
                        else -> null
                    }
                val nodes =
                    if (path.root ==
                        libraryEntry
                    ) {
                        listOf(path.middle, path.leaf)
                    } else {
                        listOf(path.root, path.middle, path.leaf)
                    }
                var parentId: String? = null
                nodes.forEachIndexed { index, name ->
                    parentId =
                        ensureNode(
                            library = library,
                            parentId = parentId,
                            name = name,
                            sortOrder = sortOrder + index,
                            pathKey = nodes.take(index + 1).joinToString("/"),
                        )
                }
                return requireNotNull(parentId)
            }

            fun findCategoryIdByNormalized(
                library: String,
                parentId: String?,
                normalizedName: String,
                excludeId: String? = null,
            ): String? =
                db
                    .query(
                        "SELECT id FROM archive_category WHERE library = ? AND parent_id IS ? " +
                            "AND normalized_name = ? AND id <> COALESCE(?, '') " +
                            "ORDER BY CASE status WHEN 'ACTIVE' THEN 0 ELSE 1 END, id LIMIT 1",
                        arrayOf(library, parentId, normalizedName, excludeId),
                    ).useRows { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

            fun findCategoryId(
                library: String,
                parentId: String?,
                name: String,
            ): String? = findCategoryIdByNormalized(library, parentId, normalize(name))

            fun mergeCategoryTree(
                oldId: String,
                targetId: String,
            ) {
                db.execSQL(
                    "UPDATE archive_category_assignment SET category_id = ?, updated_at = ? WHERE category_id = ?",
                    arrayOf(targetId, now, oldId),
                )
                db.execSQL(
                    "UPDATE kitchen_studio_record SET category_id = ?, updated_at = ? WHERE category_id = ?",
                    arrayOf(targetId, now, oldId),
                )
                val targetLibrary =
                    db
                        .query(
                            "SELECT library FROM archive_category WHERE id = ?",
                            arrayOf(targetId),
                        ).useRows { cursor ->
                            check(cursor.moveToFirst())
                            cursor.getString(0)
                        }
                val oldChildren =
                    db
                        .query(
                            "SELECT id, normalized_name FROM archive_category WHERE parent_id = ? AND status = 'ACTIVE' ORDER BY sort_order, id",
                            arrayOf(oldId),
                        ).useRows { cursor ->
                            buildList {
                                while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1))
                            }
                        }
                oldChildren.forEach { (childId, normalizedName) ->
                    val matchingTarget =
                        findCategoryIdByNormalized(
                            library = targetLibrary,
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
                            val nestedMatch =
                                findCategoryIdByNormalized(
                                    library = targetLibrary,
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

            fun archiveMergedCategory(
                oldId: String,
                initialTargetId: String,
            ) {
                mergeCategoryTree(oldId, initialTargetId)
                val identity =
                    db
                        .query(
                            "SELECT library, normalized_name FROM archive_category WHERE id = ?",
                            arrayOf(oldId),
                        ).useRows { cursor ->
                            check(cursor.moveToFirst())
                            cursor.getString(0) to cursor.getString(1)
                        }
                var archiveParentId = initialTargetId
                while (true) {
                    val nestedMatch =
                        findCategoryIdByNormalized(
                            library = identity.first,
                            parentId = archiveParentId,
                            normalizedName = identity.second,
                            excludeId = oldId,
                        ) ?: break
                    mergeCategoryTree(oldId, nestedMatch)
                    archiveParentId = nestedMatch
                }
                db.execSQL(
                    "UPDATE archive_category SET parent_id = ?, status = 'ARCHIVED', " +
                        "updated_at = ?, revision = revision + 1 WHERE id = ?",
                    arrayOf(archiveParentId, now, oldId),
                )
            }

            fun removeDuplicateLibraryEntry(
                library: String,
                entryName: String,
            ) {
                val duplicateRoots =
                    db
                        .query(
                            "SELECT id FROM archive_category WHERE library = ? AND parent_id IS NULL " +
                                "AND normalized_name = ? AND status = 'ACTIVE'",
                            arrayOf(library, normalize(entryName)),
                        ).useRows { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
                duplicateRoots.forEach { duplicateRootId ->
                    val children =
                        db
                            .query(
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
                        val target =
                            when (library) {
                                "SAUCE" -> {
                                    val targetPath =
                                        when (childName) {
                                            "基础母酱" -> "基础酱汁" to "基础母酱"
                                            "冷制酱汁" -> "冷制与调味酱汁" to "冷制酱汁"
                                            "复合酱汁" -> "复合酱汁" to "复合热酱汁"
                                            else -> null
                                        }
                                    val targetRootId = targetPath?.first?.let { findCategoryId(library, null, it) }
                                    if (targetRootId != null && targetPath != null) {
                                        findCategoryId(library, targetRootId, targetPath.second)
                                    } else {
                                        null
                                    }
                                }
                                "INGREDIENT" -> {
                                    val targetRootName =
                                        when (childName) {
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
                        val seasonalTarget =
                            if (seasonalLibrary && target != null) {
                                findCategoryIdByNormalized(library, target, childNormalizedName) ?: target
                            } else {
                                target
                            }
                        if (seasonalLibrary && target != null && seasonalTarget == target) {
                            db.execSQL(
                                "UPDATE archive_category SET parent_id = ?, updated_at = ?, revision = revision + 1 WHERE id = ?",
                                arrayOf(target, now, childId),
                            )
                        } else if (seasonalTarget != null && seasonalTarget != childId) {
                            archiveMergedCategory(childId, seasonalTarget)
                        } else {
                            // 未识别的旧分支优先提升为根分类；若同名根节点已存在，
                            // 则合并到该节点，不能直接 parent_id=NULL，否则触发
                            // ux_archive_category_sibling_name（该索引也包含已归档节点）。
                            val matchingRoot = findCategoryIdByNormalized(library, null, childNormalizedName, childId)
                            if (matchingRoot != null) {
                                archiveMergedCategory(childId, matchingRoot)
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

            // 菜谱库新版分类：四个固定根分类；世界菜谱按洲、区域、国家/地区及地方菜系展开。
            // 仅创建分类节点，不新增档案字段、标签或其他业务结构。
            fun seedRecipeTree(paths: List<List<String>>) {
                val currentVersion =
                    db
                        .query(
                            "SELECT value FROM app_metadata WHERE key = ?",
                            arrayOf(RECIPE_TREE_VERSION_KEY),
                        ).useRows { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                applyRecipeSeedOrdering = currentVersion != RECIPE_TREE_VERSION
                val siblingOrders = mutableMapOf<String, LinkedHashMap<String, Int>>()
                paths.forEach { nodes ->
                    var parentId: String? = null
                    nodes.forEachIndexed { depth, name ->
                        val parentKey = parentId ?: "<ROOT>"
                        val siblings = siblingOrders.getOrPut(parentKey) { linkedMapOf() }
                        val sortOrder = siblings.getOrPut(normalize(name)) { siblings.size * 10 }
                        parentId =
                            ensureNode(
                                library = "RECIPE",
                                parentId = parentId,
                                name = name,
                                sortOrder = sortOrder,
                                pathKey = nodes.take(depth + 1).joinToString("/"),
                            )
                    }
                }
                applyRecipeSeedOrdering = false
                if (currentVersion != RECIPE_TREE_VERSION) {
                    putMetadata(db, RECIPE_TREE_VERSION_KEY, RECIPE_TREE_VERSION)
                }
            }

            val recipeTree = mutableListOf<List<String>>()

            fun recipePath(vararg nodes: String) {
                recipeTree += nodes.toList()
            }

            // 四个固定一级分类及其日常使用子分类。
            recipePath("基础制备")
            listOf("汤底与高汤", "酱汁基础制备", "香料与调味基础", "腌制与预处理", "发酵与熟成", "面团与基础面糊", "预制件", "其他基础制备")
                .forEach { recipePath("基础制备", it) }
            recipePath("基础制备", "汤底与高汤", "汤底")
            recipePath("基础制备", "汤底与高汤", "高汤")
            recipePath("菜品组成")
            listOf("组件", "配菜", "馅料", "装饰与点缀", "复合调味组成", "其他菜品组成")
                .forEach { recipePath("菜品组成", it) }
            recipePath("完整菜单")
            listOf("前菜", "汤品", "沙拉", "主菜", "配菜", "甜品", "面包与烘焙", "早餐与早午餐", "小食", "饮品", "调酒", "当季菜单", "其他完整菜品")
                .forEach { recipePath("完整菜单", it) }

            // 世界菜谱：传统菜系。
            recipePath("世界菜谱")
            recipePath("世界菜谱", "传统菜系")
            val continents = listOf("亚洲菜系", "欧洲菜系", "非洲菜系", "美洲菜系", "大洋洲菜系")
            continents.forEach { recipePath("世界菜谱", "传统菜系", it) }

            fun country(
                region: String,
                name: String,
                cuisine: String = "${name}料理",
            ) {
                val continent =
                    when (region) {
                        "东亚", "东南亚", "南亚", "中亚", "西亚" -> "亚洲菜系"
                        "北欧", "西欧", "南欧", "东欧", "中欧", "巴尔干半岛", "波罗的海地区" -> "欧洲菜系"
                        "北非", "西非", "中非", "东非", "南部非洲", "印度洋岛屿" -> "非洲菜系"
                        "北美", "中美洲", "加勒比", "南美洲" -> "美洲菜系"
                        "澳大利亚与新西兰", "美拉尼西亚", "密克罗尼西亚", "波利尼西亚" -> "大洋洲菜系"
                        else -> error("Unknown recipe geography region: $region")
                    }
                recipePath("世界菜谱", "传统菜系", continent, region, name, cuisine)
            }

            // 亚洲
            val asia = "亚洲菜系"
            listOf("东亚", "东南亚", "南亚", "中亚", "西亚").forEach { recipePath("世界菜谱", "传统菜系", asia, it) }
            country("东亚", "中国", "中国菜系")
            listOf("鲁菜", "川菜", "粤菜", "苏菜", "浙菜", "闽菜", "湘菜", "徽菜", "京菜", "东北菜", "西北菜", "云贵菜", "赣菜", "客家菜", "潮汕菜")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "中国", "中国菜系", it) }
            country("东亚", "日本", "日本料理")
            // 日本：以农林水产省47都道府县地方料理数据库为依据，按实际饮食地理分区。
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "北海道")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "东北地方")
            listOf("青森县", "岩手县", "宫城县", "秋田县", "山形县", "福岛县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "东北地方", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "关东地方")
            listOf("茨城县", "栃木县", "群马县", "埼玉县", "千叶县", "东京都", "神奈川县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "关东地方", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方", "北陆地区")
            listOf("富山县", "石川县", "福井县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方", "北陆地区", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方", "甲信越地区")
            listOf("新潟县", "山梨县", "长野县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方", "甲信越地区", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方", "东海地区")
            listOf("岐阜县", "静冈县", "爱知县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中部地方", "东海地区", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "近畿地方")
            listOf("滋贺县", "京都府", "大阪府", "兵库县", "奈良县", "和歌山县", "三重县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "近畿地方", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中国地方")
            listOf("鸟取县", "岛根县", "冈山县", "广岛县", "山口县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "中国地方", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "四国地方")
            listOf("德岛县", "香川县", "爱媛县", "高知县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "四国地方", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "九州地方")
            listOf("福冈县", "佐贺县", "长崎县", "熊本县", "大分县", "宫崎县", "鹿儿岛县")
                .forEach { recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "九州地方", it) }
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "冲绳")
            // 具有明确独立饮食传统的地方菜系继续细分到府县。
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "北海道", "北海道地方料理")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "京都府", "京料理")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "大阪府", "大阪料理")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "香川县", "讃岐料理")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "广岛县", "广岛地方料理")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "福冈县", "博多料理")
            recipePath("世界菜谱", "传统菜系", asia, "东亚", "日本", "日本料理", "冲绳", "琉球料理")
            country("东亚", "韩国", "韩国料理")
            country("东亚", "朝鲜", "朝鲜料理")
            country("东亚", "蒙古", "蒙古料理")
            country("东亚", "台湾地区", "台湾地方料理")
            country("东南亚", "越南")
            country("东南亚", "泰国")
            country("东南亚", "缅甸")
            country("东南亚", "柬埔寨")
            country("东南亚", "老挝")
            country("东南亚", "马来西亚")
            country("东南亚", "新加坡")
            country("东南亚", "印度尼西亚")
            country("东南亚", "菲律宾")
            country("东南亚", "文莱")
            country("东南亚", "东帝汶")
            country("南亚", "印度")
            country("南亚", "巴基斯坦")
            country("南亚", "孟加拉国")
            country("南亚", "斯里兰卡")
            country("南亚", "尼泊尔")
            country("南亚", "不丹")
            country("南亚", "马尔代夫")
            country("中亚", "哈萨克斯坦")
            country("中亚", "乌兹别克斯坦")
            country("中亚", "吉尔吉斯斯坦")
            country("中亚", "塔吉克斯坦")
            country("中亚", "土库曼斯坦")
            country("西亚", "土耳其")
            country("西亚", "伊朗")
            country("西亚", "伊拉克")
            country("西亚", "叙利亚")
            country("西亚", "黎巴嫩")
            country("西亚", "约旦")
            country("西亚", "以色列")
            country("西亚", "巴勒斯坦地区")
            country("西亚", "沙特阿拉伯")
            country("西亚", "也门")
            country("西亚", "阿曼")
            country("西亚", "阿联酋")
            country("西亚", "卡塔尔")
            country("西亚", "巴林")
            country("西亚", "科威特")
            country("西亚", "亚美尼亚")
            country("西亚", "阿塞拜疆")
            country("西亚", "格鲁吉亚")

            // 欧洲
            listOf("北欧", "西欧", "南欧", "东欧", "中欧", "巴尔干半岛", "波罗的海地区").forEach { recipePath("世界菜谱", "传统菜系", "欧洲菜系", it) }
            listOf("法国", "德国", "荷兰", "比利时", "卢森堡", "瑞士", "奥地利", "英国", "爱尔兰")
                .forEach { country("西欧", it) }
            listOf("意大利", "西班牙", "葡萄牙", "希腊", "马耳他", "塞浦路斯", "安道尔", "圣马力诺", "梵蒂冈")
                .forEach { country("南欧", it) }
            listOf("丹麦", "瑞典", "挪威", "芬兰", "冰岛")
                .forEach { country("北欧", it) }
            listOf("波兰", "捷克", "斯洛伐克", "匈牙利", "罗马尼亚", "保加利亚", "乌克兰", "白俄罗斯", "俄罗斯", "摩尔多瓦")
                .forEach { country("东欧", it) }
            listOf("斯洛文尼亚", "克罗地亚", "波黑", "塞尔维亚", "黑山", "科索沃", "阿尔巴尼亚", "北马其顿")
                .forEach { country("巴尔干半岛", it) }
            listOf("爱沙尼亚", "拉脱维亚", "立陶宛")
                .forEach { country("波罗的海地区", it) }
            // 欧洲国家的地方菜系改为归属各自国家，不再集中放在洲级“地方菜系”目录。

            // 非洲
            listOf("北非", "西非", "中非", "东非", "南部非洲", "印度洋岛屿").forEach { recipePath("世界菜谱", "传统菜系", "非洲菜系", it) }
            listOf("摩洛哥", "阿尔及利亚", "突尼斯", "利比亚", "埃及", "苏丹", "南苏丹", "毛里塔尼亚")
                .forEach { country("北非", it) }
            listOf(
                "尼日利亚",
                "加纳",
                "塞内加尔",
                "科特迪瓦",
                "马里",
                "布基纳法索",
                "尼日尔",
                "几内亚",
                "几内亚比绍",
                "冈比亚",
                "塞拉利昂",
                "利比里亚",
                "多哥",
                "贝宁",
                "佛得角",
            ).forEach { country("西非", it) }
            listOf("喀麦隆", "乍得", "中非共和国", "赤道几内亚", "加蓬", "刚果共和国", "刚果民主共和国", "圣多美和普林西比")
                .forEach { country("中非", it) }
            listOf("埃塞俄比亚", "厄立特里亚", "索马里", "吉布提", "肯尼亚", "乌干达", "坦桑尼亚", "卢旺达", "布隆迪")
                .forEach { country("东非", it) }
            listOf("南非", "纳米比亚", "博茨瓦纳", "津巴布韦", "赞比亚", "马拉维", "莫桑比克", "安哥拉", "莱索托", "斯威士兰")
                .forEach { country("南部非洲", it) }
            listOf("马达加斯加", "毛里求斯", "塞舌尔", "科摩罗")
                .forEach { country("印度洋岛屿", it) }

            // 美洲
            listOf("北美", "中美洲", "加勒比", "南美洲").forEach { recipePath("世界菜谱", "传统菜系", "美洲菜系", it) }
            listOf("美国", "加拿大", "墨西哥").forEach { country("北美", it) }
            listOf("危地马拉", "伯利兹", "洪都拉斯", "萨尔瓦多", "尼加拉瓜", "哥斯达黎加", "巴拿马")
                .forEach { country("中美洲", it) }
            listOf(
                "古巴",
                "牙买加",
                "海地",
                "多米尼加",
                "巴哈马",
                "巴巴多斯",
                "特立尼达和多巴哥",
                "格林纳达",
                "圣卢西亚",
                "圣文森特和格林纳丁斯",
                "安提瓜和巴布达",
                "圣基茨和尼维斯",
                "多米尼克",
            ).forEach { country("加勒比", it) }
            listOf("巴西", "阿根廷", "智利", "秘鲁", "哥伦比亚", "委内瑞拉", "厄瓜多尔", "玻利维亚", "巴拉圭", "乌拉圭", "圭亚那", "苏里南")
                .forEach { country("南美洲", it) }

            // 大洋洲
            listOf("澳大利亚与新西兰", "美拉尼西亚", "密克罗尼西亚", "波利尼西亚").forEach { recipePath("世界菜谱", "传统菜系", "大洋洲菜系", it) }
            country("澳大利亚与新西兰", "澳大利亚")
            country("澳大利亚与新西兰", "新西兰")
            listOf("巴布亚新几内亚", "斐济", "所罗门群岛", "瓦努阿图").forEach { country("美拉尼西亚", it) }
            listOf("密克罗尼西亚联邦", "帕劳", "马绍尔群岛", "瑙鲁", "基里巴斯").forEach { country("密克罗尼西亚", it) }
            listOf("萨摩亚", "汤加", "图瓦卢", "库克群岛", "纽埃").forEach { country("波利尼西亚", it) }

            // 有充分地方饮食资料支持的国家继续细分；不为每个行政区机械建空节点。
            fun regionalAreas(
                region: String,
                countryName: String,
                nationalCuisine: String,
                vararg areas: String,
            ) {
                val continent =
                    when (region) {
                        "东亚", "东南亚", "南亚", "中亚", "西亚" -> "亚洲菜系"
                        "北欧", "西欧", "南欧", "东欧", "中欧", "巴尔干半岛", "波罗的海地区" -> "欧洲菜系"
                        "北非", "西非", "中非", "东非", "南部非洲", "印度洋岛屿" -> "非洲菜系"
                        "北美", "中美洲", "加勒比", "南美洲" -> "美洲菜系"
                        "澳大利亚与新西兰", "美拉尼西亚", "密克罗尼西亚", "波利尼西亚" -> "大洋洲菜系"
                        else -> error("Unknown recipe geography region: $region")
                    }
                areas.forEach { area ->
                    val segments = area.split("/")
                    segments.forEachIndexed { index, _ ->
                        recipePath(
                            "世界菜谱",
                            "传统菜系",
                            continent,
                            region,
                            countryName,
                            nationalCuisine,
                            *segments.take(index + 1).toTypedArray(),
                        )
                    }
                }
            }

            // 中国：八大菜系之下补充代表性地域流派；另保留有独立传统的区域菜系。
            regionalAreas(
                "东亚",
                "中国",
                "中国菜系",
                "鲁菜/胶东菜",
                "鲁菜/济南菜",
                "鲁菜/孔府菜",
                "川菜/上河帮",
                "川菜/小河帮",
                "川菜/下河帮",
                "粤菜/广府菜",
                "粤菜/潮汕菜",
                "粤菜/客家菜",
                "苏菜/淮扬菜",
                "苏菜/金陵菜",
                "苏菜/苏锡菜",
                "苏菜/徐海菜",
                "浙菜/杭帮菜",
                "浙菜/宁波菜",
                "浙菜/绍兴菜",
                "浙菜/温州菜",
                "闽菜/闽南菜",
                "闽菜/闽东菜",
                "闽菜/闽西菜",
                "闽菜/闽北菜",
                "闽菜/莆仙菜",
                "湘菜/湘江流域",
                "湘菜/洞庭湖区",
                "湘菜/湘西山区",
                "徽菜/徽州菜",
                "徽菜/沿江菜",
                "徽菜/皖北菜",
                "京菜/北京",
                "东北菜/辽菜",
                "东北菜/吉菜",
                "东北菜/黑龙江菜",
                "西北菜/陕菜",
                "西北菜/甘肃菜",
                "西北菜/新疆菜",
                "云贵菜/滇菜",
                "云贵菜/黔菜",
                "赣菜/江西地方菜",
            )
            // 韩国：国家旅游局“地方特色美食33选”支持按城市与道地饮食继续归类。
            regionalAreas(
                "东亚",
                "韩国",
                "韩国料理",
                "首尔与京畿道",
                "江原道",
                "忠清道",
                "全罗道",
                "庆尚道",
                "济州岛",
                "釜山料理",
                "全州饮食",
                "安东饮食",
                "济州地方料理",
            )
            // 越南、泰国、印度尼西亚：以具有鲜明食材/烹饪传统的主要饮食区域为单位。
            regionalAreas("东南亚", "越南", "越南料理", "北部饮食", "中部饮食", "南部饮食")
            regionalAreas("东南亚", "泰国", "泰国料理", "北部兰纳料理", "东北部伊善料理", "中部泰式料理", "南部泰式料理")
            regionalAreas(
                "东南亚",
                "印度尼西亚",
                "印度尼西亚料理",
                "苏门答腊/亚齐料理",
                "苏门答腊/巴东米南料理",
                "爪哇料理",
                "巽他料理",
                "巴厘岛料理",
                "苏拉威西料理",
                "马鲁古群岛料理",
                "巴布亚地方料理",
            )
            regionalAreas(
                "东南亚",
                "马来西亚",
                "马来西亚料理",
                "马来半岛北部",
                "马来半岛南部",
                "东海岸料理",
                "沙巴料理",
                "砂拉越料理",
                "娘惹料理",
            )
            // 南亚：按官方旅游资料中的北、东、西、南、东北五大饮食区域。
            regionalAreas(
                "南亚",
                "印度",
                "印度料理",
                "北印度料理",
                "东印度料理",
                "西印度料理",
                "南印度料理",
                "东北印度料理",
                "旁遮普料理",
                "克什米尔料理",
                "拉贾斯坦料理",
                "古吉拉特料理",
                "孟加拉料理",
                "奥迪沙料理",
                "海得拉巴德干料理",
                "喀拉拉料理",
                "泰米尔纳德料理",
                "果阿料理",
            )
            regionalAreas("南亚", "斯里兰卡", "斯里兰卡料理", "西南沿海料理", "北部泰米尔饮食", "中部高地饮食")
            // 欧洲：以官方国家旅游机构所列的地方饮食传统为主要依据。
            regionalAreas(
                "西欧",
                "法国",
                "法国料理",
                "布列塔尼",
                "诺曼底",
                "上法兰西",
                "大东部/阿尔萨斯",
                "勃艮第-弗朗什-孔泰",
                "奥弗涅-罗讷-阿尔卑斯",
                "普罗旺斯-阿尔卑斯-蓝色海岸",
                "奥克西塔尼",
                "新阿基坦",
                "卢瓦尔河地区",
                "中央-卢瓦尔河谷",
                "法兰西岛",
                "科西嘉",
            )
            regionalAreas(
                "西欧",
                "德国",
                "德国料理",
                "巴伐利亚",
                "施瓦本",
                "巴登",
                "法兰克尼亚",
                "萨克森",
                "图林根",
                "柏林-勃兰登堡",
                "汉堡与北德",
                "莱茵兰",
                "萨尔兰",
            )
            regionalAreas(
                "南欧",
                "意大利",
                "意大利料理",
                "瓦莱达奥斯塔",
                "皮埃蒙特",
                "利古里亚",
                "伦巴第",
                "特伦蒂诺-上阿迪杰",
                "威尼托",
                "弗留利-威尼斯朱利亚",
                "艾米利亚-罗马涅",
                "托斯卡纳",
                "翁布里亚",
                "马尔凯",
                "拉齐奥",
                "阿布鲁佐",
                "莫利塞",
                "坎帕尼亚",
                "普利亚",
                "巴西利卡塔",
                "卡拉布里亚",
                "西西里",
                "撒丁岛",
            )
            regionalAreas(
                "南欧",
                "西班牙",
                "西班牙料理",
                "安达卢西亚",
                "阿拉贡",
                "阿斯图里亚斯",
                "巴利阿里群岛",
                "巴斯克地区",
                "加那利群岛",
                "坎塔布里亚",
                "卡斯蒂利亚-莱昂",
                "卡斯蒂利亚-拉曼恰",
                "加泰罗尼亚",
                "埃斯特雷马杜拉",
                "加利西亚",
                "拉里奥哈",
                "马德里",
                "穆尔西亚",
                "纳瓦拉",
                "瓦伦西亚",
                "休达",
                "梅利利亚",
            )
            regionalAreas(
                "西欧",
                "英国",
                "英国料理",
                "英格兰/西南部",
                "英格兰/北部",
                "英格兰/东部",
                "英格兰/中部",
                "苏格兰",
                "威尔士",
                "北爱尔兰",
            )
            regionalAreas("西欧", "爱尔兰", "爱尔兰料理", "伦斯特", "芒斯特", "康诺特", "阿尔斯特")
            // 美洲：仅对有明显区域菜系、且能找到成体系资料的国家细分。
            regionalAreas(
                "北美",
                "墨西哥",
                "墨西哥料理",
                "北部边境料理",
                "下加利福尼亚料理",
                "哈利斯科料理",
                "韦拉克鲁斯料理",
                "普埃布拉料理",
                "瓦哈卡料理",
                "尤卡坦半岛料理",
                "墨西哥中部料理",
            )
            regionalAreas(
                "北美",
                "美国",
                "美国料理",
                "新英格兰料理",
                "中大西洋料理",
                "南部料理",
                "阿巴拉契亚料理",
                "中西部料理",
                "西南部料理",
                "加利福尼亚料理",
                "太平洋西北料理",
                "夏威夷地方料理",
            )
            regionalAreas(
                "南美洲",
                "秘鲁",
                "秘鲁料理",
                "利马料理",
                "北部海岸料理",
                "南部海岸料理",
                "安第斯高地料理",
                "阿雷基帕料理",
                "亚马逊料理",
                "新安第斯料理",
            )
            regionalAreas(
                "南美洲",
                "巴西",
                "巴西料理",
                "米纳斯吉拉斯料理",
                "巴伊亚料理",
                "东北部料理",
                "南部高乔料理",
                "亚马逊料理",
                "圣保罗料理",
                "里约热内卢料理",
            )
            // 非洲与西亚只在存在清晰、可辨识饮食传统的国家/地区细分。
            regionalAreas("北非", "摩洛哥", "摩洛哥料理", "马拉喀什料理", "菲斯料理", "塔吉料理传统", "大西洋沿岸料理")
            regionalAreas("北非", "埃及", "埃及料理", "开罗与尼罗河三角洲", "亚历山大沿海料理", "上埃及料理")
            regionalAreas("东非", "埃塞俄比亚", "埃塞俄比亚料理", "阿姆哈拉高地饮食", "提格雷饮食", "奥罗莫地方饮食")
            regionalAreas(
                "西亚",
                "土耳其",
                "土耳其料理",
                "马尔马拉与色雷斯",
                "爱琴海沿岸",
                "地中海沿岸",
                "黑海沿岸",
                "中安纳托利亚",
                "东安纳托利亚",
                "东南安纳托利亚",
            )
            regionalAreas(
                "西亚",
                "伊朗",
                "伊朗料理",
                "波斯湾沿岸",
                "吉兰与马赞德兰",
                "阿塞拜疆地区",
                "库尔德斯坦地区",
                "呼罗珊地区",
                "设拉子与法尔斯",
            )
            regionalAreas("西亚", "黎巴嫩", "黎巴嫩料理", "贝鲁特料理", "黎巴嫩山地饮食", "南部地方饮食")
            // 大洋洲：澳大利亚与新西兰具有可验证的州/岛屿饮食差异。
            regionalAreas(
                "澳大利亚与新西兰",
                "澳大利亚",
                "澳大利亚料理",
                "新南威尔士",
                "维多利亚",
                "昆士兰",
                "南澳大利亚",
                "西澳大利亚",
                "塔斯马尼亚",
                "北领地",
                "澳大利亚首都领地",
            )
            regionalAreas(
                "澳大利亚与新西兰",
                "新西兰",
                "新西兰料理",
                "北岛料理",
                "南岛料理",
                "毛利传统饮食",
            )

            // 迁移旧版错误层级：旧版把“东亚/北欧”等区域直接建在“传统菜系”下。
            // 将旧分支整体并入洲别下的规范区域，递归合并同名节点并保留档案归属。
            val traditionalRootId = findCategoryId("RECIPE", findCategoryId("RECIPE", null, "世界菜谱"), "传统菜系")
            val continentRegions =
                mapOf(
                    "亚洲菜系" to listOf("东亚", "东南亚", "南亚", "中亚", "西亚"),
                    "欧洲菜系" to listOf("北欧", "西欧", "南欧", "东欧", "中欧", "巴尔干半岛", "波罗的海地区"),
                    "非洲菜系" to listOf("北非", "西非", "中非", "东非", "南部非洲", "印度洋岛屿"),
                    "美洲菜系" to listOf("北美", "中美洲", "加勒比", "南美洲"),
                    "大洋洲菜系" to listOf("澳大利亚与新西兰", "美拉尼西亚", "密克罗尼西亚", "波利尼西亚"),
                )
            if (traditionalRootId != null) {
                continentRegions.forEach { (continentName, regions) ->
                    val continentId = findCategoryId("RECIPE", traditionalRootId, continentName) ?: return@forEach
                    regions.forEach { regionName ->
                        val canonicalRegionId = findCategoryId("RECIPE", continentId, regionName) ?: return@forEach
                        val misplacedRegionId = findCategoryId("RECIPE", traditionalRootId, regionName)
                        if (misplacedRegionId != null && misplacedRegionId != canonicalRegionId) {
                            mergeCategoryTree(misplacedRegionId, canonicalRegionId)
                            db.execSQL(
                                "UPDATE archive_category SET status = 'ARCHIVED', updated_at = ?, " +
                                    "revision = revision + 1 WHERE id = ?",
                                arrayOf(now, misplacedRegionId),
                            )
                        }
                    }
                }
            }

            // 跨地域传统饮食文化、现代原创料理及历史特殊饮食。
            recipePath("世界菜谱", "传统饮食文化")
            listOf(
                "地中海饮食",
                "黎凡特饮食",
                "波斯饮食传统",
                "犹太饮食",
                "清真饮食传统",
                "印度素食传统",
                "佛教素食传统",
                "奥斯曼饮食传统",
                "高加索饮食",
                "丝绸之路饮食",
                "游牧民族饮食",
                "原住民传统饮食",
                "其他跨地域饮食文化",
            ).forEach { recipePath("世界菜谱", "传统饮食文化", it) }
            recipePath("世界菜谱", "现代原创料理")
            listOf("现代欧洲料理", "现代亚洲料理", "现代美式料理", "融合料理", "当代创意料理", "分子料理", "主厨原创料理", "待归类料理")
                .forEach { recipePath("世界菜谱", "现代原创料理", it) }
            recipePath("世界菜谱", "历史与特殊饮食")
            listOf("宫廷料理", "古代历史料理", "节庆料理", "家庭传统料理", "街头饮食", "乡村料理", "军事与航海饮食", "失传与复原料理")
                .forEach { recipePath("世界菜谱", "历史与特殊饮食", it) }

            // 将旧一级分类原位更名，保留其子分类及档案关系；若新旧根并存则合并。
            listOf("完整菜品" to "完整菜单", "其他菜谱" to "世界菜谱").forEach { (oldName, newName) ->
                val oldId = findCategoryId("RECIPE", null, oldName)
                if (oldId != null) {
                    val newId = findCategoryId("RECIPE", null, newName)
                    if (newId == null) {
                        db.execSQL(
                            "UPDATE archive_category SET name = ?, normalized_name = ?, updated_at = ?, revision = revision + 1 WHERE id = ?",
                            arrayOf(newName, normalize(newName), now, oldId),
                        )
                    } else if (newId != oldId) {
                        archiveMergedCategory(oldId, newId)
                    }
                }
            }

            seedRecipeTree(recipeTree)

            // 迁移旧版集中式“欧洲地方菜系”目录，保留其下已有地方分类与菜谱归属。
            val europeId = findCategoryId("RECIPE", traditionalRootId, "欧洲菜系")
            val legacyEuropeLocalId = europeId?.let { findCategoryId("RECIPE", it, "地方菜系") }
            if (europeId != null && legacyEuropeLocalId != null) {
                listOf(
                    Triple("法国", "西欧", "法国料理"),
                    Triple("德国", "西欧", "德国料理"),
                    Triple("意大利", "南欧", "意大利料理"),
                    Triple("西班牙", "南欧", "西班牙料理"),
                ).forEach { (countryName, regionName, cuisineName) ->
                    val regionId = findCategoryId("RECIPE", europeId, regionName) ?: return@forEach
                    val countryId = findCategoryId("RECIPE", regionId, countryName) ?: return@forEach
                    val cuisineId = findCategoryId("RECIPE", countryId, cuisineName) ?: return@forEach
                    val legacyId = findCategoryId("RECIPE", legacyEuropeLocalId, "${countryName}地方菜系")
                    if (legacyId != null && legacyId != cuisineId) {
                        mergeCategoryTree(legacyId, cuisineId)
                        db.execSQL(
                            "UPDATE archive_category SET status = 'ARCHIVED', updated_at = ?, " +
                                "revision = revision + 1 WHERE id = ?",
                            arrayOf(now, legacyId),
                        )
                    }
                }
                val remaining =
                    db
                        .query(
                            "SELECT 1 FROM archive_category WHERE parent_id = ? AND status = 'ACTIVE' LIMIT 1",
                            arrayOf(legacyEuropeLocalId),
                        ).useRows { it.moveToFirst() }
                if (!remaining) {
                    db.execSQL(
                        "UPDATE archive_category SET status = 'ARCHIVED', updated_at = ?, " +
                            "revision = revision + 1 WHERE id = ?",
                        arrayOf(now, legacyEuropeLocalId),
                    )
                }
            }

            val libraries = listOf("SAUCE", "INGREDIENT", "RECIPE", "COCKTAIL", "SEASONAL_MENU", "HISTORICAL_MENU")
            val existing =
                db
                    .query(
                        "SELECT id, library, name FROM archive_category WHERE status = 'ACTIVE' AND parent_id IS NULL",
                    ).useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                            }
                        }
                    }
            libraries.forEach { library ->
                val paths =
                    when (library) {
                        "SAUCE" ->
                            listOf(
                                Path("基础酱汁", "基础母酱", "乳化酱汁"),
                                Path("基础酱汁", "基础母酱", "蛋黄乳化酱"),
                                Path("冷制与调味酱汁", "冷制酱汁", "冷制调味汁"),
                                Path("复合酱汁", "复合热酱汁", "复合热酱汁档案"),
                            )
                        "INGREDIENT" ->
                            listOf(
                                Path("植物性食材", "蔬果与香草", "蔬菜"),
                                Path("动物性食材", "肉类与水产", "肉类"),
                                Path("动物性食材", "乳制品与蛋类", "乳制品"),
                                Path("基础干货与调味", "粮食、干货与调味", "干货与调味"),
                                Path("饮品原料", "酒水与调饮原料", "调酒基底与辅料"),
                            )
                        "RECIPE" -> emptyList()
                        "COCKTAIL" ->
                            listOf(
                                Path("含酒精饮品", "经典与原创", "经典搅拌酒"),
                                Path("含酒精饮品", "经典与原创", "酸味鸡尾酒"),
                                Path("含酒精饮品", "经典与原创", "气泡长饮"),
                                Path("含酒精饮品", "经典与原创", "咖啡鸡尾酒"),
                                Path("无酒精饮品", "无酒精特调", "气泡与果饮"),
                            )
                        "SEASONAL_MENU" ->
                            listOf(
                                Path("年度菜单", "2026", "冬季"),
                                Path("年度菜单", "2027", "春季"),
                                Path("年度菜单", "2027", "夏季"),
                                Path("年度菜单", "2027", "秋季"),
                            )
                        else ->
                            listOf(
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

        private fun categoryPathId(
            library: String,
            path: String,
        ): String =
            UUID.nameUUIDFromBytes("MISEBASE-CATEGORY-PATH:$library:${normalize(path)}".toByteArray()).toString()

        /**
         * 库存预设目录只执行一次。稳定 ID + 元数据标记保证重复启动不覆盖用户后续新增/调整的分类。
         * 只迁移能够明确识别的旧分类；未知自建分类与未分类档案均原样保留。
         */
        private fun seedInventoryPresetCategories(db: SupportSQLiteDatabase) {
            val seeded =
                db
                    .query(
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
                val rootId =
                    insertInventoryPresetNode(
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
            val existing =
                db
                    .query(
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
                    val legacyChildren =
                        db
                            .query(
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
                        val nameAlreadyUsed =
                            db
                                .query(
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
                    val hasRemainingChildren =
                        db
                            .query(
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

        private fun node(
            name: String,
            vararg children: InventoryPresetNode,
        ) = InventoryPresetNode(name, children.toList())

        private fun inventoryPreset(): List<InventoryPresetNode> =
            listOf(
                node(
                    "蔬菜与菌菇",
                    node("叶菜类", node("生食叶菜"), node("烹饪叶菜")),
                    node("根茎类", node("块根类"), node("鳞茎类")),
                    node("瓜果类", node("茄果类"), node("瓜类")),
                    node("豆荚与芽苗", node("鲜豆类"), node("芽苗类")),
                    node("菌菇类", node("鲜菌菇"), node("干菌菇")),
                    node("香草与鲜香料", node("鲜香草"), node("可食花卉")),
                ),
                node(
                    "水果",
                    node("仁果与核果", node("仁果类"), node("核果类")),
                    node("柑橘类", node("柑橘鲜果"), node("柑橘果皮")),
                    node("浆果与小型水果", node("浆果类"), node("藤本小果")),
                    node("热带与亚热带水果", node("热带水果"), node("瓜类水果")),
                    node("干制水果", node("果干"), node("蜜饯水果")),
                ),
                node(
                    "肉类与禽类",
                    node("牛肉", node("牛肉整切"), node("牛肉分割与加工")),
                    node("猪肉", node("猪肉整切"), node("猪肉分割与加工")),
                    node("羊肉", node("羊肉整切"), node("羊肉分割与加工")),
                    node("禽肉", node("鸡肉"), node("鸭肉与其他禽肉")),
                    node("其他肉类", node("内脏与副产品"), node("其他畜肉")),
                    node("肉类加工品", node("腌制肉品"), node("熟制肉品")),
                ),
                node(
                    "水产与贝类",
                    node("鱼类", node("海水鱼"), node("淡水鱼")),
                    node("甲壳类", node("虾类"), node("蟹类")),
                    node("贝类", node("双壳贝类"), node("单壳贝类")),
                    node("头足类", node("鱿鱼"), node("章鱼与墨鱼")),
                    node("其他水产", node("海藻与海菜"), node("其他水产食材")),
                    node("水产加工品", node("冷冻水产"), node("干制水产")),
                ),
                node(
                    "乳制品与蛋类",
                    node("牛奶与液态乳", node("鲜奶"), node("发酵乳")),
                    node("奶油与乳脂", node("稀奶油"), node("酸奶油与其他乳脂")),
                    node("黄油与乳酪", node("黄油"), node("软质与硬质奶酪")),
                    node("蛋类", node("鸡蛋"), node("其他禽蛋")),
                    node("其他乳制品", node("乳粉"), node("炼乳与乳制甜品")),
                ),
                node(
                    "粮食与淀粉",
                    node("谷物", node("大米"), node("小麦与其他谷物")),
                    node("面粉与粉类", node("小麦粉"), node("其他谷物粉")),
                    node("面食与面制品", node("鲜面"), node("干面与面皮")),
                    node("淀粉与增稠粉", node("淀粉"), node("凝胶与增稠材料")),
                    node("豆类与豆制品", node("干豆"), node("豆腐与豆制品")),
                    node("薯类与其他主食", node("薯类"), node("其他主食原料")),
                ),
                node(
                    "调味品与干货",
                    node("盐与糖", node("食盐"), node("糖与甜味剂")),
                    node("香辛料", node("单一香辛料"), node("复合香辛料")),
                    node("酱料与调味汁", node("发酵酱料"), node("复合调味汁")),
                    node("醋与烹饪酒", node("食醋"), node("料酒与烹饪酒")),
                    node("油脂与食用油", node("植物油"), node("动物油脂")),
                    node("干货与汤料", node("干制蔬菜菌菇"), node("高汤与汤料干货")),
                ),
                node(
                    "预包装与加工食品",
                    node("罐头与瓶装食品", node("蔬果罐头"), node("肉类与水产罐头")),
                    node("冷冻加工食品", node("冷冻半成品"), node("冷冻即食食品")),
                    node("熟食与即食食品", node("熟制食品"), node("即食食品")),
                    node("烘焙与糕点", node("面包糕点"), node("预拌粉与烘焙辅料")),
                    node("零食与其他加工食品", node("咸味零食"), node("甜味零食")),
                ),
                node(
                    "饮品与甜品原料",
                    node("咖啡与可可", node("咖啡豆与咖啡粉"), node("可可与巧克力")),
                    node("茶与植物饮品原料", node("茶叶"), node("花草与植物饮品")),
                    node("糖浆与甜味基底", node("风味糖浆"), node("果糖与甜味基底")),
                    node("果泥与饮品基底", node("果泥与果汁浓缩物"), node("饮品复配基底")),
                    node("甜品专用原料", node("烘焙甜品原料"), node("冰品与冷甜品原料")),
                ),
                node(
                    "酒水",
                    node("啤酒与发酵酒", node("啤酒"), node("苹果酒与其他发酵酒")),
                    node("葡萄酒", node("红葡萄酒"), node("白葡萄酒与桃红")),
                    node("烈酒与蒸馏酒", node("威士忌与白兰地"), node("伏特加朗姆金酒等")),
                    node("利口酒与开胃酒", node("利口酒"), node("开胃酒与苦味酒")),
                    node("无酒精饮品", node("无酒精啤酒与葡萄酒"), node("其他无酒精替代饮品")),
                    node("瓶装与即饮饮料", node("软饮料"), node("瓶装水与即饮茶咖啡")),
                ),
                node(
                    "非食品耗材",
                    node("食品接触耗材", node("保鲜膜与铝箔"), node("食品袋与包装材料")),
                    node("一次性用品", node("餐具与杯具"), node("纸品与清洁湿巾")),
                    node("清洁与洗涤用品", node("厨房清洁剂"), node("洗涤与消毒用品")),
                    node("厨房操作耗材", node("手套与防护用品"), node("标签与打印耗材")),
                    node("垃圾处理用品", node("垃圾袋"), node("分类与回收耗材")),
                ),
                node(
                    "生活与杂项",
                    node(
                        "家居与生活用品",
                        node("家居用品", node("收纳用品"), node("家居日用")),
                        node("清洁与洗护", node("家居清洁"), node("衣物洗护")),
                        node("生活纸品", node("纸巾"), node("卫生纸品")),
                    ),
                    node(
                        "个人用品",
                        node("个人护理", node("口腔护理"), node("身体与头发护理")),
                        node("个人日用品", node("随身用品"), node("其他个人用品")),
                    ),
                    node(
                        "工具与配件",
                        node("厨房工具", node("手动工具"), node("小型器具配件")),
                        node("设备配件", node("电器配件"), node("维修与安装配件")),
                    ),
                    node(
                        "健康与医疗用品",
                        node("药品", node("处方药"), node("非处方药"), node("外用药"), node("中成药及其他")),
                        node("医疗耗材", node("敷料与消毒用品"), node("测量与护理耗材")),
                        node("急救用品", node("急救包与基础用品"), node("应急防护用品")),
                    ),
                    node(
                        "杂项与其他",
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
            val existing =
                db
                    .query(
                        "SELECT id, status FROM archive_category " +
                            "WHERE library = ? AND parent_id IS ? AND normalized_name = ? LIMIT 1",
                        arrayOf("INVENTORY", parentId, normalizedName),
                    ).useRows { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null
                    }

            // 用户已归档的同名节点视为主动删除，不擅自恢复，也不在其下生成孤立子节点。
            if (existing?.second == "ARCHIVED") return null
            val id =
                existing?.first ?: if (parentId == null) {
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
                val inserted =
                    db
                        .query(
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

            fun add(
                path: String,
                vararg names: String,
            ) {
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
                val leaves =
                    db
                        .query(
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
                val preserved =
                    db
                        .query(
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
            val testParents =
                db
                    .query(
                        "SELECT id, library, parent_id FROM archive_category WHERE name LIKE '测试%'",
                    ).useRows { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                            }
                        }
                    }
            testParents.forEach { (testParentId, library, targetParentId) ->
                val children =
                    db
                        .query(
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
                    val collision =
                        db
                            .query(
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
                val deleted =
                    db
                        .query(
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
            const val RECIPE_TREE_VERSION_KEY = "recipe_category_tree_version"
            const val RECIPE_TREE_VERSION = "2"
            const val INVENTORY_PRESET_KEY = "inventory_category_preset_version"
            const val INVENTORY_PRESET_VERSION = "1"
            const val TEST_BATCH = "UI-CATEGORY-TEST-V1"
            const val TEST_STATE_KEY = "archive_category_test_state"
            const val TEST_STATE_DISABLED = "disabled"
        }
    }
