package com.culinary.feature.inventory

import android.net.Uri
import java.io.File
import android.graphics.BitmapFactory
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.Outcome
import com.culinary.core.designsystem.component.ArchiveEditorInlineField
import com.culinary.core.designsystem.component.ArchiveEditorSectionHeader
import com.culinary.core.designsystem.component.ArchiveEditorTopBar
import com.culinary.core.designsystem.component.CulinaryTextButton
import com.culinary.core.designsystem.component.ErrorBanner
import com.culinary.core.designsystem.component.InlineError
import com.culinary.core.designsystem.component.LoadingRows
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.designsystem.theme.CulinaryTextStyles
import com.culinary.core.domain.model.ArchiveCategory
import com.culinary.core.domain.model.ArchiveKind
import com.culinary.core.domain.model.InventoryArchive
import com.culinary.core.domain.model.InventoryArchiveDetail
import com.culinary.core.domain.model.LocationId
import com.culinary.core.domain.model.StorageLocation
import com.culinary.core.domain.model.UnitDimension
import com.culinary.core.domain.model.UnitId
import com.culinary.core.domain.repository.InventoryRepository
import com.culinary.core.domain.repository.PendingStockDraft
import com.culinary.core.domain.repository.PendingStockRepository
import com.culinary.core.domain.repository.UnitRepository
import com.culinary.core.domain.model.Unit as StockUnit
import com.culinary.core.domain.usecase.inventory.ArchiveFormOptions
import com.culinary.core.domain.usecase.inventory.GetInventoryArchiveDetailUseCase
import com.culinary.core.domain.usecase.inventory.ListArchiveFormOptionsUseCase
import com.culinary.core.domain.usecase.inventory.LinkArchiveProductUseCase
import com.culinary.core.domain.usecase.inventory.SaveInventoryArchiveUseCase
import com.culinary.core.domain.usecase.inventory.UnlinkArchiveProductUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 新建/编辑共用的表单状态；字段错误按字段名保存在 map 里，避免一处错误刷新整页。 */
data class ArchiveEditUiState(
    val archiveId: String? = null,
    val detail: InventoryArchiveDetail? = null,
    val isNew: Boolean = true,
    val kind: ArchiveKind = ArchiveKind.INGREDIENT,
    val options: ArchiveFormOptions = ArchiveFormOptions(),
    val name: String = "",
    val englishName: String = "",
    val categoryId: String? = null,
    val unitId: String = "",
    val issueUnitId: String? = null,
    val issueUnitsPerStockUnit: String = "",
    // 仅对新档案的自动预填字段保持跟随；用户手动选择后立即关闭对应自动跟随。
    val unitIdAutoSelected: Boolean = true,
    val purchaseUnitIdAutoSelected: Boolean = true,
    val capacityUnitPerStockUnit: String = "1",
    val minimumStock: String = "",
    val targetStock: String = "",
    val storageMethod: String = "",
    val storageTemperature: String = "",
    val defaultLocationId: String? = null,
    val description: String = "",
    val imageUri: String = "",
    val sauceId: String? = null,
    val brand: String = "",
    val packageLabel: String = "",
    val supplierId: String = "",
    val shelfLifeDays: String = "",
    val storageNote: String = "",
    val purchasePrice: String = "",
    val productCode: String = "",
    val barcode: String = "",
    val purchaseUnitId: String = "",
    val purchaseSpecification: String = "",
    val unitConversion: String = "",
    val unitConversionAutoGenerated: Boolean = false,
    val measurementPrecision: String = "",
    val batchManagementEnabled: Boolean = true,
    val defaultShelfLifeValue: String = "",
    val defaultShelfLifeUnit: String = "MONTH",
    val shelfLifeEnabled: Boolean = false,
    val shelfLifeCalculationMethod: String = "",
    val openedShelfLifeDays: String = "",
    val trackOpenedDate: Boolean = false,
    val supplierName: String = "",
    val purchasePriceUnit: String = "",
    val fieldErrors: Map<String, String> = emptyMap(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val error: String? = null,
    val savedId: String? = null,
    val linkProductId: String? = null,
    val linkRatio: String = "1",
    val linkIsDefault: Boolean = false,
    val isLinking: Boolean = false,
    val linkError: String? = null,
    val linkMessage: String? = null,
) {
    val categoryLabel: String?
        get() =
            options.categories
                .firstOrNull { it.id == categoryId }
                ?.pathLabel

    val unitLabel: String?
        get() =
            options.units
                .firstOrNull { it.id.value == unitId }
                ?.let { "${it.name} (${it.symbol})" }

    val issueUnitLabel: String?
        get() = options.units.firstOrNull { it.id.value == issueUnitId }?.let { "${it.name} (${it.symbol})" }

    val purchaseUnitLabel: String?
        get() = options.units.firstOrNull { it.id.value == purchaseUnitId }?.let { it.name + " (" + it.symbol + ")" }

    val locationLabel: String?
        get() =
            options.locations
                .firstOrNull { it.id.value == defaultLocationId }
                ?.name

    val sauceLabel: String?
        get() =
            options.sauces
                .firstOrNull { it.id == sauceId }
                ?.name

    val linkProductLabel: String?
        get() = options.products.firstOrNull { it.id.value == linkProductId }?.let { product ->
            product.sku?.let { "${product.name} · $it" } ?: product.name
        }
}

@HiltViewModel
class ArchiveEditViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val formOptions: ListArchiveFormOptionsUseCase,
        private val saveArchive: SaveInventoryArchiveUseCase,
        private val archiveDetail: GetInventoryArchiveDetailUseCase,
        private val linkArchiveProduct: LinkArchiveProductUseCase,
        private val unlinkArchiveProduct: UnlinkArchiveProductUseCase,
        private val inventoryRepository: InventoryRepository,
        private val unitRepository: UnitRepository,
        private val pendingStockRepository: PendingStockRepository? = null,
    ) : ViewModel() {
        private val archiveId: String? =
            savedStateHandle.get<String>(InventoryRoutes.ARG_ARCHIVE_ID)?.takeIf { it.isNotBlank() }
        private val kindParam: String = savedStateHandle.get<String>(InventoryRoutes.ARG_KIND).orEmpty()
        private val sauceIdParam: String? =
            savedStateHandle.get<String>(InventoryRoutes.ARG_SAUCE_ID)?.takeIf { it.isNotBlank() }
        private val barcodeParam: String? =
            savedStateHandle.get<String>(InventoryRoutes.ARG_BARCODE)?.takeIf { it.isNotBlank() }

        private val _uiState = MutableStateFlow(ArchiveEditUiState())
        val uiState: StateFlow<ArchiveEditUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                savedStateHandle.getStateFlow<Boolean>("archive_barcode_duplicate", false).collect { duplicate ->
                    if (duplicate) {
                        savedStateHandle["archive_barcode_duplicate"] = false
                        _uiState.update { it.copy(error = "该条码已关联其他库存档案，不能重复使用。") }
                    }
                }
            }
            viewModelScope.launch {
                savedStateHandle.getStateFlow<String?>("archive_barcode_scan_result", null).collect { scanned ->
                    if (!scanned.isNullOrBlank()) {
                        savedStateHandle["archive_barcode_scan_result"] = null
                        onBarcodeChange(scanned)
                    }
                }
            }
            load()
        }

        fun load() {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, error = null) }
                when (val result = read()) {
                    is Outcome.Success -> _uiState.value = result.value
                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(isLoading = false, error = InventoryErrorMessages.describe(result.error))
                        }
                }
            }
        }

        private suspend fun read(): Outcome<ArchiveEditUiState> {
            val options =
                when (val result = formOptions()) {
                    is Outcome.Failure -> return result
                    is Outcome.Success -> result.value
                }
            val existing =
                archiveId?.let { id ->
                    when (val result = archiveDetail(id)) {
                        is Outcome.Failure -> return result
                        is Outcome.Success -> result.value
                    }
                }
            val archive = existing?.archive
            val kind =
                archive?.kind
                    ?: if (kindParam.equals(ArchiveKind.SAUCE.name, ignoreCase = true)) {
                        ArchiveKind.SAUCE
                    } else {
                        ArchiveKind.INGREDIENT
                    }
            return Outcome.success(
                ArchiveEditUiState(
                    archiveId = archive?.id ?: archiveId,
                    detail = existing,
                    isNew = archive == null,
                    kind = kind,
                    options = options,
                    name = archive?.name.orEmpty(),
                    englishName = archive?.englishName.orEmpty(),
                    categoryId = archive?.categoryId,
                    unitId = archive?.stockUnit?.id?.value.orEmpty(),
                    issueUnitId = archive?.issueUnitId,
                    issueUnitsPerStockUnit = archive?.issueUnitsPerStockUnit?.let(::formatAmount).orEmpty(),
                    unitIdAutoSelected = archive == null,
                    purchaseUnitIdAutoSelected = archive == null,
                    capacityUnitPerStockUnit = archive?.capacityUnitPerStockUnit?.let(::formatAmount) ?: "1",
                    minimumStock = archive?.minimumStock?.let(::formatAmount).orEmpty(),
                    targetStock = archive?.targetStock?.let(::formatAmount).orEmpty(),
                    storageMethod = archive?.storageMethod.orEmpty(),
                    storageTemperature = archive?.storageTemperature.orEmpty(),
                    defaultLocationId = archive?.defaultLocationId?.value,
                    description = archive?.description.orEmpty(),
                    imageUri = archive?.imageUri.orEmpty(),
                    sauceId = archive?.sauceId ?: sauceIdParam,
                    supplierId = existing?.links?.firstOrNull()?.product?.supplierId.orEmpty(),
                    purchasePrice = archive?.purchasePriceMinor?.let { "%.2f".format(it / 100.0) }.orEmpty(),
                    brand = archive?.brand.orEmpty(),
                    packageLabel = archive?.productSpecification.orEmpty(),
                    productCode = archive?.productCode.orEmpty(),
                    barcode = archive?.barcode ?: barcodeParam.orEmpty(),
                    purchaseUnitId = archive?.purchaseUnitId.orEmpty(),
                    purchaseSpecification = archive?.purchaseSpecification.orEmpty(),
                    unitConversion = archive?.let { saved ->
                        val expression = saved.unitConversion.orEmpty()
                        val generated = generateDefaultArchiveConversion(
                            saved.purchaseSpecification.orEmpty(),
                            saved.purchaseUnitId.orEmpty(),
                            saved.issueUnitId ?: saved.stockUnit.id.value,
                            options.units,
                        )
                        val legacyGenerated = generateDefaultArchiveConversion(
                            saved.purchaseSpecification.orEmpty(),
                            saved.purchaseUnitId.orEmpty(),
                            saved.stockUnit.id.value,
                            options.units,
                            allowSameDimensionPackageContent = true,
                        )
                        if (generated == null && legacyGenerated != null &&
                            expression.lineSequence().firstOrNull()?.trim() == legacyGenerated
                        ) expression.lineSequence().drop(1).joinToString("\n") else expression
                    } ?: "",
                    unitConversionAutoGenerated = archive?.let { saved ->
                        val generated = generateDefaultArchiveConversion(
                            saved.purchaseSpecification.orEmpty(),
                            saved.purchaseUnitId.orEmpty(),
                            saved.issueUnitId ?: saved.stockUnit.id.value,
                            options.units,
                        )
                        generated != null &&
                            saved.unitConversion.orEmpty().lineSequence().firstOrNull()?.trim() == generated
                    } ?: false,
                    measurementPrecision = archive?.measurementPrecision?.toString().orEmpty(),
                    batchManagementEnabled = archive?.batchManagementEnabled ?: true,
                    defaultShelfLifeValue = archive?.defaultShelfLifeValue?.toString().orEmpty(),
                    defaultShelfLifeUnit = archive?.defaultShelfLifeUnit?.name ?: "MONTH",
                    shelfLifeDays = archive?.defaultShelfLifeValue?.let { value ->
                        defaultShelfLifeDays(value.toString(), archive.defaultShelfLifeUnit?.name ?: "MONTH")
                    } ?: archive?.shelfLifeDays?.toString().orEmpty(),
                    shelfLifeEnabled = archive?.shelfLifeEnabled ?: false,
                    shelfLifeCalculationMethod = archive?.shelfLifeCalculationMethod.orEmpty(),
                    openedShelfLifeDays = archive?.openedShelfLifeDays?.toString().orEmpty(),
                    trackOpenedDate = archive?.trackOpenedDate ?: false,
                    supplierName = archive?.supplierName.orEmpty(),
                    purchasePriceUnit = archive?.purchasePriceUnit.orEmpty(),
                    isLoading = false,
                ),
            )
        }

        fun onNameChange(value: String) = update("name") { it.copy(name = value) }

        fun onEnglishNameChange(value: String) = update("englishName") { it.copy(englishName = value) }

        fun onCategoryChange(categoryId: String?) = update("category") { it.copy(categoryId = categoryId) }

        fun onUnitChange(unitId: String) {
            _uiState.update { state ->
                val inferredFactor =
                    state.issueUnitId?.let {
                        inferIssueUnitsPerStockUnit(
                            specification = state.packageLabel.ifBlank { state.purchaseSpecification },
                            issueUnitId = it,
                            stockUnitId = unitId,
                            units = state.options.units,
                        )
                    }
                val changed = state.copy(
                    unitId = unitId,
                    unitIdAutoSelected = false,
                    issueUnitsPerStockUnit = if (unitId == state.unitId) {
                        state.issueUnitsPerStockUnit
                    } else {
                        inferredFactor.orEmpty()
                    },
                )
                refreshAutomaticConversion(changed)
            }
        }

        fun onIssueUnitChange(unitId: String?) = update("issueUnit") { state ->
            val inferredFactor =
                unitId?.let {
                    inferIssueUnitsPerStockUnit(
                        specification = state.packageLabel.ifBlank { state.purchaseSpecification },
                        issueUnitId = unitId,
                        stockUnitId = state.unitId,
                        units = state.options.units,
                    )
                }
            refreshAutomaticConversion(
                state.copy(
                    issueUnitId = unitId,
                    issueUnitsPerStockUnit = when {
                        unitId == null -> ""
                        unitId == state.issueUnitId && state.issueUnitsPerStockUnit.isNotBlank() ->
                            state.issueUnitsPerStockUnit
                        else -> inferredFactor.orEmpty()
                    },
                ),
            )
        }

        fun onIssueUnitsPerStockUnitChange(value: String) = update("issueUnitsPerStockUnit") {
            it.copy(issueUnitsPerStockUnit = value)
        }

        fun onCapacityUnitPerStockUnitChange(value: String) =
            update("capacityUnitPerStockUnit") { it.copy(capacityUnitPerStockUnit = value) }

        fun onMinimumStockChange(value: String) = update("minimum") { it.copy(minimumStock = value) }

        fun onTargetStockChange(value: String) = update("target") { it.copy(targetStock = value) }

        fun onStorageMethodChange(value: String) = update("storageMethod") { it.copy(storageMethod = value) }

        fun onStorageTemperatureChange(value: String) = update("storageTemperature") {
            it.copy(storageTemperature = value)
        }

        fun onLocationChange(locationId: String?) = update("location") { it.copy(defaultLocationId = locationId) }

        fun onDescriptionChange(value: String) = update("description") { it.copy(description = value) }

        fun onImageUriChange(value: String) = update("imageUri") { it.copy(imageUri = value) }

        fun onSauceChange(sauceId: String?) = update("sauce") { it.copy(sauceId = sauceId) }

        fun onBrandChange(value: String) = update("brand") { it.copy(brand = value) }

        fun onPackageLabelChange(value: String) {
            _uiState.update { state ->
                // 商品规格是采购规格的默认来源；只有采购规格仍为空或仍与旧商品规格一致时才联动。
                // 一旦用户单独修改采购规格，就保留其自定义值，不再被商品规格覆盖。
                val shouldSyncPurchaseSpecification =
                    state.purchaseSpecification.isBlank() ||
                        state.purchaseSpecification == state.packageLabel
                val inferredPackageUnitId = inferArchivePackageUnitId(value, state.options.units)
                val nextUnitId = if (state.unitIdAutoSelected) inferredPackageUnitId.orEmpty() else state.unitId
                val inferredIssueFactor =
                    state.issueUnitId?.let {
                        inferIssueUnitsPerStockUnit(value, it, nextUnitId, state.options.units)
                    }
                val updated = state.copy(
                    packageLabel = value,
                    purchaseSpecification = if (shouldSyncPurchaseSpecification) value else state.purchaseSpecification,
                    unitId = nextUnitId,
                    purchaseUnitId = if (shouldSyncPurchaseSpecification && state.purchaseUnitIdAutoSelected) {
                        inferredPackageUnitId.orEmpty()
                    } else {
                        state.purchaseUnitId
                    },
                    issueUnitsPerStockUnit = inferredIssueFactor.orEmpty(),
                )
                refreshAutomaticConversion(updated)
            }
        }


        fun onStorageNoteChange(value: String) = update("storageNote") { it.copy(storageNote = value) }

        fun onPurchasePriceChange(value: String) = update("price") { it.copy(purchasePrice = value) }
        fun onProductCodeChange(value: String) = update("productCode") { it.copy(productCode = value) }
        fun onBarcodeChange(value: String) = update("barcode") { it.copy(barcode = value) }
        fun onPurchaseUnitIdChange(value: String) {
            _uiState.update { state ->
                refreshAutomaticConversion(state.copy(
                    purchaseUnitId = value,
                    purchaseUnitIdAutoSelected = false,
                )).copy(fieldErrors = state.fieldErrors - "purchaseUnit")
            }
        }

        fun onPurchaseSpecificationChange(value: String) {
            _uiState.update { state ->
                val inferredPackageUnitId = inferArchivePackageUnitId(value, state.options.units)
                val inferredIssueFactor =
                    state.issueUnitId?.let {
                        inferIssueUnitsPerStockUnit(state.packageLabel.ifBlank { value }, it, state.unitId, state.options.units)
                    }
                val updated = state.copy(
                    purchaseSpecification = value,
                    purchaseUnitId = if (state.purchaseUnitIdAutoSelected) {
                        inferredPackageUnitId.orEmpty()
                    } else {
                        state.purchaseUnitId
                    },
                    issueUnitsPerStockUnit = inferredIssueFactor.orEmpty(),
                )
                refreshAutomaticConversion(updated)
                    .copy(fieldErrors = state.fieldErrors - "purchaseSpecification")
            }
        }

        fun onUnitConversionChange(value: String) = update("unitConversion") {
            it.copy(
                unitConversion = normalizeArchiveConversionRows(
                    value,
                    it.purchaseUnitId,
                    it.issueUnitId ?: it.unitId,
                    it.options.units,
                ),
                unitConversionAutoGenerated = false,
            )
        }

        private fun refreshAutomaticConversion(state: ArchiveEditUiState): ArchiveEditUiState {
            if (!state.unitConversionAutoGenerated && state.unitConversion.isNotBlank()) return state
            val generated = generateDefaultArchiveConversion(
                specification = state.purchaseSpecification,
                purchaseUnitId = state.purchaseUnitId,
                stockUnitId = state.issueUnitId ?: state.unitId,
                units = state.options.units,
            )
            val rows = state.unitConversion.split('\n').toMutableList()
            if (rows.isEmpty()) rows.add("")
            rows[0] = generated.orEmpty()
            val updatedRows = rows.joinToString("\n").trimEnd('\n')
            return state.copy(
                unitConversion = normalizeArchiveConversionRows(
                    updatedRows,
                    state.purchaseUnitId,
                    state.issueUnitId ?: state.unitId,
                    state.options.units,
                ),
                unitConversionAutoGenerated = generated != null,
            )
        }
        fun onMeasurementPrecisionChange(value: String) = update("measurementPrecision") { it.copy(measurementPrecision = value) }
        fun onBatchManagementChange(value: Boolean) { _uiState.update { it.copy(batchManagementEnabled = value) } }
        fun onDefaultShelfLifeValueChange(value: String) = update("defaultShelfLife") {
            it.copy(
                defaultShelfLifeValue = value,
                shelfLifeDays = defaultShelfLifeDays(value, it.defaultShelfLifeUnit),
            )
        }

        fun onDefaultShelfLifeUnitChange(value: String) = update("defaultShelfLifeUnit") {
            it.copy(
                defaultShelfLifeUnit = value,
                shelfLifeDays = defaultShelfLifeDays(it.defaultShelfLifeValue, value),
            )
        }
        fun createUnit(
            name: String,
            symbol: String,
            dimension: UnitDimension,
            factor: Double,
            onComplete: (Result<String>) -> Unit,
        ) {
            val cleanName = name.trim()
            val cleanSymbol = symbol.trim()
            if (cleanName.isBlank() || cleanSymbol.isBlank()) {
                onComplete(Result.failure(IllegalArgumentException("单位名称和显示符号不能为空。")))
                return
            }
            if (dimension != UnitDimension.COUNT && (!factor.isFinite() || factor <= 0.0)) {
                onComplete(Result.failure(IllegalArgumentException("换算基准必须是大于 0 的数字。")))
                return
            }
            viewModelScope.launch {
                try {
                    val existing = withContext(Dispatchers.IO) { unitRepository.all() }
                    if (existing.any {
                        it.name.equals(cleanName, ignoreCase = true) ||
                            it.symbol.equals(cleanSymbol, ignoreCase = true)
                    }) {
                        throw IllegalArgumentException("单位名称或显示符号已存在。")
                    }
                    val id = UUID.randomUUID().toString()
                    val unit = StockUnit(
                        id = UnitId(id),
                        code = "custom_" + id.replace("-", ""),
                        name = cleanName,
                        symbol = cleanSymbol,
                        dimension = dimension,
                        baseFactor = if (dimension == UnitDimension.COUNT) 1.0 else factor,
                        isBase = false,
                        isApproximate = false,
                        displayPrecision = if (dimension == UnitDimension.COUNT) 0 else 2,
                    )
                    withContext(Dispatchers.IO) { unitRepository.create(unit) }
                    _uiState.update { state ->
                        refreshAutomaticConversion(
                            state.copy(
                                options = state.options.copy(
                                    units = (state.options.units + unit).distinctBy { it.id.value },
                                ),
                                unitId = id,
                                unitIdAutoSelected = false,
                                fieldErrors = state.fieldErrors - "unit",
                            ),
                        )
                    }
                    onComplete(Result.success(id))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    onComplete(Result.failure(error))
                }
            }
        }

        fun createLocation(
            name: String,
            onComplete: (Result<String>) -> Unit,
        ) {
            val cleanName = name.trim()
            if (cleanName.isBlank()) {
                onComplete(Result.failure(IllegalArgumentException("库位名称不能为空。")))
                return
            }
            if (cleanName.length > 30) {
                onComplete(Result.failure(IllegalArgumentException("库位名称最多 30 个字。")))
                return
            }
            if (_uiState.value.options.locations.any { it.name.equals(cleanName, ignoreCase = true) }) {
                onComplete(Result.failure(IllegalArgumentException("该库位名称已存在。")))
                return
            }
            viewModelScope.launch {
                try {
                    val id = UUID.randomUUID().toString()
                    val location = StorageLocation(id = LocationId(id), name = cleanName)
                    when (val result = withContext(Dispatchers.IO) { inventoryRepository.saveLocation(location) }) {
                        is Outcome.Failure -> onComplete(
                            Result.failure(IllegalStateException(InventoryErrorMessages.describe(result.error))),
                        )
                        is Outcome.Success -> {
                            _uiState.update { state ->
                                state.copy(
                                    options = state.options.copy(
                                        locations = (state.options.locations + location)
                                            .distinctBy { it.id.value }
                                            .sortedBy { it.name },
                                    ),
                                    defaultLocationId = result.value.value,
                                    fieldErrors = state.fieldErrors - "location",
                                )
                            }
                            onComplete(Result.success(result.value.value))
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    onComplete(Result.failure(error))
                }
            }
        }

        fun onShelfLifeEnabledChange(value: Boolean) { _uiState.update { it.copy(shelfLifeEnabled = value) } }
        fun onShelfLifeCalculationMethodChange(value: String) = update("shelfLifeMethod") { it.copy(shelfLifeCalculationMethod = value) }
        fun onOpenedShelfLifeChange(value: String) = update("openedShelfLife") { it.copy(openedShelfLifeDays = value) }
        fun onTrackOpenedDateChange(value: Boolean) { _uiState.update { it.copy(trackOpenedDate = value) } }
        fun onSupplierNameChange(value: String) = update("supplierName") { it.copy(supplierName = value) }
        fun onPurchasePriceUnitChange(value: String) = update("purchasePriceUnit") { it.copy(purchasePriceUnit = value) }

        fun onLinkProductSelected(productId: String?) {
            _uiState.update { it.copy(linkProductId = productId, linkError = null, linkMessage = null) }
        }

        fun onLinkRatioChange(value: String) {
            _uiState.update { it.copy(linkRatio = value, linkError = null, linkMessage = null) }
        }

        fun onLinkDefaultChange(value: Boolean) {
            _uiState.update { it.copy(linkIsDefault = value, linkError = null, linkMessage = null) }
        }

        fun linkProduct() {
            val state = _uiState.value
            val archiveId = state.archiveId?.takeIf { it.isNotBlank() }
            if (state.isLinking) return
            if (archiveId == null) {
                _uiState.update { it.copy(linkError = "请先保存库存档案，再关联采购商品。") }
                return
            }
            val productId = state.linkProductId
            if (productId.isNullOrBlank()) {
                _uiState.update { it.copy(linkError = "请选择采购商品。") }
                return
            }
            val ratio = state.linkRatio.trim().toDoubleOrNull()
            if (ratio == null || !ratio.isFinite() || ratio <= 0.0) {
                _uiState.update { it.copy(linkError = "换算比必须是大于 0 的数字。") }
                return
            }
            viewModelScope.launch {
                _uiState.update { it.copy(isLinking = true, linkError = null, linkMessage = null) }
                when (val result = linkArchiveProduct(archiveId, productId, ratio, state.linkIsDefault)) {
                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(isLinking = false, linkError = InventoryErrorMessages.describe(result.error))
                        }
                    is Outcome.Success -> refreshLinks(archiveId, "已关联采购商品。")
                }
            }
        }

        fun unlinkProduct(productId: String) {
            val state = _uiState.value
            val archiveId = state.archiveId?.takeIf { it.isNotBlank() } ?: return
            if (state.isLinking) return
            viewModelScope.launch {
                _uiState.update { it.copy(isLinking = true, linkError = null, linkMessage = null) }
                when (val result = unlinkArchiveProduct(archiveId, productId)) {
                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(isLinking = false, linkError = InventoryErrorMessages.describe(result.error))
                        }
                    is Outcome.Success -> refreshLinks(archiveId, "已解除关联。")
                }
            }
        }

        private suspend fun refreshLinks(archiveId: String, message: String) {
            when (val result = archiveDetail(archiveId)) {
                is Outcome.Success ->
                    _uiState.update {
                        it.copy(
                            detail = result.value,
                            isLinking = false,
                            linkProductId = null,
                            linkRatio = "1",
                            linkIsDefault = false,
                            linkMessage = message,
                        )
                    }
                is Outcome.Failure ->
                    _uiState.update {
                        it.copy(isLinking = false, linkError = InventoryErrorMessages.describe(result.error))
                    }
            }
        }

        private fun update(
            field: String,
            transform: (ArchiveEditUiState) -> ArchiveEditUiState,
        ) {
            _uiState.update { state -> transform(state).copy(fieldErrors = state.fieldErrors - field) }
        }

        fun save() {
            val state = _uiState.value
            if (state.isSaving) return
            val errors = validate(state)
            if (errors.isNotEmpty()) {
                _uiState.update { it.copy(fieldErrors = errors, error = null) }
                return
            }
            val unit = state.options.units.firstOrNull { it.id.value == state.unitId }
            if (unit == null) {
                _uiState.update { it.copy(fieldErrors = mapOf("unit" to "请选择库存单位。")) }
                return
            }
            viewModelScope.launch {
                _uiState.update { it.copy(isSaving = true, fieldErrors = emptyMap(), error = null) }
                when (val result = saveArchive(state.toArchive(unit))) {
                    is Outcome.Success -> {
                        val product = state.detail?.links?.firstOrNull()?.product
                        if (product == null) {
                            val queued = enqueueScannedArchive(state, result.value, unit)
                            _uiState.update {
                                it.copy(
                                    isSaving = false,
                                    archiveId = if (queued) it.archiveId else result.value,
                                    savedId = result.value.takeIf { queued },
                                    error = if (queued) null else "库存档案已保存，但加入待入库清单失败，请重试。",
                                )
                            }
                        } else {
                            val updatedProduct = product.copy(
                                brand = state.brand.trim().takeIf { it.isNotEmpty() },
                                packageLabel = state.packageLabel.trim().takeIf { it.isNotEmpty() },
                                supplierId = state.supplierId.trim().takeIf { it.isNotEmpty() },
                                shelfLifeDays = state.shelfLifeDays.trim().toIntOrNull(),
                                storageNote = state.storageNote.trim().takeIf { it.isNotEmpty() },
                                lastUnitPriceMinor = state.purchasePrice.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()?.let { (it * 100.0).toLong() },
                            )
                            when (val productResult = inventoryRepository.saveProduct(updatedProduct)) {
                                is Outcome.Success -> {
                                    val queued = enqueueScannedArchive(state, result.value, unit)
                                    _uiState.update {
                                        it.copy(
                                            isSaving = false,
                                            archiveId = if (queued) it.archiveId else result.value,
                                            savedId = result.value.takeIf { queued },
                                            error = if (queued) null else "库存档案已保存，但加入待入库清单失败，请重试。",
                                        )
                                    }
                                }
                                is Outcome.Failure -> _uiState.update {
                                    it.copy(isSaving = false, error = InventoryErrorMessages.describe(productResult.error))
                                }
                            }
                        }
                    }

                    is Outcome.Failure -> {
                        val fieldError = fieldErrorOf(result.error)
                        if (fieldError == null) {
                            _uiState.update {
                                it.copy(
                                    isSaving = false,
                                    error = InventoryErrorMessages.describe(result.error),
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(isSaving = false, fieldErrors = mapOf(fieldError))
                            }
                        }
                    }
                }
            }
        }

        private suspend fun enqueueScannedArchive(
            state: ArchiveEditUiState,
            archiveId: String,
            unit: StockUnit,
        ): Boolean {
            if (barcodeParam.isNullOrBlank()) return true
            val repository = pendingStockRepository ?: return false
            return runCatching {
                repository.addOrIncrement(
                    PendingStockDraft(
                        archiveId = archiveId,
                        name = state.name.trim(),
                        brand = state.brand.trim().takeIf { it.isNotEmpty() },
                        categoryName = state.categoryLabel,
                        specification = state.packageLabel.trim().takeIf { it.isNotEmpty() },
                        imageUri = state.imageUri.trim().takeIf { it.isNotEmpty() },
                        stockUnitId = unit.id.value,
                    ),
                )
            }.isSuccess
        }

        private fun validate(state: ArchiveEditUiState): Map<String, String> {
            val errors = mutableMapOf<String, String>()
            val name = state.name.trim()
            when {
                name.isEmpty() -> errors["name"] = "请输入中文名称。"
                name.length > 40 -> errors["name"] = "中文名称最多 40 个字。"
            }
            if (state.unitId.isBlank()) errors["unit"] = "请选择库存单位。"
            validateArchiveConversionRows(state.unitConversion, state.options.units)?.let {
                errors["unitConversion"] = it
            }
            val precision = state.measurementPrecision.trim()
            if (precision.isNotEmpty() && (precision.toIntOrNull() == null || precision.toInt() !in 0..6)) {
                errors["measurementPrecision"] = "库存数量精度必须是 0 到 6 之间的整数。"
            }
            val cu = state.capacityUnitPerStockUnit.trim().toDoubleOrNull()
            if (cu == null || !cu.isFinite() || cu <= 0.0) errors["capacityUnitPerStockUnit"] = "CU 系数必须是大于 0 的数字。"
            val defaultShelfLife = state.defaultShelfLifeValue.trim()
            if (defaultShelfLife.isNotEmpty() && (defaultShelfLife.toIntOrNull() == null || defaultShelfLife.toInt() <= 0)) {
                errors["defaultShelfLife"] = "默认保质期必须是大于 0 的整数。"
            } else if (defaultShelfLife.isNotEmpty() &&
                defaultShelfLifeDays(defaultShelfLife, state.defaultShelfLifeUnit).isBlank()
            ) {
                errors["defaultShelfLife"] = "换算后的保质期天数超出可保存范围。"
            }
            val shelfLife = state.shelfLifeDays.trim()
            if (shelfLife.isNotEmpty() && (shelfLife.toIntOrNull() == null || shelfLife.toInt() < 0)) {
                errors["shelfLife"] = "保质期必须是大于等于 0 的整数。"
            }
            val price = state.purchasePrice.trim()
            if (price.isNotEmpty() && (price.toDoubleOrNull() == null || !price.toDouble().isFinite() || price.toDouble() < 0.0)) {
                errors["price"] = "采购价格必须是大于等于 0 的数字。"
            }
            val minimum = amountError(state.minimumStock, "最低库存", errors, "minimum")
            val target = amountError(state.targetStock, "目标库存", errors, "target")
            if (minimum != null && target != null && target < minimum) {
                errors["target"] = "目标库存不能低于最低库存。"
            }
            if (state.issueUnitId != null) {
                val factor = state.issueUnitsPerStockUnit.trim().toDoubleOrNull()
                if (factor == null || !factor.isFinite() || factor <= 0.0) {
                    errors["issueUnitsPerStockUnit"] = "无法从商品规格识别领用数量，请检查规格、库存单位和领用单位。"
                }
            }
            if (state.kind == ArchiveKind.SAUCE && state.sauceId.isNullOrBlank()) {
                errors["sauce"] = "酱汁档案必须选择一个酱汁。"
            }
            return errors
        }

        /** 数量字段校验：空值合法（表示未设置），非数字或负数给出字段级文案。 */
        private fun amountError(
            raw: String,
            label: String,
            errors: MutableMap<String, String>,
            field: String,
        ): Double? {
            val text = raw.trim()
            if (text.isEmpty()) return null
            val value = text.toDoubleOrNull()
            when {
                value == null -> errors[field] = "${label}必须是数字。"
                !value.isFinite() || value < 0.0 -> errors[field] = "${label}不能为负数。"
            }
            return value
        }

        private fun fieldErrorOf(error: CulinaryError): Pair<String, String>? =
            when (error) {
                is CulinaryError.Validation ->
                    when (error.field) {
                        "name" ->
                            "name" to
                                if (error.rule.contains("already exists")) {
                                    "已存在同名档案，请换一个名称。"
                                } else if (error.rule.contains("40")) {
                                    "中文名称最多 40 个字。"
                                } else {
                                    "请输入中文名称。"
                                }

                        "minimumStock" -> "minimum" to "最低库存必须是大于等于 0 的数字。"
                        "targetStock" ->
                            "target" to
                                if (error.rule.contains("below minimum")) {
                                    "目标库存不能低于最低库存。"
                                } else {
                                    "目标库存必须是大于等于 0 的数字。"
                                }

                        "issueUnitsPerStockUnit" -> "issueUnitsPerStockUnit" to "每库存单位可领用数量必须大于 0。"
                        "sauceId" -> "sauce" to "酱汁档案必须选择一个酱汁。"
                        "categoryId" -> "category" to "所选分类不属于库存分类，请重新选择。"
                        else -> null
                    }

                else -> null
            }
    }

