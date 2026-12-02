package com.mangaflow.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.security.AesGcmSecretKeyCipher
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.presentation.reader.ReaderViewModel
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class Phase11SourcePersistenceTest {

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
    }

    private fun openPersistentContainer(
        dbFile: File,
        credFile: File,
        transport: SourceHttpTransport
    ): DefaultAppContainer = DefaultAppContainer(
        context = context,
        dispatcherProvider = testDispatchers,
        httpTransportOverride = transport,
        searchHistoryFileOverride = File(tempFolder.root, "p11_hist.json"),
        preferencesFileOverride = File(tempFolder.root, "p11_prefs.json"),
        downloadsRootOverride = File(tempFolder.root, "p11_downloads"),
        thumbnailsRootOverride = File(tempFolder.root, "p11_thumbs"),
        credentialsFileOverride = credFile,
        credentialCipherOverride = AesGcmSecretKeyCipher(testSecretKey),
        databaseProvider = { ctx -> MangaFlowDatabase.buildPersistent(ctx, dbFile.absolutePath) }
    )

    @Test
    fun `normalizeAuthorizationHeader handles plain tokens, explicit schemes, blanks, and header injection`() {
        assertNull(UrlSecurityPolicy.normalizeAuthorizationHeader(null))
        assertNull(UrlSecurityPolicy.normalizeAuthorizationHeader("   "))
        assertEquals("Bearer tok_plain_123", UrlSecurityPolicy.normalizeAuthorizationHeader("tok_plain_123"))
        assertEquals("Bearer already_prefixed", UrlSecurityPolicy.normalizeAuthorizationHeader("Bearer  already_prefixed"))
        assertEquals("Basic dXNlcjpwYXNz", UrlSecurityPolicy.normalizeAuthorizationHeader("Basic dXNlcjpwYXNz"))
        assertEquals("Token my-key", UrlSecurityPolicy.normalizeAuthorizationHeader("  Token my-key  "))

        val injectedCr = UrlSecurityPolicy.validateAuthorizationHeaderInput("tok\r\nEvil: 1")
        assertTrue(injectedCr is AppResult.Error)
        assertNull(UrlSecurityPolicy.normalizeAuthorizationHeader("tok\nEvil"))
    }

    @Test
    fun `persisted remote source and encrypted API key survive full database and container restart`() = runTest {
        val dbFile = File(tempFolder.root, "source_restart.db")
        val credFile = File(tempFolder.root, "creds.enc")
        val capturedAuth = AtomicReference<String?>(null)

        val transport = object : SourceHttpTransport {
            override suspend fun get(
                url: String,
                headers: Map<String, String>,
                timeoutMillis: Long
            ): SourceHttpResponse {
                capturedAuth.set(headers["Authorization"])
                return when {
                    url.endsWith("/health") -> SourceHttpResponse(200, """{"status":"ok","message":"Healthy"}""")
                    url.contains("/catalog/search") -> SourceHttpResponse(
                        200,
                        """{"items":[{"key":"k1","title":"Restarted Manga","author":"A. Lin"}],"page":1,"has_next_page":false}"""
                    )
                    else -> SourceHttpResponse(404, "Not found")
                }
            }
        }

        // 1. Session 1: save custom remote source with plain API token and custom tuning
        val session1 = openPersistentContainer(dbFile, credFile, transport)
        try {
            val saveRes = session1.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "STAR_CATALOG",
                    name = "Star Catalog",
                    baseUrl = "https://catalog.example.org/api",
                    languageCode = "en",
                    allowLocalCleartextHttp = false,
                    timeoutMillis = 15_000L,
                    maxPageSize = 35,
                    apiKeyInput = "secret_token_abc"
                )
            )
            assertTrue(saveRes is AppResult.Success)
        } finally {
            (session1.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            session1.database.close()
        }

        // Verify raw encrypted file never contains plaintext secret
        assertTrue(credFile.exists())
        val rawEncrypted = credFile.readText(Charsets.ISO_8859_1)
        assertFalse(rawEncrypted.contains("secret_token_abc"))

        // 2. Session 2: cold restart -> restorePersistedSources re-registers connector & Authorization header
        val session2 = openPersistentContainer(dbFile, credFile, transport)
        try {
            session2.sourceEngine.restorePersistedSources()
            val restoredConnector = session2.sourceEngine.getConnector("STAR_CATALOG")
            assertNotNull(restoredConnector)
            assertEquals("Star Catalog", restoredConnector?.metadata?.name)

            val restoredConfig = session2.sourceEngine.getConfiguration("STAR_CATALOG")
            assertNotNull(restoredConfig)
            assertEquals(15_000L, restoredConfig?.timeoutMillis)
            assertEquals(35, restoredConfig?.maxPageSize)
            assertEquals("Bearer secret_token_abc", restoredConfig?.apiKeyHeader)

            val entries = session2.sourceEngine.observeSourceCatalogEntries().first()
            val starEntry = entries.first { it.metadata.sourceId == "STAR_CATALOG" }
            assertTrue(starEntry.hasApiKey)

            val searchRes = session2.sourceEngine.searchSource("STAR_CATALOG", SourceSearchQuery("Restart"))
            assertTrue(searchRes is AppResult.Success)
            assertEquals("Restarted Manga", (searchRes as AppResult.Success).data.items.single().title)
            assertEquals("Bearer secret_token_abc", capturedAuth.get())
        } finally {
            (session2.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            session2.database.close()
        }
    }

    @Test
    fun `edit remote source supports keeping, rotating, and clearing encrypted API key`() = runTest {
        val dbFile = File(tempFolder.root, "source_edit.db")
        val credFile = File(tempFolder.root, "edit_creds.enc")
        val capturedAuth = AtomicReference<String?>(null)
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                capturedAuth.set(headers["Authorization"])
                return SourceHttpResponse(200, """{"status":"ok"}""")
            }
        }

        val container = openPersistentContainer(dbFile, credFile, transport)
        try {
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "EDIT_ME",
                    name = "Original Name",
                    baseUrl = "https://edit.example.org",
                    apiKeyInput = "initial_key"
                )
            )
            assertEquals("Bearer initial_key", container.sourceCredentialStore.getApiKey("EDIT_ME"))

            // Edit metadata while leaving apiKeyInput blank -> keeps existing key
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "EDIT_ME",
                    name = "Renamed Source",
                    baseUrl = "https://edit.example.org/v2",
                    timeoutMillis = 12_000L,
                    maxPageSize = 25,
                    apiKeyInput = null,
                    replaceApiKey = false,
                    clearApiKey = false
                )
            )
            assertEquals("Bearer initial_key", container.sourceCredentialStore.getApiKey("EDIT_ME"))
            assertEquals("Renamed Source", container.sourceEngine.getConnector("EDIT_ME")?.metadata?.name)

            // Rotate API key with explicit Basic scheme
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "EDIT_ME",
                    name = "Renamed Source",
                    baseUrl = "https://edit.example.org/v2",
                    apiKeyInput = "Basic dXNlcjpwYXNz"
                )
            )
            val probe = container.sourceEngine.testRemoteConnection(
                RemoteSourceSaveRequest(
                    sourceId = "EDIT_ME",
                    name = "Renamed Source",
                    baseUrl = "https://edit.example.org/v2"
                )
            )
            assertEquals(SourceHealthState.AVAILABLE, probe.state)
            assertEquals("Basic dXNlcjpwYXNz", capturedAuth.get())

            // Clear API key
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "EDIT_ME",
                    name = "Renamed Source",
                    baseUrl = "https://edit.example.org/v2",
                    clearApiKey = true
                )
            )
            assertNull(container.sourceCredentialStore.getApiKey("EDIT_ME"))
            val entries = container.sourceEngine.observeSourceCatalogEntries().first()
            assertFalse(entries.first { it.metadata.sourceId == "EDIT_ME" }.hasApiKey)
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun `deleteOrDisconnectSource handles 0-manga delete, offline-preserving disconnect, and full purge safely`() = runTest {
        val dbFile = File(tempFolder.root, "source_delete.db")
        val credFile = File(tempFolder.root, "delete_creds.enc")
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
                SourceHttpResponse(200, """{"status":"ok"}""")
        }

        val container = openPersistentContainer(dbFile, credFile, transport)
        try {
            // Protected LOCAL cannot be deleted
            val localDelete = container.sourceEngine.deleteOrDisconnectSource(
                MangaSource.LOCAL_SOURCE_ID,
                SourceDeleteMode.PURGE_ALL_DATA
            )
            assertTrue(localDelete is AppResult.Error)

            // 1. Delete custom source with 0 saved manga
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "EMPTY_SRC",
                    name = "Empty Source",
                    baseUrl = "https://empty.example.org",
                    apiKeyInput = "empty_secret"
                )
            )
            val emptyImpact = container.sourceEngine.getSourceDeletionImpact("EMPTY_SRC")
            assertEquals(0, emptyImpact.savedMangaCount)
            assertTrue(
                container.sourceEngine.deleteOrDisconnectSource(
                    "EMPTY_SRC",
                    SourceDeleteMode.PURGE_ALL_DATA
                ) is AppResult.Success
            )
            assertNull(container.mangaSourceRepository.getSourceById("EMPTY_SRC"))
            assertNull(container.sourceCredentialStore.getApiKey("EMPTY_SRC"))
            assertNull(container.sourceEngine.getConnector("EMPTY_SRC"))

            // 2. Source with saved manga + completed offline download -> DISCONNECT_KEEP_OFFLINE
            container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "OFFLINE_KEEP",
                    name = "Offline Keep Source",
                    baseUrl = "https://keep.example.org",
                    apiKeyInput = "keep_secret"
                )
            )
            val keepMangaId = container.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = "OFFLINE_KEEP",
                    sourceMangaKey = "keep-1",
                    title = "Kept Offline Manga",
                    inLibrary = true
                )
            )
            val keepChId = container.chapterRepository.upsertChapter(
                ChapterUpsertRequest(
                    mangaId = keepMangaId,
                    sourceChapterKey = "ch-1",
                    chapterNumber = 1.0,
                    title = "Chapter 1",
                    sourceUri = "OFFLINE_KEEP://ch-1",
                    sourceFormat = ChapterSourceFormat.REMOTE,
                    pageCount = 1
                )
            )
            val keepDir = File(container.downloadsRootDir, "manga_$keepMangaId/chapter_$keepChId").apply { mkdirs() }
            File(keepDir, "0001.png").writeBytes(byteArrayOf(1, 2, 3, 4))
            container.downloadRepository.enqueueDownload(keepMangaId, keepChId, totalPages = 1)
            container.downloadRepository.updateDownloadProgress(
                chapterId = keepChId,
                status = DownloadStatus.COMPLETED,
                downloadedPages = 1,
                totalPages = 1,
                destinationUri = keepDir.toURI().toString()
            )

            val impact = container.sourceEngine.getSourceDeletionImpact("OFFLINE_KEEP")
            assertEquals(1, impact.savedMangaCount)
            assertEquals(1, impact.downloadedChaptersCount)

            assertTrue(
                container.sourceEngine.deleteOrDisconnectSource(
                    "OFFLINE_KEEP",
                    SourceDeleteMode.DISCONNECT_KEEP_OFFLINE
                ) is AppResult.Success
            )
            assertNull(container.sourceCredentialStore.getApiKey("OFFLINE_KEEP"))
            assertNull(container.sourceEngine.getConnector("OFFLINE_KEEP"))
            assertTrue(container.mangaSourceRepository.getSourceById("OFFLINE_KEEP")?.isArchived == true)
            assertNotNull(container.mangaRepository.getMangaById(keepMangaId))

            // Offline reader session still opens cleanly after source disconnect
            val readerVm = ReaderViewModel(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                readingProgressRepository = container.readingProgressRepository,
                chapterPageLoader = container.chapterPageLoader,
                sourceEngine = container.sourceEngine,
                downloadRepository = container.downloadRepository,
                dispatchers = testDispatchers
            )
            val session = readerVm.observeSession(keepMangaId, keepChId).first { it != null } as UiLoadState.Success
            assertEquals(1, session.data.totalPages)

            // 3. PURGE_ALL_DATA deletes offline files, manga, and source row without FK error
            assertTrue(
                container.sourceEngine.deleteOrDisconnectSource(
                    "OFFLINE_KEEP",
                    SourceDeleteMode.PURGE_ALL_DATA
                ) is AppResult.Success
            )
            assertFalse(File(container.downloadsRootDir, "manga_$keepMangaId").exists())
            assertNull(container.mangaRepository.getMangaById(keepMangaId))
            assertNull(container.mangaSourceRepository.getSourceById("OFFLINE_KEEP"))
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun `backup export and import preserves non-secret source config without leaking API keys`() = runTest {
        val dbFile1 = File(tempFolder.root, "bk_src_1.db")
        val dbFile2 = File(tempFolder.root, "bk_src_2.db")
        val credFile1 = File(tempFolder.root, "bk_cred_1.enc")
        val credFile2 = File(tempFolder.root, "bk_cred_2.enc")
        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long) =
                SourceHttpResponse(200, """{"status":"ok"}""")
        }

        val exportedJson: String
        val container1 = openPersistentContainer(dbFile1, credFile1, transport)
        try {
            container1.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "BACKUP_SRC",
                    name = "Backup Remote",
                    baseUrl = "http://127.0.0.1:9090",
                    allowLocalCleartextHttp = true,
                    timeoutMillis = 18_000L,
                    maxPageSize = 42,
                    apiKeyInput = "must_not_export_secret"
                )
            )
            val exportRes = container1.backupRestoreRepository.exportBackupJson()
            assertTrue(exportRes is AppResult.Success)
            exportedJson = (exportRes as AppResult.Success).data
            assertFalse(exportedJson.contains("must_not_export_secret"))
        } finally {
            (container1.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container1.database.close()
        }

        val container2 = openPersistentContainer(dbFile2, credFile2, transport)
        try {
            val importRes = container2.backupRestoreRepository.importBackupJson(exportedJson)
            assertTrue(importRes is AppResult.Success)
            val restored = container2.mangaSourceRepository.getSourceById("BACKUP_SRC")
            assertNotNull(restored)
            assertEquals("http://127.0.0.1:9090", restored?.baseUrl)
            assertEquals(true, restored?.allowLocalCleartextHttp)
            assertEquals(18_000L, restored?.timeoutMillis)
            assertEquals(42, restored?.maxPageSize)
            assertNotNull(container2.sourceEngine.getConnector("BACKUP_SRC"))
            assertNull(container2.sourceCredentialStore.getApiKey("BACKUP_SRC"))
        } finally {
            (container2.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container2.database.close()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase11SourceManagerPersistenceUiTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `SourceManager UI supports Add with Test Connection and API key, Edit key clear, and Delete disconnect keeping offline library`() {
        val app = composeRule.activity.application as MangaFlowApplication
        val originalContainer = app.container as? DefaultAppContainer
        val testSecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val capturedAuthHeader = AtomicReference<String?>(null)

        val transport = object : SourceHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMillis: Long): SourceHttpResponse {
                capturedAuthHeader.set(headers["Authorization"])
                return SourceHttpResponse(200, """{"status":"ok","message":"Ready"}""")
            }
        }
        val testContainer = DefaultAppContainer(
            context = app,
            httpTransportOverride = transport,
            searchHistoryFileOverride = File(tempFolder.root, "ui11_hist.json"),
            preferencesFileOverride = File(tempFolder.root, "ui11_prefs.json"),
            downloadsRootOverride = File(tempFolder.root, "ui11_downloads"),
            thumbnailsRootOverride = File(tempFolder.root, "ui11_thumbs"),
            credentialsFileOverride = File(tempFolder.root, "ui11_creds.enc"),
            credentialCipherOverride = AesGcmSecretKeyCipher(testSecretKey),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        runBlocking { testContainer.sourceEngine.syncRegisteredSources() }
        app.container = testContainer

        try {
            // Open Search -> Source Manager
            composeRule.onNodeWithTag("nav_tab_search").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("search_open_source_manager_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("search_open_source_manager_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_card_LOCAL").fetchSemanticsNodes().isNotEmpty()
            }

            // 1. Add HTTPS source with plain token + Test Connection
            composeRule.onNodeWithTag("source_add_custom_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_add_dialog").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_add_name_input").performScrollTo().performTextInput("Custom Catalog")
            composeRule.onNodeWithTag("source_add_url_input").performScrollTo().performTextInput("https://custom.example.org/api")
            composeRule.onNodeWithTag("source_add_advanced_settings_toggle").performScrollTo().performClick()
            composeRule.onNodeWithTag("source_add_id_input").performScrollTo().performTextClearance()
            composeRule.onNodeWithTag("source_add_id_input").performTextInput("CUSTOM_API")
            composeRule.onNodeWithTag("source_add_api_key_input").performScrollTo()
            composeRule.onNodeWithTag("source_add_api_key_input").performTextInput("tok_live_99")

            composeRule.onNodeWithTag("source_dialog_test_connection_button").performScrollTo()
            composeRule.onNodeWithTag("source_dialog_test_connection_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_dialog_test_result").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("AVAILABLE", substring = true).assertIsDisplayed()
            assertEquals("Bearer tok_live_99", capturedAuthHeader.get())

            composeRule.onNodeWithTag("source_add_confirm_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_add_dialog").fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithTag("source_card_CUSTOM_API").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_manager_list").performScrollToKey("CUSTOM_API")
            composeRule.onNodeWithTag("source_api_key_badge_CUSTOM_API").assertIsDisplayed()

            // 2. Edit source: ID is locked, rename display name, and clear saved API key
            composeRule.onNodeWithTag("source_edit_CUSTOM_API").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_add_dialog").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_add_id_input").assertIsNotEnabled()
            composeRule.onNodeWithTag("source_add_name_input").performTextClearance()
            composeRule.onNodeWithTag("source_add_name_input").performTextInput("Custom Catalog Updated")
            composeRule.onNodeWithTag("source_edit_clear_api_key_checkbox").performScrollTo()
            composeRule.onNodeWithTag("source_edit_clear_api_key_checkbox").performClick()
            composeRule.onNodeWithTag("source_add_confirm_button").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Custom Catalog Updated").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_manager_list").performScrollToKey("CUSTOM_API")
            composeRule.onNodeWithTag("source_api_key_badge_CUSTOM_API").assertDoesNotExist()

            // 3. Seed saved library manga under CUSTOM_API -> Delete offers Disconnect & Keep Offline
            runBlocking {
                testContainer.mangaRepository.upsertManga(
                    MangaUpsertRequest(
                        sourceId = "CUSTOM_API",
                        sourceMangaKey = "s1",
                        title = "Kept Library Series",
                        inLibrary = true
                    )
                )
            }
            composeRule.onNodeWithTag("source_manager_list").performScrollToKey("CUSTOM_API")
            composeRule.onNodeWithTag("source_delete_CUSTOM_API").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_delete_dialog").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("source_delete_disconnect_button").assertIsDisplayed()
            composeRule.onNodeWithTag("source_delete_purge_button").assertIsDisplayed()
            composeRule.onNodeWithTag("source_delete_disconnect_button").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("source_card_CUSTOM_API").fetchSemanticsNodes().isEmpty()
            }

            // Library still keeps "Kept Library Series" readable offline
            composeRule.onNodeWithTag("nav_back_button").performClick()
            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Kept Library Series").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Kept Library Series").assertIsDisplayed()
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
