package com.mangaflow.app.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.data.local.database.entity.DownloadEntity
import com.mangaflow.app.data.local.database.migration.DatabaseMigrations
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReadingStatus
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabasePersistenceAndMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `file-backed database persists library, chapters, and reading progress across full close and reopen`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.root, "restart_persistence.db")

        val firstDb = MangaFlowDatabase.buildPersistent(context, dbFile.absolutePath)
        val mangaId = firstDb.mangaDao().upsertBySourceKey(
            com.mangaflow.app.data.local.database.entity.MangaEntity(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "content://saf/restart_volume.cbz",
                title = "Persistent Horizon",
                author = "Natsuki Mori",
                description = "Survives full process restart.",
                readingStatus = ReadingStatus.READING,
                isFavorite = true,
                dateAdded = 10_000L,
                updatedAt = 10_000L
            )
        )
        val chapterId = firstDb.chapterDao().upsertBySourceKey(
            com.mangaflow.app.data.local.database.entity.ChapterEntity(
                mangaId = mangaId,
                sourceChapterKey = "ch-1",
                chapterNumber = 1.0,
                title = "Chapter 1 — Anchor",
                sourceUri = "content://saf/restart_volume.cbz",
                pageCount = 30,
                dateAdded = 10_000L
            )
        )
        firstDb.readingProgressDao().saveProgress(
            com.mangaflow.app.data.local.database.entity.ReadingProgressEntity(
                mangaId = mangaId,
                chapterId = chapterId,
                currentPage = 19,
                totalPages = 30,
                scrollOffset = 120,
                isCompleted = false,
                lastReadAt = 20_000L
            )
        )
        firstDb.close()

        // Reopen a brand-new Room instance pointing to the same SQLite file
        val reopenedDb = MangaFlowDatabase.buildPersistent(context, dbFile.absolutePath)
        try {
            val summaries = reopenedDb.mangaDao().observeLibrarySummaries().first()
            assertEquals(1, summaries.size)
            assertEquals("Persistent Horizon", summaries.first().summary.manga.title)
            assertEquals(true, summaries.first().summary.manga.isFavorite)
            assertEquals(19, summaries.first().summary.currentPage)

            val savedProgress = reopenedDb.readingProgressDao().getByChapterId(chapterId)
            assertNotNull(savedProgress)
            assertEquals(19, savedProgress?.currentPage)
            assertEquals(120, savedProgress?.scrollOffset)
        } finally {
            reopenedDb.close()
        }
    }

    @Test
    fun `MIGRATION_1_2 upgrades v1 SQLite database non-destructively and passes Room schema validation`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.root, "migration_v1_to_v2.db")

        // 1. Create a genuine v1 SQLite database (6 core tables, before `downloads` existed)
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { rawV1 ->
            rawV1.execSQL("PRAGMA foreign_keys = ON")
            rawV1.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `manga_sources` (
                    `source_id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `language_code` TEXT NOT NULL,
                    `base_url` TEXT,
                    `is_enabled` INTEGER NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    PRIMARY KEY(`source_id`)
                )
                """.trimIndent()
            )
            rawV1.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_manga_sources_is_enabled_sort_order` ON `manga_sources` (`is_enabled`, `sort_order`)"
            )

            rawV1.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `manga` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `source_id` TEXT NOT NULL,
                    `source_manga_key` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `author` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `cover_uri` TEXT,
                    `public_uri` TEXT,
                    `format_label` TEXT NOT NULL,
                    `cover_palette_index` INTEGER NOT NULL,
                    `in_library` INTEGER NOT NULL,
                    `reading_status` TEXT NOT NULL,
                    `is_favorite` INTEGER NOT NULL,
                    `date_added` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    FOREIGN KEY(`source_id`) REFERENCES `manga_sources`(`source_id`) ON UPDATE CASCADE ON DELETE RESTRICT
                )
                """.trimIndent()
            )
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_source_id` ON `manga` (`source_id`)")
            rawV1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_manga_source_id_source_manga_key` ON `manga` (`source_id`, `source_manga_key`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_in_library_reading_status` ON `manga` (`in_library`, `reading_status`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_in_library_is_favorite` ON `manga` (`in_library`, `is_favorite`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_date_added` ON `manga` (`date_added`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_title` ON `manga` (`title`)")

            rawV1.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `chapters` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `manga_id` INTEGER NOT NULL,
                    `source_chapter_key` TEXT NOT NULL,
                    `chapter_number` REAL NOT NULL,
                    `title` TEXT NOT NULL,
                    `source_uri` TEXT NOT NULL,
                    `source_format` TEXT NOT NULL,
                    `page_count` INTEGER NOT NULL,
                    `date_added` INTEGER NOT NULL,
                    FOREIGN KEY(`manga_id`) REFERENCES `manga`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
                )
                """.trimIndent()
            )
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id` ON `chapters` (`manga_id`)")
            rawV1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_chapters_manga_id_source_chapter_key` ON `chapters` (`manga_id`, `source_chapter_key`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id_chapter_number` ON `chapters` (`manga_id`, `chapter_number`)")

            rawV1.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `reading_progress` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `manga_id` INTEGER NOT NULL,
                    `chapter_id` INTEGER NOT NULL,
                    `current_page` INTEGER NOT NULL,
                    `total_pages` INTEGER NOT NULL,
                    `scroll_offset` INTEGER NOT NULL,
                    `is_completed` INTEGER NOT NULL,
                    `last_read_at` INTEGER NOT NULL,
                    FOREIGN KEY(`manga_id`) REFERENCES `manga`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                    FOREIGN KEY(`chapter_id`) REFERENCES `chapters`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
                )
                """.trimIndent()
            )
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_manga_id` ON `reading_progress` (`manga_id`)")
            rawV1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reading_progress_chapter_id` ON `reading_progress` (`chapter_id`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_manga_id_last_read_at` ON `reading_progress` (`manga_id`, `last_read_at`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_last_read_at` ON `reading_progress` (`last_read_at`)")

            rawV1.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawV1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_sort_order` ON `categories` (`sort_order`)")

            rawV1.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `manga_categories` (
                    `manga_id` INTEGER NOT NULL,
                    `category_id` INTEGER NOT NULL,
                    PRIMARY KEY(`manga_id`, `category_id`),
                    FOREIGN KEY(`manga_id`) REFERENCES `manga`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                    FOREIGN KEY(`category_id`) REFERENCES `categories`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
                )
                """.trimIndent()
            )
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_categories_manga_id` ON `manga_categories` (`manga_id`)")
            rawV1.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_categories_category_id` ON `manga_categories` (`category_id`)")

            // Seed v1 user data
            rawV1.execSQL(
                "INSERT INTO `manga_sources` VALUES ('LOCAL', 'Local Storage', 'LOCAL', 'multi', NULL, 1, 0, 0)"
            )
            rawV1.execSQL(
                """
                INSERT INTO `manga`
                (`id`, `source_id`, `source_manga_key`, `title`, `author`, `description`, `cover_uri`, `public_uri`, `format_label`, `cover_palette_index`, `in_library`, `reading_status`, `is_favorite`, `date_added`, `updated_at`)
                VALUES (1, 'LOCAL', 'v1-key', 'Legacy V1 Manga', 'K. Sato', 'Created in schema v1', NULL, NULL, 'CBZ', 2, 1, 'READING', 1, 5000, 5000)
                """.trimIndent()
            )
            rawV1.execSQL(
                """
                INSERT INTO `chapters`
                (`id`, `manga_id`, `source_chapter_key`, `chapter_number`, `title`, `source_uri`, `source_format`, `page_count`, `date_added`)
                VALUES (10, 1, 'v1-ch1', 1.0, 'V1 Chapter 1', 'content://v1/ch1.cbz', 'CBZ', 24, 5000)
                """.trimIndent()
            )
            rawV1.execSQL(
                """
                INSERT INTO `reading_progress`
                (`id`, `manga_id`, `chapter_id`, `current_page`, `total_pages`, `scroll_offset`, `is_completed`, `last_read_at`)
                VALUES (100, 1, 10, 15, 24, 0, 0, 9000)
                """.trimIndent()
            )
            rawV1.version = 1
        }

        // 2. Open with Room v2 + explicit MIGRATION_1_2 (NO fallbackToDestructiveMigration!)
        val migratedDb = Room.databaseBuilder(
            context,
            MangaFlowDatabase::class.java,
            dbFile.absolutePath
        )
            .addMigrations(DatabaseMigrations.MIGRATION_1_2)
            .build()

        try {
            // Triggers Room OpenHelper migration 1 -> 2 and strict schema validation
            val migratedManga = migratedDb.mangaDao().getSummaryById(1L)
            assertNotNull(migratedManga)
            assertEquals("Legacy V1 Manga", migratedManga?.summary?.manga?.title)
            assertEquals(15, migratedManga?.summary?.currentPage)

            // Confirm the newly migrated v2 `downloads` table is operational
            val downloadId = migratedDb.downloadDao().upsertForChapter(
                DownloadEntity(
                    mangaId = 1L,
                    chapterId = 10L,
                    status = DownloadStatus.QUEUED,
                    downloadedPages = 0,
                    totalPages = 24,
                    createdAt = 12_000L,
                    updatedAt = 12_000L
                )
            )
            assertTrue(downloadId > 0L)
            assertEquals(
                DownloadStatus.QUEUED,
                migratedDb.downloadDao().getByChapterId(10L)?.status
            )
        } finally {
            migratedDb.close()
        }
    }

    private fun assertTrue(actual: Boolean) {
        org.junit.Assert.assertTrue(actual)
    }
}
