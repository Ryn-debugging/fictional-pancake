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
import com.mangaflow.app.domain.source.CustomJsonMappingConfig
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Declarative dot-path JSON mapper [MangaSourceConnector] allowing open JSON APIs to be
 * adapted via [CustomJsonMappingConfig] without custom code or reflection.
 */
class CustomJsonMappingConnector(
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
        connectorType = SourceConnectorType.CUSTOM_JSON,
        languageCode = languageCode,
        baseUrl = baseUrl,
        version = "1.0.0",
        description = "Declarative Custom JSON field-mapping source connector.",
        supportsSearch = true,
        supportsFilters = false,
        isBuiltIn = false
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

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
                message = "Configure a valid HTTPS or opt-in LAN HTTP base URL"
            )
        val mapping = when (val parsed = CustomJsonMappingConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> {
                return SourceAvailabilityStatus(
                    state = SourceHealthState.INVALID_RESPONSE,
                    message = parsed.message
                )
            }
            is AppResult.Success -> parsed.data
        }
        val url = renderTemplate(
            template = mapping.healthEndpointTemplate,
            baseUrl = base,
            limit = config.maxPageSize
        )
        val started = System.currentTimeMillis()
        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = url,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = "application/json"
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
                val validJson = runCatching { json.parseToJsonElement(response.data.body) }.isSuccess
                if (validJson) {
                    SourceAvailabilityStatus(
                        state = SourceHealthState.AVAILABLE,
                        latencyMillis = latency,
                        message = "Custom JSON endpoint reachable (${latency}ms)"
                    )
                } else {
                    SourceAvailabilityStatus(
                        state = SourceHealthState.INVALID_RESPONSE,
                        latencyMillis = latency,
                        message = "Health check endpoint did not return valid JSON"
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
        val mapping = when (val parsed = CustomJsonMappingConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

        val limit = config.maxPageSize.coerceIn(1, 100)
        val page = query.page.coerceAtLeast(1)
        val url = renderTemplate(
            template = mapping.searchEndpointTemplate,
            baseUrl = normalizedBase,
            query = query.query.trim(),
            page = page,
            limit = limit
        )

        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = url,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJson((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("Custom JSON search response is invalid JSON")
                .toAppError()

        val itemsArray = traversePath(root, mapping.itemsPath) as? JsonArray
            ?: return SourceError.InvalidPayload(
                reason = "Custom JSON search payload missing array at '${mapping.itemsPath}'"
            ).toAppError()

        val items = ArrayList<CatalogMangaSummary>(itemsArray.size.coerceAtMost(limit))
        for (elem in itemsArray) {
            val itemObj = elem as? JsonObject ?: continue
            val key = readString(itemObj, mapping.mangaKeyField)
                ?: continue
            val title = readString(itemObj, mapping.mangaTitleField)
                ?: continue
            val cover = resolveAndValidateAssetUrl(
                raw = readString(itemObj, mapping.coverUrlField),
                baseUrl = normalizedBase,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            items += CatalogMangaSummary(
                identity = SourceMangaIdentity.of(metadata.sourceId, key),
                title = title,
                author = readString(itemObj, mapping.mangaAuthorField).orEmpty(),
                description = readString(itemObj, mapping.mangaDescriptionField).orEmpty(),
                coverUrl = cover,
                genres = readStringList(itemObj, mapping.genresField)
            )
            if (items.size >= limit) break
        }

        val hasNext = readBoolean(root, mapping.hasNextPageField) ?: false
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
        val trimmedKey = sourceMangaKey.trim()
        if (trimmedKey.isEmpty()) {
            return SourceError.InvalidPayload("Manga key cannot be blank").toAppError()
        }
        val base = requireConfiguredBaseUrl(config)
        if (base is AppResult.Error) return base
        val normalizedBase = (base as AppResult.Success).data
        val mapping = when (val parsed = CustomJsonMappingConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

        val url = renderTemplate(
            template = mapping.detailsEndpointTemplate,
            baseUrl = normalizedBase,
            mangaKey = trimmedKey
        )
        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = url,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJson((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("Custom JSON details response is invalid JSON")
                .toAppError()
        val detailObj = (root as? JsonObject)?.get("data") as? JsonObject
            ?: root as? JsonObject
            ?: return SourceError.InvalidPayload("Custom JSON details payload must be a JSON object")
                .toAppError()

        val title = readString(detailObj, mapping.mangaTitleField)
            ?: return SourceError.InvalidPayload(
                reason = "Custom JSON details missing title field '${mapping.mangaTitleField}'"
            ).toAppError()
        val resolvedKey = readString(detailObj, mapping.mangaKeyField) ?: trimmedKey
        val cover = resolveAndValidateAssetUrl(
            raw = readString(detailObj, mapping.coverUrlField),
            baseUrl = normalizedBase,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp
        )

        return AppResult.Success(
            CatalogMangaDetails(
                identity = SourceMangaIdentity.of(metadata.sourceId, resolvedKey),
                title = title,
                author = readString(detailObj, mapping.mangaAuthorField).orEmpty(),
                description = readString(detailObj, mapping.mangaDescriptionField).orEmpty(),
                coverUrl = cover,
                genres = readStringList(detailObj, mapping.genresField)
            )
        )
    }

    override suspend fun getChapterList(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogChapter>> {
        val trimmedKey = sourceMangaKey.trim()
        if (trimmedKey.isEmpty()) {
            return SourceError.InvalidPayload("Manga key cannot be blank").toAppError()
        }
        val base = requireConfiguredBaseUrl(config)
        if (base is AppResult.Error) return base
        val normalizedBase = (base as AppResult.Success).data
        val mapping = when (val parsed = CustomJsonMappingConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

        val url = renderTemplate(
            template = mapping.chaptersEndpointTemplate,
            baseUrl = normalizedBase,
            mangaKey = trimmedKey
        )
        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = url,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJson((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("Custom JSON chapter response is invalid JSON")
                .toAppError()
        val chaptersArray = traversePath(root, mapping.chaptersListPath) as? JsonArray
            ?: return SourceError.InvalidPayload(
                reason = "Custom JSON chapter payload missing array at '${mapping.chaptersListPath}'"
            ).toAppError()

        val chapters = ArrayList<CatalogChapter>(chaptersArray.size)
        for ((idx, elem) in chaptersArray.withIndex()) {
            val chObj = elem as? JsonObject ?: continue
            val chKey = readString(chObj, mapping.chapterKeyField) ?: continue
            val chTitle = readString(chObj, mapping.chapterTitleField) ?: "Chapter ${idx + 1}"
            val chNum = readDouble(chObj, mapping.chapterNumberField) ?: (idx + 1).toDouble()
            val contentUrl = resolveAndValidateAssetUrl(
                raw = readString(chObj, mapping.chapterUrlField),
                baseUrl = normalizedBase,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            ).orEmpty()

            chapters += CatalogChapter(
                sourceChapterKey = chKey,
                chapterNumber = chNum,
                title = chTitle,
                publishedAt = 0L,
                pageCount = 0,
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
        val base = requireConfiguredBaseUrl(config)
        if (base is AppResult.Error) return base
        val normalizedBase = (base as AppResult.Success).data
        val mapping = when (val parsed = CustomJsonMappingConfig.parse(config.connectorConfigJson)) {
            is AppResult.Error -> return parsed
            is AppResult.Success -> parsed.data
        }

        val url = renderTemplate(
            template = mapping.pagesEndpointTemplate,
            baseUrl = normalizedBase,
            chapterKey = trimmedKey
        )
        val response = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = url,
            headers = buildAuthHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJson((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("Custom JSON pages response is invalid JSON")
                .toAppError()
        val pagesArray = traversePath(root, mapping.pagesListPath) as? JsonArray
            ?: return SourceError.InvalidPayload(
                reason = "Custom JSON pages payload missing array at '${mapping.pagesListPath}'"
            ).toAppError()

        val pages = ArrayList<CatalogPage>(pagesArray.size)
        for ((idx, elem) in pagesArray.withIndex()) {
            val rawUrl = when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.trim()
                is JsonObject -> readString(elem, mapping.pageUrlField)
                else -> null
            } ?: return SourceError.InvalidPayload("Page entry #$idx missing URL at '${mapping.pageUrlField}'")
                .toAppError()

            val absolute = resolveRelativeUrl(normalizedBase, rawUrl)
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = absolute,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validated is AppResult.Error) {
                return SourceError.InvalidPayload("Page #$idx rejected: ${validated.message}")
                    .toAppError()
            }
            pages += CatalogPage(
                index = idx,
                imageUrlOrUri = (validated as AppResult.Success).data.toExternalForm()
            )
        }
        return AppResult.Success(pages)
    }

    private fun renderTemplate(
        template: String,
        baseUrl: String,
        query: String = "",
        page: Int = 1,
        limit: Int = 20,
        mangaKey: String = "",
        chapterKey: String = ""
    ): String {
        val resolved = template
            .replace("{baseUrl}", baseUrl.trimEnd('/'))
            .replace("{query}", URLEncoder.encode(query, StandardCharsets.UTF_8.name()))
            .replace("{page}", page.toString())
            .replace("{limit}", limit.toString())
            .replace("{mangaKey}", encodeKeyIfRelative(mangaKey))
            .replace("{chapterKey}", encodeKeyIfRelative(chapterKey))
        return if (resolved.startsWith("http://", true) || resolved.startsWith("https://", true)) {
            resolved
        } else {
            resolveRelativeUrl(baseUrl, resolved)
        }
    }

    private fun encodeKeyIfRelative(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
    }

    private fun traversePath(root: JsonElement?, rawPath: String): JsonElement? {
        val path = rawPath.trim()
        if (path.isEmpty() || path == ".") return root
        var current: JsonElement? = root
        for (segment in path.split('.')) {
            val part = segment.trim()
            if (part.isEmpty()) continue
            current = when (current) {
                is JsonObject -> current[part]
                is JsonArray -> part.toIntOrNull()?.let { idx -> current.getOrNull(idx) }
                else -> null
            } ?: return null
        }
        return current
    }

    private fun readString(root: JsonObject, path: String): String? {
        val elem = traversePath(root, path) as? JsonPrimitive ?: return null
        return elem.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun readDouble(root: JsonObject, path: String): Double? {
        val elem = traversePath(root, path) as? JsonPrimitive ?: return null
        return elem.doubleOrNull ?: elem.contentOrNull?.trim()?.toDoubleOrNull()
    }

    private fun readBoolean(root: JsonElement, path: String): Boolean? {
        if (path.isBlank()) return null
        val elem = traversePath(root, path) as? JsonPrimitive ?: return null
        return elem.booleanOrNull
    }

    private fun readStringList(root: JsonObject, path: String): List<String> {
        val elem = traversePath(root, path) ?: return emptyList()
        return when (elem) {
            is JsonArray -> elem.mapNotNull { item ->
                when (item) {
                    is JsonPrimitive -> item.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    is JsonObject -> item["name"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    else -> null
                }
            }.distinct()
            is JsonPrimitive -> elem.contentOrNull?.split(',')?.mapNotNull {
                it.trim().takeIf(String::isNotEmpty)
            }?.distinct().orEmpty()
            else -> emptyList()
        }
    }

    private fun resolveAndValidateAssetUrl(
        raw: String?,
        baseUrl: String,
        allowLocalCleartextHttp: Boolean
    ): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val resolved = resolveRelativeUrl(baseUrl, trimmed)
        return when (
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = resolved,
                allowLocalCleartextHttp = allowLocalCleartextHttp
            )
        ) {
            is AppResult.Success -> validated.data.toExternalForm()
            is AppResult.Error -> null
        }
    }

    private fun resolveRelativeUrl(baseUrl: String, href: String): String =
        runCatching { URI(baseUrl).resolve(href).toString() }.getOrElse { href }

    private fun requireConfiguredBaseUrl(config: SourceConfiguration): AppResult<String> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val base = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("Custom JSON source '${metadata.name}' base URL is invalid")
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

    private fun parseJson(raw: String): JsonElement? =
        runCatching { json.parseToJsonElement(raw) }.getOrNull()
}
