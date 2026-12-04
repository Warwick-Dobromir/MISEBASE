package com.culinary.frontoffice

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.culinary.R
import com.culinary.core.designsystem.component.CulinaryIconButton
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

const val FRONT_OFFICE_HOME_ROUTE = "front-office/business"
const val FRONT_OFFICE_TABLES_ROUTE = "front-office/tables"
const val FRONT_OFFICE_ORDERS_ROUTE = "front-office/orders"
const val FRONT_OFFICE_SERVICE_ROUTE = "front-office/service"

object FrontOfficeRoutes {
    const val PREFIX = "front-office/"

    fun matches(route: String?): Boolean = route?.startsWith(PREFIX) == true
}

enum class FrontOfficeDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    BUSINESS(FRONT_OFFICE_HOME_ROUTE, "营业", CulinaryIcons.Home),
    TABLES(FRONT_OFFICE_TABLES_ROUTE, "桌台", CulinaryIcons.Inventory),
    ORDERS(FRONT_OFFICE_ORDERS_ROUTE, "订单", CulinaryIcons.Archive),
    SERVICE(FRONT_OFFICE_SERVICE_ROUTE, "服务", CulinaryIcons.Info),
}

@Composable
internal fun FrontOfficeHomeRoute(
    onSwitchToKitchen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dateLabel =
        LocalDate.now().format(
            DateTimeFormatter.ofPattern("M月d日 · EEEE", Locale.CHINA),
        )
    val servicePeriod =
        when (LocalTime.now().hour) {
            in 10..15 -> "午餐营业时段"
            in 16..22 -> "晚餐营业时段"
            else -> "营业准备时段"
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = CulinarySpacing.pageHorizontal,
                        end = CulinarySpacing.xs,
                        top = CulinarySpacing.sm,
                        bottom = CulinarySpacing.sm,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.home_brand),
                    style =
                        MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.16.em,
                        ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.home_brand_subtitle),
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.015.em,
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = servicePeriod,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            CulinaryIconButton(
                icon = CulinaryIcons.ChefHat,
                contentDescription = "切换到后厨",
                onClick = onSwitchToKitchen,
            )
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            FrontOfficeSection(
                title = "营业状态",
                supporting = "SERVICE STATUS",
            ) {
                Text(
                    text = "营业数据尚未接入",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FrontOfficeSection(
                title = "桌台",
                supporting = "TABLES",
            ) {
                Text(
                    text = "尚未配置桌台",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "桌台配置完成后，将在这里以网格方式显示实时状态。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FrontOfficeSection(
                title = "服务提醒",
                supporting = "SERVICE",
            ) {
                Text(
                    text = "服务提醒数据尚未接入",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FrontOfficeSection(
                title = "今日经营",
                supporting = "TODAY",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    FrontOfficeMetric("营业额", "—")
                    FrontOfficeMetric("订单数", "—")
                    FrontOfficeMetric("客单价", "—")
                }
            }
            Spacer(modifier = Modifier.height(CulinarySpacing.xl))
        }
    }
}

@Composable
internal fun FrontOfficeModuleRoute(
    title: String,
    supporting: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = CulinarySpacing.lg),
        )
        Text(
            text = supporting,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = CulinarySpacing.xs),
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = CulinarySpacing.md),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FrontOfficeSection(
    title: String,
    supporting: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = CulinarySpacing.lg),
        verticalArrangement = Arrangement.spacedBy(CulinarySpacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        content()
        HorizontalDivider(
            modifier = Modifier.padding(top = CulinarySpacing.md),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@Composable
private fun FrontOfficeMetric(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CulinarySpacing.xs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}
