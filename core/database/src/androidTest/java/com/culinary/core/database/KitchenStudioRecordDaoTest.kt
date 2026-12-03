package com.culinary.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.culinary.core.database.entity.KitchenStudioRecordEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KitchenStudioRecordDaoTest {
    private lateinit var database: CulinaryDatabase
    private lateinit var dao: com.culinary.core.database.dao.KitchenStudioRecordDao

    @Before
    fun setUp() {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        database =
            Room
                .inMemoryDatabaseBuilder(context, CulinaryDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = database.kitchenStudioRecordDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun seasonalMenuArchiveCreatesImmutableHistoricalSnapshot() =
        runBlocking {
            val now = System.currentTimeMillis()
            val menu =
                KitchenStudioRecordEntity(
                    id = "seasonal-menu-1",
                    kind = "SEASONAL_MENU",
                    name = "冬季菜单",
                    detailsJson = """{"items":[{"name":"红酒炖牛肉","priceMinor":8800}]}""",
                    effectiveFrom = now,
                    createdAt = now,
                    updatedAt = now,
                )
            val snapshot =
                KitchenStudioRecordEntity(
                    id = "historical-menu-1",
                    kind = "HISTORICAL_MENU",
                    name = menu.name,
                    detailsJson = menu.detailsJson,
                    sourceId = menu.id,
                    snapshotJson = """{"name":"冬季菜单","priceMinor":8800}""",
                    archivedAt = now,
                    createdAt = now,
                    updatedAt = now,
                )
    
            dao.insert(menu)
            dao.archiveMenuAndSnapshot(menu, snapshot)
    
            assertEquals("ARCHIVED", dao.find("SEASONAL_MENU", menu.id)?.status)
            val historical = dao.find("HISTORICAL_MENU", snapshot.id)
            assertNotNull(historical)
            assertEquals(snapshot.snapshotJson, historical?.snapshotJson)
    
            assertEquals(
                0,
                dao.updateMutable(
                    id = snapshot.id,
                    kind = "HISTORICAL_MENU",
                    name = "被篡改的菜单",
                    englishName = null,
                    subtitle = null,
                    description = null,
                    imageUri = null,
                    categoryId = null,
                    detailsJson = "{}",
                    priceMinor = null,
                    sortOrder = 0,
                    sourceId = snapshot.sourceId,
                    effectiveFrom = null,
                    effectiveTo = null,
                    updatedAt = now + 1,
                ),
            )
            assertEquals(0, dao.deleteMutable(snapshot.id))
            assertEquals(snapshot.name, dao.find("HISTORICAL_MENU", snapshot.id)?.name)
        
        }

    @Test
    fun archiveTransactionRejectsDuplicateSnapshot() =
        runBlocking {
            val now = System.currentTimeMillis()
            val menu =
                KitchenStudioRecordEntity(
                    id = "seasonal-menu-2",
                    kind = "SEASONAL_MENU",
                    name = "春季菜单",
                    createdAt = now,
                    updatedAt = now,
                )
            val snapshot =
                KitchenStudioRecordEntity(
                    id = "historical-menu-2",
                    kind = "HISTORICAL_MENU",
                    name = menu.name,
                    sourceId = menu.id,
                    snapshotJson = """{"name":"春季菜单"}""",
                    archivedAt = now,
                    createdAt = now,
                    updatedAt = now,
                )
            dao.insert(menu)
            dao.archiveMenuAndSnapshot(menu, snapshot)
    
            val duplicate = snapshot.copy(id = "historical-menu-duplicate")
            val result = runCatching { dao.archiveMenuAndSnapshot(menu, duplicate) }
    
            assertNull(dao.find("HISTORICAL_MENU", duplicate.id))
            assertEquals(false, result.isSuccess)
        
        }
}
