package com.culinary.core.domain.repository

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.StaffRequest
import com.culinary.core.domain.model.StaffRequestSummary
import com.culinary.core.domain.model.StaffScheduleShift

interface StaffRequestRemoteGateway {
    suspend fun listStaffSchedule(organizationId: String, storeId: String, startDate: String, endDate: String): Outcome<List<StaffScheduleShift>>
    suspend fun listStaffRequests(organizationId: String, storeId: String?, status: String?, kind: String?): Outcome<List<StaffRequest>>
    suspend fun getStaffRequestSummary(organizationId: String, storeId: String?): Outcome<StaffRequestSummary>
    suspend fun submitLeaveRequest(storeId: String, leaveType: String, startDate: String, endDate: String, reason: String): Outcome<String>
    suspend fun submitShiftChangeRequest(storeId: String, counterpartyAccountId: String, shiftDate: String, applicantShift: String, counterpartyShift: String, reason: String): Outcome<String>
    suspend fun respondShiftChangeRequest(requestId: String, accept: Boolean): Outcome<Unit>
    suspend fun reviewLeaveRequest(requestId: String, approve: Boolean, note: String?): Outcome<Unit>
    suspend fun reviewShiftChangeRequest(requestId: String, approve: Boolean, note: String?): Outcome<Unit>
    suspend fun cancelStaffRequest(kind: String, requestId: String): Outcome<Unit>
}
