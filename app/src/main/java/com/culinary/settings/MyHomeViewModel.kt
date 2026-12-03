package com.culinary.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyHomeIdentityUiState(
    val isSignedIn: Boolean = false,
    val displayName: String = "尚未登录",
    val avatarUrl: String? = null,
    val roleNames: String = "岗位信息尚未设置",
    val workspaceName: String = "尚未加入工作空间",
    val accountStatus: String = "未登录",
    val joinedAt: String = "—",
    val snapshotAvailable: Boolean = false,
    val canManageWorkspace: Boolean = false,
)

@HiltViewModel
class MyHomeViewModel
    @Inject
    constructor(
        private val identityRepository: IdentityRepository,
        private val identityCoordinator: IdentitySessionCoordinator,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MyHomeIdentityUiState())
        val uiState: StateFlow<MyHomeIdentityUiState> = _uiState.asStateFlow()

        fun signOut() {
            viewModelScope.launch { identityCoordinator.signOut() }
        }

        init {
            viewModelScope.launch {
                identityRepository.observeActiveSnapshot().collect { snapshot ->
                    _uiState.value = snapshot?.toMyHomeUiState() ?: MyHomeIdentityUiState()
                }
            }
        }
    }

private fun IdentitySnapshot.toMyHomeUiState(): MyHomeIdentityUiState {
    val organizationId = session.organizationId
    val storeId = session.storeId
    val organization = organizations.firstOrNull { it.id == organizationId }
    val store = stores.firstOrNull { it.id == storeId && it.organizationId == organizationId }
    val activeMemberships =
        memberships.filter {
            it.accountId == account.id &&
                it.organizationId == organizationId &&
                it.status == MembershipStatus.ACTIVE &&
                (it.storeId == null || it.storeId == storeId)
        }
    val membershipIds = activeMemberships.map { it.id }.toSet()
    val roleIds = membershipRoles.filter { it.membershipId in membershipIds }.map { it.roleId }.toSet()
    val roleNames =
        roles
            .filter {
                it.id in roleIds &&
                    it.active &&
                    it.organizationId == organizationId &&
                    (it.storeId == null || it.storeId == storeId)
            }.map { it.name }
            .distinct()

    return MyHomeIdentityUiState(
        isSignedIn = true,
        displayName = account.displayName,
        avatarUrl = account.avatarUrl,
        roleNames = roleNames.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: "岗位信息尚未设置",
        workspaceName =
            listOfNotNull(organization?.name, store?.name)
                .joinToString(" / ")
                .ifBlank { "工作空间未选择" },
        accountStatus =
            when (account.status.name) {
                "ACTIVE" -> "账号正常"
                "SUSPENDED" -> "账号已停用"
                else -> "账号已关闭"
            },
        joinedAt =
            activeMemberships.mapNotNull { it.joinedAt }.minOrNull()?.let {
                java.text.SimpleDateFormat("yyyy.MM.dd", java.util.Locale.getDefault()).format(java.util.Date(it))
            } ?: "—",
        snapshotAvailable = true,
        canManageWorkspace =
            permissionsForCurrentWorkspace(System.currentTimeMillis()).any {
                it == "members.manage" || it == "organization.manage"
            },
    )
}