internal fun defaultShelfLifeDays(value: String, unit: String): String {
    val amount = value.trim().toLongOrNull()?.takeIf { it > 0L } ?: return ""
    val multiplier = when (unit) {
        "DAY" -> 1L
        "YEAR" -> 365L
        else -> 30L
    }
    if (amount > Int.MAX_VALUE.toLong() / multiplier) return ""
    return (amount * multiplier).toString()
}

private fun ArchiveEditUiState.toArchive(unit: StockUnit): InventoryArchive =
    InventoryArchive(
        id = archiveId.orEmpty(),
        name = name.trim(),
        englishName = englishName.trim().takeIf { it.isNotEmpty() },
        categoryId = categoryId,
        kind = kind,
        sauceId = sauceId?.takeIf { it.isNotBlank() },
        stockUnit = unit,
        issueUnitId = issueUnitId?.takeIf { it.isNotBlank() },
        issueUnitSymbol = issueUnitId
            ?.takeIf { it.isNotBlank() }
            ?.let { selectedId -> options.units.firstOrNull { it.id.value == selectedId }?.symbol },
        issueUnitsPerStockUnit = issueUnitId?.takeIf { it.isNotBlank() }?.let {
            issueUnitsPerStockUnit.trim().toDoubleOrNull()
        },
        capacityUnitPerStockUnit = capacityUnitPerStockUnit.trim().toDoubleOrNull() ?: 1.0,
        minimumStock = minimumStock.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
        targetStock = targetStock.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
        imageUri = imageUri.trim().takeIf { it.isNotEmpty() },
        storageMethod = storageMethod.trim().takeIf { it.isNotEmpty() },
        storageTemperature = storageTemperature.trim().takeIf { it.isNotEmpty() },
        defaultLocationId = defaultLocationId?.let { LocationId(it) },
        description = description.trim().takeIf { it.isNotEmpty() },
        brand = brand.trim().takeIf { it.isNotEmpty() },
        productSpecification = packageLabel.trim().takeIf { it.isNotEmpty() },
        productCode = productCode.trim().takeIf { it.isNotEmpty() },
        barcode = barcode.trim().takeIf { it.isNotEmpty() },
        purchaseUnitId = purchaseUnitId.trim().takeIf { it.isNotEmpty() },
        purchaseSpecification = purchaseSpecification.trim().takeIf { it.isNotEmpty() },
        unitConversion = unitConversion.trim().takeIf { it.isNotEmpty() },
        measurementPrecision = measurementPrecision.trim().toIntOrNull(),
        batchManagementEnabled = batchManagementEnabled,
        defaultShelfLifeValue = defaultShelfLifeValue.trim().toIntOrNull(),
        defaultShelfLifeUnit = if (defaultShelfLifeValue.isBlank()) null else com.culinary.core.domain.model.DefaultShelfLifeUnit.entries.firstOrNull { it.name == defaultShelfLifeUnit },
        shelfLifeEnabled = shelfLifeEnabled,
        shelfLifeCalculationMethod = shelfLifeCalculationMethod.trim().takeIf { it.isNotEmpty() },
        shelfLifeDays = shelfLifeDays.trim().toIntOrNull(),
        openedShelfLifeDays = openedShelfLifeDays.trim().toIntOrNull(),
        trackOpenedDate = trackOpenedDate,
        supplierName = supplierName.trim().takeIf { it.isNotEmpty() },
        purchasePriceMinor = purchasePrice.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()?.let { (it * 100.0).toLong() },
        purchasePriceUnit = purchasePriceUnit.trim().takeIf { it.isNotEmpty() },
    )

