package com.culinary.core.data.kitchen

import com.culinary.core.common.AppLogger
import com.culinary.core.common.Clock
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.Outcome
import com.culinary.core.database.dao.AppMetadataDao
import com.culinary.core.database.dao.IngredientDao
import com.culinary.core.database.dao.KitchenReferenceDao
import com.culinary.core.database.dao.KitchenRelationDao
import com.culinary.core.database.dao.ProductDao
import com.culinary.core.database.dao.ProductionPlanDao
import com.culinary.core.database.dao.PurchaseOrderDao
import com.culinary.core.database.dao.PurchaseOrderItemDao
import com.culinary.core.database.dao.RecipeDao
import com.culinary.core.database.dao.SauceDao
import com.culinary.core.database.dao.SupplierDao
import com.culinary.core.database.dao.UnitDao
import com.culinary.core.database.dao.WorkPlanDao
import com.culinary.core.database.entity.AppMetadataEntity
import com.culinary.core.database.entity.KitchenRelationEntity
import com.culinary.core.database.entity.ProductEntity
import com.culinary.core.database.entity.ProductionPlanEntity
import com.culinary.core.database.entity.PurchaseOrderEntity
import com.culinary.core.database.entity.PurchaseOrderItemEntity
import com.culinary.core.database.entity.SupplierEntity
import com.culinary.core.database.entity.WorkPlanEntity
import com.culinary.core.database.model.EntityStatusDb
import com.culinary.core.database.model.PurchaseOrderItemStatusDb
import com.culinary.core.database.model.PurchaseOrderStatusDb
import com.culinary.core.domain.model.ComponentTarget
import com.culinary.core.domain.model.EntityStatus
import com.culinary.core.domain.model.Ingredient
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.model.KitchenRecordKind
import com.culinary.core.domain.model.KitchenReference
import com.culinary.core.domain.model.KitchenReferenceId
import com.culinary.core.domain.model.KitchenReferenceKind
import com.culinary.core.domain.model.KitchenStep
import com.culinary.core.domain.model.KitchenStepCodec
import com.culinary.core.domain.model.Quantity
import com.culinary.core.domain.model.Recipe
import com.culinary.core.domain.model.RecipeCategory
import com.culinary.core.domain.model.RecipeComponent
import com.culinary.core.domain.model.RecipeId
import com.culinary.core.domain.model.RecipeImageOwner
import com.culinary.core.domain.model.RecipeImageRole
import com.culinary.core.domain.model.RecipeVersion
import com.culinary.core.domain.model.RecipeVersionId
import com.culinary.core.domain.model.Sauce
import com.culinary.core.domain.model.SauceComponent
import com.culinary.core.domain.model.SauceId
import com.culinary.core.domain.model.SauceVersion
import com.culinary.core.domain.model.SauceVersionId
import com.culinary.core.domain.model.Unit
import com.culinary.core.domain.model.VersionStatus
import com.culinary.core.domain.repository.IngredientRepository
import com.culinary.core.domain.repository.KitchenReferenceRepository
import com.culinary.core.domain.repository.RecipeImageRepository
import com.culinary.core.domain.repository.RecipeRepository
import com.culinary.core.domain.repository.SauceRepository
import com.culinary.core.domain.repository.UnitRepository
import com.culinary.core.domain.rule.common.NameText
import com.culinary.core.domain.transaction.TransactionRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 厨房测试种子导入器。
 *
 * 只走 Repository / 事务写入，不直接伪造 UI 数据；测试记录以 `seed_id/seed_version`
 * 标记，支持幂等初始化、重新导入和单独清理。导入失败时整个事务回滚，不会留下半套数据。
 */
