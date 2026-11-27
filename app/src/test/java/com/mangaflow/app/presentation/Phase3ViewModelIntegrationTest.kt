package com.mangaflow.app.presentation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.MainDispatcherRule
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.presentation.detail.MangaDetailViewModel
import com.mangaflow.app.presentation.history.HistoryViewModel
import com.mangaflow.app.presentation.home.HomeViewModel
import com.mangaflow.app.presentation.library.LibraryViewModel
import com.mangaflow.app.presentation.reader.ReaderViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase3ViewModelIntegrationTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testDispatcher = mainDispatcherRule.testDispatcher
        val testDispatchers = object : com.mangaflow.app.core.common.DispatcherProvider {
            override val main = testDispatcher
            override val io = testDispatcher
            override val default = testDispatcher
        }
        container = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
    }

    @After
    fun tearDown() {
        container.database.close()
    }

    @Test
    fun `AppContainer wires Room repositories into Home, Library, Detail, Reader, and History ViewModels`() = runTest {
        val homeVm = HomeViewModel(container.mangaRepository)
        val libraryVm = LibraryViewModel(container.mangaRepository, container.categoryRepository)
        val historyVm = HistoryViewModel(container.readingProgressRepository)
        val detailVm = MangaDetailViewModel(container.mangaRepository, container.chapterRepository)
        val readerVm = ReaderViewModel(
            container.mangaRepository,
            container.chapterRepository,
            container.readingProgressRepository
        )

        // Activate WhileSubscribed collectors
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            launch { homeVm.uiState.collect {} }
            launch { libraryVm.libraryState.collect {} }
            launch { historyVm.historyState.collect {} }
        }

        val mangaId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "content://saf/vm_integration.cbz",
                title = "Integrated Chronicle",
                author = "Yuki Hoshino",
                readingStatus = ReadingStatus.READING
            )
        )
        val chapterId = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = mangaId,
                sourceChapterKey = "ch1",
                chapterNumber = 1.0,
                title = "Chapter 1",
                sourceUri = "content://saf/vm_integration.cbz",
                pageCount = 24
            )
        )

        // Persist status, favorite, and reader page position via ViewModels
        detailVm.setFavorite(mangaId, true)
        readerVm.recordPageProgress(
            mangaId = mangaId,
            chapterId = chapterId,
            currentPage = 11,
            totalPages = 24
        )

        val detailState = detailVm.observeDetail(mangaId).first { it != null } as UiLoadState.Success
        assertEquals(true, detailState.data.manga.isFavorite)
        assertEquals(1, detailState.data.chapters.size)

        val readerSession = readerVm.observeSession(mangaId, chapterId).first { it != null } as UiLoadState.Success
        assertEquals(11, readerSession.data.initialPage)

        val historyItems = container.readingProgressRepository.observeRecentHistory().first()
        assertEquals(1, historyItems.size)
        assertEquals("Integrated Chronicle", historyItems.first().manga.title)
        assertNotNull(container.downloadRepository)

        collectJob.cancel()
    }
}
