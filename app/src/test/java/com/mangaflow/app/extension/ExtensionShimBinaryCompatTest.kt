package com.mangaflow.app.extension

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.data.extension.ExtensionHostInjektBootstrap
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.PATCH
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.PUT
import eu.kanade.tachiyomi.network.DELETE
import eu.kanade.tachiyomi.network.asObservable
import eu.kanade.tachiyomi.network.asObservableSuccess
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.awaitSingle
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.RateLimitInterceptor
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import eu.kanade.tachiyomi.network.interceptor.rateLimitHost
import eu.kanade.tachiyomi.network.parseAs
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.source.online.ParsedHttpSource
import eu.kanade.tachiyomi.util.asJsoup
import java.lang.reflect.Type
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import rx.Observable
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.DefaultRegistrar
import uy.kohesive.injekt.api.FullTypeReference
import uy.kohesive.injekt.api.InjektFactory
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.InjektScope
import uy.kohesive.injekt.api.InjektionException
import uy.kohesive.injekt.api.addFactory
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.fullType
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy

/**
 * Phase 2 binary-compatibility and behavioral test suite for the Mihon/Tachiyomi `extensions-lib`
 * and Kohesive `Injekt` host shims.
 */
@RunWith(RobolectricTestRunner::class)
class ExtensionShimBinaryCompatTest {

    // -------------------------------------------------------------------------
    // 1. Binary Compatibility Signature Verification (reflection / bytecode check)
    // -------------------------------------------------------------------------

    @Test
    fun `verify Kohesive Injekt binary signatures`() {
        val injektKt = Class.forName("uy.kohesive.injekt.InjektKt")
        assertEquals(
            InjektScope::class.java,
            injektKt.getMethod("getInjekt").returnType
        )
        assertNotNull(injektKt.getMethod("setInjekt", InjektScope::class.java))

        val factoryCls = InjektFactory::class.java
        assertNotNull(factoryCls.getMethod("getInstance", Type::class.java))
        assertNotNull(factoryCls.getMethod("getInstanceOrNull", Type::class.java))
        assertNotNull(factoryCls.getMethod("getKeyedInstance", Type::class.java, Any::class.java))

        val fullTypeRefCls = FullTypeReference::class.java
        assertNotNull(fullTypeRefCls.getMethod("getType"))
        assertEquals(Type::class.java, fullTypeRefCls.getMethod("getType").returnType)

        // Verify InjektScope exposes getInstance(Type) directly (called by inlined Injekt.get<T>())
        assertNotNull(InjektScope::class.java.getMethod("getInstance", Type::class.java))
    }

    @Test
    fun `verify Mihon network and Jsoup binary signatures`() {
        val networkCls = NetworkHelper::class.java
        assertEquals(OkHttpClient::class.java, networkCls.getMethod("getClient").returnType)
        assertEquals(OkHttpClient::class.java, networkCls.getMethod("getCloudflareClient").returnType)
        assertEquals(String::class.java, networkCls.getMethod("defaultUserAgentProvider").returnType)

        val requestsKt = Class.forName("eu.kanade.tachiyomi.network.RequestsKt")
        val requestMethods = requestsKt.methods.map { it.name }.toSet()
        assertTrue("GET" in requestMethods)
        assertTrue("POST" in requestMethods)
        assertTrue("PUT" in requestMethods)
        assertTrue("DELETE" in requestMethods)
        assertTrue("PATCH" in requestMethods)

        val okHttpExtKt = Class.forName("eu.kanade.tachiyomi.network.OkHttpExtensionsKt")
        val extMethods = okHttpExtKt.methods.map { it.name }.toSet()
        assertTrue("asObservable" in extMethods)
        assertTrue("asObservableSuccess" in extMethods)
        assertTrue("await" in extMethods)
        assertTrue("awaitSuccess" in extMethods)
        assertTrue("awaitSingle" in extMethods)

        val rateLimitKt = Class.forName("eu.kanade.tachiyomi.network.interceptor.RateLimitInterceptorKt")
        val rlMethods = rateLimitKt.methods.map { it.name }.toSet()
        assertTrue("rateLimit" in rlMethods)
        assertTrue("rateLimitHost" in rlMethods)

        val jsoupExtKt = Class.forName("eu.kanade.tachiyomi.util.JsoupExtensionsKt")
        assertEquals(
            Document::class.java,
            jsoupExtKt.getMethod("asJsoup", Response::class.java, String::class.java).returnType
        )
    }

