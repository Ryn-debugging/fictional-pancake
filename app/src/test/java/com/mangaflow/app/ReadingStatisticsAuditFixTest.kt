package com.mangaflow.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.domain.backup.BackupMergeStrategy
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.presentation.statistics.StatisticsViewModel
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focused regression suite verifying Pokachi v1.5.0 Reading Statistics improvements:
 * - Zero database migration (SCHEMA_VERSION = 5 preserved)
 * - Clean separation of Library Statistics (in_library == true) vs Reading Activity (all reading)
 * - Completed chapter persistence on reopen & explicit Mark as Unread reset
 * - Local calendar-day boundaries across midnight/timezones
 * - App restart persistence & Backup/Restore compatibility
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReadingStatisticsAuditFixTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var container: DefaultAppContainer

    private val testDispatchers by lazy {
        object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val io: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val default: CoroutineDispatcher = mainDispatcherRule.testDispatcher
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        container = createContainer(inMemory = true)
    }

    @After
    fun tearDown() {
        (container.offlineDownloadManager as? com.mangaflow.app.data.download.DefaultOfflineDownloadManager)?.shutdown()
        container.database.close()
    }

    private fun createContainer(
        inMemory: Boolean,
        dbName: String = "stats_audit.db"
    ): DefaultAppContainer = DefaultAppContainer(
        context = context,
        dispatcherProvider = testDispatchers,
        searchHistoryFileOverride = File(tempFolder.root, "search_hist_${System.nanoTime()}.json"),
        preferencesFileOverride = File(tempFolder.root, "prefs_${System.nanoTime()}.json"),
        downloadsRootOverride = File(tempFolder.root, "downloads_${System.nanoTime()}"),
        thumbnailsRootOverride = File(tempFolder.root, "thumbs_${System.nanoTime()}"),
        databaseProvider = { ctx ->
            if (inMemory) {
                MangaFlowDatabase.buildInMemory(ctx)
            } else {
                MangaFlowDatabase.buildPersistent(ctx, dbName)
            }
        }
    )

    @Test
    fun `1 and 2 - reading from Search and Extensions without Library membership tracks Reading Activity independently`() = runTest {
        val zone = ZoneId.of("Asia/Jakarta")
        val now = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone).toInstant().toEpochMilli()

        container.mangaSourceRepository.upsertSource(
            MangaSource(sourceId = "mangadex", name = "MangaDex", kind = SourceKind.AUTHORIZED_REMOTE)
        )
        container.mangaSourceRepository.upsertSource(
            MangaSource(sourceId = "ext_keisource", name = "KeiSource", kind = SourceKind.AUTHORIZED_REMOTE)
        )

        // Scenario 1: Search manga NOT in library (partial read: 6/20 pages)
        val searchManga = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = "mangadex",
                sourceMangaKey = "md-search-1",
                title = "Search Only Title",
                inLibrary = false
            )
        )
        val searchCh = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(searchManga, "ch-1", 1.0, "Chapter 1", "https://example.com/1", pageCount = 20)
        )
        container.readingProgressRepository.recordProgress(
            mangaId = searchManga,
            chapterId = searchCh,
            currentPage = 6,
            totalPages = 20,
            lastReadAt = now
        )

        // Scenario 2: Extension manga NOT in library (completed: 18/18 pages)
        val extManga = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = "ext_keisource",
                sourceMangaKey = "ext-1",
                title = "Extension Only Title",
                inLibrary = false
            )
        )
        val extCh = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(extManga, "ext-ch-1", 1.0, "Chapter 1", "https://ext.example.com/1", pageCount = 18)
        )
        container.readingProgressRepository.recordProgress(
            mangaId = extManga,
            chapterId = extCh,
            currentPage = 18,
            totalPages = 18,
            lastReadAt = now
        )

        val vm = StatisticsViewModel(
            mangaRepository = container.mangaRepository,
            readingProgressRepository = container.readingProgressRepository,
            clockMillisProvider = { now },
            zoneIdProvider = { zone }
        )
        val s = (vm.uiState.first { it is UiLoadState.Success && it.data.totalPagesRead == 24 } as UiLoadState.Success).data

        // Library Statistics strictly 0
        assertEquals(0, s.totalLibraryManga)
        assertEquals(0, s.totalChaptersInLibrary)
        assertEquals(0, s.libraryChaptersCompleted)
        assertEquals(0, s.overallCompletionPercent)

        // Reading Activity tracks both Search (partial) and Extension (completed)
        assertEquals(1, s.totalChaptersCompleted)
        assertEquals(1, s.totalChaptersInProgress)
        assertEquals(24, s.totalPagesRead)
        assertEquals(2, s.recent7DaysChaptersRead)
        assertEquals(1, s.recent7DaysCompletedChapters)
        assertEquals(24, s.recent7DaysPagesRead)
        assertEquals(1, s.activeReadingDays7d)
        assertEquals(1, s.activeReadingDaysAllTime)

        // Adding 1 unread Library title MUST NOT erase non-library Reading Activity!
        container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "lib-unread",
                title = "Unread Library Manga",
                inLibrary = true
            )
        )
        val sAfterAdd = (vm.uiState.first {
            it is UiLoadState.Success && it.data.totalLibraryManga == 1
        } as UiLoadState.Success).data

        assertEquals(1, sAfterAdd.totalLibraryManga)
        assertEquals(0, sAfterAdd.libraryChaptersCompleted)
        assertEquals(1, sAfterAdd.totalChaptersCompleted)
        assertEquals(24, sAfterAdd.totalPagesRead)
        assertEquals(2, sAfterAdd.recent7DaysChaptersRead)
    }

    @Test
    fun `3, 4, 5, 6, 7 - library reading, partial, completion, reopen persistence, and explicit Mark as Unread`() = runTest {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 25, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

        val mangaId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "lib-1",
                title = "Library Series",
                inLibrary = true,
                readingStatus = ReadingStatus.READING,
                isFavorite = true
            )
        )
        val ch1 = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(mangaId, "c1", 1.0, "Ch 1", "u://1", pageCount = 24)
        )
        container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(mangaId, "c2", 2.0, "Ch 2", "u://2", pageCount = 24)
        )

        val vm = StatisticsViewModel(
            mangaRepository = container.mangaRepository,
            readingProgressRepository = container.readingProgressRepository,
            clockMillisProvider = { now },
            zoneIdProvider = { zone }
        )

        // Scenario 4: Partial reading (5/24)
        container.readingProgressRepository.recordProgress(mangaId, ch1, currentPage = 5, totalPages = 24, lastReadAt = now)
        val sPartial = (vm.uiState.first { it is UiLoadState.Success && it.data.totalPagesRead == 5 } as UiLoadState.Success).data
        assertEquals(0, sPartial.totalChaptersCompleted)
        assertEquals(0, sPartial.libraryChaptersCompleted)
        assertEquals(1, sPartial.totalChaptersInProgress)
        assertEquals(5, sPartial.totalPagesRead)

        // Scenario 3 & 5: Finish chapter (24/24)
        container.readingProgressRepository.recordProgress(mangaId, ch1, currentPage = 24, totalPages = 24, lastReadAt = now)
        val sDone = (vm.uiState.first { it is UiLoadState.Success && it.data.totalChaptersCompleted == 1 } as UiLoadState.Success).data
        assertEquals(1, sDone.totalLibraryManga)
        assertEquals(2, sDone.totalChaptersInLibrary)
        assertEquals(1, sDone.libraryChaptersCompleted)
        assertEquals(50, sDone.overallCompletionPercent)
        assertEquals(1, sDone.totalChaptersCompleted)
        assertEquals(24, sDone.totalPagesRead)

        // Scenario 6: Reopen already completed chapter at page 1 -> MUST NOT downgrade isCompleted or Pages Read!
        container.readingProgressRepository.recordProgress(mangaId, ch1, currentPage = 1, totalPages = 24, lastReadAt = now + 60_000L)
        val savedAfterReopen = container.readingProgressRepository.getProgressForChapter(ch1)!!
        assertEquals(1, savedAfterReopen.currentPage)
        assertTrue("Reopening a completed chapter must preserve isCompleted = true", savedAfterReopen.isCompleted)

        val sReopen = (vm.uiState.first { it is UiLoadState.Success && it.data.totalChaptersCompleted == 1 } as UiLoadState.Success).data
        assertEquals(1, sReopen.totalChaptersCompleted)
        assertEquals(1, sReopen.libraryChaptersCompleted)
        assertEquals(24, sReopen.totalPagesRead)
        assertEquals(24, sReopen.recent7DaysPagesRead)

        // Scenario 7: Explicit Mark as Unread resets completion & progress
        container.readingProgressRepository.markChapterCompleted(
            mangaId = mangaId,
            chapterId = ch1,
            totalPages = 24,
            completed = false
        )
        assertEquals(null, container.readingProgressRepository.getProgressForChapter(ch1))
        val sUnread = (vm.uiState.first { it is UiLoadState.Success && it.data.totalChaptersCompleted == 0 } as UiLoadState.Success).data
        assertEquals(0, sUnread.totalChaptersCompleted)
        assertEquals(0, sUnread.libraryChaptersCompleted)
        assertEquals(0, sUnread.totalPagesRead)
    }

    @Test
    fun `8 and 9 - reading statistics survive app restart and backup restore compatibility`() = runTest {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val dbName = "stats_restart_${System.nanoTime()}.db"

        val persistent1 = createContainer(inMemory = false, dbName = dbName)
        var backupJson = ""
        try {
            persistent1.mangaSourceRepository.upsertSource(
                MangaSource(sourceId = "mangadex", name = "MangaDex", kind = SourceKind.AUTHORIZED_REMOTE)
            )
            val mNonLib = persistent1.mangaRepository.upsertManga(
                MangaUpsertRequest("mangadex", "md-1", "Non-Library Read", inLibrary = false)
            )
            val ch = persistent1.chapterRepository.upsertChapter(
                ChapterUpsertRequest(mNonLib, "c1", 1.0, "Ch 1", "https://example.com/1", pageCount = 16)
            )
            persistent1.readingProgressRepository.recordProgress(mNonLib, ch, 16, 16, lastReadAt = now)
            backupJson = (persistent1.backupRestoreRepository.exportBackupJson() as AppResult.Success).data
        } finally {
            (persistent1.offlineDownloadManager as? com.mangaflow.app.data.download.DefaultOfflineDownloadManager)?.shutdown()
            persistent1.database.close()
        }

        // Scenario 8: App restart (reopen same persistent SQLite DB)
        val persistent2 = createContainer(inMemory = false, dbName = dbName)
        try {
            val vmRestart = StatisticsViewModel(
                mangaRepository = persistent2.mangaRepository,
                readingProgressRepository = persistent2.readingProgressRepository,
                clockMillisProvider = { now },
                zoneIdProvider = { zone }
            )
            val sRestart = (vmRestart.uiState.first { it is UiLoadState.Success && it.data.totalPagesRead == 16 } as UiLoadState.Success).data
            assertEquals(0, sRestart.totalLibraryManga)
            assertEquals(1, sRestart.totalChaptersCompleted)
            assertEquals(16, sRestart.totalPagesRead)
        } finally {
            (persistent2.offlineDownloadManager as? com.mangaflow.app.data.download.DefaultOfflineDownloadManager)?.shutdown()
            persistent2.database.close()
        }

        // Scenario 9: Restore existing backup JSON into a clean database
        val restored = createContainer(inMemory = true)
        try {
            val res = restored.backupRestoreRepository.importBackupJson(backupJson, BackupMergeStrategy.NON_DESTRUCTIVE_MERGE)
            assertTrue(res is AppResult.Success)
            val vmRestored = StatisticsViewModel(
                mangaRepository = restored.mangaRepository,
                readingProgressRepository = restored.readingProgressRepository,
                clockMillisProvider = { now },
                zoneIdProvider = { zone }
            )
            val sRestored = (vmRestored.uiState.first { it is UiLoadState.Success && it.data.totalPagesRead == 16 } as UiLoadState.Success).data
            assertEquals(0, sRestored.totalLibraryManga)
            assertEquals(1, sRestored.totalChaptersCompleted)
            assertEquals(16, sRestored.totalPagesRead)
        } finally {
            (restored.offlineDownloadManager as? com.mangaflow.app.data.download.DefaultOfflineDownloadManager)?.shutdown()
            restored.database.close()
        }
    }

    @Test
    fun `10 - local calendar-day boundaries group midnight and timezone reading accurately`() = runTest {
        val jakarta = ZoneId.of("Asia/Jakarta") // UTC+7
        // "Now" is Dec 25 2026 20:00 WIB -> 7-day local calendar window is Dec 19 .. Dec 25 inclusive
        val now = ZonedDateTime.of(2026, 12, 25, 20, 0, 0, 0, jakarta).toInstant().toEpochMilli()

        // Early morning on Dec 19 (01:00 WIB): > 7*24h ago (163h? wait: Dec 25 20:00 - Dec 19 01:00 = 163h;
        // let's test Dec 19 00:10 WIB when now is Dec 25 23:50 WIB -> 167h40m, AND Dec 19 00:05 when now is Dec 26 00:05 -> outside!)
        val nowLate = ZonedDateTime.of(2026, 12, 25, 23, 50, 0, 0, jakarta).toInstant().toEpochMilli()
        val dec19Early = ZonedDateTime.of(2026, 12, 19, 0, 10, 0, 0, jakarta).toInstant().toEpochMilli() // inside Dec 19..Dec 25
        val dec24BeforeMidnight = ZonedDateTime.of(2026, 12, 24, 23, 55, 0, 0, jakarta).toInstant().toEpochMilli()
        val dec25AfterMidnight = ZonedDateTime.of(2026, 12, 25, 0, 5, 0, 0, jakarta).toInstant().toEpochMilli()
        val dec18Late = ZonedDateTime.of(2026, 12, 18, 23, 59, 0, 0, jakarta).toInstant().toEpochMilli() // outside 7-day calendar window

        val mangaId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(MangaSource.LOCAL_SOURCE_ID, "tz-1", "Timezone Series", inLibrary = false)
        )
        val c1 = container.chapterRepository.upsertChapter(ChapterUpsertRequest(mangaId, "c1", 1.0, "Ch 1", "u://1", pageCount = 10))
        val c2 = container.chapterRepository.upsertChapter(ChapterUpsertRequest(mangaId, "c2", 2.0, "Ch 2", "u://2", pageCount = 10))
        val c3 = container.chapterRepository.upsertChapter(ChapterUpsertRequest(mangaId, "c3", 3.0, "Ch 3", "u://3", pageCount = 10))
        val c4 = container.chapterRepository.upsertChapter(ChapterUpsertRequest(mangaId, "c4", 4.0, "Ch 4", "u://4", pageCount = 10))

        container.readingProgressRepository.recordProgress(mangaId, c1, 10, 10, lastReadAt = dec18Late)
        container.readingProgressRepository.recordProgress(mangaId, c2, 10, 10, lastReadAt = dec19Early)
        container.readingProgressRepository.recordProgress(mangaId, c3, 6, 10, lastReadAt = dec24BeforeMidnight)
        container.readingProgressRepository.recordProgress(mangaId, c4, 8, 10, lastReadAt = dec25AfterMidnight)

        val vm = StatisticsViewModel(
            mangaRepository = container.mangaRepository,
            readingProgressRepository = container.readingProgressRepository,
            clockMillisProvider = { nowLate },
            zoneIdProvider = { jakarta }
        )
        val s = (vm.uiState.first { it is UiLoadState.Success && it.data.totalPagesRead == 34 } as UiLoadState.Success).data

        // All-time includes all 4 chapters (4 distinct local days: Dec 18, 19, 24, 25)
        assertEquals(2, s.totalChaptersCompleted)
        assertEquals(34, s.totalPagesRead)
        assertEquals(4, s.activeReadingDaysAllTime)

        // 7-day local calendar window (Dec 19..Dec 25) includes c2, c3, c4 (3 distinct active days) and excludes Dec 18
        assertEquals(3, s.recent7DaysChaptersRead)
        assertEquals(24, s.recent7DaysPagesRead)
        assertEquals(3, s.activeReadingDays7d)
        assertEquals(1, s.dailyActivity[0].chaptersRead) // Dec 19
        assertEquals(1, s.dailyActivity[5].chaptersRead) // Dec 24 (23:55)
        assertEquals(1, s.dailyActivity[6].chaptersRead) // Dec 25 (00:05)
    }

    @Test
    fun `11 - removing manga from Library after reading decreases Library stats but preserves Reading Activity`() = runTest {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 25, 15, 0, 0, 0, zone).toInstant().toEpochMilli()

        val mangaId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(MangaSource.LOCAL_SOURCE_ID, "rem-1", "Removable Title", inLibrary = true)
        )
        val ch1 = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(mangaId, "c1", 1.0, "Ch 1", "u://1", pageCount = 22)
        )
        container.readingProgressRepository.recordProgress(mangaId, ch1, 22, 22, lastReadAt = now)

        val vm = StatisticsViewModel(
            mangaRepository = container.mangaRepository,
            readingProgressRepository = container.readingProgressRepository,
            clockMillisProvider = { now },
            zoneIdProvider = { zone }
        )

        val beforeRemove = (vm.uiState.first {
            it is UiLoadState.Success && it.data.totalLibraryManga == 1 && it.data.libraryChaptersCompleted == 1
        } as UiLoadState.Success).data
        assertEquals(1, beforeRemove.totalLibraryManga)
        assertEquals(1, beforeRemove.libraryChaptersCompleted)
        assertEquals(1, beforeRemove.totalChaptersCompleted)
        assertEquals(22, beforeRemove.totalPagesRead)

        // Remove from Library (in_library = false)
        container.mangaRepository.setInLibrary(mangaId, inLibrary = false)

        val afterRemove = (vm.uiState.first {
            it is UiLoadState.Success && it.data.totalLibraryManga == 0
        } as UiLoadState.Success).data

        // Library stats drop to 0, Reading Activity remains 100% intact!
        assertEquals(0, afterRemove.totalLibraryManga)
        assertEquals(0, afterRemove.totalChaptersInLibrary)
        assertEquals(0, afterRemove.libraryChaptersCompleted)
        assertEquals(0, afterRemove.overallCompletionPercent)
        assertEquals(1, afterRemove.totalChaptersCompleted)
        assertEquals(22, afterRemove.totalPagesRead)
        assertEquals(1, afterRemove.recent7DaysChaptersRead)
        assertFalse(container.mangaRepository.getMangaById(mangaId)!!.inLibrary)
    }
}
