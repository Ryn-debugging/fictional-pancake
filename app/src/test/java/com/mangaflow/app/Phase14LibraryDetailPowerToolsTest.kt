package com.mangaflow.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.presentation.detail.MangaDetailScreen
import com.mangaflow.app.presentation.detail.MangaDetailUiModel
import com.mangaflow.app.presentation.detail.MangaDetailViewModel
import com.mangaflow.app.presentation.detail.resolveContinueReadingChapter
import com.mangaflow.app.presentation.history.HistoryScreen
import com.mangaflow.app.presentation.history.HistoryViewModel
import com.mangaflow.app.presentation.library.LibraryActionStatus
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.library.LibraryViewModel
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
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
class Phase14PowerToolsUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var dispatchers: DispatcherProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dispatcher = mainDispatcherRule.testDispatcher
        dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
    }

    private fun openContainer(
        name: String,
        transport: ScriptedTransport = ScriptedTransport(),
        prefsFileOverride: File? = null
    ): DefaultAppContainer {
        val root = File(tempFolder.root, name).apply { mkdirs() }
        return DefaultAppContainer(
            context = context,
            dispatcherProvider = dispatchers,
            httpTransportOverride = transport,
            searchHistoryFileOverride = File(root, "search_history.json"),
            preferencesFileOverride = prefsFileOverride ?: File(root, "prefs.json"),
            downloadsRootOverride = File(root, "downloads"),
            thumbnailsRootOverride = File(root, "thumbnails"),
            credentialsFileOverride = File(root, "creds.json"),
            imageCacheDirOverride = File(root, "image_cache"),
            databaseProvider = { ctx -> MangaFlowDatabase.buildInMemory(ctx) }
        )
    }

    @Test
    fun resolveContinueReadingChapter_handlesInProgressUnreadAndCompletedChapters() {
        val ch1Read = ChapterItem(
            id = 1L,
            mangaId = 10L,
            chapterNumber = 1,
            title = "Chapter 1",
            currentPage = 12,
            totalPages = 12,
            releaseOrImportDate = "Today"
        )
        val ch2InProgress = ChapterItem(
            id = 2L,
            mangaId = 10L,
            chapterNumber = 2,
            title = "Chapter 2",
            currentPage = 5,
            totalPages = 14,
            releaseOrImportDate = "Today"
        )
        val ch3InProgress = ChapterItem(
            id = 3L,
            mangaId = 10L,
            chapterNumber = 3,
            title = "Chapter 3",
            currentPage = 2,
            totalPages = 18,
            releaseOrImportDate = "Today"
        )
        val ch4Unread = ChapterItem(
            id = 4L,
            mangaId = 10L,
            chapterNumber = 4,
            title = "Chapter 4",
            currentPage = 0,
            totalPages = 20,
            releaseOrImportDate = "Today"
        )

        // 1. Active in-progress chapter wins when specified
        assertEquals(
            3L,
            resolveContinueReadingChapter(
                chapters = listOf(ch4Unread, ch3InProgress, ch2InProgress, ch1Read),
                activeChapterId = 3L
            )?.id
        )

        // 2. If activeChapterId is already completed or absent, falls back to earliest in-progress
        assertEquals(
            2L,
            resolveContinueReadingChapter(
                chapters = listOf(ch4Unread, ch3InProgress, ch2InProgress, ch1Read),
                activeChapterId = 1L
            )?.id
        )

        // 3. When no chapter is in progress, picks first unread in ascending order
        assertEquals(
            4L,
            resolveContinueReadingChapter(
                chapters = listOf(ch4Unread, ch1Read),
                activeChapterId = 1L
            )?.id
        )

        // 4. When all chapters are completed, returns the latest chapter
        val ch4Read = ch4Unread.copy(currentPage = 20)
        assertEquals(
            4L,
            resolveContinueReadingChapter(
                chapters = listOf(ch4Read, ch1Read),
                activeChapterId = null
            )?.id
        )

        // 5. Empty list returns null
        assertNull(resolveContinueReadingChapter(emptyList(), null))
    }

    @Test
    fun fetchAndCacheMangaDetails_mergesRemoteGenresWithoutOverwritingUserCategoriesStatusOrFavorite() = runTest {
        val transport = ScriptedTransport()
        val container = openContainer("refresh_merge", transport = transport)
        try {
            val baseUrl = "https://refresh.example.org"
            val sourceId = "REFRESH_SRC"
            val mangaKey = "sky-blade"
            container.sourceEngine.registerConnector(
                AuthorizedJsonSourceConnector(
                    metadata = SourceMetadata(
                        sourceId = sourceId,
                        name = "Refresh Source",
                        kind = SourceKind.AUTHORIZED_REMOTE,
                        baseUrl = baseUrl
                    ),
                    httpTransport = transport
                )
            )
            container.sourceEngine.syncRegisteredSources()

            var remoteGenres = """["Action"]"""
            var remoteChapters = """[{"key":"ch-1","chapter_number":1,"title":"Chapter 1","page_count":10,"content_url":"$baseUrl/ch/1"}]"""
            transport.register("$baseUrl/manga/$mangaKey") {
                SourceHttpResponse(
                    200,
                    """{"key":"$mangaKey","title":"Sky Blade","author":"A. Author","genres":$remoteGenres}"""
                )
            }
            transport.register("$baseUrl/manga/$mangaKey/chapters") {
                SourceHttpResponse(200, """{"chapters":$remoteChapters}""")
            }

            val initial = (container.sourceEngine.fetchAndCacheMangaDetails(
                sourceId = sourceId,
                sourceMangaKey = mangaKey,
                addToLibrary = true
            ) as AppResult.Success).data
            val mangaId = initial.mangaId

            // User assigns custom category, READING status, and favorite
            val customCatId = container.categoryRepository.createCategory("Weekend Reads")
            container.categoryRepository.addCategoriesToManga(mangaId, setOf(customCatId))
            container.mangaRepository.updateReadingStatus(mangaId, ReadingStatus.READING)
            container.mangaRepository.setFavorite(mangaId, true)

            // Remote now adds Fantasy genre and Chapter 2
            remoteGenres = """["Action","Fantasy"]"""
            remoteChapters = """[
                {"key":"ch-1","chapter_number":1,"title":"Chapter 1","page_count":10,"content_url":"$baseUrl/ch/1"},
                {"key":"ch-2","chapter_number":2,"title":"Chapter 2","page_count":12,"content_url":"$baseUrl/ch/2"}
            ]"""

            val refreshed = (container.sourceEngine.fetchAndCacheMangaDetails(
                sourceId = sourceId,
                sourceMangaKey = mangaKey,
                addToLibrary = true
            ) as AppResult.Success).data

            val afterManga = container.mangaRepository.getMangaById(mangaId)!!
            assertEquals(ReadingStatus.READING, afterManga.status)
            assertTrue(afterManga.isFavorite)
            assertTrue("Custom user category must survive refresh", afterManga.categories.contains("Weekend Reads"))
            assertTrue("Existing remote genre must stay", afterManga.categories.contains("Action"))
            assertTrue("New remote genre must merge non-destructively", afterManga.categories.contains("Fantasy"))
            assertEquals(2, refreshed.chapterIds.size)
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun readingProgressRepository_markUnreadDeletesRowWithoutPageZeroAndSupportsBatchAndHistoryDeletion() = runTest {
        val container = openContainer("progress_history")
        try {
            val mangaA = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "manga-a",
                    title = "Manga A",
                    inLibrary = true
                )
            )
            val mangaB = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "manga-b",
                    title = "Manga B",
                    inLibrary = true
                )
            )
            val chA1 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(mangaA, "a1", 1.0, "Ch 1", "file:///a1.cbz", ChapterSourceFormat.CBZ, 10)
            )
            val chA2 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(mangaA, "a2", 2.0, "Ch 2", "file:///a2.cbz", ChapterSourceFormat.CBZ, 10)
            )
            val chB1 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(mangaB, "b1", 1.0, "Ch 1", "file:///b1.cbz", ChapterSourceFormat.CBZ, 10)
            )

            container.readingProgressRepository.recordProgress(mangaA, chA1, currentPage = 4, totalPages = 10)
            container.readingProgressRepository.recordProgress(mangaA, chA2, currentPage = 10, totalPages = 10)
            container.readingProgressRepository.recordProgress(mangaB, chB1, currentPage = 3, totalPages = 10)

            // Mark A2 unread -> deletes reading_progress row cleanly (zero Page 0 ghost row in History)
            container.readingProgressRepository.markChapterCompleted(
                mangaId = mangaA,
                chapterId = chA2,
                totalPages = 10,
                completed = false
            )
            val historyAfterUnread = container.readingProgressRepository.observeRecentHistory().first()
            assertFalse(historyAfterUnread.any { it.chapterId == chA2 })
            assertFalse(historyAfterUnread.any { it.currentPage == 0 })

            val chaptersAfterUnread = container.chapterRepository.observeChaptersForManga(mangaA).first()
            val chA2After = chaptersAfterUnread.first { it.id == chA2 }
            assertFalse(chA2After.isCompleted)
            assertEquals(0, chA2After.currentPage)

            // Batch mark A1 and A2 completed
            container.readingProgressRepository.markChaptersCompleted(
                mangaId = mangaA,
                chapterTotals = mapOf(chA1 to 10, chA2 to 10),
                completed = true
            )
            val chaptersAfterBatchRead = container.chapterRepository.observeChaptersForManga(mangaA).first()
            assertTrue(chaptersAfterBatchRead.all { it.isCompleted })

            // Remove single chapter from history
            container.readingProgressRepository.clearHistoryForChapter(chA1)
            val historyAfterSingleDelete = container.readingProgressRepository.observeRecentHistory().first()
            assertFalse(historyAfterSingleDelete.any { it.chapterId == chA1 })
            assertTrue(historyAfterSingleDelete.any { it.chapterId == chA2 })
            assertTrue(historyAfterSingleDelete.any { it.chapterId == chB1 })

            // Remove remaining manga A history while keeping manga B
            container.readingProgressRepository.clearHistoryForManga(mangaA)
            val historyAfterMangaDelete = container.readingProgressRepository.observeRecentHistory().first()
            assertFalse(historyAfterMangaDelete.any { it.manga.id == mangaA })
            assertTrue(historyAfterMangaDelete.any { it.manga.id == mangaB })

            // Clear all history
            container.readingProgressRepository.clearAllHistory()
            val historyAfterClearAll = container.readingProgressRepository.observeRecentHistory().first()
            assertTrue(historyAfterClearAll.isEmpty())
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun removeFromLibraryPreservesOfflineDownloadsWhilePermanentDeletePurgesDownloadsAndInternalCover() = runTest {
        val container = openContainer("delete_modes")
        try {
            val internalCover = File(container.thumbnailsRootDir, "manga_internal_cover.jpg").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(7, 8, 9))
            }
            val externalCover = File(tempFolder.root, "user_safe_photo.jpg").apply {
                writeBytes(byteArrayOf(4, 5, 6))
            }

            val m1 = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "keep-offline",
                    title = "Keep Offline Title",
                    coverUri = Uri.fromFile(internalCover).toString(),
                    inLibrary = true
                )
            )
            val ch1 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(m1, "k1", 1.0, "Ch 1", "file:///k1.cbz", ChapterSourceFormat.CBZ, 1)
            )
            val m1DownloadDir = File(container.downloadsRootDir, "manga_$m1/chapter_$ch1").apply { mkdirs() }
            File(m1DownloadDir, "0001.png").writeBytes(byteArrayOf(1, 2, 3))
            container.downloadRepository.enqueueDownload(m1, ch1, totalPages = 1)
            container.downloadRepository.updateDownloadProgress(
                chapterId = ch1,
                status = DownloadStatus.COMPLETED,
                downloadedPages = 1,
                totalPages = 1,
                destinationUri = m1DownloadDir.toURI().toString()
            )

            // 1. Remove from Library keeps offline files & DB chapter/download rows
            container.mangaRepository.setInLibrary(m1, false)
            assertFalse(container.mangaRepository.observeLibraryManga().first().any { it.id == m1 })
            assertTrue(File(container.downloadsRootDir, "manga_$m1").exists())
            assertNotNull(container.downloadRepository.getDownloadForChapter(ch1))
            assertTrue(internalCover.exists())

            // 2. Permanent delete purges offline folder & internal thumbnail cover, leaving external files intact
            container.offlineDownloadManager.purgeMangaDownloads(m1, Uri.fromFile(internalCover).toString())
            container.mangaRepository.deleteManga(m1)
            assertFalse(File(container.downloadsRootDir, "manga_$m1").exists())
            assertFalse(internalCover.exists())
            assertNull(container.mangaRepository.getMangaById(m1))
            assertNull(container.downloadRepository.getDownloadForChapter(ch1))

            // Calling purgeMangaDownloads with an external file outside thumbnailsRootDir never deletes it
            val m2 = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "external-cover",
                    title = "External Cover Title",
                    coverUri = Uri.fromFile(externalCover).toString(),
                    inLibrary = true
                )
            )
            container.offlineDownloadManager.purgeMangaDownloads(m2, Uri.fromFile(externalCover).toString())
            assertTrue("External file outside sandbox must never be deleted", externalCover.exists())
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun libraryPreferences_persistAcrossRestartHandleLegacyJsonAndRoundTripViaBackup() = runTest {
        val sharedPrefsFile = File(tempFolder.root, "shared_library_prefs.json")
        // Write legacy JSON without "library" section first
        sharedPrefsFile.writeText("""{"themeMode":"DARK","reader":{"mode":"PAGER"}}""")

        val legacyContainer = openContainer("prefs_legacy", prefsFileOverride = sharedPrefsFile)
        try {
            assertEquals(
                LibraryPreferences(),
                legacyContainer.themePreferencesRepository.libraryPreferences.value
            )
            legacyContainer.themePreferencesRepository.setLibraryLayoutMode(LibraryLayoutMode.LIST)
            legacyContainer.themePreferencesRepository.setLibrarySortOption(LibrarySortOption.UNREAD_COUNT)
            legacyContainer.themePreferencesRepository.setChapterSortAscending(false)
        } finally {
            (legacyContainer.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            legacyContainer.database.close()
        }

        // Restart reading same file + export backup
        val restartedContainer = openContainer("prefs_restart", prefsFileOverride = sharedPrefsFile)
        val backupJson: String
        try {
            assertEquals(
                LibraryPreferences(
                    layoutMode = LibraryLayoutMode.LIST,
                    sortOption = LibrarySortOption.UNREAD_COUNT,
                    chapterSortAscending = false
                ),
                restartedContainer.themePreferencesRepository.libraryPreferences.value
            )
            val exportRes = restartedContainer.backupRestoreRepository.exportBackupJson()
            assertTrue(exportRes is AppResult.Success)
            backupJson = (exportRes as AppResult.Success).data
        } finally {
            (restartedContainer.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            restartedContainer.database.close()
        }

        // Restore into clean container and verify LibraryPreferences round-tripped
        val restoredContainer = openContainer("prefs_restored")
        try {
            val importRes = restoredContainer.backupRestoreRepository.importBackupJson(backupJson)
            assertTrue(importRes is AppResult.Success)
            assertEquals(
                LibraryPreferences(
                    layoutMode = LibraryLayoutMode.LIST,
                    sortOption = LibrarySortOption.UNREAD_COUNT,
                    chapterSortAscending = false
                ),
                restoredContainer.themePreferencesRepository.libraryPreferences.value
            )
        } finally {
            (restoredContainer.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            restoredContainer.database.close()
        }
    }

    @Test
    fun viewModels_libraryBatchActions_detailPowerTools_and_historyManagement() = kotlinx.coroutines.runBlocking {
        val transport = ScriptedTransport()
        val container = openContainer("vm_power_tools", transport = transport)
        val observerScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + dispatchers.main
        )
        try {
            val baseUrl = "https://vm.example.org"
            val sourceId = "VM_REMOTE"
            val remoteKey = "star-forge"
            container.sourceEngine.registerConnector(
                AuthorizedJsonSourceConnector(
                    metadata = SourceMetadata(
                        sourceId = sourceId,
                        name = "VM Remote",
                        kind = SourceKind.AUTHORIZED_REMOTE,
                        baseUrl = baseUrl
                    ),
                    httpTransport = transport
                )
            )
            container.sourceEngine.syncRegisteredSources()

            var remoteChapters = """[
                {"key":"r1","chapter_number":1,"title":"Chapter 1","page_count":2,"content_url":"$baseUrl/r1"},
                {"key":"r2","chapter_number":2,"title":"Chapter 2","page_count":2,"content_url":"$baseUrl/r2"}
            ]"""
            transport.register("$baseUrl/manga/$remoteKey") {
                SourceHttpResponse(200, """{"key":"$remoteKey","title":"Star Forge","author":"R. Writer","genres":["Mecha"]}""")
            }
            transport.register("$baseUrl/manga/$remoteKey/chapters") {
                SourceHttpResponse(200, """{"chapters":$remoteChapters}""")
            }

            val remoteMangaId = (container.sourceEngine.fetchAndCacheMangaDetails(
                sourceId = sourceId,
                sourceMangaKey = remoteKey,
                addToLibrary = true
            ) as AppResult.Success).data.mangaId

            val localMangaId = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "local-1",
                    title = "Local Tome",
                    inLibrary = true
                )
            )
            val l1 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(localMangaId, "l1", 1.0, "Ch 1", "file:///l1.cbz", ChapterSourceFormat.CBZ, 10)
            )
            val l2 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(localMangaId, "l2", 2.0, "Ch 2", "file:///l2.cbz", ChapterSourceFormat.CBZ, 10)
            )
            val l3 = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(localMangaId, "l3", 3.0, "Ch 3", "file:///l3.cbz", ChapterSourceFormat.CBZ, 10)
            )

            val libraryVm = LibraryViewModel(
                mangaRepository = container.mangaRepository,
                categoryRepository = container.categoryRepository,
                offlineDownloadManager = container.offlineDownloadManager,
                sourceEngine = container.sourceEngine,
                themePreferencesRepository = container.themePreferencesRepository
            )
            val detailVm = MangaDetailViewModel(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                categoryRepository = container.categoryRepository,
                offlineDownloadManager = container.offlineDownloadManager,
                readingProgressRepository = container.readingProgressRepository,
                sourceEngine = container.sourceEngine,
                themePreferencesRepository = container.themePreferencesRepository
            )
            val historyVm = HistoryViewModel(
                readingProgressRepository = container.readingProgressRepository
            )

            observerScope.launch { libraryVm.libraryState.collect {} }
            observerScope.launch { libraryVm.libraryPreferences.collect {} }
            observerScope.launch { detailVm.observeDetail(localMangaId).collect {} }
            observerScope.launch { detailVm.observeDetail(remoteMangaId).collect {} }
            observerScope.launch { historyVm.historyState.collect {} }

            // Batch category & status via LibraryViewModel
            libraryVm.createCategoryAndBatchAdd("Top Picks", setOf(remoteMangaId, localMangaId))
            libraryVm.batchSetReadingStatus(setOf(remoteMangaId, localMangaId), ReadingStatus.ON_HOLD)
            libraryVm.batchSetFavorite(setOf(localMangaId), true)
            libraryVm.setLayoutMode(LibraryLayoutMode.LIST)
            libraryVm.setSortOption(LibrarySortOption.TITLE)

            withTimeout(5_000) {
                libraryVm.libraryState.first { state ->
                    state is UiLoadState.Success &&
                        state.data.any {
                            it.id == localMangaId &&
                                it.isFavorite &&
                                it.status == ReadingStatus.ON_HOLD &&
                                it.categories.contains("Top Picks")
                        }
                }
            }
            assertEquals(LibraryLayoutMode.LIST, container.themePreferencesRepository.libraryPreferences.value.layoutMode)
            assertEquals(LibrarySortOption.TITLE, container.themePreferencesRepository.libraryPreferences.value.sortOption)

            // Refresh library updates picks up new Chapter 3 on remote source
            remoteChapters = """[
                {"key":"r1","chapter_number":1,"title":"Chapter 1","page_count":2,"content_url":"$baseUrl/r1"},
                {"key":"r2","chapter_number":2,"title":"Chapter 2","page_count":2,"content_url":"$baseUrl/r2"},
                {"key":"r3","chapter_number":3,"title":"Chapter 3","page_count":2,"content_url":"$baseUrl/r3"}
            ]"""
            libraryVm.refreshLibraryUpdates()
            val refreshResult = withTimeout(5_000) {
                libraryVm.actionStatus.first { it is LibraryActionStatus.Result }
            } as LibraryActionStatus.Result
            assertTrue(refreshResult.message.contains("1 new chapter", ignoreCase = true))
            assertEquals(3, container.chapterRepository.observeChaptersForManga(remoteMangaId).first().size)

            // MangaDetailViewModel: chapter sort, refresh, downloadUnreadChapters, and markPreviousChaptersRead
            detailVm.setChapterSortAscending(false)
            assertFalse(container.themePreferencesRepository.libraryPreferences.value.chapterSortAscending)

            remoteChapters = """[
                {"key":"r1","chapter_number":1,"title":"Chapter 1","page_count":2,"content_url":"$baseUrl/r1"},
                {"key":"r2","chapter_number":2,"title":"Chapter 2","page_count":2,"content_url":"$baseUrl/r2"},
                {"key":"r3","chapter_number":3,"title":"Chapter 3","page_count":2,"content_url":"$baseUrl/r3"},
                {"key":"r4","chapter_number":4,"title":"Chapter 4","page_count":2,"content_url":"$baseUrl/r4"}
            ]"""
            detailVm.refreshFromSource(remoteMangaId)
            val remoteChaptersAfterDetailRefresh = withTimeout(5_000) {
                container.chapterRepository.observeChaptersForManga(remoteMangaId).first { it.size == 4 }
            }
            // Mark first two remote chapters completed, then download unread -> only ch 3 and ch 4 queued
            detailVm.setChaptersCompleted(remoteMangaId, remoteChaptersAfterDetailRefresh.take(2), true)
            withTimeout(5_000) {
                container.chapterRepository.observeChaptersForManga(remoteMangaId).first { list ->
                    list.count { it.isCompleted } == 2
                }
            }
            val updatedRemoteChapters = container.chapterRepository.observeChaptersForManga(remoteMangaId).first()
            detailVm.downloadUnreadChapters(remoteMangaId, updatedRemoteChapters, emptyMap())
            withTimeout(5_000) {
                container.downloadRepository.observeDownloadsForManga(remoteMangaId).first { list ->
                    list.size == 2
                }
            }
            detailVm.deleteAllDownloadsForManga(remoteMangaId)

            val localChapters = container.chapterRepository.observeChaptersForManga(localMangaId).first()
            val ch3Item = localChapters.first { it.id == l3 }
            detailVm.markPreviousChaptersRead(localMangaId, ch3Item, localChapters)
            withTimeout(5_000) {
                container.chapterRepository.observeChaptersForManga(localMangaId).first { list ->
                    list.first { it.id == l1 }.isCompleted &&
                        list.first { it.id == l2 }.isCompleted &&
                        !list.first { it.id == l3 }.isCompleted
                }
            }

            // HistoryViewModel removes single entry & clears all
            detailVm.setChapterCompleted(localMangaId, localChapters.first { it.id == l3 }, true)
            withTimeout(5_000) {
                container.readingProgressRepository.observeRecentHistory().first { it.any { h -> h.chapterId == l3 } }
            }
            historyVm.removeChapterFromHistory(l3)
            withTimeout(5_000) {
                container.readingProgressRepository.observeRecentHistory().first { list -> list.none { it.chapterId == l3 } }
            }
            historyVm.clearAllHistory()
            withTimeout(5_000) {
                container.readingProgressRepository.observeRecentHistory().first { it.isEmpty() }
            }

            // LibraryViewModel batch remove from library keeps DB row, batch delete removes row
            libraryVm.batchRemoveFromLibrary(setOf(localMangaId))
            withTimeout(5_000) {
                container.mangaRepository.observeLibraryManga().first { list -> list.none { it.id == localMangaId } }
            }
            val removedLocal = container.mangaRepository.getMangaById(localMangaId)!!
            assertFalse(removedLocal.inLibrary)
            libraryVm.batchDeletePermanently(listOf(removedLocal))
            withTimeout(5_000) {
                while (container.mangaRepository.getMangaById(localMangaId) != null) {
                    kotlinx.coroutines.delay(20L)
                }
            }
        } finally {
            observerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    private class ScriptedTransport : SourceHttpTransport {
        private val text = ConcurrentHashMap<String, suspend () -> SourceHttpResponse>()

        fun register(url: String, handler: suspend () -> SourceHttpResponse) {
            text[url] = handler
        }

        override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse =
            text[url]?.invoke() ?: SourceHttpResponse(404, "Not Found: $url")

        override suspend fun getBytes(url: String, headers: Map<String, String>, timeoutMillis: Long): ByteArray =
            throw IOException("Not mocked: $url")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase14PowerToolsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun libraryScreen_selectionMode_batchCategoryStatusAndDeleteDialogWork() {
        val sampleItems = listOf(
            MangaItem(
                id = 1L,
                title = "Alpha Chronicle",
                author = "Author A",
                description = "Desc A",
                status = ReadingStatus.READING,
                isFavorite = false,
                categories = emptyList(),
                formatLabel = "CBZ",
                coverPaletteIndex = 0,
                totalChapters = 10,
                readChapters = 2
            ),
            MangaItem(
                id = 2L,
                title = "Beta Lantern",
                author = "Author B",
                description = "Desc B",
                status = ReadingStatus.PLAN_TO_READ,
                isFavorite = false,
                categories = emptyList(),
                formatLabel = "CBZ",
                coverPaletteIndex = 1,
                totalChapters = 6,
                readChapters = 0
            )
        )
        var capturedStatusArgs: Pair<Set<Long>, ReadingStatus>? = null
        var capturedCategoryArgs: Triple<Set<Long>, Set<Long>, Boolean>? = null
        var removedFromLibraryIds: Set<Long>? = null
        var refreshClicks = 0

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                LibraryScreen(
                    onOpenSearch = {},
                    loadState = UiLoadState.Success(sampleItems),
                    categories = listOf(Category(10L, "Action")),
                    libraryPreferences = LibraryPreferences(),
                    onSelectLayoutMode = {},
                    onSelectSortOption = {},
                    onRefreshUpdates = { refreshClicks += 1 },
                    onBatchSetReadingStatus = { ids, status -> capturedStatusArgs = ids to status },
                    onBatchSetFavorite = { _, _ -> },
                    onBatchAssignCategories = { ids, catIds, replace ->
                        capturedCategoryArgs = Triple(ids, catIds, replace)
                    },
                    onCreateCategoryAndBatchAdd = { _, _ -> },
                    onBatchRemoveFromLibrary = { ids -> removedFromLibraryIds = ids },
                    onBatchDeletePermanently = {}
                )
            }
        }

        // Refresh button triggers callback
        composeRule.onNodeWithTag("library_refresh_updates_button").performClick()
        assertEquals(1, refreshClicks)

        // Enter selection mode & select all visible
        composeRule.onNodeWithTag("library_select_mode_button").performClick()
        composeRule.onNodeWithTag("library_selection_topbar").assertIsDisplayed()
        composeRule.onNodeWithTag("library_batch_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("library_selection_select_all").performClick()

        // Batch set reading status
        composeRule.onNodeWithTag("library_batch_status_button").performClick()
        composeRule.onNodeWithTag("library_batch_status_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("library_batch_status_completed").performClick()
        assertEquals(setOf(1L, 2L) to ReadingStatus.COMPLETED, capturedStatusArgs)

        // Re-enter selection mode, select item 1, assign category Action
        composeRule.onNodeWithTag("library_select_mode_button").performClick()
        composeRule.onNodeWithTag("manga_grid_card_1").performClick()
        composeRule.onNodeWithTag("library_batch_categories_button").performClick()
        composeRule.onNodeWithTag("library_batch_categories_dialog").assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("library_batch_category_action")) and isToggleable()
        ).performClick()
        composeRule.onNodeWithTag("library_batch_categories_save_button").performClick()
        assertEquals(Triple(setOf(1L), setOf(10L), false), capturedCategoryArgs)

        // Re-enter selection mode, select item 2, open 2-choice delete dialog & pick Remove from Library
        composeRule.onNodeWithTag("library_select_mode_button").performClick()
        composeRule.onNodeWithTag("manga_grid_card_2").performClick()
        composeRule.onNodeWithTag("library_batch_delete_button").performClick()
        composeRule.onNodeWithTag("library_batch_delete_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("library_batch_delete_permanent_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_batch_remove_only_button").performClick()
        assertEquals(setOf(2L), removedFromLibraryIds)
    }

    @Test
    fun mangaDetailScreen_smartCta_sortFilter_chapterOverflowAndDeleteDialogWork() {
        val manga = MangaItem(
            id = 55L,
            title = "Storm Ledger",
            author = "K. Hayashi",
            description = "Test series",
            status = ReadingStatus.READING,
            isFavorite = false,
            categories = listOf("Fantasy"),
            formatLabel = "REMOTE",
            coverPaletteIndex = 2,
            totalChapters = 3,
            readChapters = 1,
            sourceId = "REMOTE_1",
            sourceName = "Remote Source"
        )
        val chapters = listOf(
            ChapterItem(1L, 55L, 1, "Chapter 1", currentPage = 10, totalPages = 10, releaseOrImportDate = "D1"),
            ChapterItem(2L, 55L, 2, "Chapter 2", currentPage = 4, totalPages = 12, releaseOrImportDate = "D2"),
            ChapterItem(3L, 55L, 3, "Chapter 3", currentPage = 0, totalPages = 14, releaseOrImportDate = "D3")
        )
        val downloads = mapOf(
            3L to DownloadItem(
                id = 1L,
                mangaId = 55L,
                chapterId = 3L,
                status = DownloadStatus.COMPLETED,
                downloadedPages = 14,
                totalPages = 14,
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )

        var openedChapter: Pair<Long, Long>? = null
        var sortToggledTo: Boolean? = null
        var markedPrevTargetId: Long? = null
        var permanentDeleteCover: String? = null
        var permanentDeleteCalled = false

        var ascendingState by mutableStateOf(true)

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaDetailScreen(
                    mangaId = 55L,
                    onNavigateBack = {},
                    onOpenChapter = { mId, cId -> openedChapter = mId to cId },
                    loadState = UiLoadState.Success(
                        MangaDetailUiModel(
                            manga = manga,
                            chapters = chapters,
                            chapterDownloads = downloads,
                            chapterSortAscending = ascendingState
                        )
                    ),
                    onRefreshSource = {},
                    onToggleChapterSort = { asc ->
                        sortToggledTo = asc
                        ascendingState = asc
                    },
                    onMarkChapterCompleted = { _, _ -> },
                    onMarkChaptersCompleted = { _, _ -> },
                    onMarkPreviousChaptersRead = { ch, _ -> markedPrevTargetId = ch.id },
                    onDownloadUnreadChapters = { _, _ -> },
                    onRemoveFromLibrary = {},
                    onDeleteMangaPermanently = { cover ->
                        permanentDeleteCalled = true
                        permanentDeleteCover = cover
                    }
                )
            }
        }

        // Smart CTA points directly to in-progress Chapter 2
        composeRule.onNodeWithTag("detail_open_reader_button")
            .assertIsDisplayed()
            .assertTextContains("Continue • Ch. 2", substring = true)
            .performClick()
        assertEquals(55L to 2L, openedChapter)

        // Scroll to chapters header, test sort toggle & filter chips
        composeRule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasTestTag("detail_chapter_sort_button"))
        composeRule.onNodeWithTag("detail_chapter_sort_button").performClick()
        assertEquals(false, sortToggledTo)

        composeRule.onNodeWithTag("detail_chapter_filter_unread").performClick()
        assertTrue(composeRule.onAllNodesWithTag("chapter_row_1").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("chapter_row_2").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithTag("chapter_row_3").fetchSemanticsNodes().isNotEmpty())

        composeRule.onNodeWithTag("detail_chapter_filter_downloaded").performClick()
        assertTrue(composeRule.onAllNodesWithTag("chapter_row_2").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("chapter_row_3").fetchSemanticsNodes().isNotEmpty())

        // Open per-chapter menu on Chapter 3 and choose Mark previous as read
        composeRule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasTestTag("chapter_row_3"))
        composeRule.onNodeWithTag("detail_chapter_menu_3").performClick()
        composeRule.onNodeWithTag("detail_chapter_mark_prev_3").performClick()
        assertEquals(3L, markedPrevTargetId)

        // Open TopAppBar overflow -> Delete manga 2-choice dialog -> Delete Permanently
        composeRule.onNodeWithTag("detail_overflow_button").performClick()
        composeRule.onNodeWithTag("detail_menu_delete_manga").performClick()
        composeRule.onNodeWithTag("detail_delete_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_delete_remove_only_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_delete_permanent_button").performClick()
        assertTrue(permanentDeleteCalled)
        assertNull(permanentDeleteCover)
    }

    @Test
    fun historyScreen_perEntryDeleteAndClearAllConfirmationWork() {
        val sample1 = MangaItem(
            id = 1L,
            title = "Series One",
            author = "Author 1",
            description = "D1",
            status = ReadingStatus.READING,
            isFavorite = false,
            categories = emptyList(),
            formatLabel = "CBZ",
            coverPaletteIndex = 0,
            totalChapters = 5,
            readChapters = 1
        )
        val sample2 = MangaItem(
            id = 2L,
            title = "Series Two",
            author = "Author 2",
            description = "D2",
            status = ReadingStatus.READING,
            isFavorite = false,
            categories = emptyList(),
            formatLabel = "CBZ",
            coverPaletteIndex = 1,
            totalChapters = 5,
            readChapters = 1
        )
        val entries = listOf(
            ReadingHistoryItem(
                id = 101L,
                manga = sample1,
                chapterId = 501L,
                chapterTitle = "Ch. 1 — Dawn",
                currentPage = 4,
                totalPages = 20,
                lastReadRelativeTime = "Today"
            ),
            ReadingHistoryItem(
                id = 102L,
                manga = sample2,
                chapterId = 502L,
                chapterTitle = "Ch. 2 — Dusk",
                currentPage = 8,
                totalPages = 20,
                lastReadRelativeTime = "Yesterday"
            )
        )

        var removedChapterId: Long? = null
        var removedMangaId: Long? = null
        var clearedAll = false

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                HistoryScreen(
                    loadState = UiLoadState.Success(entries),
                    onNavigateBack = {},
                    onOpenMangaDetail = {},
                    onResumeChapter = { _, _ -> },
                    onRemoveChapter = { chId -> removedChapterId = chId },
                    onRemoveMangaHistory = { mId -> removedMangaId = mId },
                    onClearAllHistory = { clearedAll = true }
                )
            }
        }

        // Remove single chapter via card menu
        composeRule.onNodeWithTag("history_remove_101").performClick()
        composeRule.onNodeWithTag("history_remove_chapter_101").performClick()
        assertEquals(501L, removedChapterId)

        // Remove all series history via card menu
        composeRule.onNodeWithTag("history_remove_102").performClick()
        composeRule.onNodeWithTag("history_remove_manga_102").performClick()
        assertEquals(2L, removedMangaId)

        // Clear all via top bar action + confirmation dialog
        composeRule.onNodeWithTag("history_clear_all_button").performClick()
        composeRule.onNodeWithTag("history_clear_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("history_clear_confirm_button").performClick()
        assertTrue(clearedAll)
    }
}
