package com.culinary.feature.inventory

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.designsystem.component.CulinaryButton
import com.culinary.core.designsystem.component.CulinaryButtonVariant
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.CulinaryTextButton
import com.culinary.core.designsystem.component.EmptyState
import com.culinary.core.designsystem.component.ErrorBanner
import com.culinary.core.designsystem.component.LoadingRows
import com.culinary.core.designsystem.component.PageHeader
import com.culinary.core.designsystem.component.SectionHeader
import com.culinary.core.designsystem.component.StatusBadge
import com.culinary.core.designsystem.component.StatusTone
import com.culinary.core.designsystem.theme.CulinaryColorScheme
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.InventoryArchiveRow
import com.culinary.core.domain.model.InventoryBatchRecord
import com.culinary.core.domain.model.IssuePlan
import com.culinary.core.domain.model.IssuePlanLine
import com.culinary.core.domain.model.IssueType
import com.culinary.core.domain.model.Unit as MeasureUnit
import com.culinary.core.domain.usecase.inventory.BuildManualIssuePlanUseCase
import com.culinary.core.domain.usecase.inventory.BuildRecipeIssuePlanUseCase
import com.culinary.core.domain.usecase.inventory.ConfirmIssueUseCase
import com.culinary.core.domain.usecase.inventory.GetInventoryArchiveDetailUseCase
import com.culinary.core.domain.usecase.inventory.IssueIntent
import com.culinary.core.domain.usecase.inventory.IssueIntentItem
import com.culinary.core.domain.usecase.inventory.ListArchiveFormOptionsUseCase
import com.culinary.core.domain.usecase.inventory.ListInventoryArchivesUseCase
import com.culinary.core.domain.usecase.recipe.ListRecipeOptionsUseCase
import com.culinary.core.domain.usecase.recipe.RecipeOption
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// 路由
// ---------------------------------------------------------------------------

/** 撕单触发阈值：向下拖动超过该距离，松手即出库。 */
internal val IssueTearThreshold = 180.dp

/**
 * 出库：`?archiveId=` → 手工出库；`?recipeVersionId=` → 菜谱出库。
 *
 * 出库单以热敏小票呈现，向下拖动超过阈值撕下并提交；未达阈值回弹且不扣库存。
 * 库存不足时底部上滑提示面板，撕单无效。
 */
@Composable
fun IssueRoute(
    onBack: () -> Unit,
    onPrint: (String, String) -> Unit,
    onOpenPickRecipe: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: IssueViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.printRef) {
        val ref = state.printRef
        if (ref != null) {
            viewModel.consumePrint()
            onPrint("ISSUE", ref)
        }
    }
    IssueScreen(
        state = state,
        onBack = onBack,
        onModeChange = viewModel::setMode,
        onArchiveSelected = viewModel::selectArchive,
        onQuantityChange = viewModel::onQuantityChange,
        onUnitSelected = viewModel::selectUnit,
        onBatchSelected = viewModel::selectManualBatch,
        onRecipeSelected = viewModel::selectRecipeVersion,
        onServingsChange = viewModel::onServingsChange,
        onBuildPlan = viewModel::buildPlan,
        onTear = viewModel::submit,
        onOpenRecipe = onOpenPickRecipe,
        onReload = viewModel::load,
        onDismissError = viewModel::clearError,
        modifier = modifier,
    )
}

// ---------------------------------------------------------------------------
// 状态
// ---------------------------------------------------------------------------

enum class IssueMode {
    MANUAL,
    RECIPE,
}

/** 出库单页面状态：计划只读，确认时才在事务内重新分配。 */
data class IssueUiState(
    val mode: IssueMode = IssueMode.MANUAL,
    val archives: List<InventoryArchiveRow> = emptyList(),
    val units: List<MeasureUnit> = emptyList(),
    val batches: List<InventoryBatchRecord> = emptyList(),
    val recipes: List<RecipeOption> = emptyList(),
    val selectedArchiveId: String? = null,
    val quantity: String = "",
    val unitCode: String = "",
    val manualBatchId: String? = null,
    val servings: String = "1",
    val selectedRecipeVersionId: String? = null,
    val plan: IssuePlan? = null,
    val isLoading: Boolean = true,
    val isBuilding: Boolean = false,
    val isSubmitting: Boolean = false,
    val submitted: Boolean = false,
    val confirmedSlipNo: String? = null,
    val printRef: String? = null,
    val error: String? = null,
    val archiveMode: Boolean = false,
) {
    val selectedArchiveName: String?
        get() = archives.firstOrNull { it.archive.id == selectedArchiveId }?.archive?.name

    val selectedUnitSymbol: String
        get() = units.firstOrNull { it.code == unitCode }?.symbol ?: unitCode

    val selectedBatchLabel: String?
        get() =
            batches.firstOrNull { it.id == manualBatchId }?.let { batch ->
                val code = batch.batchCode?.takeIf { it.isNotBlank() } ?: batch.id.take(8)
                "$code · 可用 ${formatAmount(batch.available)} ${batch.unit.symbol}"
            }

    val selectedRecipeName: String?
        get() =
            recipes
                .firstOrNull { it.currentVersion?.id?.value == selectedRecipeVersionId }
                ?.recipe
                ?.name

    val shortfalls: List<IssuePlanLine>
        get() = plan?.shortfalls.orEmpty()

    val canTear: Boolean
        get() = plan != null && plan.lines.isNotEmpty() && plan.isCovered && !isSubmitting && !submitted
}

