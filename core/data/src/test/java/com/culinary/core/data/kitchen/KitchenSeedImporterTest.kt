package com.culinary.core.data.kitchen

import androidx.room.Room
import com.culinary.core.common.AppLogger
import com.culinary.core.common.Clock
import com.culinary.core.common.DefaultDispatcherProvider
import com.culinary.core.common.Outcome
import com.culinary.core.common.UuidV4Generator
import com.culinary.core.data.backup.WriteBarrier
import com.culinary.core.data.repository.IngredientRepositoryImpl
import com.culinary.core.data.repository.KitchenReferenceRepositoryImpl
import com.culinary.core.data.repository.RecipeRepositoryImpl
import com.culinary.core.data.repository.SauceRepositoryImpl
import com.culinary.core.data.repository.UnitRepositoryImpl
import com.culinary.core.data.transaction.RoomTransactionRunner
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.CulinaryDatabaseCallback
import com.culinary.core.database.entity.ProductionPlanItemEntity
import com.culinary.core.domain.model.RecipeImage
import com.culinary.core.domain.model.RecipeImageOwner
import com.culinary.core.domain.model.RecipeImageRole
import com.culinary.core.domain.repository.RecipeImageRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KitchenSeedImporterTest {
    private val context = RuntimeEnvironment.getApplication()
    private val database =
        Room
            .inMemoryDatabaseBuilder(context, CulinaryDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(CulinaryDatabaseCallback())
            .build()

    private val clock = Clock { Instant.ofEpochMilli(NOW) }
    private val idGenerator = UuidV4Generator()
    private val transactionRunner = RoomTransactionRunner(database, DefaultDispatcherProvider(), WriteBarrier())
    private val importer =
        KitchenSeedImporter(
            seedReader = KitchenSeedReader { File("src/main/assets/kitchen_seed_v1.json").readText() },
            recipeImageRepository = NoopRecipeImageRepository,
            ingredientRepository =
                IngredientRepositoryImpl(
                    database.ingredientDao(),
                    database.ingredientVersionDao(),
                    clock,
                ),
            sauceRepository =
                SauceRepositoryImpl(
                    database.sauceDao(),
                    database.sauceVersionDao(),
                    database.sauceComponentDao(),
                    database.unitDao(),
                    clock,
                    idGenerator,
                ),
            recipeRepository =
                RecipeRepositoryImpl(
                    database.recipeDao(),
                    database.recipeVersionDao(),
                    database.recipeComponentDao(),
                    database.unitDao(),
                    clock,
                    idGenerator,
                ),
            referenceRepository =
                KitchenReferenceRepositoryImpl(
                    database.kitchenReferenceDao(),
                    database.kitchenReferenceContentDao(),
                    clock,
                    idGenerator,
                ),
            unitRepository = UnitRepositoryImpl(database.unitDao(), database.ingredientUnitConversionDao()),
            transactionRunner = transactionRunner,
            metadataDao = database.appMetadataDao(),
            relationDao = database.kitchenRelationDao(),
            sauceDao = database.sauceDao(),
            ingredientDao = database.ingredientDao(),
            recipeDao = database.recipeDao(),
            referenceDao = database.kitchenReferenceDao(),
            productionPlanDao = database.productionPlanDao(),
            workPlanDao = database.workPlanDao(),
            productDao = database.productDao(),
            purchaseOrderDao = database.purchaseOrderDao(),
            purchaseOrderItemDao = database.purchaseOrderItemDao(),
            supplierDao = database.supplierDao(),
            unitDao = database.unitDao(),
            studioSeedSeeder =
                KitchenStudioSeedSeeder(
                    recordDao = database.kitchenStudioRecordDao(),
                    categoryDao = database.archiveCategoryDao(),
                    assignmentDao = database.archiveCategoryAssignmentDao(),
                    ingredientRepository =
                        IngredientRepositoryImpl(
                            database.ingredientDao(),
                            database.ingredientVersionDao(),
                            clock,
                        ),
                    unitRepository = UnitRepositoryImpl(database.unitDao(), database.ingredientUnitConversionDao()),
                    metadataDao = database.appMetadataDao(),
                    transactionRunner = transactionRunner,
                    clock = clock,
                ),
            clock = clock,
            logger = NoopLogger,
        )

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `imports v3 once and does not duplicate on second start`() =
        runBlocking {
            val first = importer.ensureImported()
            assertThat(first).isInstanceOf(Outcome.Success::class.java)
            assertThat((first as Outcome.Success).value.imported).isTrue()
            assertThat(first.value.counts)
                .isEqualTo(
                    KitchenSeedCounts(
                        ingredients = 32,
                        sauces = 15,
                        recipes = 17,
                        references = 30,
                        relations = 290,
                        productionPlans = 2,
                        workPlans = 3,
                    ),
                )

            val second = importer.ensureImported()
            assertThat((second as Outcome.Success).value.imported).isFalse()
            assertThat(database.ingredientDao().countSeed("v3")).isEqualTo(32)
            assertThat(database.sauceDao().countSeed("v3")).isEqualTo(15)
            assertThat(database.recipeDao().countSeed("v3")).isEqualTo(17)
            assertThat(database.kitchenReferenceDao().countSeed("v3")).isEqualTo(30)
            assertThat(database.kitchenRelationDao().countSeed()).isEqualTo(290)
            assertThat(database.productionPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(2)
            assertThat(database.workPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(3)
            assertThat(database.purchaseOrderDao().count()).isEqualTo(10)
            assertThat(database.purchaseOrderItemDao().count()).isAtLeast(20)
        }

    @Test
    fun `reimport removes seeded plans before recipes they reference`() =
        runBlocking {
            importer.ensureImported()
            val plan = database.productionPlanDao().findAll().first { it.seedVersion == "kitchen-plan-v1" }
            val recipe = database.recipeDao().listActive().first()
            val version = database.recipeVersionDao().findCurrent(recipe.id)!!
            database.productionPlanItemDao().insert(
                ProductionPlanItemEntity(
                    id = "seed-reimport-plan-item",
                    planId = plan.id,
                    recipeId = recipe.id,
                    recipeVersionId = version.id,
                    quantity = version.yieldQty,
                    unitId = version.yieldUnitId,
                    createdAt = NOW,
                    updatedAt = NOW,
                ),
            )

            val result = importer.reimport()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            assertThat(database.productionPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(2)
            assertThat(database.workPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(3)
            assertThat(database.productionPlanItemDao().count()).isEqualTo(0)
        }

    @Test
    fun `ensureImported restores missing today plan rows even when seed version exists`() =
        runBlocking {
            importer.ensureImported()
            database.productionPlanDao().deleteSeed("kitchen-plan-v1")
            database.workPlanDao().deleteSeed("kitchen-plan-v1")

            val result = importer.ensureImported()

            assertThat(result).isInstanceOf(Outcome.Success::class.java)
            assertThat(database.productionPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(2)
            assertThat(database.workPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(3)
        }

    @Test
    fun `clear disables automatic refill and reimport restores seed`() =
        runBlocking {
            importer.ensureImported()
            val cleared = importer.clear()

            assertThat(cleared).isInstanceOf(Outcome.Success::class.java)
            assertThat(importer.status().disabled).isTrue()
            assertThat(importer.status().counts.ingredients).isEqualTo(0)
            assertThat(database.ingredientDao().countSeed("v3")).isEqualTo(0)
            assertThat(database.kitchenRelationDao().countSeed()).isEqualTo(0)
            assertThat(database.productionPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(0)
            assertThat(database.workPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(0)
            assertThat(database.purchaseOrderDao().count()).isEqualTo(0)
            assertThat(database.purchaseOrderItemDao().count()).isEqualTo(0)

            val afterClear = importer.ensureImported()
            assertThat((afterClear as Outcome.Success).value.imported).isFalse()
            assertThat(database.ingredientDao().countSeed("v3")).isEqualTo(0)

            val reimported = importer.reimport()
            assertThat((reimported as Outcome.Success).value.imported).isTrue()
            assertThat(importer.status().counts.ingredients).isEqualTo(32)
            assertThat(database.kitchenRelationDao().countSeed()).isEqualTo(290)
            assertThat(database.productionPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(2)
            assertThat(database.workPlanDao().countSeed("kitchen-plan-v1")).isEqualTo(3)
            assertThat(database.purchaseOrderDao().count()).isEqualTo(10)
            assertThat(database.purchaseOrderItemDao().count()).isAtLeast(20)
        }

    private object NoopRecipeImageRepository : RecipeImageRepository {
        override suspend fun listForRecipe(recipeId: String): List<RecipeImage> = emptyList()

        override suspend fun listForVersion(versionId: String): List<RecipeImage> = emptyList()

        override suspend fun add(
            owner: RecipeImageOwner,
            ownerId: String,
            role: RecipeImageRole,
            stepNo: Int?,
            bytes: ByteArray,
            mimeType: String,
        ): Outcome<RecipeImage> =
            Outcome.success(
                RecipeImage(
                    id = "test-image",
                    owner = owner,
                    ownerId = ownerId,
                    role = role,
                    stepNo = stepNo,
                    relativePath = "test-image.jpg",
                    mimeType = mimeType,
                    byteSize = bytes.size.toLong(),
                ),
            )

        override suspend fun delete(imageId: String): Outcome<Unit> = Outcome.success(Unit)

        override suspend fun read(imageId: String): ByteArray? = null

        override suspend fun updateStepNumbers(images: List<Pair<String, Int>>): Outcome<Unit> = Outcome.success(Unit)
    }

    private object NoopLogger : AppLogger {
        override fun debug(
            event: String,
            fields: Map<String, Any?>,
        ) = Unit

        override fun info(
            event: String,
            fields: Map<String, Any?>,
        ) = Unit

        override fun warn(
            event: String,
            error: Throwable?,
            fields: Map<String, Any?>,
        ) = Unit

        override fun error(
            event: String,
            error: Throwable?,
            fields: Map<String, Any?>,
        ) = Unit
    }

    private companion object {
        const val NOW = 1_760_000_000_000L
    }
}
