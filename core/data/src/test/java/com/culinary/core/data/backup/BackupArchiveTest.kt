package com.culinary.core.data.backup

import com.culinary.core.common.Clock
import com.culinary.core.common.Outcome
import com.culinary.core.data.util.Sha256
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 备份往返：有数据、空附件、篡改与缺失清单（E05 §5 / §18）。 */
class BackupArchiveTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val clock = Clock { Instant.parse("2026-11-04T00:30:00Z") }
    private val writer = BackupArchiveWriter(clock)
    private val verifier = BackupArchiveVerifier()

    @Test
    fun `writes and verifies a backup with database and image`() {
        val database = databaseFile(1024)
        val image = temporaryFolder.newFile("photo.webp").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val output = ByteArrayOutputStream()

        val manifest =
            writer.write(
                output = output,
                databaseFile = database,
                appVersionName = "0.1.0",
                appVersionCode = 100,
                schemaVersion = 1,
                installId = "install-1",
                device = BackupDevice("Google", "Pixel", 36),
                attachments =
                    listOf(
                        BackupAttachmentSource("images/0a/photo.webp", "image/webp", image),
                    ),
                counts = mapOf("ingredient" to 3L),
            )

        val result = verifier.verify(ByteArrayInputStream(output.toByteArray()))

        assertThat(result).isInstanceOf(Outcome.Success::class.java)
        val parsed = (result as Outcome.Success).value
        assertThat(parsed.backupId).isEqualTo(manifest.backupId)
        assertThat(parsed.totals.fileCount).isEqualTo(2)
        assertThat(parsed.totals.totalBytes).isEqualTo(1024L + 5L)
        assertThat(parsed.attachments).hasSize(1)
        assertThat(parsed.attachments.single().path).isEqualTo("images/0a/photo.webp")
        assertThat(parsed.integrity.status).isEqualTo(BackupIntegrity.VERIFIED)
        assertThat(parsed.app.installId).isNull()
        assertThat(parsed.identityPolicy).isEqualTo("EXCLUDE_LOCAL_AUTH_STATE")
        assertThat(parsed.createdAt).isEqualTo("2026-11-04T00:30:00Z")
    }

    @Test
    fun `supports an empty attachment set`() {
        val output = ByteArrayOutputStream()

        val manifest =
            writer.write(
                output = output,
                databaseFile = databaseFile(256),
                appVersionName = "0.1.0",
                appVersionCode = 100,
                schemaVersion = 1,
                installId = "install-1",
                device = BackupDevice("Google", "Pixel", 36),
            )

        val result = verifier.verify(ByteArrayInputStream(output.toByteArray()))

        assertThat(result).isInstanceOf(Outcome.Success::class.java)
        assertThat((result as Outcome.Success).value.totals.fileCount).isEqualTo(1)
        assertThat(manifest.attachments).isEmpty()
    }

    @Test
    fun `rejects archive entries with invalid zip crc`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val storedArchive = rebuildStored(output.toByteArray())
        val corruptedArchive = storedArchive.copyOf()
        val header = ByteBuffer.wrap(corruptedArchive).order(ByteOrder.LITTLE_ENDIAN)
        assertThat(header.getInt(0)).isEqualTo(0x04034b50)
        header.putInt(14, header.getInt(14) xor 1)

        val result = verifier.verify(ByteArrayInputStream(corruptedArchive))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.code.value).isEqualTo("CUL-BACKUP-001")
    }

    @Test
    fun `rejects unsafe archive entry paths`() {
        listOf(
            "../escape",
            "images/../escape",
            "/absolute/path",
            "C:/outside",
            "images//empty-segment",
        ).forEach { path ->
            assertThat(isSafeArchivePath(path)).isFalse()
        }
        assertThat(isSafeArchivePath("images/recipe/cover.webp")).isTrue()
    }

    @Test
    fun `rejects a tampered database entry`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )

        val tampered =
            rebuild(output.toByteArray()) { entries ->
                val database = entries.getValue(BackupLayout.DATABASE_FILE)
                database[0] = (database[0].toInt() + 1).toByte()
            }

        val result = verifier.verify(ByteArrayInputStream(tampered))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        val failure = result as Outcome.Failure
        assertThat(failure.error.code.value).isEqualTo("CUL-BACKUP-001")
    }

    @Test
    fun `rejects an archive above the compressed input size limit`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )

        val result =
            BackupArchiveVerifier(maxArchiveBytes = output.size().toLong() - 1L)
                .verify(ByteArrayInputStream(output.toByteArray()))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("compressed archive size")
    }

    @Test
    fun `rejects a zip bomb with an extreme compression ratio`() {
        val database = temporaryFolder.newFile("high-ratio.db").apply {
            writeBytes(ByteArray(16 * 1024 * 1024))
        }
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = database,
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )

        val result = verifier.verify(ByteArrayInputStream(output.toByteArray()))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("compression ratio")
    }

    @Test
    fun `rejects a manifest payload declared above the single file limit`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val oversized =
            rewriteManifest(output.toByteArray()) { manifest ->
                manifest.copy(
                    database = listOf(
                        manifest.database.single().copy(sizeBytes = 1L * 1024 * 1024 * 1024 + 1L),
                    ),
                )
            }

        val result = verifier.verify(ByteArrayInputStream(oversized))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("single-file size limit")
    }

    @Test
    fun `rejects duplicate paths declared in the manifest`() {
        val image = temporaryFolder.newFile("duplicate.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
            attachments = listOf(BackupAttachmentSource("images/0a/duplicate.webp", "image/webp", image)),
        )
        val duplicate =
            rewriteManifest(output.toByteArray()) { manifest ->
                manifest.copy(attachments = manifest.attachments + manifest.attachments.single())
            }

        val result = verifier.verify(ByteArrayInputStream(duplicate))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("duplicate manifest path")
    }

    @Test
    fun `rejects an archive with a missing image payload`() {
        val image = temporaryFolder.newFile("missing.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
            attachments = listOf(BackupAttachmentSource("images/0a/missing.webp", "image/webp", image)),
        )
        val missing =
            rebuild(output.toByteArray()) { entries ->
                entries.remove("images/0a/missing.webp")
            }

        val result = verifier.verify(ByteArrayInputStream(missing))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("payload file set mismatch")
    }

    @Test
    fun `rejects an unsafe path in an actual zip entry`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val unsafe =
            rebuild(output.toByteArray()) { entries ->
                val database = requireNotNull(entries.remove(BackupLayout.DATABASE_FILE))
                entries["../escape.db"] = database
            }

        val result = verifier.verify(ByteArrayInputStream(unsafe))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("unsafe entry")
    }

    @Test
    fun `rejects an unsupported archive format version`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val unsupported =
            rewriteManifest(output.toByteArray()) { manifest ->
                manifest.copy(formatVersion = 99)
            }

        val result = verifier.verify(ByteArrayInputStream(unsupported))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.code.value).isEqualTo("CUL-BACKUP-002")
    }

    @Test
    fun `rejects manifest total bytes that disagree with payloads`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val mismatch =
            rewriteManifest(output.toByteArray()) { manifest ->
                manifest.copy(totals = manifest.totals.copy(totalBytes = manifest.totals.totalBytes + 1L))
            }

        val result = verifier.verify(ByteArrayInputStream(mismatch))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("total_bytes mismatch")
    }

    @Test
    fun `rejects payloads above the total uncompressed size limit`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )

        val result =
            BackupArchiveVerifier(maxTotalBytes = 64L)
                .verify(ByteArrayInputStream(output.toByteArray()))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("archive too large")
    }

    @Test
    fun `rejects a payload whose actual file size differs from the manifest`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val mismatch =
            rewriteManifest(output.toByteArray()) { manifest ->
                manifest.copy(
                    database = listOf(
                        manifest.database.single().copy(sizeBytes = manifest.database.single().sizeBytes + 1L),
                    ),
                )
            }

        val result = verifier.verify(ByteArrayInputStream(mismatch))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("size mismatch")
    }

    @Test
    fun `rejects a tampered image attachment even when zip crc is recalculated`() {
        val image = temporaryFolder.newFile("tampered.webp").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
            attachments = listOf(BackupAttachmentSource("images/0a/tampered.webp", "image/webp", image)),
        )
        val tampered =
            rebuild(output.toByteArray()) { entries ->
                entries.getValue("images/0a/tampered.webp")[0] = 9
            }

        val result = verifier.verify(ByteArrayInputStream(tampered))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("hash mismatch")
    }

    @Test
    fun `rejects duplicate names in actual zip local and central entries`() {
        val first = temporaryFolder.newFile("first.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val second = temporaryFolder.newFile("second.webp").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
            attachments = listOf(
                BackupAttachmentSource("images/0a/a.webp", "image/webp", first),
                BackupAttachmentSource("images/0a/b.webp", "image/webp", second),
            ),
        )
        val duplicate = duplicateZipEntryPath(output.toByteArray(), "images/0a/b.webp", "images/0a/a.webp")

        val result = verifier.verify(ByteArrayInputStream(duplicate))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("duplicate ZIP path")
    }

    @Test
    fun `rejects manifest file count that disagrees with payloads`() {
        val output = ByteArrayOutputStream()
        writer.write(
            output = output,
            databaseFile = databaseFile(128),
            appVersionName = "0.1.0",
            appVersionCode = 100,
            schemaVersion = 1,
            installId = "install-1",
            device = BackupDevice("Google", "Pixel", 36),
        )
        val mismatch =
            rewriteManifest(output.toByteArray()) { manifest ->
                manifest.copy(totals = manifest.totals.copy(fileCount = manifest.totals.fileCount + 1))
            }

        val result = verifier.verify(ByteArrayInputStream(mismatch))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.context["reason"]).contains("file_count mismatch")
    }

    @Test
    fun `rejects an archive without a manifest`() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(BackupLayout.DATABASE_FILE))
            zip.write(byteArrayOf(1))
            zip.closeEntry()
        }

        val result = verifier.verify(ByteArrayInputStream(output.toByteArray()))

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
        assertThat((result as Outcome.Failure).error.code.value).isEqualTo("CUL-BACKUP-001")
    }

    private fun duplicateZipEntryPath(
        archive: ByteArray,
        oldName: String,
        newName: String,
    ): ByteArray {
        val oldBytes = oldName.toByteArray(Charsets.UTF_8)
        val newBytes = newName.toByteArray(Charsets.UTF_8)
        require(oldBytes.size == newBytes.size)
        val result = archive.copyOf()
        var replaced = 0
        for (offset in 0..(result.size - oldBytes.size)) {
            if (!result.copyOfRange(offset, offset + oldBytes.size).contentEquals(oldBytes)) continue
            val isLocalHeader = offset >= 30 && littleEndianInt(result, offset - 30) == 0x04034b50
            val isCentralHeader = offset >= 46 && littleEndianInt(result, offset - 46) == 0x02014b50
            if (isLocalHeader || isCentralHeader) {
                newBytes.copyInto(result, offset)
                replaced++
            }
        }
        check(replaced == 2) { "expected to rewrite two ZIP entry names, rewrote $replaced" }
        return result
    }

    private fun littleEndianInt(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16) or
            ((bytes[offset + 3].toInt() and 0xff) shl 24)

    private fun rewriteManifest(
        archive: ByteArray,
        transform: (BackupManifest) -> BackupManifest,
    ): ByteArray =
        rebuild(archive) { entries ->
            val current =
                BackupJson.decodeFromString(
                    BackupManifest.serializer(),
                    requireNotNull(entries[BackupLayout.MANIFEST_JSON]).decodeToString(),
                )
            val bytes =
                BackupJson
                    .encodeToString(BackupManifest.serializer(), transform(current))
                    .toByteArray(Charsets.UTF_8)
            entries[BackupLayout.MANIFEST_JSON] = bytes
            entries[BackupLayout.MANIFEST_SHA256] = Sha256.of(bytes).toByteArray(Charsets.US_ASCII)
        }

    private fun rebuildStored(archive: ByteArray): ByteArray {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                val crc = CRC32().apply { update(bytes) }.value
                val entry =
                    ZipEntry(name).apply {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        compressedSize = bytes.size.toLong()
                        this.crc = crc
                    }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun databaseFile(size: Int) =
        temporaryFolder.newFile("culinary.db").apply {
            writeBytes(ByteArray(size) { index -> (index % 251).toByte() })
        }

    private fun rebuild(
        archive: ByteArray,
        transform: (MutableMap<String, ByteArray>) -> Unit,
    ): ByteArray {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        transform(entries)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
