package com.culinary.feature.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.designsystem.component.CulinaryButton
import com.culinary.core.designsystem.component.CulinaryButtonVariant
import com.culinary.core.designsystem.component.CulinaryFilterPill
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.CulinaryTextField
import com.culinary.core.designsystem.component.ErrorBanner
import com.culinary.core.designsystem.component.LoadingRows
import com.culinary.core.designsystem.component.PageHeader
import com.culinary.core.designsystem.component.SectionHeader
import com.culinary.core.designsystem.component.StatusBadge
import com.culinary.core.designsystem.component.StatusTone
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.usecase.inventory.StockIssueReason

/** 入库 / 出库 / 盘点调整路由。 */
@Composable
fun StockMovementRoute(
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StockMovementViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }
    StockMovementScreen(
        state = state,
        onSourceChange = viewModel::onSourceChange,
        onProductSelected = viewModel::onProductSelected,
        onIngredientSelected = viewModel::onIngredientSelected,
        onBatchSelected = viewModel::onBatchSelected,
        onQuantityChange = viewModel::onQuantityChange,
        onUnitChange = viewModel::onUnitChange,
        onReasonChange = viewModel::onReasonChange,
        onNoteChange = viewModel::onNoteChange,
        onBatchCodeChange = viewModel::onBatchCodeChange,
        onExpiryDateChange = viewModel::onExpiryDateChange,
        onLocationSelected = viewModel::onLocationSelected,
        onSubmit = viewModel::submit,
        onDismissError = viewModel::clearError,
        modifier = modifier,
    )
}

private enum class MovementPicker {
    PRODUCT,
    INGREDIENT,
    BATCH,
    UNIT,
    LOCATION,
}

