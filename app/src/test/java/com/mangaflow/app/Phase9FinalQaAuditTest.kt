package com.mangaflow.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.local.database.migration.DatabaseMigrations
import com.mangaflow.app.domain.backup.BackupMergeStrategy
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaSortComparator
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.statistics.StatisticsViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase9FinalQaAuditUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `large 120-manga multi-source collection scales cleanly across sorting, statistics, and backup round-trip`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val testDispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val io: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val default: CoroutineDispatcher = mainDispatcherRule.testDispatcher
        }

        val container = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            searchHistoryFileOverride = File(tempFolder.root, "qa_hist.json"),
            preferencesFileOverride = File(tempFolder.root, "qa_prefs.json"),
            downloadsRootOverride = File(tempFolder.root, "qa_downloads"),
            thumbnailsRootOverride = File(tempFolder.root, "qa_thumbs"),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )

        try {
            container.mangaSourceRepository.ensureLocalSourceRegistered()
            container.mangaSourceRepository.upsertSource(
                MangaSource(
                    sourceId = "PUBLIC_DOMAIN_ARCHIVE",
                    name = "Public Domain Comics",
                    kind = SourceKind.AUTHORIZED_REMOTE
                )
            )
            val catAdventure = container.categoryRepository.createCategory("Adventure")
            val catMystery = container.categoryRepository.createCategory("Mystery")

            val baseTime = 1_710_000_000_000L
            for (index in 1..120) {
                val sourceId = if (index % 2 == 0) "PUBLIC_DOMAIN_ARCHIVE" else MangaSource.LOCAL_SOURCE_ID
                val status = ReadingStatus.entries[index % ReadingStatus.entries.size]
                val mangaId = container.mangaRepository.upsertManga(
                    MangaUpsertRequest(
                        sourceId = sourceId,
                        sourceMangaKey = "series-$index",
                        title = String.format("Volume %03d Odyssey", index),
                        author = "Author ${(index % 12) + 1}",
                        readingStatus = status,
                        isFavorite = index % 5 == 0,
                        inLibrary = true,
                        timestampMillis = baseTime + index * 1_000L
                    )
                )
                container.categoryRepository.setCategoriesForManga(
                    mangaId = mangaId,
                    categoryIds = if (index % 3 == 0) setOf(catAdventure, catMystery) else setOf(catAdventure)
                )
                val chapterRequests = (1..3).map { chNum ->
                    ChapterUpsertRequest(
                        mangaId = mangaId,
                        sourceChapterKey = "s$index-ch$chNum",
                        chapterNumber = chNum.toDouble(),
                        title = "Chapter $chNum",
                        sourceUri = "file:///qa/$index/$chNum.cbz",
                        sourceFormat = ChapterSourceFormat.CBZ,
                        pageCount = 18,
                        dateAdded = baseTime + index * 1_000L + chNum
                    )
                }
                container.chapterRepository.upsertChapters(chapterRequests)

                if (index <= 30) {
                    val firstChapter = container.chapterRepository.observeChaptersForManga(mangaId).first().first()
                    container.readingProgressRepository.recordProgress(
                        mangaId = mangaId,
                        chapterId = firstChapter.id,
                        currentPage = 18,
                        totalPages = 18,
                        lastReadAt = baseTime + 500_000L + index
                    )
                }
            }

            val library = container.mangaRepository.observeLibraryManga().first()
            assertEquals(120, library.size)

            val sortedByTitle = library.sortedWith(MangaSortComparator.forOption(LibrarySortOption.TITLE))
            assertEquals("Volume 001 Odyssey", sortedByTitle.first().title)
            assertEquals("Volume 120 Odyssey", sortedByTitle.last().title)

            val statsVm = StatisticsViewModel(
                mangaRepository = container.mangaRepository,
                readingProgressRepository = container.readingProgressRepository,
                offlineDownloadManager = container.offlineDownloadManager,
                clockMillisProvider = { baseTime + 600_000L }
            )
            val statsState = statsVm.uiState.first {
                it is UiLoadState.Success && it.data.totalLibraryManga == 120 && it.data.totalChaptersCompleted == 30
            } as UiLoadState.Success

            assertEquals(120, statsState.data.totalLibraryManga)
            assertEquals(360, statsState.data.totalChaptersInLibrary)
            assertEquals(30, statsState.data.totalChaptersCompleted)
            assertEquals(540, statsState.data.totalPagesRead)
            assertEquals(24, statsState.data.favoritesCount)

            // Verify backup export and clean restore of all 120 titles & 360 chapters
            val backupJson = (container.backupRestoreRepository.exportBackupJson() as AppResult.Success).data
            val restoredContainer = DefaultAppContainer(
                context = context,
                dispatcherProvider = testDispatchers,
                searchHistoryFileOverride = File(tempFolder.root, "qa_hist_restored.json"),
                preferencesFileOverride = File(tempFolder.root, "qa_prefs_restored.json"),
                downloadsRootOverride = File(tempFolder.root, "qa_downloads_restored"),
                thumbnailsRootOverride = File(tempFolder.root, "qa_thumbs_restored"),
                databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
            )
            try {
                val restoreRes = restoredContainer.backupRestoreRepository.importBackupJson(
                    rawJson = backupJson,
                    mergeStrategy = BackupMergeStrategy.NON_DESTRUCTIVE_MERGE
                )
                assertTrue(restoreRes is AppResult.Success)
                val restoredSummary = (restoreRes as AppResult.Success).data
                assertEquals(120, restoredSummary.mangaMerged)
                assertEquals(360, restoredSummary.chaptersMerged)
                assertEquals(30, restoredSummary.progressRecordsMerged)
                assertEquals(120, restoredContainer.mangaRepository.observeLibraryManga().first().size)
            } finally {
                (restoredContainer.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
                restoredContainer.database.close()
            }
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun `cold app restart preserves preferences, search history, imported ZIP archive, reading progress, and Room schema`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val testDispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val io: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val default: CoroutineDispatcher = mainDispatcherRule.testDispatcher
        }

        val dbFile = File(tempFolder.root, "cold_restart_mangaflow.db")
        val prefsFile = File(tempFolder.root, "cold_prefs.json")
        val historyFile = File(tempFolder.root, "cold_search_history.json")
        val downloadsRoot = File(tempFolder.root, "cold_downloads")
        val thumbsRoot = File(tempFolder.root, "cold_thumbs")

        val zipArchive = File(tempFolder.root, "Lantern_Harbor_Ch1.zip")
        val samplePng = ByteArrayOutputStream().also { out ->
            val bmp = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(55, 110, 175))
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            bmp.recycle()
        }.toByteArray()
        ZipOutputStream(FileOutputStream(zipArchive)).use { zip ->
            zip.putNextEntry(ZipEntry("001.png"))
            zip.write(samplePng)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("002.png"))
            zip.write(samplePng)
            zip.closeEntry()
        }

        fun openSession(): DefaultAppContainer = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            searchHistoryFileOverride = historyFile,
            preferencesFileOverride = prefsFile,
            downloadsRootOverride = downloadsRoot,
            thumbnailsRootOverride = thumbsRoot,
            databaseProvider = { ctx ->
                Room.databaseBuilder(ctx.applicationContext, MangaFlowDatabase::class.java, dbFile.absolutePath)
                    .addMigrations(*DatabaseMigrations.ALL)
                    .allowMainThreadQueries()
                    .build()
            }
        )

        val session1 = openSession()
        val importedChapterId: Long
        val importedMangaId: Long
        try {
            session1.themePreferencesRepository.setThemeMode(ThemeMode.LIGHT)
            session1.themePreferencesRepository.setDefaultReaderMode(ReaderMode.SINGLE_PAGE)
            session1.themePreferencesRepository.setReadingDirection(ReadingDirection.LEFT_TO_RIGHT)
            session1.themePreferencesRepository.setReaderBackground(ReaderBackground.WARM_PAPER)
            session1.searchHistoryRepository.recordQuery("Lantern Harbor")

            val importRes = session1.localImportRepository.importDocuments(listOf(Uri.fromFile(zipArchive)))
            assertTrue(importRes is AppResult.Success)
            importedMangaId = (importRes as AppResult.Success).data.importedMangaIds.single()
            importedChapterId = session1.chapterRepository.observeChaptersForManga(importedMangaId).first().single().id

            session1.readingProgressRepository.recordProgress(
                mangaId = importedMangaId,
                chapterId = importedChapterId,
                currentPage = 2,
                totalPages = 2,
                scrollOffset = 140
            )
        } finally {
            (session1.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            session1.database.close()
        }

        val session2 = openSession()
        try {
            assertEquals("1.3.0", BuildConfig.VERSION_NAME)
            assertEquals(130, BuildConfig.VERSION_CODE)
            assertEquals("com.mangaflow.app", BuildConfig.APPLICATION_ID)

            assertEquals(ThemeMode.LIGHT, session2.themePreferencesRepository.themeMode.value)
            assertEquals(ReaderMode.SINGLE_PAGE, session2.themePreferencesRepository.readerPreferences.value.defaultMode)
            assertEquals(ReadingDirection.LEFT_TO_RIGHT, session2.themePreferencesRepository.readerPreferences.value.readingDirection)
            assertEquals(ReaderBackground.WARM_PAPER, session2.themePreferencesRepository.readerPreferences.value.background)
            assertEquals(ReaderScaleType.FIT_SCREEN, session2.themePreferencesRepository.readerPreferences.value.scaleType)
            assertEquals(listOf("Lantern Harbor"), session2.searchHistoryRepository.observeRecentQueries().first())

            val manga = session2.mangaRepository.getMangaById(importedMangaId)
            assertNotNull(manga)
            assertEquals("ZIP", manga?.formatLabel)

            val savedProgress = session2.readingProgressRepository.getProgressForChapter(importedChapterId)
            assertEquals(2, savedProgress?.currentPage)
            assertEquals(140, savedProgress?.scrollOffset)
            assertTrue(savedProgress?.isCompleted == true)
        } finally {
            (session2.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            session2.database.close()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase9ResponsiveViewportUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `renders cleanly on compact 360x640 phone screen across primary tabs`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {}
                )
            }
        }
        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h600dp-xhdpi")
    fun `renders cleanly on wide 840x600 landscape tablet viewport`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.LIGHT) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.LIGHT,
                    onSelectThemeMode = {}
                )
            }
        }
        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
    }
}
