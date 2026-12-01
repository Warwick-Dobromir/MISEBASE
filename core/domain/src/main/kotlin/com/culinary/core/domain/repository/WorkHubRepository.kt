package com.culinary.core.domain.repository

import com.culinary.core.domain.model.WorkNotification
import com.culinary.core.domain.model.WorkTask

interface WorkHubRepository {
    suspend fun listNotifications(limit: Int = 100): List<WorkNotification>
    suspend fun markNotificationRead(notificationId: String)
    suspend fun createNotification(
        organizationId: String,
        storeId: String?,
        recipientAccountId: String?,
        category: String,
        title: String,
        body: String,
    )
    suspend fun listTasks(limit: Int = 100): List<WorkTask>
    suspend fun createTask(
        organizationId: String,
        storeId: String?,
        assigneeAccountId: String,
        category: String,
        title: String,
        description: String,
        dueAt: Long?,
    )
    suspend fun submitTask(taskId: String, note: String?)
    suspend fun reviewTask(taskId: String, approve: Boolean, note: String?)
    suspend fun cancelTask(taskId: String)
}
