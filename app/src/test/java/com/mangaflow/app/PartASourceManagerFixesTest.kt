package com.mangaflow.app

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.SourceResult
import coil.request.Options
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.core.security.AesGcmSecretKeyCipher
import com.mangaflow.app.core.security.SourceCredentialStore
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.image.RemoteSourceImageFetcher
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.CustomJsonMappingConnector
import com.mangaflow.app.data.source.connector.HtmlSelectorSourceConnector
import com.mangaflow.app.data.source.network.InMemoryWebCookieBridge
import com.mangaflow.app.data.source.network.SourceHttpResponse
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.ConnectorConfigValidator
import com.mangaflow.app.domain.source.CustomJsonMappingConfig
import com.mangaflow.app.domain.source.HtmlSelectorConfig
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.presentation.sourcemanager.RemoteSourceFormDraft
import com.mangaflow.app.presentation.sourcemanager.SaveSourceState
import com.mangaflow.app.presentation.sourcemanager.SourceManagerScreen
import com.mangaflow.app.presentation.sourcemanager.SourceManagerUiState
import com.mangaflow.app.presentation.sourcemanager.SourceManagerViewModel
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
class PartASourceManagerFixesUnitTest {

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

    private fun newContainer(
        transport: SourceHttpTransport = DummyTransport(),
        credentialStoreOverride: SourceCredentialStore? = null
    ): DefaultAppContainer = DefaultAppContainer(
        context = context,
        dispatcherProvider = testDispatchers,
        httpTransportOverride = transport,
        searchHistoryFileOverride = File(tempFolder.root, "hist_${System.nanoTime()}.json"),
        preferencesFileOverride = File(tempFolder.root, "prefs_${System.nanoTime()}.json"),
        downloadsRootOverride = File(tempFolder.root, "dl_${System.nanoTime()}"),
        thumbnailsRootOverride = File(tempFolder.root, "th_${System.nanoTime()}"),
        credentialsFileOverride = File(tempFolder.root, "cred_${System.nanoTime()}.enc"),
        credentialCipherOverride = AesGcmSecretKeyCipher(testSecretKey),
        credentialStoreOverride = credentialStoreOverride,
        databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
    )

    @Test
    fun `Item 2 - config JSON parser and connectors reject malformed or unknown-key JSON without silent fallback`() = runTest {
        assertTrue(CustomJsonMappingConfig.parse(null) is AppResult.Success)
        assertTrue(CustomJsonMappingConfig.parse("   ") is AppResult.Success)
        assertTrue(HtmlSelectorConfig.parse("""{"pageImageSelector": ".comic img"}""") is AppResult.Success)

        val badInputs = listOf(
            "{not valid json",
            """["array"]""",
            """"plain string"""",
            """{"unknownField": "typo"}""",
            """{"pageImageSelector": 123}""",
            """{"searchItemSelector": "${"a".repeat(16_500)}"}"""
        )
        for (bad in badInputs) {
            assertTrue("Expected CustomJson parse error for: $bad", CustomJsonMappingConfig.parse(bad) is AppResult.Error)
            assertTrue("Expected HtmlSelector parse error for: $bad", HtmlSelectorConfig.parse(bad) is AppResult.Error)
            assertTrue(
                "Expected validator error for CUSTOM_JSON: $bad",
                ConnectorConfigValidator.validate(SourceConnectorType.CUSTOM_JSON, bad) is AppResult.Error
            )
            assertTrue(
                "Expected validator error for HTML_SELECTOR: $bad",
                ConnectorConfigValidator.validate(SourceConnectorType.HTML_SELECTOR, bad) is AppResult.Error
            )
        }

        val transport = DummyTransport()
        val htmlConnector = HtmlSelectorSourceConnector(
            sourceId = "html_bad",
            sourceName = "HTML Bad",
            baseUrl = "https://open.example",
            httpTransport = transport
        )
        val badHtmlCfg = SourceConfiguration(
            sourceId = "html_bad",
            isEnabled = true,
            connectorConfigJson = "{broken"
        )
        val htmlHealth = htmlConnector.checkAvailability(badHtmlCfg)
        assertEquals(SourceHealthState.INVALID_RESPONSE, htmlHealth.state)
        assertEquals(0, transport.calls)
        val htmlSearch = htmlConnector.searchManga(SourceSearchQuery("q"), badHtmlCfg) as AppResult.Error
        assertTrue(htmlSearch.sourceErrorOrNull() is SourceError.InvalidPayload)

        val customConnector = CustomJsonMappingConnector(
            sourceId = "json_bad",
            sourceName = "JSON Bad",
            baseUrl = "https://open.example",
            httpTransport = transport
        )
        val badJsonCfg = SourceConfiguration(
            sourceId = "json_bad",
            isEnabled = true,
            connectorConfigJson = """{"bogusKey":"x"}"""
        )
        assertEquals(SourceHealthState.INVALID_RESPONSE, customConnector.checkAvailability(badJsonCfg).state)
        val jsonSearch = customConnector.searchManga(SourceSearchQuery("q"), badJsonCfg) as AppResult.Error
        assertTrue(jsonSearch.sourceErrorOrNull() is SourceError.InvalidPayload)

        val container = newContainer(transport)
        try {
            val saveErr = container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "bad_cfg",
                    name = "Bad Cfg",
                    baseUrl = "https://open.example",
                    connectorType = SourceConnectorType.HTML_SELECTOR,
                    connectorConfigJson = "{invalid",
                    allowOverwrite = false
                )
            )
            assertTrue(saveErr is AppResult.Error)