@Suppress("LongMethod", "CyclomaticComplexMethod") // 三种模式共用字段选择器；拆分会重复状态与选择器逻辑。
@Composable
internal fun StockMovementScreen(
    state: StockMovementUiState,
    onSourceChange: (StockSource) -> Unit,
    onProductSelected: (com.culinary.core.domain.model.ProductId) -> Unit,
    onIngredientSelected: (String) -> Unit,
    onBatchSelected: (String) -> Unit,
    onQuantityChange: (String) -> Unit,
    onUnitChange: (String) -> Unit,
    onReasonChange: (StockIssueReason) -> Unit,
    onNoteChange: (String) -> Unit,
    onBatchCodeChange: (String) -> Unit,
    onExpiryDateChange: (String) -> Unit,
    onLocationSelected: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var picker by remember { mutableStateOf<MovementPicker?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        state.error?.let { message ->
            ErrorBanner(
                message = message,
                onAction = onDismissError,
                modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal),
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
                        .padding(bottom = CulinarySpacing.xl),
            ) {
                PageHeader(
                    eyebrow = "STOCK",
                    title = movementTitle(state.mode),
                    supporting = stringResource(R.string.inventory_movement_hint),
                )
                Column(modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal)) {
                    when (state.mode) {
                        StockMovementMode.RECEIPT ->
                            ReceiptFields(
                                state = state,
                                onSourceChange = onSourceChange,
                                onBatchCodeChange = onBatchCodeChange,
                                onExpiryDateChange = onExpiryDateChange,
                                onOpenPicker = { picker = it },
                            )

                        StockMovementMode.ISSUE, StockMovementMode.ADJUST -> {
                            BatchField(state) { picker = MovementPicker.BATCH }
                            if (state.mode == StockMovementMode.ISSUE) {
                                ReasonField(state.reason, onReasonChange)
                            }
                        }
                    }
                    SectionHeader(title = stringResource(R.string.inventory_quantity))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CulinaryTextField(
                            value = state.quantity,
                            onValueChange = onQuantityChange,
                            label = { Text(text = stringResource(R.string.inventory_quantity)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            fillWidth = false,
                            modifier = Modifier.weight(1f),
                        )
                        CulinaryButton(
                            text = state.unitCode,
                            onClick = { picker = MovementPicker.UNIT },
                            variant = CulinaryButtonVariant.Secondary,
                            modifier = Modifier.padding(start = CulinarySpacing.sm),
                        )
                    }
                    CulinaryTextField(
                        value = state.note,
                        onValueChange = onNoteChange,
                        label = { Text(text = stringResource(R.string.inventory_note)) },
                        singleLine = false,
                        modifier = Modifier.padding(top = CulinarySpacing.md),
                    )
                    if (state.mode == StockMovementMode.ISSUE) {
                        val batch = state.selectedBatch
                        if (batch != null) {
                            StatusBadge(
                                text =
                                    "可用 ${formatAmount(batch.item.available)} " +
                                        batch.item.stockUnit.symbol,
                                tone = StatusTone.Neutral,
                                modifier = Modifier.padding(top = CulinarySpacing.sm),
                            )
                        }
                    }
                    CulinaryButton(
                        text =
                            stringResource(
                                when (state.mode) {
                                    StockMovementMode.RECEIPT -> R.string.inventory_confirm_receipt
                                    StockMovementMode.ISSUE -> R.string.inventory_confirm_issue
                                    StockMovementMode.ADJUST -> R.string.inventory_confirm_adjust
                                },
                            ),
                        onClick = onSubmit,
                        enabled = !state.isSaving,
                        loading = state.isSaving,
                        modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.block),
                    )
                }
            }
        }
    }

    when (picker) {
        MovementPicker.PRODUCT ->
            SelectionDialog(
                title = stringResource(R.string.inventory_product),
                items = state.options.products,
                label = { it.name },
                onSelect = {
                    onProductSelected(it.id)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        MovementPicker.INGREDIENT ->
            SelectionDialog(
                title = stringResource(R.string.inventory_ingredient),
                items = state.options.ingredients,
                label = { it.name },
                onSelect = {
                    onIngredientSelected(it.id.value)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        MovementPicker.BATCH ->
            SelectionDialog(
                title = stringResource(R.string.inventory_batch),
                items = state.options.batches,
                label = { batchLabel(it) },
                onSelect = {
                    onBatchSelected(it.item.batchId.value)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        MovementPicker.UNIT ->
            SelectionDialog(
                title = stringResource(R.string.inventory_unit),
                items = state.options.units,
                label = { "${it.name}（${it.symbol}）" },
                onSelect = {
                    onUnitChange(it.code)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        MovementPicker.LOCATION ->
            SelectionDialog(
                title = stringResource(R.string.inventory_location),
                items = state.options.locations,
                label = { it.name },
                onSelect = {
                    onLocationSelected(it.id.value)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        null -> Unit
    }
}

@Composable
private fun ReceiptFields(
    state: StockMovementUiState,
    onSourceChange: (StockSource) -> Unit,
    onBatchCodeChange: (String) -> Unit,
    onExpiryDateChange: (String) -> Unit,
    onOpenPicker: (MovementPicker) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xs)) {
        CulinaryFilterPill(
            text = stringResource(R.string.inventory_source_product),
            selected = state.source == StockSource.PRODUCT,
            onClick = { onSourceChange(StockSource.PRODUCT) },
        )
        CulinaryFilterPill(
            text = stringResource(R.string.inventory_source_ingredient),
            selected = state.source == StockSource.INGREDIENT,
            onClick = { onSourceChange(StockSource.INGREDIENT) },
        )
    }
    if (state.source == StockSource.PRODUCT) {
        CulinaryButton(
            text = state.selectedProductName ?: stringResource(R.string.inventory_product),
            onClick = { onOpenPicker(MovementPicker.PRODUCT) },
            variant = CulinaryButtonVariant.Secondary,
            icon = CulinaryIcons.ChevronDown,
            modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.xs),
        )
    } else {
        val ingredient =
            state.options.ingredients
                .firstOrNull { it.id.value == state.selectedIngredientId }
                ?.name
        CulinaryButton(
            text = ingredient ?: stringResource(R.string.inventory_ingredient),
            onClick = { onOpenPicker(MovementPicker.INGREDIENT) },
            variant = CulinaryButtonVariant.Secondary,
            icon = CulinaryIcons.ChevronDown,
            modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.xs),
        )
    }
    CulinaryTextField(
        value = state.batchCode,
        onValueChange = onBatchCodeChange,
        label = { Text(text = stringResource(R.string.inventory_batch_code)) },
        modifier = Modifier.padding(top = CulinarySpacing.md),
    )
    CulinaryTextField(
        value = state.expiryDate,
        onValueChange = onExpiryDateChange,
        label = { Text(text = stringResource(R.string.inventory_expiry_date)) },
        modifier = Modifier.padding(top = CulinarySpacing.md),
    )
    CulinaryButton(
        text =
            state.options.locations
                .firstOrNull { it.id.value == state.locationId }
                ?.name
                ?: stringResource(R.string.inventory_location),
        onClick = { onOpenPicker(MovementPicker.LOCATION) },
        variant = CulinaryButtonVariant.Secondary,
        icon = CulinaryIcons.ChevronDown,
        modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.md),
    )
}

@Composable
private fun BatchField(
    state: StockMovementUiState,
    onOpen: () -> Unit,
) {
    CulinaryButton(
        text = state.selectedBatchLabel ?: stringResource(R.string.inventory_batch),
        onClick = onOpen,
        variant = CulinaryButtonVariant.Secondary,
        icon = CulinaryIcons.ChevronDown,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReasonField(
    reason: StockIssueReason,
    onReasonChange: (StockIssueReason) -> Unit,
) {
    SectionHeader(title = stringResource(R.string.inventory_reason))
    Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xs)) {
        StockIssueReason.entries.forEach { value ->
            CulinaryFilterPill(
                text = issueReasonLabel(value),
                selected = reason == value,
                onClick = { onReasonChange(value) },
            )
        }
    }
}

@Composable
private fun movementTitle(mode: StockMovementMode): String =
    stringResource(
        when (mode) {
            StockMovementMode.RECEIPT -> R.string.inventory_receipt_title
            StockMovementMode.ISSUE -> R.string.inventory_issue_title
            StockMovementMode.ADJUST -> R.string.inventory_adjust_title
        },
    )

@Composable
private fun batchLabel(batch: com.culinary.core.domain.model.InventoryBatchSummary): String {
    val code =
        batch.batchCode?.takeIf { it.isNotBlank() } ?: batch.item.batchId.value
            .take(8)
    return "$code · ${formatAmount(batch.item.available)} ${batch.item.stockUnit.symbol}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SelectionDialog(
    title: String,
    items: List<T>,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = CulinarySpacing.pageHorizontal)
                .padding(bottom = CulinarySpacing.lg),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            androidx.compose.foundation.layout.Spacer(Modifier.height(CulinarySpacing.sm))
            if (items.isEmpty()) {
                Text(
                    text = stringResource(R.string.inventory_picker_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = CulinarySpacing.lg),
                )
            } else {
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    items.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(item) }
                                .padding(vertical = CulinarySpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label(item),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        CulinaryRule()
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = CulinarySpacing.md),
                horizontalArrangement = Arrangement.End,
            ) {
                com.culinary.core.designsystem.component.CulinaryTextButton(
                    text = stringResource(R.string.inventory_cancel),
                    onClick = onDismiss,
                )
            }
        }
    }
}
