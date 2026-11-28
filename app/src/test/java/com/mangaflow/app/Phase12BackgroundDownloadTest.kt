package com.mangaflow.app

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.permission.rememberNotificationPermissionGate
import com.mangaflow.app.data.download.ConcurrencyGate
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.download.DownloadScheduler
import com.mangaflow.app.data.download.InMemoryDownloadSettingsStore
import com.mangaflow.app.data.download.work.ChapterDownloadWorker
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceMetadata
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase12BackgroundDownloadUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var dispatchers: DispatcherProvider
    private lateinit var transport: ScriptedTransport
    private lateinit var container: DefaultAppContainer
    private lateinit var downloadsDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dispatcher = mainDispatcherRule.testDispatcher
        dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        transport = ScriptedTransport()
        downloadsDir = File(tempFolder.root, "downloads")
        container = DefaultAppContainer(
            context = context,
            dispatcherProvider = dispatchers,
            httpTransportOverride = transport,
            searchHistoryFileOverride = File(tempFolder.root, "history.json"),
            preferencesFileOverride = File(tempFolder.root, "prefs.json"),
            downloadsRootOverride = downloadsDir,
            thumbnailsRootOverride = File(tempFolder.root, "thumbnails"),
            databaseProvider = { ctx -> MangaFlowDatabase.buildInMemory(ctx) }
        )
    }

    @After
    fun tearDown() {
        (container.offlineDownloadManager as? DefaultOfflineDownloadManager)?.shutdown()
        container.database.close()
    }

    private class RecordingScheduler : DownloadScheduler {
        data class Call(val chapterId: Long, val wifiOnly: Boolean, val replace: Boolean)

        val scheduled = mutableListOf<Call>()
        val cancelled = mutableListOf<Long>()
        override fun schedule(mangaId: Long, chapterId: Long, wifiOnly: Boolean, replaceExisting: Boolean) {
            scheduled += Call(chapterId, wifiOnly, replaceExisting)
        }

        override fun cancel(chapterId: Long) {
            cancelled += chapterId
        }

        override fun cancelAll() = Unit
    }

    private fun managerWith(
        scheduler: DownloadScheduler,
        store: InMemoryDownloadSettingsStore = InMemoryDownloadSettingsStore()
    ) = DefaultOfflineDownloadManager(
        context = context,
        mangaRepository = container.mangaRepository,
        chapterRepository = container.chapterRepository,
        downloadRepository = container.downloadRepository,
        sourceEngineProvider = { container.sourceEngine },
        httpTransport = transport,
        dispatchers = dispatchers,
        downloadsRootOverride = downloadsDir,
        thumbnailsRootOverride = File(tempFolder.root, "thumbnails"),
        scheduler = scheduler,
        settingsStore = store
    )

    private data class Series(val mangaId: Long, val chapterIds: List<Long>, val baseUrl: String)

    private suspend fun seedSeries(
        sourceId: String,
        chapterKeys: List<String>,
        pagesPerChapter: Int = 2
    ): Series {
        val baseUrl = "https://$sourceId.example.org".lowercase().replace("_", "-")
        val mangaKey = "series-$sourceId"
        container.sourceEngine.registerConnector(
            AuthorizedJsonSourceConnector(
                metadata = SourceMetadata(
                    sourceId = sourceId,
                    name = "Phase12 $sourceId",
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    baseUrl = baseUrl
                ),
                httpTransport = transport
            )
        )
        container.sourceEngine.syncRegisteredSources()
        transport.register("$baseUrl/manga/$mangaKey") {
            SourceHttpResponse(200, """{"key":"$mangaKey","title":"Series $sourceId","author":"A","genres":["Action"]}""")
        }
        val chaptersJson = chapterKeys.withIndex().joinToString(",") { (i, key) ->
            """{"key":"$key","chapter_number":${i + 1},"title":"Chapter ${i + 1}","page_count":$pagesPerChapter,"content_url":"$baseUrl/chapters/$key"}"""
        }
        transport.register("$baseUrl/manga/$mangaKey/chapters") {
            SourceHttpResponse(200, """{"chapters":[$chaptersJson]}""")
        }
        for (key in chapterKeys) {
            val pagesJson = (1..pagesPerChapter).joinToString(",") { idx ->
                """{"index":${idx - 1},"url":"$baseUrl/img/$key/page_$idx.png"}"""
            }
            transport.register("$baseUrl/chapters/$key/pages") {
                SourceHttpResponse(200, """{"pages":[$pagesJson]}""")
            }
            for (idx in 1..pagesPerChapter) {
                transport.registerBinary("$baseUrl/img/$key/page_$idx.png") { png(Color.rgb(30 * idx, 90, 150)) }
            }
        }
        val cached = (container.sourceEngine.fetchAndCacheMangaDetails(
            sourceId = sourceId,
            sourceMangaKey = mangaKey,
            addToLibrary = true
        ) as AppResult.Success).data
        return Series(cached.mangaId, cached.chapterIds, baseUrl)
    }

    private fun png(color: Int): ByteArray = ByteArrayOutputStream().also { out ->
        val bmp = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        bmp.recycle()
    }.toByteArray()

    private suspend fun awaitStatus(chapterId: Long, status: DownloadStatus) =
        container.downloadRepository.observeAllDownloads().first { list ->
            list.firstOrNull { it.chapterId == chapterId }?.status == status
        }.first { it.chapterId == chapterId }

    @Test
    fun `transient errors retry up to 3 attempts then fail while HTTP 404 fails immediately without retry`() = runBlocking {
        val series = seedSeries("RETRY_P12", listOf("t-ch", "p-ch"))
        val (transientId, permanentId) = series.chapterIds

        transport.registerBinary("${series.baseUrl}/img/t-ch/page_1.png") { throw IOException("Connection reset by peer") }
        transport.registerBinary("${series.baseUrl}/img/p-ch/page_1.png") { throw IOException("HTTP 404 fetching 'page'") }

        container.offlineDownloadManager.enqueueChapterDownload(series.mangaId, transientId)
        container.offlineDownloadManager.enqueueChapterDownload(series.mangaId, permanentId)

        val transientFailed = awaitStatus(transientId, DownloadStatus.FAILED)
        val permanentFailed = awaitStatus(permanentId, DownloadStatus.FAILED)

        assertEquals(3, transientFailed.attemptCount)
        assertEquals(3, transport.binaryCount("${series.baseUrl}/img/t-ch/page_1.png"))
        assertEquals(0, permanentFailed.attemptCount)
        assertEquals(1, transport.binaryCount("${series.baseUrl}/img/p-ch/page_1.png"))
    }

    @Test
    fun `a transient failure followed by success completes and keeps the attempt counter`() = runBlocking {
        val series = seedSeries("FLAKY_P12", listOf("f-ch"))
        val chapterId = series.chapterIds.single()
        val failures = AtomicInteger(1)
        transport.registerBinary("${series.baseUrl}/img/f-ch/page_2.png") {
            if (failures.getAndDecrement() > 0) throw IOException("Connection timed out") else png(Color.MAGENTA)
        }

        container.offlineDownloadManager.enqueueChapterDownload(series.mangaId, chapterId)
        val done = awaitStatus(chapterId, DownloadStatus.COMPLETED)

        assertEquals(2, done.downloadedPages)
        assertEquals(1, done.attemptCount)
    }

    @Test
    fun `recoverInterruptedDownloads requeues stale DOWNLOADING rows and resumes them to completion`() = runBlocking {
        val series = seedSeries("RECOVER_P12", listOf("r-ch"))
        val chapterId = series.chapterIds.single()
        container.downloadRepository.enqueueDownload(series.mangaId, chapterId, totalPages = 2)
        container.downloadRepository.updateDownloadProgress(
            chapterId = chapterId,
            status = DownloadStatus.DOWNLOADING,
            downloadedPages = 0,
            totalPages = 2
        )

        val recovered = container.offlineDownloadManager.recoverInterruptedDownloads()

        assertEquals(1, recovered)
        val done = awaitStatus(chapterId, DownloadStatus.COMPLETED)
        assertEquals(2, done.downloadedPages)
    }

    @Test
    fun `pauseAll resumeAll and cancelAll operate on the whole queue and clean files`() = runBlocking {
        val series = seedSeries("QUEUE_P12", listOf("q1", "q2", "q3"))
        val scheduler = RecordingScheduler()
        val manager = managerWith(scheduler)

        series.chapterIds.forEach { manager.enqueueChapterDownload(series.mangaId, it) }
        assertEquals(3, container.downloadRepository.getPendingDownloads().size)

        assertEquals(3, (manager.pauseAll() as AppResult.Success).data)
        assertEquals(3, container.downloadRepository.getPausedDownloads().size)
        assertTrue(scheduler.cancelled.containsAll(series.chapterIds))

        val before = scheduler.scheduled.size
        assertEquals(3, (manager.resumeAll() as AppResult.Success).data)
        assertEquals(3, container.downloadRepository.getPendingDownloads().size)
        assertEquals(before + 3, scheduler.scheduled.size)

        assertEquals(3, (manager.cancelAll() as AppResult.Success).data)
        val statuses = container.downloadRepository.observeAllDownloads().first().map { it.status }
        assertTrue(statuses.all { it == DownloadStatus.CANCELED })
        manager.shutdown()
    }

    @Test
    fun `wifi only and max concurrent settings persist and wifi toggle reschedules pending work with the new constraint`() = runBlocking {
        val series = seedSeries("WIFI_P12", listOf("w1", "w2"))
        val scheduler = RecordingScheduler()
        val store = InMemoryDownloadSettingsStore()
        val manager = managerWith(scheduler, store)
        series.chapterIds.forEach { manager.enqueueChapterDownload(series.mangaId, it) }
        assertTrue(scheduler.scheduled.all { !it.wifiOnly })

        manager.setWifiOnly(true)
        manager.setMaxConcurrent(9)

        assertTrue(store.load().wifiOnly)
        assertEquals(3, store.load().maxConcurrent)
        val replaced = scheduler.scheduled.filter { it.replace }
        assertEquals(2, replaced.size)
        assertTrue(replaced.all { it.wifiOnly })
        manager.shutdown()
    }

    @Test
    fun `download of a disconnected source fails permanently without touching the network`() = runBlocking {
        val series = seedSeries("GONE_P12", listOf("g1"))
        val chapterId = series.chapterIds.single()
        val scheduler = RecordingScheduler()
        val manager = managerWith(scheduler)
        manager.enqueueChapterDownload(series.mangaId, chapterId)

        container.sourceEngine.deleteOrDisconnectSource("GONE_P12", SourceDeleteMode.DISCONNECT_KEEP_OFFLINE)
        val outcome = manager.runQueuedDownload(series.mangaId, chapterId)

        assertEquals(com.mangaflow.app.data.download.DownloadRunOutcome.DONE, outcome)
        val failed = awaitStatus(chapterId, DownloadStatus.FAILED)
        assertEquals(0, failed.attemptCount)
        assertEquals(0, transport.binaryCount("${series.baseUrl}/img/g1/page_1.png"))
        manager.shutdown()
    }

    @Test
    fun `ChapterDownloadWorker completes a queued chapter and requests retry on transient failure`() = runBlocking {
        val series = seedSeries("WORKER_P12", listOf("k1", "k2"))
        val (okId, flakyId) = series.chapterIds
        val app = context as MangaFlowApplication
        val originalContainer = app.container
        app.container = container
        try {
            val scheduler = RecordingScheduler()
            val manager = container.offlineDownloadManager as DefaultOfflineDownloadManager
            // Enqueue through a recording manager so nothing runs in-process; the worker does the work.
            val recording = managerWith(scheduler)
            recording.enqueueChapterDownload(series.mangaId, okId)
            recording.enqueueChapterDownload(series.mangaId, flakyId)
            assertEquals(DownloadStatus.QUEUED, container.downloadRepository.getDownloadForChapter(okId)?.status)
            assertEquals(DownloadStatus.QUEUED, container.downloadRepository.getDownloadForChapter(flakyId)?.status)

            val okResult = TestListenableWorkerBuilder<ChapterDownloadWorker>(context)
                .setInputData(workDataOf(ChapterDownloadWorker.KEY_MANGA_ID to series.mangaId, ChapterDownloadWorker.KEY_CHAPTER_ID to okId))
                .build().doWork()
            assertEquals(ListenableWorker.Result.success(), okResult)
            assertEquals(DownloadStatus.COMPLETED, container.downloadRepository.getDownloadForChapter(okId)?.status)

            transport.registerBinary("${series.baseUrl}/img/k2/page_1.png") { throw IOException("Connection reset") }
            val retryResult = TestListenableWorkerBuilder<ChapterDownloadWorker>(context)
                .setInputData(workDataOf(ChapterDownloadWorker.KEY_MANGA_ID to series.mangaId, ChapterDownloadWorker.KEY_CHAPTER_ID to flakyId))
                .build().doWork()
            assertEquals(ListenableWorker.Result.retry(), retryResult)
            val queued = container.downloadRepository.getDownloadForChapter(flakyId)
            assertEquals(DownloadStatus.QUEUED, queued?.status)
            assertEquals(1, queued?.attemptCount)
            recording.shutdown()
            manager.shutdown()
        } finally {
            app.container = originalContainer
        }
    }

    @Test
    fun `concurrency gate grants slots in FIFO order and honours limit changes`() = runTest {
        var limit = 1
        val gate = ConcurrencyGate { limit }
        val order = mutableListOf<Int>()

        gate.acquire()
        val waiters = (1..2).map { n ->
            launch {
                gate.acquire()
                order += n
            }
        }
        testScheduler.advanceUntilIdle()
        assertTrue(order.isEmpty())

        gate.release()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(1), order)

        limit = 2
        gate.refresh()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(1, 2), order)
        waiters.forEach { it.join() }
    }

    private class ScriptedTransport : SourceHttpTransport {
        private val text = ConcurrentHashMap<String, suspend () -> SourceHttpResponse>()
        private val binary = ConcurrentHashMap<String, suspend () -> ByteArray>()
        private val counts = ConcurrentHashMap<String, AtomicInteger>()

        fun register(url: String, handler: suspend () -> SourceHttpResponse) {
            text[url] = handler
        }

        fun registerBinary(url: String, handler: suspend () -> ByteArray) {
            binary[url] = handler
        }

        fun binaryCount(url: String): Int = counts[url]?.get() ?: 0

        override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse =
            text[url]?.invoke() ?: SourceHttpResponse(404, "Not Found: $url")

        override suspend fun getBytes(url: String, headers: Map<String, String>, timeoutMillis: Long): ByteArray {
            counts.computeIfAbsent(url) { AtomicInteger(0) }.incrementAndGet()
            return (binary[url] ?: throw IOException("HTTP 404 fetching '$url'")).invoke()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Phase12NotificationPermissionGateUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `download actions are blocked until notification permission is granted`() {
        var runs by mutableIntStateOf(0)
        composeRule.setContent {
            val gate = rememberNotificationPermissionGate()
            TextButton(
                onClick = { gate.run { runs += 1 } },
                modifier = androidx.compose.ui.Modifier.testTag("gated_download_button")
            ) { Text("Download") }
        }

        composeRule.onNodeWithTag("gated_download_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, runs)

        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        composeRule.onNodeWithTag("gated_download_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, runs)
        assertFalse(runs == 0)
    }
}
