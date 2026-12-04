package com.culinary.feature.inventory

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.database.dao.InventoryBatchDao
import com.culinary.core.database.dao.StorageLocationDao
import com.culinary.core.database.entity.StorageLocationEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NfcLocationDescendant(
    val location: StorageLocationEntity,
    val depth: Int,
    val batchCount: Int,
)

data class NfcLocationSnapshot(
    val location: StorageLocationEntity,
    val path: List<String>,
    val directBatchCount: Int,
    val descendants: List<NfcLocationDescendant>,
)

@HiltViewModel
class InventoryNfcViewModel @Inject constructor(
    private val locations: StorageLocationDao,
    private val batches: InventoryBatchDao,
) : ViewModel() {
    private val _snapshot = MutableStateFlow<NfcLocationSnapshot?>(null)
    val snapshot = _snapshot.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun load(locationId: String) {
        viewModelScope.launch {
            val all = locations.listActive()
            val selected = all.firstOrNull { it.id == locationId }
            if (selected == null) {
                _snapshot.value = null
                _error.value = "标签关联的库位不存在或已停用"
                return@launch
            }
            val byId = all.associateBy { it.id }
            val path = mutableListOf(selected.name)
            var parent = selected.parentId
            while (parent != null) {
                val node = byId[parent] ?: break
                path.add(0, node.name)
                parent = node.parentId
            }
            val descendants = mutableListOf<Pair<StorageLocationEntity, Int>>()
            fun append(parentId: String, depth: Int) {
                all.filter { it.parentId == parentId }.forEach { child ->
                    descendants += child to depth
                    append(child.id, depth + 1)
                }
            }
            append(selected.id, 0)
            _snapshot.value = NfcLocationSnapshot(
                location = selected,
                path = path,
                directBatchCount = batches.countAtLocation(selected.id),
                descendants = descendants.map { (location, depth) ->
                    NfcLocationDescendant(location, depth, batches.countAtLocation(location.id))
                },
            )
            _error.value = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryNfcSheet(viewModel: InventoryNfcViewModel = hiltViewModel()) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var writeMessage by remember { mutableStateOf<String?>(null) }
    val snapshot by viewModel.snapshot.collectAsState()
    val error by viewModel.error.collectAsState()

    LaunchedEffect(Unit) {
        InventoryNfcBridge.events.collect { event ->
            when (event) {
                is InventoryNfcBridge.Event.LocationRead -> {
                    selectedId = event.locationId
                    writeMessage = null
                    viewModel.load(event.locationId)
                }
                is InventoryNfcBridge.Event.WriteResult -> {
                    writeMessage = if (event.success) {
                        "标签绑定成功 · ${event.message}"
                    } else {
                        "标签绑定失败：${event.message}"
                    }
                }
            }
        }
    }

    if (selectedId != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedId = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            tonalElevation = 0.dp,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 2.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    snapshot?.location?.name ?: "正在读取库位",
                    style = MaterialTheme.typography.titleLarge,
                )
                snapshot?.let { value ->
                    Text(
                        value.path.joinToString(" / "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "直接库存：${value.directBatchCount} 个在库批次",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (value.descendants.isNotEmpty()) {
                        Text("下级库位", style = MaterialTheme.typography.titleSmall)
                        value.descendants.forEach { child ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (child.depth * 16).dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(child.location.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (child.batchCount > 0) "${child.batchCount} 个批次" else "暂无库存",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                writeMessage?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
            }
        }
    }
}
