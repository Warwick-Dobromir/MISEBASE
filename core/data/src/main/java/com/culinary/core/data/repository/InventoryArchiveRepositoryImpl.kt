package com.culinary.core.data.repository

import com.culinary.core.common.Clock
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.DomainDetail
import com.culinary.core.common.ErrorCode
import com.culinary.core.common.IdGenerator
import com.culinary.core.common.Outcome
import com.culinary.core.data.mapper.InventoryArchiveMapper
import com.culinary.core.data.mapper.InventoryMapper
import com.culinary.core.data.mapper.StorageLocationMapper
import com.culinary.core.data.mapper.UnitMapper
import com.culinary.core.data.transaction.DbErrorMapper
import com.culinary.core.database.dao.AppMetadataDao
import com.culinary.core.database.dao.InventoryArchiveDao
import com.culinary.core.database.dao.InventoryArchiveProductDao
import com.culinary.core.database.dao.InventoryBatchDao
import com.culinary.core.database.dao.InventoryCapacityDao
import com.culinary.core.database.dao.InventoryIssueDao
import com.culinary.core.database.dao.InventoryLedgerDao
import com.culinary.core.database.dao.InventoryLifecycleDao
import com.culinary.core.database.dao.InventoryStocktakeDao
import com.culinary.core.database.dao.ProductDao
import com.culinary.core.database.dao.StorageLocationDao
import com.culinary.core.database.dao.TemporaryBarcodeDao
import com.culinary.core.database.dao.UnitDao
import com.culinary.core.database.entity.AppMetadataEntity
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
import com.culinary.core.database.entity.InventoryStocktakeEntity
import com.culinary.core.database.entity.InventoryStocktakeLineEntity
import com.culinary.core.database.model.BatchStatusDb
import com.culinary.core.database.model.EntityStatusDb
import com.culinary.core.database.model.FreezeActionDb
import com.culinary.core.database.model.IssueSlipStatusDb
import com.culinary.core.database.model.PrintJobStatusDb
import com.culinary.core.database.model.StocktakeStatusDb
import com.culinary.core.database.model.StorageLocationKindDb
import com.culinary.core.domain.model.ArchiveProductLink
import com.culinary.core.domain.model.CapacityCellSnapshot
import com.culinary.core.domain.model.CapacityCellSummary
import com.culinary.core.domain.model.CapacityUnitAllocator
import com.culinary.core.domain.model.ExpiryCapacityZone
import com.culinary.core.domain.model.FreezeRecord
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.model.InventoryArchive
import com.culinary.core.domain.model.InventoryBatchRecord
import com.culinary.core.domain.model.InventoryLedgerEntry
import com.culinary.core.domain.model.InventoryRules
import com.culinary.core.domain.model.IssueSlip
import com.culinary.core.domain.model.IssueType
import com.culinary.core.domain.model.LocationId
import com.culinary.core.domain.model.LocationTransferRecord
import com.culinary.core.domain.model.NewArchiveBatch
import com.culinary.core.domain.model.NewIssueSlip
import com.culinary.core.domain.model.NewStocktake
import com.culinary.core.domain.model.PrintJobRecord
import com.culinary.core.domain.model.PrintKind
import com.culinary.core.domain.model.PrintStatus
import com.culinary.core.domain.model.Stocktake
import com.culinary.core.domain.model.StorageLocation
import com.culinary.core.domain.repository.InventoryArchiveRepository
import com.culinary.core.domain.rule.common.NameText
import com.culinary.core.domain.transaction.TransactionRunner
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.abs
import com.culinary.core.domain.model.Unit as UnitModel

/**
 * 库存档案化 Repository 的 Room 实现（v9）。
 *
 * 数量变化仍然只经过 [appendLedger]：先查幂等键 → 校验余额/可用量 → 原子调整批次 →
 * 追加流水；调整失败不写流水，调用方须把失败视为"整笔未发生"。
 * 方法本身不开事务，事务边界由 Use Case 通过 `TransactionRunner` 控制。
 */