@Singleton
class KitchenSeedImporter
    @Inject
    constructor(
        private val seedReader: KitchenSeedReader,
        private val recipeImageRepository: RecipeImageRepository,
        private val ingredientRepository: IngredientRepository,
        private val sauceRepository: SauceRepository,
        private val recipeRepository: RecipeRepository,
        private val referenceRepository: KitchenReferenceRepository,
        private val unitRepository: UnitRepository,
        private val transactionRunner: TransactionRunner,
        private val metadataDao: AppMetadataDao,
        private val relationDao: KitchenRelationDao,
        private val sauceDao: SauceDao,
        private val ingredientDao: IngredientDao,
        private val recipeDao: RecipeDao,
        private val referenceDao: KitchenReferenceDao,
        private val productionPlanDao: ProductionPlanDao,
        private val workPlanDao: WorkPlanDao,
        private val productDao: ProductDao,
        private val purchaseOrderDao: PurchaseOrderDao,
        private val purchaseOrderItemDao: PurchaseOrderItemDao,
        private val supplierDao: SupplierDao,
        private val unitDao: UnitDao,
        private val studioSeedSeeder: KitchenStudioSeedSeeder,
        private val clock: Clock,
        private val logger: AppLogger,
    ) {
        private val json = Json { ignoreUnknownKeys = true }

        suspend fun status(): KitchenSeedStatus =
            withContext(Dispatchers.IO) {
                val version = metadataDao.find(VERSION_KEY)?.value
                val disabled = metadataDao.find(DISABLED_KEY)?.value == "true"
                val counts =
                    if (version == null) {
                        KitchenSeedCounts(
                            relations = relationDao.countSeed(),
                            productionPlans = productionPlanDao.countSeed(PLAN_SEED_VERSION),
                            workPlans = workPlanDao.countSeed(PLAN_SEED_VERSION),
                        )
                    } else {
                        KitchenSeedCounts(
                            ingredients = ingredientDao.countSeed(version),
                            sauces = sauceDao.countSeed(version),
                            recipes = recipeDao.countSeed(version),
                            references = referenceDao.countSeed(version),
                            relations = relationDao.countSeed(),
                            productionPlans = productionPlanDao.countSeed(PLAN_SEED_VERSION),
                            workPlans = workPlanDao.countSeed(PLAN_SEED_VERSION),
                        )
                    }
                KitchenSeedStatus(version = version, disabled = disabled, counts = counts)
            }

        /** 启动时调用；已导入或用户清理过时直接跳过。 */
        suspend fun ensureImported(): Outcome<KitchenSeedImportResult> =
            withContext(Dispatchers.IO) {
                val seed = readSeed()
                val existingVersion = metadataDao.find(VERSION_KEY)?.value
                val disabled = metadataDao.find(DISABLED_KEY)?.value == "true"
                when {
                    disabled ->
                        Outcome.success(
                            KitchenSeedImportResult(
                                imported = false,
                                version = seed.version,
                                counts = status().counts,
                            ),
                        )

                    existingVersion == seed.version -> {
                        ensureRecipeImages(seed.recipes)
                        when (val supplemental = ensureSupplementalSeeds()) {
                            is Outcome.Success ->
                                Outcome.success(
                                    KitchenSeedImportResult(
                                        imported = false,
                                        version = seed.version,
                                        counts = status().counts,
                                    ),
                                )
                            is Outcome.Failure -> supplemental
                        }
                    }

                    else -> import(seed, force = false)
                }
            }

        /** 用户在设置页选择重新导入：先清理旧种子，再写整套 v1。 */
        suspend fun reimport(): Outcome<KitchenSeedImportResult> =
            withContext(Dispatchers.IO) {
                import(readSeed(), force = true)
            }

        /** 用户清理测试种子；写入 disabled 标记，避免下次启动自动回填。 */
        suspend fun clear(): Outcome<KitchenSeedStatus> =
            withContext(Dispatchers.IO) {
                val seedVersion = metadataDao.find(VERSION_KEY)?.value ?: SEED_VERSION
                val result =
                    transactionRunner.write {
                        clearSeedRows()
                        metadataDao.delete(VERSION_KEY)
                        metadataDao.put(
                            AppMetadataEntity(
                                key = DISABLED_KEY,
                                value = "true",
                                updatedAt = clock.now().toEpochMilli(),
                            ),
                        )
                        seedVersion
                    }
                when (result) {
                    is Outcome.Success -> Outcome.success(status())
                    is Outcome.Failure -> result
                }
            }

        private suspend fun import(
            seed: KitchenSeedFile,
            force: Boolean,
        ): Outcome<KitchenSeedImportResult> {
            val units = unitRepository.all().associateBy { it.code }
            val data = buildSeedData(seed, units)
            val now = clock.now().toEpochMilli()
            val result =
                transactionRunner.write {
                    clearSeedRows()
                    data.ingredients.forEach { ingredient -> saveOrThrow(ingredientRepository.save(ingredient)) }
                    data.sauces.forEach { sauce ->
                        saveOrThrow(sauceRepository.save(sauce.sauce))
                        saveOrThrow(sauceRepository.savePublished(sauce.version))
                    }
                    data.recipes.forEach { recipe ->
                        saveOrThrow(recipeRepository.save(recipe.recipe))
                        saveOrThrow(recipeRepository.savePublished(recipe.version))
                    }
                    data.references.forEach { reference ->
                        saveOrThrow(referenceRepository.save(reference))
                    }
                    relationDao.insertAll(data.relations)
                    insertPlanSeeds(now)
                    metadataDao.delete(DISABLED_KEY)
                    metadataDao.put(
                        AppMetadataEntity(
                            key = VERSION_KEY,
                            value = seed.version,
                            updatedAt = now,
                        ),
                    )
                    data.counts.copy(
                        productionPlans = productionPlanDao.countSeed(PLAN_SEED_VERSION),
                        workPlans = workPlanDao.countSeed(PLAN_SEED_VERSION),
                    )
                }
            return when (result) {
                is Outcome.Success -> {
                    ensureRecipeImages(seed.recipes)
                    when (val supplemental = ensureSupplementalSeeds()) {
                        is Outcome.Failure -> return supplemental
                        is Outcome.Success -> Unit
                    }
                    logger.info(
                        "kitchen_seed_imported",
                        mapOf(
                            "version" to seed.version,
                            "force" to force,
                            "ingredients" to result.value.ingredients,
                            "sauces" to result.value.sauces,
                            "recipes" to result.value.recipes,
                            "references" to result.value.references,
                            "relations" to result.value.relations,
                            "productionPlans" to productionPlanDao.countSeed(PLAN_SEED_VERSION),
                            "workPlans" to workPlanDao.countSeed(PLAN_SEED_VERSION),
                        ),
                    )
                    Outcome.success(
                        KitchenSeedImportResult(
                            imported = true,
                            version = seed.version,
                            counts = result.value,
                        ),
                    )
                }

                is Outcome.Failure -> {
                    logger.warn(
                        "kitchen_seed_import_failed",
                        null,
                        mapOf(
                            "version" to seed.version,
                            "error" to result.error.toString(),
                        ),
                    )
                    result
                }
            }
        }

        /**
         * Persist bundled seed photos through the existing recipe image repository.
         * Images are stored locally, so recipe detail and cooking mode work offline.
         * Existing photos are left untouched to keep startup idempotent.
         */
        private suspend fun ensureRecipeImages(recipes: List<KitchenSeedRecipe>) {
            recipes.forEach { item ->
                val recipeId = seedRecordId(item.seedId)
                val recipeVersionId = seedRecordId("${item.seedId}:V1")
                val primaryExists =
                    recipeImageRepository
                        .listForRecipe(recipeId)
                        .any { it.role == RecipeImageRole.PRIMARY }
                if (!primaryExists) {
                    item.heroImage?.let { image ->
                        val bytes = seedReader.readAsset(image.assetPath)
                        if (bytes != null) {
                            when (
                                val result =
                                    recipeImageRepository.add(
                                        owner = RecipeImageOwner.RECIPE,
                                        ownerId = recipeId,
                                        role = RecipeImageRole.PRIMARY,
                                        stepNo = null,
                                        bytes = bytes,
                                        mimeType = imageMimeType(image.assetPath),
                                    )
                            ) {
                                is Outcome.Success -> Unit
                                is Outcome.Failure ->
                                    logger.warn(
                                        "recipe_seed_hero_image_failed",
                                        null,
                                        mapOf(
                                            "seedId" to item.seedId,
                                            "asset" to image.assetPath,
                                            "error" to result.error.toString(),
                                        ),
                                    )
                            }
                        }
                    }
                }

                val existingSteps =
                    recipeImageRepository
                        .listForVersion(recipeVersionId)
                        .filter { it.role == RecipeImageRole.PROCESS }
                        .mapNotNull { it.stepNo }
                        .toSet()
                item.stepImages.filterNot { it.stepNo in existingSteps }.forEach { stepImage ->
                    val bytes = seedReader.readAsset(stepImage.image.assetPath) ?: return@forEach
                    when (
                        val result =
                            recipeImageRepository.add(
                                owner = RecipeImageOwner.RECIPE_VERSION,
                                ownerId = recipeVersionId,
                                role = RecipeImageRole.PROCESS,
                                stepNo = stepImage.stepNo,
                                bytes = bytes,
                                mimeType = imageMimeType(stepImage.image.assetPath),
                            )
                    ) {
                        is Outcome.Success -> Unit
                        is Outcome.Failure ->
                            logger.warn(
                                "recipe_seed_step_image_failed",
                                null,
                                mapOf(
                                    "seedId" to item.seedId,
                                    "stepNo" to stepImage.stepNo,
                                    "asset" to stepImage.image.assetPath,
                                    "error" to result.error.toString(),
                                ),
                            )
                    }
                }
            }
        }

        private fun seedRecordId(seedId: String): String =
            UUID.nameUUIDFromBytes("$ID_NAMESPACE:$seedId".toByteArray(Charsets.UTF_8)).toString()

        private fun imageMimeType(path: String): String =
            if (path.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"

        private suspend fun clearSeedRows() {
            // 计划明细会引用菜谱版本；必须先删除计划及其明细，再清理菜谱种子。
            // 否则用户编辑过今日计划后，重新导入会被外键 RESTRICT 拦截。
            productionPlanDao.deleteSeed(PLAN_SEED_VERSION)
            workPlanDao.deleteSeed(PLAN_SEED_VERSION)
            relationDao.deleteAllSeed()
            recipeDao.deleteAllSeed()
            sauceDao.deleteAllSeed()
            referenceDao.deleteAllSeed()
            clearPurchaseTestSeeds()
            ingredientDao.deleteAllSeed()
            metadataDao.delete(PLAN_VERSION_KEY)
            metadataDao.delete(PURCHASE_SEED_VERSION_KEY)
        }

        /**
         * 计划种子与采购演示种子分开提交。
         *
         * 采购演示数据不是今日计划的前置条件；采购数据写入失败时，不能回滚或阻断
         * 今日计划、制作计划和工作计划的恢复。
         */
        private suspend fun ensureSupplementalSeeds(): Outcome<kotlin.Unit> {
            when (val plans = ensurePlanSeeded()) {
                is Outcome.Failure -> return plans
                is Outcome.Success -> Unit
            }
            when (val purchase = ensurePurchaseTestSeeds()) {
                is Outcome.Failure -> return purchase
                is Outcome.Success -> Unit
            }
            return studioSeedSeeder.ensureSeeded()
        }

        private suspend fun ensurePlanSeeded(): Outcome<kotlin.Unit> {
            val versionReady = metadataDao.find(PLAN_VERSION_KEY)?.value == PLAN_SEED_VERSION
            val productionCount = productionPlanDao.countSeed(PLAN_SEED_VERSION)
            val workCount = workPlanDao.countSeed(PLAN_SEED_VERSION)
            if (versionReady && productionCount >= 2 && workCount >= 3) return Outcome.success(kotlin.Unit)
            val now = clock.now().toEpochMilli()
            return transactionRunner.write {
                insertPlanSeeds(now)
                kotlin.Unit
            }
        }

        private suspend fun ensurePurchaseTestSeeds(): Outcome<kotlin.Unit> {
            if (metadataDao.find(PURCHASE_SEED_VERSION_KEY)?.value ==
                PURCHASE_SEED_VERSION
            ) {
                return Outcome.success(kotlin.Unit)
            }
            val now = clock.now().toEpochMilli()
            return transactionRunner.write {
                insertPurchaseTestSeeds(now)
                kotlin.Unit
            }
        }

        private suspend fun insertPlanSeeds(now: Long) {
            val today =
                clock
                    .now()
                    .atZone(ZoneId.of("Asia/Hong_Kong"))
                    .toLocalDate()
                    .toString()

            fun id(seedId: String): String =
                UUID.nameUUIDFromBytes("$PLAN_ID_NAMESPACE:$seedId".toByteArray(Charsets.UTF_8)).toString()
            listOf(
                Triple("TODAY-PROD-01", "制作法式番茄酱", "按标准批量制作，记录成品状态与实际产量。"),
                Triple("TODAY-PROD-02", "测试奶油蘑菇酱配方", "验证奶油比例、浓稠度与冷藏后的质地变化。"),
            ).forEach { (seedId, title, notes) ->
                val planId = id(seedId)
                if (productionPlanDao.findById(planId) == null) {
                    productionPlanDao.insert(
                        ProductionPlanEntity(
                            id = planId,
                            title = title,
                            plannedDate = today,
                            notes = notes,
                            createdAt = now,
                            updatedAt = now,
                            seedId = seedId,
                            seedVersion = PLAN_SEED_VERSION,
                        ),
                    )
                }
            }
            listOf(
                Triple("TODAY-WORK-01", "检查今日食材库存", "核对主要食材数量、批次与效期。"),
                Triple("TODAY-WORK-02", "整理冷藏库位", "检查库位占用情况，整理并确认容量。"),
                Triple("TODAY-WORK-03", "核对黄油批次效期", "检查黄油各批次的生产日期、到期日期与状态。"),
            ).forEach { (seedId, title, description) ->
                val planId = id(seedId)
                if (workPlanDao.findById(planId) == null) {
                    workPlanDao.insert(
                        WorkPlanEntity(
                            id = planId,
                            title = title,
                            description = description,
                            plannedDate = today,
                            createdAt = now,
                            updatedAt = now,
                            seedId = seedId,
                            seedVersion = PLAN_SEED_VERSION,
                        ),
                    )
                }
            }
            metadataDao.put(AppMetadataEntity(key = PLAN_VERSION_KEY, value = PLAN_SEED_VERSION, updatedAt = now))
        }

        private suspend fun readSeed(): KitchenSeedFile {
            val text = seedReader.read()
            return json.decodeFromString<KitchenSeedFile>(text)
        }

        private suspend fun clearPurchaseTestSeeds() {
            purchaseOrderDao.deleteTestSeedOrders()
            repeat(PURCHASE_TEST_PRODUCT_COUNT) { productDao.deleteById(purchaseSeedId("product:$it")) }
            repeat(PURCHASE_TEST_SUPPLIER_COUNT) { supplierDao.deleteById(purchaseSeedId("supplier:$it")) }
        }

        @Suppress("LongMethod")
        private suspend fun insertPurchaseTestSeeds(now: Long) {
            if (metadataDao.find(PURCHASE_SEED_VERSION_KEY)?.value == PURCHASE_SEED_VERSION) return
            clearPurchaseTestSeeds()
            val ingredients = ingredientDao.allActive()
            val fallbackUnit =
                unitDao.findByCode("g") ?: unitDao.all().firstOrNull()
                    ?: throw SeedAbort(
                        CulinaryError.Validation(field = "purchaseSeed.unit", rule = "no unit available"),
                    )
            if (ingredients.isEmpty()) {
                throw SeedAbort(
                    CulinaryError.Validation(
                        field = "purchaseSeed.ingredient",
                        rule = "no seeded ingredient available",
                    ),
                )
            }
            val supplierNames = listOf("青岛优选食材供应", "海岸线食品商行", "中央厨房配料中心")
            supplierNames.forEachIndexed { index, name ->
                supplierDao.insert(
                    SupplierEntity(
                        id = purchaseSeedId("supplier:$index"),
                        name = name,
                        normalizedName = "purchase-test-supplier-$index",
                        notes = "MISEBASE 采购测试种子",
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
            val products =
                (0 until PURCHASE_TEST_PRODUCT_COUNT).map { index ->
                    val ingredient = ingredients[index % ingredients.size]
                    val unitId = ingredient.defaultUnitId ?: fallbackUnit.id
                    ProductEntity(
                        id = purchaseSeedId("product:$index"),
                        ingredientId = ingredient.id,
                        supplierId = purchaseSeedId("supplier:${index % PURCHASE_TEST_SUPPLIER_COUNT}"),
                        name = "${ingredient.name}（测试采购规格）",
                        normalizedName = "${ingredient.normalizedName}-purchase-test-$index",
                        brand = listOf("Anchor", "Président", "Chef Select", "本地精选")[index % 4],
                        sku = "TST-SKU-${(index + 1).toString().padStart(3, '0')}",
                        packageLabel = listOf("1 kg/袋", "500 g/盒", "2 kg/箱", "1 L/瓶")[index % 4],
                        contentQty = 1.0,
                        contentUnitId = unitId,
                        stockUnitId = unitId,
                        stockToContentFactor = 1.0,
                        lastUnitPriceMinor = 1800L + index * 275L,
                        status = EntityStatusDb.ACTIVE,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
            products.forEach { productDao.insert(it) }
            val titles =
                listOf(
                    "本周乳制品补货",
                    "法餐基础蔬菜采购",
                    "周末肉类与禽类备货",
                    "酱汁及高汤原料",
                    "烘焙与甜点原料",
                    "日常干货补充",
                    "周末菜单专项采购",
                    "厨房耗材与包装补充",
                    "月末综合补货",
                    "今日临时补货",
                )
            val statuses =
                listOf(
                    PurchaseOrderStatusDb.DRAFT,
                    PurchaseOrderStatusDb.ORDERED,
                    PurchaseOrderStatusDb.PARTIALLY_RECEIVED,
                    PurchaseOrderStatusDb.RECEIVED,
                    PurchaseOrderStatusDb.CANCELLED,
                    PurchaseOrderStatusDb.DRAFT,
                    PurchaseOrderStatusDb.ORDERED,
                    PurchaseOrderStatusDb.PARTIALLY_RECEIVED,
                    PurchaseOrderStatusDb.RECEIVED,
                    PurchaseOrderStatusDb.DRAFT,
                )
            val descriptions =
                listOf(
                    "用于首页最近采购记录与详情页展示",
                    "供应商按商品档案读取",
                    "包含多商品与不同采购数量",
                    "已完成采购流程样例",
                    "取消状态展示样例",
                    "用于检查较长标题的换行",
                    "已下单，等待到货",
                    "部分到货，剩余数量待收",
                    "完整收货记录",
                    "新近创建的待采购记录",
                )
            titles.forEachIndexed { index, title ->
                val orderId = purchaseSeedId("order:$index")
                val createdAt = now - (9 - index) * 86_400_000L - index * 3_600_000L
                val status = statuses[index]
                val order =
                    PurchaseOrderEntity(
                        id = orderId,
                        code = "TST-PO-${(index + 1).toString().padStart(3, '0')}",
                        supplierId = purchaseSeedId("supplier:${index % PURCHASE_TEST_SUPPLIER_COUNT}"),
                        status = status,
                        orderedAt = if (status == PurchaseOrderStatusDb.DRAFT) null else createdAt + 3_600_000L,
                        expectedDate =
                            java.time.Instant
                                .ofEpochMilli(createdAt + 3 * 86_400_000L)
                                .atZone(ZoneId.of("Asia/Shanghai"))
                                .toLocalDate()
                                .toString(),
                        notes = "$title\n${descriptions[index]}",
                        createdAt = createdAt,
                        updatedAt = createdAt,
                    )
                purchaseOrderDao.insert(order)
                val items =
                    (0 until 2 + index % 3).map { line ->
                        val product = products[(index + line * 3) % products.size]
                        val quantity = (line + 1) * (index % 4 + 1).toDouble()
                        val itemStatus =
                            when (status) {
                                PurchaseOrderStatusDb.RECEIVED -> PurchaseOrderItemStatusDb.RECEIVED
                                PurchaseOrderStatusDb.CANCELLED -> PurchaseOrderItemStatusDb.CANCELLED
                                PurchaseOrderStatusDb.PARTIALLY_RECEIVED ->
                                    if (line ==
                                        0
                                    ) {
                                        PurchaseOrderItemStatusDb.RECEIVED
                                    } else {
                                        PurchaseOrderItemStatusDb.OPEN
                                    }
                                else -> PurchaseOrderItemStatusDb.OPEN
                            }
                        PurchaseOrderItemEntity(
                            id = purchaseSeedId("item:$index:$line"),
                            purchaseOrderId = orderId,
                            productId = product.id,
                            orderedQty = quantity,
                            unitId = product.stockUnitId,
                            unitPriceMinor = product.lastUnitPriceMinor,
                            receivedQty = if (itemStatus == PurchaseOrderItemStatusDb.RECEIVED) quantity else 0.0,
                            status = itemStatus,
                            note = if (index % 2 == 0) "测试明细" else null,
                            createdAt = createdAt,
                            updatedAt = createdAt,
                        )
                    }
                purchaseOrderItemDao.insertAll(items)
            }
            metadataDao.put(
                AppMetadataEntity(
                    key = PURCHASE_SEED_VERSION_KEY,
                    value = PURCHASE_SEED_VERSION,
                    updatedAt = now,
                ),
            )
        }

        private fun purchaseSeedId(key: String): String =
            UUID.nameUUIDFromBytes("$PURCHASE_SEED_NAMESPACE:$key".toByteArray(Charsets.UTF_8)).toString()

        @Suppress("LongMethod") // 一次性构造 68 条种子及 260 条关系的纯映射，拆开反而隐藏顺序
        private fun buildSeedData(
            seed: KitchenSeedFile,
            units: Map<String, Unit>,
        ): SeedData {
            fun unit(code: String): Unit =
                units[code] ?: throw SeedAbort(
                    CulinaryError.Validation(field = "kitchenSeed.unit", rule = "missing unit $code"),
                )

            fun id(seedId: String): String =
                UUID.nameUUIDFromBytes("$ID_NAMESPACE:$seedId".toByteArray(Charsets.UTF_8)).toString()

            val names =
                buildMap {
                    seed.ingredients.forEach { put(it.seedId, it.name) }
                    seed.sauces.forEach { put(it.seedId, it.name) }
                    seed.recipes.forEach { put(it.seedId, it.name) }
                    seed.references.forEach { put(it.seedId, it.name) }
                }

            val ingredients =
                seed.ingredients.map { item ->
                    Ingredient(
                        id = IngredientId(id(item.seedId)),
                        name = item.name,
                        normalizedName = NameText.normalize(item.name),
                        defaultUnitId = unit(item.unitCode).id,
                        status = EntityStatus.ACTIVE,
                        category = item.category,
                        storageNotes = item.storageNotes,
                        allergenNotes = item.allergenNotes,
                        englishName = item.englishName,
                        exampleProducts = item.exampleProducts,
                        seedNote = item.seedNote,
                        seedId = item.seedId,
                        seedVersion = seed.version,
                    )
                }

            val sauces =
                seed.sauces.map { item ->
                    val sauceId = SauceId(id(item.seedId))
                    val sauce =
                        Sauce(
                            id = sauceId,
                            name = item.name,
                            normalizedName = NameText.normalize(item.name),
                            status = EntityStatus.ACTIVE,
                            family = item.family,
                            flavorProfile = item.finishedStandard,
                            usageNotes = item.usageNotes,
                            storageNotes = item.storageNotes,
                            englishName = item.englishName,
                            mainIngredients = item.mainIngredients,
                            preparationSummary = item.preparationSummary,
                            keyParameters = item.keyParameters,
                            adjustableNotes = item.adjustableNotes,
                            seedNote = item.seedNote,
                            seedId = item.seedId,
                            seedVersion = seed.version,
                        )
                    val version =
                        SauceVersion(
                            id = SauceVersionId(id("${item.seedId}:V1")),
                            sauceId = sauceId,
                            versionNo = 1,
                            status = VersionStatus.PUBLISHED,
                            yield = Quantity(item.yieldAmount, unit(item.yieldUnitCode)),
                            components =
                                item.components.mapIndexed { index, component ->
                                    SauceComponent(
                                        lineNo = index + 1,
                                        target =
                                            ComponentTarget.Ingredient(
                                                IngredientId(id(component.ingredientSeedId)),
                                            ),
                                        quantity = Quantity(component.quantity, unit(component.unitCode)),
                                        isOptional = component.isOptional,
                                    )
                                },
                            isCurrent = true,
                            instructions =
                                KitchenStepCodec.toInstructions(
                                    item.steps.mapIndexed { index, step ->
                                        KitchenStep(
                                            id = "${item.seedId}:STEP:${index + 1}",
                                            title = step.title,
                                            body = step.body,
                                            timeSeconds = step.timeSeconds,
                                        )
                                    },
                                ),
                            stepsJson =
                                KitchenStepCodec.encode(
                                    item.steps.mapIndexed { index, step ->
                                        KitchenStep(
                                            id = "${item.seedId}:STEP:${index + 1}",
                                            title = step.title,
                                            body = step.body,
                                            timeSeconds = step.timeSeconds,
                                        )
                                    },
                                ),
                        )
                    SauceSeed(sauce = sauce, version = version)
                }

            val recipes =
                seed.recipes.map { item ->
                    val recipeId = RecipeId(id(item.seedId))
                    val recipe =
                        Recipe(
                            id = recipeId,
                            name = item.name,
                            normalizedName = NameText.normalize(item.name),
                            category = RecipeCategory.valueOf(item.category),
                            status = EntityStatus.ACTIVE,
                            englishName = item.englishName,
                            cuisine = item.cuisine,
                            description = item.description,
                            prepMinutes = item.prepMinutes,
                            cookMinutes = item.cookMinutes,
                            allergenNotes = item.allergenNotes,
                            ingredientSummary = item.ingredientText,
                            seedId = item.seedId,
                            seedVersion = seed.version,
                        )
                    val components =
                        item.components.mapIndexed { index, component ->
                            RecipeComponent(
                                lineNo = index + 1,
                                target =
                                    when (component.targetKind) {
                                        "SAUCE" -> {
                                            val sauceSeedId =
                                                component.sauceSeedId
                                                    ?: throw SeedAbort(
                                                        CulinaryError.Validation(
                                                            field = "kitchenSeed.recipe.component",
                                                            rule = "missing sauceSeedId",
                                                        ),
                                                    )
                                            ComponentTarget.Sauce(
                                                SauceId(id(sauceSeedId)),
                                                SauceVersionId(id("$sauceSeedId:V1")),
                                            )
                                        }
                                        else -> {
                                            val ingredientSeedId =
                                                component.ingredientSeedId
                                                    ?: throw SeedAbort(
                                                        CulinaryError.Validation(
                                                            field = "kitchenSeed.recipe.component",
                                                            rule = "missing ingredientSeedId",
                                                        ),
                                                    )
                                            ComponentTarget.Ingredient(IngredientId(id(ingredientSeedId)))
                                        }
                                    },
                                quantity = Quantity(component.quantity, unit(component.unitCode)),
                                isOptional = component.isOptional,
                            )
                        }
                    val version =
                        RecipeVersion(
                            id = RecipeVersionId(id("${item.seedId}:V1")),
                            recipeId = recipeId,
                            versionNo = 1,
                            status = VersionStatus.PUBLISHED,
                            yield = Quantity(item.servings.toDouble(), unit(item.yieldUnitCode)),
                            components = components,
                            servings = item.servings,
                            isCurrent = true,
                            instructions =
                                KitchenStepCodec.toInstructions(
                                    item.steps.mapIndexed { index, step ->
                                        KitchenStep(
                                            id = "${item.seedId}:STEP:${index + 1}",
                                            title = step.title,
                                            body = step.body,
                                            timeSeconds = step.timeSeconds,
                                        )
                                    },
                                ) ?: item.instructions,
                            stepsJson =
                                KitchenStepCodec
                                    .encode(
                                        item.steps.mapIndexed { index, step ->
                                            KitchenStep(
                                                id = "${item.seedId}:STEP:${index + 1}",
                                                title = step.title,
                                                body = step.body,
                                                timeSeconds = step.timeSeconds,
                                            )
                                        },
                                    ).takeIf { item.steps.isNotEmpty() },
                        )
                    RecipeSeed(recipe = recipe, version = version)
                }

            val references =
                seed.references.map { item ->
                    KitchenReference(
                        id = KitchenReferenceId(id(item.seedId)),
                        kind = referenceKind(item.kind),
                        name = item.name,
                        normalizedName = NameText.normalize(item.name),
                        category = item.category,
                        description = item.description,
                        status = EntityStatus.ACTIVE,
                        englishName = item.englishName,
                        seedNote = item.seedNote,
                        seedId = item.seedId,
                        seedVersion = seed.version,
                    )
                }

            val now = clock.now().toEpochMilli()
            val relations =
                seed.relations.map { relation ->
                    val sourceKind = recordKind(relation.sourceSeedId)
                    val targetKind = recordKind(relation.targetSeedId)
                    KitchenRelationEntity(
                        id = id("REL:${relation.sourceSeedId}:${relation.targetSeedId}:${relation.relationLabel}"),
                        sourceRecordId = id(relation.sourceSeedId),
                        sourceKind = sourceKind.name,
                        targetRecordId = id(relation.targetSeedId),
                        targetKind = targetKind.name,
                        targetLabel =
                            names[relation.targetSeedId]
                                ?: throw SeedAbort(
                                    CulinaryError.Validation(
                                        field = "kitchenSeed.relation",
                                        rule = "missing target ${relation.targetSeedId}",
                                    ),
                                ),
                        relationLabel = relation.relationLabel,
                        seedVersion = seed.version,
                        createdAt = now,
                    )
                }

            return SeedData(
                ingredients = ingredients,
                sauces = sauces,
                recipes = recipes,
                references = references,
                relations = relations,
                counts =
                    KitchenSeedCounts(
                        ingredients = ingredients.size,
                        sauces = sauces.size,
                        recipes = recipes.size,
                        references = references.size,
                        relations = relations.size,
                    ),
            )
        }

        private fun referenceKind(value: String): KitchenReferenceKind =
            when (value) {
                "TECHNIQUE" -> KitchenReferenceKind.TECHNIQUE
                "PRODUCTION_STANDARD" -> KitchenReferenceKind.PRODUCTION_STANDARD
                "STORAGE_STANDARD" -> KitchenReferenceKind.STORAGE_STANDARD
                else -> throw SeedAbort(
                    CulinaryError.Validation(field = "kitchenSeed.reference.kind", rule = "unknown $value"),
                )
            }

        private fun recordKind(seedId: String): KitchenRecordKind =
            when {
                seedId.startsWith("SAU-") -> KitchenRecordKind.SAUCE
                seedId.startsWith("ING-") -> KitchenRecordKind.INGREDIENT
                seedId.startsWith("REC-") -> KitchenRecordKind.RECIPE
                seedId.startsWith("TECH-") -> KitchenRecordKind.TECHNIQUE
                seedId.startsWith("STD-1") -> KitchenRecordKind.STORAGE_STANDARD
                seedId.startsWith("STD-0") -> KitchenRecordKind.PRODUCTION_STANDARD
                else -> throw SeedAbort(
                    CulinaryError.Validation(field = "kitchenSeed.kind", rule = "unknown $seedId"),
                )
            }

        private fun saveOrThrow(result: Outcome<*>) {
            when (result) {
                is Outcome.Success -> Unit
                is Outcome.Failure -> throw SeedAbort(result.error)
            }
        }

        private data class SauceSeed(
            val sauce: Sauce,
            val version: SauceVersion,
        )

        private data class RecipeSeed(
            val recipe: Recipe,
            val version: RecipeVersion,
        )

        private data class SeedData(
            val ingredients: List<Ingredient>,
            val sauces: List<SauceSeed>,
            val recipes: List<RecipeSeed>,
            val references: List<KitchenReference>,
            val relations: List<KitchenRelationEntity>,
            val counts: KitchenSeedCounts,
        )

        private class SeedAbort(
            val error: CulinaryError,
        ) : IllegalStateException(error.toString())

        private companion object {
            const val SEED_VERSION = "v1"
            const val VERSION_KEY = "kitchen_seed_version"
            const val DISABLED_KEY = "kitchen_seed_disabled"
            const val PLAN_VERSION_KEY = "kitchen_plan_seed_version"
            const val PLAN_SEED_VERSION = "kitchen-plan-v1"
            const val PLAN_ID_NAMESPACE = "MISEBASE-KITCHEN-PLAN-SEED"
            const val PURCHASE_SEED_VERSION = "v1"
            const val PURCHASE_SEED_VERSION_KEY = "purchase_test_seed_version"
            const val PURCHASE_SEED_NAMESPACE = "MISEBASE-PURCHASE-TEST-SEED"
            const val PURCHASE_TEST_PRODUCT_COUNT = 10
            const val PURCHASE_TEST_SUPPLIER_COUNT = 3
            const val ID_NAMESPACE = "MISEBASE-KITCHEN-SEED"
        }
    }
