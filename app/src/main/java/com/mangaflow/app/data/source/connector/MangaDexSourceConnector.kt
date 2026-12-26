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
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Official MangaDex REST API v5 [MangaSourceConnector] (`https://api.mangadex.org`).
 * Reads public manga metadata, covers (`uploads.mangadex.org`), chapter feeds, and
 * At-Home image server URLs strictly through [SourceHttpTransport] security controls.
 */
class MangaDexSourceConnector(
    sourceId: String = DEFAULT_SOURCE_ID,
    sourceName: String = "MangaDex",
    baseUrl: String? = DEFAULT_BASE_URL,
    languageCode: String = "multi",
    private val httpTransport: SourceHttpTransport,
    private val rateLimiter: com.mangaflow.app.data.source.network.SourceRateLimiter =
        com.mangaflow.app.data.source.network.SourceRateLimiter.Shared,
    private val minRequestIntervalMillis: Long = DEFAULT_MIN_REQUEST_INTERVAL_MS
) : MangaSourceConnector {

    override val metadata: SourceMetadata = SourceMetadata(
        sourceId = sourceId,
        name = sourceName,
        kind = SourceKind.AUTHORIZED_REMOTE,
        connectorType = SourceConnectorType.MANGADEX_API,
        languageCode = languageCode,
        baseUrl = baseUrl,
        version = "5.0.0",
        description = "Official MangaDex REST API v5 public catalog connector.",
        supportsSearch = true,
        supportsFilters = true,
        isBuiltIn = false
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private suspend fun performThrottledGet(
        url: String,
        config: SourceConfiguration,
        acceptHeader: String
    ): AppResult<com.mangaflow.app.data.source.network.SourceHttpResponse> {
        rateLimiter.acquire(metadata.sourceId, minRequestIntervalMillis)
        return httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = url,
            headers = buildHeaders(config),
            timeoutMillis = config.timeoutMillis,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            attachWebCookies = config.useWebViewCookies,
            acceptHeader = acceptHeader
        )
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
                message = "Configure a valid HTTPS URL (e.g. $DEFAULT_BASE_URL)"
            )

        val started = System.currentTimeMillis()
        val response = performThrottledGet(
            url = "$base/ping",
            config = config,
            acceptHeader = "text/plain, application/json, */*"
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
                val trimmed = response.data.body.trim()
                val healthy = trimmed.equals("pong", ignoreCase = true) ||
                    trimmed.contains("\"result\":\"ok\"", ignoreCase = true) ||
                    trimmed.contains("\"status\":\"ok\"", ignoreCase = true)
                if (healthy) {
                    SourceAvailabilityStatus(
                        state = SourceHealthState.AVAILABLE,
                        latencyMillis = latency,
                        message = "Connected (${latency}ms)"
                    )
                } else {
                    SourceAvailabilityStatus(
                        state = SourceHealthState.INVALID_RESPONSE,
                        latencyMillis = latency,
                        message = "Unexpected MangaDex /ping response"
                    )
                }
            }
        }
    }

    override suspend fun getFilterMetadata(
        config: SourceConfiguration
    ): com.mangaflow.app.domain.source.SourceFilterMetadata =
        com.mangaflow.app.domain.source.SourceFilterMetadata(
            genres = MANGADEX_GENRE_TAGS.map { (name, id) ->
                com.mangaflow.app.domain.source.GenreOption(
                    id = id,
                    name = name,
                    supportsExclude = true
                )
            },
            statuses = MANGADEX_STATUS_OPTIONS.map { (id, name) ->
                com.mangaflow.app.domain.source.StatusOption(id = id, name = name)
            },
            supportsGenreExclude = true
        )

    override suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage> {
        val base = requireConfiguredBaseUrl(config)
        if (base is AppResult.Error) return base
        val normalizedBase = (base as AppResult.Success).data

        val page = query.page.coerceAtLeast(1)
        val limit = config.maxPageSize.coerceIn(1, 50)
        val offset = (page - 1) * limit

        val url = buildString {
            append("$normalizedBase/manga")
            append("?limit=").append(limit)
            append("&offset=").append(offset)
            append("&includes[]=cover_art")
            append("&includes[]=author")
            append("&contentRating[]=safe")
            append("&contentRating[]=suggestive")
            when (query.sortBy) {
                com.mangaflow.app.domain.source.SourceBrowseSort.POPULAR ->
                    append("&order[followedCount]=desc")
                com.mangaflow.app.domain.source.SourceBrowseSort.LATEST ->
                    append("&order[latestUploadedChapter]=desc")
            }
            val trimmedQuery = query.query.trim()
            if (trimmedQuery.isNotEmpty()) {
                append("&title=").append(URLEncoder.encode(trimmedQuery, StandardCharsets.UTF_8.name()))
            }
            query.includedGenres
                .mapNotNull { resolveMangaDexTagUuid(it) }
                .distinct()
                .forEach { tagUuid ->
                    append("&includedTags[]=").append(URLEncoder.encode(tagUuid, StandardCharsets.UTF_8.name()))
                }
            query.excludedGenres
                .mapNotNull { resolveMangaDexTagUuid(it) }
                .distinct()
                .forEach { tagUuid ->
                    append("&excludedTags[]=").append(URLEncoder.encode(tagUuid, StandardCharsets.UTF_8.name()))
                }
            resolveMangaDexStatusParam(query.statusFilterName)?.let { statusParam ->
                append("&status[]=").append(URLEncoder.encode(statusParam, StandardCharsets.UTF_8.name()))
            }
        }

        val response = performThrottledGet(
            url = url,
            config = config,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJsonObject((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("MangaDex search payload is not a valid JSON object")
                .toAppError()

        val dataArray = root["data"] as? JsonArray
            ?: return SourceError.InvalidPayload("MangaDex search payload missing 'data' array")
                .toAppError()

        val items = ArrayList<CatalogMangaSummary>(dataArray.size)
        for (element in dataArray) {
            val obj = element as? JsonObject ?: continue
            val mapped = mapMangaObject(
                obj = obj,
                preferredLang = metadata.languageCode,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                coverWidthPx = 256
            ) ?: continue
            items += CatalogMangaSummary(
                identity = mapped.identity,
                title = mapped.title,
                author = mapped.author,
                description = mapped.description,
                coverUrl = mapped.coverUrl,
                genres = mapped.genres,
                statusLabel = mapped.statusLabel
            )
            if (items.size >= limit) break
        }

        val total = root["total"]?.jsonPrimitive?.intOrNull ?: items.size
        val hasNext = (offset + items.size) < total && items.isNotEmpty()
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

        val encodedKey = URLEncoder.encode(trimmedKey, StandardCharsets.UTF_8.name())
        val url = "$normalizedBase/manga/$encodedKey?includes[]=cover_art&includes[]=author&includes[]=artist"
        val response = performThrottledGet(
            url = url,
            config = config,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJsonObject((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("MangaDex detail payload is not valid JSON")
                .toAppError()
        val dataObj = root["data"] as? JsonObject
            ?: return SourceError.InvalidPayload("MangaDex detail payload missing 'data' object")
                .toAppError()

        val details = mapMangaObject(
            obj = dataObj,
            preferredLang = metadata.languageCode,
            allowLocalCleartextHttp = config.allowLocalCleartextHttp,
            coverWidthPx = 512
        ) ?: return SourceError.InvalidPayload("MangaDex detail missing id or title").toAppError()

        return AppResult.Success(details)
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

        val encodedKey = URLEncoder.encode(trimmedKey, StandardCharsets.UTF_8.name())
        val langParam = metadata.languageCode.trim()
            .takeIf { it.isNotEmpty() && !it.equals("multi", ignoreCase = true) }
            ?.let { "&translatedLanguage[]=${URLEncoder.encode(it, StandardCharsets.UTF_8.name())}" }
            .orEmpty()

        val url = "$normalizedBase/manga/$encodedKey/feed?limit=100&offset=0" +
            "&contentRating[]=safe&contentRating[]=suggestive" +
            "&order[chapter]=asc&includeFuturePublishAt=0$langParam"

        val response = performThrottledGet(
            url = url,
            config = config,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJsonObject((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("MangaDex feed payload is not valid JSON")
                .toAppError()
        val dataArray = root["data"] as? JsonArray
            ?: return SourceError.InvalidPayload("MangaDex feed payload missing 'data' array")
                .toAppError()

        val chapters = ArrayList<CatalogChapter>(dataArray.size)
        for ((idx, elem) in dataArray.withIndex()) {
            val obj = elem as? JsonObject ?: continue
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (id.isEmpty()) continue
            val attrs = obj["attributes"] as? JsonObject ?: continue
            val externalUrl = attrs["externalUrl"]?.jsonPrimitive?.contentOrNull?.trim()
            val pageCount = attrs["pages"]?.jsonPrimitive?.intOrNull ?: 0
            if (!externalUrl.isNullOrBlank() && pageCount <= 0) continue

            val chapterStr = attrs["chapter"]?.jsonPrimitive?.contentOrNull?.trim()
            val chapterNum = chapterStr?.toDoubleOrNull() ?: (idx + 1).toDouble()
            val rawTitle = attrs["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val formattedNumber = chapterStr ?: chapterNum.toString().removeSuffix(".0")
            val title = when {
                rawTitle.isNotEmpty() && chapterStr != null -> "Ch. $formattedNumber - $rawTitle"
                rawTitle.isNotEmpty() -> rawTitle
                else -> "Chapter $formattedNumber"
            }
            val publishedAt = parseIsoTimestampMillis(
                attrs["publishAt"]?.jsonPrimitive?.contentOrNull
                    ?: attrs["readableAt"]?.jsonPrimitive?.contentOrNull
            )
            chapters += CatalogChapter(
                sourceChapterKey = id,
                chapterNumber = chapterNum,
                title = title,
                publishedAt = publishedAt,
                pageCount = pageCount.coerceAtLeast(0),
                contentUrl = "$normalizedBase/at-home/server/$id"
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

        val encodedKey = URLEncoder.encode(trimmedKey, StandardCharsets.UTF_8.name())
        val url = "$normalizedBase/at-home/server/$encodedKey"
        val response = performThrottledGet(
            url = url,
            config = config,
            acceptHeader = "application/json"
        )
        if (response is AppResult.Error) return response

        val root = parseJsonObject((response as AppResult.Success).data.body)
            ?: return SourceError.InvalidPayload("MangaDex At-Home payload is not valid JSON")
                .toAppError()

        val atHomeBase = root["baseUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.trimEnd('/')
            ?: return SourceError.InvalidPayload("MangaDex At-Home payload missing 'baseUrl'")
                .toAppError()

        val chapterObj = root["chapter"] as? JsonObject
            ?: return SourceError.InvalidPayload("MangaDex At-Home payload missing 'chapter' object")
                .toAppError()
        val hash = chapterObj["hash"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (hash.isEmpty()) {
            return SourceError.InvalidPayload("MangaDex At-Home payload missing chapter 'hash'")
                .toAppError()
        }

        val fullFiles = (chapterObj["data"] as? JsonArray).orEmpty()
            .mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        val saverFiles = (chapterObj["dataSaver"] as? JsonArray).orEmpty()
            .mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }

        val (folder, files) = if (fullFiles.isNotEmpty()) {
            "data" to fullFiles
        } else {
            "data-saver" to saverFiles
        }
        if (files.isEmpty()) {
            return SourceError.InvalidPayload("MangaDex At-Home response has no page images")
                .toAppError()
        }

        val pages = ArrayList<CatalogPage>(files.size)
        for ((idx, fileName) in files.withIndex()) {
            val rawPageUrl = "$atHomeBase/$folder/$hash/$fileName"
            val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                rawUrl = rawPageUrl,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
            if (validated is AppResult.Error) {
                return SourceError.InvalidPayload(
                    reason = "Page #$idx rejected: ${validated.message}"
                ).toAppError()
            }
            pages += CatalogPage(
                index = idx,
                imageUrlOrUri = (validated as AppResult.Success).data.toExternalForm()
            )
        }
        return AppResult.Success(pages)
    }

    private fun mapMangaObject(
        obj: JsonObject,
        preferredLang: String,
        allowLocalCleartextHttp: Boolean,
        coverWidthPx: Int
    ): CatalogMangaDetails? {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (id.isEmpty()) return null
        val attrs = obj["attributes"] as? JsonObject ?: return null

        val titleMap = attrs["title"] as? JsonObject
        val title = pickLocalizedText(titleMap, preferredLang)
            ?: pickAltTitle(attrs["altTitles"] as? JsonArray, preferredLang)
            ?: return null

        val description = pickLocalizedText(attrs["description"] as? JsonObject, preferredLang).orEmpty()
        val statusLabel = attrs["status"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

        val genres = (attrs["tags"] as? JsonArray).orEmpty().mapNotNull { tagElem ->
            val tagAttrs = (tagElem as? JsonObject)?.get("attributes") as? JsonObject
            val tagNameObj = tagAttrs?.get("name") as? JsonObject
            pickLocalizedText(tagNameObj, preferredLang)
        }.distinct()

        val relationships = (obj["relationships"] as? JsonArray).orEmpty()
        val authors = mutableListOf<String>()
        var rawCoverUrl: String? = null
        for (relElem in relationships) {
            val rel = relElem as? JsonObject ?: continue
            val type = rel["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val relAttrs = rel["attributes"] as? JsonObject ?: continue
            when (type) {
                "author", "artist" -> {
                    relAttrs["name"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.isNotEmpty() && !authors.contains(it) }
                        ?.let { authors += it }
                }
                "cover_art" -> {
                    val fileName = relAttrs["fileName"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!fileName.isNullOrBlank()) {
                        rawCoverUrl = if (fileName.startsWith("http://", ignoreCase = true) ||
                            fileName.startsWith("https://", ignoreCase = true)
                        ) {
                            fileName
                        } else {
                            "$UPLOADS_BASE_URL/covers/$id/$fileName.$coverWidthPx.jpg"
                        }
                    }
                }
            }
        }

        val safeCoverUrl = rawCoverUrl?.let { raw ->
            when (
                val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                    rawUrl = raw,
                    allowLocalCleartextHttp = allowLocalCleartextHttp
                )
            ) {
                is AppResult.Success -> validated.data.toExternalForm()
                is AppResult.Error -> null
            }
        }

        return CatalogMangaDetails(
            identity = SourceMangaIdentity.of(sourceId = metadata.sourceId, sourceMangaKey = id),
            title = title,
            author = authors.joinToString(", "),
            description = description,
            coverUrl = safeCoverUrl,
            genres = genres,
            statusLabel = statusLabel
        )
    }

    private fun pickLocalizedText(map: JsonObject?, preferredLang: String): String? {
        if (map == null || map.isEmpty()) return null
        val candidates = listOf(preferredLang.trim().lowercase(Locale.ROOT), "en", "id", "ja-ro", "ja")
            .distinct()
            .filter { it.isNotEmpty() && it != "multi" }
        for (key in candidates) {
            val found = map[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            if (found != null) return found
        }
        return map.values.firstNotNullOfOrNull { elem ->
            runCatching { elem.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
        }
    }

    private fun pickAltTitle(altTitles: JsonArray?, preferredLang: String): String? {
        if (altTitles == null) return null
        for (elem in altTitles) {
            val found = pickLocalizedText(elem as? JsonObject, preferredLang)
            if (found != null) return found
        }
        return null
    }

    private fun requireConfiguredBaseUrl(config: SourceConfiguration): AppResult<String> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val base = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("Source '${metadata.name}' base URL is not configured")
                .toAppError()
        return AppResult.Success(base)
    }

    private fun resolveBaseUrl(config: SourceConfiguration): String? {
        val raw = config.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: metadata.baseUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_BASE_URL
        return when (
            val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = raw,
                allowLocalCleartextHttp = config.allowLocalCleartextHttp
            )
        ) {
            is AppResult.Error -> null
            is AppResult.Success -> validated.data.toExternalForm().trimEnd('/')
        }
    }

    private fun buildHeaders(config: SourceConfiguration): Map<String, String> =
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

    private fun parseJsonObject(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()

    private fun parseIsoTimestampMillis(raw: String?): Long {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return 0L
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

    companion object {
        const val DEFAULT_SOURCE_ID: String = "mangadex"
        const val DEFAULT_BASE_URL: String = "https://api.mangadex.org"
        const val UPLOADS_BASE_URL: String = "https://uploads.mangadex.org"
        const val DEFAULT_MIN_REQUEST_INTERVAL_MS: Long = 250L

        /**
         * Official MangaDex API v5 Genre/Theme Tag UUIDs (`GET /manga/tag`).
         */
        val MANGADEX_GENRE_TAGS: List<Pair<String, String>> = listOf(
            "Action" to "391b0423-d847-456f-aff0-8b0cfc03066b",
            "Adventure" to "87cc87cd-a395-47af-b27a-93258283bbc6",
            "Comedy" to "4d32cc48-9f00-4cca-9b5a-a839f0764984",
            "Drama" to "b9af3a63-f058-46de-a9a0-e0c13906197a",
            "Fantasy" to "cdc58593-87dd-415e-bbc0-2ec27bf404cc",
            "Historical" to "33771934-028e-4cb3-8744-691e866a923e",
            "Horror" to "cdad7e68-1419-41dd-a5bf-45b869850c5d",
            "Isekai" to "ace04997-f6bd-436e-b261-779182193d3d",
            "Mecha" to "50880a9d-5440-4732-9afb-8f457127e836",
            "Mystery" to "ee968100-4191-4968-93d3-f82d72be7e46",
            "Psychological" to "3b60b75c-a2d7-4860-ab56-05f391bb889c",
            "Romance" to "423e2eae-a7a2-4a8b-ac03-a8351462d71d",
            "Sci-Fi" to "256c8bd9-4904-4360-bf4f-508a76d67183",
            "Slice of Life" to "e5301a23-ebd9-49dd-a0cb-2add944c7fe9",
            "Sports" to "69964a64-2f90-4d33-beeb-f3ed2875eb4c",
            "Supernatural" to "eabc5b4c-6aff-42f3-b657-3e90cbd00b75",
            "Thriller" to "07251805-a27e-4d59-b488-f0bfbec15168"
        )

        val MANGADEX_STATUS_OPTIONS: List<Pair<String, String>> = listOf(
            "ongoing" to "Ongoing",
            "completed" to "Completed",
            "hiatus" to "Hiatus",
            "cancelled" to "Cancelled"
        )

        private val TAG_UUID_REGEX = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
        )

        fun resolveMangaDexTagUuid(genreNameOrUuid: String): String? {
            val trimmed = genreNameOrUuid.trim()
            if (trimmed.isEmpty()) return null
            if (TAG_UUID_REGEX.matches(trimmed)) return trimmed
            return MANGADEX_GENRE_TAGS.firstOrNull { (name, _) ->
                name.equals(trimmed, ignoreCase = true)
            }?.second
        }

        fun resolveMangaDexStatusParam(rawStatus: String?): String? {
            val normalized = rawStatus?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return when {
                normalized.contains("ongoing") || normalized == "reading" -> "ongoing"
                normalized.contains("complete") -> "completed"
                normalized.contains("hiatus") || normalized.contains("hold") -> "hiatus"
                normalized.contains("cancel") -> "cancelled"
                else -> null
            }
        }
    }
}
