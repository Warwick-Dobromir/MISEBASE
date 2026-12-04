package com.culinary.kitchen.archive

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.culinary.core.common.Outcome
import com.culinary.core.data.kitchen.KitchenArchiveEntry
import com.culinary.core.data.kitchen.KitchenArchiveKind
import com.culinary.core.data.kitchen.KitchenArchiveReader
import com.culinary.core.database.dao.ArchiveCategoryDao
import com.culinary.core.database.dao.KitchenStudioRecordDao
import com.culinary.core.database.entity.KitchenStudioRecordEntity
import com.culinary.core.domain.model.ArchiveLibrary
import com.culinary.core.domain.model.KitchenRecordKind
import com.culinary.core.domain.repository.ArchiveCategoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToLong

private enum class KitchenStudioKind(
    val value: String,
    val library: ArchiveLibrary,
) {
    COCKTAIL("COCKTAIL", ArchiveLibrary.COCKTAIL),
    SEASONAL_MENU("SEASONAL_MENU", ArchiveLibrary.SEASONAL_MENU),
    HISTORICAL_MENU("HISTORICAL_MENU", ArchiveLibrary.HISTORICAL_MENU),
    ;

    companion object {
        fun from(value: String): KitchenStudioKind = entries.first { it.value == value }
    }
}

internal data class KitchenStudioDraft(
    val name: String = "",
    val englishName: String = "",
    val subtitle: String = "",
    val description: String = "",
    val imageUri: String = "",
    val imageCredit: String = "",
    val imageLicense: String = "",
    val imageSourceUrl: String = "",
    val categoryId: String? = null,
    val fieldA: String = "",
    val fieldB: String = "",
    val fieldC: String = "",
    val fieldD: String = "",
    val fieldE: String = "",
    val alcoholClass: String = "含酒精",
    val beverageStyle: String = "",
    val flavorProfile: String = "",
    val effectiveFrom: Long? = null,
    val effectiveTo: Long? = null,
)

internal data class KitchenStudioUiState(
    val record: KitchenStudioRecordEntity? = null,
    val categories: List<com.culinary.core.database.entity.ArchiveCategoryEntity> = emptyList(),
    val availableLinks: List<KitchenArchiveEntry> = emptyList(),
    val draft: KitchenStudioDraft = KitchenStudioDraft(),
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
    val archived: Boolean = false,
    val duplicatedId: String? = null,
)

