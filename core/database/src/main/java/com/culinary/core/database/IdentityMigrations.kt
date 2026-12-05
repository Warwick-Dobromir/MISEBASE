package com.culinary.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.culinary.core.database.schema.CulinarySchemaExtras

/** Adds the normalized local identity snapshot schema without touching existing business tables. */
internal object IdentityMigrations {
    val MIGRATION_20_21: Migration =
        object : Migration(20, 21) {
            @Suppress("LongMethod")
            override fun migrate(db: SupportSQLiteDatabase) {
                CulinarySchemaExtras.dropPartialIndexes(db)
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_account` (
                    `account_id` TEXT NOT NULL, `display_name` TEXT NOT NULL,
                    `email` TEXT, `phone` TEXT, `avatar_url` TEXT,
                    `status` TEXT NOT NULL, `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL, PRIMARY KEY(`account_id`))""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_organization` (
                    `organization_id` TEXT NOT NULL, `name` TEXT NOT NULL,
                    `slug` TEXT NOT NULL, `status` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`organization_id`))""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_store` (
                    `store_id` TEXT NOT NULL, `organization_id` TEXT NOT NULL,
                    `name` TEXT NOT NULL, `store_code` TEXT NOT NULL,
                    `status` TEXT NOT NULL, `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL, PRIMARY KEY(`store_id`),
                    FOREIGN KEY(`organization_id`) REFERENCES `identity_organization`(`organization_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_membership` (
                    `membership_id` TEXT NOT NULL, `account_id` TEXT NOT NULL,
                    `organization_id` TEXT NOT NULL, `store_id` TEXT,
                    `status` TEXT NOT NULL, `joined_at` INTEGER, `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`membership_id`),
                    FOREIGN KEY(`account_id`) REFERENCES `identity_account`(`account_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`organization_id`) REFERENCES `identity_organization`(`organization_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`store_id`) REFERENCES `identity_store`(`store_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_role` (
                    `role_id` TEXT NOT NULL, `organization_id` TEXT NOT NULL,
                    `store_id` TEXT, `role_code` TEXT NOT NULL, `name` TEXT NOT NULL,
                    `is_active` INTEGER NOT NULL, PRIMARY KEY(`role_id`),
                    FOREIGN KEY(`organization_id`) REFERENCES `identity_organization`(`organization_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`store_id`) REFERENCES `identity_store`(`store_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_membership_role` (
                    `membership_id` TEXT NOT NULL, `role_id` TEXT NOT NULL,
                    PRIMARY KEY(`membership_id`, `role_id`),
                    FOREIGN KEY(`membership_id`) REFERENCES `identity_membership`(`membership_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`role_id`) REFERENCES `identity_role`(`role_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_role_permission` (
                    `role_id` TEXT NOT NULL, `permission_code` TEXT NOT NULL,
                    PRIMARY KEY(`role_id`, `permission_code`),
                    FOREIGN KEY(`role_id`) REFERENCES `identity_role`(`role_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `identity_invitation` (
                    `invitation_id` TEXT NOT NULL, `organization_id` TEXT NOT NULL,
                    `store_id` TEXT, `invitee_address` TEXT NOT NULL,
                    `invited_by_account_id` TEXT NOT NULL, `status` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL, `expires_at` INTEGER NOT NULL,
                    `accepted_at` INTEGER, PRIMARY KEY(`invitation_id`),
                    FOREIGN KEY(`organization_id`) REFERENCES `identity_organization`(`organization_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`store_id`) REFERENCES `identity_store`(`store_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `active_identity_session` (
                    `session_key` TEXT NOT NULL, `account_id` TEXT NOT NULL,
                    `organization_id` TEXT, `store_id` TEXT,
                    `server_session_id` TEXT NOT NULL, `issued_at` INTEGER NOT NULL,
                    `last_verified_at` INTEGER NOT NULL, `lease_expires_at` INTEGER NOT NULL,
                    PRIMARY KEY(`session_key`),
                    FOREIGN KEY(`account_id`) REFERENCES `identity_account`(`account_id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`organization_id`) REFERENCES `identity_organization`(`organization_id`)
                    ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`store_id`) REFERENCES `identity_store`(`store_id`)
                    ON UPDATE NO ACTION ON DELETE SET NULL)""",
                )
                listOf(
                    "CREATE INDEX IF NOT EXISTS `index_identity_store_organization_id` ON `identity_store` (`organization_id`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_identity_store_organization_id_store_code` ON `identity_store` (`organization_id`, `store_code`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_membership_account_id` ON `identity_membership` (`account_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_membership_organization_id` ON `identity_membership` (`organization_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_membership_store_id` ON `identity_membership` (`store_id`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_identity_membership_account_id_organization_id_store_id` ON `identity_membership` (`account_id`, `organization_id`, `store_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_role_organization_id` ON `identity_role` (`organization_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_role_store_id` ON `identity_role` (`store_id`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_identity_role_organization_id_store_id_role_code` ON `identity_role` (`organization_id`, `store_id`, `role_code`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_membership_role_role_id` ON `identity_membership_role` (`role_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_role_permission_permission_code` ON `identity_role_permission` (`permission_code`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_invitation_organization_id` ON `identity_invitation` (`organization_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_invitation_store_id` ON `identity_invitation` (`store_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_identity_invitation_status_expires_at` ON `identity_invitation` (`status`, `expires_at`)",
                    "CREATE INDEX IF NOT EXISTS `index_active_identity_session_account_id` ON `active_identity_session` (`account_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_active_identity_session_organization_id` ON `active_identity_session` (`organization_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_active_identity_session_store_id` ON `active_identity_session` (`store_id`)",
                ).forEach(db::execSQL)
            }
        }
}
