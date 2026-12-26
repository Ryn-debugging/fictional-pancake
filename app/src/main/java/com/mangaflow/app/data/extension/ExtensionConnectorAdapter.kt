package com.mangaflow.app.data.extension

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.CatalogChapter
import com.mangaflow.app.domain.source.CatalogMangaDetails
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceBrowseSort
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMangaIdentity
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.toAppError
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Adapts a dynamically loaded Mihon/Tachiyomi [CatalogueSource] into MangaFlow's
 * [MangaSourceConnector] contract with:
 * - Strict `catch (Throwable)` isolation (rethrowing only [CancellationException] and [OutOfMemoryError])
 * - IO dispatcher execution with configurable timeout
 * - Automatic extension disable callback after [maxConsecutiveFailures] consecutive crashes/linkage errors
 * - Cloudflare / anti-bot detection guiding the user to `InAppBrowserScreen`
 * - Direct OkHttp image call resolution via `source.client.newCall(source.imageRequest(page))`
 */
class ExtensionConnectorAdapter(
    val pkgName: String,
    val catalogueSource: CatalogueSource,
    private val dispatchers: DispatcherProvider,
    private val defaultTimeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val maxConsecutiveFailures: Int = MAX_CONSECUTIVE_FAILURES,
    private val onAutoDisable: ((pkgName: String, reason: String) -> Unit)? = null
) : MangaSourceConnector {

    private val consecutiveFailures = AtomicInteger(0)

    val httpSource: HttpSource?
        get() = catalogueSource as? HttpSource

    val supportsLatest: Boolean
        get() = catalogueSource.supportsLatest

    override val metadata: SourceMetadata = SourceMetadata(
        sourceId = sourceIdFor(catalogueSource.id),
        name = catalogueSource.name.ifBlank { pkgName },
        kind = SourceKind.AUTHORIZED_REMOTE,
        languageCode = catalogueSource.lang.ifBlank { "multi" },
        baseUrl = (catalogueSource as? HttpSource)?.baseUrl,
        version = "ext",
        description = "External extension ($pkgName)",
        supportsSearch = true,
        supportsFilters = true,
        isBuiltIn = false,
        connectorType = SourceConnectorType.EXTERNAL_EXTENSION
    )

    override suspend fun checkAvailability(config: SourceConfiguration): SourceAvailabilityStatus {
        val started = System.currentTimeMillis()
        val result = executeIsolated(config.timeoutMillis) {
            catalogueSource.getPopularManga(1)
        }
        val latency = (System.currentTimeMillis() - started).coerceAtLeast(0L)
        return when (result) {
            is AppResult.Success -> SourceAvailabilityStatus(
                state = SourceHealthState.AVAILABLE,
                latencyMillis = latency,
                message = "Extension reachable (${result.data.mangas.size} titles)"
            )
            is AppResult.Error -> {
                val srcErr = (result.cause as? com.mangaflow.app.domain.source.SourceErrorException)?.error
                val state = when (srcErr) {
                    is SourceError.Timeout -> SourceHealthState.TIMEOUT
                    is SourceError.AccessBlocked -> SourceHealthState.BLOCKED
                    is SourceError.RateLimited -> SourceHealthState.RATE_LIMITED
                    is SourceError.NetworkError -> SourceHealthState.OFFLINE
                    else -> SourceHealthState.ERROR
                }
                SourceAvailabilityStatus(
                    state = state,
                    latencyMillis = latency,
                    message = result.message
                )
            }
        }
    }

    override suspend fun getFilterMetadata(
        config: SourceConfiguration
    ): com.mangaflow.app.domain.source.SourceFilterMetadata {
        val result = executeIsolated(config.timeoutMillis) {
            extractFilterMetadata(catalogueSource.getFilterList())
        }
        return (result as? AppResult.Success)?.data
            ?: com.mangaflow.app.domain.source.SourceFilterMetadata.EMPTY
    }

    override suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage> = executeIsolated(config.timeoutMillis) {
        val trimmed = query.query.trim()
        var usedClientSideFallback = false

        val pageResult = when {
            trimmed.isNotEmpty() || query.hasActiveFilters -> {
                val filters = catalogueSource.getFilterList()
                val appliedAnyNativeFilter = if (query.hasActiveFilters) {
                    runCatching { applyQueryToFilterList(filters, query) }.getOrDefault(false)
                } else {
                    false
                }
                if (query.hasActiveFilters && !appliedAnyNativeFilter) {
                    usedClientSideFallback = true
                }
                try {
                    catalogueSource.getSearchManga(
                        page = query.page,
                        query = trimmed,
                        filters = filters
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (oom: OutOfMemoryError) {
                    throw oom
                } catch (t: Throwable) {
                    if (!query.hasActiveFilters) throw t
                    usedClientSideFallback = true
                    if (trimmed.isNotEmpty()) {
                        catalogueSource.getSearchManga(
                            page = query.page,
                            query = trimmed,
                            filters = catalogueSource.getFilterList()
                        )
                    } else if (query.sortBy == SourceBrowseSort.LATEST && catalogueSource.supportsLatest) {
                        catalogueSource.getLatestUpdates(query.page)
                    } else {
                        catalogueSource.getPopularManga(query.page)
                    }
                }
            }
            query.sortBy == SourceBrowseSort.LATEST && catalogueSource.supportsLatest ->
                catalogueSource.getLatestUpdates(query.page)
            else -> catalogueSource.getPopularManga(query.page)
        }
        val rawItems = pageResult.mangas.map { manga ->
            val key = manga.url.ifBlank { manga.title }
            CatalogMangaSummary(
                identity = SourceMangaIdentity.of(metadata.sourceId, key),
                title = manga.title.ifBlank { "Untitled" },
                author = manga.author.orEmpty(),
                description = manga.description.orEmpty(),
                coverUrl = manga.thumbnail_url,
                genres = manga.getGenres().orEmpty(),
                statusLabel = mapStatusLabel(manga.status)
            )
        }
        val items = if (usedClientSideFallback && query.hasActiveFilters) {
            filterSummariesClientSide(rawItems, query)
        } else {
            rawItems
        }
        CatalogSearchPage(
            items = items,
            page = query.page,
            hasNextPage = pageResult.hasNextPage
        )
    }

    private fun extractFilterMetadata(
        filterList: eu.kanade.tachiyomi.source.model.FilterList
    ): com.mangaflow.app.domain.source.SourceFilterMetadata {
        val genres = mutableListOf<com.mangaflow.app.domain.source.GenreOption>()
        val statuses = mutableListOf<com.mangaflow.app.domain.source.StatusOption>()
        val seenGenres = HashSet<String>()
        val seenStatuses = HashSet<String>()
        var supportsExclude = false

        for (filter in filterList) {
            when (filter) {
                is eu.kanade.tachiyomi.source.model.Filter.Group<*> -> {
                    val groupName = filter.name.lowercase()
                    val isStatusGroup = groupName.contains("status")
                    for (child in filter.state) {
                        when (child) {
                            is eu.kanade.tachiyomi.source.model.Filter.TriState -> {
                                val label = child.name.trim()
                                if (label.isNotEmpty() && seenGenres.add(label.lowercase())) {
                                    supportsExclude = true
                                    genres += com.mangaflow.app.domain.source.GenreOption(
                                        id = label,
                                        name = label,
                                        supportsExclude = true
                                    )
                                }
                            }
                            is eu.kanade.tachiyomi.source.model.Filter.CheckBox -> {
                                val label = child.name.trim()
                                if (label.isEmpty()) continue
                                if (isStatusGroup) {
                                    if (seenStatuses.add(label.lowercase())) {
                                        statuses += com.mangaflow.app.domain.source.StatusOption(
                                            id = label.lowercase(),
                                            name = label
                                        )
                                    }
                                } else if (seenGenres.add(label.lowercase())) {
                                    genres += com.mangaflow.app.domain.source.GenreOption(
                                        id = label,
                                        name = label,
                                        supportsExclude = false
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                }
                is eu.kanade.tachiyomi.source.model.Filter.Select<*> -> {
                    if (filter.name.contains("status", ignoreCase = true)) {
                        filter.values.forEachIndexed { idx, value ->
                            val label = value?.toString()?.trim().orEmpty()
                            if (idx > 0 && label.isNotEmpty() && !label.equals("all", ignoreCase = true) &&
                                seenStatuses.add(label.lowercase())
                            ) {
                                statuses += com.mangaflow.app.domain.source.StatusOption(
                                    id = label.lowercase(),
                                    name = label
                                )
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        return com.mangaflow.app.domain.source.SourceFilterMetadata(
            genres = genres,
            statuses = statuses,
            supportsGenreExclude = supportsExclude
        )
    }

    private fun applyQueryToFilterList(
        filterList: eu.kanade.tachiyomi.source.model.FilterList,
        query: SourceSearchQuery
    ): Boolean {
        val included = query.includedGenres.map { it.trim().lowercase() }.toSet()
        val excluded = query.excludedGenres.map { it.trim().lowercase() }.toSet()
        val targetStatus = query.statusFilterName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        var matchedAny = false

        for (filter in filterList) {
            when (filter) {
                is eu.kanade.tachiyomi.source.model.Filter.Group<*> -> {
                    val isStatusGroup = filter.name.contains("status", ignoreCase = true)
                    for (child in filter.state) {
                        when (child) {
                            is eu.kanade.tachiyomi.source.model.Filter.TriState -> {
                                val key = child.name.trim().lowercase()
                                when {
                                    key in included -> {
                                        child.state = eu.kanade.tachiyomi.source.model.Filter.TriState.STATE_INCLUDE
                                        matchedAny = true
                                    }
                                    key in excluded -> {
                                        child.state = eu.kanade.tachiyomi.source.model.Filter.TriState.STATE_EXCLUDE
                                        matchedAny = true
                                    }
                                }
                            }
                            is eu.kanade.tachiyomi.source.model.Filter.CheckBox -> {
                                val key = child.name.trim().lowercase()
                                if (isStatusGroup && targetStatus != null && key == targetStatus) {
                                    child.state = true
                                    matchedAny = true
                                } else if (!isStatusGroup && key in included) {
                                    child.state = true
                                    matchedAny = true
                                }
                            }
                            else -> Unit
                        }
                    }
                }
                is eu.kanade.tachiyomi.source.model.Filter.Select<*> -> {
                    if (targetStatus != null && filter.name.contains("status", ignoreCase = true)) {
                        val matchIdx = filter.values.indexOfFirst { value ->
                            value?.toString()?.trim()?.lowercase() == targetStatus
                        }
                        if (matchIdx >= 0) {
                            filter.state = matchIdx
                            matchedAny = true
                        }
                    }
                }
                else -> Unit
            }
        }
        return matchedAny
    }

    private fun filterSummariesClientSide(
        items: List<CatalogMangaSummary>,
        query: SourceSearchQuery
    ): List<CatalogMangaSummary> {
        val included = query.includedGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val excluded = query.excludedGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val statusNeedle = query.statusFilterName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return items.filter { item ->
            val itemGenres = item.genres.map { it.trim().lowercase() }.toSet()
            val matchesIncluded = included.isEmpty() ||
                (itemGenres.isNotEmpty() && included.all { req -> itemGenres.any { it.contains(req) || req.contains(it) } })
            val matchesExcluded = excluded.isEmpty() ||
                itemGenres.none { g -> excluded.any { ex -> g.contains(ex) || ex.contains(g) } }
            val matchesStatus = statusNeedle == null ||
                item.statusLabel.isNullOrBlank() ||
                item.statusLabel.lowercase().contains(statusNeedle)
            matchesIncluded && matchesExcluded && matchesStatus
        }
    }

    override suspend fun getMangaDetails(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<CatalogMangaDetails> = executeIsolated(config.timeoutMillis) {
        val stub = SManga.create().apply {
            url = sourceMangaKey
            title = ""
        }
        val details = catalogueSource.getMangaUpdate(
            manga = stub,
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = false
        ).manga
        CatalogMangaDetails(
            identity = SourceMangaIdentity.of(metadata.sourceId, sourceMangaKey),
            title = details.title.ifBlank { sourceMangaKey },
            author = details.author.orEmpty(),
            description = details.description.orEmpty(),
            coverUrl = details.thumbnail_url,
            genres = details.getGenres().orEmpty(),
            statusLabel = mapStatusLabel(details.status)
        )
    }

    override suspend fun getChapterList(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogChapter>> = executeIsolated(config.timeoutMillis) {
        val stub = SManga.create().apply {
            url = sourceMangaKey
            title = ""
        }
        val chapters = catalogueSource.getMangaUpdate(
            manga = stub,
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true
        ).chapters
        chapters.mapIndexed { index, ch ->
            val num = if (ch.chapter_number >= 0f) {
                ch.chapter_number.toDouble()
            } else {
                (chapters.size - index).toDouble()
            }
            CatalogChapter(
                sourceChapterKey = ch.url,
                chapterNumber = num,
                title = ch.name.ifBlank { "Chapter $num" },
                publishedAt = ch.date_upload,
                pageCount = 0,
                contentUrl = (catalogueSource as? HttpSource)?.let { hs ->
                    runCatching { hs.getChapterUrl(ch) }.getOrDefault("")
                }.orEmpty()
            )
        }
    }

    override suspend fun getPageList(
        sourceChapterKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogPage>> = executeIsolated(config.timeoutMillis) {
        val stub = SChapter.create().apply {
            url = sourceChapterKey
            name = ""
        }
        val pages = catalogueSource.getPageList(stub)
        val hs = httpSource
        pages.mapIndexed { idx, page ->
            val resolvedUrl = when {
                !page.imageUrl.isNullOrBlank() -> page.imageUrl!!
                hs != null && page.url.isNotBlank() -> hs.getImageUrl(page)
                else -> page.url
            }
            CatalogPage(
                index = if (page.index >= 0) page.index else idx,
                imageUrlOrUri = resolvedUrl
            )
        }.filter { it.imageUrlOrUri.isNotBlank() }
    }

    /**
     * Builds an OkHttp client + [Request] pair for fetching a cover or reader page image through
     * the extension's own [HttpSource.client] and [HttpSource.imageRequest] (so custom interceptors
     * such as image descramblers or anti-hotlink headers run faithfully).
     */
    fun buildImageCall(imageUrl: String, isPageImage: Boolean = true): Pair<OkHttpClient, Request>? {
        val hs = httpSource ?: return null
        return try {
            val request = if (isPageImage) {
                hs.imageRequest(Page(index = 0, url = "", imageUrl = imageUrl))
            } else {
                GET(imageUrl, hs.headers)
            }
            hs.client to request
        } catch (ce: CancellationException) {
            throw ce
        } catch (oom: OutOfMemoryError) {
            throw oom
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun <T> executeIsolated(
        configTimeoutMillis: Long,
        block: suspend () -> T
    ): AppResult<T> {
        val effectiveTimeout = configTimeoutMillis.coerceAtLeast(defaultTimeoutMillis)
        return try {
            val value = withContext(dispatchers.io) {
                withTimeout(effectiveTimeout) {
                    block()
                }
            }
            consecutiveFailures.set(0)
            AppResult.Success(value)
        } catch (ce: TimeoutCancellationException) {
            val failures = consecutiveFailures.incrementAndGet()
            checkAutoDisable(failures, "Timeout setelah ${effectiveTimeout}ms")
            SourceError.Timeout(metadata.sourceId, effectiveTimeout).toAppError(cause = ce)
        } catch (ce: CancellationException) {
            throw ce
        } catch (oom: OutOfMemoryError) {
            throw oom
        } catch (t: Throwable) {
            val isFatalExtensionError = t is LinkageError ||
                t is NoSuchMethodError ||
                t is NoClassDefFoundError ||
                t is AbstractMethodError ||
                t is IncompatibleClassChangeError ||
                t is RuntimeException

            val mappedError = mapThrowableToSourceError(t)
            if (isFatalExtensionError && mappedError !is SourceError.AccessBlocked && mappedError !is SourceError.RateLimited) {
                val failures = consecutiveFailures.incrementAndGet()
                checkAutoDisable(failures, "${t::class.java.simpleName}: ${t.message.orEmpty()}")
            }
            mappedError.toAppError(cause = t)
        }
    }

    private fun checkAutoDisable(failures: Int, reason: String) {
        if (failures >= maxConsecutiveFailures) {
            onAutoDisable?.invoke(
                pkgName,
                "Ekstensi dinonaktifkan otomatis setelah $failures kegagalan berturut-turut ($reason)"
            )
        }
    }

    private fun mapThrowableToSourceError(t: Throwable): SourceError {
        // 1. Authoritative confirmed Cloudflare challenge (unwrapping wrapped causes safely)
        val cfChallenge = findCloudflareChallengeException(t)
        if (cfChallenge != null) {
            return SourceError.AccessBlocked(
                reason = buildChallengeDiagnosticMessage(
                    httpCode = cfChallenge.httpCode,
                    url = cfChallenge.url,
                    serverHeader = cfChallenge.serverHeader,
                    cfMitigatedHeader = cfChallenge.cfMitigatedHeader,
                    hadRequestCookies = cfChallenge.hadRequestCookies
                ),
                challengeUrl = cfChallenge.url
            )
        }

        // 2. Ordinary HTTP errors (HTTP 403/503 without confirmed CloudflareChallengeException are NOT AccessBlocked)
        if (t is HttpException) {
            return when (t.code) {
                429 -> SourceError.RateLimited(reason = "HTTP 429 dari ekstensi ${metadata.name}")
                401 -> SourceError.Unauthorized("HTTP 401: Ekstensi memerlukan login di browser internal.")
                404 -> SourceError.NotFound("HTTP 404 pada ${metadata.name}")
                403, 503 -> SourceError.HttpStatusError(
                    t.code,
                    "HTTP ${t.code} dari ${metadata.name} (bukan challenge Cloudflare)"
                )
                else -> SourceError.HttpStatusError(t.code, "HTTP ${t.code}")
            }
        }

        val msg = t.message.orEmpty()
        if (t is IOException) {
            return SourceError.NetworkError(msg.ifBlank { "Gagal terhubung ke server ekstensi" })
        }
        return SourceError.Unknown(
            "Kesalahan ekstensi (${t::class.java.simpleName}): ${msg.ifBlank { "terjadi kegagalan internal" }}"
        )
    }

    private fun findCloudflareChallengeException(
        root: Throwable
    ): eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException? {
        var current: Throwable? = root
        var depth = 0
        while (current != null && depth < 10) {
            if (current is eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException) {
                return current
            }
            val next = current.cause
            if (next === current) break
            current = next
            depth++
        }
        return null
    }

    private fun buildChallengeDiagnosticMessage(
        httpCode: Int,
        url: String?,
        serverHeader: String?,
        cfMitigatedHeader: String?,
        hadRequestCookies: Boolean
    ): String {
        val metaParts = mutableListOf("HTTP $httpCode")
        serverHeader?.takeIf { it.isNotBlank() }?.let { metaParts += "Server: $it" }
        cfMitigatedHeader?.takeIf { it.isNotBlank() }?.let { metaParts += "cf-mitigated: $it" }
        metaParts += if (hadRequestCookies) "Cookie: terpasang" else "Cookie: belum ada"
        val urlLine = url?.takeIf { it.isNotBlank() }?.let { "\nURL: $it" }.orEmpty()
        return "${metaParts.joinToString(" • ")}$urlLine\nBuka di browser internal untuk verifikasi manual lalu coba lagi."
    }

    private fun mapStatusLabel(status: Int): String? = when (status) {
        SManga.ONGOING -> "Ongoing"
        SManga.COMPLETED -> "Completed"
        SManga.LICENSED -> "Licensed"
        SManga.PUBLISHING_FINISHED -> "Publishing Finished"
        SManga.CANCELLED -> "Cancelled"
        SManga.ON_HIATUS -> "On Hiatus"
        else -> null
    }

    companion object {
        const val SOURCE_ID_PREFIX = "ext_"
        const val DEFAULT_TIMEOUT_MILLIS = 15_000L
        const val MAX_CONSECUTIVE_FAILURES = 3

        fun sourceIdFor(extensionSourceId: Long): String = "$SOURCE_ID_PREFIX$extensionSourceId"
    }
}
