package com.mangaflow.app.data.source.connector

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.executeAuthorizedGet
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.CatalogChapter
import com.mangaflow.app.domain.source.CatalogMangaDetails
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMangaIdentity
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.domain.source.toAppError
import com.mangaflow.app.domain.source.toHealthState
import java.io.StringReader
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * Open Publication Distribution System (OPDS 1.2 / Atom XML) + OPDS Page Streaming Extension (PSE)
 * [MangaSourceConnector] compatible with Komga, Kavita, LANraragi, and Suwayomi-Server.
 */
class OpdsCatalogSourceConnector(
    sourceId: String,
    sourceName: String,
    baseUrl: String?,
    languageCode: String = "multi",
    private val httpTransport: SourceHttpTransport
) : MangaSourceConnector {

    override val metadata: SourceMetadata = SourceMetadata(
        sourceId = sourceId,
        name = sourceName,
        kind = SourceKind.AUTHORIZED_REMOTE,
        connectorType = SourceConnectorType.OPDS_CATALOG,
        languageCode = languageCode,
        baseUrl = baseUrl,
        version = "1.2.0",
        description = "Open OPDS 1.2 / Atom catalog connector (Komga, Kavita, LANraragi).",
        supportsSearch = true,
        supportsFilters = false,
        isBuiltIn = false
    )

    override suspend fun checkAvailability(config: SourceConfiguration): SourceAvailabilityStatus {
        if (!config.isEnabled) {
            return SourceAvailabilityStatus(
                state = SourceHealthState.DISABLED,
                message = "Source '${metadata.name}' is disabled"
            )
        }
        val feedUrl = resolveFeedBaseUrl(config)
            ?: return SourceAvailabilityStatus(
                state = SourceHealthState.ERROR,
                message = "Configure a valid OPDS feed URL"
            )

        val started = System.currentTimeMillis()
        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = feedUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = OPDS_ACCEPT_HEADER
        )
        val latency = (System.currentTimeMillis() - started).coerceAtLeast(0L)

        return when (response) {
            is AppResult.Error -> {
                val err = response.sourceErrorOrNull() ?: SourceError.Unknown(response.message)
                SourceAvailabilityStatus(
                    state = err.toHealthState(),
                    latencyMillis = latency,
                    message = response.message
                )
            }
            is AppResult.Success -> {
                val parsed = parseAtomFeed(response.data.body, feedUrl)
                if (parsed == null) {
                    SourceAvailabilityStatus(
                        state = SourceHealthState.INVALID_RESPONSE,
                        latencyMillis = latency,
                        message = "Endpoint did not return a valid Atom/OPDS XML feed"
                    )
                } else {
                    val count = parsed.entries.size
                    SourceAvailabilityStatus(
                        state = SourceHealthState.AVAILABLE,
                        latencyMillis = latency,
                        message = "OPDS feed ready ($count entr${if (count == 1) "y" else "ies"})"
                    )
                }
            }
        }
    }

    override suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage> {
        val baseFeedUrl = requireBaseUrl(config)
        if (baseFeedUrl is AppResult.Error) return baseFeedUrl
        val resolvedBase = (baseFeedUrl as AppResult.Success).data

        val trimmedQuery = query.query.trim()
        val headers = buildAuthHeaders(config)

        val initialResponse = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = resolvedBase,
            headers = headers,
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = OPDS_ACCEPT_HEADER
        )
        if (initialResponse is AppResult.Error) return initialResponse

        val initialFeed = parseAtomFeed((initialResponse as AppResult.Success).data.body, resolvedBase)
            ?: return SourceError.InvalidPayload("Invalid OPDS Atom feed XML at '$resolvedBase'")
                .toAppError()

        var activeFeed = initialFeed
        var activeFeedUrl = resolvedBase

        if (trimmedQuery.isNotEmpty()) {
            val searchTarget = resolveSearchFeedUrl(
                feed = initialFeed,
                feedUrl = resolvedBase,
                query = trimmedQuery,
                headers = headers,
                config = config
            )
            if (searchTarget != null && !searchTarget.equals(resolvedBase, ignoreCase = true)) {
                val searchRes = httpTransport.executeAuthorizedGet(
                    sourceId = metadata.sourceId,
                    url = searchTarget,
                    headers = headers,
                    timeoutMillis = config.timeoutMillis,
                    allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                    attachWebCookies = config.useWebViewCookies,
                    acceptHeader = OPDS_ACCEPT_HEADER
                )
                if (searchRes is AppResult.Success) {
                    parseAtomFeed(searchRes.data.body, searchTarget)?.let { parsedSearch ->
                        activeFeed = parsedSearch
                        activeFeedUrl = searchTarget
                    }
                }
            }
        }

        val pageSize = config.maxPageSize.coerceIn(1, 50)
        val filteredEntries = if (trimmedQuery.isNotEmpty() && activeFeedUrl == resolvedBase) {
            activeFeed.entries.filter { entry ->
                entry.title.contains(trimmedQuery, ignoreCase = true) ||
                    entry.author.contains(trimmedQuery, ignoreCase = true) ||
                    entry.summary.contains(trimmedQuery, ignoreCase = true) ||
                    entry.categories.any { it.contains(trimmedQuery, ignoreCase = true) }
            }
        } else {
            activeFeed.entries
        }

        val mapped = ArrayList<CatalogMangaSummary>(filteredEntries.size.coerceAtMost(pageSize))
        for (entry in filteredEntries) {
            val navUrl = pickEntryUrl(entry) ?: continue
            val validatedTarget = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = navUrl,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validatedTarget is AppResult.Error) continue

            val coverUrl = validateOptionalAssetUrl(
                rawUrl = pickCoverUrl(entry),
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )

            mapped += CatalogMangaSummary(
                identity = SourceMangaIdentity.of(
                    sourceId = metadata.sourceId,
                    sourceMangaKey = validatedTarget.let { (it as AppResult.Success).data.toExternalForm() }
                ),
                title = entry.title.ifBlank { entry.id.ifBlank { "Untitled" } },
                author = entry.author,
                description = entry.summary,
                coverUrl = coverUrl,
                genres = entry.categories
            )
            if (mapped.size >= pageSize) break
        }

        return AppResult.Success(
            CatalogSearchPage(
                items = mapped,
                page = query.page.coerceAtLeast(1),
                hasNextPage = activeFeed.nextUrl != null
            )
        )
    }

    override suspend fun getMangaDetails(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<CatalogMangaDetails> {
        val resolvedUrl = resolveTargetUrl(sourceMangaKey, config)
        if (resolvedUrl is AppResult.Error) return resolvedUrl
        val targetUrl = (resolvedUrl as AppResult.Success).data

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = targetUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = OPDS_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val feed = parseAtomFeed((response as AppResult.Success).data.body, targetUrl)
            ?: return SourceError.InvalidPayload("Invalid OPDS detail feed at '$targetUrl'")
                .toAppError()

        val firstEntry = feed.entries.firstOrNull()
        val resolvedTitle = feed.title.ifBlank { firstEntry?.title.orEmpty() }.ifBlank { "OPDS Series" }
        val resolvedAuthor = feed.author.ifBlank { firstEntry?.author.orEmpty() }
        val resolvedDesc = feed.subtitle.ifBlank { firstEntry?.summary.orEmpty() }
        val resolvedCover = validateOptionalAssetUrl(
            rawUrl = feed.iconUrl ?: firstEntry?.let(::pickCoverUrl),
            allowLocalCleartextHttp = config.allowLocalCleartextHttp
        )
        val categories = (feed.categories + firstEntry?.categories.orEmpty()).distinct()

        return AppResult.Success(
            CatalogMangaDetails(
                identity = SourceMangaIdentity.of(
                    sourceId = metadata.sourceId,
                    sourceMangaKey = targetUrl
                ),
                title = resolvedTitle,
                author = resolvedAuthor,
                description = resolvedDesc,
                coverUrl = resolvedCover,
                genres = categories
            )
        )
    }

    override suspend fun getChapterList(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogChapter>> {
        val resolvedUrl = resolveTargetUrl(sourceMangaKey, config)
        if (resolvedUrl is AppResult.Error) return resolvedUrl
        val targetUrl = (resolvedUrl as AppResult.Success).data

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = targetUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = OPDS_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val feed = parseAtomFeed((response as AppResult.Success).data.body, targetUrl)
            ?: return SourceError.InvalidPayload("Invalid OPDS chapter feed at '$targetUrl'")
                .toAppError()

        val chapters = ArrayList<CatalogChapter>(feed.entries.size)
        for ((idx, entry) in feed.entries.withIndex()) {
            val pseLink = entry.links.firstOrNull { link ->
                link.pseCount != null && link.pseCount > 0 && link.href.contains("{pageNumber}")
            }
            val pageFeedLink = entry.links.firstOrNull { link ->
                link.type.contains("atom+xml", ignoreCase = true) ||
                    link.rel.contains("subsection", ignoreCase = true)
            }
            val acquisitionLink = entry.links.firstOrNull { link ->
                link.rel.contains("acquisition", ignoreCase = true)
            }

            val chapterKey: String
            val contentUrl: String
            val pageCount: Int
            when {
                pseLink != null -> {
                    val template = pseLink.href
                    if (validateRemoteTemplateUrl(template, config.allowLocalCleartextHttp) == null) continue
                    pageCount = pseLink.pseCount ?: 0
                    chapterKey = "$PSE_KEY_PREFIX$pageCount:$template"
                    contentUrl = template
                }
                pageFeedLink != null -> {
                    val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                        rawUrl = pageFeedLink.href,
                        allowLocalCleartextHttp = config.allowLocalCleartextHttp
                    )
                    if (validated is AppResult.Error) continue
                    chapterKey = (validated as AppResult.Success).data.toExternalForm()
                    contentUrl = chapterKey
                    pageCount = 0
                }
                acquisitionLink != null -> {
                    val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                        rawUrl = acquisitionLink.href,
                        allowLocalCleartextHttp = config.allowLocalCleartextHttp
                    )
                    if (validated is AppResult.Error) continue
                    chapterKey = (validated as AppResult.Success).data.toExternalForm()
                    contentUrl = chapterKey
                    pageCount = pseLink?.pseCount ?: 0
                }
                else -> continue
            }

            val title = entry.title.ifBlank { "Chapter ${idx + 1}" }
            val number = extractChapterNumber(title) ?: (idx + 1).toDouble()
            chapters += CatalogChapter(
                sourceChapterKey = chapterKey,
                chapterNumber = number,
                title = title,
                publishedAt = entry.updatedMillis,
                pageCount = pageCount,
                contentUrl = contentUrl
            )
        }

        return AppResult.Success(chapters.sortedBy { it.chapterNumber })
    }

    override suspend fun getPageList(
        sourceChapterKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogPage>> {
        val trimmedKey = sourceChapterKey.trim()
        if (trimmedKey.isEmpty()) {
            return SourceError.InvalidPayload("Chapter key cannot be blank").toAppError()
        }

        if (trimmedKey.startsWith(PSE_KEY_PREFIX)) {
            val payload = trimmedKey.removePrefix(PSE_KEY_PREFIX)
            val colonIdx = payload.indexOf(':')
            if (colonIdx <= 0) {
                return SourceError.InvalidPayload("Malformed OPDS PSE chapter key").toAppError()
            }
            val count = payload.substring(0, colonIdx).toIntOrNull()?.coerceIn(1, MAX_PSE_PAGES)
                ?: return SourceError.InvalidPayload("Invalid OPDS PSE page count").toAppError()
            val template = payload.substring(colonIdx + 1)

            val pages = ArrayList<CatalogPage>(count)
            for (pageIndex in 0 until count) {
                val expanded = template.replace("{pageNumber}", pageIndex.toString())
                    .replace("{page}", (pageIndex + 1).toString())
                val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                    rawUrl = expanded,
                    allowLocalCleartextHttp = config.allowLocalCleartextHttp
                )
                if (validated is AppResult.Error) {
                    return SourceError.InvalidPayload("Rejected OPDS page #$pageIndex: ${validated.message}")
                        .toAppError()
                }
                pages += CatalogPage(
                    index = pageIndex,
                    imageUrlOrUri = (validated as AppResult.Success).data.toExternalForm()
                )
            }
            return AppResult.Success(pages)
        }

        val resolvedUrl = resolveTargetUrl(trimmedKey, config)
        if (resolvedUrl is AppResult.Error) return resolvedUrl
        val targetUrl = (resolvedUrl as AppResult.Success).data

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = targetUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = OPDS_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val feed = parseAtomFeed((response as AppResult.Success).data.body, targetUrl)
            ?: return SourceError.InvalidPayload("Chapter target '$targetUrl' did not return an OPDS page feed")
                .toAppError()

        val imageUrls = feed.entries.mapNotNull { entry ->
            entry.links.firstOrNull { link ->
                link.type.startsWith("image/", ignoreCase = true) ||
                    link.rel.contains("acquisition", ignoreCase = true) ||
                    link.rel.contains("image", ignoreCase = true)
            }?.href
        }
        if (imageUrls.isEmpty()) {
            return SourceError.InvalidPayload("OPDS chapter feed contains no image pages").toAppError()
        }

        val pages = ArrayList<CatalogPage>(imageUrls.size)
        for ((idx, rawUrl) in imageUrls.withIndex()) {
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = rawUrl,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validated is AppResult.Error) {
                return SourceError.InvalidPayload("Rejected OPDS page #$idx: ${validated.message}")
                    .toAppError()
            }
            pages += CatalogPage(
                index = idx,
                imageUrlOrUri = (validated as AppResult.Success).data.toExternalForm()
            )
        }
        return AppResult.Success(pages)
    }

    private suspend fun resolveSearchFeedUrl(
        feed: AtomFeed,
        feedUrl: String,
        query: String,
        headers: Map<String, String>,
        config: SourceConfiguration
    ): String? {
        val searchLink = feed.links.firstOrNull { it.rel.equals("search", ignoreCase = true) }
            ?: return null
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        if (searchLink.href.contains("{searchTerms}")) {
            return searchLink.href.replace("{searchTerms}", encodedQuery)
        }
        if (searchLink.type.contains("opensearchdescription+xml", ignoreCase = true) ||
            searchLink.href.endsWith(".xml", ignoreCase = true)
        ) {
            val validatedDesc = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = searchLink.href,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validatedDesc is AppResult.Success) {
                val descRes = httpTransport.executeAuthorizedGet(
                    sourceId = metadata.sourceId,
                    url = validatedDesc.data.toExternalForm(),
                    headers = headers,
                    timeoutMillis = config.timeoutMillis,
                    allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                    attachWebCookies = config.useWebViewCookies,
                    acceptHeader = OPDS_ACCEPT_HEADER
                )
                if (descRes is AppResult.Success) {
                    val template = extractOpenSearchTemplate(descRes.data.body, feedUrl)
                    if (template != null && template.contains("{searchTerms}")) {
                        return template.replace("{searchTerms}", encodedQuery)
                    }
                }
            }
        }
        return if (searchLink.href.contains('?')) {
            "${searchLink.href}&q=$encodedQuery"
        } else {
            "${searchLink.href}?q=$encodedQuery"
        }
    }

    private fun validateRemoteTemplateUrl(
        templateUrl: String,
        allowLocalCleartextHttp: Boolean
    ): String? {
        val probe = templateUrl.replace("{pageNumber}", "0").replace("{page}", "1")
        val res = UrlSecurityPolicy.validateRemoteAssetUrl(
            rawUrl = probe,
            allowLocalCleartextHttp = allowLocalCleartextHttp
        )
        return (res as? AppResult.Success)?.data?.toExternalForm()
    }

    private fun pickEntryUrl(entry: AtomEntry): String? =
        entry.links.firstOrNull {
            it.rel.contains("subsection", ignoreCase = true) ||
                it.type.contains("atom+xml", ignoreCase = true)
        }?.href
            ?: entry.links.firstOrNull { it.rel.equals("alternate", ignoreCase = true) }?.href
            ?: entry.links.firstOrNull {
                !it.rel.contains("image", ignoreCase = true) &&
                    !it.rel.contains("thumbnail", ignoreCase = true)
            }?.href
            ?: entry.id.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }

    private fun pickCoverUrl(entry: AtomEntry): String? =
        entry.links.firstOrNull {
            it.rel.contains("image/thumbnail", ignoreCase = true) ||
                it.rel.contains("thumbnail", ignoreCase = true)
        }?.href ?: entry.links.firstOrNull {
            it.rel.contains("image", ignoreCase = true) ||
                it.rel.contains("cover", ignoreCase = true) ||
                it.type.startsWith("image/", ignoreCase = true)
        }?.href

    private fun validateOptionalAssetUrl(rawUrl: String?, allowLocalCleartextHttp: Boolean): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = trimmed,
                allowLocalCleartextHttp = allowLocalCleartextHttp
            )
        ) {
            is AppResult.Success -> validated.data.toExternalForm()
            is AppResult.Error -> null
        }
    }

    private fun requireBaseUrl(config: SourceConfiguration): AppResult<String> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val resolved = resolveFeedBaseUrl(config)
            ?: return SourceError.InvalidPayload("OPDS source '${metadata.name}' base URL is not configured")
                .toAppError()
        return AppResult.Success(resolved)
    }

    private fun resolveFeedBaseUrl(config: SourceConfiguration): String? {
        val raw = config.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: metadata.baseUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        return when (
            val res = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = raw,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
        ) {
            is AppResult.Success -> res.data.toExternalForm()
            is AppResult.Error -> null
        }
    }

    private fun resolveTargetUrl(rawKey: String, config: SourceConfiguration): AppResult<String> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val trimmed = rawKey.trim()
        val base = resolveFeedBaseUrl(config).orEmpty()
        val combined = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else if (base.isNotEmpty()) {
            resolveRelativeUrl(base, trimmed)
        } else {
            trimmed
        }
        return when (
            val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = combined,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
        ) {
            is AppResult.Success -> AppResult.Success(validated.data.toExternalForm())
            is AppResult.Error -> SourceError.InvalidPayload(validated.message).toAppError()
        }
    }

    private fun buildAuthHeaders(config: SourceConfiguration): Map<String, String> {
        val key = config.apiKeyHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        val authValue = when {
            key.startsWith("Basic ", ignoreCase = true) ||
                key.startsWith("Bearer ", ignoreCase = true) -> key
            key.contains(':') -> "Basic ${encodeBase64Utf8(key)}"
            else -> "Bearer $key"
        }
        return mapOf("Authorization" to authValue)
    }

    private fun parseAtomFeed(xmlBody: String, baseUrl: String): AtomFeed? = runCatching {
        val parser = createSafeXmlPullParser(xmlBody)
        var event = parser.eventType
        var insideFeed = false
        var insideEntry = false
        var insideAuthor = false

        var feedTitle = ""
        var feedSubtitle = ""
        var feedAuthor = ""
        var feedIconUrl: String? = null
        val feedLinks = mutableListOf<AtomLink>()
        val feedCategories = mutableListOf<String>()
        val entries = mutableListOf<AtomEntry>()

        var entryId = ""
        var entryTitle = ""
        var entryAuthor = ""
        var entrySummary = ""
        var entryUpdatedMillis = 0L
        val entryLinks = mutableListOf<AtomLink>()
        val entryCategories = mutableListOf<String>()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    when {
                        tag == "feed" -> insideFeed = true
                        tag == "entry" -> {
                            insideEntry = true
                            entryId = ""
                            entryTitle = ""
                            entryAuthor = ""
                            entrySummary = ""
                            entryUpdatedMillis = 0L
                            entryLinks.clear()
                            entryCategories.clear()
                        }
                        tag == "author" -> insideAuthor = true
                        tag == "name" && insideAuthor -> {
                            val name = parser.nextText().trim()
                            if (insideEntry) {
                                if (entryAuthor.isEmpty()) entryAuthor = name
                            } else if (feedAuthor.isEmpty()) {
                                feedAuthor = name
                            }
                        }
                        tag == "title" -> {
                            val t = parser.nextText().trim()
                            if (insideEntry) entryTitle = t else if (insideFeed) feedTitle = t
                        }
                        tag == "subtitle" && insideFeed && !insideEntry -> {
                            feedSubtitle = parser.nextText().trim()
                        }
                        tag == "id" && insideEntry -> {
                            entryId = parser.nextText().trim()
                        }
                        (tag == "summary" || tag == "content") && insideEntry -> {
                            val txt = parser.nextText().trim()
                            if (txt.isNotEmpty() && entrySummary.isEmpty()) entrySummary = txt
                        }
                        tag == "updated" && insideEntry -> {
                            entryUpdatedMillis = parseIsoMillis(parser.nextText().trim())
                        }
                        tag == "icon" && insideFeed && !insideEntry -> {
                            val iconHref = parser.nextText().trim()
                            if (iconHref.isNotEmpty()) {
                                feedIconUrl = resolveRelativeUrl(baseUrl, iconHref)
                            }
                        }
                        tag == "category" -> {
                            val term = parser.getAttributeValue(null, "label")?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?: parser.getAttributeValue(null, "term")?.trim()
                            if (!term.isNullOrBlank()) {
                                if (insideEntry) entryCategories += term else if (insideFeed) feedCategories += term
                            }
                        }
                        tag == "link" -> {
                            val rawHref = parser.getAttributeValue(null, "href")?.trim().orEmpty()
                            if (rawHref.isNotEmpty()) {
                                val resolvedHref = resolveRelativeUrl(baseUrl, rawHref)
                                val rel = parser.getAttributeValue(null, "rel")?.trim().orEmpty()
                                val type = parser.getAttributeValue(null, "type")?.trim().orEmpty()
                                val pseCount = extractAttributeInt(parser, "count")
                                val link = AtomLink(
                                    href = resolvedHref,
                                    rel = rel,
                                    type = type,
                                    pseCount = pseCount
                                )
                                if (insideEntry) {
                                    entryLinks += link
                                } else if (insideFeed) {
                                    feedLinks += link
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    when (tag) {
                        "author" -> insideAuthor = false
                        "entry" -> {
                            if (insideEntry) {
                                entries += AtomEntry(
                                    id = entryId,
                                    title = entryTitle,
                                    author = entryAuthor.ifBlank { feedAuthor },
                                    summary = entrySummary,
                                    updatedMillis = entryUpdatedMillis,
                                    links = entryLinks.toList(),
                                    categories = entryCategories.distinct()
                                )
                                insideEntry = false
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (!insideFeed) null else AtomFeed(
            title = feedTitle,
            subtitle = feedSubtitle,
            author = feedAuthor,
            iconUrl = feedIconUrl ?: feedLinks.firstOrNull {
                it.rel.contains("image", ignoreCase = true) || it.rel.contains("cover", ignoreCase = true)
            }?.href,
            links = feedLinks,
            nextUrl = feedLinks.firstOrNull { it.rel.equals("next", ignoreCase = true) }?.href,
            categories = feedCategories.distinct(),
            entries = entries
        )
    }.getOrNull()

    private fun extractOpenSearchTemplate(xmlBody: String, baseUrl: String): String? = runCatching {
        val parser = createSafeXmlPullParser(xmlBody)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG &&
                parser.name?.equals("Url", ignoreCase = true) == true
            ) {
                val type = parser.getAttributeValue(null, "type").orEmpty()
                val template = parser.getAttributeValue(null, "template")?.trim().orEmpty()
                if (template.isNotEmpty() && (type.contains("atom", true) || type.isEmpty())) {
                    return@runCatching resolveRelativeUrl(baseUrl, template)
                }
            }
            event = parser.next()
        }
        null
    }.getOrNull()

    private fun createSafeXmlPullParser(xml: String): XmlPullParser {
        val parser = runCatching { android.util.Xml.newPullParser() }.getOrNull()
            ?: XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                }
                runCatching {
                    setFeature("http://xml.org/sax/features/external-general-entities", false)
                }
                runCatching {
                    setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                }
            }.newPullParser()
        runCatching {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        }
        runCatching {
            parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        parser.setInput(StringReader(xml.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))
        return parser
    }

    private fun extractAttributeInt(parser: XmlPullParser, localName: String): Int? {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i).equals(localName, ignoreCase = true)) {
                return parser.getAttributeValue(i)?.trim()?.toIntOrNull()
            }
        }
        return null
    }

    private fun resolveRelativeUrl(baseUrl: String, href: String): String =
        runCatching {
            java.net.URL(java.net.URL(baseUrl), href).toExternalForm()
        }.getOrElse {
            runCatching { URI(baseUrl).resolve(href).toString() }.getOrElse { href }
        }

    private fun extractChapterNumber(title: String): Double? {
        val match = CHAPTER_NUMBER_REGEX.find(title) ?: return null
        return match.groupValues.getOrNull(1)?.toDoubleOrNull()
    }

    private fun parseIsoMillis(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0L
        val normalized = trimmed.replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(normalized)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    private fun encodeBase64Utf8(input: String): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else -1
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else -1
            sb.append(BASE64_ALPHABET[b0 shr 2])
            val idx1 = ((b0 and 0x03) shl 4) or (if (b1 >= 0) (b1 shr 4) else 0)
            sb.append(BASE64_ALPHABET[idx1])
            if (b1 >= 0) {
                val idx2 = ((b1 and 0x0F) shl 2) or (if (b2 >= 0) (b2 shr 6) else 0)
                sb.append(BASE64_ALPHABET[idx2])
            } else {
                sb.append('=')
            }
            if (b2 >= 0) {
                sb.append(BASE64_ALPHABET[b2 and 0x3F])
            } else {
                sb.append('=')
            }
            i += 3
        }
        return sb.toString()
    }

    private data class AtomLink(
        val href: String,
        val rel: String,
        val type: String,
        val pseCount: Int?
    )

    private data class AtomEntry(
        val id: String,
        val title: String,
        val author: String,
        val summary: String,
        val updatedMillis: Long,
        val links: List<AtomLink>,
        val categories: List<String>
    )

    private data class AtomFeed(
        val title: String,
        val subtitle: String,
        val author: String,
        val iconUrl: String?,
        val links: List<AtomLink>,
        val nextUrl: String?,
        val categories: List<String>,
        val entries: List<AtomEntry>
    )

    companion object {
        private const val OPDS_ACCEPT_HEADER =
            "application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8"
        private const val PSE_KEY_PREFIX = "opds-pse:"
        private const val MAX_PSE_PAGES = 1000
        private const val BASE64_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        private val CHAPTER_NUMBER_REGEX =
            Regex("""(?i)(?:ch(?:apter)?|bab|ep(?:isode)?|#|vol\.?\s*\d+\s*[-:]?\s*)\.?\s*([0-9]+(?:\.[0-9]+)?)""")
    }
}
