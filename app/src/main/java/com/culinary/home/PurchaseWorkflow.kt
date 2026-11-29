package com.culinary.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.entity.PurchaseOrderEntity
import com.culinary.core.database.entity.PurchaseOrderItemEntity
import com.culinary.core.database.model.PurchaseOrderStatusDb
import com.culinary.core.database.model.PurchaseOrderItemStatusDb
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PurchaseArchiveChoice(
    val archiveId: String,
    val productId: String,
    val name: String,
    val supplier: String,
    val unitId: String,
    val unitName: String,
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
class PurchaseWorkflowViewModel @Inject constructor(
    private val database: CulinaryDatabase,
) : ViewModel() {
    private val _state = MutableStateFlow(PurchaseWorkflowState())
    val state = _state.asStateFlow()

    fun loadArchives() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching {
                database.inventoryArchiveDao().listActive().mapNotNull { archive ->
                    val link = database.inventoryArchiveProductDao().listByArchive(archive.id).firstOrNull()
                        ?: return@mapNotNull null
                    val product = database.productDao().findById(link.productId)
                        ?: return@mapNotNull null
                    val unitId = archive.purchaseUnitId ?: archive.stockUnitId
                    val unit = database.unitDao().findById(unitId)
                    PurchaseArchiveChoice(
                        archiveId = archive.id,
                        productId = product.id,
                        name = listOf(archive.name, archive.brand, archive.productSpecification)
                            .filterNotNull()
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        supplier = archive.supplierName.orEmpty(),
                        unitId = unitId,
                        unitName = unit?.name ?: "单位",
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
        }
        else lines += PurchaseDraftLine(choice)
        _state.value = _state.value.copy(draftLines = lines)
    }

    fun changeQuantity(archiveId: String, value: String) {
        _state.value = _state.value.copy(draftLines = _state.value.draftLines.map {
            if (it.archive.archiveId == archiveId) {
                it.copy(quantity = value.filter { ch -> ch.isDigit() || ch == '.' })
            } else {
                it
            }
        })
    }

    fun removeLine(archiveId: String) {
        _state.value = _state.value.copy(
            draftLines = _state.value.draftLines.filterNot { it.archive.archiveId == archiveId },
        )
    }

    fun create(title: String, expectedDate: String, note: String, onSaved: () -> Unit) {
        val lines = _state.value.draftLines
        if (title.isBlank() || lines.isEmpty() || lines.any { (it.quantity.toDoubleOrNull() ?: 0.0) <= 0.0 }) {
            _state.value = _state.value.copy(error = "请填写采购单标题，并添加有效的采购数量")
            return
        }
        viewModelScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val id = UUID.randomUUID().toString()
                val order = PurchaseOrderEntity(
                    id = id,
                    code = "PO-$now",
                    status = PurchaseOrderStatusDb.DRAFT,
                    expectedDate = expectedDate.ifBlank { null },
                    notes = title + if (note.isBlank()) "" else "\n$note",
                    createdAt = now,
                    updatedAt = now,
                )
                database.purchaseOrderDao().insert(order)
                database.purchaseOrderItemDao().insertAll(lines.map { line ->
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
                })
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
                val lines = database.purchaseOrderItemDao().listByOrder(id).map { item ->
                    val product = database.productDao().findById(item.productId)
                    val link = database.inventoryArchiveProductDao().findByProduct(item.productId)
                    val archive = link?.let { database.inventoryArchiveDao().findById(it.archiveId) }
                    val unit = database.unitDao().findById(item.unitId)
                    val supplier = archive?.supplierName
                        ?: product?.supplierId?.let { database.supplierDao().findById(it)?.name }.orEmpty()
                    PurchaseDetailLine(
                        name = archive?.name ?: product?.name ?: "已归档商品",
                        supplier = supplier,
                        quantity = item.orderedQty,
                        unit = unit?.name ?: "",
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
    LaunchedEffect(Unit) { viewModel.loadArchives() }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { viewModel.create(title, date, note, onSaved) }) { Text("保存采购单") }
        }
        Text("新建采购单", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("采购单标题") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = date,
            onValueChange = { date = it },
            label = { Text("计划采购日期（YYYY-MM-DD，可选）") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("备注（可选）") },
            modifier = Modifier.fillMaxWidth(),
        )
        Text("从库存档案添加商品", style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.weight(1f)) {
            items(state.archives, key = { it.archiveId }) { archive ->
                Column(
                    Modifier.fillMaxWidth()
                        .clickable { viewModel.addLine(archive.archiveId) }
                        .padding(vertical = 9.dp),
                ) {
                    Text(archive.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "供应商：${archive.supplier.ifBlank { "未设置" }} · 采购单位：${archive.unitName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "＋ 添加",
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Text("本单商品", style = MaterialTheme.typography.titleMedium)
        state.draftLines.forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(line.archive.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = line.quantity,
                    onValueChange = { viewModel.changeQuantity(line.archive.archiveId, it) },
                    label = { Text(line.archive.unitName) },
                    modifier = Modifier.weight(0.55f),
                    singleLine = true,
                )
                TextButton(onClick = { viewModel.removeLine(line.archive.archiveId) }) { Text("移除") }
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
    LaunchedEffect(Unit) { viewModel.loadOrders() }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onNew) { Text("＋ 新建") }
        }
        Text("完整采购单", style = MaterialTheme.typography.titleLarge)
        LazyColumn {
            items(state.orders, key = { it.id }) { order ->
                Column(Modifier.fillMaxWidth().clickable { onOpen(order.id) }.padding(vertical = 13.dp)) {
                    Text(
                        order.notes?.substringBefore("\n")?.ifBlank { order.code } ?: order.code,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "创建时间：${java.text.SimpleDateFormat(
                            "yyyy.MM.dd HH:mm",
                            java.util.Locale.getDefault(),
                        ).format(java.util.Date(order.createdAt))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        purchaseStatusLabel(order.status),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

@Composable
fun PurchaseDetailRoute(id: String, onBack: () -> Unit, viewModel: PurchaseWorkflowViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(id) { viewModel.loadDetail(id) }
    val order = state.selectedOrder
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(onClick = onBack) { Text("返回采购单") }
        Text(
            order?.let { purchase ->
                purchase.notes?.substringBefore("\n")?.ifBlank { purchase.code } ?: purchase.code
            } ?: "采购单详情",
            style = MaterialTheme.typography.titleLarge,
        )
        order?.let {
            Text("单号：${it.code}", style = MaterialTheme.typography.labelSmall)
            Text(
                "创建时间：${java.text.SimpleDateFormat(
                    "yyyy.MM.dd HH:mm",
                    java.util.Locale.getDefault(),
                ).format(java.util.Date(it.createdAt))}",
                style = MaterialTheme.typography.labelSmall,
            )
            Text("计划采购日期：${it.expectedDate ?: "未指定"}", style = MaterialTheme.typography.labelSmall)
            Text(
                "状态：${purchaseStatusLabel(it.status)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        state.detailLines.forEach { line ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(line.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "数量：${line.quantity} ${line.unit} · 供应商：${line.supplier.ifBlank { "未设置" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (order?.status == PurchaseOrderStatusDb.DRAFT) {
            TextButton(onClick = viewModel::markOrdered) { Text("确认已下单") }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}


private fun purchaseStatusLabel(status: PurchaseOrderStatusDb): String =
    when (status) {
        PurchaseOrderStatusDb.DRAFT -> "待采购"
        PurchaseOrderStatusDb.ORDERED -> "已下单"
        PurchaseOrderStatusDb.PARTIALLY_RECEIVED -> "部分到货"
        PurchaseOrderStatusDb.RECEIVED -> "已完成"
        PurchaseOrderStatusDb.CANCELLED -> "已取消"
    }
