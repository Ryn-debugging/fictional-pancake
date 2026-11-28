package com.mangaflow.app.data.source

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.source.CachedSourceManga
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceSearchOutcome
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.toAppError
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Thread-safe default implementation of [MangaSourceEngine].
 * Coordinates pluggable [MangaSourceConnector] instances, per-source runtime [SourceConfiguration],
 * availability snapshots, Room `manga_sources` synchronization, and source-isolated persistence.
 */
class DefaultMangaSourceEngine(
    private val sourceRepository: MangaSourceRepository,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository,
    private val dispatchers: DispatcherProvider,
    builtInLocalConnector: MangaSourceConnector? = null
) : MangaSourceEngine {

    private val connectors = ConcurrentHashMap<String, MangaSourceConnector>()
    private val configurations = ConcurrentHashMap<String, SourceConfiguration>()
    private val availabilityMap = ConcurrentHashMap<String, SourceAvailabilityStatus>()
    private val registrationOrder = ConcurrentHashMap<String, Int>()
    private val nextSortOrder = AtomicInteger(1)
    private val syncMutex = Mutex()

    private val stateVersion = MutableStateFlow(0L)

    init {
        if (builtInLocalConnector != null) {
            registerConnector(builtInLocalConnector)
        }
    }

    override fun registerConnector(connector: MangaSourceConnector) {
        val sourceId = connector.metadata.sourceId.trim()
        require(sourceId.isNotBlank()) { "Connector sourceId must not be blank" }
        connectors[sourceId] = connector
        configurations.putIfAbsent(
            sourceId,
            SourceConfiguration(
                sourceId = sourceId,
                isEnabled = true
            )
        )
        registrationOrder.putIfAbsent(
            sourceId,
            if (sourceId == MangaSource.LOCAL_SOURCE_ID) 0 else nextSortOrder.getAndIncrement()
        )
        bumpVersion()
    }

    override fun unregisterConnector(sourceId: String): Boolean {
        val normalized = sourceId.trim()
        val connector = connectors[normalized] ?: return false
        if (connector.metadata.isBuiltIn || normalized == MangaSource.LOCAL_SOURCE_ID) {
            return false
        }
        val removed = connectors.remove(normalized) != null
        if (removed) {
            configurations.remove(normalized)
            availabilityMap.remove(normalized)
            registrationOrder.remove(normalized)
            bumpVersion()
        }
        return removed
    }

    override fun getRegisteredConnectors(): List<MangaSourceConnector> =
        connectors.values.sortedWith(
            compareBy<MangaSourceConnector>(
                { registrationOrder[it.metadata.sourceId] ?: Int.MAX_VALUE },
                { it.metadata.name.lowercase() }
            )
        )

    override fun getConnector(sourceId: String): MangaSourceConnector? =
        connectors[sourceId.trim()]

    override suspend fun syncRegisteredSources() {
        withContext(dispatchers.io) {
            syncMutex.withLock {
                sourceRepository.ensureLocalSourceRegistered()
                val snapshot = getRegisteredConnectors()
                for (connector in snapshot) {
                    val sourceId = connector.metadata.sourceId
                    val existing = sourceRepository.getSourceById(sourceId)
                    val currentConfig = configurations[sourceId]
                    val resolvedEnabled = existing?.isEnabled ?: currentConfig?.isEnabled ?: true
                    val effectiveConfig = (currentConfig ?: SourceConfiguration(sourceId = sourceId))
                        .copy(isEnabled = resolvedEnabled)
                    configurations[sourceId] = effectiveConfig

                    val order = registrationOrder[sourceId]
                        ?: if (sourceId == MangaSource.LOCAL_SOURCE_ID) 0 else 10
                    sourceRepository.upsertSource(
                        connector.metadata.toDomainSource(
                            isEnabled = resolvedEnabled,
                            sortOrder = existing?.sortOrder ?: order,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                }
                bumpVersion()
            }
        }
    }

    override suspend fun getConfiguration(sourceId: String): SourceConfiguration? =
        withContext(dispatchers.io) {
            val normalized = sourceId.trim()
            val connector = connectors[normalized] ?: return@withContext null
            val existing = configurations[normalized]
            val persisted = sourceRepository.getSourceById(normalized)
            val resolved = (existing ?: SourceConfiguration(sourceId = connector.metadata.sourceId))
                .let { cfg ->
                    if (persisted != null) cfg.copy(isEnabled = persisted.isEnabled) else cfg
                }
            configurations[normalized] = resolved
            resolved
        }

    override suspend fun updateConfiguration(configuration: SourceConfiguration) {
        withContext(dispatchers.io) {
            val normalized = configuration.sourceId.trim()
            configurations[normalized] = configuration.copy(sourceId = normalized)
            val connector = connectors[normalized]
            if (connector != null) {
                val existing = sourceRepository.getSourceById(normalized)
                if (existing != null) {
                    sourceRepository.setSourceEnabled(normalized, configuration.isEnabled)
                } else {
                    sourceRepository.upsertSource(
                        connector.metadata.toDomainSource(
                            isEnabled = configuration.isEnabled,
                            sortOrder = registrationOrder[normalized] ?: 10,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            if (!configuration.isEnabled) {
                availabilityMap[normalized] = SourceAvailabilityStatus(
                    state = SourceHealthState.DISABLED,
                    checkedAtMillis = System.currentTimeMillis(),
                    message = "Source '$normalized' is disabled"
                )
            }
            bumpVersion()
        }
    }

    override fun observeSourceCatalogEntries(): Flow<List<SourceCatalogEntry>> =
        combine(
            sourceRepository.observeSources(onlyEnabled = false),
            stateVersion
        ) { dbSources, _ ->
            val dbById = dbSources.associateBy { it.sourceId }
            getRegisteredConnectors().map { connector ->
                val id = connector.metadata.sourceId
                val dbSource = dbById[id]
                val config = (configurations[id] ?: SourceConfiguration(sourceId = id)).let { cfg ->
                    if (dbSource != null) cfg.copy(isEnabled = dbSource.isEnabled) else cfg
                }
                val availability = if (!config.isEnabled) {
                    SourceAvailabilityStatus(
                        state = SourceHealthState.DISABLED,
                        checkedAtMillis = System.currentTimeMillis(),
                        message = "Source '$id' is disabled"
                    )
                } else {
                    availabilityMap[id]
                }
                SourceCatalogEntry(
                    metadata = connector.metadata,
                    configuration = config,
                    availability = availability
                )
            }
        }.flowOn(dispatchers.io)

    override suspend fun checkSourceAvailability(sourceId: String): SourceAvailabilityStatus {
        val normalized = sourceId.trim()
        val connector = connectors[normalized]
            ?: return SourceAvailabilityStatus(
                state = SourceHealthState.ERROR,
                message = "No connector registered for source '$normalized'"
            )
        val config = resolveEffectiveConfiguration(normalized)
        val status = if (!config.isEnabled) {
            SourceAvailabilityStatus(
                state = SourceHealthState.DISABLED,
                message = "Source '${connector.metadata.name}' is disabled"
            )
        } else {
            connector.checkAvailability(config)
        }
        availabilityMap[normalized] = status
        bumpVersion()
        return status
    }

    override suspend fun searchSource(
        sourceId: String,
        query: SourceSearchQuery
    ): AppResult<CatalogSearchPage> {
        val normalized = sourceId.trim()
        val connector = connectors[normalized]
            ?: return SourceError.NotFound("Source connector '$normalized'").toAppError()
        val config = resolveEffectiveConfiguration(normalized)
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(normalized).toAppError()
        }
        return connector.searchManga(query, config)
    }

    override suspend fun searchAllEnabledSources(
        query: SourceSearchQuery
    ): List<SourceSearchOutcome> = coroutineScope {
        val registered = getRegisteredConnectors()
        registered.mapNotNull { connector ->
            val config = resolveEffectiveConfiguration(connector.metadata.sourceId)
            if (!config.isEnabled || !connector.metadata.supportsSearch) {
                null
            } else {
                async(dispatchers.io) {
                    SourceSearchOutcome(
                        metadata = connector.metadata,
                        result = connector.searchManga(query, config)
                    )
                }
            }
        }.awaitAll()
    }

    override suspend fun fetchAndCacheMangaDetails(
        sourceId: String,
        sourceMangaKey: String,
        addToLibrary: Boolean
    ): AppResult<CachedSourceManga> = withContext(dispatchers.io) {
        val normalizedSourceId = sourceId.trim()
        val normalizedMangaKey = sourceMangaKey.trim()
        val connector = connectors[normalizedSourceId]
            ?: return@withContext SourceError.NotFound("Source connector '$normalizedSourceId'")
                .toAppError()
        val config = resolveEffectiveConfiguration(normalizedSourceId)
        if (!config.isEnabled) {
            return@withContext SourceError.SourceDisabled(normalizedSourceId).toAppError()
        }

        val details = when (
            val detailsResult = connector.getMangaDetails(normalizedMangaKey, config)
        ) {
            is AppResult.Error -> return@withContext detailsResult
            is AppResult.Success -> detailsResult.data
        }

        val chapters = when (
            val chaptersResult = connector.getChapterList(normalizedMangaKey, config)
        ) {
            is AppResult.Error -> return@withContext chaptersResult
            is AppResult.Success -> chaptersResult.data
        }

        // Ensure source exists in Room `manga_sources` before FK insert into `manga`
        val existingDbSource = sourceRepository.getSourceById(normalizedSourceId)
        if (existingDbSource == null) {
            sourceRepository.upsertSource(
                connector.metadata.toDomainSource(
                    isEnabled = config.isEnabled,
                    sortOrder = registrationOrder[normalizedSourceId] ?: 10,
                    createdAt = System.currentTimeMillis()
                )
            )
        }

        val existingManga = mangaRepository.getMangaBySourceKey(
            sourceId = normalizedSourceId,
            sourceMangaKey = details.identity.normalizedMangaKey
        )
        val now = System.currentTimeMillis()
        val formatLabel = if (connector.metadata.kind == SourceKind.LOCAL) {
            existingManga?.formatLabel ?: "CBZ"
        } else {
            "ONLINE"
        }

        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = normalizedSourceId,
                sourceMangaKey = details.identity.normalizedMangaKey,
                title = details.title,
                author = details.author.ifBlank { existingManga?.author.orEmpty() },
                description = details.description.ifBlank { existingManga?.description.orEmpty() },
                coverUri = details.coverUrl ?: existingManga?.coverUri,
                publicUri = details.coverUrl,
                formatLabel = formatLabel,
                coverPaletteIndex = existingManga?.coverPaletteIndex ?: abs(details.title.hashCode()) % 6,
                inLibrary = addToLibrary || (existingManga?.inLibrary == true),
                readingStatus = existingManga?.status ?: ReadingStatus.PLAN_TO_READ,
                isFavorite = existingManga?.isFavorite ?: false,
                timestampMillis = now
            )
        )

        if (details.genres.isNotEmpty()) {
            val categoryIds = details.genres
                .map { genre -> genre.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .map { genre -> categoryRepository.createCategory(genre) }
                .toSet()
            if (categoryIds.isNotEmpty()) {
                categoryRepository.setCategoriesForManga(mangaId, categoryIds)
            }
        }

        val chapterFormat = if (connector.metadata.kind == SourceKind.LOCAL) {
            ChapterSourceFormat.CBZ
        } else {
            ChapterSourceFormat.REMOTE
        }
        val chapterIds = if (chapters.isNotEmpty()) {
            chapterRepository.upsertChapters(
                chapters.map { ch ->
                    ChapterUpsertRequest(
                        mangaId = mangaId,
                        sourceChapterKey = ch.sourceChapterKey,
                        chapterNumber = ch.chapterNumber,
                        title = ch.title,
                        sourceUri = ch.contentUrl.ifBlank {
                            "${normalizedSourceId}://chapter/${ch.sourceChapterKey}"
                        },
                        sourceFormat = chapterFormat,
                        pageCount = ch.pageCount,
                        dateAdded = ch.publishedAt.takeIf { it > 0L } ?: now
                    )
                }
            )
        } else {
            emptyList()
        }

        AppResult.Success(
            CachedSourceManga(
                mangaId = mangaId,
                details = details,
                chapters = chapters,
                chapterIds = chapterIds
            )
        )
    }

    override suspend fun getChapterPages(
        sourceId: String,
        sourceChapterKey: String
    ): AppResult<List<CatalogPage>> {
        val normalized = sourceId.trim()
        val connector = connectors[normalized]
            ?: return SourceError.NotFound("Source connector '$normalized'").toAppError()
        val config = resolveEffectiveConfiguration(normalized)
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(normalized).toAppError()
        }
        return connector.getPageList(sourceChapterKey.trim(), config)
    }

    private suspend fun resolveEffectiveConfiguration(sourceId: String): SourceConfiguration {
        val inMemory = configurations[sourceId] ?: SourceConfiguration(sourceId = sourceId)
        val persisted = sourceRepository.getSourceById(sourceId)
        val effective = if (persisted != null && persisted.isEnabled != inMemory.isEnabled) {
            inMemory.copy(isEnabled = persisted.isEnabled)
        } else {
            inMemory
        }
        configurations[sourceId] = effective
        return effective
    }

    private fun bumpVersion() {
        stateVersion.value = stateVersion.value + 1L
    }
}
