package com.culinary.identity

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun AvatarCropScreen(
    uri: Uri,
    onCancel: () -> Unit,
    onConfirm: (Bitmap) -> Unit,
) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(uri) { mutableStateOf(false) }
    var zoom by remember(uri) { mutableFloatStateOf(1f) }
    var pan by remember(uri) { mutableStateOf(Offset.Zero) }
    var viewport by remember(uri) { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(uri) {
        bitmap =
            withContext(Dispatchers.IO) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= 28) {
                        ImageDecoder.decodeBitmap(
                            ImageDecoder.createSource(context.contentResolver, uri),
                        ) { decoder, info, _ ->
                            val longest = max(info.size.width, info.size.height)
                            if (longest > 2048) {
                                val factor = 2048f / longest
                                decoder.setTargetSize(
                                    (info.size.width * factor).toInt().coerceAtLeast(1),
                                    (
                                        info.size.height *
                                            factor
                                    ).toInt().coerceAtLeast(1),
                                )
                            }
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    } else {
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                            ?: error("无法读取图片")
                    }
                }.getOrNull()
            }
        loadError = bitmap == null
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(
                MaterialTheme.colorScheme.background,
            ).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("调整头像", color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp)
        Spacer(Modifier.height(12.dp))
        Text("拖动图片调整位置，双指缩放；最终头像为正方形", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        val image = bitmap
        if (image != null) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = maxWidth.coerceAtMost(420.dp)
                Canvas(
                    Modifier
                        .size(side)
                        .clip(RectangleShape)
                        .onSizeChanged { viewport = it }
                        .pointerInput(image, viewport) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                val nextZoom = (zoom * zoomChange).coerceIn(1f, 5f)
                                zoom = nextZoom
                                val fit =
                                    max(
                                        viewport.width.toFloat() / image.width,
                                        viewport.height.toFloat() / image.height,
                                    )
                                val drawnWidth = image.width * fit * nextZoom
                                val drawnHeight = image.height * fit * nextZoom
                                val maxPanX = ((drawnWidth - viewport.width) / 2f).coerceAtLeast(0f)
                                val maxPanY = ((drawnHeight - viewport.height) / 2f).coerceAtLeast(0f)
                                pan =
                                    Offset(
                                        (pan.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                        (pan.y + panChange.y).coerceIn(-maxPanY, maxPanY),
                                    )
                            }
                        },
                ) {
                    val fit = max(size.width / image.width, size.height / image.height)
                    val factor = fit * zoom
                    val w = image.width * factor
                    val h = image.height * factor
                    val left = (size.width - w) / 2f + pan.x
                    val top = (size.height - h) / 2f + pan.y
                    drawImage(
                        image.asImageBitmap(),
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    )
                }
            }
        } else {
            Text(if (loadError) "无法读取这张图片，请重新选择" else "正在读取图片…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.TextButton(onClick = onCancel) { Text("取消") }
            androidx.compose.material3.TextButton(
                enabled = image != null && viewport.width > 0 && viewport.height > 0,
                onClick = {
                    val source = image ?: return@TextButton
                    // Match the rounded destination rectangle used by Canvas exactly.
                    val fit = max(viewport.width.toFloat() / source.width, viewport.height.toFloat() / source.height)
                    val drawnWidth = (source.width * fit * zoom).roundToInt().coerceAtLeast(1)
                    val drawnHeight = (source.height * fit * zoom).roundToInt().coerceAtLeast(1)
                    val drawnLeft = ((viewport.width - drawnWidth) / 2f + pan.x).roundToInt()
                    val drawnTop = ((viewport.height - drawnHeight) / 2f + pan.y).roundToInt()

                    val centerX = (viewport.width / 2f - drawnLeft) * source.width / drawnWidth
                    val centerY = (viewport.height / 2f - drawnTop) * source.height / drawnHeight
                    val visibleSourceWidth = viewport.width.toFloat() * source.width / drawnWidth
                    val visibleSourceHeight = viewport.height.toFloat() * source.height / drawnHeight
                    val cropSide =
                        minOf(visibleSourceWidth, visibleSourceHeight)
                            .roundToInt()
                            .coerceIn(1, minOf(source.width, source.height))
                    val cropLeft =
                        (centerX - cropSide / 2f)
                            .roundToInt()
                            .coerceIn(0, source.width - cropSide)
                    val cropTop =
                        (centerY - cropSide / 2f)
                            .roundToInt()
                            .coerceIn(0, source.height - cropSide)
                    val square = Bitmap.createBitmap(source, cropLeft, cropTop, cropSide, cropSide)
                    onConfirm(square)
                },
            ) { Text("确认使用") }
        }
    }
}
