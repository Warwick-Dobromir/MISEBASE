package com.culinary

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.culinary.core.data.startup.StartupState
import com.culinary.diagnostics.FailureLogStore
import com.culinary.diagnostics.FailureReportExporter
import com.culinary.identity.IdentityGate
import com.culinary.identity.IdentityGateState
import com.culinary.identity.IdentityViewModel
import com.culinary.navigation.CulinaryNavHost
import com.culinary.startup.CenterRevealShape
import com.culinary.startup.IncompatibleScreen
import com.culinary.startup.RecoveryScreen
import com.culinary.startup.StartupGreetingProvider
import com.culinary.startup.StartupLoadingScreen
import com.culinary.startup.StartupViewModel
import com.culinary.update.AppUpdateManager
import com.culinary.update.AvailableAppUpdate
import kotlinx.coroutines.launch
import java.io.File

/**
 * 应用外壳：品牌动画、账户会话恢复与数据检查并行；全部就绪后通过中心扩散揭幕进入主界面。
 * 日历读取在 IO 线程执行，不阻塞动画或数据库启动。
 */
@Composable
fun CulinaryApp(viewModel: StartupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 只有启动恢复检查通过后才创建身份 ViewModel；它会访问 Room 并恢复本地账号会话。
    val identityViewModel: IdentityViewModel? =
        if (state == StartupState.Ready) hiltViewModel() else null
    val identityState by (
        identityViewModel?.state?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(IdentityGateState()) }
    )
    val appContext = LocalContext.current.applicationContext
    val context = LocalContext.current
    var pendingFailureReport by remember { mutableStateOf("") }
    val reportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                runCatching {
                    val output =
                        appContext.contentResolver.openOutputStream(uri)
                            ?: error("Unable to open report destination")
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(pendingFailureReport) }
                }.onSuccess {
                    Toast.makeText(context, "故障报告已导出", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "故障报告导出失败：${it.message.orEmpty()}", Toast.LENGTH_LONG).show()
                }
            }
        }
    val greeting =
        remember(appContext) {
            runCatching { StartupGreetingProvider.choose(appContext) }
                .getOrDefault(DEFAULT_STARTUP_GREETING)
        }
    var brandSequenceFinished by remember { mutableStateOf(false) }
    val revealProgress = remember { Animatable(0f) }
    var homePrepared by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AvailableAppUpdate?>(null) }
    var downloadedUpdate by remember { mutableStateOf<File?>(null) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }
    val updateScope = rememberCoroutineScope()

    // 每次应用回到前台时触发检查；6 小时节流由更新管理器负责，网络请求在 IO 线程执行。
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            AppUpdateManager.checkLatest(appContext, BuildConfig.BUILD_REVISION)?.let { update ->
                availableUpdate = update
            }
        }
    }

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
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .clip(CenterRevealShape(revealProgress.value)),
                    ) {
                        IdentityGate(viewModel = requireNotNull(identityViewModel)) { CulinaryNavHost() }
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
                            pendingFailureReport =
                                FailureReportExporter.build(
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

        if (state == StartupState.Ready && revealFinished && availableUpdate != null) {
            val update = availableUpdate!!
            AlertDialog(
                onDismissRequest = {
                    AppUpdateManager.dismiss(appContext, update.revision)
                    availableUpdate = null
                },
                title = { Text("发现内容更新") },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text(
                            "当前应用版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        )
                        Text(
                            "更新构建：${update.revision.take(7)}",
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        if (update.releaseNotes.isNotBlank()) {
                            Text(
                                update.releaseNotes,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                        if (downloadingUpdate) {
                            CircularProgressIndicator(
                                modifier =
                                    Modifier
                                        .padding(top = 12.dp)
                                        .size(22.dp),
                            )
                            Text("正在下载并校验安装包", modifier = Modifier.padding(top = 6.dp))
                        }
                        updateError?.let { message ->
                            Text(message, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !downloadingUpdate,
                        onClick = {
                            val apk = downloadedUpdate
                            if (apk != null) {
                                if (!context.packageManager.canRequestPackageInstalls()) {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:${context.packageName}"),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                    updateError = "请允许 MISEBASE 安装应用，返回后再次点击“安装更新”。"
                                } else {
                                    val installIntent =
                                        Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(
                                                AppUpdateManager.installUri(context, apk),
                                                "application/vnd.android.package-archive",
                                            )
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    context.startActivity(installIntent)
                                }
                            } else {
                                downloadingUpdate = true
                                updateError = null
                                updateScope.launch {
                                    runCatching { AppUpdateManager.download(appContext, update) }
                                        .onSuccess { file ->
                                            downloadedUpdate = file
                                            if (!context.packageManager.canRequestPackageInstalls()) {
                                                context.startActivity(
                                                    Intent(
                                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                        Uri.parse("package:${context.packageName}"),
                                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                )
                                                updateError = "安装包已下载。请允许 MISEBASE 安装应用，返回后点击“安装更新”。"
                                            } else {
                                                val installIntent =
                                                    Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(
                                                            AppUpdateManager.installUri(context, file),
                                                            "application/vnd.android.package-archive",
                                                        )
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                context.startActivity(installIntent)
                                            }
                                        }.onFailure { error ->
                                            updateError = error.message ?: "更新下载失败，请稍后重试。"
                                        }
                                    downloadingUpdate = false
                                }
                            }
                        },
                    ) {
                        Text(
                            when {
                                downloadingUpdate -> "正在下载"
                                downloadedUpdate != null -> "安装更新"
                                else -> "下载并安装"
                            },
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            AppUpdateManager.dismiss(appContext, update.revision)
                            availableUpdate = null
                        },
                    ) {
                        Text("稍后")
                    }
                },
            )
        }
    }
}

private const val DEFAULT_STARTUP_GREETING = "今天的厨房，准备好了吗？"
