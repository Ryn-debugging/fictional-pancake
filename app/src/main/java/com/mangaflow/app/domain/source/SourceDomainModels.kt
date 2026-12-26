package com.mangaflow.app.domain.source

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind

/**
 * Immutable descriptor identifying a manga source connector and its declared capabilities.
 */
data class SourceMetadata(
    val sourceId: String,
    val name: String,
    val kind: SourceKind,
    val languageCode: String = "multi",
    val baseUrl: String? = null,
    val version: String = "1.0.0",
    val description: String = "",
    val supportsSearch: Boolean = true,
    val supportsFilters: Boolean = false,
    val isBuiltIn: Boolean = false,
    val connectorType: SourceConnectorType = if (kind == SourceKind.LOCAL) {
        SourceConnectorType.LOCAL
    } else {
        SourceConnectorType.AUTHORIZED_JSON
    }
) {
    init {
        require(sourceId.isNotBlank()) { "SourceMetadata.sourceId must not be blank" }
        require(name.isNotBlank()) { "SourceMetadata.name must not be blank" }
        require(languageCode.isNotBlank()) { "SourceMetadata.languageCode must not be blank" }
    }

    fun toDomainSource(
        isEnabled: Boolean = true,
        sortOrder: Int = if (sourceId == MangaSource.LOCAL_SOURCE_ID) 0 else 10,
        createdAt: Long = 0L,
        allowLocalCleartextHttp: Boolean = false,
        timeoutMillis: Long = 10_000L,
        maxPageSize: Int = 20,
        isArchived: Boolean = false,
        connectorConfigJson: String? = null,
        useWebViewCookies: Boolean = false
    ): MangaSource = MangaSource(
        sourceId = sourceId.trim(),
        name = name.trim(),
        kind = kind,
        languageCode = languageCode.trim(),
        baseUrl = baseUrl?.trim()?.takeIf { it.isNotEmpty() },
        isEnabled = isEnabled,
        sortOrder = sortOrder,
        createdAt = createdAt,
        connectorType = if (kind == SourceKind.LOCAL) {
            SourceConnectorType.LOCAL
        } else {
            connectorType
        },
        allowLocalCleartextHttp = allowLocalCleartextHttp,
        timeoutMillis = timeoutMillis.coerceAtLeast(1L),
        maxPageSize = maxPageSize.coerceIn(1, 100),
        isArchived = isArchived,
        connectorConfigJson = connectorConfigJson,
        useWebViewCookies = useWebViewCookies
    )
}

/**
 * Source-scoped composite manga identifier preventing key collisions across independent sources.
 */
data class SourceMangaIdentity(
    val sourceId: String,
    val sourceMangaKey: String
) {
    val normalizedSourceId: String = sourceId.trim()
    val normalizedMangaKey: String = sourceMangaKey.trim()

    init {
        require(normalizedSourceId.isNotBlank()) { "SourceMangaIdentity.sourceId must not be blank" }
        require(normalizedMangaKey.isNotBlank()) { "SourceMangaIdentity.sourceMangaKey must not be blank" }
    }

    companion object {
        fun of(sourceId: String, sourceMangaKey: String): SourceMangaIdentity =
            SourceMangaIdentity(
                sourceId = sourceId.trim(),
                sourceMangaKey = sourceMangaKey.trim()
            )
    }
}

/**
 * Runtime configuration governing how a connector executes requests and enforces timeouts/limits.
 */
data class SourceConfiguration(
    val sourceId: String,
    val isEnabled: Boolean = true,
    val timeoutMillis: Long = 10_000L,
    val baseUrlOverride: String? = null,
    val maxPageSize: Int = 20,
    val apiKeyHeader: String? = null,
    val allowLocalCleartextHttp: Boolean = false,
    val connectorConfigJson: String? = null,
    val useWebViewCookies: Boolean = false
) {
    init {
        require(sourceId.isNotBlank()) { "SourceConfiguration.sourceId must not be blank" }
        require(timeoutMillis > 0L) { "SourceConfiguration.timeoutMillis must be > 0" }
        require(maxPageSize > 0) { "SourceConfiguration.maxPageSize must be > 0" }
    }
}

/**
 * Health state classification returned by connector availability probes and tracked per source.
 */
enum class SourceHealthState {
    AVAILABLE,
    OFFLINE,
    TIMEOUT,
    UNAUTHORIZED,
    BLOCKED,
    RATE_LIMITED,
    INVALID_RESPONSE,
    DISABLED,
    ERROR
}

/**
 * Snapshot of the most recent availability check for a registered [MangaSourceConnector].
 */
