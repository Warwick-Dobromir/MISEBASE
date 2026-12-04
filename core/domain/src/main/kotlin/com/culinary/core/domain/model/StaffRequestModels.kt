package com.culinary.core.domain.model

data class StaffRequest(
    val id: String,
    val kind: String,
    val storeId: String,
    val applicantAccountId: String,
    val applicantName: String,
    val counterpartyAccountId: String? = null,
    val counterpartyName: String? = null,
    val leaveType: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val shiftDate: String? = null,
    val applicantShift: String? = null,
    val counterpartyShift: String? = null,
    val reason: String,
    val counterpartyResponse: String? = null,
    val status: String,
    val reviewNote: String? = null,
    val createdAt: Long,
    val reviewedAt: Long? = null,
)

data class StaffRequestSummary(
    val pending: Int = 0,
    val leavePending: Int = 0,
    val shiftPending: Int = 0,
    val processed: Int = 0,
)


data class StaffScheduleShift(
    val id: String,
    val employeeAccountId: String,
    val employeeName: String,
    val date: String,
    val department: String,
    val position: String,
    val shiftName: String,
    val start: String,
    val end: String,
    val status: String,
    val isDemo: Boolean,
    val seedKey: String?,
)
