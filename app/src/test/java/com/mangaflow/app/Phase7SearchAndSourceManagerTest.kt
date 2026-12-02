package com.mangaflow.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.repository.FileSearchHistoryRepository
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.presentation.detail.MangaDetailViewModel
import com.mangaflow.app.presentation.library.LibraryViewModel
import com.mangaflow.app.presentation.search.SearchViewModel
import com.mangaflow.app.presentation.sourcemanager.SourceManagerViewModel
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class Phase7SearchAndSourceManagerUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider
    private lateinit var fakeTransport: ScriptedHttpTransport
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
        fakeTransport = ScriptedHttpTransport()
        historyFile = File(tempFolder.root, "search_history_test.json")
        container = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            httpTransportOverride = fakeTransport,
            searchHistoryFileOverride = historyFile,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
    }

    @After
    fun tearDown() {
        container.database.close()
    }

    @Test
    fun `local search filters accurately by title, author, and category`() = runTest {
        val catSciFi = container.categoryRepository.createCategory("Sci-Fi")
        val catFantasy = container.categoryRepository.createCategory("Fantasy")

        val m1 = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "local-1",
                title = "Astral Compass",
                author = "Ren Takahashi"
            )
        )
        val m2 = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "local-2",
                title = "Verdant Keep",
                author = "Mio Sakurai"
            )
        )
        container.categoryRepository.setCategoriesForManga(m1, setOf(catSciFi))
        container.categoryRepository.setCategoriesForManga(m2, setOf(catFantasy))

        val searchVm = SearchViewModel(
            mangaRepository = container.mangaRepository,
            categoryRepository = container.categoryRepository,
            sourceEngine = container.sourceEngine,
            searchHistoryRepository = container.searchHistoryRepository
        )
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            searchVm.uiState.collect {}
        }

        searchVm.uiState.first {
            it is UiLoadState.Success && it.data.totalLibraryCount == 2
        }

        // By title
        searchVm.onQueryChanged("Astral")
        var state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.query == "Astral"
        } as UiLoadState.Success).data
        assertEquals(listOf("Astral Compass"), state.localMatches.map { it.title })

        // By author
        searchVm.onQueryChanged("Sakurai")
        state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.query == "Sakurai"
        } as UiLoadState.Success).data
        assertEquals(listOf("Verdant Keep"), state.localMatches.map { it.title })

        // By category
        searchVm.onQueryChanged("Sci-Fi")
        state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.query == "Sci-Fi"
        } as UiLoadState.Success).data
        assertEquals(listOf("Astral Compass"), state.localMatches.map { it.title })

        collectJob.cancel()
    }

    @Test
    fun `remote source search adds result to unified library and updates LibraryViewModel and Detail`() = runTest {
        val baseUrl = "https://catalog.example.org/v1"
        val sourceId = "OPEN_COMICS_EN"
        val connector = AuthorizedJsonSourceConnector(
            metadata = SourceMetadata(
                sourceId = sourceId,
                name = "Open Comics EN",
                kind = SourceKind.AUTHORIZED_REMOTE,
                languageCode = "en",
                baseUrl = baseUrl
            ),
            httpTransport = fakeTransport
        )
        container.sourceEngine.registerConnector(connector)
        container.sourceEngine.syncRegisteredSources()

        fakeTransport.register("$baseUrl/catalog/search?q=eclipse&page=1&limit=20") {
            SourceHttpResponse(
                200,
                """
                {
                  "items": [
                    {
                      "key": "series-eclipse",
                      "title": "Eclipse Protocol",
                      "author": "Aoi Sato",
                      "description": "Orbital mystery.",
                      "genres": ["Sci-Fi", "Mystery"]
                    }
                  ],
                  "page": 1,
                  "has_next_page": false
                }
                """.trimIndent()
            )
        }
        fakeTransport.register("$baseUrl/manga/series-eclipse") {
            SourceHttpResponse(
                200,
                """
                {
                  "key": "series-eclipse",
                  "title": "Eclipse Protocol",
                  "author": "Aoi Sato",
                  "description": "Full orbital mystery synopsis.",
                  "genres": ["Sci-Fi", "Mystery"]
                }
                """.trimIndent()
            )
        }
        fakeTransport.register("$baseUrl/manga/series-eclipse/chapters") {
            SourceHttpResponse(
                200,
                """
                {
                  "chapters": [
                    {"key": "ep-1", "chapter_number": 1.0, "title": "Chapter 1 — Ignition", "page_count": 12}
                  ]
                }
                """.trimIndent()
            )
        }

        val searchVm = SearchViewModel(
            mangaRepository = container.mangaRepository,
            categoryRepository = container.categoryRepository,
            sourceEngine = container.sourceEngine,
            searchHistoryRepository = container.searchHistoryRepository
        )
        val libraryVm = LibraryViewModel(
            mangaRepository = container.mangaRepository,
            categoryRepository = container.categoryRepository
        )
        val detailVm = MangaDetailViewModel(
            mangaRepository = container.mangaRepository,
            chapterRepository = container.chapterRepository,
            categoryRepository = container.categoryRepository
        )

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            launch { searchVm.uiState.collect {} }
            launch { libraryVm.libraryState.collect {} }
        }

        searchVm.submitSearch("eclipse")
        val searchState = searchVm.uiState
            .first { it is UiLoadState.Success && it.data.remoteHits.isNotEmpty() } as UiLoadState.Success
        assertEquals(1, searchState.data.remoteHits.size)
        val hit = searchState.data.remoteHits.first()
        assertFalse(hit.isInLibrary)
        assertEquals("Open Comics EN", hit.sourceName)

        var addedMangaId: Long? = null
        searchVm.addRemoteMangaToLibrary(sourceId, "series-eclipse") { id ->
            addedMangaId = id
        }

        val postAddSearchState = searchVm.uiState.first { state ->
            state is UiLoadState.Success &&
                state.data.addingKeys.isEmpty() &&
                state.data.remoteHits.firstOrNull()?.isInLibrary == true
        } as UiLoadState.Success
        assertTrue(postAddSearchState.data.remoteHits.first().isInLibrary)

        val librarySuccess = libraryVm.libraryState
            .first { it is UiLoadState.Success && it.data.any { item -> item.title == "Eclipse Protocol" } } as UiLoadState.Success
        val libraryItem = librarySuccess.data.first { it.title == "Eclipse Protocol" }
        assertEquals(sourceId, libraryItem.sourceId)
        assertEquals("Open Comics EN", libraryItem.sourceName)
        val resolvedMangaId = addedMangaId ?: libraryItem.id
        assertNotNull(addedMangaId)

        val detailSuccess = detailVm.observeDetail(resolvedMangaId).first { state ->
            state is UiLoadState.Success && state.data.chapters.isNotEmpty()
        } as UiLoadState.Success
        assertEquals("Eclipse Protocol", detailSuccess.data.manga.title)
        assertEquals(1, detailSuccess.data.chapters.size)
        assertTrue(detailSuccess.data.manga.inLibrary)

        collectJob.cancel()
    }

    @Test
    fun `source filtering, category creation and assignment, and all sort options work deterministically`() = runTest {
        val remoteSource = MangaSource(
            sourceId = "REMOTE_ALPHA",
            name = "Remote Alpha",
            kind = SourceKind.AUTHORIZED_REMOTE,
            baseUrl = "https://alpha.example.org"
        )
        container.sourceEngine.registerConnector(
            AuthorizedJsonSourceConnector(
                metadata = SourceMetadata(
                    sourceId = remoteSource.sourceId,
                    name = remoteSource.name,
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    baseUrl = remoteSource.baseUrl
                ),
                httpTransport = fakeTransport
            )
        )
        container.sourceEngine.syncRegisteredSources()

        // Create categories through LibraryViewModel
        val libraryVm = LibraryViewModel(container.mangaRepository, container.categoryRepository)
        val detailVm = MangaDetailViewModel(
            container.mangaRepository,
            container.chapterRepository,
            container.categoryRepository
        )
        val searchVm = SearchViewModel(
            mangaRepository = container.mangaRepository,
            categoryRepository = container.categoryRepository,
            sourceEngine = container.sourceEngine,
            searchHistoryRepository = container.searchHistoryRepository
        )

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            launch { libraryVm.libraryState.collect {} }
            launch { libraryVm.categories.collect {} }
            launch { searchVm.uiState.collect {} }
        }

        libraryVm.createCategory("Cyberpunk")
        libraryVm.createCategory("Slice of Life")
        val cats = libraryVm.categories.first { it.size >= 2 }
        val cyberpunkId = cats.first { it.name == "Cyberpunk" }.id
        val sliceId = cats.first { it.name == "Slice of Life" }.id

        val idBeta = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "k-beta",
                title = "Beta Echo",
                timestampMillis = 1_000L
            )
        )
        val idAlpha = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = remoteSource.sourceId,
                sourceMangaKey = "k-alpha",
                title = "Alpha Dawn",
                timestampMillis = 3_000L
            )
        )
        val idGamma = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "k-gamma",
                title = "Gamma Station",
                timestampMillis = 2_000L
            )
        )

        // Add chapters so unread count differs: Gamma has 3 unread, Beta has 1 unread, Alpha has 0 unread
        val chBeta = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(idBeta, "b1", 1.0, "Ch 1", "u://b1", pageCount = 10)
        )
        repeat(3) { idx ->
            container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(idGamma, "g$idx", (idx + 1).toDouble(), "Ch ${idx + 1}", "u://g$idx", pageCount = 10)
            )
        }
        // Mark last read order: Beta read later than Gamma
        container.readingProgressRepository.recordProgress(
            mangaId = idBeta,
            chapterId = chBeta,
            currentPage = 2,
            totalPages = 10,
            lastReadAt = 50_000L
        )

        detailVm.setCategoriesForManga(idAlpha, setOf(cyberpunkId))
        detailVm.setCategoriesForManga(idBeta, setOf(sliceId))
        detailVm.setCategoriesForManga(idGamma, setOf(cyberpunkId))

        // Wait until all 3 manga + categories + progress are reflected in SearchViewModel
        searchVm.uiState.first {
            it is UiLoadState.Success &&
                it.data.localMatches.size == 3 &&
                it.data.localMatches.firstOrNull { m -> m.id == idAlpha }?.categories?.contains("Cyberpunk") == true &&
                it.data.localMatches.firstOrNull { m -> m.id == idGamma }?.categories?.contains("Cyberpunk") == true &&
                it.data.localMatches.firstOrNull { m -> m.id == idBeta }?.lastReadAtMillis == 50_000L
        }

        // Source filter: LOCAL -> Beta Echo & Gamma Station
        searchVm.selectSourceFilter(MangaSource.LOCAL_SOURCE_ID)
        var state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.selectedSourceId == MangaSource.LOCAL_SOURCE_ID
        } as UiLoadState.Success).data
        assertEquals(setOf("Beta Echo", "Gamma Station"), state.localMatches.map { it.title }.toSet())

        // Source filter: REMOTE_ALPHA -> Alpha Dawn
        searchVm.selectSourceFilter(remoteSource.sourceId)
        state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.selectedSourceId == remoteSource.sourceId
        } as UiLoadState.Success).data
        assertEquals(listOf("Alpha Dawn"), state.localMatches.map { it.title })

        // Clear source filter and filter by category "Cyberpunk"
        searchVm.selectSourceFilter(null)
        searchVm.selectCategoryFilter("Cyberpunk")
        state = (searchVm.uiState.first {
            it is UiLoadState.Success &&
                it.data.selectedSourceId == null &&
                it.data.selectedCategoryName == "Cyberpunk"
        } as UiLoadState.Success).data
        assertEquals(setOf("Alpha Dawn", "Gamma Station"), state.localMatches.map { it.title }.toSet())

        // Clear category filter and test all sort options
        searchVm.selectCategoryFilter(null)

        searchVm.selectSortOption(LibrarySortOption.TITLE)
        state = (searchVm.uiState.first {
            it is UiLoadState.Success &&
                it.data.selectedCategoryName == null &&
                it.data.sortOption == LibrarySortOption.TITLE
        } as UiLoadState.Success).data
        assertEquals(listOf("Alpha Dawn", "Beta Echo", "Gamma Station"), state.localMatches.map { it.title })

        searchVm.selectSortOption(LibrarySortOption.DATE_ADDED)
        state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.sortOption == LibrarySortOption.DATE_ADDED
        } as UiLoadState.Success).data
        assertEquals(listOf("Alpha Dawn", "Gamma Station", "Beta Echo"), state.localMatches.map { it.title })

        searchVm.selectSortOption(LibrarySortOption.LAST_READ)
        state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.sortOption == LibrarySortOption.LAST_READ
        } as UiLoadState.Success).data
        assertEquals("Beta Echo", state.localMatches.first().title)

        searchVm.selectSortOption(LibrarySortOption.UNREAD_COUNT)
        state = (searchVm.uiState.first {
            it is UiLoadState.Success && it.data.sortOption == LibrarySortOption.UNREAD_COUNT
        } as UiLoadState.Success).data
        assertEquals(listOf("Gamma Station", "Beta Echo", "Alpha Dawn"), state.localMatches.map { it.title })

        collectJob.cancel()
    }

    @Test
    fun `search history deduplicates, deletes single entry, clears all, and persists across restart`() = runTest {
        val repo1 = FileSearchHistoryRepository(historyFile, testDispatchers)
        repo1.recordQuery("  Nebula ")
        repo1.recordQuery("Starlight")
        repo1.recordQuery("nebula")

        val queries1 = repo1.observeRecentQueries().first()
        assertEquals(listOf("nebula", "Starlight"), queries1)

        // Simulate app restart with brand-new repository instance pointing to the same file
        val repo2 = FileSearchHistoryRepository(historyFile, testDispatchers)
        assertEquals(listOf("nebula", "Starlight"), repo2.observeRecentQueries().first())

        repo2.removeQuery("Starlight")
        assertEquals(listOf("nebula"), repo2.observeRecentQueries().first())

        repo2.clearHistory()
        assertTrue(repo2.observeRecentQueries().first().isEmpty())

        val repo3 = FileSearchHistoryRepository(historyFile, testDispatchers)
        assertTrue(repo3.observeRecentQueries().first().isEmpty())
    }

    @Test
    fun `disabling remote source via SourceManagerViewModel excludes it from SearchViewModel and marks DISABLED`() = runTest {
        val baseUrl = "https://disabled-test.example.org"
        val sourceId = "TOGGLE_SOURCE"
        container.sourceEngine.registerConnector(
            AuthorizedJsonSourceConnector(
                metadata = SourceMetadata(
                    sourceId = sourceId,
                    name = "Toggle Source",
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    baseUrl = baseUrl
                ),
                httpTransport = fakeTransport
            )
        )
        container.sourceEngine.syncRegisteredSources()

        fakeTransport.register("$baseUrl/health") {
            SourceHttpResponse(200, """{"status":"ok"}""")
        }
        var remoteCalls = 0
        fakeTransport.register("$baseUrl/catalog/search?q=prism&page=1&limit=20") {
            remoteCalls++
            SourceHttpResponse(
                200,
                """{"items":[{"key":"p1","title":"Prism Gate"}],"page":1,"has_next_page":false}"""
            )
        }

        val sourceManagerVm = SourceManagerViewModel(
            sourceEngine = container.sourceEngine,
            sourceRepository = container.mangaSourceRepository,
            httpTransport = fakeTransport
        )
        val searchVm = SearchViewModel(
            mangaRepository = container.mangaRepository,
            categoryRepository = container.categoryRepository,
            sourceEngine = container.sourceEngine,
            searchHistoryRepository = container.searchHistoryRepository
        )

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            launch { sourceManagerVm.uiState.collect {} }
            launch { searchVm.uiState.collect {} }
        }

        // Initially enabled -> remote hit returns
        searchVm.submitSearch("prism")
        val initialState = searchVm.uiState.first {
            it is UiLoadState.Success && it.data.remoteHits.isNotEmpty()
        } as UiLoadState.Success
        assertEquals(1, initialState.data.remoteHits.size)
        assertEquals(1, remoteCalls)

        // Disable via SourceManagerViewModel
        sourceManagerVm.setSourceEnabled(sourceId, false)
        val smState = sourceManagerVm.uiState.first { state ->
            state is UiLoadState.Success &&
                state.data.entries.firstOrNull { it.metadata.sourceId == sourceId }?.availability?.state ==
                SourceHealthState.DISABLED
        } as UiLoadState.Success
        val disabledEntry = smState.data.entries.first { it.metadata.sourceId == sourceId }
        assertFalse(disabledEntry.configuration.isEnabled)
        assertEquals(SourceHealthState.DISABLED, disabledEntry.availability?.state)

        // Search again -> disabled source is NOT queried and returns 0 remote hits
        searchVm.submitSearch("prism")
        val afterDisable = searchVm.uiState.first { state ->
            state is UiLoadState.Success &&
                !state.data.isSearchingRemote &&
                state.data.remoteHits.isEmpty()
        } as UiLoadState.Success
        assertTrue(afterDisable.data.remoteHits.isEmpty())
        assertEquals(1, remoteCalls)

        collectJob.cancel()
    }

    private class ScriptedHttpTransport : SourceHttpTransport {
        private val handlers = mutableMapOf<String, suspend () -> SourceHttpResponse>()

        fun register(url: String, handler: suspend () -> SourceHttpResponse) {
            handlers[url] = handler
        }

        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long
        ): SourceHttpResponse {
            val handler = handlers[url] ?: return SourceHttpResponse(404, "Not Found: $url")
            return handler()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase7SearchAndSourceManagerUiTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `navigates from SearchScreen to SourceManagerScreen, checks status, toggles switch, and searches remote to library`() {
        val app = composeRule.activity.application as MangaFlowApplication
        val fakeTransport = object : SourceHttpTransport {
            override suspend fun get(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long
            ): SourceHttpResponse = when {
                url.endsWith("/health") -> SourceHttpResponse(200, """{"status":"ok","message":"Healthy"}""")
                url.contains("/catalog/search") -> SourceHttpResponse(
                    200,
                    """{"items":[{"key":"sky-1","title":"Skyline Relay","author":"K. Mori","genres":["Action"]}],"page":1,"has_next_page":false}"""
                )
                url.endsWith("/manga/sky-1") -> SourceHttpResponse(
                    200,
                    """{"key":"sky-1","title":"Skyline Relay","author":"K. Mori","description":"Authorized catalog series","genres":["Action"]}"""
                )
                url.endsWith("/manga/sky-1/chapters") -> SourceHttpResponse(
                    200,
                    """{"chapters":[{"key":"sky-ch1","chapter_number":1,"title":"Chapter 1","page_count":10}]}"""
                )
                else -> SourceHttpResponse(404, "Not found")
            }
        }

        val testContainer = DefaultAppContainer(
            context = app,
            httpTransportOverride = fakeTransport,
            searchHistoryFileOverride = File(tempFolder.root, "ui_search_history.json"),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        testContainer.sourceEngine.registerConnector(
            AuthorizedJsonSourceConnector(
                metadata = SourceMetadata(
                    sourceId = "OPEN_MANGA",
                    name = "Open Manga Catalog",
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    languageCode = "en",
                    baseUrl = "https://openmanga.example.org/api"
                ),
                httpTransport = fakeTransport
            )
        )
        runBlocking {
            testContainer.sourceEngine.syncRegisteredSources()
        }
        app.container = testContainer

        try {
            // 1. Open Search tab and submit search for "Skyline" -> verify remote catalog hit & Add to Library
            composeRule.onNodeWithTag("nav_tab_search").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("search_open_source_manager_button").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("search_query_input").performTextInput("Skyline")
            composeRule.onNodeWithTag("search_query_input").performImeAction()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("search_add_to_library_OPEN_MANGA_sky-1")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("search_add_to_library_OPEN_MANGA_sky-1").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("search_in_library_OPEN_MANGA_sky-1")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // Verify recent search history chip was persisted and rendered
            composeRule.onNodeWithTag("search_history_chip_Skyline").assertIsDisplayed()

            // 2. Navigate to SourceManagerScreen from SearchScreen top bar button
            composeRule.onNodeWithTag("search_open_source_manager_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("screen_source_manager").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("screen_source_manager").assertIsDisplayed()
            composeRule.onNodeWithTag("mangaflow_bottom_bar").assertDoesNotExist()

            // Verify LOCAL and OPEN_MANGA sources are displayed
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_card_OPEN_MANGA").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_card_LOCAL").assertIsDisplayed()
            composeRule.onNodeWithTag("source_toggle_OPEN_MANGA").assertIsOn()

            // 3. Check availability status -> AVAILABLE badge appears
            composeRule.onNodeWithTag("source_check_status_OPEN_MANGA").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("AVAILABLE", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // 4. Toggle source switch OFF -> switch off and DISABLED badge appears
            composeRule.onNodeWithTag("source_toggle_OPEN_MANGA").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("DISABLED", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_toggle_OPEN_MANGA").assertIsOff()

            // 5. Navigate back to SearchScreen -> Library tab shows added Skyline Relay
            composeRule.onNodeWithTag("nav_back_button").performClick()
            composeRule.onNodeWithTag("screen_search").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Skyline Relay").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Skyline Relay").assertIsDisplayed()
        } finally {
            composeRule.activityRule.scenario.close()
            testContainer.database.close()
        }
    }
}
