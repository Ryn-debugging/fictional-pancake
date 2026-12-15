package com.mangaflow.app.extension

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.data.extension.ChildFirstPathClassLoader
import com.mangaflow.app.data.extension.ExtensionApkInstaller
import com.mangaflow.app.data.extension.ExtensionConnectorAdapter
import com.mangaflow.app.data.extension.ExtensionHostInjektBootstrap
import com.mangaflow.app.data.extension.ExtensionLoader
import com.mangaflow.app.data.extension.ExtensionRepoRepository
import com.mangaflow.app.data.extension.ExtensionTrustStore
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.ExtensionTrustState
import com.mangaflow.app.domain.extension.InstalledExtension
import com.mangaflow.app.domain.source.SourceBrowseSort
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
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
import rx.Observable

@RunWith(RobolectricTestRunner::class)
class ExtensionHostCoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var trustStore: ExtensionTrustStore
    private val dispatchers = DefaultDispatcherProvider()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ExtensionHostInjektBootstrap.register(app)
        trustStore = ExtensionTrustStore(app)
        trustStore.clearAllTrust()
    }

    // -------------------------------------------------------------------------
    // 1. ExtensionTrustStore
    // -------------------------------------------------------------------------

    @Test
    fun `ExtensionTrustStore enforces explicit trust, revokes on signature change, and defaults NSFW and SafeMode OFF`() {
        val pkg = "eu.kanade.tachiyomi.extension.en.sample"
        assertFalse(trustStore.isShowNsfwEnabled())
        assertFalse(trustStore.isSafeModeEnabled())
        assertFalse(trustStore.isTrusted(pkg, "aabbcc"))

        trustStore.trust(pkg, "AABBCC")
        assertTrue(trustStore.isTrusted(pkg, "aabbcc"))
        assertEquals("aabbcc", trustStore.getTrustedSignature(pkg))

        // Fingerprint changed after update -> trust automatically revoked!
        assertFalse(trustStore.isTrusted(pkg, "ddeeff"))
        assertNull(trustStore.getTrustedSignature(pkg))
    }

    // -------------------------------------------------------------------------
    // 2. ExtensionLoader: class resolution, API range, parent-first rules, trust gate
    // -------------------------------------------------------------------------

    @Test
    fun `ExtensionLoader resolves relative and multi-class names and validates API range`() {
        assertEquals(
            listOf("com.ext.en.foo.MySource", "com.other.BarSource"),
            ExtensionLoader.resolveClassNames("com.ext.en.foo", ".MySource; com.other.BarSource ; ")
        )
        assertEquals(1.4, ExtensionLoader.parseLibVersion("1.4.25")!!, 0.001)
        assertTrue(ExtensionLoader.isSupportedLibVersion(1.3))
        assertTrue(ExtensionLoader.isSupportedLibVersion(1.4))
        assertTrue(ExtensionLoader.isSupportedLibVersion(1.5))
        assertTrue(ExtensionLoader.isSupportedLibVersion(1.6))
        assertFalse(ExtensionLoader.isSupportedLibVersion(1.2))
        assertFalse(ExtensionLoader.isSupportedLibVersion(1.7))

        assertTrue(ChildFirstPathClassLoader.shouldLoadParentFirst("eu.kanade.tachiyomi.source.online.HttpSource"))
        assertTrue(ChildFirstPathClassLoader.shouldLoadParentFirst("uy.kohesive.injekt.InjektKt"))
        assertTrue(ChildFirstPathClassLoader.shouldLoadParentFirst("okhttp3.OkHttpClient"))
        assertFalse(ChildFirstPathClassLoader.shouldLoadParentFirst("eu.kanade.tachiyomi.extension.en.demo.DemoSource"))
    }

    @Test
    fun `ExtensionLoader never invokes ClassLoader for UNTRUSTED package and respects Safe Mode`() {
        val loaderInvocations = AtomicInteger(0)
        val loader = ExtensionLoader(
            context = app,
            trustStore = trustStore,
            dispatchers = dispatchers,
            classLoaderFactory = { _, _, parent ->
                loaderInvocations.incrementAndGet()
                parent
            }
        )

        val pkgInfo = buildFakeExtensionPackageInfo(
            pkgName = "eu.kanade.tachiyomi.extension.en.fake",
            versionName = "1.4.5",
            sourceClass = FakeFactoryExtension::class.java.name
        )

        // 1. UNTRUSTED -> must NOT invoke classLoaderFactory
        val untrusted = loader.loadExtensionPackage(pkgInfo, safeMode = false)
        assertEquals(ExtensionTrustState.UNTRUSTED, untrusted.extension.trustState)
        assertEquals(0, loaderInvocations.get())
        assertTrue(untrusted.loadedSources.isEmpty())

        // 2. Trust signature -> now loads via factory and returns SourceFactory sources
        trustStore.trust(pkgInfo.packageName, untrusted.extension.signatureHash)
        val trusted = loader.loadExtensionPackage(pkgInfo, safeMode = false)
        assertEquals(ExtensionTrustState.TRUSTED, trusted.extension.trustState)
        assertEquals(1, loaderInvocations.get())
        assertEquals(1, trusted.loadedSources.size)
        assertEquals("FakeFactorySrc", trusted.loadedSources.first().name)

        // 3. Safe Mode -> DISABLED without loading bytecode
        val safeModeResult = loader.loadExtensionPackage(pkgInfo, safeMode = true)
        assertEquals(ExtensionTrustState.DISABLED, safeModeResult.extension.trustState)
        assertEquals(1, loaderInvocations.get())
    }

    // -------------------------------------------------------------------------
    // 3. ExtensionConnectorAdapter: E2E, Throwable isolation, timeout, auto-disable, Cloudflare, imageCall
    // -------------------------------------------------------------------------

    @Test
    fun `ExtensionConnectorAdapter maps Popular, Latest, Search, Details, Chapters, Pages, and buildImageCall`() = runTest {
        val customHeaderSeen = mutableListOf<String?>()
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                customHeaderSeen.add(chain.request().header("X-Ext-Token"))
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(byteArrayOf(1, 2, 3).toResponseBody("image/png".toMediaType()))
                    .build()
            }
            .build()

        val source = object : HttpSource() {
            override val name = "StubExt"
            override val baseUrl = "https://stub.invalid"
            override val lang = "en"
            override val supportsLatest = true
            override val client: OkHttpClient = fakeClient

            override fun headersBuilder() = super.headersBuilder().add("X-Ext-Token", "secret-ext")

            override fun fetchPopularManga(page: Int): Observable<MangasPage> = Observable.just(
                MangasPage(
                    mangas = listOf(SManga.create().apply { url = "/m/1"; title = "Popular 1" }),
                    hasNextPage = true
                )
            )

            override fun fetchLatestUpdates(page: Int): Observable<MangasPage> = Observable.just(
                MangasPage(
                    mangas = listOf(SManga.create().apply { url = "/m/2"; title = "Latest 1" }),
                    hasNextPage = false
                )
            )

            override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
                Observable.just(
                    MangasPage(
                        mangas = listOf(SManga.create().apply { url = "/m/q"; title = "Found: $query" }),
                        hasNextPage = false
                    )
                )

            override fun fetchMangaDetails(manga: SManga): Observable<SManga> = Observable.just(
                SManga.create().apply {
                    url = manga.url
                    title = "Detailed Title"
                    author = "Jane"
                    status = SManga.ONGOING
                }
            )

            override fun fetchChapterList(manga: SManga): Observable<List<SChapter>> = Observable.just(
                listOf(SChapter.create().apply { url = "/c/1"; name = "Ch 1"; chapter_number = 1f })
            )

            override fun fetchPageList(chapter: SChapter): Observable<List<Page>> = Observable.just(
                listOf(
                    Page(0, "https://stub.invalid/page/0", null),
                    Page(1, "", "https://cdn.stub.invalid/img/2.png")
                )
            )

            override fun fetchImageUrl(page: Page): Observable<String> =
                Observable.just("https://cdn.stub.invalid/img/1.png")

            override fun popularMangaRequest(page: Int): Request = GET(baseUrl)
            override fun popularMangaParse(response: Response): MangasPage = MangasPage(emptyList(), false)
            override fun latestUpdatesRequest(page: Int): Request = GET(baseUrl)
            override fun latestUpdatesParse(response: Response): MangasPage = MangasPage(emptyList(), false)
            override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request = GET(baseUrl)
            override fun searchMangaParse(response: Response): MangasPage = MangasPage(emptyList(), false)
            override fun mangaDetailsParse(response: Response): SManga = SManga.create()
            override fun chapterListParse(response: Response): List<SChapter> = emptyList()
            override fun pageListParse(response: Response): List<Page> = emptyList()
            override fun imageUrlParse(response: Response): String = ""
        }

        val adapter = ExtensionConnectorAdapter(
            pkgName = "eu.kanade.tachiyomi.extension.en.stub",
            catalogueSource = source,
            dispatchers = dispatchers
        )
        val cfg = SourceConfiguration(sourceId = adapter.metadata.sourceId)

        val pop = adapter.searchManga(SourceSearchQuery("", 1, sortBy = SourceBrowseSort.POPULAR), cfg)
        assertEquals("Popular 1", (pop as AppResult.Success).data.items.first().title)

        val latest = adapter.searchManga(SourceSearchQuery("", 1, sortBy = SourceBrowseSort.LATEST), cfg)
        assertEquals("Latest 1", (latest as AppResult.Success).data.items.first().title)

        val search = adapter.searchManga(SourceSearchQuery("hero", 1), cfg)
        assertEquals("Found: hero", (search as AppResult.Success).data.items.first().title)

        val details = adapter.getMangaDetails("/m/1", cfg)
        assertEquals("Detailed Title", (details as AppResult.Success).data.title)

        val chapters = adapter.getChapterList("/m/1", cfg)
        assertEquals(1, (chapters as AppResult.Success).data.size)

        val pages = adapter.getPageList("/c/1", cfg)
        assertEquals(
            listOf("https://cdn.stub.invalid/img/1.png", "https://cdn.stub.invalid/img/2.png"),
            (pages as AppResult.Success).data.map { it.imageUrlOrUri }
        )

        val imageCall = adapter.buildImageCall("https://cdn.stub.invalid/img/1.png")
        assertNotNull(imageCall)
        imageCall!!.first.newCall(imageCall.second).execute().close()
        assertEquals(listOf("secret-ext"), customHeaderSeen)
    }

    @Test
    fun `ExtensionConnectorAdapter isolates NoSuchMethodError, triggers auto-disable after 3 failures, and handles timeout and Cloudflare`() = runTest {
        var disabledPkg: String? = null
        val crashingSource = object : CatalogueSource {
            override val id: Long = 9001L
            override val name: String = "CrashingExt"
            override val lang: String = "en"
            override val supportsLatest: Boolean = true
            override fun fetchPopularManga(page: Int): Observable<MangasPage> =
                throw NoSuchMethodError("missing shim method")
            override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
                when (query) {
                    "cf_direct" -> Observable.error(
                        eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException(
                            url = "https://cf.example.invalid/search?q=test",
                            httpCode = 403,
                            serverHeader = "cloudflare",
                            cfMitigatedHeader = "challenge",
                            hadRequestCookies = true
                        )
                    )
                    "cf_wrapped" -> Observable.error(
                        RuntimeException(
                            "wrapped failure",
                            eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException(
                                url = "https://cf.example.invalid/wrapped",
                                httpCode = 503,
                                serverHeader = "cloudflare-nginx",
                                cfMitigatedHeader = "challenge",
                                hadRequestCookies = false
                            )
                        )
                    )
                    "plain_503" -> Observable.error(HttpException(503))
                    else -> Observable.error(HttpException(403))
                }
            override fun fetchLatestUpdates(page: Int): Observable<MangasPage> = Observable.empty()
            override fun getFilterList(): FilterList = FilterList()
        }

        val adapter = ExtensionConnectorAdapter(
            pkgName = "eu.kanade.tachiyomi.extension.en.crashing",
            catalogueSource = crashingSource,
            dispatchers = dispatchers,
            defaultTimeoutMillis = 500L,
            maxConsecutiveFailures = 3,
            onAutoDisable = { pkg, _ -> disabledPkg = pkg }
        )
        val cfg = SourceConfiguration(sourceId = adapter.metadata.sourceId, timeoutMillis = 500L)

        // Direct CloudflareChallengeException maps to AccessBlocked with challengeUrl & browser guidance
        val cfDirect = adapter.searchManga(SourceSearchQuery("cf_direct", 1), cfg)
        assertTrue(cfDirect is AppResult.Error)
        val cfDirectErr = (cfDirect as AppResult.Error).sourceErrorOrNull()
        assertTrue(cfDirectErr is SourceError.AccessBlocked)
        assertEquals("https://cf.example.invalid/search?q=test", (cfDirectErr as SourceError.AccessBlocked).challengeUrl)
        assertTrue(cfDirect.message.contains("browser internal", ignoreCase = true))
        assertTrue(cfDirect.message.contains("Cookie: terpasang"))

        // Wrapped CloudflareChallengeException (inside RuntimeException) also maps to AccessBlocked and does NOT auto-disable
        val cfWrapped = adapter.searchManga(SourceSearchQuery("cf_wrapped", 1), cfg)
        assertTrue(cfWrapped is AppResult.Error)
        val cfWrappedErr = (cfWrapped as AppResult.Error).sourceErrorOrNull()
        assertTrue(cfWrappedErr is SourceError.AccessBlocked)
        assertEquals("https://cf.example.invalid/wrapped", (cfWrappedErr as SourceError.AccessBlocked).challengeUrl)
        assertTrue(cfWrapped.message.contains("Cookie: belum ada"))
        assertNull(disabledPkg)

        // Ordinary HTTP 403 and 503 without CloudflareChallengeException map to HttpStatusError, NOT AccessBlocked
        val plain403 = adapter.searchManga(SourceSearchQuery("plain_403", 1), cfg)
        assertTrue(plain403 is AppResult.Error)
        val plain403Err = (plain403 as AppResult.Error).sourceErrorOrNull()
        assertTrue(plain403Err is SourceError.HttpStatusError)
        assertEquals(403, (plain403Err as SourceError.HttpStatusError).code)

        val plain503 = adapter.searchManga(SourceSearchQuery("plain_503", 1), cfg)
        assertTrue(plain503 is AppResult.Error)
        val plain503Err = (plain503 as AppResult.Error).sourceErrorOrNull()
        assertTrue(plain503Err is SourceError.HttpStatusError)
        assertEquals(503, (plain503Err as SourceError.HttpStatusError).code)

        // 3 consecutive NoSuchMethodError calls do NOT crash and trigger auto-disable
        repeat(3) {
            val err = adapter.searchManga(SourceSearchQuery("", 1), cfg)
            assertTrue(err is AppResult.Error)
        }
        assertEquals("eu.kanade.tachiyomi.extension.en.crashing", disabledPkg)

        // Timeout test
        val slowSource = object : CatalogueSource {
            override val id: Long = 9002L
            override val name: String = "SlowExt"
            override val lang: String = "en"
            override val supportsLatest: Boolean = false
            override fun fetchPopularManga(page: Int): Observable<MangasPage> = Observable.empty()
            override suspend fun getPopularManga(page: Int): MangasPage {
                delay(5_000L)
                return MangasPage(emptyList(), false)
            }
            override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> = Observable.empty()
            override fun fetchLatestUpdates(page: Int): Observable<MangasPage> = Observable.empty()
            override fun getFilterList(): FilterList = FilterList()
        }
        val slowAdapter = ExtensionConnectorAdapter(
            pkgName = "eu.kanade.tachiyomi.extension.en.slow",
            catalogueSource = slowSource,
            dispatchers = dispatchers,
            defaultTimeoutMillis = 100L
        )
        val timeoutRes = slowAdapter.searchManga(
            SourceSearchQuery("", 1),
            SourceConfiguration(sourceId = slowAdapter.metadata.sourceId, timeoutMillis = 100L)
        )
        assertTrue(timeoutRes is AppResult.Error)
        assertTrue((timeoutRes as AppResult.Error).sourceErrorOrNull() is SourceError.Timeout)
    }

    // -------------------------------------------------------------------------
    // 4. ExtensionRepoRepository & ExtensionApkInstaller
    // -------------------------------------------------------------------------

    @Test
    fun `ExtensionRepoRepository starts empty, enforces HTTPS, parses tolerant index json, and detects updates`() = runTest {
        val repoFile = File(tempFolder.root, "extension_repos.json")
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val body = if (url.endsWith("/repo.json")) {
                    """{"meta":{"name":"My Custom Repo","website":"https://repo.example.org","signingKeyFingerprint":"deadbeef"}}"""
                } else {
                    """[
                      {
                        "name": "Tachiyomi: Alpha",
                        "pkg": "eu.kanade.tachiyomi.extension.en.alpha",
                        "apk": "tachiyomi-en.alpha-v1.4.2.apk",
                        "lang": "en",
                        "code": 20,
                        "version": "1.4.2",
                        "nsfw": 1,
                        "sources": [
                          {"name": "Alpha", "lang": "en", "id": 123456, "baseUrl": "https://alpha.invalid"},
                          {"name": "Alpha 2", "lang": "id", "id": "789012", "baseUrl": "https://alpha2.invalid"}
                        ]
                      }
                    ]"""
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val repo = ExtensionRepoRepository(repoFile, mockClient, dispatchers)

        // Default list is strictly empty
        assertTrue(repo.loadRepos().isEmpty())

        // Rejects non-HTTPS
        assertTrue(repo.addRepo("http://insecure.example.org/index.min.json") is AppResult.Error)

        // Accepts HTTPS index.min.json and normalizes baseUrl
        val added = repo.addRepo("https://repo.example.org/extensions/index.min.json")
        assertTrue(added is AppResult.Success)
        assertEquals("https://repo.example.org/extensions", (added as AppResult.Success).data.baseUrl)
        assertEquals("My Custom Repo", added.data.name)
        assertEquals("deadbeef", added.data.signingKeyFingerprint)

        // Fetch & parse tolerant index.min.json
        val avail = repo.fetchAllAvailableExtensions()
        assertTrue(avail is AppResult.Success)
        val ext = (avail as AppResult.Success).data.single()
        assertEquals("Alpha", ext.name)
        assertTrue(ext.isNsfw)
        assertEquals("https://repo.example.org/extensions/apk/tachiyomi-en.alpha-v1.4.2.apk", ext.apkUrl)
        assertEquals("https://repo.example.org/extensions/icon/eu.kanade.tachiyomi.extension.en.alpha.png", ext.iconUrl)
        assertEquals(listOf("123456", "789012"), ext.sources.map { it.id })

        // Update detection compares versionCode
        val installedOld = InstalledExtension(
            pkgName = ext.pkgName,
            name = ext.name,
            lang = "en",
            versionName = "1.4.1",
            versionCode = 19L,
            libVersion = 1.4,
            isNsfw = true,
            signatureHash = "abc",
            trustState = ExtensionTrustState.TRUSTED
        )
        val withUpdate = ExtensionRepoRepository.attachUpdateMetadata(listOf(installedOld), listOf(ext)).single()
        assertTrue(withUpdate.hasUpdate)
        assertEquals(20L, withUpdate.availableUpdate?.versionCode)
    }

    @Test
    fun `ExtensionApkInstaller rejects APK exceeding 32 MiB size cap`() {
        val oversizedClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val fakeBody = object : okhttp3.ResponseBody() {
                    override fun contentType() = "application/vnd.android.package-archive".toMediaType()
                    override fun contentLength() = ExtensionApkInstaller.MAX_APK_SIZE_BYTES + 1024L
                    override fun source() = okio.Buffer()
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(fakeBody)
                    .build()
            }
            .build()

        val installer = ExtensionApkInstaller(
            context = app,
            httpClient = oversizedClient,
            dispatchers = dispatchers,
            apkCacheDirOverride = tempFolder.root
        )
        val target = File(tempFolder.root, "oversized.apk")
        val res = installer.downloadApkBounded("https://repo.example.org/apk/big.apk", target)
        assertTrue(res is AppResult.Error)
        assertTrue((res as AppResult.Error).message.contains("32 MiB"))
    }

    // -------------------------------------------------------------------------
    // 5. TachiyomiX 1.6 support (manifest metadata, suspend API, JSON & Protobuf index)
    // -------------------------------------------------------------------------

    @Test
    fun `ExtensionLoader accepts tachiyomix 1_6 manifest metadata and version 1_6_16`() {
        val loader = ExtensionLoader(
            context = app,
            trustStore = trustStore,
            dispatchers = dispatchers,
            classLoaderFactory = { _, _, parent -> parent }
        )
        val pkgInfo = buildFakeExtensionPackageInfo(
            pkgName = "eu.kanade.tachiyomi.extension.id.modern",
            versionName = "1.6.16",
            sourceClass = FakeFactoryExtension::class.java.name
        ).apply {
            applicationInfo!!.metaData!!.apply {
                putString(ExtensionLoader.METADATA_TACHIYOMIX_NAME, "Modern ID Source")
                putFloat(ExtensionLoader.METADATA_TACHIYOMIX_EXTENSION_LIB, 1.6f)
                putInt(ExtensionLoader.METADATA_TACHIYOMIX_CONTENT_WARNING, 2)
            }
        }

        val untrusted = loader.loadExtensionPackage(pkgInfo, safeMode = false)
        assertEquals(ExtensionTrustState.UNTRUSTED, untrusted.extension.trustState)
        assertEquals("Modern ID Source", untrusted.extension.name)
        assertEquals(1.6, untrusted.extension.libVersion, 0.01)
        assertTrue(untrusted.extension.isNsfw)
        assertNull(untrusted.extension.incompatibilityReason)

        trustStore.trust(pkgInfo.packageName, untrusted.extension.signatureHash)
        val trusted = loader.loadExtensionPackage(pkgInfo, safeMode = false)
        assertEquals(ExtensionTrustState.TRUSTED, trusted.extension.trustState)
        assertEquals(1, trusted.loadedSources.size)
    }

    @Test
    fun `ExtensionConnectorAdapter supports pure tachiyomix 1_6 suspend HttpSource with getMangaUpdate and memo`() = runTest {
        val modernSource = object : HttpSource() {
            override val name = "Modern16"
            override val baseUrl = "https://modern16.invalid"
            override val lang = "id"
            override val supportsLatest = true

            override suspend fun getPopularManga(page: Int): MangasPage = MangasPage(
                mangas = listOf(
                    SManga.create().apply {
                        url = "/series/1"
                        title = "Modern Title"
                        memo = kotlinx.serialization.json.JsonObject(
                            mapOf("custom.key" to kotlinx.serialization.json.JsonPrimitive("val"))
                        )
                    }
                ),
                hasNextPage = false
            )

            override suspend fun getMangaUpdate(
                manga: SManga,
                chapters: List<SChapter>,
                fetchDetails: Boolean,
                fetchChapters: Boolean
            ): eu.kanade.tachiyomi.source.model.SMangaUpdate {
                val updatedManga = SManga.create().apply {
                    url = manga.url
                    title = "Modern Full Details"
                    author = "Author 16"
                    status = SManga.ONGOING
                }
                val updatedChapters = listOf(
                    SChapter.create().apply {
                        url = "/ch/1"
                        name = "Chapter 1"
                        chapter_number = 1f
                        memo = kotlinx.serialization.json.JsonObject(emptyMap())
                    }
                )
                return eu.kanade.tachiyomi.source.model.SMangaUpdate(
                    manga = if (fetchDetails) updatedManga else manga,
                    chapters = if (fetchChapters) updatedChapters else chapters
                )
            }

            override suspend fun getPageList(chapter: SChapter): List<Page> = listOf(
                Page(0, "", "https://cdn.modern16.invalid/1.webp")
            )
        }

        assertEquals("https://modern16.invalid", modernSource.getHomeUrl())

        val adapter = ExtensionConnectorAdapter(
            pkgName = "eu.kanade.tachiyomi.extension.id.modern16",
            catalogueSource = modernSource,
            dispatchers = dispatchers
        )
        val cfg = SourceConfiguration(sourceId = adapter.metadata.sourceId)

        val popular = adapter.searchManga(SourceSearchQuery(query = "", page = 1), cfg)
        assertTrue(popular is AppResult.Success)
        assertEquals("Modern Title", (popular as AppResult.Success).data.items.single().title)

        val details = adapter.getMangaDetails("/series/1", cfg)
        assertTrue(details is AppResult.Success)
        assertEquals("Modern Full Details", (details as AppResult.Success).data.title)
        assertEquals("Author 16", details.data.author)

        val chapters = adapter.getChapterList("/series/1", cfg)
        assertTrue(chapters is AppResult.Success)
        assertEquals(1, (chapters as AppResult.Success).data.size)
        assertEquals("Chapter 1", chapters.data.single().title)

        val pages = adapter.getPageList("/ch/1", cfg)
        assertTrue(pages is AppResult.Success)
        assertEquals("https://cdn.modern16.invalid/1.webp", (pages as AppResult.Success).data.single().imageUrlOrUri)
    }

    @Test
    fun `ExtensionRepoRepository parses TachiyomiX JSON object and Protobuf index formats`() {
        assertEquals(
            "https://store.example.org/repo",
            ExtensionRepoRepository.normalizeRepoBaseUrl("https://store.example.org/repo/index.pb")
        )
        assertEquals(
            "https://store.example.org/repo",
            ExtensionRepoRepository.normalizeRepoBaseUrl("https://store.example.org/repo/index.pb.gz")
        )

        val tachiyomixJson = """
            {
              "name": "Example Store",
              "badgeLabel": "EX",
              "signingKey": "abcdef1234",
              "extensionList": {
                "extensions": [
                  {
                    "name": "Sample Modern",
                    "packageName": "eu.kanade.tachiyomi.extension.id.samplemodern",
                    "resources": {
                      "apkUrl": "https://cdn.example.org/releases/samplemodern-v1.6.5.apk",
                      "iconUrl": "https://cdn.example.org/icons/samplemodern.png"
                    },
                    "extensionLib": "1.6",
                    "versionCode": 42,
                    "versionName": "1.6.5",
                    "contentWarning": "CONTENT_WARNING_SAFE",
                    "sources": [
                      {
                        "id": 9991,
                        "name": "Sample Modern",
                        "language": "id",
                        "homeUrl": "https://samplemodern.invalid"
                      }
                    ]
                  },
                  {
                    "name": "Adult Ext",
                    "packageName": "eu.kanade.tachiyomi.extension.en.adult",
                    "resources": {
                      "apkUrl": "https://cdn.example.org/releases/adult-v1.6.1.apk",
                      "iconUrl": "https://cdn.example.org/icons/adult.png"
                    },
                    "extensionLib": "1.6",
                    "versionCode": 10,
                    "versionName": "1.6.1",
                    "contentWarning": "CONTENT_WARNING_NSFW",
                    "sources": []
                  }
                ]
              }
            }
        """.trimIndent()

        val parsedJson = ExtensionRepoRepository.parseIndexJson(tachiyomixJson, "https://store.example.org/repo")
        assertEquals(2, parsedJson.size)
        val first = parsedJson[0]
        assertEquals("eu.kanade.tachiyomi.extension.id.samplemodern", first.pkgName)
        assertEquals("Sample Modern", first.name)
        assertEquals("id", first.lang)
        assertEquals(42L, first.versionCode)
        assertEquals("1.6.5", first.versionName)
        assertEquals("https://cdn.example.org/releases/samplemodern-v1.6.5.apk", first.apkUrl)
        assertEquals("https://cdn.example.org/icons/samplemodern.png", first.iconUrl)
        assertFalse(first.isNsfw)
        assertEquals(1, first.sources.size)
        assertEquals("https://samplemodern.invalid", first.sources.single().baseUrl)

        val second = parsedJson[1]
        assertTrue(second.isNsfw)
        assertEquals("en", second.lang)

        // Build minimal Protobuf binary for Index { extensionList (101) { extensions (1) { ... } } }
        fun encodeVarint(value: Long): ByteArray {
            val out = mutableListOf<Byte>()
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.add(v.toByte())
                    break
                }
                out.add(((v and 0x7FL) or 0x80L).toByte())
                v = v ushr 7
            }
            return out.toByteArray()
        }
        fun fieldLen(fieldNum: Int, payload: ByteArray): ByteArray =
            encodeVarint(((fieldNum shl 3) or 2).toLong()) + encodeVarint(payload.size.toLong()) + payload
        fun fieldStr(fieldNum: Int, s: String): ByteArray = fieldLen(fieldNum, s.toByteArray(Charsets.UTF_8))
        fun fieldVarint(fieldNum: Int, v: Long): ByteArray =
            encodeVarint(((fieldNum shl 3) or 0).toLong()) + encodeVarint(v)

        val resourcesMsg = fieldStr(1, "https://cdn.example.org/proto.apk") +
            fieldStr(2, "https://cdn.example.org/proto.png")
        val sourceMsg = fieldVarint(1, 12345L) + fieldStr(2, "Proto Src") +
            fieldStr(3, "id") + fieldStr(4, "https://proto.invalid")
        val extMsg = fieldStr(1, "Proto Ext") +
            fieldStr(2, "eu.kanade.tachiyomi.extension.id.proto") +
            fieldLen(3, resourcesMsg) +
            fieldStr(4, "1.6") +
            fieldVarint(5, 77L) +
            fieldStr(6, "1.6.7") +
            fieldVarint(7, 1L) +
            fieldLen(8, sourceMsg)
        val extListMsg = fieldLen(1, extMsg)
        val indexMsg = fieldStr(1, "Proto Store") + fieldLen(101, extListMsg)

        val parsedProto = ExtensionRepoRepository.parseIndexBytes(indexMsg, "https://store.example.org/repo")
        assertEquals(1, parsedProto.extensions.size)
        val protoExt = parsedProto.extensions.single()
        assertEquals("eu.kanade.tachiyomi.extension.id.proto", protoExt.pkgName)
        assertEquals("Proto Ext", protoExt.name)
        assertEquals("id", protoExt.lang)
        assertEquals(77L, protoExt.versionCode)
        assertEquals("1.6.7", protoExt.versionName)
        assertEquals("https://cdn.example.org/proto.apk", protoExt.apkUrl)
        assertFalse(protoExt.isNsfw)
    }

    @Test
    fun `NetworkHelper default client satisfies Keiyoushi KeiSource interceptor invariants`() {
        val helper = eu.kanade.tachiyomi.network.NetworkHelper(app)
        val interceptors = helper.client.interceptors
        val networkInterceptors = helper.client.networkInterceptors
        assertTrue(interceptors.size >= 3)
        assertTrue(interceptors[0] is eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor)
        assertEquals("UncaughtExceptionInterceptor", interceptors[0]::class.java.simpleName)
        assertTrue(interceptors[1] is eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor)
        assertEquals("UserAgentInterceptor", interceptors[1]::class.java.simpleName)
        assertTrue(interceptors.any { it.javaClass.simpleName == "CloudflareInterceptor" })
        assertTrue(networkInterceptors.none { it.javaClass.simpleName == "IgnoreGzipInterceptor" })
        assertTrue(networkInterceptors.none { it is okhttp3.brotli.BrotliInterceptor })
    }

    @Test
    fun `NetworkHelper records ChallengeDiagnostic on 403 cf-mitigated and clears on 200 OK`() {
        val helper = eu.kanade.tachiyomi.network.NetworkHelper(app)
        var statusCode = 403
        val testClient = helper.client.newBuilder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCode)
                    .message(if (statusCode == 200) "OK" else "Forbidden")
                    .header("Server", "cloudflare")
                    .apply {
                        if (statusCode == 403) header("cf-mitigated", "challenge")
                    }
                    .body("".toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        var thrown: eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException? = null
        try {
            testClient.newCall(GET("https://challenge.example.invalid/catalog?page=1")).execute().close()
        } catch (e: eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertEquals("https://challenge.example.invalid/catalog?page=1", thrown!!.url)
        assertEquals(403, thrown.httpCode)
        assertEquals("cloudflare", thrown.serverHeader)
        assertEquals("challenge", thrown.cfMitigatedHeader)

        val diag = helper.getLastChallengeForHost("challenge.example.invalid")
        assertNotNull(diag)
        assertEquals("https://challenge.example.invalid/catalog?page=1", diag!!.url)
        assertEquals(403, diag.httpCode)
        assertEquals("cloudflare", diag.serverHeader)
        assertEquals("challenge", diag.cfMitigatedHeader)
        assertTrue(diag.isConfirmedCloudflareChallenge)

        statusCode = 200
        testClient.newCall(GET("https://challenge.example.invalid/catalog?page=1")).execute().close()
        assertNull(helper.getLastChallengeForHost("challenge.example.invalid"))
    }

    @Test
    fun `CloudflareChallengeInterceptor detects cloudflare and cloudflare-nginx challenges, closes body, never replays GET or POST, and never leaks cookie values`() {
        val helper = eu.kanade.tachiyomi.network.NetworkHelper(app)
        val secretCookieValue = "cf_clearance_secret_token_987654"
        val callCount = AtomicInteger(0)
        val closedBodies = AtomicInteger(0)
        var serverHeader = "cloudflare"
        var responseCode = 403

        val testClient = helper.client.newBuilder()
            .addInterceptor { chain ->
                callCount.incrementAndGet()
                val trackedBody = object : okhttp3.ResponseBody() {
                    override fun contentType() = "text/html".toMediaType()
                    override fun contentLength() = 0L
                    override fun source() = okio.Buffer()
                    override fun close() {
                        closedBodies.incrementAndGet()
                        super.close()
                    }
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(responseCode)
                    .message("Forbidden")
                    .header("Server", serverHeader)
                    .header("cf-mitigated", "challenge")
                    .body(trackedBody)
                    .build()
            }
            .build()

        // 1. GET without cookies -> throws CloudflareChallengeException, closes body, no replay
        val exNoCookie = runCatching {
            testClient.newCall(GET("https://cf-test.example.invalid/list")).execute()
        }.exceptionOrNull() as? eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException
        assertNotNull(exNoCookie)
        assertFalse(exNoCookie!!.hadRequestCookies)
        assertEquals(1, callCount.get())
        assertEquals(1, closedBodies.get())
        assertTrue(exNoCookie.message.orEmpty().contains("Cookie: belum ada"))

        // 2. GET with secret cookie -> records hadRequestCookies=true, NEVER leaks cookie value
        val cookieReq = Request.Builder()
            .url("https://cf-test.example.invalid/list")
            .header("Cookie", "cf_clearance=$secretCookieValue")
            .build()
        val exWithCookie = runCatching {
            testClient.newCall(cookieReq).execute()
        }.exceptionOrNull() as? eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException
        assertNotNull(exWithCookie)
        assertTrue(exWithCookie!!.hadRequestCookies)
        assertEquals(2, callCount.get())
        assertEquals(2, closedBodies.get())
        assertTrue(exWithCookie.message.orEmpty().contains("Cookie: terpasang"))
        assertFalse(exWithCookie.message.orEmpty().contains(secretCookieValue))

        // 3. POST with Server: cloudflare-nginx & HTTP 503 -> throws, closes body, strictly 1 call (never replays POST)
        serverHeader = "cloudflare-nginx"
        responseCode = 503
        val postReq = Request.Builder()
            .url("https://cf-test.example.invalid/submit")
            .post(
                with(okhttp3.RequestBody.Companion) {
                    "payload=1".toRequestBody("application/x-www-form-urlencoded".toMediaType())
                }
            )
            .build()
        val exPost = runCatching {
            testClient.newCall(postReq).execute()
        }.exceptionOrNull() as? eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException
        assertNotNull(exPost)
        assertEquals(503, exPost!!.httpCode)
        assertEquals("cloudflare-nginx", exPost.serverHeader)
        assertEquals(3, callCount.get())
        assertEquals(3, closedBodies.get())
    }

    @Test
    fun `CloudflareChallengeInterceptor passes through ordinary 403 and 503 responses without confirmed challenge headers`() {
        val helper = eu.kanade.tachiyomi.network.NetworkHelper(app)
        data class Case(val code: Int, val server: String?, val cfMitigated: String?)
        val cases = listOf(
            Case(403, "cloudflare", null),           // Cloudflare 403 without cf-mitigated: challenge
            Case(403, "nginx", "challenge"),         // Non-Cloudflare server
            Case(503, "cloudflare", null),           // Cloudflare 503 without cf-mitigated: challenge
            Case(403, "nginx", null),                // Ordinary 403
            Case(503, "apache", null)                // Ordinary 503
        )

        cases.forEachIndexed { idx, c ->
            val testClient = helper.client.newBuilder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(c.code)
                        .message("Error")
                        .apply {
                            c.server?.let { header("Server", it) }
                            c.cfMitigated?.let { header("cf-mitigated", it) }
                        }
                        .body("plain error".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
                .build()

            val resp = testClient.newCall(GET("https://ordinary-$idx.example.invalid/page")).execute()
            assertEquals(c.code, resp.code)
            resp.close()
        }
    }

    @Test
    fun `Stale ChallengeDiagnostic does not cause subsequent ordinary HttpException 403 to be classified as AccessBlocked`() = runTest {
        val helper = eu.kanade.tachiyomi.network.NetworkHelper(app)
        val challengeClient = helper.client.newBuilder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .header("Server", "cloudflare")
                    .header("cf-mitigated", "challenge")
                    .body("".toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        // Populate a recent ChallengeDiagnostic for host
        runCatching {
            challengeClient.newCall(GET("https://stale.example.invalid/popular")).execute().close()
        }
        assertNotNull(helper.getLastChallengeForHost("stale.example.invalid"))

        // Now an extension throws an ordinary HttpException(403) without CloudflareChallengeException
        val ordinary403Source = object : CatalogueSource {
            override val id: Long = 9099L
            override val name: String = "StaleTestExt"
            override val lang: String = "en"
            override val supportsLatest: Boolean = false
            override fun fetchPopularManga(page: Int): Observable<MangasPage> =
                Observable.error(HttpException(403))
            override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
                Observable.error(HttpException(403))
            override fun fetchLatestUpdates(page: Int): Observable<MangasPage> = Observable.empty()
            override fun getFilterList(): FilterList = FilterList()
        }
        val adapter = ExtensionConnectorAdapter(
            pkgName = "eu.kanade.tachiyomi.extension.en.staletest",
            catalogueSource = ordinary403Source,
            dispatchers = dispatchers
        )
        val res = adapter.searchManga(
            SourceSearchQuery("", 1),
            SourceConfiguration(sourceId = adapter.metadata.sourceId)
        )
        assertTrue(res is AppResult.Error)
        val err = (res as AppResult.Error).sourceErrorOrNull()
        assertTrue("Expected HttpStatusError, got $err", err is SourceError.HttpStatusError)
        assertEquals(403, (err as SourceError.HttpStatusError).code)
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun buildFakeExtensionPackageInfo(
        pkgName: String,
        versionName: String,
        sourceClass: String
    ): PackageInfo {
        val pkgInfo = PackageInfo()
        pkgInfo.packageName = pkgName
        pkgInfo.versionName = versionName
        pkgInfo.versionCode = 10
        pkgInfo.reqFeatures = arrayOf(FeatureInfo().apply { name = ExtensionLoader.EXTENSION_FEATURE })
        pkgInfo.applicationInfo = ApplicationInfo().apply {
            packageName = pkgName
            sourceDir = "/fake/path/ext.apk"
            nativeLibraryDir = "/fake/lib"
            metaData = Bundle().apply {
                putString(ExtensionLoader.METADATA_SOURCE_CLASS, sourceClass)
                putInt(ExtensionLoader.METADATA_NSFW, 0)
            }
        }
        pkgInfo.signatures = arrayOf(Signature(byteArrayOf(10, 20, 30, 40)))
        return pkgInfo
    }

    class FakeFactoryExtension : SourceFactory {
        override fun createSources(): List<Source> = listOf(
            object : CatalogueSource {
                override val id: Long = 777L
                override val name: String = "FakeFactorySrc"
                override val lang: String = "en"
                override val supportsLatest: Boolean = false
                override fun fetchPopularManga(page: Int): Observable<MangasPage> = Observable.empty()
                override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> = Observable.empty()
                override fun fetchLatestUpdates(page: Int): Observable<MangasPage> = Observable.empty()
                override fun getFilterList(): FilterList = FilterList()
            }
        )
    }
}
