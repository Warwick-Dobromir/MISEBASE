package com.culinary.core.data.backup

import android.database.sqlite.SQLiteDatabase
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationIdentitySanitizerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `preserves business identity and permission relations while clearing device session`() {
        val databaseFile = temporaryFolder.newFile("migration-identity.db")
        SQLiteDatabase.openOrCreateDatabase(databaseFile.path, null).use { database ->
            database.execSQL("CREATE TABLE identity_account (account_id TEXT PRIMARY KEY)")
            database.execSQL("CREATE TABLE identity_organization (organization_id TEXT PRIMARY KEY)")
            database.execSQL("CREATE TABLE identity_store (store_id TEXT PRIMARY KEY)")
            database.execSQL("CREATE TABLE identity_membership (membership_id TEXT PRIMARY KEY)")
            database.execSQL("CREATE TABLE identity_role (role_id TEXT PRIMARY KEY)")
            database.execSQL("CREATE TABLE identity_membership_role (membership_id TEXT, role_id TEXT)")
            database.execSQL("CREATE TABLE identity_role_permission (role_id TEXT, permission_code TEXT)")
            database.execSQL("CREATE TABLE identity_invitation (invitation_id TEXT PRIMARY KEY)")
            database.execSQL("CREATE TABLE app_metadata (key TEXT PRIMARY KEY, value TEXT, updated_at INTEGER NOT NULL)")
            database.execSQL(
                "CREATE TABLE active_identity_session (session_key TEXT PRIMARY KEY, server_session_id TEXT NOT NULL)",
            )
            database.execSQL("INSERT INTO identity_account VALUES ('account-1')")
            database.execSQL("INSERT INTO identity_organization VALUES ('organization-1')")
            database.execSQL("INSERT INTO identity_store VALUES ('store-1')")
            database.execSQL("INSERT INTO identity_membership VALUES ('membership-1')")
            database.execSQL("INSERT INTO identity_role VALUES ('role-1')")
            database.execSQL("INSERT INTO identity_membership_role VALUES ('membership-1', 'role-1')")
            database.execSQL("INSERT INTO identity_role_permission VALUES ('role-1', 'inventory.read')")
            database.execSQL("INSERT INTO identity_invitation VALUES ('invitation-1')")
            database.execSQL("INSERT INTO app_metadata VALUES ('install_id', 'device-install-secret', 1)")
            database.execSQL("INSERT INTO app_metadata VALUES ('last_backup_at', '1700000000', 1)")
            database.execSQL("INSERT INTO app_metadata VALUES ('schema_engine_version', '26', 1)")
            database.execSQL("INSERT INTO active_identity_session VALUES ('active', 'server-session-secret')")
        }

        MigrationIdentitySanitizer.sanitize(databaseFile)

        SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            listOf(
                "identity_account",
                "identity_organization",
                "identity_store",
                "identity_membership",
                "identity_role",
                "identity_membership_role",
                "identity_role_permission",
                "identity_invitation",
            ).forEach { table ->
                assertThat(countRows(database, table)).isEqualTo(1)
            }
            assertThat(countRows(database, "active_identity_session")).isEqualTo(0)
            assertThat(countRows(database, "app_metadata")).isEqualTo(2)
            assertThat(countMetadataKey(database, "install_id")).isEqualTo(0)
            assertThat(countMetadataKey(database, "last_backup_at")).isEqualTo(1)
            assertThat(countMetadataKey(database, "schema_engine_version")).isEqualTo(1)
        }
    }

    @Test
    fun `supports databases without local identity tables`() {
        val databaseFile = temporaryFolder.newFile("migration-legacy.db")
        SQLiteDatabase.openOrCreateDatabase(databaseFile.path, null).use { database ->
            database.execSQL("CREATE TABLE ingredient (id TEXT PRIMARY KEY)")
            database.execSQL("INSERT INTO ingredient VALUES ('ingredient-1')")
        }

        MigrationIdentitySanitizer.sanitize(databaseFile)

        SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            assertThat(countRows(database, "ingredient")).isEqualTo(1)
        }
    }

    private fun countMetadataKey(
        database: SQLiteDatabase,
        key: String,
    ): Long =
        database.rawQuery("SELECT COUNT(*) FROM app_metadata WHERE key = ?", arrayOf(key)).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }

    private fun countRows(
        database: SQLiteDatabase,
        table: String,
    ): Long =
        database.rawQuery("SELECT COUNT(*) FROM \"$table\"", null).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }
}
