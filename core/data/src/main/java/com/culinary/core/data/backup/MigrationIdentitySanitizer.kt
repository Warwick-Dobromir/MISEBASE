package com.culinary.core.data.backup

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Removes device-local identity and authorization cache from a migration database copy.
 * This is deliberately applied both before export and again before import installation.
 */
internal object MigrationIdentitySanitizer {
    fun sanitize(file: File) {
        require(file.isFile) { "migration database file is missing" }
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
}
