package com.culinary.diagnostics

import android.content.Context
import android.os.Build
import com.culinary.BuildConfig
import com.culinary.core.data.startup.RecoveryReason
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.UUID

/** 导出最小化诊断报告；不读取或包含任何业务数据库内容。 */
object FailureReportExporter {
    fun writeInternal(
        context: Context,
        reason: RecoveryReason,
        detail: String?,
    ): File? =
        runCatching {
            val directory = File(context.filesDir, "failure-reports")
            check(directory.isDirectory || directory.mkdirs()) {
                "Unable to create failure report directory"
            }
            val report = File(directory, "failure-${System.currentTimeMillis()}.txt")
            report.writeText(build(context, reason, detail), Charsets.UTF_8)
            directory
                .listFiles()
                ?.filter { it.isFile && it.name.startsWith("failure-") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(MAX_INTERNAL_REPORTS)
                ?.forEach(File::delete)
            report
        }.getOrNull()

    fun build(
        context: Context,
        reason: RecoveryReason,
        detail: String?,
    ): String {
        val packageInfo =
            context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = packageInfo.versionName ?: "unknown"
        val versionCode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
        return buildString {
            appendLine("AVELOR 故障诊断报告")
            appendLine("report_id=${UUID.randomUUID()}")
            appendLine("created_at=${Instant.now()}")
            appendLine("app_version=$versionName ($versionCode)")
            appendLine("build_revision=${BuildConfig.BUILD_REVISION}")
            appendLine("android_sdk=${Build.VERSION.SDK_INT}")
            appendLine("android_release=${Build.VERSION.RELEASE}")
            appendLine("manufacturer=${Build.MANUFACTURER}")
            appendLine("device_model=${Build.MODEL}")
            appendLine("startup_reason=${reason.name}")
            appendLine()
            appendLine("[startup_diagnostic]")
            appendLine(detail.orEmpty().take(MAX_DETAIL_CHARS))
            appendLine()
            appendLine("[recent_failure_logs]")
            FailureLogStore.read(context).take(MAX_LOG_ENTRIES).forEach { entry ->
                appendLine(
                    String.format(
                        Locale.ROOT,
                        "%s | %s | %s",
                        Instant.ofEpochMilli(entry.timestamp),
                        entry.source,
                        entry.message.take(MAX_LOG_MESSAGE_CHARS),
                    ),
                )
            }
            appendLine()
            appendLine("[privacy]")
            appendLine("This report excludes database files, inventory, recipes, images, credentials and tokens.")
        }
    }

    private const val MAX_INTERNAL_REPORTS = 10
    private const val MAX_DETAIL_CHARS = 12_000
    private const val MAX_LOG_ENTRIES = 30
    private const val MAX_LOG_MESSAGE_CHARS = 2_000
}
