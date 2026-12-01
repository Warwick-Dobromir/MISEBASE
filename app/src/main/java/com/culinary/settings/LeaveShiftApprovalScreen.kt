package com.culinary.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing

/**
 * 请假与调班审批的独立管理入口。
 *
 * 当前仓库尚无请假/调班申请领域模型及持久化接口；本页先落地正式页面结构，
 * 不使用演示记录、不把通用 WorkTask 冒充请假或调班申请。
 */
@Composable
fun LeaveShiftApprovalRoute(onBack: () -> Unit) {
    var status by rememberSaveable { mutableStateOf("待处理") }
    var kind by rememberSaveable { mutableStateOf("全部") }
    val burgundy = MaterialTheme.colorScheme.secondary

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(
                imageVector = CulinaryIcons.Back,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable(onClick = onBack).padding(end = CulinarySpacing.md),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "请假与调班审批",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "LEAVE & SHIFT APPROVALS",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 1.2.sp,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Spacer(Modifier.height(CulinarySpacing.lg))
        Text("申请概况　/　APPLICATION OVERVIEW", style = MaterialTheme.typography.labelSmall,
            color = burgundy, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(CulinarySpacing.md))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ApprovalMetric("待处理", "—")
            ApprovalMetric("请假申请", "—")
            ApprovalMetric("调班申请", "—")
            ApprovalMetric("已处理", "—")
        }
        Spacer(Modifier.height(CulinarySpacing.lg))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            Modifier.fillMaxWidth().padding(top = CulinarySpacing.md, bottom = CulinarySpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
        ) {
            listOf("待处理", "已处理").forEach { option ->
                Text(
                    if (status == option) "· $option" else option,
                    modifier = Modifier.clickable { status = option },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status == option) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (status == option) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Spacer(Modifier.weight(1f))
            Text("申请记录", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            Modifier.fillMaxWidth().padding(bottom = CulinarySpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
        ) {
            listOf("全部", "请假", "调班").forEach { option ->
                Text(
                    if (kind == option) "· $option" else option,
                    modifier = Modifier.clickable { kind = option },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (kind == option) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CulinarySpacing.sm),
        ) {
            Text(
                if (status == "待处理") "暂无待审批申请" else "暂无已处理记录",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
            Text(
                "请假与调班申请接入后，将按申请类型和处理状态显示在这里。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(CulinarySpacing.lg))
        Text("审批范围　/　REVIEW SCOPE", style = MaterialTheme.typography.labelSmall,
            color = burgundy, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(CulinarySpacing.sm))
        ApprovalInfoLine("请假申请", "核对请假时间、申请原因及原排班影响")
        ApprovalInfoLine("调班申请", "核对双方班次、对方确认状态及排班冲突")
        ApprovalInfoLine("审批记录", "保留审批结果、处理意见与操作时间")
        Spacer(Modifier.height(CulinarySpacing.xl))
    }
}

@Composable
private fun ApprovalMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ApprovalInfoLine(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
        Text(description, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
