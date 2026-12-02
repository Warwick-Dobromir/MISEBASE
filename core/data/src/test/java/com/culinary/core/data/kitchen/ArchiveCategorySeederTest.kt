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
        Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            CulinaryDatabase::class.java,
        )
            .allowMainThreadQueries()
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

    private fun insertLegacyRoot(id: String, name: String) {
        insertCategory(id, null, name)
    }

    private fun insertLegacyChild(id: String, parentId: String, name: String) {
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
        database.openHelper.writableDatabase.query(
            "SELECT parent_id FROM archive_category WHERE id = ?",
            arrayOf(id),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun activePresetRootCount(): Int =
        database.openHelper.writableDatabase.query(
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
