package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.asObservableSuccess
import eu.kanade.tachiyomi.network.awaitSingle
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import java.net.URI
import java.net.URISyntaxException
import java.security.MessageDigest
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import rx.Observable
import uy.kohesive.injekt.injectLazy

/**
 * Base HTTP source implementation binary-compatible with Mihon/Tachiyomi `extensions-lib`.
 */
@Suppress("DEPRECATION")
abstract class HttpSource : CatalogueSource {

    protected val network: NetworkHelper by injectLazy()

    abstract val baseUrl: String

    open fun getHomeUrl(): String = baseUrl

    open val versionId: Int = 1

    override val id: Long by lazy {
        val key = "${name.lowercase()}/$lang/$versionId"
        val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        (0..7).map { bytes[it].toLong() and 0xff shl 8 * (7 - it) }.reduce(Long::or) and Long.MAX_VALUE
    }

    val headers: Headers by lazy { headersBuilder().build() }

    open val client: OkHttpClient
        get() = network.client

    protected open fun headersBuilder(): Headers.Builder = Headers.Builder().apply {
        add("User-Agent", network.defaultUserAgentProvider())
    }

    override fun toString(): String = "$name (${lang.uppercase()})"

    // Popular manga

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getPopularManga"),
    )
    override fun fetchPopularManga(page: Int): Observable<MangasPage> {
        return client.newCall(popularMangaRequest(page))
            .asObservableSuccess()
            .map { response ->
                popularMangaParse(response)
            }
    }

    protected open fun popularMangaRequest(page: Int): Request =
        throw UnsupportedOperationException("Not implemented")

    protected open fun popularMangaParse(response: Response): MangasPage =
        throw UnsupportedOperationException("Not implemented")

    // Search manga

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getSearchManga"),
    )
    override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> {
        return Observable.defer {
            try {
                client.newCall(searchMangaRequest(page, query, filters)).asObservableSuccess()
            } catch (e: NoClassDefFoundError) {
                throw RuntimeException(e)
            }
        }.map { response ->
            searchMangaParse(response)
        }
    }

    protected open fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request =
        throw UnsupportedOperationException("Not implemented")

    protected open fun searchMangaParse(response: Response): MangasPage =
        throw UnsupportedOperationException("Not implemented")

    // Latest updates

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getLatestUpdates"),
    )
    override fun fetchLatestUpdates(page: Int): Observable<MangasPage> {
        return client.newCall(latestUpdatesRequest(page))
            .asObservableSuccess()
            .map { response ->
                latestUpdatesParse(response)
            }
    }

    protected open fun latestUpdatesRequest(page: Int): Request =
        throw UnsupportedOperationException("Not implemented")

    protected open fun latestUpdatesParse(response: Response): MangasPage =
        throw UnsupportedOperationException("Not implemented")

    // Manga details

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getMangaUpdate"),
    )
    override fun fetchMangaDetails(manga: SManga): Observable<SManga> {
        return client.newCall(mangaDetailsRequest(manga))
            .asObservableSuccess()
            .map { response ->
                mangaDetailsParse(response).apply { initialized = true }
            }
    }

    open fun getMangaUrl(manga: SManga): String {
        return mangaDetailsRequest(manga).url.toString()
    }

    open fun mangaDetailsRequest(manga: SManga): Request {
        return GET(baseUrl + manga.url, headers)
    }

    protected open fun mangaDetailsParse(response: Response): SManga =
        throw UnsupportedOperationException("Not implemented")

    // Chapter list

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getMangaUpdate"),
    )
    override fun fetchChapterList(manga: SManga): Observable<List<SChapter>> {
        return if (manga.status != SManga.LICENSED) {
            client.newCall(chapterListRequest(manga))
                .asObservableSuccess()
                .map { response ->
                    chapterListParse(response)
                }
        } else {
            Observable.error(Exception("Licensed - No chapters to show"))
        }
    }

    protected open fun chapterListRequest(manga: SManga): Request {
        return GET(baseUrl + manga.url, headers)
    }

    protected open fun chapterListParse(response: Response): List<SChapter> =
        throw UnsupportedOperationException("Not implemented")

    open fun getChapterUrl(chapter: SChapter): String {
        return pageListRequest(chapter).url.toString()
    }

    // Page list

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getPageList"),
    )
    override fun fetchPageList(chapter: SChapter): Observable<List<Page>> {
        return client.newCall(pageListRequest(chapter))
            .asObservableSuccess()
            .map { response ->
                pageListParse(response)
            }
    }

    protected open fun pageListRequest(chapter: SChapter): Request {
        return GET(baseUrl + chapter.url, headers)
    }

    protected open fun pageListParse(response: Response): List<Page> =
        throw UnsupportedOperationException("Not implemented")

    // Image URL

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getImageUrl"),
    )
    open fun fetchImageUrl(page: Page): Observable<String> {
        return client.newCall(imageUrlRequest(page))
            .asObservableSuccess()
            .map { imageUrlParse(it) }
    }

    open suspend fun getImageUrl(page: Page): String {
        return fetchImageUrl(page).awaitSingle()
    }

    protected open fun imageUrlRequest(page: Page): Request {
        return GET(page.url, headers)
    }

    protected open fun imageUrlParse(response: Response): String =
        throw UnsupportedOperationException("Not implemented")

    // Image response

    @Deprecated(
        "Use the non-RxJava API instead",
        replaceWith = ReplaceWith("getImage"),
    )
    open fun fetchImage(page: Page): Observable<Response> {
        return client.newCall(imageRequest(page)).asObservableSuccess()
    }

    open suspend fun getImage(page: Page): Response {
        return client.newCall(imageRequest(page)).awaitSuccess()
    }

    open fun imageRequest(page: Page): Request {
        return GET(page.imageUrl!!, headers)
    }

    // URL helpers

    fun SManga.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    fun SChapter.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    private fun getUrlWithoutDomain(orig: String): String {
        return try {
            val uri = URI(orig.replace(" ", "%20"))
            var out = uri.path
            if (uri.query != null) {
                out += "?" + uri.query
            }
            if (uri.fragment != null) {
                out += "#" + uri.fragment
            }
            out
        } catch (_: URISyntaxException) {
            orig
        }
    }

    override fun getFilterList(): FilterList = FilterList()

    open fun prepareNewChapter(chapter: SChapter, manga: SManga) {}
}
