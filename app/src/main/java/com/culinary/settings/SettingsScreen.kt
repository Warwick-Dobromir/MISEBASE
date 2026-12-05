package com.culinary.settings

import android.Manifest
import android.app.AlarmManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.BuildConfig
import com.culinary.R
import com.culinary.core.common.ErrorCode
import com.culinary.core.data.recycle.RecycleBinItem
import com.culinary.core.designsystem.component.BrandPageHeader
import com.culinary.core.designsystem.component.ConfirmDialog
import com.culinary.core.designsystem.component.CulinaryButton
import com.culinary.core.designsystem.component.CulinaryButtonVariant
import com.culinary.core.designsystem.component.CulinaryInfoRow
import com.culinary.core.designsystem.component.CulinaryRule
import com.culinary.core.designsystem.component.ResultPanel
import com.culinary.core.designsystem.component.SectionHeader
import com.culinary.core.designsystem.component.StatusTone
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.diagnostics.FailureLogEntry
import com.culinary.update.AppUpdateManager
import com.culinary.update.AvailableAppUpdate
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/** 备份/恢复归档的 MIME 类型；部分文件管理器只认 octet-stream。 */
private const val ZIP_MIME = "application/zip"

private const val TEXT_MIME = "text/plain"

private val RESTORE_MIME_TYPES = arrayOf(ZIP_MIME, "application/octet-stream")

