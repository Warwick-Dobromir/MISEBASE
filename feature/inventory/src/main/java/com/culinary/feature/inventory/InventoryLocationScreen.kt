package com.culinary.feature.inventory

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
fun LocationRoute(
    onBack: () -> Unit,
    onTopBarActionChanged: (Boolean, () -> Unit) -> Unit,
    viewModel: LocationViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LocationScreen(state, onBack, viewModel::openCreate, viewModel::openRename, viewModel::onNameChange,
        viewModel::onParentSelected, viewModel::onKindSelected, viewModel::onIconSelected,
        viewModel::onCapacityLimitChange, viewModel::save, viewModel::closeDialog,
        viewModel::requestDelete, viewModel::cancelDelete, viewModel::confirmDelete, viewModel::load, viewModel::clearError, viewModel::recalculateCapacity,
        onTopBarActionChanged)
}

data class LocationRow(val location: StorageLocation, val depth: Int, val childCount: Int, val hasStock: Boolean,
    val capacityCells: List<CapacityCellSummary> = emptyList(), val stockArchiveIds: Set<String> = emptySet())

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
    private val recalculateCapacityUseCase: RecalculateInventoryCapacityUseCase,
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
        val stockByLocation = when (val r = listArchives()) {
            is Outcome.Success -> r.value.rows
                .flatMap { archiveRow -> archiveRow.locationNames.map { locationName -> locationName to archiveRow.archive.id } }
                .groupBy({ it.first }, { it.second })
                .mapValues { it.value.toSet() }
            is Outcome.Failure -> emptyMap()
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
            rows += LocationRow(location, depth, children.size, stockByLocation[location.name].orEmpty().isNotEmpty(),
                cells.filter { it.baseLocationId == location.id }, stockByLocation[location.name].orEmpty())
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
    fun recalculateCapacity(locationId: String) { viewModelScope.launch {
        _uiState.update { it.copy(isWorking = true, error = null, message = null) }
        when (val result = recalculateCapacityUseCase()) {
            is Outcome.Failure -> _uiState.update { it.copy(isWorking = false, error = InventoryErrorMessages.describe(result.error)) }
            is Outcome.Success -> { _uiState.update { it.copy(isWorking = false, message = "已重新计算全部库位的容量占用。") }; load() }
        }
    } }
    fun clearError() { _uiState.update { it.copy(error = null) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationScreen(
    state: LocationUiState, onBack: () -> Unit, onCreate: (String?) -> Unit, onRename: (String) -> Unit,
    onNameChange: (String) -> Unit, onParentSelected: (String?) -> Unit, onKindSelected: (String) -> Unit,
    onIconSelected: (String) -> Unit, onCapacityLimitChange: (String) -> Unit, onSave: () -> Unit,
    onDismissDialog: () -> Unit, onRequestDelete: (String) -> Unit, onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit, onReload: () -> Unit, onDismissError: () -> Unit, onRecalculateCapacity: (String) -> Unit,
    onTopBarActionChanged: (Boolean, () -> Unit) -> Unit,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var parentPicker by remember { mutableStateOf(false) }
    var iconPicker by remember { mutableStateOf(false) }
    var moreExpanded by remember { mutableStateOf(false) }
    var managementMenu by remember { mutableStateOf(false) }
    val byParent = remember(state.rows) { state.rows.groupBy { it.location.parentId?.value } }
    val ids = remember(state.rows) { state.rows.map { it.location.id.value }.toSet() }
    val roots = remember(state.rows) {
        state.rows.filter { it.location.parentId?.value?.let(ids::contains) != true }.sortedBy { it.location.name }
    }
    val selected = state.rows.firstOrNull { it.location.id.value == selectedId }
    val topBarAction = remember(selectedId) {
        {
            if (selectedId == null) onCreate(null) else managementMenu = true
        }
    }
    SideEffect {
        onTopBarActionChanged(selected != null, topBarAction)
    }
    BackHandler(enabled = selectedId != null) {
        selectedId = null
    }
    val descendants = remember(state.rows, selectedId) {
        val result = linkedSetOf<String>()
        fun walk(id: String) {
            byParent[id].orEmpty().forEach { child ->
                if (result.add(child.location.id.value)) walk(child.location.id.value)
            }
        }
        selectedId?.let(::walk)
        result
    }
    val subtree = state.rows.filter { it.location.id.value == selectedId || it.location.id.value in descendants }
    val cells = subtree.flatMap { it.capacityCells }.distinctBy { it.id }
    val occupied = cells.fold(BigDecimal.ZERO) { a, c -> a + c.occupiedCu }
    val capacity = cells.fold(BigDecimal.ZERO) { a, c -> a + c.capacityCu }
    val children = byParent[selectedId].orEmpty().sortedBy { it.location.name }
    val pathLabel = remember(state.rows, selected) {
        val names = mutableListOf<String>()
        var cursor = selected
        val seen = mutableSetOf<String>()
        while (cursor != null && seen.add(cursor.location.id.value)) {
            names.add(0, cursor.location.name)
            cursor = cursor.location.parentId?.value?.let { id -> state.rows.firstOrNull { it.location.id.value == id } }
        }
        names.joinToString("  ›  ")
    }
    val parentCandidates = remember(state.rows, state.editingId) {
        val excluded = linkedSetOf<String>()
        fun walk(id: String) {
            byParent[id].orEmpty().forEach { child ->
                if (excluded.add(child.location.id.value)) walk(child.location.id.value)
            }
        }
        state.editingId?.let { excluded.add(it); walk(it) }
        state.rows.filter { it.location.id.value !in excluded }.sortedWith(compareBy({ it.depth }, { it.location.name }))
    }

    Column(Modifier.fillMaxSize()) {
        state.error?.let { ErrorBanner(message = it, modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal), onAction = onDismissError) }
        if (state.isLoading) LoadingRows() else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CulinarySpacing.xl)) {
            PageHeader(
                eyebrow = "LOCATION",
                title = selected?.location?.name ?: "库位",
                supporting = if (selected == null) "管理储存位置与上下级结构。" else pathLabel,
            )
            Column(Modifier.padding(horizontal = CulinarySpacing.pageHorizontal)) {
                state.message?.let { StatusBadge(it, StatusTone.Neutral, Modifier.padding(bottom = CulinarySpacing.sm)) }
                if (selected == null) {
                    SectionHeader(title = "库位总计", subtitle = "共 " + state.rows.size + " 个")
                    if (roots.isEmpty()) {
                        EmptyState(title = "还没有库位", description = "先新建一个库位，入库时才能选择存放位置。",
                            actionLabel = "新建库位", onAction = { onCreate(null) })
                    } else {
                        roots.forEach { root ->
                            LocationTreeRow(
                                row = root,
                                byParent = byParent,
                                expandedIds = expanded,
                                onToggle = { id ->
                                    expanded = if (id in expanded) expanded - id else expanded + id
                                },
                                onOpen = { selectedId = it },
                                depth = 0,
                            )
                            CulinaryRule()
                        }
                        CulinaryTextButton("重新加载", onReload)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Icon(locationIcon(selected.location.iconKey), null,
                            Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
                            Text(selected.location.name, style = MaterialTheme.typography.titleLarge)
                            Text(locationKindLabel(selected.location.kind) + "  ·  " +
                                if (selected.location.parentId == null) "一级库位" else "子库位",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    CulinaryRule()
                    Row(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.lg), horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xl)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (capacity > BigDecimal.ZERO) occupied.stripTrailingZeros().toPlainString() + " / " +
                                capacity.stripTrailingZeros().toPlainString() + " CU" else "—", style = MaterialTheme.typography.titleLarge)
                            Text("容量占用", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(subtree.flatMap { it.stockArchiveIds }.toSet().size.toString(), style = MaterialTheme.typography.titleLarge)
                            Text("在库物品档案", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text("所属空间", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(pathLabel, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = CulinarySpacing.xs, bottom = CulinarySpacing.md))
                    CulinaryRule()
                    SectionHeader(title = "容量分布", subtitle = "当前库位及下级库位")
                    if (cells.isEmpty()) {
                        Text("暂无容量记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        ExpiryCapacityZone.values().forEach { zone ->
                            val zoneCells = cells.filter { it.expiryZone == zone }
                            if (zoneCells.isNotEmpty()) {
                                val zoneOccupied = zoneCells.fold(BigDecimal.ZERO) { total, cell -> total + cell.occupiedCu }
                                Row(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(zone.displayLabel, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(zoneOccupied.stripTrailingZeros().toPlainString() + " CU",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Text(cells.size.toString() + " 个容量格  ·  " +
                            occupied.stripTrailingZeros().toPlainString() + " / " +
                            capacity.stripTrailingZeros().toPlainString() + " CU",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    CulinaryRule()
                    SectionHeader(title = "子库位", subtitle = children.size.toString() + " 个",
                        action = { CulinaryTextButton("＋ 新建", { onCreate(selected.location.id.value) }) })
                    if (children.isEmpty()) {
                        Text("暂无子库位", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        children.forEach { child ->
                            Row(Modifier.fillMaxWidth().clickable { selectedId = child.location.id.value }
                                .padding(vertical = CulinarySpacing.md), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Icon(Icons.Outlined.Inventory2, null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(child.location.name, Modifier.weight(1f).padding(start = CulinarySpacing.md))
                                Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            CulinaryRule()
                        }
                    }
                    CulinaryRule()
                    SectionHeader(title = "NFC 标签", subtitle = "功能预留")
                    Text("尚未绑定 · 当前不执行写入、读取或扫描", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (state.dialogOpen) ModalBottomSheet(onDismissRequest = onDismissDialog) {
        Column(Modifier.fillMaxWidth().heightIn(max = 760.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal).padding(bottom = CulinarySpacing.xl)) {
            Text(if (state.editingId == null) "新建库位" else "编辑库位", style = MaterialTheme.typography.titleLarge)
            Text("创建储存空间", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CulinaryRule()
            CulinaryTextField(state.name, onNameChange, "库位名称 *", singleLine = true)
            Text("所属库位", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = CulinarySpacing.md))
            Row(Modifier.fillMaxWidth().clickable { parentPicker = true }.padding(vertical = CulinarySpacing.md),
                verticalAlignment = Alignment.CenterVertically) {
                Text(state.parentId?.let { id -> state.rows.firstOrNull { it.location.id.value == id }?.location?.name } ?: "不设置父库位",
                    Modifier.weight(1f))
                androidx.compose.material3.Icon(Icons.Outlined.ExpandMore, contentDescription = "选择所属库位")
            }
            CulinaryRule()
            if (state.parentId == null) {
                Row(Modifier.fillMaxWidth().clickable { iconPicker = true }.padding(vertical = CulinarySpacing.md),
                    verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(locationIcon(state.iconKey), null, Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
                        Text("库位图标", style = MaterialTheme.typography.labelMedium)
                        Text(locationIconLabel(state.iconKey), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Icon(Icons.Outlined.ChevronRight, contentDescription = "选择图标")
                }
                CulinaryRule()
            }
            Text("库位类型", style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = CulinarySpacing.md, bottom = CulinarySpacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xxs)) {
                LocationKinds.forEach { kind -> CulinaryFilterPill(locationKindLabel(kind), state.kind == kind, { onKindSelected(kind) }) }
            }
            Row(Modifier.fillMaxWidth().clickable { moreExpanded = !moreExpanded }.padding(vertical = CulinarySpacing.lg),
                verticalAlignment = Alignment.CenterVertically) {
                Text("更多设置", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                androidx.compose.material3.Icon(if (moreExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (moreExpanded) "收起更多设置" else "展开更多设置")
            }
            if (moreExpanded) {
                CulinaryRule()
                Text("容量设置", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = CulinarySpacing.sm))
                CulinaryTextField(state.capacityLimitCu, onCapacityLimitChange, "单个容量格上限（CU）", singleLine = true)
                CulinaryRule()
                Row(
                    Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Outlined.Nfc,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
                        Text("NFC 标签", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "创建后可在库位详情中绑定",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "暂未绑定",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    androidx.compose.material3.Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth().padding(top = CulinarySpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismissDialog) { Text("取消") }
                Spacer(Modifier.weight(1f))
                CulinaryButton(if (state.isWorking) "正在保存" else "保存库位", onSave,
                    enabled = !state.isWorking && state.name.isNotBlank(), loading = state.isWorking)
            }
        }
    }

    if (parentPicker && state.dialogOpen) ModalBottomSheet(onDismissRequest = { parentPicker = false }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal).padding(bottom = CulinarySpacing.xl)) {
            Text("所属库位", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { onParentSelected(null); parentPicker = false }) { Text("不设置父库位") }
            parentCandidates.forEach { row ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { onParentSelected(row.location.id.value); parentPicker = false }
                        .padding(start = (row.depth * 14).dp)
                        .padding(vertical = CulinarySpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(row.location.name, Modifier.weight(1f))
                    if (state.parentId == row.location.id.value) Text("已选", color = MaterialTheme.colorScheme.primary)
                }
                CulinaryRule()
            }
        }
    }

    if (iconPicker && state.dialogOpen && state.parentId == null) ModalBottomSheet(onDismissRequest = { iconPicker = false }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal).padding(bottom = CulinarySpacing.xl)) {
            Text("选择库位图标", style = MaterialTheme.typography.titleLarge)
            Text("选择一个最能代表该储存空间的图标", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(CulinarySpacing.lg))
            LocationIconOptions.chunked(4).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.sm)) {
                    group.forEach { option ->
                        val chosen = state.iconKey == option.key
                        Column(Modifier.weight(1f).clickable { onIconSelected(option.key) }.padding(vertical = CulinarySpacing.xs),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            androidx.compose.material3.Surface(
                                modifier = Modifier.size(58.dp), shape = MaterialTheme.shapes.large,
                                color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                border = if (chosen) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    androidx.compose.material3.Icon(option.icon, option.label, Modifier.size(29.dp),
                                        tint = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(option.label, style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = CulinarySpacing.xs))
                        }
                    }
                    repeat(4 - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = CulinarySpacing.lg), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { iconPicker = false }) { Text("确认选择") }
            }
        }
    }

    if (managementMenu && selected != null) ModalBottomSheet(onDismissRequest = { managementMenu = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = CulinarySpacing.pageHorizontal).padding(bottom = CulinarySpacing.xl)) {
            Text(selected.location.name, style = MaterialTheme.typography.titleLarge)
            ManagementActionRow(Icons.Outlined.Edit, "编辑库位", "修改名称、层级与库位属性") {
                managementMenu = false; onRename(selected.location.id.value)
            }
            CulinaryRule()
            ManagementActionRow(Icons.Outlined.Calculate, "重新计算容量", "按当前在库批次重建容量占用") {
                managementMenu = false; onRecalculateCapacity(selected.location.id.value)
            }
            CulinaryRule()
            ManagementActionRow(Icons.Outlined.DeleteOutline, "删除库位", "沿用现有删除限制", danger = true) {
                managementMenu = false; onRequestDelete(selected.location.id.value)
            }
        }
    }
    if (state.deleteTargetId != null) {
        ModalBottomSheet(onDismissRequest = onCancelDelete) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CulinarySpacing.pageHorizontal)
                    .padding(bottom = CulinarySpacing.lg),
            ) {
                Text("删除库位", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(CulinarySpacing.sm))
                Text(
                    if (state.deleteBlocked) {
                        "该库位下仍存在库存或子库位，请先迁移。"
                    } else {
                        "当前版本不开放删除库位。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(CulinarySpacing.md))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CulinaryTextButton("取消", onCancelDelete)
                    CulinaryTextButton("确认", onConfirmDelete, danger = true)
                }
            }
        }
    }
}

@Composable
private fun ManagementActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = CulinarySpacing.md), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(icon, null, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = CulinarySpacing.md)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LocationTreeRow(
    row: LocationRow,
    byParent: Map<String?, List<LocationRow>>,
    expandedIds: Set<String>,
    onToggle: (String) -> Unit,
    onOpen: (String) -> Unit,
    depth: Int,
) {
    val id = row.location.id.value
    val children = byParent[id].orEmpty().sortedBy { it.location.name }
    val hasChildren = children.isNotEmpty()
    val isExpanded = id in expandedIds

    Row(
        Modifier.fillMaxWidth()
            .pointerInput(id, hasChildren, isExpanded) {
                detectTapGestures(
                    onTap = { if (hasChildren) onToggle(id) else onOpen(id) },
                    onDoubleTap = { onOpen(id) },
                )
            }
            .padding(start = (depth * 28).dp)
            .padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(
            if (depth == 0) locationIcon(row.location.iconKey) else Icons.Outlined.Inventory2,
            contentDescription = null,
            modifier = Modifier.size(if (depth == 0) 30.dp else 22.dp),
            tint = if (depth == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            Modifier.weight(1f)
                .padding(start = CulinarySpacing.md)
                .padding(vertical = CulinarySpacing.xs),
        ) {
            Text(
                row.location.name,
                style = if (depth == 0) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (depth == 0) {
                    row.childCount.toString() + " 个子库位" +
                        if (row.stockArchiveIds.isNotEmpty()) "  ·  " + row.stockArchiveIds.size + " 项档案" else ""
                } else {
                    if (row.hasStock) "有库存" else if (row.childCount > 0) row.childCount.toString() + " 个下级库位" else "空库位"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (hasChildren) {
            Text(if (isExpanded) "已展开" else "${row.childCount} 个下级",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (isExpanded) {
        children.forEach { child ->
            LocationTreeRow(
                row = child,
                byParent = byParent,
                expandedIds = expandedIds,
                onToggle = onToggle,
                onOpen = onOpen,
                depth = depth + 1,
            )
        }
    }
}

private data class LocationIconOption(
    val key: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private val LocationIconOptions = listOf(
    LocationIconOption("warehouse", "仓库", Icons.Outlined.HomeWork),
    LocationIconOption("fridge", "冰箱", Icons.Outlined.Kitchen),
    LocationIconOption("freezer", "冷冻", Icons.Outlined.AcUnit),
    LocationIconOption("cabinet", "储物柜", Icons.Outlined.Inventory2),
    LocationIconOption("box", "储物箱", Icons.Outlined.AllInbox),
    LocationIconOption("shelf", "货架", Icons.Outlined.Inventory),
    LocationIconOption("lab", "实验室", Icons.Outlined.Science),
    LocationIconOption("wine", "酒柜", Icons.Outlined.WineBar),
    LocationIconOption("medicine", "药品柜", Icons.Outlined.Medication),
    LocationIconOption("drawer", "抽屉", Icons.Outlined.Archive),
    LocationIconOption("pantry", "储藏室", Icons.Outlined.Category),
    LocationIconOption("other", "其他", Icons.Outlined.Widgets),
)

private fun normalizedLocationIconKey(key: String?): String = when (key) {
    null, "", "shelves" -> "warehouse"
    "box" -> "box"
    "shelf" -> "shelf"
    else -> key
}

private fun locationIcon(key: String?): androidx.compose.ui.graphics.vector.ImageVector =
    LocationIconOptions.firstOrNull { it.key == normalizedLocationIconKey(key) }?.icon ?: Icons.Outlined.Inventory2

private fun locationIconLabel(key: String?): String =
    LocationIconOptions.firstOrNull { it.key == normalizedLocationIconKey(key) }?.label ?: "默认图标"
