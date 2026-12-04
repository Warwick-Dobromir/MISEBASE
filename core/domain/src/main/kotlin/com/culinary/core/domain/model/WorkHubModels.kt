package com.culinary.core.domain.model

data class WorkNotification(
    val id: String,
    val organizationId: String,
    val storeId: String?,
    val category: String,
    val title: String,
    val body: String,
    val senderName: String,
    val createdAt: Long,
    val readAt: Long?,
)

data class WorkTask(
    val id: String,
    val organizationId: String,
    val storeId: String?,
    val assigneeId: String,
    val assigneeName: String,
    val creatorId: String,
    val creatorName: String,
    val category: String,
    val title: String,
    val description: String,
    val status: String,
    val createdAt: Long,
    val dueAt: Long?,
    val resolvedAt: Long?,
    val resolutionNote: String?,
)
