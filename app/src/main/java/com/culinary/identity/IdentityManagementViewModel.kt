package com.culinary.identity

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.*
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class IdentityManagementState(
    val snapshot: IdentitySnapshot? = null,
    val employees: List<EmployeeDirectoryEntry> = emptyList(),
    val invitations: List<EmployeeInvitation> = emptyList(),
    val roles: List<RoleDefinition> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class IdentityManagementViewModel @Inject constructor(
    private val repository: IdentityRepository,
    private val coordinator: IdentitySessionCoordinator,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(IdentityManagementState())
    val state: StateFlow<IdentityManagementState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeActiveSnapshot().collect { snapshot ->
                _state.value = _state.value.copy(snapshot = snapshot)
                if (snapshot != null) reloadLists(snapshot)
            }
        }
    }

    fun saveProfile(name: String) {
        val current = _state.value.snapshot
        if (current == null) {
            fail("账户资料尚未加载，请稍后重试。")
            return
        }
        runAction {
            coordinator.updateProfile(name.trim(), current.account.avatarUrl)
        }
    }

    fun uploadAvatar(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val result = runCatching {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法读取所选图片")
                val ext = when (mime.substringAfter('/').lowercase()) {
                    "png" -> "png"
                    "webp" -> "webp"
                    else -> "jpg"
                }
                coordinator.uploadAvatar(ext, mime, bytes)
            }.getOrElse { _state.value = _state.value.copy(message = it.message ?: "头像读取失败"); return@launch }
            when (result) {
                is Outcome.Success -> {
                    val current = _state.value.snapshot ?: return@launch
                    complete(coordinator.updateProfile(current.account.displayName, result.value))
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun createOrganization(name: String, initialStore: String) = runAction {
        coordinator.createOrganization(name.trim(), initialStore.trim())
    }

    fun updateOrganization(id: OrganizationId, name: String) = runAction {
        coordinator.updateOrganization(id, name.trim())
    }

    fun createStore(orgId: OrganizationId, name: String) = runAction {
        coordinator.createStore(orgId, name.trim())
    }

    fun updateStore(id: StoreId, name: String, status: StoreStatus) = runAction {
        coordinator.updateStore(id, name.trim(), status)
    }

    fun switchWorkspace(orgId: OrganizationId, storeId: StoreId?) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            val selected = coordinator.selectWorkspace(orgId.value, storeId?.value)
            if (!selected) {
                fail("当前账号没有该工作空间的有效成员关系。")
                return@launch
            }
            complete(coordinator.refreshAuthorization())
        }
    }

    fun refresh() {
        viewModelScope.launch { complete(coordinator.refreshAuthorization()) }
    }

    fun invite(address: String, storeId: StoreId?, roleIds: Set<RoleId>) {
        val snapshot = _state.value.snapshot ?: return
        val orgId = snapshot.session.organizationId ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            val result = coordinator.createInvitation(
                orgId, storeId, address.trim(), roleIds,
                System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000,
            )
            when (result) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(busy = false, message = "邀请已创建")
                    reloadLists(snapshot)
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun revokeInvitation(id: InvitationId) {
        viewModelScope.launch {
            when (val result = coordinator.revokeInvitation(id)) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = "邀请已撤销")
                    _state.value.snapshot?.let { reloadLists(it) }
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun addEmployeeToStore(accountId: AccountId, storeId: StoreId, roleIds: Set<RoleId>) {
        val orgId = _state.value.snapshot?.session?.organizationId ?: return
        viewModelScope.launch {
            when (val result = coordinator.addEmployeeToStore(orgId, storeId, accountId, roleIds)) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = "员工已加入门店")
                    _state.value.snapshot?.let { reloadLists(it) }
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun setEmployeeStatus(membershipId: MembershipId, active: Boolean) {
        viewModelScope.launch {
            when (val result = coordinator.setMembershipStatus(
                membershipId, if (active) MembershipStatus.ACTIVE else MembershipStatus.SUSPENDED,
            )) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = if (active) "员工已恢复" else "员工已停用")
                    _state.value.snapshot?.let { reloadLists(it) }
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun assignRoles(membershipId: MembershipId, roleIds: Set<RoleId>) {
        viewModelScope.launch {
            when (val result = coordinator.updateMembershipRoles(membershipId, roleIds)) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = "岗位分配已更新")
                    _state.value.snapshot?.let { reloadLists(it) }
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun createRole(code: String, name: String, permissions: Set<String>, storeId: StoreId?) {
        val orgId = _state.value.snapshot?.session?.organizationId ?: return
        viewModelScope.launch {
            when (val result = coordinator.createRole(orgId, storeId, code, name, permissions)) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = "岗位已创建")
                    _state.value.snapshot?.let { reloadLists(it) }
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    fun updateRolePermissions(roleId: RoleId, permissions: Set<String>) {
        viewModelScope.launch {
            when (val result = coordinator.updateRolePermissions(roleId, permissions)) {
                is Outcome.Success -> {
                    _state.value = _state.value.copy(message = "岗位权限已更新")
                    _state.value.snapshot?.let { reloadLists(it) }
                }
                is Outcome.Failure -> fail(result.error.toString())
            }
        }
    }

    private fun runAction(action: suspend () -> Outcome<IdentitySnapshot>) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            complete(action())
        }
    }

    private suspend fun complete(result: Outcome<IdentitySnapshot>) {
        when (result) {
            is Outcome.Success -> {
                _state.value = _state.value.copy(snapshot = result.value, busy = false, message = "已保存")
                reloadLists(result.value)
            }
            is Outcome.Failure -> fail(result.error.toString())
        }
    }

    private fun fail(message: String) {
        _state.value = _state.value.copy(busy = false, message = message)
    }

    private suspend fun reloadLists(snapshot: IdentitySnapshot) {
        val orgId = snapshot.session.organizationId ?: return
        val storeId = snapshot.session.storeId
        val employees = coordinator.listEmployees(orgId, storeId)
        val invitations = coordinator.listInvitations(orgId)
        val roles = coordinator.listRoles(orgId, storeId)
        _state.value = _state.value.copy(
            employees = when (employees) { is Outcome.Success -> employees.value; is Outcome.Failure -> emptyList() },
            invitations = when (invitations) { is Outcome.Success -> invitations.value; is Outcome.Failure -> emptyList() },
            roles = when (roles) { is Outcome.Success -> roles.value; is Outcome.Failure -> emptyList() },
        )
    }
}