@Composable
fun ArchiveEditRoute(
    onSaved: (String) -> Unit,
    onBack: () -> Unit,
    onScanBarcode: () -> Unit,
    viewModel: ArchiveEditViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.savedId) {
        state.savedId?.let(onSaved)
    }
    ArchiveEditScreen(
        state = state,
        onBack = onBack,
        onScanBarcode = onScanBarcode,
        onSave = viewModel::save,
        onNameChange = viewModel::onNameChange,
        onEnglishNameChange = viewModel::onEnglishNameChange,
        onCategoryChange = viewModel::onCategoryChange,
        onUnitChange = viewModel::onUnitChange,
        onIssueUnitChange = viewModel::onIssueUnitChange,
        onIssueUnitsPerStockUnitChange = viewModel::onIssueUnitsPerStockUnitChange,
        onCreateUnit = viewModel::createUnit,
        onCapacityUnitPerStockUnitChange = viewModel::onCapacityUnitPerStockUnitChange,
        onMinimumStockChange = viewModel::onMinimumStockChange,
        onTargetStockChange = viewModel::onTargetStockChange,
        onStorageMethodChange = viewModel::onStorageMethodChange,
        onStorageTemperatureChange = viewModel::onStorageTemperatureChange,
        onLocationChange = viewModel::onLocationChange,
        onCreateLocation = viewModel::createLocation,
        onDescriptionChange = viewModel::onDescriptionChange,
        onImageUriChange = viewModel::onImageUriChange,
        onSauceChange = viewModel::onSauceChange,
        onBrandChange = viewModel::onBrandChange,
        onPackageLabelChange = viewModel::onPackageLabelChange,
        onDefaultShelfLifeValueChange = viewModel::onDefaultShelfLifeValueChange,
        onDefaultShelfLifeUnitChange = viewModel::onDefaultShelfLifeUnitChange,
        onStorageNoteChange = viewModel::onStorageNoteChange,
        onPurchasePriceChange = viewModel::onPurchasePriceChange,
        onProductCodeChange = viewModel::onProductCodeChange,
        onBarcodeChange = viewModel::onBarcodeChange,
        onPurchaseUnitIdChange = viewModel::onPurchaseUnitIdChange,
        onPurchaseSpecificationChange = viewModel::onPurchaseSpecificationChange,
        onUnitConversionChange = viewModel::onUnitConversionChange,
        onMeasurementPrecisionChange = viewModel::onMeasurementPrecisionChange,
        onBatchManagementChange = viewModel::onBatchManagementChange,
        onShelfLifeEnabledChange = viewModel::onShelfLifeEnabledChange,
        onShelfLifeCalculationMethodChange = viewModel::onShelfLifeCalculationMethodChange,
        onOpenedShelfLifeChange = viewModel::onOpenedShelfLifeChange,
        onTrackOpenedDateChange = viewModel::onTrackOpenedDateChange,
        onSupplierNameChange = viewModel::onSupplierNameChange,
        onPurchasePriceUnitChange = viewModel::onPurchasePriceUnitChange,
        onLinkProductSelected = viewModel::onLinkProductSelected,
        onLinkRatioChange = viewModel::onLinkRatioChange,
        onLinkDefaultChange = viewModel::onLinkDefaultChange,
        onLinkProduct = viewModel::linkProduct,
        onUnlinkProduct = viewModel::unlinkProduct,
    )
}