/** N3 第 5 项“设置”：备份、恢复、诊断与关于。 */
@Composable
fun SettingsRoute(
    onOpenUnits: () -> Unit = {},
    onOpenBatchHistory: () -> Unit = {},
    onOpenInventoryLedger: () -> Unit = {},
    onOpenPlanRecycleBin: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenOrganization: () -> Unit = {},
    onOpenEmployees: () -> Unit = onOpenOrganization,
    onOpenRoles: () -> Unit = onOpenOrganization,
    onOpenWorkspace: () -> Unit = {},
    onOpenContacts: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenLeaveShiftApprovals: () -> Unit = {},
    onOpenScheduleManagement: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val myHomeViewModel: MyHomeViewModel = hiltViewModel()
    val myHomeIdentity by myHomeViewModel.uiState.collectAsStateWithLifecycle()
    val expiryTestViewModel: ExpiryScanTestViewModel = hiltViewModel()
    val expiryTestState by expiryTestViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSoftwareSettings by remember { mutableStateOf(false) }
    var checkingUpdates by remember { mutableStateOf(false) }
    var updateCheckMessage by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<AvailableAppUpdate?>(null) }
    var downloadedUpdate by remember { mutableStateOf<File?>(null) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }
    val updateScope = rememberCoroutineScope()

    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) expiryTestViewModel.scanInventory() else expiryTestViewModel.notificationPermissionDenied()
        }
    val exactAlarmPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    expiryTestViewModel.scanInventory()
                }
            } else {
                expiryTestViewModel.exactAlarmPermissionDenied()
            }
        }

    val backupLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZIP_MIME)) { uri ->
            viewModel.startBackup(uri)
        }
    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            viewModel.onRestoreFileSelected(uri)
        }
    val diagnosticsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(TEXT_MIME)) { uri ->
            viewModel.exportDiagnostics(uri)
        }
    val contentPackageLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.onContentPackageSelected(uri)
        }

    if (showSoftwareSettings) {
        SettingsScreen(
            state = state,
            checkingUpdates = checkingUpdates,
            updateCheckMessage = updateCheckMessage,
            onClearFailureLogs = viewModel::clearFailureLogs,
            onSelectContentPackage = {
                contentPackageLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
            },
            onCheckUpdates = {
                if (!checkingUpdates) {
                    checkingUpdates = true
                    updateCheckMessage = null
                    updateScope.launch {
                        AppUpdateManager
                            .checkLatestNow(context.applicationContext, BuildConfig.BUILD_REVISION)
                            .onSuccess { update ->
                                if (update == null) {
                                    updateCheckMessage = "当前已是最新构建。"
                                } else {
                                    availableUpdate = update
                                    updateCheckMessage = "发现新构建：" + update.revision.take(7)
                                }
                            }.onFailure { error ->
                                updateCheckMessage = "检查失败：" + (error.message ?: "请检查网络后重试。")
                            }
                        checkingUpdates = false
                    }
                }
            },
            onOpenUnits = onOpenUnits,
            onOpenBatchHistory = onOpenBatchHistory,
            onOpenInventoryLedger = onOpenInventoryLedger,
            onOpenPlanRecycleBin = onOpenPlanRecycleBin,
            onBackupClick = { backupLauncher.launch("MISEBASE-backup-${fileStamp()}.zip") },
            onRestoreClick = { restoreLauncher.launch(RESTORE_MIME_TYPES) },
            onConfirmRestore = viewModel::confirmRestore,
            onConfirmPartialRestore = viewModel::confirmPartialRestore,
            onCancelRestore = viewModel::cancelRestore,
            onRestart = { restartApplication(context) },
            onExportDiagnostics = { diagnosticsLauncher.launch("MISEBASE-diagnostics-${fileStamp()}.txt") },
            onCopyFailureLogs = { text ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("MISEBASE 失败记录", text))
            },
            onShowLicenses = viewModel::showLicenses,
            onDismissLicenses = viewModel::dismissLicenses,
            onReimportSeed = viewModel::reimportSeed,
            onClearSeed = viewModel::clearSeed,
            onRestoreRecycleItem = viewModel::restoreRecycleItem,
            onDeleteRecycleItem = viewModel::permanentlyDeleteRecycleItem,
            onDismissRecycleMessage = viewModel::clearRecycleBinMessage,
            expiryScanTestState = expiryTestState,
            onScanTestClick = {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    exactAlarmPermissionLauncher.launch(
                        Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:${context.packageName}"),
                        ),
                    )
                } else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    expiryTestViewModel.scanInventory()
                }
            },
            modifier = modifier,
            onBack = { showSoftwareSettings = false },
        )
    } else {
        MyHomeScreen(
            onOpenSoftwareSettings = { showSoftwareSettings = true },
            onOpenChat = onOpenChat,
            onOpenProfile = onOpenProfile,
            onOpenOrganization = onOpenOrganization,
            onOpenEmployees = onOpenEmployees,
            onOpenRoles = onOpenRoles,
            onOpenWorkspace = onOpenWorkspace,
            onOpenContacts = onOpenContacts,
            onOpenNotifications = onOpenNotifications,
            onOpenTasks = onOpenTasks,
            onOpenLeaveShiftApprovals = onOpenLeaveShiftApprovals,
            onOpenScheduleManagement = onOpenScheduleManagement,
            identity = myHomeIdentity,
            isManagement = myHomeIdentity.canManageWorkspace,
            onSignOut = myHomeViewModel::signOut,
            modifier = modifier,
        )
    }

    if (availableUpdate != null) {
        val update = availableUpdate!!
        AlertDialog(
            onDismissRequest = {
                availableUpdate = null
                downloadedUpdate = null
                updateError = null
            },
            title = { Text("发现内容更新") },
            text = {
                Column {
                    Text("当前应用版本：" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")")
                    Text("更新构建：" + update.revision.take(7), modifier = Modifier.padding(top = 6.dp))
                    if (update.releaseNotes.isNotBlank()) {
                        Text(update.releaseNotes, modifier = Modifier.padding(top = 10.dp))
                    }
                    if (downloadingUpdate) {
                        CircularProgressIndicator(modifier = Modifier.padding(top = 12.dp).size(22.dp))
                        Text("正在下载并校验安装包", modifier = Modifier.padding(top = 6.dp))
                    }
                    updateError?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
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
                                        Uri.parse(
                                            "package:" + context.packageName,
                                        ),
                                    ),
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
                                    }
                                context.startActivity(installIntent)
                            }
                        } else {
                            downloadingUpdate = true
                            updateError = null
                            updateScope.launch {
                                runCatching { AppUpdateManager.download(context.applicationContext, update) }
                                    .onSuccess { file ->
                                        downloadedUpdate = file
                                        if (!context.packageManager.canRequestPackageInstalls()) {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                    Uri.parse(
                                                        "package:" + context.packageName,
                                                    ),
                                                ),
                                            )
                                            updateError = "安装包已下载。请授权后返回，再点击“安装更新”。"
                                        } else {
                                            val installIntent =
                                                Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(
                                                        AppUpdateManager.installUri(context, file),
                                                        "application/vnd.android.package-archive",
                                                    )
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
                TextButton(onClick = {
                    availableUpdate = null
                    downloadedUpdate = null
                    updateError = null
                }) { Text("稍后") }
            },
        )
    }
}

