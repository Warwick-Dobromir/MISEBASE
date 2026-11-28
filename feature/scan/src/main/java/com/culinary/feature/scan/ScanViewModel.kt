package com.culinary.feature.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Clock
import com.culinary.core.common.Outcome
import com.culinary.core.database.dao.InventoryBatchDao
import com.culinary.core.database.dao.TemporaryBarcodeDao
import com.culinary.core.domain.barcode.ScanCapture
import com.culinary.core.domain.barcode.ScanFrameGate
import com.culinary.core.domain.barcode.ScanSource
import com.culinary.core.domain.model.BatchLifecycleStatus
import com.culinary.core.domain.model.InventoryArchive
import com.culinary.core.domain.repository.InventoryArchiveRepository
import com.culinary.core.domain.repository.PendingStockDraft
import com.culinary.core.domain.repository.PendingStockRepository
import com.culinary.core.domain.usecase.inventory.GetInventoryArchiveDetailUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 扫码页状态机。
 *
 * 条码命中已有库存档案时，仅显示短暂的档案提示并继续扫描；
 * 未命中时发出一次性 pendingCapture，由 app 直接进入新建库存档案。
 * 本 ViewModel 不创建档案、不写库存数量。
 */
@HiltViewModel
class ScanViewModel
    @Inject
    constructor(
        private val gate: ScanFrameGate,
        private val clock: Clock,
        private val archiveRepository: InventoryArchiveRepository?,
        private val pendingStockRepository: PendingStockRepository? = null,
        private val temporaryBarcodeDao: TemporaryBarcodeDao? = null,
        private val inventoryBatchDao: InventoryBatchDao? = null,
        private val getArchiveDetail: GetInventoryArchiveDetailUseCase? = null,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ScanUiState())
        val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

        private var dismissMatchJob: Job? = null
        private val feedbackDismissJobs = mutableMapOf<Long, Job>()
        private var feedbackSequence = 0L

        fun onSetMode(mode: ScanMode) {
            if (_uiState.value.lookupInProgress) return
            gate.reset()
            dismissMatchJob?.cancel()
            cancelFeedbackDismissJobs()
            _uiState.update {
                it.copy(
                    mode = mode,
                    codeSelection = null,
                    matchedArchive = null,
                    successFeedbacks = emptyList(),
                    openArchiveId = null,
                    openBatchId = null,
                    status = null,
                    error = null,
                )
            }
        }

        fun onToggleMode() {
            if (_uiState.value.lookupInProgress) return
            gate.reset()
            dismissMatchJob?.cancel()
            cancelFeedbackDismissJobs()
            _uiState.update { state ->
                state.copy(
                    mode = if (state.mode == ScanMode.STOCK_IN) ScanMode.VIEW_DETAILS else ScanMode.STOCK_IN,
                    scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                    codeSelection = null,
                    matchedArchive = null,
                    successFeedbacks = emptyList(),
                    openArchiveId = null,
                    openBatchId = null,
                    status = null,
                    error = null,
                )
            }
        }

        fun onArchiveNavigationConsumed() {
            _uiState.update { it.copy(openArchiveId = null) }
        }

        fun onBatchNavigationConsumed() {
            _uiState.update { it.copy(openBatchId = null) }
        }

        fun onCameraAvailability(available: Boolean) {
            _uiState.update { state ->
                state.copy(
                    hasCamera = available,
                    manualEntry = if (available) state.manualEntry else true,
                    cameraAccess =
                        when {
                            !available -> CameraAccessState.UNAVAILABLE
                            state.cameraAccess == CameraAccessState.UNAVAILABLE -> CameraAccessState.NOT_REQUESTED
                            else -> state.cameraAccess
                        },
                    scanning = available && state.cameraAccess == CameraAccessState.GRANTED,
                )
            }
        }

        fun onPermissionChecked(granted: Boolean) {
            _uiState.update { state ->
                if (granted) {
                    state.copy(
                        cameraAccess = CameraAccessState.GRANTED,
                        scanning = state.hasCamera,
                        manualEntry = false,
                        error = null,
                    )
                } else {
                    state.copy(
                        cameraAccess =
                            if (state.hasCamera) CameraAccessState.NOT_REQUESTED else CameraAccessState.UNAVAILABLE,
                        scanning = false,
                    )
                }
            }
        }

        fun onPermissionResult(granted: Boolean) {
            if (granted) {
                gate.reset()
                _uiState.update { state ->
                    state.copy(
                        cameraAccess = CameraAccessState.GRANTED,
                        scanning = state.hasCamera,
                        manualEntry = false,
                        error = null,
                    )
                }
            } else {
                _uiState.update { state ->
                    state.copy(
                        cameraAccess = CameraAccessState.DENIED,
                        scanning = false,
                        error = null,
                    )
                }
            }
        }

        /** 相机帧被接受后先暂停分析，查询档案；相机预览本身保持显示。 */
        fun onCameraFrame(capture: ScanCapture) {
            val state = _uiState.value
            if (!state.showCamera || !state.scanning) return
            if (!gate.offer(capture.normalizedValue, clock.now().toEpochMilli())) return
            beginCameraCapture(capture)
        }

        fun onMultipleCodes(selection: ScanCodeSelection) {
            val state = _uiState.value
            if (!state.showCamera || !state.scanning || state.lookupInProgress) return
            _uiState.update { it.copy(scanning = false, codeSelection = selection, torchOn = false) }
        }

        fun onSelectCode(capture: ScanCapture) {
            if (_uiState.value.codeSelection == null) return
            _uiState.update { it.copy(codeSelection = null) }
            if (!gate.offer(capture.normalizedValue, clock.now().toEpochMilli())) {
                onCancelCodeSelection()
                return
            }
            beginCameraCapture(capture)
        }

        fun onCancelCodeSelection() {
            gate.reset()
            _uiState.update { state ->
                state.copy(
                    codeSelection = null,
                    scanning = state.showCamera && state.cameraAccess == CameraAccessState.GRANTED,
                )
            }
        }

        private fun beginCameraCapture(capture: ScanCapture) {
            _uiState.update {
                it.copy(
                    scanning = false,
                    lookupInProgress = true,
                    torchOn = false,
                    status = null,
                    error = null,
                    pendingCapture = null,
                    codeSelection = null,
                )
            }
            resolveCapture(capture.copy(source = ScanSource.CAMERA))
        }

        private fun resolveCapture(capture: ScanCapture) {
            val repository = archiveRepository
            // Null is used only by isolated ViewModel tests; production Hilt injects the repository.
            if (repository == null) {
                if (_uiState.value.mode == ScanMode.VIEW_DETAILS) {
                    _uiState.update { state ->
                        state.copy(
                            lookupInProgress = false,
                            scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                            error = "当前无法查询库存档案，请重试。",
                        )
                    }
                } else {
                    _uiState.update { it.copy(lookupInProgress = false, pendingCapture = capture) }
                }
                return
            }
            viewModelScope.launch {
                val batchLabelMatch = inventoryBatchDao?.findByBatchLabelCode(capture.rawValue.trim().uppercase())
                if (batchLabelMatch != null) {
                    if (_uiState.value.mode != ScanMode.VIEW_DETAILS) {
                        gate.resume()
                        _uiState.update { state ->
                            state.copy(
                                lookupInProgress = false,
                                scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                                pendingCapture = null,
                                error = "这是批次条码，请切换到扫描查看模式。",
                            )
                        }
                        return@launch
                    }
                    val batchResult = batchScanResult(batchLabelMatch.id)
                    gate.resume()
                    if (batchResult == null) {
                        _uiState.update { state ->
                            state.copy(
                                lookupInProgress = false,
                                scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                                pendingCapture = null,
                                error = "无法读取该批次的档案信息，请检查批次记录。",
                            )
                        }
                    } else {
                        showScanFeedback(
                            archive = batchResult.archive,
                            batchStatus = batchResult.status,
                            remainingShelfLife = batchResult.remainingShelfLife,
                        )
                    }
                    return@launch
                }
                val temporaryBarcode = temporaryBarcodeDao?.findByBarcode(capture.rawValue.trim())
                if (temporaryBarcode != null) {
                    val activeBatchId =
                        temporaryBarcode.batchId.takeIf { temporaryBarcode.status == "ALLOCATED" }
                    if (activeBatchId != null && _uiState.value.mode == ScanMode.VIEW_DETAILS) {
                        val batchResult = batchScanResult(activeBatchId)
                        gate.resume()
                        if (batchResult == null) {
                            _uiState.update { state ->
                                state.copy(
                                    lookupInProgress = false,
                                    scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                                    pendingCapture = null,
                                    error = "无法读取该批次的档案信息，请检查批次记录。",
                                )
                            }
                        } else {
                            showScanFeedback(
                                archive = batchResult.archive,
                                batchStatus = batchResult.status,
                                remainingShelfLife = batchResult.remainingShelfLife,
                            )
                        }
                        return@launch
                    }
                    val unavailableMessage =
                        when (temporaryBarcode.status) {
                            "PENDING_CLEAN" -> "此旧临时条码待清洁，不能用于识别批次或创建新档案。"
                            "FREE" -> "此旧临时条码已失效，不能继续使用。"
                            "ALLOCATED" ->
                                if (activeBatchId == null) {
                                    "旧临时条码关联批次缺失，请检查历史记录。"
                                } else {
                                    "这是旧批次条码，请切换到扫描查看模式。"
                                }
                            else -> "此旧临时条码状态异常，不能继续使用。"
                        }
                    gate.resume()
                    _uiState.update { state ->
                        state.copy(
                            lookupInProgress = false,
                            scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                            pendingCapture = null,
                            matchedArchive = null,
                            openBatchId = null,
                            error = unavailableMessage,
                        )
                    }
                    return@launch
                }
                val historicalTemporaryBarcode = temporaryBarcodeDao?.findHistoricalBarcode(capture.rawValue.trim())
                if (historicalTemporaryBarcode != null) {
                    gate.resume()
                    _uiState.update { state ->
                        state.copy(
                            lookupInProgress = false,
                            scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                            pendingCapture = null,
                            matchedArchive = null,
                            openBatchId = null,
                            error = "这是旧代次临时条码，已失效；请使用当前批次重新打印的标签。",
                        )
                    }
                    return@launch
                }
                when (val result = repository.listArchives()) {
                    is Outcome.Failure -> {
                        gate.resume()
                        _uiState.update { state ->
                            state.copy(
                                lookupInProgress = false,
                                scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                                error = "查询库存档案失败，请重试。",
                            )
                        }
                    }

                    is Outcome.Success -> {
                        val archive =
                            result.value.firstOrNull {
                                it.barcode?.trim()?.equals(capture.rawValue.trim(), ignoreCase = false) == true
                            }
                        if (archive == null) {
                            if (_uiState.value.mode == ScanMode.VIEW_DETAILS) {
                                gate.resume()
                                _uiState.update { state ->
                                    state.copy(
                                        lookupInProgress = false,
                                        scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                                        error = "未找到对应库存档案。",
                                    )
                                }
                            } else {
                                _uiState.update { it.copy(lookupInProgress = false, pendingCapture = capture) }
                            }
                            return@launch
                        }

                        if (_uiState.value.mode == ScanMode.VIEW_DETAILS) {
                            gate.resume()
                            showScanFeedback(archive = archive)
                            return@launch
                        }
                        if (_uiState.value.mode == ScanMode.BARCODE_ASSIGNMENT) {
                            gate.resume()
                            _uiState.update { state ->
                                state.copy(
                                    lookupInProgress = false,
                                    scanning = false,
                                    matchedArchive = null,
                                    openArchiveId = archive.id,
                                    status = null,
                                    error = null,
                                )
                            }
                            return@launch
                        }

                        val pendingRepository = pendingStockRepository
                        val added =
                            pendingRepository != null &&
                                runCatching {
                                    val links =
                                        when (val linkResult = repository.archiveLinks(archive.id)) {
                                            is Outcome.Success -> linkResult.value
                                            is Outcome.Failure -> emptyList()
                                        }
                                    pendingRepository.addOrIncrement(
                                        PendingStockDraft(
                                            archiveId = archive.id,
                                            name = archive.name,
                                            brand = archive.brand,
                                            specification = archive.productSpecification,
                                            imageUri = archive.imageUri,
                                            stockUnitId = archive.stockUnit.id.value,
                                            sourceProductId = links.firstOrNull { it.isDefault }?.product?.id?.value
                                                ?: links.firstOrNull()?.product?.id?.value,
                                        ),
                                    )
                                }.isSuccess

                        gate.resume()
                        val feedback = ScanSuccessFeedback(
                            id = ++feedbackSequence,
                            name = archive.name,
                            brand = archive.brand,
                            specification = archive.productSpecification,
                            imageUri = archive.imageUri,
                            success = added,
                        )
                        val retainedIds = _uiState.value.successFeedbacks
                            .takeLast(MAX_SUCCESS_FEEDBACKS - 1)
                            .map { it.id }
                            .toSet()
                        _uiState.value.successFeedbacks
                            .filterNot { it.id in retainedIds }
                            .forEach { old -> feedbackDismissJobs.remove(old.id)?.cancel() }
                        _uiState.update { state ->
                            state.copy(
                                lookupInProgress = false,
                                scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                                manualEntry =
                                    if (state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED) {
                                        false
                                    } else {
                                        state.manualEntry
                                    },
                                matchedArchive = archive,
                                successFeedbacks = (state.successFeedbacks + feedback).takeLast(MAX_SUCCESS_FEEDBACKS),
                                status = null,
                                error =
                                    when {
                                        added -> null
                                        pendingRepository == null -> "待入库服务不可用，请重试。"
                                        else -> "加入待入库失败，请重试。"
                                    },
                            )
                        }

                        scheduleFeedbackDismissal(feedback.id)
                        dismissMatchJob?.cancel()
                        dismissMatchJob =
                            viewModelScope.launch {
                                delay(MATCH_NOTICE_MILLIS)
                                _uiState.update { it.copy(matchedArchive = null) }
                            }
                    }
                }
            }
        }

        /** 返回扫码页时清除本次会话的去抖记录，允许重新识别同一条码。 */
        fun onResumeScanning() {
            gate.reset()
            dismissMatchJob?.cancel()
            cancelFeedbackDismissJobs()
            _uiState.update { state ->
                state.copy(
                    scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                    lookupInProgress = false,
                    pendingCapture = null,
                    codeSelection = null,
                    matchedArchive = null,
                    successFeedbacks = emptyList(),
                    status = null,
                    error = null,
                    manualError = null,
                )
            }
        }

        fun onCaptureConsumed() {
            _uiState.update { it.copy(pendingCapture = null) }
        }

        fun onToggleTorch() {
            val state = _uiState.value
            if (state.cameraAccess != CameraAccessState.GRANTED || !state.hasCamera) return
            _uiState.update { it.copy(torchOn = !it.torchOn, torchNotice = null) }
        }

        fun onTorchResult(success: Boolean) {
            if (success) return
            _uiState.update { it.copy(torchOn = false, torchNotice = TORCH_UNSUPPORTED) }
        }

        fun onTorchNoticeShown() {
            _uiState.update { it.copy(torchNotice = null) }
        }

        fun onOpenManualEntry() {
            _uiState.update {
                it.copy(
                    manualEntry = true,
                    scanning = false,
                    codeSelection = null,
                    manualError = null,
                    error = null,
                    status = null,
                )
            }
        }

        fun onCloseManualEntry() {
            _uiState.update {
                it.copy(
                    manualEntry = false,
                    manualError = null,
                    scanning = it.hasCamera && it.cameraAccess == CameraAccessState.GRANTED,
                )
            }
        }

        fun onManualCodeChange(value: String) {
            _uiState.update { it.copy(manualCode = value, manualError = null) }
        }

        /** 手工输入与相机识别走同一条档案匹配/新建分支。 */
        fun onSubmitManualCode() {
            val value = _uiState.value.manualCode
            val validation = ScanCapture.validate(value)
            if (validation != null) {
                _uiState.update { it.copy(manualError = validation) }
                return
            }
            val capture = ScanCapture(rawValue = value.trim(), format = null, source = ScanSource.MANUAL)
            _uiState.update {
                it.copy(
                    scanning = false,
                    lookupInProgress = true,
                    manualError = null,
                    error = null,
                    pendingCapture = null,
                )
            }
            resolveCapture(capture)
        }

        fun onError(message: String) {
            _uiState.update { it.copy(error = message) }
        }

        fun onDismissError() {
            _uiState.update { it.copy(error = null) }
        }

        private data class BatchScanResult(
            val archive: InventoryArchive,
            val status: String,
            val remainingShelfLife: String,
        )

        private suspend fun batchScanResult(batchId: String): BatchScanResult? {
            val batchDao = inventoryBatchDao ?: return null
            val detailUseCase = getArchiveDetail ?: return null
            val batchEntity = batchDao.findById(batchId) ?: return null
            val archiveId = batchEntity.archiveId ?: return null
            val detail =
                when (val result = detailUseCase(archiveId)) {
                    is Outcome.Failure -> return null
                    is Outcome.Success -> result.value
                }
            val batch = detail.batches.firstOrNull { it.id == batchId } ?: return null
            val today = LocalDate.now()
            val remainingDays = batch.expiresOn?.let { ChronoUnit.DAYS.between(today, it) }
            val lifecycle =
                when {
                    remainingDays != null && remainingDays < 0 -> "已过期"
                    batch.status == BatchLifecycleStatus.ACTIVE -> "在库"
                    batch.status == BatchLifecycleStatus.FROZEN -> "冻结"
                    batch.status == BatchLifecycleStatus.RECYCLED -> "已回收"
                    batch.status == BatchLifecycleStatus.DEPLETED -> "已耗尽"
                    batch.status == BatchLifecycleStatus.EXPIRED -> "已过期"
                    batch.status == BatchLifecycleStatus.DISCARDED -> "已报废"
                    else -> "状态未知"
                }
            val shelfLifeTier =
                if (
                    remainingDays == null ||
                    remainingDays <= 0 ||
                    batch.status !in setOf(BatchLifecycleStatus.ACTIVE, BatchLifecycleStatus.FROZEN) ||
                    batch.productionDate == null ||
                    batch.expiresOn == null
                ) {
                    null
                } else {
                    val totalDays = ChronoUnit.DAYS.between(batch.productionDate, batch.expiresOn).coerceAtLeast(1)
                    val ratio = remainingDays.toDouble() / totalDays.toDouble()
                    when {
                        ratio > 0.5 -> "正常"
                        ratio > 0.2 -> "关注"
                        else -> "临期"
                    }
                }
            val remainingText =
                when {
                    remainingDays == null -> "效期未登记"
                    batch.status == BatchLifecycleStatus.EXPIRED &&
                        remainingDays != null &&
                        remainingDays >= 0 -> "已标记过期"
                    remainingDays != null && remainingDays < 0 -> "已过期 ${-remainingDays} 天"
                    remainingDays == 0L -> "今日到期"
                    else -> "剩余 ${remainingDays} 天"
                }
            return BatchScanResult(
                archive = detail.archive,
                status = listOfNotNull(lifecycle, shelfLifeTier).distinct().joinToString(" · "),
                remainingShelfLife = remainingText,
            )
        }

        private fun showScanFeedback(
            archive: InventoryArchive,
            batchStatus: String? = null,
            remainingShelfLife: String? = null,
        ) {
            val feedback = ScanSuccessFeedback(
                id = ++feedbackSequence,
                name = archive.name,
                brand = archive.brand,
                specification = archive.productSpecification,
                batchStatus = batchStatus,
                remainingShelfLife = remainingShelfLife,
                imageUri = archive.imageUri,
            )
            val retainedIds = _uiState.value.successFeedbacks
                .takeLast(MAX_SUCCESS_FEEDBACKS - 1)
                .map { it.id }
                .toSet()
            _uiState.value.successFeedbacks
                .filterNot { it.id in retainedIds }
                .forEach { old -> feedbackDismissJobs.remove(old.id)?.cancel() }
            _uiState.update { state ->
                state.copy(
                    lookupInProgress = false,
                    scanning = state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED,
                    manualEntry =
                        if (state.hasCamera && state.cameraAccess == CameraAccessState.GRANTED) {
                            false
                        } else {
                            state.manualEntry
                        },
                    matchedArchive = archive,
                    successFeedbacks = (state.successFeedbacks + feedback).takeLast(MAX_SUCCESS_FEEDBACKS),
                    openArchiveId = null,
                    openBatchId = null,
                    status = null,
                    error = null,
                )
            }
            scheduleFeedbackDismissal(feedback.id)
            dismissMatchJob?.cancel()
            dismissMatchJob =
                viewModelScope.launch {
                    delay(MATCH_NOTICE_MILLIS)
                    _uiState.update { it.copy(matchedArchive = null) }
                }
        }

        private fun scheduleFeedbackDismissal(feedbackId: Long) {
            feedbackDismissJobs[feedbackId]?.cancel()
            feedbackDismissJobs[feedbackId] = viewModelScope.launch {
                delay(FEEDBACK_VISIBLE_MILLIS)
                _uiState.update { state ->
                    state.copy(
                        successFeedbacks = state.successFeedbacks.map { feedback ->
                            if (feedback.id == feedbackId) feedback.copy(visible = false) else feedback
                        },
                    )
                }
                delay(FEEDBACK_EXIT_MILLIS)
                _uiState.update { state ->
                    state.copy(successFeedbacks = state.successFeedbacks.filterNot { it.id == feedbackId })
                }
                feedbackDismissJobs.remove(feedbackId)
            }
        }

        private fun cancelFeedbackDismissJobs() {
            feedbackDismissJobs.values.forEach { it.cancel() }
            feedbackDismissJobs.clear()
        }

        private companion object {
            const val TORCH_UNSUPPORTED = "此设备不支持手电筒。"
            const val MATCH_NOTICE_MILLIS = 2_600L
            const val FEEDBACK_VISIBLE_MILLIS = 2_350L
            const val FEEDBACK_EXIT_MILLIS = 280L
            const val MAX_SUCCESS_FEEDBACKS = 3
        }
    }
