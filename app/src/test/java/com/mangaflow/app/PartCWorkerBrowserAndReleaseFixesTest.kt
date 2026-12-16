package com.mangaflow.app

import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.UrlConnectionSourceHttpTransport
import com.mangaflow.app.data.sync.LibrarySyncDependencies
import com.mangaflow.app.data.sync.LibraryUpdateWorker
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.navigation.MangaFlowAppState
import com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
class PartCWorkerAndReleaseUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider
    private val openDatabases = mutableListOf<MangaFlowDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dispatcher = UnconfinedTestDispatcher()
        testDispatchers = object : DispatcherProvider {
            override val io: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
    }

    @After
    fun tearDown() {
        LibraryUpdateWorker.testDependenciesProvider = null
        openDatabases.forEach { db -> runCatching { db.close() } }
        openDatabases.clear()
    }

    private fun newContainer(transport: SourceHttpTransport): DefaultAppContainer {
        val db = MangaFlowDatabase.buildInMemory(context).also { openDatabases += it }
        return DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            httpTransportOverride = transport,
            databaseProvider = { db },
            searchHistoryFileOverride = tempFolder.newFile("partc_hist_${System.nanoTime()}.json"),
            preferencesFileOverride = tempFolder.newFile("partc_prefs_${System.nanoTime()}.json"),
            downloadsRootOverride = tempFolder.newFolder("partc_dl_${System.nanoTime()}"),
            thumbnailsRootOverride = tempFolder.newFolder("partc_th_${System.nanoTime()}"),
            credentialsFileOverride = tempFolder.newFile("partc_cr_${System.nanoTime()}.json"),
            imageCacheDirOverride = tempFolder.newFolder("partc_img_${System.nanoTime()}")
        )
    }

    // ── Version 1.4.8 & User-Agent check (Item 12 / 14 / 15) ─────────────────

    @Test
    fun `BuildConfig reflects current release version and transport sends honest MangaFlow User-Agent`() = runTest {
        assertEquals("1.4.8", BuildConfig.VERSION_NAME)
        assertEquals(148, BuildConfig.VERSION_CODE)

        val recordedUaHeaders = mutableListOf<String?>()
        val transport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            connectionOpener = { targetUrl ->
                object : HttpURLConnection(targetUrl) {
                    private var uaHeader: String? = null
                    override fun setRequestProperty(key: String?, value: String?) {
                        if (key.equals("User-Agent", ignoreCase = true)) {
                            uaHeader = value
                        }
                    }

                    override fun connect() = Unit
                    override fun disconnect() = Unit
                    override fun usingProxy(): Boolean = false
                    override fun getResponseCode(): Int {
                        recordedUaHeaders += uaHeader
                        return 200
                    }

                    override fun getInputStream(): InputStream =
                        ByteArrayInputStream("{}".toByteArray(StandardCharsets.UTF_8))
                }
            }
        )

        transport.get("https://api.example.org/health")
        assertEquals(listOf("MangaFlow/1.4.8 (Android)"), recordedUaHeaders)

        // Explicit User-Agent header passed by caller is preserved cleanly
        transport.get(
            url = "https://api.example.org/custom",
            headers = mapOf("User-Agent" to "MangaFlow-TestClient/1.3.0")
        )
        assertEquals("MangaFlow-TestClient/1.3.0", recordedUaHeaders.last())
    }

    // ── Item 12: Archived sources skipped, batch cap & pacing delay ──────────

    @Test
    fun `Item 12 - LibraryUpdateWorker skips archived sources and enforces pacing delay and batch limit`() = runBlocking {
        val requestedUrls = CopyOnWriteArrayList<String>()
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                requestedUrls += url
                return when {
                    url.contains("/manga/") && !url.contains("/chapters") -> {
                        val id = url.substringAfterLast("/").substringBefore("?")
                        SourceHttpResponse(200, """{"id":"$id","title":"Title $id","author":"Auth","description":"Desc"}""")
                    }
                    url.contains("/chapters") -> SourceHttpResponse(
                        200,
                        """{"chapters":[{"key":"ch-1","chapter_number":1.0,"title":"Ch 1","content_url":"https://active.example/p1"}]}"""
                    )
                    else -> SourceHttpResponse(200, """{"status":"ok","items":[]}""")
                }
            }
        }

        val container = newContainer(transport)
        assertTrue(
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "active_src",
                    name = "Active Source",
                    baseUrl = "https://active.example",
                    connectorType = SourceConnectorType.AUTHORIZED_JSON
                )
            ) is AppResult.Success
        )
        assertTrue(
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "archived_src",
                    name = "Archived Source",
                    baseUrl = "https://archived.example",
                    connectorType = SourceConnectorType.AUTHORIZED_JSON
                )
            ) is AppResult.Success
        )

        // Add 4 manga in active_src and 1 manga in archived_src
        for (i in 1..4) {
            container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = "active_src",
                    sourceMangaKey = "m-$i",
                    title = "Active Manga $i",
                    inLibrary = true
                )
            )
        }
        container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = "archived_src",
                sourceMangaKey = "arch-1",
                title = "Archived Manga",
                inLibrary = true
            )
        )

        // Archive archived_src while retaining its offline library row
        assertTrue(
            container.sourceEngine.deleteOrDisconnectSource("archived_src", SourceDeleteMode.DISCONNECT_KEEP_OFFLINE)
                is AppResult.Success
        )

        requestedUrls.clear()
        val syncWarnings = mutableListOf<Pair<List<String>, String>>()
        LibraryUpdateWorker.testDependenciesProvider = {
            LibrarySyncDependencies(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                mangaSourceEngine = container.sourceEngine,
                watchedFolderRepository = container.watchedFolderRepository,
                localImportRepository = container.localImportRepository,
                themePreferencesRepository = container.themePreferencesRepository,
                mangaSourceRepository = container.mangaSourceRepository,
                requestDelayMillis = 120L,
                maxRemoteMangaPerRun = 3,
                postSourceWarning = { _, sources, msg -> syncWarnings += sources to msg }
            )
        }

        val startedMs = System.currentTimeMillis()
        val worker = TestListenableWorkerBuilder<LibraryUpdateWorker>(context).build()
        val result = worker.doWork()
        val elapsedMs = System.currentTimeMillis() - startedMs

        assertEquals(ListenableWorker.Result.success(), result)
        // Archived source must NEVER be queried
        assertFalse(requestedUrls.any { it.contains("archived.example") })
        // Batch cap maxRemoteMangaPerRun = 3 -> only 3 of 4 active manga checked (2 requests each: detail + chapters)
        val distinctMangaChecked = requestedUrls.count { !it.contains("/chapters") }
        assertEquals(3, distinctMangaChecked)
        // 2 pacing intervals across 3 checked manga (~240ms)
        assertTrue("Expected pacing delay >= 200ms across 3 remote manga, got ${elapsedMs}ms", elapsedMs >= 200L)
        assertTrue(syncWarnings.isEmpty())
    }

    // ── Item 12: Auth / Anti-bot & RateLimit surfaced, never swallowed ───────

    @Test
    fun `Item 12 - LibraryUpdateWorker circuit-breaks, warns, and surfaces auth block and HTTP 429 errors`() = runBlocking {
        // Case A: HTTP 403 anti-bot challenge -> stops remaining items on same source, notifies warning, updates health, fails honestly
        val blockedCalls = CopyOnWriteArrayList<String>()
        val blockedTransport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                blockedCalls += url
                return SourceHttpResponse(
                    statusCode = 403,
                    body = """<html><div class="cf-turnstile"></div><p>Verify you are human</p></html>""",
                    headers = mapOf("cf-mitigated" to "challenge")
                )
            }
        }
        val c1 = newContainer(blockedTransport)
        c1.sourceEngine.saveRemoteSource(
            RemoteSourceSaveRequest(
                sourceId = "blocked_src",
                name = "Blocked Site",
                baseUrl = "https://blocked.example",
                connectorType = SourceConnectorType.AUTHORIZED_JSON
            )
        )
        c1.mangaRepository.upsertManga(
            MangaUpsertRequest(sourceId = "blocked_src", sourceMangaKey = "b1", title = "Blocked 1", inLibrary = true)
        )
        c1.mangaRepository.upsertManga(
            MangaUpsertRequest(sourceId = "blocked_src", sourceMangaKey = "b2", title = "Blocked 2", inLibrary = true)
        )

        val warnedSources = mutableListOf<List<String>>()
        LibraryUpdateWorker.testDependenciesProvider = {
            LibrarySyncDependencies(
                mangaRepository = c1.mangaRepository,
                chapterRepository = c1.chapterRepository,
                mangaSourceEngine = c1.sourceEngine,
                watchedFolderRepository = c1.watchedFolderRepository,
                localImportRepository = c1.localImportRepository,
                themePreferencesRepository = c1.themePreferencesRepository,
                mangaSourceRepository = c1.mangaSourceRepository,
                requestDelayMillis = 0L,
                postSourceWarning = { _, sources, _ -> warnedSources += sources }
            )
        }

        val worker1 = TestListenableWorkerBuilder<LibraryUpdateWorker>(context).build()
        val blockedOutcome = worker1.doWork()
        assertTrue("Expected ListenableWorker.Result.Failure, got $blockedOutcome", blockedOutcome is ListenableWorker.Result.Failure)
        // Circuit breaker: only 1 request attempted before aborting the rest of blocked_src!
        assertEquals(1, blockedCalls.size)
        assertEquals(listOf(listOf("blocked_src")), warnedSources)
        val blockedArr = blockedOutcome.outputData.getStringArray(LibraryUpdateWorker.KEY_AUTH_BLOCKED_SOURCES)?.toList()
        assertEquals(listOf("blocked_src"), blockedArr)
        assertNotNull(blockedOutcome.outputData.getString(LibraryUpdateWorker.KEY_LAST_SYNC_ERROR))

        // Source health updated in SourceEngine to BLOCKED
        val blockedEntry = c1.sourceEngine.observeSourceCatalogEntries().first()
            .first { it.metadata.sourceId == "blocked_src" }
        assertEquals(SourceHealthState.BLOCKED, blockedEntry.availability?.state)

        // Case B: HTTP 429 RateLimited -> circuit-breaks source, schedules Result.retry(), and records RATE_LIMITED health
        val rateCalls = CopyOnWriteArrayList<String>()
        val rateTransport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                rateCalls += url
                return SourceHttpResponse(
                    statusCode = 429,
                    body = "Rate limit reached",
                    headers = mapOf("Retry-After" to "60")
                )
            }
        }
        val c2 = newContainer(rateTransport)
        c2.sourceEngine.saveRemoteSource(
            RemoteSourceSaveRequest(
                sourceId = "rl_src",
                name = "Rate Limited Site",
                baseUrl = "https://rl.example",
                connectorType = SourceConnectorType.AUTHORIZED_JSON
            )
        )
        c2.mangaRepository.upsertManga(
            MangaUpsertRequest(sourceId = "rl_src", sourceMangaKey = "r1", title = "RL 1", inLibrary = true)
        )
        c2.mangaRepository.upsertManga(
            MangaUpsertRequest(sourceId = "rl_src", sourceMangaKey = "r2", title = "RL 2", inLibrary = true)
        )

        LibraryUpdateWorker.testDependenciesProvider = {
            LibrarySyncDependencies(
                mangaRepository = c2.mangaRepository,
                chapterRepository = c2.chapterRepository,
                mangaSourceEngine = c2.sourceEngine,
                watchedFolderRepository = c2.watchedFolderRepository,
                localImportRepository = c2.localImportRepository,
                themePreferencesRepository = c2.themePreferencesRepository,
                mangaSourceRepository = c2.mangaSourceRepository,
                requestDelayMillis = 0L
            )
        }
        val worker2 = TestListenableWorkerBuilder<LibraryUpdateWorker>(context).build()
        val rateOutcome = worker2.doWork()
        assertEquals(ListenableWorker.Result.retry(), rateOutcome)
        assertEquals(1, rateCalls.size)
        val rlEntry = c2.sourceEngine.observeSourceCatalogEntries().first()
            .first { it.metadata.sourceId == "rl_src" }
        assertEquals(SourceHealthState.RATE_LIMITED, rlEntry.availability?.state)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class PartCBrowserAndNavigationUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun findFirstWebView(root: android.view.View): WebView? {
        if (root is WebView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findFirstWebView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    @Test
    fun `Item 13 - InAppBrowserRoute hides bottom bar and disables third-party WebView cookies`() {
        lateinit var appState: MangaFlowAppState

        composeRule.setContent {
            appState = rememberMangaFlowAppState()
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    appState = appState
                )
            }
        }

        // Bottom bar visible on Home initially
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()

        // Navigate to InAppBrowserRoute
        composeRule.runOnIdle {
            appState.navigateToInAppBrowser(
                sourceId = "open_site",
                initialUrl = "https://open.example/login",
                title = "Open Comics Browser",
                allowLocalCleartextHttp = false
            )
        }

        composeRule.onNodeWithTag("in_app_browser_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertDoesNotExist()

        val webView = composeRule.runOnIdle {
            findFirstWebView(composeRule.activity.window.decorView)
        }
        assertNotNull("Expected Android WebView inside InAppBrowserScreen", webView)
        val thirdPartyCookiesEnabled = CookieManager.getInstance().acceptThirdPartyCookies(webView!!)
        assertFalse("Third-party cookies must be disabled in InAppBrowser WebView", thirdPartyCookiesEnabled)
    }

    @Test
    fun `Browser completion token triggers at most one catalog refresh per verification completion`() {
        val savedStateHandle = androidx.lifecycle.SavedStateHandle()
        var refreshCount = 0

        composeRule.setContent {
            com.mangaflow.app.presentation.navigation.HandleSingleBrowserCompletionRefresh(
                savedStateHandle = savedStateHandle,
                enabled = true,
                onRefresh = { refreshCount++ }
            )
        }

        // Initial state (token 0L): 0 refreshes
        composeRule.waitForIdle()
        assertEquals(0, refreshCount)

        // First successful browser verification completion: triggers exactly 1 refresh and resets token to 0L
        composeRule.runOnIdle {
            savedStateHandle[com.mangaflow.app.presentation.navigation.IN_APP_BROWSER_COMPLETION_TOKEN_KEY] = 1001L
        }
        composeRule.waitForIdle()
        assertEquals(1, refreshCount)
        assertEquals(
            0L,
            savedStateHandle.get<Long>(com.mangaflow.app.presentation.navigation.IN_APP_BROWSER_COMPLETION_TOKEN_KEY)
        )

        // Duplicate token replay (e.g. recomposition / restored state): must NOT trigger a second refresh
        composeRule.runOnIdle {
            savedStateHandle[com.mangaflow.app.presentation.navigation.IN_APP_BROWSER_COMPLETION_TOKEN_KEY] = 1001L
        }
        composeRule.waitForIdle()
        assertEquals(1, refreshCount)

        // Zero token (e.g. failed cookie sync): must NOT trigger refresh
        composeRule.runOnIdle {
            savedStateHandle[com.mangaflow.app.presentation.navigation.IN_APP_BROWSER_COMPLETION_TOKEN_KEY] = 0L
        }
        composeRule.waitForIdle()
        assertEquals(1, refreshCount)

        // Distinct second verification completion: triggers 1 more refresh (total 2) and resets token to 0L
        composeRule.runOnIdle {
            savedStateHandle[com.mangaflow.app.presentation.navigation.IN_APP_BROWSER_COMPLETION_TOKEN_KEY] = 2002L
        }
        composeRule.waitForIdle()
        assertEquals(2, refreshCount)
        assertEquals(
            0L,
            savedStateHandle.get<Long>(com.mangaflow.app.presentation.navigation.IN_APP_BROWSER_COMPLETION_TOKEN_KEY)
        )
    }
}
