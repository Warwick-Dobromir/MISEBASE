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
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.EmployeeDirectoryEntry
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.model.MembershipStatus
import com.culinary.core.domain.model.WorkNotification
import com.culinary.core.domain.model.WorkTask
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.repository.WorkHubRepository
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class WorkHubUiState(
    val snapshot: IdentitySnapshot? = null,
    val notifications: List<WorkNotification> = emptyList(),
    val tasks: List<WorkTask> = emptyList(),
    val employees: List<EmployeeDirectoryEntry> = emptyList(),
    val loading: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
) {
    val canManage: Boolean get() =
        snapshot
            ?.permissionsForCurrentWorkspace(System.currentTimeMillis())
            ?.let { "members.manage" in it || "organization.manage" in it } == true
}

@HiltViewModel
class WorkHubViewModel
    @Inject
    constructor(
        private val repository: WorkHubRepository,
        private val identityRepository: IdentityRepository,
        private val identityCoordinator: IdentitySessionCoordinator,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(WorkHubUiState())
        val uiState = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                identityRepository.observeActiveSnapshot().collect {
                    _uiState.value =
                        _uiState.value.copy(
                            snapshot = it,
                        )
                }
            }
        }

        fun loadNotifications() =
            load {
                _uiState.value =
                    _uiState.value.copy(notifications = repository.listNotifications())
            }

        fun loadTasks() =
            load {
                val snapshot = _uiState.value.snapshot ?: identityRepository.getActiveSnapshot()
                if (snapshot != null) _uiState.value = _uiState.value.copy(snapshot = snapshot)
                val org = snapshot?.session?.organizationId
                val store = snapshot?.session?.storeId
                val employees =
                    if (snapshot != null && org != null) {
                        when (val result = identityCoordinator.listEmployees(org, store)) {
                            is Outcome.Success -> result.value
                            is Outcome.Failure -> emptyList()
                        }
                    } else {
                        emptyList()
                    }
                _uiState.value = _uiState.value.copy(tasks = repository.listTasks(), employees = employees)
            }

        fun markRead(id: String) {
            viewModelScope.launch {
                runCatching { repository.markNotificationRead(id) }
                    .onSuccess { loadNotifications() }
                    .onFailure { _uiState.value = _uiState.value.copy(message = it.message ?: "无法更新已读状态") }
            }
        }

        fun createNotification(
            title: String,
            body: String,
            category: String,
        ) {
            val snapshot = _uiState.value.snapshot ?: return
            val org = snapshot.session.organizationId ?: return
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(busy = true, message = null)
                runCatching {
                    repository.createNotification(
                        org.value,
                        snapshot.session.storeId?.value,
                        null,
                        category,
                        title,
                        body,
                    )
                }.onSuccess {
                    _uiState.value = _uiState.value.copy(busy = false, message = "通知已发布")
                    loadNotifications()
                }.onFailure { _uiState.value = _uiState.value.copy(busy = false, message = it.message ?: "发布失败") }
            }
        }

        fun createTask(
            assignee: String,
            category: String,
            title: String,
            description: String,
        ) {
            val snapshot = _uiState.value.snapshot ?: return
            val org = snapshot.session.organizationId ?: return
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(busy = true, message = null)
                runCatching {
                    repository.createTask(
                        org.value,
                        snapshot.session.storeId?.value,
                        assignee,
                        category,
                        title,
                        description,
                        null,
                    )
                }.onSuccess {
                    _uiState.value = _uiState.value.copy(busy = false, message = "事项已发送")
                    loadTasks()
                }.onFailure { _uiState.value = _uiState.value.copy(busy = false, message = it.message ?: "创建事项失败") }
            }
        }

        fun submitTask(
            id: String,
            note: String?,
        ) = taskAction("已提交") { repository.submitTask(id, note) }

        fun reviewTask(
            id: String,
            approve: Boolean,
            note: String?,
        ) = taskAction(if (approve) "已通过" else "已退回修改") { repository.reviewTask(id, approve, note) }

        fun cancelTask(id: String) = taskAction("已撤回") { repository.cancelTask(id) }

        private fun taskAction(
            success: String,
            action: suspend () -> Unit,
        ) {
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(busy = true, message = null)
                runCatching { action() }
                    .onSuccess {
                        _uiState.value = _uiState.value.copy(busy = false, message = success)
                        loadTasks()
                    }.onFailure { _uiState.value = _uiState.value.copy(busy = false, message = it.message ?: "操作失败") }
            }
        }

        private fun load(action: suspend () -> Unit) {
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(loading = true, message = null)
                runCatching { action() }
                    .onSuccess {
                        _uiState.value = _uiState.value.copy(loading = false)
                    }.onFailure {
                        _uiState.value =
                            _uiState.value.copy(
                                loading = false,
                                message = it.message ?: "暂时无法加载，请稍后重试",
                            )
                    }
            }
        }
    }

