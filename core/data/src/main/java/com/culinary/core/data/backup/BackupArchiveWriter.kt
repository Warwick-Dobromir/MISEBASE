package com.culinary.core.data.backup

import com.culinary.core.common.Clock
import com.culinary.core.common.SystemClock
import com.culinary.core.data.util.Sha256
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A business file included in the portable archive. */
data class BackupAttachmentSource(
    val path: String,
    val mimeType: String,
    val file: File,
    val kind: String = "image",
)

/** Streaming archive writer: payload files are hashed and copied in bounded buffers. */
class BackupArchiveWriter(
    private val clock: Clock = SystemClock,
) {
    fun write(
        output: OutputStream,
        databaseFile: File,
        appVersionName: String,
        appVersionCode: Int,
        schemaVersion: Int,
        @Suppress("UNUSED_PARAMETER") installId: String,
        device: BackupDevice,
        attachments: List<BackupAttachmentSource> = emptyList(),
        counts: Map<String, Long> = emptyMap(),
        backupId: String = UUID.randomUUID().toString(),
    ): BackupManifest {
        require(databaseFile.isFile) { "database file is missing" }
        require(attachments.none { it.path == BackupLayout.DATABASE_FILE }) { "attachment shadows database" }
        val paths = listOf(BackupLayout.DATABASE_FILE) + attachments.map { it.path }
        require(paths.distinct().size == paths.size) { "duplicate archive path" }
        paths.forEach { require(isSafeArchivePath(it)) { "unsafe archive path: $it" } }
        attachments.forEach { require(it.file.isFile) { "attachment is missing: ${it.path}" } }

        val db = BackupDatabaseFile(BackupLayout.DATABASE_FILE, databaseFile.length(), hashFile(databaseFile))
        val attachmentEntries =
            attachments.map {
                BackupAttachmentEntry(it.kind, it.path, it.file.length(), it.mimeType, hashFile(it.file))
            }
        val checksums =
            buildString {
                append(db.sha256).append("  ").append(db.path).append('\n')
                attachmentEntries.forEach { append(it.sha256).append("  ").append(it.path).append('\n') }
            }.toByteArray(Charsets.UTF_8)
        val manifest =
            BackupManifest(
                backupId = backupId,
                createdAt = clock.now().toString(),
                app = BackupApp(appVersionName, appVersionCode, schemaVersion, installId = null),
                device = device,
                database = listOf(db),
                attachments = attachmentEntries,
                counts = counts.toSortedMap(),
                totals =
                    BackupTotals(
                        1 + attachmentEntries.size,
                        db.sizeBytes + attachmentEntries.sumOf { it.sizeBytes },
                    ),
                integrity = BackupIntegrity(BackupIntegrity.VERIFIED, checksumsSha256 = Sha256.of(checksums)),
            )
        val manifestBytes = BackupJson.encodeToString(BackupManifest.serializer(), manifest).toByteArray(Charsets.UTF_8)
        ZipOutputStream(output).use { zip ->
            zip.putBytes(BackupLayout.MANIFEST_JSON, manifestBytes)
            zip.putBytes(BackupLayout.MANIFEST_SHA256, Sha256.of(manifestBytes).toByteArray(Charsets.US_ASCII))
            zip.putBytes(BackupLayout.CHECKSUMS_SHA256, checksums)
            zip.putFile(BackupLayout.DATABASE_FILE, databaseFile)
            attachments.forEach { zip.putFile(it.path, it.file) }
        }
        return manifest
    }

    private fun hashFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun ZipOutputStream.putBytes(
        name: String,
        bytes: ByteArray,
    ) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun ZipOutputStream.putFile(
        name: String,
        file: File,
    ) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }
}
