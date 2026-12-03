package com.culinary.feature.recipes

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.common.KitchenTime
import com.culinary.core.designsystem.component.ArchiveDetailBar
import com.culinary.core.designsystem.component.ArchiveDetailFooter
import com.culinary.core.designsystem.component.ArchiveIngredientRow
import com.culinary.core.designsystem.component.ArchiveNoteImages
import com.culinary.core.designsystem.component.ArchiveProse
import com.culinary.core.designsystem.component.ArchiveRelatedRow
import com.culinary.core.designsystem.component.CulinaryLinkText
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.ErrorBanner
import com.culinary.core.designsystem.component.LoadingRows
import com.culinary.core.designsystem.component.formatArchiveTimestamp
import com.culinary.core.designsystem.icon.CulinaryOutlineIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.designsystem.theme.CulinaryTextStyles
import com.culinary.core.domain.model.KitchenRecordKind
import com.culinary.core.domain.model.KitchenRelatedRecord
import com.culinary.core.domain.model.Recipe
import com.culinary.core.domain.model.RecipeComponentKind
import com.culinary.core.domain.model.RecipeComponentView
import com.culinary.core.domain.model.RecipeDetail
import com.culinary.core.domain.model.RecipeVersionId
import com.culinary.core.domain.model.VersionStatus

@Composable
fun RecipeDetailRoute(
    onEdit: (String) -> Unit,
    onIssue: (String) -> Unit = {},
    onOpenRelation: (KitchenRecordKind, String) -> Unit = { _, _ -> },
    onBack: () -> Unit = {},
    onStartTimer: (Int) -> Unit = {},
    scrollToStep: Int? = null,
    modifier: Modifier = Modifier,
    viewModel: RecipeDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load() }

    RecipeDetailScreen(
        state = state,
        onEdit = onEdit,
        onIssue = onIssue,
        onPublish = viewModel::publish,
        onRetry = viewModel::load,
        onDismissError = viewModel::clearError,
        onOpenRelation = onOpenRelation,
        onBack = onBack,
        onStartTimer = onStartTimer,
        scrollToStep = scrollToStep,
        modifier = modifier,
    )
}

@Composable
private fun RecipeDetailScreen(
    state: RecipeDetailUiState,
    onEdit: (String) -> Unit,
    onIssue: (String) -> Unit,
    onPublish: (RecipeVersionId) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onOpenRelation: (KitchenRecordKind, String) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onStartTimer: (Int) -> Unit = {},
    scrollToStep: Int? = null,
) {
    Column(modifier = modifier.fillMaxSize()) {
        state.error?.let { message ->
            ErrorBanner(
                message = message,
                actionLabel = stringResource(R.string.recipes_retry),
                onAction = onRetry,
                modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal),
            )
        }
        when {
            state.isLoading -> LoadingRows()
            state.detail == null ->
                Text(
                    text = stringResource(R.string.recipes_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(CulinarySpacing.pageHorizontal),
                )
            else ->
                RecipeDetailContent(
                    detail = state.detail,
                    state = state,
                    onEdit = onEdit,
                    onIssue = onIssue,
                    onPublish = onPublish,
                    onDismissError = onDismissError,
                    onOpenRelation = onOpenRelation,
                    onBack = onBack,
                    onStartTimer = onStartTimer,
                    scrollToStep = scrollToStep,
                )
        }
    }
}

