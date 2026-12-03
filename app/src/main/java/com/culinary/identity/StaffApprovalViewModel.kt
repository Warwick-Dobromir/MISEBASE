package com.culinary.identity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.EmployeeDirectoryEntry
import com.culinary.core.domain.model.StaffRequest
import com.culinary.core.domain.model.StaffRequestSummary
import com.culinary.core.domain.model.StaffScheduleShift
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.repository.StaffRequestRemoteGateway
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StaffApprovalState(
    val requests: List<StaffRequest> = emptyList(),
    val schedule: List<StaffScheduleShift> = emptyList(),
    val summary: StaffRequestSummary = StaffRequestSummary(),
    val employees: List<EmployeeDirectoryEntry> = emptyList(),
    val selectedStoreId: String? = null,
    val organizationId: String? = null,
    val currentAccountId: String? = null,
    val canReviewLeave: Boolean = false,
    val canReviewShift: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class StaffApprovalViewModel
    @Inject
    constructor(
        private val identityRepository: IdentityRepository,
        private val gateway: StaffRequestRemoteGateway,
        private val coordinator: IdentitySessionCoordinator,
    ) : ViewModel() {
        private val _state = MutableStateFlow(StaffApprovalState())
        val state: StateFlow<StaffApprovalState> = _state.asStateFlow()

        init {
            viewModelScope.launch {
                identityRepository.observeActiveSnapshot().collect { snapshot ->
                    val orgId = snapshot?.session?.organizationId?.value
                    val storeId = snapshot?.session?.storeId?.value
                    _state.value =
                        _state.value.copy(
                            organizationId = orgId,
                            selectedStoreId = storeId,
                            currentAccountId = snapshot?.account?.id?.value,
                            canReviewLeave =
                                snapshot?.hasPermission("leave.approve", System.currentTimeMillis()) == true,
                            canReviewShift =
                                snapshot?.hasPermission("shift.approve", System.currentTimeMillis()) == true,
                        )
                    if (snapshot != null && orgId != null) {
                        val employees =
                            coordinator.listEmployees(
                                snapshot.session.organizationId!!,
                                snapshot.session.storeId,
                            )
                        _state.value =
                            _state.value.copy(
                                employees =
                                    when (employees) {
                                        is Outcome.Success -> employees.value
                                        is Outcome.Failure -> emptyList()
                                    },
                            )
                        reload()
                    } else {
                        _state.value = _state.value.copy(requests = emptyList(), summary = StaffRequestSummary())
                    }
                }
            }
        }

        fun reload(
            status: String? = null,
            kind: String? = null,
        ) {
            val current = _state.value
            val org = current.organizationId ?: return
            viewModelScope.launch {
                _state.value = _state.value.copy(busy = true, message = null)
                val list = gateway.listStaffRequests(org, current.selectedStoreId, status, kind)
                val summary = gateway.getStaffRequestSummary(org, current.selectedStoreId)
                _state.value =
                    _state.value.copy(
                        requests =
                            when (list) {
                                is Outcome.Success -> list.value
                                is Outcome.Failure -> emptyList()
                            },
                        summary =
                            when (summary) {
                                is Outcome.Success -> summary.value
                                is Outcome.Failure -> StaffRequestSummary()
                            },
                        busy = false,
                        message =
                            (list as? Outcome.Failure)?.error?.toString()
                                ?: (summary as? Outcome.Failure)?.error?.toString(),
                    )
            }
        }

        fun reloadSchedule(
            startDate: String = "2026-12-01",
            endDate: String = "2026-12-07",
        ) {
            val current = _state.value
            val org = current.organizationId ?: return
            val store = current.selectedStoreId ?: return
            viewModelScope.launch {
                when (val result = gateway.listStaffSchedule(org, store, startDate, endDate)) {
                    is Outcome.Success -> _state.value = _state.value.copy(schedule = result.value)
                    is Outcome.Failure -> _state.value = _state.value.copy(message = result.error.toString())
                }
            }
        }

        fun submitLeave(
            type: String,
            start: String,
            end: String,
            reason: String,
        ) = action {
            val store = _state.value.selectedStoreId ?: error("请先选择具体门店工作空间")
            gateway.submitLeaveRequest(store, type, start, end, reason)
        }

        fun submitShift(
            counterpartyId: String,
            date: String,
            ownShift: String,
            otherShift: String,
            reason: String,
        ) = action {
            val store = _state.value.selectedStoreId ?: error("请先选择具体门店工作空间")
            gateway.submitShiftChangeRequest(store, counterpartyId, date, ownShift, otherShift, reason)
        }

        fun respond(
            requestId: String,
            accept: Boolean,
        ) = action {
            gateway.respondShiftChangeRequest(requestId, accept)
        }

        fun review(
            request: StaffRequest,
            approve: Boolean,
            note: String,
        ) = action {
            if (request.kind == "LEAVE") {
                gateway.reviewLeaveRequest(request.id, approve, note.ifBlank { null })
            } else {
                gateway.reviewShiftChangeRequest(request.id, approve, note.ifBlank { null })
            }
        }

        fun cancel(request: StaffRequest) = action { gateway.cancelStaffRequest(request.kind, request.id) }

        private fun action(call: suspend () -> Outcome<*>) {
            viewModelScope.launch {
                _state.value = _state.value.copy(busy = true, message = null)
                when (val result = call()) {
                    is Outcome.Success -> {
                        _state.value = _state.value.copy(busy = false, message = "操作已完成")
                        reload()
                    }
                    is Outcome.Failure ->
                        _state.value =
                            _state.value.copy(
                                busy = false,
                                message = result.error.toString(),
                            )
                }
            }
        }
    }
