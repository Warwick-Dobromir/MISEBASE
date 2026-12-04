package com.culinary.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Clock
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.AccountId
import com.culinary.core.domain.model.AccountStatus
import com.culinary.core.domain.model.ChatConversation
import com.culinary.core.domain.model.ChatMessage
import com.culinary.core.domain.model.ChatPerson
import com.culinary.core.domain.model.ChatSearchResult
import com.culinary.core.domain.model.ConversationId
import com.culinary.core.domain.model.ConversationKind
import com.culinary.core.domain.model.MessageDeliveryState
import com.culinary.core.domain.model.MessageId
import com.culinary.core.domain.model.OrganizationId
import com.culinary.core.domain.model.StoreId
import com.culinary.core.domain.repository.ChatRepository
import com.culinary.core.domain.repository.IdentityRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatListUiState(
    val loading: Boolean = true,
    val signedIn: Boolean = false,
    val conversations: List<ChatConversation> = emptyList(),
    val error: String? = null,
    val people: List<ChatPerson> = emptyList(),
    val creating: Boolean = false,
    val searchResults: List<ChatSearchResult> = emptyList(),
)

@HiltViewModel
class ChatListViewModel
    @Inject
    constructor(
        private val chatRepository: ChatRepository,
        private val identityRepository: IdentityRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ChatListUiState())
        val uiState: StateFlow<ChatListUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                identityRepository.observeActiveSnapshot().collectLatest { snapshot ->
                    if (snapshot == null || snapshot.account.status != AccountStatus.ACTIVE) {
                        _uiState.value = ChatListUiState(loading = false)
                    } else {
                        _uiState.value = ChatListUiState(loading = true, signedIn = true)
                        val workspaceLeaseValid = snapshot.session.allowsOfflineAccess(clock.now().toEpochMilli())
                        chatRepository.refreshConversations(
                            snapshot.account.id.value,
                            snapshot.session.organizationId
                                ?.value
                                .takeIf { workspaceLeaseValid },
                            snapshot.session.storeId
                                ?.value
                                .takeIf { workspaceLeaseValid },
                        )
                        chatRepository.retryPendingMessages()
                        viewModelScope.launch {
                            while (true) {
                                delay(20000)
                                chatRepository.refreshConversations(
                                    snapshot.account.id.value,
                                    snapshot.session.organizationId
                                        ?.value
                                        .takeIf { workspaceLeaseValid },
                                    snapshot.session.storeId
                                        ?.value
                                        .takeIf { workspaceLeaseValid },
                                )
                            }
                        }
                        chatRepository
                            .observeConversations(
                                accountId = snapshot.account.id.value,
                                organizationId =
                                    snapshot.session.organizationId
                                        ?.value
                                        .takeIf { workspaceLeaseValid },
                                storeId =
                                    snapshot.session.storeId
                                        ?.value
                                        .takeIf { workspaceLeaseValid },
                            ).collect { conversations ->
                                _uiState.value =
                                    ChatListUiState(
                                        loading = false,
                                        signedIn = true,
                                        conversations = conversations,
                                    )
                            }
                    }
                }
            }
        }

        fun searchPeople(query: String) {
            viewModelScope.launch {
                val snapshot = identityRepository.getActiveSnapshot() ?: return@launch
                val org = snapshot.session.organizationId?.value ?: return@launch
                when (val result = chatRepository.searchPeople(org, snapshot.session.storeId?.value, query)) {
                    is Outcome.Success -> _uiState.update { it.copy(people = result.value, error = null) }
                    is Outcome.Failure -> _uiState.update { it.copy(error = result.error.messageForChat()) }
                }
            }
        }

        fun searchMessages(query: String) {
            viewModelScope.launch {
                if (query.trim().length < 2) {
                    _uiState.update { it.copy(searchResults = emptyList()) }
                    return@launch
                }
                val snapshot = identityRepository.getActiveSnapshot() ?: return@launch
                val org = snapshot.session.organizationId?.value ?: return@launch
                when (val result = chatRepository.searchMessages(org, snapshot.session.storeId?.value, query)) {
                    is Outcome.Success -> _uiState.update { it.copy(searchResults = result.value, error = null) }
                    is Outcome.Failure -> _uiState.update { it.copy(error = result.error.messageForChat()) }
                }
            }
        }

        fun createConversation(
            personIds: Set<String>,
            title: String,
            group: Boolean,
            onCreated: (String) -> Unit,
        ) {
            viewModelScope.launch {
                val snapshot = identityRepository.getActiveSnapshot() ?: return@launch
                val orgId = snapshot.session.organizationId?.value
                if (orgId.isNullOrBlank()) {
                    _uiState.update { it.copy(error = "请先选择有效的工作空间") }
                    return@launch
                }
                val now = clock.now().toEpochMilli()
                val conversation =
                    ChatConversation(
                        id =
                            ConversationId(
                                java.util.UUID
                                    .randomUUID()
                                    .toString(),
                            ),
                        kind = if (group) ConversationKind.WORKSPACE_GROUP else ConversationKind.DIRECT,
                        title = if (group) title.trim() else null,
                        participantAccountIds = (personIds + snapshot.account.id.value).map(::AccountId).toSet(),
                        organizationId = if (group) OrganizationId(orgId) else null,
                        storeId =
                            if (group) {
                                snapshot.session.storeId
                                    ?.value
                                    ?.let(::StoreId)
                            } else {
                                null
                            },
                        createdBy = snapshot.account.id,
                        createdAt = now,
                        updatedAt = now,
                    )
                when (val result = chatRepository.createConversation(conversation)) {
                    is Outcome.Success -> {
                        _uiState.update { it.copy(people = emptyList(), error = null) }
                        onCreated(result.value.id.value)
                    }
                    is Outcome.Failure -> _uiState.update { it.copy(error = result.error.messageForChat()) }
                }
            }
        }
    }

