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
import com.mangaflow.app.domain.source.HtmlSelectorConfig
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
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Declarative CSS selector HTML [MangaSourceConnector] backed by Jsoup for open, public web
 * catalogs. Supports sharing origin-scoped cookies from the interactive [InAppBrowserScreen]
 * when explicitly enabled (`useWebViewCookies = true`), and immediately aborts with
 * [SourceError.AccessBlocked] if a Cloudflare/Turnstile/CAPTCHA challenge gate is detected.
 */
class HtmlSelectorSourceConnector(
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
        connectorType = SourceConnectorType.HTML_SELECTOR,
        languageCode = languageCode,
        baseUrl = baseUrl,
        version = "1.0.0",
        description = "Open HTML CSS Selector preset connector (public sites & manual browser login).",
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
        val base = resolveBaseUrl(config)
            ?: return SourceAvailabilityStatus(
                state = SourceHealthState.ERROR,
                message = "Configure a valid HTTPS site URL"
            )

        val started = System.currentTimeMillis()
        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = base,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = HTML_ACCEPT_HEADER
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
                val doc = Jsoup.parse(response.data.body, base)
                detectDomAntiBotGate(doc)?.let { blockedReason ->
                    return SourceAvailabilityStatus(
                        state = SourceHealthState.BLOCKED,
                        latencyMillis = latency,
                        message = blockedReason
                    )
                }
                val selectorConfig = HtmlSelectorConfig.fromJsonOrDefault(config.connectorConfigJson)
                val matchedItems = selectSafely(doc, selectorConfig.searchItemSelector).size
                SourceAvailabilityStatus(
                    state = SourceHealthState.AVAILABLE,
                    latencyMillis = latency,
                    message = "HTML reachable (${latency}ms, $matchedItems catalog node(s))"
                )
            }
        }
    }

    override suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage> {
        val base = requireConfiguredBaseUrl(config)
        if (base is AppResult.Error) return base
        val normalizedBase = (base as AppResult.Success).data
        val selectorConfig = HtmlSelectorConfig.fromJsonOrDefault(config.connectorConfigJson)

        val page = query.page.coerceAtLeast(1)
        val searchUrl = renderSearchUrl(
            template = selectorConfig.searchUrlTemplate,
            baseUrl = normalizedBase,
            query = query.query.trim(),
            page = page
        )

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = searchUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = HTML_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val doc = Jsoup.parse((response as AppResult.Success).data.body, searchUrl)
        detectDomAntiBotGate(doc)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val itemElements = selectSafely(doc, selectorConfig.searchItemSelector)
        val limit = config.maxPageSize.coerceIn(1, 100)
        val items = ArrayList<CatalogMangaSummary>(itemElements.size.coerceAtMost(limit))
        val seenKeys = HashSet<String>()

        for (el in itemElements) {
            val rawLink = extractLinkUrl(el, selectorConfig.itemLinkSelector, searchUrl) ?: continue
            val validatedLink = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = rawLink,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validatedLink is AppResult.Error) continue
            val canonicalUrl = (validatedLink as AppResult.Success).data.toExternalForm()
            if (!seenKeys.add(canonicalUrl)) continue

            val title = extractText(el, selectorConfig.itemTitleSelector)
                ?.takeIf { it.isNotEmpty() }
                ?: el.text().trim()
            if (title.isEmpty()) continue

            val coverUrl = extractImageUrl(
                root = el,
                cssSelector = selectorConfig.itemCoverSelector,
                attrPriority = selectorConfig.coverAttr,
                baseUri = searchUrl,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )

            items += CatalogMangaSummary(
                identity = SourceMangaIdentity.of(metadata.sourceId, canonicalUrl),
                title = title,
                author = "",
                description = "",
                coverUrl = coverUrl,
                genres = emptyList()
            )
            if (items.size >= limit) break
        }

        val hasNext = selectorConfig.nextPageSelector.isNotBlank() &&
            selectSafely(doc, selectorConfig.nextPageSelector).isNotEmpty()

        return AppResult.Success(
            CatalogSearchPage(
                items = items,
                page = page,
                hasNextPage = hasNext
            )
        )
    }

    override suspend fun getMangaDetails(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<CatalogMangaDetails> {
        val targetUrlRes = resolveTargetUrl(sourceMangaKey, config)
        if (targetUrlRes is AppResult.Error) return targetUrlRes
        val targetUrl = (targetUrlRes as AppResult.Success).data
        val selectorConfig = HtmlSelectorConfig.fromJsonOrDefault(config.connectorConfigJson)

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = targetUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = HTML_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val doc = Jsoup.parse((response as AppResult.Success).data.body, targetUrl)
        detectDomAntiBotGate(doc)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val title = extractText(doc, selectorConfig.detailTitleSelector)
            ?.takeIf { it.isNotEmpty() }
            ?: doc.title().trim().takeIf { it.isNotEmpty() }
            ?: return SourceError.InvalidPayload(
                reason = "HTML page missing title matching '${selectorConfig.detailTitleSelector}'"
            ).toAppError()

        val author = extractText(doc, selectorConfig.detailAuthorSelector).orEmpty()
        val description = extractText(doc, selectorConfig.detailDescriptionSelector).orEmpty()
        val genres = selectSafely(doc, selectorConfig.detailGenreSelector)
            .mapNotNull { it.text().trim().takeIf(String::isNotEmpty) }
            .distinct()
        val coverUrl = extractImageUrl(
            root = doc,
            cssSelector = selectorConfig.detailCoverSelector,
            attrPriority = "${selectorConfig.coverAttr}|content",
            baseUri = targetUrl,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp
        )

        return AppResult.Success(
            CatalogMangaDetails(
                identity = SourceMangaIdentity.of(metadata.sourceId, targetUrl),
                title = title,
                author = author,
                description = description,
                coverUrl = coverUrl,
                genres = genres
            )
        )
    }

    override suspend fun getChapterList(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogChapter>> {
        val targetUrlRes = resolveTargetUrl(sourceMangaKey, config)
        if (targetUrlRes is AppResult.Error) return targetUrlRes
        val targetUrl = (targetUrlRes as AppResult.Success).data
        val selectorConfig = HtmlSelectorConfig.fromJsonOrDefault(config.connectorConfigJson)

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = targetUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = HTML_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val doc = Jsoup.parse((response as AppResult.Success).data.body, targetUrl)
        detectDomAntiBotGate(doc)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val elements = selectSafely(doc, selectorConfig.chapterItemSelector)
        val chapters = ArrayList<CatalogChapter>(elements.size)
        val seenKeys = HashSet<String>()

        for ((idx, el) in elements.withIndex()) {
            val rawLink = extractLinkUrl(el, selectorConfig.chapterLinkSelector, targetUrl) ?: continue
            val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = rawLink,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validated is AppResult.Error) continue
            val canonicalUrl = (validated as AppResult.Success).data.toExternalForm()
            if (!seenKeys.add(canonicalUrl)) continue

            val title = extractText(el, selectorConfig.chapterTitleSelector)
                ?.takeIf { it.isNotEmpty() }
                ?: el.text().trim().takeIf { it.isNotEmpty() }
                ?: "Chapter ${idx + 1}"

            val number = extractChapterNumber(title) ?: (idx + 1).toDouble()
            chapters += CatalogChapter(
                sourceChapterKey = canonicalUrl,
                chapterNumber = number,
                title = title,
                publishedAt = 0L,
                pageCount = 0,
                contentUrl = canonicalUrl
            )
        }

        return AppResult.Success(chapters.sortedBy { it.chapterNumber })
    }

    override suspend fun getPageList(
        sourceChapterKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogPage>> {
        val targetUrlRes = resolveTargetUrl(sourceChapterKey, config)
        if (targetUrlRes is AppResult.Error) return targetUrlRes
        val targetUrl = (targetUrlRes as AppResult.Success).data
        val selectorConfig = HtmlSelectorConfig.fromJsonOrDefault(config.connectorConfigJson)

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = targetUrl,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = HTML_ACCEPT_HEADER
        )
        if (response is AppResult.Error) return response

        val doc = Jsoup.parse((response as AppResult.Success).data.body, targetUrl)
        detectDomAntiBotGate(doc)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val imageElements = selectSafely(doc, selectorConfig.pageImageSelector)
        val pages = ArrayList<CatalogPage>(imageElements.size)
        val seenUrls = HashSet<String>()

        for (el in imageElements) {
            val rawImageUrl = readImageAttr(el, selectorConfig.pageImageAttr, targetUrl) ?: continue
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = rawImageUrl,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validated is AppResult.Error) continue
            val canonicalUrl = (validated as AppResult.Success).data.toExternalForm()
            if (!seenUrls.add(canonicalUrl)) continue

            pages += CatalogPage(
                index = pages.size,
                imageUrlOrUri = canonicalUrl
            )
        }

        if (pages.isEmpty()) {
            return SourceError.InvalidPayload(
                reason = "No readable page images matched selector '${selectorConfig.pageImageSelector}'"
            ).toAppError()
        }
        return AppResult.Success(pages)
    }

    private fun detectDomAntiBotGate(doc: Document): String? {
        val hasChallengeDom = doc.selectFirst(
            "form#challenge-form, .cf-turnstile, .g-recaptcha, .h-captcha, [data-sitekey]"
        ) != null
        if (hasChallengeDom) {
            return "Page contains an interactive CAPTCHA or anti-bot challenge; automatic scraping is disabled"
        }
        return null
    }

    private fun selectSafely(root: Element, selector: String): List<Element> {
        val trimmed = selector.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching { root.select(trimmed).toList() }.getOrDefault(emptyList())
    }

    private fun extractText(root: Element, selector: String): String? {
        val trimmed = selector.trim()
        if (trimmed.isEmpty()) return root.text().trim()
        return runCatching {
            val matched = root.selectFirst(trimmed)
            matched?.text()?.trim()?.takeIf { it.isNotEmpty() }
                ?: matched?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun extractLinkUrl(root: Element, selector: String, baseUri: String): String? {
        val targetEl = if (selector.isBlank()) {
            if (root.tagName().equals("a", ignoreCase = true) && root.hasAttr("href")) {
                root
            } else {
                root.selectFirst("a[href]")
            }
        } else {
            runCatching { root.selectFirst(selector.trim()) }.getOrNull()
        } ?: return null

        val rawHref = targetEl.absUrl("href").ifBlank { targetEl.attr("href") }.trim()
        if (rawHref.isEmpty()) return null
        return resolveRelativeUrl(baseUri, rawHref)
    }

    private fun extractImageUrl(
        root: Element,
        cssSelector: String,
        attrPriority: String,
        baseUri: String,
        allowLocalCleartextHttp: Boolean
    ): String? {
        val candidates = selectSafely(root, cssSelector)
        for (el in candidates) {
            val rawUrl = readImageAttr(el, attrPriority, baseUri) ?: continue
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = rawUrl,
                allowLocalCleartextHttp = allowLocalCleartextHttp
            )
            if (validated is AppResult.Success) {
                return validated.data.toExternalForm()
            }
        }
        return null
    }

    private fun readImageAttr(el: Element, attrPriority: String, baseUri: String): String? {
        val attrs = attrPriority.split('|').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        for (attr in attrs) {
            val abs = el.absUrl(attr).trim()
            if (abs.isNotEmpty()) return abs
            val raw = el.attr(attr).trim()
            if (raw.isNotEmpty() && !raw.startsWith("data:", ignoreCase = true)) {
                return resolveRelativeUrl(baseUri, raw)
            }
        }
        val fallbackSrc = el.absUrl("src").ifBlank { el.attr("src") }.trim()
        return fallbackSrc.takeIf { it.isNotEmpty() && !it.startsWith("data:", ignoreCase = true) }
            ?.let { resolveRelativeUrl(baseUri, it) }
    }

    private fun renderSearchUrl(
        template: String,
        baseUrl: String,
        query: String,
        page: Int
    ): String {
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val rendered = template
            .replace("{baseUrl}", baseUrl.trimEnd('/'))
            .replace("{query}", encodedQuery)
            .replace("{page}", page.toString())
        return if (rendered.startsWith("http://", true) || rendered.startsWith("https://", true)) {
            rendered
        } else {
            resolveRelativeUrl(baseUrl, rendered)
        }
    }

    private fun resolveRelativeUrl(baseUrl: String, href: String): String =
        runCatching { URI(baseUrl).resolve(href).toString() }.getOrElse { href }

    private fun requireConfiguredBaseUrl(config: SourceConfiguration): AppResult<String> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val base = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("HTML source '${metadata.name}' base URL is invalid")
                .toAppError()
        return AppResult.Success(base)
    }

    private fun resolveBaseUrl(config: SourceConfiguration): String? {
        val raw = config.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: metadata.baseUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        return when (
            val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = raw,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
        ) {
            is AppResult.Success -> validated.data.toExternalForm().trimEnd('/')
            is AppResult.Error -> null
        }
    }

    private fun resolveTargetUrl(rawKey: String, config: SourceConfiguration): AppResult<String> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val trimmed = rawKey.trim()
        val base = resolveBaseUrl(config).orEmpty()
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

    private fun buildAuthHeaders(config: SourceConfiguration): Map<String, String> =
        config.apiKeyHeader?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            val value = if (
                key.startsWith("Bearer ", ignoreCase = true) ||
                key.startsWith("Basic ", ignoreCase = true)
            ) {
                key
            } else {
                "Bearer $key"
            }
            mapOf("Authorization" to value)
        }.orEmpty()

    private fun extractChapterNumber(title: String): Double? {
        val match = CHAPTER_NUMBER_REGEX.find(title) ?: return null
        return match.groupValues.getOrNull(1)?.toDoubleOrNull()
    }

    companion object {
        private const val HTML_ACCEPT_HEADER =
            "text/html, application/xhtml+xml, application/xml;q=0.9, */*;q=0.8"
        private val CHAPTER_NUMBER_REGEX =
            Regex("""(?i)(?:ch(?:apter)?|bab|ep(?:isode)?|#)\.?\s*([0-9]+(?:\.[0-9]+)?)""")
    }
}
