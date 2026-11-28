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

        // 2. Open with Room v3 + explicit DatabaseMigrations.ALL (1 -> 2 -> 3 -> 4, NO fallbackToDestructiveMigration!)
        val migratedDb = Room.databaseBuilder(
            context,
            MangaFlowDatabase::class.java,
            dbFile.absolutePath
        )
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

        try {
            // Triggers Room OpenHelper migration 1 -> 2 -> 3 and strict schema validation
            val migratedManga = migratedDb.mangaDao().getSummaryById(1L)
            assertNotNull(migratedManga)
            assertEquals("Legacy V1 Manga", migratedManga?.summary?.manga?.title)
            assertEquals(15, migratedManga?.summary?.currentPage)
            val localSource = migratedDb.mangaSourceDao().getById("LOCAL")
            assertEquals("LOCAL", localSource?.connectorType)
            assertEquals(false, localSource?.isArchived)

            // Confirm the migrated `downloads` table is operational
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
            // MIGRATION_3_4 adds the retry counter with a zero default.
            assertEquals(0, migratedDb.downloadDao().getByChapterId(10L)?.attemptCount)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `MIGRATION_2_3 upgrades v2 SQLite database non-destructively and preserves sources, manga, and downloads`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.root, "migration_v2_to_v3.db")

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { rawV2 ->
            rawV2.execSQL("PRAGMA foreign_keys = ON")
            rawV2.execSQL(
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
            rawV2.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_manga_sources_is_enabled_sort_order` ON `manga_sources` (`is_enabled`, `sort_order`)"
            )
            rawV2.execSQL(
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
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_source_id` ON `manga` (`source_id`)")
            rawV2.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_manga_source_id_source_manga_key` ON `manga` (`source_id`, `source_manga_key`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_in_library_reading_status` ON `manga` (`in_library`, `reading_status`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_in_library_is_favorite` ON `manga` (`in_library`, `is_favorite`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_date_added` ON `manga` (`date_added`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_title` ON `manga` (`title`)")

            rawV2.execSQL(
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
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id` ON `chapters` (`manga_id`)")
            rawV2.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_chapters_manga_id_source_chapter_key` ON `chapters` (`manga_id`, `source_chapter_key`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id_chapter_number` ON `chapters` (`manga_id`, `chapter_number`)")

            rawV2.execSQL(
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
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_manga_id` ON `reading_progress` (`manga_id`)")
            rawV2.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reading_progress_chapter_id` ON `reading_progress` (`chapter_id`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_manga_id_last_read_at` ON `reading_progress` (`manga_id`, `last_read_at`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_last_read_at` ON `reading_progress` (`last_read_at`)")

            rawV2.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawV2.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_sort_order` ON `categories` (`sort_order`)")

            rawV2.execSQL(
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
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_categories_manga_id` ON `manga_categories` (`manga_id`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_categories_category_id` ON `manga_categories` (`category_id`)")

            rawV2.execSQL(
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
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_manga_id` ON `downloads` (`manga_id`)")
            rawV2.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_downloads_chapter_id` ON `downloads` (`chapter_id`)")
            rawV2.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status_created_at` ON `downloads` (`status`, `created_at`)")

            rawV2.execSQL("INSERT INTO `manga_sources` VALUES ('LOCAL', 'Local Storage', 'LOCAL', 'multi', NULL, 1, 0, 0)")
            rawV2.execSQL("INSERT INTO `manga_sources` VALUES ('OPEN_V2', 'Open V2 Catalog', 'AUTHORIZED_REMOTE', 'en', 'https://v2.example.org/api', 1, 2, 12345)")
            rawV2.execSQL(
                """
                INSERT INTO `manga`
                (`id`, `source_id`, `source_manga_key`, `title`, `author`, `description`, `cover_uri`, `public_uri`, `format_label`, `cover_palette_index`, `in_library`, `reading_status`, `is_favorite`, `date_added`, `updated_at`)
                VALUES (7, 'OPEN_V2', 'v2-series', 'V2 Remote Series', 'T. Sato', 'Migrated from v2', NULL, NULL, 'ONLINE', 1, 1, 'PLAN_TO_READ', 0, 6000, 6000)
                """.trimIndent()
            )
            rawV2.execSQL(
                """
                INSERT INTO `chapters`
                (`id`, `manga_id`, `source_chapter_key`, `chapter_number`, `title`, `source_uri`, `source_format`, `page_count`, `date_added`)
                VALUES (70, 7, 'v2-ch1', 1.0, 'V2 Ch 1', 'https://v2.example.org/ch1', 'REMOTE', 12, 6000)
                """.trimIndent()
            )
            rawV2.execSQL(
                """
                INSERT INTO `downloads`
                (`id`, `manga_id`, `chapter_id`, `status`, `downloaded_pages`, `total_pages`, `destination_uri`, `error_message`, `created_at`, `updated_at`)
                VALUES (700, 7, 70, 'DOWNLOADING', 4, 12, 'file:///downloads/manga_7/chapter_70', NULL, 6100, 6200)
                """.trimIndent()
            )
            rawV2.version = 2
        }

        val migratedDb = Room.databaseBuilder(
            context,
            MangaFlowDatabase::class.java,
            dbFile.absolutePath
        )
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

        try {
            val localSrc = migratedDb.mangaSourceDao().getById("LOCAL")
            assertEquals("LOCAL", localSrc?.connectorType)
            assertEquals(false, localSrc?.isArchived)

            val remoteSrc = migratedDb.mangaSourceDao().getById("OPEN_V2")
            assertNotNull(remoteSrc)
            assertEquals("Open V2 Catalog", remoteSrc?.name)
            assertEquals("https://v2.example.org/api", remoteSrc?.baseUrl)
            assertEquals("AUTHORIZED_JSON", remoteSrc?.connectorType)
            assertEquals(false, remoteSrc?.allowLocalCleartextHttp)
            assertEquals(10_000L, remoteSrc?.timeoutMillis)
            assertEquals(20, remoteSrc?.maxPageSize)
            assertEquals(false, remoteSrc?.isArchived)
            assertEquals(null, remoteSrc?.connectorConfigJson)
            assertEquals(false, remoteSrc?.useWebViewCookies)

            val preservedManga = migratedDb.mangaDao().getSummaryById(7L)
            assertEquals("V2 Remote Series", preservedManga?.summary?.manga?.title)

            val preservedDownload = migratedDb.downloadDao().getByChapterId(70L)
            assertNotNull(preservedDownload)
            assertEquals(DownloadStatus.DOWNLOADING, preservedDownload?.status)
            assertEquals(4, preservedDownload?.downloadedPages)
            assertEquals(12, preservedDownload?.totalPages)
            assertEquals(0, preservedDownload?.attemptCount)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `MIGRATION_4_5 upgrades v4 SQLite database non-destructively and creates watched_folders table`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.root, "migration_v4_to_v5.db")

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { rawV4 ->
            rawV4.execSQL("PRAGMA foreign_keys = ON")
            rawV4.execSQL(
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
                    `connector_type` TEXT NOT NULL DEFAULT 'AUTHORIZED_JSON',
                    `allow_local_cleartext_http` INTEGER NOT NULL DEFAULT 0,
                    `timeout_millis` INTEGER NOT NULL DEFAULT 10000,
                    `max_page_size` INTEGER NOT NULL DEFAULT 20,
                    `is_archived` INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(`source_id`)
                )
                """.trimIndent()
            )
            rawV4.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_manga_sources_is_enabled_sort_order` ON `manga_sources` (`is_enabled`, `sort_order`)"
            )
            rawV4.execSQL(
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
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_source_id` ON `manga` (`source_id`)")
            rawV4.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_manga_source_id_source_manga_key` ON `manga` (`source_id`, `source_manga_key`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_in_library_reading_status` ON `manga` (`in_library`, `reading_status`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_in_library_is_favorite` ON `manga` (`in_library`, `is_favorite`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_date_added` ON `manga` (`date_added`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_title` ON `manga` (`title`)")

            rawV4.execSQL(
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
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id` ON `chapters` (`manga_id`)")
            rawV4.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_chapters_manga_id_source_chapter_key` ON `chapters` (`manga_id`, `source_chapter_key`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_manga_id_chapter_number` ON `chapters` (`manga_id`, `chapter_number`)")

            rawV4.execSQL(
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
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_manga_id` ON `reading_progress` (`manga_id`)")
            rawV4.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reading_progress_chapter_id` ON `reading_progress` (`chapter_id`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_manga_id_last_read_at` ON `reading_progress` (`manga_id`, `last_read_at`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_last_read_at` ON `reading_progress` (`last_read_at`)")

            rawV4.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sort_order` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawV4.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_sort_order` ON `categories` (`sort_order`)")

            rawV4.execSQL(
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
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_categories_manga_id` ON `manga_categories` (`manga_id`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_categories_category_id` ON `manga_categories` (`category_id`)")

            rawV4.execSQL(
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
                    `attempt_count` INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY(`manga_id`) REFERENCES `manga`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                    FOREIGN KEY(`chapter_id`) REFERENCES `chapters`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
                )
                """.trimIndent()
            )
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_manga_id` ON `downloads` (`manga_id`)")
            rawV4.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_downloads_chapter_id` ON `downloads` (`chapter_id`)")
            rawV4.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status_created_at` ON `downloads` (`status`, `created_at`)")

            rawV4.execSQL("INSERT INTO `manga_sources` VALUES ('LOCAL', 'Local Storage', 'LOCAL', 'multi', NULL, 1, 0, 0, 'LOCAL', 0, 10000, 20, 0)")
            rawV4.execSQL("INSERT INTO `manga_sources` VALUES ('OPEN_V4', 'Open V4 Feed', 'AUTHORIZED_REMOTE', 'en', 'https://v4.example.org/api', 1, 2, 12345, 'AUTHORIZED_JSON', 0, 10000, 20, 0)")
            rawV4.execSQL(
                """
                INSERT INTO `manga`
                (`id`, `source_id`, `source_manga_key`, `title`, `author`, `description`, `cover_uri`, `public_uri`, `format_label`, `cover_palette_index`, `in_library`, `reading_status`, `is_favorite`, `date_added`, `updated_at`)
                VALUES (9, 'OPEN_V4', 'v4-series', 'V4 Preserved Manga', 'Y. Takahashi', 'Migrated from v4', NULL, NULL, 'ONLINE', 3, 1, 'READING', 1, 8000, 8000)
                """.trimIndent()
            )
            rawV4.version = 4
        }

        val migratedDb = Room.databaseBuilder(
            context,
            MangaFlowDatabase::class.java,
            dbFile.absolutePath
        )
            .addMigrations(DatabaseMigrations.MIGRATION_4_5)
            .build()

        try {
            val remoteSrc = migratedDb.mangaSourceDao().getById("OPEN_V4")
            assertNotNull(remoteSrc)
            assertEquals("AUTHORIZED_JSON", remoteSrc?.connectorType)
            assertEquals(null, remoteSrc?.connectorConfigJson)
            assertEquals(false, remoteSrc?.useWebViewCookies)

            val preserved = migratedDb.mangaDao().getSummaryById(9L)
            assertEquals("V4 Preserved Manga", preserved?.summary?.manga?.title)
            assertEquals(true, preserved?.summary?.manga?.isFavorite)

            val watchedId = migratedDb.watchedFolderDao().upsert(
                com.mangaflow.app.data.local.database.entity.WatchedFolderEntity(
                    treeUri = "content://com.android.externalstorage/tree/primary%3AManga",
                    displayName = "Manga",
                    isEnabled = true
                )
            )
            assertTrue(watchedId > 0L)
            assertEquals(1, migratedDb.watchedFolderDao().getAll().size)
        } finally {
            migratedDb.close()
        }
    }

    private fun assertTrue(actual: Boolean) {
        org.junit.Assert.assertTrue(actual)
    }
}
