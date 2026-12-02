package com.mangaflow.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.fetch.SourceResult
import coil.request.CachePolicy
import coil.request.Options
import coil.size.Dimension
import coil.size.Size
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.image.RemoteSourceImageFetcher
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.HtmlSelectorSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.UrlConnectionSourceHttpTransport
import com.mangaflow.app.data.source.network.detectAntiBotChallengeReason
import com.mangaflow.app.data.source.network.executeAuthorizedGet
import com.mangaflow.app.data.source.network.parseRetryAfterSeconds
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.HtmlSelectorConfig
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.domain.source.toHealthState
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState
import com.mangaflow.app.presentation.reader.MAX_ORIGINAL_DECODE_WIDTH_PX
import com.mangaflow.app.presentation.reader.MAX_WEBTOON_DECODE_HEIGHT_PX
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.reader.ReaderSessionModel
import com.mangaflow.app.presentation.reader.ReaderViewModel
import com.mangaflow.app.presentation.reader.buildReaderPageImageRequest
import com.mangaflow.app.presentation.reader.clampReaderAspectRatio
import com.mangaflow.app.presentation.reader.computeReaderDecodeSize
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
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
class PartBWebtoonAndReaderUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider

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

    // ── Item 6 & 7 unit checks ───────────────────────────────────────────────

    @Test
    fun `Item 6 & 7 - reader decode bounds, hardware bitmap off, and tall webtoon aspect ratio clamp`() {
        // Vertical scroll uses bounded height (MAX_WEBTOON_DECODE_HEIGHT_PX), never Dimension.Undefined
        val verticalSize = computeReaderDecodeSize(
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            readerMode = ReaderMode.VERTICAL_SCROLL,
            scaleType = ReaderScaleType.FIT_WIDTH
        )
        assertEquals(Size(Dimension(1080), Dimension(MAX_WEBTOON_DECODE_HEIGHT_PX)), verticalSize)

        // ORIGINAL scale is safely capped rather than Size.ORIGINAL
        val originalSize = computeReaderDecodeSize(
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            readerMode = ReaderMode.VERTICAL_SCROLL,
            scaleType = ReaderScaleType.ORIGINAL
        )
        assertEquals(
            Size(Dimension(MAX_ORIGINAL_DECODE_WIDTH_PX), Dimension(MAX_WEBTOON_DECODE_HEIGHT_PX)),
            originalSize
        )

        // Tall webtoon aspect ratio (800 x 12000 = 0.0667f, 720 x 20000 = 0.036f) is not cropped to 0.22f
        val ratio15x = clampReaderAspectRatio(800f, 12000f)
        assertEquals(800f / 12000f, ratio15x, 0.0005f)
        val ratio27x = clampReaderAspectRatio(720f, 20000f)
        assertEquals(720f / 20000f, ratio27x, 0.0005f)
        assertEquals(0.02f, clampReaderAspectRatio(100f, 10000f), 0.0001f)

        // ImageRequest disables hardware bitmaps and ImageLoader defaults also disable hardware bitmaps
        val request = buildReaderPageImageRequest(
            context = context,
            pageSource = ReaderPageSource.DirectUri("https://cdn.webtoon.example/ch1/01.webp"),
            targetSize = verticalSize
        )
        assertFalse(request.allowHardware)

        val appLoader = (context.applicationContext as MangaFlowApplication).newImageLoader()
        assertFalse(appLoader.defaults.allowHardware)
    }

    // ── Item 8 unit checks ───────────────────────────────────────────────────

    @Test
    fun `Item 8 - cross-subdomain CDN matches config & attaches Referer without leaking Authorization or cookies`() = runTest {
        // Related-host URL matcher
        assertTrue(
            UrlSecurityPolicy.isSameSiteOrRelatedHost(
                targetUrl = URL("https://cdn1.webtoon.example/pages/01.webp"),
                baseUrl = URL("https://www.webtoon.example/series/1")
            )
        )
        assertTrue(
            UrlSecurityPolicy.isSameSiteOrRelatedHost(
                targetUrl = URL("https://img.comic.co.id/1.jpg"),
                baseUrl = URL("https://www.comic.co.id/")
            )
        )
        assertFalse(
            UrlSecurityPolicy.isSameSiteOrRelatedHost(
                targetUrl = URL("https://attacker.github.io/evil.png"),
                baseUrl = URL("https://reader.github.io/")
            )
        )
        assertFalse(
            UrlSecurityPolicy.isSameSiteOrRelatedHost(
                targetUrl = URL("http://cdn.webtoon.example/1.png"),
                baseUrl = URL("https://www.webtoon.example/"),
                allowLocalCleartextHttp = true
            )
        )

        val htmlConnector = HtmlSelectorSourceConnector(
            sourceId = "webtoon_src",
            sourceName = "Webtoon",
            baseUrl = "https://www.webtoon.example",
            httpTransport = StubTransport()
        )
        val storedConfig = SourceConfiguration(
            sourceId = "webtoon_src",
            baseUrlOverride = "https://www.webtoon.example",
            apiKeyHeader = "super-secret-token",
            useWebViewCookies = true,
            allowLocalCleartextHttp = false,
            timeoutMillis = 12_000L
        )
        val resolved = MangaFlowApplication.resolveSourceConfigForImageUrl(
            connectors = listOf(htmlConnector),
            getConfiguration = { storedConfig },
            rawUrl = "https://s2.cdn.webtoon.example/ch1/strip.webp"
        )
        assertNotNull(resolved)
        assertEquals("webtoon_src", resolved?.sourceId)

        var streamCalls = 0
        var getBytesCalls = 0
        var capturedHeaders: Map<String, String> = emptyMap()
        var capturedCookies = true
        val streamingTransport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
                SourceHttpResponse(200, "")

            override suspend fun getBytes(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long,
                allowLocalCleartextHttp: Boolean,
                attachWebCookies: Boolean,
                acceptHeader: String
            ): ByteArray {
                getBytesCalls++
                error("getBytes must not be called when streaming downloadToStream is available")
            }

            override suspend fun downloadToStream(
                url: String,
                output: OutputStream,
                headers: Map<String, String>,
                timeoutMillis: Long,
                allowLocalCleartextHttp: Boolean,
                attachWebCookies: Boolean,
                acceptHeader: String
            ) {
                streamCalls++
                capturedHeaders = headers
                capturedCookies = attachWebCookies
                output.write("FAKEPNGDATA".toByteArray(StandardCharsets.ISO_8859_1))
            }
        }

        val cacheDir = tempFolder.newFolder("coil_stream_cache")
        val diskCache = DiskCache.Builder()
            .directory(cacheDir)
            .maxSizeBytes(4L * 1024L * 1024L)
            .build()
        val loader = ImageLoader.Builder(context)
            .diskCache { diskCache }
            .build()

        val cdnFetcher = RemoteSourceImageFetcher(
            context = context,
            uri = Uri.parse("https://s2.cdn.webtoon.example/ch1/strip.webp"),
            options = Options(
                context = context,
                diskCachePolicy = CachePolicy.ENABLED
            ),
            imageLoader = loader,
            httpTransport = streamingTransport,
            resolveMatchingConfig = { resolved }
        )

        val cdnResult = cdnFetcher.fetch() as SourceResult
        assertEquals(DataSource.NETWORK, cdnResult.dataSource)
        assertEquals(1, streamCalls)
        assertEquals(0, getBytesCalls)
        // Must attach origin Referer for CDN anti-hotlink while keeping secrets stripped
        assertEquals("https://www.webtoon.example/", capturedHeaders["Referer"])
        assertNull(capturedHeaders["Authorization"])
        assertFalse(capturedCookies)
        cdnResult.source.close()

        // Second read hits diskCache without calling network again
        val cachedHit = cdnFetcher.fetch() as SourceResult
        assertEquals(DataSource.DISK, cachedHit.dataSource)
        assertEquals(1, streamCalls)
        cachedHit.source.close()

        // Also check real UrlConnectionSourceHttpTransport streams via downloadToStream
        val liveTransport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            connectionOpener = { targetUrl ->
                object : HttpURLConnection(targetUrl) {
                    override fun connect() {}
                    override fun disconnect() {}
                    override fun usingProxy(): Boolean = false
                    override fun getResponseCode(): Int = 200
                    override fun getContentLengthLong(): Long = 6L
                    override fun getInputStream(): InputStream =
                        ByteArrayInputStream(byteArrayOf(10, 20, 30, 40, 50, 60))
                }
            }
        )
        val out = java.io.ByteArrayOutputStream()
        liveTransport.downloadToStream("https://cdn.webtoon.example/page.png", out)
        assertEquals(listOf<Byte>(10, 20, 30, 40, 50, 60), out.toByteArray().toList())
        loader.shutdown()
    }

    // ── Item 10 unit checks ──────────────────────────────────────────────────

    @Test
    fun `Item 10 - HtmlSelector supports extended lazy-load attrs and rejects invalid CSS selectors explicitly`() = runTest {
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
                SourceHttpResponse(
                    200,
                    """
                    <html><body>
                      <div class="reader-pages">
                        <img data-src="data:image/gif;base64,R0lGODlhAQAB" data-lazy-src="https://open.example/p1.webp" />
                        <img src="data:image/png;base64,AAA" data-original="/p2.webp" />
                        <img data-url="https://open.example/p3.webp" />
                        <img src="https://open.example/p4.webp" />
                      </div>
                    </body></html>
                    """.trimIndent()
                )
        }
        val connector = HtmlSelectorSourceConnector(
            sourceId = "html_lazy",
            sourceName = "Lazy HTML",
            baseUrl = "https://open.example",
            httpTransport = transport
        )
        val defaultCfg = SourceConfiguration(sourceId = "html_lazy", isEnabled = true)
        val pagesRes = connector.getPageList("https://open.example/ch/1", defaultCfg) as AppResult.Success
        assertEquals(
            listOf(
                "https://open.example/p1.webp",
                "https://open.example/p2.webp",
                "https://open.example/p3.webp",
                "https://open.example/p4.webp"
            ),
            pagesRes.data.map { it.imageUrlOrUri }
        )

        // Malformed CSS selector fails explicitly with InvalidPayload instead of silently empty
        val badConfigJson = """{"pageImageSelector": "div..broken["}"""
        val parseErr = HtmlSelectorConfig.parse(badConfigJson) as AppResult.Error
        assertTrue(parseErr.sourceErrorOrNull() is SourceError.InvalidPayload)

        val pageErr = connector.getPageList(
            "https://open.example/ch/1",
            defaultCfg.copy(connectorConfigJson = badConfigJson)
        ) as AppResult.Error
        assertTrue(pageErr.sourceErrorOrNull() is SourceError.InvalidPayload)
    }

    // ── Item 11 unit checks ──────────────────────────────────────────────────

    @Test
    fun `Item 11 - HTTP 200 pages with reCAPTCHA and hCaptcha widgets are not false-positives and HTTP 429 maps to RateLimited`() = runTest {
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                return when {
                    url.contains("normal-with-widgets") -> SourceHttpResponse(
                        statusCode = 200,
                        body = """
                            <html>
                              <head><script src="https://www.google.com/recaptcha/api.js"></script></head>
                              <body>
                                <h1>Tower Tales</h1>
                                <div class="manga-item"><a href="/series/1"><h3>Tower Tales</h3></a></div>
                                <div class="reader-pages"><img data-lazy-src="https://cdn.example/1.webp" /></div>
                                <footer class="comments">
                                  <div class="g-recaptcha" data-sitekey="site123"></div>
                                  <div class="h-captcha" data-sitekey="h456"></div>
                                </footer>
                              </body>
                            </html>
                        """.trimIndent()
                    )
                    url.contains("empty-search-with-footer-captcha") -> SourceHttpResponse(
                        statusCode = 200,
                        body = """
                            <html><body>
                              <p>No comics matched your query.</p>
                              <footer><div class="g-recaptcha" data-sitekey="footerkey"></div></footer>
                            </body></html>
                        """.trimIndent()
                    )
                    url.contains("interstitial-200") -> SourceHttpResponse(
                        statusCode = 200,
                        body = """
                            <html>
                              <head><title>Just a moment...</title></head>
                              <body>
                                <div class="cf-turnstile" data-sitekey="turn123"></div>
                                <p>Verify you are human before accessing</p>
                              </body>
                            </html>
                        """.trimIndent()
                    )
                    url.contains("rate-limited") -> SourceHttpResponse(
                        statusCode = 429,
                        body = "Too Many Requests",
                        headers = mapOf("Retry-After" to "75")
                    )
                    else -> SourceHttpResponse(403, "<div class=\"cf-turnstile\"></div>", headers = mapOf("cf-mitigated" to "challenge"))
                }
            }
        }

        // HTTP 200 with widget scripts is NOT flagged as anti-bot challenge by transport
        assertNull(
            detectAntiBotChallengeReason(
                SourceHttpResponse(
                    200,
                    """<script src="https://www.google.com/recaptcha/api.js"></script><div class="h-captcha"></div>"""
                )
            )
        )

        val connector = HtmlSelectorSourceConnector(
            sourceId = "html_site",
            sourceName = "HTML Site",
            baseUrl = "https://open.example",
            httpTransport = transport
        )
        val cfg = SourceConfiguration(sourceId = "html_site", isEnabled = true)

        val normalSearch = connector.searchManga(
            SourceSearchQuery("tower"),
            cfg.copy(connectorConfigJson = """{"searchUrlTemplate":"{baseUrl}/normal-with-widgets?q={query}"}""")
        )
        assertTrue("Expected success on HTTP 200 page with comment captcha", normalSearch is AppResult.Success)
        assertEquals(1, (normalSearch as AppResult.Success).data.items.size)

        val normalPages = connector.getPageList("https://open.example/normal-with-widgets", cfg)
        assertTrue(normalPages is AppResult.Success)

        val emptySearch = connector.searchManga(
            SourceSearchQuery("none"),
            cfg.copy(connectorConfigJson = """{"searchUrlTemplate":"{baseUrl}/empty-search-with-footer-captcha?q={query}"}""")
        )
        assertTrue("Empty search with footer captcha must succeed with 0 items", emptySearch is AppResult.Success)
        assertEquals(0, (emptySearch as AppResult.Success).data.items.size)

        val interstitialErr = connector.getPageList("https://open.example/interstitial-200", cfg) as AppResult.Error
        assertTrue(interstitialErr.sourceErrorOrNull() is SourceError.AccessBlocked)

        val rateLimitErr = transport.executeAuthorizedGet(
            sourceId = "html_site",
            url = "https://open.example/rate-limited",
            headers = emptyMap(),
            timeoutMillis = 5_000L
        ) as AppResult.Error
        val typedRateLimit = rateLimitErr.sourceErrorOrNull() as? SourceError.RateLimited
        assertNotNull("Expected SourceError.RateLimited on 429, got ${rateLimitErr.sourceErrorOrNull()}", typedRateLimit)
        assertEquals(75L, typedRateLimit?.retryAfterSeconds)
        assertEquals(SourceHealthState.RATE_LIMITED, typedRateLimit?.toHealthState())

        val checkerStatus = connector.checkAvailability(
            cfg.copy(baseUrlOverride = "https://open.example/rate-limited")
        )
        assertEquals(SourceHealthState.RATE_LIMITED, checkerStatus.state)
        assertTrue(checkerStatus.message.contains("75s"))

        // HTTP-date Retry-After parses cleanly
        val parsedDate = parseRetryAfterSeconds(
            headers = mapOf("retry-after" to "Wed, 02 Dec 2026 14:00:30 GMT"),
            nowMillis = java.time.ZonedDateTime.parse("Wed, 02 Dec 2026 14:00:00 GMT", java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        )
        assertEquals(30L, parsedDate)
    }

    private class StubTransport : SourceHttpTransport {
        override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
            SourceHttpResponse(200, "<html></html>")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class PartBWebtoonAndReaderUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ── Item 6 UI test ───────────────────────────────────────────────────────

    @Test
    fun `Item 6 - tall webtoon strip renders edge-to-edge proportionally without clipping or side gaps`() {
        val stripFile = File(tempFolder.root, "tall_strip.png")
        val bmp = Bitmap.createBitmap(300, 3000, Bitmap.Config.ARGB_8888)
        FileOutputStream(stripFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        val pageUri = Uri.fromFile(stripFile).toString()
        val session = ReaderSessionModel(
            mangaId = 501L,
            chapterId = 601L,
            mangaTitle = "Long Webtoon",
            chapterTitle = "Episode 1",
            totalPages = 1,
            initialPage = 1,
            pages = listOf(ReaderPageSource.DirectUri(pageUri))
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 501L,
                    chapterId = 601L,
                    onNavigateBack = {},
                    readerPreferences = ReaderPreferences(
                        defaultMode = ReaderMode.VERTICAL_SCROLL,
                        scaleType = ReaderScaleType.FIT_SCREEN,
                        webtoonGapless = true
                    ),
                    loadState = UiLoadState.Success(session)
                )
            }
        }

        // Wait until Coil finishes decoding the 300x3000 (1:10) bitmap and Box adapts beyond 4.5x height
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            val bounds = runCatching {
                composeRule.onNodeWithTag("reader_rendered_page_1").getUnclippedBoundsInRoot()
            }.getOrNull() ?: return@waitUntil false
            val width = (bounds.right - bounds.left).value
            val height = (bounds.bottom - bounds.top).value
            width > 350f && height > width * 7.5f
        }

        val finalBounds = composeRule.onNodeWithTag("reader_rendered_page_1").getUnclippedBoundsInRoot()
        val widthDp = (finalBounds.right - finalBounds.left).value
        val heightDp = (finalBounds.bottom - finalBounds.top).value
        assertTrue("Expected full screen width (~412dp), got $widthDp", widthDp >= 390f)
        assertTrue("Expected 10x tall strip (~4120dp, > 7.5x width), got height=$heightDp width=$widthDp", heightDp > widthDp * 7.5f)
    }

    // ── Item 9 UI tests ──────────────────────────────────────────────────────

    @Test
    fun `Item 9 - zoomed vertical scroll continues scrolling panels and progress writes are throttled`() {
        val reportedCallbacks = CopyOnWriteArrayList<Triple<Int, Int, Int>>()
        val session = ReaderSessionModel(
            mangaId = 701L,
            chapterId = 801L,
            mangaTitle = "Action Scroll",
            chapterTitle = "Ch 1",
            totalPages = 8,
            initialPage = 1,
            pages = emptyList()
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 701L,
                    chapterId = 801L,
                    onNavigateBack = {},
                    readerPreferences = ReaderPreferences(
                        defaultMode = ReaderMode.VERTICAL_SCROLL,
                        fullscreenByDefault = true
                    ),
                    loadState = UiLoadState.Success(session),
                    onPageChanged = { p, t, offset ->
                        reportedCallbacks += Triple(p, t, offset)
                    }
                )
            }
        }

        composeRule.waitForIdle()
        val callbacksAfterInit = reportedCallbacks.size

        // Activate zoom (~2.25x) via double tap
        composeRule.onNodeWithTag("reader_canvas_tap_area").performTouchInput {
            doubleClick(center)
        }
        composeRule.waitForIdle()

        // Swipe up repeatedly while zoomed: should pan panOffsetY to edge and then scroll LazyColumn items!
        repeat(8) {
            composeRule.onNodeWithTag("reader_canvas_tap_area").performTouchInput {
                swipeUp(startY = bottom - 80f, endY = top + 80f, durationMillis = 120L)
            }
            composeRule.waitForIdle()
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            reportedCallbacks.any { (page, _, offset) -> page > 1 || offset > 100 }
        }

        val progressed = reportedCallbacks.any { (page, _, offset) -> page > 1 || offset > 100 }
        assertTrue(
            "Expected zoomed vertical swipe to scroll webtoon instead of locking! Callbacks=$reportedCallbacks",
            progressed
        )
        // Throttled: 8 multi-hundred-pixel swipes must not spam dozens of pixel-by-pixel callbacks
        val swipeCallbackCount = reportedCallbacks.size - callbacksAfterInit
        assertTrue("Expected throttled callbacks, got $swipeCallbackCount", swipeCallbackCount in 1..20)
    }

    @Test
    fun `Item 9 - live ReaderRoute displays Loading instead of 24-page defaultSession flash while remote pages resolve`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as MangaFlowApplication
        val gate = CompletableDeferred<Unit>()
        val slowTransport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                gate.await()
                return SourceHttpResponse(
                    200,
                    """
                    <html><body>
                      <div class="reader-pages">
                        <img data-lazy-src="https://slow.example/p1.webp" />
                        <img data-lazy-src="https://slow.example/p2.webp" />
                      </div>
                    </body></html>
                    """.trimIndent()
                )
            }
        }
        val db = MangaFlowDatabase.buildInMemory(context)
        val container = DefaultAppContainer(
            context = context,
            dispatcherProvider = com.mangaflow.app.core.common.DefaultDispatcherProvider(),
            httpTransportOverride = slowTransport,
            databaseProvider = { db },
            searchHistoryFileOverride = tempFolder.newFile("nav_hist.json"),
            preferencesFileOverride = tempFolder.newFile("nav_prefs.json"),
            downloadsRootOverride = tempFolder.newFolder("nav_dl"),
            thumbnailsRootOverride = tempFolder.newFolder("nav_th"),
            credentialsFileOverride = tempFolder.newFile("nav_cr.json"),
            imageCacheDirOverride = tempFolder.newFolder("nav_img")
        )
        val (mangaId, chapterId) = runBlocking {
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "slow_web",
                    name = "Slow Web",
                    connectorType = com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR,
                    baseUrl = "https://slow.example"
                )
            )
            val mId = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = "slow_web",
                    sourceMangaKey = "series-slow",
                    title = "Remote Comic",
                    inLibrary = true
                )
            )
            val cId = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = mId,
                    sourceChapterKey = "https://slow.example/ch/1",
                    chapterNumber = 1.0,
                    title = "Chapter 1",
                    sourceUri = "https://slow.example/ch/1",
                    sourceFormat = ChapterSourceFormat.REMOTE,
                    pageCount = 0
                )
            )
            mId to cId
        }
        val previousContainer = app.container
        app.container = container
        try {
            lateinit var appState: com.mangaflow.app.presentation.navigation.MangaFlowAppState
            composeRule.setContent {
                appState = rememberMangaFlowAppState()
                MangaFlowTheme(themeMode = ThemeMode.DARK) {
                    MangaFlowApp(
                        currentThemeMode = ThemeMode.DARK,
                        onSelectThemeMode = {},
                        appState = appState,
                        isPreviewShowcaseEnabled = false
                    )
                }
            }

            composeRule.runOnIdle {
                appState.navigateToReader(mangaId = mangaId, chapterId = chapterId)
            }
            composeRule.onNodeWithTag("screen_reader").assertIsDisplayed()
            // Must show Loading state instead of 24-page defaultSession flash while remote HTTP is in-flight!
            composeRule.onNodeWithText("Opening chapter stream…").assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("Page 1 / 24").fetchSemanticsNodes().isEmpty())
            assertTrue(
                composeRule.onAllNodesWithText("Manga #$mangaId • Chapter #$chapterId")
                    .fetchSemanticsNodes().isEmpty()
            )

            // Unblock remote fetch -> resolves real 2-page session without ever rendering 24 dummy pages
            gate.complete(Unit)
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithText("Page 1 / 2").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Page 1 / 2").assertIsDisplayed()
            composeRule.onNodeWithText("Remote Comic").assertIsDisplayed()
        } finally {
            if (!gate.isCompleted) gate.complete(Unit)
            app.container = previousContainer
            db.close()
        }
    }

    @Test
    fun `Item 9 - ReaderViewModel observeSession deduplicates scrollOffset DB write re-emissions`() = runBlocking {
        val db = MangaFlowDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        val dispatcher = UnconfinedTestDispatcher()
        val testDispatchers = object : DispatcherProvider {
            override val io: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        val container = DefaultAppContainer(
            context = ApplicationProvider.getApplicationContext(),
            dispatcherProvider = testDispatchers,
            databaseProvider = { db },
            searchHistoryFileOverride = tempFolder.newFile("vm_hist.json"),
            preferencesFileOverride = tempFolder.newFile("vm_prefs.json"),
            downloadsRootOverride = tempFolder.newFolder("vm_dl"),
            thumbnailsRootOverride = tempFolder.newFolder("vm_th"),
            credentialsFileOverride = tempFolder.newFile("vm_cr.json"),
            imageCacheDirOverride = tempFolder.newFolder("vm_img")
        )
        try {
            container.sourceEngine.getRegisteredConnectors()
            container.sourceEngine.restorePersistedSources()
            val mId = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = com.mangaflow.app.domain.model.MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "s1",
                    title = "Series",
                    inLibrary = true
                )
            )
            val cId = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = mId,
                    sourceChapterKey = "c1",
                    chapterNumber = 1.0,
                    title = "Ep 1",
                    sourceUri = "",
                    sourceFormat = ChapterSourceFormat.CBZ,
                    pageCount = 10
                )
            )
            val vm = ReaderViewModel(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                readingProgressRepository = container.readingProgressRepository,
                chapterPageLoader = container.chapterPageLoader,
                dispatchers = testDispatchers
            )
            val collected = CopyOnWriteArrayList<UiLoadState<ReaderSessionModel>?>()
            val scope = kotlinx.coroutines.CoroutineScope(dispatcher)
            val collectJob = scope.launch {
                vm.observeSession(mId, cId).collect { collected += it }
            }

            val deadline = System.currentTimeMillis() + 3_000L
            while (collected.isEmpty() && System.currentTimeMillis() < deadline) {
                kotlinx.coroutines.delay(20L)
            }
            val initialCount = collected.size
            assertTrue("Expected initial observeSession emission, got $initialCount", initialCount >= 1)

            vm.recordPageProgress(mId, cId, currentPage = 1, totalPages = 10, scrollOffset = 200)
            kotlinx.coroutines.delay(150L)
            val baselineCount = collected.size

            vm.recordPageProgress(mId, cId, currentPage = 1, totalPages = 10, scrollOffset = 450)
            kotlinx.coroutines.delay(50L)
            vm.recordPageProgress(mId, cId, currentPage = 1, totalPages = 10, scrollOffset = 620)
            kotlinx.coroutines.delay(50L)
            vm.recordPageProgress(mId, cId, currentPage = 1, totalPages = 10, scrollOffset = 780)
            kotlinx.coroutines.delay(250L)

            val saved = container.readingProgressRepository.getProgressForChapter(cId)
            assertEquals(780, saved?.scrollOffset)
            assertEquals(
                "Writing intra-page scroll offsets must not churn observeSession emissions!",
                baselineCount,
                collected.size
            )
            collectJob.cancel()
        } finally {
            db.close()
        }
    }
}
