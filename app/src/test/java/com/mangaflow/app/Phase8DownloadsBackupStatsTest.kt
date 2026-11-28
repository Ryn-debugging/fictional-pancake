package com.mangaflow.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.backup.DefaultBackupRestoreRepository
import com.mangaflow.app.data.backup.PersistentUserPreferencesRepository
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.repository.FileSearchHistoryRepository
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.backup.BackupMergeStrategy
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.presentation.downloads.DownloadsScreen
import com.mangaflow.app.presentation.downloads.DownloadsViewModel
import com.mangaflow.app.presentation.reader.ReaderViewModel
import com.mangaflow.app.presentation.settings.SettingsScreen
import com.mangaflow.app.presentation.settings.SettingsViewModel
import com.mangaflow.app.presentation.statistics.StatisticsScreen
import com.mangaflow.app.presentation.statistics.StatisticsViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase8DownloadsBackupStatsUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider
    private lateinit var fakeTransport: BinaryScriptedHttpTransport
    private lateinit var downloadsDir: File
    private lateinit var thumbnailsDir: File
    private lateinit var prefsFile: File
    private lateinit var historyFile: File
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dispatcher = mainDispatcherRule.testDispatcher
        testDispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        fakeTransport = BinaryScriptedHttpTransport()
        downloadsDir = File(tempFolder.root, "downloads")
        thumbnailsDir = File(tempFolder.root, "thumbnails")
        prefsFile = File(tempFolder.root, "prefs.json")
        historyFile = File(tempFolder.root, "search_history.json")
        container = createContainer(
            dbName = null,
            transport = fakeTransport
        )
    }

    @After
    fun tearDown() {
        (container.offlineDownloadManager as? DefaultOfflineDownloadManager)?.shutdown()
        container.database.close()
    }

    private fun createContainer(
        dbName: String?,
        transport: SourceHttpTransport,
        dispatchers: DispatcherProvider = testDispatchers
    ): DefaultAppContainer = DefaultAppContainer(
        context = context,
        dispatcherProvider = dispatchers,
        httpTransportOverride = transport,
        searchHistoryFileOverride = historyFile,
        preferencesFileOverride = prefsFile,
        downloadsRootOverride = downloadsDir,
        thumbnailsRootOverride = thumbnailsDir,
        databaseProvider = { ctx ->
            if (dbName == null) {
                MangaFlowDatabase.buildInMemory(ctx)
            } else {
                Room.databaseBuilder(ctx.applicationContext, MangaFlowDatabase::class.java, dbName)
                    .allowMainThreadQueries()
                    .build()
            }
        }
    )

    @Test
    fun `download persistence lifecycle completes to disk, survives DB and manager re-instantiation, and supports pause resume and cancel`() = runBlocking {
        val realDispatchers = com.mangaflow.app.core.common.DefaultDispatcherProvider()
        val dbFile = File(tempFolder.root, "download_persist.db")
        val persisted1 = createContainer(
            dbName = dbFile.absolutePath,
            transport = fakeTransport,
            dispatchers = realDispatchers
        )

        val baseUrl = "https://cdn-catalog.example.org"
        val sourceId = "REMOTE_DL_SOURCE"
        registerRemoteSeries(
            targetContainer = persisted1,
            transport = fakeTransport,
            sourceId = sourceId,
            baseUrl = baseUrl,
            mangaKey = "cloud-hero",
            chapterKey = "ch-1",
            pageCount = 4
        )

        val cached = (persisted1.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceId,
            sourceMangaKey = "cloud-hero",
            addToLibrary = true
        ) as AppResult.Success).data
        val chapterId = cached.chapterIds.single()

        // Pause after page 2 arrives
        val page2Downloaded = CompletableDeferred<Unit>()
        val releasePage3 = CompletableDeferred<Unit>()
        fakeTransport.registerBinary("$baseUrl/img/ch-1/page_2.png") {
            samplePngBytes(Color.GREEN).also {
                page2Downloaded.complete(Unit)
            }
        }
        fakeTransport.registerBinary("$baseUrl/img/ch-1/page_3.png") {
            releasePage3.await()
            samplePngBytes(Color.BLUE)
        }

        val enqueueRes = persisted1.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, chapterId)
        assertTrue(enqueueRes is AppResult.Success)
        withTimeout(5_000) { page2Downloaded.await() }

        // Allow page 2 file write to settle before pausing
        withTimeout(5_000) {
            persisted1.downloadRepository.observeAllDownloads().first { list ->
                list.firstOrNull { it.chapterId == chapterId }?.downloadedPages == 2
            }
        }

        val pausedRes = persisted1.offlineDownloadManager.pauseDownload(chapterId)
        assertTrue(pausedRes is AppResult.Success)
        assertEquals(DownloadStatus.PAUSED, (pausedRes as AppResult.Success).data?.status)

        val page1CallsBeforeResume = fakeTransport.binaryCallCount("$baseUrl/img/ch-1/page_1.png")
        val page2CallsBeforeResume = fakeTransport.binaryCallCount("$baseUrl/img/ch-1/page_2.png")

        // Resume download: page 1 and 2 must NOT be re-downloaded
        releasePage3.complete(Unit)
        val resumeRes = persisted1.offlineDownloadManager.resumeDownload(chapterId)
        assertTrue(resumeRes is AppResult.Success)

        val completed = withTimeout(5_000) {
            persisted1.downloadRepository.observeAllDownloads().first { list ->
                list.firstOrNull { it.chapterId == chapterId }?.status == DownloadStatus.COMPLETED
            }
        }.first { it.chapterId == chapterId }

        assertEquals(4, completed.downloadedPages)
        assertEquals(4, completed.totalPages)
        assertNotNull(completed.destinationUri)
        assertEquals(page1CallsBeforeResume, fakeTransport.binaryCallCount("$baseUrl/img/ch-1/page_1.png"))
        assertEquals(page2CallsBeforeResume, fakeTransport.binaryCallCount("$baseUrl/img/ch-1/page_2.png"))

        val chapterDir = DefaultOfflineDownloadManager.uriToFile(completed.destinationUri!!)!!
        assertEquals(4, DefaultOfflineDownloadManager.listValidPageFiles(chapterDir).size)

        // Close DB and manager, then re-instantiate simulating cold app restart
        (persisted1.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
        persisted1.database.close()

        val persisted2 = createContainer(
            dbName = dbFile.absolutePath,
            transport = fakeTransport,
            dispatchers = realDispatchers
        )
        try {
            val reloadedDownload = persisted2.downloadRepository.getDownloadForChapter(chapterId)
            assertNotNull(reloadedDownload)
            assertEquals(DownloadStatus.COMPLETED, reloadedDownload?.status)
            assertEquals(4, reloadedDownload?.downloadedPages)

            val storage = persisted2.offlineDownloadManager.getStorageUsage()
            assertEquals(1, storage.downloadedChaptersCount)
            assertTrue(storage.downloadsBytes > 0L)

            // Test cancelDownload cleanup on a second chapter (re-register connector on persisted2)
            persisted2.sourceEngine.registerConnector(
                AuthorizedJsonSourceConnector(
                    metadata = SourceMetadata(
                        sourceId = sourceId,
                        name = "Test Remote Catalog",
                        kind = SourceKind.AUTHORIZED_REMOTE,
                        baseUrl = baseUrl
                    ),
                    httpTransport = fakeTransport
                )
            )
            val ch2Id = persisted2.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = cached.mangaId,
                    sourceChapterKey = "ch-2",
                    chapterNumber = 2.0,
                    title = "Chapter 2",
                    sourceUri = "$baseUrl/chapters/ch-2",
                    sourceFormat = ChapterSourceFormat.REMOTE,
                    pageCount = 2
                )
            )
            val blockCh2 = CompletableDeferred<Unit>()
            fakeTransport.register("$baseUrl/chapters/ch-2/pages") {
                SourceHttpResponse(
                    200,
                    """{"pages":[{"index":0,"url":"$baseUrl/img/ch-2/page_1.png"},{"index":1,"url":"$baseUrl/img/ch-2/page_2.png"}]}"""
                )
            }
            fakeTransport.registerBinary("$baseUrl/img/ch-2/page_1.png") {
                samplePngBytes(Color.CYAN)
            }
            fakeTransport.registerBinary("$baseUrl/img/ch-2/page_2.png") {
                blockCh2.await()
                samplePngBytes(Color.YELLOW)
            }

            persisted2.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, ch2Id)
            withTimeout(5_000) {
                persisted2.downloadRepository.observeAllDownloads().first { list ->
                    list.firstOrNull { it.chapterId == ch2Id }?.downloadedPages == 1
                }
            }
            persisted2.offlineDownloadManager.cancelDownload(ch2Id)
            val ch2Dir = File(File(downloadsDir, "manga_${cached.mangaId}"), "chapter_$ch2Id")
            assertFalse("Canceled chapter directory should be cleaned up", ch2Dir.exists())
            assertEquals(DownloadStatus.CANCELED, persisted2.downloadRepository.getDownloadForChapter(ch2Id)?.status)
        } finally {
            (persisted2.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            persisted2.database.close()
        }
    }

    @Test
    fun `failed download records error message and retryDownload recovers cleanly to COMPLETED`() = runTest {
        val baseUrl = "https://retry.example.org"
        val sourceId = "RETRY_SOURCE"
        registerRemoteSeries(
            targetContainer = container,
            transport = fakeTransport,
            sourceId = sourceId,
            baseUrl = baseUrl,
            mangaKey = "retry-series",
            chapterKey = "retry-ch-1",
            pageCount = 3
        )
        val cached = (container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceId,
            sourceMangaKey = "retry-series",
            addToLibrary = true
        ) as AppResult.Success).data
        val chapterId = cached.chapterIds.single()

        // Make page 2 fail with IOException
        fakeTransport.registerBinary("$baseUrl/img/retry-ch-1/page_2.png") {
            throw IOException("Connection reset during page 2")
        }

        container.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, chapterId)
        val failedItem = container.downloadRepository.observeAllDownloads().first { list ->
            list.firstOrNull { it.chapterId == chapterId }?.status == DownloadStatus.FAILED
        }.first { it.chapterId == chapterId }

        assertEquals(DownloadStatus.FAILED, failedItem.status)
        assertTrue(failedItem.errorMessage?.contains("Connection reset") == true)
        assertEquals(1, failedItem.downloadedPages)

        // Fix transport and retry -> transitions cleanly to COMPLETED
        fakeTransport.registerBinary("$baseUrl/img/retry-ch-1/page_2.png") {
            samplePngBytes(Color.MAGENTA)
        }
        val retryRes = container.offlineDownloadManager.retryDownload(chapterId)
        assertTrue(retryRes is AppResult.Success)

        val completed = container.downloadRepository.observeAllDownloads().first { list ->
            list.firstOrNull { it.chapterId == chapterId }?.status == DownloadStatus.COMPLETED
        }.first { it.chapterId == chapterId }
        assertEquals(3, completed.downloadedPages)
        assertNull(completed.errorMessage)
    }

    @Test
    fun `duplicate download prevention skips redundant downloads for QUEUED DOWNLOADING and COMPLETED chapters`() = runBlocking {
        val dupContainer = createContainer(
            dbName = null,
            transport = fakeTransport,
            dispatchers = com.mangaflow.app.core.common.DefaultDispatcherProvider()
        )
        try {
            val baseUrl = "https://dup.example.org"
            val sourceId = "DUP_SOURCE"
            registerRemoteSeries(
                targetContainer = dupContainer,
                transport = fakeTransport,
                sourceId = sourceId,
                baseUrl = baseUrl,
                mangaKey = "dup-series",
                chapterKey = "dup-ch-1",
                pageCount = 2
            )
            val cached = (dupContainer.sourceEngine.fetchAndCacheMangaDetails(
                sourceId = sourceId,
                sourceMangaKey = "dup-series",
                addToLibrary = true
            ) as AppResult.Success).data
            val chapterId = cached.chapterIds.single()

            val holdPage1 = CompletableDeferred<Unit>()
            val startedPage1 = CompletableDeferred<Unit>()
            fakeTransport.registerBinary("$baseUrl/img/dup-ch-1/page_1.png") {
                startedPage1.complete(Unit)
                holdPage1.await()
                samplePngBytes(Color.RED)
            }

            val firstEnqueue = dupContainer.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, chapterId)
            assertTrue(firstEnqueue is AppResult.Success)
            withTimeout(5_000) { startedPage1.await() }

            // Enqueue again while DOWNLOADING -> returns existing without spawning duplicate job
            val secondEnqueue = dupContainer.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, chapterId)
            assertTrue(secondEnqueue is AppResult.Success)
            assertEquals(
                (firstEnqueue as AppResult.Success).data.id,
                (secondEnqueue as AppResult.Success).data.id
            )

            holdPage1.complete(Unit)
            withTimeout(5_000) {
                dupContainer.downloadRepository.observeAllDownloads().first { list ->
                    list.firstOrNull { it.chapterId == chapterId }?.status == DownloadStatus.COMPLETED
                }
            }

            val callsAfterComplete = fakeTransport.binaryCallCount("$baseUrl/img/dup-ch-1/page_1.png")
            assertEquals(1, callsAfterComplete)

            // Enqueue again while COMPLETED -> returns COMPLETED without any extra network calls
            val thirdEnqueue = dupContainer.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, chapterId)
            assertTrue(thirdEnqueue is AppResult.Success)
            assertEquals(DownloadStatus.COMPLETED, (thirdEnqueue as AppResult.Success).data.status)
            assertEquals(callsAfterComplete, fakeTransport.binaryCallCount("$baseUrl/img/dup-ch-1/page_1.png"))
            assertEquals(1, dupContainer.downloadRepository.observeAllDownloads().first().size)
        } finally {
            (dupContainer.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            dupContainer.database.close()
        }
    }

    @Test
    fun `offline reader loads downloaded remote chapter pages when network transport throws IOException`() = runTest {
        val baseUrl = "https://offline-reader.example.org"
        val sourceId = "OFFLINE_SOURCE"
        registerRemoteSeries(
            targetContainer = container,
            transport = fakeTransport,
            sourceId = sourceId,
            baseUrl = baseUrl,
            mangaKey = "offline-series",
            chapterKey = "off-ch-1",
            pageCount = 3
        )
        val cached = (container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceId,
            sourceMangaKey = "offline-series",
            addToLibrary = true
        ) as AppResult.Success).data
        val chapterId = cached.chapterIds.single()

        container.offlineDownloadManager.enqueueChapterDownload(cached.mangaId, chapterId)
        container.downloadRepository.observeAllDownloads().first { list ->
            list.firstOrNull { it.chapterId == chapterId }?.status == DownloadStatus.COMPLETED
        }

        // Simulate offline mode: remote API now throws IOException for everything
        fakeTransport.forceNetworkOffline = true

        val readerVm = ReaderViewModel(
            mangaRepository = container.mangaRepository,
            chapterRepository = container.chapterRepository,
            readingProgressRepository = container.readingProgressRepository,
            chapterPageLoader = container.chapterPageLoader,
            sourceEngine = container.sourceEngine,
            downloadRepository = container.downloadRepository
        )
        val session = readerVm.observeSession(cached.mangaId, chapterId)
            .first { it != null } as UiLoadState.Success

        assertEquals(3, session.data.totalPages)
        assertEquals(3, session.data.pages.size)
        session.data.pages.forEachIndexed { idx, source ->
            val direct = source as ReaderPageSource.DirectUri
            assertTrue("Expected file:// URI, got ${direct.uri}", direct.uri.startsWith("file://"))
            val file = DefaultOfflineDownloadManager.uriToFile(direct.uri)!!
            assertTrue(file.exists() && file.length() > 0L)
            assertTrue(file.name.contains(String.format("%04d", idx + 1)))
        }
    }

    @Test
    fun `backup export and NON_DESTRUCTIVE_MERGE restore preserves all backup data AND existing DB records`() = runTest {
        // Populate first DB with manga, chapters, custom categories, favorites, reading statuses, progress, search history, preferences
        val catSciFi = container.categoryRepository.createCategory("Sci-Fi")
        val catMech = container.categoryRepository.createCategory("Mecha")

        val mangaA = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "backup-manga-a",
                title = "Chronicle Orbit",
                author = "Rei Sato",
                description = "Space colony chronicle",
                readingStatus = ReadingStatus.READING,
                isFavorite = true,
                inLibrary = true,
                timestampMillis = 100_000L
            )
        )
        container.categoryRepository.setCategoriesForManga(mangaA, setOf(catSciFi, catMech))
        val chA1 = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = mangaA,
                sourceChapterKey = "a-ch-1",
                chapterNumber = 1.0,
                title = "Chapter 1",
                sourceUri = "file:///tmp/a1.cbz",
                pageCount = 20
            )
        )
        container.readingProgressRepository.recordProgress(
            mangaId = mangaA,
            chapterId = chA1,
            currentPage = 14,
            totalPages = 20,
            scrollOffset = 220,
            lastReadAt = 250_000L
        )
        container.searchHistoryRepository.recordQuery("Chronicle")
        container.themePreferencesRepository.setThemeMode(ThemeMode.LIGHT)
        container.themePreferencesRepository.setDefaultReaderMode(ReaderMode.DOUBLE_PAGE)
        container.themePreferencesRepository.setReadingDirection(ReadingDirection.LEFT_TO_RIGHT)
        container.themePreferencesRepository.setReaderBackground(ReaderBackground.WARM_PAPER)

        val exportedJson = (container.backupRestoreRepository.exportBackupJson() as AppResult.Success).data

        // Create a second independent DB & container containing its own existing manga
        val db2 = MangaFlowDatabase.buildInMemory(context)
        val prefs2File = File(tempFolder.root, "prefs2.json")
        val hist2File = File(tempFolder.root, "hist2.json")
        val prefs2 = PersistentUserPreferencesRepository(prefs2File, testDispatchers)
        val hist2 = FileSearchHistoryRepository(hist2File, testDispatchers)
        val mangaRepo2 = com.mangaflow.app.data.repository.RoomMangaRepository(
            db2.mangaDao(),
            db2.mangaSourceDao(),
            testDispatchers
        )
        val chapterRepo2 = com.mangaflow.app.data.repository.RoomChapterRepository(
            db2.chapterDao(),
            testDispatchers
        )
        val progressRepo2 = com.mangaflow.app.data.repository.RoomReadingProgressRepository(
            db2.readingProgressDao(),
            testDispatchers
        )
        val catRepo2 = com.mangaflow.app.data.repository.RoomCategoryRepository(
            db2.categoryDao(),
            testDispatchers
        )

        val existingLocalId = mangaRepo2.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "existing-db2-title",
                title = "Existing Local Treasure",
                author = "K. Hayashi",
                readingStatus = ReadingStatus.COMPLETED,
                isFavorite = true,
                inLibrary = true
            )
        )
        val existingChId = chapterRepo2.upsertChapter(
            ChapterUpsertRequest(
                mangaId = existingLocalId,
                sourceChapterKey = "existing-ch-1",
                chapterNumber = 1.0,
                title = "Existing Chapter",
                sourceUri = "file:///tmp/existing.cbz",
                pageCount = 12
            )
        )
        progressRepo2.recordProgress(
            mangaId = existingLocalId,
            chapterId = existingChId,
            currentPage = 12,
            totalPages = 12,
            lastReadAt = 300_000L
        )
        hist2.recordQuery("Existing Query")

        val backupRepo2 = DefaultBackupRestoreRepository(
            context = context,
            database = db2,
            searchHistoryRepository = hist2,
            themePreferencesRepository = prefs2,
            dispatchers = testDispatchers
        )

        try {
            val preview = (backupRepo2.inspectBackupJson(exportedJson) as AppResult.Success).data
            assertEquals(1, preview.mangaCount)
            assertEquals(1, preview.chapterCount)
            assertEquals(1, preview.progressRecordCount)

            val restoreRes = backupRepo2.importBackupJson(
                rawJson = exportedJson,
                mergeStrategy = BackupMergeStrategy.NON_DESTRUCTIVE_MERGE
            )
            assertTrue("Expected restore success, got $restoreRes", restoreRes is AppResult.Success)

            // Verify BOTH existing DB2 title AND restored backup title exist with full metadata
            val library = mangaRepo2.observeLibraryManga().first()
            assertEquals(2, library.size)
            assertTrue(library.any { it.title == "Existing Local Treasure" && it.isFavorite })

            val restoredManga = mangaRepo2.getMangaBySourceKey(
                MangaSource.LOCAL_SOURCE_ID,
                "backup-manga-a"
            )!!
            assertEquals("Chronicle Orbit", restoredManga.title)
            assertEquals(ReadingStatus.READING, restoredManga.status)
            assertTrue(restoredManga.isFavorite)
            assertEquals(setOf("Sci-Fi", "Mecha"), restoredManga.categories.toSet())

            val restoredCh = chapterRepo2.getChapterBySourceKey(restoredManga.id, "a-ch-1")!!
            val restoredProgress = progressRepo2.getProgressForChapter(restoredCh.id)!!
            assertEquals(14, restoredProgress.currentPage)
            assertEquals(20, restoredProgress.totalPages)
            assertEquals(220, restoredProgress.scrollOffset)

            // Preferences & search history merged/restored
            val prefsReloaded = PersistentUserPreferencesRepository(prefs2File, testDispatchers)
            assertEquals(ThemeMode.LIGHT, prefsReloaded.themeMode.value)
            assertEquals(ReaderMode.DOUBLE_PAGE, prefsReloaded.readerPreferences.value.defaultMode)
            assertEquals(ReadingDirection.LEFT_TO_RIGHT, prefsReloaded.readerPreferences.value.readingDirection)
            assertEquals(ReaderBackground.WARM_PAPER, prefsReloaded.readerPreferences.value.background)

            val queries2 = hist2.observeRecentQueries().first()
            assertTrue(queries2.contains("Chronicle"))
            assertTrue(queries2.contains("Existing Query"))
            assertEquals(2, catRepo2.observeCategories().first().size)
        } finally {
            db2.close()
        }
    }

    @Test
    fun `malformed JSON and incompatible schemaVersion are rejected cleanly without modifying Room`() = runTest {
        val existingId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "keep-safe",
                title = "Untouched Library Title"
            )
        )

        // 1. Malformed JSON
        val malformedRes = container.backupRestoreRepository.importBackupJson("{ not valid json !!!")
        assertTrue(malformedRes is AppResult.Error)

        // 2. Incompatible schemaVersion = 99
        val incompatibleJson = """
            {
              "schemaVersion": 99,
              "appName": "MangaFlow",
              "exportedAtMillis": 1700000000000,
              "sources": [],
              "categories": [],
              "manga": [],
              "readingProgress": [],
              "searchHistory": [],
              "themeMode": "LIGHT"
            }
        """.trimIndent()
        val incompatibleInspect = container.backupRestoreRepository.inspectBackupJson(incompatibleJson)
        assertTrue(incompatibleInspect is AppResult.Error)
        assertTrue((incompatibleInspect as AppResult.Error).message.contains("schemaVersion=99"))

        val incompatibleImport = container.backupRestoreRepository.importBackupJson(incompatibleJson)
        assertTrue(incompatibleImport is AppResult.Error)

        // Existing Room data and theme remain untouched
        val library = container.mangaRepository.observeLibraryManga().first()
        assertEquals(listOf(existingId), library.map { it.id })
        assertEquals("Untouched Library Title", library.single().title)
        assertEquals(ThemeMode.DARK, container.themePreferencesRepository.themeMode.value)
    }

    @Test
    fun `StatisticsViewModel accurately computes totals, status counts, source breakdown, and 7-day activity`() = runTest {
        val now = 1_700_000_000_000L
        val twoDaysAgo = now - (2L * 24L * 60L * 60L * 1000L)
        val twentyDaysAgo = now - (20L * 24L * 60L * 60L * 1000L)

        container.mangaSourceRepository.upsertSource(
            MangaSource(
                sourceId = "OPEN_COMICS",
                name = "Open Comics",
                kind = SourceKind.AUTHORIZED_REMOTE
            )
        )

        val m1 = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "stat-1",
                title = "Local Title 1",
                readingStatus = ReadingStatus.READING,
                isFavorite = true
            )
        )
        val m2 = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = "OPEN_COMICS",
                sourceMangaKey = "stat-2",
                title = "Remote Title 2",
                readingStatus = ReadingStatus.COMPLETED,
                isFavorite = false
            )
        )

        val ch1 = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(m1, "c1", 1.0, "Ch 1", "u://1", pageCount = 20)
        )
        container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(m1, "c2", 2.0, "Ch 2", "u://2", pageCount = 20)
        )
        val ch3 = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(m2, "c3", 1.0, "Ch 1", "u://3", pageCount = 15)
        )

        // Ch 1 read 2 days ago (10/20 pages), Ch 3 completed 20 days ago (15/15 pages)
        container.readingProgressRepository.recordProgress(
            mangaId = m1,
            chapterId = ch1,
            currentPage = 10,
            totalPages = 20,
            lastReadAt = twoDaysAgo
        )
        container.readingProgressRepository.recordProgress(
            mangaId = m2,
            chapterId = ch3,
            currentPage = 15,
            totalPages = 15,
            lastReadAt = twentyDaysAgo
        )

        val statsVm = StatisticsViewModel(
            mangaRepository = container.mangaRepository,
            readingProgressRepository = container.readingProgressRepository,
            offlineDownloadManager = container.offlineDownloadManager,
            clockMillisProvider = { now }
        )

        val state = statsVm.uiState.first {
            it is UiLoadState.Success && it.data.totalLibraryManga == 2 && it.data.totalPagesRead == 25
        } as UiLoadState.Success

        val s = state.data
        assertEquals(2, s.totalLibraryManga)
        assertEquals(3, s.totalChaptersInLibrary)
        assertEquals(1, s.totalChaptersCompleted)
        assertEquals(25, s.totalPagesRead)
        assertEquals(33, s.overallCompletionPercent)
        assertEquals(1, s.favoritesCount)
        assertEquals(1, s.statusCounts[ReadingStatus.READING])
        assertEquals(1, s.statusCounts[ReadingStatus.COMPLETED])
        assertEquals(0, s.statusCounts[ReadingStatus.ON_HOLD])
        assertEquals(1, s.sourceCountsMap[MangaSource.LOCAL_SOURCE_ID])
        assertEquals(1, s.sourceCountsMap["OPEN_COMICS"])
        assertEquals(1, s.recent7DaysChaptersRead)
        assertEquals(10, s.recent7DaysPagesRead)
        assertEquals(7, s.dailyActivity.size)
    }

    private suspend fun registerRemoteSeries(
        targetContainer: DefaultAppContainer,
        transport: BinaryScriptedHttpTransport,
        sourceId: String,
        baseUrl: String,
        mangaKey: String,
        chapterKey: String,
        pageCount: Int
    ) {
        targetContainer.sourceEngine.registerConnector(
            AuthorizedJsonSourceConnector(
                metadata = SourceMetadata(
                    sourceId = sourceId,
                    name = "Test Remote Catalog",
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    baseUrl = baseUrl
                ),
                httpTransport = transport
            )
        )
        targetContainer.sourceEngine.syncRegisteredSources()

        transport.register("$baseUrl/manga/$mangaKey") {
            SourceHttpResponse(
                200,
                """{"key":"$mangaKey","title":"Cloud Atlas $mangaKey","author":"A. Mori","genres":["Action"]}"""
            )
        }
        transport.register("$baseUrl/manga/$mangaKey/chapters") {
            SourceHttpResponse(
                200,
                """{"chapters":[{"key":"$chapterKey","chapter_number":1,"title":"Chapter 1","page_count":$pageCount,"content_url":"$baseUrl/chapters/$chapterKey"}]}"""
            )
        }
        val pagesJson = (1..pageCount).joinToString(",") { idx ->
            """{"index":${idx - 1},"url":"$baseUrl/img/$chapterKey/page_$idx.png"}"""
        }
        transport.register("$baseUrl/chapters/$chapterKey/pages") {
            SourceHttpResponse(200, """{"pages":[$pagesJson]}""")
        }
        for (idx in 1..pageCount) {
            transport.registerBinary("$baseUrl/img/$chapterKey/page_$idx.png") {
                samplePngBytes(Color.rgb(40 * idx, 80, 160))
            }
        }
    }

    private fun samplePngBytes(color: Int): ByteArray =
        ByteArrayOutputStream().also { out ->
            val bmp = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(color)
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            bmp.recycle()
        }.toByteArray()

    private class BinaryScriptedHttpTransport : SourceHttpTransport {
        private val textHandlers = ConcurrentHashMap<String, suspend () -> SourceHttpResponse>()
        private val binaryHandlers = ConcurrentHashMap<String, suspend () -> ByteArray>()
        private val binaryCounts = ConcurrentHashMap<String, AtomicInteger>()

        @Volatile
        var forceNetworkOffline: Boolean = false

        fun register(url: String, handler: suspend () -> SourceHttpResponse) {
            textHandlers[url] = handler
        }

        fun registerBinary(url: String, handler: suspend () -> ByteArray) {
            binaryHandlers[url] = handler
        }

        fun binaryCallCount(url: String): Int = binaryCounts[url]?.get() ?: 0

        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long
        ): SourceHttpResponse {
            if (forceNetworkOffline) {
                throw IOException("Offline mode simulated")
            }
            val handler = textHandlers[url] ?: return SourceHttpResponse(404, "Not Found: $url")
            return handler()
        }

        override suspend fun getBytes(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long
        ): ByteArray {
            if (forceNetworkOffline) {
                throw IOException("Offline mode simulated")
            }
            binaryCounts.computeIfAbsent(url) { AtomicInteger(0) }.incrementAndGet()
            val handler = binaryHandlers[url] ?: throw IOException("404 Not Found: $url")
            return handler()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase8UiNavigationAndScreensTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `navigates to StatisticsScreen from Home, DownloadsScreen from Settings, and triggers chapter download on DetailScreen`() {
        val app = composeRule.activity.application as MangaFlowApplication
        // Phase 12 gates downloads behind the notification permission (Android 13+).
        org.robolectric.Shadows.shadowOf(app)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val baseUrl = "https://ui-dl.example.org"
        val pngBytes = ByteArrayOutputStream().also { out ->
            val bmp = Bitmap.createBitmap(48, 72, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.BLUE)
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            bmp.recycle()
        }.toByteArray()

        val transport = object : SourceHttpTransport {
            override suspend fun get(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long
            ): SourceHttpResponse = when {
                url.endsWith("/manga/sky-ui") -> SourceHttpResponse(
                    200,
                    """{"key":"sky-ui","title":"Skyward Dispatch","author":"K. Mori","genres":["Action"]}"""
                )
                url.endsWith("/manga/sky-ui/chapters") -> SourceHttpResponse(
                    200,
                    """{"chapters":[{"key":"sky-ch1","chapter_number":1,"title":"Chapter 1 — Liftoff","page_count":2}]}"""
                )
                url.endsWith("/chapters/sky-ch1/pages") -> SourceHttpResponse(
                    200,
                    """{"pages":[{"index":0,"url":"$baseUrl/p1.png"},{"index":1,"url":"$baseUrl/p2.png"}]}"""
                )
                else -> SourceHttpResponse(404, "Not found")
            }

            override suspend fun getBytes(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long
            ): ByteArray = pngBytes
        }

        val testContainer = DefaultAppContainer(
            context = app,
            httpTransportOverride = transport,
            searchHistoryFileOverride = File(tempFolder.root, "ui_hist.json"),
            preferencesFileOverride = File(tempFolder.root, "ui_prefs.json"),
            downloadsRootOverride = File(tempFolder.root, "ui_downloads"),
            thumbnailsRootOverride = File(tempFolder.root, "ui_thumbs"),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        testContainer.sourceEngine.registerConnector(
            AuthorizedJsonSourceConnector(
                metadata = SourceMetadata(
                    sourceId = "UI_REMOTE",
                    name = "UI Remote Catalog",
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    baseUrl = baseUrl
                ),
                httpTransport = transport
            )
        )
        val cachedChapterId: Long
        runBlocking {
            testContainer.sourceEngine.syncRegisteredSources()
            val cached = (testContainer.sourceEngine.fetchAndCacheMangaDetails(
                sourceId = "UI_REMOTE",
                sourceMangaKey = "sky-ui",
                addToLibrary = true
            ) as AppResult.Success).data
            cachedChapterId = cached.chapterIds.single()
            testContainer.readingProgressRepository.recordProgress(
                mangaId = cached.mangaId,
                chapterId = cachedChapterId,
                currentPage = 1,
                totalPages = 2
            )
        }
        app.container = testContainer

        try {
            // 1. Open StatisticsScreen from HomeScreen ("View Statistics")
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("home_open_statistics_button")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("home_open_statistics_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("screen_statistics").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("screen_statistics").assertIsDisplayed()
            composeRule.onNodeWithTag("statistics_overview_card").assertIsDisplayed()
            composeRule.onNodeWithTag("mangaflow_bottom_bar").assertDoesNotExist()
            composeRule.onNodeWithTag("nav_back_button").performClick()

            // 2. Navigate to Library -> MangaDetail -> download chapter -> verify saved offline
            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Skyward Dispatch").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Skyward Dispatch").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("detail_chapter_download_$cachedChapterId")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("detail_chapter_download_$cachedChapterId").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Saved offline", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("nav_back_button").performClick()

            // 3. Navigate to Settings -> verify Backup & Storage cards -> open DownloadsScreen
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("screen_settings").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_storage_card"))
            composeRule.onNodeWithTag("settings_storage_card").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_clear_thumbnails_button").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_backup_card"))
            composeRule.onNodeWithTag("settings_backup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_export_backup_button").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_import_backup_button").assertIsDisplayed()

            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_open_downloads_button"))
            composeRule.onNodeWithTag("settings_open_downloads_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("screen_downloads").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("screen_downloads").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("downloads_list").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                runCatching {
                    composeRule.onNodeWithTag("downloads_list")
                        .performScrollToNode(hasTestTag("download_card_$cachedChapterId"))
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("download_card_$cachedChapterId").assertIsDisplayed()
            composeRule.onNodeWithText("COMPLETED").assertIsDisplayed()
        } finally {
            composeRule.activityRule.scenario.close()
            (testContainer.offlineDownloadManager as? DefaultOfflineDownloadManager)?.shutdown()
            testContainer.database.close()
        }
    }
}
