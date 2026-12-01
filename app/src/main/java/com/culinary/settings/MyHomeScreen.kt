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
import coil3.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing

/**
 * 「我的」个人档案式首页。只呈现个人摘要与功能目录；
 * 个人档案、员工组织和内部通讯的业务页面在对应功能落地时接入。
 */
@Composable
internal fun MyHomeScreen(
    onOpenSoftwareSettings: () -> Unit,
    onOpenChat: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenOrganization: () -> Unit = {},
    onOpenWorkspace: () -> Unit = {},
    onOpenContacts: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenScheduleManagement: () -> Unit = {},
    identity: MyHomeIdentityUiState,
    isManagement: Boolean = identity.canManageWorkspace,
    onSignOut: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = CulinarySpacing.xl),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isManagement) "MY ACCOUNT  /  MANAGEMENT" else "MY ACCOUNT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    letterSpacing = 1.sp,
                )
            }
            Icon(
                imageVector = CulinaryIcons.Settings,
                contentDescription = "软件设置",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenSoftwareSettings)
                    .padding(2.dp),
            )
        }
        MyDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 头像使用账号资料中的图片地址；未设置头像时显示统一占位符。
            Box(
                modifier = Modifier
                    .size(if (isManagement) 88.dp else 112.dp)
                    .clip(RoundedCornerShape(8.dp))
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
                        modifier = Modifier.size(if (isManagement) 38.dp else 48.dp),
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
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = identity.roleNames,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = identity.workspaceName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = identity.accountStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
        MyDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ProfileMetric("入职时间", identity.joinedAt)
            ProfileMetric("当前岗位", identity.roleNames)
            ProfileMetric("账号状态", identity.accountStatus)
        }
        MyDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            if (isManagement) {
                Spacer(Modifier.height(CulinarySpacing.md))
                MySectionHeading("工作空间", "WORKSPACE")
                MyEntryRow(CulinaryIcons.Profile, "内部通讯", "私聊、工作群组与工作协作", onClick = onOpenChat)
                MyEntryRow(CulinaryIcons.Info, "工作通知", "公告、组织动态与事项提醒", onClick = onOpenNotifications)
                MyEntryRow(CulinaryIcons.History, "待处理事项", "待办指派、事项提交与审核", onClick = onOpenTasks)

                Spacer(Modifier.height(CulinarySpacing.md))
                MyDivider()
                Spacer(Modifier.height(CulinarySpacing.md))
                MySectionHeading("管理事务", "MANAGEMENT")
                MyEntryRow(CulinaryIcons.Profile, "员工与组织", "员工管理、组织门店与岗位权限", onClick = onOpenOrganization)
                MyEntryRow(
                    CulinaryIcons.History,
                    "排班管理",
                    "员工班次、工作周期与调班安排",
                    onClick = onOpenScheduleManagement,
                )
                MyEntryRow(CulinaryIcons.Timer, "考勤管理", "出勤记录、工时与异常情况", trailing = "即将开放")
                MyEntryRow(CulinaryIcons.Info, "请假与调班审批", "员工申请、审批与处理记录", trailing = "即将开放")
                MyEntryRow(CulinaryIcons.Profile, "工作空间", "当前组织、门店与工作空间切换", onClick = onOpenWorkspace)

                Spacer(Modifier.height(CulinarySpacing.md))
                MyDivider()
                Spacer(Modifier.height(CulinarySpacing.md))
                MySectionHeading("个人与系统", "PERSONAL & SYSTEM")
                MyEntryRow(CulinaryIcons.Archive, "个人档案", "个人资料、头像与账户信息", onClick = onOpenProfile)
                MyEntryRow(CulinaryIcons.Profile, "通讯录", "查找当前工作空间的员工联系人", onClick = onOpenContacts)
                MyEntryRow(CulinaryIcons.Settings, "软件设置", "偏好设置、数据管理、备份与恢复", onClick = onOpenSoftwareSettings)
                MyEntryRow(CulinaryIcons.Info, "关于 AVELOR", "版本信息与软件说明", onClick = onOpenSoftwareSettings)
                MyEntryRow(CulinaryIcons.Profile, "退出登录", "退出当前账号并清除本机登录凭据", onClick = onSignOut)
            } else {
                Spacer(Modifier.height(CulinarySpacing.lg))
                MySectionHeading("动态与消息", "ACTIVITY")
                MyEntryRow(CulinaryIcons.Profile, "内部通讯", "私聊、工作群组", onClick = onOpenChat)
                MyEntryRow(CulinaryIcons.Info, "工作通知", "公告、组织动态、事项提醒", onClick = onOpenNotifications)
                MyEntryRow(CulinaryIcons.History, "待处理事项", "待办指派、事项提交与审核", onClick = onOpenTasks)
                Spacer(Modifier.height(CulinarySpacing.sm))
                MyDivider()
                Spacer(Modifier.height(CulinarySpacing.md))
                MySectionHeading("个人与工作", "PERSONAL & ORGANIZATION")
                MyEntryRow(CulinaryIcons.Archive, "个人档案", "个人资料、头像与账户信息", onClick = onOpenProfile)
                MyEntryRow(CulinaryIcons.Profile, "员工与组织", "员工资料、组织门店与岗位权限", onClick = onOpenOrganization)
                MyEntryRow(CulinaryIcons.Profile, "工作空间", "当前组织、门店与工作空间切换", onClick = onOpenWorkspace)
                MyEntryRow(CulinaryIcons.Profile, "通讯录", "查找当前工作空间的员工联系人", onClick = onOpenContacts)
                Spacer(Modifier.height(CulinarySpacing.sm))
                MyDivider()
                Spacer(Modifier.height(CulinarySpacing.md))
                MySectionHeading("软件", "SYSTEM")
                MyEntryRow(CulinaryIcons.Settings, "软件设置", "偏好设置、数据管理、备份与恢复", onClick = onOpenSoftwareSettings)
                MyEntryRow(CulinaryIcons.Info, "关于 AVELOR", "版本信息与软件说明", onClick = onOpenSoftwareSettings)
                MyEntryRow(CulinaryIcons.Profile, "退出登录", "退出当前账号并清除本机登录凭据", onClick = onSignOut)
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
        }
    }
}

@Composable
private fun ProfileMetric(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun MySectionHeading(
    title: String,
    supporting: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            supporting,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MyEntryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    trailing: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(CulinarySpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
            } else if (onClick != null) {
                Icon(
                    imageVector = CulinaryIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        MyDivider()
    }
}

@Composable
private fun MyDivider() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}
