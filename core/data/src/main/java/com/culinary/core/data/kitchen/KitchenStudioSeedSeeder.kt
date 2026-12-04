package com.culinary.core.data.kitchen

import com.culinary.core.common.Clock
import com.culinary.core.common.Outcome
import com.culinary.core.database.dao.AppMetadataDao
import com.culinary.core.database.dao.ArchiveCategoryAssignmentDao
import com.culinary.core.database.dao.ArchiveCategoryDao
import com.culinary.core.database.dao.KitchenStudioRecordDao
import com.culinary.core.database.entity.AppMetadataEntity
import com.culinary.core.database.entity.ArchiveCategoryAssignmentEntity
import com.culinary.core.database.entity.ArchiveCategoryEntity
import com.culinary.core.database.entity.KitchenStudioRecordEntity
import com.culinary.core.database.model.EntityStatusDb
import com.culinary.core.domain.model.EntityStatus
import com.culinary.core.domain.model.Ingredient
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.repository.IngredientRepository
import com.culinary.core.domain.repository.UnitRepository
import com.culinary.core.domain.rule.common.NameText
import com.culinary.core.domain.transaction.TransactionRunner
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 三个新增厨房资料库的正式示例种子。
 * 只在首次初始化时写入；稳定 ID 与元数据标记保证幂等，不覆盖用户后续编辑。
 */
