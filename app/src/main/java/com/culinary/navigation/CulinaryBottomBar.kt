package com.culinary.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.frontoffice.FrontOfficeDestination

private val BarHeight: Dp = 68.dp

private data class BottomBarEntry(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
)

/**
 * 两个工作区共用固定五项底栏。
 * 后厨：首页 / 厨房 / 扫码 / 库存 / 我的。
 * 前厅：营业 / 桌台 / 订单 / 服务 / 我的。
 * 第五项“我的”在两个工作区中始终指向同一入口。
 */
@Composable
fun CulinaryBottomBar(
    currentRoute: String?,
    frontOfficeWorkspace: Boolean,
    onSelect: (String) -> Unit,
) {
    val entries =
        if (frontOfficeWorkspace) {
            FrontOfficeDestination.entries.map { destination ->
                BottomBarEntry(
                    route = destination.route,
                    label = destination.label,
                    icon = destination.icon,
                    selected = currentRoute == destination.route,
                )
            } +
                BottomBarEntry(
                    route = SETTINGS_ROUTE,
                    label = "我的",
                    icon = CulinaryIcons.Profile,
                    selected = currentRoute == SETTINGS_ROUTE,
                )
        } else {
            CulinaryDestination.entries.map { destination ->
                BottomBarEntry(
                    route = destination.route,
                    label = stringResource(destination.labelRes),
                    icon = destination.icon,
                    selected = destination.matches(currentRoute),
                )
            }
        }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding(),
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(BarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entries.forEach { entry ->
                BottomBarItem(
                    entry = entry,
                    onClick = { onSelect(entry.route) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    entry: BottomBarEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor =
        if (entry.selected) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .selectable(
                    selected = entry.selected,
                    role = Role.Tab,
                    onClick = onClick,
                ).padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = contentColor,
        )
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(top = 4.dp),
        )
        Box(
            modifier =
                Modifier
                    .padding(top = 4.dp)
                    .width(16.dp)
                    .height(2.dp)
                    .background(
                        if (entry.selected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            Color.Transparent
                        },
                    ),
        )
    }
}