@Composable
fun WorkNotificationsRoute(
    onBack: () -> Unit,
    viewModel: WorkHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<WorkNotification?>(null) }
    var composing by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("ANNOUNCEMENT") }
    var filter by rememberSaveable { mutableStateOf("全部") }
    LaunchedEffect(Unit) { viewModel.loadNotifications() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(
                rememberScrollState(),
            ).padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        WorkHubHeader(if (selected == null) "工作通知" else "通知详情") {
            if (selected != null) selected = null else onBack()
        }
        if (selected != null) {
            val item = selected!!
            WorkHubMeta("${notificationCategory(item.category)} · ${workTime(item.createdAt)}")
            Text(item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            WorkHubMeta("发布人：${item.senderName}")
            HorizontalDivider(
                Modifier.padding(vertical = CulinarySpacing.md),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Text(item.body.ifBlank { "无补充内容" }, style = MaterialTheme.typography.bodyLarge)
            WorkHubAction("返回通知列表") { selected = null }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "组织与工作空间动态",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.canManage) WorkHubAction(if (composing) "收起发布" else "发布通知") { composing = !composing }
            }
            if (composing && state.canManage) {
                WorkHubInput("通知标题", title, { title = it })
                WorkHubInput("通知内容", body, { body = it }, true)
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                    WorkHubAction(if (category == "ANNOUNCEMENT") "· 公告" else "公告") { category = "ANNOUNCEMENT" }
                    WorkHubAction(if (category == "ORGANIZATION") "· 组织动态" else "组织动态") { category = "ORGANIZATION" }
                }
                WorkHubAction("发布", !state.busy && title.isNotBlank()) {
                    viewModel.createNotification(title, body, category)
                    title = ""
                    body = ""
                    composing = false
                }
                HorizontalDivider(
                    Modifier.padding(vertical = CulinarySpacing.md),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                listOf("全部", "未读").forEach { WorkHubAction(if (filter == it) "· $it" else it) { filter = it } }
            }
            if (state.loading) Text("正在加载通知…", style = MaterialTheme.typography.bodyMedium)
            val items = state.notifications.filter { filter != "未读" || it.readAt == null }
            if (!state.loading && items.isEmpty()) WorkHubEmpty("暂无工作通知", "组织公告和工作动态会显示在这里。")
            items.forEach { item ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            selected = item
                            if (item.readAt == null) viewModel.markRead(item.id)
                        }.padding(vertical = CulinarySpacing.md),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.readAt == null) Text("•", color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            notificationCategory(item.category),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            workTime(item.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight =
                            if (item.readAt ==
                                null
                            ) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                    )
                    if (item.body.isNotBlank()) {
                        Text(
                            item.body,
                            maxLines = 2,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            state.message?.let { WorkHubMeta(it) }
        }
        Spacer(Modifier.height(CulinarySpacing.xl))
    }
}

@Composable
fun PendingTasksRoute(
    onBack: () -> Unit,
    viewModel: WorkHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val me =
        state.snapshot
            ?.account
            ?.id
            ?.value
    var selected by remember { mutableStateOf<WorkTask?>(null) }
    var composing by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("待我处理") }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("GENERAL") }
    var assignee by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.loadTasks() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(
                rememberScrollState(),
            ).padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        WorkHubHeader(if (selected == null) "待处理事项" else "事项详情") {
            if (selected != null) {
                selected = null
                note = ""
            } else {
                onBack()
            }
        }
        if (selected != null) {
            val task = selected!!
            val mine = task.assigneeId == me
            WorkHubMeta("${taskCategory(task.category)} · ${taskStatus(task.status)}")
            Text(task.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(CulinarySpacing.sm))
            Text(task.description.ifBlank { "无补充说明" }, style = MaterialTheme.typography.bodyLarge)
            WorkHubMeta("发起人：${task.creatorName} · 处理人：${task.assigneeName}")
            WorkHubMeta("创建时间：${workTime(task.createdAt)}")
            task.resolutionNote?.takeIf { it.isNotBlank() }?.let { WorkHubMeta("处理意见：$it") }
            HorizontalDivider(
                Modifier.padding(vertical = CulinarySpacing.md),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            if (mine && task.status in setOf("OPEN", "REJECTED")) {
                WorkHubInput("提交说明（可选）", note, { note = it }, true)
                WorkHubAction(if (task.status == "REJECTED") "重新提交" else "提交完成", !state.busy) {
                    viewModel.submitTask(task.id, note.takeIf { it.isNotBlank() })
                    selected = null
                    note = ""
                }
            } else if (!mine && task.status == "SUBMITTED") {
                WorkHubInput("审核意见（可选）", note, { note = it }, true)
                Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                    WorkHubAction("退回修改", !state.busy) {
                        viewModel.reviewTask(task.id, false, note.takeIf { it.isNotBlank() })
                        selected = null
                        note =
                            ""
                    }
                    WorkHubAction("通过", !state.busy) {
                        viewModel.reviewTask(task.id, true, note.takeIf { it.isNotBlank() })
                        selected = null
                        note = ""
                    }
                }
            } else if (!mine && task.status in setOf("OPEN", "REJECTED")) {
                WorkHubAction("撤回事项", !state.busy) {
                    viewModel.cancelTask(task.id)
                    selected = null
                }
            }
            WorkHubAction("返回事项列表") {
                selected = null
                note = ""
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "事项流转与处理记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.canManage) WorkHubAction(if (composing) "收起新建" else "新建事项") { composing = !composing }
            }
            if (composing && state.canManage) {
                WorkHubInput("事项标题", title, { title = it })
                WorkHubInput("具体要求", description, { description = it }, true)
                WorkHubSectionLabel("事项类型")
                listOf(
                    "GENERAL" to "普通事项",
                    "PROFILE_CONFIRMATION" to "档案确认",
                    "PERMISSION_REQUEST" to "权限申请",
                    "ROLE_CHANGE" to "岗位变更",
                    "MEMBERSHIP_CHANGE" to "成员变更",
                    "OTHER" to "其他",
                ).forEach { (value, label) ->
                    WorkHubAction(if (category == value) "· $label" else label) { category = value }
                }
                WorkHubSectionLabel("指派给")
                state.employees
                    .filter { it.membership.status == MembershipStatus.ACTIVE && it.account.id.value != me }
                    .forEach { employee ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    assignee = employee.account.id.value
                                }.padding(vertical = CulinarySpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (assignee ==
                                    employee.account.id.value
                                ) {
                                    "●"
                                } else {
                                    "○"
                                },
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(CulinarySpacing.sm))
                            Column(Modifier.weight(1f)) {
                                Text(employee.account.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    employee.roles
                                        .joinToString(" · ") {
                                            it.name
                                        }.ifBlank {
                                            "未分配岗位"
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                WorkHubAction("发送事项", !state.busy && title.isNotBlank() && assignee != null) {
                    viewModel.createTask(assignee!!, category, title, description)
                    title = ""
                    description = ""
                    assignee = null
                    composing = false
                }
                HorizontalDivider(
                    Modifier.padding(vertical = CulinarySpacing.md),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CulinarySpacing.lg)) {
                listOf("待我处理", "我发起的", "全部").forEach {
                    WorkHubAction(
                        if (filter ==
                            it
                        ) {
                            "· $it"
                        } else {
                            it
                        },
                    ) { filter = it }
                }
            }
            if (state.loading) Text("正在加载事项…", style = MaterialTheme.typography.bodyMedium)
            val items =
                state.tasks.filter { task ->
                    when (filter) {
                        "待我处理" -> task.assigneeId == me && task.status in setOf("OPEN", "REJECTED")
                        "我发起的" -> task.creatorId == me
                        else -> true
                    }
                }
            if (!state.loading && items.isEmpty()) WorkHubEmpty("暂无待处理事项", "收到指派或发起工作事项后，会在这里显示。")
            items.forEach { task ->
                Column(Modifier.fillMaxWidth().clickable { selected = task }.padding(vertical = CulinarySpacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            taskCategory(task.category),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            taskStatus(task.status),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    Text(
                        if (task.assigneeId ==
                            me
                        ) {
                            "发起人：${task.creatorName}"
                        } else {
                            "处理人：${task.assigneeName}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        workTime(task.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            state.message?.let { WorkHubMeta(it) }
        }
        Spacer(Modifier.height(CulinarySpacing.xl))
    }
}

@Composable
private fun WorkHubHeader(
    title: String,
    onBack: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            CulinaryIcons.Back,
            contentDescription = "返回",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onBack).padding(end = CulinarySpacing.md),
        )
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable private fun WorkHubMeta(text: String) {
    Text(
        text,
        modifier = Modifier.padding(vertical = CulinarySpacing.xs),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable private fun WorkHubSectionLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = CulinarySpacing.md, bottom = CulinarySpacing.xs),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WorkHubInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    multiline: Boolean = false,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            value,
            onChange,
            modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            singleLine = !multiline,
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        "输入内容",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                inner()
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun WorkHubAction(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Text(
        text,
        Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = CulinarySpacing.sm),
        style = MaterialTheme.typography.bodyMedium,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Medium,
    )
}

@Composable private fun WorkHubEmpty(
    title: String,
    description: String,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(CulinarySpacing.xs))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun notificationCategory(value: String) =
    when (value) {
        "ANNOUNCEMENT" -> "公告"
        "ORGANIZATION" -> "组织动态"
        "TASK" -> "待处理事项"
        else -> "系统通知"
    }

private fun taskCategory(value: String) =
    when (value) {
        "PROFILE_CONFIRMATION" -> "档案确认"
        "PERMISSION_REQUEST" -> "权限申请"
        "ROLE_CHANGE" -> "岗位变更"
        "MEMBERSHIP_CHANGE" -> "成员变更"
        "OTHER" -> "其他"
        else -> "普通事项"
    }

private fun taskStatus(value: String) =
    when (value) {
        "OPEN" -> "待处理"
        "SUBMITTED" -> "待审核"
        "APPROVED" -> "已通过"
        "REJECTED" -> "退回修改"
        "CANCELLED" -> "已撤回"
        else -> value
    }

private fun workTime(value: Long) = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(Date(value))
