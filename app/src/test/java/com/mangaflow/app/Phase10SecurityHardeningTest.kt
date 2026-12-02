package com.mangaflow.app

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.security.AesGcmSecretKeyCipher
import com.mangaflow.app.core.security.BoundedIo
import com.mangaflow.app.core.security.EncryptedFileSourceCredentialStore
import com.mangaflow.app.core.security.PayloadTooLargeException
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.backup.DefaultBackupRestoreRepository
import com.mangaflow.app.data.backup.PersistentUserPreferencesRepository
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.image.SafeImageRequestInterceptor
import com.mangaflow.app.data.importer.CbzArchiveInspector
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.data.repository.FileSearchHistoryRepository
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.dto.JsonMangaDto
import com.mangaflow.app.data.source.dto.JsonPageItemDto
import com.mangaflow.app.data.source.dto.JsonPageListDto
import com.mangaflow.app.data.source.mapper.SourceDtoMappers
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.UrlConnectionSourceHttpTransport
import com.mangaflow.app.domain.backup.BackupChapterRecord
import com.mangaflow.app.domain.backup.BackupMangaRecord
import com.mangaflow.app.domain.backup.BackupSourceRecord
import com.mangaflow.app.domain.backup.MangaFlowBackupPayload
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.presentation.settings.SettingsViewModel
import com.mangaflow.app.presentation.sourcemanager.SourceManagerViewModel
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.KeyGenerator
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
class Phase10SecurityHardeningUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var testDispatchers: DispatcherProvider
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
        container = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            searchHistoryFileOverride = File(tempFolder.root, "sec_hist.json"),
            preferencesFileOverride = File(tempFolder.root, "sec_prefs.json"),
            downloadsRootOverride = File(tempFolder.root, "sec_downloads"),
            thumbnailsRootOverride = File(tempFolder.root, "sec_thumbs"),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
    }

    @After
    fun tearDown() {
        (container.offlineDownloadManager as? DefaultOfflineDownloadManager)?.shutdown()
        container.database.close()
    }

    @Test
    fun `UrlSecurityPolicy blocks file URIs, cleartext HTTP by default, and SSRF private or obfuscated hosts`() {
        val blockedDefaults = listOf(
            "file:///etc/passwd",
            "file:///data/data/com.mangaflow.app/files/user_preferences.json",
            "content://com.android.externalstorage/document/1",
            "javascript:alert(1)",
            "http://catalog.example.org/api",
            "https://user:pass@catalog.example.org/api",
            "https://127.0.0.1/api",
            "https://localhost/api",
            "https://10.0.0.1/api",
            "https://172.16.5.4/api",
            "https://192.168.1.10/api",
            "https://169.254.169.254/latest/meta-data",
            "https://[::1]/api",
            "https://[::ffff:127.0.0.1]/api",
            "https://2130706433/api",
            "https://0x7f.0.0.1/api"
        )
        blockedDefaults.forEach { badUrl ->
            val res = UrlSecurityPolicy.validateRemoteEndpointUrl(badUrl, allowLocalCleartextHttp = false)
            assertTrue("Expected '$badUrl' to be blocked by default", res is AppResult.Error)
        }

        // Public cleartext HTTP must remain blocked even when local HTTP opt-in is enabled
        val publicHttp = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = "http://catalog.example.org/api",
            allowLocalCleartextHttp = true
        )
        assertTrue(publicHttp is AppResult.Error)

        // Local/LAN HTTP is allowed ONLY when opt-in is enabled
        val localHttpAllowed = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = "http://127.0.0.1:8080/api",
            allowLocalCleartextHttp = true
        )
        assertTrue(localHttpAllowed is AppResult.Success)

        // Public HTTPS is allowed
        val publicHttps = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = "https://catalog.example.org/api",
            allowLocalCleartextHttp = false
        )
        assertTrue(publicHttps is AppResult.Success)
    }

    @Test
    fun `UrlConnectionSourceHttpTransport blocks file scheme, restricts local HTTP auth to opted-in same-origin, and detects DNS rebinding`() = runTest {
        val transport = UrlConnectionSourceHttpTransport(dispatchers = testDispatchers)

        // 1. file:// on getBytes must throw SecurityException
        val secretFile = File(tempFolder.root, "secret.txt").apply { writeText("top-secret") }
        val fileUri = Uri.fromFile(secretFile).toString()
        val fileError = runCatching { transport.getBytes(fileUri) }.exceptionOrNull()
        assertTrue("Expected SecurityException for file://, got $fileError", fileError is SecurityException)

        // 2. Real embedded local HTTP server: blocked by default, allowed with opt-in & receives same-origin Authorization
        val capturedAuthHeader = AtomicReference<String?>("UNSET")
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val acceptThread = Thread {
            runCatching {
                server.accept().use { socket ->
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                    var foundAuth: String? = null
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Authorization:", ignoreCase = true)) {
                            foundAuth = line.substringAfter(':').trim()
                        }
                    }
                    capturedAuthHeader.set(foundAuth)
                    val body = """{"status":"ok"}"""
                    val response = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: application/json\r\n")
                        append("Content-Length: ${body.toByteArray(StandardCharsets.UTF_8).size}\r\n")
                        append("Connection: close\r\n\r\n")
                        append(body)
                    }
                    socket.getOutputStream().write(response.toByteArray(StandardCharsets.UTF_8))
                    socket.getOutputStream().flush()
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            val localUrl = "http://127.0.0.1:${server.localPort}/health"

            val deniedByDefault = runCatching {
                transport.get(
                    url = localUrl,
                    headers = mapOf("Authorization" to "Bearer secret-token"),
                    allowLocalCleartextHttp = false
                )
            }.exceptionOrNull()
            assertTrue(deniedByDefault is SecurityException)

            val response = transport.get(
                url = localUrl,
                headers = mapOf("Authorization" to "Bearer secret-token"),
                allowLocalCleartextHttp = true
            )
            assertEquals(200, response.statusCode)
            assertEquals("Bearer secret-token", capturedAuthHeader.get())
        } finally {
            runCatching { server.close() }
            acceptThread.join(1_000)
        }

        // 3. DNS rebinding to loopback IP (127.0.0.1) for public hostname is blocked
        val rebindTransport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))) }
        )
        val rebindErr = runCatching {
            rebindTransport.get("https://evil.example.org/health")
        }.exceptionOrNull()
        assertTrue(rebindErr is SecurityException)
    }

    @Test
    fun `UrlConnectionSourceHttpTransport blocks HTTPS-to-HTTP redirect downgrade, excessive redirects, cross-origin auth leak, and oversized payloads`() = runTest {
        // 1. HTTPS -> HTTP downgrade blocked
        val downgradeTransport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            connectionOpener = { url ->
                FakeHttpUrlConnection(
                    targetUrl = url,
                    code = 302,
                    responseHeaders = mapOf("Location" to listOf("http://cdn.example.org/page.png"))
                )
            }
        )
        val downgradeErr = runCatching {
            downgradeTransport.get("https://catalog.example.org/health")
        }.exceptionOrNull()
        assertTrue(downgradeErr is SecurityException)

        // 2. Excessive redirects (> 3 hops) fail cleanly
        val hopCount = AtomicInteger(0)
        val loopTransport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            connectionOpener = { url ->
                val n = hopCount.incrementAndGet()
                FakeHttpUrlConnection(
                    targetUrl = url,
                    code = 302,
                    responseHeaders = mapOf("Location" to listOf("https://catalog.example.org/hop/$n"))
                )
            }
        )
        val loopErr = runCatching {
            loopTransport.get("https://catalog.example.org/start")
        }.exceptionOrNull()
        assertTrue(loopErr is java.io.IOException)
        assertTrue(loopErr?.message?.contains("redirects") == true)

        // 3. Cross-origin HTTPS redirect strips Authorization & Cookie headers
        val recordedSecondRequestHeaders = mutableMapOf<String, String>()
        val crossOriginTransport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            connectionOpener = { url ->
                if (url.host == "origin.example.org") {
                    FakeHttpUrlConnection(
                        targetUrl = url,
                        code = 302,
                        responseHeaders = mapOf("Location" to listOf("https://other-cdn.example.org/file.json"))
                    )
                } else {
                    FakeHttpUrlConnection(
                        targetUrl = url,
                        code = 200,
                        bodyBytes = """{"status":"ok"}""".toByteArray(StandardCharsets.UTF_8),
                        onConnectCaptureHeaders = { recordedSecondRequestHeaders.putAll(it) }
                    )
                }
            }
        )
        val okRes = crossOriginTransport.get(
            url = "https://origin.example.org/health",
            headers = mapOf(
                "Authorization" to "Bearer top-secret",
                "Cookie" to "session=abc"
            )
        )
        assertEquals(200, okRes.statusCode)
        assertFalse(recordedSecondRequestHeaders.containsKey("Authorization"))
        assertFalse(recordedSecondRequestHeaders.containsKey("Cookie"))

        // 4. Oversized JSON/binary payload rejected via PayloadTooLargeException before OOM
        val boundedTransport = UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            dnsResolver = { arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))) },
            maxJsonResponseBytes = 128,
            maxBinaryResponseBytes = 64,
            connectionOpener = { url ->
                FakeHttpUrlConnection(
                    targetUrl = url,
                    code = 200,
                    bodyBytes = ByteArray(512) { 'A'.code.toByte() }
                )
            }
        )
        val jsonOversizeErr = runCatching {
            boundedTransport.get("https://catalog.example.org/big.json")
        }.exceptionOrNull()
        assertTrue(jsonOversizeErr is PayloadTooLargeException)

        val binaryOversizeErr = runCatching {
            boundedTransport.getBytes("https://catalog.example.org/big.png")
        }.exceptionOrNull()
        assertTrue(binaryOversizeErr is PayloadTooLargeException)
    }

    @Test
    fun `SourceDtoMappers, AuthorizedJsonSourceConnector, LocalChapterPageLoader, and SafeImageRequestInterceptor reject file URIs on remote paths`() = runTest {
        // 1. DTO mapper blocks file:// in page list and coverUrl
        val badPages = SourceDtoMappers.mapPageList(
            JsonPageListDto(
                pages = listOf(JsonPageItemDto(index = 0, url = "file:///data/data/com.mangaflow.app/files/user_preferences.json"))
            )
        )
        assertTrue(badPages is AppResult.Error)

        val badCover = SourceDtoMappers.mapMangaDetails(
            dto = JsonMangaDto(key = "k1", title = "T1", coverUrl = "file:///etc/passwd"),
            sourceId = "REMOTE_1"
        )
        assertTrue(badCover is AppResult.Error)

        // 2. AuthorizedJsonSourceConnector blocks local HTTP without opt-in and sends Authorization only when opted-in
        var observedHeaders: Map<String, String> = emptyMap()
        val captureTransport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                observedHeaders = headers
                return SourceHttpResponse(200, """{"status":"ok"}""")
            }
        }
        val connector = AuthorizedJsonSourceConnector(
            metadata = SourceMetadata(
                sourceId = "LOCAL_HTTP",
                name = "Local HTTP",
                kind = SourceKind.AUTHORIZED_REMOTE,
                baseUrl = "http://127.0.0.1:8080"
            ),
            httpTransport = captureTransport
        )
        val blockedStatus = connector.checkAvailability(
            SourceConfiguration(
                sourceId = "LOCAL_HTTP",
                apiKeyHeader = "Bearer must-not-leak",
                allowLocalCleartextHttp = false
            )
        )
        assertEquals(SourceHealthState.ERROR, blockedStatus.state)
        assertTrue(observedHeaders.isEmpty())

        val status = connector.checkAvailability(
            SourceConfiguration(
                sourceId = "LOCAL_HTTP",
                apiKeyHeader = "Bearer lan-token",
                allowLocalCleartextHttp = true
            )
        )
        assertEquals(SourceHealthState.AVAILABLE, status.state)
        assertEquals("Bearer lan-token", observedHeaders["Authorization"])

        // 3. LocalChapterPageLoader rejects file:// returned by a faulty remote connector
        val evilConnector = object : MangaSourceConnector {
            override val metadata = SourceMetadata("EVIL", "Evil", SourceKind.AUTHORIZED_REMOTE, baseUrl = "https://evil.example.org")
            override suspend fun checkAvailability(config: SourceConfiguration) = SourceAvailabilityStatus(SourceHealthState.AVAILABLE)
            override suspend fun searchManga(query: SourceSearchQuery, config: SourceConfiguration) =
                AppResult.Success(com.mangaflow.app.domain.source.CatalogSearchPage(emptyList(), 1, false))
            override suspend fun getMangaDetails(sourceMangaKey: String, config: SourceConfiguration) =
                AppResult.Error("unused")
            override suspend fun getChapterList(sourceMangaKey: String, config: SourceConfiguration) =
                AppResult.Error("unused")
            override suspend fun getPageList(sourceChapterKey: String, config: SourceConfiguration) =
                AppResult.Success(listOf(CatalogPage(0, "file:///data/data/com.mangaflow.app/databases/mangaflow.db")))
        }
        container.sourceEngine.registerConnector(evilConnector)
        val loader = LocalChapterPageLoader(
            context = context,
            dispatchers = testDispatchers,
            sourceEngineProvider = { container.sourceEngine },
            downloadRepository = container.downloadRepository,
            downloadsRootDir = container.downloadsRootDir
        )
        val loaded = loader.loadPages(
            chapter = ChapterItem(
                id = 99L,
                mangaId = 1L,
                chapterNumber = 1,
                title = "Ch 1",
                currentPage = 0,
                totalPages = 5,
                releaseOrImportDate = "Today",
                sourceUri = "ch-1",
                sourceFormat = ChapterSourceFormat.REMOTE,
                sourceChapterKey = "ch-1"
            ),
            sourceId = "EVIL"
        )
        assertTrue(loaded is AppResult.Error)

        // 4. SafeImageRequestInterceptor blocks app private files, /etc/passwd, and public http://
        val interceptor = SafeImageRequestInterceptor(
            context = context,
            downloadsRootProvider = { container.downloadsRootDir },
            thumbnailsRootProvider = { container.thumbnailsRootDir }
        )
        val privatePrefUri = Uri.fromFile(File(context.filesDir, "user_preferences.json")).toString()
        assertTrue(
            runCatching { interceptor.validateRequestData(ReaderPageSource.DirectUri(privatePrefUri)) }
                .exceptionOrNull() is SecurityException
        )
        assertTrue(
            runCatching { interceptor.validateRequestData("file:///etc/passwd") }
                .exceptionOrNull() is SecurityException
        )
        assertTrue(
            runCatching { interceptor.validateRequestData("http://public.example.org/img.png") }
                .exceptionOrNull() is SecurityException
        )

        // Valid sandboxed download file, content:// URI, and HTTPS URL pass
        val validDownloadFile = File(container.downloadsRootDir, "manga_1/chapter_1/page_0001.png")
        interceptor.validateRequestData(ReaderPageSource.DirectUri(Uri.fromFile(validDownloadFile).toString()))
        interceptor.validateRequestData("content://com.android.providers.downloads/document/42")
        interceptor.validateRequestData("https://cdn.example.org/page1.webp")
    }

    @Test
    fun `CbzArchiveInspector rejects zip archives exceeding 3000 entries and DefaultOfflineDownloadManager guards sandbox`() = runTest {
        // 1. Archive with 3,001 entries rejected cleanly
        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zip ->
                for (i in 1..(UrlSecurityPolicy.MAX_CBZ_ARCHIVE_ENTRIES + 1)) {
                    zip.putNextEntry(ZipEntry("entry_$i.txt"))
                    zip.closeEntry()
                }
            }
        }.toByteArray()
        val inspectResult = CbzArchiveInspector.inspect { ByteArrayInputStream(zipBytes) }
        assertTrue(inspectResult is AppResult.Error)
        assertTrue((inspectResult as AppResult.Error).message.contains("entry limit"))

        // 2. BoundedIo throws PayloadTooLargeException
        val overflowErr = runCatching {
            BoundedIo.readBoundedBytes(ByteArrayInputStream(ByteArray(2048)), maxBytes = 1024)
        }.exceptionOrNull()
        assertTrue(overflowErr is PayloadTooLargeException)

        // 3. OfflineDownloadManager deleteDownloadedChapter never deletes directory outside downloadsRootDir
        val outsideDir = File(tempFolder.root, "user_important_folder").apply { mkdirs() }
        val outsideFile = File(outsideDir, "important.txt").apply { writeText("keep") }
        val localMangaId = container.mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = "local-sandbox-test",
                title = "Sandbox Test"
            )
        )
        val chId = container.chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = localMangaId,
                sourceChapterKey = "ch-1",
                chapterNumber = 1.0,
                title = "Ch 1",
                sourceUri = "content://test/ch1"
            )
        )
        container.downloadRepository.enqueueDownload(localMangaId, chId, totalPages = 1)
        container.downloadRepository.updateDownloadProgress(
            chapterId = chId,
            status = DownloadStatus.COMPLETED,
            downloadedPages = 1,
            totalPages = 1,
            destinationUri = outsideDir.toURI().toString()
        )
        container.offlineDownloadManager.deleteDownloadedChapter(chId)
        assertTrue("External directory must NOT be deleted", outsideFile.exists())
    }

    @Test
    fun `BackupRestoreRepository and SettingsViewModel enforce 25 MiB cap, sanitize URIs, and load backups on IO thread`() = runTest {
        // 1. Oversized backup rejected cleanly
        val smallLimitRepo = DefaultBackupRestoreRepository(
            context = context,
            database = container.database,
            searchHistoryRepository = container.searchHistoryRepository,
            themePreferencesRepository = container.themePreferencesRepository,
            dispatchers = testDispatchers,
            downloadsRootDir = container.downloadsRootDir,
            thumbnailsRootDir = container.thumbnailsRootDir,
            maxBackupBytes = 128
        )
        val oversizedRes = smallLimitRepo.inspectBackupJson("{\"a\":\"" + "x".repeat(300) + "\"}")
        assertTrue(oversizedRes is AppResult.Error)

        // 2. Malicious URIs in backup JSON are sanitized on restore
        val maliciousPayload = MangaFlowBackupPayload(
            exportedAtMillis = 1_700_000_000_000L,
            sources = listOf(
                BackupSourceRecord(
                    sourceId = "REMOTE_X",
                    name = "Remote X",
                    kind = "AUTHORIZED_REMOTE",
                    baseUrl = "http://evil.public.example.org/api"
                )
            ),
            manga = listOf(
                BackupMangaRecord(
                    sourceId = "REMOTE_X",
                    sourceMangaKey = "mx-1",
                    title = "Tampered Manga",
                    coverUri = "file:///data/data/com.mangaflow.app/files/user_preferences.json",
                    publicUri = "javascript:alert(1)",
                    chapters = listOf(
                        BackupChapterRecord(
                            sourceChapterKey = "cx-1",
                            chapterNumber = 1.0,
                            title = "Ch 1",
                            sourceUri = "file:///etc/passwd",
                            sourceFormat = "REMOTE",
                            pageCount = 5
                        )
                    )
                )
            )
        )
        val jsonStr = kotlinx.serialization.json.Json.encodeToString(
            MangaFlowBackupPayload.serializer(),
            maliciousPayload
        )
        val restoreRes = container.backupRestoreRepository.importBackupJson(jsonStr)
        assertTrue(restoreRes is AppResult.Success)

        val restoredSource = container.mangaSourceRepository.getSourceById("REMOTE_X")!!
        assertNull("Public http baseUrl must be sanitized out", restoredSource.baseUrl)
        val restoredManga = container.mangaRepository.getMangaBySourceKey("REMOTE_X", "mx-1")!!
        val restoredEntity = container.database.mangaDao().getEntityBySourceKey("REMOTE_X", "mx-1")!!
        assertNull("Restricted file:// coverUri must be sanitized out", restoredManga.coverUri)
        assertNull("Unsafe javascript: publicUri must be sanitized out", restoredEntity.publicUri)
        val restoredChapter = container.chapterRepository.getChapterBySourceKey(restoredManga.id, "cx-1")!!
        assertEquals("", restoredChapter.sourceUri)

        // 3. SettingsViewModel enforces size limit and runs URI read on IO dispatcher
        var ioCalls = 0
        val countingDispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = testDispatchers.main
            override val io: CoroutineDispatcher
                get() {
                    ioCalls++
                    return testDispatchers.io
                }
            override val default: CoroutineDispatcher = testDispatchers.default
        }
        val backupFile = File(tempFolder.root, "large_backup.json").apply {
            writeText("{\"data\":\"" + "z".repeat(400) + "\"}")
        }
        val settingsVm = SettingsViewModel(
            offlineDownloadManager = container.offlineDownloadManager,
            backupRestoreRepository = smallLimitRepo,
            dispatchers = countingDispatchers,
            maxBackupBytes = 128
        )
        settingsVm.inspectBackupFileForRestore(context, Uri.fromFile(backupFile))
        val state = settingsVm.uiState.first { it.errorMessage != null }
        assertTrue("Expected IO dispatcher usage", ioCalls > 0)
        assertTrue(state.errorMessage!!.contains("25 MiB") || state.errorMessage!!.contains("size"))
    }

    @Test
    fun `EncryptedFileSourceCredentialStore encrypts API keys with AES-GCM and backup XML rules exclude security and search history`() = runTest {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val secretKey = keyGen.generateKey()
        val storeFile = File(tempFolder.root, "security/source_credentials.enc")
        val store = EncryptedFileSourceCredentialStore(
            storageFile = storeFile,
            cipher = AesGcmSecretKeyCipher(secretKey),
            dispatchers = testDispatchers
        )

        store.saveApiKey("OPEN_COMICS", "Bearer super-secret-api-key-123")
        assertTrue(storeFile.exists())
        val rawOnDisk = storeFile.readBytes().toString(StandardCharsets.ISO_8859_1)
        assertFalse("Encrypted credential file must not contain plaintext token", rawOnDisk.contains("super-secret-api-key-123"))

        // Re-open from disk
        val reopenedStore = EncryptedFileSourceCredentialStore(
            storageFile = storeFile,
            cipher = AesGcmSecretKeyCipher(secretKey),
            dispatchers = testDispatchers
        )
        assertEquals("Bearer super-secret-api-key-123", reopenedStore.getApiKey("OPEN_COMICS"))

        reopenedStore.removeApiKey("OPEN_COMICS")
        assertNull(reopenedStore.getApiKey("OPEN_COMICS"))
        assertFalse(storeFile.exists())

        // Verify XML backup exclusions exist
        val backupRulesFile = File("src/main/res/xml/backup_rules.xml").let { f ->
            if (f.exists()) f else File("app/src/main/res/xml/backup_rules.xml")
        }
        val dataExtractionFile = File("src/main/res/xml/data_extraction_rules.xml").let { f ->
            if (f.exists()) f else File("app/src/main/res/xml/data_extraction_rules.xml")
        }
        val backupXml = backupRulesFile.readText()
        val extractionXml = dataExtractionFile.readText()
        listOf("security/", "search_history.json", "downloads/", "thumbnails/").forEach { excluded ->
            assertTrue("backup_rules.xml must exclude $excluded", backupXml.contains(excluded))
            assertTrue("data_extraction_rules.xml must exclude $excluded", extractionXml.contains(excluded))
        }
    }

    @Test
    fun `SourceManagerViewModel rejects cleartext HTTP without opt-in and permits local HTTP when explicitly enabled`() = runTest {
        val vm = SourceManagerViewModel(
            sourceEngine = container.sourceEngine,
            sourceRepository = container.mangaSourceRepository,
            httpTransport = object : SourceHttpTransport {
                override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
                    SourceHttpResponse(200, """{"status":"ok"}""")
            }
        )

        assertFalse(
            vm.addAuthorizedJsonSource(
                sourceId = "LOCAL_API",
                name = "Local API",
                baseUrl = "http://127.0.0.1:8080",
                allowLocalCleartextHttp = false
            )
        )
        assertFalse(
            vm.addAuthorizedJsonSource(
                sourceId = "PUBLIC_HTTP",
                name = "Public HTTP",
                baseUrl = "http://catalog.example.org/api",
                allowLocalCleartextHttp = true
            )
        )
        assertTrue(
            vm.addAuthorizedJsonSource(
                sourceId = "LOCAL_API",
                name = "Local API",
                baseUrl = "http://127.0.0.1:8080",
                allowLocalCleartextHttp = true
            )
        )
        var config = container.sourceEngine.getConfiguration("LOCAL_API")
        if (config == null) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val deadline = System.currentTimeMillis() + 3_000L
                while (config == null && System.currentTimeMillis() < deadline) {
                    kotlinx.coroutines.delay(25L)
                    config = container.sourceEngine.getConfiguration("LOCAL_API")
                }
            }
        }
        assertNotNull(config)
        assertTrue(config!!.allowLocalCleartextHttp)
    }

    private class FakeHttpUrlConnection(
        targetUrl: URL,
        private val code: Int,
        private val responseHeaders: Map<String, List<String>> = emptyMap(),
        private val bodyBytes: ByteArray = ByteArray(0),
        private val onConnectCaptureHeaders: ((Map<String, String>) -> Unit)? = null
    ) : HttpURLConnection(targetUrl) {

        private val capturedRequestProperties = mutableMapOf<String, String>()

        override fun setRequestProperty(key: String?, value: String?) {
            super.setRequestProperty(key, value)
            if (key != null && value != null) {
                capturedRequestProperties[key] = value
            }
        }

        override fun connect() {}

        override fun disconnect() {}

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int {
            onConnectCaptureHeaders?.invoke(capturedRequestProperties.toMap())
            return code
        }

        override fun getHeaderField(name: String?): String? =
            responseHeaders[name]?.firstOrNull()

        override fun getHeaderFields(): MutableMap<String, MutableList<String>> =
            responseHeaders.mapValues { it.value.toMutableList() }.toMutableMap()

        override fun getContentLengthLong(): Long = bodyBytes.size.toLong()

        override fun getInputStream(): InputStream = ByteArrayInputStream(bodyBytes)

        override fun getErrorStream(): InputStream = ByteArrayInputStream(bodyBytes)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase10SourceManagerSecurityUiTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `Add Source dialog rejects http URL by default and accepts local loopback http only after opt-in checkbox`() {
        val app = composeRule.activity.application as MangaFlowApplication
        val originalContainer = app.container as? DefaultAppContainer
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
                SourceHttpResponse(200, """{"status":"ok"}""")
        }
        val testContainer = DefaultAppContainer(
            context = app,
            httpTransportOverride = transport,
            searchHistoryFileOverride = File(tempFolder.root, "ui10_hist.json"),
            preferencesFileOverride = File(tempFolder.root, "ui10_prefs.json"),
            downloadsRootOverride = File(tempFolder.root, "ui10_downloads"),
            thumbnailsRootOverride = File(tempFolder.root, "ui10_thumbs"),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        runBlocking { testContainer.sourceEngine.syncRegisteredSources() }
        app.container = testContainer

        try {
            composeRule.onNodeWithTag("nav_tab_search").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("search_open_source_manager_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("search_open_source_manager_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_card_LOCAL").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("source_add_custom_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_add_dialog").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_add_dialog").assertIsDisplayed()

            composeRule.onNodeWithTag("source_add_name_input").performScrollTo().performTextInput("Local Dev API")
            composeRule.onNodeWithTag("source_add_url_input").performScrollTo().performTextInput("http://127.0.0.1:8080")
            composeRule.onNodeWithTag("source_add_advanced_settings_toggle").performScrollTo().performClick()
            composeRule.onNodeWithTag("source_add_id_input").performScrollTo().performTextClearance()
            composeRule.onNodeWithTag("source_add_id_input").performTextInput("LOCAL_DEV")

            // Opt-in checkbox appears for http:// and trying to confirm without checking shows error
            composeRule.onNodeWithTag("source_add_allow_local_http_checkbox").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("source_add_confirm_button").performClick()
            composeRule.onNodeWithTag("source_add_validation_error").assertIsDisplayed()
            composeRule.onNodeWithText("unless local HTTP opt-in", substring = true).assertIsDisplayed()

            // Checking opt-in allows registration
            composeRule.onNodeWithTag("source_add_allow_local_http_checkbox").performClick()
            composeRule.onNodeWithTag("source_add_confirm_button").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_card_LOCAL_DEV").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_card_LOCAL_DEV").assertIsDisplayed()
        } finally {
            composeRule.activityRule.scenario.close()
            (testContainer.offlineDownloadManager as? DefaultOfflineDownloadManager)?.shutdown()
            testContainer.database.close()
            if (originalContainer != null && originalContainer !== testContainer) {
                (originalContainer.offlineDownloadManager as? DefaultOfflineDownloadManager)?.shutdown()
                originalContainer.database.close()
            }
        }
    }
}
