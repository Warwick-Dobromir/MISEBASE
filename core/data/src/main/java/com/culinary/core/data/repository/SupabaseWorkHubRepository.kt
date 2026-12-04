package com.culinary.core.data.repository

import com.culinary.core.domain.model.WorkNotification
import com.culinary.core.domain.model.WorkTask
import com.culinary.core.domain.platform.CredentialVault
import com.culinary.core.domain.repository.WorkHubRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupabaseWorkHubRepository
    @Inject
    constructor(
        private val vault: CredentialVault,
    ) : WorkHubRepository {
        override suspend fun listNotifications(limit: Int): List<WorkNotification> {
            val result = rpc("list_work_notifications", JSONObject().put("p_limit", limit.coerceIn(1, 200)))
            return result.array().map { row ->
                WorkNotification(
                    id = row.getString("id"),
                    organizationId = row.getString("organizationId"),
                    storeId = row.optNullableString("storeId"),
                    category = row.getString("category"),
                    title = row.getString("title"),
                    body = row.optString("body"),
                    senderName = row.optString("senderName", "AVELOR"),
                    createdAt = row.getLong("createdAt"),
                    readAt = row.optNullableLong("readAt"),
                )
            }
        }

        override suspend fun markNotificationRead(notificationId: String) {
            rpc("mark_work_notification_read", JSONObject().put("p_notification_id", notificationId))
        }

        override suspend fun createNotification(
            organizationId: String,
            storeId: String?,
            recipientAccountId: String?,
            category: String,
            title: String,
            body: String,
        ) {
            rpc(
                "create_work_notification",
                JSONObject()
                    .put("p_organization_id", organizationId)
                    .put("p_store_id", storeId ?: JSONObject.NULL)
                    .put("p_recipient_account_id", recipientAccountId ?: JSONObject.NULL)
                    .put("p_category", category)
                    .put("p_title", title.trim())
                    .put("p_body", body.trim()),
            )
        }

        override suspend fun listTasks(limit: Int): List<WorkTask> {
            val result = rpc("list_work_tasks", JSONObject().put("p_limit", limit.coerceIn(1, 200)))
            return result.array().map { row ->
                WorkTask(
                    id = row.getString("id"),
                    organizationId = row.getString("organizationId"),
                    storeId = row.optNullableString("storeId"),
                    assigneeId = row.getString("assigneeId"),
                    assigneeName = row.optString("assigneeName", "员工"),
                    creatorId = row.getString("creatorId"),
                    creatorName = row.optString("creatorName", "员工"),
                    category = row.getString("category"),
                    title = row.getString("title"),
                    description = row.optString("description"),
                    status = row.getString("status"),
                    createdAt = row.getLong("createdAt"),
                    dueAt = row.optNullableLong("dueAt"),
                    resolvedAt = row.optNullableLong("resolvedAt"),
                    resolutionNote = row.optNullableString("resolutionNote"),
                )
            }
        }

        override suspend fun createTask(
            organizationId: String,
            storeId: String?,
            assigneeAccountId: String,
            category: String,
            title: String,
            description: String,
            dueAt: Long?,
        ) {
            rpc(
                "create_work_task",
                JSONObject()
                    .put("p_organization_id", organizationId)
                    .put("p_store_id", storeId ?: JSONObject.NULL)
                    .put("p_assignee_account_id", assigneeAccountId)
                    .put("p_category", category)
                    .put("p_title", title.trim())
                    .put("p_description", description.trim())
                    .put(
                        "p_due_at",
                        dueAt?.let {
                            java.time.Instant
                                .ofEpochMilli(it)
                                .toString()
                        } ?: JSONObject.NULL,
                    ),
            )
        }

        override suspend fun submitTask(
            taskId: String,
            note: String?,
        ) {
            rpc("submit_work_task", JSONObject().put("p_task_id", taskId).put("p_note", note ?: JSONObject.NULL))
        }

        override suspend fun reviewTask(
            taskId: String,
            approve: Boolean,
            note: String?,
        ) {
            rpc(
                "review_work_task",
                JSONObject()
                    .put("p_task_id", taskId)
                    .put("p_approve", approve)
                    .put("p_note", note ?: JSONObject.NULL),
            )
        }

        override suspend fun cancelTask(taskId: String) {
            rpc("cancel_work_task", JSONObject().put("p_task_id", taskId))
        }

        private suspend fun rpc(
            name: String,
            body: JSONObject,
        ): JSONObject {
            val token = vault.accessToken() ?: error("登录状态已失效，请重新登录。")
            return withContext(Dispatchers.IO) {
                val connection =
                    (URL(PROJECT_URL + "/rest/v1/rpc/" + name).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 20000
                        doOutput = true
                        setRequestProperty("apikey", PUBLISHABLE_KEY)
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Content-Type", "application/json")
                    }
                try {
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        val message =
                            runCatching {
                                JSONObject(text).optString("message").ifBlank { JSONObject(text).optString("msg") }
                            }.getOrDefault("")
                        error(message.ifBlank { "工作中心请求失败（HTTP $status）" })
                    }
                    if (text.isBlank()) {
                        JSONObject()
                    } else if (text.trimStart().startsWith("[")) {
                        JSONObject().put("_array", JSONArray(text))
                    } else if (text.trimStart().startsWith("{")) {
                        JSONObject(text)
                    } else {
                        JSONObject().put("_value", text.trim().removePrefix("\"").removeSuffix("\""))
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

        private fun JSONObject.array(): List<JSONObject> {
            val rows = optJSONArray("_array") ?: optJSONArray("result") ?: JSONArray()
            return (0 until rows.length()).map { rows.getJSONObject(it) }
        }

        private fun JSONObject.optNullableString(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

        private fun JSONObject.optNullableLong(key: String): Long? =
            if (isNull(key)) null else optLong(key).takeIf { it > 0L }

        private companion object {
            const val PROJECT_URL = "https://ugixnlvkisfpngucvilr.supabase.co"
            const val PUBLISHABLE_KEY = "sb_publishable_urouB0mcRoBvmBHLJlgJRw_mjswgydI"
        }
    }
