package com.culinary.feature.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.designsystem.component.*
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.*
import com.culinary.core.domain.usecase.inventory.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@Composable
fun LocationRoute(onBack: () -> Unit, viewModel: LocationViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LocationScreen(state, onBack, viewModel::openCreate, viewModel::openRename, viewModel::onNameChange,
        viewModel::onParentSelected, viewModel::onKindSelected, viewModel::onIconSelected,
        viewModel::onCapacityLimitChange, viewModel::save, viewModel::closeDialog,
        viewModel::requestDelete, viewModel::cancelDelete, viewModel::confirmDelete, viewModel::load, viewModel::clearError)
}

data class LocationRow(val location: StorageLocation, val depth: Int, val childCount: Int, val hasStock: Boolean,
    val capacityCells: List<CapacityCellSummary> = emptyList())

data class LocationUiState(
    val rows: List<LocationRow> = emptyList(), val isLoading: Boolean = true, val isWorking: Boolean = false,
    val error: String? = null, val message: String? = null, val dialogOpen: Boolean = false,
    val editingId: String? = null, val name: String = "", val parentId: String? = null,
    val kind: String = "OTHER", val iconKey: String = "shelves", val deleteTargetId: String? = null,
    val deleteTargetName: String? = null, val deleteBlocked: Boolean = false,
    val capacityLimitCu: String = "100", val capacityCells: List<CapacityCellSummary> = emptyList(),
)

internal val LocationKinds = listOf("PANTRY", "FRIDGE", "FREEZER", "DRY", "OTHER")
private val LocationIcons = listOf("shelves" to "▤", "fridge" to "▯", "freezer" to "❄", "box" to "□",
    "cabinet" to "▥", "drawer" to "▤", "bottle" to "♧", "jar" to "◉", "basket" to "▱",
    "crate" to "▦", "shelf" to "▥", "pantry" to "⌂", "kitchen" to "⌂", "tools" to "⚒",
    "package" to "▣", "other" to "◇")
private fun iconGlyph(key: String) = LocationIcons.firstOrNull { it.first == key }?.second ?: "◇"
internal fun locationKindLabel(kind: String) = when (kind) {
    "PANTRY" -> "储藏室"; "FRIDGE" -> "冷藏"; "FREEZER" -> "冷冻"; "DRY" -> "干货"; else -> "其他"
}

