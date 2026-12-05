package com.culinary.core.data.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Portable migration manifest. Archive format and Room schema versions are independent. */
@Serializable
data class BackupManifest(
    @SerialName("format_version") val formatVersion: Int = FORMAT_VERSION,
    @SerialName("backup_id") val backupId: String,
    @SerialName("created_at") val createdAt: String,
    val app: BackupApp,
    val device: BackupDevice,
    val database: List<BackupDatabaseFile>,
    val attachments: List<BackupAttachmentEntry> = emptyList(),
    val counts: Map<String, Long> = emptyMap(),
    val totals: BackupTotals,
    val integrity: BackupIntegrity,
    val warnings: List<BackupWarning> = emptyList(),
    @SerialName("identity_policy") val identityPolicy: String = "EXCLUDE_LOCAL_AUTH_STATE",
    val encryption: BackupEncryption? = null,
) {
    companion object {
        const val FORMAT_VERSION: Int = 2
        const val MIN_SUPPORTED_FORMAT_VERSION: Int = 1
    }
}

@Serializable
data class BackupApp(
    @SerialName("version_name") val versionName: String,
    @SerialName("version_code") val versionCode: Int,
    @SerialName("schema_version") val schemaVersion: Int,
    /** v1 compatibility only. v2 intentionally omits the source install identifier. */
    @SerialName("install_id") val installId: String? = null,
)

@Serializable
data class BackupDevice(
    val manufacturer: String,
    val model: String,
    @SerialName("api_level") val apiLevel: Int,
)

@Serializable
data class BackupDatabaseFile(
    val path: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String,
)

@Serializable
data class BackupAttachmentEntry(
    val kind: String,
    val path: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    @SerialName("mime_type") val mimeType: String,
    val sha256: String,
)

@Serializable
data class BackupTotals(
    @SerialName("file_count") val fileCount: Int,
    @SerialName("total_bytes") val totalBytes: Long,
)

@Serializable
data class BackupIntegrity(
    val status: String,
    @SerialName("hash_algorithm") val hashAlgorithm: String = "SHA-256",
    @SerialName("checksums_sha256") val checksumsSha256: String,
) {
    companion object {
        const val VERIFIED = "VERIFIED"
        const val PARTIAL = "PARTIAL"
        const val FAILED = "FAILED"
    }
}

@Serializable
data class BackupWarning(
    val code: String,
    @SerialName("image_asset_id") val imageAssetId: String? = null,
    val path: String,
    val type: String,
    @SerialName("expected_mime") val expectedMime: String? = null,
    @SerialName("actual_mime") val actualMime: String? = null,
    @SerialName("expected_size") val expectedSize: Long? = null,
    @SerialName("actual_size") val actualSize: Long? = null,
    val message: String,
)

@Serializable
data class BackupEncryption(
    val algorithm: String,
    val kdf: String,
    val iterations: Int,
    @SerialName("salt_b64") val saltBase64: String,
    @SerialName("nonce_b64") val nonceBase64: String,
)
