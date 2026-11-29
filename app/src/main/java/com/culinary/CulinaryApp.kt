package com.culinary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.data.startup.StartupState
import com.culinary.navigation.CulinaryNavHost
import com.culinary.startup.IncompatibleScreen
import com.culinary.startup.RecoveryScreen
import com.culinary.startup.StartupLoadingScreen
import com.culinary.startup.StartupViewModel

/**
 * 应用外壳：品牌启动动画与数据检查并行；两者均完成后才进入主界面。
 *
 * 数据检查较快时，品牌动画仍完整播放；检查较慢时，动画结束后保持最终品牌画面等待。
 */
@Composable
fun CulinaryApp(viewModel: StartupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var brandSequenceFinished by remember { mutableStateOf(false) }

    if (state == null || !brandSequenceFinished) {
        StartupLoadingScreen(onAnimationFinished = { brandSequenceFinished = true })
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
