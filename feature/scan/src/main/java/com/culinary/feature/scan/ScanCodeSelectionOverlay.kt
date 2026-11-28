package com.culinary.feature.scan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale

/** Frozen camera frame with directly tappable, independently outlined code regions. */
@Composable
internal fun ScanCodeSelectionOverlay(
    selection: ScanCodeSelection,
    onSelect: (com.culinary.core.domain.barcode.ScanCapture) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Image(
            bitmap = selection.image.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
        Canvas(
            modifier = Modifier.fillMaxSize().pointerInput(selection) {
                detectTapGestures { tap ->
                    val scaleX = size.width.toFloat() / selection.image.width
                    val scaleY = size.height.toFloat() / selection.image.height
                    val hitPadding = 24.dp.toPx()
                    val selected = selection.candidates.firstOrNull { candidate ->
                        val bounds = candidate.bounds
                        tap.x >= bounds.left * scaleX - hitPadding &&
                            tap.x <= bounds.right * scaleX + hitPadding &&
                            tap.y >= bounds.top * scaleY - hitPadding &&
                            tap.y <= bounds.bottom * scaleY + hitPadding
                    }
                    if (selected != null) onSelect(selected.capture) else onCancel()
                }
            },
        ) {
            val scaleX = size.width / selection.image.width
            val scaleY = size.height / selection.image.height
            selection.candidates.forEach { candidate ->
                val bounds = candidate.bounds
                drawRoundRect(
                    color = Color(0xFFD2BA8A),
                    topLeft = Offset(bounds.left * scaleX, bounds.top * scaleY),
                    size = Size((bounds.right - bounds.left) * scaleX, (bounds.bottom - bounds.top) * scaleY),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }
        Text(
            text = "检测到多个编码，请直接点击需要使用的码",
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(top = 18.dp)
                .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                .padding(horizontal = 14.dp, vertical = 9.dp),
            color = Color.White,
            fontWeight = FontWeight.Medium,
        )
    }
}