private sealed interface EditPicker {
    data object Category : EditPicker

    data object Unit : EditPicker

    data object IssueUnit : EditPicker

    data object Location : EditPicker

    data object Sauce : EditPicker

    data object Product : EditPicker

    data object PurchaseUnit : EditPicker

    data object ShelfLifeCalculation : EditPicker

    data object DefaultShelfLifeUnit : EditPicker
}

private data class PickerOption(
    val id: String,
    val label: String,
)

@Suppress("LongMethod", "LongParameterList") // 表单字段与回调一一对应，拆开只会增加传递层级。
@Composable
private fun ArchiveEditScreen(
    state: ArchiveEditUiState,
    onBack: () -> Unit,
    onScanBarcode: () -> Unit,
    onSave: () -> Unit,
    onNameChange: (String) -> Unit,
    onEnglishNameChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onUnitChange: (String) -> Unit,
    onIssueUnitChange: (String?) -> Unit,
    onIssueUnitsPerStockUnitChange: (String) -> Unit,
    onCreateUnit: (String, String, UnitDimension, Double, (Result<String>) -> Unit) -> Unit,
    onCapacityUnitPerStockUnitChange: (String) -> Unit,
    onMinimumStockChange: (String) -> Unit,
    onTargetStockChange: (String) -> Unit,
    onStorageMethodChange: (String) -> Unit,
    onStorageTemperatureChange: (String) -> Unit,
    onLocationChange: (String?) -> Unit,
    onCreateLocation: (String, (Result<String>) -> Unit) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onImageUriChange: (String) -> Unit,
    onSauceChange: (String?) -> Unit,
    onBrandChange: (String) -> Unit,
    onPackageLabelChange: (String) -> Unit,
    onDefaultShelfLifeValueChange: (String) -> Unit,
    onDefaultShelfLifeUnitChange: (String) -> Unit,
    onStorageNoteChange: (String) -> Unit,
    onPurchasePriceChange: (String) -> Unit,
    onProductCodeChange: (String) -> Unit,
    onBarcodeChange: (String) -> Unit,
    onPurchaseUnitIdChange: (String) -> Unit,
    onPurchaseSpecificationChange: (String) -> Unit,
    onUnitConversionChange: (String) -> Unit,
    onMeasurementPrecisionChange: (String) -> Unit,
    onBatchManagementChange: (Boolean) -> Unit,
    onShelfLifeEnabledChange: (Boolean) -> Unit,
    onShelfLifeCalculationMethodChange: (String) -> Unit,
    onOpenedShelfLifeChange: (String) -> Unit,
    onTrackOpenedDateChange: (Boolean) -> Unit,
    onSupplierNameChange: (String) -> Unit,
    onPurchasePriceUnitChange: (String) -> Unit,
    onLinkProductSelected: (String?) -> Unit,
    onLinkRatioChange: (String) -> Unit,
    onLinkDefaultChange: (Boolean) -> Unit,
    onLinkProduct: () -> Unit,
    onUnlinkProduct: (String) -> Unit,
) {
    var picker by remember { mutableStateOf<EditPicker?>(null) }
    val context = LocalContext.current.applicationContext
    val imageUri = state.imageUri.takeIf { it.isNotBlank() }
    val imageBytes by produceState<ByteArray?>(initialValue = null, key1 = imageUri) {
        value = withContext(Dispatchers.IO) {
            imageUri?.let { uri ->
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                }.getOrNull()
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        ArchiveEditorTopBar(
            title = if (state.isNew) "新建库存档案" else "编辑库存档案",
            onBack = onBack,
            onCancel = onBack,
            onSave = onSave,
            isSaving = state.isSaving,
            canSave = !state.isLoading,
        )
        state.error?.let { message ->
            ErrorBanner(
                message = message,
                modifier =
                    Modifier.padding(
                        start = CulinarySpacing.pageHorizontal,
                        end = CulinarySpacing.pageHorizontal,
                        top = CulinarySpacing.sm,
                    ),
            )
        }
        if (state.isLoading) {
            LoadingRows()
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm),
            ) {
                InventoryArchiveHeading(
                    categoryLabel = state.categoryLabel.orEmpty(),
                    chineseTitle = state.name,
                    englishTitle = state.englishName,
                    description = null,
                )
                val launchImagePicker = rememberInventoryArchiveImagePicker(onImageUriChange)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
                ) {
                    val bitmap = remember(imageBytes) {
                        imageBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "物品图片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(112.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(CulinarySpacing.xxs)) {
                        Text("物品图片", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.sm)) {
                            CulinaryTextButton(text = if (imageUri == null) "添加图片" else "更换图片", onClick = launchImagePicker)
                            if (imageUri != null) CulinaryTextButton(text = "移除图片", onClick = { onImageUriChange("") }, danger = true)
                        }
                    }
                }
                ArchiveEditorSectionHeader(
                    index = "",
                    english = "BASIC INFORMATION",
                    title = "基本信息",
                    showRule = false,
                    topPadding = 0.dp,
                    titleTopPadding = CulinarySpacing.sm,
                )
                InventoryArchiveEditField("中文名称", state.name, onNameChange, "输入中文名称", state.fieldErrors["name"])
                InventoryArchiveEditField("英文名称", state.englishName, onEnglishNameChange, "输入英文名称")
                InventoryArchiveEditField("品牌", state.brand, onBrandChange, "输入品牌")
                EditPickerField(
                    label = "所属分类",
                    value = state.categoryLabel,
                    placeholder = "未指定分类",
                    error = state.fieldErrors["category"],
                    onClick = { picker = EditPicker.Category },
                )
                InventoryArchiveEditField("商品规格", state.packageLabel, onPackageLabelChange, "例如：1 kg / 块")
                InventoryArchiveEditField("容量系数（CU / 库存单位）", state.capacityUnitPerStockUnit, onCapacityUnitPerStockUnitChange, "例如：1", state.fieldErrors["capacityUnitPerStockUnit"])
                ArchiveEditReadOnlyRow("商品编码", state.productCode.ifBlank { "保存档案后自动生成" })
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Text("条码", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
                    ArchiveEditorInlineField(value = state.barcode, onValueChange = onBarcodeChange, placeholder = "填写商品条码", modifier = Modifier.weight(1f))
                }
                if (state.kind == ArchiveKind.SAUCE) {
                    EditPickerField(
                        label = "关联酱汁",
                        value = state.sauceLabel,
                        placeholder = "请选择酱汁",
                        error = state.fieldErrors["sauce"],
                        onClick = { picker = EditPicker.Sauce },
                    )
                }
                ArchiveEditorSectionHeader(index = "", english = "UNIT & MEASUREMENT", title = "规格与计量")
                EditPickerField(
                    label = "库存单位",
                    value = state.unitLabel,
                    placeholder = "请选择库存单位",
                    error = state.fieldErrors["unit"],
                    compact = true,
                    onClick = { picker = EditPicker.Unit },
                )
                EditPickerField(
                    label = "领用单位",
                    value = state.issueUnitLabel,
                    placeholder = "不设置则沿用两级计量",
                    error = state.fieldErrors["issueUnit"],
                    compact = true,
                    onClick = { picker = EditPicker.IssueUnit },
                )
                if (state.issueUnitId != null) {
                    ArchiveEditReadOnlyRow(
                        "领用数量",
                        state.issueUnitsPerStockUnit.takeIf { it.isNotBlank() } ?: "无法从规格识别",
                    )
                }
                state.options.units.firstOrNull { it.id.value == state.unitId }?.let { unit ->
                    ArchiveEditReadOnlyRow("计量维度", unit.dimension.name)
                    if (unit.isApproximate) ArchiveEditReadOnlyRow("换算属性", "近似换算")
                }
                EditPickerField(
                    label = "采购单位",
                    value = state.purchaseUnitLabel,
                    placeholder = "请选择采购单位",
                    error = state.fieldErrors["purchaseUnit"],
                    onClick = { picker = EditPicker.PurchaseUnit },
                )
                InventoryArchiveEditField("采购规格", state.purchaseSpecification, onPurchaseSpecificationChange, "例如：1 kg / 块")
                UnitConversionEditor(
                    value = state.unitConversion,
                    onValueChange = onUnitConversionChange,
                    error = state.fieldErrors["unitConversion"],
                    showSpecificationMismatch = hasUnconvertibleArchiveSpecification(
                        specification = state.purchaseSpecification,
                        purchaseUnitId = state.purchaseUnitId,
                        stockUnitId = state.issueUnitId ?: state.unitId,
                        units = state.options.units,
                    ),
                )
                InventoryArchiveEditField(
                    "数量精度",
                    state.measurementPrecision,
                    onMeasurementPrecisionChange,
                    "小数位数",
                    state.fieldErrors["measurementPrecision"],
                )
                ArchiveEditorSectionHeader(index = "", english = "INVENTORY MANAGEMENT", title = "库存管理")
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("最低库存", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ArchiveEditorInlineField(value = state.minimumStock, onValueChange = onMinimumStockChange, placeholder = "未设置", keyboardType = KeyboardType.Decimal)
                        state.fieldErrors["minimum"]?.let { InlineError(message = it) }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("目标库存", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ArchiveEditorInlineField(value = state.targetStock, onValueChange = onTargetStockChange, placeholder = "未设置", keyboardType = KeyboardType.Decimal)
                        state.fieldErrors["target"]?.let { InlineError(message = it) }
                    }
                }
                EditPickerField(
                    label = "默认存放位置",
                    value = state.locationLabel,
                    placeholder = "未指定库位",
                    error = state.fieldErrors["location"],
                    onClick = { picker = EditPicker.Location },
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("批次管理", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.batchManagementEnabled, onCheckedChange = onBatchManagementChange)
                }
                ArchiveEditorSectionHeader(index = "", english = "SHELF LIFE & STORAGE", title = "保质期与储存")
                InventoryArchiveEditField("默认保质期", state.defaultShelfLifeValue, onDefaultShelfLifeValueChange, "输入期限数值", state.fieldErrors["defaultShelfLife"])
                EditPickerField(
                    label = "期限单位",
                    value = when (state.defaultShelfLifeUnit) { "DAY" -> "天"; "YEAR" -> "年"; else -> "个月" },
                    placeholder = "选择单位", error = null,
                    onClick = { picker = EditPicker.DefaultShelfLifeUnit },
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("保质期管理", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.shelfLifeEnabled, onCheckedChange = onShelfLifeEnabledChange)
                }
                EditPickerField(
                    label = "计算方式",
                    value = state.shelfLifeCalculationMethod.takeIf { it.isNotBlank() },
                    placeholder = "请选择计算方式",
                    error = state.fieldErrors["shelfLifeMethod"],
                    onClick = { picker = EditPicker.ShelfLifeCalculation },
                )
                ArchiveEditReadOnlyRow(
                    "保质期时长",
                    state.shelfLifeDays.takeIf { it.isNotBlank() }?.let { "$it 天" } ?: "根据默认保质期自动计算",
                )
                InventoryArchiveEditField("开封后保质期", state.openedShelfLifeDays, onOpenedShelfLifeChange, "输入天数")
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("记录开封日期", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.trackOpenedDate, onCheckedChange = onTrackOpenedDateChange)
                }
                InventoryArchiveEditField("储存方式", state.storageMethod, onStorageMethodChange, "例如：冷藏")
                InventoryArchiveEditField("储存温度", state.storageTemperature, onStorageTemperatureChange, "例如：0–4°C")
                ArchiveEditorSectionHeader(index = "", english = "PURCHASING INFORMATION", title = "采购信息")
                InventoryArchiveEditField("默认供应商", state.supplierName, onSupplierNameChange, "输入供应商名称")
                InventoryArchiveEditField("采购价格", state.purchasePrice, onPurchasePriceChange, "输入单价", state.fieldErrors["price"])
                InventoryArchiveEditField("价格单位", state.purchasePriceUnit, onPurchasePriceUnitChange, "例如：元 / 块")
                val archiveDetail = state.detail
                ArchiveEditorSectionHeader(index = "", english = "LINKED PRODUCTS", title = "关联采购商品")
                if (archiveDetail?.links.isNullOrEmpty()) {
                    ArchiveEditReadOnlyRow("关联采购商品", "尚未关联")
                } else {
                    archiveDetail!!.links.forEach { link ->
                        link.product.sku?.let { ArchiveEditReadOnlyRow("商品编码", it) }
                        link.product.brand?.let { ArchiveEditReadOnlyRow("品牌", it) }
                        link.product.packageLabel?.let { ArchiveEditReadOnlyRow("包装规格", it) }
                        link.product.shelfLifeDays?.let { ArchiveEditReadOnlyRow("商品保质期", "$it 天") }
                        link.product.storageNote?.let { ArchiveEditReadOnlyRow("商品储存备注", it) }
                        ArchiveEditReadOnlyRow(
                            link.product.name,
                            "${formatAmount(link.product.contentQty)} ${link.product.contentUnit.symbol} · 换算 ${formatAmount(link.conversionRatio)} ${archiveDetail.archive.stockUnit.symbol}" +
                                if (link.isDefault) " · 默认商品" else "",
                        )
                        CulinaryTextButton(
                            text = "解除关联",
                            onClick = { onUnlinkProduct(link.product.id.value) },
                            enabled = !state.isLinking,
                            danger = true,
                        )
                    }
                }
                if (state.isNew) {
                    ArchiveEditReadOnlyRow("商品关联", "保存档案后可关联采购商品")
                } else {
                    EditPickerField(
                        label = "选择采购商品",
                        value = state.linkProductLabel,
                        placeholder = "请选择未关联商品",
                        error = state.linkError,
                        onClick = { picker = EditPicker.Product },
                    )
                    ArchiveEditorInlineField(
                        value = state.linkRatio,
                        onValueChange = onLinkRatioChange,
                        placeholder = "换算比，默认 1",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("设为默认采购商品", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "默认商品用于入库时预选",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = state.linkIsDefault, onCheckedChange = onLinkDefaultChange)
                    }
                    CulinaryTextButton(
                        text = if (state.isLinking) "处理中" else "＋ 关联采购商品",
                        onClick = onLinkProduct,
                        enabled = !state.isLinking && state.linkProductId != null,
                    )
                }
                state.linkMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(vertical = CulinarySpacing.xs),
                    )
                }
                ArchiveEditorSectionHeader(index = "", english = "ARCHIVE NOTES", title = "备注")
                ArchiveEditorInlineField(
                    value = state.description,
                    onValueChange = onDescriptionChange,
                    placeholder = "添加档案备注",
                    singleLine = false,
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(CulinarySpacing.xl))
            }
        }
    }

    when (val current = picker) {
        null -> Unit

        is EditPicker.Category ->
            InventoryCategoryPathPickerDialog(
                categories = state.options.categories,
                selectedId = state.categoryId,
                onDismiss = { picker = null },
                onSelect = { id ->
                    onCategoryChange(id)
                    picker = null
                },
            )

        is EditPicker.Unit ->
            UnitDimensionPickerDialog(
                title = "选择库存单位",
                units = state.options.units,
                selectedId = state.unitId,
                allowNone = false,
                onDismiss = { picker = null },
                onCreateUnit = onCreateUnit,
                onSelect = { id ->
                    id?.let(onUnitChange)
                    picker = null
                },
            )

        is EditPicker.IssueUnit ->
            UnitDimensionPickerDialog(
                title = "选择领用单位",
                units = state.options.units,
                selectedId = state.issueUnitId.orEmpty(),
                allowNone = true,
                onDismiss = { picker = null },
                onCreateUnit = onCreateUnit,
                onSelect = { id ->
                    onIssueUnitChange(id)
                    picker = null
                },
            )

        is EditPicker.Location ->
            OptionPickerDialog(
                title = "选择默认库位",
                options = state.options.locations.sortedBy { it.name }.map { PickerOption(it.id.value, it.name) },
                selectedId = state.defaultLocationId,
                allowNone = true,
                onDismiss = { picker = null },
                searchPlaceholder = "搜索库位",
                createActionLabel = "新建库位",
                onCreate = onCreateLocation,
                onSelect = { id ->
                    onLocationChange(id)
                    picker = null
                },
            )

        is EditPicker.PurchaseUnit ->
            UnitDimensionPickerDialog(
                title = "选择采购单位",
                units = state.options.units,
                selectedId = state.purchaseUnitId,
                allowNone = true,
                onDismiss = { picker = null },
                onSelect = { id ->
                    onPurchaseUnitIdChange(id.orEmpty())
                    picker = null
                },
            )

        is EditPicker.DefaultShelfLifeUnit ->
            OptionPickerDialog(
                title = "选择默认保质期单位",
                options = listOf(PickerOption("DAY", "天"), PickerOption("MONTH", "个月"), PickerOption("YEAR", "年")),
                selectedId = state.defaultShelfLifeUnit, allowNone = false,
                onDismiss = { picker = null },
                onSelect = { id -> id?.let(onDefaultShelfLifeUnitChange); picker = null },
            )

        is EditPicker.ShelfLifeCalculation ->
            OptionPickerDialog(
                title = "选择保质期计算方式",
                options = listOf(
                    PickerOption("PRODUCTION_DATE", "生产日期起算"),
                    PickerOption("RECEIPT_DATE", "入库日期起算"),
                    PickerOption("OPENED_DATE", "开封日期起算"),
                ),
                selectedId = state.shelfLifeCalculationMethod,
                allowNone = false,
                onDismiss = { picker = null },
                onSelect = { id ->
                    id?.let(onShelfLifeCalculationMethodChange)
                    picker = null
                },
            )
        is EditPicker.Product ->
            OptionPickerDialog(
                title = "选择采购商品",
                options = state.options.products
                    .filterNot { product -> state.detail?.links?.any { it.product.id == product.id } == true }
                    .map { product ->
                        PickerOption(
                            product.id.value,
                            product.sku?.let { "${product.name} · $it" } ?: product.name,
                        )
                    },
                selectedId = state.linkProductId,
                allowNone = false,
                onDismiss = { picker = null },
                onSelect = { id ->
                    onLinkProductSelected(id)
                    picker = null
                },
            )

        is EditPicker.Sauce ->
            OptionPickerDialog(
                title = "选择酱汁",
                options = state.options.sauces.sortedBy { it.name }.map { PickerOption(it.id, it.name) },
                selectedId = state.sauceId,
                allowNone = false,
                onDismiss = { picker = null },
                onSelect = { id ->
                    onSauceChange(id)
                    picker = null
                },
            )
    }
}