private enum class RecipeDetailSheet {
    APPLICATION,
    RELATIONS,
    RESEARCH,
    VERSIONS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecipeDetailContent(
    detail: RecipeDetail,
    state: RecipeDetailUiState,
    onEdit: (String) -> Unit,
    onIssue: (String) -> Unit,
    onPublish: (RecipeVersionId) -> Unit,
    onDismissError: () -> Unit,
    onOpenRelation: (KitchenRecordKind, String) -> Unit,
    onBack: () -> Unit = {},
    onStartTimer: (Int) -> Unit = {},
    scrollToStep: Int? = null,
) {
    val recipe = detail.recipe
    val latestDraft = detail.versions.firstOrNull { it.status == VersionStatus.DRAFT }
    val shown = detail.currentVersion ?: latestDraft ?: detail.displayVersion ?: detail.versions.firstOrNull()
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    var stepTopPx by remember { mutableIntStateOf(-1) }
    var activeSheet by remember { mutableStateOf<RecipeDetailSheet?>(null) }
    val research = remember(recipe.notes) { RecipeResearchNotesCodec.decode(recipe.notes) }
    val noteFields = listOf(
        "成品标准" to research.productStandard,
        "质地" to research.texture,
        "主要原料" to research.mainIngredients,
        "预制说明" to research.preparationSummary,
        "关键参数" to research.keyParameters,
        "储存说明" to research.storageNotes,
        "调整记录" to research.adjustmentRecords,
        "测试记录" to research.testRecords,
    ).filter { it.second.isNotBlank() }

    LaunchedEffect(scrollToStep, stepTopPx) {
        val target = scrollToStep
        if (target != null && stepTopPx >= 0 && target > 0) {
            val offset = (stepTopPx - with(density) { 96.dp.toPx() }).toInt().coerceAtLeast(0)
            scrollState.animateScrollTo(offset)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ArchiveDetailBar(
            editLabel = "编辑档案 ↗",
            onBack = onBack,
            onEdit = { onEdit(recipe.id.value) },
            issueLabel = "出库",
            onIssue = { shown?.id?.value?.let(onIssue) },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            Spacer(modifier = Modifier.height(CulinarySpacing.md))
            RecipeHeroHeader(
                recipe = recipe,
                categoryPath = state.categoryPath,
                imageBytes = state.imageBytes,
                yieldAmount = measureAmount(shown?.yield?.amount),
                yieldUnit = shown?.yield?.unit?.symbol.orEmpty(),
                minRangeAmount = measureAmount(shown?.minRange?.amount),
                minRangeUnit = shown?.minRange?.unit?.symbol.orEmpty(),
            )

            RecipeSectionHeader(english = "INGREDIENTS", chinese = "原料配方")
            Text(
                text = "基础配方 · " + measureAmount(shown?.yield?.amount) + " " + shown?.yield?.unit?.symbol.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(CulinarySpacing.xs))
            if (detail.components.isEmpty()) {
                EmptyRecipeText("暂未添加食材")
            } else {
                detail.components.forEachIndexed { index, component ->
                    ComponentLine(component)
                    if (index < detail.components.lastIndex) CulinaryRule()
                }
            }

            RecipeSectionHeader(english = "METHOD", chinese = "制作工艺")
            if (state.steps.isEmpty()) {
                EmptyRecipeText("暂未添加制作步骤")
            } else {
                state.steps.forEachIndexed { index, step ->
                    val stepNo = index + 1
                    Column(
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            if (scrollToStep == stepNo) stepTopPx = coordinates.positionInParent().y.toInt()
                        },
                    ) {
                        RecipeProcedureStep(
                            number = stepNo,
                            title = step.title,
                            body = step.body,
                            imageBytes = state.stepImages[stepNo],
                            timeSeconds = step.timeSeconds,
                            onStartTimer = { onStartTimer(stepNo) },
                        )
                    }
                    if (index < state.steps.lastIndex) {
                        Spacer(modifier = Modifier.height(CulinarySpacing.sm))
                        CulinaryRule()
                        Spacer(modifier = Modifier.height(CulinarySpacing.sm))
                    }
                }
            }

            RecipeSectionHeader(english = "ARCHIVE DETAILS", chinese = "档案补充信息")
            RecipeDetailSheetLink(
                title = "制作说明与适用范围",
                subtitle = "菜系、准备时间、烹饪时间、过敏原与提示",
                onClick = { activeSheet = RecipeDetailSheet.APPLICATION },
            )
            RecipeDetailSheetLink(
                title = "关联档案",
                subtitle = "关联酱汁、子菜谱及相关记录",
                onClick = { activeSheet = RecipeDetailSheet.RELATIONS },
            )
            RecipeDetailSheetLink(
                title = "研发标准与储存记录",
                subtitle = "成品标准、关键参数、调整与测试记录",
                onClick = { activeSheet = RecipeDetailSheet.RESEARCH },
            )
            RecipeDetailSheetLink(
                title = "版本历史",
                subtitle = "草稿、已发布及历史版本",
                onClick = { activeSheet = RecipeDetailSheet.VERSIONS },
            )

            Spacer(modifier = Modifier.height(CulinarySpacing.lg))
            ArchiveDetailFooter(
                updatedLabel = "最后更新 " + (formatArchiveTimestamp(recipe.updatedAtEpochMillis) ?: "—"),
                versionLabel = shown?.let { "正式版本 v" + it.versionNo },
            )
            Spacer(modifier = Modifier.height(CulinarySpacing.lg))
        }
    }

    activeSheet?.let { sheet ->
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            RecipeDetailSheetContent(
                sheet = sheet,
                recipe = recipe,
                relations = state.relations,
                onOpenRelation = {
                    activeSheet = null
                    onOpenRelation(it.first, it.second)
                },
                noteFields = noteFields,
                noteImages = state.noteImages,
                seedNote = recipe.seedNote,
                versions = detail.versions,
                latestDraft = latestDraft,
                isPublishing = state.isPublishing,
                onPublish = {
                    onDismissError()
                    latestDraft?.let(onPublish)
                },
            )
        }
    }
}