@HiltViewModel
class LocationViewModel @Inject constructor(
    private val listLocations: ListStorageLocationsUseCase,
    private val listArchives: ListInventoryArchivesUseCase,
    private val saveLocation: SaveStorageLocationUseCase,
    private val getCapacityLimit: GetLocationCapacityLimitUseCase,
    private val setCapacityLimit: SetLocationCapacityLimitUseCase,
    private val listCapacityCells: ListInventoryCapacityCellsUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LocationUiState())
    val uiState: StateFlow<LocationUiState> = _uiState.asStateFlow()
    init { load() }

    fun load() { viewModelScope.launch {
        _uiState.update { it.copy(isLoading = true, error = null) }
        val locations = when (val r = listLocations()) {
            is Outcome.Failure -> { _uiState.update { it.copy(isLoading = false, error = InventoryErrorMessages.describe(r.error)) }; return@launch }
            is Outcome.Success -> r.value
        }
        val stocked = when (val r = listArchives()) {
            is Outcome.Success -> r.value.rows.flatMap { it.locationNames }.toSet()
            is Outcome.Failure -> emptySet()
        }
        val cells = when (val r = listCapacityCells()) {
            is Outcome.Success -> r.value
            is Outcome.Failure -> emptyList()
        }
        val byParent = locations.groupBy { it.parentId?.value }
        val ids = locations.map { it.id.value }.toSet()
        val roots = locations.filter { it.parentId?.value?.let(ids::contains) != true }
        val rows = mutableListOf<LocationRow>()
        val seen = mutableSetOf<String>()
        fun visit(location: StorageLocation, depth: Int) {
            if (!seen.add(location.id.value)) return
            val children = byParent[location.id.value].orEmpty().sortedBy { it.name }
            rows += LocationRow(location, depth, children.size, location.name in stocked, cells.filter { it.baseLocationId == location.id })
            children.forEach { visit(it, depth + 1) }
        }
        roots.sortedBy { it.name }.forEach { visit(it, 0) }
        locations.filterNot { it.id.value in seen }.sortedBy { it.name }.forEach { visit(it, 0) }
        _uiState.update { it.copy(rows = rows, capacityCells = cells, isLoading = false) }
    } }

    fun openCreate(parentId: String? = null) { _uiState.update { it.copy(dialogOpen = true, editingId = null,
        name = "", parentId = parentId, kind = "OTHER", iconKey = "shelves", capacityLimitCu = "100", error = null) } }
    fun openRename(id: String) {
        val row = _uiState.value.rows.firstOrNull { it.location.id.value == id } ?: return
        _uiState.update { it.copy(dialogOpen = true, editingId = id, name = row.location.name,
            parentId = row.location.parentId?.value, iconKey = row.location.iconKey ?: "shelves", kind = row.location.kind, error = null) }
        viewModelScope.launch { when (val r = getCapacityLimit(id)) {
            is Outcome.Success -> _uiState.update { it.copy(capacityLimitCu = r.value.toString()) }
            is Outcome.Failure -> _uiState.update { it.copy(error = InventoryErrorMessages.describe(r.error)) }
        } }
    }
    fun onNameChange(v: String) { _uiState.update { it.copy(name = v, error = null) } }
    fun onParentSelected(v: String?) { _uiState.update { it.copy(parentId = v, iconKey = if (v == null) it.iconKey.ifBlank { "shelves" } else "") } }
    fun onKindSelected(v: String) { _uiState.update { it.copy(kind = v) } }
    fun onIconSelected(v: String) { _uiState.update { it.copy(iconKey = v) } }
    fun onCapacityLimitChange(v: String) { _uiState.update { it.copy(capacityLimitCu = v, error = null) } }
    fun closeDialog() { _uiState.update { it.copy(dialogOpen = false, editingId = null, name = "", parentId = null) } }
    fun save() {
        val s = _uiState.value; val name = s.name.trim()
        if (name.isEmpty()) { _uiState.update { it.copy(error = "库位名称不能为空。") }; return }
        val cap = s.capacityLimitCu.toDoubleOrNull()
        if (cap == null || !cap.isFinite() || cap <= 0) { _uiState.update { it.copy(error = "容量上限必须是大于 0 的数字。") }; return }
        val parent = s.parentId?.takeIf { it != s.editingId }
        val icon = s.iconKey.takeIf { parent == null && it.isNotBlank() }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, error = null) }
            when (val r = saveLocation(s.editingId, name, parent?.let(::LocationId), s.kind, 0, icon)) {
                is Outcome.Failure -> _uiState.update { it.copy(isWorking = false, error = InventoryErrorMessages.describe(r.error)) }
                is Outcome.Success -> {
                    when (val c = setCapacityLimit(r.value.value, cap)) {
                        is Outcome.Failure -> { _uiState.update { it.copy(isWorking = false, editingId = r.value.value, error = InventoryErrorMessages.describe(c.error)) }; return@launch }
                        is Outcome.Success -> Unit
                    }
                    _uiState.update { it.copy(isWorking = false, dialogOpen = false, editingId = null, name = "", parentId = null,
                        message = if (s.editingId == null) "库位已创建。" else "库位已更新。") }
                    load()
                }
            }
        }
    }
    fun requestDelete(id: String) { val r = _uiState.value.rows.firstOrNull { it.location.id.value == id } ?: return
        _uiState.update { it.copy(deleteTargetId = id, deleteTargetName = r.location.name, deleteBlocked = r.hasStock || r.childCount > 0) } }
    fun cancelDelete() { _uiState.update { it.copy(deleteTargetId = null, deleteTargetName = null, deleteBlocked = false) } }
    fun confirmDelete() { val s = _uiState.value; val n = s.deleteTargetName ?: return
        _uiState.update { it.copy(message = if (s.deleteBlocked) "「" + n + "」下仍有库存或子库位，请先迁移。" else "当前版本不开放删除库位。",
            deleteTargetId = null, deleteTargetName = null, deleteBlocked = false) } }
    fun clearError() { _uiState.update { it.copy(error = null) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationScreen(
    state: LocationUiState, onBack: () -> Unit, onCreate: (String?) -> Unit, onRename: (String) -> Unit,
    onNameChange: (String) -> Unit, onParentSelected: (String?) -> Unit, onKindSelected: (String) -> Unit,
    onIconSelected: (String) -> Unit, onCapacityLimitChange: (String) -> Unit, onSave: () -> Unit,
    onDismissDialog: () -> Unit, onRequestDelete: (String) -> Unit, onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit, onReload: () -> Unit, onDismissError: () -> Unit,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var parentPicker by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val selected = state.rows.firstOrNull { it.location.id.value == selectedId }
    val descendants = remember(state.rows, selectedId) {
        val result = linkedSetOf<String>()
        fun walk(id: String) { state.rows.filter { it.location.parentId?.value == id }.forEach {
            if (result.add(it.location.id.value)) walk(it.location.id.value)
        } }
        selectedId?.let(::walk); result
    }
    val subtree = state.rows.filter { it.location.id.value == selectedId || it.location.id.value in descendants }
    val cells = subtree.flatMap { it.capacityCells }.distinctBy { it.id }
    val occupied = cells.fold(BigDecimal.ZERO) { a, c -> a + c.occupiedCu }
    val capacity = cells.fold(BigDecimal.ZERO) { a, c -> a + c.capacityCu }
    val children = state.rows.filter { it.location.parentId?.value == selectedId }

    Column(Modifier.fillMaxSize()) {
        state.error?.let { ErrorBanner(message = it, modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal), onAction = onDismissError) }
        if (state.isLoading) LoadingRows() else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CulinarySpacing.xl)) {
            PageHeader(eyebrow = "LOCATION", title = selected?.location?.name ?: "库位",
                supporting = if (selected == null) "管理储存位置与上下级结构。" else "当前库位及下级库位汇总。",
                actions = { CulinaryTextButton(if (selected == null) "返回" else "库位列表", { if (selected == null) onBack() else selectedId = null }) })
            Column(Modifier.padding(horizontal = CulinarySpacing.pageHorizontal)) {
                state.message?.let { StatusBadge(it, StatusTone.Neutral, Modifier.padding(bottom = CulinarySpacing.sm)) }
                if (selected == null) {
                    SectionHeader(title = "库位", subtitle = "共 " + state.rows.size + " 个", action = { CulinaryTextButton("新建库位", { onCreate(null) }) })
                    if (state.rows.isEmpty()) EmptyState(title = "还没有库位", description = "先新建一个库位，入库时才能选择存放位置。", actionLabel = "新建库位", onAction = { onCreate(null) })
                    else {
                        state.rows.forEach { row ->
                            Row(Modifier.fillMaxWidth().clickable { selectedId = row.location.id.value }
                                .padding(start = (row.depth * 16).dp, top = CulinarySpacing.md, bottom = CulinarySpacing.md), verticalAlignment = Alignment.CenterVertically) {
                                Text(iconGlyph(row.location.iconKey ?: "shelves"), style = MaterialTheme.typography.titleLarge)
                                Column(Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
                                    Text(row.location.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(if (row.hasStock) "有库存" else if (row.childCount > 0) row.childCount.toString() + " 个子库位" else "空库位",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                CulinaryTextButton("编辑", { onRename(row.location.id.value) })
                            }
                            CulinaryRule()
                        }
                        CulinaryTextButton("重新加载", onReload)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(iconGlyph(selected.location.iconKey ?: "shelves"), style = MaterialTheme.typography.displaySmall)
                        Column(Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
                            Text(selected.location.name, style = MaterialTheme.typography.titleLarge)
                            Text(if (selected.location.parentId == null) "一级库位" else "子库位", style = MaterialTheme.typography.bodySmall)
                        }
                        CulinaryTextButton("编辑", { onRename(selected.location.id.value) })
                    }
                    CulinaryRule()
                    SectionHeader(title = "容量", subtitle = "当前库位及全部下级库位合计")
                    Text(if (cells.isEmpty()) "尚无容量格记录" else occupied.stripTrailingZeros().toPlainString() + " / " + capacity.stripTrailingZeros().toPlainString() + " CU",
                        style = MaterialTheme.typography.titleMedium)
                    if (capacity > BigDecimal.ZERO) Text("容量占用 " +
                        occupied.multiply(BigDecimal(100)).divide(capacity, 1, java.math.RoundingMode.HALF_UP).toPlainString() + "%",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    CulinaryRule()
                    SectionHeader(title = "库存", subtitle = if (subtree.any { it.hasStock }) "该库位范围内存在库存档案" else "当前没有库存档案")
                    Text(if (subtree.any { it.hasStock }) "有库存" else "暂无库存", style = MaterialTheme.typography.bodyMedium)
                    CulinaryRule()
                    SectionHeader(title = "子库位", subtitle = children.size.toString() + " 个")
                    children.forEach { child ->
                        Row(Modifier.fillMaxWidth().clickable { selectedId = child.location.id.value }.padding(vertical = CulinarySpacing.md),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(iconGlyph(child.location.iconKey ?: "shelves"), style = MaterialTheme.typography.titleLarge)
                            Text(child.location.name, Modifier.weight(1f).padding(start = CulinarySpacing.md))
                            Text("›")
                        }; CulinaryRule()
                    }
                    if (children.isEmpty()) Text("暂无子库位", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    CulinaryTextButton("＋ 新建子库位", { onCreate(selected.location.id.value) })
                    CulinaryRule()
                    SectionHeader(title = "NFC 标签", subtitle = "功能预留")
                    Text("尚未绑定 · 当前不执行写入、读取或扫描", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (state.dialogOpen) ModalBottomSheet(onDismissRequest = onDismissDialog) {
        Column(Modifier.fillMaxWidth().heightIn(max = 700.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal).padding(bottom = CulinarySpacing.xl)) {
            Text(if (state.editingId == null) "新建库位" else "编辑库位", style = MaterialTheme.typography.titleLarge)
            CulinaryTextField(state.name, onNameChange, "库位名称 *", singleLine = true)
            Text("所属库位", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = CulinarySpacing.md))
            Row(Modifier.fillMaxWidth().clickable { parentPicker = true }.padding(vertical = CulinarySpacing.md), verticalAlignment = Alignment.CenterVertically) {
                Text(state.parentId?.let { id -> state.rows.firstOrNull { it.location.id.value == id }?.location?.name } ?: "不设置父库位", Modifier.weight(1f))
                Text("选择 ›", color = MaterialTheme.colorScheme.primary)
            }; CulinaryRule()
            if (state.parentId == null) {
                Text("库位图标", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = CulinarySpacing.sm))
                LocationIcons.chunked(4).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.sm)) {
                        group.forEach { item ->
                            Column(Modifier.weight(1f).clickable { onIconSelected(item.first) }.padding(vertical = CulinarySpacing.sm),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(item.second, style = MaterialTheme.typography.titleLarge)
                                Text(if (state.iconKey == item.first) "已选" else item.first, style = MaterialTheme.typography.labelSmall,
                                    color = if (state.iconKey == item.first) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        repeat(4 - group.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Text("库位类型", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = CulinarySpacing.md, bottom = CulinarySpacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xxs)) {
                LocationKinds.forEach { k -> CulinaryFilterPill(locationKindLabel(k), state.kind == k, { onKindSelected(k) }) }
            }
            CulinaryTextButton(if (more) "收起更多设置" else "更多设置", { more = !more })
            if (more) CulinaryTextField(state.capacityLimitCu, onCapacityLimitChange, "容量上限（CU）", singleLine = true)
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth().padding(top = CulinarySpacing.lg), horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md)) {
                TextButton(onClick = onDismissDialog) { Text("取消") }
                CulinaryButton(if (state.isWorking) "正在保存" else "保存", onSave, enabled = !state.isWorking && state.name.isNotBlank(), loading = state.isWorking)
            }
        }
    }

    if (parentPicker && state.dialogOpen) {
        val excluded = remember(state.rows, state.editingId) {
            val ids = linkedSetOf<String>()
            fun walk(id: String) { state.rows.filter { it.location.parentId?.value == id }.forEach {
                if (ids.add(it.location.id.value)) walk(it.location.id.value)
            } }
            state.editingId?.let { ids.add(it); walk(it) }; ids
        }
        ModalBottomSheet(onDismissRequest = { parentPicker = false }) {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = CulinarySpacing.pageHorizontal).padding(bottom = CulinarySpacing.xl)) {
                Text("所属库位", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { onParentSelected(null); parentPicker = false }) { Text("不设置父库位") }
                state.rows.filter { it.location.id.value !in excluded }.forEach { row ->
                    Row(Modifier.fillMaxWidth().clickable { onParentSelected(row.location.id.value); parentPicker = false }
                        .padding(vertical = CulinarySpacing.md), verticalAlignment = Alignment.CenterVertically) {
                        Text("  ".repeat(row.depth) + row.location.name, Modifier.weight(1f))
                        if (state.parentId == row.location.id.value) Text("已选", color = MaterialTheme.colorScheme.primary)
                    }; CulinaryRule()
                }
            }
        }
    }
    if (state.deleteTargetId != null) AlertDialog(onDismissRequest = onCancelDelete, title = { Text("删除库位") },
        text = { Text(if (state.deleteBlocked) "该库位下仍存在库存或子库位，请先迁移。" else "当前版本不开放删除库位。") },
        confirmButton = { TextButton(onClick = onConfirmDelete) { Text("确认") } },
        dismissButton = { TextButton(onClick = onCancelDelete) { Text("取消") } })
}