private data class ParsedArchiveConversionRow(
    val from: StockUnit,
    val to: StockUnit,
    val factor: java.math.BigDecimal,
)

private fun parseArchiveConversionRows(
    expression: String,
    units: List<StockUnit>,
): List<ParsedArchiveConversionRow>? {
    val pattern = Regex(
        """^\s*([0-9]+(?:[.,][0-9]+)?)\s*(.+?)\s*=\s*([0-9]+(?:[.,][0-9]+)?)\s*(.+?)\s*$""",
    )
    fun resolve(label: String): StockUnit? =
        units.filter {
            label.trim().equals(it.symbol, ignoreCase = true) ||
                label.trim().equals(it.name, ignoreCase = true) ||
                label.trim().equals(it.code, ignoreCase = true)
        }.singleOrNull()

    val rows = mutableListOf<ParsedArchiveConversionRow>()
    expression.lineSequence().forEach { raw ->
        if (raw.isBlank()) return@forEach
        val match = pattern.matchEntire(raw.trim()) ?: return null
        val left = match.groupValues[1].replace(',', '.').toBigDecimalOrNull()
            ?.takeIf { it > java.math.BigDecimal.ZERO } ?: return null
        val right = match.groupValues[3].replace(',', '.').toBigDecimalOrNull()
            ?.takeIf { it > java.math.BigDecimal.ZERO } ?: return null
        val from = resolve(match.groupValues[2]) ?: return null
        val to = resolve(match.groupValues[4]) ?: return null
        if (from.id == to.id) return null
        val factor = right.divide(left, 18, java.math.RoundingMode.HALF_UP)
        if (factor <= java.math.BigDecimal.ZERO) return null
        rows += ParsedArchiveConversionRow(from, to, factor)
    }
    return rows
}

