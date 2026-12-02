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
import org.jsoup.select.Selector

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

        val selectorConfig = when (val parsed = HtmlSelectorConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> {
                return SourceAvailabilityStatus(
                    state = SourceHealthState.INVALID_RESPONSE,
                    message = parsed.message
                )
            }
            is AppResult.Success -> parsed.data
        }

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
                detectDomAntiBotGate(doc, selectorConfig.searchItemSelector)?.let { blockedReason ->
                    return SourceAvailabilityStatus(
                        state = SourceHealthState.BLOCKED,
                        latencyMillis = latency,
                        message = blockedReason
                    )
                }
                when (val matchedRes = selectElementsStrict(doc, selectorConfig.searchItemSelector, "searchItemSelector")) {
                    is AppResult.Error -> SourceAvailabilityStatus(
                        state = SourceHealthState.INVALID_RESPONSE,
                        latencyMillis = latency,
                        message = matchedRes.message
                    )
                    is AppResult.Success -> SourceAvailabilityStatus(
                        state = SourceHealthState.AVAILABLE,
                        latencyMillis = latency,
                        message = "HTML reachable (${latency}ms, ${matchedRes.data.size} catalog node(s))"
                    )
                }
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
        val selectorConfig = when (val parsed = HtmlSelectorConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

        val page = query.page.coerceAtLeast(1)
        val trimmedQuery = query.query.trim()
        val isBrowseRequest = trimmedQuery.isEmpty()
        val primaryTemplate = if (isBrowseRequest) {
            selectorConfig.browseUrlTemplate.trim().ifEmpty { "{baseUrl}" }
        } else {
            selectorConfig.searchUrlTemplate
        }

        var activeTemplate = primaryTemplate
        var searchUrl = renderSearchUrl(
            template = activeTemplate,
            baseUrl = normalizedBase,
            query = trimmedQuery,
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

        var doc = Jsoup.parse((response as AppResult.Success).data.body, searchUrl)
        detectDomAntiBotGate(doc, selectorConfig.searchItemSelector)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        var itemElements = when (
            val itemsRes = selectElementsStrict(doc, selectorConfig.searchItemSelector, "searchItemSelector")
        ) {
            is AppResult.Error -> return itemsRes
            is AppResult.Success -> itemsRes.data
        }

        // If homepage browse yielded no catalog items and searchUrlTemplate differs, try searchUrlTemplate as fallback
        if (isBrowseRequest && itemElements.isEmpty() && activeTemplate != selectorConfig.searchUrlTemplate) {
            val fallbackUrl = renderSearchUrl(
                template = selectorConfig.searchUrlTemplate,
                baseUrl = normalizedBase,
                query = "",
                page = page
            )
            val fallbackResponse = httpTransport.executeAuthorizedGet(
                sourceId = metadata.sourceId,
                url = fallbackUrl,
                headers = buildAuthHeaders(config),
                timeoutMillis = config.timeoutMillis,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                attachWebCookies = config.useWebViewCookies,
                acceptHeader = HTML_ACCEPT_HEADER
            )
            if (fallbackResponse is AppResult.Success) {
                val fallbackDoc = Jsoup.parse(fallbackResponse.data.body, fallbackUrl)
                if (detectDomAntiBotGate(fallbackDoc, selectorConfig.searchItemSelector) == null) {
                    val fallbackItems = selectElementsStrict(
                        fallbackDoc,
                        selectorConfig.searchItemSelector,
                        "searchItemSelector"
                    )
                    if (fallbackItems is AppResult.Success && fallbackItems.data.isNotEmpty()) {
                        activeTemplate = selectorConfig.searchUrlTemplate
                        searchUrl = fallbackUrl
                        doc = fallbackDoc
                        itemElements = fallbackItems.data
                    }
                }
            }
        }
        val limit = config.maxPageSize.coerceIn(1, 100)
        val items = ArrayList<CatalogMangaSummary>(itemElements.size.coerceAtMost(limit))
        val seenKeys = HashSet<String>()

        for (el in itemElements) {
            val rawLink = when (
                val linkRes = extractLinkUrlStrict(el, selectorConfig.itemLinkSelector, searchUrl, "itemLinkSelector")
            ) {
                is AppResult.Error -> return linkRes
                is AppResult.Success -> linkRes.data ?: continue
            }
            val validatedLink = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = rawLink,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validatedLink is AppResult.Error) continue
            val canonicalUrl = (validatedLink as AppResult.Success).data.toExternalForm()
            if (!seenKeys.add(canonicalUrl)) continue

            val title = when (
                val titleRes = extractTextStrict(el, selectorConfig.itemTitleSelector, "itemTitleSelector")
            ) {
                is AppResult.Error -> return titleRes
                is AppResult.Success -> titleRes.data?.takeIf { it.isNotEmpty() } ?: el.text().trim()
            }
            if (title.isEmpty()) continue

            val coverUrl = when (
                val coverRes = extractImageUrlStrict(
                    root = el,
                    cssSelector = selectorConfig.itemCoverSelector,
                    attrPriority = selectorConfig.coverAttr,
                    baseUri = searchUrl,
                    allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                    fieldName = "itemCoverSelector"
                )
            ) {
                is AppResult.Error -> return coverRes
                is AppResult.Success -> coverRes.data
            }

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

        val supportsPagination = activeTemplate.contains("{page}")
        val hasNext = if (supportsPagination && selectorConfig.nextPageSelector.isNotBlank()) {
            when (
                val nextRes = selectElementsStrict(doc, selectorConfig.nextPageSelector, "nextPageSelector")
            ) {
                is AppResult.Error -> return nextRes
                is AppResult.Success -> nextRes.data.isNotEmpty()
            }
        } else {
            false
        }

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
        val selectorConfig = when (val parsed = HtmlSelectorConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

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
        detectDomAntiBotGate(doc, selectorConfig.detailTitleSelector)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val extractedTitle = when (
            val titleRes = extractTextStrict(doc, selectorConfig.detailTitleSelector, "detailTitleSelector")
        ) {
            is AppResult.Error -> return titleRes
            is AppResult.Success -> titleRes.data
        }
        val title = extractedTitle?.takeIf { it.isNotEmpty() }
            ?: doc.title().trim().takeIf { it.isNotEmpty() }
            ?: return SourceError.InvalidPayload(
                reason = "HTML page missing title matching '${selectorConfig.detailTitleSelector}'"
            ).toAppError()

        val author = when (
            val authorRes = extractTextStrict(doc, selectorConfig.detailAuthorSelector, "detailAuthorSelector")
        ) {
            is AppResult.Error -> return authorRes
            is AppResult.Success -> authorRes.data.orEmpty()
        }
        val description = when (
            val descRes = extractTextStrict(doc, selectorConfig.detailDescriptionSelector, "detailDescriptionSelector")
        ) {
            is AppResult.Error -> return descRes
            is AppResult.Success -> descRes.data.orEmpty()
        }
        val genreElements = when (
            val genreRes = selectElementsStrict(doc, selectorConfig.detailGenreSelector, "detailGenreSelector")
        ) {
            is AppResult.Error -> return genreRes
            is AppResult.Success -> genreRes.data
        }
        val genres = genreElements
            .mapNotNull { it.text().trim().takeIf(String::isNotEmpty) }
            .distinct()
        val coverUrl = when (
            val coverRes = extractImageUrlStrict(
                root = doc,
                cssSelector = selectorConfig.detailCoverSelector,
                attrPriority = "${selectorConfig.coverAttr}|content",
                baseUri = targetUrl,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                fieldName = "detailCoverSelector"
            )
        ) {
            is AppResult.Error -> return coverRes
            is AppResult.Success -> coverRes.data
        }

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
        val selectorConfig = when (val parsed = HtmlSelectorConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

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
        detectDomAntiBotGate(doc, selectorConfig.chapterItemSelector)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val elements = when (
            val chRes = selectElementsStrict(doc, selectorConfig.chapterItemSelector, "chapterItemSelector")
        ) {
            is AppResult.Error -> return chRes
            is AppResult.Success -> chRes.data
        }
        val chapters = ArrayList<CatalogChapter>(elements.size)
        val seenKeys = HashSet<String>()

        for ((idx, el) in elements.withIndex()) {
            val rawLink = when (
                val linkRes = extractLinkUrlStrict(el, selectorConfig.chapterLinkSelector, targetUrl, "chapterLinkSelector")
            ) {
                is AppResult.Error -> return linkRes
                is AppResult.Success -> linkRes.data ?: continue
            }
            val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = rawLink,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validated is AppResult.Error) continue
            val canonicalUrl = (validated as AppResult.Success).data.toExternalForm()
            if (!seenKeys.add(canonicalUrl)) continue

            val title = when (
                val titleRes = extractTextStrict(el, selectorConfig.chapterTitleSelector, "chapterTitleSelector")
            ) {
                is AppResult.Error -> return titleRes
                is AppResult.Success -> titleRes.data?.takeIf { it.isNotEmpty() }
                    ?: el.text().trim().takeIf { it.isNotEmpty() }
                    ?: "Chapter ${idx + 1}"
            }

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
        val selectorConfig = when (val parsed = HtmlSelectorConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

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
        detectDomAntiBotGate(doc, selectorConfig.pageImageSelector)?.let { blockedReason ->
            return SourceError.AccessBlocked(reason = blockedReason).toAppError()
        }

        val imageElements = when (
            val imgRes = selectElementsStrict(doc, selectorConfig.pageImageSelector, "pageImageSelector")
        ) {
            is AppResult.Error -> return imgRes
            is AppResult.Success -> imgRes.data
        }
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

    private fun detectDomAntiBotGate(
        doc: Document,
        expectedContentSelector: String = ""
    ): String? {
        val hasChallengeForm = doc.selectFirst(
            "form#challenge-form, #cf-challenge-running, form[action*='__cf_chl'], .cf-browser-verification"
        ) != null
        if (hasChallengeForm) {
            return "Page contains an interactive CAPTCHA or anti-bot challenge; automatic scraping is disabled"
        }

        val hasCaptchaWidget = doc.selectFirst(
            ".cf-turnstile, .g-recaptcha, .h-captcha, [data-sitekey]"
        ) != null
        if (!hasCaptchaWidget) {
            return null
        }

        val hasExpectedContent = expectedContentSelector.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { selector -> runCatching { doc.selectFirst(selector) != null }.getOrDefault(false) } == true
        if (hasExpectedContent) {
            return null
        }

        val textSample = (doc.title() + " " + doc.body()?.text().orEmpty().take(2_048)).lowercase()
        val hasInterstitialPhrasing = DOM_INTERSTITIAL_GATE_PHRASES.any { phrase ->
            textSample.contains(phrase)
        }
        if (hasInterstitialPhrasing) {
            return "Page contains an interactive CAPTCHA or anti-bot challenge; automatic scraping is disabled"
        }
        return null
    }

    private fun selectElementsStrict(
        root: Element,
        selector: String,
        fieldName: String
    ): AppResult<List<Element>> {
        val trimmed = selector.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        return try {
            AppResult.Success(root.select(trimmed).toList())
        } catch (e: Selector.SelectorParseException) {
            SourceError.InvalidPayload(
                reason = "Invalid CSS selector for '$fieldName' ('$selector'): ${e.message ?: "syntax error"}"
            ).toAppError(cause = e)
        } catch (e: IllegalArgumentException) {
            SourceError.InvalidPayload(
                reason = "Invalid CSS selector for '$fieldName' ('$selector'): ${e.message ?: "syntax error"}"
            ).toAppError(cause = e)
        }
    }

    private fun extractTextStrict(
        root: Element,
        selector: String,
        fieldName: String
    ): AppResult<String?> {
        val trimmed = selector.trim()
        if (trimmed.isEmpty()) return AppResult.Success(root.text().trim())
        return try {
            val matched = root.selectFirst(trimmed)
            val text = matched?.text()?.trim()?.takeIf { it.isNotEmpty() }
                ?: matched?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
            AppResult.Success(text)
        } catch (e: Selector.SelectorParseException) {
            SourceError.InvalidPayload(
                reason = "Invalid CSS selector for '$fieldName' ('$selector'): ${e.message ?: "syntax error"}"
            ).toAppError(cause = e)
        } catch (e: IllegalArgumentException) {
            SourceError.InvalidPayload(
                reason = "Invalid CSS selector for '$fieldName' ('$selector'): ${e.message ?: "syntax error"}"
            ).toAppError(cause = e)
        }
    }

    private fun extractLinkUrlStrict(
        root: Element,
        selector: String,
        baseUri: String,
        fieldName: String
    ): AppResult<String?> {
        val targetEl = if (selector.isBlank()) {
            if (root.tagName().equals("a", ignoreCase = true) && root.hasAttr("href")) {
                root
            } else {
                root.selectFirst("a[href]")
            }
        } else {
            try {
                root.selectFirst(selector.trim())
            } catch (e: Selector.SelectorParseException) {
                return SourceError.InvalidPayload(
                    reason = "Invalid CSS selector for '$fieldName' ('$selector'): ${e.message ?: "syntax error"}"
                ).toAppError(cause = e)
            } catch (e: IllegalArgumentException) {
                return SourceError.InvalidPayload(
                    reason = "Invalid CSS selector for '$fieldName' ('$selector'): ${e.message ?: "syntax error"}"
                ).toAppError(cause = e)
            }
        } ?: return AppResult.Success(null)

        val rawHref = targetEl.absUrl("href").ifBlank { targetEl.attr("href") }.trim()
        if (rawHref.isEmpty()) return AppResult.Success(null)
        return AppResult.Success(resolveRelativeUrl(baseUri, rawHref))
    }

    private fun extractImageUrlStrict(
        root: Element,
        cssSelector: String,
        attrPriority: String,
        baseUri: String,
        allowLocalCleartextHttp: Boolean,
        fieldName: String
    ): AppResult<String?> {
        val candidates = when (val res = selectElementsStrict(root, cssSelector, fieldName)) {
            is AppResult.Error -> return res
            is AppResult.Success -> res.data
        }
        for (el in candidates) {
            val rawUrl = readImageAttr(el, attrPriority, baseUri) ?: continue
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = rawUrl,
                allowLocalCleartextHttp = allowLocalCleartextHttp
            )
            if (validated is AppResult.Success) {
                return AppResult.Success(validated.data.toExternalForm())
            }
        }
        return AppResult.Success(null)
    }

    private fun readImageAttr(el: Element, attrPriority: String, baseUri: String): String? {
        val attrs = attrPriority.split('|').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        for (attr in attrs) {
            val abs = el.absUrl(attr).trim()
            if (abs.isNotEmpty() && !abs.startsWith("data:", ignoreCase = true)) {
                val candidate = if (attr.endsWith("srcset", ignoreCase = true)) {
                    abs.substringBefore(',').trim().substringBefore(' ').trim()
                } else {
                    abs
                }
                if (candidate.isNotEmpty() && !candidate.startsWith("data:", ignoreCase = true)) {
                    return candidate
                }
            }
            val raw = el.attr(attr).trim()
            if (raw.isNotEmpty() && !raw.startsWith("data:", ignoreCase = true)) {
                val candidate = if (attr.endsWith("srcset", ignoreCase = true)) {
                    raw.substringBefore(',').trim().substringBefore(' ').trim()
                } else {
                    raw
                }
                if (candidate.isNotEmpty() && !candidate.startsWith("data:", ignoreCase = true)) {
                    return resolveRelativeUrl(baseUri, candidate)
                }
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
        private val DOM_INTERSTITIAL_GATE_PHRASES = listOf(
            "verify you are human",
            "checking your browser",
            "just a moment",
            "attention required",
            "security check",
            "complete the captcha"
        )
    }
}
