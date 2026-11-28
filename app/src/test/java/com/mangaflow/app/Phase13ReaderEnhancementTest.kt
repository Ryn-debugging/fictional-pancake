package com.mangaflow.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.security.PayloadTooLargeException
import com.mangaflow.app.data.backup.DefaultBackupRestoreRepository
import com.mangaflow.app.data.backup.PersistentUserPreferencesRepository
import com.mangaflow.app.data.image.ImageCacheManager
import com.mangaflow.app.data.importer.CbzRandomAccess
import com.mangaflow.app.data.importer.ThumbnailGenerator
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.domain.backup.BackupMergeStrategy
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.StorageUsageSummary
import com.mangaflow.app.presentation.reader.ReaderChapterSummary
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.reader.ReaderSessionModel
import com.mangaflow.app.presentation.reader.ReaderViewModel
import com.mangaflow.app.presentation.reader.buildSpreadSlots
import com.mangaflow.app.presentation.reader.spreadSlotIndexForPage
import com.mangaflow.app.presentation.settings.SettingsActionUiState
import com.mangaflow.app.presentation.settings.SettingsScreen
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class Phase13ReaderEnhancementUnitTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CbzRandomAccess.clearIndexCacheForTests()
        Phase13ArchiveProvider.clearRegistered()
        tempDir = java.nio.file.Files.createTempDirectory("phase13_unit_").toFile()
    }

    @After
    fun tearDown() {
        CbzRandomAccess.clearIndexCacheForTests()
        Phase13ArchiveProvider.clearRegistered()
        tempDir.deleteRecursively()
    }

    @Test
    fun cbzRandomAccess_fileUri_readsStoredAndDeflatedEntriesAndPopulatesLruIndex() {
        val page1 = createMinimalPngBytes(fillByte = 0x11)
        val page2 = createMinimalPngBytes(fillByte = 0x22)
        val page10 = createMinimalPngBytes(fillByte = 0x33)

        val cbzFile = File(tempDir, "chapter1.cbz")
        writeZipArchive(
            dest = cbzFile,
            entries = listOf(
                ZipSpec("chapter/__MACOSX/._junk.png", page1, ZipEntry.STORED),
                ZipSpec("chapter/.DS_Store", byteArrayOf(1, 2, 3), ZipEntry.STORED),
                ZipSpec("chapter/notes.txt", "readme".toByteArray(), ZipEntry.DEFLATED),
                ZipSpec("chapter/ComicInfo.xml", "<ComicInfo/>".toByteArray(), ZipEntry.DEFLATED),
                ZipSpec("chapter/page10.png", page10, ZipEntry.DEFLATED),
                ZipSpec("chapter/page2.png", page2, ZipEntry.STORED),
                ZipSpec("chapter/page1.png", page1, ZipEntry.DEFLATED)
            )
        )

        val uri = Uri.fromFile(cbzFile)
        val pagesResult = CbzRandomAccess.inspectImagePagesFast(context, uri)
        assertTrue(pagesResult is AppResult.Success)
        val pages = (pagesResult as AppResult.Success).data
        assertEquals(
            listOf("chapter/page1.png", "chapter/page2.png", "chapter/page10.png"),
            pages
        )

        val cachedIndex = CbzRandomAccess.getCachedIndexOrNull(uri.toString())
        assertNotNull(cachedIndex)
        assertEquals(pages, cachedIndex?.sortedImagePaths)

        assertArrayEquals(page1, CbzRandomAccess.readEntryBytes(context, uri, "chapter/page1.png"))
        assertArrayEquals(page2, CbzRandomAccess.readEntryBytes(context, uri, "chapter/page2.png"))
        assertArrayEquals(page10, CbzRandomAccess.readEntryBytes(context, uri, "chapter/page10.png"))
    }

    @Test
    fun cbzRandomAccess_contentUriSeekableAndNonSeekablePipe_bothResolvePagesAndEntries() {
        val page1 = createMinimalPngBytes(fillByte = 0x41)
        val page2 = createMinimalPngBytes(fillByte = 0x42)
        val cbzFile = File(tempDir, "saf_chapter.cbz")
        writeZipArchive(
            dest = cbzFile,
            entries = listOf(
                ZipSpec("002.png", page2, ZipEntry.STORED),
                ZipSpec("001.png", page1, ZipEntry.DEFLATED)
            )
        )

        // Register seekable Robolectric ContentProvider
        val seekableInfo = ProviderInfo().apply {
            authority = Phase13ArchiveProvider.SEEKABLE_AUTHORITY
            exported = false
        }
        Robolectric.buildContentProvider(Phase13SeekableProvider::class.java).create(seekableInfo)
        Phase13ArchiveProvider.registerFile("saf_chapter.cbz", cbzFile)

        // 1. Seekable content:// FD path
        val seekableUri = Uri.parse("content://${Phase13ArchiveProvider.SEEKABLE_AUTHORITY}/saf_chapter.cbz")
        val seekablePages = CbzRandomAccess.inspectImagePagesFast(context, seekableUri)
        assertEquals(AppResult.Success(listOf("001.png", "002.png")), seekablePages)
        assertNotNull(CbzRandomAccess.getCachedIndexOrNull(seekableUri.toString()))
        assertArrayEquals(page1, CbzRandomAccess.readEntryBytes(context, seekableUri, "001.png"))
        assertArrayEquals(page2, CbzRandomAccess.readEntryBytes(context, seekableUri, "002.png"))

        // 2. Non-seekable stream content:// fallback (openFileDescriptor unavailable -> bounded ZipInputStream read)
        val cbzBytes = cbzFile.readBytes()
        val pipeUri = Uri.parse("content://${Phase13ArchiveProvider.PIPE_AUTHORITY}/saf_chapter.cbz")
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerInputStream(pipeUri, ByteArrayInputStream(cbzBytes))
        val pipePages = CbzRandomAccess.inspectImagePagesFast(context, pipeUri)
        assertEquals(AppResult.Success(listOf("001.png", "002.png")), pipePages)

        shadowResolver.registerInputStream(pipeUri, ByteArrayInputStream(cbzBytes))
        assertArrayEquals(page1, CbzRandomAccess.readEntryBytes(context, pipeUri, "001.png"))

        shadowResolver.registerInputStream(pipeUri, ByteArrayInputStream(cbzBytes))
        assertArrayEquals(page2, CbzRandomAccess.readEntryBytes(context, pipeUri, "002.png"))
    }

    @Test
    fun cbzRandomAccess_rejectsTraversalAndOversizedZipBombEntry() {
        val tinyPng = createMinimalPngBytes(fillByte = 0x55)
        val bigPayload = ByteArray(4096) { 0x07 }
        val cbzFile = File(tempDir, "security.cbz")
        writeZipArchive(
            dest = cbzFile,
            entries = listOf(
                ZipSpec("ok.png", tinyPng, ZipEntry.STORED),
                ZipSpec("bomb.png", bigPayload, ZipEntry.DEFLATED)
            )
        )
        val uri = Uri.fromFile(cbzFile)

        var traversalBlocked = false
        try {
            CbzRandomAccess.readEntryBytes(context, uri, "../evil.png")
        } catch (_: SecurityException) {
            traversalBlocked = true
        }
        assertTrue("Expected SecurityException for path traversal entry", traversalBlocked)

        var tooLargeThrown = false
        try {
            CbzRandomAccess.readEntryBytes(
                context = context,
                archiveUri = uri,
                entryPath = "bomb.png",
                maxBytes = 512
            )
        } catch (_: PayloadTooLargeException) {
            tooLargeThrown = true
        }
        assertTrue("Expected PayloadTooLargeException when uncompressed entry exceeds maxBytes", tooLargeThrown)
    }

    @Test
    fun localLoaderThumbnailGeneratorAndOfflineDownload_useFastCbzRandomAccess() = runBlocking {
        val page1 = createMinimalPngBytes(width = 24, height = 36, fillByte = 0x19)
        val page2 = createMinimalPngBytes(width = 24, height = 36, fillByte = 0x2A)
        val cbzFile = File(tempDir, "manga_ch1.cbz")
        writeZipArchive(
            dest = cbzFile,
            entries = listOf(
                ZipSpec("02.png", page2, ZipEntry.DEFLATED),
                ZipSpec("01.png", page1, ZipEntry.STORED)
            )
        )
        val cbzUri = Uri.fromFile(cbzFile)

        val container = createIsolatedContainer("loader_dl")
        try {
            // 1. LocalChapterPageLoader.loadPages on CBZ
            val chapter = ChapterItem(
                id = 10L,
                mangaId = 1L,
                chapterNumber = 1,
                title = "Chapter 1",
                currentPage = 0,
                totalPages = 2,
                releaseOrImportDate = "2026-11-28",
                sourceUri = cbzUri.toString(),
                sourceFormat = ChapterSourceFormat.CBZ,
                sourceChapterKey = "ch1"
            )
            val loaded = container.chapterPageLoader.loadPages(chapter)
            assertTrue(loaded is AppResult.Success)
            val descriptors = (loaded as AppResult.Success).data
            assertEquals(
                listOf(
                    ReaderPageSource.CbzEntry(cbzUri.toString(), "01.png"),
                    ReaderPageSource.CbzEntry(cbzUri.toString(), "02.png")
                ),
                descriptors
            )

            // 2. ThumbnailGenerator.generateFromCbzEntry uses fast random access via archiveUri
            val thumbGen = ThumbnailGenerator(context, container.thumbnailsRootDir)
            val thumbUri = thumbGen.generateFromCbzEntry(
                cacheKey = "thumb_phase13_cbz",
                entryPath = "01.png",
                openArchiveStream = {
                    throw AssertionError("Fallback stream should not be opened for seekable file:// URI")
                },
                archiveUri = cbzUri
            )
            assertNotNull(thumbUri)
            val thumbFile = File(Uri.parse(thumbUri!!).path!!)
            assertTrue(thumbFile.exists() && thumbFile.length() > 0L)

            // 3. OfflineDownloadManager downloads CBZ entries cleanly
            val mangaId = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "local_cbz_series",
                    title = "Local CBZ Series",
                    inLibrary = true
                )
            )
            val chId = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = mangaId,
                    sourceChapterKey = "ch_1",
                    chapterNumber = 1.0,
                    title = "Chapter 1",
                    sourceUri = cbzUri.toString(),
                    sourceFormat = ChapterSourceFormat.CBZ,
                    pageCount = 2
                )
            )
            val enqueue = container.offlineDownloadManager.enqueueChapterDownload(mangaId, chId)
            assertTrue(enqueue is AppResult.Success)

            val completedDownload = waitUntilDownloadCompleted(container, chId)
            assertEquals(DownloadStatus.COMPLETED, completedDownload.status)

            val offlinePages = container.chapterPageLoader.resolveCompletedOfflinePages(chId)
            assertNotNull(offlinePages)
            assertEquals(2, offlinePages!!.size)
            val downloadedPage1File = File(Uri.parse((offlinePages[0] as ReaderPageSource.DirectUri).uri).path!!)
            assertArrayEquals(page1, downloadedPage1File.readBytes())
        } finally {
            container.database.close()
        }
    }

    @Test
    fun imageCacheManagerAndOfflineDownloadManager_reportAndClearImageCache() = runBlocking {
        val container = createIsolatedContainer("image_cache")
        try {
            val cacheDir = container.imageCacheManager.cacheDir
            cacheDir.mkdirs()
            val entry1 = File(cacheDir, "journal.bin").apply { writeBytes(ByteArray(1024) { 1 }) }
            val entry2 = File(cacheDir, "sub/cached_page.0").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(2048) { 2 })
            }
            assertTrue(entry1.exists() && entry2.exists())

            val usageBefore = container.offlineDownloadManager.observeStorageUsage().first()
            assertEquals(3072L, usageBefore.imageCacheBytes)
            assertTrue(usageBefore.totalManagedBytes >= 3072L)

            val cleared = container.offlineDownloadManager.clearImageCache()
            assertTrue(cleared is AppResult.Success)
            assertEquals(3072L, (cleared as AppResult.Success).data)

            val usageAfter = container.offlineDownloadManager.getStorageUsage()
            assertEquals(0L, usageAfter.imageCacheBytes)
            assertEquals(0L, container.imageCacheManager.getDiskCacheSizeBytes())
        } finally {
            container.database.close()
        }
    }

    @Test
    fun userPreferencesAndBackupRestore_persistNormalizeAndHandleLegacyJson() = runBlocking {
        val dispatchers = DefaultDispatcherProvider()
        val prefsFile = File(tempDir, "user_preferences.json")
        val repo1 = PersistentUserPreferencesRepository(prefsFile, dispatchers)

        val custom = ReaderPreferences(
            defaultMode = ReaderMode.DOUBLE_PAGE,
            readingDirection = ReadingDirection.LEFT_TO_RIGHT,
            background = ReaderBackground.PURE_BLACK,
            scaleType = ReaderScaleType.FIT_HEIGHT,
            fullscreenByDefault = true,
            keepScreenOn = false,
            screenDimLevel = 1.5f, // clamped to 0.75f
            volumeKeysNavigation = true,
            preloadPages = 99, // clamped to MAX_PRELOAD_PAGES (4)
            webtoonGapless = true,
            doublePageCoverOffset = false
        )
        repo1.setReaderPreferences(custom)
        repo1.setThemeMode(ThemeMode.LIGHT)

        // Cold restart re-load verifies persistence + clamping
        val repo2 = PersistentUserPreferencesRepository(prefsFile, dispatchers)
        assertEquals(ThemeMode.LIGHT, repo2.themeMode.value)
        val reloaded = repo2.readerPreferences.value
        assertEquals(ReaderMode.DOUBLE_PAGE, reloaded.defaultMode)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, reloaded.readingDirection)
        assertEquals(ReaderBackground.PURE_BLACK, reloaded.background)
        assertEquals(ReaderScaleType.FIT_HEIGHT, reloaded.scaleType)
        assertTrue(reloaded.fullscreenByDefault)
        assertEquals(false, reloaded.keepScreenOn)
        assertEquals(ReaderPreferences.MAX_DIM_LEVEL, reloaded.screenDimLevel, 0.001f)
        assertTrue(reloaded.volumeKeysNavigation)
        assertEquals(ReaderPreferences.MAX_PRELOAD_PAGES, reloaded.preloadPages)
        assertTrue(reloaded.webtoonGapless)
        assertEquals(false, reloaded.doublePageCoverOffset)

        // Legacy JSON missing new Phase 13 fields loads safely with defaults
        val legacyFile = File(tempDir, "legacy_prefs.json").apply {
            writeText(
                """{"themeMode":"DARK","defaultMode":"SINGLE_PAGE","readingDirection":"RIGHT_TO_LEFT","background":"WARM_PAPER","scaleType":"FIT_WIDTH"}"""
            )
        }
        val legacyRepo = PersistentUserPreferencesRepository(legacyFile, dispatchers)
        val legacyLoaded = legacyRepo.readerPreferences.value
        assertEquals(ReaderMode.SINGLE_PAGE, legacyLoaded.defaultMode)
        assertEquals(ReaderBackground.WARM_PAPER, legacyLoaded.background)
        assertEquals(ReaderScaleType.FIT_WIDTH, legacyLoaded.scaleType)
        assertEquals(false, legacyLoaded.fullscreenByDefault)
        assertEquals(true, legacyLoaded.keepScreenOn)
        assertEquals(0f, legacyLoaded.screenDimLevel, 0.001f)
        assertEquals(false, legacyLoaded.volumeKeysNavigation)
        assertEquals(ReaderPreferences.DEFAULT_PRELOAD_PAGES, legacyLoaded.preloadPages)
        assertEquals(false, legacyLoaded.webtoonGapless)
        assertEquals(true, legacyLoaded.doublePageCoverOffset)

        // Backup export -> reset -> restore round-trip
        val container = createIsolatedContainer("backup_roundtrip", prefsFileOverride = prefsFile)
        try {
            val exportRes = container.backupRestoreRepository.exportBackupJson()
            assertTrue(exportRes is AppResult.Success)
            val backupJson = (exportRes as AppResult.Success).data

            container.themePreferencesRepository.setReaderPreferences(ReaderPreferences())
            container.themePreferencesRepository.setThemeMode(ThemeMode.DARK)

            val importRes = container.backupRestoreRepository.importBackupJson(
                rawJson = backupJson,
                mergeStrategy = BackupMergeStrategy.NON_DESTRUCTIVE_MERGE
            )
            assertTrue(importRes is AppResult.Success)
            val restoredPrefs = container.themePreferencesRepository.readerPreferences.value
            assertEquals(ReaderScaleType.FIT_HEIGHT, restoredPrefs.scaleType)
            assertTrue(restoredPrefs.fullscreenByDefault)
            assertEquals(false, restoredPrefs.keepScreenOn)
            assertEquals(ReaderPreferences.MAX_DIM_LEVEL, restoredPrefs.screenDimLevel, 0.001f)
            assertTrue(restoredPrefs.volumeKeysNavigation)
            assertEquals(ReaderPreferences.MAX_PRELOAD_PAGES, restoredPrefs.preloadPages)
            assertTrue(restoredPrefs.webtoonGapless)
            assertEquals(false, restoredPrefs.doublePageCoverOffset)
        } finally {
            container.database.close()
        }
    }

    @Test
    fun spreadSlotHelperAndReaderViewModel_buildCoverOffsetAndChapterSummaries() = runBlocking {
        // Cover offset = true: [1], [2,3], [4,5]
        val offsetSlots = buildSpreadSlots(totalPages = 5, coverOffset = true)
        assertEquals(3, offsetSlots.size)
        assertEquals(1 to null, offsetSlots[0].primaryPage to offsetSlots[0].secondaryPage)
        assertEquals(2 to 3, offsetSlots[1].primaryPage to offsetSlots[1].secondaryPage)
        assertEquals(4 to 5, offsetSlots[2].primaryPage to offsetSlots[2].secondaryPage)
        assertEquals(0, spreadSlotIndexForPage(offsetSlots, 1))
        assertEquals(1, spreadSlotIndexForPage(offsetSlots, 2))
        assertEquals(1, spreadSlotIndexForPage(offsetSlots, 3))
        assertEquals(2, spreadSlotIndexForPage(offsetSlots, 5))

        // Cover offset = false: [1,2], [3,4], [5]
        val pairedSlots = buildSpreadSlots(totalPages = 5, coverOffset = false)
        assertEquals(3, pairedSlots.size)
        assertEquals(1 to 2, pairedSlots[0].primaryPage to pairedSlots[0].secondaryPage)
        assertEquals(3 to 4, pairedSlots[1].primaryPage to pairedSlots[1].secondaryPage)
        assertEquals(5 to null, pairedSlots[2].primaryPage to pairedSlots[2].secondaryPage)
        assertEquals(0, spreadSlotIndexForPage(pairedSlots, 2))
        assertEquals(2, spreadSlotIndexForPage(pairedSlots, 5))

        val container = createIsolatedContainer("reader_vm")
        try {
            val cbzFile = File(tempDir, "vm_chapter.cbz")
            writeZipArchive(
                dest = cbzFile,
                entries = listOf(ZipSpec("p1.png", createMinimalPngBytes(), ZipEntry.STORED))
            )
            val mangaId = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "vm_series",
                    title = "VM Series",
                    inLibrary = true
                )
            )
            val ch1Id = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = mangaId,
                    sourceChapterKey = "vm_ch1",
                    chapterNumber = 1.0,
                    title = "First",
                    sourceUri = Uri.fromFile(cbzFile).toString(),
                    sourceFormat = ChapterSourceFormat.CBZ,
                    pageCount = 1
                )
            )
            val ch2Id = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = mangaId,
                    sourceChapterKey = "vm_ch2",
                    chapterNumber = 2.0,
                    title = "Second",
                    sourceUri = Uri.fromFile(cbzFile).toString(),
                    sourceFormat = ChapterSourceFormat.CBZ,
                    pageCount = 1
                )
            )
            container.downloadRepository.enqueueDownload(mangaId = mangaId, chapterId = ch1Id, totalPages = 1)
            container.downloadRepository.updateDownloadProgress(
                chapterId = ch1Id,
                status = DownloadStatus.COMPLETED,
                downloadedPages = 1,
                totalPages = 1,
                destinationUri = tempDir.absolutePath
            )
            container.readingProgressRepository.recordProgress(
                mangaId = mangaId,
                chapterId = ch2Id,
                currentPage = 1,
                totalPages = 1,
                scrollOffset = 0
            )

            val vm = ReaderViewModel(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                readingProgressRepository = container.readingProgressRepository,
                chapterPageLoader = container.chapterPageLoader,
                sourceEngine = container.sourceEngine,
                downloadRepository = container.downloadRepository,
                dispatchers = container.dispatchers
            )
            val state = vm.observeSession(mangaId, ch1Id).first { it !is UiLoadState.Loading }
            assertTrue(state is UiLoadState.Success)
            val session = (state as UiLoadState.Success).data
            assertEquals("Ch. 1", session.chapterNumberLabel)
            assertEquals(2, session.chapters.size)

            val sum1 = session.chapters.first { it.id == ch1Id }
            val sum2 = session.chapters.first { it.id == ch2Id }
            assertTrue(sum1.isCurrent)
            assertTrue(sum1.isDownloadedOffline)
            assertEquals(false, sum2.isCurrent)
            assertEquals(1, sum2.currentPage)
        } finally {
            container.database.close()
        }
    }

    private suspend fun waitUntilDownloadCompleted(
        container: DefaultAppContainer,
        chapterId: Long
    ): com.mangaflow.app.domain.model.DownloadItem {
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            val item = container.downloadRepository.observeAllDownloads().first()
                .firstOrNull { it.chapterId == chapterId }
            if (item != null && item.status == DownloadStatus.COMPLETED) {
                return item
            }
            kotlinx.coroutines.delay(25L)
        }
        error("Timed out waiting for download completion of chapter $chapterId")
    }

    private fun createIsolatedContainer(
        name: String,
        prefsFileOverride: File? = null
    ): DefaultAppContainer {
        val root = File(tempDir, name).apply { mkdirs() }
        return DefaultAppContainer(
            context = context,
            dispatcherProvider = DefaultDispatcherProvider(),
            searchHistoryFileOverride = File(root, "search_history.json"),
            preferencesFileOverride = prefsFileOverride ?: File(root, "prefs.json"),
            downloadsRootOverride = File(root, "downloads"),
            thumbnailsRootOverride = File(root, "thumbnails"),
            credentialsFileOverride = File(root, "creds.json"),
            imageCacheDirOverride = File(root, "image_cache"),
            databaseProvider = { ctx ->
                Room.inMemoryDatabaseBuilder(ctx, MangaFlowDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            }
        )
    }
}

