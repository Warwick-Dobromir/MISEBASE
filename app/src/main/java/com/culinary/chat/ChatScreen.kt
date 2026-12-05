package com.culinary.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.CulinarySearchField
import com.culinary.core.designsystem.component.CulinaryTextField
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.ChatConversation
import com.culinary.core.domain.model.ChatMessage
import com.culinary.core.domain.model.ConversationKind
import com.culinary.core.domain.model.MessageDeliveryState
import com.culinary.settings.demoShifts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatRoute(
    onOpenConversation: (String) -> Unit,
    viewModel: ChatListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showNewConversation by rememberSaveable { mutableStateOf(false) }
    var peopleQuery by rememberSaveable { mutableStateOf("") }
    var groupTitle by rememberSaveable { mutableStateOf("") }
    var messageQuery by rememberSaveable { mutableStateOf("") }
    var selectedPeople by rememberSaveable { mutableStateOf(setOf<String>()) }

    if (showNewConversation) {
        NewConversationScreen(
            state = state,
            query = peopleQuery,
            onQueryChange = {
                peopleQuery = it
                viewModel.searchPeople(it)
            },
            selectedPeople = selectedPeople,
            onTogglePerson = { id ->
                selectedPeople = if (id in selectedPeople) selectedPeople - id else selectedPeople + id
            },
            groupTitle = groupTitle,
            onGroupTitleChange = { groupTitle = it },
            onBack = {
                showNewConversation = false
                selectedPeople = emptySet()
                peopleQuery = ""
                groupTitle = ""
            },
            onCreate = {
                val realIds = selectedPeople.filterNot { it.startsWith("demo:") }.toSet()
                viewModel.createConversation(realIds, groupTitle, realIds.size > 1) { id ->
                    showNewConversation = false
                    selectedPeople = emptySet()
                    peopleQuery = ""
                    groupTitle = ""
                    onOpenConversation(id)
                }
            },
        )
    } else {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = CulinarySpacing.pageHorizontal),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "会话",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.md),
                )
                Text(
                    "新建",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier =
                        Modifier
                            .clickable {
                                showNewConversation = true
                                viewModel.searchPeople("")
                            }.padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.md),
                )
            }
            CulinarySearchField(
                value = messageQuery,
                onValueChange = {
                    messageQuery = it
                    viewModel.searchMessages(it)
                },
                placeholder = "搜索消息",
            )
            when {
                state.loading -> CircularProgressIndicator(modifier = Modifier.size(22.dp))
                messageQuery.trim().length >= 2 ->
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(state.searchResults, key = { it.messageId.value }) { result ->
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenConversation(result.conversationId.value) }
                                        .padding(vertical = CulinarySpacing.md),
                            ) {
                                Text(
                                    result.conversationTitle ?: "会话",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    result.body,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    formatChatTime(result.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                !state.signedIn -> EmptyChatState("登录后可使用内部通讯")
                state.conversations.isEmpty() ->
                    EmptyChatState(
                        "当前工作空间暂无会话",
                        "私聊与工作群组建立后，会在这里保留本机可查看的消息记录。",
                    )
                else ->
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(state.conversations, key = { it.id.value }) { conversation ->
                            ConversationRow(
                                conversation = conversation,
                                onClick = { onOpenConversation(conversation.id.value) },
                            )
                        }
                    }
            }
            state.error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = CulinarySpacing.sm),
                )
            }
        }
    }
}

private val demoChatEmployees =
    demoShifts
        .filter { it.dateIndex == 0 && it.employee != "林在川" && it.shiftName != "休息" }
        .distinctBy { it.employee }
        .map { shift ->
            DemoChatEmployee(
                id = "demo:${shift.id}",
                name = shift.employee,
                position = shift.position,
                department = shift.department,
                shift = if (shift.start == "—") shift.shiftName else "${shift.shiftName} · ${shift.start}–${shift.end}",
            )
        }

private data class DemoChatEmployee(
    val id: String,
    val name: String,
    val position: String,
    val department: String,
    val shift: String,
)