            val testStatus = container.sourceEngine.testRemoteConnection(
                RemoteSourceSaveRequest(
                    sourceId = "bad_cfg",
                    name = "Bad Cfg",
                    baseUrl = "https://open.example",
                    connectorType = SourceConnectorType.CUSTOM_JSON,
                    connectorConfigJson = """{"bad_key": true}"""
                )
            )
            assertEquals(SourceHealthState.INVALID_RESPONSE, testStatus.state)
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun `Item 3 - duplicate sourceId does not overwrite, credential errors do not crash, and async save updates SaveSourceState`() = runTest {
        val container = newContainer()
        try {
            val firstSave = container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "komga_home",
                    name = "Original Komga",
                    baseUrl = "https://komga.example",
                    apiKeyInput = "initial_secret",
                    allowOverwrite = false
                )
            )
            assertTrue(firstSave is AppResult.Success)

            // Duplicate create (even with different casing) must fail without overwriting
            val duplicateSave = container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "KOMGA_HOME",
                    name = "Overwritten Komga",
                    baseUrl = "https://other.example",
                    apiKeyInput = "evil_secret",
                    allowOverwrite = false
                )
            )
            assertTrue(duplicateSave is AppResult.Error)
            assertEquals("Original Komga", container.sourceEngine.getConnector("komga_home")?.metadata?.name)
            assertEquals("Bearer initial_secret", container.sourceCredentialStore.getApiKey("komga_home"))

            // Disconnecting (archiving) then re-adding same sourceId is permitted
            assertTrue(
                container.sourceEngine.deleteOrDisconnectSource(
                    "komga_home",
                    SourceDeleteMode.DISCONNECT_KEEP_OFFLINE
                ) is AppResult.Success
            )
            val reAdd = container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "komga_home",
                    name = "Reconnected Komga",
                    baseUrl = "https://komga.example",
                    allowOverwrite = false
                )
            )
            assertTrue(reAdd is AppResult.Success)
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }

        // Failing credentialStore.saveApiKey & removeApiKey must return AppResult.Error cleanly without crashing
        val failingCredStore = object : SourceCredentialStore {
            override suspend fun saveApiKey(sourceId: String, apiKeyHeader: String?) {
                throw IllegalStateException("KeyStore locked")
            }

            override suspend fun getApiKey(sourceId: String): String? = "Bearer existing"

            override suspend fun removeApiKey(sourceId: String) {
                throw IllegalStateException("KeyStore locked")
            }

            override suspend fun listStoredSourceIds(): Set<String> = emptySet()

            override suspend fun clearAll() = Unit
        }
        val failingCredContainer = newContainer(credentialStoreOverride = failingCredStore)
        try {
            val saveFail = failingCredContainer.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "KEY_FAIL",
                    name = "Key Fail",
                    baseUrl = "https://api.example",
                    apiKeyInput = "secret_123",
                    allowOverwrite = false
                )
            )
            assertTrue(saveFail is AppResult.Error)
            assertNull(failingCredContainer.mangaSourceRepository.getSourceById("KEY_FAIL"))

            // Seed without key, then clearing key fails safely without crash
            val noKeySave = failingCredContainer.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "KEY_REMOVE_FAIL",
                    name = "Key Remove Fail",
                    baseUrl = "https://api.example",
                    allowOverwrite = false
                )
            )
            assertTrue(noKeySave is AppResult.Success)
            val clearFail = failingCredContainer.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "KEY_REMOVE_FAIL",
                    name = "Key Remove Fail",
                    baseUrl = "https://api.example",
                    clearApiKey = true,
                    allowOverwrite = true
                )
            )
            assertTrue(clearFail is AppResult.Error)

            // ViewModel async save surfaces SaveSourceState.Error on failure and Saved on success
            val vm = SourceManagerViewModel(
                sourceEngine = failingCredContainer.sourceEngine,
                sourceRepository = failingCredContainer.mangaSourceRepository,
                httpTransport = DummyTransport()
            )
            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            val resFail = vm.saveRemoteSourceAndAwait(
                draft = RemoteSourceFormDraft(
                    sourceId = "VM_KEY_FAIL",
                    name = "VM Key Fail",
                    baseUrl = "https://api.example",
                    apiKeyInput = "secret"
                ),
                isEdit = false
            )
            assertTrue(resFail is AppResult.Error)
            val errUi = vm.uiState.first {
                it is UiLoadState.Success && it.data.saveState is SaveSourceState.Error
            } as UiLoadState.Success
            assertTrue((errUi.data.saveState as SaveSourceState.Error).message.contains("KeyStore locked"))

            vm.resetSaveState()
            val resOk = vm.saveRemoteSourceAndAwait(
                draft = RemoteSourceFormDraft(
                    sourceId = "VM_OK",
                    name = "VM OK",
                    baseUrl = "https://api.example"
                ),
                isEdit = false
            )
            assertTrue(resOk is AppResult.Success)
            val savedUi = vm.uiState.first {
                it is UiLoadState.Success && it.data.saveState is SaveSourceState.Saved
            } as UiLoadState.Success
            assertEquals(SaveSourceState.Saved, savedUi.data.saveState)
            collectJob.cancel()
        } finally {
            (failingCredContainer.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            failingCredContainer.database.close()
        }
    }

    @Test
    fun `Item 4 - connectorConfigJson and useWebViewCookies sync cleanly and can be disabled or cleared`() = runTest {
        val transport = DummyTransport()
        val container = newContainer(transport)
        try {
            val initialJson = HtmlSelectorConfig(pageImageSelector = ".custom-pages img").toJsonString()
            val saveRes = container.sourceEngine.saveRemoteSource(
                RemoteSourceSaveRequest(
                    sourceId = "SYNC_HTML",
                    name = "Sync HTML",
                    baseUrl = "https://html.example",
                    connectorType = SourceConnectorType.HTML_SELECTOR,
                    connectorConfigJson = initialJson,
                    useWebViewCookies = true,
                    allowOverwrite = false
                )
            )
            assertTrue(saveRes is AppResult.Success)

            val cfg1 = container.sourceEngine.getConfiguration("SYNC_HTML")!!
            assertEquals(initialJson, cfg1.connectorConfigJson)
            assertTrue(cfg1.useWebViewCookies)

            val entry1 = container.sourceEngine.observeSourceCatalogEntries().first()
                .first { it.metadata.sourceId == "SYNC_HTML" }
            assertEquals(initialJson, entry1.configuration.connectorConfigJson)
            assertTrue(entry1.configuration.useWebViewCookies)

            // Disable useWebViewCookies and clear connectorConfigJson via updateConfiguration
            val updatedJson = HtmlSelectorConfig(pageImageSelector = ".v2 img").toJsonString()
            container.sourceEngine.updateConfiguration(
                cfg1.copy(
                    connectorConfigJson = updatedJson,
                    useWebViewCookies = false
                )
            )
            val cfg2 = container.sourceEngine.getConfiguration("SYNC_HTML")!!
            assertEquals(updatedJson, cfg2.connectorConfigJson)
            assertFalse("useWebViewCookies must turn off cleanly", cfg2.useWebViewCookies)

            val entry2 = container.sourceEngine.observeSourceCatalogEntries().first()
                .first { it.metadata.sourceId == "SYNC_HTML" }
            assertEquals(updatedJson, entry2.configuration.connectorConfigJson)
            assertFalse(entry2.configuration.useWebViewCookies)

            // Also verify syncRegisteredSources preserves both fields & clearing connectorConfigJson to null sticks
            container.sourceEngine.updateConfiguration(cfg2.copy(connectorConfigJson = null))
            container.sourceEngine.syncRegisteredSources()
            val cfg3 = container.sourceEngine.getConfiguration("SYNC_HTML")!!
            assertNull(cfg3.connectorConfigJson)
            assertFalse(cfg3.useWebViewCookies)

            // Verify checkSourceAvailability sees updated useWebViewCookies = false (not stuck at true via ||)
            container.sourceEngine.checkSourceAvailability("SYNC_HTML")
            assertFalse(transport.lastAttachWebCookies)
        } finally {
            (container.offlineDownloadManager as DefaultOfflineDownloadManager).shutdown()
            container.database.close()
        }
    }

    @Test
    fun `Item 5 - LAN HTTP 192_168_x_x allows OS cleartext, same-origin Authorization, WebView cookies, and image fetching while blocking public or cross-origin HTTP`() = runTest {
        val lanUrl = URL("http://192.168.1.50:25600/opds/v1.2/catalog")
        val lanImageSameOrigin = URL("http://192.168.1.50:25600/api/v1/series/1/thumbnail")
        val lanOtherHost = URL("http://192.168.1.99:25600/leak")
        val publicHttp = URL("http://public.example.org/api")

        assertFalse(UrlSecurityPolicy.shouldAttachAuthorizationHeader(lanUrl, allowLocalCleartextHttp = false))
        assertTrue(UrlSecurityPolicy.shouldAttachAuthorizationHeader(lanUrl, allowLocalCleartextHttp = true))
        assertTrue(
            UrlSecurityPolicy.shouldAttachAuthorizationHeader(
                targetUrl = lanImageSameOrigin,
                originalUrl = lanUrl,
                allowLocalCleartextHttp = true
            )
        )
        assertFalse(
            UrlSecurityPolicy.shouldAttachAuthorizationHeader(
                targetUrl = lanOtherHost,
                originalUrl = lanUrl,
                allowLocalCleartextHttp = true
            )
        )
        assertFalse(UrlSecurityPolicy.shouldAttachAuthorizationHeader(publicHttp, allowLocalCleartextHttp = true))

        // Verify network_security_config.xml permits cleartext so Android OS doesn't block 192.168.x.x
        val nscFile = File("src/main/res/xml/network_security_config.xml").let { f ->
            if (f.exists()) f else File("app/src/main/res/xml/network_security_config.xml")
        }
        val nscText = nscFile.readText()
        assertTrue(nscText.contains("""cleartextTrafficPermitted="true""""))
        assertFalse(nscText.contains("""<base-config cleartextTrafficPermitted="false""""))

        // Verify UrlConnectionSourceHttpTransport sends Authorization + Cookie on 192.168.1.50 and strips on cross-origin redirect
        val cookieBridge = InMemoryWebCookieBridge().apply {
            setCookieForUrl("http://192.168.1.50:25600/login", "KOMGA_SESSION=lan_sess_42")
        }
        val capturedHeadersByHost = mutableMapOf<String, Map<String, String>>()
        val transport = com.mangaflow.app.data.source.network.UrlConnectionSourceHttpTransport(
            dispatchers = testDispatchers,
            cookieBridge = cookieBridge,
            connectionOpener = { targetUrl ->
                object : HttpURLConnection(targetUrl) {
                    private val reqHeaders = mutableMapOf<String, String>()
                    override fun setRequestProperty(key: String?, value: String?) {
                        if (key != null && value != null) reqHeaders[key] = value
                    }

                    override fun connect() = Unit
                    override fun disconnect() = Unit
                    override fun usingProxy(): Boolean = false

                    override fun getResponseCode(): Int {
                        capturedHeadersByHost[url.host] = reqHeaders.toMap()
                        return if (url.host == "192.168.1.50" && url.path == "/redir") 302 else 200
                    }

                    override fun getHeaderField(name: String?): String? =
                        if (url.host == "192.168.1.50" && url.path == "/redir" && name.equals("Location", true)) {
                            "http://192.168.1.99:25600/other"
                        } else {
                            null
                        }

                    override fun getInputStream(): InputStream =
                        ByteArrayInputStream(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
                }
            }
        )

        val direct = transport.get(
            url = "http://192.168.1.50:25600/opds/v1.2/catalog",
            headers = mapOf("Authorization" to "Basic dXNlcjpwYXNz"),
            timeoutMillis = 5_000L,
            allowLocalCleartextHttp = true,
            attachWebCookies = true,
            acceptHeader = "application/atom+xml"
        )
        assertEquals(200, direct.statusCode)
        assertEquals("Basic dXNlcjpwYXNz", capturedHeadersByHost["192.168.1.50"]?.get("Authorization"))
        assertEquals("KOMGA_SESSION=lan_sess_42", capturedHeadersByHost["192.168.1.50"]?.get("Cookie"))

        capturedHeadersByHost.clear()
        transport.get(
            url = "http://192.168.1.50:25600/redir",
            headers = mapOf("Authorization" to "Basic dXNlcjpwYXNz"),
            timeoutMillis = 5_000L,
            allowLocalCleartextHttp = true,
            attachWebCookies = true,
            acceptHeader = "application/json"
        )
        assertNull(capturedHeadersByHost["192.168.1.99"]?.get("Authorization"))
        assertNull(capturedHeadersByHost["192.168.1.99"]?.get("Cookie"))

        // Verify RemoteSourceImageFetcher fetches LAN HTTP cover with Authorization & Cookie
        var capturedImgHeaders: Map<String, String> = emptyMap()
        var capturedImgCookies = false
        var capturedAllowLocal = false
        val imageTransport = object : SourceHttpTransport {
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
                capturedImgHeaders = headers
                capturedImgCookies = attachWebCookies
                capturedAllowLocal = allowLocalCleartextHttp
                return byteArrayOf(1, 2, 3, 4)
            }
        }
        val fetcher = RemoteSourceImageFetcher(
            context = context,
            uri = Uri.parse("http://192.168.1.50:25600/api/v1/series/1/thumbnail"),
            options = Options(context = context),
            imageLoader = ImageLoader(context),
            httpTransport = imageTransport,
            resolveMatchingConfig = {
                SourceConfiguration(
                    sourceId = "komga_lan",
                    baseUrlOverride = "http://192.168.1.50:25600/opds/v1.2/catalog",
                    apiKeyHeader = "Basic dXNlcjpwYXNz",
                    allowLocalCleartextHttp = true,
                    useWebViewCookies = true
                )
            }
        )
        val fetchResult = fetcher.fetch() as SourceResult
        assertEquals(DataSource.NETWORK, fetchResult.dataSource)
        assertTrue(capturedAllowLocal)
        assertTrue(capturedImgCookies)
        assertEquals("Basic dXNlcjpwYXNz", capturedImgHeaders["Authorization"])
    }

    private class DummyTransport : SourceHttpTransport {
        var calls = 0
        var lastAttachWebCookies = false

        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long
        ): SourceHttpResponse {
            calls++
            return SourceHttpResponse(200, """{"status":"ok"}""")
        }

        override suspend fun get(
            url: String,
            headers: Map<String, String>,
            timeoutMillis: Long,
            allowLocalCleartextHttp: Boolean,
            attachWebCookies: Boolean,
            acceptHeader: String
        ): SourceHttpResponse {
            calls++
            lastAttachWebCookies = attachWebCookies
            return SourceHttpResponse(200, "<html><body></body></html>")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class PartASourceManagerFixesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Item 1 - switching connector chips resets leaked presets, MangaDex defaults, and useWebViewCookies`() {
        var submittedDraft: RemoteSourceFormDraft? = null
        val saveStateHolder = androidx.compose.runtime.mutableStateOf<SaveSourceState>(SaveSourceState.Idle)

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SourceManagerScreen(
                    onNavigateBack = {},
                    loadState = UiLoadState.Success(
                        SourceManagerUiState(saveState = saveStateHolder.value)
                    ),
                    onSaveRemoteSource = { draft, _ ->
                        submittedDraft = draft
                        saveStateHolder.value = SaveSourceState.Saved
                        true
                    },
                    onResetSaveState = { saveStateHolder.value = SaveSourceState.Idle }
                )
            }
        }

        composeRule.onNodeWithTag("source_add_custom_button").performClick()
        composeRule.onNodeWithTag("source_add_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("source_add_advanced_settings_toggle").performScrollTo().performClick()

        // 1. HTML Selector -> populates HtmlSelectorConfig and enables cookies
        composeRule.onNodeWithTag("source_type_chip_html_selector").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_config_json_input").performScrollTo()
            .assertTextContains("searchItemSelector", substring = true)

        // 2. Switch to Custom JSON -> replaces HTML JSON with Custom JSON preset & resets cookies to false
        composeRule.onNodeWithTag("source_type_chip_custom_json").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_config_json_input").performScrollTo()
            .assertTextContains("searchEndpointTemplate", substring = true)

        // 2b. Switch back from Custom JSON -> HTML Selector -> replaces Custom JSON with HTML JSON preset
        composeRule.onNodeWithTag("source_type_chip_html_selector").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_config_json_input").performScrollTo()
            .assertTextContains("searchItemSelector", substring = true)

        // 3. Switch to MangaDex -> clears JSON editor and populates MangaDex defaults
        composeRule.onNodeWithTag("source_type_chip_mangadex_api").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_id_input").performScrollTo().assertTextContains("mangadex")
        composeRule.onNodeWithTag("source_add_url_input").performScrollTo().assertTextContains("https://api.mangadex.org")
        composeRule.onNodeWithTag("source_add_config_json_input").assertDoesNotExist()

        // 4. Switch from MangaDex to OPDS -> clears MangaDex sourceId, name, and baseUrl
        composeRule.onNodeWithTag("source_type_chip_opds_catalog").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_id_input").performScrollTo().performTextInput("komga_lan")
        composeRule.onNodeWithTag("source_add_name_input").performScrollTo().performTextInput("My Komga")
        composeRule.onNodeWithTag("source_add_url_input").performScrollTo().performTextInput("https://komga.example/opds")
        composeRule.onNodeWithTag("source_add_confirm_button").performClick()

        composeRule.onNodeWithTag("source_add_dialog").assertDoesNotExist()
        assertNotNull(submittedDraft)
        assertEquals(SourceConnectorType.OPDS_CATALOG, submittedDraft?.connectorType)
        assertEquals("komga_lan", submittedDraft?.sourceId)
        assertEquals("My Komga", submittedDraft?.name)
        assertNull("Previous JSON preset must not leak to OPDS", submittedDraft?.connectorConfigJson)
        assertFalse("Cookies flag must reset when leaving HTML Selector", submittedDraft?.useWebViewCookies == true)
    }

    @Test
    fun `Item 2 and 3 - UI dialog blocks invalid JSON config, blocks duplicate sourceId, and stays open while Saving or on Error`() {
        var testInvoked = false
        var saveInvoked = false
        val existingEntry = SourceCatalogEntry(
            metadata = SourceMetadata(
                sourceId = "komga_main",
                name = "Komga Main",
                kind = SourceKind.AUTHORIZED_REMOTE,
                connectorType = SourceConnectorType.OPDS_CATALOG,
                baseUrl = "https://komga.example"
            ),
            configuration = SourceConfiguration(sourceId = "komga_main", isEnabled = true)
        )
        val uiStateHolder = androidx.compose.runtime.mutableStateOf<SaveSourceState>(SaveSourceState.Idle)

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SourceManagerScreen(
                    onNavigateBack = {},
                    loadState = UiLoadState.Success(
                        SourceManagerUiState(
                            entries = listOf(existingEntry),
                            saveState = uiStateHolder.value
                        )
                    ),
                    onSaveRemoteSource = { _, _ ->
                        saveInvoked = true
                        uiStateHolder.value = SaveSourceState.Saving
                        true
                    },
                    onTestConnection = { testInvoked = true },
                    onResetSaveState = { uiStateHolder.value = SaveSourceState.Idle }
                )
            }
        }

        composeRule.onNodeWithTag("source_add_custom_button").performClick()
        composeRule.onNodeWithTag("source_add_advanced_settings_toggle").performScrollTo().performClick()

        // Duplicate sourceId is rejected inline inside dialog
        composeRule.onNodeWithTag("source_add_id_input").performScrollTo().performTextInput("KOMGA_MAIN")
        composeRule.onNodeWithTag("source_add_name_input").performScrollTo().performTextInput("Duplicate")
        composeRule.onNodeWithTag("source_add_url_input").performScrollTo().performTextInput("https://dup.example")
        composeRule.onNodeWithTag("source_add_confirm_button").performClick()
        composeRule.onNodeWithTag("source_add_validation_error").assertIsDisplayed()
        composeRule.onNodeWithText("already exists", substring = true).assertIsDisplayed()
        assertFalse(saveInvoked)

        // Fix ID, switch to HTML_SELECTOR and enter broken JSON -> blocked on both Test & Confirm
        composeRule.onNodeWithTag("source_add_id_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("source_add_id_input").performTextInput("web_site")
        composeRule.onNodeWithTag("source_type_chip_html_selector").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_config_json_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("source_add_config_json_input").performTextInput("{broken_json")

        composeRule.onNodeWithTag("source_dialog_test_connection_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_validation_error").assertIsDisplayed()
        assertFalse(testInvoked)

        composeRule.onNodeWithTag("source_add_confirm_button").performClick()
        composeRule.onNodeWithTag("source_add_validation_error").assertIsDisplayed()
        assertFalse(saveInvoked)

        // Restore valid preset -> confirm puts dialog into Saving (still open!)
        composeRule.onNodeWithTag("source_add_load_preset_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("source_add_confirm_button").performClick()
        assertTrue(saveInvoked)
        composeRule.onNodeWithTag("source_add_dialog").assertIsDisplayed()

        // Async failure keeps dialog open and displays error inside dialog
        composeRule.runOnIdle {
            uiStateHolder.value = SaveSourceState.Error("Simulated async save failure")
        }
        composeRule.onNodeWithTag("source_add_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("source_add_validation_error").assertIsDisplayed()
        composeRule.onNodeWithText("Simulated async save failure").assertIsDisplayed()

        // Async success closes dialog
        composeRule.runOnIdle {
            uiStateHolder.value = SaveSourceState.Saved
        }
        composeRule.onNodeWithTag("source_add_dialog").assertDoesNotExist()
    }
}
