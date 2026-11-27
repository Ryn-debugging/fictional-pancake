package com.mangaflow.app.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.repository.RoomCategoryRepository
import com.mangaflow.app.data.repository.RoomChapterRepository
import com.mangaflow.app.data.repository.RoomDownloadRepository
import com.mangaflow.app.data.repository.RoomMangaRepository
import com.mangaflow.app.data.repository.RoomMangaSourceRepository
import com.mangaflow.app.data.repository.RoomReadingProgressRepository
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MangaFlowDatabaseTest {

    private lateinit var database: MangaFlowDatabase
    private lateinit var sourceRepository: RoomMangaSourceRepository
    private lateinit var mangaRepository: RoomMangaRepository
    private lateinit var chapterRepository: RoomChapterRepository
    private lateinit var progressRepository: RoomReadingProgressRepository
    private lateinit var categoryRepository: RoomCategoryRepository
    private lateinit var downloadRepository: RoomDownloadRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testDispatcher = UnconfinedTestDispatcher()
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = testDispatcher
            override val io: CoroutineDispatcher = testDispatcher
            override val default: CoroutineDispatcher = testDispatcher
        }

        database = MangaFlowDatabase.buildInMemory(context)
        sourceRepository = RoomMangaSourceRepository(database.mangaSourceDao(), dispatchers)
        mangaRepository = RoomMangaRepository(
            mangaDao = database.mangaDao(),
            sourceDao = database.mangaSourceDao(),
            dispatchers = dispatchers
        )
        chapterRepository = RoomChapterRepository(database.chapterDao(), dispatchers)
        progressRepository = RoomReadingProgressRepository(database.readingProgressDao(), dispatchers)
        categoryRepository = RoomCategoryRepository(database.categoryDao(), dispatchers)
        downloadRepository = RoomDownloadRepository(database.downloadDao(), dispatchers)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `built-in LOCAL source is seeded automatically and source deletion is restricted while manga exist`() = runTest {
        val local = sourceRepository.getSourceById(MangaSource.LOCAL_SOURCE_ID)
        assertNotNull(local)
        assertEquals(SourceKind.LOCAL, local?.kind)

        mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "content://saf/tree/volume1",
                title = "Skyline Atlas"
            )
        )

        var constraintTriggered = false
        try {
            database.openHelper.writableDatabase.execSQL(
                "DELETE FROM manga_sources WHERE source_id = '${MangaSource.LOCAL_SOURCE_ID}'"
            )
        } catch (_: SQLiteConstraintException) {
            constraintTriggered = true
        }
        assertTrue("Expected ON DELETE RESTRICT to protect referenced source", constraintTriggered)
    }

    @Test
    fun `source-scoped manga identity isolates distinct sources and updates same-source keys without cascade loss`() = runTest {
        sourceRepository.upsertSource(
            MangaSource(
                sourceId = "authorized_api_alpha",
                name = "Authorized Catalog Alpha",
                kind = SourceKind.AUTHORIZED_REMOTE,
                languageCode = "en",
                baseUrl = "https://api.example.org"
            )
        )

        val localId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "shared-slug-100",
                title = "Local Edition",
                author = "Author A"
            )
        )
        val remoteId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = "authorized_api_alpha",
                sourceMangaKey = "shared-slug-100",
                title = "Authorized Online Edition",
                author = "Author B",
                formatLabel = "ONLINE"
            )
        )

        // Same external key across two different sources must produce distinct internal IDs
        assertNotEquals(localId, remoteId)

        // Attach a chapter and progress to localId, then re-upsert the same (LOCAL, shared-slug-100)
        val chId = chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = localId,
                sourceChapterKey = "ch-1",
                chapterNumber = 1.0,
                title = "Chapter 1",
                sourceUri = "content://saf/ch1.cbz",
                pageCount = 20
            )
        )
        progressRepository.recordProgress(
            mangaId = localId,
            chapterId = chId,
            currentPage = 12,
            totalPages = 20
        )

        val updatedLocalId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "shared-slug-100",
                title = "Local Edition (Remastered)",
                author = "Author A",
                readingStatus = ReadingStatus.READING,
                isFavorite = true
            )
        )

        assertEquals(localId, updatedLocalId)
        val reloaded = mangaRepository.getMangaById(localId)
        assertEquals("Local Edition (Remastered)", reloaded?.title)
        assertEquals(true, reloaded?.isFavorite)
        assertEquals(12, progressRepository.getProgressForChapter(chId)?.currentPage)
    }

    @Test
    fun `chapter CRUD supports fractional ordering and cascades on manga deletion`() = runTest {
        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "content://saf/series_fractional",
                title = "Fractional Odyssey"
            )
        )

        chapterRepository.upsertChapters(
            listOf(
                ChapterUpsertRequest(
                    mangaId = mangaId,
                    sourceChapterKey = "ch2",
                    chapterNumber = 2.0,
                    title = "Chapter 2",
                    sourceUri = "content://saf/ch2.cbz",
                    pageCount = 24
                ),
                ChapterUpsertRequest(
                    mangaId = mangaId,
                    sourceChapterKey = "ch1",
                    chapterNumber = 1.0,
                    title = "Chapter 1",
                    sourceUri = "content://saf/ch1.cbz",
                    pageCount = 22
                ),
                ChapterUpsertRequest(
                    mangaId = mangaId,
                    sourceChapterKey = "ch1_5",
                    chapterNumber = 1.5,
                    title = "Chapter 1.5 — Side Story",
                    sourceUri = "content://saf/ch1_5.cbz",
                    sourceFormat = ChapterSourceFormat.IMAGE_FOLDER,
                    pageCount = 10
                )
            )
        )

        val orderedChapters = chapterRepository.observeChaptersForManga(mangaId).first()
        assertEquals(
            listOf("Chapter 1", "Chapter 1.5 — Side Story", "Chapter 2"),
            orderedChapters.map { it.title }
        )

        // Deleting parent manga cascades to all child chapters
        mangaRepository.deleteManga(mangaId)
        assertTrue(chapterRepository.observeChaptersForManga(mangaId).first().isEmpty())
    }

    @Test
    fun `reading progress updates stats, marks completion, and orders recent history`() = runTest {
        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "content://saf/progress_test",
                title = "Meridian Notes",
                readingStatus = ReadingStatus.READING
            )
        )
        val ch1 = chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = mangaId,
                sourceChapterKey = "c1",
                chapterNumber = 1.0,
                title = "Ch. 1",
                sourceUri = "content://saf/c1.cbz",
                pageCount = 20
            )
        )
        val ch2 = chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = mangaId,
                sourceChapterKey = "c2",
                chapterNumber = 2.0,
                title = "Ch. 2",
                sourceUri = "content://saf/c2.cbz",
                pageCount = 25
            )
        )

        progressRepository.recordProgress(
            mangaId = mangaId,
            chapterId = ch1,
            currentPage = 20,
            totalPages = 20,
            lastReadAt = 1_000L
        )
        progressRepository.recordProgress(
            mangaId = mangaId,
            chapterId = ch2,
            currentPage = 10,
            totalPages = 25,
            scrollOffset = 340,
            lastReadAt = 2_000L
        )

        val ch1Progress = progressRepository.getProgressForChapter(ch1)
        val ch2Progress = progressRepository.getProgressForChapter(ch2)
        assertEquals(true, ch1Progress?.isCompleted)
        assertEquals(false, ch2Progress?.isCompleted)
        assertEquals(340, ch2Progress?.scrollOffset)

        val history = progressRepository.observeRecentHistory().first()
        assertEquals(listOf(ch2, ch1), history.map { it.chapterId })

        val stats = mangaRepository.observeCollectionStats().first()
        assertEquals(1, stats.totalTitles)
        assertEquals(1, stats.inProgressCount)
        assertEquals(1, stats.totalChaptersRead)
    }

    @Test
    fun `category assignments filter library and deleting category unlinks without deleting manga`() = runTest {
        val catSciFi = categoryRepository.createCategory("Sci-Fi", sortOrder = 1)
        val catFavoritesShelf = categoryRepository.createCategory("Mystery", sortOrder = 2)

        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "content://saf/cat_test",
                title = "Starlight Archive"
            )
        )

        categoryRepository.setCategoriesForManga(mangaId, setOf(catSciFi, catFavoritesShelf))

        val assigned = categoryRepository.observeCategoriesForManga(mangaId).first()
        assertEquals(listOf("Sci-Fi", "Mystery"), assigned.map { it.name })

        val sciFiManga = mangaRepository.observeLibraryByCategory(catSciFi).first()
        assertEquals(1, sciFiManga.size)
        assertEquals(listOf("Sci-Fi", "Mystery"), sciFiManga.first().categories)

        val searchByCategory = mangaRepository.searchLibraryManga("Mystery").first()
        assertEquals(1, searchByCategory.size)

        // Delete Sci-Fi category -> manga remains intact in library with only Mystery category
        categoryRepository.deleteCategory(catSciFi)
        val remainingManga = mangaRepository.getMangaById(mangaId)
        assertNotNull(remainingManga)
        assertEquals(listOf("Mystery"), remainingManga?.categories)
    }

    @Test
    fun `download queue tracks status transitions and cleans up on removal`() = runTest {
        sourceRepository.upsertSource(
            MangaSource(
                sourceId = "authorized_remote",
                name = "Authorized Remote",
                kind = SourceKind.AUTHORIZED_REMOTE
            )
        )
        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = "authorized_remote",
                sourceMangaKey = "remote-series-1",
                title = "Cloud Harbor",
                formatLabel = "ONLINE"
            )
        )
        val chapterId = chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = mangaId,
                sourceChapterKey = "remote-ch-1",
                chapterNumber = 1.0,
                title = "Chapter 1",
                sourceUri = "https://api.example.org/chapters/1",
                sourceFormat = ChapterSourceFormat.REMOTE,
                pageCount = 18
            )
        )

        downloadRepository.enqueueDownload(mangaId = mangaId, chapterId = chapterId, totalPages = 18)
        assertEquals(DownloadStatus.QUEUED, downloadRepository.getDownloadForChapter(chapterId)?.status)

        downloadRepository.updateDownloadProgress(
            chapterId = chapterId,
            status = DownloadStatus.COMPLETED,
            downloadedPages = 18,
            totalPages = 18,
            destinationUri = "file:///data/user/0/com.mangaflow.app/files/downloads/ch1.cbz"
        )

        val completed = downloadRepository.getDownloadForChapter(chapterId)
        assertEquals(DownloadStatus.COMPLETED, completed?.status)
        assertEquals(18, completed?.downloadedPages)

        downloadRepository.removeDownload(chapterId)
        assertNull(downloadRepository.getDownloadForChapter(chapterId))
        assertFalse(mangaRepository.observeLibraryManga().first().isEmpty())
    }
}
