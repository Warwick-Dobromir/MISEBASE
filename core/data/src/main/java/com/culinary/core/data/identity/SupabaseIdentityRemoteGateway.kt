package com.culinary.core.data.identity

import com.culinary.core.common.CulinaryError
import com.culinary.core.common.ErrorCode
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.*
import com.culinary.core.domain.platform.CredentialVault
import com.culinary.core.domain.repository.IdentityRemoteGateway
import com.culinary.core.domain.repository.StaffRequestRemoteGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupabaseIdentityRemoteGateway
    @Inject
    constructor(
        private val vault: CredentialVault,
    ) : IdentityRemoteGateway,
        StaffRequestRemoteGateway {
        override suspend fun initializeOrganization(
            organizationName: String,
            administratorDisplayName: String,
            loginIdentifier: String,
            secret: String,
            initialStoreName: String,
        ): Outcome<RemoteIdentitySession> =
            safe {
                require(loginIdentifier.contains("@")) { "请使用邮箱地址作为登录账号" }
                val created =
                    runCatching {
                        request(
                            "/auth/v1/signup",
                            "POST",
                            JSONObject()
                                .put("email", loginIdentifier.trim())
                                .put("password", secret)
                                .put("data", JSONObject().put("display_name", administratorDisplayName)),
                        )
                    }.getOrNull()
                val auth =
                    created?.let(::tokens) ?: runCatching {
                        tokens(
                            request(
                                "/auth/v1/token?grant_type=password",
                                "POST",
                                JSONObject().put("email", loginIdentifier.trim()).put("password", secret),
                            ),
                        )
                    }.getOrNull() ?: error("账号已创建或邮箱尚未验证。请完成邮箱验证后，仍在此页面重新点击创建。")
                val snapshot =
                    rpcSnapshot(
                        "initialize_organization",
                        JSONObject()
                            .put("p_organization_name", organizationName)
                            .put("p_administrator_display_name", administratorDisplayName)
                            .put("p_initial_store_name", initialStoreName),
                        auth.first,
                    )
                RemoteIdentitySession(snapshot, auth.first, auth.second)
            }

        override suspend fun signIn(
            loginIdentifier: String,
            secret: String,
            deviceId: String,
        ) = safe {
            val auth =
                tokens(
                    request(
                        "/auth/v1/token?grant_type=password",
                        "POST",
                        JSONObject().put("email", loginIdentifier.trim()).put("password", secret),
                    ),
                )
                    ?: error("登录服务没有返回有效会话")
            RemoteIdentitySession(
                rpcSnapshot("get_identity_snapshot", JSONObject(), auth.first),
                auth.first,
                auth.second,
            )
        }

        override suspend fun refreshSession(
            refreshToken: String,
            deviceId: String,
        ) = safe {
            val auth =
                tokens(
                    request(
                        "/auth/v1/token?grant_type=refresh_token",
                        "POST",
                        JSONObject().put("refresh_token", refreshToken),
                    ),
                ) ?: error("会话刷新失败")
            RemoteIdentitySession(
                rpcSnapshot("get_identity_snapshot", JSONObject(), auth.first),
                auth.first,
                auth.second,
            )
        }

        override suspend fun signOut(serverSessionId: String): Outcome<Unit> =
            safe {
                request("/auth/v1/logout", "POST", JSONObject(), vault.accessToken() ?: error("会话不存在"))
                Unit
            }

        override suspend fun createOrganization(
            organizationName: String,
            initialStoreName: String,
        ): Outcome<IdentitySnapshot> =
            safe {
                rpcSnapshot(
                    "create_identity_organization",
                    JSONObject()
                        .put("p_organization_name", organizationName)
                        .put("p_initial_store_name", initialStoreName),
                    vault.accessToken() ?: error("请先登录"),
                )
            }

        override suspend fun updateOrganization(
            organizationId: OrganizationId,
            name: String,
        ): Outcome<IdentitySnapshot> =
            safe {
                rpcSnapshot(
                    "update_identity_organization",
                    JSONObject()
                        .put("p_organization_id", organizationId.value)
                        .put("p_name", name),
                    vault.accessToken() ?: error("请先登录"),
                )
            }

        override suspend fun createStore(
            organizationId: OrganizationId,
            name: String,
        ): Outcome<IdentitySnapshot> =
            safe {
                rpcSnapshot(
                    "create_identity_store",
                    JSONObject()
                        .put("p_organization_id", organizationId.value)
                        .put("p_name", name),
                    vault.accessToken() ?: error("请先登录"),
                )
            }

        override suspend fun updateStore(
            storeId: StoreId,
            name: String,
            status: StoreStatus,
        ): Outcome<IdentitySnapshot> =
            safe {
                rpcSnapshot(
                    "update_identity_store",
                    JSONObject()
                        .put("p_store_id", storeId.value)
                        .put("p_name", name)
                        .put("p_status", status.name),
                    vault.accessToken() ?: error("请先登录"),
                )
            }

        override suspend fun createInvitation(
            organizationId: OrganizationId,
            storeId: StoreId?,
            inviteeAddress: String,
            roleIds: Set<RoleId>,
            expiresAt: Long,
        ): Outcome<EmployeeInvitation> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/create_identity_invitation",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId.value)
                            .put("p_store_id", storeId?.value ?: JSONObject.NULL)
                            .put("p_invitee_address", inviteeAddress)
                            .put("p_role_ids", JSONArray(roleIds.map { it.value }))
                            .put(
                                "p_expires_at",
                                java.time.Instant
                                    .ofEpochMilli(expiresAt)
                                    .toString(),
                            ),
                        vault.accessToken() ?: error("请先登录"),
                    )
                invitation(result)
            }

        override suspend fun acceptInvitation(
            invitationToken: String,
            displayName: String,
        ): Outcome<RemoteIdentitySession> =
            safe {
                val access = vault.accessToken() ?: error("请先登录受邀邮箱账号")
                val snapshot =
                    rpcSnapshot(
                        "accept_identity_invitation",
                        JSONObject()
                            .put("p_token", invitationToken)
                            .put("p_display_name", displayName),
                        access,
                    )
                RemoteIdentitySession(snapshot, access, vault.refreshToken() ?: error("刷新令牌不存在"))
            }

        override suspend fun revokeInvitation(invitationId: InvitationId): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/revoke_identity_invitation",
                    "POST",
                    JSONObject().put("p_invitation_id", invitationId.value),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun listInvitations(
            organizationId: OrganizationId,
            status: InvitationStatus?,
        ): Outcome<List<EmployeeInvitation>> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/list_identity_invitations",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId.value)
                            .put("p_status", status?.name ?: JSONObject.NULL),
                        vault.accessToken() ?: error("请先登录"),
                    )
                val rows = result.optJSONArray("_array") ?: JSONArray()
                (0 until rows.length()).map { index -> invitation(rows.getJSONObject(index)) }
            }

        override suspend fun listEmployees(
            organizationId: OrganizationId,
            storeId: StoreId?,
        ): Outcome<List<EmployeeDirectoryEntry>> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/list_identity_employees",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId.value)
                            .put("p_store_id", storeId?.value ?: JSONObject.NULL),
                        vault.accessToken() ?: error("请先登录"),
                    )
                val rows = result.optJSONArray("_array") ?: JSONArray()
                (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    val account = row.getJSONObject("account")
                    val membership = row.getJSONObject("membership")
                    EmployeeDirectoryEntry(
                        account =
                            AccountProfile(
                                AccountId(account.getString("id")),
                                account.getString("displayName"),
                                account.nullString("email"),
                                account.nullString("phone"),
                                account.nullString("avatarUrl"),
                                AccountStatus.valueOf(account.getString("status")),
                                account.getLong("createdAt"),
                                account.getLong("updatedAt"),
                            ),
                        membership =
                            OrganizationMembership(
                                MembershipId(membership.getString("id")),
                                AccountId(membership.getString("accountId")),
                                OrganizationId(membership.getString("organizationId")),
                                membership.nullString("storeId")?.let(::StoreId),
                                MembershipStatus.valueOf(membership.getString("status")),
                                membership.nullLong("joinedAt"),
                                membership.getLong("updatedAt"),
                            ),
                        roles =
                            row.optJSONArray("roles")?.let { roles ->
                                (0 until roles.length()).map { roleIndex ->
                                    val role = roles.getJSONObject(roleIndex)
                                    OrganizationRole(
                                        RoleId(role.getString("id")),
                                        OrganizationId(role.getString("organizationId")),
                                        role.nullString("storeId")?.let(::StoreId),
                                        role.getString("code"),
                                        role.getString("name"),
                                        role.optBoolean("active"),
                                    )
                                }
                            } ?: emptyList(),
                    )
                }
            }

        override suspend fun addEmployeeToStore(
            organizationId: OrganizationId,
            storeId: StoreId,
            accountId: AccountId,
            roleIds: Set<RoleId>,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/add_identity_employee_to_store",
                    "POST",
                    JSONObject()
                        .put("p_organization_id", organizationId.value)
                        .put("p_store_id", storeId.value)
                        .put("p_account_id", accountId.value)
                        .put("p_role_ids", JSONArray(roleIds.map { it.value })),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun listRoles(
            organizationId: OrganizationId,
            storeId: StoreId?,
        ): Outcome<List<RoleDefinition>> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/list_identity_roles",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId.value)
                            .put("p_store_id", storeId?.value ?: JSONObject.NULL),
                        vault.accessToken() ?: error("请先登录"),
                    )
                val rows = result.optJSONArray("_array") ?: JSONArray()
                (0 until rows.length()).map { index -> roleDefinition(rows.getJSONObject(index)) }
            }

        override suspend fun createRole(
            organizationId: OrganizationId,
            storeId: StoreId?,
            code: String,
            name: String,
            permissionCodes: Set<String>,
        ): Outcome<RoleDefinition> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/create_identity_role",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId.value)
                            .put("p_store_id", storeId?.value ?: JSONObject.NULL)
                            .put("p_code", code)
                            .put("p_name", name)
                            .put("p_permission_codes", JSONArray(permissionCodes.sorted())),
                        vault.accessToken() ?: error("请先登录"),
                    )
                roleDefinition(result)
            }

        override suspend fun updateRolePermissions(
            roleId: RoleId,
            permissionCodes: Set<String>,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/update_identity_role_permissions",
                    "POST",
                    JSONObject()
                        .put("p_role_id", roleId.value)
                        .put("p_permission_codes", JSONArray(permissionCodes.sorted())),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun updateMembershipRoles(
            membershipId: MembershipId,
            roleIds: Set<RoleId>,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/update_identity_membership_roles",
                    "POST",
                    JSONObject()
                        .put("p_membership_id", membershipId.value)
                        .put("p_role_ids", JSONArray(roleIds.map { it.value })),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun setMembershipStatus(
            membershipId: MembershipId,
            status: MembershipStatus,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/set_identity_membership_status",
                    "POST",
                    JSONObject().put("p_membership_id", membershipId.value).put("p_status", status.name),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun listStaffSchedule(
            organizationId: String,
            storeId: String,
            startDate: String,
            endDate: String,
        ): Outcome<List<StaffScheduleShift>> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/list_staff_schedule",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId)
                            .put("p_store_id", storeId)
                            .put("p_start_date", startDate)
                            .put("p_end_date", endDate),
                        vault.accessToken() ?: error("请先登录"),
                    )
                val rows = result.optJSONArray("_array") ?: JSONArray()
                (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    StaffScheduleShift(
                        id = row.getString("id"),
                        employeeAccountId = row.getString("employeeAccountId"),
                        employeeName = row.optString("employeeName", "员工"),
                        date = row.getString("date"),
                        department = row.optString("department"),
                        position = row.optString("position"),
                        shiftName = row.optString("shiftName"),
                        start = row.optString("start", "—"),
                        end = row.optString("end", "—"),
                        status = row.optString("status", "SCHEDULED"),
                        isDemo = row.optBoolean("isDemo"),
                        seedKey = row.nullString("seedKey"),
                    )
                }
            }

        override suspend fun listStaffRequests(
            organizationId: String,
            storeId: String?,
            status: String?,
            kind: String?,
        ): Outcome<List<StaffRequest>> =
            safe {
                val result =
                    request(
                        "/rest/v1/rpc/list_staff_requests",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId)
                            .put("p_store_id", storeId ?: JSONObject.NULL)
                            .put("p_status", status ?: JSONObject.NULL)
                            .put("p_kind", kind ?: JSONObject.NULL),
                        vault.accessToken() ?: error("请先登录"),
                    )
                val rows = result.optJSONArray("_array") ?: JSONArray()
                (0 until rows.length()).map { index ->
                    val row = rows.getJSONObject(index)
                    StaffRequest(
                        id = row.getString("id"),
                        kind = row.getString("kind"),
                        storeId = row.getString("storeId"),
                        applicantAccountId = row.getString("applicantAccountId"),
                        applicantName = row.optString("applicantName", "员工"),
                        counterpartyAccountId = row.nullString("counterpartyAccountId"),
                        counterpartyName = row.nullString("counterpartyName"),
                        leaveType = row.nullString("leaveType"),
                        startDate = row.nullString("startDate"),
                        endDate = row.nullString("endDate"),
                        shiftDate = row.nullString("shiftDate"),
                        applicantShift = row.optJSONObject("applicantShift")?.toString(),
                        counterpartyShift = row.optJSONObject("counterpartyShift")?.toString(),
                        reason = row.optString("reason"),
                        counterpartyResponse = row.nullString("counterpartyResponse"),
                        status = row.getString("status"),
                        reviewNote = row.nullString("reviewNote"),
                        createdAt = row.optLong("createdAt"),
                        reviewedAt = row.nullLong("reviewedAt"),
                    )
                }
            }

        override suspend fun getStaffRequestSummary(
            organizationId: String,
            storeId: String?,
        ): Outcome<StaffRequestSummary> =
            safe {
                val row =
                    request(
                        "/rest/v1/rpc/get_staff_request_summary",
                        "POST",
                        JSONObject()
                            .put("p_organization_id", organizationId)
                            .put("p_store_id", storeId ?: JSONObject.NULL),
                        vault.accessToken() ?: error("请先登录"),
                    )
                StaffRequestSummary(
                    row.optInt("pending"),
                    row.optInt("leavePending"),
                    row.optInt("shiftPending"),
                    row.optInt("processed"),
                )
            }

        override suspend fun submitLeaveRequest(
            storeId: String,
            leaveType: String,
            startDate: String,
            endDate: String,
            reason: String,
        ): Outcome<String> =
            safe {
                val row =
                    request(
                        "/rest/v1/rpc/submit_leave_request",
                        "POST",
                        JSONObject()
                            .put("p_store_id", storeId)
                            .put("p_leave_type", leaveType)
                            .put("p_start_date", startDate)
                            .put("p_end_date", endDate)
                            .put("p_reason", reason),
                        vault.accessToken() ?: error("请先登录"),
                    )
                row.getString("id")
            }

        override suspend fun submitShiftChangeRequest(
            storeId: String,
            counterpartyAccountId: String,
            shiftDate: String,
            applicantShift: String,
            counterpartyShift: String,
            reason: String,
        ): Outcome<String> =
            safe {
                val row =
                    request(
                        "/rest/v1/rpc/submit_shift_change_request",
                        "POST",
                        JSONObject()
                            .put("p_store_id", storeId)
                            .put("p_counterparty_account_id", counterpartyAccountId)
                            .put("p_shift_date", shiftDate)
                            .put("p_applicant_shift", JSONObject(applicantShift))
                            .put("p_counterparty_shift", JSONObject(counterpartyShift))
                            .put("p_reason", reason),
                        vault.accessToken() ?: error("请先登录"),
                    )
                row.getString("id")
            }

        override suspend fun respondShiftChangeRequest(
            requestId: String,
            accept: Boolean,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/respond_shift_change_request",
                    "POST",
                    JSONObject().put("p_request_id", requestId).put("p_accept", accept),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun reviewLeaveRequest(
            requestId: String,
            approve: Boolean,
            note: String?,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/review_leave_request",
                    "POST",
                    JSONObject()
                        .put("p_request_id", requestId)
                        .put("p_approve", approve)
                        .put("p_note", note ?: JSONObject.NULL),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun reviewShiftChangeRequest(
            requestId: String,
            approve: Boolean,
            note: String?,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/review_shift_change_request",
                    "POST",
                    JSONObject()
                        .put("p_request_id", requestId)
                        .put("p_approve", approve)
                        .put("p_note", note ?: JSONObject.NULL),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun cancelStaffRequest(
            kind: String,
            requestId: String,
        ): Outcome<Unit> =
            safe {
                request(
                    "/rest/v1/rpc/cancel_staff_request",
                    "POST",
                    JSONObject().put("p_request_kind", kind).put("p_request_id", requestId),
                    vault.accessToken() ?: error("请先登录"),
                )
                Unit
            }

        override suspend fun uploadAvatar(
            fileExtension: String,
            contentType: String,
            bytes: ByteArray,
        ): Outcome<String> =
            safe {
                val extension = fileExtension.lowercase().removePrefix(".")
                val allowed =
                    mapOf(
                        "jpg" to "image/jpeg",
                        "jpeg" to "image/jpeg",
                        "png" to "image/png",
                        "webp" to "image/webp",
                    )
                require(allowed[extension] == contentType) { "INVALID_AVATAR_TYPE" }
                require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) { "AVATAR_SIZE_LIMIT" }
                val token = vault.accessToken() ?: error("请先登录")
                val accountId = rpcSnapshot("get_identity_snapshot", JSONObject(), token).account.id.value
                val storedExtension = if (extension == "jpeg") "jpg" else extension
                val path = "$accountId/avatar-${UUID.randomUUID()}.$storedExtension"
                val connection =
                    (
                        URL(PROJECT_URL + "/storage/v1/object/avatars/" + path)
                            .openConnection() as HttpURLConnection
                    ).apply {
                        requestMethod = "PUT"
                        connectTimeout = 15000
                        readTimeout = 30000
                        doOutput = true
                        setRequestProperty("apikey", PUBLISHABLE_KEY)
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Content-Type", contentType)
                        setRequestProperty("x-upsert", "true")
                    }
                try {
                    withContext(Dispatchers.IO) {
                        connection.outputStream.use { it.write(bytes) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (status !in 200..299) {
                            val message =
                                runCatching {
                                    val error = JSONObject(response)
                                    error.optString("message").ifBlank { error.optString("error") }
                                }.getOrDefault("")
                            error(message.ifBlank { "AVATAR_UPLOAD_FAILED_HTTP_$status" })
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                "$PROJECT_URL/storage/v1/object/public/avatars/$path"
            }

        override suspend fun updateProfile(
            displayName: String,
            avatarUrl: String?,
        ): Outcome<IdentitySnapshot> =
            safe {
                rpcSnapshot(
                    "update_identity_profile",
                    JSONObject()
                        .put("p_display_name", displayName)
                        .put("p_avatar_url", avatarUrl ?: JSONObject.NULL),
                    vault.accessToken() ?: error("请先登录"),
                )
            }

        override suspend fun refreshAuthorization(): Outcome<IdentitySnapshot> =
            safe {
                rpcSnapshot("get_identity_snapshot", JSONObject(), vault.accessToken() ?: error("请先登录"))
            }

        private suspend fun rpcSnapshot(
            name: String,
            body: JSONObject,
            token: String,
        ): IdentitySnapshot = snapshot(request("/rest/v1/rpc/" + name, "POST", body, token))

        private suspend fun request(
            path: String,
            method: String,
            body: JSONObject? = null,
            token: String? = null,
        ): JSONObject =
            withContext(Dispatchers.IO) {
                val connection =
                    (URL(PROJECT_URL + path).openConnection() as HttpURLConnection).apply {
                        requestMethod = method
                        connectTimeout = 15000
                        readTimeout = 20000
                        setRequestProperty("apikey", PUBLISHABLE_KEY)
                        setRequestProperty("Authorization", "Bearer " + (token ?: PUBLISHABLE_KEY))
                        setRequestProperty("Accept", "application/json")
                        if (body != null) {
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json")
                        }
                    }
                try {
                    if (body !=
                        null
                    ) {
                        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        val message =
                            runCatching {
                                val error = JSONObject(text)
                                error
                                    .optString(
                                        "msg",
                                    ).ifBlank {
                                        error
                                            .optString(
                                                "message",
                                            ).ifBlank { error.optString("error_description") }
                                    }
                            }.getOrDefault("")
                        error(message.ifBlank { "云端请求失败（HTTP " + status + "）" })
                    }
                    if (text.isBlank()) {
                        JSONObject()
                    } else if (text.trimStart().startsWith("[")) {
                        JSONObject().put("_array", JSONArray(text))
                    } else {
                        JSONObject(text)
                    }
                } finally {
                    connection.disconnect()
                }
            }

        private fun tokens(json: JSONObject): Pair<String, String>? {
            val access = json.optString("access_token").takeIf { it.isNotBlank() } ?: return null
            val refresh = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: return null
            return access to refresh
        }

        private fun snapshot(json: JSONObject): IdentitySnapshot {
            val a = json.getJSONObject("account")
            val s = json.getJSONObject("session")
            return IdentitySnapshot(
                account =
                    AccountProfile(
                        AccountId(a.getString("id")),
                        a.getString("displayName"),
                        a.nullString("email"),
                        a.nullString("phone"),
                        a.nullString("avatarUrl"),
                        AccountStatus.valueOf(a.optString("status", "ACTIVE")),
                        a.getLong("createdAt"),
                        a.getLong("updatedAt"),
                    ),
                organizations =
                    json.items("organizations").map {
                        Organization(
                            OrganizationId(it.getString("id")),
                            it.getString("name"),
                            it.getString("slug"),
                            OrganizationStatus.valueOf(it.getString("status")),
                            it.getLong("createdAt"),
                            it.getLong("updatedAt"),
                        )
                    },
                stores =
                    json.items("stores").map {
                        Store(
                            StoreId(it.getString("id")),
                            OrganizationId(it.getString("organizationId")),
                            it.getString("name"),
                            it.getString("code"),
                            StoreStatus.valueOf(it.getString("status")),
                            it.getLong("createdAt"),
                            it.getLong("updatedAt"),
                        )
                    },
                memberships =
                    json.items("memberships").map {
                        OrganizationMembership(
                            MembershipId(it.getString("id")),
                            AccountId(it.getString("accountId")),
                            OrganizationId(it.getString("organizationId")),
                            it.nullString("storeId")?.let(::StoreId),
                            MembershipStatus.valueOf(it.getString("status")),
                            it.nullLong("joinedAt"),
                            it.getLong("updatedAt"),
                        )
                    },
                roles =
                    json.items("roles").map {
                        OrganizationRole(
                            RoleId(it.getString("id")),
                            OrganizationId(it.getString("organizationId")),
                            it.nullString("storeId")?.let(::StoreId),
                            it.getString("code"),
                            it.getString("name"),
                            it.optBoolean("active"),
                        )
                    },
                membershipRoles =
                    json.items("membershipRoles").map {
                        MembershipRole(MembershipId(it.getString("membershipId")), RoleId(it.getString("roleId")))
                    },
                permissionGrants =
                    json.items("permissionGrants").map {
                        PermissionGrant(RoleId(it.getString("roleId")), it.getString("permissionCode"))
                    },
                invitations = json.items("invitations").map(::invitation),
                session =
                    IdentitySession(
                        AccountId(s.getString("accountId")),
                        s.nullString("organizationId")?.let(::OrganizationId),
                        s.nullString("storeId")?.let(::StoreId),
                        s.getString("serverSessionId"),
                        s.getLong("issuedAt"),
                        s.getLong("lastVerifiedAt"),
                        s.getLong("leaseExpiresAt"),
                    ),
            )
        }

        private fun roleDefinition(j: JSONObject): RoleDefinition {
            val role =
                OrganizationRole(
                    RoleId(j.getString("id")),
                    OrganizationId(j.getString("organizationId")),
                    j.nullString("storeId")?.let(::StoreId),
                    j.getString("code"),
                    j.getString("name"),
                    j.optBoolean("active"),
                )
            val permissions = j.optJSONArray("permissionCodes") ?: JSONArray()
            return RoleDefinition(role, (0 until permissions.length()).map { permissions.getString(it) }.toSet())
        }

        private fun invitation(j: JSONObject) =
            EmployeeInvitation(
                InvitationId(j.getString("id")),
                OrganizationId(j.getString("organizationId")),
                j.nullString("storeId")?.let(::StoreId),
                j.getString("inviteeAddress"),
                AccountId(j.getString("invitedBy")),
                InvitationStatus.valueOf(j.getString("status")),
                j.getLong("createdAt"),
                j.getLong("expiresAt"),
                j.nullLong("acceptedAt"),
            )

        private fun JSONObject.items(key: String): List<JSONObject> {
            val array = optJSONArray(key) ?: JSONArray()
            return (0 until array.length()).map { array.getJSONObject(it) }
        }

        private fun JSONObject.nullString(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

        private fun JSONObject.nullLong(key: String): Long? = if (isNull(key)) null else optLong(key)

        private suspend fun <T> safe(block: suspend () -> T): Outcome<T> =
            try {
                Outcome.success(block())
            } catch (error: Throwable) {
                val message = error.message ?: "身份服务暂时不可用"
                val retryable = error is java.io.IOException || message.contains("AVATAR_UPLOAD_FAILED_HTTP_5")
                val code =
                    when {
                        message.contains("_NOT_FOUND") -> ErrorCode.NF_001
                        retryable -> ErrorCode.DB_001
                        else -> ErrorCode.DB_002
                    }
                Outcome.failure(CulinaryError.Data(message, code, retryable = retryable, cause = error))
            }

        private fun <T> unsupported(message: String): Outcome<T> =
            Outcome.failure(CulinaryError.Data(message, ErrorCode.DB_002, retryable = false))

        private companion object {
            const val PROJECT_URL = "https://ugixnlvkisfpngucvilr.supabase.co"
            const val PUBLISHABLE_KEY = "sb_publishable_urouB0mcRoBvmBHLJlgJRw_mjswgydI"
        }
    }
