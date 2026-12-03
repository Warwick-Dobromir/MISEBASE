package com.culinary.feature.inventory

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.getValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.Eyebrow
import com.culinary.core.designsystem.component.StatusTone
import com.culinary.core.designsystem.component.CulinaryTextButton
import com.culinary.core.designsystem.component.EmptyState
import com.culinary.core.designsystem.component.ErrorBanner
import com.culinary.core.designsystem.component.LoadingRows
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.designsystem.theme.CulinaryTextStyles
import com.culinary.core.designsystem.theme.CulinaryColorScheme
import com.culinary.core.domain.model.ArchiveListFilter
import com.culinary.core.domain.model.InventoryArchiveRow
import com.culinary.core.domain.usecase.inventory.ListInventoryArchivesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 档案列表：搜索 + 横向筛选；行内展示分类、可用量与批次数。 */
data class ArchiveListUiState(
    val rows: List<InventoryArchiveRow> = emptyList(),
    val total: Int = 0,
    val filter: ArchiveListFilter = ArchiveListFilter.ALL,
    val query: String = "",
    val isLoading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class ArchiveListViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val listArchives: ListInventoryArchivesUseCase,
    ) : ViewModel() {
        private val initialFilter: ArchiveListFilter =
            savedStateHandle
                .get<String>(InventoryRoutes.ARG_FILTER)
                ?.let { raw -> ArchiveListFilter.entries.firstOrNull { it.name == raw.uppercase() } }
                ?: ArchiveListFilter.ALL

        private val _uiState = MutableStateFlow(ArchiveListUiState(filter = initialFilter))
        val uiState: StateFlow<ArchiveListUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        fun load() {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = it.rows.isEmpty(), error = null) }
                val state = _uiState.value
                when (val result = listArchives(filter = state.filter, query = state.query)) {
                    is Outcome.Success ->
                        _uiState.update {
                            it.copy(
                                rows = result.value.rows,
                                total = result.value.summary.total,
                                isLoading = false,
                            )
                        }

                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(isLoading = false, error = InventoryErrorMessages.describe(result.error))
                        }
                }
            }
        }

        fun onQueryChange(value: String) {
            _uiState.update { it.copy(query = value) }
            load()
        }

        fun onFilterChange(filter: ArchiveListFilter) {
            if (_uiState.value.filter == filter) return
            _uiState.update { it.copy(filter = filter) }
            load()
        }
    }

@Composable
fun ArchiveListRoute(
    onOpenArchive: (String) -> Unit,
    onNewArchive: () -> Unit,
    viewModel: ArchiveListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load() }
    ArchiveListScreen(
        state = state,
        onOpenArchive = onOpenArchive,
        onNewArchive = onNewArchive,
        onQueryChange = viewModel::onQueryChange,
        onFilterChange = viewModel::onFilterChange,
        onRetry = viewModel::load,
    )
}

@Suppress("LongMethod") // 搜索、筛选与列表属于同一屏状态。
@Composable
private fun ArchiveListScreen(
    state: ArchiveListUiState,
    onOpenArchive: (String) -> Unit,
    onNewArchive: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (ArchiveListFilter) -> Unit,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        state.error?.let { message ->
            ErrorBanner(
                message = message,
                actionLabel = "重试",
                onAction = onRetry,
                modifier = Modifier.padding(
                    start = CulinarySpacing.pageHorizontal,
                    end = CulinarySpacing.pageHorizontal,
                    bottom = CulinarySpacing.xs,
                ),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(
                start = CulinarySpacing.pageHorizontal,
                end = CulinarySpacing.pageHorizontal,
                top = CulinarySpacing.md,
                bottom = CulinarySpacing.sm,
            ),
        ) {
            Eyebrow(text = "INVENTORY")
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "库存物品",
                    style = CulinaryTextStyles.pageTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                CulinaryTextButton(text = "＋ 新建档案", onClick = onNewArchive)
            }
            Text(
                text = "共 ${state.total} 个档案 · 当前显示 ${state.rows.size} 个",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )
        }
        ArchiveSearchLine(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal),
        )
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(
                    start = CulinarySpacing.pageHorizontal,
                    end = CulinarySpacing.pageHorizontal,
                    top = CulinarySpacing.sm,
                    bottom = CulinarySpacing.xs,
                ),
            horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
        ) {
            ArchiveListFilter.entries.forEach { filter ->
                val selected = state.filter == filter
                Column(
                    modifier = Modifier.width(56.dp)
                        .clickable(role = Role.Tab) { onFilterChange(filter) }
                        .height(42.dp),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = archiveFilterLabel(filter),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .height(if (selected) 1.5.dp else 1.dp)
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            ),
                    )
                }
            }
        }
        when {
            state.isLoading -> LoadingRows()
            state.total == 0 ->
                EmptyState(
                    icon = CulinaryIcons.Inventory,
                    title = "还没有库存档案",
                    description = "新建档案后即可入库、出库与盘点，数量会随流水自动累计。",
                    actionLabel = "＋ 新建档案",
                    onAction = onNewArchive,
                )
            state.rows.isEmpty() ->
                EmptyState(
                    icon = CulinaryIcons.Search,
                    title = "没有符合条件的物品",
                    description = "试试清空搜索关键词，或换一个状态筛选。",
                )
            else ->
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.rows, key = { it.archive.id }) { row ->
                        ArchiveListRowItem(row = row, onClick = { onOpenArchive(row.archive.id) })
                    }
                    item { Spacer(modifier = Modifier.height(CulinarySpacing.xl)) }
                }
        }
    }
}

