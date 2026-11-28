package com.mangaflow.app.data.local.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit, non-destructive SQLite schema migrations for [com.mangaflow.app.data.local.database.MangaFlowDatabase].
 * `fallbackToDestructiveMigration` is strictly prohibited so user library records and reading
 * progress are preserved across all application upgrades.
 */
object DatabaseMigrations {

    /**
     * Upgrades v1 (core 6-table multi-source library schema) to v2 by adding the `downloads`
     * offline chapter download queue table and its foreign-key / status indexes.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `downloads` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `manga_id` INTEGER NOT NULL,
                    `chapter_id` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `downloaded_pages` INTEGER NOT NULL,
                    `total_pages` INTEGER NOT NULL,
                    `destination_uri` TEXT,
                    `error_message` TEXT,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    FOREIGN KEY(`manga_id`) REFERENCES `manga`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                    FOREIGN KEY(`chapter_id`) REFERENCES `chapters`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_downloads_manga_id` ON `downloads` (`manga_id`)"
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_downloads_chapter_id` ON `downloads` (`chapter_id`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_downloads_status_created_at` ON `downloads` (`status`, `created_at`)"
            )
        }
    }

    /**
     * Upgrades v2 to v3 non-destructively by adding persisted connector configuration columns
     * (`connector_type`, `allow_local_cleartext_http`, `timeout_millis`, `max_page_size`, `is_archived`)
     * to `manga_sources` while keeping credentials strictly isolated in `SourceCredentialStore`.
     */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `manga_sources` ADD COLUMN `connector_type` TEXT NOT NULL DEFAULT 'AUTHORIZED_JSON'"
            )
            db.execSQL(
                "ALTER TABLE `manga_sources` ADD COLUMN `allow_local_cleartext_http` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `manga_sources` ADD COLUMN `timeout_millis` INTEGER NOT NULL DEFAULT 10000"
            )
            db.execSQL(
                "ALTER TABLE `manga_sources` ADD COLUMN `max_page_size` INTEGER NOT NULL DEFAULT 20"
            )
            db.execSQL(
                "ALTER TABLE `manga_sources` ADD COLUMN `is_archived` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "UPDATE `manga_sources` SET `connector_type` = 'LOCAL' WHERE `source_id` = 'LOCAL' OR `kind` = 'LOCAL'"
            )
        }
    }

    /**
     * Upgrades v3 to v4 by adding the persisted retry counter used by the background download
     * engine (`downloads.attempt_count`) without touching library or reading progress data.
     */
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `downloads` ADD COLUMN `attempt_count` INTEGER NOT NULL DEFAULT 0"
            )
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE manga_sources ADD COLUMN connector_config_json TEXT")
            db.execSQL("ALTER TABLE manga_sources ADD COLUMN use_webview_cookies INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS watched_folders (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    tree_uri TEXT NOT NULL,
                    display_name TEXT NOT NULL,
                    is_enabled INTEGER NOT NULL DEFAULT 1,
                    last_scanned_at INTEGER NOT NULL DEFAULT 0,
                    last_imported_count INTEGER NOT NULL DEFAULT 0,
                    last_error TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_watched_folders_tree_uri ON watched_folders (tree_uri)"
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5
    )
}
