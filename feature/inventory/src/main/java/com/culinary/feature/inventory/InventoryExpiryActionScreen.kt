package com.culinary.feature.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.EmptyState
import com.culinary.core.designsystem.component.ErrorBanner
import com.culinary.core.designsystem.component.LoadingRows
import com.culinary.core.designsystem.component.PageHeader
import com.culinary.core.designsystem.theme.CulinaryColorScheme
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.ArchiveListFilter
import com.culinary.core.domain.model.InventoryBatchRecord
import com.culinary.core.domain.usecase.inventory.GetInventoryArchiveDetailUseCase
import com.culinary.core.domain.usecase.inventory.ListInventoryArchivesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExpiryActionRow(
    val archiveId: String,
    val archiveName: String,
    val batch: InventoryBatchRecord,
    val info: BatchExpiryInfo,
)

data class ExpiryActionUiState(
    val expired: List<ExpiryActionRow> = emptyList(),
    val near: List<ExpiryActionRow> = emptyList(),
    val attention: List<ExpiryActionRow> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class ExpiryActionViewModel @Inject constructor(
    private val listArchives: ListInventoryArchivesUseCase,
    private val getArchiveDetail: GetInventoryArchiveDetailUseCase,
) : ViewModel() {
    private val _state = MutableStateFlow(ExpiryActionUiState())
    val state: StateFlow<ExpiryActionUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val result = listArchives(filter = ArchiveListFilter.ALL, query = "")) {
                is Outcome.Failure -> _state.update {
                    it.copy(loading = false, error = InventoryErrorMessages.describe(result.error))
                }
                is Outcome.Success -> {
                    val expired = mutableListOf<ExpiryActionRow>()
                    val near = mutableListOf<ExpiryActionRow>()
                    val attention = mutableListOf<ExpiryActionRow>()
                    result.value.rows.forEach { row ->
                        val detail = getArchiveDetail(row.archive.id)
                        if (detail is Outcome.Success) {
                            detail.value.batches
                                .filter { it.isLive && !it.isFrozen && it.available > 0.0 }
                                .forEach { batch ->
                                    val info = calculateBatchExpiryInfo(batch, detail.value.archive)
                                    val item = ExpiryActionRow(row.archive.id, row.archive.name, batch, info)
                                    when (info.status) {
                                        ExpiryDisplayStatus.EXPIRED -> expired += item
                                        ExpiryDisplayStatus.NEAR -> near += item
                                        ExpiryDisplayStatus.ATTENTION -> attention += item
                                        else -> Unit
                                    }
                                }
                        }
                    }
                    _state.update {
                        it.copy(
                            expired = expired.sortedBy { row -> row.info.expiryDate },
                            near = near.sortedBy { row -> row.info.remainingDays },
                            attention = attention.sortedBy { row -> row.info.remainingDays },
                            loading = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExpiryActionRoute(
    onBack: () -> Unit,
    onProcess: (archiveId: String, batchId: String, expired: Boolean) -> Unit,
    onOpenBatch: (String) -> Unit,
    viewModel: ExpiryActionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load() }
    ExpiryActionScreen(
        state = state,
        onBack = onBack,
        onProcess = onProcess,
        onOpenBatch = onOpenBatch,
        onRetry = viewModel::load,
    )
}

@Composable
private fun ExpiryActionScreen(
    state: ExpiryActionUiState,
    onBack: () -> Unit,
    onProcess: (String, String, Boolean) -> Unit,
    onOpenBatch: (String) -> Unit,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        state.error?.let {
            ErrorBanner(message = it, actionLabel = "重试", onAction = onRetry)
        }
        PageHeader(
            eyebrow = "INVENTORY / EXPIRY",
            title = "库存效期处理",
            supporting = "按批次检查需要处置的库存；完成实际出库后，下一次检查会自动更新状态。",
        )
        when {
            state.loading -> LoadingRows()
            state.expired.isEmpty() && state.near.isEmpty() && state.attention.isEmpty() ->
                EmptyState(
                    title = "当前没有需要处理的批次",
                    description = "过期、临期与关注批次会在每日检查后显示在这里。",
                )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item { ExpiryGroupHeading("过期", state.expired.size, "需要报废处置") }
                items(state.expired, key = { "expired-${it.batch.id}" }) {
                    ExpiryActionItem(it, "报废出库", true, onProcess, onOpenBatch)
                }
                item { ExpiryGroupHeading("临期", state.near.size, "优先安排使用") }
                items(state.near, key = { "near-${it.batch.id}" }) {
                    ExpiryActionItem(it, "处理批次", false, onProcess, onOpenBatch)
                }
                item { ExpiryGroupHeading("关注", state.attention.size, "持续关注剩余效期") }
                items(state.attention, key = { "attention-${it.batch.id}" }) {
                    ExpiryActionItem(it, "处理批次", false, onProcess, onOpenBatch)
                }
                item { Spacer(Modifier.height(CulinarySpacing.xl)) }
            }
        }
    }
}

@Composable
private fun ExpiryGroupHeading(title: String, count: Int, note: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text("  $count 批", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CulinaryRule(Modifier.padding(top = CulinarySpacing.xs))
    }
}

@Composable
private fun ExpiryActionItem(
    row: ExpiryActionRow,
    action: String,
    expired: Boolean,
    onProcess: (String, String, Boolean) -> Unit,
    onOpenBatch: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .clickable { onOpenBatch(row.batch.id) }
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm),
        ) {
            Text(row.archiveName, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "批次 ${row.batch.batchCode ?: row.batch.id.take(8)}  ·  剩余 ${formatInventoryStockQuantity(row.batch.available, row.batch.unit.symbol, row.batch.issueUnitSymbol, row.batch.issueUnitsPerStockUnit)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "生产 ${row.batch.productionDate ?: "—"}  ·  到期 ${row.info.expiryDate ?: "—"}  ·  ${row.info.remainingDays?.let { if (it < 0) "超期 ${-it} 天" else "剩余 ${it} 天" } ?: "日期不全"}",
                style = MaterialTheme.typography.labelSmall,
                color = if (expired) CulinaryColorScheme.current.danger else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                action,
                modifier = Modifier.align(Alignment.End).clickable {
                    onProcess(row.archiveId, row.batch.id, expired)
                }.padding(vertical = CulinarySpacing.xs),
                style = MaterialTheme.typography.labelMedium,
                color = if (expired) CulinaryColorScheme.current.danger else MaterialTheme.colorScheme.secondary,
            )
        }
        CulinaryRule(Modifier.padding(start = CulinarySpacing.pageHorizontal))
    }
}