/** 出库 ViewModel：构建计划 → 撕单确认；幂等键在进入页面时固定一次。 */
@HiltViewModel
class IssueViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val listArchives: ListInventoryArchivesUseCase,
        private val listFormOptions: ListArchiveFormOptionsUseCase,
        private val getArchiveDetail: GetInventoryArchiveDetailUseCase,
        private val listRecipes: ListRecipeOptionsUseCase,
        private val buildManualPlan: BuildManualIssuePlanUseCase,
        private val buildRecipePlan: BuildRecipeIssuePlanUseCase,
        private val confirmIssue: ConfirmIssueUseCase,
    ) : ViewModel() {
        private val routeArchiveId: String? =
            savedStateHandle.get<String>(InventoryRoutes.ARG_ARCHIVE_ID)?.takeIf { it.isNotBlank() }

        private val routeRecipeVersionId: String? =
            savedStateHandle.get<String>(InventoryRoutes.ARG_RECIPE_VERSION_ID)?.takeIf { it.isNotBlank() }

        private val routeSauceId: String? =
            savedStateHandle.get<String>(InventoryRoutes.ARG_SAUCE_ID)?.takeIf { it.isNotBlank() }

        /** 同一屏幕只生成一次：重复撕单 / 动画重复触发都命中幂等重放。 */
        private val idempotencyKey: String = UUID.randomUUID().toString()

        private val _uiState =
            MutableStateFlow(
                IssueUiState(
                    mode = if (routeRecipeVersionId != null) IssueMode.RECIPE else IssueMode.MANUAL,
                    selectedRecipeVersionId = routeRecipeVersionId,
                ),
            )
        val uiState: StateFlow<IssueUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        fun load() {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, error = null) }
                val options =
                    when (val result = listFormOptions()) {
                        is Outcome.Failure -> {
                            _uiState.update {
                                it.copy(isLoading = false, error = InventoryErrorMessages.describe(result.error))
                            }
                            return@launch
                        }

                        is Outcome.Success -> result.value
                    }
                val archives =
                    when (val result = listArchives()) {
                        is Outcome.Failure -> {
                            _uiState.update {
                                it.copy(isLoading = false, error = InventoryErrorMessages.describe(result.error))
                            }
                            return@launch
                        }

                        is Outcome.Success -> result.value.rows
                    }
                val recipes = runCatching { listRecipes() }.getOrDefault(emptyList())
                val archive =
                    archives.firstOrNull { it.archive.id == routeArchiveId }
                        ?: routeSauceId?.let { sauceId -> archives.firstOrNull { it.archive.sauceId == sauceId } }
                        ?: if (routeArchiveId == null && routeSauceId == null && routeRecipeVersionId == null) {
                            archives.firstOrNull()
                        } else {
                            null
                        }
                _uiState.update {
                    it.copy(
                        archives = archives,
                        units = options.units,
                        recipes = recipes,
                        isLoading = false,
                        archiveMode = routeRecipeVersionId != null || routeSauceId != null,
                        selectedArchiveId = archive?.archive?.id,
                        unitCode = archive?.archive?.stockUnit?.code.orEmpty(),
                        servings =
                            recipes
                                .firstOrNull { it.currentVersion?.id?.value == routeRecipeVersionId }
                                ?.currentVersion
                                ?.servings
                                ?.toString()
                                ?: it.servings,
                    )
                }
                archive?.archive?.id?.let { loadBatches(it) }
                if (routeRecipeVersionId != null) buildPlan()
            }
        }

        private suspend fun loadBatches(archiveId: String) {
            val batches =
                when (val result = getArchiveDetail(archiveId)) {
                    is Outcome.Failure -> emptyList()
                    is Outcome.Success ->
                        result.value.batches
                            .filter { it.isLive && !it.isFrozen && it.available > 0.0 }
                            .sortedWith(compareBy({ it.fifoKey }, { it.id }))
                }
            _uiState.update { it.copy(batches = batches, manualBatchId = null) }
        }

        fun setMode(mode: IssueMode) {
            if (_uiState.value.mode == mode) return
            _uiState.update { it.copy(mode = mode, plan = null, error = null, submitted = false) }
        }

        fun selectArchive(archiveId: String) {
            val archive = _uiState.value.archives.firstOrNull { it.archive.id == archiveId }
            _uiState.update {
                it.copy(
                    selectedArchiveId = archiveId,
                    unitCode = archive?.archive?.stockUnit?.code ?: it.unitCode,
                    plan = null,
                    error = null,
                )
            }
            viewModelScope.launch { loadBatches(archiveId) }
        }

        fun onQuantityChange(value: String) {
            _uiState.update { it.copy(quantity = value, plan = null, error = null) }
        }

        fun selectUnit(code: String) {
            _uiState.update { it.copy(unitCode = code, plan = null, error = null) }
        }

        fun selectManualBatch(batchId: String?) {
            _uiState.update { it.copy(manualBatchId = batchId, plan = null) }
        }

        fun selectRecipeVersion(versionId: String) {
            val option = _uiState.value.recipes.firstOrNull { it.currentVersion?.id?.value == versionId }
            _uiState.update {
                it.copy(
                    selectedRecipeVersionId = versionId,
                    servings = option?.currentVersion?.servings?.toString() ?: it.servings,
                    plan = null,
                    error = null,
                )
            }
        }

        fun onServingsChange(value: String) {
            _uiState.update { it.copy(servings = value, plan = null, error = null) }
        }

        fun buildPlan() {
            val state = _uiState.value
            viewModelScope.launch {
                _uiState.update { it.copy(isBuilding = true, error = null) }
                val result =
                    when (state.mode) {
                        IssueMode.MANUAL -> buildManual()
                        IssueMode.RECIPE -> buildRecipe()
                    }
                when (result) {
                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(isBuilding = false, plan = null, error = InventoryErrorMessages.describe(result.error))
                        }

                    is Outcome.Success ->
                        _uiState.update { it.copy(isBuilding = false, plan = result.value, submitted = false) }
                }
            }
        }

        private suspend fun buildManual(): Outcome<IssuePlan> {
            val state = _uiState.value
            val archiveId =
                state.selectedArchiveId
                    ?: return Outcome.failure(invalid("archiveId", "请选择库存档案。"))
            val amount = state.quantity.trim().toDoubleOrNull()
            if (amount == null || !amount.isFinite() || amount <= 0.0) {
                return Outcome.failure(invalid("quantity", "数量必须是大于 0 的数字。"))
            }
            val unit =
                state.units.firstOrNull { it.code == state.unitCode }
                    ?: return Outcome.failure(invalid("unitId", "请选择单位。"))
            return buildManualPlan(archiveId, amount, unit.id.value, state.manualBatchId).let { result ->
                if (routeSauceId == null || result !is Outcome.Success) {
                    result
                } else {
                    Outcome.success(
                        result.value.copy(
                            type = IssueType.SAUCE,
                            lines = result.value.lines.map { it.copy(role = com.culinary.core.domain.model.IssueRole.SAUCE) },
                        ),
                    )
                }
            }
        }

        private suspend fun buildRecipe(): Outcome<IssuePlan> {
            val state = _uiState.value
            val versionId =
                state.selectedRecipeVersionId
                    ?: return Outcome.failure(invalid("recipeVersionId", "请选择菜谱。"))
            val servings = state.servings.trim().toDoubleOrNull()
            if (servings == null || !servings.isFinite() || servings <= 0.0) {
                return Outcome.failure(invalid("servings", "份数必须是大于 0 的数字。"))
            }
            return buildRecipePlan(
                com.culinary.core.domain.model.RecipeVersionId(versionId),
                servings,
            )
        }

        /** 撕单提交：只做一次；幂等键固定，重复触发不会重复扣减。 */
        fun submit() {
            val state = _uiState.value
            if (state.submitted || state.isSubmitting) return
            val plan = state.plan
            if (plan == null) {
                _uiState.update { it.copy(error = "请先生成出库单。") }
                return
            }
            if (!plan.isCovered) {
                _uiState.update { it.copy(error = "库存不足，无法出库。") }
                return
            }
            if (plan.lines.isEmpty()) {
                _uiState.update { it.copy(error = "出库单没有物料，无法提交。") }
                return
            }
            val items =
                plan.lines.map { line ->
                    IssueIntentItem(
                        archiveId = line.archiveId,
                        role = line.role,
                        quantity = line.required,
                        manualBatchId = state.manualBatchId.takeIf { plan.type == IssueType.MANUAL },
                    )
                }
            viewModelScope.launch {
                _uiState.update { it.copy(isSubmitting = true, error = null) }
                val result =
                    confirmIssue(
                        IssueIntent(
                            type = plan.type,
                            items = items,
                            idempotencyKey = idempotencyKey,
                            recipeVersionId = plan.recipeVersionId,
                            recipeName = plan.recipeName,
                            sauceGaps = plan.sauceGaps,
                        ),
                    )
                when (result) {
                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(isSubmitting = false, error = InventoryErrorMessages.describe(result.error))
                        }

                    is Outcome.Success ->
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                submitted = true,
                                confirmedSlipNo = result.value.slip.slipNo,
                                printRef = result.value.slip.id,
                            )
                        }
                }
            }
        }

        fun consumePrint() {
            _uiState.update { it.copy(printRef = null) }
        }

        fun clearError() {
            _uiState.update { it.copy(error = null) }
        }

        private fun invalid(
            field: String,
            message: String,
        ): com.culinary.core.common.CulinaryError =
            com.culinary.core.common.CulinaryError.Validation(field = field, rule = message)
    }

