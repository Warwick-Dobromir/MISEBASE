package com.culinary.startup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.culinary.R
import com.culinary.core.data.startup.RecoveryReason
import com.culinary.core.designsystem.component.CulinaryButton
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.designsystem.theme.CulinaryTextStyles
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * AVELOR 品牌启动序列。
 *
 * 字标通过中心向两侧的裁切揭示，字形本身不移动、不拆分，也不绘制扫描线。
 * 英文品牌字标与中文问候语同步开始、同步结束；品牌显现结束后短暂停留，再由调用方执行中心圆形揭幕。
 * 此动画与 StartupViewModel 的数据检查并行执行。
 */
@Composable
fun StartupLoadingScreen(
    greeting: String,
    onAnimationFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wordmarkReveal = remember { Animatable(0f) }
    val firstMessageReveal = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch {
                wordmarkReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 1_450, easing = LinearEasing),
                )
            }
            launch {
                // 与英文品牌字标同一时刻开始，保持完整且连续的展开节奏。
                firstMessageReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 1_450, easing = LinearEasing),
                )
            }
        }
        // 留出更完整的阅读与交接缓冲时间；主页数据未就绪时由外层持续保留品牌画面。
        delay(600)
        onAnimationFinished()
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = CulinarySpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.avelor_mark_tinted),
            contentDescription = null,
            modifier =
                Modifier
                    .size(88.dp)
                    .centerOutReveal(wordmarkReveal.value)
                    .graphicsLayer { alpha = wordmarkReveal.value },
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.app_name),
            modifier =
                Modifier
                    .centerOutReveal(wordmarkReveal.value)
                    .graphicsLayer { alpha = wordmarkReveal.value },
            color = MaterialTheme.colorScheme.secondary,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Normal,
            fontSize = 39.sp,
            letterSpacing = 5.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(11.dp))
        Text(
            text = "CULINARY OPERATIONS PLATFORM",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 9.sp,
            letterSpacing = 2.1.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(34.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = greeting,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .topDownReveal(firstMessageReveal.value),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                letterSpacing = 0.3.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

private fun Modifier.centerOutReveal(progress: Float): Modifier =
    drawWithContent {
        val halfVisibleWidth = size.width * progress.coerceIn(0f, 1f) / 2f
        val center = size.width / 2f
        clipRect(
            left = center - halfVisibleWidth,
            top = 0f,
            right = center + halfVisibleWidth,
            bottom = size.height,
        ) {
            this@drawWithContent.drawContent()
        }
    }

private fun Modifier.topDownReveal(progress: Float): Modifier =
    drawWithContent {
        clipRect(
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height * progress.coerceIn(0f, 1f),
        ) {
            this@drawWithContent.drawContent()
        }
    }

/**
 * 从屏幕中心向外扩张的圆形揭幕区域。
 * 半径按屏幕对角线计算，progress=1 时确保覆盖四角。
 */
internal class CenterRevealShape(
    private val progress: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radius =
            sqrt(
                (size.width / 2f) * (size.width / 2f) +
                    (size.height / 2f) * (size.height / 2f),
            ) * progress.coerceIn(0f, 1f)
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val path =
            Path().apply {
                addOval(
                    Rect(
                        left = centerX - radius,
                        top = centerY - radius,
                        right = centerX + radius,
                        bottom = centerY + radius,
                    ),
                )
            }
        return Outline.Generic(path)
    }
}

/** 数据库版本高于 App：只提示升级，不降级、不重建。 */
@Composable
fun IncompatibleScreen(
    databaseVersion: Int,
    appSchemaVersion: Int,
    modifier: Modifier = Modifier,
) {
    CenteredMessage(
        title = stringResource(R.string.startup_incompatible_title),
        body = stringResource(R.string.startup_incompatible_body, databaseVersion, appSchemaVersion),
        modifier = modifier,
    )
}

/** 损坏/迁移失败：进入 Recovery，保留数据；只提供重试，不提供清库。 */
@Composable
fun RecoveryScreen(
    reason: RecoveryReason,
    detail: String? = null,
    onRetry: () -> Unit,
    onExportReport: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    CenteredMessage(
        title = stringResource(R.string.startup_recovery_title),
        body = stringResource(R.string.startup_recovery_body, reason.name),
        modifier = modifier,
        diagnostic = detail,
        action = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CulinaryButton(
                    text = stringResource(R.string.action_retry),
                    onClick = onRetry,
                )
                TextButton(onClick = onExportReport) {
                    Text("导出故障报告")
                }
            }
        },
    )
}

@Composable
private fun CenteredMessage(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    diagnostic: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(CulinarySpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CulinaryRule(modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(CulinarySpacing.lg))
        Text(
            text = title,
            style = CulinaryTextStyles.pageTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(CulinarySpacing.sm))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!diagnostic.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(CulinarySpacing.sm))
            Text(
                text = diagnostic,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.lg))
        action?.invoke()
    }
}
