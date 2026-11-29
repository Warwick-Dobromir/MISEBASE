package com.culinary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.data.startup.StartupState
import com.culinary.navigation.CulinaryNavHost
import com.culinary.startup.IncompatibleScreen
import com.culinary.startup.RecoveryScreen
import com.culinary.startup.StartupGreetingProvider
import com.culinary.startup.StartupLoadingScreen
import com.culinary.startup.StartupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 应用外壳：品牌动画、情境问候与数据检查并行；数据就绪且动画完成后进入主界面。
 * 日历读取在 IO 线程执行，不阻塞动画或数据库启动。
 */
@Composable
fun CulinaryApp(viewModel: StartupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val appContext = LocalContext.current.applicationContext
    var greeting by remember(appContext) { mutableStateOf<String?>(null) }
    var brandSequenceFinished by remember { mutableStateOf(false) }

    LaunchedEffect(appContext) {
        greeting = withContext(Dispatchers.IO) {
            StartupGreetingProvider.choose(appContext)
        }
    }

    if (greeting == null || state == null || !brandSequenceFinished) {
        // 日历问候语尚未选定前不挂载启动动画，避免旧默认文案闪现。
        greeting?.let { selectedGreeting ->
            StartupLoadingScreen(
                greeting = selectedGreeting,
                onAnimationFinished = { brandSequenceFinished = true },
            )
        }
    } else {
        when (val current = state) {
            StartupState.Ready -> CulinaryNavHost()
            is StartupState.Incompatible ->
                IncompatibleScreen(
                    databaseVersion = current.databaseVersion,
                    appSchemaVersion = current.appSchemaVersion,
                )
            is StartupState.Recovery ->
                RecoveryScreen(
                    reason = current.reason,
                    onRetry = viewModel::retry,
                )
            null -> Unit
        }
    }
}