data class SourceAvailabilityStatus(
    val state: SourceHealthState,
    val checkedAtMillis: Long = System.currentTimeMillis(),
    val latencyMillis: Long? = null,
    val message: String = ""
) {
    val isOperational: Boolean
        get() = state == SourceHealthState.AVAILABLE
}

/**
 * Typed domain errors produced by source engine operations and connectors.
 */
sealed class SourceError {
    abstract val defaultMessage: String

    data class SourceDisabled(val sourceId: String) : SourceError() {
        override val defaultMessage: String = "Source '$sourceId' is currently disabled"
    }

    data class Timeout(val sourceId: String, val timeoutMillis: Long) : SourceError() {
        override val defaultMessage: String =
            "Source '$sourceId' timed out after ${timeoutMillis}ms"
    }

    data class NetworkError(val reason: String) : SourceError() {
        override val defaultMessage: String = reason.ifBlank { "Network connection error" }
    }

    data class HttpStatusError(val code: Int, val message: String) : SourceError() {
        override val defaultMessage: String =
            if (message.isBlank()) "HTTP error $code" else "HTTP $code: $message"
    }

    data class InvalidPayload(val reason: String) : SourceError() {
        override val defaultMessage: String = reason.ifBlank { "Malformed source payload" }
    }

    data class NotFound(val resource: String) : SourceError() {
        override val defaultMessage: String =
            if (resource.isBlank()) "Requested resource not found" else "Resource not found: $resource"
    }

    data class Unauthorized(val reason: String) : SourceError() {
        override val defaultMessage: String =
            reason.ifBlank { "Unauthorized access to source endpoint" }
    }

    data class AccessBlocked(
        val reason: String,
        val challengeUrl: String? = null
    ) : SourceError() {
        override val defaultMessage: String =
            reason.ifBlank { "Access blocked by site anti-bot or verification gate" }
    }

    data class RateLimited(
        val retryAfterSeconds: Long? = null,
        val reason: String = ""
    ) : SourceError() {
        override val defaultMessage: String = buildString {
            append("HTTP 429: Rate limit exceeded")
            if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
                append(". Retry after ${retryAfterSeconds}s")
            }
            if (reason.isNotBlank()) {
                append(" ($reason)")
            }
        }
    }

    data class Unknown(val reason: String) : SourceError() {
        override val defaultMessage: String = reason.ifBlank { "Unknown source error" }
    }
}

/**
 * Exception wrapping a typed [SourceError] inside [AppResult.Error.cause] so callers can inspect
 * exact domain failure causes without leaking transport or serialization implementation details.
 */
class SourceErrorException(
    val error: SourceError,
    message: String = error.defaultMessage,
    cause: Throwable? = null
) : RuntimeException(message, cause)

fun SourceError.toAppError(
    overrideMessage: String? = null,
    cause: Throwable? = null
): AppResult.Error {
    val resolvedMessage = overrideMessage?.takeIf { it.isNotBlank() } ?: defaultMessage
    return AppResult.Error(
        message = resolvedMessage,
        cause = SourceErrorException(
            error = this,
            message = resolvedMessage,
            cause = cause
        )
    )
}

fun AppResult.Error.sourceErrorOrNull(): SourceError? =
    (cause as? SourceErrorException)?.error

fun SourceError.toHealthState(): SourceHealthState = when (this) {
    is SourceError.SourceDisabled -> SourceHealthState.DISABLED
    is SourceError.Timeout -> SourceHealthState.TIMEOUT
    is SourceError.NetworkError -> SourceHealthState.OFFLINE
    is SourceError.Unauthorized -> SourceHealthState.UNAUTHORIZED
    is SourceError.AccessBlocked -> SourceHealthState.BLOCKED
    is SourceError.RateLimited -> SourceHealthState.RATE_LIMITED
    is SourceError.InvalidPayload -> SourceHealthState.INVALID_RESPONSE
    is SourceError.HttpStatusError,
    is SourceError.NotFound,
    is SourceError.Unknown -> SourceHealthState.ERROR
}

/**
 * Sort order for browsing a source's main catalog.
 */
enum class SourceBrowseSort(val displayName: String) {
    POPULAR("Popular"),
    LATEST("Latest")
}

/**
 * Single genre/tag option exposed by a source connector for Native Genre & Tags Filtering.
 */
data class GenreOption(
    val id: String,
    val name: String,
    val supportsExclude: Boolean = false
)

/**
 * Single publication status option exposed by a source connector (e.g. Ongoing, Completed, Hiatus).
 */
data class StatusOption(
    val id: String,
    val name: String
)

/**
 * Filter metadata discovered from a [MangaSourceConnector] (e.g. MangaDex tag UUIDs or
 * Tachiyomi/KeiSource FilterList). Empty when a source does not declare native filters.
 */