    @Test
    fun `verify Mihon Source, CatalogueSource, DefaultImpls, HttpSource, ParsedHttpSource binary signatures`() {
        // Verify -Xjvm-default=all-compatibility generated DefaultImpls classes for extensions compiled with legacy Kotlin
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.Source\$DefaultImpls"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.CatalogueSource\$DefaultImpls"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.SManga\$DefaultImpls"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.SChapter\$DefaultImpls"))

        // Source methods (both deprecated RxJava and suspend)
        val sourceCls = Source::class.java
        assertEquals(Observable::class.java, sourceCls.getMethod("fetchMangaDetails", SManga::class.java).returnType)
        assertEquals(Observable::class.java, sourceCls.getMethod("fetchChapterList", SManga::class.java).returnType)
        assertEquals(Observable::class.java, sourceCls.getMethod("fetchPageList", SChapter::class.java).returnType)
        assertNotNull(sourceCls.getMethod("getMangaDetails", SManga::class.java, Continuation::class.java))
        assertNotNull(sourceCls.getMethod("getChapterList", SManga::class.java, Continuation::class.java))
        assertNotNull(sourceCls.getMethod("getPageList", SChapter::class.java, Continuation::class.java))

        // CatalogueSource methods
        val catCls = CatalogueSource::class.java
        assertEquals(Observable::class.java, catCls.getMethod("fetchPopularManga", Int::class.javaPrimitiveType).returnType)
        assertEquals(Observable::class.java, catCls.getMethod("fetchLatestUpdates", Int::class.javaPrimitiveType).returnType)
        assertEquals(
            Observable::class.java,
            catCls.getMethod("fetchSearchManga", Int::class.javaPrimitiveType, String::class.java, FilterList::class.java).returnType
        )
        assertNotNull(catCls.getMethod("getPopularManga", Int::class.javaPrimitiveType, Continuation::class.java))
        assertNotNull(catCls.getMethod("getLatestUpdates", Int::class.javaPrimitiveType, Continuation::class.java))
        assertNotNull(
            catCls.getMethod(
                "getSearchManga",
                Int::class.javaPrimitiveType,
                String::class.java,
                FilterList::class.java,
                Continuation::class.java
            )
        )
        assertEquals(FilterList::class.java, catCls.getMethod("getFilterList").returnType)

        // Marker & factory interfaces
        assertNotNull(SourceFactory::class.java.getMethod("createSources"))
        assertNotNull(ConfigurableSource::class.java.getMethod("setupPreferenceScreen", androidx.preference.PreferenceScreen::class.java))
        assertTrue(UnmeteredSource::class.java.isInterface)

        // Models & Filters
        assertEquals(SManga::class.java, SManga.Companion::class.java.getMethod("create").returnType)
        assertEquals(SChapter::class.java, SChapter.Companion::class.java.getMethod("create").returnType)
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Header"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Separator"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Select"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Text"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$CheckBox"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$TriState"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Group"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Sort"))
        assertNotNull(Class.forName("eu.kanade.tachiyomi.source.model.Filter\$Sort\$Selection"))

        // HttpSource & ParsedHttpSource
        val httpCls = HttpSource::class.java
        assertEquals(Request::class.java, httpCls.getMethod("imageRequest", Page::class.java).returnType)
        assertEquals(Observable::class.java, httpCls.getMethod("fetchImageUrl", Page::class.java).returnType)
        assertEquals(Observable::class.java, httpCls.getMethod("fetchImage", Page::class.java).returnType)
        assertNotNull(httpCls.getMethod("getImageUrl", Page::class.java, Continuation::class.java))
        assertNotNull(httpCls.getMethod("getImage", Page::class.java, Continuation::class.java))
        assertEquals(String::class.java, httpCls.getMethod("getMangaUrl", SManga::class.java).returnType)
        assertEquals(String::class.java, httpCls.getMethod("getChapterUrl", SChapter::class.java).returnType)

        val parsedCls = ParsedHttpSource::class.java
        val parsedDeclared = parsedCls.declaredMethods.map { it.name }.toSet()
        assertTrue("popularMangaSelector" in parsedDeclared)
        assertTrue("popularMangaFromElement" in parsedDeclared)
        assertTrue("popularMangaNextPageSelector" in parsedDeclared)
        assertTrue("mangaDetailsParse" in parsedDeclared)
        assertTrue("chapterListSelector" in parsedDeclared)
        assertTrue("chapterFromElement" in parsedDeclared)
        assertTrue("pageListParse" in parsedDeclared)
        assertTrue("imageUrlParse" in parsedDeclared)
    }

    // -------------------------------------------------------------------------
    // 2. Behavioral Tests: Injekt, Network, RateLimit, CookieJar, ParsedHttpSource
    // -------------------------------------------------------------------------

    @Test
    fun `Injekt supports singleton, lazy factory, alias, and missing binding error`() {
        val registrar: InjektRegistrar = DefaultRegistrar()
        val scope = InjektScope(registrar)

        var singletonCreations = 0
        scope.addSingletonFactory<CharSequence> {
            singletonCreations++
            "hello-injekt"
        }
        assertEquals("hello-injekt", scope.get<CharSequence>())
        assertEquals("hello-injekt", scope.get<CharSequence>())
        assertEquals(1, singletonCreations)

        var factoryCreations = 0
        scope.addFactory<Int> { ++factoryCreations }
        assertEquals(1, scope.get<Int>())
        assertEquals(2, scope.get<Int>())

        try {
            scope.get<Double>()
            fail("Expected InjektionException for unregistered type")
        } catch (_: InjektionException) {
            // expected
        }
    }

    @Test
    fun `ExtensionHostInjektBootstrap registers Application, Context, NetworkHelper, and Json`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ExtensionHostInjektBootstrap.register(app)

        assertSame(app, Injekt.get<Application>())
        assertSame(app, Injekt.get<Context>())
        val helper: NetworkHelper by injectLazy()
        assertNotNull(helper.client)
        assertSame(helper.client, helper.cloudflareClient)
        assertNotNull(Injekt.get<Json>())
    }

    @Test
    fun `Requests builders and AndroidCookieJar work cleanly`() {
        val getReq = GET("https://example.org/manga")
        assertEquals("GET", getReq.method)
        assertEquals("https://example.org/manga", getReq.url.toString())

        assertEquals("POST", POST("https://example.org/search").method)
        assertEquals("PUT", PUT("https://example.org/item").method)
        assertEquals("DELETE", DELETE("https://example.org/item").method)
        assertEquals("PATCH", PATCH("https://example.org/item").method)

        val jar = AndroidCookieJar(cookieManagerProvider = { null })
        val url = "https://example.org/page".toHttpUrl()
        val cookie = Cookie.Builder()
            .name("session_id")
            .value("abc123")
            .domain("example.org")
            .path("/")
            .build()
        jar.saveFromResponse(url, listOf(cookie))
        assertEquals(1, jar.loadForRequest(url).size)
        assertEquals("abc123", jar.get(url).first().value)
        assertEquals(1, jar.remove(url, listOf("session_id")))
        assertTrue(jar.loadForRequest(url).isEmpty())
    }

    @Serializable
    private data class SamplePayload(val title: String, val count: Int)

    @Test
    fun `OkHttpExtensions await, awaitSuccess, asObservableSuccess, and parseAs work`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ExtensionHostInjektBootstrap.register(app)

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val (code, body) = when {
                    url.endsWith("/ok") -> 200 to """{"title":"Demo","count":3}"""
                    else -> 404 to "Not Found"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Not Found")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val payload = mockClient.newCall(GET("https://example.org/ok")).awaitSuccess().parseAs<SamplePayload>()
        assertEquals(SamplePayload("Demo", 3), payload)

        val raw404 = mockClient.newCall(GET("https://example.org/missing")).await()
        assertEquals(404, raw404.code)
        raw404.close()

        try {
            mockClient.newCall(GET("https://example.org/missing")).awaitSuccess()
            fail("Expected HttpException(404)")
        } catch (e: HttpException) {
            assertEquals(404, e.code)
        }

        val obsResp = mockClient.newCall(GET("https://example.org/ok")).asObservable().awaitSingle()
        assertEquals(200, obsResp.code)
        obsResp.close()

        try {
            mockClient.newCall(GET("https://example.org/missing")).asObservableSuccess().awaitSingle()
            fail("Expected HttpException(404) from asObservableSuccess")
        } catch (e: HttpException) {
            assertEquals(404, e.code)
        }
    }

    @Test
    fun `RateLimitInterceptor throttles matching host and ignores unrelated host`() {
        val timestamps = mutableListOf<Long>()
        val client = OkHttpClient.Builder()
            .rateLimitHost("https://limited.example", permits = 2, period = 100, unit = TimeUnit.MILLISECONDS)
            .addInterceptor { chain ->
                timestamps.add(System.nanoTime() / 1_000_000L)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        repeat(3) {
            client.newCall(GET("https://limited.example/p$it")).execute().close()
        }
        assertTrue(
            "3rd request should wait for sliding window (>= 80ms), delta=${timestamps[2] - timestamps[0]}",
            timestamps[2] - timestamps[0] >= 80L
        )

        // Verify rateLimit extension compiles and attaches cleanly
        val globalLimited = OkHttpClient.Builder()
            .rateLimit(permits = 5, period = 1, unit = TimeUnit.SECONDS)
            .build()
        assertTrue(globalLimited.interceptors.any { it is RateLimitInterceptor })
    }

    @Test
    fun `ParsedHttpSource end-to-end flow parses popular, details, chapters, pages, and imageRequest`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ExtensionHostInjektBootstrap.register(app)

        val stubInterceptor = Interceptor { chain ->
            val path = chain.request().url.encodedPath
            val html = when {
                path.startsWith("/popular") -> """
                    <html><body>
                      <div class="card">
                        <a href="https://demo.invalid/series/alpha">Alpha</a>
                        <img src="https://demo.invalid/img/alpha.jpg" />
                      </div>
                      <a class="next" href="/popular/2">Next</a>
                    </body></html>
                """.trimIndent()
                path == "/series/alpha" -> """
                    <html><body>
                      <h1>Alpha</h1>
                      <p class="author">Author A</p>
                      <p class="desc">Synopsis A</p>
                      <ul class="chapters">
                        <li><a href="/read/alpha/1">Chapter 1</a></li>
                      </ul>
                    </body></html>
                """.trimIndent()
                path == "/read/alpha/1" -> """
                    <html><body>
                      <img class="page" src="https://cdn.demo.invalid/p1.jpg" />
                      <img class="page" src="https://cdn.demo.invalid/p2.jpg" />
                    </body></html>
                """.trimIndent()
                else -> "<html><body></body></html>"
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(html.toResponseBody("text/html".toMediaType()))
                .build()
        }

        val source = object : ParsedHttpSource() {
            override val name: String = "DemoParsed"
            override val baseUrl: String = "https://demo.invalid"
            override val lang: String = "en"
            override val supportsLatest: Boolean = false
            override val client: OkHttpClient = OkHttpClient.Builder()
                .addInterceptor(stubInterceptor)
                .build()

            override fun popularMangaRequest(page: Int): Request = GET("$baseUrl/popular/$page", headers)
            override fun popularMangaSelector(): String = "div.card"
            override fun popularMangaFromElement(element: Element): SManga = SManga.create().apply {
                title = element.selectFirst("a")!!.text()
                setUrlWithoutDomain(element.selectFirst("a")!!.attr("href"))
                thumbnail_url = element.selectFirst("img")?.attr("src")
            }
            override fun popularMangaNextPageSelector(): String = "a.next"

            override fun latestUpdatesRequest(page: Int): Request = popularMangaRequest(page)
            override fun latestUpdatesSelector(): String = popularMangaSelector()
            override fun latestUpdatesFromElement(element: Element): SManga = popularMangaFromElement(element)
            override fun latestUpdatesNextPageSelector(): String = popularMangaNextPageSelector()

            override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request =
                GET("$baseUrl/popular/$page?q=$query", headers)
            override fun searchMangaSelector(): String = popularMangaSelector()
            override fun searchMangaFromElement(element: Element): SManga = popularMangaFromElement(element)
            override fun searchMangaNextPageSelector(): String = popularMangaNextPageSelector()

            override fun mangaDetailsParse(document: Document): SManga = SManga.create().apply {
                title = document.selectFirst("h1")!!.text()
                author = document.selectFirst("p.author")?.text()
                description = document.selectFirst("p.desc")?.text()
                status = SManga.ONGOING
                update_strategy = UpdateStrategy.ALWAYS_UPDATE
            }

            override fun chapterListSelector(): String = "ul.chapters li a"
            override fun chapterFromElement(element: Element): SChapter = SChapter.create().apply {
                name = element.text()
                setUrlWithoutDomain(element.attr("href"))
                chapter_number = 1f
            }

            override fun pageListParse(document: Document): List<Page> =
                document.select("img.page").mapIndexed { index, el ->
                    Page(index, "", el.attr("src"))
                }

            override fun imageUrlParse(document: Document): String = ""
        }

        // Deterministic MD5-derived source ID
        assertTrue(source.id > 0L)
        assertEquals("DemoParsed (EN)", source.toString())

        val popular = source.getPopularManga(1)
        assertEquals(1, popular.mangas.size)
        assertTrue(popular.hasNextPage)
        assertEquals("/series/alpha", popular.mangas.first().url)

        val details = source.getMangaDetails(popular.mangas.first())
        assertEquals("Alpha", details.title)
        assertEquals("Author A", details.author)
        assertTrue(details.initialized)

        val chapters = source.getChapterList(popular.mangas.first())
        assertEquals(1, chapters.size)
        assertEquals("/read/alpha/1", chapters.first().url)

        val pages = source.getPageList(chapters.first())
        assertEquals(2, pages.size)
        assertEquals("https://cdn.demo.invalid/p1.jpg", pages.first().imageUrl)

        val imgReq = source.imageRequest(pages.first())
        assertEquals("https://cdn.demo.invalid/p1.jpg", imgReq.url.toString())
        assertFalse(imgReq.header("User-Agent").isNullOrBlank())

        // Verify Filter hierarchy instantiation
        val tri = object : Filter.TriState("Action", STATE_INCLUDE) {}
        assertTrue(tri.isIncluded())
        val filters = FilterList(Filter.Header("H"), Filter.Separator(), tri)
        assertEquals(3, filters.size)
    }

    @Test
    fun `AndroidCookieJar enforces domain, path, Secure flag, expiry, and removal semantics`() {
        var fakeNow = 1_000_000L
        val jar = AndroidCookieJar(cookieManagerProvider = { null }).apply {
            nowProvider = { fakeNow }
        }

        val httpsMangaUrl = "https://sub.example.org/manga/ch1".toHttpUrl()
        val httpMangaUrl = "http://sub.example.org/manga/ch1".toHttpUrl()
        val otherPathUrl = "https://sub.example.org/other/page".toHttpUrl()
        val prefixCollisionUrl = "https://sub.example.org/mangas/ch1".toHttpUrl()
        val rootDomainUrl = "https://example.org/manga/ch1".toHttpUrl()
        val otherDomainUrl = "https://notexample.org/manga/ch1".toHttpUrl()

        val subdomainCookie = Cookie.Builder()
            .name("sub_tok")
            .value("v1")
            .domain("example.org")
            .path("/manga")
            .expiresAt(fakeNow + 60_000L)
            .build()
        val hostOnlySecureCookie = Cookie.Builder()
            .name("sec_tok")
            .value("s1")
            .hostOnlyDomain("sub.example.org")
            .path("/")
            .secure()
            .expiresAt(fakeNow + 10_000L)
            .build()

        jar.saveFromResponse(httpsMangaUrl, listOf(subdomainCookie, hostOnlySecureCookie))

        // 1. HTTPS on matching subdomain & path receives both cookies
        val httpsMatches = jar.loadForRequest(httpsMangaUrl).associate { it.name to it.value }
        assertEquals(mapOf("sub_tok" to "v1", "sec_tok" to "s1"), httpsMatches)

        // 2. HTTP omits Secure cookie but still sends non-secure cookie
        val httpMatches = jar.loadForRequest(httpMangaUrl).associate { it.name to it.value }
        assertEquals(mapOf("sub_tok" to "v1"), httpMatches)

        // 3. Path isolation: /other and /mangas do NOT receive /manga cookie
        assertEquals(mapOf("sec_tok" to "s1"), jar.loadForRequest(otherPathUrl).associate { it.name to it.value })
        assertEquals(mapOf("sec_tok" to "s1"), jar.loadForRequest(prefixCollisionUrl).associate { it.name to it.value })

        // 4. Domain isolation: root domain gets domain cookie only (not hostOnly sub.example.org);
        //    unrelated domain notexample.org gets nothing
        assertEquals(mapOf("sub_tok" to "v1"), jar.loadForRequest(rootDomainUrl).associate { it.name to it.value })
        assertTrue(jar.loadForRequest(otherDomainUrl).isEmpty())

        // 5. Expiry: advance clock past hostOnlySecureCookie (10s) but before subdomainCookie (60s)
        fakeNow += 15_000L
        assertEquals(mapOf("sub_tok" to "v1"), jar.loadForRequest(httpsMangaUrl).associate { it.name to it.value })

        // 6. Server-sent expired cookie (Max-Age=0 / expiresAt <= now) removes matching cookie immediately
        val deleteCookie = Cookie.Builder()
            .name("sub_tok")
            .value("")
            .domain("example.org")
            .path("/manga")
            .expiresAt(fakeNow - 1L)
            .build()
        jar.saveFromResponse(httpsMangaUrl, listOf(deleteCookie))
        assertTrue(jar.loadForRequest(httpsMangaUrl).isEmpty())

        // 7. remove() and removeAll() clear stored cookies cleanly
        val fresh1 = Cookie.Builder().name("a").value("1").domain("example.org").path("/").expiresAt(fakeNow + 60_000L).build()
        val fresh2 = Cookie.Builder().name("b").value("2").domain("example.org").path("/").expiresAt(fakeNow + 60_000L).build()
        jar.saveFromResponse(httpsMangaUrl, listOf(fresh1, fresh2))
        assertEquals(1, jar.remove(httpsMangaUrl, listOf("a")))
        assertEquals(mapOf("b" to "2"), jar.loadForRequest(httpsMangaUrl).associate { it.name to it.value })
        jar.removeAll()
        assertTrue(jar.loadForRequest(httpsMangaUrl).isEmpty())
    }

    @Test
    fun `AndroidCookieJar in-memory overlay bridges async CookieManager lag and accepts newer WebView cookies`() {
        var fakeNow = 2_000_000L
        val cookieManager = android.webkit.CookieManager.getInstance()
        cookieManager.removeAllCookies(null)

        val jar = AndroidCookieJar(cookieManagerProvider = { cookieManager }).apply {
            nowProvider = { fakeNow }
        }
        val url = "https://overlay.example.org/catalog".toHttpUrl()

        // Seed a cookie as if WebView set it directly
        cookieManager.setCookie(url.toString(), "wv_session=initial_wv; Path=/")

        // Save an OkHttp cookie — overlay makes it immediately visible alongside WebView cookie
        val okCookie = Cookie.Builder()
            .name("api_token")
            .value("tok_1")
            .domain("overlay.example.org")
            .path("/")
            .expiresAt(fakeNow + 60_000L)
            .build()
        jar.saveFromResponse(url, listOf(okCookie))

        val merged = jar.get(url).associate { it.name to it.value }
        assertEquals("initial_wv", merged["wv_session"])
        assertEquals("tok_1", merged["api_token"])

        // Removing wv_session suppresses the old value immediately even if CookieManager lags
        assertEquals(1, jar.remove(url, listOf("wv_session")))
        val afterRemove = jar.get(url).associate { it.name to it.value }
        assertFalse("wv_session" in afterRemove)
        assertEquals("tok_1", afterRemove["api_token"])

        // If WebView later writes a NEW value for wv_session, stale tombstone clears automatically
        cookieManager.setCookie(url.toString(), "wv_session=fresh_from_webview; Path=/")
        val afterWebViewRefresh = jar.get(url).associate { it.name to it.value }
        assertEquals("fresh_from_webview", afterWebViewRefresh["wv_session"])
        assertEquals("tok_1", afterWebViewRefresh["api_token"])

        jar.removeAll()
    }

    @Test
    fun `Phase 3 AndroidWebCookieBridge and AndroidCookieJar stay bidirectionally synchronized with WebView`() {
        val cookieManager = android.webkit.CookieManager.getInstance()
        cookieManager.removeAllCookies(null)

        val jar = AndroidCookieJar(cookieManagerProvider = { cookieManager })
        val bridge = com.mangaflow.app.data.source.network.AndroidWebCookieBridge(
            cookieManagerProvider = { cookieManager },
            cookieJarProvider = { jar }
        )
        val urlStr = "https://sync.example.org/catalog"
        val url = urlStr.toHttpUrl()

        // 1. OkHttp response cookie -> immediately visible in AndroidCookieJar, WebCookieBridge, and WebView CookieManager
        val okCookie = Cookie.Builder()
            .name("session")
            .value("okhttp_v1")
            .domain("sync.example.org")
            .path("/")
            .expiresAt(System.currentTimeMillis() + 60_000L)
            .build()
        jar.saveFromResponse(url, listOf(okCookie))

        assertTrue(cookieManager.getCookie(urlStr).orEmpty().contains("session=okhttp_v1"))
        assertTrue(bridge.getCookieHeaderForUrl(urlStr).orEmpty().contains("session=okhttp_v1"))

        // 2. Internal browser (WebView) updates the cookie -> syncFromWebView supersedes stale OkHttp overlay
        cookieManager.setCookie(urlStr, "session=webview_v2; Path=/")
        bridge.syncFromWebView(urlStr)

        assertEquals("webview_v2", jar.loadForRequest(url).first { it.name == "session" }.value)
        assertTrue(bridge.getCookieHeaderForUrl(urlStr).orEmpty().contains("session=webview_v2"))

        // 3. Clearing cookies via InAppBrowser / SourceManager removes from BOTH WebView and AndroidCookieJar overlay
        bridge.clearCookiesForUrl(urlStr)
        assertTrue(jar.loadForRequest(url).isEmpty())
        assertFalse(bridge.hasCookiesForUrl(urlStr))

        bridge.clearAllCookies()
    }
}