@Suppress("TooManyFunctions", "TooGenericExceptionCaught") // 端口方法多、错误边界统一映射
class InventoryArchiveRepositoryImpl
    @Inject
    constructor(
        private val archiveDao: InventoryArchiveDao,
        private val archiveProductDao: InventoryArchiveProductDao,
        private val batchDao: InventoryBatchDao,
        private val temporaryBarcodeDao: TemporaryBarcodeDao,
        private val capacityDao: InventoryCapacityDao,
        private val transactionRunner: TransactionRunner,
        private val ledgerDao: InventoryLedgerDao,
        private val lifecycleDao: InventoryLifecycleDao,
        private val issueDao: InventoryIssueDao,
        private val stocktakeDao: InventoryStocktakeDao,
        private val locationDao: StorageLocationDao,
        private val productDao: ProductDao,
        private val unitDao: UnitDao,
        private val metadataDao: AppMetadataDao,
        private val idGenerator: IdGenerator,
        private val clock: Clock,
    ) : InventoryArchiveRepository {
        private val batchLabelCodeRandom = SecureRandom()

        // ---- 档案 ----

        override suspend fun listArchives(): Outcome<List<InventoryArchive>> =
            read { archiveDao.listActive().map { toArchive(it) } }

        override suspend fun findArchive(id: String): Outcome<InventoryArchive?> =
            read { archiveDao.findById(id)?.let { toArchive(it) } }

        override suspend fun saveArchive(archive: InventoryArchive): Outcome<String> =
            transactionRunner.write {
                val now = clock.now().toEpochMilli()
                val existing = archiveDao.findById(archive.id)
                val normalizedName = NameText.normalize(archive.name)
                if (existing == null) {
                    archiveDao.insert(
                        InventoryArchiveMapper.toEntity(
                            archive = archive,
                            normalizedName = normalizedName,
                            createdAt = now,
                            updatedAt = now,
                            deletedAt = null,
                            revision = 1,
                        ),
                    )
                } else {
                    archiveDao.update(
                        InventoryArchiveMapper.toEntity(
                            archive = archive,
                            normalizedName = normalizedName,
                            createdAt = existing.createdAt,
                            updatedAt = now,
                            deletedAt = existing.deletedAt,
                            revision = existing.revision + 1,
                        ),
                    )
                }
                if (existing != null &&
                    kotlin.math.abs(existing.capacityUnitPerStockUnit - archive.capacityUnitPerStockUnit) > EPSILON
                ) {
                    batchDao.listByArchive(archive.id).forEach { batch ->
                        if (batch.quantityOnHand > EPSILON) {
                            releaseCapacity(batch, batch.quantityOnHand)
                            allocateCapacity(batch, batch.quantityOnHand)
                        }
                    }
                }
                archive.id
            }

        override suspend fun softDeleteArchive(
            id: String,
            at: Instant,
        ): Outcome<kotlin.Unit> =
            when (
                val result =
                    transactionRunner.write {
                        val existing = archiveDao.findById(id) ?: return@write false
                        // 在同一事务内校验库存、关闭档案、清除流水与批次，冻结库存同样计入。
                        if (batchDao.sumOnHand(id) > EPSILON) return@write false
                        val stamp = at.toEpochMilli()
                        archiveDao.update(
                            existing.copy(
                                status = EntityStatusDb.ARCHIVED,
                                deletedAt = stamp,
                                updatedAt = stamp,
                                revision = existing.revision + 1,
                            ),
                        )
                        ledgerDao.deleteByArchive(id)
                        batchDao.deleteCapacityAllocationsByArchive(id)
                        batchDao.deleteFreezeRecordsByArchive(id)
                        batchDao.deleteLocationTransfersByArchive(id)
                        batchDao.deleteReservationsByArchive(id)
                        batchDao.deleteStocktakeLinesByArchive(id)
                        batchDao.deleteByArchive(id)
                        true
                    }
            ) {
                is Outcome.Failure -> result
                is Outcome.Success ->
                    if (result.value) {
                        Outcome.success(kotlin.Unit)
                    } else {
                        val exists = archiveDao.findById(id) != null
                        if (exists) {
                            Outcome.failure(CulinaryError.Conflict(entity = "inventory_archive_has_stock"))
                        } else {
                            Outcome.failure(CulinaryError.NotFound(entity = "inventory_archive", id = id))
                        }
                    }
            }

        override suspend fun findArchiveForSauce(sauceId: String): Outcome<InventoryArchive?> =
            guard {
                val archives = archiveDao.listBySauce(sauceId)
                when (archives.size) {
                    0 -> Outcome.success(null)
                    1 -> Outcome.success(toArchive(archives.single()))
                    else ->
                        Outcome.failure(
                            CulinaryError.Validation(
                                field = "archive",
                                rule = "该酱汁关联了多个库存档案，必须先明确指定出库档案，不能自动选择",
                            ),
                        )
                }
            }

        override suspend fun archiveLinks(archiveId: String): Outcome<List<ArchiveProductLink>> =
            read {
                archiveProductDao.listByArchive(archiveId).mapNotNull { link ->
                    val product = productDao.findById(link.productId) ?: return@mapNotNull null
                    val stockUnit = loadUnit(product.stockUnitId) ?: unitNotFound(product.stockUnitId)
                    val contentUnit = loadUnit(product.contentUnitId) ?: unitNotFound(product.contentUnitId)
                    InventoryArchiveMapper.toDomain(link, product, stockUnit, contentUnit)
                }
            }

        override suspend fun linkProduct(
            archiveId: String,
            productId: String,
            conversionRatio: Double,
            isDefault: Boolean,
        ): Outcome<Unit> =
            guard {
                if (!conversionRatio.isFinite() || conversionRatio <= 0.0) {
                    return@guard Outcome.failure(
                        CulinaryError.Validation(field = "conversionRatio", rule = "must be finite and > 0"),
                    )
                }
                val archive =
                    archiveDao.findById(archiveId)
                        ?: return@guard Outcome.failure(
                            CulinaryError.NotFound(entity = "inventory_archive", id = archiveId),
                        )
                productDao.findById(productId)
                    ?: return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "product", id = productId),
                    )
                val existing = archiveProductDao.findByProduct(productId)
                when {
                    existing == null ->
                        archiveProductDao.insert(
                            InventoryArchiveProductEntity(
                                id = idGenerator.newId(),
                                archiveId = archive.id,
                                productId = productId,
                                conversionRatio = conversionRatio,
                                isDefault = isDefault,
                                createdAt = clock.now().toEpochMilli(),
                            ),
                        )

                    existing.archiveId == archiveId ->
                        archiveProductDao.update(
                            existing.copy(conversionRatio = conversionRatio, isDefault = isDefault),
                        )

                    // 测试版约束：一个商品只归属一个档案，换绑必须先解绑。
                    else ->
                        return@guard Outcome.failure(
                            CulinaryError.Conflict(entity = "inventory_archive_product"),
                        )
                }
                Outcome.success(Unit)
            }

        override suspend fun unlinkProduct(
            archiveId: String,
            productId: String,
        ): Outcome<Unit> = read { archiveProductDao.delete(archiveId, productId) }

        override suspend fun archiveForProduct(productId: String): Outcome<String?> =
            read { archiveProductDao.findByProduct(productId)?.archiveId }

        override suspend fun archiveForIngredient(ingredientId: IngredientId): Outcome<String?> =
            guard {
                val archiveIds = archiveProductDao.listArchiveIdsByIngredient(ingredientId.value)
                when (archiveIds.size) {
                    0 -> Outcome.success(null)
                    1 -> Outcome.success(archiveIds.single())
                    else ->
                        Outcome.failure(
                            CulinaryError.Validation(
                                field = "archive",
                                rule = "该食材关联了多个库存档案，必须先明确指定出库档案，不能自动选择",
                            ),
                        )
                }
            }

        // ---- 批次 ----

        override suspend fun listBatches(archiveId: String): Outcome<List<InventoryBatchRecord>> =
            read { toBatchRecords(batchDao.listByArchive(archiveId)) }

        override suspend fun listAllBatchHistory(): Outcome<List<InventoryBatchRecord>> =
            read { toBatchRecords(batchDao.listAllHistory()) }

        override suspend fun listLiveBatches(): Outcome<List<InventoryBatchRecord>> =
            read { toBatchRecords(batchDao.listLive()) }

        override suspend fun findBatch(batchId: String): Outcome<InventoryBatchRecord?> =
            read {
                batchDao
                    .findById(batchId)
                    ?.takeIf { it.archiveId != null }
                    ?.let { toBatchRecords(listOf(it)).first() }
            }

        override suspend fun listFifoBatches(archiveId: String): Outcome<List<InventoryBatchRecord>> =
            read { toBatchRecords(batchDao.listFifoAvailable(archiveId)) }

        override suspend fun listRecycledBatches(): Outcome<List<InventoryBatchRecord>> =
            read { toBatchRecords(batchDao.listRecycled()) }

        override suspend fun listTemporaryBatches(): Outcome<List<InventoryBatchRecord>> =
            read { toBatchRecords(batchDao.listTemporary()) }

        override suspend fun countBatches(archiveId: String): Outcome<Int> = read { batchDao.countByArchive(archiveId) }

        override suspend fun createBatch(batch: NewArchiveBatch): Outcome<String> =
            read {
                val now = clock.now().toEpochMilli()
                val id = idGenerator.newId()
                val batchLabelCode = generateBatchLabelCode()
                batchDao.insert(
                    InventoryBatchEntity(
                        id = id,
                        productId = batch.productId,
                        archiveId = batch.archiveId,
                        locationId = batch.locationId.value,
                        batchCode = batch.batchCode,
                        batchLabelCode = batchLabelCode,
                        receivedAt = batch.receivedAt.toEpochMilli(),
                        productionDate = batch.productionDate?.toString(),
                        expiryDate = batch.expiresOn?.toString(),
                        quantityOnHand = 0.0,
                        quantityReserved = 0.0,
                        stockUnitId = batch.stockUnit.id.value,
                        status = BatchStatusDb.ACTIVE,
                        isTemporary = batch.isTemporary,
                        temporarySince = if (batch.isTemporary) now else null,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                id
            }

        /**
         * 生成永久批次码。供应商批号与商品原生条码均不参与复用；
         * 唯一索引作为并发场景下的最终约束。
         */
        private suspend fun generateBatchLabelCode(): String {
            repeat(BATCH_LABEL_CODE_ATTEMPTS) {
                val candidate =
                    buildString(BATCH_LABEL_CODE_LENGTH) {
                        repeat(BATCH_LABEL_CODE_LENGTH) {
                            append(BATCH_LABEL_ALPHABET[batchLabelCodeRandom.nextInt(BATCH_LABEL_ALPHABET.length)])
                        }
                    }
                if (
                    batchDao.findByBatchLabelCode(candidate) == null &&
                    archiveDao.findAnyByBarcode(candidate) == null &&
                    temporaryBarcodeDao.findByBarcode(candidate) == null &&
                    temporaryBarcodeDao.findHistoricalBarcode(candidate) == null
                ) {
                    return candidate
                }
            }
            throw IllegalStateException("暂时无法生成唯一批次编码，请重试。")
        }

        // ---- 流水 ----

        override suspend fun appendLedger(entry: InventoryLedgerEntry): Outcome<Boolean> = applyLedger(entry)

        override suspend fun findLedgerByIdempotencyKey(key: String): Outcome<InventoryLedgerEntry?> =
            read { ledgerDao.findByIdempotencyKey(key)?.let { toLedger(it) } }

        override suspend fun ledgerForArchive(archiveId: String): Outcome<List<InventoryLedgerEntry>> =
            read { ledgerDao.listByArchive(archiveId).map { toLedger(it) } }

        override suspend fun ledgerForBatch(batchId: String): Outcome<List<InventoryLedgerEntry>> =
            read { ledgerDao.listByBatch(batchId).map { toLedger(it) } }

        override suspend fun recentLedger(limit: Int): Outcome<List<InventoryLedgerEntry>> =
            read { ledgerDao.listRecent(limit).map { toLedger(it) } }

        override suspend fun findLedger(id: String): Outcome<InventoryLedgerEntry?> =
            read { ledgerDao.findById(id)?.let { toLedger(it) } }

        override suspend fun ledgerByReference(
            refType: String,
            refId: String,
        ): Outcome<List<InventoryLedgerEntry>> = read { ledgerDao.listByReference(refType, refId).map { toLedger(it) } }

        // ---- 冻结 / 解冻 / 转移 ----

        override suspend fun freezeBatch(
            batchId: String,
            reason: String,
            operator: String?,
            at: Instant,
        ): Outcome<Unit> =
            guard {
                when (val batch = requireArchiveBatch(batchId)) {
                    is Outcome.Failure -> return@guard batch
                    is Outcome.Success -> Unit
                }
                val stamp = at.toEpochMilli()
                val rows = batchDao.freeze(batchId, stamp, reason)
                if (rows != 1) {
                    return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_batch", id = batchId),
                    )
                }
                lifecycleDao.insertFreezeRecord(
                    InventoryFreezeRecordEntity(
                        id = idGenerator.newId(),
                        batchId = batchId,
                        action = FreezeActionDb.FREEZE,
                        reason = reason,
                        operator = operator,
                        occurredAt = stamp,
                    ),
                )
                Outcome.success(Unit)
            }

        override suspend fun unfreezeBatch(
            batchId: String,
            reason: String,
            operator: String?,
            at: Instant,
        ): Outcome<Unit> =
            guard {
                when (val batch = requireArchiveBatch(batchId)) {
                    is Outcome.Failure -> return@guard batch
                    is Outcome.Success -> Unit
                }
                val stamp = at.toEpochMilli()
                val rows = batchDao.unfreeze(batchId, stamp)
                if (rows != 1) {
                    return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_batch", id = batchId),
                    )
                }
                lifecycleDao.insertFreezeRecord(
                    InventoryFreezeRecordEntity(
                        id = idGenerator.newId(),
                        batchId = batchId,
                        action = FreezeActionDb.UNFREEZE,
                        reason = reason,
                        operator = operator,
                        occurredAt = stamp,
                    ),
                )
                Outcome.success(Unit)
            }

        override suspend fun freezeRecords(batchId: String): Outcome<List<FreezeRecord>> =
            read { lifecycleDao.freezeRecords(batchId).map { InventoryArchiveMapper.toDomain(it) } }

        override suspend fun transferBatch(
            batchId: String,
            toLocationId: String,
            note: String?,
            at: Instant,
        ): Outcome<Unit> {
            val batch =
                when (val result = requireArchiveBatch(batchId)) {
                    is Outcome.Failure -> return result
                    is Outcome.Success -> result.value
                }
            val stamp = at.toEpochMilli()
            if (batch.quantityOnHand > EPSILON) releaseCapacity(batch, batch.quantityOnHand)
            check(batchDao.updateLocation(batchId, toLocationId, stamp) == 1) {
                "batch location changed concurrently"
            }
            if (batch.quantityOnHand > EPSILON) {
                allocateCapacity(batch.copy(locationId = toLocationId), batch.quantityOnHand)
            }
            lifecycleDao.insertTransfer(
                InventoryLocationTransferEntity(
                    id = idGenerator.newId(),
                    batchId = batchId,
                    fromLocationId = batch.locationId,
                    toLocationId = toLocationId,
                    quantity = batch.quantityOnHand,
                    note = note,
                    occurredAt = stamp,
                ),
            )
            return Outcome.success(Unit)
        }

        override suspend fun transfers(batchId: String): Outcome<List<LocationTransferRecord>> =
            read {
                lifecycleDao.transfers(batchId).map { transfer ->
                    InventoryArchiveMapper.toDomain(
                        entity = transfer,
                        fromLocationName = locationDao.findById(transfer.fromLocationId)?.name,
                        toLocationName = locationDao.findById(transfer.toLocationId)?.name,
                    )
                }
            }

        override suspend fun restoreBatch(
            batchId: String,
            at: Instant,
        ): Outcome<Unit> =
            guard {
                when (val batch = requireArchiveBatch(batchId)) {
                    is Outcome.Failure -> return@guard batch
                    is Outcome.Success -> Unit
                }
                val rows = batchDao.restore(batchId, at.toEpochMilli())
                if (rows != 1) {
                    return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_batch", id = batchId),
                    )
                }
                Outcome.success(Unit)
            }

        override suspend fun purgeBatch(
            batchId: String,
            at: Instant,
        ): Outcome<Unit> =
            guard {
                when (val batch = requireArchiveBatch(batchId)) {
                    is Outcome.Failure -> return@guard batch
                    is Outcome.Success -> Unit
                }
                val rows = batchDao.updateStatus(batchId, BatchStatusDb.DISCARDED, at.toEpochMilli())
                if (rows != 1) {
                    return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_batch", id = batchId),
                    )
                }
                Outcome.success(Unit)
            }

        override suspend fun markTemporary(
            batchId: String,
            temporary: Boolean,
            at: Instant,
        ): Outcome<Unit> =
            guard {
                when (val batch = requireArchiveBatch(batchId)) {
                    is Outcome.Failure -> return@guard batch
                    is Outcome.Success -> Unit
                }
                val stamp = at.toEpochMilli()
                val rows =
                    batchDao.setTemporary(
                        id = batchId,
                        temporary = temporary,
                        since = if (temporary) stamp else null,
                        at = stamp,
                    )
                if (rows != 1) {
                    return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_batch", id = batchId),
                    )
                }
                Outcome.success(Unit)
            }

        // ---- 出库单 ----

        override suspend fun saveIssueSlip(slip: NewIssueSlip): Outcome<IssueSlip> =
            guard {
                val existing = issueDao.findByKey(slip.idempotencyKey)
                if (existing != null) {
                    return@guard Outcome.success(slipOf(existing))
                }
                val id = idGenerator.newId()
                val entity =
                    InventoryIssueSlipEntity(
                        id = id,
                        slipNo = slip.slipNo,
                        type = InventoryArchiveMapper.toDb(slip.type),
                        status = IssueSlipStatusDb.CONFIRMED,
                        recipeVersionId = slip.recipeVersionId,
                        recipeName = slip.recipeName,
                        totalLines = slip.lines.size,
                        idempotencyKey = slip.idempotencyKey,
                        note = slip.note,
                        operator = slip.operator,
                        occurredAt = slip.occurredAt.toEpochMilli(),
                    )
                issueDao.insertSlip(entity)
                val lines =
                    slip.lines.sortedBy { it.lineNo }.map { line ->
                        InventoryIssueSlipLineEntity(
                            id = idGenerator.newId(),
                            slipId = id,
                            lineNo = line.lineNo,
                            archiveId = line.archiveId,
                            archiveName = line.archiveName,
                            batchId = line.batchId,
                            batchCode = line.batchCode,
                            locationId = line.locationId.value,
                            locationName = line.locationName,
                            quantity = line.quantity,
                            unitId = line.unitId,
                            unitSymbol = line.unitSymbol,
                            enteredQuantity = line.enteredQuantity,
                            enteredUnitId = line.enteredUnitId,
                            enteredUnitSymbol = line.enteredUnitSymbol,
                            role = InventoryArchiveMapper.toRoleString(line.role),
                        )
                    }
                if (lines.isNotEmpty()) {
                    issueDao.insertLines(lines)
                }
                Outcome.success(InventoryArchiveMapper.toDomain(entity, lines))
            }

        override suspend fun findIssueSlipByKey(key: String): Outcome<IssueSlip?> =
            read { issueDao.findByKey(key)?.let { slipOf(it) } }

        override suspend fun findIssueSlip(id: String): Outcome<IssueSlip?> =
            read { issueDao.findSlip(id)?.let { slipOf(it) } }

        override suspend fun recentIssueSlips(limit: Int): Outcome<List<IssueSlip>> =
            read { issueDao.recentSlips(limit).map { slipOf(it) } }

        override suspend fun issueTypeCounts(): Outcome<Map<IssueType, Int>> =
            read {
                issueDao.countsByType().associate { row ->
                    InventoryArchiveMapper.toDomain(row.type) to row.count
                }
            }

        // ---- 打印任务 ----

        override suspend fun createPrintJob(
            kind: PrintKind,
            refType: String,
            refId: String,
            paperWidthMm: Int,
            at: Instant,
        ): Outcome<PrintJobRecord> =
            read {
                val stamp = at.toEpochMilli()
                val entity =
                    InventoryPrintJobEntity(
                        id = idGenerator.newId(),
                        kind = InventoryArchiveMapper.toDb(kind),
                        refType = refType,
                        refId = refId,
                        status = PrintJobStatusDb.PENDING,
                        attempts = 0,
                        reprintCount = 0,
                        lastError = null,
                        paperWidthMm = paperWidthMm,
                        createdAt = stamp,
                        updatedAt = stamp,
                        printedAt = null,
                    )
                issueDao.insertPrintJob(entity)
                InventoryArchiveMapper.toDomain(entity)
            }

        override suspend fun updatePrintJob(
            id: String,
            status: PrintStatus,
            lastError: String?,
            at: Instant,
            countReprint: Boolean,
        ): Outcome<PrintJobRecord> =
            guard {
                val existing =
                    issueDao.findPrintJob(id)
                        ?: return@guard Outcome.failure(
                            CulinaryError.NotFound(entity = "inventory_print_job", id = id),
                        )
                val stamp = at.toEpochMilli()
                val entity =
                    existing.copy(
                        status = InventoryArchiveMapper.toDb(status),
                        lastError = lastError,
                        attempts = existing.attempts + 1,
                        reprintCount = existing.reprintCount + if (countReprint) 1 else 0,
                        updatedAt = stamp,
                        printedAt = if (status == PrintStatus.PRINTED) stamp else existing.printedAt,
                    )
                issueDao.updatePrintJob(entity)
                Outcome.success(InventoryArchiveMapper.toDomain(entity))
            }

        override suspend fun latestPrintJob(
            refType: String,
            refId: String,
        ): Outcome<PrintJobRecord?> =
            read { issueDao.latestPrintJob(refType, refId)?.let { InventoryArchiveMapper.toDomain(it) } }

        override suspend fun printJob(id: String): Outcome<PrintJobRecord?> =
            read { issueDao.findPrintJob(id)?.let { InventoryArchiveMapper.toDomain(it) } }

        override suspend fun recentPrintJobs(limit: Int): Outcome<List<PrintJobRecord>> =
            read { issueDao.recentPrintJobs(limit).map { InventoryArchiveMapper.toDomain(it) } }

        // ---- 盘点 ----

        override suspend fun createStocktake(session: NewStocktake): Outcome<Stocktake> =
            read {
                val id = idGenerator.newId()
                val lines =
                    session.lines.sortedBy { it.lineNo }.map { line ->
                        InventoryStocktakeLineEntity(
                            id = idGenerator.newId(),
                            stocktakeId = id,
                            lineNo = line.lineNo,
                            archiveId = line.archiveId,
                            archiveName = line.archiveName,
                            batchId = line.batchId,
                            batchCode = line.batchCode,
                            locationName = line.locationName,
                            bookQty = line.bookQty,
                            countedQty = line.bookQty,
                            unitId = line.unitId,
                            unitSymbol = line.unitSymbol,
                            frozen = line.frozen,
                        )
                    }
                val entity =
                    InventoryStocktakeEntity(
                        id = id,
                        scopeType = InventoryArchiveMapper.toDb(session.scope),
                        scopeRef = session.scopeRef,
                        scopeLabel = session.scopeLabel,
                        status = StocktakeStatusDb.DRAFT,
                        note = session.note,
                        lineCount = lines.size,
                        diffCount = lines.count { abs(it.countedQty - it.bookQty) > EPSILON },
                        createdAt = session.createdAt.toEpochMilli(),
                        confirmedAt = null,
                    )
                stocktakeDao.insertStocktake(entity)
                if (lines.isNotEmpty()) {
                    stocktakeDao.insertLines(lines)
                }
                InventoryArchiveMapper.toDomain(entity, lines)
            }

        override suspend fun findStocktake(id: String): Outcome<Stocktake?> =
            read { stocktakeDao.findStocktake(id)?.let { stocktakeOf(it) } }

        override suspend fun recentStocktakes(limit: Int): Outcome<List<Stocktake>> =
            read { stocktakeDao.recentStocktakes(limit).map { stocktakeOf(it) } }

        override suspend fun updateStocktakeCounted(
            stocktakeId: String,
            lineId: String,
            countedQty: Double,
        ): Outcome<Stocktake> =
            guard {
                val entity =
                    stocktakeDao.findStocktake(stocktakeId)
                        ?: return@guard Outcome.failure(
                            CulinaryError.NotFound(entity = "inventory_stocktake", id = stocktakeId),
                        )
                val lines = stocktakeDao.linesOf(stocktakeId)
                if (lines.none { it.id == lineId }) {
                    return@guard Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_stocktake_line", id = lineId),
                    )
                }
                stocktakeDao.updateCounted(lineId, countedQty)
                val updatedLines = lines.map { if (it.id == lineId) it.copy(countedQty = countedQty) else it }
                val updated =
                    entity.copy(
                        diffCount = updatedLines.count { abs(it.countedQty - it.bookQty) > EPSILON },
                    )
                stocktakeDao.updateStocktake(updated)
                Outcome.success(InventoryArchiveMapper.toDomain(updated, updatedLines))
            }

        override suspend fun confirmStocktake(
            id: String,
            at: Instant,
        ): Outcome<Stocktake> =
            guard {
                val entity =
                    stocktakeDao.findStocktake(id)
                        ?: return@guard Outcome.failure(
                            CulinaryError.NotFound(entity = "inventory_stocktake", id = id),
                        )
                val lines = stocktakeDao.linesOf(id)
                if (entity.status == StocktakeStatusDb.CONFIRMED) {
                    return@guard Outcome.success(InventoryArchiveMapper.toDomain(entity, lines))
                }
                val updated =
                    entity.copy(status = StocktakeStatusDb.CONFIRMED, confirmedAt = at.toEpochMilli())
                stocktakeDao.updateStocktake(updated)
                Outcome.success(InventoryArchiveMapper.toDomain(updated, lines))
            }

        // ---- 库位 ----

        override suspend fun listLocations(): Outcome<List<StorageLocation>> =
            read { locationDao.listActive().map { StorageLocationMapper.toDomain(it) } }

        override suspend fun saveLocation(
            location: StorageLocation,
            kind: String?,
            sortOrder: Int,
        ): Outcome<LocationId> =
            read {
                val now = clock.now().toEpochMilli()
                val existing = locationDao.findById(location.id.value)
                val entity =
                    StorageLocationMapper
                        .toEntity(
                            location = location,
                            normalizedName = NameText.normalize(location.name),
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now,
                        ).copy(
                            kind = toLocationKind(kind),
                            sortOrder = sortOrder.coerceAtLeast(0),
                            notes = existing?.notes,
                            iconKey = location.iconKey,
                            revision = (existing?.revision ?: 0) + 1,
                        )
                if (existing == null) {
                    locationDao.insert(entity)
                } else {
                    locationDao.update(entity)
                }
                location.id
            }

        override suspend fun batchCountAtLocation(locationId: String): Outcome<Int> =
            read { batchDao.countAtLocation(locationId) }

        override suspend fun getLocationCapacityLimit(locationId: String): Outcome<Double> =
            read {
                if (locationDao.findById(locationId) == null) {
                    throw NoSuchElementException("storage location not found: $locationId")
                }
                metadataDao
                    .find(capacityLimitKey(locationId))
                    ?.value
                    ?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it > 0.0 } ?: DEFAULT_CELL_CAPACITY_CU
            }

        override suspend fun setLocationCapacityLimit(
            locationId: String,
            capacityCu: Double,
        ): Outcome<Unit> {
            if (!capacityCu.isFinite() || capacityCu <= 0.0) {
                return Outcome.failure(CulinaryError.Validation("capacityCu", "must be finite and positive"))
            }
            if (locationDao.findById(locationId) == null) {
                return Outcome.failure(CulinaryError.NotFound("storage_location", locationId))
            }
            return transactionRunner.write {
                check(
                    locationDao.findById(locationId) != null,
                ) { "storage location disappeared during capacity update" }
                val stamp = clock.now().toEpochMilli()
                writeMetadata(capacityLimitKey(locationId), capacityCu.toString(), stamp)
                // Lowering the template never silently shrinks a currently occupied cell.
                capacityDao.allCells().filter { it.baseLocationId == locationId }.forEach { cell ->
                    capacityDao.updateCapacityIfFits(cell.id, capacityCu, stamp)
                }
                Unit
            }
        }

        override suspend fun recalculateInventoryCapacity(): Outcome<Unit> =
            transactionRunner.write {
                capacityDao.deleteAllAllocations()
                capacityDao.deleteAllCells()
                batchDao.listLive().forEach { batch ->
                    if (batch.quantityOnHand > EPSILON &&
                        batch.archiveId != null
                    ) {
                        allocateCapacity(batch, batch.quantityOnHand)
                    }
                }
                Unit
            }

        override suspend fun listCapacityCells(): Outcome<List<CapacityCellSummary>> =
            transactionRunner.write {
                refreshExpiryCapacityZones()
                capacityDao.allCells().mapNotNull { cell ->
                    val location = locationDao.findById(cell.baseLocationId) ?: return@mapNotNull null
                    val configured =
                        metadataDao
                            .find(capacityLimitKey(cell.baseLocationId))
                            ?.value
                            ?.toDoubleOrNull()
                            ?.takeIf { it.isFinite() && it > 0.0 }
                            ?: DEFAULT_CELL_CAPACITY_CU
                    // Once an over-capacity cell falls back under the new template, apply the
                    // configured limit. Until then its previous limit remains visible.
                    val effectiveCapacity =
                        if (cell.occupiedCu <= configured) {
                            capacityDao.updateCapacityIfFits(cell.id, configured, clock.now().toEpochMilli())
                            configured
                        } else {
                            cell.capacityCu
                        }
                    CapacityCellSummary(
                        id = cell.id,
                        baseLocationId = LocationId(cell.baseLocationId),
                        baseLocationName = location.name,
                        expiryZone =
                            ExpiryCapacityZone.entries.firstOrNull { it.name == cell.expiryZone }
                                ?: ExpiryCapacityZone.UNCLASSIFIED,
                        sequence = cell.sequence,
                        capacityCu = BigDecimal(effectiveCapacity.toString()),
                        occupiedCu = BigDecimal(cell.occupiedCu.toString()),
                        configuredCapacityCu = BigDecimal(configured.toString()),
                    )
                }
            }

        private suspend fun refreshExpiryCapacityZones() {
            batchDao.listLive().forEach { batch ->
                if (batch.quantityOnHand <= EPSILON || batch.archiveId == null) return@forEach
                val expected = expiryZone(batch).name
                val current = capacityDao.allocationsForBatch(batch.id)
                val actualZones = current.mapNotNull { capacityDao.findCell(it.cellId)?.expiryZone }.distinct()
                if (current.isNotEmpty() && (actualZones.size != 1 || actualZones.singleOrNull() != expected)) {
                    releaseCapacity(batch, batch.quantityOnHand)
                    allocateCapacity(batch, batch.quantityOnHand)
                } else if (current.isEmpty()) {
                    allocateCapacity(batch, batch.quantityOnHand)
                }
            }
        }

        private fun capacityLimitKey(locationId: String): String = "inventory.capacity.location.$locationId.limit_cu"

        // ---- 规则 ----

        override suspend fun readRules(): InventoryRules =
            try {
                val defaults = InventoryRules()
                val remindDays = readInt(KEY_TEMPORARY_REMIND_DAYS, defaults.temporaryRemindDays).coerceIn(1, 3650)
                val pendingDays =
                    readInt(KEY_TEMPORARY_PENDING_DAYS, defaults.temporaryPendingDays)
                        .coerceIn(1, 3650)
                        .coerceAtLeast(remindDays)
                val retentionDays =
                    readInt(KEY_RECYCLE_RETENTION_DAYS, defaults.recycleRetentionDays).coerceIn(1, 3650)
                InventoryRules(
                    fifo = readBoolean(KEY_FIFO, defaults.fifo),
                    temporaryRemindDays = remindDays,
                    temporaryPendingDays = pendingDays,
                    recycleRetentionDays = retentionDays,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 读取/解析失败一律回默认值：规则只影响提醒阈值，不能阻断库存页。
                InventoryRules()
            }

        override suspend fun writeRules(rules: InventoryRules): Outcome<Unit> =
            read {
                val now = clock.now().toEpochMilli()
                writeMetadata(KEY_TEMPORARY_REMIND_DAYS, rules.temporaryRemindDays.toString(), now)
                writeMetadata(KEY_TEMPORARY_PENDING_DAYS, rules.temporaryPendingDays.toString(), now)
                writeMetadata(KEY_RECYCLE_RETENTION_DAYS, rules.recycleRetentionDays.toString(), now)
                writeMetadata(KEY_FIFO, rules.fifo.toString(), now)
                Unit
            }

        // ---- 内部实现 ----

        /**
         * 追加流水：查幂等键 → 校验余额与可用量 → 原子调整批次 → 写流水。
         *
         * 返回 `false` 只表示幂等键已存在；任何一步失败都不写流水，调用方按整笔失败处理。
         */
        @Suppress("ReturnCount") // 余额/预留/并发三类守卫必须显式失败，合并会掩盖原因
        private fun normalizeStockAmount(value: Double): Double {
            if (!value.isFinite()) return value
            val rounded = BigDecimal.valueOf(value).setScale(STOCK_AMOUNT_SCALE, java.math.RoundingMode.HALF_UP)
            return if (rounded.abs() <= STOCK_ZERO_EPSILON) 0.0 else rounded.stripTrailingZeros().toDouble()
        }

        private suspend fun applyLedger(entry: InventoryLedgerEntry): Outcome<Boolean> {
            if (ledgerDao.findByIdempotencyKey(entry.idempotencyKey) != null) {
                return Outcome.success(false)
            }
            val batch =
                batchDao.findById(entry.batchId.value)
                    ?: return Outcome.failure(
                        CulinaryError.NotFound(entity = "inventory_batch", id = entry.batchId.value),
                    )
            // Normalize every persisted balance so repeated package/content-unit issues
            // cannot accumulate binary floating-point residue in the stock ledger.
            val archiveId =
                batch.archiveId
                    ?: return Outcome.failure(
                        CulinaryError.Validation(
                            field = "batchId",
                            rule = "库存档案流水不能修改未关联档案的旧商品批次",
                        ),
                    )
            val archive =
                archiveDao.findById(archiveId)
                    ?: return Outcome.failure(CulinaryError.NotFound("inventory_archive", archiveId))
            val issueUnitId = archive.issueUnitId
            val issueFactor = archive.issueUnitsPerStockUnit.takeIf { issueUnitId != null }
            if (issueUnitId != null &&
                (
                    issueFactor == null ||
                        !issueFactor.isFinite() ||
                        issueFactor <= 0.0 ||
                        unitDao.findById(issueUnitId)?.symbol.isNullOrBlank()
                )
            ) {
                return Outcome.failure(
                    CulinaryError.Validation(
                        field = "issueUnitsPerStockUnit",
                        rule = "三级档案缺少有效的领用单位或换算比例，禁止执行库存变更",
                    ),
                )
            }
            val newOnHand: Double
            val newReserved: Double
            val operationQuantity = entry.operationQuantity
            val operationUnitSymbol = entry.operationUnitSymbol
            if ((operationQuantity == null) != operationUnitSymbol.isNullOrBlank() ||
                operationQuantity?.isFinite() == false
            ) {
                return Outcome.failure(
                    CulinaryError.Validation(
                        field = "operationQuantity",
                        rule = "操作数量与操作单位必须同时提供，且数量必须是有效数字",
                    ),
                )
            }
            if (issueFactor != null && issueFactor.isFinite() && issueFactor > 0.0) {
                // Tier-three balances are calculated as integer issue units. Reject fractional
                // pieces rather than rounding 0.1 box into a fraction of a tablet.
                val factor = BigDecimal.valueOf(issueFactor)
                val tolerance = BigDecimal("0.000001")

                fun wholeUnits(value: Double): BigDecimal? {
                    val scaled = BigDecimal.valueOf(value).multiply(factor)
                    val rounded = scaled.setScale(0, java.math.RoundingMode.HALF_UP)
                    return rounded.takeIf { scaled.subtract(rounded).abs() <= tolerance }
                }

                fun stockUnits(value: BigDecimal): Double =
                    value.divide(factor, STOCK_AMOUNT_SCALE, java.math.RoundingMode.HALF_UP).toDouble()
                val currentOnHand =
                    wholeUnits(batch.quantityOnHand)
                        ?: return Outcome.failure(
                            CulinaryError.Validation(
                                field = "quantity",
                                rule = "现有库存无法按整数领用单位表示，请先核对库存数量",
                            ),
                        )
                val currentReserved =
                    wholeUnits(batch.quantityReserved)
                        ?: return Outcome.failure(
                            CulinaryError.Validation(
                                field = "reserved",
                                rule = "预留库存无法按整数领用单位表示",
                            ),
                        )
                val deltaOnHand =
                    wholeUnits(entry.onHandDelta)
                        ?: return Outcome.failure(
                            CulinaryError.Validation(
                                field = "quantity",
                                rule = "三级库存变动必须是整数领用单位",
                            ),
                        )
                val deltaReserved =
                    wholeUnits(entry.reservedDelta)
                        ?: return Outcome.failure(
                            CulinaryError.Validation(
                                field = "reserved",
                                rule = "三级预留变动必须是整数领用单位",
                            ),
                        )
                if (entry.onHandDelta < -EPSILON || entry.onHandDelta > EPSILON) {
                    val issueSymbol = archive.issueUnitId?.let { unitDao.findById(it)?.symbol }
                    val operation =
                        operationQuantity?.let(BigDecimal::valueOf)
                            ?: return Outcome.failure(
                                CulinaryError.Validation(
                                    field = "operationQuantity",
                                    rule = "三级库存所有增减流水必须记录最小领用单位数量",
                                ),
                            )
                    if (issueSymbol.isNullOrBlank() ||
                        operationUnitSymbol != issueSymbol ||
                        operation.subtract(deltaOnHand).abs() > tolerance
                    ) {
                        return Outcome.failure(
                            CulinaryError.Validation(
                                field = "operationQuantity",
                                rule = "三级库存流水必须使用档案配置的领用单位，且数量必须与实际库存变化一致",
                            ),
                        )
                    }
                }
                val nextOnHand = currentOnHand.add(deltaOnHand)
                val nextReserved = currentReserved.add(deltaReserved)
                newOnHand = normalizeStockAmount(stockUnits(nextOnHand))
                newReserved = normalizeStockAmount(stockUnits(nextReserved))
            } else {
                // Two-level archives retain the original stock-unit arithmetic unchanged.
                newOnHand = normalizeStockAmount(batch.quantityOnHand + entry.onHandDelta)
                newReserved = normalizeStockAmount(batch.quantityReserved + entry.reservedDelta)
            }
            val normalizedOnHandDelta = newOnHand - batch.quantityOnHand
            val normalizedReservedDelta = newReserved - batch.quantityReserved
            if (normalizedOnHandDelta < 0 && newOnHand < -EPSILON) {
                return insufficient(entry, requested = -normalizedOnHandDelta, available = batch.quantityOnHand)
            }
            if (normalizedOnHandDelta < 0 &&
                -normalizedOnHandDelta > batch.quantityOnHand - batch.quantityReserved + EPSILON
            ) {
                return insufficient(
                    entry = entry,
                    requested = -normalizedOnHandDelta,
                    available = batch.quantityOnHand - batch.quantityReserved,
                )
            }
            if (newReserved < -EPSILON || newReserved > newOnHand + EPSILON) {
                return Outcome.failure(CulinaryError.Conflict(entity = "inventory_batch"))
            }
            if (normalizedOnHandDelta > EPSILON) {
                allocateCapacity(batch, normalizedOnHandDelta)
            } else if (normalizedOnHandDelta < -EPSILON) {
                releaseCapacity(batch, -normalizedOnHandDelta)
            }
            val rows =
                batchDao.applyDeltas(
                    id = entry.batchId.value,
                    onHandDelta = normalizedOnHandDelta,
                    reservedDelta = normalizedReservedDelta,
                    updatedAt = clock.now().toEpochMilli(),
                )
            if (rows != 1) {
                return Outcome.failure(CulinaryError.Conflict(entity = "inventory_batch"))
            }
            ledgerDao.insert(
                InventoryMapper.toEntity(
                    entry.copy(
                        onHandDelta = normalizedOnHandDelta,
                        reservedDelta = normalizedReservedDelta,
                        onHandAfter = newOnHand,
                        reservedAfter = newReserved,
                        operationQuantity = operationQuantity,
                        operationUnitSymbol = operationUnitSymbol,
                    ),
                ),
            )
            return Outcome.success(true)
        }

        /**
         * Capacity is a materialized projection of stock ledger changes. Generated cells are
         * logical partitions only; physical location remains inventory_batch.location_id.
         */
        private suspend fun allocateCapacity(
            batch: InventoryBatchEntity,
            quantity: Double,
        ) {
            if (quantity <= EPSILON) return
            val archiveId = batch.archiveId ?: return
            val archive = archiveDao.findById(archiveId) ?: return
            val coefficient = archive.capacityUnitPerStockUnit
            require(coefficient.isFinite() && coefficient > 0.0) { "invalid archive CU coefficient" }
            val zone = expiryZone(batch)
            val cellLimit =
                metadataDao
                    .find(capacityLimitKey(batch.locationId))
                    ?.value
                    ?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it > 0.0 } ?: DEFAULT_CELL_CAPACITY_CU
            val stamp = clock.now().toEpochMilli()
            val initialCells = capacityDao.cellsForScope(batch.locationId, zone.name)
            // Apply a changed template to cells that currently fit. A cell already above the
            // new limit keeps its historical limit for display, but is treated as full for new stock.
            initialCells.filter { it.occupiedCu <= cellLimit }.forEach { cell ->
                capacityDao.updateCapacityIfFits(cell.id, cellLimit, stamp)
            }
            val cells = capacityDao.cellsForScope(batch.locationId, zone.name)
            val snapshots =
                cells.map {
                    CapacityCellSnapshot(
                        it.sequence,
                        BigDecimal(minOf(it.capacityCu, cellLimit).toString()),
                        BigDecimal(it.occupiedCu.toString()),
                    )
                }
            val requestedCu = CapacityUnitAllocator.calculateRequiredCu(quantity, coefficient)
            val plan = CapacityUnitAllocator.plan(requestedCu, BigDecimal(cellLimit.toString()), snapshots)
            val bySequence = cells.associateBy { it.sequence }
            val existingAllocations = capacityDao.allocationsForBatch(batch.id).associateBy { it.cellId }
            var quantityRemaining = quantity
            plan.allocations.forEachIndexed { index, item ->
                val cell =
                    bySequence[item.sequence] ?: InventoryCapacityCellEntity(
                        id = idGenerator.newId(),
                        baseLocationId = batch.locationId,
                        expiryZone = zone.name,
                        sequence = item.sequence,
                        capacityCu = cellLimit,
                        occupiedCu = 0.0,
                        createdAt = stamp,
                        updatedAt = stamp,
                    ).also { capacityDao.insertCell(it) }
                val cu = item.allocatedCu.toDouble()
                check(capacityDao.changeOccupied(cell.id, cu, stamp) == 1) {
                    "capacity cell is full or concurrently allocated"
                }
                val allocatedQuantity =
                    if (index == plan.allocations.lastIndex) {
                        quantityRemaining
                    } else {
                        (quantity * cu / requestedCu.toDouble()).also { quantityRemaining -= it }
                    }
                val prior = existingAllocations[cell.id]
                if (prior == null) {
                    capacityDao.insertAllocation(
                        InventoryBatchCapacityAllocationEntity(
                            idGenerator.newId(),
                            batch.id,
                            cell.id,
                            allocatedQuantity,
                            cu,
                            stamp,
                            stamp,
                        ),
                    )
                } else {
                    capacityDao.updateAllocation(
                        prior.copy(
                            quantity = prior.quantity + allocatedQuantity,
                            occupiedCu = prior.occupiedCu + cu,
                            updatedAt = stamp,
                        ),
                    )
                }
            }
        }

        /** Partial outbound releases the exact CU share from batch allocations in stable order. */
        private suspend fun releaseCapacity(
            batch: InventoryBatchEntity,
            quantity: Double,
        ) {
            if (quantity <= EPSILON || batch.archiveId == null) return
            var remaining = quantity
            var allocations = capacityDao.allocationsForBatch(batch.id)
            if (allocations.isEmpty() && batch.quantityOnHand > EPSILON) {
                // Backfill pre-v16 live stock without rewriting immutable stock ledger history.
                allocateCapacity(batch, batch.quantityOnHand)
                allocations = capacityDao.allocationsForBatch(batch.id)
            }
            val stamp = clock.now().toEpochMilli()
            allocations.forEach { allocation ->
                if (remaining <= EPSILON) return@forEach
                val take = minOf(remaining, allocation.quantity)
                val cu = allocation.occupiedCu * (take / allocation.quantity)
                check(capacityDao.changeOccupied(allocation.cellId, -cu, stamp) == 1) {
                    "capacity occupancy is inconsistent"
                }
                val leftQuantity = allocation.quantity - take
                val leftCu = allocation.occupiedCu - cu
                if (leftQuantity <= EPSILON || leftCu <= EPSILON) {
                    capacityDao.deleteAllocation(allocation.id)
                } else {
                    capacityDao.updateAllocation(
                        allocation.copy(quantity = leftQuantity, occupiedCu = leftCu, updatedAt = stamp),
                    )
                }
                remaining -= take
            }
            check(remaining <= EPSILON) { "batch capacity allocation is incomplete" }
        }

        private fun expiryZone(batch: InventoryBatchEntity): ExpiryCapacityZone {
            val production = batch.productionDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val expiry = batch.expiryDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (production == null || expiry == null) return ExpiryCapacityZone.UNCLASSIFIED
            val total =
                java.time.temporal.ChronoUnit.DAYS
                    .between(production, expiry)
            if (total <= 0) return ExpiryCapacityZone.EXPIRED
            val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
            val remaining =
                java.time.temporal.ChronoUnit.DAYS
                    .between(today, expiry)
            val ratio = BigDecimal(remaining).divide(BigDecimal(total), 8, java.math.RoundingMode.HALF_UP)
            return ExpiryCapacityZone.fromRemainingRatio(ratio) ?: ExpiryCapacityZone.UNCLASSIFIED
        }

        private suspend fun toArchive(entity: InventoryArchiveEntity): InventoryArchive {
            val unit = loadUnit(entity.stockUnitId) ?: unitNotFound(entity.stockUnitId)
            val issueUnitSymbol = entity.issueUnitId?.let { loadUnit(it)?.symbol }
            return InventoryArchiveMapper.toDomain(entity, unit, issueUnitSymbol)
        }

        private suspend fun requireArchiveBatch(
            batchId: String,
        ): Outcome<com.culinary.core.database.entity.InventoryBatchEntity> {
            val batch =
                batchDao.findById(batchId)
                    ?: return Outcome.failure(CulinaryError.NotFound("inventory_batch", batchId))
            if (batch.archiveId == null) {
                return Outcome.failure(
                    CulinaryError.Validation(
                        field = "batchId",
                        rule = "库存档案批次操作不能修改旧商品库存批次",
                    ),
                )
            }
            return Outcome.success(batch)
        }

        private suspend fun toLedger(entity: InventoryLedgerEntity): InventoryLedgerEntry {
            val unit = loadUnit(entity.stockUnitId) ?: unitNotFound(entity.stockUnitId)
            val entry = InventoryMapper.toDomain(entity, unit)
            val archiveId = entity.archiveId ?: batchDao.findById(entity.batchId)?.archiveId ?: return entry
            val archive = archiveDao.findById(archiveId) ?: return entry
            val factor =
                archive.issueUnitsPerStockUnit
                    ?.takeIf { archive.issueUnitId != null && it.isFinite() && it > 0.0 }
                    ?: return entry
            val issueUnitId = archive.issueUnitId ?: return entry
            val issueSymbol =
                loadUnit(issueUnitId)
                    ?.symbol
                    ?.takeIf { it.isNotBlank() }
                    ?: return entry

            // Older rows may have no operation snapshot, or may have stored the stock-unit
            // symbol as the operation unit. In a third-tier archive, both cases must be
            // reconstructed from the immutable stock delta and the archive conversion.
            val hasWrongStockUnitSnapshot =
                entry.operationQuantity != null &&
                    !entry.operationUnitSymbol.isNullOrBlank() &&
                    entry.operationUnitSymbol == entry.stockUnit.symbol &&
                    issueSymbol != entry.stockUnit.symbol
            if (entry.operationQuantity != null &&
                !entry.operationUnitSymbol.isNullOrBlank() &&
                !hasWrongStockUnitSnapshot
            ) {
                return entry
            }
            if (entry.onHandDelta > -EPSILON && entry.onHandDelta < EPSILON) return entry

            // Preserve historical fractional values faithfully for display. New writes are
            // validated as whole issue units by applyLedger; do not relabel an old fractional
            // movement as stock-unit quantity merely because it predates that invariant.
            val issueQuantity =
                BigDecimal
                    .valueOf(entry.onHandDelta)
                    .multiply(BigDecimal.valueOf(factor))
                    .stripTrailingZeros()
            return entry.copy(
                archiveId = archiveId,
                operationQuantity = issueQuantity.toDouble(),
                operationUnitSymbol = issueSymbol,
            )
        }

        private suspend fun toBatchRecords(entities: List<InventoryBatchEntity>): List<InventoryBatchRecord> {
            if (entities.isEmpty()) return emptyList()
            val sums = ledgerDao.ledgerSumsByBatch().associateBy { it.batchId }
            val archiveNames = mutableMapOf<String, String>()
            val archiveUnitSettings = mutableMapOf<String, Pair<String?, Double?>>()
            entities.mapNotNull { it.archiveId }.distinct().forEach { archiveId ->
                archiveDao.findById(archiveId)?.let { archive ->
                    archiveNames[archiveId] = archive.name
                    val issueSymbol = archive.issueUnitId?.let { loadUnit(it)?.symbol }
                    archiveUnitSettings[archiveId] = issueSymbol to archive.issueUnitsPerStockUnit
                }
            }
            val productNames = mutableMapOf<String, String>()
            entities.mapNotNull { it.productId }.distinct().forEach { productId ->
                productDao.findById(productId)?.let { productNames[productId] = it.name }
            }
            val locationNames = mutableMapOf<String, String>()
            entities.map { it.locationId }.distinct().forEach { locationId ->
                locationDao.findById(locationId)?.let { locationNames[locationId] = it.name }
            }
            val units = mutableMapOf<String, UnitModel>()
            entities.map { it.stockUnitId }.distinct().forEach { unitId ->
                units[unitId] = loadUnit(unitId) ?: unitNotFound(unitId)
            }
            return entities.map { entity ->
                val sum = sums[entity.id]
                InventoryArchiveMapper.toDomain(
                    entity = entity,
                    stockUnit = units.getValue(entity.stockUnitId),
                    archiveName = entity.archiveId?.let(archiveNames::get).orEmpty(),
                    productName = entity.productId?.let(productNames::get),
                    locationName = locationNames[entity.locationId],
                    inboundQuantity = sum?.inbound,
                    outboundQuantity = sum?.outbound,
                    issueUnitSymbol = entity.archiveId?.let { archiveUnitSettings[it]?.first },
                    issueUnitsPerStockUnit = entity.archiveId?.let { archiveUnitSettings[it]?.second },
                )
            }
        }

        private suspend fun slipOf(entity: InventoryIssueSlipEntity): IssueSlip =
            InventoryArchiveMapper.toDomain(entity, issueDao.linesOf(entity.id))

        private suspend fun stocktakeOf(entity: InventoryStocktakeEntity): Stocktake =
            InventoryArchiveMapper.toDomain(entity, stocktakeDao.linesOf(entity.id))

        private suspend fun loadUnit(unitId: String): UnitModel? = unitDao.findById(unitId)?.let(UnitMapper::toDomain)

        private fun unitNotFound(unitId: String): Nothing = throw NoSuchElementException("missing unit: $unitId")

        private suspend fun readInt(
            key: String,
            fallback: Int,
        ): Int =
            metadataDao
                .find(key)
                ?.value
                ?.trim()
                ?.toIntOrNull() ?: fallback

        private suspend fun readBoolean(
            key: String,
            fallback: Boolean,
        ): Boolean =
            when (
                metadataDao
                    .find(key)
                    ?.value
                    ?.trim()
                    ?.lowercase()
            ) {
                "true" -> true
                "false" -> false
                else -> fallback
            }

        private suspend fun writeMetadata(
            key: String,
            value: String,
            at: Long,
        ) {
            metadataDao.put(AppMetadataEntity(key = key, value = value, updatedAt = at))
        }

        private fun toLocationKind(kind: String?): StorageLocationKindDb {
            val name = kind?.trim()?.uppercase() ?: return StorageLocationKindDb.OTHER
            return StorageLocationKindDb.entries.firstOrNull { it.name == name } ?: StorageLocationKindDb.OTHER
        }

        private fun insufficient(
            entry: InventoryLedgerEntry,
            requested: Double,
            available: Double,
        ): Outcome<Nothing> =
            Outcome.failure(
                CulinaryError.Domain(
                    detail =
                        DomainDetail.InsufficientStock(
                            productId = entry.productId?.value.orEmpty(),
                            requested = requested,
                            available = available,
                        ),
                    code = ErrorCode.INV_003,
                ),
            )

        private suspend fun <T> read(block: suspend () -> T): Outcome<T> =
            try {
                Outcome.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Outcome.failure(DbErrorMapper.map(e))
            }

        private suspend fun <T> guard(block: suspend () -> Outcome<T>): Outcome<T> =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Outcome.failure(DbErrorMapper.map(e))
            }

        private companion object {
            const val BATCH_LABEL_CODE_LENGTH = 8
            const val BATCH_LABEL_CODE_ATTEMPTS = 256
            const val BATCH_LABEL_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
            const val EPSILON = 1e-9
            const val STOCK_AMOUNT_SCALE = 12
            val STOCK_ZERO_EPSILON = BigDecimal("0.00000001")
            const val DEFAULT_CELL_CAPACITY_CU = 100.0
            const val KEY_TEMPORARY_REMIND_DAYS = "inventory.rule.temporary_remind_days"
            const val KEY_TEMPORARY_PENDING_DAYS = "inventory.rule.temporary_pending_days"
            const val KEY_RECYCLE_RETENTION_DAYS = "inventory.rule.recycle_retention_days"
            const val KEY_FIFO = "inventory.rule.fifo"
        }
    }
