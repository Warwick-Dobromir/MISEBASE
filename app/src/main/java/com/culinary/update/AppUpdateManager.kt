package com.culinary.update

import android.content.Context
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AvailableAppUpdate(
    val revision: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val sha256: String,
)

object AppUpdateManager {
    private const val RELEASE_API =
        "https://api.github.com/repos/Warwick-Dobromir/MISEBASE/releases/latest"
    private const val PREFS = "misebase_app_updates"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val DISMISS_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private const val APK_NAME = "app-debug.apk"

    suspend fun checkLatest(
        context: Context,
        installedRevision: String,
    ): AvailableAppUpdate? = withContext(Dispatchers.IO) {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - preferences.getLong("last_check_at", 0L) < CHECK_INTERVAL_MS) {
            return@withContext null
        }

        runCatching {
            val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MISEBASE-Android-Updater")
            }
            val release = connection.useResponse { JSONObject(it) }
            val body = release.optString("body")
            val revision = Regex(
                "MISEBASE_BUILD_REVISION:\\s*([0-9a-f]{40})",
                RegexOption.IGNORE_CASE,
            ).find(body)?.groupValues?.get(1) ?: return@runCatching null
            val sha256 = Regex(
                "MISEBASE_APK_SHA256:\\s*([0-9a-f]{64})",
                RegexOption.IGNORE_CASE,
            ).find(body)?.groupValues?.get(1) ?: return@runCatching null

            val assets = release.optJSONArray("assets") ?: return@runCatching null
            val apk = (0 until assets.length())
                .asSequence()
                .map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name") == APK_NAME }
                ?: return@runCatching null
            val downloadUrl = apk.optString("browser_download_url")
            if (downloadUrl.isBlank()) return@runCatching null

            // 即使已经是最新构建，也记录本次成功检查，避免每次启动都请求 GitHub。
            preferences.edit().putLong("last_check_at", now).apply()
            if (revision.equals(installedRevision, ignoreCase = true)) return@runCatching null
            val dismissedRevision = preferences.getString("dismissed_revision", null)
            val dismissedAt = preferences.getLong("dismissed_at", 0L)
            if (dismissedRevision == revision && now - dismissedAt < DISMISS_INTERVAL_MS) {
                return@runCatching null
            }

            AvailableAppUpdate(
                revision = revision,
                releaseNotes = body.substringAfter("\n\n", "").trim(),
                downloadUrl = downloadUrl,
                sha256 = sha256.lowercase(),
            )
        }.getOrNull()
    }

    suspend fun download(
        context: Context,
        update: AvailableAppUpdate,
    ): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val temporaryFile = File(directory, "$APK_NAME.download")
        val apkFile = File(directory, APK_NAME)
        val connection = (URL(update.downloadUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "MISEBASE-Android-Updater")
        }
        try {
            connection.inputStream.use { input ->
                temporaryFile.outputStream().buffered().use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }

        check(temporaryFile.isFile && temporaryFile.length() > 0L) {
            "下载文件为空，请检查网络后重试。"
        }
        val actualSha256 = MessageDigest.getInstance("SHA-256")
            .digest(temporaryFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        check(actualSha256.equals(update.sha256, ignoreCase = true)) {
            "安装包完整性校验失败，文件未安装。"
        }
        if (apkFile.exists()) apkFile.delete()
        check(temporaryFile.renameTo(apkFile)) { "无法保存安装包，请重试。" }
        apkFile
    }

    fun installUri(context: Context, apkFile: File) =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )

    fun dismiss(context: Context, revision: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("dismissed_revision", revision)
            .putLong("dismissed_at", System.currentTimeMillis())
            .apply()
    }

    private inline fun <T> HttpURLConnection.useResponse(block: (String) -> T): T {
        try {
            check(responseCode in 200..299) { "GitHub 更新检查失败：HTTP $responseCode" }
            return block(inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } finally {
            disconnect()
        }
    }
}
