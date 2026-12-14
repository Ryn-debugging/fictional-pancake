package com.mangaflow.app.extension

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.fetch.SourceResult
import coil.request.Options
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.extension.ExtensionApkInstaller
import com.mangaflow.app.data.extension.ExtensionConnectorAdapter
import com.mangaflow.app.data.extension.ExtensionHostInjektBootstrap
import com.mangaflow.app.data.extension.ExtensionLoader
import com.mangaflow.app.data.extension.ExtensionManager
import com.mangaflow.app.data.extension.ExtensionRepoRepository
import com.mangaflow.app.data.extension.ExtensionTrustStore
import com.mangaflow.app.data.image.RemoteSourceImageFetcher
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.domain.extension.ExtensionTrustState
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.File
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ExtensionManagerIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var container: DefaultAppContainer
    private lateinit var trustStore: ExtensionTrustStore
    private val dispatchers = DefaultDispatcherProvider()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ExtensionHostInjektBootstrap.register(app)
        trustStore = ExtensionTrustStore(app)
        trustStore.clearAllTrust()
        container = DefaultAppContainer(
            context = app,
            dispatcherProvider = dispatchers,
            databaseProvider = { ctx -> MangaFlowDatabase.buildInMemory(ctx) },
            downloadsRootOverride = tempFolder.newFolder("downloads"),
            thumbnailsRootOverride = tempFolder.newFolder("thumbnails"),
            imageCacheDirOverride = tempFolder.newFolder("image_cache")
        )
    }

    @Test
    fun `ExtensionManager registers trusted extension, resolves CDN image calls via RemoteSourceImageFetcher, and disables cleanly in Safe Mode`() = runTest {
        val pkgName = "eu.kanade.tachiyomi.extension.en.samplelive"
        val pkgInfo = buildPackageInfo(pkgName, SampleLiveExtension::class.java.name)
        shadowOf(app.packageManager).installPackage(pkgInfo)

        val loader = ExtensionLoader(
            context = app,
            trustStore = trustStore,
            dispatchers = dispatchers,
            classLoaderFactory = { _, _, parent -> parent }
        )
        val okHttp = OkHttpClient.Builder().build()
        val repoRepo = ExtensionRepoRepository(
            storageFile = File(tempFolder.root, "repos.json"),
            httpClient = okHttp,
            dispatchers = dispatchers
        )
        val installer = ExtensionApkInstaller(
            context = app,
            httpClient = okHttp,
            dispatchers = dispatchers,
            apkCacheDirOverride = tempFolder.newFolder("apks")
        )
        val manager = ExtensionManager(
            context = app,
            sourceEngine = container.sourceEngine,
            trustStore = trustStore,
            loader = loader,
            repoRepository = repoRepo,
            apkInstaller = installer,
            dispatchers = dispatchers
        )

        // 1. Initial scan discovers package as UNTRUSTED and does NOT register connector
        manager.refreshInstalledExtensions()
        val initial = manager.installedExtensions.value.single { it.pkgName == pkgName }
        assertEquals(ExtensionTrustState.UNTRUSTED, initial.trustState)
        assertTrue(container.sourceEngine.getRegisteredConnectors().none { it is ExtensionConnectorAdapter })

        // 2. Trust extension -> registers connector in sourceEngine
        manager.trustExtension(pkgName, initial.signatureHash)
        val trusted = manager.installedExtensions.value.single { it.pkgName == pkgName }
        assertEquals(ExtensionTrustState.TRUSTED, trusted.trustState)
        assertEquals(1, trusted.sources.size)
        val extSourceId = trusted.sources.first().sourceId
        assertNotNull(container.sourceEngine.getConnector(extSourceId))

        // 3. Extension image call resolves for exact host AND CDN subdomain and flows through RemoteSourceImageFetcher
        val exactCall = manager.resolveExtensionImageCall("https://sample-live.invalid/covers/1.png")
        val cdnCall = manager.resolveExtensionImageCall("https://cdn.sample-live.invalid/pages/p1.png")
        assertNotNull(exactCall)
        assertNotNull(cdnCall)

        val imageLoader = ImageLoader.Builder(app).build()
        val fetcher = RemoteSourceImageFetcher(
            context = app,
            uri = Uri.parse("https://cdn.sample-live.invalid/pages/p1.png"),
            options = Options(app),
            imageLoader = imageLoader,
            httpTransport = container.sourceHttpTransport,
            resolveMatchingConfig = { null },
            resolveExtensionImageCall = { url -> manager.resolveExtensionImageCall(url) }
        )
        val fetchResult = fetcher.fetch()
        assertTrue(fetchResult is SourceResult)
        val bytes = (fetchResult as SourceResult).source.source().readByteArray()
        assertTrue(bytes.contentEquals(SampleLiveExtension.FAKE_PNG_BYTES))
        assertTrue(SampleLiveExtension.interceptorInvoked)

        // 4. Enable Safe Mode -> unregisters connector and marks extension DISABLED
        manager.setSafeModeEnabled(true)
        assertTrue(manager.safeModeEnabled.value)
        assertNull(container.sourceEngine.getConnector(extSourceId))
        val disabled = manager.installedExtensions.value.single { it.pkgName == pkgName }
        assertEquals(ExtensionTrustState.DISABLED, disabled.trustState)

        // 5. Disable Safe Mode -> re-registers trusted connector
        manager.setSafeModeEnabled(false)
        assertFalse(manager.safeModeEnabled.value)
        assertNotNull(container.sourceEngine.getConnector(extSourceId))

        // 6. Revoke trust -> immediately unregisters connector and reverts to UNTRUSTED
        manager.revokeExtensionTrust(pkgName)
        assertNull(container.sourceEngine.getConnector(extSourceId))
        assertEquals(
            ExtensionTrustState.UNTRUSTED,
            manager.installedExtensions.value.single { it.pkgName == pkgName }.trustState
        )
    }

    @Suppress("DEPRECATION")
    private fun buildPackageInfo(pkgName: String, sourceClass: String): PackageInfo {
        return PackageInfo().apply {
            packageName = pkgName
            versionName = "1.4.10"
            versionCode = 14
            reqFeatures = arrayOf(FeatureInfo().apply { name = ExtensionLoader.EXTENSION_FEATURE })
            applicationInfo = ApplicationInfo().apply {
                packageName = pkgName
                sourceDir = "/fake/sample.apk"
                nativeLibraryDir = "/fake/lib"
                metaData = Bundle().apply {
                    putString(ExtensionLoader.METADATA_SOURCE_CLASS, sourceClass)
                    putInt(ExtensionLoader.METADATA_NSFW, 0)
                }
            }
            signatures = arrayOf(Signature(byteArrayOf(1, 2, 3, 4, 5)))
        }
    }

    class SampleLiveExtension : HttpSource() {
        override val name: String = "SampleLive"
        override val baseUrl: String = "https://sample-live.invalid"
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override val client: OkHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                interceptorInvoked = true
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(FAKE_PNG_BYTES.toResponseBody("image/png".toMediaType()))
                    .build()
            }
            .build()

        override fun popularMangaRequest(page: Int): Request = GET("$baseUrl/popular/$page", headers)
        override fun popularMangaParse(response: Response): MangasPage = MangasPage(emptyList(), false)
        override fun latestUpdatesRequest(page: Int): Request = GET("$baseUrl/latest/$page", headers)
        override fun latestUpdatesParse(response: Response): MangasPage = MangasPage(emptyList(), false)
        override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request = GET(baseUrl, headers)
        override fun searchMangaParse(response: Response): MangasPage = MangasPage(emptyList(), false)
        override fun mangaDetailsParse(response: Response): SManga = SManga.create()
        override fun chapterListParse(response: Response): List<SChapter> = emptyList()
        override fun pageListParse(response: Response): List<Page> = emptyList()
        override fun imageUrlParse(response: Response): String = ""

        companion object {
            val FAKE_PNG_BYTES = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
            @Volatile
            var interceptorInvoked: Boolean = false
        }
    }
}
