package com.culinary.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.entity.PurchaseOrderEntity
import com.culinary.core.database.entity.PurchaseOrderItemEntity
import com.culinary.core.database.model.PurchaseOrderItemStatusDb
import com.culinary.core.database.model.PurchaseOrderStatusDb
import com.culinary.core.designsystem.component.CulinaryIconButton
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.designsystem.theme.CulinaryTextStyles
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class PurchaseArchiveChoice(
    val archiveId: String,
    val productId: String,
    val name: String,
    val supplier: String,
    val unitId: String,
    val unitName: String,
    val englishName: String = "",
    val specification: String = "",
)

data class PurchaseDraftLine(
    val archive: PurchaseArchiveChoice,
    val quantity: String = "1",
)

data class PurchaseDetailLine(
    val name: String,
    val supplier: String,
    val quantity: Double,
    val unit: String,
    val englishName: String = "",
    val specification: String = "",
    val itemStatus: PurchaseOrderItemStatusDb = PurchaseOrderItemStatusDb.OPEN,
)

data class PurchaseWorkflowState(
    val archives: List<PurchaseArchiveChoice> = emptyList(),
    val draftLines: List<PurchaseDraftLine> = emptyList(),
    val orders: List<PurchaseOrderEntity> = emptyList(),
    val selectedOrder: PurchaseOrderEntity? = null,
    val detailLines: List<PurchaseDetailLine> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class PurchaseWorkflowViewModel
    @Inject
    constructor(
        private val database: CulinaryDatabase,
    ) : ViewModel() {
        private val _state = MutableStateFlow(PurchaseWorkflowState())
        val state = _state.asStateFlow()

        fun loadArchives() {
            viewModelScope.launch {
                _state.value = _state.value.copy(loading = true, error = null)
                runCatching {
                    database.inventoryArchiveDao().listActive().mapNotNull { archive ->
                        val link =
                            database.inventoryArchiveProductDao().listByArchive(archive.id).firstOrNull()
                                ?: return@mapNotNull null
                        val product =
                            database.productDao().findById(link.productId)
                                ?: return@mapNotNull null
                        val unitId = archive.purchaseUnitId ?: archive.stockUnitId
                        val unit = database.unitDao().findById(unitId)
                        PurchaseArchiveChoice(
                            archiveId = archive.id,
                            productId = product.id,
                            name =
                                listOf(archive.name, archive.brand, archive.productSpecification)
                                    .filterNotNull()
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                            supplier = archive.supplierName.orEmpty(),
                            unitId = unitId,
                            unitName = unit?.name ?: "单位",
                            englishName = archive.englishName.orEmpty(),
                            specification =
                                archive.purchaseSpecification ?: archive.productSpecification
                                    ?: product.packageLabel.orEmpty(),
                        )
                    }
                }.onSuccess { choices ->
                    _state.value = _state.value.copy(archives = choices, loading = false)
                }.onFailure {
                    _state.value = _state.value.copy(loading = false, error = "库存档案读取失败")
                }
            }
        }

        fun addLine(archiveId: String) {
            val choice = _state.value.archives.firstOrNull { it.archiveId == archiveId } ?: return
            val lines = _state.value.draftLines.toMutableList()
            val index = lines.indexOfFirst { it.archive.archiveId == archiveId }
            if (index >= 0) {
                val quantity = lines[index].quantity.toDoubleOrNull()?.plus(1.0) ?: 1.0
                lines[index] = lines[index].copy(quantity = quantity.toString())
            } else {
                lines += PurchaseDraftLine(choice)
            }
            _state.value = _state.value.copy(draftLines = lines)
        }

        fun changeQuantity(
            archiveId: String,
            value: String,
        ) {
            _state.value =
                _state.value.copy(
                    draftLines =
                        _state.value.draftLines.map {
                            if (it.archive.archiveId == archiveId) {
                                it.copy(quantity = value.filter { ch -> ch.isDigit() || ch == '.' })
                            } else {
                                it
                            }
                        },
                )
        }

        fun removeLine(archiveId: String) {
            _state.value =
                _state.value.copy(
                    draftLines = _state.value.draftLines.filterNot { it.archive.archiveId == archiveId },
                )
        }

        fun create(
            title: String,
            expectedDate: String,
            note: String,
            onSaved: () -> Unit,
        ) {
            val lines = _state.value.draftLines
            if (title.isBlank() || lines.isEmpty() || lines.any { (it.quantity.toDoubleOrNull() ?: 0.0) <= 0.0 }) {
                _state.value = _state.value.copy(error = "请填写采购单标题，并添加有效的采购数量")
                return
            }
            viewModelScope.launch {
                runCatching {
                    val now = System.currentTimeMillis()
                    val id = UUID.randomUUID().toString()
                    val order =
                        PurchaseOrderEntity(
                            id = id,
                            code = "PO-$now",
                            status = PurchaseOrderStatusDb.DRAFT,
                            expectedDate = expectedDate.ifBlank { null },
                            notes = title + if (note.isBlank()) "" else "\n$note",
                            createdAt = now,
                            updatedAt = now,
                        )
                    database.purchaseOrderDao().insert(order)
                    database.purchaseOrderItemDao().insertAll(
                        lines.map { line ->
                            PurchaseOrderItemEntity(
                                id = UUID.randomUUID().toString(),
                                purchaseOrderId = id,
                                productId = line.archive.productId,
                                orderedQty = line.quantity.toDouble(),
                                unitId = line.archive.unitId,
                                status = PurchaseOrderItemStatusDb.OPEN,
                                createdAt = now,
                                updatedAt = now,
                            )
                        },
                    )
                }.onSuccess {
                    _state.value = _state.value.copy(draftLines = emptyList(), error = null)
                    onSaved()
                }.onFailure {
                    _state.value = _state.value.copy(error = "采购单保存失败，请检查商品档案和采购单位")
                }
            }
        }

        fun loadOrders() {
            viewModelScope.launch {
                runCatching { database.purchaseOrderDao().listAll() }
                    .onSuccess { _state.value = _state.value.copy(orders = it) }
                    .onFailure { _state.value = _state.value.copy(error = "采购记录读取失败") }
            }
        }

        fun loadDetail(id: String) {
            viewModelScope.launch {
                runCatching {
                    val order = database.purchaseOrderDao().findById(id) ?: error("采购单不存在")
                    val lines =
                        database.purchaseOrderItemDao().listByOrder(id).map { item ->
                            val product = database.productDao().findById(item.productId)
                            val link = database.inventoryArchiveProductDao().findByProduct(item.productId)
                            val archive = link?.let { database.inventoryArchiveDao().findById(it.archiveId) }
                            val unit = database.unitDao().findById(item.unitId)
                            val supplier =
                                archive?.supplierName
                                    ?: product?.supplierId?.let { database.supplierDao().findById(it)?.name }.orEmpty()
                            PurchaseDetailLine(
                                name = archive?.name ?: product?.name ?: "已归档商品",
                                supplier = supplier,
                                quantity = item.orderedQty,
                                unit = unit?.name ?: "",
                                englishName = archive?.englishName.orEmpty(),
                                specification =
                                    archive?.purchaseSpecification ?: archive?.productSpecification
                                        ?: product?.packageLabel.orEmpty(),
                                itemStatus = item.status,
                            )
                        }
                    order to lines
                }.onSuccess { (order, lines) ->
                    _state.value = _state.value.copy(selectedOrder = order, detailLines = lines, error = null)
                }.onFailure { _state.value = _state.value.copy(error = "采购单详情读取失败") }
            }
        }

        fun markOrdered() {
            val order = _state.value.selectedOrder ?: return
            viewModelScope.launch {
                val now = System.currentTimeMillis()
                database.purchaseOrderDao().update(
                    order.copy(
                        status = PurchaseOrderStatusDb.ORDERED,
                        orderedAt = now,
                        updatedAt = now,
                        revision = order.revision + 1,
                    ),
                )
                loadDetail(order.id)
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseCreateRoute(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: PurchaseWorkflowViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showArchivePicker by remember { mutableStateOf(false) }
    val archiveSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) { viewModel.loadArchives() }
    Column(Modifier.fillMaxSize()) {
        PurchaseTopBar(onBack = onBack) {
            TextButton(onClick = { viewModel.create(title, date, note, onSaved) }) {
                Text(
                    "保存",
                    color =
                        androidx.compose.ui.graphics
                            .Color(0xFF8A6A2B),
                )
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("新建采购单", style = MaterialTheme.typography.headlineSmall)
            Text(
                "PURCHASE RECORD",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 5.dp, bottom = 18.dp),
            )
            PurchaseRule()
            PurchaseHeading("基本信息")
            PurchaseField("采购单名称", title) { title = it }
            PurchaseRule()
            PurchaseHeading("采购项目")
            Text("共 " + state.draftLines.size + " 项", color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.draftLines.forEach { line ->
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    Text(line.archive.name, style = MaterialTheme.typography.titleMedium)
                    if (line.archive.englishName.isNotBlank()) {
                        Text(
                            line.archive.englishName,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "规格：" + line.archive.specification.ifBlank { line.archive.unitName } + " · 采购商：" +
                            line.archive.supplier.ifBlank { "未设置" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        BasicPurchaseQuantity(line.quantity) { viewModel.changeQuantity(line.archive.archiveId, it) }
                        Text(line.archive.unitName)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { viewModel.removeLine(line.archive.archiveId) }) { Text("移除") }
                    }
                }
                PurchaseRule()
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.loadArchives()
                        showArchivePicker = true
                    }.padding(vertical = 12.dp),
            ) {
                Text(
                    "＋ 从库存档案添加食材",
                    color =
                        androidx.compose.ui.graphics
                            .Color(0xFF8A6A2B),
                )
            }
            PurchaseRule()
            PurchaseHeading("采购信息")
            PurchaseInfo(
                "涉及采购商",
                state.draftLines
                    .map { it.archive.supplier }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .size
                    .toString() + " 家",
            )
            PurchaseEditInfo("预计采购日期", date.ifBlank { "选择日期" }) { date = it }
            PurchaseEditInfo("备注", note.ifBlank { "添加备注" }) { note = it }
            PurchaseRule()
            PurchaseInfo("采购项目", state.draftLines.size.toString() + " 项")
            PurchaseInfo("创建时间", "系统自动记录")
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (showArchivePicker) {
        ModalBottomSheet(
            onDismissRequest = { showArchivePicker = false },
            sheetState = archiveSheetState,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text("从库存档案添加食材", style = MaterialTheme.typography.titleMedium)
                Text(
                    "选择档案后加入本张采购单，可连续添加多项",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 5.dp, bottom = 14.dp),
                )
                when {
                    state.loading -> Text("正在读取库存档案", modifier = Modifier.padding(vertical = 18.dp))
                    state.archives.isEmpty() -> Text("暂无可采购的库存档案", modifier = Modifier.padding(vertical = 18.dp))
                    else ->
                        LazyColumn(Modifier.height(420.dp)) {
                            items(state.archives, key = { it.archiveId }) { archive ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.addLine(
                                                archive.archiveId,
                                            )
                                        }.padding(vertical = 13.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(archive.name, style = MaterialTheme.typography.bodyLarge)
                                        if (archive.englishName.isNotBlank()) {
                                            Text(
                                                archive.englishName,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            "采购商：" +
                                                archive.supplier.ifBlank {
                                                    "未设置"
                                                } + " · " + archive.unitName,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        if (state.draftLines.any {
                                                it.archive.archiveId == archive.archiveId
                                            }
                                        ) {
                                            "已添加"
                                        } else {
                                            "＋ 添加"
                                        },
                                        color =
                                            androidx.compose.ui.graphics
                                                .Color(0xFF8A6A2B),
                                    )
                                }
                                PurchaseRule()
                            }
                        }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun PurchaseListRoute(
    onBack: () -> Unit,
    onNew: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: PurchaseWorkflowViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var search by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.loadOrders() }
    val rows =
        state.orders.filter {
            (it.notes?.substringBefore("\\n") ?: "").contains(query, true) ||
                it.code.contains(query, true)
        }
    Column(Modifier.fillMaxSize()) {
        PurchaseTopBar(onBack = onBack) {
            TextButton(onClick = onNew) {
                Text(
                    "＋ 新建",
                    color =
                        androidx.compose.ui.graphics
                            .Color(0xFF8A6A2B),
                )
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("采购单", style = CulinaryTextStyles.sectionTitle, modifier = Modifier.weight(1f))
                PurchaseSearchIsland(
                    expanded = search,
                    query = query,
                    onQueryChange = { query = it },
                    onExpand = { search = true },
                    onCollapse = {
                        search = false
                        query = ""
                    },
                    modifier = Modifier.widthIn(max = 220.dp),
                )
            }
            Text(
                "PURCHASE RECORDS",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            PurchaseRule()
            LazyColumn(Modifier.weight(1f)) {
                items(rows, key = { it.id }) { order ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(order.id) }.padding(vertical = 17.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                order.notes?.substringBefore("\\n")?.ifBlank {
                                    order.code
                                } ?: order.code,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "›",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "创建日期： " + purchaseDate(order.createdAt),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 7.dp),
                        )
                        Text(
                            "创建时间： " + purchaseTime(order.createdAt),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                        Text(
                            purchaseStatusLabel(order.status),
                            color =
                                androidx.compose.ui.graphics
                                    .Color(0xFF8A6A2B),
                            modifier = Modifier.padding(top = 5.dp),
                        )
                    }
                    PurchaseRule()
                }
            }
        }
    }
}

@Composable
fun PurchaseDetailRoute(
    id: String,
    onBack: () -> Unit,
    viewModel: PurchaseWorkflowViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(id) { viewModel.loadDetail(id) }
    val order = state.selectedOrder?.takeIf { it.id == id }
    val note = order?.notes?.substringAfter("\\n", "")?.ifBlank { "无" } ?: "无"
    val suppliers =
        state.detailLines
            .map { it.supplier }
            .filter { it.isNotBlank() }
            .distinct()
            .size
    Column(Modifier.fillMaxSize()) {
        PurchaseTopBar(onBack = onBack) {
            if (order?.status == PurchaseOrderStatusDb.DRAFT) {
                TextButton(onClick = viewModel::markOrdered) {
                    Text(
                        "确认下单",
                        color =
                            androidx.compose.ui.graphics
                                .Color(0xFF8A6A2B),
                    )
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(
                order?.notes?.substringBefore("\\n")?.ifBlank {
                    order.code
                } ?: "采购单详情",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                "PURCHASE RECORD",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 5.dp, bottom = 12.dp),
            )
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "创建日期： " + (order?.let { purchaseDate(it.createdAt) } ?: ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "创建时间： " + (order?.let { purchaseTime(it.createdAt) } ?: ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    order?.let { purchaseStatusLabel(it.status) } ?: "",
                    color =
                        androidx.compose.ui.graphics
                            .Color(0xFF8A6A2B),
                )
            }
            PurchaseRule(Modifier.padding(top = 16.dp))
            PurchaseHeading("采购项目")
            Text("共 " + state.detailLines.size + " 项", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f)) {
                items(state.detailLines) { line ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(line.name, style = MaterialTheme.typography.titleMedium)
                                if (line.englishName.isNotBlank()) {
                                    Text(
                                        line.englishName,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (line.specification.isNotBlank()) {
                                    Text(
                                        line.specification,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                line.quantity.toString() + " " + line.unit,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Row {
                            Text(
                                "采购商： " +
                                    line.supplier.ifBlank {
                                        "未设置"
                                    },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                purchaseItemStatus(line.itemStatus),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    PurchaseRule()
                }
                item {
                    PurchaseHeading("采购信息")
                    PurchaseInfo("涉及采购商", suppliers.toString() + " 家")
                    PurchaseInfo("预计采购日期", order?.expectedDate ?: "未指定")
                    PurchaseInfo("备注", note)
                    PurchaseRule()
                    PurchaseHeading("关联信息")
                    PurchaseInfo("创建方式", if (order?.sourcePlanId == null) "手动创建" else "今日计划自动生成")
                    PurchaseInfo("关联今日计划", order?.sourcePlanId ?: "无")
                    PurchaseRule()
                    PurchaseInfo("当前状态", order?.let { purchaseStatusLabel(it.status) } ?: "")
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseTopBar(
    onBack: () -> Unit,
    action: @Composable () -> Unit,
) {
    TopAppBar(
        title = {},
        navigationIcon = {
            CulinaryIconButton(
                icon = CulinaryIcons.Back,
                contentDescription = "返回",
                onClick = onBack,
            )
        },
        actions = { action() },
        // Purchase routes render inside Scaffold content rather than Scaffold.topBar.
        // Scaffold has already applied the system-bar inset to this content; do not
        // apply the TopAppBar status-bar inset a second time.
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors =
            androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
    )
}

@Composable
private fun PurchaseSearchIsland(
    expanded: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .width(if (expanded) 292.dp else 48.dp)
                .height(48.dp)
                .animateContentSize(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (expanded) CulinarySpacing.sm else 0.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CulinaryIcons.Search,
                contentDescription = if (expanded) null else "搜索采购单",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier =
                    if (expanded) {
                        Modifier.size(20.dp)
                    } else {
                        Modifier
                            .fillMaxSize()
                            .clickable(onClick = onExpand)
                            .padding(14.dp)
                    },
            )
            if (expanded) {
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.weight(1f),
                    decorationBox = { innerTextField ->
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.padding(start = CulinarySpacing.xs),
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "搜索采购单名称或单号",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Icon(
                    imageVector = CulinaryIcons.Close,
                    contentDescription = "收起搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp).clickable(onClick = onCollapse).padding(9.dp),
                )
            }
        }
    }
}

@Composable
private fun PurchaseRule(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    )
}

@Composable
private fun PurchaseHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        modifier = Modifier.padding(top = 16.dp, bottom = 10.dp),
    )
}

@Composable
private fun PurchaseField(
    label: String,
    value: String,
    change: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        BasicTextField(
            value = value,
            onValueChange = change,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        )
        PurchaseRule()
    }
}

@Composable
private fun BasicPurchaseQuantity(
    value: String,
    change: (String) -> Unit,
) {
    BasicTextField(value = value, onValueChange = change, singleLine = true, modifier = Modifier.width(54.dp))
}

@Composable
private fun PurchaseInfo(
    label: String,
    value: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value)
    }
}

@Composable
private fun PurchaseEditInfo(
    label: String,
    value: String,
    change: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        BasicTextField(value = value, onValueChange = change, singleLine = true)
    }
}

private fun purchaseDate(time: Long) =
    java.text.SimpleDateFormat("yyyy.MM.dd", java.util.Locale.getDefault()).format(java.util.Date(time))

private fun purchaseTime(time: Long) =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(time))

private fun purchaseItemStatus(status: PurchaseOrderItemStatusDb) =
    when (status) {
        PurchaseOrderItemStatusDb.OPEN -> "待采购"
        PurchaseOrderItemStatusDb.PARTIAL -> "部分到货"
        PurchaseOrderItemStatusDb.RECEIVED -> "已到货"
        PurchaseOrderItemStatusDb.CANCELLED -> "已取消"
    }

private fun purchaseStatusLabel(status: PurchaseOrderStatusDb): String =
    when (status) {
        PurchaseOrderStatusDb.DRAFT -> "待采购"
        PurchaseOrderStatusDb.ORDERED -> "已下单"
        PurchaseOrderStatusDb.PARTIALLY_RECEIVED -> "部分到货"
        PurchaseOrderStatusDb.RECEIVED -> "已完成"
        PurchaseOrderStatusDb.CANCELLED -> "已取消"
    }
