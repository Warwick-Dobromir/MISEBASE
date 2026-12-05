package com.culinary.core.data.settings

import android.content.Context
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.DispatcherProvider
import com.culinary.core.common.ErrorCode
import com.culinary.core.common.IdGenerator
import com.culinary.core.common.Outcome
import com.culinary.core.data.backup.BackupArchiveVerifier
import com.culinary.core.data.backup.RestoreBundleExecutor
import com.culinary.core.data.backup.RestorePrecheck
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.domain.platform.AutoBackupRequest
import com.culinary.core.domain.platform.AutoBackupRunResult
import com.culinary.core.domain.platform.AutoBackupRunner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Provider

/** 手动备份导出结果：归档名与字节数，用于界面回显。 */
data class BackupExportResult(
    val archiveName: String,
    val sizeBytes: Long,
)

/** 恢复结果：备份来源信息与应用内生成的操作 id。 */
data class RestoreArchiveResult(
    val restoreId: String,
    val backupAppVersionName: String,
    val backupSchemaVersion: Int,
    val backupCreatedAt: String,
)

/**
 * 设置页的备份/恢复出口（Stage 6 UI 接线）。
 *
 * 只做编排复用：备份走既有 [AutoBackupRunner]（写屏障 + checkpoint + 归档 + 校验 + 记录），
 * 恢复走既有 `BackupArchiveVerifier` → `RestorePrecheck` → [RestoreExecutor] 序列，
 * **不新增/修改任何备份算法或数据库结构**。
 *
 * 放在 `core:data` 的原因：`app` 的依赖白名单不含 `core:domain`/`core:database`
 * （`config/module-dependencies.json`），而 `BackupStoragePort`、`AutoBackupRunner`、
 * `CulinaryDatabase` 都在这些层。本类把实现细节收敛在数据层，对外只暴露
 * `core:common` 结果类型与 Java IO 流，UI 不需要感知端口与数据库句柄。
 */