@HiltViewModel
class KitchenStudioRecordViewModel
    @Inject
    constructor(
        private val recordDao: KitchenStudioRecordDao,
        private val categoryDao: ArchiveCategoryDao,
        private val categoryRepository: ArchiveCategoryRepository,
        private val archiveReader: KitchenArchiveReader,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(KitchenStudioUiState())
        internal val state: StateFlow<KitchenStudioUiState> = mutableState

        private var currentKind: KitchenStudioKind = KitchenStudioKind.COCKTAIL
        private var currentId: String? = null

        fun load(
            kindValue: String,
            id: String?,
            editable: Boolean,
        ) {
            val kind = KitchenStudioKind.from(kindValue)
            if (currentKind == kind && currentId == id && !mutableState.value.loading) return
            currentKind = kind
            currentId = id
            viewModelScope.launch {
                val categories = categoryDao.listActive(kind.library.name)
                val availableLinks =
                    archiveReader.observeEntries().first().filter {
                        it.kind == KitchenArchiveKind.RECIPE ||
                            it.kind == KitchenArchiveKind.COCKTAIL ||
                            it.kind == KitchenArchiveKind.INGREDIENT
                    }
                if (id != null && !editable) {
                    recordDao.observeRecord(kind.value, id).collect { record ->
                        mutableState.value =
                            mutableState.value.copy(
                                record = record,
                                categories = categories,
                                availableLinks = availableLinks,
                                draft = record?.toDraft(kind) ?: KitchenStudioDraft(),
                                loading = false,
                                error = if (record == null) "未找到这条记录" else null,
                            )
                    }
                } else {
                    val record = id?.let { recordDao.find(kind.value, it) }
                    mutableState.value =
                        KitchenStudioUiState(
                            record = record,
                            categories = categories,
                            availableLinks = availableLinks,
                            draft = record?.toDraft(kind) ?: KitchenStudioDraft(),
                            loading = false,
                            error = if (id != null && record == null) "未找到这条记录" else null,
                        )
                }
            }
        }

        internal fun updateDraft(transform: (KitchenStudioDraft) -> KitchenStudioDraft) {
            mutableState.value = mutableState.value.copy(draft = transform(mutableState.value.draft))
        }

        fun save() {
            val state = mutableState.value
            val draft = state.draft
            if (draft.name.isBlank()) {
                mutableState.value = state.copy(error = "名称不能为空")
                return
            }
            if (currentKind == KitchenStudioKind.HISTORICAL_MENU) {
                mutableState.value = state.copy(error = "历史菜单为只读快照")
                return
            }
            val startDate = parseStudioDate(draft.fieldD)
            val endDate = parseStudioDate(draft.fieldE)
            if (draft.fieldD.isNotBlank() && startDate == null || draft.fieldE.isNotBlank() && endDate == null) {
                mutableState.value = state.copy(error = "日期格式应为 YYYY-MM-DD")
                return
            }
            if (startDate != null && endDate != null && startDate > endDate) {
                mutableState.value = state.copy(error = "结束日期不能早于生效日期")
                return
            }
            val details = encodeDetails(currentKind, draft)
            if (details == null) {
                mutableState.value = state.copy(error = "配方或菜单项目格式不正确，请检查必填字段")
                return
            }
            val links = state.availableLinks.associateBy { it.kind.name to it.id }
            if (currentKind == KitchenStudioKind.SEASONAL_MENU) {
                val itemArray = JSONObject(details).optJSONArray("items") ?: JSONArray()
                val existingItems =
                    state.record?.let { JSONObject(it.detailsJson).optJSONArray("items") } ?: JSONArray()
                val existingLinkIds =
                    (0 until existingItems.length())
                        .mapNotNull { index ->
                            existingItems.optJSONObject(index)?.optString("sourceId")?.takeIf(String::isNotBlank)
                        }.toSet()
                val invalidLink =
                    (0 until itemArray.length()).any { index ->
                        val item = itemArray.optJSONObject(index) ?: return@any true
                        val sourceId = item.optString("sourceId")
                        links[item.optString("sourceKind") to sourceId] == null && sourceId !in existingLinkIds
                    }
                if (itemArray.length() == 0 || invalidLink) {
                    mutableState.value = state.copy(error = "菜单至少需要一个有效关联项目；请从下方选择菜谱或调酒")
                    return
                }
            }
            if (currentKind == KitchenStudioKind.COCKTAIL) {
                val ingredientArray = JSONObject(details).optJSONArray("ingredients") ?: JSONArray()
                val existingIngredients =
                    state.record?.let { JSONObject(it.detailsJson).optJSONArray("ingredients") } ?: JSONArray()
                val existingIngredientIds =
                    (0 until existingIngredients.length())
                        .mapNotNull { index ->
                            existingIngredients
                                .optJSONObject(
                                    index,
                                )?.optString("ingredientArchiveId")
                                ?.takeIf(String::isNotBlank)
                        }.toSet()
                val invalidIngredient =
                    (0 until ingredientArray.length()).any { index ->
                        val ingredient = ingredientArray.optJSONObject(index) ?: return@any true
                        val ingredientId = ingredient.optString("ingredientArchiveId")
                        links[KitchenArchiveKind.INGREDIENT.name to ingredientId] == null &&
                            ingredientId !in existingIngredientIds
                    }
                if (ingredientArray.length() == 0 || invalidIngredient) {
                    mutableState.value = state.copy(error = "调酒至少需要一个有效食材；请从下方食材库选择")
                    return
                }
            }
            viewModelScope.launch {
                mutableState.value = mutableState.value.copy(saving = true, error = null)
                try {
                    val now = System.currentTimeMillis()
                    val id = currentId ?: UUID.randomUUID().toString()
                    val existing = currentId?.let { recordDao.find(currentKind.value, it) }
                    val record =
                        if (existing == null) {
                            KitchenStudioRecordEntity(
                                id = id,
                                kind = currentKind.value,
                                categoryId = draft.categoryId,
                                name = draft.name.trim(),
                                englishName = draft.englishName.trim().ifBlank { null },
                                subtitle = draft.subtitle.trim().ifBlank { null },
                                description = draft.description.trim().ifBlank { null },
                                imageUri = draft.imageUri.trim().ifBlank { null },
                                detailsJson = details,
                                sortOrder = recordDao.maxSortOrder(currentKind.value)?.plus(1) ?: 0,
                                effectiveFrom = startDate,
                                effectiveTo = endDate,
                                createdAt = now,
                                updatedAt = now,
                            ).also { recordDao.insert(it) }
                        } else {
                            val updated =
                                recordDao.updateMutable(
                                    id = id,
                                    kind = currentKind.value,
                                    name = draft.name.trim(),
                                    englishName = draft.englishName.trim().ifBlank { null },
                                    subtitle = draft.subtitle.trim().ifBlank { null },
                                    description = draft.description.trim().ifBlank { null },
                                    imageUri = draft.imageUri.trim().ifBlank { null },
                                    categoryId = draft.categoryId,
                                    detailsJson = details,
                                    priceMinor = null,
                                    sortOrder = existing.sortOrder,
                                    sourceId = existing.sourceId,
                                    effectiveFrom = startDate,
                                    effectiveTo = endDate,
                                    updatedAt = now,
                                )
                            if (updated != 1) {
                                mutableState.value =
                                    mutableState.value.copy(saving = false, error = "档案已变化或不可编辑，请重新打开后再试")
                                return@launch
                            }
                            recordDao.find(currentKind.value, id) ?: existing
                        }
                    val recordKind = KitchenRecordKind.valueOf(currentKind.value)
                    val categoryResult =
                        if (draft.categoryId == null) {
                            categoryRepository.clearAssignment(recordKind, id)
                        } else {
                            categoryRepository.assign(recordKind, id, draft.categoryId)
                        }
                    if (categoryResult is Outcome.Failure) {
                        mutableState.value =
                            mutableState.value.copy(saving = false, error = "分类保存失败：${categoryResult.error}")
                        return@launch
                    }
                    currentId = id
                    mutableState.value = mutableState.value.copy(record = record, saving = false, saved = true)
                } catch (exception: Exception) {
                    mutableState.value =
                        mutableState.value.copy(
                            saving = false,
                            error = exception.message ?: "保存失败，请重试",
                        )
                }
            }
        }

        fun archiveCurrentMenu() {
            if (currentKind != KitchenStudioKind.SEASONAL_MENU) return
            val menu = mutableState.value.record ?: return
            viewModelScope.launch {
                mutableState.value = mutableState.value.copy(saving = true, error = null)
                try {
                    val now = System.currentTimeMillis()
                    val seasonLabel =
                        JSONObject(menu.detailsJson).optString("fieldA").ifBlank {
                            menu.subtitle?.takeIf(String::isNotBlank) ?: "其他历史菜单"
                        }
                    val historyCategories = categoryDao.listActive(KitchenStudioKind.HISTORICAL_MENU.library.name)
                    val existingRoot = historyCategories.firstOrNull { it.parentId == null && it.name == seasonLabel }
                    val hasChildren =
                        existingRoot?.let { root -> historyCategories.any { it.parentId == root.id } } == true
                    val historyCategoryId =
                        when {
                            existingRoot == null ->
                                (
                                    categoryRepository.createCategory(
                                        KitchenStudioKind.HISTORICAL_MENU.library,
                                        null,
                                        seasonLabel,
                                    ) as? Outcome.Success
                                )?.value?.id
                            hasChildren -> {
                                val rootId = existingRoot?.id ?: return@launch
                                val existingLeaf =
                                    historyCategories.firstOrNull {
                                        it.parentId == rootId && it.name == menu.name
                                    }
                                existingLeaf?.id ?: (
                                    categoryRepository.createCategory(
                                        KitchenStudioKind.HISTORICAL_MENU.library,
                                        rootId,
                                        menu.name,
                                    ) as? Outcome.Success
                                )?.value?.id
                            }
                            else -> existingRoot?.id
                        }
                    val snapshotJson =
                        JSONObject()
                            .put("id", menu.id)
                            .put("name", menu.name)
                            .put("englishName", menu.englishName)
                            .put("subtitle", menu.subtitle)
                            .put("description", menu.description)
                            .put("imageUri", menu.imageUri)
                            .put("sourceCategoryId", menu.categoryId)
                            .put("historyCategoryId", historyCategoryId)
                            .put("detailsJson", menu.detailsJson)
                            .put("effectiveFrom", menu.effectiveFrom)
                            .put("effectiveTo", menu.effectiveTo)
                            .put("capturedAt", now)
                            .toString()
                    val snapshot =
                        KitchenStudioRecordEntity(
                            id = UUID.randomUUID().toString(),
                            kind = KitchenStudioKind.HISTORICAL_MENU.value,
                            categoryId = historyCategoryId,
                            name = menu.name,
                            englishName = menu.englishName,
                            subtitle = menu.subtitle,
                            description = menu.description,
                            imageUri = menu.imageUri,
                            detailsJson = menu.detailsJson,
                            status = "ACTIVE",
                            sourceId = menu.id,
                            snapshotJson = snapshotJson,
                            effectiveFrom = menu.effectiveFrom,
                            effectiveTo = menu.effectiveTo,
                            archivedAt = now,
                            createdAt = now,
                            updatedAt = now,
                        )
                    recordDao.archiveMenuAndSnapshot(menu, snapshot)
                    if (historyCategoryId != null) {
                        categoryRepository.assign(KitchenRecordKind.HISTORICAL_MENU, snapshot.id, historyCategoryId)
                    }
                    mutableState.value = mutableState.value.copy(archived = true, saving = false)
                } catch (exception: Exception) {
                    mutableState.value =
                        mutableState.value.copy(
                            saving = false,
                            error = exception.message ?: "归档失败，请重试",
                        )
                }
            }
        }

        fun duplicateHistoricalMenu() {
            if (currentKind != KitchenStudioKind.HISTORICAL_MENU) return
            val historical = mutableState.value.record ?: return
            viewModelScope.launch {
                try {
                    val now = System.currentTimeMillis()
                    val details =
                        JSONObject(historical.detailsJson)
                            .put("fieldD", "")
                            .put("fieldE", "")
                            .toString()
                    val newId = UUID.randomUUID().toString()
                    recordDao.insert(
                        KitchenStudioRecordEntity(
                            id = newId,
                            kind = KitchenStudioKind.SEASONAL_MENU.value,
                            name = historical.name,
                            englishName = historical.englishName,
                            subtitle = historical.subtitle,
                            description = historical.description,
                            imageUri = historical.imageUri,
                            detailsJson = details,
                            sortOrder = recordDao.maxSortOrder(KitchenStudioKind.SEASONAL_MENU.value)?.plus(1) ?: 0,
                            status = "ACTIVE",
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    mutableState.value = mutableState.value.copy(duplicatedId = newId)
                } catch (exception: Exception) {
                    mutableState.value = mutableState.value.copy(error = exception.message ?: "复制菜单失败")
                }
            }
        }

        fun delete() {
            val id = currentId ?: return
            viewModelScope.launch {
                try {
                    val changed = recordDao.archiveMutable(id, System.currentTimeMillis())
                    if (changed == 1) {
                        mutableState.value = mutableState.value.copy(archived = true)
                    } else {
                        mutableState.value = mutableState.value.copy(error = "档案已变化，无法删除")
                    }
                } catch (exception: Exception) {
                    mutableState.value = mutableState.value.copy(error = exception.message ?: "删除失败，请重试")
                }
            }
        }
    }

private fun KitchenStudioRecordEntity.toDraft(kind: KitchenStudioKind): KitchenStudioDraft {
    val json = runCatching { JSONObject(detailsJson) }.getOrDefault(JSONObject())
    return KitchenStudioDraft(
        name = name,
        englishName = englishName.orEmpty(),
        subtitle = subtitle.orEmpty(),
        description = description.orEmpty(),
        imageUri = imageUri.orEmpty(),
        imageCredit = json.optString("imageCredit"),
        imageLicense = json.optString("imageLicense"),
        imageSourceUrl = json.optString("imageSourceUrl"),
        categoryId = categoryId,
        fieldA = json.optString("fieldA"),
        fieldB =
            if (kind ==
                KitchenStudioKind.SEASONAL_MENU
            ) {
                menuItemsToText(json.optJSONArray("items"))
            } else {
                json.optString("fieldB")
            },
        fieldC = json.optString("fieldC"),
        fieldD = json.optString("fieldD"),
        fieldE = json.optString("fieldE"),
        alcoholClass =
            json
                .optString(
                    "alcoholClass",
                ).ifBlank { if (json.optBoolean("alcoholic", true)) "含酒精" else "无酒精" },
        beverageStyle = json.optString("style"),
        flavorProfile = json.optString("flavor"),
        effectiveFrom = effectiveFrom,
        effectiveTo = effectiveTo,
    )
}

private fun encodeDetails(
    kind: KitchenStudioKind,
    draft: KitchenStudioDraft,
): String? {
    val json =
        JSONObject()
            .put("fieldA", draft.fieldA)
            .put("fieldC", draft.fieldC)
            .put("fieldD", draft.fieldD)
            .put("fieldE", draft.fieldE)
            .put("alcoholClass", draft.alcoholClass)
            .put("alcoholic", draft.alcoholClass != "无酒精")
            .put("style", draft.beverageStyle)
            .put("flavor", draft.flavorProfile)
            .put("imageCredit", draft.imageCredit)
            .put("imageLicense", draft.imageLicense)
            .put("imageSourceUrl", draft.imageSourceUrl)
    if (kind == KitchenStudioKind.SEASONAL_MENU) {
        val items = JSONArray()
        draft.fieldB.lineSequence().filter { it.isNotBlank() }.forEachIndexed { index, line ->
            val parts = line.split("｜")
            if (parts.size < 6 || parts[1].isBlank()) return null
            val price =
                parts[2]
                    .trim()
                    .removePrefix("¥")
                    .toDoubleOrNull()
                    ?.takeIf { it >= 0.0 } ?: return null
            val sourceKind = parts[4].trim().uppercase(Locale.ROOT)
            val sourceId = parts[5].trim()
            if (sourceKind !in setOf("RECIPE", "COCKTAIL") || sourceId.isBlank()) return null
            items.put(
                JSONObject()
                    .put("category", parts[0].trim())
                    .put("name", parts[1].trim())
                    .put("priceMinor", (price * 100).roundToLong())
                    .put("description", parts.getOrNull(3)?.trim().orEmpty())
                    .put("sourceKind", sourceKind)
                    .put("sourceId", sourceId)
                    .put("sourceName", parts[1].trim())
                    .put("sortOrder", index),
            )
        }
        if (items.length() == 0) return null
        json.put("items", items)
    } else {
        if (kind == KitchenStudioKind.COCKTAIL) {
            val ingredients = JSONArray()
            draft.fieldB.lineSequence().filter { it.isNotBlank() }.forEachIndexed { index, line ->
                val parts = line.split("｜")
                if (parts.size < 4 ||
                    parts[0].isBlank() ||
                    parts[1].isBlank() ||
                    parts[2].isBlank() ||
                    parts[3].isBlank()
                ) {
                    return null
                }
                ingredients.put(
                    JSONObject()
                        .put("name", parts[0].trim())
                        .put("quantity", parts[1].trim())
                        .put("unit", parts[2].trim())
                        .put("ingredientArchiveId", parts[3].trim())
                        .put("sortOrder", index),
                )
            }
            if (ingredients.length() == 0 || draft.fieldC.isBlank()) return null
            json.put("ingredients", ingredients)
        }
        json.put("fieldB", draft.fieldB)
    }
    return json.toString()
}

private fun menuItemsToText(items: JSONArray?): String {
    if (items == null) return ""
    return buildList {
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            val price = item.optLong("priceMinor") / 100.0
            add(
                listOf(
                    item.optString("category"),
                    item.optString("name"),
                    String.format(java.util.Locale.ROOT, "%.2f", price),
                    item.optString("description"),
                    item.optString("sourceKind"),
                    item.optString("sourceId"),
                ).joinToString("｜"),
            )
        }
    }.joinToString("\n")
}

@Composable
fun KitchenStudioRecordRoute(
    kind: String,
    id: String?,
    editable: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: (String) -> Unit,
    viewModel: KitchenStudioRecordViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                viewModel.updateDraft { it.copy(imageUri = uri.toString()) }
            }
        }
    LaunchedEffect(kind, id, editable) { viewModel.load(kind, id, editable) }
    KitchenStudioRecordScreen(
        kind = KitchenStudioKind.from(kind),
        state = state,
        editable = editable,
        onDraftChange = viewModel::updateDraft,
        onSave = viewModel::save,
        onEdit = onEdit,
        onBack = onBack,
        onArchive = viewModel::archiveCurrentMenu,
        onDelete = viewModel::delete,
        onPickImage = { imagePicker.launch(arrayOf("image/*")) },
        onDuplicate = viewModel::duplicateHistoricalMenu,
    )
    LaunchedEffect(state.saved, state.archived) {
        if (state.saved || state.archived) onBack()
    }
    LaunchedEffect(state.duplicatedId) {
        state.duplicatedId?.let(onDuplicate)
    }
}