@RunWith(RobolectricTestRunner::class)
class Phase13ReaderUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun readerScreen_settingsSheetDimmerAndChapterList_interactAndUpdatePreferences() {
        var latestPrefs by mutableStateOf(ReaderPreferences())
        var navigatedChapterId: Long? = null

        val session = ReaderSessionModel(
            mangaId = 10L,
            chapterId = 101L,
            mangaTitle = "Crimson Blade",
            chapterTitle = "The First Oath",
            totalPages = 6,
            initialPage = 1,
            chapterNumberLabel = "Ch. 1",
            chapters = listOf(
                ReaderChapterSummary(
                    id = 101L,
                    chapterNumberLabel = "Ch. 1",
                    title = "The First Oath",
                    currentPage = 1,
                    totalPages = 6,
                    isCurrent = true,
                    isDownloadedOffline = true
                ),
                ReaderChapterSummary(
                    id = 102L,
                    chapterNumberLabel = "Ch. 2",
                    title = "Silent Forest",
                    currentPage = 0,
                    totalPages = 8,
                    isCurrent = false,
                    isDownloadedOffline = false
                )
            )
        )

        composeTestRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 10L,
                    chapterId = 101L,
                    onNavigateBack = {},
                    readerPreferences = latestPrefs,
                    onUpdateReaderPreferences = { latestPrefs = it },
                    loadState = UiLoadState.Success(session),
                    onNavigateToChapter = { navigatedChapterId = it }
                )
            }
        }

        // Initially no dimmer overlay when screenDimLevel == 0f
        assertTrue(
            composeTestRule.onAllNodesWithTag("reader_dim_overlay").fetchSemanticsNodes().isEmpty()
        )

        // Open Settings Bottom Sheet & update multiple reader preferences
        composeTestRule.onNodeWithTag("reader_settings_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_settings_sheet").assertIsDisplayed()

        composeTestRule.onNodeWithTag("reader_sheet_mode_${ReaderMode.DOUBLE_PAGE.name.lowercase()}")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithTag("reader_sheet_scale_${ReaderScaleType.FIT_HEIGHT.name.lowercase()}")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithTag("reader_sheet_preload_increase")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithTag("reader_sheet_volume_keys_switch")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.onNodeWithTag("reader_sheet_fullscreen_default_switch")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)

        composeTestRule.waitForIdle()
        assertEquals(ReaderMode.DOUBLE_PAGE, latestPrefs.defaultMode)
        assertEquals(ReaderScaleType.FIT_HEIGHT, latestPrefs.scaleType)
        assertEquals(3, latestPrefs.preloadPages)
        assertTrue(latestPrefs.volumeKeysNavigation)
        assertTrue(latestPrefs.fullscreenByDefault)

        // Dismiss settings ModalBottomSheet before verifying dimmer & opening chapter list
        androidx.test.espresso.Espresso.pressBack()
        composeTestRule.waitForIdle()

        // Setting non-zero screenDimLevel renders reader_dim_overlay
        latestPrefs = latestPrefs.copy(screenDimLevel = 0.45f)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_dim_overlay").assertIsDisplayed()

        // Open Quick Chapter List Sheet, check offline icon, navigate to Chapter 2
        composeTestRule.onNodeWithTag("reader_chapters_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_chapter_list_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Offline").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reader_chapter_item_102")
            .performSemanticsAction(SemanticsActions.OnClick)

        composeTestRule.waitForIdle()
        assertEquals(102L, navigatedChapterId)
    }

    @Test
    fun readerScreen_doublePageMode_respectsCoverOffsetPairing() {
        var prefs by mutableStateOf(
            ReaderPreferences(
                defaultMode = ReaderMode.DOUBLE_PAGE,
                doublePageCoverOffset = true
            )
        )
        val session = ReaderSessionModel(
            mangaId = 20L,
            chapterId = 201L,
            mangaTitle = "Double Spread Saga",
            chapterTitle = "Cover Pairing",
            totalPages = 4,
            initialPage = 1,
            chapterNumberLabel = "Ch. 1"
        )

        composeTestRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 20L,
                    chapterId = 201L,
                    onNavigateBack = {},
                    readerPreferences = prefs,
                    onUpdateReaderPreferences = { prefs = it },
                    loadState = UiLoadState.Success(session)
                )
            }
        }

        // Cover offset enabled -> slot 0 renders solo cover ("Cover • RTL" + PAGE 1); PAGE 2 is offscreen
        composeTestRule.onNodeWithText("Cover • RTL").assertIsDisplayed()
        composeTestRule.onNodeWithText("PAGE 1").assertIsDisplayed()
        composeTestRule.onNodeWithText("PAGE 2").assertIsNotDisplayed()

        // Disable cover offset -> slot 0 pairs PAGE 1 & PAGE 2 side-by-side
        prefs = prefs.copy(doublePageCoverOffset = false)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PAGE 1").assertIsDisplayed()
        composeTestRule.onNodeWithText("PAGE 2").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun readerScreen_volumeKeysNavigation_turnsPagesOnlyWhenEnabled() {
        var prefs by mutableStateOf(
            ReaderPreferences(
                defaultMode = ReaderMode.SINGLE_PAGE,
                readingDirection = ReadingDirection.LEFT_TO_RIGHT,
                volumeKeysNavigation = true
            )
        )
        val session = ReaderSessionModel(
            mangaId = 30L,
            chapterId = 301L,
            mangaTitle = "Key Binder",
            chapterTitle = "Page Keys",
            totalPages = 4,
            initialPage = 1,
            chapterNumberLabel = "Ch. 1"
        )

        composeTestRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 30L,
                    chapterId = 301L,
                    onNavigateBack = {},
                    readerPreferences = prefs,
                    onUpdateReaderPreferences = { prefs = it },
                    loadState = UiLoadState.Success(session)
                )
            }
        }

        composeTestRule.onNodeWithTag("reader_page_counter").assertTextContains("Page 1 / 4")

        composeTestRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.VolumeDown)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_page_counter").assertTextContains("Page 2 / 4")

        composeTestRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.VolumeUp)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_page_counter").assertTextContains("Page 1 / 4")
    }

    @Test
    fun settingsScreen_readerDefaultsAndClearImageCache_workCorrectly() {
        var prefs by mutableStateOf(ReaderPreferences())
        var clearedImageCacheClicked = false

        composeTestRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SettingsScreen(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    readerPreferences = prefs,
                    onUpdateReaderPreferences = { prefs = it },
                    settingsActionState = SettingsActionUiState(
                        storageUsage = StorageUsageSummary(
                            downloadedChaptersCount = 1,
                            downloadsBytes = 4096L,
                            thumbnailCacheBytes = 1024L,
                            imageCacheBytes = 8192L
                        )
                    ),
                    onClearImageCache = { clearedImageCacheClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("settings_scale_${ReaderScaleType.FIT_HEIGHT.name.lowercase()}")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("settings_preload_increase")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("settings_reader_keep_screen_on_switch")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("settings_reader_fullscreen_switch")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("settings_reader_volume_keys_switch")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("settings_reader_webtoon_gapless_switch")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("settings_reader_double_cover_switch")
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals(ReaderScaleType.FIT_HEIGHT, prefs.scaleType)
        assertEquals(3, prefs.preloadPages)
        assertEquals(false, prefs.keepScreenOn)
        assertTrue(prefs.fullscreenByDefault)
        assertTrue(prefs.volumeKeysNavigation)
        assertTrue(prefs.webtoonGapless)
        assertEquals(false, prefs.doublePageCoverOffset)

        composeTestRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_storage_card"))
        composeTestRule.onNodeWithTag("settings_clear_image_cache_button")
            .performScrollTo()
            .performClick()
        assertTrue(clearedImageCacheClicked)
    }
}

private data class ZipSpec(
    val name: String,
    val bytes: ByteArray,
    val method: Int
)

private fun writeZipArchive(dest: File, entries: List<ZipSpec>) {
    ZipOutputStream(FileOutputStream(dest)).use { zip ->
        entries.forEach { spec ->
            val entry = ZipEntry(spec.name).apply {
                method = spec.method
                if (spec.method == ZipEntry.STORED) {
                    val crc = CRC32().apply { update(spec.bytes) }
                    size = spec.bytes.size.toLong()
                    compressedSize = spec.bytes.size.toLong()
                    setCrc(crc.value)
                }
            }
            zip.putNextEntry(entry)
            zip.write(spec.bytes)
            zip.closeEntry()
        }
    }
}

private fun createMinimalPngBytes(
    width: Int = 16,
    height: Int = 24,
    fillByte: Byte = 0x5A
): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))

    val ihdr = ByteArrayOutputStream().also { baos ->
        DataOutputStream(baos).use { dos ->
            dos.writeInt(width)
            dos.writeInt(height)
            dos.writeByte(8) // bit depth
            dos.writeByte(2) // RGB truecolor
            dos.writeByte(0) // compression
            dos.writeByte(0) // filter
            dos.writeByte(0) // interlace
        }
    }.toByteArray()
    writePngChunk(out, "IHDR", ihdr)

    val rowBytes = 1 + width * 3
    val rawPixels = ByteArray(height * rowBytes)
    for (row in 0 until height) {
        val base = row * rowBytes
        rawPixels[base] = 0
        for (i in 1 until rowBytes) {
            rawPixels[base + i] = fillByte
        }
    }
    val deflater = Deflater()
    deflater.setInput(rawPixels)
    deflater.finish()
    val idatOut = ByteArrayOutputStream()
    val buf = ByteArray(1024)
    while (!deflater.finished()) {
        val count = deflater.deflate(buf)
        if (count > 0) idatOut.write(buf, 0, count)
    }
    deflater.end()
    writePngChunk(out, "IDAT", idatOut.toByteArray())
    writePngChunk(out, "IEND", ByteArray(0))
    return out.toByteArray()
}