class SettingsMaintenance
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val runner: AutoBackupRunner,
        private val databaseProvider: Provider<CulinaryDatabase>,
        private val idGenerator: IdGenerator,
        private val dispatchers: DispatcherProvider,
        private val restoreBundleExecutor: RestoreBundleExecutor,
    ) {
        /** 当前数据库 schema 版本（`PRAGMA user_version`），用于诊断与恢复预检。 */
        fun currentSchemaVersion(): Int =
            runCatching {
                databaseProvider.get().openHelper.readableDatabase.query("PRAGMA user_version").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else 0
                }
            }.getOrDefault(0)

        /** 当前数据库文件字节数；文件不存在返回 0。 */
        fun databaseSizeBytes(): Long = databaseFile().let { file -> if (file.isFile) file.length() else 0L }

        /**
         * 生成一份完整备份并写入调用方提供的流（SAF 输出流）。
         *
         * 成功条件与自动备份一致：归档存在、校验通过、`backup_record` 已写；
         * 失败返回可展示的 [CulinaryError]。
         */
        suspend fun exportBackup(output: OutputStream): Outcome<BackupExportResult> =
            withContext(dispatchers.io) {
                when (val result = runner.run(AutoBackupRequest())) {
                    is AutoBackupRunResult.Success -> copyArchive(result.archivePath, output)
                    is AutoBackupRunResult.Retry ->
                        failure(
                            message = "backup runner is retryable: ${result.reason}",
                            code = ErrorCode.BACKUP_003,
                            retryable = true,
                        )

                    is AutoBackupRunResult.Failure ->
                        failure(
                            message = "backup failed: ${result.reason}",
                            code = ErrorCode.BACKUP_001,
                        )
                }
            }

        /**
         * 从归档恢复数据库。
         *
         * 顺序：整包读入 → 校验（结构/manifest/checksums/逐文件哈希）→ 预检（格式与 schema 兼容）
         * → 取出数据库条目 → [RestoreExecutor]（写屏障、关连接、回滚副本、原子装库、journal）。
         *
         * **成功后数据库连接保持关闭**：调用方必须重启应用再使用。
         */
        suspend fun restoreBackup(input: InputStream, acceptPartial: Boolean = false): Outcome<RestoreArchiveResult> =
            withContext(dispatchers.io) {
                if (!restoreDirectory().isDirectory && !restoreDirectory().mkdirs()) {
                    return@withContext failure("cannot create restore staging directory", ErrorCode.BACKUP_003)
                }
                val restoreId = idGenerator.newId()
                val archiveFile = File(restoreDirectory(), "incoming-$restoreId.zip")
                val stagingRoot = File(restoreDirectory(), "staging-$restoreId")
                try {
                    copyArchiveInput(input, archiveFile)
                    val manifest =
                        when (val verified = archiveFile.inputStream().use { BackupArchiveVerifier().verify(it) }) {
                            is Outcome.Success -> verified.value
                            is Outcome.Failure -> return@withContext verified
                        }
                    when (
                        val prechecked = RestorePrecheck(
                            currentSchemaVersion = currentSchemaVersion(),
                            testedMigrationSources = setOf(2, 3, 4, 5),
                        ).check(manifest, acceptPartial = acceptPartial)
                    ) {
                        is Outcome.Failure -> return@withContext prechecked
                        is Outcome.Success -> Unit
                    }

                    val staged =
                        try {
                            extractPayloads(archiveFile, manifest, stagingRoot)
                        } catch (e: IOException) {
                            return@withContext failure(
                                message = "cannot stage migration payloads: ${e.message}",
                                code = ErrorCode.BACKUP_001,
                                cause = e,
                            )
                        }
                    when (val restored = restoreBundleExecutor.restore(staged.databaseFile, staged.imagesDirectory, restoreId)) {
                        is Outcome.Success ->
                            Outcome.success(
                                RestoreArchiveResult(
                                    restoreId = restored.value.restoreId,
                                    backupAppVersionName = manifest.app.versionName,
                                    backupSchemaVersion = manifest.app.schemaVersion,
                                    backupCreatedAt = manifest.createdAt,
                                ),
                            )
                        is Outcome.Failure -> restored
                    }
                } catch (e: IOException) {
                    failure(
                        message = "cannot read selected archive: ${e.message}",
                        code = ErrorCode.BACKUP_003,
                        retryable = true,
                        cause = e,
                    )
                } finally {
                    archiveFile.delete()
                    deleteTree(stagingRoot)
                }
            }

        private fun copyArchiveInput(input: InputStream, target: File) {
            input.use { source ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_ARCHIVE_BYTES) throw IOException("archive exceeds maximum compressed size")
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
        }

        private fun extractPayloads(
            archive: File,
            manifest: com.culinary.core.data.backup.BackupManifest,
            stagingRoot: File,
        ): StagedPayloads {
            deleteTree(stagingRoot)
            if (!stagingRoot.isDirectory && !stagingRoot.mkdirs()) throw IOException("cannot create staging directory")
            if (manifest.attachments.any { it.kind != "image" || !it.path.startsWith("images/") }) {
                throw IOException("unsupported attachment type or location")
            }
            val expected = (manifest.database.map { it.path } + manifest.attachments.map { it.path }).toSet()
            ZipInputStream(archive.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name in expected) {
                        if (!isSafeArchivePath(entry.name)) throw IOException("unsafe payload path: ${entry.name}")
                        val target = File(stagingRoot, entry.name)
                        val prefix = stagingRoot.canonicalFile.path + File.separator
                        if (!target.canonicalFile.path.startsWith(prefix)) throw IOException("payload path escaped staging directory")
                        val parent = target.parentFile ?: throw IOException("payload has no parent directory")
                        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("cannot create payload directory")
                        FileOutputStream(target).use { output ->
                            zip.copyTo(output)
                            output.flush()
                            output.fd.sync()
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            expected.forEach { path ->
                val file = File(stagingRoot, path)
                if (!file.isFile) throw IOException("payload missing after extraction: $path")
            }
            val databasePath = manifest.database.single().path
            val imagesDirectory = File(stagingRoot, "images")
            if (!imagesDirectory.isDirectory && !imagesDirectory.mkdirs()) throw IOException("cannot create empty images directory")
            return StagedPayloads(File(stagingRoot, databasePath), imagesDirectory)
        }

        private fun deleteTree(file: File) {
            if (!file.exists()) return
            if (file.isDirectory) file.listFiles()?.forEach(::deleteTree)
            if (!file.delete()) throw IOException("cannot delete staging path: ${file.path}")
        }

        private data class StagedPayloads(val databaseFile: File, val imagesDirectory: File)

        private fun copyArchive(
            archivePath: String,
            output: OutputStream,
        ): Outcome<BackupExportResult> {
            val archive = File(archivePath)
            if (!archive.isFile) {
                return failure("backup archive is missing: $archivePath", ErrorCode.BACKUP_001)
            }
            return try {
                archive.inputStream().use { input -> input.copyTo(output) }
                output.flush()
                Outcome.success(BackupExportResult(archive.name, archive.length()))
            } catch (e: IOException) {
                failure(
                    message = "cannot write the backup archive: ${e.message}",
                    code = ErrorCode.BACKUP_003,
                    retryable = true,
                    cause = e,
                )
            }
        }

        private fun readEntry(
            archive: ByteArray,
            entryName: String,
        ): ByteArray? {
            ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == entryName) {
                        return zip.readBytes()
                    }
                    entry = zip.nextEntry
                }
            }
            return null
        }

        private fun extractImages(
            archive: ByteArray,
            manifest: com.culinary.core.data.backup.BackupManifest,
            stagingRoot: File,
        ): File {
            deleteTree(stagingRoot)
            if (!stagingRoot.isDirectory && !stagingRoot.mkdirs()) throw IOException("cannot create staging directory")
            val expected = manifest.attachments.filter { it.kind == "image" }.associateBy { it.path }
            if (expected.size != manifest.attachments.size) throw IOException("unsupported attachment kind")
            val imagesDir = File(stagingRoot, "images")
            if (!imagesDir.isDirectory && !imagesDir.mkdirs()) throw IOException("cannot create staged images directory")
            ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (expected.containsKey(entry.name)) {
                        val target = File(stagingRoot, entry.name)
                        val canonicalRoot = stagingRoot.canonicalFile.path + File.separator
                        if (!target.canonicalFile.path.startsWith(canonicalRoot)) {
                            throw IOException("unsafe attachment path: ${entry.name}")
                        }
                        target.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("cannot create attachment directory") }
                        target.outputStream().use { output -> zip.copyTo(output) }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            expected.keys.forEach { path ->
                if (!File(stagingRoot, path).isFile) throw IOException("staged attachment missing: $path")
            }
            return imagesDir
        }

        private fun deleteTree(file: File) {
            if (!file.exists()) return
            if (file.isDirectory) file.listFiles()?.forEach(::deleteTree)
            if (!file.delete()) throw IOException("cannot delete staging path: ${file.path}")
        }

        private fun databaseFile(): File = context.getDatabasePath(CulinaryDatabase.DATABASE_NAME)

        private fun restoreDirectory(): File = File(context.filesDir, RESTORE_DIRECTORY)

        private fun failure(
            message: String,
            code: ErrorCode,
            retryable: Boolean = false,
            cause: Throwable? = null,
        ): Outcome<Nothing> =
            Outcome.failure(
                CulinaryError.Transfer(
                    message = message,
                    code = code,
                    retryable = retryable,
                    cause = cause,
                ),
            )

        private companion object {
            const val MAX_ARCHIVE_BYTES = 1L * 1024 * 1024 * 1024
            const val RESTORE_DIRECTORY = "restore"
            const val JOURNAL_FILE = "journal.json"
            const val ROLLBACK_DIRECTORY = "rollback"
        }
    }
