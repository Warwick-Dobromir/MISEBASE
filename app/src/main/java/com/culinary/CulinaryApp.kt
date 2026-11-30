package com.culinary

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.data.startup.StartupState
import com.culinary.navigation.CulinaryNavHost
import com.culinary.startup.CenterRevealShape
import com.culinary.startup.IncompatibleScreen
import com.culinary.startup.RecoveryScreen
import com.culinary.startup.StartupGreetingProvider
import com.culinary.startup.StartupLoadingScreen
import com.culinary.startup.StartupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 应用外壳：品牌动画、情境问候与数据检查并行；数据就绪后通过中心扩散揭幕进入主界面。
 * 日历读取在 IO 线程执行，不阻塞动画或数据库启动。
 */
@Composable
fun CulinaryApp(viewModel: StartupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val appContext = LocalContext.current.applicationContext
    var greeting by remember(appContext) { mutableStateOf(DEFAULT_STARTUP_GREETING) }
    var brandSequenceFinished by remember { mutableStateOf(false) }
    val revealProgress = remember { Animatable(0f) }

    LaunchedEffect(appContext) {
        greeting = withContext(Dispatchers.IO) {
            runCatching { StartupGreetingProvider.choose(appContext) }
                .getOrDefault(DEFAULT_STARTUP_GREETING)
        }
    }

    LaunchedEffect(brandSequenceFinished, state) {
        if (brandSequenceFinished && state == StartupState.Ready) {
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 640, easing = FastOutSlowInEasing),
            )
        }
    }

    val revealFinished = revealProgress.value >= 1f
    val showBrandScreen =
        state == null ||
            !brandSequenceFinished ||
            (state == StartupState.Ready && !revealFinished)

    Box(modifier = Modifier.fillMaxSize()) {
        if (showBrandScreen) {
            StartupLoadingScreen(
                greeting = greeting,
                onAnimationFinished = { brandSequenceFinished = true },
            )
        }

        when (val current = state) {
            StartupState.Ready -> {
                if (brandSequenceFinished) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CenterRevealShape(revealProgress.value)),
                    ) {
                        CulinaryNavHost()
                    }
                }
            }
            is StartupState.Incompatible -> {
                if (brandSequenceFinished) {
                    IncompatibleScreen(
                        databaseVersion = current.databaseVersion,
                        appSchemaVersion = current.appSchemaVersion,
                    )
                }
            }
            is StartupState.Recovery -> {
                if (brandSequenceFinished) {
                    RecoveryScreen(
                        reason = current.reason,
                        onRetry = viewModel::retry,
                    )
                }
            }
            null -> Unit
        }
    }
}

private const val DEFAULT_STARTUP_GREETING = "今天的厨房，准备好了吗？"
