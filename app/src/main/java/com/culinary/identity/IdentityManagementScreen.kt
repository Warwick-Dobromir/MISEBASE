package com.culinary.identity

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.AccountId
import com.culinary.core.domain.model.AccountStatus
import com.culinary.core.domain.model.InvitationStatus
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.model.OrganizationStatus
import com.culinary.core.domain.model.RoleId
import com.culinary.core.domain.model.StoreStatus

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun IdentityProfileRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var cropUri by rememberSaveable { mutableStateOf<String?>(null) }
    var showImageSourceSheet by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<java.io.File?>(null) }
    val galleryPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            cropUri = uri?.toString()
        }
    val cameraPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val file = cameraFile
            if (saved && file != null) {
                cropUri =
                    androidx.core.content.FileProvider
                        .getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file,
                        ).toString()
            } else {
                file?.delete()
            }
            cameraFile = null
        }
    val selectedUri = cropUri?.let(android.net.Uri::parse)
    if (selectedUri != null) {
        AvatarCropScreen(
            uri = selectedUri,
            onCancel = { cropUri = null },
            onConfirm = { bitmap ->
                viewModel.uploadAvatar(bitmap)
                cropUri = null
            },
        )
    } else {
        IdentityProfileScreen(state, onBack, viewModel::saveProfile) { showImageSourceSheet = true }
        if (showImageSourceSheet) {
            androidx.compose.material3.ModalBottomSheet(onDismissRequest = { showImageSourceSheet = false }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text(
                        "拍摄照片",
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                showImageSourceSheet = false
                                runCatching {
                                    val directory = java.io.File(context.cacheDir, "camera_images").apply { mkdirs() }
                                    java.io.File.createTempFile("avatar_", ".jpg", directory)
                                }.onSuccess { file ->
                                    cameraFile = file
                                    val uri =
                                        androidx.core.content.FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file,
                                        )
                                    cameraPicker.launch(uri)
                                }
                            }.padding(vertical = 18.dp),
                    )
                    Text(
                        "从相册选择",
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                showImageSourceSheet = false
                                galleryPicker.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            }.padding(vertical = 18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun IdentityOrganizationRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IdentityOrganizationScreen(state, onBack, viewModel)
}

@Composable
fun IdentityWorkspaceRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IdentityWorkspaceScreen(state, onBack, viewModel)
}

@Composable
fun IdentityContactsRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IdentityContactsScreen(state, onBack)
}

