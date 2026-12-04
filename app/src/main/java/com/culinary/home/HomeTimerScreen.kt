package com.culinary.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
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
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.culinary.R
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.kitchen.archive.ArchiveBackFloatButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

const val HOME_TIMER_ROUTE = "home/timer"

private const val INITIAL_TIMER_SECONDS = 0
private const val MAX_TIMER_SECONDS = 99 * 60 * 60 + 59 * 60 + 59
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
    val hours = safeSeconds / 3600
    val minutes = (safeSeconds % 3600) / 60
    val remainder = safeSeconds % 60
    return if (hours > 0) {
        "%02d:%02d:%02d".format(Locale.ROOT, hours, minutes, remainder)
    } else {
        "%02d:%02d".format(Locale.ROOT, minutes, remainder)
    }
}

internal fun timerPresetSlotCount(presetCount: Int): Int =
    ((presetCount.coerceAtLeast(0) / PRESET_PAGE_SIZE) + 1) * PRESET_PAGE_SIZE

private object TimerPresetStore {
    fun load(context: Context): List<TimerPreset> {
        val raw =
            context
                .getSharedPreferences(TIMER_PREFERENCES, Context.MODE_PRIVATE)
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

    fun save(
        context: Context,
        presets: List<TimerPreset>,
    ) {
        val json = JSONArray()
        presets.forEach { preset ->
            json.put(
                JSONObject()
                    .put("id", preset.id)
                    .put("name", preset.name)
                    .put("seconds", preset.seconds),
            )
        }
        context
            .getSharedPreferences(TIMER_PREFERENCES, Context.MODE_PRIVATE)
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
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val presetListState = rememberLazyListState()
    var presets by remember(context) { mutableStateOf(TimerPresetStore.load(context)) }
    var editingPreset by remember { mutableStateOf<TimerPreset?>(null) }
    var showPresetEditor by remember { mutableStateOf(false) }

    val timerRuntime =
        remember(context) {
            context.getSharedPreferences(TimerOverlayService.PREFS, Context.MODE_PRIVATE)
        }
    val restoredRunning = remember(context) { timerRuntime.getBoolean(TimerOverlayService.KEY_RUNNING, false) }
    val restoredRemaining =
        remember(context) {
            val endAt = timerRuntime.getLong(TimerOverlayService.KEY_END_AT, 0L)
            if (restoredRunning) {
                ((endAt - System.currentTimeMillis() + 999L) / 1000L).toInt().coerceAtLeast(0)
            } else {
                timerRuntime.getInt(TimerOverlayService.KEY_REMAINING, 0)
            }
        }
    var selectedSeconds by remember {
        mutableStateOf(
            if (restoredRunning ||
                restoredRemaining > 0
            ) {
                timerRuntime.getInt(TimerOverlayService.KEY_DURATION, INITIAL_TIMER_SECONDS)
            } else {
                INITIAL_TIMER_SECONDS
            },
        )
    }
    var remainingSeconds by remember { mutableStateOf(restoredRemaining) }
    var hasStarted by remember { mutableStateOf(restoredRunning || restoredRemaining > 0) }
    var isRunning by remember { mutableStateOf(restoredRunning && restoredRemaining > 0) }
    var endAtTimestamp by remember {
        mutableStateOf(
            if (restoredRunning &&
                restoredRemaining > 0
            ) {
                timerRuntime.getLong(TimerOverlayService.KEY_END_AT, 0L)
            } else {
                0L
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (
                    event == androidx.lifecycle.Lifecycle.Event.ON_START &&
                    timerRuntime.getBoolean(TimerOverlayService.KEY_RUNNING, false)
                ) {
                    TimerOverlayService.hideOverlay(context)
                } else if (
                    event == androidx.lifecycle.Lifecycle.Event.ON_STOP &&
                    timerRuntime.getBoolean(TimerOverlayService.KEY_RUNNING, false) &&
                    !timerRuntime.getBoolean(TimerOverlayService.KEY_OVERLAY_DISMISSED, false)
                ) {
                    TimerOverlayService.showOverlay(context)
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (timerRuntime.getBoolean(TimerOverlayService.KEY_RUNNING, false)) {
            TimerOverlayService.hideOverlay(context)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (
                timerRuntime.getBoolean(TimerOverlayService.KEY_RUNNING, false) &&
                !timerRuntime.getBoolean(TimerOverlayService.KEY_OVERLAY_DISMISSED, false)
            ) {
                TimerOverlayService.showOverlay(context)
            }
        }
    }

    LaunchedEffect(presets) { TimerPresetStore.save(context, presets) }
    LaunchedEffect(isRunning, endAtTimestamp) {
        while (isRunning) {
            val remainingMillis = (endAtTimestamp - System.currentTimeMillis()).coerceAtLeast(0L)
            remainingSeconds = ((remainingMillis + 999L) / 1000L).toInt()
            if (remainingMillis <= 0L) {
                remainingSeconds = 0
                isRunning = false
                break
            }
            delay(100L)
        }
    }

    fun returnToSetup() {
        isRunning = false
        TimerOverlayService.stop(context)
        selectedSeconds = INITIAL_TIMER_SECONDS
        remainingSeconds = INITIAL_TIMER_SECONDS
        endAtTimestamp = 0L
        hasStarted = false
    }

    fun selectPreset(preset: TimerPreset) {
        selectedSeconds = preset.seconds
        remainingSeconds = preset.seconds
        hasStarted = false
        isRunning = false
        endAtTimestamp = 0L
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun savePreset(preset: TimerPreset) {
        val isNewPreset = presets.none { it.id == preset.id }
        val targetPage = if (isNewPreset) presets.size / PRESET_PAGE_SIZE else null
        presets =
            if (isNewPreset) {
                presets + preset
            } else {
                presets.map { if (it.id == preset.id) preset else it }
            }
        showPresetEditor = false
        editingPreset = null
        if (targetPage != null) {
            scope.launch {
                presetListState.animateScrollToItem(targetPage)
            }
        }
    }

    fun openNewPreset() {
        editingPreset = null
        showPresetEditor = true
    }

    Box(
        modifier =
            modifier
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
                modifier =
                    Modifier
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
                                onReturn = ::returnToSetup,
                            )
                            if (remainingSeconds > 0) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.xl),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TimerTextAction(
                                        text =
                                            if (isRunning) {
                                                stringResource(R.string.home_timer_pause)
                                            } else {
                                                stringResource(R.string.home_timer_resume)
                                            },
                                        onClick = {
                                            if (isRunning) {
                                                val millis =
                                                    (endAtTimestamp - System.currentTimeMillis())
                                                        .coerceAtLeast(0L)
                                                remainingSeconds = ((millis + 999L) / 1000L).toInt()
                                                isRunning = false
                                                TimerOverlayService.pause(context)
                                            } else {
                                                endAtTimestamp = System.currentTimeMillis() +
                                                    remainingSeconds * 1000L
                                                isRunning = true
                                                TimerOverlayService.resume(context, endAtTimestamp)
                                            }
                                        },
                                        emphasized = true,
                                    )
                                    TimerTextAction(
                                        text = stringResource(R.string.home_timer_reset),
                                        onClick = {
                                            isRunning = false
                                            TimerOverlayService.stop(context)
                                            hasStarted = false
                                            remainingSeconds = selectedSeconds
                                            endAtTimestamp = 0L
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
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = CulinarySpacing.pageHorizontal),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TimerWheelColumn(
                                    label = "小时",
                                    value = selectedSeconds / 3600,
                                    rangeSize = 100,
                                    onValueChange = { hours ->
                                        selectedSeconds = hours * 3600 + (selectedSeconds % 3600)
                                        remainingSeconds = selectedSeconds
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TimerWheelSeparator()
                                TimerWheelColumn(
                                    label = "分钟",
                                    value = (selectedSeconds % 3600) / 60,
                                    rangeSize = 60,
                                    onValueChange = { minutes ->
                                        selectedSeconds = (selectedSeconds / 3600) * 3600 +
                                            minutes * 60 + (selectedSeconds % 60)
                                        remainingSeconds = selectedSeconds
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TimerWheelSeparator()
                                TimerWheelColumn(
                                    label = "秒",
                                    value = selectedSeconds % 60,
                                    rangeSize = 60,
                                    onValueChange = { seconds ->
                                        selectedSeconds = (selectedSeconds / 3600) * 3600 +
                                            ((selectedSeconds % 3600) / 60) * 60 + seconds
                                        remainingSeconds = selectedSeconds
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            TimerTextAction(
                                text = stringResource(R.string.home_timer_start),
                                enabled = selectedSeconds > 0,
                                onClick = {
                                    if (selectedSeconds > 0) {
                                        remainingSeconds = selectedSeconds
                                        endAtTimestamp = System.currentTimeMillis() +
                                            selectedSeconds * 1000L
                                        hasStarted = true
                                        isRunning = true
                                        TimerOverlayService.start(context, selectedSeconds, "烹饪计时", endAtTimestamp)
                                        if (!Settings.canDrawOverlays(context)) {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}"),
                                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                    }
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
            modifier =
                Modifier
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
@OptIn(ExperimentalFoundationApi::class)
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
            modifier =
                Modifier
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
                color = MaterialTheme.colorScheme.primary,
            )
        }
        val pages = presets.chunked(PRESET_PAGE_SIZE)
        if (pages.isNotEmpty()) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(164.dp)
                        .padding(horizontal = CulinarySpacing.pageHorizontal),
            ) {
                val tileWidth = (maxWidth - 24.dp) / 3
                val snapBehavior =
                    rememberSnapFlingBehavior(
                        lazyListState = listState,
                        snapPosition = SnapPosition.Start,
                    )
                LazyRow(
                    state = listState,
                    flingBehavior = snapBehavior,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(pages) { page ->
                        Column(
                            modifier = Modifier.width(maxWidth),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            repeat(2) { rowIndex ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    repeat(3) { columnIndex ->
                                        val preset = page.getOrNull(rowIndex * 3 + columnIndex)
                                        if (preset == null) {
                                            Spacer(
                                                modifier =
                                                    Modifier
                                                        .width(tileWidth)
                                                        .height(78.dp),
                                            )
                                        } else {
                                            TimerPresetTile(
                                                preset = preset,
                                                modifier = Modifier.width(tileWidth),
                                                onSelect = { onSelect(preset) },
                                                onEdit = { onEdit(preset) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible =
                        listState.firstVisibleItemIndex > 0 ||
                            listState.firstVisibleItemScrollOffset > 0,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 2.dp, bottom = 8.dp),
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(120)),
                ) {
                    Surface(
                        modifier =
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    scope.launch { listState.animateScrollToItem(0) }
                                },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border =
                            androidx.compose.foundation.BorderStroke(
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimerPresetTile(
    preset: TimerPreset,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
) {
    Column(
        modifier =
            modifier
                .height(78.dp)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onSelect,
                    onLongClick = onEdit,
                ).padding(horizontal = 5.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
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
        Spacer(modifier = Modifier.weight(1f))
        CulinaryRule()
    }
}

@Suppress("LongMethod")
private fun loadSquarePanComposition(context: Context): LottieComposition? {
    val json =
        runCatching {
            context.assets.open("home_stir_fry.zip").use { assetStream ->
                java.util.zip.ZipInputStream(assetStream).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null && !entry.name.endsWith(".json")) entry = zip.nextEntry
                    requireNotNull(entry) { "Lottie animation JSON not found" }
                    val root = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                    val assets = root.optJSONArray("assets") ?: JSONArray()
                    for (assetIndex in 0 until assets.length()) {
                        val asset = assets.optJSONObject(assetIndex) ?: continue
                        if (asset.optString("id") != "comp_0") continue
                        val layers = asset.optJSONArray("layers") ?: continue
                        for (layerIndex in 0 until layers.length()) {
                            val layer = layers.optJSONObject(layerIndex) ?: continue
                            if (layer.optString("nm") != "Pot") continue
                            val shapes = layer.optJSONArray("shapes") ?: continue
                            for (shapeIndex in 0 until shapes.length()) {
                                val group = shapes.optJSONObject(shapeIndex) ?: continue
                                if (group.optString("nm") !in setOf("Group 3", "Group 4")) continue
                                val items = group.optJSONArray("it") ?: continue
                                for (itemIndex in 0 until items.length()) {
                                    val path = items.optJSONObject(itemIndex) ?: continue
                                    if (path.optString("ty") != "sh") continue
                                    val pathData = path.optJSONObject("ks")?.optJSONObject("k") ?: continue
                                    val vertices = pathData.optJSONArray("v") ?: continue
                                    val straightHandles = JSONArray()
                                    repeat(vertices.length()) { straightHandles.put(JSONArray().put(0).put(0)) }
                                    pathData.put("i", straightHandles)
                                    pathData.put("o", straightHandles)
                                }
                            }
                        }
                    }
                    root.toString()
                }
            }
        }.getOrNull() ?: return null
    return LottieCompositionFactory.fromJsonStringSync(json, "home_stir_fry_square").value
}

@Composable
private fun TimerCookingScene(
    remainingSeconds: Int,
    isRunning: Boolean,
    onReturn: () -> Unit,
) {
    val context = LocalContext.current
    val composition by produceState<LottieComposition?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) { loadSquarePanComposition(context) }
    }
    val finished = remainingSeconds == 0
    val progress by animateLottieCompositionAsState(
        composition = composition,
        isPlaying = isRunning && !finished,
        restartOnPlay = false,
        iterations = LottieConstants.IterateForever,
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier =
                Modifier
                    .size(224.dp)
                    .then(
                        if (finished) {
                            Modifier
                                .clickable(onClick = onReturn)
                                .semantics {
                                    contentDescription = "计时已完成，点击炒锅返回"
                                    role = Role.Button
                                }
                        } else {
                            Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.xs))
        if (finished) {
            Text(
                text = "计时已完成",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier =
                    Modifier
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
                style =
                    MaterialTheme.typography.displayMedium.copy(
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
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .semantics {
                    this.contentDescription = contentDescription
                    role = Role.Button
                }.clickable(onClick = onClick),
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
    enabled: Boolean = true,
    color: androidx.compose.ui.graphics.Color? = null,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color =
            if (!enabled) {
                MaterialTheme.colorScheme.outline
            } else {
                color ?: if (emphasized) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            },
        fontWeight = if (emphasized) FontWeight.Medium else FontWeight.Normal,
        modifier =
            Modifier
                .clip(CircleShape)
                .heightIn(min = 48.dp)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = CulinarySpacing.sm, vertical = CulinarySpacing.xs),
    )
}

@Suppress("LongMethod", "ComplexCondition")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun TimerPresetEditorDialog(
    initialPreset: TimerPreset?,
    onDismiss: () -> Unit,
    onSave: (TimerPreset) -> Unit,
    onDelete: (TimerPreset) -> Unit,
) {
    var name by remember(initialPreset?.id) { mutableStateOf(initialPreset?.name.orEmpty()) }
    var hours by remember(initialPreset?.id) {
        mutableStateOf(initialPreset?.seconds?.div(3600) ?: 0)
    }
    var minutes by remember(initialPreset?.id) {
        mutableStateOf(initialPreset?.seconds?.rem(3600)?.div(60) ?: 0)
    }
    var seconds by remember(initialPreset?.id) {
        mutableStateOf(initialPreset?.seconds?.rem(60) ?: 0)
    }
    val total = hours * 3600 + minutes * 60 + seconds
    val valid = name.isNotBlank() && total in 1..MAX_TIMER_SECONDS
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                modifier =
                    Modifier
                        .padding(top = 10.dp, bottom = 2.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
            )
        },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = CulinarySpacing.pageHorizontal)
                    .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text =
                        if (initialPreset == null) {
                            stringResource(R.string.home_timer_add_title)
                        } else {
                            stringResource(R.string.home_timer_edit_title)
                        },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "×",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }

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
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(166.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimerWheelColumn(
                    label = "小时",
                    value = hours,
                    rangeSize = 100,
                    onValueChange = { hours = it },
                    modifier = Modifier.weight(1f),
                )
                TimerWheelSeparator()
                TimerWheelColumn(
                    label = "分钟",
                    value = minutes,
                    rangeSize = 60,
                    onValueChange = { minutes = it },
                    modifier = Modifier.weight(1f),
                )
                TimerWheelSeparator()
                TimerWheelColumn(
                    label = "秒",
                    value = seconds,
                    rangeSize = 60,
                    onValueChange = { seconds = it },
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = "%02d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds),
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.sp,
                    ),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(CircleShape)
                        .background(
                            if (valid) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ).clickable(enabled = valid) {
                            onSave(
                                TimerPreset(
                                    id = initialPreset?.id ?: UUID.randomUUID().toString(),
                                    name = name.trim(),
                                    seconds = total,
                                ),
                            )
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.home_timer_save),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color =
                        if (valid) {
                            MaterialTheme.colorScheme.onSecondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }

            if (initialPreset != null) {
                TimerTextAction(
                    text = stringResource(R.string.home_timer_delete),
                    onClick = { onDelete(initialPreset) },
                    emphasized = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimerWheelColumn(
    label: String,
    value: Int,
    rangeSize: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 60,000 is divisible by both 60 and 100, so each wheel starts on the requested value.
    val initialIndex = 60_000 + value.coerceIn(0, rangeSize - 1)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val flingBehavior =
        rememberSnapFlingBehavior(
            lazyListState = listState,
            snapPosition = SnapPosition.Center,
        )
    val centeredIndex by remember(listState) {
        androidx.compose.runtime.derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo
                .minByOrNull { item ->
                    kotlin.math.abs((item.offset + item.size / 2) - viewportCenter)
                }?.index
        }
    }

    // 外部选择预设时滚轮平滑同步；用户手势滚动期间不抢夺控制权。
    LaunchedEffect(value, rangeSize) {
        if (!listState.isScrollInProgress) {
            val currentIndex = centeredIndex ?: listState.firstVisibleItemIndex
            val currentValue = currentIndex % rangeSize
            if (currentValue != value) {
                var targetIndex = currentIndex - currentValue + value
                if (targetIndex - currentIndex > rangeSize / 2) targetIndex -= rangeSize
                if (currentIndex - targetIndex > rangeSize / 2) targetIndex += rangeSize
                listState.animateScrollToItem(targetIndex.coerceIn(0, 99_999))
            }
        }
    }

    // 只在滚动结束后读取真正位于视口中心的条目，避免滚动中反复写状态造成掉帧。
    LaunchedEffect(listState, rangeSize) {
        snapshotFlow { listState.isScrollInProgress to centeredIndex }
            .filter { (isScrolling, index) -> !isScrolling && index != null }
            .map { (_, index) -> index!! % rangeSize }
            .distinctUntilChanged()
            .collect { selected -> onValueChange(selected) }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = 44.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(132.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(100_000) { index ->
                val number = index % rangeSize
                val isSelected = index == centeredIndex
                Text(
                    text = "%02d".format(Locale.ROOT, number),
                    style =
                        if (isSelected) {
                            MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium)
                        } else {
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal)
                        },
                    color =
                        if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    modifier =
                        Modifier
                            .height(44.dp)
                            .padding(top = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun TimerWheelSeparator() {
    Text(
        text = ":",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(top = 26.dp),
    )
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
            modifier =
                Modifier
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
                textStyle =
                    MaterialTheme.typography.bodyMedium.copy(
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
