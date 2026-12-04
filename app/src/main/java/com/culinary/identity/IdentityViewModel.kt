package com.culinary.identity

import android.content.Context
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.IdentitySnapshot
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IdentityGateState(
    val restoring: Boolean = true,
    val busy: Boolean = false,
    val snapshot: IdentitySnapshot? = null,
    val error: String? = null,
)

@HiltViewModel
class IdentityViewModel
    @Inject
    constructor(
        private val coordinator: IdentitySessionCoordinator,
        private val identityRepository: IdentityRepository,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val _state = MutableStateFlow(IdentityGateState())
        val state: StateFlow<IdentityGateState> = _state.asStateFlow()

        init {
            viewModelScope.launch {
                identityRepository.observeActiveSnapshot().collect { snapshot ->
                    if (!_state.value.restoring) _state.value = _state.value.copy(snapshot = snapshot)
                }
            }
            viewModelScope.launch {
                val snapshot = runCatching { coordinator.restoreSession(deviceId()) }.getOrNull()
                _state.value = IdentityGateState(restoring = false, snapshot = snapshot)
            }
        }

        fun signIn(
            email: String,
            password: String,
        ) {
            execute {
                coordinator.signIn(email.trim(), password, deviceId())
            }
        }

        fun initializeOrganization(
            organization: String,
            administrator: String,
            email: String,
            password: String,
            store: String,
        ) {
            execute {
                coordinator.initializeOrganization(
                    organization.trim(),
                    administrator.trim(),
                    email.trim(),
                    password,
                    store.trim(),
                )
            }
        }

        fun signOut() {
            viewModelScope.launch {
                coordinator.signOut()
                _state.value = IdentityGateState(restoring = false)
            }
        }

        private fun execute(action: suspend () -> Outcome<IdentitySnapshot>) {
            viewModelScope.launch {
                _state.value = _state.value.copy(busy = true, error = null)
                when (val result = action()) {
                    is Outcome.Success -> _state.value = IdentityGateState(restoring = false, snapshot = result.value)
                    is Outcome.Failure ->
                        _state.value =
                            _state.value.copy(
                                restoring = false,
                                busy = false,
                                error =
                                    when (val error = result.error) {
                                        is CulinaryError.Data -> error.message
                                        is CulinaryError.Validation -> error.rule
                                        is CulinaryError.Domain -> error.detail.toString()
                                        else -> "账号操作失败，请检查网络和输入后重试。"
                                    },
                            )
                }
            }
        }

        private fun deviceId(): String =
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
    }
