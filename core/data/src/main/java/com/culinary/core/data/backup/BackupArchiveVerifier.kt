package com.culinary.core.data.backup

import com.culinary.core.common.CulinaryError
import com.culinary.core.common.ErrorCode
import com.culinary.core.common.Outcome
import com.culinary.core.data.util.Sha256
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Streaming ZIP verifier with strict manifest/checksum/payload set equality. */
@Suppress("ReturnCount", "TooGenericExceptionCaught", "LongMethod")
class BackupArchiveVerifier(
    private val maxArchiveBytes: Long = MAX_ARCHIVE_BYTES,
    private val maxTotalBytes: Long = MAX_TOTAL_BYTES,
) {
    init {
        require(maxArchiveBytes > 0L)
        require(maxTotalBytes > 0L)
    }

    fun verify(input: InputStream): Outcome<BackupManifest> =
        try {
            val boundedInput = BoundedInputStream(input, maxArchiveBytes)
            ZipInputStream(boundedInput).use { zip ->
                val result = verifyZip(zip)
                if (result is Outcome.Success) boundedInput.drainRemaining()
                result
            }
        } catch (e: ArchiveException) {
            fail(e.message ?: "invalid archive")
        } catch (e: Exception) {
            fail("cannot read archive: ${e.message}")
        }

    private fun verifyZip(zip: ZipInputStream): Outcome<BackupManifest> {
        val manifestBytes =
            readHeader(zip, BackupLayout.MANIFEST_JSON, MAX_HEADER_BYTES)
                ?: return fail("manifest.json missing")
        val manifestSha =
            readHeader(zip, BackupLayout.MANIFEST_SHA256, 256)?.decodeToString()?.trim()
                ?: return fail("manifest.sha256 missing")
        if (Sha256.of(manifestBytes) != manifestSha) return fail("manifest hash mismatch")
        val manifest =
            try {
                BackupJson.decodeFromString(BackupManifest.serializer(), manifestBytes.decodeToString())
            } catch (e: Exception) {
                return fail("manifest parse error: ${e.message}")
            }
        if (manifest.formatVersion !in BackupManifest.MIN_SUPPORTED_FORMAT_VERSION..BackupManifest.FORMAT_VERSION) {
            return fail("unsupported format_version ${manifest.formatVersion}", ErrorCode.BACKUP_002)
        }
        if (manifest.integrity.hashAlgorithm != "SHA-256") {
            return fail("unsupported hash_algorithm ${manifest.integrity.hashAlgorithm}", ErrorCode.BACKUP_002)
        }
        if (manifest.formatVersion >= 2) {
            if (manifest.app.installId != null) {
                return fail("v2 archive must not contain a source install identifier")
            }
            if (manifest.identityPolicy != "EXCLUDE_LOCAL_AUTH_STATE") {
                return fail("unsupported identity migration policy")
            }
        }
        if (
            manifest.integrity.status != BackupIntegrity.VERIFIED &&
            manifest.integrity.status != BackupIntegrity.PARTIAL
        ) {
            return fail("integrity status is ${manifest.integrity.status}")
        }
        val checksumBytes =
            readHeader(zip, BackupLayout.CHECKSUMS_SHA256, MAX_CHECKSUM_BYTES)
                ?: return fail("checksums.sha256 missing")
        if (Sha256.of(checksumBytes) != manifest.integrity.checksumsSha256) return fail("checksums hash mismatch")

        val db = manifest.database.singleOrNull() ?: return fail("database entry count")
        val payloads = mutableListOf(Payload(db.path, db.sizeBytes, db.sha256))
        manifest.attachments.forEach { payloads.add(Payload(it.path, it.sizeBytes, it.sha256)) }
        if (payloads.map { it.path }.distinct().size != payloads.size) return fail("duplicate manifest path")
        if (payloads.any { it.sizeBytes < 0L || it.sizeBytes > MAX_SINGLE_FILE_BYTES }) {
            return fail("manifest payload exceeds single-file size limit")
        }
        if (payloads.any { !isSafeArchivePath(it.path) }) return fail("unsafe manifest path")
        val checksums = parseChecksums(checksumBytes) ?: return fail("malformed checksums")
        if (checksums.keys != payloads.map { it.path }.toSet()) return fail("checksums file set mismatch")

        val expected = payloads.associateBy { it.path }
        val seen = HashSet<String>()
        var totalBytes = 0L
        var count = 0
        var entry = zip.nextEntry
        while (entry != null) {
            if (entry.isDirectory) throw ArchiveException("unexpected directory entry")
            val path = entry.name
            if (!isSafeArchivePath(path)) throw ArchiveException("unsafe entry $path")
            if (!seen.add(path)) throw ArchiveException("duplicate ZIP path $path")
            val payload = expected[path] ?: throw ArchiveException("unexpected entry $path")
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = zip.read(buffer)
                if (n < 0) break
                size += n
                totalBytes += n
                if (totalBytes > maxTotalBytes) throw ArchiveException("archive too large")
                digest.update(buffer, 0, n)
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (size != payload.sizeBytes) throw ArchiveException("size mismatch for $path")
            if (actual != payload.sha256 || actual != checksums[path]) throw ArchiveException("hash mismatch for $path")
            count++
            if (count > MAX_ENTRIES) throw ArchiveException("too many entries")
            zip.closeEntry()
            val compressedSize = entry.compressedSize
            if (size > 0L && (compressedSize <= 0L || size > compressedSize * MAX_COMPRESSION_RATIO)) {
                throw ArchiveException("compression ratio exceeds limit for $path")
            }
            entry = zip.nextEntry
        }
        if (seen != expected.keys) return fail("archive payload file set mismatch")
        if (manifest.totals.fileCount != count) return fail("manifest file_count mismatch")
        if (manifest.totals.totalBytes != totalBytes) return fail("manifest total_bytes mismatch")
        return Outcome.success(manifest)
    }

    private fun readHeader(
        zip: ZipInputStream,
        name: String,
        limit: Int,
    ): ByteArray? {
        val entry = zip.nextEntry ?: return null
        if (entry.name != name || entry.isDirectory) throw ArchiveException("expected $name")
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) break
            if (output.size() + n > limit) throw ArchiveException("$name is too large")
            output.write(buffer, 0, n)
        }
        zip.closeEntry()
        return output.toByteArray()
    }

    private fun parseChecksums(bytes: ByteArray): Map<String, String>? {
        val result = LinkedHashMap<String, String>()
        for (line in bytes.decodeToString().lineSequence().filter { it.isNotBlank() }) {
            val split = line.indexOf("  ")
            if (split != 64) return null
            val hash = line.substring(0, split)
            val path = line.substring(split + 2)
            if (
                !hash.matches(Regex("[0-9a-f]{64}")) ||
                !isSafeArchivePath(path) ||
                result.put(path, hash) != null
            ) {
                return null
            }
        }
        return result
    }

    private data class Payload(
        val path: String,
        val sizeBytes: Long,
        val sha256: String,
    )

    private fun fail(
        reason: String,
        code: ErrorCode = ErrorCode.BACKUP_001,
    ): Outcome<BackupManifest> =
        Outcome.failure(
            CulinaryError.Transfer(
                message = "backup verification failed: $reason",
                code = code,
                context = mapOf("reason" to reason),
            ),
        )

    private companion object {
        const val MAX_ENTRIES = 10_000
        const val MAX_TOTAL_BYTES = 1L * 1024 * 1024 * 1024
        const val MAX_ARCHIVE_BYTES = MAX_TOTAL_BYTES + 32L * 1024 * 1024
        const val MAX_COMPRESSION_RATIO = 1_000L
        const val MAX_SINGLE_FILE_BYTES = 1L * 1024 * 1024 * 1024
        const val MAX_HEADER_BYTES = 2 * 1024 * 1024
        const val MAX_CHECKSUM_BYTES = 4 * 1024 * 1024
    }
}

internal fun isSafeArchivePath(path: String): Boolean {
    if (path.isBlank() ||
        path.startsWith("/") ||
        path.startsWith("\\") ||
        path.contains('\\') ||
        path.contains(":") ||
        path.any { it.code < 0x20 } ||
        path.endsWith("/")
    ) {
        return false
    }
    return path.split('/').all { it.isNotBlank() && it != "." && it != ".." }
}


private class ArchiveException(
    message: String,
) : Exception(message)

/** Counts the complete compressed input, including ZIP directory/trailing bytes. */
private class BoundedInputStream(
    input: InputStream,
    private val limit: Long,
) : FilterInputStream(input) {
    private var bytesRead = 0L

    override fun read(): Int {
        val value = super.read()
        if (value >= 0) account(1)
        return value
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val count = super.read(buffer, offset, length)
        if (count > 0) account(count)
        return count
    }

    fun drainRemaining() {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (read(buffer) >= 0) {
            // Drain bytes not consumed by ZipInputStream so the whole archive is size-bounded.
        }
    }

    private fun account(count: Int) {
        if (count.toLong() > limit - bytesRead) {
            throw ArchiveException("compressed archive size exceeds limit")
        }
        bytesRead += count
    }
}