private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
    val typeBytes = type.toByteArray(Charsets.US_ASCII)
    val crc = CRC32().apply {
        update(typeBytes)
        update(data)
    }
    DataOutputStream(out).use { dos ->
        dos.writeInt(data.size)
        dos.write(typeBytes)
        dos.write(data)
        dos.writeInt(crc.value.toInt())
    }
}

private object Phase13ArchiveProvider {
    const val SEEKABLE_AUTHORITY = "com.mangaflow.phase13.seekable"
    const val PIPE_AUTHORITY = "com.mangaflow.phase13.pipe"

    private val registry = mutableMapOf<String, File>()

    fun registerFile(name: String, file: File) {
        registry[name] = file
    }

    fun getFile(uri: Uri): File? {
        val segment = uri.lastPathSegment ?: return null
        return registry[segment]
    }

    fun clearRegistered() {
        registry.clear()
    }
}

abstract class BasePhase13ArchiveProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val file = Phase13ArchiveProvider.getFile(uri) ?: return null
        val cols = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply {
            addRow(arrayOf(file.name, file.length()))
        }
    }

    override fun getType(uri: Uri): String = "application/vnd.comicbook+zip"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

class Phase13SeekableProvider : BasePhase13ArchiveProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val file = Phase13ArchiveProvider.getFile(uri) ?: return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
