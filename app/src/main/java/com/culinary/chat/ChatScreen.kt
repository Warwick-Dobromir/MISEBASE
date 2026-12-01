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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.core.domain.model.ChatConversation
import com.culinary.core.domain.model.ChatMessage
import com.culinary.core.domain.model.ConversationKind
import com.culinary.core.domain.model.MessageDeliveryState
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
        AlertDialog(
            onDismissRequest = { showNewConversation = false; selectedPeople = emptySet(); peopleQuery = "" },
            title = { Text("新建会话") },
            text = {
                Column {
                    OutlinedTextField(
                        value = peopleQuery,
                        onValueChange = { peopleQuery = it; viewModel.searchPeople(it) },
                        label = { Text("搜索组织或门店成员") },
                        singleLine = true,
                    )
                    if (selectedPeople.size > 1) {
                        OutlinedTextField(value = groupTitle, onValueChange = { groupTitle = it },
                            label = { Text("群组名称") }, singleLine = true)
                    }
                    LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(state.people, key = { it.accountId.value }) { person ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedPeople = if (person.accountId.value in selectedPeople) {
                                        selectedPeople - person.accountId.value
                                    } else selectedPeople + person.accountId.value
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(if (person.accountId.value in selectedPeople) "✓" else "○")
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(person.displayName)
                                    Text(person.roles.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = selectedPeople.isNotEmpty() &&
                    (selectedPeople.size == 1 || groupTitle.isNotBlank()),
                    onClick = {
                        val group = selectedPeople.size > 1
                        viewModel.createConversation(selectedPeople, groupTitle, group) { id ->
                            showNewConversation = false
                            selectedPeople = emptySet()
                            peopleQuery = ""
                            onOpenConversation(id)
                        }
                    }) { Text(if (selectedPeople.size > 1) "创建群组" else "开始私聊") }
            },
            dismissButton = { TextButton(onClick = { showNewConversation = false }) { Text("取消") } },
        )
    }
    Column(
        modifier = Modifier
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
        Text("新建", color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { showNewConversation = true }.padding(top = CulinarySpacing.lg, bottom = CulinarySpacing.md))
        }
        OutlinedTextField(
            value = messageQuery,
            onValueChange = { messageQuery = it; viewModel.searchMessages(it) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("搜索消息") },
        )
        when {
            state.loading -> CircularProgressIndicator(modifier = Modifier.size(22.dp))
            messageQuery.trim().length >= 2 -> LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(state.searchResults, key = { it.messageId.value }) { result ->
                    Column(modifier = Modifier.fillMaxWidth().clickable { onOpenConversation(result.conversationId.value) }
                        .padding(vertical = CulinarySpacing.md)) {
                        Text(result.conversationTitle ?: "会话", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary)
                        Text(result.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(formatChatTime(result.createdAt), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            !state.signedIn -> EmptyChatState("登录后可使用内部通讯")
            state.conversations.isEmpty() -> EmptyChatState(
                "当前工作空间暂无会话",
                "私聊与工作群组建立后，会在这里保留本机可查看的消息记录。",
            )
            else -> LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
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

@Composable
private fun ConversationRow(
    conversation: ChatConversation,
    onClick: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (conversation.kind == ConversationKind.WORKSPACE_GROUP) "群" else "私",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(top = 13.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.width(CulinarySpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation.title?.takeIf { it.isNotBlank() }
                        ?: if (conversation.kind == ConversationKind.DIRECT) "私聊" else "工作群组",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = when (conversation.kind) {
                        ConversationKind.DIRECT -> "全局账号私聊 · ${conversation.participantAccountIds.size} 位成员"
                        ConversationKind.WORKSPACE_GROUP -> if (conversation.storeId == null) {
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
        modifier = Modifier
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
fun ChatDetailRoute(
    viewModel: ChatDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier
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
                color = if (draft.isBlank() || state.currentAccountId == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = draft.isNotBlank() && state.currentAccountId != null) {
                        viewModel.sendMessage(draft)
                        draft = ""
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = 5.dp),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(
                    if (isMine) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(message.body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (isMine) {
                Text(
                    text = when (message.state) {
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