data class SourceFilterMetadata(
    val genres: List<GenreOption> = emptyList(),
    val statuses: List<StatusOption> = emptyList(),
    val supportsGenreExclude: Boolean = false
) {
    val hasAnyFilters: Boolean
        get() = genres.isNotEmpty() || statuses.isNotEmpty()

    companion object {
        val EMPTY = SourceFilterMetadata()
    }
}

/**
 * Unified search query passed to [MangaSourceConnector.searchManga] and [MangaSourceEngine].
 */
data class SourceSearchQuery(
    val query: String,
    val page: Int = 1,
    val categories: Set<String> = emptySet(),
    val statusFilter: ReadingStatus? = null,
    val sortBy: SourceBrowseSort = SourceBrowseSort.POPULAR,
    val includedGenres: Set<String> = emptySet(),
    val excludedGenres: Set<String> = emptySet(),
    val statusFilterName: String? = null
) {
    val hasActiveFilters: Boolean
        get() = includedGenres.isNotEmpty() ||
            excludedGenres.isNotEmpty() ||
            !statusFilterName.isNullOrBlank()

    val activeFilterCount: Int
        get() = includedGenres.size +
            excludedGenres.size +
            if (!statusFilterName.isNullOrBlank()) 1 else 0

    init {
        require(page >= 1) { "SourceSearchQuery.page must be >= 1" }
    }
}

/**
 * Pure domain summary representing a catalog title returned by a source search before/independent of Room.
 */
data class CatalogMangaSummary(
    val identity: SourceMangaIdentity,
    val title: String,
    val author: String = "",
    val description: String = "",
    val coverUrl: String? = null,
    val genres: List<String> = emptyList(),
    val statusLabel: String? = null
)

/**
 * Pure domain detail model representing full catalog metadata for a manga from a source.
 */
data class CatalogMangaDetails(
    val identity: SourceMangaIdentity,
    val title: String,
    val author: String = "",
    val description: String = "",
    val coverUrl: String? = null,
    val genres: List<String> = emptyList(),
    val statusLabel: String? = null
)

/**
 * Pure domain model representing a chapter listed by a source connector.
 */
data class CatalogChapter(
    val sourceChapterKey: String,
    val chapterNumber: Double,
    val title: String,
    val publishedAt: Long = 0L,
    val pageCount: Int = 0,
    val contentUrl: String = ""
)

/**
 * Pure domain model representing a single ordered page returned by a source connector.
 */
data class CatalogPage(
    val index: Int,
    val imageUrlOrUri: String
)

/**
 * Paginated catalog search result returned by [MangaSourceConnector.searchManga].
 */
data class CatalogSearchPage(
    val items: List<CatalogMangaSummary>,
    val page: Int,
    val hasNextPage: Boolean
)

/**
 * Aggregated entry pairing a registered connector's metadata with its active configuration and health snapshot.
 */
data class SourceCatalogEntry(
    val metadata: SourceMetadata,
    val configuration: SourceConfiguration,
    val availability: SourceAvailabilityStatus? = null,
    val hasApiKey: Boolean = false,
    val savedMangaCount: Int = 0,
    val downloadedChaptersCount: Int = 0
)

/**
 * Validated request used to create or update a persistent [SourceKind.AUTHORIZED_REMOTE] source.
 */
data class RemoteSourceSaveRequest(
    val sourceId: String,
    val name: String,
    val baseUrl: String,
    val connectorType: SourceConnectorType = SourceConnectorType.AUTHORIZED_JSON,
    val languageCode: String = "multi",
    val allowLocalCleartextHttp: Boolean = false,
    val timeoutMillis: Long = 10_000L,
    val maxPageSize: Int = 20,
    val connectorConfigJson: String? = null,
    val useWebViewCookies: Boolean = false,
    val apiKeyInput: String? = null,
    val replaceApiKey: Boolean = true,
    val clearApiKey: Boolean = false,
    val isEnabled: Boolean = true,
    val allowOverwrite: Boolean = true
)

/**
 * Impact metrics displayed before deleting or disconnecting a persistent manga source.
 */
data class SourceDeletionImpact(
    val sourceId: String,
    val savedMangaCount: Int,
    val downloadedChaptersCount: Int
)

enum class SourceDeleteMode {
    DISCONNECT_KEEP_OFFLINE,
    PURGE_ALL_DATA
}

/**
 * Result of caching a manga and its chapters from a source connector into Room.
 */
data class CachedSourceManga(
    val mangaId: Long,
    val details: CatalogMangaDetails,
    val chapters: List<CatalogChapter>,
    val chapterIds: List<Long>
)

/**
 * Multi-source search result attributing each page or error to its originating [sourceId].
 */
data class SourceSearchOutcome(
    val metadata: SourceMetadata,
    val result: AppResult<CatalogSearchPage>
)