@Composable
private fun NewConversationScreen(
    state: ChatListUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedPeople: Set<String>,
    onTogglePerson: (String) -> Unit,
    groupTitle: String,
    onGroupTitleChange: (String) -> Unit,
    onBack: () -> Unit,
    onCreate: () -> Unit,
) {
    val normalizedQuery = query.trim()
    val demoPeople =
        demoChatEmployees.filter {
            normalizedQuery.isBlank() ||
                it.name.contains(normalizedQuery, ignoreCase = true) ||
                it.position.contains(normalizedQuery, ignoreCase = true) ||
                it.department.contains(normalizedQuery, ignoreCase = true)
        }
    val realPeople =
        state.people.filter { person ->
            normalizedQuery.isBlank() ||
                person.displayName.contains(normalizedQuery, ignoreCase = true) ||
                person.roles.any { it.contains(normalizedQuery, ignoreCase = true) }
        }
    val hasDemoSelection = selectedPeople.any { it.startsWith("demo:") }
    val canCreate =
        selectedPeople.isNotEmpty() &&
            !hasDemoSelection &&
            (selectedPeople.size == 1 || groupTitle.isNotBlank())

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.clickable(onClick = onBack).padding(end = CulinarySpacing.md),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "新建会话",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "NEW CONVERSATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    letterSpacing = 1.2.sp,
                )
            }
            Text(
                "取消",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable(onClick = onBack).padding(start = CulinarySpacing.sm),
            )
        }
        CulinaryRule()
        Text(
            "选择成员",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.sm),
        )
        CulinarySearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "搜索姓名或岗位",
        )

        if (selectedPeople.isNotEmpty()) {
            Text(
                "已选择 ${selectedPeople.size} 人",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = CulinarySpacing.md, bottom = CulinarySpacing.xs),
            )
            if (selectedPeople.size > 1) {
                CulinaryTextField(
                    value = groupTitle,
                    onValueChange = onGroupTitleChange,
                    label = "群组名称",
                    singleLine = true,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(bottom = CulinarySpacing.md),
        ) {
            item {
                Text(
                    "组织 / 门店成员",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.xs),
                )
            }
            if (realPeople.isEmpty()) {
                item {
                    Text(
                        "当前没有匹配的正式成员",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = CulinarySpacing.md),
                    )
                }
            } else {
                items(realPeople, key = { it.accountId.value }) { person ->
                    ChatPersonRow(
                        name = person.displayName,
                        role = person.roles.joinToString(" · ").ifBlank { "组织成员" },
                        meta = "正式成员",
                        selected = person.accountId.value in selectedPeople,
                        demo = false,
                        onClick = { onTogglePerson(person.accountId.value) },
                    )
                }
            }
            item {
                Text(
                    "排班样例人员",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.xs),
                )
                Text(
                    "演示数据 · 与排班管理共用样例；林在川为当前账号样例",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = CulinarySpacing.xs),
                )
            }
            items(demoPeople, key = { it.id }) { person ->
                ChatPersonRow(
                    name = person.name,
                    role = "${person.department} · ${person.position}",
                    meta = person.shift,
                    selected = person.id in selectedPeople,
                    demo = true,
                    onClick = { onTogglePerson(person.id) },
                )
            }
            if (demoPeople.isEmpty() && realPeople.isEmpty()) {
                item {
                    Text(
                        "没有找到匹配人员",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = CulinarySpacing.lg),
                    )
                }
            }
        }

        CulinaryRule()
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (hasDemoSelection) {
                        "演示人员仅供界面预览"
                    } else if (selectedPeople.size > 1) {
                        "创建工作群组"
                    } else {
                        "开始一对一私聊"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (hasDemoSelection) "请选择正式成员，才能创建真实会话" else "已选择 ${selectedPeople.size} 人",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (selectedPeople.size > 1) "创建群组" else "开始私聊",
                style = MaterialTheme.typography.labelLarge,
                color =
                    if (canCreate) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier =
                    Modifier
                        .clickable(enabled = canCreate, onClick = onCreate)
                        .padding(start = CulinarySpacing.md, top = CulinarySpacing.sm, bottom = CulinarySpacing.sm),
            )
        }
    }
}

@Composable
private fun ChatPersonRow(
    name: String,
    role: String,
    meta: String,
    selected: Boolean,
    demo: Boolean,
    onClick: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    role,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    meta,
                    style = MaterialTheme.typography.labelSmall,
                    color =
                        if (demo) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            Text(
                if (selected) "✓" else "＋",
                style = MaterialTheme.typography.titleMedium,
                color =
                    if (selected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.padding(start = CulinarySpacing.md),
            )
        }
        CulinaryRule()
    }
}

@Composable
private fun ConversationRow(
    conversation: ChatConversation,
    onClick: () -> Unit,
) {
    Column {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (conversation.kind == ConversationKind.WORKSPACE_GROUP) "群" else "私",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(top = 13.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.width(CulinarySpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        conversation.title?.takeIf { it.isNotBlank() }
                            ?: if (conversation.kind == ConversationKind.DIRECT) "私聊" else "工作群组",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text =
                        when (conversation.kind) {
                            ConversationKind.DIRECT -> "全局账号私聊 · ${conversation.participantAccountIds.size} 位成员"
                            ConversationKind.WORKSPACE_GROUP ->
                                if (conversation.storeId == null) {
                                    "组织群组"
                                } else {
                                    "门店群组"
                                }
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = formatChatTime(conversation.updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun EmptyChatState(
    title: String,
    description: String = "会话与消息记录会显示在这里。",
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ChatDetailRoute(viewModel: ChatDetailViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
        ) {
            items(state.messages, key = { it.id.value }) { message ->
                MessageRow(message, isMine = message.senderAccountId.value == state.currentAccountId)
            }
        }
        state.error?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal, vertical = 4.dp),
            )
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier =
                    Modifier
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                decorationBox = { inner ->
                    if (draft.isEmpty()) {
                        Text("输入消息", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    inner()
                },
            )
            Spacer(Modifier.width(CulinarySpacing.sm))
            Text(
                text = "发送",
                color =
                    if (draft.isBlank() || state.currentAccountId == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = draft.isNotBlank() && state.currentAccountId != null) {
                            viewModel.sendMessage(draft)
                            draft = ""
                        }.padding(horizontal = 12.dp, vertical = 10.dp),
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun MessageRow(
    message: ChatMessage,
    isMine: Boolean,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = 5.dp),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = 280.dp)
                    .background(
                        if (isMine) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        RoundedCornerShape(14.dp),
                    ).padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(message.body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (isMine) {
                Text(
                    text =
                        when (message.state) {
                            MessageDeliveryState.PENDING -> "待发送"
                            MessageDeliveryState.FAILED -> "发送失败"
                            MessageDeliveryState.SENT -> "已发送"
                            MessageDeliveryState.DELIVERED -> "已送达"
                            MessageDeliveryState.READ -> "已读"
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End).padding(top = 3.dp),
                )
            }
        }
    }
}

private fun formatChatTime(epochMillis: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(epochMillis))