@Suppress("LongMethod") // 设置页由多个独立分节组成，统一编排入口状态
@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    checkingUpdates: Boolean = false,
    updateCheckMessage: String? = null,
    onCheckUpdates: () -> Unit = {},
    onSelectContentPackage: () -> Unit = {},
    onClearFailureLogs: () -> Unit = {},
    onOpenUnits: () -> Unit,
    onOpenBatchHistory: () -> Unit,
    onOpenInventoryLedger: () -> Unit,
    onBackupClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onConfirmRestore: () -> Unit,
    onConfirmPartialRestore: () -> Unit = {},
    onCancelRestore: () -> Unit,
    onRestart: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onCopyFailureLogs: (String) -> Unit,
    onShowLicenses: () -> Unit,
    onDismissLicenses: () -> Unit,
    onReimportSeed: () -> Unit,
    onClearSeed: () -> Unit,
    onRestoreRecycleItem: (RecycleBinItem) -> Unit,
    onDeleteRecycleItem: (RecycleBinItem) -> Unit,
    onDismissRecycleMessage: () -> Unit,
    expiryScanTestState: ExpiryScanTestUiState,
    onScanTestClick: () -> Unit,
    onOpenPlanRecycleBin: () -> Unit = {},
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    var showSeedClearConfirm by remember { mutableStateOf(false) }
    var permanentDeleteTarget by remember { mutableStateOf<RecycleBinItem?>(null) }
    var showBackupTools by rememberSaveable { mutableStateOf(false) }
    var showSeedTools by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showRecycleBin by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = CulinarySpacing.xl),
    ) {
        if (onBack != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onBack)
                        .padding(horizontal = CulinarySpacing.pageHorizontal, vertical = CulinarySpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = CulinaryIcons.Back,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = CulinarySpacing.xs),
                )
            }
        }
        BrandPageHeader(
            title = "软件设置",
            supporting = "SYSTEM",
        )
        CulinaryRule()
        Column(modifier = Modifier.padding(horizontal = CulinarySpacing.pageHorizontal)) {
            SectionHeader(title = "数据导入")
            Text(
                text = "选择 AVELOR 数据包（.avelorpack），导入菜谱、酱汁、食材、调酒及其图片；内容更新不需要重新安装 APK。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "选择数据包",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            onClick = onSelectContentPackage,
                        ).padding(vertical = CulinarySpacing.md),
            )
            CulinaryRule()
            state.selectedContentPackageName?.let {
                Text(
                    "已选择文件：$it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            UnitManagementSection(onOpenUnits = onOpenUnits)
            InventoryHistorySection(
                onOpenBatches = onOpenBatchHistory,
                onOpenLedger = onOpenInventoryLedger,
            )
            PlanRecycleBinSection(onOpenPlanRecycleBin)
            SettingsFoldSection("备份与恢复", "完整备份、数据库恢复", showBackupTools, { showBackupTools = !showBackupTools }) {
                BackupSection(state = state, onBackupClick = onBackupClick)
                RestoreSection(state = state, onRestoreClick = onRestoreClick, onCancelRestore = onCancelRestore)
            }
            SettingsFoldSection("种子与测试数据", "预置资料重新导入与清理", showSeedTools, { showSeedTools = !showSeedTools }) {
                SeedSection(state = state, onReimport = onReimportSeed, onClear = { showSeedClearConfirm = true })
            }
            SettingsFoldSection("诊断与故障记录", "设备、数据库状态与故障信息", showDiagnostics, { showDiagnostics = !showDiagnostics }) {
                DiagnosticsSection(state = state, onExportDiagnostics = onExportDiagnostics)
                FailureLogSection(entries = state.failureLogs, onCopy = onCopyFailureLogs, onClear = onClearFailureLogs)
            }
            SettingsFoldSection("回收站", "已归档资料", showRecycleBin, { showRecycleBin = !showRecycleBin }) {
                RecycleBinSection(state = state, onRestore = onRestoreRecycleItem, onDelete = {
                    permanentDeleteTarget =
                        it
                }, onDismissMessage = onDismissRecycleMessage)
            }
            SettingsFoldSection("关于与更新", "版本信息、许可与应用更新", showAbout, { showAbout = !showAbout }) {
                AboutSection(state = state, onShowLicenses = onShowLicenses)
                AppUpdateSection(checking = checkingUpdates, message = updateCheckMessage, onCheck = onCheckUpdates)
            }
            Spacer(modifier = Modifier.height(CulinarySpacing.block))
            CulinaryRule()
            Spacer(modifier = Modifier.height(CulinarySpacing.md))
            Text(
                text = stringResource(R.string.settings_footer),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(CulinarySpacing.md))
            CulinaryButton(
                text = if (expiryScanTestState.isRunning) "正在扫描库存" else "扫描测试",
                onClick = onScanTestClick,
                enabled = !expiryScanTestState.isRunning,
                loading = expiryScanTestState.isRunning,
                variant = CulinaryButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
            expiryScanTestState.message?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = CulinarySpacing.xs),
                )
            }
        }
    }

    if (state.showRestoreConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.settings_restore_confirm_title),
            message =
                stringResource(
                    R.string.settings_restore_confirm_body,
                    state.selectedRestoreFileName ?: stringResource(R.string.settings_restore_unknown_file),
                ),
            confirmLabel = stringResource(R.string.settings_restore_confirm_action),
            dismissLabel = stringResource(R.string.settings_cancel),
            destructive = true,
            onConfirm = onConfirmRestore,
            onDismiss = onCancelRestore,
        )
    }

    if (state.showPartialRestoreConfirm) {
        ConfirmDialog(
            title = "归档完整性需要额外确认",
            message = "该归档标记为 PARTIAL，可能存在未包含的内容。继续恢复将覆盖当前数据库，请确认接受这一风险。",
            confirmLabel = "仍然恢复",
            dismissLabel = stringResource(R.string.settings_cancel),
            destructive = true,
            onConfirm = onConfirmPartialRestore,
            onDismiss = onCancelRestore,
        )
    }

    if (permanentDeleteTarget != null) {
        val target = permanentDeleteTarget!!
        ConfirmDialog(
            title = "彻底删除记录？",
            message = "该记录将从本机数据库中永久删除。此操作不可撤销。",
            confirmLabel = "彻底删除",
            dismissLabel = stringResource(R.string.settings_cancel),
            destructive = true,
            onConfirm = {
                permanentDeleteTarget = null
                onDeleteRecycleItem(target)
            },
            onDismiss = { permanentDeleteTarget = null },
        )
    }

    if (state.restartRequired) {
        RestartDialog(onRestart = onRestart)
    }

    if (state.showLicenses) {
        LicenseDialog(onDismiss = onDismissLicenses)
    }

    if (showSeedClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.settings_seed_clear_title),
            message = stringResource(R.string.settings_seed_clear_body),
            confirmLabel = stringResource(R.string.settings_seed_clear_confirm),
            dismissLabel = stringResource(R.string.settings_cancel),
            destructive = true,
            onConfirm = {
                showSeedClearConfirm = false
                onClearSeed()
            },
            onDismiss = { showSeedClearConfirm = false },
        )
    }
}

