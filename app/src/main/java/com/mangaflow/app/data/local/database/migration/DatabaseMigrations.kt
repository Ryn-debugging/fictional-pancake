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

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2
    )
}