data class ChatDetailUiState(
    val currentAccountId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class ChatDetailViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val chatRepository: ChatRepository,
        private val identityRepository: IdentityRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val conversationId = ConversationId(checkNotNull(savedStateHandle["conversationId"]))
        private val _uiState = MutableStateFlow(ChatDetailUiState())
        val uiState: StateFlow<ChatDetailUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                identityRepository.observeActiveSnapshot().collectLatest { snapshot ->
                    if (snapshot == null || snapshot.account.status != AccountStatus.ACTIVE) {
                        _uiState.update { it.copy(currentAccountId = null, messages = emptyList()) }
                    } else {
                        val workspaceLeaseValid = snapshot.session.allowsOfflineAccess(clock.now().toEpochMilli())
                        _uiState.update { it.copy(currentAccountId = snapshot.account.id.value) }
                        chatRepository.refreshConversation(conversationId)
                        chatRepository.markConversationRead(conversationId)
                        viewModelScope.launch {
                            while (true) {
                                delay(7000)
                                chatRepository.refreshConversation(conversationId)
                                chatRepository.markConversationRead(conversationId)
                            }
                        }
                        chatRepository
                            .observeMessages(
                                conversationId = conversationId,
                                accountId = snapshot.account.id.value,
                                organizationId =
                                    snapshot.session.organizationId
                                        ?.value
                                        .takeIf { workspaceLeaseValid },
                                storeId =
                                    snapshot.session.storeId
                                        ?.value
                                        .takeIf { workspaceLeaseValid },
                            ).collect { messages ->
                                _uiState.update { it.copy(messages = messages) }
                            }
                    }
                }
            }
        }

        fun sendMessage(rawBody: String) {
            val body = rawBody.trim()
            if (body.isEmpty()) return
            viewModelScope.launch {
                val snapshot = identityRepository.getActiveSnapshot()
                if (snapshot == null || snapshot.account.status != AccountStatus.ACTIVE) {
                    _uiState.update { it.copy(error = "当前账号未登录，消息未保存。") }
                    return@launch
                }
                val message =
                    ChatMessage(
                        id =
                            MessageId(
                                java.util.UUID
                                    .randomUUID()
                                    .toString(),
                            ),
                        conversationId = conversationId,
                        senderAccountId = snapshot.account.id,
                        body = body,
                        createdAt = clock.now().toEpochMilli(),
                        state = MessageDeliveryState.PENDING,
                    )
                when (val result = chatRepository.enqueueMessage(message)) {
                    is Outcome.Success -> {
                        when (val sync = chatRepository.retryPendingMessages()) {
                            is Outcome.Success -> _uiState.update { it.copy(error = null) }
                            is Outcome.Failure -> _uiState.update { it.copy(error = sync.error.messageForChat()) }
                        }
                    }
                    is Outcome.Failure ->
                        _uiState.update {
                            it.copy(error = result.error.messageForChat())
                        }
                }
            }
        }
    }

private fun com.culinary.core.common.CulinaryError.messageForChat(): String =
    when (this) {
        is com.culinary.core.common.CulinaryError.Data -> message
        is com.culinary.core.common.CulinaryError.NotFound -> "会话不存在或已不可用。"
        is com.culinary.core.common.CulinaryError.Conflict -> "消息或会话发生冲突，请刷新后重试。"
        else -> "消息未能保存，请稍后重试。"
    }