@Composable
private fun IdentityProfileScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    onPickAvatar: () -> Unit,
) {
    val account = state.snapshot?.account
    var displayName by remember(account?.id, account?.displayName) { mutableStateOf(account?.displayName.orEmpty()) }
    IdentityPage("个人档案", "PERSONAL PROFILE", "个人资料与账户信息", state, onBack) {
        if (account == null) {
            Text(
                "正在读取账户资料",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(
                Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
            ) {
                Box(
                    Modifier
                        .size(
                            92.dp,
                        ).clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !state.busy, onClick = onPickAvatar),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!account.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = account.avatarUrl,
                            contentDescription = "点击更换头像",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            CulinaryIcons.Profile,
                            contentDescription = "点击设置头像",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        account.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    IdentityAction("更换头像", !state.busy, onPickAvatar)
                    Text(
                        "支持常见图片格式，系统会自动处理尺寸",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IdentitySectionTitle("个人资料", "PROFILE")
            IdentityField("显示名称", displayName, { displayName = it }, placeholder = "输入显示名称")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IdentityAction("保存资料", displayName.isNotBlank() && !state.busy) { onSave(displayName) }
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            IdentitySectionTitle("账户信息", "ACCOUNT DETAILS")
            IdentityInfoLine("登录邮箱", account.email ?: "未绑定")
            IdentityInfoLine("联系电话", account.phone ?: "未绑定")
            IdentityInfoLine("账户状态", if (account.status == AccountStatus.ACTIVE) "正常" else account.status.name)
            IdentityInfoLine("账户 ID", account.id.value)
        }
    }
}

@Composable
private fun IdentityOrganizationScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
    vm: IdentityManagementViewModel,
) {
    val snapshot = state.snapshot
    val orgId = snapshot?.session?.organizationId
    val current = snapshot?.organizations?.firstOrNull { it.id == orgId }
    var orgName by remember(current?.id, current?.name) { mutableStateOf(current?.name.orEmpty()) }
    var newOrg by remember { mutableStateOf("") }
    var firstStore by remember { mutableStateOf("") }
    var newStore by remember { mutableStateOf("") }
    IdentityAdminPage("组织与门店", "ORGANIZATION & STORES", onBack, current?.name ?: "组织管理", state) {
        if (snapshot ==
            null
        ) {
            Text(
                "正在读取组织资料",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            IdentitySectionTitle("当前组织", "ORGANIZATION")
            if (current != null) {
                Text(current.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
                IdentityInfoLine(
                    "组织状态",
                    when (current.status) {
                        OrganizationStatus.ACTIVE -> "正常"
                        OrganizationStatus.SUSPENDED -> "已停用"
                        OrganizationStatus.CLOSED -> "已关闭"
                    },
                )
                IdentityInfoLine("所属门店", snapshot.stores.count { it.organizationId == current.id }.toString() + " 家")
                IdentityField("组织名称", orgName, { orgName = it })
                IdentityAction(
                    "保存组织资料",
                    orgName.isNotBlank() && !state.busy,
                ) { vm.updateOrganization(current.id, orgName) }
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            IdentitySectionTitle("门店名录", "STORE DIRECTORY")
            snapshot.stores.filter { it.organizationId == orgId }.forEach { store ->
                var storeName by remember(store.id, store.name) { mutableStateOf(store.name) }
                Column(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                store.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                store.code,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 1.sp,
                            )
                        }
                        Text(
                            when (store.status) {
                                StoreStatus.ACTIVE -> "营业中"
                                StoreStatus.SUSPENDED -> "已停用"
                                StoreStatus.CLOSED -> "已关闭"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    IdentityField("门店名称", storeName, { storeName = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                        IdentityAction(
                            "保存",
                            storeName.isNotBlank() && !state.busy,
                        ) { vm.updateStore(store.id, storeName, store.status) }
                        if (store.status !=
                            StoreStatus.CLOSED
                        ) {
                            IdentityAction(
                                if (store.status ==
                                    StoreStatus.ACTIVE
                                ) {
                                    "停用门店"
                                } else {
                                    "恢复门店"
                                },
                                !state.busy,
                            ) {
                                vm.updateStore(
                                    store.id,
                                    storeName,
                                    if (store.status ==
                                        StoreStatus.ACTIVE
                                    ) {
                                        StoreStatus.SUSPENDED
                                    } else {
                                        StoreStatus.ACTIVE
                                    },
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            IdentityField("新增门店", newStore, { newStore = it }, "输入门店名称")
            IdentityAction("创建门店", newStore.isNotBlank() && orgId != null && !state.busy) {
                orgId?.let { vm.createStore(it, newStore) }
                newStore = ""
            }
            Spacer(Modifier.height(CulinarySpacing.xl))
            IdentitySectionTitle("创建组织", "NEW ORGANIZATION")
            IdentityField("组织名称", newOrg, { newOrg = it }, "输入组织名称")
            IdentityField("初始门店", firstStore, { firstStore = it }, "输入首家门店名称")
            IdentityAction("创建组织", newOrg.isNotBlank() && firstStore.isNotBlank() && !state.busy) {
                vm.createOrganization(newOrg, firstStore)
                newOrg = ""
                firstStore = ""
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            IdentitySectionTitle("其他组织", "OTHER ORGANIZATIONS")
            snapshot.organizations.filter { it.id != orgId }.forEach { IdentityInfoLine(it.name, it.status.name) }
        }
    }
}

@Composable
private fun IdentityWorkspaceScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
    vm: IdentityManagementViewModel,
) {
    val snapshot = state.snapshot
    IdentityPage("工作空间", "WORKSPACE", "选择当前组织与门店", state, onBack) {
        if (snapshot == null) {
            Text(
                "正在读取工作空间",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val currentOrg = snapshot.organizations.firstOrNull { it.id == snapshot.session.organizationId }
            val currentStore = snapshot.stores.firstOrNull { it.id == snapshot.session.storeId }
            IdentitySectionTitle("当前工作空间", "ACTIVE WORKSPACE")
            Text(
                currentOrg?.name ?: "尚未选择组织",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium,
            )
            Row(Modifier.padding(top = CulinarySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "门店",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(CulinarySpacing.sm))
                Text(
                    currentStore?.name ?: "尚未选择门店",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IdentityAction("刷新授权状态", !state.busy) { vm.refresh() }
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            IdentitySectionTitle("可用组织与门店", "AVAILABLE WORKSPACES")
            snapshot.organizations.filter { it.status == OrganizationStatus.ACTIVE }.forEach { org ->
                val stores = snapshot.stores.filter { it.organizationId == org.id && it.status == StoreStatus.ACTIVE }
                val selectedOrg = org.id == snapshot.session.organizationId
                Column(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = !state.busy,
                            ) { vm.switchWorkspace(org.id, stores.firstOrNull()?.id) }
                            .padding(vertical = CulinarySpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                org.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (selectedOrg) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            Text(
                                "组织",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selectedOrg &&
                            snapshot.session.storeId == null
                        ) {
                            Text("当前", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    stores.forEach { store ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = !state.busy,
                                ) { vm.switchWorkspace(org.id, store.id) }
                                .padding(
                                    start = CulinarySpacing.lg,
                                    top = CulinarySpacing.sm,
                                    bottom = CulinarySpacing.sm,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                store.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (store.id ==
                                    snapshot.session.storeId
                                ) {
                                    "当前门店"
                                } else {
                                    "切换"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color =
                                    if (store.id ==
                                        snapshot.session.storeId
                                    ) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val suspended = snapshot.stores.filter { it.status == StoreStatus.SUSPENDED }
            if (suspended.isNotEmpty()) {
                Spacer(Modifier.height(CulinarySpacing.md))
                IdentitySectionTitle("已停用门店", "UNAVAILABLE")
                suspended.forEach { store -> IdentityInfoLine(store.name, "不可切换") }
            }
        }
    }
}

@Composable
private fun IdentityContactsScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf<String?>(null) }
    val filtered =
        state.employees.filter { employee ->
            val account = employee.account
            query.isBlank() ||
                account.displayName.contains(query, true) ||
                account.email.orEmpty().contains(query, true) ||
                account.phone.orEmpty().contains(query, true)
        }
    val selected = state.employees.firstOrNull { it.account.id.value == selectedAccountId }
    IdentityPage("通讯录", "DIRECTORY", "当前工作空间内的员工联系人", state, onBack) {
        IdentityField("搜索联系人", query, { query = it }, "姓名、邮箱或电话")
        if (selected != null) {
            IdentityAction("返回联系人列表", true) { selectedAccountId = null }
            IdentitySectionTitle("联系人资料", "CONTACT")
            Text(
                selected.account.displayName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium,
            )
            IdentityInfoLine("邮箱", selected.account.email ?: "未提供")
            IdentityInfoLine("电话", selected.account.phone ?: "未提供")
            IdentityInfoLine("所属岗位", selected.roles.joinToString(" · ") { it.name }.ifBlank { "未分配" })
            IdentityInfoLine("成员状态", if (selected.membership.status == MembershipStatus.ACTIVE) "在职" else "已停用")
            IdentityInfoLine("账号 ID", selected.account.id.value)
        } else if (state.busy && state.employees.isEmpty()) {
            Text(
                "正在读取联系人",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (filtered.isEmpty()) {
            Text(
                if (query.isBlank()) "当前工作空间暂无联系人" else "没有找到匹配的联系人",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = CulinarySpacing.lg),
            )
        } else {
            filtered.forEach { employee ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { selectedAccountId = employee.account.id.value }
                        .padding(vertical = CulinarySpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            employee.account.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            employee.account.email ?: employee.account.phone ?: "未提供联系方式",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            employee.roles.joinToString(" · ") { it.name }.ifBlank { "未分配岗位" },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Icon(
                        CulinaryIcons.ChevronRight,
                        contentDescription = "查看联系人",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

private data class IdentityPermissionOption(
    val group: String,
    val code: String,
    val label: String,
)

private val IDENTITY_PERMISSION_OPTIONS =
    listOf(
        IdentityPermissionOption("组织与门店", "organization.manage", "管理组织"),
        IdentityPermissionOption("组织与门店", "store.manage", "管理门店"),
        IdentityPermissionOption("员工与岗位", "members.read", "查看员工"),
        IdentityPermissionOption("员工与岗位", "members.invite", "邀请员工"),
        IdentityPermissionOption("员工与岗位", "members.manage", "管理员工"),
        IdentityPermissionOption("员工与岗位", "roles.manage", "管理岗位权限"),
        IdentityPermissionOption("考勤与审批", "leave.approve", "审批请假申请"),
        IdentityPermissionOption("考勤与审批", "shift.approve", "审批调班申请"),
        IdentityPermissionOption("个人资料", "profile.manage", "管理个人资料"),
        IdentityPermissionOption("内部通讯", "chat.read", "查看内部通讯"),
        IdentityPermissionOption("内部通讯", "chat.send", "发送内部消息"),
        IdentityPermissionOption("库存", "inventory.read", "查看库存"),
        IdentityPermissionOption("库存", "inventory.write", "管理库存"),
        IdentityPermissionOption("厨房", "kitchen.read", "查看厨房资料"),
        IdentityPermissionOption("厨房", "kitchen.write", "编辑厨房资料"),
        IdentityPermissionOption("前厅", "frontoffice.read", "查看前厅"),
        IdentityPermissionOption("前厅", "frontoffice.write", "管理前厅"),
    )

@Composable
private fun IdentityPermissionPicker(
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    IDENTITY_PERMISSION_OPTIONS.groupBy { it.group }.forEach { (group, options) ->
        Text(
            group,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = CulinarySpacing.md, bottom = CulinarySpacing.xs),
        )
        options.forEach { option ->
            val active = option.code in selected
            Row(
                Modifier.fillMaxWidth().clickable { onToggle(option.code) }.padding(vertical = CulinarySpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (active) "✓" else "·",
                    modifier = Modifier.width(28.dp),
                    color =
                            if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                )
                Column(Modifier.weight(1f)) {
                    Text(option.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        option.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun IdentitySectionNavigation(
    items: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md)) {
        items.forEach { item ->
            Column(
                Modifier.weight(1f).clickable { onSelect(item) }.padding(vertical = CulinarySpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    item,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected == item) FontWeight.SemiBold else FontWeight.Normal,
                    color =
                        if (selected ==
                            item
                        ) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
                Spacer(Modifier.height(CulinarySpacing.xs))
                HorizontalDivider(
                    color =
                        if (selected ==
                            item
                        ) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    thickness = if (selected == item) 2.dp else 1.dp,
                )
            }
        }
    }
}

@Composable
private fun IdentityPage(
    title: String,
    eyebrow: String,
    supporting: String,
    state: IdentityManagementState,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.md),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = CulinarySpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                CulinaryIcons.Back,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Text(
                "我的",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = CulinarySpacing.xs),
            )
        }
        Text(eyebrow, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            supporting,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(
            Modifier.padding(vertical = CulinarySpacing.md),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        content()
        if (state.busy) {
            Spacer(Modifier.height(CulinarySpacing.md))
            CircularProgressIndicator(
                Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        state.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = CulinarySpacing.md),
            )
        }
        Spacer(Modifier.height(CulinarySpacing.xl))
    }
}

@Composable
private fun IdentitySectionTitle(
    title: String,
    supporting: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        Text(
            supporting,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IdentityField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
) {
    Column(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty() &&
                        placeholder.isNotEmpty()
                    ) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun IdentityInfoLine(
    label: String,
    value: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(0.8f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(1.2f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun IdentityAction(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Text(
        text,
        modifier =
            Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = CulinarySpacing.xs, vertical = CulinarySpacing.md),
        style = MaterialTheme.typography.labelLarge,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
fun IdentityEmployeesRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IdentityEmployeesScreen(state, onBack, viewModel)
}

@Composable
fun IdentityRolesRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IdentityRolesScreen(state, onBack, viewModel)
}

@Composable
private fun IdentityEmployeesScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
    vm: IdentityManagementViewModel,
) {
    val snapshot = state.snapshot
    var filter by rememberSaveable { mutableStateOf("全部") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var inviteAddress by rememberSaveable { mutableStateOf("") }
    var selectedRoles by remember { mutableStateOf(emptySet<RoleId>()) }
    var accountId by rememberSaveable { mutableStateOf("") }
    val employees =
        state.employees.filter {
            filter == "全部" ||
                (filter == "在职" && it.membership.status == MembershipStatus.ACTIVE) ||
                (filter == "已停用" && it.membership.status == MembershipStatus.SUSPENDED)
        }
    IdentityAdminPage("员工管理", "STAFF MANAGEMENT", onBack, "员工名册", state) {
        if (snapshot == null) {
            Text(
                "正在读取员工资料",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            IdentitySectionTitle("人员概况", "STAFF OVERVIEW")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IdentityMetric(
                    "在职员工",
                    state.employees.count { it.membership.status == MembershipStatus.ACTIVE }.toString() + " 人",
                )
                IdentityMetric(
                    "待接受邀请",
                    state.invitations.count { it.status == InvitationStatus.PENDING }.toString() + " 项",
                )
                IdentityMetric(
                    "已停用",
                    state.employees.count { it.membership.status == MembershipStatus.SUSPENDED }.toString() + " 人",
                )
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            IdentitySectionTitle("员工名册", "STAFF ROSTER")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                listOf("全部", "在职", "已停用").forEach { option ->
                    Text(
                        option,
                        modifier = Modifier.clickable { filter = option }.padding(vertical = CulinarySpacing.sm),
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            if (filter ==
                                option
                            ) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
            employees.forEach { employee ->
                val membership = employee.membership
                val isExpanded = expanded == membership.id.value
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { expanded = if (isExpanded) null else membership.id.value }
                        .padding(vertical = CulinarySpacing.md),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                employee.account.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                employee.roles.joinToString(" · ") { it.name }.ifBlank { "未分配岗位" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            if (membership.status == MembershipStatus.ACTIVE) "在职" else "已停用",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    if (isExpanded) {
                        IdentityInfoLine("登录邮箱", employee.account.email ?: "未绑定")
                        IdentityInfoLine("联系电话", employee.account.phone ?: "未绑定")
                        IdentityInfoLine("账户 ID", employee.account.id.value)
                        if (membership.status == MembershipStatus.ACTIVE) {
                            Text(
                                "岗位分配",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(top = CulinarySpacing.md),
                            )
                            state.roles.filter { it.role.code != "OWNER" }.forEach { role ->
                                val assigned = employee.roles.any { it.id == role.role.id }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !state.busy) {
                                            val ids = employee.roles.map { it.id }.toSet()
                                            vm.assignRoles(
                                                membership.id,
                                                if (assigned) {
                                                    ids - role.role.id
                                                } else {
                                                    ids +
                                                        role.role.id
                                                },
                                            )
                                        }.padding(vertical = CulinarySpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (assigned) "✓" else "＋",
                                        modifier = Modifier.width(28.dp),
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    Text(role.role.name, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        IdentityAction(
                            if (membership.status ==
                                MembershipStatus.ACTIVE
                            ) {
                                "停用员工"
                            } else {
                                "恢复员工"
                            },
                            !state.busy,
                        ) {
                            vm.setEmployeeStatus(membership.id, membership.status != MembershipStatus.ACTIVE)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Spacer(Modifier.height(CulinarySpacing.xl))
            IdentitySectionTitle("员工邀请", "STAFF INVITATIONS")
            IdentityField("员工邮箱或邀请地址", inviteAddress, { inviteAddress = it }, "name@example.com")
            Text(
                "选择初始岗位",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.roles.forEach { role ->
                val selected = role.role.id in selectedRoles
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedRoles =
                                if (selected) selectedRoles - role.role.id else selectedRoles + role.role.id
                        }.padding(vertical = CulinarySpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (selected) "✓" else "＋",
                        modifier = Modifier.width(28.dp),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(role.role.name, style = MaterialTheme.typography.bodyMedium)
                }
            }
            IdentityAction("发送邀请（7 天有效）", inviteAddress.isNotBlank() && selectedRoles.isNotEmpty() && !state.busy) {
                vm.invite(inviteAddress, snapshot.session.storeId, selectedRoles)
                inviteAddress = ""
                selectedRoles = emptySet()
            }
            state.invitations.forEach { invitation ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(invitation.inviteeAddress, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            invitation.status.name + " · 到期 " +
                                java.text
                                    .SimpleDateFormat(
                                        "yyyy.MM.dd",
                                        java.util.Locale.getDefault(),
                                    ).format(java.util.Date(invitation.expiresAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (invitation.status ==
                        InvitationStatus.PENDING
                    ) {
                        IdentityAction("撤销", !state.busy) { vm.revokeInvitation(invitation.id) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Spacer(Modifier.height(CulinarySpacing.xl))
            IdentitySectionTitle("跨门店添加", "STORE MEMBERSHIP")
            IdentityField("已有员工账号 ID", accountId, { accountId = it }, "输入账户 ID")
            snapshot.stores
                .filter {
                    it.organizationId == snapshot.session.organizationId &&
                        it.id != snapshot.session.storeId &&
                        it.status == StoreStatus.ACTIVE
                }.forEach { store ->
                    IdentityAction("加入 " + store.name, accountId.isNotBlank() && !state.busy) {
                        runCatching { AccountId(accountId.trim()) }.getOrNull()?.let {
                            vm.addEmployeeToStore(it, store.id, selectedRoles)
                            accountId =
                                ""
                        }
                    }
                }
        }
    }
}

@Composable
private fun IdentityRolesScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
    vm: IdentityManagementViewModel,
) {
    val snapshot = state.snapshot
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var newPermissions by remember { mutableStateOf(setOf("members.read")) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var edits by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    IdentityAdminPage("岗位与权限", "ROLES & PERMISSIONS", onBack, "岗位目录", state) {
        if (snapshot == null) {
            Text(
                "正在读取岗位资料",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            IdentitySectionTitle("岗位概况", "ROLE OVERVIEW")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IdentityMetric("岗位总数", state.roles.size.toString() + " 个")
                IdentityMetric("系统内置", state.roles.count { it.role.code == "OWNER" }.toString() + " 个")
                IdentityMetric("自定义岗位", state.roles.count { it.role.code != "OWNER" }.toString() + " 个")
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            IdentitySectionTitle("岗位目录", "ROLE DIRECTORY")
            state.roles.forEach { definition ->
                val role = definition.role
                val isExpanded = expanded == role.id.value
                val permissions = edits[role.id.value] ?: definition.permissionCodes
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { expanded = if (isExpanded) null else role.id.value }
                        .padding(vertical = CulinarySpacing.md),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                role.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                role.code + "　/　" + if (role.storeId == null) "组织级岗位" else "门店级岗位",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 0.6.sp,
                            )
                        }
                        Text(
                            if (role.code == "OWNER") {
                                "系统内置"
                            } else if (role.active) {
                                "可用"
                            } else {
                                "已停用"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    if (isExpanded) {
                        Spacer(Modifier.height(CulinarySpacing.sm))
                        if (role.code == "OWNER") {
                            Text(
                                "系统内置岗位不可修改。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            IdentityPermissionPicker(permissions) { permission ->
                                edits =
                                    edits +
                                    (
                                        role.id.value to
                                            if (permission in
                                                permissions
                                            ) {
                                                permissions - permission
                                            } else {
                                                permissions + permission
                                            }
                                    )
                            }
                            IdentityAction("保存权限配置", !state.busy) { vm.updateRolePermissions(role.id, permissions) }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Spacer(Modifier.height(CulinarySpacing.xl))
            IdentitySectionTitle("创建自定义岗位", "CREATE ROLE")
            IdentityField("岗位代码", code, {
                code =
                    it.uppercase().filter { c ->
                        c.isLetterOrDigit() || c == '_'
                    }
            }, "例如 CHEF")
            IdentityField("岗位名称", name, { name = it }, "输入岗位名称")
            Text(
                "选择权限",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IdentityPermissionPicker(newPermissions) { permission ->
                newPermissions =
                    if (permission in newPermissions) newPermissions - permission else newPermissions + permission
            }
            IdentityAction(
                "创建岗位",
                code.length >= 2 && name.isNotBlank() && newPermissions.isNotEmpty() && !state.busy,
            ) {
                vm.createRole(code, name, newPermissions, snapshot.session.storeId)
                code = ""
                name = ""
                newPermissions = setOf("members.read")
            }
        }
    }
}

@Composable
private fun IdentityAdminPage(
    title: String,
    englishTitle: String,
    onBack: () -> Unit,
    trailing: String,
    state: IdentityManagementState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val burgundy = MaterialTheme.colorScheme.secondary
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(
                rememberScrollState(),
            ).padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                CulinaryIcons.Back,
                contentDescription = "返回",
                tint = burgundy,
                modifier = Modifier.clickable(onClick = onBack).padding(end = 16.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    englishTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 1.2.sp,
                )
            }
            Text(trailing, style = MaterialTheme.typography.bodyMedium, color = burgundy)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(CulinarySpacing.lg))
        content()
        if (state.busy) {
            Spacer(Modifier.height(CulinarySpacing.md))
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = burgundy)
        }
        state.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = burgundy,
                modifier = Modifier.padding(top = CulinarySpacing.md),
            )
        }
        Spacer(Modifier.height(CulinarySpacing.xl))
    }
}

@Composable
private fun IdentityMetric(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}