@Composable
private fun SettingsFoldSection(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = if (expanded) CulinaryIcons.ChevronDown else CulinaryIcons.ChevronRight,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) content()
        CulinaryRule()
    }
}

@Composable
private fun AppUpdateSection(
    checking: Boolean,
    message: String?,
    onCheck: () -> Unit,
) {
    SectionHeader(title = "应用更新")
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !checking, onClick = onCheck)
                .padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (checking) "正在检查更新…" else "检查更新",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (checking) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
    }
    message?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = CulinarySpacing.xs),
        )
    }
    CulinaryRule()
}

@Composable
private fun UnitManagementSection(onOpenUnits: () -> Unit) {
    SectionHeader(title = "计量单位")
    Text(
        text = "管理厨房与库存共用的计量单位",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenUnits)
                .padding(vertical = CulinarySpacing.sm),
    )
    CulinaryRule()
}

@Composable
private fun InventoryHistorySection(
    onOpenBatches: () -> Unit,
    onOpenLedger: () -> Unit,
) {
    SectionHeader(title = "批次与库存历史")
    Text(
        text = "查看批次完整生命周期，以及每一笔库存数量变化记录",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = CulinarySpacing.xs),
    )
    Text(
        text = "批次记录",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenBatches).padding(vertical = CulinarySpacing.sm),
    )
    CulinaryRule()
    Text(
        text = "库存流水",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenLedger).padding(vertical = CulinarySpacing.sm),
    )
    CulinaryRule()
}

