package com.culinary.core.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.culinary.core.common.Clock
import com.culinary.core.common.CulinaryError
import com.culinary.core.common.ErrorCode
import com.culinary.core.common.Outcome
import com.culinary.core.database.CulinaryDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.inject.Provider

/**
 * Coordinates database and image-directory replacement as one recoverable operation.
 * The database executor retains its existing WAL/SQLite safeguards; this outer journal
 * extends rollback coverage to filesDir/images and is checked before Room opens at startup.
 */
@Suppress("TooGenericExceptionCaught", "LongMethod", "TooManyFunctions")
class RestoreBundleExecutor(
    private val context: Context,
    private val databaseProvider: Provider<CulinaryDatabase>,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val writeBarrier: WriteBarrier,
    private val beforeImagesInstallHook: (() -> Unit)? = null,
) {
    private val restoreRoot = File(context.filesDir, RESTORE_DIRECTORY)
    private val rollbackRoot = File(restoreRoot, ROLLBACK_DIRECTORY)
    private val databaseFile = context.getDatabasePath(CulinaryDatabase.DATABASE_NAME)
    private val targetImages = File(context.filesDir, BackupLayout.IMAGES_DIR)
    private val bundleJournalFile = File(restoreRoot, BUNDLE_JOURNAL)
    private val databaseJournalStore = RestoreJournalStore(File(restoreRoot, DATABASE_JOURNAL))

    suspend fun restore(
        databaseSource: File,
        stagedImages: File,
        restoreId: String,
        expectedSchemaVersion: Int,
        expectedCounts: Map<String, Long>,
        allowMissingImages: Boolean = false,
        requireCompleteCounts: Boolean = false,
    ): Outcome<RestoreOutcome> =
        withContext(ioDispatcher) {
            if (!stagedImages.isDirectory) return@withContext failure("staged image directory is missing")
            try {
                verifyDatabase(databaseSource)
                verifySchemaVersion(databaseSource, expectedSchemaVersion)
                verifyTableCounts(databaseSource, expectedCounts, requireCompleteCounts)
                verifyImageReferences(databaseSource, stagedImages, allowMissingImages)
                MigrationIdentitySanitizer.sanitize(databaseSource)
                verifyDatabase(databaseSource)
            } catch (e: Exception) {
                return@withContext failure("staged migration validation failed: ${e.message}", e)
            }
            val requiredSpace =
                databaseSource.length() + directorySize(stagedImages) + directorySize(targetImages) +
                    databaseFile.length()
            if (bundleJournalFile.exists()) return@withContext failure("an unfinished bundle restore exists")
            if (!restoreRoot.isDirectory && !restoreRoot.mkdirs()) {
                return@withContext failure("cannot create restore directory")
            }
            if (!rollbackRoot.isDirectory && !rollbackRoot.mkdirs()) {
                return@withContext failure("cannot create rollback directory")
            }

            val rollbackDbFile = File(rollbackRoot, "$restoreId.db")
            val rollbackImagesDir = File(rollbackRoot, "images-$restoreId")
            when (writeBarrier.acquireForBackup()) {
                BarrierAcquireResult.TIMEOUT ->
                    return@withContext failure("write barrier timeout; bundle restore aborted")
                BarrierAcquireResult.ALREADY_HELD ->
                    return@withContext failure("write barrier is already held; bundle restore aborted")
                BarrierAcquireResult.ACQUIRED -> Unit
            }
            val hadImages = targetImages.exists()
            var imageBackupComplete = false
            var journalWritten = false
            var databaseInstallCompleted = false
            var holdBarrierForRecovery = false
            try {
                if (restoreRoot.usableSpace < requiredSpace) {
                    return@withContext failure("insufficient storage for atomic restore")
                }
                writeJournal(
                    BundleRestorePhase.PREPARED,
                    restoreId,
                    rollbackDbFile,
                    rollbackImagesDir,
                    stagedImages,
                    hadImages,
                    false,
                )
                journalWritten = true
                if (hadImages) copyDirectory(targetImages, rollbackImagesDir)
                imageBackupComplete = true
                writeJournal(
                    BundleRestorePhase.ASSETS_BACKED_UP,
                    restoreId,
                    rollbackDbFile,
                    rollbackImagesDir,
                    stagedImages,
                    hadImages,
                    true,
                )

                val restored =
                    RestoreExecutor(
                        databaseProvider = databaseProvider,
                        databaseFile = databaseFile,
                        journalStore = databaseJournalStore,
                        rollbackDirectory = rollbackRoot,
                        clock = clock,
                        ioDispatcher = ioDispatcher,
                        writeBarrier = writeBarrier,
                    ).restoreDatabaseFile(databaseSource, restoreId, barrierAlreadyHeld = true)

                if (restored is Outcome.Failure) {
                    val databaseJournalRead = databaseJournalStore.read()
                    val databaseJournal =
                        when (databaseJournalRead) {
                            is Outcome.Success -> databaseJournalRead.value
                            is Outcome.Failure -> null
                        }
                    val databaseNeedsRecovery =
                        databaseJournalRead is Outcome.Failure &&
                            databaseJournalRead.error.code != ErrorCode.NF_001 ||
                            databaseJournal?.phase == RestorePhase.RECOVERY_REQUIRED
                    val assetsRestored = rollbackImages(rollbackImagesDir, hadImages, imageBackupComplete)
                    if (databaseNeedsRecovery || !assetsRestored) {
                        holdBarrierForRecovery = true
                        runCatching { databaseProvider.get().close() }
                        writeJournal(
                            BundleRestorePhase.RECOVERY_REQUIRED,
                            restoreId,
                            rollbackDbFile,
                            rollbackImagesDir,
                            stagedImages,
                            hadImages,
                            imageBackupComplete,
                        )
                        return@withContext failure(
                            "database restore failed; recovery required",
                            code = ErrorCode.BACKUP_004,
                        )
                    }
                    clearBundleJournal()
                    return@withContext restored
                }

                databaseInstallCompleted = true
                writeJournal(
                    BundleRestorePhase.DATABASE_INSTALLED,
                    restoreId,
                    rollbackDbFile,
                    rollbackImagesDir,
                    stagedImages,
                    hadImages,
                    true,
                )
                beforeImagesInstallHook?.invoke()
                installDirectory(stagedImages, targetImages, restoreId)
                writeJournal(
                    BundleRestorePhase.ASSETS_INSTALLED,
                    restoreId,
                    rollbackDbFile,
                    rollbackImagesDir,
                    stagedImages,
                    hadImages,
                    true,
                )
                verifyDatabase(databaseFile)
                writeJournal(
                    BundleRestorePhase.DONE,
                    restoreId,
                    rollbackDbFile,
                    rollbackImagesDir,
                    stagedImages,
                    hadImages,
                    true,
                )
                Outcome.success((restored as Outcome.Success).value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!journalWritten) {
                    failure("bundle restore preparation failed: ${e.message}", e)
                } else {
                    val journalPhase =
                        (databaseJournalStore.read() as? Outcome.Success)?.value?.phase
                    val databaseMayHaveChanged =
                        databaseInstallCompleted ||
                            journalPhase == RestorePhase.DB_INSTALLED ||
                            journalPhase == RestorePhase.VERIFIED ||
                            journalPhase == RestorePhase.DONE ||
                            journalPhase == RestorePhase.RECOVERY_REQUIRED
                    val databaseRolledBack = rollbackDatabase(rollbackDbFile, databaseMayHaveChanged)
                    val assetsRolledBack = rollbackImages(rollbackImagesDir, hadImages, imageBackupComplete)
                    val complete = databaseRolledBack && assetsRolledBack
                    if (!complete) {
                        holdBarrierForRecovery = true
                        runCatching { databaseProvider.get().close() }
                    }
                    writeJournal(
                        if (complete) BundleRestorePhase.ROLLED_BACK else BundleRestorePhase.RECOVERY_REQUIRED,
                        restoreId,
                        rollbackDbFile,
                        rollbackImagesDir,
                        stagedImages,
                        hadImages,
                        imageBackupComplete,
                    )
                    if (complete) clearBundleJournal()
                    failure(
                        if (complete) {
                            "bundle restore failed and was rolled back: ${e.message}"
                        } else {
                            "bundle restore and rollback failed; recovery required: ${e.message}"
                        },
                        e,
                        if (complete) ErrorCode.BACKUP_003 else ErrorCode.BACKUP_004,
                    )
                }
            } finally {
                if (!holdBarrierForRecovery) writeBarrier.releaseForBackup()
            }
        }

    /** Must run before StartupCoordinator reads or opens the Room database. Returns null on success. */
    suspend fun recoverIfInterrupted(): String? =
        withContext(ioDispatcher) {
            if (!bundleJournalFile.exists()) {
                val legacyRecovery =
                    RestoreExecutor(
                        databaseProvider = databaseProvider,
                        databaseFile = databaseFile,
                        journalStore = databaseJournalStore,
                        rollbackDirectory = rollbackRoot,
                        clock = clock,
                        ioDispatcher = ioDispatcher,
                        writeBarrier = writeBarrier,
                    ).recoverIfInterrupted()
                return@withContext when (legacyRecovery) {
                    is Outcome.Success -> null
                    is Outcome.Failure -> legacyRecovery.error.code.value
                }
            }
            val journal =
                try {
                    BackupJson.decodeFromString(BundleRestoreJournal.serializer(), bundleJournalFile.readText())
                } catch (e: Exception) {
                    return@withContext "bundle restore journal is corrupt: ${e.message}"
                }
            if (journal.phase == BundleRestorePhase.DONE || journal.phase == BundleRestorePhase.ROLLED_BACK) {
                clearBundleJournal()
                return@withContext null
            }

            val rollbackDb = File(journal.databaseRollbackPath)
            val databaseJournalRead = databaseJournalStore.read()
            if (databaseJournalRead is Outcome.Failure && databaseJournalRead.error.code != ErrorCode.NF_001) {
                return@withContext "database restore journal is unreadable; recovery required"
            }
            val databasePhase =
                when (databaseJournalRead) {
                    is Outcome.Success -> databaseJournalRead.value.phase
                    is Outcome.Failure -> null
                }
            val databaseJournalIndicatesReplacement =
                databasePhase == RestorePhase.DB_MOVED_ASIDE ||
                    databasePhase == RestorePhase.DB_INSTALLED ||
                    databasePhase == RestorePhase.VERIFIED ||
                    databasePhase == RestorePhase.DONE ||
                    databasePhase == RestorePhase.RECOVERY_REQUIRED
            val dbNeedsRollback =
                journal.phase.ordinal >= BundleRestorePhase.DATABASE_INSTALLED.ordinal ||
                    databaseJournalIndicatesReplacement
            if (rollbackDb.isFile) {
                if (!rollbackDatabase(rollbackDb, databaseMayHaveChanged = true)) {
                    return@withContext "database rollback failed; recovery required"
                }
            } else if (dbNeedsRollback) {
                return@withContext "database rollback copy is missing; recovery required"
            }

            if (journal.imageBackupComplete) {
                val rollbackDir = File(journal.imagesRollbackPath)
                if (journal.hadImages) {
                    val restored =
                        runCatching {
                            installDirectory(
                                rollbackDir,
                                targetImages,
                                journal.restoreId,
                            )
                        }.isSuccess
                    if (!rollbackDir.isDirectory || !restored) {
                        return@withContext "image rollback failed; recovery required"
                    }
                } else {
                    deleteTree(targetImages)
                }
            }
            databaseJournalStore.clear()
            writeJournal(
                BundleRestorePhase.ROLLED_BACK,
                journal.restoreId,
                rollbackDb,
                File(journal.imagesRollbackPath),
                File(journal.stagedImagesPath),
                journal.hadImages,
                journal.imageBackupComplete,
            )
            clearBundleJournal()
            null
        }

    private fun verifySchemaVersion(
        file: File,
        expectedVersion: Int,
    ) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getInt(0) != expectedVersion) {
                    throw IOException("manifest/database schema version mismatch")
                }
            }
        }
    }

    private fun verifyTableCounts(
        file: File,
        expectedCounts: Map<String, Long>,
        requireCompleteCounts: Boolean,
    ) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val actualTables =
                db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                    null,
                ).use { cursor ->
                    buildSet {
                        while (cursor.moveToNext()) add(cursor.getString(0))
                    }
                }
            if (requireCompleteCounts && actualTables != expectedCounts.keys) {
                throw IOException("manifest table count set does not match database schema")
            }
            if (expectedCounts.isEmpty()) return
            expectedCounts.forEach { (table, expected) ->
                if (expected < 0L) throw IOException("negative table count in manifest")
                if (table !in actualTables) throw IOException("manifest table is missing: $table")
                val escaped = table.replace("\"", "\"\"")
                val actual =
                    db.rawQuery("SELECT COUNT(*) FROM \"$escaped\"", null).use { cursor ->
                        if (!cursor.moveToFirst()) throw IOException("cannot count table: $table")
                        cursor.getLong(0)
                    }
                if (actual != expected) throw IOException("table count mismatch: $table")
            }
        }
    }

    private fun verifyImageReferences(
        database: File,
        stagedImages: File,
        allowMissingImages: Boolean,
    ) {
        val stagingRoot = stagedImages.parentFile ?: throw IOException("staging root is missing")
        val imageRoot = stagedImages.canonicalFile
        val expected = LinkedHashMap<String, Pair<Long, String>>()
        SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            val hasImageTable =
                db.rawQuery(
                    "SELECT 1 FROM sqlite_master WHERE type='table' AND name='image_asset'",
                    null,
                ).use { it.moveToFirst() }
            if (hasImageTable) {
                db.rawQuery(
                    "SELECT relative_path, byte_size, sha256 FROM image_asset WHERE deleted_at IS NULL",
                    null,
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(0)
                        val size = cursor.getLong(1)
                        val sha256 = cursor.getString(2)
                        if (!path.startsWith("images/") || !isSafeArchivePath(path)) {
                            throw IOException("unsafe database image path: $path")
                        }
                        if (size < 0L || !sha256.matches(Regex("[0-9a-f]{64}"))) {
                            throw IOException("invalid database image metadata: $path")
                        }
                        if (expected.put(path, size to sha256) != null) {
                            throw IOException("duplicate database image path: $path")
                        }
                    }
                }
            }

            val tree = stagedImages.walkTopDown().toList()
            if (tree.any { Files.isSymbolicLink(it.toPath()) }) {
                throw IOException("symbolic links are not allowed in staged images")
            }
            val actualFiles = tree.filter { it.isFile }.map { file ->
                if (!file.canonicalFile.path.startsWith(imageRoot.path + File.separator)) {
                    throw IOException("image escaped staging root")
                }
                "images/" + file.relativeTo(stagedImages).invariantSeparatorsPath
            }.toSet()

            val invalidPaths =
                expected.filter { (path, metadata) ->
                    val file = File(stagingRoot, path)
                    !file.isFile || file.length() != metadata.first || hashFile(file) != metadata.second
                }.keys
            if (invalidPaths.isNotEmpty() && !allowMissingImages) {
                throw IOException("database image references and archive assets differ")
            }
            if (invalidPaths.isNotEmpty()) {
                db.beginTransaction()
                try {
                    val deletedAt = clock.now().toEpochMilli()
                    invalidPaths.forEach { path ->
                        db.execSQL(
                            "UPDATE image_asset SET deleted_at = ? WHERE relative_path = ? AND deleted_at IS NULL",
                            arrayOf(deletedAt, path),
                        )
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                invalidPaths.forEach { path ->
                    val file = File(stagingRoot, path)
                    if (file.exists() && !file.delete()) {
                        throw IOException("cannot remove incomplete staged image: $path")
                    }
                }
            }
            val remainingExpected = expected.keys - invalidPaths
            val remainingFiles =
                stagedImages.walkTopDown()
                    .filter { it.isFile }
                    .map { "images/" + it.relativeTo(stagedImages).invariantSeparatorsPath }
                    .toSet()
            if (remainingFiles != remainingExpected) {
                throw IOException("database image references and archive assets differ")
            }
        }
    }

    private fun hashFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun directorySize(directory: File): Long =
        if (!directory.exists()) {
            0L
        } else if (directory.isFile) {
            directory.length()
        } else {
            directory.listFiles()?.sumOf(::directorySize) ?: 0L
        }

    private fun rollbackDatabase(
        backup: File,
        databaseMayHaveChanged: Boolean,
    ): Boolean =
        runCatching {
            if (!backup.isFile) {
                if (databaseMayHaveChanged || !databaseFile.isFile) {
                    throw IOException("database rollback copy is missing")
                }
            } else {
                databaseProvider.get().close()
                AtomicFiles.copyAtomically(backup, databaseFile)
                File("${databaseFile.path}-wal").delete()
                File("${databaseFile.path}-shm").delete()
                verifyDatabase(databaseFile)
            }
        }.isSuccess

    private fun rollbackImages(
        backup: File,
        hadImages: Boolean,
        backupComplete: Boolean,
    ): Boolean =
        runCatching {
            if (!backupComplete) return@runCatching
            if (hadImages) {
                if (!backup.isDirectory) throw IOException("image rollback directory is missing")
                installDirectory(backup, targetImages, "rollback")
            } else {
                deleteTree(targetImages)
            }
        }.isSuccess

    private fun verifyDatabase(file: File) {
        if (!file.isFile) throw IOException("database file is missing")
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA quick_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                    throw IOException("database quick_check failed")
                }
            }
            db.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                if (cursor.moveToFirst()) throw IOException("database foreign_key_check failed")
            }
        }
    }

    private fun installDirectory(
        source: File,
        target: File,
        suffix: String,
    ) {
        val parent = target.parentFile ?: throw IOException("image target has no parent")
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("cannot create image parent")
        val temporary = File(parent, ".${target.name}-$suffix.tmp")
        val displaced = File(parent, ".${target.name}-$suffix.old")
        deleteTree(temporary)
        deleteTree(displaced)
        copyDirectory(source, temporary)
        try {
            if (target.exists()) moveDirectory(target, displaced)
            moveDirectory(temporary, target)
            deleteTree(displaced)
        } catch (e: Exception) {
            deleteTree(target)
            if (displaced.exists()) moveDirectory(displaced, target)
            throw e
        } finally {
            deleteTree(temporary)
        }
    }

    private fun copyDirectory(
        source: File,
        target: File,
    ) {
        if (!source.isDirectory) throw IOException("source directory is missing: ${source.path}")
        if (Files.isSymbolicLink(source.toPath())) throw IOException("symbolic links are not allowed")
        if (!target.isDirectory && !target.mkdirs()) throw IOException("cannot create directory: ${target.path}")
        source.listFiles()?.forEach { child ->
            if (Files.isSymbolicLink(child.toPath())) throw IOException("symbolic links are not allowed")
            val destination = File(target, child.name)
            if (child.isDirectory) {
                copyDirectory(child, destination)
            } else {
                child.inputStream().use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                        output.flush()
                        output.fd.sync()
                    }
                }
            }
        }
    }

    private fun moveDirectory(
        source: File,
        target: File,
    ) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath())
        }
    }

    private fun deleteTree(file: File) {
        if (!file.exists()) return
        if (file.isDirectory) file.listFiles()?.forEach(::deleteTree)
        if (!file.delete()) throw IOException("cannot delete ${file.path}")
    }

    private fun writeJournal(
        phase: BundleRestorePhase,
        restoreId: String,
        rollbackDatabase: File,
        rollbackImages: File,
        stagedImages: File,
        hadImages: Boolean,
        imageBackupComplete: Boolean,
    ) {
        if (!restoreRoot.isDirectory && !restoreRoot.mkdirs()) throw IOException("cannot create restore directory")
        val journal =
            BundleRestoreJournal(
                restoreId = restoreId,
                phase = phase,
                databaseRollbackPath = rollbackDatabase.absolutePath,
                imagesRollbackPath = rollbackImages.absolutePath,
                stagedImagesPath = stagedImages.absolutePath,
                hadImages = hadImages,
                imageBackupComplete = imageBackupComplete,
                updatedAt = clock.now().toString(),
            )
        val temporary = File(restoreRoot, ".$BUNDLE_JOURNAL.tmp")
        FileOutputStream(temporary).use { output ->
            output.write(BackupJson.encodeToString(BundleRestoreJournal.serializer(), journal).toByteArray())
            output.flush()
            output.fd.sync()
        }
        try {
            Files.move(
                temporary.toPath(),
                bundleJournalFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temporary.toPath(), bundleJournalFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        AtomicFiles.fsyncDirectory(restoreRoot)
    }

    private fun clearBundleJournal() {
        if (bundleJournalFile.exists() && !bundleJournalFile.delete()) throw IOException("cannot clear bundle journal")
        AtomicFiles.fsyncDirectory(restoreRoot)
    }

    private fun failure(
        message: String,
        cause: Throwable? = null,
        code: ErrorCode = ErrorCode.BACKUP_003,
    ): Outcome<Nothing> = Outcome.failure(CulinaryError.Transfer(message, code, cause = cause))

    private companion object {
        const val RESTORE_DIRECTORY = "restore"
        const val ROLLBACK_DIRECTORY = "rollback"
        const val BUNDLE_JOURNAL = "bundle-journal.json"
        const val DATABASE_JOURNAL = "journal.json"
    }
}

@Serializable
private data class BundleRestoreJournal(
    @SerialName("restore_id") val restoreId: String,
    val phase: BundleRestorePhase,
    @SerialName("database_rollback_path") val databaseRollbackPath: String,
    @SerialName("images_rollback_path") val imagesRollbackPath: String,
    @SerialName("staged_images_path") val stagedImagesPath: String,
    @SerialName("had_images") val hadImages: Boolean,
    @SerialName("image_backup_complete") val imageBackupComplete: Boolean,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
private enum class BundleRestorePhase {
    PREPARED,
    ASSETS_BACKED_UP,
    DATABASE_INSTALLED,
    ASSETS_INSTALLED,
    DONE,
    ROLLED_BACK,
    RECOVERY_REQUIRED,
}
