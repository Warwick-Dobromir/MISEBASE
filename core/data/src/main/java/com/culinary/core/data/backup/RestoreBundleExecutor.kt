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
import javax.inject.Provider

/**
 * Coordinates database and image-directory replacement as one recoverable operation.
 * The database executor retains its existing WAL/SQLite safeguards; this outer journal
 * extends rollback coverage to filesDir/images and is checked before Room opens at startup.
 */
class RestoreBundleExecutor(
    private val context: Context,
    private val databaseProvider: Provider<CulinaryDatabase>,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val writeBarrier: WriteBarrier,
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
    ): Outcome<RestoreOutcome> = withContext(ioDispatcher) {
        if (!stagedImages.isDirectory) return@withContext failure("staged image directory is missing")
        try {
            sanitizeIdentityState(databaseSource)
            verifyDatabase(databaseSource)
        } catch (e: Exception) {
            return@withContext failure("staged database validation failed: ${e.message}", e)
        }
        val requiredSpace = databaseSource.length() + directorySize(stagedImages) + directorySize(targetImages) + databaseFile.length()
        if (restoreRoot.usableSpace < requiredSpace) return@withContext failure("insufficient storage for atomic restore")
        if (bundleJournalFile.exists()) return@withContext failure("an unfinished bundle restore exists")
        if (!restoreRoot.isDirectory && !restoreRoot.mkdirs()) return@withContext failure("cannot create restore directory")
        if (!rollbackRoot.isDirectory && !rollbackRoot.mkdirs()) return@withContext failure("cannot create rollback directory")

        val rollbackDbFile = File(rollbackRoot, "$restoreId.db")
        val rollbackImagesDir = File(rollbackRoot, "images-$restoreId")
        val hadImages = targetImages.exists()
        var imageBackupComplete = false
        writeJournal(BundleRestorePhase.PREPARED, restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, false)

        try {
            if (hadImages) copyDirectory(targetImages, rollbackImagesDir)
            imageBackupComplete = true
            writeJournal(BundleRestorePhase.ASSETS_BACKED_UP, restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, true)

            val restored = RestoreExecutor(
                databaseProvider = databaseProvider,
                databaseFile = databaseFile,
                journalStore = databaseJournalStore,
                rollbackDirectory = rollbackRoot,
                clock = clock,
                ioDispatcher = ioDispatcher,
                writeBarrier = writeBarrier,
            ).restoreDatabaseFile(databaseSource, restoreId)

            if (restored is Outcome.Failure) {
                val databaseNeedsRecovery =
                    (databaseJournalStore.read() as? Outcome.Success)?.value?.phase == RestorePhase.RECOVERY_REQUIRED
                val assetsRestored = rollbackImages(rollbackImagesDir, hadImages, imageBackupComplete)
                if (databaseNeedsRecovery || !assetsRestored) {
                    writeJournal(BundleRestorePhase.RECOVERY_REQUIRED, restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, imageBackupComplete)
                    return@withContext failure("database restore failed; recovery required")
                }
                clearBundleJournal()
                return@withContext restored
            }

            writeJournal(BundleRestorePhase.DATABASE_INSTALLED, restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, true)
            installDirectory(stagedImages, targetImages, restoreId)
            writeJournal(BundleRestorePhase.ASSETS_INSTALLED, restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, true)
            verifyDatabase(databaseFile)
            writeJournal(BundleRestorePhase.DONE, restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, true)
            Outcome.success((restored as Outcome.Success).value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val databaseRolledBack = rollbackDatabase(rollbackDbFile)
            val assetsRolledBack = rollbackImages(rollbackImagesDir, hadImages, imageBackupComplete)
            val complete = databaseRolledBack && assetsRolledBack
            writeJournal(
                if (complete) BundleRestorePhase.ROLLED_BACK else BundleRestorePhase.RECOVERY_REQUIRED,
                restoreId, rollbackDbFile, rollbackImagesDir, stagedImages, hadImages, imageBackupComplete,
            )
            if (complete) clearBundleJournal()
            failure(if (complete) "bundle restore failed and was rolled back: ${e.message}" else "bundle restore and rollback failed; recovery required: ${e.message}", e)
        }
    }

    /** Must run before StartupCoordinator reads or opens the Room database. Returns null on success. */
    suspend fun recoverIfInterrupted(): String? = withContext(ioDispatcher) {
        if (!bundleJournalFile.exists()) {
            val legacyRecovery = RestoreExecutor(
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
                is Outcome.Failure -> legacyRecovery.error.message
            }
        }
        val journal = try {
            BackupJson.decodeFromString(BundleRestoreJournal.serializer(), bundleJournalFile.readText())
        } catch (e: Exception) {
            return@withContext "bundle restore journal is corrupt: ${e.message}"
        }
        if (journal.phase == BundleRestorePhase.DONE || journal.phase == BundleRestorePhase.ROLLED_BACK) {
            clearBundleJournal()
            return@withContext null
        }

        val rollbackDb = File(journal.databaseRollbackPath)
        val dbNeedsRollback = journal.phase.ordinal >= BundleRestorePhase.DATABASE_INSTALLED.ordinal
        if (rollbackDb.isFile) {
            if (!rollbackDatabase(rollbackDb)) return@withContext "database rollback failed; recovery required"
        } else if (dbNeedsRollback) {
            return@withContext "database rollback copy is missing; recovery required"
        }

        if (journal.imageBackupComplete) {
            val rollbackDir = File(journal.imagesRollbackPath)
            if (journal.hadImages) {
                if (!rollbackDir.isDirectory || !runCatching { installDirectory(rollbackDir, targetImages, journal.restoreId) }.isSuccess) {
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

    /**
     * The archive carries business data, never a device's local authentication cache.
     * Delete server-derived identity snapshots and active sessions from the staged copy;
     * the destination must re-authenticate and refresh authorization from its own backend.
     */
    private fun sanitizeIdentityState(file: File) {
        val tables = listOf(
            "active_identity_session",
            "identity_role_permission",
            "identity_membership_role",
            "identity_invitation",
            "identity_role",
            "identity_membership",
            "identity_store",
            "identity_organization",
            "identity_account",
        )
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.beginTransaction()
            try {
                tables.forEach { table ->
                    val exists = db.rawQuery(
                        "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",
                        arrayOf(table),
                    ).use { it.moveToFirst() }
                    if (exists) db.execSQL("DELETE FROM \"$table\"")
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    private fun directorySize(directory: File): Long =
        if (!directory.exists()) 0L else if (directory.isFile) directory.length()
        else directory.listFiles()?.sumOf(::directorySize) ?: 0L

    private fun rollbackDatabase(backup: File): Boolean = runCatching {
        if (!backup.isFile) {
            if (!databaseFile.isFile) throw IOException("database and rollback copy are both missing")
        } else {
            databaseProvider.get().close()
            AtomicFiles.copyAtomically(backup, databaseFile)
            File("${databaseFile.path}-wal").delete()
            File("${databaseFile.path}-shm").delete()
            verifyDatabase(databaseFile)
        }
    }.isSuccess

    private fun rollbackImages(backup: File, hadImages: Boolean, backupComplete: Boolean): Boolean = runCatching {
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
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") throw IOException("database quick_check failed")
            }
            db.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                if (cursor.moveToFirst()) throw IOException("database foreign_key_check failed")
            }
        }
    }

    private fun installDirectory(source: File, target: File, suffix: String) {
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

    private fun copyDirectory(source: File, target: File) {
        if (!source.isDirectory) throw IOException("source directory is missing: ${source.path}")
        if (Files.isSymbolicLink(source.toPath())) throw IOException("symbolic links are not allowed")
        if (!target.isDirectory && !target.mkdirs()) throw IOException("cannot create directory: ${target.path}")
        source.listFiles()?.forEach { child ->
            if (Files.isSymbolicLink(child.toPath())) throw IOException("symbolic links are not allowed")
            val destination = File(target, child.name)
            if (child.isDirectory) copyDirectory(child, destination)
            else child.inputStream().use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output)
                    output.flush()
                    output.fd.sync()
                }
            }
        }
    }

    private fun moveDirectory(source: File, target: File) {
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
        val journal = BundleRestoreJournal(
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
            Files.move(temporary.toPath(), bundleJournalFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temporary.toPath(), bundleJournalFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        AtomicFiles.fsyncDirectory(restoreRoot)
    }

    private fun clearBundleJournal() {
        if (bundleJournalFile.exists() && !bundleJournalFile.delete()) throw IOException("cannot clear bundle journal")
        AtomicFiles.fsyncDirectory(restoreRoot)
    }

    private fun failure(message: String, cause: Throwable? = null): Outcome<Nothing> =
        Outcome.failure(CulinaryError.Transfer(message, ErrorCode.BACKUP_004, cause = cause))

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
