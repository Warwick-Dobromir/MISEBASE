package com.culinary.identity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun IdentityGate(
    viewModel: IdentityViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when {
        state.restoring ->
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("正在验证账号")
            }
        state.snapshot != null -> content()
        else ->
            IdentityGateScreen(
                state = state,
                onSignIn = viewModel::signIn,
                onInitialize = viewModel::initializeOrganization,
            )
    }
}

@Composable
private fun IdentityGateScreen(
    state: IdentityGateState,
    onSignIn: (String, String) -> Unit,
    onInitialize: (String, String, String, String, String) -> Unit,
) {
    var initialize by rememberSaveable { mutableStateOf(true) }
    var organization by rememberSaveable { mutableStateOf("") }
    var administrator by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "AVELOR",
            color = MaterialTheme.colorScheme.secondary,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Normal,
            fontSize = 34.sp,
            letterSpacing = 4.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (initialize) "创建企业工作空间" else "登录 AVELOR",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (initialize) "首次使用需要联网创建企业、首位管理员和初始门店。" else "使用已注册的邮箱账号登录。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        if (initialize) {
            OutlinedTextField(
                organization,
                { organization = it },
                Modifier.fillMaxWidth(),
                label = { Text("企业名称") },
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                administrator,
                { administrator = it },
                Modifier.fillMaxWidth(),
                label = { Text("管理员姓名") },
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                store,
                { store = it },
                Modifier.fillMaxWidth(),
                label = { Text("初始门店名称") },
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
        }
        OutlinedTextField(
            email,
            { email = it },
            Modifier.fillMaxWidth(),
            label = { Text("邮箱") },
            singleLine = true,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            password,
            { password = it },
            Modifier.fillMaxWidth(),
            label = { Text("密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
        )
        if (!state.error.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = {
                if (initialize) {
                    onInitialize(organization, administrator, email, password, store)
                } else {
                    onSignIn(email, password)
                }
            },
            enabled =
                !state.busy &&
                    email.isNotBlank() &&
                    password.length >= 8 &&
                    (!initialize || (organization.isNotBlank() && administrator.isNotBlank() && store.isNotBlank())),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.busy) {
                CircularProgressIndicator()
            } else {
                Text(if (initialize) "创建并进入" else "登录")
            }
        }
        TextButton(
            onClick = { initialize = !initialize },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            enabled = !state.busy,
        ) {
            Text(if (initialize) "已有账号？登录" else "首次使用？创建企业")
        }
        Text(
            "账号和组织由云端验证；没有网络或授权失效时，不会创建本地管理员。",
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
