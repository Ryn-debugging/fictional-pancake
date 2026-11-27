package com.mangaflow.app.data.source

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.MainDispatcherRule
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMangaIdentity
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.presentation.reader.ReaderViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase6SourceEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider
    private lateinit var fakeTransport: ScriptedHttpTransport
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
        container = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            httpTransportOverride = fakeTransport,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
    }

    @After
    fun tearDown() {
        container.database.close()
    }

    @Test
    fun `source registration identifies built-in LOCAL and syncs multiple authorized connectors into Room`() = runTest {
        val alphaConnector = createAuthorizedConnector(
            sourceId = "OPEN_COMICS_EN",
            name = "Open Comics EN",
            languageCode = "en",
            baseUrl = "https://catalog-en.example.org/api"
        )
        val betaConnector = createAuthorizedConnector(
            sourceId = "OPEN_COMICS_ID",
            name = "Open Comics ID",
            languageCode = "id",
            baseUrl = "https://catalog-id.example.org/api"
        )

        val engine = container.sourceEngine
        assertEquals(listOf(MangaSource.LOCAL_SOURCE_ID), engine.getRegisteredConnectors().map { it.metadata.sourceId })
        assertFalse("Built-in LOCAL source cannot be unregistered", engine.unregisterConnector(MangaSource.LOCAL_SOURCE_ID))

        engine.registerConnector(alphaConnector)
        engine.registerConnector(betaConnector)
        engine.syncRegisteredSources()

        val registeredIds = engine.getRegisteredConnectors().map { it.metadata.sourceId }
        assertEquals(listOf("LOCAL", "OPEN_COMICS_EN", "OPEN_COMICS_ID"), registeredIds)

        val dbSources = container.mangaSourceRepository.observeSources(onlyEnabled = false).first()
        assertEquals(3, dbSources.size)
        assertEquals(SourceKind.LOCAL, dbSources.first { it.sourceId == "LOCAL" }.kind)
        assertEquals(SourceKind.AUTHORIZED_REMOTE, dbSources.first { it.sourceId == "OPEN_COMICS_EN" }.kind)
        assertEquals(SourceKind.AUTHORIZED_REMOTE, dbSources.first { it.sourceId == "OPEN_COMICS_ID" }.kind)

        val entries = engine.observeSourceCatalogEntries().first()
        assertEquals(3, entries.size)
        assertTrue(entries.first { it.metadata.sourceId == "LOCAL" }.metadata.isBuiltIn)

        // Dynamic remote connector can be unregistered cleanly
        assertTrue(engine.unregisterConnector("OPEN_COMICS_ID"))
        assertEquals(null, engine.getConnector("OPEN_COMICS_ID"))
        assertEquals(listOf("LOCAL", "OPEN_COMICS_EN"), engine.getRegisteredConnectors().map { it.metadata.sourceId })
    }

    @Test
    fun `full authorized remote workflow searches, fetches details, caches in Room, and opens pages in ReaderViewModel`() = runTest {
        val baseUrl = "https://catalog.example.org/v1"
        val sourceId = "AUTHORIZED_ALPHA"
        val connector = createAuthorizedConnector(
            sourceId = sourceId,
            name = "Authorized Alpha",
            languageCode = "en",
            baseUrl = baseUrl
        )
        container.sourceEngine.registerConnector(connector)
        container.sourceEngine.syncRegisteredSources()

        fakeTransport.register("$baseUrl/health") {
            SourceHttpResponse(200, """{"status":"ok","message":"Catalog healthy"}""")
        }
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
                      "description": "Authorized sci-fi serial.",
                      "cover_url": "https://cdn.example.org/eclipse/cover.webp",
                      "genres": ["Sci-Fi", "Mystery"],
                      "status": "Ongoing",
                      "ignored_extra_field": true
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
                  "description": "Authorized sci-fi serial — full synopsis.",
                  "cover_url": "https://cdn.example.org/eclipse/cover.webp",
                  "genres": ["Sci-Fi", "Mystery"],
                  "status": "Ongoing"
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
                    {
                      "key": "ep-ch-2",
                      "chapter_number": 2.0,
                      "title": "Chapter 2 — Signal",
                      "published_at": 1700002000,
                      "page_count": 2,
                      "content_url": "https://cdn.example.org/eclipse/ch2"
                    },
                    {
                      "key": "ep-ch-1",
                      "chapter_number": 1.0,
                      "title": "Chapter 1 — Orbit",
                      "published_at": 1700001000,
                      "page_count": 3,
                      "content_url": "https://cdn.example.org/eclipse/ch1"
                    }
                  ]
                }
                """.trimIndent()
            )
        }
        fakeTransport.register("$baseUrl/chapters/ep-ch-1/pages") {
            SourceHttpResponse(
                200,
                """
                {
                  "pages": [
                    {"index": 1, "url": "https://cdn.example.org/eclipse/ch1/02.webp"},
                    {"index": 0, "url": "https://cdn.example.org/eclipse/ch1/01.webp"},
                    {"index": 2, "url": "https://cdn.example.org/eclipse/ch1/03.webp"}
                  ]
                }
                """.trimIndent()
            )
        }
        fakeTransport.register("$baseUrl/chapters/ep-ch-2/pages") {
            SourceHttpResponse(
                200,
                """
                {
                  "pages": [
                    {"index": 0, "url": "https://cdn.example.org/eclipse/ch2/01.webp"},
                    {"index": 1, "url": "https://cdn.example.org/eclipse/ch2/02.webp"}
                  ]
                }
                """.trimIndent()
            )
        }

        // 1. Check availability
        val health = container.sourceEngine.checkSourceAvailability(sourceId)
        assertEquals(SourceHealthState.AVAILABLE, health.state)
        assertEquals("Catalog healthy", health.message)

        // 2. Search across enabled sources
        val searchOutcomes = container.sourceEngine.searchAllEnabledSources(SourceSearchQuery(query = "eclipse"))
        val remoteOutcome = searchOutcomes.first { it.metadata.sourceId == sourceId }
        val searchPage = (remoteOutcome.result as AppResult.Success).data
        assertEquals(1, searchPage.items.size)
        assertEquals("Eclipse Protocol", searchPage.items.first().title)

        // 3. Fetch details & chapters and persist non-destructively in Room
        val cachedRes = container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceId,
            sourceMangaKey = "series-eclipse",
            addToLibrary = true
        )
        assertTrue("Expected cache success, got $cachedRes", cachedRes is AppResult.Success)
        val cached = (cachedRes as AppResult.Success).data
        assertEquals(2, cached.chapters.size)
        assertEquals(listOf("ep-ch-1", "ep-ch-2"), cached.chapters.map { it.sourceChapterKey })

        val storedManga = container.mangaRepository.getMangaById(cached.mangaId)
        assertNotNull(storedManga)
        assertEquals(sourceId, storedManga?.sourceId)
        assertEquals("series-eclipse", storedManga?.sourceMangaKey)
        assertEquals(listOf("Sci-Fi", "Mystery"), storedManga?.categories)

        val storedChapters = container.chapterRepository.observeChaptersForManga(cached.mangaId).first()
        assertEquals(2, storedChapters.size)
        assertEquals(ChapterSourceFormat.REMOTE, storedChapters.first().sourceFormat)
        assertEquals("ep-ch-1", storedChapters.first().sourceChapterKey)

        // 4. Open remote chapter inside ReaderViewModel -> resolves ordered DirectUri pages
        val readerVm = ReaderViewModel(
            mangaRepository = container.mangaRepository,
            chapterRepository = container.chapterRepository,
            readingProgressRepository = container.readingProgressRepository,
            chapterPageLoader = container.chapterPageLoader,
            sourceEngine = container.sourceEngine
        )
        val sessionState = readerVm.observeSession(
            mangaId = cached.mangaId,
            chapterId = storedChapters.first().id
        ).first { it != null } as UiLoadState.Success

        assertEquals("Eclipse Protocol", sessionState.data.mangaTitle)
        assertEquals(3, sessionState.data.totalPages)
        assertEquals(
            listOf(
                "https://cdn.example.org/eclipse/ch1/01.webp",
                "https://cdn.example.org/eclipse/ch1/02.webp",
                "https://cdn.example.org/eclipse/ch1/03.webp"
            ),
            sessionState.data.pages.map { (it as ReaderPageSource.DirectUri).uri }
        )
        assertEquals(storedChapters[1].id, sessionState.data.nextChapterId)
    }

    @Test
    fun `LOCAL connector searches and streams locally imported CBZ chapters through the unified connector interface`() = runTest {
        val cbzFile = createSampleCbzFile(
            fileName = "Monsoon_Sketch_Ch1.cbz",
            series = "Monsoon Sketch",
            chapterTitle = "Chapter 1 — Rain Window",
            pageCount = 2
        )
        val importRes = container.localImportRepository.importDocuments(listOf(Uri.fromFile(cbzFile)))
        assertTrue(importRes is AppResult.Success)

        val localStatus = container.sourceEngine.checkSourceAvailability(MangaSource.LOCAL_SOURCE_ID)
        assertEquals(SourceHealthState.AVAILABLE, localStatus.state)

        val localSearch = container.sourceEngine.searchSource(
            sourceId = MangaSource.LOCAL_SOURCE_ID,
            query = SourceSearchQuery(query = "Monsoon")
        )
        assertTrue(localSearch is AppResult.Success)
        val localItems = (localSearch as AppResult.Success).data.items
        assertEquals(1, localItems.size)
        val identity = localItems.first().identity
        assertEquals(MangaSource.LOCAL_SOURCE_ID, identity.sourceId)

        val chapters = (container.sourceEngine.getConnector(MangaSource.LOCAL_SOURCE_ID)!!
            .getChapterList(identity.normalizedMangaKey, SourceConfiguration(MangaSource.LOCAL_SOURCE_ID))
            as AppResult.Success).data
        assertEquals(1, chapters.size)

        val pages = (container.sourceEngine.getChapterPages(
            sourceId = MangaSource.LOCAL_SOURCE_ID,
            sourceChapterKey = chapters.first().sourceChapterKey
        ) as AppResult.Success).data
        assertEquals(2, pages.size)
        assertTrue(pages.first().imageUrlOrUri.endsWith("#page_1.png"))
    }

    @Test
    fun `handles timeouts, network failures, HTTP errors, and disabled sources safely with typed SourceErrors`() = runTest {
        val baseUrl = "https://unstable.example.org"
        val sourceId = "UNSTABLE_SOURCE"
        val connector = createAuthorizedConnector(
            sourceId = sourceId,
            name = "Unstable Source",
            languageCode = "en",
            baseUrl = baseUrl
        )
        container.sourceEngine.registerConnector(connector)
        container.sourceEngine.syncRegisteredSources()

        // 1. Slow response exceeding configured timeoutMillis -> SourceError.Timeout
        container.sourceEngine.updateConfiguration(
            SourceConfiguration(sourceId = sourceId, isEnabled = true, timeoutMillis = 50L)
        )
        fakeTransport.register("$baseUrl/catalog/search?q=slow&page=1&limit=20") {
            delay(400L)
            SourceHttpResponse(200, """{"items":[]}""")
        }
        val timeoutErr = container.sourceEngine.searchSource(sourceId, SourceSearchQuery("slow")) as AppResult.Error
        assertTrue(
            "Expected SourceError.Timeout, got ${timeoutErr.sourceErrorOrNull()}",
            timeoutErr.sourceErrorOrNull() is SourceError.Timeout
        )

        // SocketTimeoutException also maps to SourceError.Timeout & TIMEOUT health state
        fakeTransport.register("$baseUrl/health") {
            throw SocketTimeoutException("Read timed out")
        }
        assertEquals(
            SourceHealthState.TIMEOUT,
            container.sourceEngine.checkSourceAvailability(sourceId).state
        )

        // 2. UnknownHostException / IOException -> SourceError.NetworkError & OFFLINE health state
        container.sourceEngine.updateConfiguration(
            SourceConfiguration(sourceId = sourceId, isEnabled = true, timeoutMillis = 2_000L)
        )
        fakeTransport.register("$baseUrl/health") {
            throw UnknownHostException("Unable to resolve host")
        }
        assertEquals(
            SourceHealthState.OFFLINE,
            container.sourceEngine.checkSourceAvailability(sourceId).state
        )
        fakeTransport.register("$baseUrl/manga/s1") {
            throw IOException("Connection reset by peer")
        }
        val netErr = container.sourceEngine.fetchAndCacheMangaDetails(sourceId, "s1") as AppResult.Error
        assertTrue(netErr.sourceErrorOrNull() is SourceError.NetworkError)

        // 3. HTTP 401 -> SourceError.Unauthorized & UNAUTHORIZED health state
        fakeTransport.register("$baseUrl/health") {
            SourceHttpResponse(401, """{"error":"invalid token"}""")
        }
        assertEquals(
            SourceHealthState.UNAUTHORIZED,
            container.sourceEngine.checkSourceAvailability(sourceId).state
        )
        fakeTransport.register("$baseUrl/catalog/search?q=auth&page=1&limit=20") {
            SourceHttpResponse(401, "Unauthorized")
        }
        val authErr = container.sourceEngine.searchSource(sourceId, SourceSearchQuery("auth")) as AppResult.Error
        assertTrue(authErr.sourceErrorOrNull() is SourceError.Unauthorized)

        // 4. HTTP 503 -> SourceError.HttpStatusError(503)
        fakeTransport.register("$baseUrl/catalog/search?q=down&page=1&limit=20") {
            SourceHttpResponse(503, "Service Unavailable")
        }
        val httpErr = container.sourceEngine.searchSource(sourceId, SourceSearchQuery("down")) as AppResult.Error
        val statusError = httpErr.sourceErrorOrNull() as? SourceError.HttpStatusError
        assertNotNull(statusError)
        assertEquals(503, statusError?.code)

        // 5. Disabled source guard -> SourceError.SourceDisabled & excluded from searchAllEnabledSources
        container.sourceEngine.updateConfiguration(
            SourceConfiguration(sourceId = sourceId, isEnabled = false)
        )
        val disabledErr = container.sourceEngine.searchSource(sourceId, SourceSearchQuery("any")) as AppResult.Error
        assertTrue(disabledErr.sourceErrorOrNull() is SourceError.SourceDisabled)
        assertEquals(
            SourceHealthState.DISABLED,
            container.sourceEngine.checkSourceAvailability(sourceId).state
        )
        val enabledSearchIds = container.sourceEngine.searchAllEnabledSources(SourceSearchQuery("any"))
            .map { it.metadata.sourceId }
        assertFalse(enabledSearchIds.contains(sourceId))
    }

    @Test
    fun `rejects malformed JSON, truncated payloads, and missing mandatory fields with InvalidPayload without crashing`() = runTest {
        val baseUrl = "https://malformed.example.org"
        val sourceId = "MALFORMED_SOURCE"
        container.sourceEngine.registerConnector(
            createAuthorizedConnector(
                sourceId = sourceId,
                name = "Malformed Source",
                languageCode = "en",
                baseUrl = baseUrl
            )
        )
        container.sourceEngine.syncRegisteredSources()

        // Truncated JSON on health check -> INVALID_RESPONSE
        fakeTransport.register("$baseUrl/health") {
            SourceHttpResponse(200, """{"status": "ok"""")
        }
        assertEquals(
            SourceHealthState.INVALID_RESPONSE,
            container.sourceEngine.checkSourceAvailability(sourceId).state
        )

        // Non-JSON HTML error page returned with HTTP 200 -> SourceError.InvalidPayload
        fakeTransport.register("$baseUrl/catalog/search?q=html&page=1&limit=20") {
            SourceHttpResponse(200, "<html><body>Maintenance</body></html>")
        }
        val htmlErr = container.sourceEngine.searchSource(sourceId, SourceSearchQuery("html")) as AppResult.Error
        assertTrue(htmlErr.sourceErrorOrNull() is SourceError.InvalidPayload)

        // Valid JSON missing mandatory 'title' field -> SourceError.InvalidPayload
        fakeTransport.register("$baseUrl/manga/broken-item") {
            SourceHttpResponse(200, """{"key":"broken-item","author":"No Title"}""")
        }
        val missingTitleErr = container.sourceEngine.fetchAndCacheMangaDetails(sourceId, "broken-item") as AppResult.Error
        assertTrue(missingTitleErr.sourceErrorOrNull() is SourceError.InvalidPayload)

        // Valid JSON missing mandatory 'pages' array -> SourceError.InvalidPayload
        fakeTransport.register("$baseUrl/chapters/broken-ch/pages") {
            SourceHttpResponse(200, """{"wrong_field":[]}""")
        }
        val missingPagesErr = container.sourceEngine.getChapterPages(sourceId, "broken-ch") as AppResult.Error
        assertTrue(missingPagesErr.sourceErrorOrNull() is SourceError.InvalidPayload)
    }

    @Test
    fun `multiple sources isolate identical external manga keys without overwriting metadata, chapters, or health`() = runTest {
        val sourceEnId = "OPEN_COMICS_EN"
        val sourceIdId = "OPEN_COMICS_ID"
        val enBase = "https://en.example.org"
        val idBase = "https://id.example.org"

        container.sourceEngine.registerConnector(
            createAuthorizedConnector(sourceEnId, "Open Comics EN", "en", enBase)
        )
        container.sourceEngine.registerConnector(
            createAuthorizedConnector(sourceIdId, "Open Comics ID", "id", idBase)
        )
        container.sourceEngine.syncRegisteredSources()

        // Both sources use the exact same external manga key: "manga-001"
        val sharedExternalKey = "manga-001"
        assertNotEquals(
            SourceMangaIdentity.of(sourceEnId, sharedExternalKey),
            SourceMangaIdentity.of(sourceIdId, sharedExternalKey)
        )

        // Also seed a LOCAL manga using the exact same sourceMangaKey = "manga-001"
        val localMangaId = container.mangaRepository.upsertManga(
            com.mangaflow.app.domain.model.MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = sharedExternalKey,
                title = "Local Manga 001",
                author = "Local Author"
            )
        )

        fakeTransport.register("$enBase/health") {
            SourceHttpResponse(200, """{"status":"ok"}""")
        }
        fakeTransport.register("$idBase/health") {
            SourceHttpResponse(503, "Down for maintenance")
        }

        fakeTransport.register("$enBase/manga/$sharedExternalKey") {
            SourceHttpResponse(200, """{"key":"manga-001","title":"Harbor Story (EN)","author":"Kenji"}""")
        }
        fakeTransport.register("$enBase/manga/$sharedExternalKey/chapters") {
            SourceHttpResponse(
                200,
                """{"chapters":[{"key":"ch-1","chapter_number":1,"title":"EN Chapter 1","page_count":15}]}"""
            )
        }

        fakeTransport.register("$idBase/manga/$sharedExternalKey") {
            SourceHttpResponse(200, """{"key":"manga-001","title":"Kisah Pelabuhan (ID)","author":"Bima"}""")
        }
        fakeTransport.register("$idBase/manga/$sharedExternalKey/chapters") {
            SourceHttpResponse(
                200,
                """{"chapters":[{"key":"ch-1","chapter_number":1,"title":"ID Bab 1","page_count":18},{"key":"ch-2","chapter_number":2,"title":"ID Bab 2","page_count":20}]}"""
            )
        }

        val enStatus = container.sourceEngine.checkSourceAvailability(sourceEnId)
        val idStatus = container.sourceEngine.checkSourceAvailability(sourceIdId)
        assertEquals(SourceHealthState.AVAILABLE, enStatus.state)
        assertEquals(SourceHealthState.ERROR, idStatus.state)

        val enCached = (container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceEnId,
            sourceMangaKey = sharedExternalKey,
            addToLibrary = true
        ) as AppResult.Success).data
        val idCached = (container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceIdId,
            sourceMangaKey = sharedExternalKey,
            addToLibrary = true
        ) as AppResult.Success).data

        // All 3 records (LOCAL, OPEN_COMICS_EN, OPEN_COMICS_ID) retain independent surrogate IDs and chapters
        assertEquals(3, setOf(localMangaId, enCached.mangaId, idCached.mangaId).size)

        val localItem = container.mangaRepository.getMangaById(localMangaId)!!
        val enItem = container.mangaRepository.getMangaById(enCached.mangaId)!!
        val idItem = container.mangaRepository.getMangaById(idCached.mangaId)!!

        assertEquals("Local Manga 001", localItem.title)
        assertEquals("Harbor Story (EN)", enItem.title)
        assertEquals("Kisah Pelabuhan (ID)", idItem.title)
        assertEquals(0, enItem.totalChapters.let { container.chapterRepository.observeChaptersForManga(localMangaId).first().size })
        assertEquals(listOf("EN Chapter 1"), container.chapterRepository.observeChaptersForManga(enCached.mangaId).first().map { it.title })
        assertEquals(listOf("ID Bab 1", "ID Bab 2"), container.chapterRepository.observeChaptersForManga(idCached.mangaId).first().map { it.title })

        // Re-fetching EN does not mutate ID or LOCAL records and preserves existing EN reading status/favorite
        container.mangaRepository.setFavorite(enCached.mangaId, true)
        container.mangaRepository.updateReadingStatus(enCached.mangaId, ReadingStatus.READING)
        val enRefetched = (container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceEnId,
            sourceMangaKey = sharedExternalKey,
            addToLibrary = true
        ) as AppResult.Success).data
        assertEquals(enCached.mangaId, enRefetched.mangaId)
        val enAfter = container.mangaRepository.getMangaById(enCached.mangaId)!!
        assertTrue(enAfter.isFavorite)
        assertEquals(ReadingStatus.READING, enAfter.status)
        assertEquals("Kisah Pelabuhan (ID)", container.mangaRepository.getMangaById(idCached.mangaId)?.title)
    }

    private fun createAuthorizedConnector(
        sourceId: String,
        name: String,
        languageCode: String,
        baseUrl: String
    ): AuthorizedJsonSourceConnector = AuthorizedJsonSourceConnector(
        metadata = SourceMetadata(
            sourceId = sourceId,
            name = name,
            kind = SourceKind.AUTHORIZED_REMOTE,
            languageCode = languageCode,
            baseUrl = baseUrl,
            version = "1.0.0",
            description = "Test authorized JSON catalog endpoint",
            supportsSearch = true,
            supportsFilters = true,
            isBuiltIn = false
        ),
        httpTransport = fakeTransport
    )

    private fun createSampleCbzFile(
        fileName: String,
        series: String,
        chapterTitle: String,
        pageCount: Int
    ): File {
        val file = File(tempFolder.root, fileName)
        val pngBytes = ByteArrayOutputStream().also { out ->
            val bmp = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(55, 115, 175))
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            bmp.recycle()
        }.toByteArray()

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("ComicInfo.xml"))
            zip.write(
                """
                <ComicInfo>
                    <Series>$series</Series>
                    <Title>$chapterTitle</Title>
                    <Number>1</Number>
                    <Writer>Haruka Takeda</Writer>
                </ComicInfo>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
            repeat(pageCount) { idx ->
                zip.putNextEntry(ZipEntry("page_${idx + 1}.png"))
                zip.write(pngBytes)
                zip.closeEntry()
            }
        }
        return file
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