private fun validateArchiveConversionRows(
    expression: String,
    units: List<StockUnit>,
): String? {
    if (expression.isBlank()) return null
    val rows = parseArchiveConversionRows(expression, units)
        ?: return "换算关系格式或单位无法识别，请检查每一行。"
    if (rows.isEmpty()) return null

    val adjacency = mutableMapOf<String, MutableList<Pair<String, Double>>>()
    rows.forEach { row ->
        val factor = row.factor.toDouble()
        adjacency.getOrPut(row.from.id.value) { mutableListOf() }.add(row.to.id.value to factor)
        adjacency.getOrPut(row.to.id.value) { mutableListOf() }.add(row.from.id.value to (1.0 / factor))
    }
    val factors = mutableMapOf<String, Double>()
    adjacency.keys.forEach { start ->
        if (start in factors) return@forEach
        factors[start] = 1.0
        val queue = ArrayDeque<String>()
        queue.add(start)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            adjacency[current].orEmpty().forEach { (next, edgeFactor) ->
                val candidate = factors.getValue(current) * edgeFactor
                val existing = factors[next]
                if (existing == null) {
                    factors[next] = candidate
                    queue.add(next)
                } else {
                    val tolerance = maxOf(1e-9, maxOf(kotlin.math.abs(existing), kotlin.math.abs(candidate)) * 1e-8)
                    if (kotlin.math.abs(existing - candidate) > tolerance) {
                        return "换算关系互相矛盾，请检查重复关系和数量。"
                    }
                }
            }
        }
    }
    return null
}

