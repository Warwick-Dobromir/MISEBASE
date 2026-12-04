package com.culinary.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing

/**
 * 「我的」主页。
 *
 * 管理人员布局以 DESIGN-REFERENCE/Screenshot_2026_1201_114558.jpg 为基准：
 * 身份档案、个人信息、工作空间、管理事务、个人与系统。
 * 所有身份数据来自统一账户快照；入口按当前工作空间权限呈现。
 */
@Composable
internal fun MyHomeScreen(
    onOpenSoftwareSettings: () -> Unit,
    onOpenChat: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenOrganization: () -> Unit = {},
    onOpenEmployees: () -> Unit = onOpenOrganization,
    onOpenRoles: () -> Unit = onOpenOrganization,
    onOpenWorkspace: () -> Unit = {},
    onOpenContacts: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenLeaveShiftApprovals: () -> Unit = {},
    onOpenScheduleManagement: () -> Unit = {},
    identity: MyHomeIdentityUiState,
    isManagement: Boolean = identity.canManageWorkspace,
    onSignOut: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = CulinarySpacing.xl),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isManagement) "MY ACCOUNT   /   MANAGEMENT" else "MY ACCOUNT",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    letterSpacing = 0.7.dp.value.sp,
                )
            }
            Icon(
                imageVector = CulinaryIcons.Settings,
                contentDescription = "软件设置",
                tint = MaterialTheme.colorScheme.secondary,
                modifier =
                    Modifier
                        .size(27.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSoftwareSettings)
                        .padding(2.dp),
            )
        }
        MyDivider()

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(112.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onOpenProfile),
                contentAlignment = Alignment.Center,
            ) {
                if (!identity.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = identity.avatarUrl,
                        contentDescription = "个人头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = CulinaryIcons.Profile,
                        contentDescription = "个人头像",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(46.dp),
                    )
                }
            }
            Spacer(Modifier.width(CulinarySpacing.md))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = identity.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = identity.roleNames,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = identity.workspaceName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = identity.accountStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
        MyDivider()

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CulinarySpacing.pageHorizontal)
                    .padding(vertical = CulinarySpacing.lg),
        ) {
            Text(
                text = "PERSONAL INFORMATION",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                letterSpacing = 0.5.dp.value.sp,
            )
            Spacer(Modifier.height(CulinarySpacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.sm),
            ) {
                ProfileMetric(Modifier.weight(1f), "入职时间", identity.joinedAt, "JOINED")
                ProfileMetric(Modifier.weight(1f), "当前岗位", identity.roleNames, "POSITION")
                ProfileMetric(Modifier.weight(1f), "工作状态", identity.accountStatus, "STATUS")
            }
        }
        MyDivider()

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            Spacer(Modifier.height(CulinarySpacing.lg))
            MySectionHeading("WORKSPACE", "工作空间")
            MyWorkspaceRow(CulinaryIcons.Profile, "内部通讯", "MESSAGES", onOpenChat)
            MyWorkspaceRow(CulinaryIcons.Info, "工作通知", "NOTIFICATIONS", onOpenNotifications)
            MyWorkspaceRow(CulinaryIcons.History, "待审批事项", "PENDING APPROVALS", onOpenTasks)
            if (!isManagement) {
                MyWorkspaceRow(
                    CulinaryIcons.Info,
                    "请假与调班申请",
                    "LEAVE & SHIFT REQUESTS",
                    onOpenLeaveShiftApprovals,
                )
            }

            if (isManagement) {
                Spacer(Modifier.height(CulinarySpacing.md))
                MyDivider()
                Spacer(Modifier.height(CulinarySpacing.md))
                MySectionHeading("MANAGEMENT", "管理事务")
                MyCatalogRow("员工管理", "STAFF MANAGEMENT", onOpenEmployees, alignToWorkspaceIcon = true)
                MyCatalogRow("排班管理", "SCHEDULING", onOpenScheduleManagement, alignToWorkspaceIcon = true)
                MyCatalogRow("考勤管理", "ATTENDANCE", null, unavailable = true, alignToWorkspaceIcon = true)
                MyCatalogRow(
                    "请假与调班审批",
                    "LEAVE & SHIFT APPROVALS",
                    onOpenLeaveShiftApprovals,
                    alignToWorkspaceIcon = true,
                )
                MyCatalogRow("组织与门店", "ORGANIZATION", onOpenOrganization, alignToWorkspaceIcon = true)
                MyCatalogRow("岗位与权限", "ROLES & PERMISSIONS", onOpenRoles, alignToWorkspaceIcon = true)
            }

            Spacer(Modifier.height(CulinarySpacing.md))
            MyDivider()
            Spacer(Modifier.height(CulinarySpacing.md))
            MySectionHeading("PERSONAL & SYSTEM", null)
            MyCatalogRow("个人档案", "MY PROFILE", onOpenProfile, alignToWorkspaceIcon = true)
            MyCatalogRow("通讯录", "DIRECTORY", onOpenContacts, alignToWorkspaceIcon = true)
            MyCatalogRow("工作空间", "WORKSPACE", onOpenWorkspace, alignToWorkspaceIcon = true)
            MyCatalogRow("软件设置", "PREFERENCES", onOpenSoftwareSettings, alignToWorkspaceIcon = true)
            MyCatalogRow("关于 AVELOR", "ABOUT AVELOR", onOpenSoftwareSettings, alignToWorkspaceIcon = true)
            Spacer(Modifier.height(CulinarySpacing.lg))
        }
    }
}

@Composable
private fun ProfileMetric(
    modifier: Modifier,
    label: String,
    value: String,
    english: String,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = english,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.3.dp.value.sp,
        )
    }
}

@Composable
private fun MySectionHeading(
    title: String,
    chinese: String?,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.dp.value.sp,
        )
        if (chinese != null) {
            Text(
                text = "/",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = chinese,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp),
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun MyWorkspaceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    english: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = CulinarySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(CulinarySpacing.sm))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = english,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = CulinaryIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun MyCatalogRow(
    title: String,
    english: String,
    onClick: (() -> Unit)?,
    unavailable: Boolean = false,
    alignToWorkspaceIcon: Boolean = false,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = CulinarySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!alignToWorkspaceIcon) {
            Spacer(Modifier.size(21.dp))
            Spacer(Modifier.width(CulinarySpacing.sm))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = english,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (unavailable) {
            Text(
                text = "即将开放",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (onClick != null) {
            Icon(
                imageVector = CulinaryIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MyDivider() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}