@Composable
private fun PlanRecycleBinSection(onOpen: () -> Unit) {
    SectionHeader(title = "计划回收站")
    Text(
        text = "管理已完成的制作计划与工作计划；永久删除需要专用密码",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(vertical = CulinarySpacing.sm),
    )
    CulinaryRule()
}

@Composable
private fun BackupSection(
    state: SettingsUiState,
    onBackupClick: () -> Unit,
) {
    SectionHeader(title = stringResource(R.string.settings_section_backup))
    Text(
        text = stringResource(R.string.settings_backup_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    CulinaryButton(
        text = stringResource(R.string.settings_backup_action),
        onClick = onBackupClick,
        enabled = state.backup !is BackupState.Running,
        loading = state.backup is BackupState.Running,
        modifier = Modifier.fillMaxWidth(),
    )
    when (val backup = state.backup) {
        BackupState.Idle -> Unit
        BackupState.Running -> RunningRow(text = stringResource(R.string.settings_backup_running))
        is BackupState.Done ->
            ResultPanel(
                title = stringResource(R.string.settings_section_backup),
                message =
                    stringResource(
                        R.string.settings_backup_success,
                        backup.archiveName,
                        formatBytes(backup.sizeBytes),
                    ),
                tone = StatusTone.Success,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )

        is BackupState.Failed ->
            ResultPanel(
                title = stringResource(R.string.settings_section_backup),
                message = failureText(backup.code),
                tone = StatusTone.Danger,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )
    }
    Text(
        text = stringResource(R.string.settings_backup_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = CulinarySpacing.xs),
    )
}

@Composable
private fun RestoreSection(
    state: SettingsUiState,
    onRestoreClick: () -> Unit,
    onCancelRestore: () -> Unit,
) {
    SectionHeader(title = stringResource(R.string.settings_section_restore))
    Text(
        text = stringResource(R.string.settings_restore_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    CulinaryButton(
        text = stringResource(R.string.settings_restore_action),
        onClick = onRestoreClick,
        variant = CulinaryButtonVariant.Secondary,
        enabled = state.restore !is RestoreState.Running,
        modifier = Modifier.fillMaxWidth(),
    )
    when (val restore = state.restore) {
        RestoreState.Idle -> Unit
        RestoreState.Running -> RunningRow(text = stringResource(R.string.settings_restore_running))
        is RestoreState.Done ->
            ResultPanel(
                title = stringResource(R.string.settings_section_restore),
                message =
                    stringResource(
                        R.string.settings_restore_success_inline,
                        restore.backupVersionName,
                        restore.backupSchemaVersion,
                    ),
                tone = StatusTone.Success,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )

        is RestoreState.Failed -> {
            ResultPanel(
                title = stringResource(R.string.settings_section_restore),
                message = failureText(restore.code),
                tone = StatusTone.Danger,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )
            TextButton(onClick = onCancelRestore) {
                Text(
                    text = stringResource(R.string.settings_restore_clear),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
    Text(
        text = stringResource(R.string.settings_restore_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = CulinarySpacing.xs),
    )
}

@Suppress("LongMethod") // 种子状态、两个操作与结果反馈保持在同一分节
@Composable
private fun SeedSection(
    state: SettingsUiState,
    onReimport: () -> Unit,
    onClear: () -> Unit,
) {
    val status = state.seedStatus
    val running = state.seedAction is SeedActionState.Running
    SectionHeader(title = stringResource(R.string.settings_section_seed))
    Text(
        text = stringResource(R.string.settings_seed_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    Text(
        text =
            when {
                status?.isImported == true ->
                    stringResource(
                        R.string.settings_seed_counts,
                        status.version.orEmpty(),
                        status.counts.ingredients,
                        status.counts.sauces,
                        status.counts.recipes,
                        status.counts.references,
                    )

                status?.disabled == true -> stringResource(R.string.settings_seed_cleared)
                else -> stringResource(R.string.settings_seed_none)
            },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = "今日任务测试数据：制作计划 ${status?.counts?.productionPlans ?: 0} 条 · 工作计划 ${status?.counts?.workPlans ?: 0} 条",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = CulinarySpacing.xxs),
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    Row(modifier = Modifier.fillMaxWidth()) {
        CulinaryButton(
            text = stringResource(R.string.settings_seed_reimport),
            onClick = onReimport,
            variant = CulinaryButtonVariant.Secondary,
            enabled = !running,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(CulinarySpacing.sm))
        CulinaryButton(
            text = stringResource(R.string.settings_seed_clear),
            onClick = onClear,
            variant = CulinaryButtonVariant.Danger,
            enabled = !running && status?.isImported == true,
            modifier = Modifier.weight(1f),
        )
    }
    when (val action = state.seedAction) {
        SeedActionState.Idle -> Unit
        SeedActionState.Running -> RunningRow(text = stringResource(R.string.settings_seed_running))
        is SeedActionState.Done ->
            ResultPanel(
                title = stringResource(R.string.settings_section_seed),
                message =
                    stringResource(
                        if (action.imported) R.string.settings_seed_done_import else R.string.settings_seed_done_clear,
                    ),
                tone = StatusTone.Success,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )

        is SeedActionState.Failed ->
            ResultPanel(
                title = stringResource(R.string.settings_section_seed),
                message = stringResource(R.string.settings_seed_failed) + "（" + action.code + "）",
                tone = StatusTone.Danger,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )
    }
    Text(
        text = stringResource(R.string.settings_seed_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = CulinarySpacing.xs),
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.md))
}

@Composable
private fun DiagnosticsSection(
    state: SettingsUiState,
    onExportDiagnostics: () -> Unit,
) {
    SectionHeader(title = stringResource(R.string.settings_section_diagnostics))
    CulinaryInfoRow(
        label = stringResource(R.string.settings_diag_app_version),
        value = "${state.appVersionName}（${state.appVersionCode}）",
    )
    CulinaryRule()
    CulinaryInfoRow(
        label = stringResource(R.string.settings_diag_db_version),
        value = stringResource(R.string.settings_diag_db_version_value, state.schemaVersion),
    )
    CulinaryRule()
    CulinaryInfoRow(
        label = stringResource(R.string.settings_diag_db_size),
        value = formatBytes(state.databaseSizeBytes),
    )
    CulinaryRule()
    CulinaryInfoRow(
        label = stringResource(R.string.settings_diag_device),
        value = state.deviceLabel,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    CulinaryButton(
        text = "导出诊断信息（含后台提醒记录）",
        onClick = onExportDiagnostics,
        variant = CulinaryButtonVariant.Secondary,
        enabled = state.diagnosticsExport !is DiagnosticsExportState.Running,
        modifier = Modifier.fillMaxWidth(),
    )
    when (val export = state.diagnosticsExport) {
        DiagnosticsExportState.Idle -> Unit
        DiagnosticsExportState.Running -> RunningRow(text = stringResource(R.string.settings_diag_export_running))
        is DiagnosticsExportState.Done ->
            ResultPanel(
                title = stringResource(R.string.settings_section_diagnostics),
                message = stringResource(R.string.settings_diag_export_success, export.fileName),
                tone = StatusTone.Success,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )

        is DiagnosticsExportState.Failed ->
            ResultPanel(
                title = stringResource(R.string.settings_section_diagnostics),
                message = failureText(export.code),
                tone = StatusTone.Danger,
                modifier = Modifier.padding(top = CulinarySpacing.xs),
            )
    }
    Text(
        text = stringResource(R.string.settings_diag_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = CulinarySpacing.xs),
    )
    Text(
        text = "同时包含最近 200 条后台提醒事件、闹钟登记时间、扫描结果、通知权限与电池优化状态。",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = CulinarySpacing.xs),
    )
}

@Composable
private fun FailureLogSection(
    entries: List<FailureLogEntry>,
    onCopy: (String) -> Unit,
    onClear: () -> Unit,
) {
    SectionHeader(title = "失败记录")
    Text(
        text = "记录操作失败的时间、来源和错误详情，最多保留最近 100 条。可复制后发送给开发人员排查。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    if (entries.isEmpty()) {
        Text(
            text = "暂无失败记录",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(
            text = "共 ${entries.size} 条，以下显示最近 10 条",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        entries.take(10).forEach { entry ->
            Spacer(modifier = Modifier.height(CulinarySpacing.sm))
            Text(
                text = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(entry.timestamp)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = entry.source,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            CulinaryRule(modifier = Modifier.padding(top = CulinarySpacing.xs))
        }
        Spacer(modifier = Modifier.height(CulinarySpacing.sm))
        CulinaryButton(
            text = "清空全部失败记录",
            onClick = onClear,
            variant = CulinaryButtonVariant.Danger,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(CulinarySpacing.xs))
        CulinaryButton(
            text = "复制全部失败记录",
            onClick = {
                val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                val content =
                    entries.asReversed().joinToString(separator = "\n\n") { entry ->
                        formatter.format(Date(entry.timestamp)) + " | " + entry.source + "\n" + entry.message
                    }
                onCopy(content)
            },
            variant = CulinaryButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AboutSection(
    state: SettingsUiState,
    onShowLicenses: () -> Unit,
) {
    SectionHeader(title = stringResource(R.string.settings_section_about))
    Text(
        text = stringResource(R.string.settings_about_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.sm))
    Text(
        text = stringResource(R.string.settings_about_version, state.appVersionName, state.appVersionCode),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(CulinarySpacing.xs))
    CulinaryRule()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onShowLicenses)
                .padding(vertical = CulinarySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.settings_about_license),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = CulinaryIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    CulinaryRule()
}

@Composable
private fun RecycleBinSection(
    state: SettingsUiState,
    onRestore: (RecycleBinItem) -> Unit,
    onDelete: (RecycleBinItem) -> Unit,
    onDismissMessage: () -> Unit,
) {
    SectionHeader(title = "回收站")
    Text(
        "已归档的档案与分类目录暂存在这里。恢复会保留原有分类关系；彻底删除不可撤销。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.recycleBinItems.isEmpty()) {
        Text(
            "回收站为空",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = CulinarySpacing.sm),
        )
    } else {
        state.recycleBinItems.forEach { item ->
            CulinaryRule()
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.sm)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    item.type + " · " + item.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onRestore(item) }) { Text("恢复") }
                    TextButton(onClick = { onDelete(item) }) { Text("彻底删除", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
    state.recycleBinMessage?.let { message -> TextButton(onClick = onDismissMessage) { Text(message) } }
    CulinaryRule()
}

@Composable
private fun RestartDialog(onRestart: () -> Unit) {
    AlertDialog(
        onDismissRequest = { },
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_restart_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.settings_restart_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            CulinaryButton(
                text = stringResource(R.string.settings_restart_action),
                onClick = onRestart,
            )
        },
    )
}

@Composable
private fun LicenseDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.settings_license_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.settings_license_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.settings_close),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun RunningRow(text: String) {
    Row(
        modifier = Modifier.padding(top = CulinarySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 1.5.dp,
            color = MaterialTheme.colorScheme.secondary,
        )
        Spacer(modifier = Modifier.size(CulinarySpacing.xs))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun failureText(code: String): String =
    when (code) {
        ErrorCode.BACKUP_002.value -> stringResource(R.string.settings_error_incompatible)
        ErrorCode.BACKUP_001.value -> stringResource(R.string.settings_error_verify)
        ErrorCode.BACKUP_003.value -> stringResource(R.string.settings_error_io)
        ErrorCode.BACKUP_004.value -> stringResource(R.string.settings_error_journal)
        ErrorCode.FILE_001.value -> stringResource(R.string.settings_error_file)
        else -> stringResource(R.string.settings_error_unknown, code)
    }

private fun fileStamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

/**
 * 恢复成功后数据库连接已关闭，必须重启进程重新打开。
 *
 * 先提交新任务启动请求（CLEAR_TASK），随后立即结束旧进程：启动请求已交给
 * system_server，旧进程退出不会撤销它，系统会在新进程中冷启动 MainActivity。
 * 若延迟退出，新 Activity 已经跑在旧进程里，反而会被一起杀掉。
 */
private fun restartApplication(context: Context) {
    val launchIntent =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
    if (launchIntent != null) {
        context.startActivity(launchIntent)
    }
    android.os.Process.killProcess(android.os.Process.myPid())
    exitProcess(0)
}