/** Reorders a complete chain from the selected purchase unit toward the stock base unit. */
private fun normalizeArchiveConversionRows(
    expression: String,
    purchaseUnitId: String,
    stockUnitId: String,
    units: List<StockUnit>,
): String {
    if (purchaseUnitId.isBlank() || stockUnitId.isBlank() || purchaseUnitId == stockUnitId) return expression
    if (expression.split('\n').any { it.isBlank() }) return expression
    val rows = parseArchiveConversionRows(expression, units) ?: return expression
    if (rows.isEmpty()) return expression

    val remaining = rows.toMutableList()
    val ordered = mutableListOf<String>()
    var currentId = purchaseUnitId
    while (currentId != stockUnitId && remaining.isNotEmpty()) {
        val index = remaining.indexOfFirst { it.from.id.value == currentId || it.to.id.value == currentId }
        if (index < 0) return expression
        val row = remaining.removeAt(index)
        val forward = row.from.id.value == currentId
        val from = if (forward) row.from else row.to
        val to = if (forward) row.to else row.from
        val factor = if (forward) row.factor else java.math.BigDecimal.ONE.divide(
            row.factor,
            18,
            java.math.RoundingMode.HALF_UP,
        )
        ordered += "1 ${from.symbol} = ${factor.stripTrailingZeros().toPlainString()} ${to.symbol}"
        currentId = to.id.value
    }
    if (currentId != stockUnitId || remaining.isNotEmpty()) return expression
    return ordered.joinToString("\n")
}

/**
 * 从“500g/盒”或“2×500g/盒”中识别包装单位。
 * 只接受单位库中唯一匹配且启用的单位；模糊匹配时不自动选择。
 */
internal fun inferArchivePackageUnitId(
    specification: String,
    units: List<StockUnit>,
): String? {
    val match = Regex(
        """^\s*(?:(\d+(?:[.,]\d+)?)\s*[×xX*]\s*)?(\d+(?:[.,]\d+)?)\s*([^\s/]+)\s*/\s*([^\s/]+)\s*$""",
    ).matchEntire(specification.trim()) ?: return null
    val packageLabel = match.groupValues[4]
    val matches = units.filter { unit ->
        unit.isActive &&
            unit.dimension == com.culinary.core.domain.model.UnitDimension.COUNT && (
                unit.symbol.equals(packageLabel, ignoreCase = true) ||
                    unit.name.equals(packageLabel, ignoreCase = true) ||
                    unit.code.equals(packageLabel, ignoreCase = true)
            )
    }.distinctBy { it.id.value }
    return matches.singleOrNull()?.id?.value
}

internal fun inferIssueUnitsPerStockUnit(
    specification: String,
    issueUnitId: String,
    stockUnitId: String,
    units: List<StockUnit>,
): String? {
    if (specification.isBlank() || issueUnitId.isBlank() || stockUnitId.isBlank()) return null
    val match = Regex(
        """^\s*(?:(\d+(?:[.,]\d+)?)\s*[×xX*]\s*)?(\d+(?:[.,]\d+)?)\s*([^\s/]+)\s*/\s*([^\s/]+)\s*$""",
    ).matchEntire(specification.trim()) ?: return null
    fun resolve(label: String): StockUnit? =
        units.filter {
            it.symbol.equals(label, ignoreCase = true) ||
                it.name.equals(label, ignoreCase = true) ||
                it.code.equals(label, ignoreCase = true)
        }.singleOrNull()
    val multiplier = match.groupValues[1].ifBlank { "1" }.replace(',', '.').toBigDecimalOrNull() ?: return null
    val amount = match.groupValues[2].replace(',', '.').toBigDecimalOrNull() ?: return null
    val contentUnit = resolve(match.groupValues[3]) ?: return null
    val packageUnit = resolve(match.groupValues[4]) ?: return null
    if (packageUnit.id.value != stockUnitId || contentUnit.id.value != issueUnitId) return null
    val factor = multiplier.multiply(amount).stripTrailingZeros()
    return factor.takeIf { it > java.math.BigDecimal.ZERO }?.toPlainString()
}

private fun hasUnconvertibleArchiveSpecification(
    specification: String,
    purchaseUnitId: String,
    stockUnitId: String,
    units: List<StockUnit>,
): Boolean {
    if (specification.isBlank() || stockUnitId.isBlank()) return false
    if (generateDefaultArchiveConversion(specification, purchaseUnitId, stockUnitId, units) != null) {
        return false
    }
    val match = Regex(
        """^\s*(?:(\d+(?:[.,]\d+)?)\s*[×xX*]\s*)?(\d+(?:[.,]\d+)?)\s*([^\s/]+)\s*/\s*([^\s/]+)\s*$""",
    ).matchEntire(specification) ?: return false

    fun resolve(label: String): StockUnit? =
        units.filter {
            it.symbol.equals(label, ignoreCase = true) ||
                it.name.equals(label, ignoreCase = true) ||
                it.code.equals(label, ignoreCase = true)
        }.singleOrNull()

    val contentUnit = resolve(match.groupValues[3]) ?: return false
    val packageUnit = resolve(match.groupValues[4]) ?: return false
    val stockUnit = units.firstOrNull { it.id.value == stockUnitId } ?: return false
    if (packageUnit.id == stockUnit.id &&
        contentUnit.id != stockUnit.id &&
        contentUnit.dimension == stockUnit.dimension
    ) return false

    return contentUnit.isApproximate ||
        stockUnit.isApproximate ||
        contentUnit.dimension != stockUnit.dimension ||
        (contentUnit.dimension == com.culinary.core.domain.model.UnitDimension.COUNT &&
            stockUnit.dimension == com.culinary.core.domain.model.UnitDimension.COUNT &&
            contentUnit.id != stockUnit.id) ||
        (purchaseUnitId.isNotBlank() && packageUnit.id.value != purchaseUnitId)
}

internal fun generateDefaultArchiveConversion(
    specification: String,
    purchaseUnitId: String,
    stockUnitId: String,
    units: List<StockUnit>,
    allowSameDimensionPackageContent: Boolean = false,
): String? {
    if (specification.isBlank() || stockUnitId.isBlank()) return null
    val match = Regex(
        """^\s*(?:(\d+(?:[.,]\d+)?)\s*[×xX*]\s*)?(\d+(?:[.,]\d+)?)\s*([^\s/]+)\s*/\s*([^\s/]+)\s*$""",
    ).matchEntire(specification) ?: return null
    val multiplier = match.groupValues[1].ifBlank { "1" }.replace(',', '.').toBigDecimalOrNull() ?: return null
    val amount = match.groupValues[2].replace(',', '.').toBigDecimalOrNull() ?: return null
    if (multiplier <= java.math.BigDecimal.ZERO || amount <= java.math.BigDecimal.ZERO) return null

    fun resolve(label: String): StockUnit? =
        units.filter {
            it.symbol.equals(label, ignoreCase = true) ||
                it.name.equals(label, ignoreCase = true) ||
                it.code.equals(label, ignoreCase = true)
        }.singleOrNull()

    val contentUnit = resolve(match.groupValues[3]) ?: return null
    val packageUnit = resolve(match.groupValues[4]) ?: return null
    if (purchaseUnitId.isNotBlank() && packageUnit.id.value != purchaseUnitId) return null
    val stockUnit = units.firstOrNull { it.id.value == stockUnitId } ?: return null
    if (contentUnit.isApproximate || stockUnit.isApproximate) return null
    // 包装单位本身就是库存单位时，同维度的内含物单位（粒/个等）不能被误算成库存单位（盒/包）。
    // 例如 7 粒/盒且库存单位=采购单位=盒，不得生成 1 盒=7 盒。
    if (!allowSameDimensionPackageContent &&
        packageUnit.id == stockUnit.id &&
        contentUnit.id != stockUnit.id &&
        contentUnit.dimension == stockUnit.dimension
    ) return null
    // 跨维度时，规格描述的是包装内含物，而不是库存单位本身：
    // 例如库存/采购单位均为“瓶”，规格 250ml/瓶，应生成 1 瓶 = 250 ml。
    if (contentUnit.dimension != stockUnit.dimension) {
        val packageContent = multiplier.multiply(amount).stripTrailingZeros()
        return "1 ${packageUnit.symbol} = ${packageContent.toPlainString()} ${contentUnit.symbol}"
    }
    val stockAmount = multiplier.multiply(amount)
        .multiply(java.math.BigDecimal.valueOf(contentUnit.baseFactor))
        .divide(java.math.BigDecimal.valueOf(stockUnit.baseFactor), 12, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros()
    if (stockAmount <= java.math.BigDecimal.ZERO) return null
    return "1 ${packageUnit.symbol} = ${stockAmount.toPlainString()} ${stockUnit.symbol}"
}

@Composable
private fun InventoryArchiveHeading(
    categoryLabel: String,
    chineseTitle: String,
    englishTitle: String?,
    description: String?,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (categoryLabel.isNotBlank()) {
            Text(categoryLabel.uppercase(), style = CulinaryTextStyles.eyebrow, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(CulinarySpacing.xs))
        }
        Text(chineseTitle, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        if (!englishTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(CulinarySpacing.xxs))
            Text(englishTitle.uppercase(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        description?.takeIf { it.isNotBlank() }?.let {
            Spacer(modifier = Modifier.height(CulinarySpacing.xs))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.md))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberInventoryArchiveImagePicker(onPicked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    var showSourceSheet by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<java.io.File?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onPicked(uri.toString())
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val file = cameraFile
        val uri = file?.let {
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
        }
        if (saved && uri != null) {
            // 库存档案持久化保存图片 URI，因此拍摄原图放入 filesDir，避免缓存清理后图片失效。
            onPicked(uri.toString())
        } else {
            file?.delete()
        }
        cameraFile = null
    }

    fun launchCamera() {
        runCatching {
            val directory = java.io.File(context.filesDir, "inventory_captures").apply { mkdirs() }
            java.io.File.createTempFile("inventory_", ".jpg", directory)
        }.onSuccess { file ->
            cameraFile = file
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        }
    }

    if (showSourceSheet) {
        ModalBottomSheet(onDismissRequest = { showSourceSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text("拍摄照片", Modifier.fillMaxWidth().clickable {
                    showSourceSheet = false
                    launchCamera()
                }.padding(vertical = 18.dp))
                Text("从相册选择", Modifier.fillMaxWidth().clickable {
                    showSourceSheet = false
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.padding(vertical = 18.dp))
            }
        }
    }
    return { showSourceSheet = true }
}

@Composable
private fun ArchiveEditReadOnlyRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(104.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun InventoryArchiveEditField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    error: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(104.dp),
            )
            ArchiveEditorInlineField(
                value = value,
                onValueChange = onValueChange,
                placeholder = placeholder,
                modifier = Modifier.weight(1f),
            )
        }
        error?.let {
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.width(104.dp))
                InlineError(message = it)
            }
        }
    }
}