@Composable
private fun KitchenStudioRecordScreen(
    kind: KitchenStudioKind,
    state: KitchenStudioUiState,
    editable: Boolean,
    onDraftChange: ((KitchenStudioDraft) -> KitchenStudioDraft) -> Unit,
    onSave: () -> Unit,
    onEdit: () -> Unit,
    onBack: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onPickImage: () -> Unit,
    onDuplicate: () -> Unit,
) {
    val draft = state.draft
    var cocktailMode by remember { mutableStateOf<String?>(null) }
    if (kind == KitchenStudioKind.COCKTAIL && !editable && cocktailMode != null) {
        CocktailProductionModeScreen(
            draft = draft,
            mode = cocktailMode.orEmpty(),
            onBack = { cocktailMode = null },
        )
        return
    }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text =
                    when (kind) {
                        KitchenStudioKind.COCKTAIL -> "调酒"
                        KitchenStudioKind.SEASONAL_MENU -> "当季菜单"
                        KitchenStudioKind.HISTORICAL_MENU -> "历史菜单"
                    },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!editable && kind != KitchenStudioKind.HISTORICAL_MENU) {
                Text(
                    "编辑",
                    modifier = Modifier.clickable(onClick = onEdit).padding(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (editable) {
                Text(
                    if (state.saving) "保存中" else "保存",
                    modifier = Modifier.clickable(enabled = !state.saving, onClick = onSave).padding(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                StudioField("名称", draft.name, editable) { value ->
                    onDraftChange { current ->
                        current.copy(name = value)
                    }
                }
                StudioField("英文名称", draft.englishName, editable) { value ->
                    onDraftChange { current ->
                        current.copy(englishName = value)
                    }
                }
                StudioField("副标题", draft.subtitle, editable) { value ->
                    onDraftChange { current ->
                        current.copy(subtitle = value)
                    }
                }
            }
            Column(modifier = Modifier.width(148.dp)) {
                androidx.compose.foundation.layout.Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (draft.imageUri.isNotBlank()) {
                        AsyncImage(
                            model = draft.imageUri,
                            contentDescription = "${draft.name} 图片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            "暂无图片",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                if (draft.imageCredit.isNotBlank()) {
                    Text(
                        text = "${draft.imageCredit} · ${draft.imageLicense}",
                        modifier = Modifier.padding(top = 5.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (editable) {
                    Text(
                        if (draft.imageUri.isBlank()) "选择图片" else "更换图片",
                        modifier = Modifier.clickable(onClick = onPickImage).padding(top = 8.dp, bottom = 4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        StudioField("简介", draft.description, editable, minLines = 2) { value ->
            onDraftChange { current ->
                current.copy(description = value)
            }
        }
        if (editable && kind != KitchenStudioKind.HISTORICAL_MENU) {
            Column {
                Text(
                    "分类",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { categoryMenuOpen = true }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        studioCategoryPathLabel(draft.categoryId, state.categories).ifBlank { "选择分类" },
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text("⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("未分类") }, onClick = {
                        onDraftChange { it.copy(categoryId = null) }
                        categoryMenuOpen = false
                    })
                    state.categories
                        .filter { category ->
                            state.categories.none { it.parentId == category.id }
                        }.forEach { category ->
                            DropdownMenuItem(text = { Text(category.name) }, onClick = {
                                onDraftChange { it.copy(categoryId = category.id) }
                                categoryMenuOpen = false
                            })
                        }
                }
            }
        } else {
            StudioReadField("分类", studioCategoryPathLabel(draft.categoryId, state.categories).ifBlank { "未分类" })
        }
        Spacer(Modifier.height(10.dp))
        when (kind) {
            KitchenStudioKind.COCKTAIL -> {
                Text("饮品档案", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                StudioField("酒精属性", draft.alcoholClass, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(alcoholClass = value)
                    }
                }
                StudioField("饮品类型 / 制作风格", draft.beverageStyle, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(beverageStyle = value)
                    }
                }
                StudioField("风味描述", draft.flavorProfile, editable, minLines = 2) { value ->
                    onDraftChange { draft ->
                        draft.copy(flavorProfile = value)
                    }
                }
                StudioField("基酒 / 风味基底", draft.fieldA, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldA = value)
                    }
                }
                if (editable) {
                    CocktailIngredientsEditor(
                        value = draft.fieldB,
                        ingredients = state.availableLinks.filter { it.kind == KitchenArchiveKind.INGREDIENT },
                        onChange = { value -> onDraftChange { current -> current.copy(fieldB = value) } },
                    )
                } else {
                    CocktailIngredientList(draft.fieldB)
                }
                if (editable) {
                    StudioField("制作步骤", draft.fieldC, editable, minLines = 4) { value ->
                        onDraftChange { draft ->
                            draft.copy(fieldC = value)
                        }
                    }
                } else {
                    CocktailStepsDisplay(draft.fieldC)
                }
                StudioField("杯型 / 冰型", draft.fieldD, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldD = value)
                    }
                }
                StudioField("装饰 / 出品标准", draft.fieldE, editable, minLines = 2) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldE = value)
                    }
                }
                if (!editable && state.record != null) {
                    Spacer(Modifier.height(22.dp))
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(
                            modifier =
                                Modifier
                                    .weight(
                                        1f,
                                    ).clickable { cocktailMode = "SINGLE" }
                                    .padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "制作模式",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "单杯现调",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(
                            modifier =
                                Modifier
                                    .weight(
                                        1f,
                                    ).clickable { cocktailMode = "BATCH" }
                                    .padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "批量制作",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "批量配方换算",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            KitchenStudioKind.SEASONAL_MENU -> {
                Text("菜单信息", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                StudioField("季节 / 版本", draft.fieldA, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldA = value)
                    }
                }
                if (editable) {
                    SeasonalMenuItemsEditor(
                        value = draft.fieldB,
                        onChange = { value -> onDraftChange { current -> current.copy(fieldB = value) } },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "从现有资料添加",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.availableLinks.forEach { source ->
                        val sourceKind = if (source.kind == KitchenArchiveKind.RECIPE) "RECIPE" else "COCKTAIL"
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val line =
                                            listOf(
                                                if (sourceKind == "RECIPE") "主菜" else "饮品",
                                                source.name,
                                                "0.00",
                                                "",
                                                sourceKind,
                                                source.id,
                                            ).joinToString("｜")
                                        onDraftChange { current ->
                                            if (current.fieldB.contains(source.id)) {
                                                current
                                            } else {
                                                current.copy(
                                                    fieldB =
                                                        listOf(
                                                            current.fieldB,
                                                            line,
                                                        ).filter(String::isNotBlank).joinToString("\n"),
                                                )
                                            }
                                        }
                                    }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                source.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (sourceKind ==
                                    "RECIPE"
                                ) {
                                    "菜谱"
                                } else {
                                    "调酒"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        )
                    }
                } else {
                    SeasonalMenuItems(state.record?.detailsJson.orEmpty())
                }
                StudioField("菜单说明", draft.fieldC, editable, minLines = 2) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldC = value)
                    }
                }
                StudioField("生效日期", draft.fieldD, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldD = value)
                    }
                }
                StudioField("结束日期", draft.fieldE, editable) { value ->
                    onDraftChange { draft ->
                        draft.copy(fieldE = value)
                    }
                }
            }
            KitchenStudioKind.HISTORICAL_MENU -> {
                Text("归档快照", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                StudioReadField("季节 / 版本", draft.fieldA)
                SeasonalMenuItems(state.record?.detailsJson.orEmpty())
                StudioReadField("菜单说明", draft.fieldC)
                StudioReadField("生效起始时间", draft.fieldD)
                StudioReadField("生效结束时间", draft.fieldE)
                StudioReadField(
                    "归档时间",
                    state.record
                        ?.archivedAt
                        ?.let(::formatStudioDateTime)
                        .orEmpty(),
                )
            }
        }
        if (state.error != null) {
            Spacer(Modifier.height(12.dp))
            Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (!editable && kind == KitchenStudioKind.HISTORICAL_MENU && state.record != null) {
            Spacer(Modifier.height(18.dp))
            Text(
                "复制为新当季菜单",
                modifier = Modifier.clickable(onClick = onDuplicate).padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (!editable && kind == KitchenStudioKind.SEASONAL_MENU && state.record != null) {
            Spacer(Modifier.height(20.dp))
            Text(
                "归档为历史菜单",
                modifier =
                    Modifier
                        .clickable {
                            showArchiveConfirm = true
                        }.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (!editable && kind != KitchenStudioKind.HISTORICAL_MENU) {
            Spacer(Modifier.height(12.dp))
            Text(
                "删除档案",
                modifier =
                    Modifier
                        .clickable {
                            showDeleteConfirm = true
                        }.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (showArchiveConfirm) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showArchiveConfirm = false },
                title = { Text("归档当季菜单") },
                text = { Text("归档后会生成不可编辑的历史快照，并将这份菜单从当季菜单中移出。") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        showArchiveConfirm = false
                        onArchive()
                    }) { Text("确认归档") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showArchiveConfirm = false }) { Text("取消") }
                },
            )
        }
        if (showDeleteConfirm) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("确认删除") },
                text = { Text("删除后，该档案将从当前资料库隐藏。") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }) { Text("删除") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
                },
            )
        }
    }
}