// ---------------------------------------------------------------------------
// 页面
// ---------------------------------------------------------------------------

private enum class IssuePicker {
    ARCHIVE,
    UNIT,
    BATCH,
    RECIPE,
}

@Suppress("LongMethod", "CyclomaticComplexMethod") // 表单 + 小票 + 不足面板共用一套状态，拆分只会重复参数。
@Composable
internal fun IssueScreen(
    state: IssueUiState,
    onBack: () -> Unit,
    onModeChange: (IssueMode) -> Unit,
    onArchiveSelected: (String) -> Unit,
    onQuantityChange: (String) -> Unit,
    onUnitSelected: (String) -> Unit,
    onBatchSelected: (String?) -> Unit,
    onRecipeSelected: (String) -> Unit,
    onServingsChange: (String) -> Unit,
    onBuildPlan: () -> Unit,
    onTear: () -> Unit,
    onOpenRecipe: ((String) -> Unit)?,
    onReload: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.archiveMode) {
        ArchiveIssueScreen(
            state = state,
            onQuantityChange = onQuantityChange,
            onServingsChange = onServingsChange,
            onBuildPlan = onBuildPlan,
            onTear = onTear,
            onDismissError = onDismissError,
            modifier = modifier,
        )
        return
    }
    var picker by remember { mutableStateOf<IssuePicker?>(null) }
    val density = LocalDensity.current
    val thresholdPx = with(density) { IssueTearThreshold.toPx() }
    

    var tearProgress by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var tearing by remember { mutableStateOf(false) }

    val animatedTearProgress by animateFloatAsState(
        targetValue = tearProgress,
        animationSpec =
            when {
                dragging -> snap()
                tearing -> tween(durationMillis = 220)
                else -> spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)
            },
        label = "issueTearProgress",
    )

    // 计划变化或出错时复位，避免小票停在半撕状态。
    LaunchedEffect(state.plan) {
        tearProgress = 0f
        tearing = false
    }
    LaunchedEffect(state.error) {
        if (state.error != null) {
            tearProgress = 0f
            tearing = false
        }
    }
    LaunchedEffect(tearing) {
        if (tearing) {
            delay(220)
            onTear()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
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
                            .padding(bottom = if (state.shortfalls.isEmpty()) CulinarySpacing.xl else 220.dp),
                ) {
                    PageHeader(
                        eyebrow = "ISSUE",
                        title = "出库",
                        supporting = "确认时在事务内按 FIFO 重新分配；冻结批次不参与出库。",
                    )
                    Column(modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal)) {
                        state.confirmedSlipNo?.let { slipNo ->
                            StatusBadge(
                                text = "已出库 · 单据号 $slipNo",
                                tone = StatusTone.Success,
                                modifier = Modifier.padding(bottom = CulinarySpacing.sm),
                            )
                        }
                        if (state.archives.isEmpty() && state.recipes.isEmpty()) {
                            EmptyState(
                                title = "没有可出库的档案或菜谱",
                                description = "请先建立库存档案并录入库存，或选择已发布的菜谱。",
                                actionLabel = "重新加载",
                                onAction = onReload,
                            )
                            return@Column
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
                        ) {
                            Text(
                                text = "手工出库",
                                modifier = Modifier.clickable(onClick = { onModeChange(IssueMode.MANUAL) })
                                    .padding(vertical = CulinarySpacing.md),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (state.mode == IssueMode.MANUAL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "菜谱出库",
                                modifier = Modifier.clickable(onClick = { onModeChange(IssueMode.RECIPE) })
                                    .padding(vertical = CulinarySpacing.md),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (state.mode == IssueMode.RECIPE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        CulinaryRule()
                        SectionHeader(
                            title = if (state.mode == IssueMode.MANUAL) "手工出库" else "菜谱出库",
                            subtitle =
                                if (state.mode == IssueMode.MANUAL) {
                                    "选择档案、数量与单位，可指定批次；不指定时按 FIFO。"
                                } else {
                                    "填写份数后计算：先扣酱汁现货，缺口再按最小制作容量展开基础食材。"
                                },
                        )
                        if (state.mode == IssueMode.MANUAL) {
                            ManualIssueFields(
                                state = state,
                                onOpenPicker = { picker = it },
                                onQuantityChange = onQuantityChange,
                            )
                        } else {
                            RecipeIssueFields(
                                state = state,
                                onOpenPicker = { picker = it },
                                onServingsChange = onServingsChange,
                            )
                        }
                        CulinaryButton(
                            text = if (state.isBuilding) "正在生成" else "生成出库单",
                            onClick = onBuildPlan,
                            variant = CulinaryButtonVariant.Secondary,
                            enabled = !state.isBuilding && !state.isSubmitting,
                            loading = state.isBuilding,
                            modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.md),
                        )
                        if (state.plan == null) {
                            SectionHeader(
                                title = "出库单",
                                subtitle = "向下撕拉纸张，裂口从右侧向左侧推进，完成后确认出库。",
                            )
                            EmptyState(
                                title = "尚未生成出库单",
                                description = "填写出库信息后点击「生成出库单」，小票会自动显示。",
                                compact = true,
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.plan != null && !state.submitted,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        ) {
            val plan = state.plan
            if (plan != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = CulinarySpacing.sm)
                        .padding(bottom = CulinarySpacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IssueSlip(
                        plan = plan,
                        tearProgress = animatedTearProgress,
                        canTear = state.canTear,
                        onDragStart = {
                            dragging = true
                            tearing = false
                        },
                        onDrag = { delta -> tearProgress = (tearProgress + delta / thresholdPx).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragging = false
                            if (tearProgress >= 1f && state.canTear) {
                                tearing = true
                                tearProgress = 1f
                            } else {
                                tearing = false
                                tearProgress = 0f
                            }
                        },
                    )
                    val versionId = plan.recipeVersionId
                    if (plan.type == IssueType.RECIPE && versionId != null && onOpenRecipe != null) {
                        CulinaryTextButton(
                            text = "查看该菜谱",
                            onClick = { onOpenRecipe.invoke(versionId) },
                        )
                    }
                }
            }
        }

        if (state.plan != null && !state.submitted) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .offset(y = (-2).dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        }

        AnimatedVisibility(
            visible = state.shortfalls.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            ShortfallPanel(shortfalls = state.shortfalls)
        }
    }

    when (picker) {
        IssuePicker.ARCHIVE ->
            IssuePickerDialog(
                title = "库存档案",
                options = state.archives.map { it.archive.id to it.archive.name },
                emptyText = "还没有库存档案。",
                onSelect = {
                    onArchiveSelected(it)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        IssuePicker.UNIT ->
            IssuePickerDialog(
                title = "单位",
                options = state.units.map { it.code to "${it.name}（${it.symbol}）" },
                emptyText = "没有可用单位。",
                onSelect = {
                    onUnitSelected(it)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        IssuePicker.BATCH ->
            IssuePickerDialog(
                title = "指定批次",
                options =
                    listOf("" to "不指定（按 FIFO 自动扣减）") +
                        state.batches.map { batch ->
                            val code = batch.batchCode?.takeIf { it.isNotBlank() } ?: batch.id.take(8)
                            batch.id to "$code · 可用 ${formatAmount(batch.available)} ${batch.unit.symbol}"
                        },
                emptyText = "该档案没有可用批次（冻结批次不出库）。",
                onSelect = {
                    onBatchSelected(it.takeIf { value -> value.isNotEmpty() })
                    picker = null
                },
                onDismiss = { picker = null },
            )

        IssuePicker.RECIPE ->
            IssuePickerDialog(
                title = "选择菜谱",
                options =
                    state.recipes.mapNotNull { option ->
                        option.currentVersion?.let { version ->
                            version.id.value to
                                "${option.recipe.name} · ${version.servings} 份" +
                                if (version.isCurrent) "" else " · 非当前版本"
                        }
                    },
                emptyText = "没有已发布版本的菜谱。",
                onSelect = {
                    onRecipeSelected(it)
                    picker = null
                },
                onDismiss = { picker = null },
            )

        null -> Unit
    }
}

@Suppress("LongMethod")
@Composable
private fun ArchiveIssueScreen(
    state: IssueUiState,
    onQuantityChange: (String) -> Unit,
    onServingsChange: (String) -> Unit,
    onBuildPlan: () -> Unit,
    onTear: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { IssueTearThreshold.toPx() }
    
    val frameColor = MaterialTheme.colorScheme.outline
    var tearProgress by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var tearing by remember { mutableStateOf(false) }
    val animatedTearProgress by animateFloatAsState(
        targetValue = tearProgress,
        animationSpec = if (dragging) snap() else if (tearing) tween(220) else spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "archiveIssueTearProgress",
    )

    // 份数/用量变化后自动重算，不再要求用户点击“生成出库单”。
    LaunchedEffect(state.servings, state.quantity, state.mode, state.isLoading, state.selectedArchiveId, state.archiveMode) {
        if (state.isLoading) return@LaunchedEffect
        // 酱汁没有绑定库存现货档案时，不允许触发手工出库计算。
        if (state.archiveMode && state.mode == IssueMode.MANUAL && state.selectedArchiveId == null) return@LaunchedEffect
        if (state.mode == IssueMode.RECIPE && state.servings.toDoubleOrNull()?.let { it > 0.0 } == true) {
            delay(280)
            onBuildPlan()
        } else if (state.mode == IssueMode.MANUAL && state.quantity.toDoubleOrNull()?.let { it > 0.0 } == true) {
            delay(280)
            onBuildPlan()
        }
    }
    LaunchedEffect(state.plan) { tearProgress = 0f; tearing = false }
    LaunchedEffect(state.error) { if (state.error != null) { tearProgress = 0f; tearing = false } }
    LaunchedEffect(tearing) { if (tearing) { delay(220); onTear() } }

    Box(modifier = modifier.fillMaxSize().background(Color(0x66000000))) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CulinarySpacing.pageHorizontal)
                .padding(bottom = CulinarySpacing.xl),
        ) {
            state.error?.let {
                ErrorBanner(message = it, onAction = onDismissError, modifier = Modifier.padding(bottom = CulinarySpacing.sm))
            }
            state.confirmedSlipNo?.let {
                Text(
                    text = "已完成出库 · $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = CulinarySpacing.sm),
                )
            }

            // 整张纸票先落下；计算期间保留票面，不显示空白页面或普通表单。
            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.80f)
                        .offset(y = (animatedTearProgress * 6f).dp)
                        .background(MaterialTheme.colorScheme.surface)
                                        .drawBehind {
                            val stroke = 1.dp.toPx()
                            val edge = frameColor
                            val tearY = 9.dp.toPx()
                            val progress = animatedTearProgress.coerceIn(0f, 1f)
                            drawLine(edge, Offset(0f, 0f), Offset(0f, if (progress >= 1f) tearY else size.height), stroke)
                            drawLine(edge, Offset(size.width, 0f), Offset(size.width, if (progress > 0f) tearY else size.height), stroke)
                            if (progress < 1f) drawLine(edge, Offset(0f, size.height), Offset(size.width * (1f - progress), size.height), stroke)
                        }
                        .padding(horizontal = CulinarySpacing.md, vertical = CulinarySpacing.md),
                ) {
                    TearEdge(tearProgress = animatedTearProgress)
                    Text(
                        text = "MISEBASE",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        color = Color(0xFF5C5C5C),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Text(
                        text = "K I T C H E N  ·  S T O C K  O U T",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF777777),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp),
                    )
                    Text(
                        text = "出 库 单",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color(0xFF1F1F1F),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = CulinarySpacing.sm),
                    )
                    Text(
                        text = if (state.mode == IssueMode.RECIPE) "RECIPE OUTBOUND" else "SAUCE OUTBOUND",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF777777),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    SlipRule(Color(0xFFBDBDBD))
                    SlipLine(
                        label = if (state.mode == IssueMode.RECIPE) "菜谱名称" else "酱汁名称",
                        value = if (state.mode == IssueMode.RECIPE) {
                            state.selectedRecipeName ?: state.plan?.recipeName ?: "当前菜谱"
                        } else {
                            state.selectedArchiveName ?: "当前酱汁"
                        },
                        ink = Color(0xFF222222),
                        muted = Color(0xFF666666),
                    )
                    if (state.mode == IssueMode.RECIPE) {
                        SlipLine(label = "默认产量", value = state.recipes.firstOrNull { it.currentVersion?.id?.value == state.selectedRecipeVersionId }?.currentVersion?.servings?.let { formatAmount(it.toDouble()) }?.plus(" 份") ?: "—", ink = Color(0xFF222222), muted = Color(0xFF666666))
                    }
                    SlipRule(Color(0xFFBDBDBD))
                    Text(
                        text = if (state.mode == IssueMode.RECIPE) "制作数量" else "本次出库数量",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(vertical = CulinarySpacing.xs),
                    )
                    if (state.mode == IssueMode.RECIPE) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                                CulinaryTextButton(text = "−", onClick = {
                                    val value = state.servings.toDoubleOrNull() ?: 1.0
                                    onServingsChange(formatAmount((value - 1.0).coerceAtLeast(1.0)))
                                })
                                BasicTextField(
                                    value = state.servings,
                                    onValueChange = onServingsChange,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = MaterialTheme.typography.headlineLarge.copy(color = Color(0xFF202020), textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                    modifier = Modifier.width(112.dp).padding(horizontal = CulinarySpacing.md),
                                )
                                CulinaryTextButton(text = "+", onClick = {
                                    val value = state.servings.toDoubleOrNull() ?: 1.0
                                    onServingsChange(formatAmount(value + 1.0))
                                })
                                Text("份", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF666666), modifier = Modifier.padding(start = CulinarySpacing.sm))
                            }
                        }
                    } else if (state.archiveMode && state.selectedArchiveId == null) {
                        Text(
                            text = "尚未关联酱汁现货档案，暂不能计算原料扣减或出库。",
                            style = MaterialTheme.typography.bodySmall,
                            color = CulinaryColorScheme.current.danger,
                            modifier = Modifier.padding(vertical = CulinarySpacing.md),
                        )
                    } else {
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            CulinaryTextButton(text = "−", onClick = {
                                val value = state.quantity.toDoubleOrNull() ?: 1.0
                                onQuantityChange(formatAmount((value - 1.0).coerceAtLeast(0.0)))
                            })
                            BasicTextField(
                                value = state.quantity,
                                onValueChange = onQuantityChange,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = MaterialTheme.typography.headlineLarge.copy(color = Color(0xFF202020), textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                modifier = Modifier.width(132.dp).padding(horizontal = CulinarySpacing.md),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.Center) {
                                        if (state.quantity.isEmpty()) Text("数量", color = Color(0xFF999999), style = MaterialTheme.typography.bodyLarge)
                                        inner()
                                    }
                                },
                            )
                            CulinaryTextButton(text = "+", onClick = {
                                val value = state.quantity.toDoubleOrNull() ?: 0.0
                                onQuantityChange(formatAmount(value + 1.0))
                            })
                            Text(state.selectedUnitSymbol, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF666666), modifier = Modifier.padding(start = CulinarySpacing.sm))
                        }
                    }
                    SlipRule(Color(0xFFBDBDBD))
                    Text(
                        text = "原料扣减明细",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(vertical = CulinarySpacing.xs),
                    )
                    val plan = state.plan
                    when {
                        state.isLoading || state.isBuilding -> Text("正在计算库存分配…", style = MaterialTheme.typography.bodySmall, color = Color(0xFF777777), modifier = Modifier.padding(vertical = CulinarySpacing.md))
                        plan == null -> Text(
                            text = if (state.mode == IssueMode.RECIPE) "正在准备当前菜谱的原料明细。" else "输入本次用量后，系统自动计算原料扣减。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF777777),
                            modifier = Modifier.padding(vertical = CulinarySpacing.md),
                        )
                        else -> {
                            plan.lines.forEachIndexed { index, line ->
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs)) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Text("${index + 1}", style = TextStyle(fontFamily = FontFamily.Monospace), color = Color(0xFF777777), modifier = Modifier.padding(end = CulinarySpacing.xs))
                                        Text(line.archiveName, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF222222), modifier = Modifier.weight(1f))
                                        Text("${formatAmount(line.required)} ${line.unit.symbol}", style = TextStyle(fontFamily = FontFamily.Monospace), color = Color(0xFF222222))
                                    }
                                    line.allocations.forEach { allocation ->
                                        Text(
                                            "  ${allocation.batchCode ?: allocation.batchId.take(8)} · ${formatAmount(allocation.quantity)} ${line.unit.symbol}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF777777),
                                            modifier = Modifier.padding(start = CulinarySpacing.md),
                                        )
                                    }
                                    if (line.shortfall > IssuePlanLine.EPSILON) {
                                        Text("  缺少 ${formatAmount(line.shortfall)} ${line.unit.symbol}", style = MaterialTheme.typography.labelSmall, color = CulinaryColorScheme.current.danger, modifier = Modifier.padding(start = CulinarySpacing.md))
                                    }
                                }
                            }
                            plan.sauceGaps.forEach { gap ->
                                SlipLine(label = "酱汁缺口", value = gap.sauceName, ink = Color(0xFF222222), muted = Color(0xFF666666))
                                SlipLine(label = "需补制作", value = "${formatAmount(gap.productionQty)} ${gap.unit.symbol}", ink = Color(0xFF222222), muted = Color(0xFF666666))
                            }
                            SlipRule(Color(0xFFBDBDBD))
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("库存校验", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF666666), modifier = Modifier.weight(1f))
                                Text(
                                    if (plan.isCovered) "✓ 库存充足" else "× 库存不足",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (plan.isCovered) Color(0xFF287A3D) else CulinaryColorScheme.current.danger,
                                )
                            }
                        }
                    }
                    SlipRule(Color(0xFFBDBDBD))
                    val statusPlan = state.plan
                    val sauceArchiveMissing = state.archiveMode && state.mode == IssueMode.MANUAL && state.selectedArchiveId == null && !state.isLoading
                    val statusText = when {
                        sauceArchiveMissing -> "未找到关联的酱汁现货档案，无法计算出库。"
                        state.isLoading || state.isBuilding -> "正在计算原料需求与批次分配…"
                        state.error != null -> "计算失败：" + state.error
                        statusPlan == null -> "等待输入有效数量后开始计算。"
                        !statusPlan.isCovered -> "库存不足：" + statusPlan.shortfalls.size + " 项原料无法满足。"
                        else -> "库存充足 · 已完成批次分配"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            sauceArchiveMissing -> CulinaryColorScheme.current.danger
                            state.isLoading || state.isBuilding -> Color(0xFF777777)
                            state.error != null || statusPlan?.isCovered == false -> CulinaryColorScheme.current.danger
                            statusPlan?.isCovered == true -> Color(0xFF287A3D)
                            else -> Color(0xFF777777)
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = CulinarySpacing.sm),
                    )
                    if (statusPlan?.isCovered == false) {
                        Text("请补充库存或减少数量后重新生成出库单", style = MaterialTheme.typography.bodySmall, color = CulinaryColorScheme.current.danger, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = CulinarySpacing.sm))
                    }
                    TearHandle(
                        canTear = state.canTear,
                        tearProgress = animatedTearProgress,
                        onDragStart = { dragging = true; tearing = false },
                        onDrag = { delta -> tearProgress = (tearProgress + delta / thresholdPx).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragging = false
                            if (tearProgress >= 1f && state.canTear) {
                                tearing = true
                                tearProgress = 1f
                            } else {
                                tearing = false
                                tearProgress = 0f
                            }
                        },
                    )
                }
            }
            if (state.plan?.isCovered == false) {
                ShortfallPanel(shortfalls = state.shortfalls)
            }
        }
        // 固定在内容视口顶部，纸票滚动/拖拽时出票口不移动。
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(3.dp)
                .offset(y = (-2).dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}