@Singleton
class KitchenStudioSeedSeeder
    @Inject
    constructor(
        private val recordDao: KitchenStudioRecordDao,
        private val categoryDao: ArchiveCategoryDao,
        private val assignmentDao: ArchiveCategoryAssignmentDao,
        private val ingredientRepository: IngredientRepository,
        private val unitRepository: UnitRepository,
        private val metadataDao: AppMetadataDao,
        private val transactionRunner: TransactionRunner,
        private val clock: Clock,
    ) {
        suspend fun ensureSeeded(): Outcome<Unit> {
            if (metadataDao.find(SEED_KEY)?.value == SEED_VERSION) {
                if (metadataDao.find(PHOTO_SEED_KEY)?.value == PHOTO_SEED_VERSION) return Outcome.success(Unit)
                val photoMigrationAt = clock.now().toEpochMilli()
                return transactionRunner
                    .write {
                        COCKTAILS.forEach { seed ->
                            val photo = cocktailPhoto(seed.seedId) ?: return@forEach
                            val recordId = stableId(seed.seedId)
                            val existingRecord = recordDao.find("COCKTAIL", recordId) ?: return@forEach
                            val detailsWithCredit =
                                JSONObject(existingRecord.detailsJson)
                                    .put("imageCredit", photo.author)
                                    .put("imageLicense", photo.license)
                                    .put("imageLicenseUrl", photo.licenseUrl)
                                    .put("imageSourceUrl", photo.sourceUrl)
                            when {
                                existingRecord.imageUri == null ->
                                    recordDao.updateSeedImageIfMissing(
                                        id = recordId,
                                        imageUri = photo.uri,
                                        detailsJson = detailsWithCredit.toString(),
                                        updatedAt = photoMigrationAt,
                                    )
                                existingRecord.imageUri?.let {
                                    it.startsWith("https://commons.wikimedia.org/") ||
                                        it.startsWith("https://upload.wikimedia.org/")
                                } ==
                                    true ->
                                    recordDao.updateSeedImageIfMatches(
                                        id = recordId,
                                        expectedImageUri = requireNotNull(existingRecord.imageUri),
                                        imageUri = photo.uri,
                                        detailsJson = detailsWithCredit.toString(),
                                        updatedAt = photoMigrationAt,
                                    )
                            }
                        }
                        metadataDao.put(AppMetadataEntity(PHOTO_SEED_KEY, PHOTO_SEED_VERSION, photoMigrationAt))
                    }.let { result ->
                        when (result) {
                            is Outcome.Success -> Outcome.success(Unit)
                            is Outcome.Failure -> result
                        }
                    }
            }
            val units = unitRepository.all().associateBy { it.code }
            val missingUnits = BEVERAGE_INGREDIENTS.map { it.unitCode }.distinct().filter { units[it] == null }
            if (missingUnits.isNotEmpty()) {
                return Outcome.failure(
                    com.culinary.core.common.CulinaryError.Validation(
                        field = "kitchenStudioSeed.units",
                        rule = "missing required units: ${missingUnits.joinToString()}",
                    ),
                )
            }
            val now = clock.now().toEpochMilli()
            return transactionRunner
                .write {
                    BEVERAGE_INGREDIENTS.forEach { seed ->
                        val id = stableId(seed.seedId)
                        val ingredient =
                            Ingredient(
                                id = IngredientId(id),
                                name = seed.name,
                                normalizedName = NameText.normalize(seed.name),
                                defaultUnitId = units.getValue(seed.unitCode).id,
                                status = EntityStatus.ACTIVE,
                                category = "酒水与调饮原料",
                                description = seed.description,
                                storageNotes = seed.storageNotes,
                                englishName = seed.englishName,
                                seedNote = "调酒库关联原料种子",
                                seedId = seed.seedId,
                                seedVersion = SEED_VERSION,
                            )
                        when (val saved = ingredientRepository.save(ingredient)) {
                            is Outcome.Success -> Unit
                            is Outcome.Failure -> error("Failed to seed ingredient ${seed.name}: ${saved.error}")
                        }
                        val ingredientCategoryId =
                            ensureCategoryPath(
                                "INGREDIENT",
                                listOf("饮品原料", "酒水与调饮原料", "调酒基底与辅料"),
                                now,
                            )
                        assignmentDao.insert(
                            ArchiveCategoryAssignmentEntity(
                                id = stableId("ASSIGN:INGREDIENT:$id"),
                                recordKind = "INGREDIENT",
                                recordId = id,
                                categoryId = ingredientCategoryId,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                    }

                    val cocktailIds = COCKTAILS.map { stableId(it.seedId) }
                    COCKTAILS.forEachIndexed { index, seed ->
                        val categoryPath =
                            if (seed.alcoholic) {
                                listOf("含酒精饮品", "经典与原创", seed.group)
                            } else {
                                listOf("无酒精饮品", "无酒精特调", seed.group)
                            }
                        val categoryId = ensureCategoryPath("COCKTAIL", categoryPath, now)
                        val recordId = stableId(seed.seedId)
                        val photo = cocktailPhoto(seed.seedId)
                        val existingRecord = recordDao.find("COCKTAIL", recordId)
                        if (existingRecord == null) {
                            val detail = cocktailDetails(seed, photo)
                            insertRecord(
                                KitchenStudioRecordEntity(
                                    id = recordId,
                                    kind = "COCKTAIL",
                                    categoryId = categoryId,
                                    name = seed.name,
                                    englishName = seed.englishName,
                                    subtitle = if (seed.alcoholic) "含酒精 · ${seed.style}" else "无酒精 · ${seed.style}",
                                    description = seed.description,
                                    imageUri = photo?.uri,
                                    detailsJson = detail.toString(),
                                    sortOrder = index,
                                    createdAt = now,
                                    updatedAt = now,
                                ),
                                now,
                            )
                        } else if (photo != null && existingRecord.imageUri == null) {
                            val detailsWithCredit =
                                JSONObject(existingRecord.detailsJson)
                                    .put("imageCredit", photo.author)
                                    .put("imageLicense", photo.license)
                                    .put("imageLicenseUrl", photo.licenseUrl)
                                    .put("imageSourceUrl", photo.sourceUrl)
                            recordDao.updateSeedImageIfMissing(
                                id = recordId,
                                imageUri = photo.uri,
                                detailsJson = detailsWithCredit.toString(),
                                updatedAt = now,
                            )
                        }
                    }

                    val seasonalRecords = mutableListOf<KitchenStudioRecordEntity>()
                    SEASONAL_MENUS.forEachIndexed { index, seed ->
                        val categoryId =
                            ensureCategoryPath("SEASONAL_MENU", listOf("年度菜单", seed.year, seed.season), now)
                        val recordId = stableId(seed.seedId)
                        val menuItems = JSONArray()
                        seed.cocktailIndexes.forEachIndexed { itemIndex, cocktailIndex ->
                            val cocktail = COCKTAILS[cocktailIndex]
                            menuItems.put(
                                JSONObject()
                                    .put("category", if (cocktail.alcoholic) "鸡尾酒" else "无酒精饮品")
                                    .put("name", cocktail.name)
                                    .put("priceMinor", seed.prices[itemIndex] * 100)
                                    .put("description", cocktail.description)
                                    .put("sourceKind", "COCKTAIL")
                                    .put("sourceId", stableId(cocktail.seedId))
                                    .put("sourceName", cocktail.name)
                                    .put("sortOrder", itemIndex),
                            )
                        }
                        val details =
                            JSONObject()
                                .put("fieldA", "${seed.year} ${seed.season}")
                                .put("fieldB", "")
                                .put("fieldC", seed.description)
                                .put("fieldD", "")
                                .put("fieldE", "")
                                .put("items", menuItems)
                        val record =
                            KitchenStudioRecordEntity(
                                id = recordId,
                                kind = "SEASONAL_MENU",
                                categoryId = categoryId,
                                name = seed.name,
                                englishName = seed.englishName,
                                subtitle = "${seed.year} · ${seed.season}",
                                description = seed.description,
                                detailsJson = details.toString(),
                                sortOrder = index,
                                createdAt = now,
                                updatedAt = now,
                            )
                        if (recordDao.find("SEASONAL_MENU", recordId) == null) insertRecord(record, now)
                        seasonalRecords += record
                    }

                    HISTORICAL_MENUS.forEachIndexed { index, seed ->
                        val source = seasonalRecords[seed.sourceIndex]
                        val categoryId =
                            ensureCategoryPath("HISTORICAL_MENU", listOf("历史归档", seed.year, seed.season), now)
                        val recordId = stableId(seed.seedId)
                        if (recordDao.find("HISTORICAL_MENU", recordId) == null) {
                            val snapshot =
                                JSONObject()
                                    .put("id", source.id)
                                    .put("name", source.name)
                                    .put("englishName", source.englishName)
                                    .put("subtitle", source.subtitle)
                                    .put("description", source.description)
                                    .put("categoryId", source.categoryId)
                                    .put("detailsJson", source.detailsJson)
                                    .put("capturedAt", now)
                                    .put("seedSnapshot", true)
                            insertRecord(
                                KitchenStudioRecordEntity(
                                    id = recordId,
                                    kind = "HISTORICAL_MENU",
                                    categoryId = categoryId,
                                    name = seed.name,
                                    englishName = source.englishName,
                                    subtitle = "${seed.year} · ${seed.season}",
                                    description = "示例历史快照，仅用于演示归档结构，不代表真实经营记录。",
                                    detailsJson = source.detailsJson,
                                    status = "ACTIVE",
                                    sourceId = null,
                                    snapshotJson = snapshot.toString(),
                                    archivedAt = now - (index + 1L) * 86_400_000L,
                                    createdAt = now,
                                    updatedAt = now,
                                ),
                                now,
                            )
                        }
                    }
                    metadataDao.put(AppMetadataEntity(SEED_KEY, SEED_VERSION, now))
                    metadataDao.put(AppMetadataEntity(PHOTO_SEED_KEY, PHOTO_SEED_VERSION, now))
                }.let { result ->
                    when (result) {
                        is Outcome.Success -> Outcome.success(Unit)
                        is Outcome.Failure -> result
                    }
                }
        }

        private suspend fun insertRecord(
            record: KitchenStudioRecordEntity,
            now: Long,
        ) {
            recordDao.insert(record)
            val kind = record.kind
            val categoryId = record.categoryId ?: return
            assignmentDao.insert(
                ArchiveCategoryAssignmentEntity(
                    id = stableId("ASSIGN:$kind:${record.id}"),
                    recordKind = kind,
                    recordId = record.id,
                    categoryId = categoryId,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        private suspend fun ensureCategoryPath(
            library: String,
            path: List<String>,
            now: Long,
        ): String {
            // The library name is already represented by its navigation entry. Store only
            // meaningful taxonomy levels; COCKTAIL starts with real roots (alcoholic/zero-proof).
            val libraryEntry =
                when (library) {
                    "INGREDIENT" -> "食材"
                    "SEASONAL_MENU" -> "当季菜单"
                    "HISTORICAL_MENU" -> "历史菜单"
                    else -> null
                }
            val effectivePath = if (path.firstOrNull() == libraryEntry) path.drop(1) else path
            var parentId: String? = null
            effectivePath.forEachIndexed { index, name ->
                val existing =
                    categoryDao.listByParent(library, parentId).firstOrNull {
                        it.name.equals(name, ignoreCase = true) && it.status == EntityStatusDb.ACTIVE
                    }
                val entity =
                    existing ?: ArchiveCategoryEntity(
                        id = stableId("CATEGORY:$library:${effectivePath.take(index + 1).joinToString("/")}"),
                        library = library,
                        parentId = parentId,
                        name = name,
                        normalizedName = NameText.normalize(name),
                        sortOrder = categoryDao.listByParent(library, parentId).size,
                        status = EntityStatusDb.ACTIVE,
                        createdAt = now,
                        updatedAt = now,
                    ).also { categoryDao.insert(it) }
                parentId = entity.id
            }
            return requireNotNull(parentId)
        }

        private fun cocktailPhoto(seedId: String): CocktailPhoto? = COCKTAIL_PHOTOS[seedId]

        private fun cocktailDetails(
            seed: CocktailSeed,
            photo: CocktailPhoto?,
        ): JSONObject {
            val rows = JSONArray()
            val text =
                seed.ingredients.joinToString("\n") { item ->
                    val ingredientId = stableId(item.seedId)
                    rows.put(
                        JSONObject()
                            .put("name", item.name)
                            .put("quantity", item.quantity)
                            .put("unit", item.unit)
                            .put("ingredientArchiveId", ingredientId)
                            .put("sortOrder", rows.length()),
                    )
                    listOf(item.name, item.quantity, item.unit, ingredientId).joinToString("｜")
                }
            return JSONObject()
                .put("fieldA", seed.base)
                .put("fieldB", text)
                .put("fieldC", seed.steps.joinToString("\n"))
                .put("fieldD", seed.glass)
                .put("fieldE", seed.garnish)
                .put("ingredients", rows)
                .put("alcoholic", seed.alcoholic)
                .put("alcoholClass", if (seed.alcoholic) "含酒精" else "无酒精")
                .put("style", seed.style)
                .put("flavor", seed.flavor)
                .put("imageCredit", photo?.author)
                .put("imageLicense", photo?.license)
                .put("imageLicenseUrl", photo?.licenseUrl)
                .put("imageSourceUrl", photo?.sourceUrl)
        }

        private fun stableId(value: String): String =
            UUID.nameUUIDFromBytes("$ID_NAMESPACE:$value".toByteArray(Charsets.UTF_8)).toString()

        private data class CocktailPhoto(
            val uri: String,
            val author: String,
            val license: String,
            val licenseUrl: String,
            val sourceUrl: String,
        )

        private data class IngredientSeed(
            val seedId: String,
            val name: String,
            val englishName: String,
            val unitCode: String,
            val description: String,
            val storageNotes: String,
        )

        private data class CocktailIngredient(
            val seedId: String,
            val name: String,
            val quantity: String,
            val unit: String,
        )

        private data class CocktailSeed(
            val seedId: String,
            val name: String,
            val englishName: String,
            val alcoholic: Boolean,
            val group: String,
            val style: String,
            val base: String,
            val description: String,
            val flavor: String,
            val glass: String,
            val garnish: String,
            val ingredients: List<CocktailIngredient>,
            val steps: List<String>,
        )

        private data class SeasonalMenuSeed(
            val seedId: String,
            val name: String,
            val englishName: String,
            val year: String,
            val season: String,
            val description: String,
            val cocktailIndexes: List<Int>,
            val prices: List<Int>,
        )

        private data class HistoricalMenuSeed(
            val seedId: String,
            val name: String,
            val year: String,
            val season: String,
            val sourceIndex: Int,
        )

        private companion object {
            const val SEED_KEY = "kitchen_studio_seed_version"
            const val SEED_VERSION = "studio-library-v1"
            const val PHOTO_SEED_KEY = "kitchen_studio_cocktail_photo_seed_version"
            const val PHOTO_SEED_VERSION = "bundled-cocktail-assets-v3"
            const val ID_NAMESPACE = "MISEBASE-KITCHEN-STUDIO-SEED"
            private val COCKTAIL_PHOTOS =
                mapOf(
                    "BVC-001" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-001.jpg",
                            "Geoff Peters",
                            "CC BY 2.0",
                            "https://creativecommons.org/licenses/by/2.0/",
                            "https://commons.wikimedia.org/wiki/File:Negroni_served_in_Vancouver_BC.jpg",
                        ),
                    "BVC-002" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-002.jpg",
                            "Edcross",
                            "Public domain",
                            "https://commons.wikimedia.org/wiki/Commons:Copyright_tags#Public_domain",
                            "https://commons.wikimedia.org/wiki/File:Oldfashioned-cocktail.png",
                        ),
                    "BVC-003" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-003.jpg",
                            "Hayford Peirce; derivative by Sigmundausfaller",
                            "Public domain",
                            "https://commons.wikimedia.org/wiki/Commons:Copyright_tags#Public_domain",
                            "https://commons.wikimedia.org/wiki/File:Dry_Martini-2.jpg",
                        ),
                    "BVC-004" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-004.jpg",
                            "Will Shenton",
                            "CC BY-SA 3.0",
                            "https://creativecommons.org/licenses/by-sa/3.0/",
                            "https://commons.wikimedia.org/wiki/File:Whiskey_Sour_Served_Up.jpg",
                        ),
                    "BVC-005" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-005.jpg",
                            "Mike Fleming",
                            "CC BY 2.0",
                            "https://creativecommons.org/licenses/by/2.0/",
                            "https://commons.wikimedia.org/wiki/File:Daiquiri,_Floridita_bar,_Havana,_Cuba.jpg",
                        ),
                    "BVC-006" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-006.jpg",
                            "Akke Monasso",
                            "CC BY-SA 3.0",
                            "https://creativecommons.org/licenses/by-sa/3.0/",
                            "https://commons.wikimedia.org/wiki/File:MargaritaReal.jpg",
                        ),
                    "BVC-007" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-007.jpg",
                            "El Nuevo Doge",
                            "CC0",
                            "https://creativecommons.org/publicdomain/zero/1.0/",
                            "https://commons.wikimedia.org/wiki/File:Mojito,_Mazatl%C3%A1n,_30_de_noviembre_de_2022.jpg",
                        ),
                    "BVC-008" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-008.jpg",
                            "Missvain",
                            "CC0",
                            "https://creativecommons.org/publicdomain/zero/1.0/",
                            "https://commons.wikimedia.org/wiki/File:Aperol_Spritz_-_July_2024_-_Sarah_Stierch.jpg",
                        ),
                    "BVC-009" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-009.jpg",
                            "Missvain",
                            "CC0",
                            "https://creativecommons.org/publicdomain/zero/1.0/",
                            "https://commons.wikimedia.org/wiki/File:Espresso_martini_-_November_2024_-_Sarah_Stierch.jpg",
                        ),
                    "BVC-010" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-010.jpg",
                            "garyjwood",
                            "CC BY-SA 2.0",
                            "https://creativecommons.org/licenses/by-sa/2.0/",
                            "https://commons.wikimedia.org/wiki/File:French_75.jpg",
                        ),
                    "BVC-011" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-011.jpg",
                            "Ryan Forsythe",
                            "CC BY-SA 2.0",
                            "https://creativecommons.org/licenses/by-sa/2.0/",
                            "https://commons.wikimedia.org/wiki/File:Canadia-style_Shirley_Temple.jpg",
                        ),
                    "BVC-012" to
                        CocktailPhoto(
                            "file:///android_asset/cocktail_seed/BVC-012.jpg",
                            "Aditijuneja2023",
                            "CC BY-SA 4.0",
                            "https://creativecommons.org/licenses/by-sa/4.0/",
                            "https://commons.wikimedia.org/wiki/File:Drinks_-_Virgin_Mojito,_Orange_Juice.jpg",
                        ),
                )

            val BEVERAGE_INGREDIENTS =
                listOf(
                    IngredientSeed("BVG-001", "伦敦干金酒", "London Dry Gin", "ml", "杜松子主导的蒸馏酒。", "按原厂标签储存，开封后密封避光。"),
                    IngredientSeed("BVG-002", "波本威士忌", "Bourbon Whiskey", "ml", "带有香草、焦糖与橡木风味的威士忌。", "密封避光，远离热源。"),
                    IngredientSeed("BVG-003", "白朗姆酒", "White Rum", "ml", "适用于清爽型调酒的甘蔗蒸馏酒。", "密封避光保存。"),
                    IngredientSeed("BVG-004", "龙舌兰银", "Blanco Tequila", "ml", "以蓝色龙舌兰为原料的蒸馏酒。", "密封避光保存。"),
                    IngredientSeed("BVG-005", "伏特加", "Vodka", "ml", "风味相对中性的蒸馏酒。", "密封避光保存。"),
                    IngredientSeed("BVG-006", "金巴利", "Campari", "ml", "苦味开胃酒。", "开封后按产品标签储存。"),
                    IngredientSeed("BVG-007", "甜味美思", "Sweet Vermouth", "ml", "加香葡萄酒，具有草本与甜香。", "开封后冷藏并按标签期限使用。"),
                    IngredientSeed("BVG-008", "干味美思", "Dry Vermouth", "ml", "干型加香葡萄酒。", "开封后冷藏并按标签期限使用。"),
                    IngredientSeed("BVG-009", "橙味利口酒", "Triple Sec", "ml", "橙皮风味利口酒。", "密封避光保存。"),
                    IngredientSeed("BVG-010", "阿佩罗", "Aperol", "ml", "低酒精苦甜开胃酒。", "开封后按产品标签储存。"),
                    IngredientSeed("BVG-011", "起泡葡萄酒", "Sparkling Wine", "ml", "用于气泡型调酒的起泡葡萄酒。", "未开封冷藏；开封后冷藏并尽快使用。"),
                    IngredientSeed("BVG-012", "咖啡利口酒", "Coffee Liqueur", "ml", "咖啡风味利口酒。", "密封避光保存。"),
                    IngredientSeed("BVG-013", "青柠汁", "Fresh Lime Juice", "ml", "鲜榨青柠汁。", "鲜榨后冷藏，按门店验证期限使用。"),
                    IngredientSeed("BVG-014", "柠檬汁", "Fresh Lemon Juice", "ml", "鲜榨柠檬汁。", "鲜榨后冷藏，按门店验证期限使用。"),
                    IngredientSeed("BVG-015", "糖浆", "Simple Syrup", "ml", "糖与水制成的甜味基底。", "密封冷藏，使用经验证的期限。"),
                    IngredientSeed("BVG-016", "苏打水", "Soda Water", "ml", "无糖碳酸水。", "未开封按标签储存，开封后冷藏。"),
                    IngredientSeed("BVG-017", "汤力水", "Tonic Water", "ml", "带有奎宁苦味的碳酸饮料。", "开封后冷藏并尽快使用。"),
                    IngredientSeed(
                        "BVG-018",
                        "姜汁啤酒（无酒精）",
                        "Non-alcoholic Ginger Beer",
                        "ml",
                        "无酒精姜味碳酸饮料，使用前核对标签。",
                        "按产品标签储存。",
                    ),
                    IngredientSeed("BVG-019", "蔓越莓汁", "Cranberry Juice", "ml", "酸甜型果汁。", "开封后冷藏并按标签期限使用。"),
                    IngredientSeed("BVG-020", "橙汁", "Orange Juice", "ml", "鲜榨或经确认的橙汁。", "鲜榨后冷藏，按门店验证期限使用。"),
                    IngredientSeed("BVG-021", "菠萝汁", "Pineapple Juice", "ml", "热带水果汁。", "开封后冷藏并按标签期限使用。"),
                    IngredientSeed("BVG-022", "薄荷", "Fresh Mint", "g", "用于香气与装饰的新鲜薄荷。", "冷藏保存，保持适当湿度并检查状态。"),
                    IngredientSeed("BVG-023", "浓缩咖啡", "Espresso", "ml", "现制浓缩咖啡。", "现制现用，避免长时间常温放置。"),
                    IngredientSeed("BVG-024", "葡萄柚汁", "Grapefruit Juice", "ml", "带有苦甜感的柑橘果汁。", "鲜榨后冷藏，按门店验证期限使用。"),
                )
            val COCKTAILS =
                listOf(
                    CocktailSeed(
                        "BVC-001",
                        "内格罗尼",
                        "Negroni",
                        true,
                        "经典搅拌酒",
                        "Stirred",
                        "金酒、苦味与甜味美思构成经典苦甜结构。",
                        "苦甜平衡，草本与柑橘香气。",
                        "苦甜 / 草本",
                        "Old Fashioned Glass · 大冰块",
                        "橙皮",
                        listOf(
                            CocktailIngredient("BVG-001", "伦敦干金酒", "30", "ml"),
                            CocktailIngredient("BVG-006", "金巴利", "30", "ml"),
                            CocktailIngredient("BVG-007", "甜味美思", "30", "ml"),
                        ),
                        listOf("将所有原料加入搅拌杯。", "加入冰块，搅拌至充分冷却。", "过滤至装有大冰块的杯中，挤压橙皮释放香气。"),
                    ),
                    CocktailSeed(
                        "BVC-002",
                        "古典鸡尾酒",
                        "Old Fashioned",
                        true,
                        "经典搅拌酒",
                        "Stirred",
                        "威士忌以糖与苦精风味构建。",
                        "酒体厚实，焦糖、香草与橡木风味。",
                        "醇厚 / 微甜",
                        "Old Fashioned Glass · 大冰块",
                        "橙皮",
                        listOf(
                            CocktailIngredient("BVG-002", "波本威士忌", "60", "ml"),
                            CocktailIngredient("BVG-015", "糖浆", "5", "ml"),
                        ),
                        listOf("将威士忌与糖浆加入搅拌杯。", "加入冰块搅拌至冷却并适度稀释。", "滤入装有大冰块的杯中，以橙皮装饰。"),
                    ),
                    CocktailSeed(
                        "BVC-003",
                        "干马天尼",
                        "Dry Martini",
                        true,
                        "经典搅拌酒",
                        "Stirred",
                        "金酒与干味美思的经典组合。",
                        "干爽、清晰，突出杜松子与草本香气。",
                        "干爽 / 草本",
                        "Martini Glass · 无冰",
                        "柠檬皮或橄榄",
                        listOf(
                            CocktailIngredient("BVG-001", "伦敦干金酒", "60", "ml"),
                            CocktailIngredient("BVG-008", "干味美思", "10", "ml"),
                        ),
                        listOf("将原料加入预冷搅拌杯。", "加入冰块搅拌至充分冷却。", "过滤入预冷马天尼杯，完成装饰。"),
                    ),
                    CocktailSeed(
                        "BVC-004",
                        "威士忌酸酒",
                        "Whiskey Sour",
                        true,
                        "酸味鸡尾酒",
                        "Shaken",
                        "威士忌、柠檬与糖浆构成酸甜平衡。",
                        "酸度明亮，酒体饱满。",
                        "酸甜 / 饱满",
                        "Rocks Glass · 冰块",
                        "柠檬片",
                        listOf(
                            CocktailIngredient("BVG-002", "波本威士忌", "50", "ml"),
                            CocktailIngredient("BVG-014", "柠檬汁", "25", "ml"),
                            CocktailIngredient("BVG-015", "糖浆", "20", "ml"),
                        ),
                        listOf("将原料加入雪克壶。", "加入冰块，摇和约10–15秒。", "双重过滤至装冰杯中并装饰。"),
                    ),
                    CocktailSeed(
                        "BVC-005",
                        "代基里",
                        "Daiquiri",
                        true,
                        "酸味鸡尾酒",
                        "Shaken",
                        "白朗姆、青柠与糖浆构成简洁酸味结构。",
                        "清爽、直接，酸甜平衡。",
                        "清爽 / 酸甜",
                        "Coupe Glass · 无冰",
                        "青柠皮",
                        listOf(
                            CocktailIngredient("BVG-003", "白朗姆酒", "60", "ml"),
                            CocktailIngredient("BVG-013", "青柠汁", "25", "ml"),
                            CocktailIngredient("BVG-015", "糖浆", "15", "ml"),
                        ),
                        listOf("将原料加入雪克壶。", "加入冰块摇和至充分冷却。", "双重过滤入预冷杯具。"),
                    ),
                    CocktailSeed(
                        "BVC-006",
                        "玛格丽特",
                        "Margarita",
                        true,
                        "酸味鸡尾酒",
                        "Shaken",
                        "龙舌兰、橙味利口酒与青柠构成经典结构。",
                        "柑橘明亮，酒体清晰。",
                        "酸爽 / 柑橘",
                        "Coupe Glass · 无冰",
                        "盐口杯缘与青柠",
                        listOf(
                            CocktailIngredient("BVG-004", "龙舌兰银", "50", "ml"),
                            CocktailIngredient("BVG-009", "橙味利口酒", "20", "ml"),
                            CocktailIngredient("BVG-013", "青柠汁", "25", "ml"),
                        ),
                        listOf("按需为杯口做盐边。", "将原料加入雪克壶并加冰摇和。", "双重过滤入杯，以青柠装饰。"),
                    ),
                    CocktailSeed(
                        "BVC-007",
                        "莫吉托",
                        "Mojito",
                        true,
                        "气泡长饮",
                        "Built",
                        "白朗姆、薄荷、青柠与苏打水。",
                        "清新薄荷香，气泡轻盈。",
                        "清爽 / 薄荷",
                        "Highball Glass · 碎冰",
                        "薄荷枝与青柠",
                        listOf(
                            CocktailIngredient("BVG-003", "白朗姆酒", "45", "ml"),
                            CocktailIngredient("BVG-013", "青柠汁", "20", "ml"),
                            CocktailIngredient("BVG-015", "糖浆", "15", "ml"),
                            CocktailIngredient("BVG-022", "薄荷", "5", "g"),
                            CocktailIngredient("BVG-016", "苏打水", "60", "ml"),
                        ),
                        listOf("轻压薄荷释放香气，不要过度捣碎。", "加入朗姆、青柠汁与糖浆。", "加碎冰并补苏打水，轻柔提拉混合。"),
                    ),
                    CocktailSeed(
                        "BVC-008",
                        "阿佩罗气泡",
                        "Aperol Spritz",
                        true,
                        "气泡长饮",
                        "Built",
                        "阿佩罗、起泡葡萄酒与苏打水。",
                        "轻盈气泡，橙皮与草本苦甜。",
                        "微苦 / 气泡",
                        "Wine Glass · 冰块",
                        "橙片",
                        listOf(
                            CocktailIngredient("BVG-010", "阿佩罗", "60", "ml"),
                            CocktailIngredient("BVG-011", "起泡葡萄酒", "90", "ml"),
                            CocktailIngredient("BVG-016", "苏打水", "30", "ml"),
                        ),
                        listOf("葡萄酒杯装满冰块。", "依次加入阿佩罗与起泡葡萄酒。", "补苏打水，轻柔搅拌并以橙片装饰。"),
                    ),
                    CocktailSeed(
                        "BVC-009",
                        "浓缩马天尼",
                        "Espresso Martini",
                        true,
                        "咖啡鸡尾酒",
                        "Shaken",
                        "伏特加、咖啡利口酒与浓缩咖啡。",
                        "咖啡香浓郁，口感干净。",
                        "咖啡 / 微甜",
                        "Martini Glass · 无冰",
                        "咖啡豆",
                        listOf(
                            CocktailIngredient("BVG-005", "伏特加", "40", "ml"),
                            CocktailIngredient("BVG-012", "咖啡利口酒", "20", "ml"),
                            CocktailIngredient("BVG-023", "浓缩咖啡", "30", "ml"),
                        ),
                        listOf("现制浓缩咖啡并稍作降温。", "所有原料加入雪克壶，加入冰块充分摇和。", "双重过滤入预冷杯具，顶部放置咖啡豆。"),
                    ),
                    CocktailSeed(
                        "BVC-010",
                        "法国75",
                        "French 75",
                        true,
                        "气泡长饮",
                        "Shaken",
                        "金酒、柠檬与起泡葡萄酒。",
                        "柑橘明亮，气泡细致。",
                        "清爽 / 气泡",
                        "Champagne Flute · 无冰",
                        "柠檬皮",
                        listOf(
                            CocktailIngredient("BVG-001", "伦敦干金酒", "30", "ml"),
                            CocktailIngredient("BVG-014", "柠檬汁", "15", "ml"),
                            CocktailIngredient("BVG-015", "糖浆", "10", "ml"),
                            CocktailIngredient("BVG-011", "起泡葡萄酒", "60", "ml"),
                        ),
                        listOf("金酒、柠檬汁与糖浆加冰摇和。", "过滤入香槟杯。", "补入起泡葡萄酒并轻柔提拉混合。"),
                    ),
                    CocktailSeed(
                        "BVC-011",
                        "蔓越莓青柠气泡",
                        "Cranberry Lime Fizz",
                        false,
                        "气泡与果饮",
                        "Built",
                        "蔓越莓、青柠与苏打水。",
                        "酸甜果香，气泡清爽。",
                        "酸甜 / 果香",
                        "Highball Glass · 冰块",
                        "青柠片",
                        listOf(
                            CocktailIngredient("BVG-019", "蔓越莓汁", "60", "ml"),
                            CocktailIngredient("BVG-013", "青柠汁", "15", "ml"),
                            CocktailIngredient("BVG-016", "苏打水", "90", "ml"),
                        ),
                        listOf("杯中加入冰块。", "加入蔓越莓汁与青柠汁。", "补苏打水，轻柔搅拌并装饰。"),
                    ),
                    CocktailSeed(
                        "BVC-012",
                        "热带无酒精特调",
                        "Tropical Nojito",
                        false,
                        "气泡与果饮",
                        "Built",
                        "菠萝、橙汁、薄荷与苏打水。",
                        "热带果香与薄荷清香，酸甜适中。",
                        "果香 / 清爽",
                        "Highball Glass · 碎冰",
                        "薄荷与橙片",
                        listOf(
                            CocktailIngredient("BVG-021", "菠萝汁", "60", "ml"),
                            CocktailIngredient("BVG-020", "橙汁", "30", "ml"),
                            CocktailIngredient("BVG-022", "薄荷", "5", "g"),
                            CocktailIngredient("BVG-016", "苏打水", "60", "ml"),
                        ),
                        listOf("杯中轻压薄荷释放香气。", "加入果汁与碎冰。", "补苏打水，轻柔混合并装饰。"),
                    ),
                )
            val SEASONAL_MENUS =
                listOf(
                    SeasonalMenuSeed(
                        "BVM-001",
                        "冬季经典酒单",
                        "Winter Classics",
                        "2026",
                        "冬季",
                        "以结构清晰的经典酒款构成冬季示例酒单。",
                        listOf(0, 1, 3),
                        listOf(58, 58, 52),
                    ),
                    SeasonalMenuSeed(
                        "BVM-002",
                        "冬日气泡酒单",
                        "Winter Fizz",
                        "2026",
                        "冬季",
                        "以气泡与柑橘风味构成的季节示例酒单。",
                        listOf(7, 9, 10),
                        listOf(62, 58, 38),
                    ),
                    SeasonalMenuSeed(
                        "BVM-003",
                        "冬季无酒精酒单",
                        "Winter Zero Proof",
                        "2026",
                        "冬季",
                        "无酒精气泡与果饮示例酒单。",
                        listOf(10, 11, 10),
                        listOf(32, 35, 32),
                    ),
                    SeasonalMenuSeed(
                        "BVM-004",
                        "春日花园酒单",
                        "Spring Garden",
                        "2027",
                        "春季",
                        "草本、柑橘与轻盈酒体的春季示例酒单。",
                        listOf(2, 4, 6),
                        listOf(58, 52, 48),
                    ),
                    SeasonalMenuSeed(
                        "BVM-005",
                        "春季清新酒单",
                        "Spring Refresh",
                        "2027",
                        "春季",
                        "适合春季的清爽酸味与气泡饮品。",
                        listOf(4, 5, 10),
                        listOf(52, 56, 38),
                    ),
                    SeasonalMenuSeed(
                        "BVM-006",
                        "春季零酒精酒单",
                        "Spring Zero Proof",
                        "2027",
                        "春季",
                        "以果汁、薄荷与气泡为主的无酒精示例酒单。",
                        listOf(10, 11, 10),
                        listOf(32, 35, 32),
                    ),
                    SeasonalMenuSeed(
                        "BVM-007",
                        "夏日长饮酒单",
                        "Summer Highballs",
                        "2027",
                        "夏季",
                        "以高球和清爽气泡结构为主的夏季示例酒单。",
                        listOf(6, 7, 9),
                        listOf(48, 62, 58),
                    ),
                    SeasonalMenuSeed(
                        "BVM-008",
                        "夏季柑橘酒单",
                        "Summer Citrus",
                        "2027",
                        "夏季",
                        "突出青柠、柠檬与橙香的夏季示例酒单。",
                        listOf(4, 5, 9),
                        listOf(52, 56, 58),
                    ),
                    SeasonalMenuSeed(
                        "BVM-009",
                        "夏季无酒精酒单",
                        "Summer Zero Proof",
                        "2027",
                        "夏季",
                        "适合夏季的无酒精果饮与气泡饮。",
                        listOf(10, 11, 10),
                        listOf(32, 35, 32),
                    ),
                    SeasonalMenuSeed(
                        "BVM-010",
                        "秋日醇香酒单",
                        "Autumn Spirit Forward",
                        "2027",
                        "秋季",
                        "以威士忌、苦甜与咖啡风味为主的秋季示例酒单。",
                        listOf(1, 0, 8),
                        listOf(58, 58, 56),
                    ),
                    SeasonalMenuSeed(
                        "BVM-011",
                        "秋季餐后酒单",
                        "Autumn After Dinner",
                        "2027",
                        "秋季",
                        "以醇厚与咖啡风味为主的餐后示例酒单。",
                        listOf(8, 1, 0),
                        listOf(56, 58, 58),
                    ),
                    SeasonalMenuSeed(
                        "BVM-012",
                        "秋季无酒精酒单",
                        "Autumn Zero Proof",
                        "2027",
                        "秋季",
                        "秋季无酒精饮品示例酒单。",
                        listOf(10, 11, 10),
                        listOf(32, 35, 32),
                    ),
                )
            val HISTORICAL_MENUS =
                listOf(
                    HistoricalMenuSeed("BVH-001", "2026冬季经典酒单（示例快照）", "2026", "冬季", 0),
                    HistoricalMenuSeed("BVH-002", "2026冬季气泡酒单（示例快照）", "2026", "冬季", 1),
                    HistoricalMenuSeed("BVH-003", "2026冬季无酒精酒单（示例快照）", "2026", "冬季", 2),
                    HistoricalMenuSeed("BVH-004", "2027春季花园酒单（示例快照）", "2027", "春季", 3),
                    HistoricalMenuSeed("BVH-005", "2027春季清新酒单（示例快照）", "2027", "春季", 4),
                    HistoricalMenuSeed("BVH-006", "2027春季零酒精酒单（示例快照）", "2027", "春季", 5),
                    HistoricalMenuSeed("BVH-007", "2027夏日长饮酒单（示例快照）", "2027", "夏季", 6),
                    HistoricalMenuSeed("BVH-008", "2027夏季柑橘酒单（示例快照）", "2027", "夏季", 7),
                    HistoricalMenuSeed("BVH-009", "2027夏季无酒精酒单（示例快照）", "2027", "夏季", 8),
                    HistoricalMenuSeed("BVH-010", "2027秋日醇香酒单（示例快照）", "2027", "秋季", 9),
                    HistoricalMenuSeed("BVH-011", "2027秋季餐后酒单（示例快照）", "2027", "秋季", 10),
                    HistoricalMenuSeed("BVH-012", "2027秋季无酒精酒单（示例快照）", "2027", "秋季", 11),
                )
        }
    }
