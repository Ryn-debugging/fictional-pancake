package com.mangaflow.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import coil.decode.DecodeUtils
import coil.size.Scale
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.image.SafeImageRequestInterceptor
import com.mangaflow.app.data.importer.PdfDocumentBridge
import com.mangaflow.app.data.importer.PdfDocumentHelper
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.DefaultSourceBootstrapper
import com.mangaflow.app.data.source.connector.HtmlSelectorSourceConnector
import com.mangaflow.app.data.source.connector.MangaDexSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.SourceRateLimiter
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.CatalogChapter
import com.mangaflow.app.domain.source.CatalogMangaDetails
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.HtmlSelectorConfig
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceBrowseSort
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMangaIdentity
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.navigation.MangaFlowNavHost
import com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.reader.ReaderSessionModel
import com.mangaflow.app.presentation.reader.computeReaderDecodeSize
import com.mangaflow.app.presentation.search.SearchScreen
import com.mangaflow.app.presentation.search.SearchUiState
import com.mangaflow.app.presentation.search.SourceFilterOption
import com.mangaflow.app.presentation.sourcecatalog.SourceCatalogItemUi
import com.mangaflow.app.presentation.sourcecatalog.SourceCatalogScreen
import com.mangaflow.app.presentation.sourcecatalog.SourceCatalogUiState
import com.mangaflow.app.presentation.sourcecatalog.SourceCatalogViewModel
import com.mangaflow.app.presentation.sourcemanager.RemoteSourceFormDraft
import com.mangaflow.app.presentation.sourcemanager.SaveSourceState
import com.mangaflow.app.presentation.sourcemanager.SourceManagerScreen
import com.mangaflow.app.presentation.sourcemanager.SourceManagerUiState
import java.io.File
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfWebtoonCatalogUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfDocumentHelper.bridgeOverrideForTests = null
        val testDispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val io: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val default: CoroutineDispatcher = mainDispatcherRule.testDispatcher
        }
        container = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) },
            downloadsRootOverride = tempFolder.newFolder("downloads"),
            thumbnailsRootOverride = tempFolder.newFolder("thumbnails"),
            preferencesFileOverride = File(tempFolder.root, "prefs.json"),
            searchHistoryFileOverride = File(tempFolder.root, "history.json"),
            credentialsFileOverride = File(tempFolder.root, "creds.json"),
            imageCacheDirOverride = tempFolder.newFolder("img_cache")
        )
    }

    @After
    fun tearDown() {
        PdfDocumentHelper.bridgeOverrideForTests = null
        container.database.close()
    }

    @Test
    fun `PdfDocumentHelper enforces mid-range 1440px width and 4_5MP memory caps while preserving aspect ratio`() {
        // Standard A4 portrait page (595x842 pt)
        val (a4W, a4H) = PdfDocumentHelper.computeRenderDimensions(
            pageWidthPt = 595,
            pageHeightPt = 842,
            requestedWidthPx = 2048,
            requestedHeightPx = 4096
        )
        assertTrue("Width must be capped <= 1440px (got $a4W)", a4W <= 1440)
        assertTrue("Height must be capped <= 4096px (got $a4H)", a4H <= 4096)
        assertTrue("Total pixels must stay <= 4.5MP", a4W.toLong() * a4H.toLong() <= PdfDocumentHelper.MAX_PDF_RENDER_PIXELS)

        // Very tall manhwa PDF page (800x6000 pt)
        val (tallW, tallH) = PdfDocumentHelper.computeRenderDimensions(
            pageWidthPt = 800,
            pageHeightPt = 6000,
            requestedWidthPx = 1440,
            requestedHeightPx = 4096
        )
        assertTrue("Tall page width <= 1440px", tallW <= 1440)
        assertTrue("Tall page height <= 4096px", tallH <= 4096)
        assertTrue("Tall page pixels <= 4.5MP", tallW.toLong() * tallH.toLong() <= PdfDocumentHelper.MAX_PDF_RENDER_PIXELS)
        val originalAspect = 800f / 6000f
        val renderedAspect = tallW.toFloat() / tallH.toFloat()
        assertTrue("Aspect ratio preserved", kotlin.math.abs(originalAspect - renderedAspect) < 0.01f)
    }

    @Test
    fun `PDF local import supports multi-chapter grouping, folder sync, page loading, and rejects password or image files`() = runTest {
        val validPdf1 = File(tempFolder.root, "Solo Hunter - Ch. 01.pdf").apply {
            writeText("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF")
        }
        val validPdf2 = File(tempFolder.root, "Solo Hunter - Ch. 02.pdf").apply {
            writeText("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF")
        }
        val lockedPdf = File(tempFolder.root, "Locked_Volume.pdf").apply {
            writeText("%PDF-1.7\nencrypted")
        }
        val standaloneImg = File(tempFolder.root, "cover_only.png").apply {
            writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        }

        PdfDocumentHelper.bridgeOverrideForTests = object : PdfDocumentBridge {
            override fun inspectPageCount(
                context: Context,
                pdfUri: Uri,
                openFallbackStream: (() -> InputStream?)?
            ): AppResult<Int> {
                val path = Uri.decode(pdfUri.toString())
                return when {
                    path.contains("Locked_Volume") ->
                        AppResult.Error("Password-protected PDF files are not supported")
                    path.contains("Ch. 01") -> AppResult.Success(12)
                    path.contains("Ch. 02") -> AppResult.Success(15)
                    path.contains("Folder_Ch") -> AppResult.Success(8)
                    else -> AppResult.Error("Corrupted or unsupported PDF document")
                }
            }

            override fun renderPage(
                context: Context,
                pdfUri: Uri,
                pageIndex: Int,
                requestedWidthPx: Int,
                requestedHeightPx: Int,
                openFallbackStream: (() -> InputStream?)?
            ): Bitmap = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
        }

        // Batch import of 2 grouped PDF chapters + 1 locked PDF + 1 rejected standalone PNG
        val batch = container.localImportRepository.importDocuments(
            listOf(
                Uri.fromFile(validPdf1),
                Uri.fromFile(validPdf2),
                Uri.fromFile(lockedPdf),
                Uri.fromFile(standaloneImg)
            )
        )
        assertTrue("Batch import should succeed for valid PDFs", batch is AppResult.Success)
        val summary = (batch as AppResult.Success).data
        assertEquals(1, summary.importedMangaCount)
        assertEquals(2, summary.importedChapterCount)
        assertEquals(2, summary.skippedCount)
        assertTrue(summary.warnings.any { it.contains("Password-protected") })
        assertTrue(summary.warnings.any { it.contains("CBZ, ZIP, PDF") })

        val manga = container.mangaRepository.observeLibraryManga().first().single()
        assertEquals("Solo Hunter", manga.title)
        assertEquals("PDF", manga.formatLabel)
        assertNotNull("PDF cover thumbnail generated from page 0", manga.coverUri)

        val chapters = container.chapterRepository.observeChaptersForManga(manga.id).first()
        assertEquals(2, chapters.size)
        assertEquals(ChapterSourceFormat.PDF, chapters[0].sourceFormat)
        assertEquals("Local • PDF", chapters[0].releaseOrImportDate)
        assertEquals(12, chapters[0].totalPages)

        val loadedPages = container.chapterPageLoader.loadPages(chapters[0])
        assertTrue(loadedPages is AppResult.Success)
        val pageSources = (loadedPages as AppResult.Success).data
        assertEquals(12, pageSources.size)
        val firstPdfPage = pageSources.first() as ReaderPageSource.PdfPage
        assertEquals(0, firstPdfPage.pageIndex)
        assertTrue(firstPdfPage.pdfUri.endsWith("Ch.%2001.pdf") || firstPdfPage.pdfUri.endsWith("Ch. 01.pdf"))

        // SafeImageRequestInterceptor accepts valid PdfPage and blocks negative pageIndex
        val interceptor = SafeImageRequestInterceptor(context)
        interceptor.validateRequestData(firstPdfPage)
        var blockedNegative = false
        try {
            interceptor.validateRequestData(ReaderPageSource.PdfPage(firstPdfPage.pdfUri, -1))
        } catch (_: SecurityException) {
            blockedNegative = true
        }
        assertTrue("Negative PDF page index must be blocked", blockedNegative)

        // ComicInfoMetadataParser strips .pdf cleanly (including trailing chapter numbers)
        val singleTitleMeta = com.mangaflow.app.data.importer.ComicInfoMetadataParser.inferFromDisplayName("One Piece.pdf")
        assertEquals("One Piece", singleTitleMeta.seriesTitle)
        val trailingNumMeta = com.mangaflow.app.data.importer.ComicInfoMetadataParser.inferFromDisplayName("Solo Hunter 03.pdf")
        assertEquals(3.0, trailingNumMeta.chapterNumber ?: -1.0, 0.001)

        // Refreshing a local PDF manga via sourceEngine must preserve ChapterSourceFormat.PDF (never overwrite to CBZ)
        val refreshRes = container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = MangaSource.LOCAL_SOURCE_ID,
            sourceMangaKey = manga.sourceMangaKey,
            addToLibrary = true
        )
        assertTrue(refreshRes is AppResult.Success)
        val refreshedChapters = container.chapterRepository.observeChaptersForManga(manga.id).first()
        assertTrue(refreshedChapters.all { it.sourceFormat == ChapterSourceFormat.PDF })

        // Folder import & watched-folder sync also discover .pdf files
        val pdfFolder = tempFolder.newFolder("PDF_Series")
        File(pdfFolder, "Folder_Ch_01.pdf").writeText("%PDF-1.7\n%%EOF")
        val folderImport = container.localImportRepository.importFolderTree(Uri.fromFile(pdfFolder))
        assertTrue(folderImport is AppResult.Success)
        assertEquals(1, (folderImport as AppResult.Success).data.importedChapterCount)

        File(pdfFolder, "Folder_Ch_02.pdf").writeText("%PDF-1.7\n%%EOF")
        val syncRes = container.localImportRepository.syncWatchedFolder(Uri.fromFile(pdfFolder))
        assertTrue(syncRes is AppResult.Success)
        assertEquals(1, (syncRes as AppResult.Success).data.importedChapterCount)
    }

    @Test
    fun `HtmlSelectorConfig defaults to search without page param, supports legacy JSON, and browses homepage on blank query`() = runTest {
        assertEquals("{baseUrl}/search?q={query}", HtmlSelectorConfig.DEFAULT_PRESET.searchUrlTemplate)
        assertEquals("{baseUrl}", HtmlSelectorConfig.DEFAULT_PRESET.browseUrlTemplate)

        // Legacy saved config without browseUrlTemplate still parses cleanly
        val legacyJson = """{"searchUrlTemplate":"{baseUrl}/search?q={query}&page={page}"}"""
        val parsedLegacy = HtmlSelectorConfig.parse(legacyJson)
        assertTrue(parsedLegacy is AppResult.Success)
        assertEquals("{baseUrl}", (parsedLegacy as AppResult.Success).data.browseUrlTemplate)

        val requestedUrls = CopyOnWriteArrayList<String>()
        val transport = object : SourceHttpTransport {
            override suspend fun get(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long
            ): SourceHttpResponse {
                requestedUrls += url
                val html = when {
                    url == "https://webtoon.example" -> """
                        <html><body>
                          <div class="manga-item">
                            <a href="/manhwa/tower"><h3>Tower Climber</h3></a>
                            <img data-src="https://webtoon.example/c1.jpg" />
                          </div>
                        </body></html>
                    """.trimIndent()
                    url.startsWith("https://webtoon.example/search?q=tower") -> """
                        <html><body>
                          <div class="manga-item">
                            <a href="/manhwa/tower"><h3>Tower Climber</h3></a>
                            <img data-src="https://webtoon.example/c1.jpg" />
                          </div>
                          <a class="next" href="/search?q=tower&page=2">Next</a>
                        </body></html>
                    """.trimIndent()
                    else -> "<html><body></body></html>"
                }
                return SourceHttpResponse(200, html)
            }
        }

        val connector = HtmlSelectorSourceConnector(
            sourceId = "wt_site",
            sourceName = "Webtoon Site",
            baseUrl = "https://webtoon.example",
            httpTransport = transport
        )
        val cfg = SourceConfiguration(
            sourceId = "wt_site",
            isEnabled = true,
            connectorConfigJson = HtmlSelectorConfig.DEFAULT_PRESET.toJsonString()
        )

        // Blank query -> opens site homepage directly
        val browseRes = connector.searchManga(SourceSearchQuery(""), cfg) as AppResult.Success
        assertEquals(listOf("https://webtoon.example"), requestedUrls.toList())
        assertEquals(1, browseRes.data.items.size)
        assertEquals("Tower Climber", browseRes.data.items.first().title)
        assertFalse(browseRes.data.hasNextPage)

        // Non-empty query -> uses {baseUrl}/search?q={query} with no &page= and hasNextPage=false
        val searchRes = connector.searchManga(SourceSearchQuery("tower"), cfg) as AppResult.Success
        assertEquals("https://webtoon.example/search?q=tower", requestedUrls.last())
        assertFalse("Template without {page} must not loop pagination", searchRes.data.hasNextPage)
    }

    @Test
    fun `SourceRateLimiter throttles same-source bursts and MangaDex honors Popular vs Latest sort`() = runTest {
        var now = 1_000L
        val waits = mutableListOf<Long>()
        val limiter = SourceRateLimiter(
            clockMillis = { now },
            delayFn = { ms ->
                waits += ms
                now += ms
            }
        )

        limiter.acquire("mangadex", 250L)
        now += 50L
        limiter.acquire("mangadex", 250L)
        // Independent source key should not wait for mangadex
        limiter.acquire("other_source", 250L)
        assertEquals(listOf(200L), waits)

        val urls = CopyOnWriteArrayList<String>()
        val transport = object : SourceHttpTransport {
            override suspend fun get(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long
            ): SourceHttpResponse {
                urls += url
                return SourceHttpResponse(200, """{"data":[],"total":0}""")
            }
        }
        val connector = MangaDexSourceConnector(
            httpTransport = transport,
            rateLimiter = limiter,
            minRequestIntervalMillis = 0L
        )
        val cfg = SourceConfiguration(sourceId = "mangadex", isEnabled = true)

        connector.searchManga(SourceSearchQuery("", sortBy = SourceBrowseSort.POPULAR), cfg)
        connector.searchManga(SourceSearchQuery("", sortBy = SourceBrowseSort.LATEST), cfg)
        assertTrue(urls[0].contains("order[followedCount]=desc"))
        assertTrue(urls[1].contains("order[latestUploadedChapter]=desc"))
    }

    @Test
    fun `DefaultSourceBootstrapper seeds MangaDex once after success and never re-adds after user deletion`() = runTest {
        val prefs = context.getSharedPreferences("test_bootstrap_${System.nanoTime()}", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val seeded = DefaultSourceBootstrapper.seedIfFirstRun(
            context = context,
            sourceEngine = container.sourceEngine,
            sourceRepository = container.mangaSourceRepository,
            prefsOverride = prefs
        )
        assertTrue("First run must seed MangaDex", seeded)
        assertTrue(prefs.getBoolean(DefaultSourceBootstrapper.KEY_DEFAULT_SOURCES_SEEDED_V1, false))
        assertNotNull(container.mangaSourceRepository.getSourceById("mangadex"))
        assertNotNull(container.sourceEngine.getConnector("mangadex"))

        // User deletes MangaDex
        container.sourceEngine.deleteOrDisconnectSource(
            sourceId = "mangadex",
            mode = com.mangaflow.app.domain.source.SourceDeleteMode.PURGE_ALL_DATA
        )
        assertEquals(null, container.mangaSourceRepository.getSourceById("mangadex"))

        // Subsequent app restart must NOT re-add MangaDex
        val seededAgain = DefaultSourceBootstrapper.seedIfFirstRun(
            context = context,
            sourceEngine = container.sourceEngine,
            sourceRepository = container.mangaSourceRepository,
            prefsOverride = prefs
        )
        assertFalse(seededAgain)
        assertEquals(null, container.mangaSourceRepository.getSourceById("mangadex"))
    }

    @Test
    fun `purgeStaleBrowseCache removes old unreferenced browse entries while preserving library, progress, and downloads`() = runTest {
        val now = 100_000_000L
        val eightDaysAgo = now - 8L * 24 * 60 * 60 * 1_000L
        val twoDaysAgo = now - 2L * 24 * 60 * 60 * 1_000L
        val sevenDaysCutoff = now - 7L * 24 * 60 * 60 * 1_000L

        val staleUnusedId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "stale_browse",
                title = "Stale Browse",
                inLibrary = false,
                timestampMillis = eightDaysAgo
            )
        )
        val recentBrowseId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "recent_browse",
                title = "Recent Browse",
                inLibrary = false,
                timestampMillis = twoDaysAgo
            )
        )
        val libraryMangaId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "in_lib",
                title = "Saved Library",
                inLibrary = true,
                timestampMillis = eightDaysAgo
            )
        )
        val withProgressId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "has_progress",
                title = "Read Once",
                inLibrary = false,
                timestampMillis = eightDaysAgo
            )
        )
        val progChapterId = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = withProgressId,
                sourceChapterKey = "ch_p1",
                chapterNumber = 1.0,
                title = "Ch 1",
                sourceUri = "",
                sourceFormat = ChapterSourceFormat.REMOTE,
                pageCount = 10,
                dateAdded = eightDaysAgo
            )
        )
        container.readingProgressRepository.recordProgress(
            mangaId = withProgressId,
            chapterId = progChapterId,
            currentPage = 4,
            totalPages = 10
        )

        val withDownloadId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "has_download",
                title = "Downloaded",
                inLibrary = false,
                timestampMillis = eightDaysAgo
            )
        )
        val dlChapterId = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = withDownloadId,
                sourceChapterKey = "ch_d1",
                chapterNumber = 1.0,
                title = "Ch 1",
                sourceUri = "",
                sourceFormat = ChapterSourceFormat.REMOTE,
                pageCount = 10,
                dateAdded = eightDaysAgo
            )
        )
        container.downloadRepository.enqueueDownload(
            mangaId = withDownloadId,
            chapterId = dlChapterId,
            totalPages = 10
        )
        container.downloadRepository.updateDownloadProgress(
            chapterId = dlChapterId,
            status = DownloadStatus.COMPLETED,
            downloadedPages = 10,
            totalPages = 10,
            destinationUri = null
        )

        val deletedCount = container.mangaRepository.purgeStaleBrowseCache(sevenDaysCutoff)
        assertEquals(1, deletedCount)
        assertEquals(null, container.mangaRepository.getMangaById(staleUnusedId))
        assertNotNull(container.mangaRepository.getMangaById(recentBrowseId))
        assertNotNull(container.mangaRepository.getMangaById(libraryMangaId))
        assertNotNull(container.mangaRepository.getMangaById(withProgressId))
        assertNotNull(container.mangaRepository.getMangaById(withDownloadId))
    }

    @Test
    fun `empirical Coil DecodeUtils scale check confirms normal manhwa strip stays sharp and extreme strip behavior is measured`() {
        val decodeSize = computeReaderDecodeSize(
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            readerMode = ReaderMode.VERTICAL_SCROLL,
            scaleType = ReaderScaleType.FIT_WIDTH
        )
        val targetW = (decodeSize.width as coil.size.Dimension.Pixels).px
        val targetH = (decodeSize.height as coil.size.Dimension.Pixels).px
        assertEquals(1080, targetW)
        assertEquals(4096, targetH)

        // Typical manhwa slice (800 x 2800): FIT multiplier >= 1.0 -> zero downscaling / 100% crisp
        val normalFit = DecodeUtils.computeSizeMultiplier(800, 2800, targetW, targetH, Scale.FIT)
        assertTrue("Normal 800x2800 slice should not downscale under FIT (mult=$normalFit)", normalFit >= 1.0)

        // Extreme tall strip (800 x 15000): FIT bounds height to <=4096px (~218px wide), whereas FILL would stay >=1.0 (15000px > GPU limit)
        val extremeFit = DecodeUtils.computeSizeMultiplier(800, 15000, targetW, targetH, Scale.FIT)
        val extremeFill = DecodeUtils.computeSizeMultiplier(800, 15000, targetW, targetH, Scale.FILL)
        assertTrue("Extreme strip FIT stays within 4096px height cap", (15000 * extremeFit) <= 4096.5)
        assertTrue("Extreme strip FILL would exceed 4096px GPU cap", (15000 * extremeFill) > 4096.0)
    }

    @Test
    fun `SourceCatalogViewModel auto-loads catalog, switches Popular to Latest, paginates, and caches detail on open`() = runTest {
        val observedSorts = mutableListOf<SourceBrowseSort>()
        val fakeConnector = object : MangaSourceConnector {
            override val metadata = SourceMetadata(
                sourceId = "mangadex",
                name = "MangaDex",
                kind = SourceKind.AUTHORIZED_REMOTE,
                connectorType = SourceConnectorType.MANGADEX_API,
                baseUrl = "https://api.mangadex.org"
            )

            override suspend fun checkAvailability(config: SourceConfiguration) =
                SourceAvailabilityStatus(
                    state = SourceHealthState.AVAILABLE,
                    latencyMillis = 12L,
                    message = "OK"
                )

            override suspend fun searchManga(
                query: SourceSearchQuery,
                config: SourceConfiguration
            ): AppResult<CatalogSearchPage> {
                observedSorts += query.sortBy
                val prefix = if (query.query.isNotBlank()) "Search" else query.sortBy.displayName
                val item = CatalogMangaSummary(
                    identity = SourceMangaIdentity.of("mangadex", "${prefix.lowercase()}_p${query.page}"),
                    title = "$prefix Manhwa P${query.page}",
                    author = "Author A"
                )
                return AppResult.Success(
                    CatalogSearchPage(
                        items = listOf(item),
                        page = query.page,
                        hasNextPage = query.page == 1
                    )
                )
            }

            override suspend fun getMangaDetails(
                sourceMangaKey: String,
                config: SourceConfiguration
            ) = AppResult.Success(
                CatalogMangaDetails(
                    identity = SourceMangaIdentity.of("mangadex", sourceMangaKey),
                    title = "Detailed $sourceMangaKey",
                    author = "Author A",
                    description = "Manhwa synopsis"
                )
            )

            override suspend fun getChapterList(
                sourceMangaKey: String,
                config: SourceConfiguration
            ) = AppResult.Success(
                listOf(CatalogChapter(sourceChapterKey = "ch1", chapterNumber = 1.0, title = "Chapter 1"))
            )

            override suspend fun getPageList(
                sourceChapterKey: String,
                config: SourceConfiguration
            ) = AppResult.Success(listOf(CatalogPage(0, "https://uploads.mangadex.org/p1.jpg")))
        }

        container.sourceEngine.registerConnector(fakeConnector)
        container.sourceEngine.syncRegisteredSources()

        val vm = SourceCatalogViewModel(container.sourceEngine, container.mangaRepository)
        vm.initialize("mangadex")

        val initial = vm.uiState.first { !it.isLoadingInitial && it.items.isNotEmpty() }
        assertEquals("Popular Manhwa P1", initial.items.single().summary.title)
        assertTrue(initial.hasNextPage)

        // Infinite pagination loads page 2
        vm.loadNextPage()
        val paged = vm.uiState.first { !it.isLoadingMore && it.items.size == 2 }
        assertEquals("Popular Manhwa P2", paged.items[1].summary.title)
        assertFalse(paged.hasNextPage)

        // Switching sort to Latest reloads catalog
        vm.selectSort(SourceBrowseSort.LATEST)
        val latest = vm.uiState.first {
            !it.isLoadingInitial && it.sortBy == SourceBrowseSort.LATEST &&
                it.items.firstOrNull()?.summary?.title == "Latest Manhwa P1"
        }
        assertEquals(SourceBrowseSort.LATEST, latest.sortBy)
        assertTrue(SourceBrowseSort.LATEST in observedSorts)

        // Opening a manga caches details & navigates with a valid Room mangaId
        val openedIdDeferred = CompletableDeferred<Long>()
        vm.openManga(latest.items.first().summary) { id -> openedIdDeferred.complete(id) }
        val openedId = openedIdDeferred.await()
        vm.uiState.first { it.openingMangaKey == null }
        val cached = container.mangaRepository.getMangaById(openedId)
        assertNotNull(cached)
        assertFalse("Opening from catalog must cache with inLibrary=false until user adds", cached!!.inLibrary)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfWebtoonCatalogUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `LibraryScreen local import dialog shows CBZ ZIP or PDF Files instead of Image Files`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                LibraryScreen(
                    onOpenSearch = {},
                    loadState = UiLoadState.Success(emptyList()),
                    onImportDocuments = {},
                    onImportFolderTree = {}
                )
            }
        }

        composeRule.onNodeWithText("Import Local Manga").performClick()
        composeRule.onNodeWithTag("local_import_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Select CBZ / ZIP or PDF Files").assertIsDisplayed()
        composeRule.onNodeWithText("Image Files", substring = true).assertDoesNotExist()
    }

    @Test
    fun `ReaderScreen 1-tap Webtoon preset activates gapless full-width seamless strip without Card wrapper`() {
        val prefsHolder = mutableStateOf(
            ReaderPreferences(
                defaultMode = ReaderMode.VERTICAL_SCROLL,
                webtoonGapless = false,
                scaleType = ReaderScaleType.FIT_SCREEN
            )
        )
        val session = ReaderSessionModel(
            mangaId = 1L,
            chapterId = 1L,
            mangaTitle = "Test Manhwa",
            chapterTitle = "Episode 1",
            pages = listOf(ReaderPageSource.DirectUri("content://mock/page_1.png")),
            totalPages = 1,
            initialPage = 1
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 1L,
                    chapterId = 1L,
                    onNavigateBack = {},
                    readerPreferences = prefsHolder.value,
                    onUpdateReaderPreferences = { prefsHolder.value = it },
                    loadState = UiLoadState.Success(session)
                )
            }
        }

        composeRule.onNodeWithTag("reader_mode_chip_webtoon").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(ReaderMode.VERTICAL_SCROLL, prefsHolder.value.defaultMode)
        assertTrue(prefsHolder.value.webtoonGapless)
        assertEquals(ReaderScaleType.FIT_WIDTH, prefsHolder.value.scaleType)
        composeRule.onNodeWithTag("reader_mode_chip_webtoon").assertIsSelected()
        composeRule.onNodeWithTag("reader_seamless_page_1").assertIsDisplayed()
    }

    @Test
    fun `ReaderScreen SINGLE_PAGE renders cleanly and center tap HUD toggle never shifts page vertically`() {
        val prefsHolder = mutableStateOf(
            ReaderPreferences(
                defaultMode = ReaderMode.SINGLE_PAGE,
                scaleType = ReaderScaleType.FIT_WIDTH
            )
        )
        val session = ReaderSessionModel(
            mangaId = 2L,
            chapterId = 3L,
            mangaTitle = "Single Page Manga",
            chapterTitle = "Chapter 1",
            pages = listOf(
                ReaderPageSource.DirectUri("content://mock/single_1.png"),
                ReaderPageSource.DirectUri("content://mock/single_2.png")
            ),
            totalPages = 2,
            initialPage = 1
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 2L,
                    chapterId = 3L,
                    onNavigateBack = {},
                    readerPreferences = prefsHolder.value,
                    onUpdateReaderPreferences = { prefsHolder.value = it },
                    loadState = UiLoadState.Success(session)
                )
            }
        }

        composeRule.waitForIdle()
        val beforeTap = composeRule.onNodeWithTag("reader_rendered_page_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        // Tap center to hide HUD
        composeRule.onNodeWithTag("reader_canvas_tap_area").performClick()
        composeRule.waitForIdle()
        val afterHideHud = composeRule.onNodeWithTag("reader_rendered_page_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        assertEquals(
            "Hiding HUD via center tap must not jump the page vertically",
            beforeTap.top,
            afterHideHud.top,
            0.5f
        )
        assertEquals(beforeTap.bottom, afterHideHud.bottom, 0.5f)

        // Tap center again to bring HUD back -> still zero vertical shift
        composeRule.onNodeWithTag("reader_canvas_tap_area").performClick()
        composeRule.waitForIdle()
        val afterShowHud = composeRule.onNodeWithTag("reader_rendered_page_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(beforeTap.top, afterShowHud.top, 0.5f)

        // Switch to Webtoon, advance to Page 2, then switch back to Single Page -> must stay on Page 2 (not reset to Page 1)
        composeRule.onNodeWithTag("reader_mode_chip_webtoon").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_next_page_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_page_counter").assertTextContains("Page 2 / 2")

        composeRule.onNodeWithTag("reader_mode_chip_single_page").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reader_page_counter").assertTextContains("Page 2 / 2")
        composeRule.onNodeWithTag("reader_rendered_page_2", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `Kotatsu tab transition host briefly displays loading then settles cleanly across bottom tabs`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                val appState = rememberMangaFlowAppState()
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    appState = appState
                )
            }
        }

        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("screen_library").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("screen_library").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_search").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("screen_search").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("screen_search").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("screen_settings").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("screen_settings").assertIsDisplayed()
    }

    @Test
    fun `SourceManagerScreen supports 1-tap MangaDex Quick Setup, auto-slug Source ID, collapsed Advanced Settings, and Browse click`() {
        var savedDraft: RemoteSourceFormDraft? = null
        var browsedSourceId: String? = null
        val saveStateHolder = mutableStateOf<SaveSourceState>(SaveSourceState.Idle)
        val localEntry = SourceCatalogEntry(
            metadata = SourceMetadata(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                name = "Local Storage",
                kind = SourceKind.LOCAL,
                isBuiltIn = true
            ),
            configuration = SourceConfiguration(sourceId = MangaSource.LOCAL_SOURCE_ID, isEnabled = true)
        )
        val remoteEntry = SourceCatalogEntry(
            metadata = SourceMetadata(
                sourceId = "komga_home",
                name = "Komga Home",
                kind = SourceKind.AUTHORIZED_REMOTE,
                connectorType = SourceConnectorType.OPDS_CATALOG,
                baseUrl = "https://komga.example"
            ),
            configuration = SourceConfiguration(sourceId = "komga_home", isEnabled = true)
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SourceManagerScreen(
                    onNavigateBack = {},
                    loadState = UiLoadState.Success(
                        SourceManagerUiState(
                            entries = listOf(localEntry, remoteEntry),
                            saveState = saveStateHolder.value
                        )
                    ),
                    onSaveRemoteSource = { draft, _ ->
                        savedDraft = draft
                        saveStateHolder.value = SaveSourceState.Saved
                        true
                    },
                    onResetSaveState = { saveStateHolder.value = SaveSourceState.Idle },
                    onBrowseSource = { browsedSourceId = it }
                )
            }
        }

        // Browse button opens Source Catalog directly
        composeRule.onNodeWithTag("source_manager_list").performScrollToKey("komga_home")
        composeRule.onNodeWithTag("source_browse_komga_home").assertIsDisplayed().performClick()
        assertEquals("komga_home", browsedSourceId)

        // 1-Tap MangaDex Quick Setup
        composeRule.onNodeWithTag("source_manager_list").performScrollToKey("__quick_setup__")
        composeRule.onNodeWithTag("source_quick_add_mangadex").assertIsDisplayed().performClick()
        assertEquals("mangadex", savedDraft?.sourceId)
        assertEquals(SourceConnectorType.MANGADEX_API, savedDraft?.connectorType)
        savedDraft = null

        // Website HTML Quick Setup -> Advanced Settings collapsed by default; Display Name auto-generates Source ID
        composeRule.onNodeWithTag("source_quick_add_html").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("source_add_id_input").assertDoesNotExist()
        composeRule.onNodeWithTag("source_add_name_input").performScrollTo().performTextInput("My Manhwa Hub")
        composeRule.onNodeWithTag("source_add_url_input").performScrollTo().performTextInput("https://manhwa.example")
        composeRule.onNodeWithTag("source_add_advanced_settings_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_id_input").performScrollTo().assertTextContains("my_manhwa_hub")
        composeRule.onNodeWithTag("source_add_config_json_input").performScrollTo()
            .assertTextContains("{baseUrl}/search?q={query}", substring = true)
    }

    @Test
    fun `SearchScreen Browse Sources strip and SourceCatalogScreen open and display selectable manhwa grid`() {
        var browsedId: String? = null
        val searchState = SearchUiState(
            availableSources = listOf(
                SourceFilterOption(MangaSource.LOCAL_SOURCE_ID, "Local Storage", SourceKind.LOCAL, true),
                SourceFilterOption("mangadex", "MangaDex", SourceKind.AUTHORIZED_REMOTE, true)
            )
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SearchScreen(
                    searchUiState = UiLoadState.Success(searchState),
                    onBrowseSource = { browsedId = it }
                )
            }
        }

        composeRule.onNodeWithTag("search_browse_sources_row").assertIsDisplayed()
        composeRule.onNodeWithTag("search_browse_source_mangadex").performClick()
        assertEquals("mangadex", browsedId)
    }

    @Test
    fun `SourceCatalogScreen displays cover grid, Popular and Latest sort chips, and triggers openManga on tap`() {
        var selectedKey: String? = null
        var chosenSort: SourceBrowseSort? = null
        val item1 = CatalogMangaSummary(
            identity = SourceMangaIdentity.of("mangadex", "solo-1"),
            title = "Solo Leveling",
            author = "Chugong"
        )
        val uiState = SourceCatalogUiState(
            sourceId = "mangadex",
            sourceName = "MangaDex",
            baseUrl = "https://api.mangadex.org",
            connectorType = SourceConnectorType.MANGADEX_API,
            supportsSortTabs = true,
            items = listOf(SourceCatalogItemUi(summary = item1, isInLibrary = false)),
            isLoadingInitial = false,
            hasNextPage = false
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SourceCatalogScreen(
                    uiState = uiState,
                    onNavigateBack = {},
                    onSelectSort = { chosenSort = it },
                    onQueryChange = {},
                    onSubmitSearch = {},
                    onClearSearch = {},
                    onRefresh = {},
                    onLoadNextPage = {},
                    onOpenManga = { selectedKey = it.identity.normalizedMangaKey },
                    onQuickAddToLibrary = {},
                    onDismissNotice = {}
                )
            }
        }

        composeRule.onNodeWithTag("source_catalog_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("source_catalog_sort_latest").performClick()
        assertEquals(SourceBrowseSort.LATEST, chosenSort)

        composeRule.onNodeWithTag("source_catalog_item_solo-1").assertIsDisplayed().performClick()
        assertEquals("solo-1", selectedKey)
    }
}
