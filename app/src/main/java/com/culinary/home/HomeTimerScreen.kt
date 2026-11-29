package com.culinary.home

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.culinary.R
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.kitchen.archive.ArchiveBackFloatButton
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject









const val HOME_TIMER_ROUTE = "home/timer"

private const val INITIAL_TIMER_SECONDS = 5 * 60
private const val MAX_TIMER_SECONDS = 99 * 60 + 59
private const val PRESET_PAGE_SIZE = 6
private const val TIMER_PREFERENCES = "home_timer_presets"
private const val TIMER_PRESETS_KEY = "presets"

internal data class TimerPreset(
    val id: String,
    val name: String,
    val seconds: Int,
)

internal fun formatTimerDuration(seconds: Int): String {
    val safeSeconds = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(Locale.ROOT, safeSeconds / 60, safeSeconds % 60)
}

internal fun timerPresetSlotCount(presetCount: Int): Int =
    ((presetCount.coerceAtLeast(0) / PRESET_PAGE_SIZE) + 1) * PRESET_PAGE_SIZE

private object TimerPresetStore {
    fun load(context: Context): List<TimerPreset> {
        val raw = context.getSharedPreferences(TIMER_PREFERENCES, Context.MODE_PRIVATE)
            .getString(TIMER_PRESETS_KEY, "[]") ?: "[]"
        return runCatching {
            val json = JSONArray(raw)
            buildList {
                for (index in 0 until json.length()) {
                    val item = json.optJSONObject(index) ?: continue
                    val id = item.optString("id").takeIf(String::isNotBlank) ?: continue
                    val name = item.optString("name").trim().takeIf(String::isNotBlank) ?: continue
                    val seconds = item.optInt("seconds", 0)
                    if (seconds in 1..MAX_TIMER_SECONDS) add(TimerPreset(id, name, seconds))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, presets: List<TimerPreset>) {
        val json = JSONArray()
        presets.forEach { preset ->
            json.put(
                JSONObject()
                    .put("id", preset.id)
                    .put("name", preset.name)
                    .put("seconds", preset.seconds),
            )
        }
        context.getSharedPreferences(TIMER_PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(TIMER_PRESETS_KEY, json.toString())
            .apply()
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun HomeTimerRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val presetListState = rememberLazyListState()
    var presets by remember(context) { mutableStateOf(TimerPresetStore.load(context)) }
    var editingPreset by remember { mutableStateOf<TimerPreset?>(null) }
    var showPresetEditor by remember { mutableStateOf(false) }

    var selectedSeconds by remember { mutableStateOf(INITIAL_TIMER_SECONDS) }
    var remainingSeconds by remember { mutableStateOf(INITIAL_TIMER_SECONDS) }
    var hasStarted by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var endAtElapsedRealtime by remember { mutableStateOf(0L) }

    LaunchedEffect(presets) { TimerPresetStore.save(context, presets) }
    LaunchedEffect(isRunning, endAtElapsedRealtime) {
        while (isRunning) {
            val remainingMillis = (endAtElapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            remainingSeconds = ((remainingMillis + 999L) / 1000L).toInt()
            if (remainingMillis <= 0L) {
                remainingSeconds = 0
                isRunning = false
                break
            }
            delay(100L)
        }
    }

    fun selectPreset(preset: TimerPreset) {
        selectedSeconds = preset.seconds
        remainingSeconds = preset.seconds
        hasStarted = false
        isRunning = false
        endAtElapsedRealtime = 0L
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun savePreset(preset: TimerPreset) {
        presets = if (presets.any { it.id == preset.id }) {
            presets.map { if (it.id == preset.id) preset else it }
        } else {
            presets + preset
        }
        showPresetEditor = false
        editingPreset = null
        scope.launch {
            val lastColumn = (presets.size - 1).coerceAtLeast(0) / 2
            presetListState.animateScrollToItem(lastColumn)
        }
    }

    fun openNewPreset() {
        editingPreset = null
        showPresetEditor = true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.height(48.dp + CulinarySpacing.xs))
            Text(
                text = stringResource(R.string.home_timer_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = hasStarted,
                    transitionSpec = {
                        (fadeIn(tween(320)) + scaleIn(initialScale = 0.97f, animationSpec = tween(320)))
                            .togetherWith(fadeOut(tween(220)))
                    },
                    label = "timer-setting-to-cooking",
                ) { cookingMode ->
                    if (cookingMode) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
                        ) {
                            TimerCookingScene(
                                remainingSeconds = remainingSeconds,
                                isRunning = isRunning,
                                onReturn = onBack,
                            )
                            if (remainingSeconds > 0) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xl),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TimerTextAction(
                                        text = if (isRunning) stringResource(R.string.home_timer_pause)
                                        else stringResource(R.string.home_timer_resume),
                                        onClick = {
                                            if (isRunning) {
                                                val millis = (endAtElapsedRealtime - SystemClock.elapsedRealtime())
                                                    .coerceAtLeast(0L)
                                                remainingSeconds = ((millis + 999L) / 1000L).toInt()
                                                isRunning = false
                                            } else {
                                                endAtElapsedRealtime = SystemClock.elapsedRealtime() +
                                                    remainingSeconds * 1000L
                                                isRunning = true
                                            }
                                        },
                                        emphasized = true,
                                    )
                                    TimerTextAction(
                                        text = stringResource(R.string.home_timer_reset),
                                        onClick = {
                                            isRunning = false
                                            hasStarted = false
                                            remainingSeconds = selectedSeconds
                                            endAtElapsedRealtime = 0L
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TimerAdjustButton(
                                    symbol = "−",
                                    contentDescription = "减少一秒",
                                    onClick = {
                                        selectedSeconds = (selectedSeconds - 1).coerceAtLeast(1)
                                        remainingSeconds = selectedSeconds
                                    },
                                )
                                Text(
                                    text = formatTimerDuration(selectedSeconds),
                                    style = MaterialTheme.typography.displayMedium.copy(
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 48.sp,
                                        letterSpacing = 0.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                TimerAdjustButton(
                                    symbol = "+",
                                    contentDescription = "增加一秒",
                                    onClick = {
                                        selectedSeconds = (selectedSeconds + 1).coerceAtMost(MAX_TIMER_SECONDS)
                                        remainingSeconds = selectedSeconds
                                    },
                                )
                            }
                            TimerTextAction(
                                text = stringResource(R.string.home_timer_start),
                                onClick = {
                                    remainingSeconds = selectedSeconds
                                    endAtElapsedRealtime = SystemClock.elapsedRealtime() +
                                        selectedSeconds * 1000L
                                    hasStarted = true
                                    isRunning = true
                                },
                                emphasized = true,
                            )
                        }
                    }
                }
            }
            PresetTimeSection(
                presets = presets,
                listState = presetListState,
                onAdd = ::openNewPreset,
                onSelect = ::selectPreset,
                onEdit = { preset ->
                    editingPreset = preset
                    showPresetEditor = true
                },
            )
        }

        ArchiveBackFloatButton(
            label = stringResource(R.string.home_timer_back),
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = CulinarySpacing.xs, start = CulinarySpacing.pageHorizontal),
        )
    }

    if (showPresetEditor) {
        TimerPresetEditorDialog(
            initialPreset = editingPreset,
            onDismiss = {
                showPresetEditor = false
                editingPreset = null
            },
            onSave = ::savePreset,
            onDelete = { preset ->
                presets = presets.filterNot { it.id == preset.id }
                showPresetEditor = false
                editingPreset = null
            },
        )
    }
}

@Suppress("LongMethod")
@Composable
private fun PresetTimeSection(
    presets: List<TimerPreset>,
    listState: LazyListState,
    onAdd: () -> Unit,
    onSelect: (TimerPreset) -> Unit,
    onEdit: (TimerPreset) -> Unit,
) {
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxWidth()) {
        CulinaryRule()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.home_timer_presets),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TimerTextAction(
                text = "＋ " + stringResource(R.string.home_timer_add_preset),
                onClick = onAdd,
            )
        }
        val slotCount = timerPresetSlotCount(presets.size)
        val slots: List<TimerPreset?> = List(slotCount) { index -> presets.getOrNull(index) }
        val columns = slots.chunked(2)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            val columnWidth = (maxWidth - 24.dp) / 3
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(columns) { column ->
                    Column(
                        modifier = Modifier.width(columnWidth),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        column.forEach { preset ->
                            TimerPresetTile(
                                preset = preset,
                                modifier = Modifier.fillMaxWidth(),
                                onAdd = onAdd,
                                onSelect = { preset?.let(onSelect) },
                                onEdit = { preset?.let(onEdit) },
                            )
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = listState.firstVisibleItemIndex > 0 ||
                    listState.firstVisibleItemScrollOffset > 0,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 2.dp, bottom = 1.dp),
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(120)),
            ) {
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable {
                            scope.launch { listState.animateScrollToItem(0) }
                        },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                    ),
                    shadowElevation = 1.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "‹‹",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimerPresetTile(
    preset: TimerPreset?,
    modifier: Modifier = Modifier,
    onAdd: () -> Unit,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(78.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = { if (preset == null) onAdd() else onSelect() },
                onLongClick = { if (preset != null) onEdit() },
            )
            .padding(horizontal = 5.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (preset == null) {
            Text(
                text = "＋ " + stringResource(R.string.home_timer_new_placeholder),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.home_timer_placeholder_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        } else {
            Text(
                text = preset.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = formatTimerDuration(preset.seconds),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        CulinaryRule()
    }
}

@Suppress("LongMethod")
@Composable
private fun TimerCookingScene(
    remainingSeconds: Int,
    isRunning: Boolean,
    onReturn: () -> Unit,
) {
    val cookMotion = remember { androidx.compose.animation.core.Animatable(0f) }
    val finished = remainingSeconds == 0
    LaunchedEffect(isRunning, finished) {
        when {
            finished -> cookMotion.animateTo(0f, animationSpec = tween(240))
            isRunning -> {
                while (true) {
                    cookMotion.animateTo(1f, animationSpec = tween(720))
                    cookMotion.animateTo(0f, animationSpec = tween(720))
                }
            }
        }
    }
    val palette = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier = Modifier
                .size(width = 252.dp, height = 194.dp)
                .then(
                    if (finished) {
                        Modifier
                            .clip(androidx.compose.ui.graphics.RectangleShape)
                            .clickable(onClick = onReturn)
                            .semantics {
                                contentDescription = "计时已完成，点击炒锅返回"
                                role = Role.Button
                            }
                    } else {
                        Modifier
                    },
                ),
        ) {
            val w = size.width
            val h = size.height
            val motion = cookMotion.value
            val lift = kotlin.math.sin(motion * Math.PI).toFloat() * 17.dp.toPx()
            val tilt = (motion - 0.5f) * 7f
            val ink = palette.onSurface
            val wine = palette.secondary
            val metal = palette.outlineVariant
            val muted = palette.onSurfaceVariant
            val vegetableGreen = androidx.compose.ui.graphics.Color(0xFF6E8B58)
            val tomato = androidx.compose.ui.graphics.Color(0xFFB95749)
            val pepper = androidx.compose.ui.graphics.Color(0xFFD5A34D)

            // 炒锅长柄：酒红色作为品牌识别点，握柄端以金属环收边
            drawRoundRect(
                color = wine,
                topLeft = Offset(w * 0.65f, h * 0.47f),
                size = androidx.compose.ui.geometry.Size(w * 0.33f, h * 0.075f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
            )
            drawRoundRect(
                color = metal,
                topLeft = Offset(w * 0.64f, h * 0.475f),
                size = androidx.compose.ui.geometry.Size(w * 0.045f, h * 0.065f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()),
            )

            // 锅底热度：只在运行时出现，低对比暖色，不做大面积火焰
            if (isRunning) {
                for (index in 0..2) {
                    val flameX = w * (0.28f + index * 0.16f)
                    val flameHeight = (5f + kotlin.math.sin(motion * Math.PI + index).toFloat() * 2f).dp.toPx()
                    val flame = androidx.compose.ui.graphics.Path().apply {
                        moveTo(flameX - 5.dp.toPx(), h * 0.73f)
                        quadraticTo(flameX, h * 0.73f - flameHeight, flameX + 5.dp.toPx(), h * 0.73f)
                        close()
                    }
                    drawPath(flame, pepper.copy(alpha = 0.42f))
                }
            }

            // 炒锅主体与锅沿
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.12f, h * 0.39f),
                size = androidx.compose.ui.geometry.Size(w * 0.61f, h * 0.37f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24.dp.toPx()),
            )
            drawRoundRect(
                color = metal,
                topLeft = Offset(w * 0.105f, h * 0.375f),
                size = androidx.compose.ui.geometry.Size(w * 0.64f, h * 0.075f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(15.dp.toPx()),
            )
            drawOval(
                color = palette.surfaceVariant,
                topLeft = Offset(w * 0.14f, h * 0.385f),
                size = androidx.compose.ui.geometry.Size(w * 0.57f, h * 0.055f),
            )

            // 食材随翻锅动作跃起，暂停时停留在当前帧
            val ingredientBaseY = h * 0.39f - lift
            val ingredientPositions = listOf(
                Triple(w * 0.34f, ingredientBaseY, vegetableGreen),
                Triple(w * 0.47f, ingredientBaseY - lift * 0.68f, tomato),
                Triple(w * 0.57f, ingredientBaseY - lift * 0.42f, pepper),
                Triple(w * 0.25f, ingredientBaseY - lift * 0.52f, pepper),
            )
            ingredientPositions.forEachIndexed { index, item ->
                val radius = (7 + index % 2 * 2).dp.toPx()
                drawCircle(
                    color = item.third,
                    radius = radius,
                    center = Offset(item.first, item.second),
                )
                if (isRunning && motion > 0.12f) {
                    drawCircle(
                        color = item.third.copy(alpha = 0.16f),
                        radius = radius * 1.45f,
                        center = Offset(item.first, item.second + 5.dp.toPx()),
                    )
                }
            }

            // 一支短木铲贴近锅面，翻炒时轻微摆动
            val spatulaStart = Offset(w * 0.53f, h * 0.18f)
            val spatulaEnd = Offset(w * 0.43f + tilt.dp.toPx(), h * 0.48f)
            drawLine(
                color = androidx.compose.ui.graphics.Color(0xFFB58A61),
                start = spatulaStart,
                end = spatulaEnd,
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawRoundRect(
                color = androidx.compose.ui.graphics.Color(0xFFB58A61),
                topLeft = Offset(spatulaStart.x - 7.dp.toPx(), spatulaStart.y - 3.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 18.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()),
            )
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.xs))
        if (finished) {
            Text(
                text = "计时已完成",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier
                    .clickable(onClick = onReturn)
                    .semantics {
                        contentDescription = "计时已完成，点击返回"
                        role = Role.Button
                    },
            )
            Text(
                text = "请点击返回",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else {
            Text(
                text = formatTimerDuration(remainingSeconds),
                style = MaterialTheme.typography.displayMedium.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 42.sp,
                    letterSpacing = 0.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun TimerAdjustButton(
    symbol: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TimerTextAction(
    text: String,
    onClick: () -> Unit,
    emphasized: Boolean = false,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (emphasized) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (emphasized) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier
            .clip(CircleShape)
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = CulinarySpacing.sm, vertical = CulinarySpacing.xs),
    )
}

@Suppress("LongMethod", "ComplexCondition")
@Composable
private fun TimerPresetEditorDialog(
    initialPreset: TimerPreset?,
    onDismiss: () -> Unit,
    onSave: (TimerPreset) -> Unit,
    onDelete: (TimerPreset) -> Unit,
) {
    var name by remember(initialPreset?.id) { mutableStateOf(initialPreset?.name.orEmpty()) }
    var minutes by remember(initialPreset?.id) {
        mutableStateOf(initialPreset?.seconds?.div(60)?.toString() ?: "5")
    }
    var seconds by remember(initialPreset?.id) {
        mutableStateOf(initialPreset?.seconds?.rem(60)?.toString() ?: "0")
    }
    val minuteValue = minutes.toIntOrNull()
    val secondValue = seconds.toIntOrNull()
    val total = if (minuteValue != null && secondValue != null && secondValue in 0..59) {
        minuteValue * 60 + secondValue
    } else {
        0
    }
    val valid = name.isNotBlank() && minuteValue != null && minuteValue >= 0 &&
        secondValue != null && secondValue in 0..59 && total in 1..MAX_TIMER_SECONDS

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp).widthIn(max = 380.dp),
            color = MaterialTheme.colorScheme.background,
            shape = androidx.compose.ui.graphics.RectangleShape,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
            ) {
                Text(
                    text = if (initialPreset == null) {
                        stringResource(R.string.home_timer_add_title)
                    } else {
                        stringResource(R.string.home_timer_edit_title)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TimerEditorField(
                    label = stringResource(R.string.home_timer_name),
                    value = name,
                    onValueChange = { name = it },
                    hint = stringResource(R.string.home_timer_name_hint),
                    keyboardType = KeyboardType.Text,
                )
                Text(
                    text = stringResource(R.string.home_timer_duration),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TimerEditorField(
                        label = stringResource(R.string.home_timer_minutes),
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(2) },
                        hint = "05",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    TimerEditorField(
                        label = stringResource(R.string.home_timer_seconds),
                        value = seconds,
                        onValueChange = { seconds = it.filter(Char::isDigit).take(2) },
                        hint = "00",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (initialPreset != null) {
                        TimerTextAction(
                            text = stringResource(R.string.home_timer_delete),
                            onClick = { onDelete(initialPreset) },
                        )
                    }
                    Spacer(modifier = Modifier.width(CulinarySpacing.sm))
                    TimerTextAction(
                        text = stringResource(R.string.settings_cancel),
                        onClick = onDismiss,
                    )
                    TimerTextAction(
                        text = stringResource(R.string.home_timer_save),
                        onClick = {
                            if (valid) {
                                onSave(
                                    TimerPreset(
                                        id = initialPreset?.id ?: UUID.randomUUID().toString(),
                                        name = name.trim(),
                                        seconds = total,
                                    ),
                                )
                            }
                        },
                        emphasized = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerEditorField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 5.dp, bottom = 4.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        CulinaryRule()
    }
}
