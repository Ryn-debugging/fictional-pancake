package com.mangaflow.app.data.source.connector

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.data.source.dto.JsonCatalogResponseDto
import com.mangaflow.app.data.source.dto.JsonChapterListResponseDto
import com.mangaflow.app.data.source.dto.JsonHealthDto
import com.mangaflow.app.data.source.dto.JsonMangaDto
import com.mangaflow.app.data.source.dto.JsonPageListDto
import com.mangaflow.app.data.source.mapper.SourceDtoMappers
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.executeAuthorizedGet
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.source.CatalogChapter
import com.mangaflow.app.domain.source.CatalogMangaDetails
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.domain.source.toAppError
import com.mangaflow.app.domain.source.toHealthState
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Clean, standard connector for explicitly permitted / authorized JSON catalog APIs.
 * Performs no HTML scraping or access-control circumvention; communicates strictly with
 * structured JSON endpoints over an injectable [SourceHttpTransport].
 *
 * Expected endpoint contract relative to `baseUrl`:
 * - `GET /health` -> [JsonHealthDto]
 * - `GET /catalog/search?q=...&page=...&limit=...` -> [JsonCatalogResponseDto]
 * - `GET /manga/{sourceMangaKey}` -> [JsonMangaDto]
 * - `GET /manga/{sourceMangaKey}/chapters` -> [JsonChapterListResponseDto]
 * - `GET /chapters/{sourceChapterKey}/pages` -> [JsonPageListDto]
 */