@Composable
private fun RecipeHeroHeader(
    recipe: Recipe,
    categoryPath: List<String>,
    imageBytes: ByteArray?,
    yieldAmount: String,
    yieldUnit: String,
    minRangeAmount: String,
    minRangeUnit: String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (categoryPath.isEmpty()) "菜谱档案" else categoryPath.joinToString(" / "),
                    style = CulinaryTextStyles.eyebrow,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(CulinarySpacing.xs))
                Text(
                    text = recipe.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                recipe.englishName?.takeIf { it.isNotBlank() }?.let {
                    Spacer(modifier = Modifier.height(CulinarySpacing.xxs))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                recipe.description?.takeIf { it.isNotBlank() }?.let {
                    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            imageBytes?.let { bytes ->
                val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = recipe.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(112.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.md))
        CulinaryRule()
        Spacer(modifier = Modifier.height(CulinarySpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
        ) {
            RecipeMetric(
                "标准产量",
                listOf(yieldAmount, yieldUnit).filter { it.isNotBlank() && it != "—" }.joinToString(" ").ifBlank { "—" },
                Modifier.weight(1f),
            )
            RecipeMetric(
                "准备时间",
                recipe.prepMinutes?.let { it.toString() + " 分钟" } ?: "—",
                Modifier.weight(1f),
            )
            RecipeMetric(
                "烹饪时间",
                recipe.cookMinutes?.let { it.toString() + " 分钟" } ?: "—",
                Modifier.weight(1f),
            )
        }
        if (minRangeAmount != "—") {
            Spacer(modifier = Modifier.height(CulinarySpacing.xs))
            Text(
                text = "最小制作范围 · " + listOf(minRangeAmount, minRangeUnit).filter { it.isNotBlank() && it != "—" }.joinToString(" "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.md))
    }
}

@Composable
private fun RecipeMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(CulinarySpacing.xxs))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecipeSectionHeader(
    english: String,
    chinese: String,
) {
    Spacer(modifier = Modifier.height(CulinarySpacing.lg))
    CulinaryRule()
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.sm),
    ) {
        Text(
            text = english,
            style = CulinaryTextStyles.eyebrow,
            color = MaterialTheme.colorScheme.secondary,
        )
        Text(
            text = chinese,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
}

@Composable
private fun RecipeProcedureStep(
    number: Int,
    title: String,
    body: String,
    imageBytes: ByteArray?,
    timeSeconds: Int,
    onStartTimer: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = number.toString(),
            style = CulinaryTextStyles.numeralS,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.width(24.dp),
        )
        Text(
            text = title.ifBlank { "制作步骤" },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (timeSeconds > 0) {
            Row(
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onStartTimer)
                    .padding(start = CulinarySpacing.sm, top = CulinarySpacing.xs, bottom = CulinarySpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xxs),
            ) {
                androidx.compose.material3.Icon(
                    imageVector = CulinaryOutlineIcons.Clock,
                    contentDescription = "从此步骤开始计时",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = KitchenTime.describe(timeSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
    imageBytes?.let { bytes ->
        val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        if (bitmap != null) {
            Spacer(modifier = Modifier.height(CulinarySpacing.sm))
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .heightIn(max = 148.dp)
                    .clip(RoundedCornerShape(2.dp)),
            )
        }
    }
    if (body.isNotBlank()) {
        Spacer(modifier = Modifier.height(CulinarySpacing.sm))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp),
        )
    }
    if (timeSeconds > 0) {
        Spacer(modifier = Modifier.height(CulinarySpacing.xxs))
        Text(
            text = "预设制作时间 · " + KitchenTime.describe(timeSeconds),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp),
        )
    }
    Spacer(modifier = Modifier.height(CulinarySpacing.md))
}

@Composable
private fun RecipeDetailSheetLink(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("⌃", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
    }
    CulinaryRule()
}

@Composable
private fun RecipeDetailSheetContent(
    sheet: RecipeDetailSheet,
    recipe: Recipe,
    relations: List<KitchenRelatedRecord>,
    onOpenRelation: (Pair<KitchenRecordKind, String>) -> Unit,
    noteFields: List<Pair<String, String>>,
    noteImages: List<ByteArray>,
    seedNote: String?,
    versions: List<com.culinary.core.domain.model.RecipeVersion>,
    latestDraft: com.culinary.core.domain.model.RecipeVersion?,
    isPublishing: Boolean,
    onPublish: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 620.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal)
            .padding(bottom = CulinarySpacing.xxl),
    ) {
        Text(
            text = when (sheet) {
                RecipeDetailSheet.APPLICATION -> "制作说明与适用范围"
                RecipeDetailSheet.RELATIONS -> "关联档案"
                RecipeDetailSheet.RESEARCH -> "研发标准与储存记录"
                RecipeDetailSheet.VERSIONS -> "版本历史"
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(CulinarySpacing.md))
        CulinaryRule()
        when (sheet) {
            RecipeDetailSheet.APPLICATION -> {
                val fields = listOfNotNull(
                    recipe.cuisine?.takeIf { it.isNotBlank() }?.let { "适用菜系" to it },
                    recipe.prepMinutes?.let { "准备时间" to (it.toString() + " 分钟") },
                    recipe.cookMinutes?.let { "烹饪时间" to (it.toString() + " 分钟") },
                    recipe.difficulty?.takeIf { it.isNotBlank() }?.let { "难度" to it },
                    recipe.allergenNotes?.takeIf { it.isNotBlank() }?.let { "过敏原与注意事项" to it },
                    recipe.ingredientSummary?.takeIf { it.isNotBlank() && it != recipe.description }?.let { "原料摘要" to it },
                )
                if (fields.isEmpty()) EmptyRecipeText("暂未填写制作说明")
                fields.forEach { (label, value) ->
                    Spacer(modifier = Modifier.height(CulinarySpacing.md))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    ArchiveProse(value)
                }
            }
            RecipeDetailSheet.RELATIONS -> {
                if (relations.isEmpty()) EmptyRecipeText("暂未添加关联档案")
                relations.forEach { relation ->
                    ArchiveRelatedRow(
                        title = relation.targetLabel,
                        subtitle = null,
                        relationLabel = relation.relationLabel,
                        onClick = { onOpenRelation(relation.targetKind to relation.targetRecordId) },
                    )
                }
            }
            RecipeDetailSheet.RESEARCH -> {
                if (noteFields.isEmpty() && noteImages.isEmpty() && seedNote.isNullOrBlank()) {
                    EmptyRecipeText("暂未添加研发记录")
                } else {
                    noteFields.forEach { (label, value) ->
                        Spacer(modifier = Modifier.height(CulinarySpacing.md))
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        ArchiveProse(value)
                    }
                    seedNote?.takeIf { it.isNotBlank() }?.let {
                        Spacer(modifier = Modifier.height(CulinarySpacing.md))
                        Text("原有记录", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        ArchiveProse(it)
                    }
                    if (noteImages.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(CulinarySpacing.md))
                        ArchiveNoteImages(images = noteImages)
                    }
                }
            }
            RecipeDetailSheet.VERSIONS -> {
                if (latestDraft != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("存在待发布修改", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        CulinaryLinkText(
                            text = if (isPublishing) stringResource(R.string.recipes_publishing) else stringResource(R.string.recipes_publish, latestDraft.versionNo),
                            onClick = onPublish,
                        )
                    }
                }
                val draftLabel = stringResource(R.string.recipes_status_draft)
                val publishedLabel = stringResource(R.string.recipes_status_published)
                val supersededLabel = stringResource(R.string.recipes_status_superseded)
                versions.sortedByDescending { it.versionNo }.forEach { version ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "v" + version.versionNo,
                            style = CulinaryTextStyles.numeralS,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.width(48.dp),
                        )
                        Text(
                            text = when (version.status) {
                                VersionStatus.DRAFT -> draftLabel
                                VersionStatus.PUBLISHED -> publishedLabel
                                VersionStatus.SUPERSEDED -> supersededLabel
                            } + if (version.isCurrent) " · 当前" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CulinaryRule()
                }
            }
        }
    }
}

@Composable
private fun ComponentLine(component: RecipeComponentView) {
    ArchiveIngredientRow(
        name = component.label,
        nameEn = null,
        amount = formatRecipeAmount(component.quantity.amount) + " " + component.quantity.unit.symbol,
        note = componentKindLabel(component),
        badge = if (component.isOptional) stringResource(R.string.recipes_optional) else null,
    )
}

@Composable
private fun EmptyRecipeText(value: String) {
    Text(
        text = value,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = CulinarySpacing.sm),
    )
}

private fun componentKindLabel(component: RecipeComponentView): String =
    when (component.kind) {
        RecipeComponentKind.INGREDIENT -> "食材"
        RecipeComponentKind.RECIPE -> "子菜谱 v" + (component.referencedVersionNo ?: 0)
        RecipeComponentKind.SAUCE -> "酱汁 v" + (component.referencedVersionNo ?: 0)
    }

private fun measureAmount(value: Double?): String =
    value?.let(::formatRecipeAmount) ?: "—"

private fun formatRecipeAmount(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
