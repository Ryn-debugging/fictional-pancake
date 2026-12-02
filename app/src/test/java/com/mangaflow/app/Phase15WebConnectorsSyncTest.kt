package com.mangaflow.app

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.security.AesGcmSecretKeyCipher
import com.mangaflow.app.data.backup.DefaultBackupRestoreRepository
import com.mangaflow.app.data.backup.PersistentUserPreferencesRepository
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.CustomJsonMappingConnector
import com.mangaflow.app.data.source.connector.HtmlSelectorSourceConnector
import com.mangaflow.app.data.source.connector.MangaDexSourceConnector
import com.mangaflow.app.data.source.connector.OpdsCatalogSourceConnector
import com.mangaflow.app.data.source.network.InMemoryWebCookieBridge
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.UrlConnectionSourceHttpTransport
import com.mangaflow.app.data.sync.LibrarySyncDependencies
import com.mangaflow.app.data.sync.LibraryUpdateWorker
import com.mangaflow.app.domain.backup.BackupMergeStrategy
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.model.UpdateCheckPreferences
import com.mangaflow.app.domain.model.WatchedFolder
import com.mangaflow.app.domain.source.CustomJsonMappingConfig
import com.mangaflow.app.domain.source.HtmlSelectorConfig
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.presentation.browser.InAppBrowserScreen
import com.mangaflow.app.presentation.browser.isAllowedInAppBrowserUrl
import com.mangaflow.app.presentation.settings.SettingsActionUiState
import com.mangaflow.app.presentation.settings.SettingsScreen
import com.mangaflow.app.presentation.sourcemanager.SourceManagerScreen
import com.mangaflow.app.presentation.sourcemanager.SourceManagerUiState
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
class Phase15WebConnectorsSyncUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider
    private lateinit var testSecretKey: SecretKey

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dispatcher = mainDispatcherRule.testDispatcher
        testDispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        testSecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        LibraryUpdateWorker.testDependenciesProvider = null
    }

    @After
    fun tearDown() {
        LibraryUpdateWorker.testDependenciesProvider = null
    }

    private fun newContainer(
        transport: SourceHttpTransport,
        dbFile: File? = null
    ): DefaultAppContainer = DefaultAppContainer(
        context = context,
        dispatcherProvider = testDispatchers,
        httpTransportOverride = transport,
        searchHistoryFileOverride = File(tempFolder.root, "p15_hist_${System.nanoTime()}.json"),
        preferencesFileOverride = File(tempFolder.root, "p15_prefs_${System.nanoTime()}.json"),
        downloadsRootOverride = File(tempFolder.root, "p15_dl_${System.nanoTime()}"),
        thumbnailsRootOverride = File(tempFolder.root, "p15_thumb_${System.nanoTime()}"),
        credentialsFileOverride = File(tempFolder.root, "p15_cred_${System.nanoTime()}.enc"),
        credentialCipherOverride = AesGcmSecretKeyCipher(testSecretKey),
        databaseProvider = { ctx ->
            if (dbFile != null) {
                MangaFlowDatabase.buildPersistent(ctx, dbFile.absolutePath)
            } else {
                MangaFlowDatabase.buildInMemory(ctx)
            }
        }
    )

    @Test
    fun `MangaDexSourceConnector parses API v5 catalog, covers, chapters, and At-Home pages cleanly`() = runTest {
        val transport = RouteMockTransport { url, _, _, _ ->
            when {
                url.endsWith("/ping") -> SourceHttpResponse(200, "pong")
                url.contains("/manga?") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "result": "ok",
                      "total": 2,
                      "data": [
                        {
                          "id": "md-101",
                          "attributes": {
                            "title": {"en": "Galactic Atelier"},
                            "description": {"en": "Starlight apprentices."},
                            "status": "ongoing",
                            "tags": [{"attributes": {"name": {"en": "Sci-Fi"}}}]
                          },
                          "relationships": [
                            {"type": "author", "attributes": {"name": "A. Hoshino"}},
                            {"type": "cover_art", "attributes": {"fileName": "cover.jpg"}}
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
                url.contains("/manga/md-101?") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "result": "ok",
                      "data": {
                        "id": "md-101",
                        "attributes": {
                          "title": {"en": "Galactic Atelier"},
                          "description": {"en": "Full story description"},
                          "status": "ongoing",
                          "tags": [{"attributes": {"name": {"en": "Sci-Fi"}}}, {"attributes": {"name": {"en": "Slice of Life"}}}]
                        },
                        "relationships": [
                          {"type": "author", "attributes": {"name": "A. Hoshino"}},
                          {"type": "cover_art", "attributes": {"fileName": "cover.jpg"}}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                url.contains("/manga/md-101/feed") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "result": "ok",
                      "data": [
                        {
                          "id": "ch-2",
                          "attributes": {
                            "chapter": "2",
                            "title": "Orbit Exam",
                            "pages": 10,
                            "publishAt": "2026-02-02T10:00:00Z"
                          }
                        },
                        {
                          "id": "ch-ext",
                          "attributes": {
                            "chapter": "99",
                            "title": "External Stub",
                            "pages": 0,
                            "externalUrl": "https://external.example/read"
                          }
                        },
                        {
                          "id": "ch-1",
                          "attributes": {
                            "chapter": "1",
                            "title": "Arrival",
                            "pages": 2,
                            "publishAt": "2026-02-01T10:00:00Z"
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
                url.endsWith("/at-home/server/ch-1") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "result": "ok",
                      "baseUrl": "https://edge.mangadex.network",
                      "chapter": {
                        "hash": "abc123",
                        "data": ["01.png", "02.png"]
                      }
                    }
                    """.trimIndent()
                )
                url.endsWith("/at-home/server/ch-evil") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "result": "ok",
                      "baseUrl": "file:///etc",
                      "chapter": {"hash": "bad", "data": ["passwd"]}
                    }
                    """.trimIndent()
                )
                else -> SourceHttpResponse(404, "{}")
            }
        }

        val connector = MangaDexSourceConnector(httpTransport = transport)
        val config = SourceConfiguration(sourceId = MangaDexSourceConnector.DEFAULT_SOURCE_ID, isEnabled = true, maxPageSize = 1)

        val status = connector.checkAvailability(config)
        assertEquals(SourceHealthState.AVAILABLE, status.state)

        val search = connector.searchManga(SourceSearchQuery("Galactic"), config) as AppResult.Success
        assertEquals(1, search.data.items.size)
        assertTrue(search.data.hasNextPage)
        assertEquals("https://uploads.mangadex.org/covers/md-101/cover.jpg.256.jpg", search.data.items.first().coverUrl)

        val details = connector.getMangaDetails("md-101", config) as AppResult.Success
        assertEquals("A. Hoshino", details.data.author)
        assertEquals(listOf("Sci-Fi", "Slice of Life"), details.data.genres)
        assertEquals("https://uploads.mangadex.org/covers/md-101/cover.jpg.512.jpg", details.data.coverUrl)

        val chapters = connector.getChapterList("md-101", config) as AppResult.Success
        assertEquals(listOf("ch-1", "ch-2"), chapters.data.map { it.sourceChapterKey })

        val pages = connector.getPageList("ch-1", config) as AppResult.Success
        assertEquals(
            listOf(
                "https://edge.mangadex.network/data/abc123/01.png",
                "https://edge.mangadex.network/data/abc123/02.png"
            ),
            pages.data.map { it.imageUrlOrUri }
        )

        val evilPages = connector.getPageList("ch-evil", config) as AppResult.Error
        assertTrue(evilPages.sourceErrorOrNull() is SourceError.InvalidPayload)
    }

    @Test
    fun `OpdsCatalogSourceConnector parses Atom feeds, Basic auth, search, and OPDS-PSE page streaming`() = runTest {
        var capturedAuthHeader: String? = null
        val transport = RouteMockTransport { url, headers, _, accept ->
            capturedAuthHeader = headers["Authorization"]
            assertTrue(accept.contains("atom+xml"))
            when {
                url == "https://komga.example/opds/v1.2/catalog" -> SourceHttpResponse(
                    200,
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <feed xmlns="http://www.w3.org/2005/Atom">
                      <title>Komga Root</title>
                      <link rel="search" type="application/atom+xml" href="/opds/v1.2/search?q={searchTerms}" />
                      <entry>
                        <id>series-1</id>
                        <title>Mountain Echo</title>
                        <author><name>K. Taniguchi</name></author>
                        <link rel="subsection" type="application/atom+xml" href="/opds/v1.2/series/1" />
                        <link rel="http://opds-spec.org/image/thumbnail" href="/api/v1/series/1/thumbnail" />
                      </entry>
                    </feed>
                    """.trimIndent()
                )
                url.startsWith("https://komga.example/opds/v1.2/search?q=Echo") -> SourceHttpResponse(
                    200,
                    """
                    <feed xmlns="http://www.w3.org/2005/Atom">
                      <title>Search Results</title>
                      <entry>
                        <id>series-1</id>
                        <title>Mountain Echo</title>
                        <link rel="subsection" type="application/atom+xml" href="/opds/v1.2/series/1" />
                      </entry>
                    </feed>
                    """.trimIndent()
                )
                url == "https://komga.example/opds/v1.2/series/1" -> SourceHttpResponse(
                    200,
                    """
                    <feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemoi.org/opds-pse/ns">
                      <title>Mountain Echo</title>
                      <subtitle>Alpine expedition manga.</subtitle>
                      <entry>
                        <id>book-1</id>
                        <title>Chapter 1: Basecamp</title>
                        <link rel="http://opds-spec.org/acquisition"
                              href="/api/v1/books/1/pages/{pageNumber}"
                              type="image/jpeg"
                              pse:count="3" />
                      </entry>
                    </feed>
                    """.trimIndent()
                )
                else -> SourceHttpResponse(404, "<error/>")
            }
        }

        val connector = OpdsCatalogSourceConnector(
            sourceId = "komga",
            sourceName = "My Komga",
            baseUrl = "https://komga.example/opds/v1.2/catalog",
            httpTransport = transport
        )
        val config = SourceConfiguration(
            sourceId = "komga",
            isEnabled = true,
            apiKeyHeader = "reader:secret123"
        )

        val status = connector.checkAvailability(config)
        assertEquals(SourceHealthState.AVAILABLE, status.state)
        assertTrue(capturedAuthHeader?.startsWith("Basic ") == true)

        val search = connector.searchManga(SourceSearchQuery("Echo"), config) as AppResult.Success
        assertEquals(1, search.data.items.size)
        assertEquals("https://komga.example/opds/v1.2/series/1", search.data.items.first().identity.normalizedMangaKey)

        val chapters = connector.getChapterList("https://komga.example/opds/v1.2/series/1", config) as AppResult.Success
        assertEquals(1, chapters.data.size)
        assertEquals(3, chapters.data.first().pageCount)

        val pages = connector.getPageList(chapters.data.first().sourceChapterKey, config) as AppResult.Success
        assertEquals(
            listOf(
                "https://komga.example/api/v1/books/1/pages/0",
                "https://komga.example/api/v1/books/1/pages/1",
                "https://komga.example/api/v1/books/1/pages/2"
            ),
            pages.data.map { it.imageUrlOrUri }
        )
    }

    @Test
    fun `CustomJsonMappingConnector traverses nested dot-paths and validates image URLs`() = runTest {
        val customMapping = CustomJsonMappingConfig(
            searchEndpointTemplate = "{baseUrl}/v2/find?term={query}&p={page}",
            detailsEndpointTemplate = "{baseUrl}/v2/series/{mangaKey}",
            chaptersEndpointTemplate = "{baseUrl}/v2/series/{mangaKey}/feed",
            pagesEndpointTemplate = "{baseUrl}/v2/chapter/{chapterKey}/imgs",
            itemsPath = "data.series",
            mangaKeyField = "slug",
            mangaTitleField = "meta.name",
            mangaAuthorField = "meta.creator",
            coverUrlField = "art.poster",
            chaptersListPath = "payload.chapters",
            chapterKeyField = "cid",
            chapterNumberField = "num",
            chapterTitleField = "label",
            pagesListPath = "data.images",
            pageUrlField = "src"
        )
        val transport = RouteMockTransport { url, _, _, _ ->
            when {
                url.contains("/v2/find?") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "data": {
                        "series": [
                          {
                            "slug": "ink-blade",
                            "meta": {"name": "Ink & Blade", "creator": "R. Aoki"},
                            "art": {"poster": "/covers/ink.png"}
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
                url.endsWith("/v2/series/ink-blade/feed") -> SourceHttpResponse(
                    200,
                    """
                    {
                      "payload": {
                        "chapters": [{"cid": "c-01", "num": 1.0, "label": "First Stroke"}]
                      }
                    }
                    """.trimIndent()
                )
                url.endsWith("/v2/chapter/c-01/imgs") -> SourceHttpResponse(
                    200,
                    """
                    {"data": {"images": [{"src": "https://cdn.open.example/p1.webp"}]}}
                    """.trimIndent()
                )
                else -> SourceHttpResponse(404, "{}")
            }
        }
        val connector = CustomJsonMappingConnector(
            sourceId = "custom1",
            sourceName = "Open Custom Feed",
            baseUrl = "https://open.example",
            httpTransport = transport
        )
        val config = SourceConfiguration(
            sourceId = "custom1",
            isEnabled = true,
            connectorConfigJson = customMapping.toJsonString()
        )

        val search = connector.searchManga(SourceSearchQuery("ink"), config) as AppResult.Success
        assertEquals("https://open.example/covers/ink.png", search.data.items.first().coverUrl)

        val ch = connector.getChapterList("ink-blade", config) as AppResult.Success
        assertEquals("First Stroke", ch.data.first().title)

        val pg = connector.getPageList("c-01", config) as AppResult.Success
        assertEquals(listOf("https://cdn.open.example/p1.webp"), pg.data.map { it.imageUrlOrUri })
    }

    @Test
    fun `HtmlSelectorSourceConnector extracts Jsoup catalog and aborts immediately on Cloudflare or CAPTCHA gates`() = runTest {
        val requestCount = AtomicInteger(0)
        val htmlSite = "https://openreader.example"
        val transport = RouteMockTransport { url, _, cookiesEnabled, accept ->
            requestCount.incrementAndGet()
            assertTrue(cookiesEnabled)
            assertTrue(accept.contains("text/html"))
            when {
                url.contains("/search?") -> SourceHttpResponse(
                    200,
                    """
                    <html><body>
                      <div class="manga-item">
                        <a href="/series/windmill"><h3>Windmill Tales</h3></a>
                        <img data-src="https://openreader.example/img/wm.jpg" src="/placeholder.png" />
                      </div>
                      <a class="next" href="/search?page=2">Next</a>
                    </body></html>
                    """.trimIndent()
                )
                url == "$htmlSite/series/windmill" -> SourceHttpResponse(
                    200,
                    """
                    <html><body>
                      <h1>Windmill Tales</h1>
                      <span class="author">Studio Wind</span>
                      <p class="summary">Open comic about breezes.</p>
                      <div class="genres"><a>Fantasy</a><a>Adventure</a></div>
                      <ul class="chapters">
                        <li><a href="/read/windmill/ch-2">Chapter 2: Gust</a></li>
                        <li><a href="/read/windmill/ch-1">Chapter 1: Breeze</a></li>
                      </ul>
                    </body></html>
                    """.trimIndent()
                )
                url == "$htmlSite/read/windmill/ch-1" -> SourceHttpResponse(
                    200,
                    """
                    <html><body>
                      <div class="reader-pages">
                        <img data-src="https://openreader.example/pages/1.webp" />
                        <img src="/pages/2.webp" />
                      </div>
                    </body></html>
                    """.trimIndent()
                )
                url == "$htmlSite/cf-blocked" -> SourceHttpResponse(
                    statusCode = 403,
                    body = "<html><div class=\"cf-turnstile\"></div><p>Verify you are human</p></html>",
                    headers = mapOf("cf-mitigated" to "challenge")
                )
                url == "$htmlSite/recaptcha-blocked" -> SourceHttpResponse(
                    statusCode = 503,
                    body = "<html><form id=\"challenge-form\"><div class=\"g-recaptcha\"></div></form></html>"
                )
                else -> SourceHttpResponse(404, "Not found")
            }
        }

        val connector = HtmlSelectorSourceConnector(
            sourceId = "html_open",
            sourceName = "Open Reader Site",
            baseUrl = htmlSite,
            httpTransport = transport
        )
        val config = SourceConfiguration(
            sourceId = "html_open",
            isEnabled = true,
            useWebViewCookies = true,
            connectorConfigJson = HtmlSelectorConfig.DEFAULT_PRESET.toJsonString()
        )

        val search = connector.searchManga(SourceSearchQuery("Windmill"), config) as AppResult.Success
        assertEquals(1, search.data.items.size)
        assertFalse(search.data.hasNextPage)
        assertEquals("https://openreader.example/img/wm.jpg", search.data.items.first().coverUrl)

        val pagedSearch = connector.searchManga(
            SourceSearchQuery("Windmill"),
            config.copy(
                connectorConfigJson = HtmlSelectorConfig.DEFAULT_PRESET.copy(
                    searchUrlTemplate = "{baseUrl}/search?q={query}&page={page}"
                ).toJsonString()
            )
        ) as AppResult.Success
        assertTrue(pagedSearch.data.hasNextPage)

        val chapters = connector.getChapterList("https://openreader.example/series/windmill", config) as AppResult.Success
        assertEquals(listOf(1.0, 2.0), chapters.data.map { it.chapterNumber })

        val pages = connector.getPageList("https://openreader.example/read/windmill/ch-1", config) as AppResult.Success
        assertEquals(
            listOf(
                "https://openreader.example/pages/1.webp",
                "https://openreader.example/pages/2.webp"
            ),
            pages.data.map { it.imageUrlOrUri }
        )

        val beforeBlockedCount = requestCount.get()
        val cfError = connector.getMangaDetails("https://openreader.example/cf-blocked", config) as AppResult.Error
        assertTrue(cfError.sourceErrorOrNull() is SourceError.AccessBlocked)
        assertEquals(beforeBlockedCount + 1, requestCount.get())

        val captchaError = connector.getMangaDetails("https://openreader.example/recaptcha-blocked", config) as AppResult.Error
        assertTrue(captchaError.sourceErrorOrNull() is SourceError.AccessBlocked)
        assertEquals(beforeBlockedCount + 2, requestCount.get())
    }

    @Test
    fun `UrlConnectionSourceHttpTransport forwards WebView cookies same-origin only without User-Agent spoofing`() = runTest {
        val cookieBridge = InMemoryWebCookieBridge()
        cookieBridge.setCookieForUrl("https://site.example/login", "session_token=secret123; HttpOnly; Secure")

        val recordedHeadersByHost = mutableMapOf<String, Map<String, List<String>>>()
        val transport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            cookieBridge = cookieBridge,
            connectionOpener = { targetUrl ->
                object : HttpURLConnection(targetUrl) {
                    private val reqHeaders = mutableMapOf<String, MutableList<String>>()
                    override fun setRequestProperty(key: String?, value: String?) {
                        if (key != null && value != null) {
                            reqHeaders.getOrPut(key) { mutableListOf() }.add(value)
                        }
                    }

                    override fun connect() = Unit
                    override fun disconnect() = Unit
                    override fun usingProxy(): Boolean = false

                    override fun getResponseCode(): Int {
                        recordedHeadersByHost[url.host] = reqHeaders.mapValues { it.value.toList() }
                        return if (url.host == "site.example" && url.path == "/redirect-cdn") 302 else 200
                    }

                    override fun getHeaderField(name: String?): String? =
                        if (url.host == "site.example" && url.path == "/redirect-cdn" && name.equals("Location", true)) {
                            "https://cdn.external.example/page.json"
                        } else {
                            null
                        }

                    override fun getInputStream(): InputStream =
                        ByteArrayInputStream("{\"ok\":true}".toByteArray(StandardCharsets.UTF_8))
                }
            }
        )

        val directRes = transport.get(
            url = "https://site.example/catalog",
            headers = mapOf("Authorization" to "Bearer token-xyz"),
            timeoutMillis = 5_000L,
            allowLocalCleartextHttp = false,
            attachWebCookies = true,
            acceptHeader = "application/json"
        )
        assertEquals(200, directRes.statusCode)
        val siteHeaders = recordedHeadersByHost["site.example"]!!
        assertEquals(listOf("session_token=secret123"), siteHeaders["Cookie"])
        assertEquals(listOf("Bearer token-xyz"), siteHeaders["Authorization"])
        val sentUa = siteHeaders.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.singleOrNull()
            .orEmpty()
        assertTrue("Expected honest MangaFlow User-Agent, got '$sentUa'", sentUa.startsWith("MangaFlow/"))
        assertFalse(sentUa.contains("Mozilla", ignoreCase = true))
        assertFalse(sentUa.contains("Chrome", ignoreCase = true))
        assertFalse(sentUa.contains("Safari", ignoreCase = true))

        recordedHeadersByHost.clear()
        val redirectRes = transport.get(
            url = "https://site.example/redirect-cdn",
            headers = mapOf("Authorization" to "Bearer token-xyz"),
            timeoutMillis = 5_000L,
            allowLocalCleartextHttp = false,
            attachWebCookies = true,
            acceptHeader = "application/json"
        )
        assertEquals(200, redirectRes.statusCode)
        val cdnHeaders = recordedHeadersByHost["cdn.external.example"]!!
        assertNull(cdnHeaders["Cookie"])
        assertNull(cdnHeaders["Authorization"])
    }

    @Test
    fun `Backup export excludes cookies and secrets while preserving connector config, sync schedule, and watched folders`() = runBlocking {
        val dbFile = File(tempFolder.root, "p15_backup.db")
        val cookieBridge = InMemoryWebCookieBridge().apply {
            setCookieForUrl("https://html.example/series", "secret_cookie=NEVER_EXPORT_ME")
        }
        val prefsRepo = PersistentUserPreferencesRepository(
            storageFile = File(tempFolder.root, "p15_user_prefs.json"),
            dispatchers = testDispatchers
        )
        val db1 = MangaFlowDatabase.buildPersistent(context, dbFile.absolutePath)
        val backupJson = try {
            val container1 = newContainer(transport = RouteMockTransport { _, _, _, _ -> SourceHttpResponse(200, "{}") })
            container1.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "html_site",
                    name = "HTML Comics",
                    baseUrl = "https://html.example",
                    connectorType = SourceConnectorType.HTML_SELECTOR,
                    connectorConfigJson = HtmlSelectorConfig.DEFAULT_PRESET.toJsonString(),
                    useWebViewCookies = true,
                    apiKeyInput = "super-secret-api-token"
                )
            )
            // Also seed direct DB/DAO for isolated BackupRestoreRepository roundtrip check
            db1.mangaSourceDao().saveSource(
                container1.mangaSourceRepository.getSourceById("html_site")!!.let {
                    com.mangaflow.app.data.local.database.entity.MangaSourceEntity(
                        sourceId = it.sourceId,
                        name = it.name,
                        kind = it.kind,
                        languageCode = it.languageCode,
                        baseUrl = it.baseUrl,
                        isEnabled = it.isEnabled,
                        sortOrder = it.sortOrder,
                        createdAt = it.createdAt,
                        connectorType = it.connectorType.name,
                        allowLocalCleartextHttp = it.allowLocalCleartextHttp,
                        timeoutMillis = it.timeoutMillis,
                        maxPageSize = it.maxPageSize,
                        connectorConfigJson = it.connectorConfigJson,
                        useWebViewCookies = it.useWebViewCookies
                    )
                }
            )
            db1.watchedFolderDao().upsert(
                com.mangaflow.app.data.local.database.entity.WatchedFolderEntity(
                    treeUri = "content://com.android.externalstorage/tree/primary%3AComics",
                    displayName = "Comics",
                    isEnabled = true
                )
            )
            prefsRepo.setUpdateSchedule(intervalHours = 12, wifiOnly = false)

            val repo1 = DefaultBackupRestoreRepository(
                context = context,
                database = db1,
                searchHistoryRepository = container1.searchHistoryRepository,
                themePreferencesRepository = prefsRepo,
                dispatchers = testDispatchers,
                watchedFolderDao = db1.watchedFolderDao()
            )
            val exported = repo1.exportBackupJson() as AppResult.Success
            exported.data
        } finally {
            db1.close()
        }

        assertFalse(backupJson.contains("NEVER_EXPORT_ME"))
        assertFalse(backupJson.contains("super-secret-api-token"))
        assertTrue(backupJson.contains("searchItemSelector"))
        assertTrue(backupJson.contains("Comics"))

        // Restore into a fresh DB + preferences instance
        val db2File = File(tempFolder.root, "p15_restore.db")
        val db2 = MangaFlowDatabase.buildPersistent(context, db2File.absolutePath)
        val prefsRepo2 = PersistentUserPreferencesRepository(
            storageFile = File(tempFolder.root, "p15_user_prefs_restored.json"),
            dispatchers = testDispatchers
        )
        try {
            val container2 = newContainer(transport = RouteMockTransport { _, _, _, _ -> SourceHttpResponse(200, "{}") })
            val repo2 = DefaultBackupRestoreRepository(
                context = context,
                database = db2,
                searchHistoryRepository = container2.searchHistoryRepository,
                themePreferencesRepository = prefsRepo2,
                dispatchers = testDispatchers,
                watchedFolderDao = db2.watchedFolderDao()
            )
            val restored = repo2.importBackupJson(backupJson, BackupMergeStrategy.NON_DESTRUCTIVE_MERGE)
            assertTrue(restored is AppResult.Success)

            val restoredSource = db2.mangaSourceDao().getById("html_site")
            assertNotNull(restoredSource)
            assertEquals("HTML_SELECTOR", restoredSource?.connectorType)
            assertTrue(restoredSource?.useWebViewCookies == true)
            assertTrue(restoredSource?.connectorConfigJson?.contains("searchItemSelector") == true)

            val restoredUpdatePrefs = prefsRepo2.updateCheckPreferences.value
            assertEquals(12, restoredUpdatePrefs.intervalHours)
            assertFalse(restoredUpdatePrefs.wifiOnly)

            val restoredFolders = db2.watchedFolderDao().getAll()
            assertEquals(1, restoredFolders.size)
            assertEquals("Comics", restoredFolders.first().displayName)
        } finally {
            db2.close()
        }
    }

    @Test
    fun `Watched SAF folder incremental sync and LibraryUpdateWorker post notification without auto-download`() = runBlocking {
        val watchDir = File(context.filesDir, "p15_watch_${System.nanoTime()}").apply { mkdirs() }
        try {
            writeTinyCbz(File(watchDir, "Nova Quest Ch1.cbz"), series = "Nova Quest", chapter = 1)
            writeTinyCbz(File(watchDir, "Nova Quest Ch2.cbz"), series = "Nova Quest", chapter = 2)

            val transport = RouteMockTransport { url, _, _, _ ->
                when {
                    url.endsWith("/manga/rm-1") || url.contains("/manga/rm-1?") -> SourceHttpResponse(
                        200,
                        """
                        {"id":"rm-1","title":"Sky Harbour","author":"M. Ren","description":"Clouds"}
                        """.trimIndent()
                    )
                    url.contains("/manga/rm-1/chapters") -> SourceHttpResponse(
                        200,
                        """
                        {
                          "chapters": [
                            {"key":"rch-1","chapter_number":1.0,"title":"Ch 1","content_url":"https://open.example/p1"},
                            {"key":"rch-2","chapter_number":2.0,"title":"Ch 2","content_url":"https://open.example/p2"}
                          ]
                        }
                        """.trimIndent()
                    )
                    else -> SourceHttpResponse(200, """{"status":"ok","items":[]}""")
                }
            }
            val container = newContainer(transport)
            val treeUri = Uri.fromFile(watchDir)

            // 1. Initial sync imports 2 CBZ chapters
            val firstSync = container.localImportRepository.syncWatchedFolder(treeUri) as AppResult.Success
            assertEquals(2, firstSync.data.importedChapterCount)

            // 2. Unchanged second sync skips both chapters cleanly
            val secondSync = container.localImportRepository.syncWatchedFolder(treeUri) as AppResult.Success
            assertEquals(0, secondSync.data.importedChapterCount)
            assertEquals(2, secondSync.data.skippedCount)

            // 3. Add 1 new CBZ + register watched folder & remote library item with 1 older chapter
            writeTinyCbz(File(watchDir, "Nova Quest Ch3.cbz"), series = "Nova Quest", chapter = 3)
            val folder = container.watchedFolderRepository.addOrUpdateWatchedFolder(
                treeUri = treeUri.toString(),
                displayName = "My Downloads"
            )
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "open_api",
                    name = "Open API",
                    baseUrl = "https://open.example",
                    connectorType = SourceConnectorType.AUTHORIZED_JSON
                )
            )
            val remoteMangaId = container.mangaRepository.upsertManga(
                com.mangaflow.app.domain.model.MangaUpsertRequest(
                    sourceId = "open_api",
                    sourceMangaKey = "rm-1",
                    title = "Sky Harbour",
                    inLibrary = true
                )
            )
            container.chapterRepository.upsertChapter(
                com.mangaflow.app.domain.model.ChapterUpsertRequest(
                    mangaId = remoteMangaId,
                    sourceChapterKey = "rch-1",
                    chapterNumber = 1.0,
                    title = "Ch 1",
                    sourceUri = "https://open.example/p1"
                )
            )

            var notifiedCount = 0
            var notifiedTitles: List<String> = emptyList()
            LibraryUpdateWorker.testDependenciesProvider = {
                LibrarySyncDependencies(
                    mangaRepository = container.mangaRepository,
                    chapterRepository = container.chapterRepository,
                    mangaSourceEngine = container.sourceEngine,
                    watchedFolderRepository = container.watchedFolderRepository,
                    localImportRepository = container.localImportRepository,
                    themePreferencesRepository = container.themePreferencesRepository,
                    postNotification = { _, count, titles ->
                        notifiedCount = count
                        notifiedTitles = titles
                    }
                )
            }

            val worker = TestListenableWorkerBuilder<LibraryUpdateWorker>(context).build()
            val workerResult = worker.doWork()
            assertEquals(ListenableWorker.Result.success(), workerResult)

            // 1 new local chapter + 1 new remote chapter = 2 total new chapters
            assertEquals(2, notifiedCount)
            assertTrue(notifiedTitles.contains("Nova Quest"))
            assertTrue(notifiedTitles.contains("Sky Harbour"))

            val updatePrefs = container.themePreferencesRepository.updateCheckPreferences.value
            assertTrue(updatePrefs.lastCheckedAtMillis > 0L)
            assertEquals(2, updatePrefs.lastNewChaptersCount)

            val refreshedFolder = container.watchedFolderRepository.getAllWatchedFolders().first { it.id == folder.id }
            assertTrue(refreshedFolder.lastScannedAt > 0L)
            assertEquals(1, refreshedFolder.lastImportedCount)

            // Strictly notification-only: ZERO auto-download tasks created!
            assertTrue(container.downloadRepository.observeAllDownloads().first().isEmpty())
        } finally {
            watchDir.deleteRecursively()
        }
    }

    @Test
    fun `isAllowedInAppBrowserUrl enforces HTTPS, opt-in LAN HTTP, and blocks file or script schemes`() {
        assertTrue(isAllowedInAppBrowserUrl("https://mangadex.org/titles", allowLocalCleartextHttp = false))
        assertFalse(isAllowedInAppBrowserUrl("http://public-cleartext.example/login", allowLocalCleartextHttp = false))
        assertFalse(isAllowedInAppBrowserUrl("http://public-cleartext.example/login", allowLocalCleartextHttp = true))
        assertTrue(isAllowedInAppBrowserUrl("http://192.168.1.50:25600/login", allowLocalCleartextHttp = true))
        assertFalse(isAllowedInAppBrowserUrl("file:///etc/passwd", allowLocalCleartextHttp = true))
        assertFalse(isAllowedInAppBrowserUrl("content://media/external/images/1", allowLocalCleartextHttp = true))
        assertFalse(isAllowedInAppBrowserUrl("javascript:alert(1)", allowLocalCleartextHttp = true))
        assertFalse(isAllowedInAppBrowserUrl("intent://open/#Intent;end", allowLocalCleartextHttp = true))
    }

    private fun writeTinyCbz(destFile: File, series: String, chapter: Int) {
        val pngBytes = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x02, 0x00, 0x00, 0x00, 0x90.toByte(), 0x77, 0x53,
            0xDE.toByte(), 0x00, 0x00, 0x00, 0x0C, 0x49, 0x44, 0x41,
            0x54, 0x08, 0xD7.toByte(), 0x63, 0xF8.toByte(), 0xCF.toByte(),
            0xC0.toByte(), 0x00, 0x00, 0x03, 0x01, 0x01, 0x00, 0x18,
            0xDD.toByte(), 0x8D.toByte(), 0xB0.toByte(), 0x00, 0x00, 0x00,
            0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
        )
        val comicInfo = """
            <ComicInfo>
              <Series>$series</Series>
              <Number>$chapter</Number>
              <Title>Chapter $chapter</Title>
            </ComicInfo>
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        ZipOutputStream(FileOutputStream(destFile)).use { zip ->
            zip.putNextEntry(ZipEntry("ComicInfo.xml"))
            zip.write(comicInfo)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("001.png"))
            zip.write(pngBytes)
            zip.closeEntry()
        }
    }

    private class RouteMockTransport(
        private val handler: (
            url: String,
            headers: Map<String, String>,
            attachWebCookies: Boolean,
            acceptHeader: String
        ) -> SourceHttpResponse
    ) : SourceHttpTransport {
        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long
        ): SourceHttpResponse = handler(url, headers, false, "application/json")

        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long,
            allowLocalCleartextHttp: Boolean
        ): SourceHttpResponse = handler(url, headers, false, "application/json")

        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long,
            allowLocalCleartextHttp: Boolean,
            attachWebCookies: Boolean,
            acceptHeader: String
        ): SourceHttpResponse = handler(url, headers, attachWebCookies, acceptHeader)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class Phase15WebConnectorsSyncUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `SourceManagerScreen preset dialog selects MangaDex and HTML Selector options and exposes Browser button`() {
        var openedUrl: String? = null
        val sampleEntry = SourceCatalogEntry(
            metadata = com.mangaflow.app.domain.source.SourceMetadata(
                sourceId = "html_site",
                name = "HTML Comics",
                kind = com.mangaflow.app.domain.model.SourceKind.AUTHORIZED_REMOTE,
                connectorType = SourceConnectorType.HTML_SELECTOR,
                baseUrl = "https://open.example"
            ),
            configuration = SourceConfiguration(
                sourceId = "html_site",
                isEnabled = true,
                useWebViewCookies = true
            )
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SourceManagerScreen(
                    onNavigateBack = {},
                    loadState = UiLoadState.Success(SourceManagerUiState(entries = listOf(sampleEntry))),
                    onOpenInAppBrowser = { _, url, _, _ -> openedUrl = url }
                )
            }
        }

        composeRule.onNodeWithTag("source_open_browser_html_site").assertIsDisplayed().performClick()
        assertEquals("https://open.example", openedUrl)

        composeRule.onNodeWithTag("source_add_custom_button").performClick()
        composeRule.onNodeWithTag("source_add_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("source_type_chip_html_selector").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_advanced_settings_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_use_cookies_checkbox").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("source_add_config_json_input").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("source_type_chip_mangadex_api").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_url_input").performScrollTo().assertTextContains("https://api.mangadex.org")
    }

    @Test
    fun `SettingsScreen renders background sync schedule and watched folders controls`() {
        var chosenInterval = -1
        var chosenWifi = true
        var triggeredCheckNow = false
        var toggledFolder = false
        var syncedFolderId = -1L

        val folders = listOf(
            WatchedFolder(
                id = 7L,
                treeUri = "content://tree/comics",
                displayName = "Local Comics",
                isEnabled = true,
                lastScannedAt = 1_700_000_000_000L,
                lastImportedCount = 3
            )
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SettingsScreen(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    settingsActionState = SettingsActionUiState(
                        updateCheckPreferences = UpdateCheckPreferences(
                            intervalHours = 24,
                            wifiOnly = true,
                            lastCheckedAtMillis = 1_700_000_000_000L,
                            lastNewChaptersCount = 4
                        ),
                        watchedFolders = folders
                    ),
                    onSetUpdateSchedule = { hours, wifi ->
                        chosenInterval = hours
                        chosenWifi = wifi
                    },
                    onCheckUpdatesNow = { triggeredCheckNow = true },
                    onAddWatchedFolder = { _, _ -> },
                    onToggleWatchedFolder = { _, enabled -> toggledFolder = !enabled },
                    onSyncWatchedFolder = { id -> syncedFolderId = id },
                    onRemoveWatchedFolder = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_sync_card"))
        composeRule.onNodeWithTag("settings_sync_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sync_interval_12").performClick()
        assertEquals(12, chosenInterval)

        composeRule.onNodeWithTag("settings_sync_wifi_only_switch").performClick()
        assertFalse(chosenWifi)

        composeRule.onNodeWithTag("settings_check_updates_now_button").performClick()
        assertTrue(triggeredCheckNow)

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_watched_folders_card"))
        composeRule.onNodeWithTag("settings_watched_folders_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_watched_folder_sync_7").performClick()
        assertEquals(7L, syncedFolderId)

        composeRule.onNodeWithTag("settings_watched_folder_toggle_7").performClick()
        assertTrue(toggledFolder)
    }

    @Test
    fun `InAppBrowserScreen blocks unsafe file URL and triggers cookie clear and navigation back`() {
        var clearedUrl: String? = null
        var closed = false

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                InAppBrowserScreen(
                    sourceId = "unsafe_test",
                    initialUrl = "file:///etc/passwd",
                    title = "Blocked Source",
                    allowLocalCleartextHttp = true,
                    onClearCookiesForUrl = { clearedUrl = it },
                    onNavigateBack = { closed = true }
                )
            }
        }

        composeRule.onNodeWithTag("in_app_browser_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("in_app_browser_blocked_url_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("in_app_browser_clear_cookies_button").performClick()
        assertEquals("file:///etc/passwd", clearedUrl)
        composeRule.onNodeWithTag("in_app_browser_done_button").performClick()
        assertTrue(closed)
    }
}