@Composable
private fun ArchiveSearchLine(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CulinaryIcons.Search,
                contentDescription = "搜索",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Box(modifier = Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
                if (value.isEmpty()) {
                    Text(
                        text = "搜索档案名称",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                Text(
                    text = "清除",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.clickable { onValueChange("") }
                        .padding(start = CulinarySpacing.sm, top = CulinarySpacing.sm, bottom = CulinarySpacing.sm),
                )
            }
        }
        CulinaryRule()
    }
}

@Composable
private fun ArchiveListRowItem(
    row: InventoryArchiveRow,
    onClick: () -> Unit,
) {
    val statusColor = when (InventoryText.stockTone(row.status)) {
        StatusTone.Success -> CulinaryColorScheme.current.success
        StatusTone.Warning -> CulinaryColorScheme.current.warning
        StatusTone.Danger -> CulinaryColorScheme.current.danger
        StatusTone.Accent -> MaterialTheme.colorScheme.secondary
        StatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 80.dp).padding(
                horizontal = CulinarySpacing.pageHorizontal,
                vertical = CulinarySpacing.sm,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.archive.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                val details = listOfNotNull(
                    row.archive.englishName?.takeIf { it.isNotBlank() },
                    row.categoryName ?: "未分类",
                    "${row.batchCount} 个批次",
                )
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.padding(top = CulinarySpacing.xxs),
                )
            }
            Spacer(modifier = Modifier.width(CulinarySpacing.md))
            Column(horizontalAlignment = Alignment.End) {
                val issueFactor = row.archive.issueUnitsPerStockUnit
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (row.archive.issueUnitId != null && issueFactor != null && issueFactor > 0.0) {
                            formatThirdTierStock(row.available, row.archive.stockUnit.symbol, row.archive.issueUnitSymbol.orEmpty(), issueFactor)
                        } else formatAmount(row.available),
                        style = CulinaryTextStyles.numeralM,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (row.archive.issueUnitId != null) "" else " ${row.archive.stockUnit.symbol}",
                        style = CulinaryTextStyles.unit,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Text(
                    text = InventoryText.stockStatus(row.status),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    modifier = Modifier.padding(top = CulinarySpacing.xxs),
                )
            }
        }
        CulinaryRule(modifier = Modifier.padding(start = CulinarySpacing.pageHorizontal))
    }
}

private fun archiveFilterLabel(filter: ArchiveListFilter): String =
    when (filter) {
        ArchiveListFilter.ALL -> "全部"
        ArchiveListFilter.NORMAL -> "正常"
        ArchiveListFilter.LOW -> "低库存"
        ArchiveListFilter.OUT -> "不足"
        ArchiveListFilter.UNCATEGORIZED -> "未分类"
        ArchiveListFilter.NO_BARCODE -> "无条码"
    }

private fun formatThirdTierStock(amount: Double, stockSymbol: String, issueSymbol: String, factor: Double): String {
    if (amount <= 1e-9) return "0$stockSymbol"
    val whole = kotlin.math.floor(amount + 1e-9)
    val loose = (amount - whole).coerceAtLeast(0.0) * factor
    val wholeText = if (whole > 0.0) "${formatAmount(whole)}$stockSymbol" else ""
    val looseText = if (loose > 1e-7) "${formatAmount(loose)}$issueSymbol" else ""
    return when {
        wholeText.isNotEmpty() && looseText.isNotEmpty() -> "$wholeText＋$looseText"
        wholeText.isNotEmpty() -> wholeText
        looseText.isNotEmpty() -> looseText
        else -> "0$stockSymbol"
    }
}
