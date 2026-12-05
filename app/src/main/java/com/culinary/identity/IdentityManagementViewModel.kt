package com.culinary.identity

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.AccountId
import com.culinary.core.domain.model.EmployeeDirectoryEntry
import com.culinary.core.domain.model.EmployeeInvitation
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.model.InvitationId
import com.culinary.core.domain.model.MembershipId
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.RoleDefinition
import com.culinary.core.domain.model.RoleId
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.model.StoreStatus
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.max

data class IdentityManagementState(
    val snapshot: IdentitySnapshot? = null,
    val employees: List<EmployeeDirectoryEntry> = emptyList(),
    val invitations: List<EmployeeInvitation> = emptyList(),
    val roles: List<RoleDefinition> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class IdentityManagementViewModel
    @Inject
    constructor(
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

        fun uploadAvatar(cropped: Bitmap) {
            if (_state.value.busy) {
                cropped.recycle()
                return
            }
            viewModelScope.launch {
                val current = _state.value.snapshot
                if (current == null) {
                    cropped.recycle()
                    fail("账户资料尚未加载，暂时无法更换头像。")
                    return@launch
                }
                _state.value = _state.value.copy(busy = true, message = "正在保存头像")
                val bytes =
                    runCatching {
                        withContext(Dispatchers.IO) {
                            try {
                                val side = minOf(cropped.width, cropped.height)
                                val square =
                                    if (cropped.width == side && cropped.height == side) {
                                        cropped
                                    } else {
                                        Bitmap.createBitmap(cropped, 0, 0, side, side)
                                    }
                                val outputBitmap =
                                    if (side >
                                        1024
                                    ) {
                                        Bitmap.createScaledBitmap(square, 1024, 1024, true)
                                    } else {
                                        square
                                    }
                                val output = ByteArrayOutputStream()
                                var quality = 90
                                do {
                                    output.reset()
                                    outputBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                                    quality -= 5
                                } while (output.size() > 5 * 1024 * 1024 && quality >= 65)
                                require(output.size() <= 5 * 1024 * 1024) { "图片无法压缩到 5 MB 以内。" }
                                output.toByteArray()
                            } finally {
                                cropped.recycle()
                            }
                        }
                    }.getOrElse {
                        fail(it.message ?: "头像图片处理失败，请重新选择。")
                        return@launch
                    }
                when (val uploaded = coordinator.uploadAvatar("jpg", "image/jpeg", bytes)) {
                    is Outcome.Success -> {
                        val freshUrl = uploaded.value + "?v=" + System.currentTimeMillis()
                        complete(coordinator.updateProfile(current.account.displayName, freshUrl))
                    }
                    is Outcome.Failure -> fail(uploaded.error.toString())
                }
            }
        }

        fun uploadAvatar(uri: Uri?) {
            if (uri == null || _state.value.busy) return
            viewModelScope.launch {
                val current = _state.value.snapshot
                if (current == null) {
                    fail("账户资料尚未加载，暂时无法更换头像。")
                    return@launch
                }
                _state.value = _state.value.copy(busy = true, message = "正在处理头像图片")
                val bytes =
                    runCatching { withContext(Dispatchers.IO) { readAvatarBytes(uri) } }
                        .getOrElse {
                            fail(it.message ?: "无法读取所选图片，请重新选择。")
                            return@launch
                        }
                when (val uploaded = coordinator.uploadAvatar("jpg", "image/jpeg", bytes)) {
                    is Outcome.Success -> {
                        // Storage 对象路径固定；版本参数使 Coil/HTTP 缓存不会继续显示旧头像。
                        val freshUrl = uploaded.value + "?v=" + System.currentTimeMillis()
                        complete(coordinator.updateProfile(current.account.displayName, freshUrl))
                    }
                    is Outcome.Failure -> fail(uploaded.error.toString())
                }
            }
        }

        private fun readAvatarBytes(uri: Uri): ByteArray {
            val resolver = context.contentResolver
            val decoded =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                        val longest = max(info.size.width, info.size.height)
                        if (longest > 1024) {
                            val scale = 1024f / longest
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1),
                            )
                        }
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "所选文件不是可读取的图片。" }
                    var sample = 1
                    while (max(bounds.outWidth / sample, bounds.outHeight / sample) > 1024) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        ?: error("无法读取所选图片。")
                }

            // 统一转为 JPEG，兼容 HEIC 等系统图库格式，并限制上传体积。
            var bitmap = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).apply {
                drawColor(Color.WHITE)
                drawBitmap(decoded, 0f, 0f, null)
            }
            if (decoded !== bitmap) decoded.recycle()

            var quality = 88
            while (true) {
                val output = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                val bytes = output.toByteArray()
                if (bytes.size <= 5 * 1024 * 1024) {
                    bitmap.recycle()
                    return bytes
                }
                if (quality > 64) {
                    quality -= 8
                } else {
                    val width = (bitmap.width * 0.75f).toInt().coerceAtLeast(1)
                    val height = (bitmap.height * 0.75f).toInt().coerceAtLeast(1)
                    require(width < bitmap.width || height < bitmap.height) { "图片无法压缩到 5 MB 以内。" }
                    val smaller = Bitmap.createScaledBitmap(bitmap, width, height, true)
                    bitmap.recycle()
                    bitmap = smaller
                    quality = 82
                }
            }
        }

        fun createOrganization(
            name: String,
            initialStore: String,
        ) = runAction {
            coordinator.createOrganization(name.trim(), initialStore.trim())
        }

        fun updateOrganization(
            id: OrganizationId,
            name: String,
        ) = runAction {
            coordinator.updateOrganization(id, name.trim())
        }

        fun createStore(
            orgId: OrganizationId,
            name: String,
        ) = runAction {
            coordinator.createStore(orgId, name.trim())
        }

        fun updateStore(
            id: StoreId,
            name: String,
            status: StoreStatus,
        ) = runAction {
            coordinator.updateStore(id, name.trim(), status)
        }

        fun switchWorkspace(
            orgId: OrganizationId,
            storeId: StoreId?,
        ) {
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

        fun invite(
            address: String,
            storeId: StoreId?,
            roleIds: Set<RoleId>,
        ) {
            val snapshot = _state.value.snapshot ?: return
            val orgId = snapshot.session.organizationId ?: return
            viewModelScope.launch {
                _state.value = _state.value.copy(busy = true, message = null)
                val result =
                    coordinator.createInvitation(
                        orgId,
                        storeId,
                        address.trim(),
                        roleIds,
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

        fun addEmployeeToStore(
            accountId: AccountId,
            storeId: StoreId,
            roleIds: Set<RoleId>,
        ) {
            val orgId =
                _state.value.snapshot
                    ?.session
                    ?.organizationId ?: return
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

        fun setEmployeeStatus(
            membershipId: MembershipId,
            active: Boolean,
        ) {
            viewModelScope.launch {
                when (
                    val result =
                        coordinator.setMembershipStatus(
                            membershipId,
                            if (active) MembershipStatus.ACTIVE else MembershipStatus.SUSPENDED,
                        )
                ) {
                    is Outcome.Success -> {
                        _state.value = _state.value.copy(message = if (active) "员工已恢复" else "员工已停用")
                        _state.value.snapshot?.let { reloadLists(it) }
                    }
                    is Outcome.Failure -> fail(result.error.toString())
                }
            }
        }

        fun assignRoles(
            membershipId: MembershipId,
            roleIds: Set<RoleId>,
        ) {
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

        fun createRole(
            code: String,
            name: String,
            permissions: Set<String>,
            storeId: StoreId?,
        ) {
            val orgId =
                _state.value.snapshot
                    ?.session
                    ?.organizationId ?: return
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

        fun updateRolePermissions(
            roleId: RoleId,
            permissions: Set<String>,
        ) {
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
            _state.value =
                _state.value.copy(
                    employees =
                        when (employees) {
                            is Outcome.Success -> employees.value
                            is Outcome.Failure -> emptyList()
                        },
                    invitations =
                        when (invitations) {
                            is Outcome.Success -> invitations.value
                            is Outcome.Failure -> emptyList()
                        },
                    roles =
                        when (roles) {
                            is Outcome.Success -> roles.value
                            is Outcome.Failure -> emptyList()
                        },
                )
        }
    }
