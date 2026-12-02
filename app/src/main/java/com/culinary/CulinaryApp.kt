package com.culinary

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.data.startup.StartupState
import com.culinary.diagnostics.FailureLogStore
import com.culinary.diagnostics.FailureReportExporter
import com.culinary.identity.IdentityGate
import com.culinary.identity.IdentityViewModel
import com.culinary.navigation.CulinaryNavHost
import com.culinary.startup.CenterRevealShape
import com.culinary.startup.IncompatibleScreen
import com.culinary.startup.RecoveryScreen
import com.culinary.startup.StartupGreetingProvider
import com.culinary.startup.StartupLoadingScreen
import com.culinary.startup.StartupViewModel

/**
 * 应用外壳：品牌动画、账户会话恢复与数据检查并行；全部就绪后通过中心扩散揭幕进入主界面。
 * 日历读取在 IO 线程执行，不阻塞动画或数据库启动。
 */
@Composable
fun CulinaryApp(viewModel: StartupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 会话恢复在应用外壳创建时启动，与品牌动画和数据库启动并行；不提前组合 NavHost。
    val identityViewModel: IdentityViewModel = hiltViewModel()
    val identityState by identityViewModel.state.collectAsStateWithLifecycle()
    val appContext = LocalContext.current.applicationContext
    val context = LocalContext.current
    var pendingFailureReport by remember { mutableStateOf("") }
    val reportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                runCatching {
                    val output = appContext.contentResolver.openOutputStream(uri)
                        ?: error("Unable to open report destination")
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(pendingFailureReport) }
                }.onSuccess {
                    Toast.makeText(context, "故障报告已导出", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "故障报告导出失败：${it.message.orEmpty()}", Toast.LENGTH_LONG).show()
                }
            }
        }
    val greeting = remember(appContext) {
        runCatching { StartupGreetingProvider.choose(appContext) }
            .getOrDefault(DEFAULT_STARTUP_GREETING)
    }
    var brandSequenceFinished by remember { mutableStateOf(false) }
    val revealProgress = remember { Animatable(0f) }
    var homePrepared by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        val recovery = state as? StartupState.Recovery ?: return@LaunchedEffect
        FailureLogStore.record(
            appContext,
            "STARTUP_${recovery.reason.name}",
            recovery.detail.orEmpty(),
        )
        FailureReportExporter.writeInternal(
            context = appContext,
            reason = recovery.reason,
            detail = recovery.detail,
        )
    }

    // 主页只在品牌动画结束后初始化；先让 NavHost 完成两帧绘制，再启动揭幕，
    // 避免首次组合大量页面时与品牌动画争抢主线程和 GPU 帧时间。
    LaunchedEffect(brandSequenceFinished, state, identityState.restoring) {
        if (brandSequenceFinished && state == StartupState.Ready && !identityState.restoring) {
            withFrameNanos { }
            withFrameNanos { }
            homePrepared = true
        } else {
            homePrepared = false
        }
    }

    LaunchedEffect(brandSequenceFinished, state, homePrepared, identityState.restoring) {
        if (brandSequenceFinished && homePrepared && state == StartupState.Ready && !identityState.restoring) {
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1_050, easing = FastOutSlowInEasing),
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
                // 品牌动画结束后才初始化主页；首帧稳定后再开始中心揭幕。
                if (brandSequenceFinished && !identityState.restoring) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CenterRevealShape(revealProgress.value)),
                    ) {
                        IdentityGate(viewModel = identityViewModel) { CulinaryNavHost() }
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
                        detail = current.detail,
                        onRetry = viewModel::retry,
                        onExportReport = {
                            pendingFailureReport = FailureReportExporter.build(
                                context = appContext,
                                reason = current.reason,
                                detail = current.detail,
                            )
                            reportLauncher.launch(
                                "AVELOR-failure-report-${System.currentTimeMillis()}.txt",
                            )
                        },
                    )
                }
            }
            null -> Unit
        }
    }
}

private const val DEFAULT_STARTUP_GREETING = "今天的厨房，准备好了吗？"
