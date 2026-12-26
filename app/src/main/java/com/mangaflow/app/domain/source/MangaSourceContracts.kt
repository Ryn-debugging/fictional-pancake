package com.mangaflow.app.domain.source

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.MangaSource
import kotlinx.coroutines.flow.Flow

/**
 * Pluggable connector contract representing a single local or authorized remote manga source.
 */
interface MangaSourceConnector {
    val metadata: SourceMetadata

    suspend fun checkAvailability(config: SourceConfiguration): SourceAvailabilityStatus

    suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage>

    suspend fun getMangaDetails(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<CatalogMangaDetails>

    suspend fun getChapterList(
        sourceMangaKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogChapter>>

    suspend fun getPageList(
        sourceChapterKey: String,
        config: SourceConfiguration
    ): AppResult<List<CatalogPage>>

    /**
     * Returns native genre/tag & status filter metadata supported by this source, or [SourceFilterMetadata.EMPTY].
     */
    suspend fun getFilterMetadata(config: SourceConfiguration): SourceFilterMetadata =
        SourceFilterMetadata.EMPTY
}

/**
 * Central orchestrator managing source connector registration, per-source configuration,
 * Room source synchronization, availability probes, catalog queries, and non-destructive caching.
 */
interface MangaSourceEngine {
    fun registerConnector(connector: MangaSourceConnector)

    fun unregisterConnector(sourceId: String): Boolean

    fun getRegisteredConnectors(): List<MangaSourceConnector>

    fun getConnector(sourceId: String): MangaSourceConnector?

    suspend fun syncRegisteredSources()

    suspend fun restorePersistedSources()

    suspend fun saveRemoteSource(request: RemoteSourceSaveRequest): AppResult<MangaSource>

    suspend fun testRemoteConnection(request: RemoteSourceSaveRequest): SourceAvailabilityStatus

    suspend fun getSourceDeletionImpact(sourceId: String): SourceDeletionImpact

    suspend fun deleteOrDisconnectSource(sourceId: String, mode: SourceDeleteMode): AppResult<Unit>

    suspend fun getConfiguration(sourceId: String): SourceConfiguration?

    suspend fun updateConfiguration(configuration: SourceConfiguration)

    fun observeSourceCatalogEntries(): Flow<List<SourceCatalogEntry>>

    suspend fun checkSourceAvailability(sourceId: String): SourceAvailabilityStatus

    suspend fun searchSource(
        sourceId: String,
        query: SourceSearchQuery
    ): AppResult<CatalogSearchPage>

    suspend fun searchAllEnabledSources(
        query: SourceSearchQuery
    ): List<SourceSearchOutcome>

    suspend fun fetchAndCacheMangaDetails(
        sourceId: String,
        sourceMangaKey: String,
        addToLibrary: Boolean = false
    ): AppResult<CachedSourceManga>

    suspend fun getChapterPages(
        sourceId: String,
        sourceChapterKey: String
    ): AppResult<List<CatalogPage>>

    /**
     * Returns native genre/status filter metadata for [sourceId], or [SourceFilterMetadata.EMPTY] if unsupported.
     */
    suspend fun getSourceFilterMetadata(sourceId: String): SourceFilterMetadata =
        SourceFilterMetadata.EMPTY
}
