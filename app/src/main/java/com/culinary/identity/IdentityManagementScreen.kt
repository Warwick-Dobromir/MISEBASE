package com.culinary.identity

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.culinary.core.domain.model.*
import com.culinary.core.designsystem.theme.CulinarySpacing

@Composable
fun IdentityManagementRoute(
    onBack: () -> Unit,
    viewModel: IdentityManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IdentityManagementScreen(state, onBack, viewModel)
}

@Composable
private fun IdentityManagementScreen(
    state: IdentityManagementState,
    onBack: () -> Unit,
    vm: IdentityManagementViewModel,
) {
    val snapshot = state.snapshot
    var displayName by remember(snapshot?.account?.displayName) { mutableStateOf(snapshot?.account?.displayName.orEmpty()) }
    var orgName by remember(snapshot?.session?.organizationId) {
        mutableStateOf(snapshot?.session?.organizationId?.let { id -> snapshot.organizations.firstOrNull { it.id == id }?.name }.orEmpty())
    }
    var newOrgName by remember { mutableStateOf("") }
    var newOrgStore by remember { mutableStateOf("") }
    var newStoreName by remember { mutableStateOf("") }
    var inviteAddress by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf("") }
    var roleCode by remember { mutableStateOf("") }
    var roleName by remember { mutableStateOf("") }
    var rolePermissions by remember { mutableStateOf("members.read,members.invite") }
    var selectedRoleIds by remember { mutableStateOf(emptySet<RoleId>()) }
    var showProfile by remember { mutableStateOf(true) }
    var showOrganizations by remember { mutableStateOf(true) }
    var showEmployees by remember { mutableStateOf(true) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        vm.uploadAvatar(uri)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("返回我的") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::refresh, enabled = !state.busy) { Text("刷新权限") }
        }
        Text("账户与工作空间", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("ACCOUNT & WORKSPACE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(vertical = 14.dp))

        SectionToggle("个人资料", showProfile) { showProfile = !showProfile }
        if (showProfile && snapshot != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                AsyncImage(
                    model = snapshot.account.avatarUrl,
                    contentDescription = "个人头像",
                    modifier = Modifier.size(76.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(snapshot.account.email ?: "未设置邮箱", style = MaterialTheme.typography.bodyMedium)
                    Text(snapshot.account.phone ?: "未设置手机号", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { imagePicker.launch("image/*") }) { Text("更换头像") }
                }
            }
            OutlinedTextField(displayName, { displayName = it }, Modifier.fillMaxWidth(), label = { Text("显示姓名") }, singleLine = true)
            TextButton(onClick = { vm.saveProfile(displayName) }, enabled = displayName.isNotBlank() && !state.busy) { Text("保存个人资料") }
            Text("账号 ID：${snapshot.account.id.value}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        SectionToggle("组织与门店", showOrganizations) { showOrganizations = !showOrganizations }
        if (showOrganizations && snapshot != null) {
            Text("当前组织与门店", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            snapshot.organizations.forEach { org ->
                val active = org.id == snapshot.session.organizationId
                Column(Modifier.fillMaxWidth().clickable {
                    val firstStore = snapshot.stores.firstOrNull { it.organizationId == org.id && it.status == StoreStatus.ACTIVE }
                    vm.switchWorkspace(org.id, firstStore?.id)
                }.padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(org.name, Modifier.weight(1f), fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                        if (active) Text("当前组织", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelSmall)
                    }
                    snapshot.stores.filter { it.organizationId == org.id && it.status != StoreStatus.CLOSED }.forEach { store ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.switchWorkspace(org.id, store.id) }.padding(start = 18.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("—  ${store.name}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (store.id == snapshot.session.storeId) Text("当前门店", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Text("组织资料", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            OutlinedTextField(orgName, { orgName = it }, Modifier.fillMaxWidth(), label = { Text("当前组织名称") }, singleLine = true)
            TextButton(onClick = {
                snapshot.session.organizationId?.let { vm.updateOrganization(it, orgName) }
            }, enabled = orgName.isNotBlank() && !state.busy) { Text("保存组织名称") }
            Text("创建组织", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(newOrgName, { newOrgName = it }, Modifier.fillMaxWidth(), label = { Text("新组织名称") }, singleLine = true)
            OutlinedTextField(newOrgStore, { newOrgStore = it }, Modifier.fillMaxWidth(), label = { Text("初始门店名称") }, singleLine = true)
            TextButton(onClick = { vm.createOrganization(newOrgName, newOrgStore); newOrgName = ""; newOrgStore = "" },
                enabled = newOrgName.isNotBlank() && newOrgStore.isNotBlank() && !state.busy) { Text("创建组织") }

            Text("当前组织门店", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
            OutlinedTextField(newStoreName, { newStoreName = it }, Modifier.fillMaxWidth(), label = { Text("新门店名称") }, singleLine = true)
            TextButton(onClick = {
                snapshot.session.organizationId?.let { vm.createStore(it, newStoreName) }
                newStoreName = ""
            }, enabled = newStoreName.isNotBlank() && !state.busy) { Text("新增门店") }
            snapshot.stores.filter { it.organizationId == snapshot.session.organizationId }.forEach { store ->
                var name by remember(store.id, store.name) { mutableStateOf(store.name) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f), label = { Text(store.code) }, singleLine = true)
                    TextButton(onClick = { vm.updateStore(store.id, name, store.status) }, enabled = name.isNotBlank() && !state.busy) { Text("保存") }
                    TextButton(onClick = {
                        vm.updateStore(store.id, name, if (store.status == StoreStatus.ACTIVE) StoreStatus.SUSPENDED else StoreStatus.ACTIVE)
                    }, enabled = !state.busy) { Text(if (store.status == StoreStatus.ACTIVE) "停用" else "恢复") }
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        SectionToggle("员工、邀请与岗位", showEmployees) { showEmployees = !showEmployees }
        if (showEmployees && snapshot != null) {
            Text("邀请员工", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(inviteAddress, { inviteAddress = it }, Modifier.fillMaxWidth(), label = { Text("员工邮箱或邀请地址") }, singleLine = true)
            Text("分配岗位", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.roles.forEach { role ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = role.role.id in selectedRoleIds, onCheckedChange = {
                        selectedRoleIds = if (it) selectedRoleIds + role.role.id else selectedRoleIds - role.role.id
                    })
                    Text(role.role.name)
                    if (role.role.code == "OWNER") Text("内置", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { vm.invite(inviteAddress, snapshot.session.storeId, selectedRoleIds); inviteAddress = "" },
                enabled = inviteAddress.isNotBlank() && !state.busy) { Text("发送邀请（7 天有效）") }

            Text("员工列表", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            state.employees.forEach { employee ->
                val membership = employee.membership
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(employee.account.displayName, fontWeight = FontWeight.Medium)
                            Text(employee.account.email ?: employee.account.id.value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(employee.roles.joinToString(" · ") { it.name }, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { vm.setEmployeeStatus(membership.id, membership.status != MembershipStatus.ACTIVE) }) {
                            Text(if (membership.status == MembershipStatus.ACTIVE) "停用" else "恢复")
                        }
                    }
                    if (state.roles.isNotEmpty() && membership.status == MembershipStatus.ACTIVE) {
                        Text("分配岗位", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.roles.filter { it.role.code != "OWNER" }.forEach { role ->
                                val assigned = employee.roles.any { it.id == role.role.id }
                                TextButton(onClick = {
                                    val ids = employee.roles.map { it.id }.toSet()
                                    vm.assignRoles(membership.id, if (assigned) ids - role.role.id else ids + role.role.id)
                                }) { Text((if (assigned) "✓ " else "") + role.role.name) }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            Text("将现有员工加入其他门店", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            OutlinedTextField(accountId, { accountId = it }, Modifier.fillMaxWidth(), label = { Text("员工账号 ID") }, singleLine = true)
            snapshot.stores.filter { it.organizationId == snapshot.session.organizationId && it.id != snapshot.session.storeId && it.status == StoreStatus.ACTIVE }.forEach { targetStore ->
                TextButton(onClick = {
                    runCatching { AccountId(accountId.trim()) }.getOrNull()?.let {
                        vm.addEmployeeToStore(it, targetStore.id, selectedRoleIds)
                        accountId = ""
                    }
                }, enabled = accountId.isNotBlank() && !state.busy) { Text("加入 ${targetStore.name}") }
            }

            Text("待处理邀请", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            state.invitations.forEach { invitation ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(invitation.inviteeAddress)
                        Text("${invitation.status} · 到期 ${java.text.SimpleDateFormat("yyyy.MM.dd", java.util.Locale.getDefault()).format(java.util.Date(invitation.expiresAt))}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (invitation.status == InvitationStatus.PENDING) {
                        TextButton(onClick = { vm.revokeInvitation(invitation.id) }) { Text("撤销") }
                    }
                }
            }

            Text("创建自定义岗位", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            OutlinedTextField(roleCode, { roleCode = it }, Modifier.fillMaxWidth(), label = { Text("岗位代码（英文）") }, singleLine = true)
            OutlinedTextField(roleName, { roleName = it }, Modifier.fillMaxWidth(), label = { Text("岗位名称") }, singleLine = true)
            OutlinedTextField(rolePermissions, { rolePermissions = it }, Modifier.fillMaxWidth(), label = { Text("权限代码，以逗号分隔") })
            TextButton(onClick = {
                vm.createRole(roleCode, roleName, rolePermissions.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet(), snapshot.session.storeId)
                roleCode = ""; roleName = ""
            }, enabled = roleCode.isNotBlank() && roleName.isNotBlank() && !state.busy) { Text("创建岗位") }
            state.roles.forEach { role ->
                if (role.role.code != "OWNER") {
                    var permissions by remember(role.role.id, role.permissionCodes) {
                        mutableStateOf(role.permissionCodes.joinToString(","))
                    }
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(role.role.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        OutlinedTextField(
                            permissions,
                            { permissions = it },
                            Modifier.fillMaxWidth(),
                            label = { Text("权限代码，以逗号分隔") },
                        )
                        TextButton(onClick = {
                            vm.updateRolePermissions(
                                role.role.id,
                                permissions.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet(),
                            )
                        }, enabled = !state.busy) { Text("保存岗位权限") }
                    }
                }
            }
        }

        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }
        state.message?.let {
            Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun SectionToggle(title: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(if (expanded) "收起 −" else "展开 +", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