@Composable
private fun ManualIssueFields(
    state: IssueUiState,
    onOpenPicker: (IssuePicker) -> Unit,
    onQuantityChange: (String) -> Unit,
) {
    InventoryValueRow(
        label = "库存档案",
        value = state.selectedArchiveName ?: "选择库存档案",
        onClick = { onOpenPicker(IssuePicker.ARCHIVE) },
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InventoryPlainInput(
            value = state.quantity,
            onValueChange = onQuantityChange,
            placeholder = "输入出库数量",
            textStyle = MaterialTheme.typography.headlineMedium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
        CulinaryTextButton(
            text = state.selectedUnitSymbol.ifBlank { "选择单位" },
            onClick = { onOpenPicker(IssuePicker.UNIT) },
        )
    }
    InventoryValueRow(
        label = "指定批次",
        value = state.selectedBatchLabel ?: "不指定，按 FIFO 自动扣减",
        onClick = { onOpenPicker(IssuePicker.BATCH) },
    )
}

@Composable
private fun RecipeIssueFields(
    state: IssueUiState,
    onOpenPicker: (IssuePicker) -> Unit,
    onServingsChange: (String) -> Unit,
) {
    InventoryValueRow(
        label = "菜谱名称",
        value = state.selectedRecipeName ?: "选择菜谱",
        onClick = { onOpenPicker(IssuePicker.RECIPE) },
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InventoryPlainInput(
            value = state.servings,
            onValueChange = onServingsChange,
            placeholder = "输入制作份数",
            textStyle = MaterialTheme.typography.headlineMedium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
        Text("份", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 热敏小票：白底、等宽排版、上边框细线；明细只显示前两项，其余固定两行文字。 */
@Suppress("LongMethod")
@Composable
private fun IssueSlip(
    plan: IssuePlan,
    tearProgress: Float,
    canTear: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.secondary
    val frameColor = MaterialTheme.colorScheme.outline
    val slipTime = remember(plan) {
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd  HH:mm"))
    }
    Column(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth(0.80f)
            .offset(y = (tearProgress * 6f).dp)
            .background(MaterialTheme.colorScheme.surface)
                .drawBehind {
                val stroke = 1.dp.toPx()
                val edge = frameColor
                val tearY = 9.dp.toPx()
                val progress = tearProgress.coerceIn(0f, 1f)
                drawLine(edge, Offset(0f, 0f), Offset(0f, if (progress >= 1f) tearY else size.height), stroke)
                drawLine(edge, Offset(size.width, 0f), Offset(size.width, if (progress > 0f) tearY else size.height), stroke)
                if (progress < 1f) drawLine(edge, Offset(0f, size.height), Offset(size.width * (1f - progress), size.height), stroke)
            }
            .padding(horizontal = CulinarySpacing.lg, vertical = CulinarySpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TearEdge(tearProgress = tearProgress)
        Text(
            text = "MISEBASE  /  INVENTORY",
            style = MaterialTheme.typography.labelSmall,
            color = muted,
            modifier = Modifier.padding(top = CulinarySpacing.xxs),
        )
        Text(
            text = when (plan.type) {
                IssueType.RECIPE -> "菜谱制作出库"
                IssueType.SAUCE -> "酱汁出库"
                IssueType.MANUAL -> "库存出库"
            },
            style = MaterialTheme.typography.titleLarge,
            color = ink,
            modifier = Modifier.padding(top = CulinarySpacing.xs),
        )
        Text(
            text = slipTime,
            style = MaterialTheme.typography.labelSmall,
            color = muted,
            modifier = Modifier.padding(top = CulinarySpacing.xxs),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            SlipLine(
                label = if (plan.type == IssueType.SAUCE) "关联酱汁" else "关联菜谱",
                value = plan.recipeName ?: plan.lines.firstOrNull()?.archiveName ?: "—",
                ink = ink,
                muted = muted,
            )
            SlipRule(MaterialTheme.colorScheme.outlineVariant)
            plan.lines.forEachIndexed { index, line ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = (index + 1).toString().padStart(2, '0'),
                            style = MaterialTheme.typography.labelSmall,
                            color = muted,
                            modifier = Modifier.padding(end = CulinarySpacing.sm),
                        )
                        Text(
                            text = line.archiveName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${formatAmount(line.required)} ${line.unit.symbol}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = ink,
                        )
                    }
                    line.allocations.forEach { allocation ->
                        Text(
                            text = "${allocation.batchCode ?: allocation.batchId.take(8)}   ·   ${formatAmount(allocation.quantity)} ${line.unit.symbol}",
                            style = MaterialTheme.typography.labelSmall,
                            color = muted,
                            modifier = Modifier.padding(start = CulinarySpacing.xl, top = 2.dp),
                        )
                    }
                    if (line.shortfall > IssuePlanLine.EPSILON) {
                        Text(
                            text = "缺少 ${formatAmount(line.shortfall)} ${line.unit.symbol}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CulinaryColorScheme.current.danger,
                            modifier = Modifier.padding(start = CulinarySpacing.xl, top = 2.dp),
                        )
                    }
                }
            }
            plan.sauceGaps.forEach { gap ->
                SlipLine(label = "酱汁缺口", value = gap.sauceName, ink = ink, muted = muted)
                SlipLine(label = "需补制作", value = "${formatAmount(gap.productionQty)} ${gap.unit.symbol}", ink = ink, muted = muted)
            }
            SlipRule(MaterialTheme.colorScheme.outlineVariant)
            SlipLine(label = "物料档案", value = "${plan.totalLines} 项", ink = ink, muted = muted)
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs)) {
                Text(text = "库存校验", style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.weight(1f))
                Text(
                    text = if (plan.isCovered) "通过" else "不足",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (plan.isCovered) accent else CulinaryColorScheme.current.danger,
                )
            }
        }
        TearHandle(
            canTear = canTear,
            tearProgress = tearProgress,
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
        )
    }
}

@Composable
private fun TearEdge(tearProgress: Float) {
    val dashColor = MaterialTheme.colorScheme.outlineVariant
    val tearColor = MaterialTheme.colorScheme.secondary
    val shadowColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        val centerY = size.height / 2f
        val progress = tearProgress.coerceIn(0f, 1f)
        val tearStartX = size.width * (1f - progress)
        val dashWidth = 3.dp.toPx()
        val dashGap = 7.dp.toPx()
        var x = 0f
        while (x < tearStartX) {
            drawLine(
                color = dashColor,
                start = Offset(x, centerY),
                end = Offset((x + dashWidth).coerceAtMost(tearStartX), centerY),
                strokeWidth = 1.dp.toPx(),
            )
            x += dashWidth + dashGap
        }
        if (progress > 0f) {
            val amplitude = 2.dp.toPx() + 5.dp.toPx() * progress
            val step = 5.dp.toPx()
            var currentX = size.width
            var previous = Offset(currentX, centerY)
            var index = 0
            while (currentX > tearStartX) {
                currentX = (currentX - step).coerceAtLeast(tearStartX)
                val direction = if (index++ % 2 == 0) 1f else -1f
                val next = Offset(currentX, centerY + amplitude * direction)
                drawLine(
                    color = shadowColor,
                    start = Offset(previous.x, previous.y + 2.dp.toPx()),
                    end = Offset(next.x, next.y + 2.dp.toPx()),
                    strokeWidth = 3.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                drawLine(
                    color = tearColor,
                    start = previous,
                    end = next,
                    strokeWidth = 1.4.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                previous = next
            }
        }
    }
}

@Composable
private fun TearHandle(
    canTear: Boolean,
    tearProgress: Float,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var lastTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tearProgress) {
        val tick = (tearProgress.coerceIn(0f, 1f) * 10f).toInt()
        if (tick > lastTick) {
            repeat((tick - lastTick).coerceAtMost(3)) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastTick = tick
        } else if (tick < lastTick) {
            lastTick = tick
        }
        if (tearProgress >= 1f) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(canTear) {
                detectVerticalDragGestures(
                    onDragStart = { onDragStart() },
                    onVerticalDrag = { change, dragAmount ->
                        if (canTear && dragAmount > 0f) {
                            change.consume()
                            onDrag(dragAmount)
                        }
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (canTear) "向下拉动撕纸" else "库存不足，暂不可出库",
            style = MaterialTheme.typography.labelSmall,
            color = if (canTear) MaterialTheme.colorScheme.secondary else CulinaryColorScheme.current.danger,
        )
    }
}
@Composable
private fun SlipRule(ink: Color) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = CulinarySpacing.xs)
                .height(1.dp)
                .background(ink.copy(alpha = 0.25f)),
    )
}