@Composable
private fun EditPickerField(
    label: String,
    value: String?,
    placeholder: String,
    error: String?,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(
            vertical = if (compact) 0.dp else CulinarySpacing.xs,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
                .defaultMinSize(minHeight = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(104.dp),
            )
            Text(
                text = value ?: placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(CulinarySpacing.xs))
            Icon(
                imageVector = CulinaryIcons.ChevronDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        error?.let {
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.width(104.dp))
                InlineError(message = it)
            }
        }
    }
}

@Composable
private fun InventoryCategoryPathPickerDialog(
    categories: List<ArchiveCategory>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    var path by remember { mutableStateOf(emptyList<ArchiveCategory>()) }
    val parentId = path.lastOrNull()?.id
    val visibleCategories = categories
        .filter { it.parentId == parentId }
        .sortedWith(compareBy<ArchiveCategory>({ it.sortOrder }, { it.name }))

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraSmall,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column {
                Text(
                    text = "选择分类",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (path.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = CulinarySpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CulinaryTextButton(
                            text = "‹ 上一级",
                            onClick = { path = path.dropLast(1) },
                        )
                        Text(
                            text = path.joinToString(" / ") { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (path.isEmpty()) {
                    PickerRow(
                        label = "不指定",
                        selected = selectedId == null,
                        onClick = { onSelect(null) },
                    )
                }
                if (visibleCategories.isEmpty()) {
                    Text(
                        text = "当前层级暂无分类。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = CulinarySpacing.sm),
                    )
                }
                visibleCategories.forEach { category ->
                    val hasChildren = categories.any { it.parentId == category.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                if (hasChildren) {
                                    path = path + category
                                } else {
                                    onSelect(category.id)
                                }
                            }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(vertical = CulinarySpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (category.id == selectedId) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                        )
                        when {
                            hasChildren -> Text(
                                text = "›",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            category.id == selectedId -> Text(
                                text = "已选",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            CulinaryTextButton(text = "取消", onClick = onDismiss)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitDimensionPickerDialog(
    title: String,
    units: List<StockUnit>,
    selectedId: String?,
    allowNone: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    onCreateUnit: ((String, String, UnitDimension, Double, (Result<String>) -> Unit) -> Unit)? = null,
) {
    var selectedDimension by remember(title) { mutableStateOf<UnitDimension?>(null) }
    var query by remember(title) { mutableStateOf("") }
    var showCreateUnitDialog by remember(title) { mutableStateOf(false) }
    val dimensions = listOf(
        com.culinary.core.domain.model.UnitDimension.MASS to "重量",
        com.culinary.core.domain.model.UnitDimension.VOLUME to "体积",
        com.culinary.core.domain.model.UnitDimension.COUNT to "数量",
    )
    val filteredUnits = remember(units, selectedDimension, query) {
        val keyword = query.trim()
        units.filter { it.dimension == selectedDimension }
            .filter { keyword.isEmpty() || it.name.contains(keyword, true) || it.symbol.contains(keyword, true) }
            .sortedWith(compareBy<StockUnit>({ it.isApproximate }, { it.name }))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = CulinarySpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (onCreateUnit != null) {
                    TextButton(onClick = { showCreateUnitDialog = true }) { Text("＋ 新建单位") }
                }
            }
            if (selectedDimension == null) {
                if (allowNone) {
                    PickerRow(
                        label = "不指定",
                        selected = selectedId.isNullOrBlank(),
                        onClick = { onSelect(null) },
                    )
                }
                dimensions.forEach { (dimension, label) ->
                    PickerRow(
                        label = label,
                        selected = false,
                        onClick = {
                            selectedDimension = dimension
                            query = ""
                        },
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedDimension = null }
                        .padding(bottom = CulinarySpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "‹ 计量分类",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.width(CulinarySpacing.sm))
                    Text(
                        dimensions.first { it.first == selectedDimension }.second,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("搜索单位") },
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = CulinarySpacing.sm),
                ) {
                    if (filteredUnits.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                "当前分类没有可用单位。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = CulinarySpacing.md),
                            )
                        }
                    } else {
                        items(filteredUnits, key = { it.id.value }) { unit ->
                            PickerRow(
                                label = "${unit.name} (${unit.symbol})" +
                                    if (unit.isApproximate) " · 近似" else "",
                                selected = unit.id.value == selectedId,
                                onClick = { onSelect(unit.id.value) },
                            )
                        }
                    }
                }
            }
        }
    }
    if (showCreateUnitDialog && onCreateUnit != null) {
        UnitCreationDialog(
            onDismiss = { showCreateUnitDialog = false },
            onCreateUnit = onCreateUnit,
            onCreated = { id ->
                showCreateUnitDialog = false
                onSelect(id)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionPickerDialog(
    title: String,
    options: List<PickerOption>,
    selectedId: String?,
    allowNone: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    searchPlaceholder: String = "搜索单位或选项",
    createActionLabel: String? = null,
    onCreate: ((String, (Result<String>) -> Unit) -> Unit)? = null,
) {
    var query by remember(title) { mutableStateOf("") }
    var showCreateDialog by remember(title) { mutableStateOf(false) }
    val filteredOptions = remember(options, query) {
        val keyword = query.trim()
        if (keyword.isEmpty()) {
            options
        } else {
            options.filter { it.label.contains(keyword, ignoreCase = true) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = CulinarySpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (onCreate != null && createActionLabel != null) {
                    TextButton(onClick = { showCreateDialog = true }) { Text("＋ $createActionLabel") }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(searchPlaceholder) },
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = CulinarySpacing.sm),
            ) {
                if (allowNone) {
                    item(key = "none") {
                        PickerRow(
                            label = "不指定",
                            selected = selectedId == null,
                            onClick = { onSelect(null) },
                        )
                    }
                }
                if (filteredOptions.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = "没有匹配的选项。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = CulinarySpacing.md),
                        )
                    }
                } else {
                    items(filteredOptions, key = { it.id }) { option ->
                        PickerRow(
                            label = option.label,
                            selected = option.id == selectedId,
                            onClick = { onSelect(option.id) },
                        )
                    }
                }
            }
        }
    }
    if (showCreateDialog && onCreate != null) {
        LocationCreationDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = onCreate,
            onCreated = { id ->
                showCreateDialog = false
                onSelect(id)
            },
        )
    }
}

@Composable
private fun UnitCreationDialog(
    onDismiss: () -> Unit,
    onCreateUnit: (String, String, UnitDimension, Double, (Result<String>) -> Unit) -> Unit,
    onCreated: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    var dimension by remember { mutableStateOf(UnitDimension.COUNT) }
    var factor by remember { mutableStateOf("1") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建计量单位") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CulinarySpacing.xs)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("单位名称") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = symbol,
                    onValueChange = { symbol = it; error = null },
                    label = { Text("显示符号") },
                    singleLine = true,
                )
                Text("计量维度", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xxs)) {
                    UnitDimension.entries.forEach { item ->
                        TextButton(onClick = { dimension = item; error = null }) {
                            Text((if (dimension == item) "● " else "") + unitDimensionLabel(item))
                        }
                    }
                }
                if (dimension != UnitDimension.COUNT) {
                    OutlinedTextField(
                        value = factor,
                        onValueChange = { factor = it.filter { char -> char.isDigit() || char == '.' }; error = null },
                        label = {
                            Text(if (dimension == UnitDimension.MASS) "换算为克的数值" else "换算为毫升的数值")
                        },
                        singleLine = true,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && symbol.isNotBlank() &&
                    (dimension == UnitDimension.COUNT || (factor.toDoubleOrNull() ?: 0.0) > 0.0),
                onClick = {
                    onCreateUnit(name, symbol, dimension, factor.toDoubleOrNull() ?: 1.0) { result ->
                        result.fold(onSuccess = onCreated, onFailure = { error = it.message ?: "单位创建失败。" })
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun LocationCreationDialog(
    onDismiss: () -> Unit,
    onCreate: (String, (Result<String>) -> Unit) -> Unit,
    onCreated: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建库位") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("库位名称") },
                    singleLine = true,
                )
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = CulinarySpacing.xs),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onCreate(name) { result ->
                        result.fold(onSuccess = onCreated, onFailure = { error = it.message ?: "库位创建失败。" })
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun unitDimensionLabel(dimension: UnitDimension): String =
    when (dimension) {
        UnitDimension.MASS -> "重量"
        UnitDimension.VOLUME -> "体积"
        UnitDimension.COUNT -> "数量"
    }

@Composable
private fun UnitConversionEditor(
    value: String,
    onValueChange: (String) -> Unit,
    error: String? = null,
    showSpecificationMismatch: Boolean = false,
) {
    val rows = value.split('\n').ifEmpty { listOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = CulinarySpacing.xs),
    ) {
        rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (index == 0) "单位换算" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(104.dp),
                )
                ArchiveEditorInlineField(
                    value = row,
                    onValueChange = { changed ->
                        onValueChange(rows.toMutableList().apply { this[index] = changed }.joinToString("\n"))
                    },
                    placeholder = if (index == 0 && showSpecificationMismatch) {
                        "商品/库存规格不一致"
                    } else if (index == 0) {
                        "例如：1 瓶 = 250 ml"
                    } else {
                        "例如：1 箱 = 12 瓶"
                    },
                    modifier = Modifier.weight(1f),
                )
                if (index == 0) {
                    IconButton(
                        onClick = { onValueChange((rows + "").joinToString("\n")) },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Text(
                            "+",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else if (rows.size > 1) {
                    IconButton(
                        onClick = {
                            onValueChange(
                                rows.filterIndexed { rowIndex, _ -> rowIndex != index }
                                    .ifEmpty { listOf("") }
                                    .joinToString("\n"),
                            )
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Text(
                            "×",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(40.dp))
                }
            }
        }
        error?.let { InlineError(message = it) }
    }
}

@Composable
private fun PickerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .defaultMinSize(minHeight = 48.dp)
                .padding(vertical = CulinarySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color =
                if (selected) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(
                text = "已选",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}