@Composable
private fun CocktailProductionModeScreen(
    draft: KitchenStudioDraft,
    mode: String,
    onBack: () -> Unit,
) {
    var batchCount by remember { mutableStateOf("10") }
    val ingredients =
        remember(draft.fieldB) {
            draft.fieldB
                .lineSequence()
                .filter(String::isNotBlank)
                .mapNotNull { line ->
                    val parts = line.split("｜")
                    if (parts.size < 4) null else parts
                }.toList()
        }
    val steps =
        remember(draft.fieldC) {
            draft.fieldC
                .lineSequence()
                .map(String::trim)
                .filter(String::isNotBlank)
                .toList()
        }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text(
            "调酒 / ${draft.name}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "返回档案",
            modifier = Modifier.clickable(onClick = onBack).padding(vertical = 12.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Text(if (mode == "SINGLE") "单杯制作" else "批量制作", style = MaterialTheme.typography.headlineSmall)
        Text(
            if (mode ==
                "SINGLE"
            ) {
                "SINGLE SERVING"
            } else {
                "BATCH RECIPE"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(22.dp))
        if (mode == "BATCH") {
            Text(
                "目标杯数",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.foundation.text.BasicTextField(
                value = batchCount,
                onValueChange = { value -> batchCount = value.filter(Char::isDigit).take(4) },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(18.dp))
        }
        Text("原料准备", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        ingredients.forEach { parts ->
            val quantity = parts[1].trim().toDoubleOrNull()
            val count = if (mode == "BATCH") batchCount.toIntOrNull()?.coerceAtLeast(1) ?: 1 else 1
            val scaled =
                quantity?.let { value ->
                    val result = value * count
                    if (result % 1.0 == 0.0) result.toLong().toString() else String.format(Locale.ROOT, "%.2f", result)
                } ?: parts[1].trim()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(parts[0].trim(), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "$scaled ${parts[2].trim()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
        Spacer(Modifier.height(22.dp))
        Text("制作步骤", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        if (steps.isEmpty()) {
            Text(
                "此档案尚未填写制作步骤。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            steps.forEachIndexed { index, step ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp)) {
                    Text(
                        "步骤 ${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(step, style = MaterialTheme.typography.bodyLarge)
                }
                androidx.compose.material3.HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
            }
        }
        if (mode == "BATCH") {
            Spacer(Modifier.height(18.dp))
            Text("批量制作提示", style = MaterialTheme.typography.titleSmall)
            Text(
                "此处显示按杯数换算的理论用量。若制作预制基底或完整预调，应另行建立预制配方与批次记录，不应直接将单杯配方乘数当作储存标准。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CocktailStepsDisplay(value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("制作步骤", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        value.lineSequence().map(String::trim).filter(String::isNotBlank).forEach { step ->
            Text(
                step,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
        if (value.isBlank()) {
            Text(
                "尚未填写制作步骤",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun studioCategoryPathLabel(
    categoryId: String?,
    categories: List<com.culinary.core.database.entity.ArchiveCategoryEntity>,
): String {
    if (categoryId.isNullOrBlank()) return ""
    val byId = categories.associateBy { it.id }
    val path = mutableListOf<String>()
    var current = byId[categoryId]
    var guard = 0
    while (current != null && guard++ < 3) {
        path.add(0, current.name)
        current = current.parentId?.let(byId::get)
    }
    return path.joinToString(" / ")
}

private fun parseStudioDate(value: String): Long? =
    value.trim().takeIf(String::isNotEmpty)?.let {
        runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }.parse(it)?.time
        }.getOrNull()
    }

private fun formatStudioDate(value: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(value))

private fun formatStudioDateTime(value: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(value))

private fun structuredLines(value: String): List<String> = value.lineSequence().filter(String::isNotBlank).toList()

private fun updateStructuredLine(
    value: String,
    index: Int,
    transform: (MutableList<String>) -> Unit,
): String {
    val lines = structuredLines(value).toMutableList()
    val parts = lines.getOrNull(index)?.split("｜")?.toMutableList() ?: return value
    while (parts.size < 6) parts.add("")
    transform(parts)
    lines[index] = parts.joinToString("｜")
    return lines.joinToString("\n")
}

private fun moveStructuredLine(
    value: String,
    index: Int,
    offset: Int,
): String {
    val lines = structuredLines(value).toMutableList()
    val target = index + offset
    if (target !in lines.indices) return value
    val item = lines.removeAt(index)
    lines.add(target, item)
    return lines.joinToString("\n")
}

@Composable
private fun CocktailIngredientsEditor(
    value: String,
    ingredients: List<KitchenArchiveEntry>,
    onChange: (String) -> Unit,
) {
    val lines = structuredLines(value)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("配方组成", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        lines.forEachIndexed { index, line ->
            val parts = line.split("｜").toMutableList().apply { while (size < 4) add("") }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(parts[0], style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StudioInlineField("用量", parts[1], Modifier.weight(1f)) { next ->
                            onChange(updateStructuredLine(value, index) { it[1] = next })
                        }
                        StudioInlineField("单位", parts[2], Modifier.weight(1f)) { next ->
                            onChange(updateStructuredLine(value, index) { it[2] = next })
                        }
                    }
                    Text(
                        "已关联食材档案",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StructuredLineActions(
                    canMoveUp = index > 0,
                    canMoveDown = index < lines.lastIndex,
                    onMoveUp = { onChange(moveStructuredLine(value, index, -1)) },
                    onMoveDown = { onChange(moveStructuredLine(value, index, 1)) },
                    onRemove = {
                        onChange(
                            lines
                                .filterIndexed {
                                    itemIndex,
                                    _,
                                    ->
                                    itemIndex != index
                                }.joinToString("\n"),
                        )
                    },
                )
            }
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("从食材库添加", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ingredients.isEmpty()) {
            Text(
                "请先在食材库建立原料档案",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ingredients.forEach { ingredient ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!value.contains(ingredient.id)) {
                                val line = listOf(ingredient.name, "1", "份", ingredient.id).joinToString("｜")
                                onChange(listOf(value, line).filter(String::isNotBlank).joinToString("\n"))
                            }
                        }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ingredient.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("添加", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SeasonalMenuItemsEditor(
    value: String,
    onChange: (String) -> Unit,
) {
    val lines = structuredLines(value)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("菜单项目与顺序", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        lines.forEachIndexed { index, line ->
            val parts = line.split("｜").toMutableList().apply { while (size < 6) add("") }
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StudioInlineField("菜单名称", parts[1], Modifier.weight(1f)) { next ->
                        onChange(updateStructuredLine(value, index) { it[1] = next })
                    }
                    Text(
                        if (parts[4] ==
                            "COCKTAIL"
                        ) {
                            "调酒"
                        } else {
                            "菜谱"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StructuredLineActions(
                        canMoveUp = index > 0,
                        canMoveDown = index < lines.lastIndex,
                        onMoveUp = { onChange(moveStructuredLine(value, index, -1)) },
                        onMoveDown = { onChange(moveStructuredLine(value, index, 1)) },
                        onRemove = {
                            onChange(
                                lines
                                    .filterIndexed {
                                        itemIndex,
                                        _,
                                        ->
                                        itemIndex != index
                                    }.joinToString("\n"),
                            )
                        },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioInlineField("分类", parts[0], Modifier.weight(1f)) { next ->
                        onChange(updateStructuredLine(value, index) { it[0] = next })
                    }
                    StudioInlineField("售价（元）", parts[2], Modifier.weight(1f)) { next ->
                        onChange(updateStructuredLine(value, index) { it[2] = next })
                    }
                }
                StudioInlineField("菜单文案", parts[3], Modifier.fillMaxWidth()) { next ->
                    onChange(updateStructuredLine(value, index) { it[3] = next })
                }
            }
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
        if (lines.isEmpty()) {
            Text(
                "从下方选择菜谱或调酒，添加到菜单",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StudioInlineField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit,
) {
    Column(modifier = modifier.padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        )
        androidx.compose.material3.HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
        )
    }
}

@Composable
private fun StructuredLineActions(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "↑",
            modifier = Modifier.clickable(enabled = canMoveUp, onClick = onMoveUp).padding(4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "↓",
            modifier = Modifier.clickable(enabled = canMoveDown, onClick = onMoveDown).padding(4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "×",
            modifier = Modifier.clickable(onClick = onRemove).padding(4.dp),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun CocktailIngredientList(value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("配方组成", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        value.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split("｜")
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    parts.firstOrNull().orEmpty(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    listOfNotNull(parts.getOrNull(1), parts.getOrNull(2)).joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
    }
}

@Composable
private fun SeasonalMenuItems(detailsJson: String) {
    val items =
        remember(detailsJson) {
            runCatching {
                val array = JSONObject(detailsJson).optJSONArray("items") ?: JSONArray()
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        add(
                            MenuDisplayItem(
                                category = item.optString("category"),
                                name = item.optString("name"),
                                priceMinor = item.optLong("priceMinor"),
                                description = item.optString("description"),
                                sourceKind = item.optString("sourceKind"),
                                sortOrder = item.optInt("sortOrder", index),
                            ),
                        )
                    }
                }.sortedBy(MenuDisplayItem::sortOrder)
            }.getOrDefault(emptyList())
        }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("菜单项目", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var currentCategory = ""
        items.forEach { item ->
            if (item.category != currentCategory) {
                currentCategory = item.category
                Spacer(Modifier.height(14.dp))
                Text(
                    currentCategory.ifBlank { "其他" }.uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.1.sp,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (item.description.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (item.sourceKind == "COCKTAIL") "制作资料 · 调酒" else "制作资料 · 菜谱",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "¥" + String.format(Locale.ROOT, "%.2f", item.priceMinor / 100.0),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(9.dp))
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
        if (items.isEmpty()) {
            Text(
                "尚未添加菜单项目",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class MenuDisplayItem(
    val category: String,
    val name: String,
    val priceMinor: Long,
    val description: String,
    val sourceKind: String,
    val sortOrder: Int,
)

@Composable
private fun StudioField(
    label: String,
    value: String,
    editable: Boolean,
    minLines: Int = 1,
    onValueChange: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(7.dp))
        if (editable) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = minLines,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            )
        } else {
            Text(
                value.ifBlank { "—" },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(9.dp))
        androidx.compose.material3.HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        )
    }
}

@Composable
private fun StudioReadField(
    label: String,
    value: String,
) {
    StudioField(label = label, value = value, editable = false, onValueChange = {})
}