@Composable
private fun SlipLine(
    label: String,
    value: String,
    ink: Color,
    muted: Color,
) {
    val mono = TextStyle(fontFamily = FontFamily.Monospace)
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(
            text = label,
            style = mono,
            color = muted,
            modifier = Modifier.padding(end = CulinarySpacing.xs),
        )
        Text(text = value, style = mono, color = ink)
    }
}

/** 库存不足面板：底部上滑，列出不足物品、所需、可用与缺少数量。 */
@Composable
private fun ShortfallPanel(shortfalls: List<IssuePlanLine>) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm),
    ) {
        CulinaryRule()
        Text(
            text = "库存不足，无法出库",
            style = MaterialTheme.typography.titleMedium,
            color = CulinaryColorScheme.current.danger,
            modifier = Modifier.padding(top = CulinarySpacing.sm),
        )
        shortfalls.forEach { line ->
            Column(modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.xs)) {
                Text(
                    text = line.archiveName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        "所需 ${formatAmount(line.required)} ${line.unit.symbol} · " +
                            "可用 ${formatAmount(line.allocated)} ${line.unit.symbol} · " +
                            "缺少 ${formatAmount(line.shortfall)} ${line.unit.symbol}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CulinaryRule(modifier = Modifier.padding(top = CulinarySpacing.xs))
        }
        Text(
            text = "撕单无效。请先补货，或减少数量后重新生成出库单。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = CulinarySpacing.xs),
        )
    }
}

@Composable
private fun IssuePickerDialog(
    title: String,
    options: List<Pair<String, String>>,
    emptyText: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraSmall,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(text = title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            if (options.isEmpty()) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    options.forEach { (value, label) ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(value) }
                                    .padding(vertical = CulinarySpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        CulinaryRule()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}
