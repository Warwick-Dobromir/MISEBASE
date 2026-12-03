package com.culinary.core.data.kitchen

import androidx.room.Room
import com.culinary.core.common.Clock
import com.culinary.core.common.Outcome
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.CulinaryDatabaseCallback
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import javax.inject.Provider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveCategorySeederTest {
    private val database =
        Room
            .inMemoryDatabaseBuilder(
                RuntimeEnvironment.getApplication(),
                CulinaryDatabase::class.java,
            ).allowMainThreadQueries()
            .addCallback(CulinaryDatabaseCallback())
            .build()
    private val clock = Clock { Instant.ofEpochMilli(NOW) }
    private val seeder = ArchiveCategorySeeder(Provider { database }, clock)

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `legacy roots with same named children do not violate sibling unique index`() =
        runBlocking {
            insertCategory("preset-vegetable-root", null, "蔬菜与菌菇")
            insertCategory(
                id = "preset-archived-leaf",
                parentId = "preset-vegetable-root",
                name = "叶菜类",
                status = "ARCHIVED",
            )
            insertLegacyRoot("legacy-vegetable", "蔬菜")
            insertLegacyRoot("legacy-mushroom", "菌菇")
            insertLegacyChild("legacy-vegetable-leaf", "legacy-vegetable", "叶菜类")
            insertLegacyChild("legacy-mushroom-leaf", "legacy-mushroom", "叶菜类")

            val result = seeder.ensureSeeded()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            assertThat(parentOf("legacy-vegetable-leaf")).isEqualTo("legacy-vegetable")
            assertThat(parentOf("legacy-mushroom-leaf")).isEqualTo("legacy-mushroom")
            assertThat(activePresetRootCount()).isEqualTo(12)
            assertThat(seeder.ensureSeeded()).isInstanceOf(Outcome.Success::class.java)
            assertThat(activePresetRootCount()).isEqualTo(12)
        }

    @Test
    fun `duplicate library entry nodes are removed and legacy branches are merged`() =
        runBlocking {
            // 规范树中预先存在一条同名后代链，归档旧节点时不能把它重新挂成冲突兄弟。
            insertLibraryCategory("preset-sauce-root", "SAUCE", null, "基础酱汁")
            insertLibraryCategory("preset-sauce-middle", "SAUCE", "preset-sauce-root", "基础母酱")
            insertLibraryCategory("preset-sauce-leaf", "SAUCE", "preset-sauce-middle", "乳化酱汁")
            insertLibraryCategory("preset-sauce-nested-leaf", "SAUCE", "preset-sauce-leaf", "乳化酱汁")
            insertLibraryCategory("legacy-sauce-root", "SAUCE", null, "酱汁")
            insertLibraryCategory("legacy-sauce-base", "SAUCE", "legacy-sauce-root", "基础母酱")
            insertLibraryCategory("legacy-sauce-leaf", "SAUCE", "legacy-sauce-base", "乳化酱汁")
            // 旧根下的子分类与新分类树的根同名：提升时必须合并，不能制造同级重名。
            insertLibraryCategory("legacy-sauce-duplicate-root", "SAUCE", "legacy-sauce-root", "基础酱汁")
            insertLibraryCategory("legacy-sauce-duplicate-leaf", "SAUCE", "legacy-sauce-duplicate-root", "特殊母酱")
            database.openHelper.writableDatabase.execSQL(
                "INSERT INTO archive_category_assignment " +
                    "(id, record_kind, record_id, category_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf("legacy-sauce-assignment", "SAUCE", "legacy-sauce-record", "legacy-sauce-leaf", NOW, NOW),
            )

            insertLibraryCategory("legacy-cocktail-root", "COCKTAIL", null, "调酒")
            insertLibraryCategory("legacy-cocktail-alcoholic", "COCKTAIL", "legacy-cocktail-root", "含酒精饮品")

            insertLibraryCategory("legacy-ingredient-root", "INGREDIENT", null, "食材")
            insertLibraryCategory("legacy-ingredient-group", "INGREDIENT", "legacy-ingredient-root", "蔬果与香草")
            insertLibraryCategory("legacy-ingredient-leaf", "INGREDIENT", "legacy-ingredient-group", "蔬菜")
            insertLibraryCategory("custom-ingredient-root", "INGREDIENT", null, "地方特色食材")

            insertLibraryCategory("legacy-recipe-root", "RECIPE", null, "菜谱")
            insertLibraryCategory("legacy-recipe-group", "RECIPE", "legacy-recipe-root", "基础制备")

            insertLibraryCategory("legacy-seasonal-root", "SEASONAL_MENU", null, "当季菜单")
            insertLibraryCategory("legacy-seasonal-year", "SEASONAL_MENU", "legacy-seasonal-root", "2026")
            insertLibraryCategory("legacy-seasonal-season", "SEASONAL_MENU", "legacy-seasonal-year", "冬季")

            insertLibraryCategory("legacy-history-root", "HISTORICAL_MENU", null, "历史菜单")
            insertLibraryCategory("legacy-history-year", "HISTORICAL_MENU", "legacy-history-root", "2026")
            insertLibraryCategory("legacy-history-season", "HISTORICAL_MENU", "legacy-history-year", "冬季")

            val result = seeder.ensureSeeded()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            assertThat(categoryStatus("SAUCE", "酱汁")).isEqualTo("ARCHIVED")
            val sauceRoot = categoryId("SAUCE", null, "基础酱汁")
            val sauceMiddle = categoryId("SAUCE", sauceRoot, "基础母酱")
            assertThat(sauceRoot).isNotNull()
            assertThat(sauceMiddle).isNotNull()
            val sauceLeaf = categoryId("SAUCE", sauceMiddle, "乳化酱汁")
            assertThat(parentOf(sauceLeaf!!)).isEqualTo(sauceMiddle)
            assertThat(parentOf("legacy-sauce-leaf")).isEqualTo("preset-sauce-nested-leaf")
            assertThat(categoryId("SAUCE", sauceRoot, "特殊母酱")).isNotNull()
            assertThat(parentOf("legacy-sauce-duplicate-root")).isEqualTo(sauceRoot)
            assertThat(categoryStatus("SAUCE", "基础酱汁")).isEqualTo("ACTIVE")
            val migratedAssignment =
                database.openHelper.writableDatabase
                    .query(
                        "SELECT category_id FROM archive_category_assignment WHERE record_id = ?",
                        arrayOf("legacy-sauce-record"),
                    ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            assertThat(migratedAssignment).isEqualTo(sauceLeaf)

            assertThat(categoryStatus("COCKTAIL", "调酒")).isEqualTo("ARCHIVED")
            assertThat(categoryId("COCKTAIL", null, "含酒精饮品")).isNotNull()

            assertThat(categoryStatus("INGREDIENT", "食材")).isEqualTo("ARCHIVED")
            val ingredientRoot = categoryId("INGREDIENT", null, "植物性食材")
            assertThat(categoryId("INGREDIENT", ingredientRoot, "蔬果与香草")).isNotNull()
            assertThat(categoryStatus("INGREDIENT", "地方特色食材")).isEqualTo("ACTIVE")

            assertThat(categoryStatus("RECIPE", "菜谱")).isEqualTo("ARCHIVED")
            assertThat(categoryId("RECIPE", null, "基础制备")).isNotNull()

            val seasonalRoot = categoryId("SEASONAL_MENU", null, "年度菜单")
            val seasonalYear = categoryId("SEASONAL_MENU", seasonalRoot, "2026")
            assertThat(seasonalRoot).isNotNull()
            assertThat(seasonalYear).isNotNull()
            assertThat(categoryId("SEASONAL_MENU", seasonalYear, "冬季")).isNotNull()

            assertThat(categoryStatus("HISTORICAL_MENU", "历史菜单")).isEqualTo("ARCHIVED")
            val historyRoot = categoryId("HISTORICAL_MENU", null, "历史归档")
            val historyYear = categoryId("HISTORICAL_MENU", historyRoot, "2026")
            assertThat(categoryId("HISTORICAL_MENU", historyYear, "冬季")).isNotNull()

            // 重复启动必须保持规范根节点 ACTIVE，不能把它们误当成旧根分类归档。
            assertThat(seeder.ensureSeeded()).isInstanceOf(Outcome.Success::class.java)
            listOf(
                "SAUCE" to "基础酱汁",
                "SAUCE" to "冷制与调味酱汁",
                "SAUCE" to "复合酱汁",
                "INGREDIENT" to "植物性食材",
                "INGREDIENT" to "动物性食材",
                "INGREDIENT" to "饮品原料",
                "INGREDIENT" to "基础干货与调味",
                "RECIPE" to "基础制备",
                "RECIPE" to "菜品组成",
                "RECIPE" to "完整菜单",
                "RECIPE" to "世界菜谱",
                "COCKTAIL" to "含酒精饮品",
                "COCKTAIL" to "无酒精饮品",
                "SEASONAL_MENU" to "年度菜单",
                "HISTORICAL_MENU" to "历史归档",
            ).forEach { (library, root) ->
                assertThat(categoryStatus(library, root)).isEqualTo("ACTIVE")
            }
        }

    @Test
    fun `seasonal migration matches persisted NFKC normalized names before moving legacy nodes`() =
        runBlocking {
            insertLibraryCategory("legacy-seasonal-root", "SEASONAL_MENU", null, "当季菜单")
            database.openHelper.writableDatabase.execSQL(
                "INSERT INTO archive_category " +
                    "(id, library, parent_id, name, normalized_name, english_name, sort_order, status, " +
                    "test_batch, created_at, updated_at, revision) " +
                    "VALUES (?, 'SEASONAL_MENU', ?, ?, ?, NULL, 0, 'ACTIVE', NULL, ?, ?, 1)",
                arrayOf("legacy-seasonal-year", "legacy-seasonal-root", "２０２６", "2026", NOW, NOW),
            )

            val result = seeder.ensureSeeded()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            val canonicalRoot = categoryId("SEASONAL_MENU", null, "年度菜单")
            val canonicalYear = categoryId("SEASONAL_MENU", canonicalRoot, "2026")
            assertThat(canonicalRoot).isNotNull()
            assertThat(canonicalYear).isNotNull()
            assertThat(parentOf("legacy-seasonal-year")).isEqualTo(canonicalYear)
            assertThat(categoryStatus("SEASONAL_MENU", "当季菜单")).isEqualTo("ARCHIVED")
        }

    @Test
    fun `test batch cleanup deletes duplicate sibling names bottom up`() =
        runBlocking {
            insertTestBatchCategory("batch-root-a", null, "临时根甲")
            insertTestBatchCategory("batch-root-b", null, "临时根乙")
            insertTestBatchCategory("batch-leaf-a", "batch-root-a", "重复叶")
            insertTestBatchCategory("batch-leaf-b", "batch-root-b", "重复叶")

            val result = seeder.ensureSeeded()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            listOf("batch-root-a", "batch-root-b", "batch-leaf-a", "batch-leaf-b").forEach { id ->
                assertThat(categoryExists(id)).isFalse()
            }
        }

    @Test
    fun `legacy test cleanup preserves formal child when promotion would collide`() =
        runBlocking {
            insertCategory("preset-vegetable-root", null, "蔬菜与菌菇")
            insertCategory("legacy-test-group", null, "测试分类")
            insertCategory("formal-child-under-test", "legacy-test-group", "蔬菜与菌菇")

            val result = seeder.ensureSeeded()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            assertThat(parentOf("formal-child-under-test")).isEqualTo("legacy-test-group")
            assertThat(parentOf("legacy-test-group")).isNull()
            assertThat(activePresetRootCount()).isEqualTo(12)
        }

    private fun insertTestBatchCategory(
        id: String,
        parentId: String?,
        name: String,
    ) {
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO archive_category " +
                "(id, library, parent_id, name, normalized_name, english_name, sort_order, status, " +
                "test_batch, created_at, updated_at, revision) " +
                "VALUES (?, 'INVENTORY', ?, ?, ?, NULL, 0, 'ACTIVE', 'UI-CATEGORY-TEST-V1', ?, ?, 1)",
            arrayOf(id, parentId, name, name.trim().lowercase(), NOW, NOW),
        )
    }

    private fun categoryExists(id: String): Boolean =
        database.openHelper.writableDatabase
            .query(
                "SELECT 1 FROM archive_category WHERE id = ?",
                arrayOf(id),
            ).use { it.moveToFirst() }

    private fun insertLibraryCategory(
        id: String,
        library: String,
        parentId: String?,
        name: String,
    ) {
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO archive_category " +
                "(id, library, parent_id, name, normalized_name, english_name, sort_order, status, " +
                "test_batch, created_at, updated_at, revision) " +
                "VALUES (?, ?, ?, ?, ?, NULL, 0, 'ACTIVE', NULL, ?, ?, 1)",
            arrayOf(id, library, parentId, name, name.trim().lowercase(), NOW, NOW),
        )
    }

    private fun categoryId(
        library: String,
        parentId: String?,
        name: String,
    ): String? =
        database.openHelper.writableDatabase
            .query(
                "SELECT id FROM archive_category WHERE library = ? AND parent_id IS ? " +
                    "AND normalized_name = ? AND status = 'ACTIVE' LIMIT 1",
                arrayOf(library, parentId, name.trim().lowercase()),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun categoryStatus(
        library: String,
        name: String,
    ): String? =
        database.openHelper.writableDatabase
            .query(
                "SELECT status FROM archive_category WHERE library = ? AND parent_id IS NULL " +
                    "AND normalized_name = ? ORDER BY id LIMIT 1",
                arrayOf(library, name.trim().lowercase()),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun insertLegacyRoot(
        id: String,
        name: String,
    ) {
        insertCategory(id, null, name)
    }

    private fun insertLegacyChild(
        id: String,
        parentId: String,
        name: String,
    ) {
        insertCategory(id, parentId, name)
    }

    private fun insertCategory(
        id: String,
        parentId: String?,
        name: String,
        status: String = "ACTIVE",
    ) {
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO archive_category " +
                "(id, library, parent_id, name, normalized_name, english_name, sort_order, status, " +
                "test_batch, created_at, updated_at, revision) " +
                "VALUES (?, 'INVENTORY', ?, ?, ?, NULL, 0, ?, NULL, ?, ?, 1)",
            arrayOf(id, parentId, name, name.trim().lowercase(), status, NOW, NOW),
        )
    }

    private fun parentOf(id: String): String? =
        database.openHelper.writableDatabase
            .query(
                "SELECT parent_id FROM archive_category WHERE id = ?",
                arrayOf(id),
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

    private fun activePresetRootCount(): Int =
        database.openHelper.writableDatabase
            .query(
                "SELECT COUNT(*) FROM archive_category " +
                    "WHERE library = 'INVENTORY' AND parent_id IS NULL " +
                    "AND status = 'ACTIVE' AND id NOT LIKE 'legacy-%'",
            ).use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }

    private companion object {
        const val NOW = 1_760_000_000_000L
    }
}