class AuthorizedJsonSourceConnector(
    override val metadata: SourceMetadata,
    private val httpTransport: SourceHttpTransport,
    private val json: Json = DefaultJson
) : MangaSourceConnector {

    init {
        require(metadata.kind == SourceKind.AUTHORIZED_REMOTE) {
            "AuthorizedJsonSourceConnector requires SourceKind.AUTHORIZED_REMOTE"
        }
    }

    override suspend fun checkAvailability(config: SourceConfiguration): SourceAvailabilityStatus {
        if (!config.isEnabled) {
            return SourceAvailabilityStatus(
                state = SourceHealthState.DISABLED,
                message = "Source '${metadata.name}' is disabled"
            )
        }
        val baseUrl = resolveBaseUrl(config)
            ?: return SourceAvailabilityStatus(
                state = SourceHealthState.ERROR,
                message = "Missing baseUrl for authorized source '${metadata.sourceId}'"
            )

        val startedAt = System.currentTimeMillis()
        val httpOutcome = httpTransport.executeAuthorizedGet(
            sourceId = metadata.sourceId,
            url = "$baseUrl/health",
            headers = buildHeaders(config),
            timeoutMillis = config.timeoutMillis
        )
        val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)

        return when (httpOutcome) {
            is AppResult.Error -> {
                val err = httpOutcome.sourceErrorOrNull()
                SourceAvailabilityStatus(
                    state = err?.toHealthState() ?: SourceHealthState.ERROR,
                    checkedAtMillis = System.currentTimeMillis(),
                    latencyMillis = latency,
                    message = httpOutcome.message
                )
            }
            is AppResult.Success -> {
                when (val decoded = decodeJson<JsonHealthDto>(httpOutcome.data.body)) {
                    is AppResult.Error -> SourceAvailabilityStatus(
                        state = SourceHealthState.INVALID_RESPONSE,
                        checkedAtMillis = System.currentTimeMillis(),
                        latencyMillis = latency,
                        message = decoded.message
                    )
                    is AppResult.Success -> {
                        if (SourceDtoMappers.isHealthyPayload(decoded.data)) {
                            SourceAvailabilityStatus(
                                state = SourceHealthState.AVAILABLE,
                                checkedAtMillis = System.currentTimeMillis(),
                                latencyMillis = latency,
                                message = decoded.data.message?.takeIf { it.isNotBlank() } ?: "OK"
                            )
                        } else {
                            SourceAvailabilityStatus(
                                state = SourceHealthState.ERROR,
                                checkedAtMillis = System.currentTimeMillis(),
                                latencyMillis = latency,
                                message = decoded.data.message?.takeIf { it.isNotBlank() }
                                    ?: "Health status reported '${decoded.data.status}'"
                            )
                        }
                    }
                }
            }
        }
    }

    override suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val baseUrl = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("Missing baseUrl for '${metadata.sourceId}'")
                .toAppError()

        val encodedQ = encodeSegment(query.query.trim())
        val categoriesParam = if (query.categories.isNotEmpty()) {
            "&categories=${encodeSegment(query.categories.joinToString(","))}"
        } else {
            ""
        }
        val statusParam = query.statusFilter?.let { "&status=${encodeSegment(it.name)}" }.orEmpty()
        val url = "$baseUrl/catalog/search?q=$encodedQ&page=${query.page}&limit=${config.maxPageSize}$categoriesParam$statusParam"

        return when (
            val response = httpTransport.executeAuthorizedGet(
                sourceId = metadata.sourceId,
                url = url,
                headers = buildHeaders(config),
                timeoutMillis = config.timeoutMillis
            )
        ) {
            is AppResult.Error -> response
            is AppResult.Success -> when (
                val decoded = decodeJson<JsonCatalogResponseDto>(response.data.body)
            ) {
                is AppResult.Error -> decoded
                is AppResult.Success -> SourceDtoMappers.mapCatalogResponse(
                    dto = decoded.data,
                    sourceId = metadata.sourceId,
                    requestedPage = query.page,
                    maxPageSize = config.maxPageSize
                )
            }
        }
    }

    override suspend fun getMangaDetails(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<CatalogMangaDetails> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val key = sourceMangaKey.trim()
        if (key.isBlank()) {
            return SourceError.InvalidPayload("sourceMangaKey must not be blank").toAppError()
        }
        val baseUrl = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("Missing baseUrl for '${metadata.sourceId}'")
                .toAppError()

        val url = "$baseUrl/manga/${encodeSegment(key)}"
        return when (
            val response = httpTransport.executeAuthorizedGet(
                sourceId = metadata.sourceId,
                url = url,
                headers = buildHeaders(config),
                timeoutMillis = config.timeoutMillis
            )
        ) {
            is AppResult.Error -> response
            is AppResult.Success -> when (
                val decoded = decodeJson<JsonMangaDto>(response.data.body)
            ) {
                is AppResult.Error -> decoded
                is AppResult.Success -> SourceDtoMappers.mapMangaDetails(
                    dto = decoded.data,
                    sourceId = metadata.sourceId
                )
            }
        }
    }

    override suspend fun getChapterList(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogChapter>> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val key = sourceMangaKey.trim()
        if (key.isBlank()) {
            return SourceError.InvalidPayload("sourceMangaKey must not be blank").toAppError()
        }
        val baseUrl = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("Missing baseUrl for '${metadata.sourceId}'")
                .toAppError()

        val url = "$baseUrl/manga/${encodeSegment(key)}/chapters"
        return when (
            val response = httpTransport.executeAuthorizedGet(
                sourceId = metadata.sourceId,
                url = url,
                headers = buildHeaders(config),
                timeoutMillis = config.timeoutMillis
            )
        ) {
            is AppResult.Error -> response
            is AppResult.Success -> when (
                val decoded = decodeJson<JsonChapterListResponseDto>(response.data.body)
            ) {
                is AppResult.Error -> decoded
                is AppResult.Success -> SourceDtoMappers.mapChapterList(decoded.data)
            }
        }
    }

    override suspend fun getPageList(
        sourceChapterKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogPage>> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        val key = sourceChapterKey.trim()
        if (key.isBlank()) {
            return SourceError.InvalidPayload("sourceChapterKey must not be blank").toAppError()
        }
        val baseUrl = resolveBaseUrl(config)
            ?: return SourceError.InvalidPayload("Missing baseUrl for '${metadata.sourceId}'")
                .toAppError()

        val url = "$baseUrl/chapters/${encodeSegment(key)}/pages"
        return when (
            val response = httpTransport.executeAuthorizedGet(
                sourceId = metadata.sourceId,
                url = url,
                headers = buildHeaders(config),
                timeoutMillis = config.timeoutMillis
            )
        ) {
            is AppResult.Error -> response
            is AppResult.Success -> when (
                val decoded = decodeJson<JsonPageListDto>(response.data.body)
            ) {
                is AppResult.Error -> decoded
                is AppResult.Success -> SourceDtoMappers.mapPageList(decoded.data)
            }
        }
    }

    private fun resolveBaseUrl(config: SourceConfiguration): String? =
        (config.baseUrlOverride ?: metadata.baseUrl)
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }

    private fun buildHeaders(config: SourceConfiguration): Map<String, String> =
        buildMap {
            put("Accept", "application/json")
            config.apiKeyHeader?.trim()?.takeIf { it.isNotEmpty() }?.let { token ->
                put("Authorization", token)
            }
        }

    private fun encodeSegment(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private inline fun <reified T> decodeJson(rawBody: String): AppResult<T> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) {
            return SourceError.InvalidPayload("Empty JSON response payload").toAppError()
        }
        return try {
            AppResult.Success(json.decodeFromString<T>(trimmed))
        } catch (ser: SerializationException) {
            SourceError.InvalidPayload(
                reason = ser.message ?: "Malformed JSON payload"
            ).toAppError(cause = ser)
        } catch (illegal: IllegalArgumentException) {
            SourceError.InvalidPayload(
                reason = illegal.message ?: "Invalid JSON structure"
            ).toAppError(cause = illegal)
        }
    }

    companion object {
        val DefaultJson: Json = Json {
            ignoreUnknownKeys = true
            isLenient = false
        }
    }
}
