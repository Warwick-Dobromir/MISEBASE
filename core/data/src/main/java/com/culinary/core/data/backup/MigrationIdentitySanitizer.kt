package com.culinary.core.data.backup

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.IOException

/**
 * Removes only device-local authentication session state from a migration database copy.
 *
 * Business identity is portable data: accounts, organizations, stores, memberships,
 * roles, role permissions and invitation history must remain intact so the receiving
 * installation can re-authenticate without losing the organization model.
 *
 * Access/refresh tokens are stored separately in the Android Keystore-backed
 * CredentialVault and are never part of the Room database archive. The active session
 * row contains a server session identifier and must not cross device boundaries.
 *
 * This is deliberately applied both before export and again before import installation.
 */
internal object MigrationIdentitySanitizer {
    private val deviceLocalTables = listOf("active_identity_session")
    private val deviceLocalMetadataKeys = mapOf("app_metadata" to listOf("install_id"))

    fun sanitize(file: File) {
        require(file.isFile) { "migration database file is missing" }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.beginTransaction()
            try {
                deviceLocalTables.forEach { table ->
                    if (tableExists(db, table)) db.execSQL("DELETE FROM \"$table\"")
                }
                deviceLocalMetadataKeys.forEach { (table, keys) ->
                    if (tableExists(db, table)) {
                        keys.forEach { key ->
                            db.execSQL("DELETE FROM \"$table\" WHERE key = ?", arrayOf(key))
                        }
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
                if (cursor.moveToFirst() && cursor.getInt(0) != 0) {
                    throw IOException("identity sanitization WAL checkpoint was busy")
                }
            }
        }
        val wal = File("${file.path}-wal")
        if (wal.exists() && wal.length() > 0L) throw IOException("identity sanitization left a non-empty WAL")
        wal.delete()
        File("${file.path}-shm").delete()
    }

    private fun tableExists(
        database: SQLiteDatabase,
        table: String,
    ): Boolean =
        database
            .rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf(table),
            ).use { it.moveToFirst() }
}
