package com.culinary.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.StaffRequest
import com.culinary.identity.StaffApprovalViewModel
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun LeaveShiftApprovalRoute(
    onBack: () -> Unit,
    viewModel: StaffApprovalViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var status by rememberSaveable { mutableStateOf("待处理") }
    var kind by rememberSaveable { mutableStateOf("全部") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewNote by rememberSaveable { mutableStateOf("") }
    var rejectDialog by rememberSaveable { mutableStateOf(false) }
    var showSubmit by rememberSaveable { mutableStateOf(false) }
    var submitKind by rememberSaveable { mutableStateOf("请假") }
    var leaveType by rememberSaveable { mutableStateOf("PERSONAL") }
    var startDate by rememberSaveable { mutableStateOf("") }
    var endDate by rememberSaveable { mutableStateOf("") }
    var shiftDate by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var counterpart by rememberSaveable { mutableStateOf("") }
    var ownShiftName by rememberSaveable { mutableStateOf("早班") }
    var ownStart by rememberSaveable { mutableStateOf("09:00") }
    var ownEnd by rememberSaveable { mutableStateOf("17:00") }
    var otherShiftName by rememberSaveable { mutableStateOf("晚班") }
    var otherStart by rememberSaveable { mutableStateOf("14:00") }
    var otherEnd by rememberSaveable { mutableStateOf("22:00") }
    val burgundy = MaterialTheme.colorScheme.secondary
    val selected = state.requests.firstOrNull { it.id == selectedId }
    val visible =
        state.requests.filter { request ->
            val statusMatch =
                when (status) {
                    "待处理" -> request.status in setOf("PENDING", "WAITING_COUNTERPARTY", "PENDING_APPROVAL")
                    "已处理" -> request.status in setOf("APPROVED", "REJECTED", "COUNTERPARTY_DECLINED", "CANCELLED")
                    else -> true
                }
            val kindMatch =
                kind == "全部" ||
                    (kind == "请假" && request.kind == "LEAVE") ||
                    (kind == "调班" && request.kind == "SHIFT_CHANGE")
            statusMatch && kindMatch
        }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(
                imageVector = CulinaryIcons.Back,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .clickable(
                            onClick =
                                if (selected != null) {
                                    {
                                        selectedId = null
                                        reviewNote = ""
                                    }
                                } else {
                                    onBack
                                },
                        ).padding(end = CulinarySpacing.md),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (selected != null) {
                        if (selected.kind == "LEAVE") "请假申请详情" else "调班申请详情"
                    } else if (state.canReviewLeave || state.canReviewShift) {
                        "请假与调班审批"
                    } else {
                        "请假与调班申请"
                    },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (selected == null) "LEAVE & SHIFT APPROVALS" else "APPLICATION DETAILS",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 1.2.sp,
                )
            }
            if (selected == null) {
                TextButton(onClick = { showSubmit = !showSubmit }) {
                    Text(if (showSubmit) "返回列表" else "提交申请", color = burgundy)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (selected != null) {
            StaffRequestDetail(
                request = selected,
                busy = state.busy,
                reviewNote = reviewNote,
                onReviewNote = { reviewNote = it },
                onApprove = {
                    viewModel.review(selected, true, reviewNote)
                    selectedId = null
                },
                onReject = { rejectDialog = true },
                onAccept = {
                    viewModel.respond(selected.id, true)
                    selectedId = null
                },
                onDecline = {
                    viewModel.respond(selected.id, false)
                    selectedId = null
                },
                onCancel = {
                    viewModel.cancel(selected)
                    selectedId = null
                },
                currentAccountId = state.currentAccountId,
                canReview = if (selected.kind == "LEAVE") state.canReviewLeave else state.canReviewShift,
            )
        } else if (showSubmit) {
            Spacer(Modifier.height(CulinarySpacing.lg))
            Text(
                "提交新申请　/　NEW APPLICATION",
                style = MaterialTheme.typography.labelSmall,
                color = burgundy,
                letterSpacing = 0.8.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                listOf("请假", "调班").forEach {
                    Text(
                        it,
                        modifier = Modifier.clickable { submitKind = it }.padding(vertical = 10.dp),
                        color = if (submitKind == it) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (submitKind == it) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
            if (state.selectedStoreId == null) {
                Text("当前工作空间未选择具体门店，请先在工作空间中选择门店。", color = MaterialTheme.colorScheme.error)
            } else if (submitKind == "请假") {
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.md)) {
                    listOf(
                        "PERSONAL" to "事假",
                        "SICK" to "病假",
                        "ANNUAL" to "年假",
                        "UNPAID" to "无薪假",
                    ).forEach { (value, label) ->
                        Text(
                            label,
                            modifier = Modifier.clickable { leaveType = value }.padding(vertical = 8.dp),
                            color = if (leaveType == value) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(startDate, {
                    startDate = it
                }, Modifier.fillMaxWidth(), label = { Text("开始日期（YYYY-MM-DD）") }, singleLine = true)
                OutlinedTextField(endDate, {
                    endDate = it
                }, Modifier.fillMaxWidth(), label = { Text("结束日期（YYYY-MM-DD）") }, singleLine = true)
                OutlinedTextField(
                    reason,
                    { reason = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("请假原因") },
                    minLines = 2,
                )
                TextButton(
                    enabled =
                        !state.busy &&
                            startDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) &&
                            endDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) &&
                            reason.isNotBlank(),
                    onClick = {
                        viewModel.submitLeave(leaveType, startDate, endDate, reason)
                        showSubmit = false
                        reason = ""
                    },
                ) { Text("提交请假申请", color = burgundy) }
            } else {
                Text(
                    "交换对象",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.employees.filter { it.account.id.value != state.currentAccountId }.forEach { employee ->
                    Text(
                        (if (counterpart == employee.account.id.value) "· " else "") +
                            employee.account.displayName + "　" + employee.roles.joinToString("、") { it.name },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { counterpart = employee.account.id.value }
                                .padding(vertical = 7.dp),
                        color =
                            if (counterpart ==
                                employee.account.id.value
                            ) {
                                burgundy
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                    )
                }
                OutlinedTextField(shiftDate, {
                    shiftDate = it
                }, Modifier.fillMaxWidth(), label = { Text("调班日期（YYYY-MM-DD）") }, singleLine = true)
                Text("申请人调整后的班次", style = MaterialTheme.typography.labelSmall, color = burgundy)
                OutlinedTextField(ownShiftName, {
                    ownShiftName = it
                }, Modifier.fillMaxWidth(), label = { Text("班次名称") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        ownStart,
                        { ownStart = it },
                        Modifier.weight(1f),
                        label = { Text("开始") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        ownEnd,
                        { ownEnd = it },
                        Modifier.weight(1f),
                        label = { Text("结束") },
                        singleLine = true,
                    )
                }
                Text("交换对象调整后的班次", style = MaterialTheme.typography.labelSmall, color = burgundy)
                OutlinedTextField(otherShiftName, {
                    otherShiftName = it
                }, Modifier.fillMaxWidth(), label = { Text("班次名称") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        otherStart,
                        { otherStart = it },
                        Modifier.weight(1f),
                        label = { Text("开始") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        otherEnd,
                        { otherEnd = it },
                        Modifier.weight(1f),
                        label = { Text("结束") },
                        singleLine = true,
                    )
                }
                OutlinedTextField(
                    reason,
                    { reason = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("调班原因") },
                    minLines = 2,
                )
                TextButton(
                    enabled =
                        !state.busy &&
                            counterpart.isNotBlank() &&
                            shiftDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) &&
                            reason.isNotBlank(),
                    onClick = {
                        val own =
                            JSONObject()
                                .put("shiftName", ownShiftName)
                                .put("start", ownStart)
                                .put("end", ownEnd)
                                .toString()
                        val other =
                            JSONObject()
                                .put("shiftName", otherShiftName)
                                .put("start", otherStart)
                                .put("end", otherEnd)
                                .toString()
                        viewModel.submitShift(counterpart, shiftDate, own, other, reason)
                        showSubmit = false
                        reason = ""
                    },
                ) { Text("发起调班并请求对方确认", color = burgundy) }
            }
        } else {
            Spacer(Modifier.height(CulinarySpacing.lg))
            if (state.canReviewLeave || state.canReviewShift) {
                Text(
                    "申请概况　/　APPLICATION OVERVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 0.8.sp,
                )
                Spacer(Modifier.height(CulinarySpacing.md))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ApprovalMetric("待处理", state.summary.pending.toString())
                    ApprovalMetric("请假申请", state.summary.leavePending.toString())
                    ApprovalMetric("调班申请", state.summary.shiftPending.toString())
                    ApprovalMetric("已处理", state.summary.processed.toString())
                }
            } else {
                Text(
                    "我的申请　/　MY APPLICATIONS",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 0.8.sp,
                )
            }
            Spacer(Modifier.height(CulinarySpacing.lg))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
            ) {
                listOf("待处理", "已处理", "全部").forEach {
                    Text(
                        if (status == it) "· $it" else it,
                        modifier = Modifier.clickable { status = it },
                        color = if (status == it) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { viewModel.reload() }) { Text("刷新", color = burgundy) }
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = CulinarySpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg),
            ) {
                listOf("全部", "请假", "调班").forEach {
                    Text(
                        if (kind == it) "· $it" else it,
                        modifier = Modifier.clickable { kind = it },
                        color = if (kind == it) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (state.busy && state.requests.isEmpty()) {
                Text(
                    "正在读取申请记录…",
                    modifier = Modifier.padding(vertical = 28.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (visible.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (status == "待处理") "暂无待审批申请" else "暂无申请记录",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        state.message ?: "当前门店没有符合筛选条件的记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                visible.forEach { request ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selectedId = request.id }
                            .padding(vertical = CulinarySpacing.md),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(request.applicantName, fontWeight = FontWeight.SemiBold)
                            Text(
                                request.status.toStaffStatus(),
                                color =
                                    if (request.status in
                                        setOf("PENDING", "PENDING_APPROVAL", "WAITING_COUNTERPARTY")
                                    ) {
                                        burgundy
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (request.kind == "LEAVE") {
                                "请假申请 · ${request.leaveType.toLeaveLabel()}"
                            } else {
                                "调班申请 · ${request.counterpartyName ?: "交换对象"}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (request.kind == "LEAVE") {
                                "${request.startDate} — ${request.endDate}"
                            } else {
                                "${request.shiftDate} · ${request.applicantShift ?: ""}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            request.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            if (!state.message.isNullOrBlank()) {
                Text(
                    state.message!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(CulinarySpacing.xl))
    }

    if (rejectDialog && selected != null) {
        AlertDialog(
            onDismissRequest = { rejectDialog = false },
            title = { Text("驳回申请") },
            text = {
                OutlinedTextField(reviewNote, { reviewNote = it }, label = { Text("驳回理由（必填）") }, minLines = 2)
            },
            confirmButton = {
                TextButton(enabled = reviewNote.isNotBlank() && !state.busy, onClick = {
                    viewModel.review(selected, false, reviewNote)
                    rejectDialog = false
                    selectedId = null
                    reviewNote = ""
                }) { Text("确认驳回", color = burgundy) }
            },
            dismissButton = { TextButton(onClick = { rejectDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun StaffRequestDetail(
    request: StaffRequest,
    busy: Boolean,
    reviewNote: String,
    onReviewNote: (String) -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCancel: () -> Unit,
    currentAccountId: String?,
    canReview: Boolean,
) {
    val burgundy = MaterialTheme.colorScheme.secondary
    Column(Modifier.fillMaxWidth().padding(top = CulinarySpacing.lg)) {
        DetailLine("申请员工", request.applicantName)
        if (request.kind == "LEAVE") {
            DetailLine("请假类型", request.leaveType.toLeaveLabel())
            DetailLine("开始日期", request.startDate ?: "—")
            DetailLine("结束日期", request.endDate ?: "—")
        } else {
            DetailLine("交换对象", request.counterpartyName ?: "员工")
            DetailLine("调班日期", request.shiftDate ?: "—")
            DetailLine("申请人班次", request.applicantShift ?: "—")
            DetailLine("交换对象班次", request.counterpartyShift ?: "—")
            DetailLine(
                "对方确认",
                when (request.counterpartyResponse) {
                    "ACCEPTED" -> "已同意"
                    "DECLINED" -> "已拒绝"
                    else -> "等待确认"
                },
            )
        }
        DetailLine("申请原因", request.reason)
        DetailLine("申请时间", request.createdAt.toDateTime())
        if (!request.reviewNote.isNullOrBlank()) DetailLine("处理意见", request.reviewNote!!)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(CulinarySpacing.md))
        val isApplicant = request.applicantAccountId == currentAccountId
        val isCounterparty = request.counterpartyAccountId == currentAccountId
        when {
            request.kind == "SHIFT_CHANGE" && isCounterparty && request.status == "WAITING_COUNTERPARTY" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                    TextButton(
                        enabled = !busy,
                        onClick = onDecline,
                    ) { Text("拒绝交换", color = MaterialTheme.colorScheme.error) }
                    TextButton(enabled = !busy, onClick = onAccept) { Text("同意交换", color = burgundy) }
                }
            }
            isApplicant && request.status in setOf("PENDING", "WAITING_COUNTERPARTY", "PENDING_APPROVAL") -> {
                TextButton(
                    enabled = !busy,
                    onClick = onCancel,
                ) { Text("撤回申请", color = MaterialTheme.colorScheme.error) }
            }
            canReview && (request.status == "PENDING" || request.status == "PENDING_APPROVAL") -> {
                OutlinedTextField(
                    reviewNote,
                    onReviewNote,
                    Modifier.fillMaxWidth(),
                    label = { Text("审批意见（驳回时必填）") },
                    minLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                    TextButton(
                        enabled = !busy,
                        onClick = onReject,
                    ) { Text("驳回", color = MaterialTheme.colorScheme.error) }
                    TextButton(enabled = !busy, onClick = onApprove) { Text("批准", color = burgundy) }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(
    label: String,
    value: String,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ApprovalMetric(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun String?.toLeaveLabel() =
    when (this) {
        "ANNUAL" -> "年假"
        "SICK" -> "病假"
        "PERSONAL" -> "事假"
        "UNPAID" -> "无薪假"
        else -> "其他"
    }

private fun String.toStaffStatus() =
    when (this) {
        "PENDING" -> "待审批"
        "WAITING_COUNTERPARTY" -> "等待对方确认"
        "PENDING_APPROVAL" -> "待审批"
        "APPROVED" -> "已批准"
        "REJECTED" -> "已驳回"
        "COUNTERPARTY_DECLINED" -> "对方拒绝"
        "CANCELLED" -> "已撤回"
        else -> this
    }

private fun Long.toDateTime(): String =
    runCatching {
        DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(this))
    }.getOrDefault("—")
