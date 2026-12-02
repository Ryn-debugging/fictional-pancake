package com.mangaflow.app.data.source.connector

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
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
import com.mangaflow.app.domain.source.toAppError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Built-in `LOCAL` [MangaSourceConnector] querying locally imported SAF manga, chapters, and pages
 * through [MangaRepository], [ChapterRepository], and [LocalChapterPageLoader].
 * Keeps local storage behind the same unified connector contract as authorized remote catalogs.
 */
class LocalMangaSourceConnector(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val localChapterPageLoader: LocalChapterPageLoader,
    private val dispatchers: DispatcherProvider
) : MangaSourceConnector {

    override val metadata: SourceMetadata = SourceMetadata(
        sourceId = MangaSource.LOCAL_SOURCE_ID,
        name = "Local Storage",
        kind = SourceKind.LOCAL,
        languageCode = "multi",
        baseUrl = null,
        version = "1.0.0",
        description = "On-device CBZ, ZIP, and image folder imports via Android SAF.",
        supportsSearch = true,
        supportsFilters = true,
        isBuiltIn = true
    )

    override suspend fun checkAvailability(config: SourceConfiguration): SourceAvailabilityStatus {
        if (!config.isEnabled) {
            return SourceAvailabilityStatus(
                state = SourceHealthState.DISABLED,
                message = "Local Storage source is disabled"
            )
        }
        return withContext(dispatchers.io) {
            val started = System.currentTimeMillis()
            val localCount = mangaRepository.getMangaBySource(MangaSource.LOCAL_SOURCE_ID).size
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(0L)
            SourceAvailabilityStatus(
                state = SourceHealthState.AVAILABLE,
                latencyMillis = elapsed,
                message = "Local repository ready ($localCount title${if (localCount == 1) "" else "s"})"
            )
        }
    }

    override suspend fun searchManga(
        query: SourceSearchQuery,
        config: SourceConfiguration
    ): AppResult<CatalogSearchPage> {
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(metadata.sourceId).toAppError()
        }
        return withContext(dispatchers.io) {
            val normalizedQuery = query.query.trim().lowercase()
            val requiredCategories = query.categories.map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()

            val localManga = mangaRepository.getMangaBySource(MangaSource.LOCAL_SOURCE_ID)
                .filter { item ->
                    val matchesQuery = normalizedQuery.isBlank() ||
                        item.title.lowercase().contains(normalizedQuery) ||
                        item.author.lowercase().contains(normalizedQuery) ||
                        item.description.lowercase().contains(normalizedQuery) ||
                        item.categories.any { it.lowercase().contains(normalizedQuery) }
                    val matchesStatus = query.statusFilter == null || item.status == query.statusFilter
                    val matchesCategories = requiredCategories.isEmpty() ||
                        item.categories.any { it.lowercase() in requiredCategories }
                    matchesQuery && matchesStatus && matchesCategories
                }

            val pageSize = config.maxPageSize.coerceAtLeast(1)
            val fromIndex = ((query.page - 1) * pageSize).coerceAtMost(localManga.size)
            val toIndex = (fromIndex + pageSize).coerceAtMost(localManga.size)
            val slice = localManga.subList(fromIndex, toIndex).map { it.toCatalogSummary() }

            AppResult.Success(
                CatalogSearchPage(
                    items = slice,
                    page = query.page,
                    hasNextPage = toIndex < localManga.size
                )
            )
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
            return SourceError.NotFound("Local manga key is blank").toAppError()
        }
        return withContext(dispatchers.io) {
            val manga = mangaRepository.getMangaBySourceKey(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = key
            ) ?: return@withContext SourceError.NotFound(
                "Local manga '$key' not found"
            ).toAppError()

            AppResult.Success(manga.toCatalogDetails())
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
            return SourceError.NotFound("Local manga key is blank").toAppError()
        }
        return withContext(dispatchers.io) {
            val mangaId = mangaRepository.getMangaIdBySourceKey(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = key
            ) ?: return@withContext SourceError.NotFound(
                "Local manga '$key' not found"
            ).toAppError()

            val chapters = chapterRepository.observeChaptersForManga(mangaId).first()
            AppResult.Success(
                chapters.map { ch ->
                    CatalogChapter(
                        sourceChapterKey = ch.sourceChapterKey.ifBlank { ch.id.toString() },
                        chapterNumber = ch.chapterNumber.toDouble(),
                        title = ch.title,
                        publishedAt = 0L,
                        pageCount = ch.totalPages,
                        contentUrl = ch.sourceUri
                    )
                }
            )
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
            return SourceError.NotFound("Local chapter key is blank").toAppError()
        }
        return withContext(dispatchers.io) {
            val localManga = mangaRepository.getMangaBySource(MangaSource.LOCAL_SOURCE_ID)
            var matchedChapter: com.mangaflow.app.domain.model.ChapterItem? = null
            for (manga in localManga) {
                val found = chapterRepository.getChapterBySourceKey(manga.id, key)
                if (found != null) {
                    matchedChapter = found
                    break
                }
            }
            if (matchedChapter == null) {
                val numericId = key.toLongOrNull()
                if (numericId != null) {
                    val byId = chapterRepository.getChapterById(numericId)
                    if (byId != null && localManga.any { it.id == byId.mangaId }) {
                        matchedChapter = byId
                    }
                }
            }

            val chapter = matchedChapter
                ?: return@withContext SourceError.NotFound("Local chapter '$key' not found").toAppError()

            when (val loaded = localChapterPageLoader.loadPages(chapter)) {
                is AppResult.Error -> loaded
                is AppResult.Success -> {
                    val pages = loaded.data.mapIndexed { idx, source ->
                        val descriptor = when (source) {
                            is ReaderPageSource.DirectUri -> source.uri
                            is ReaderPageSource.CbzEntry -> "${source.archiveUri}#${source.entryPath}"
                            is ReaderPageSource.PdfPage -> "${source.pdfUri}#page=${source.pageIndex}"
                        }
                        CatalogPage(index = idx, imageUrlOrUri = descriptor)
                    }
                    AppResult.Success(pages)
                }
            }
        }
    }

    private fun MangaItem.toCatalogSummary(): CatalogMangaSummary = CatalogMangaSummary(
        identity = SourceMangaIdentity.of(
            sourceId = sourceId.ifBlank { MangaSource.LOCAL_SOURCE_ID },
            sourceMangaKey = sourceMangaKey.ifBlank { id.toString() }
        ),
        title = title,
        author = author,
        description = description,
        coverUrl = coverUri,
        genres = categories,
        statusLabel = status.displayName
    )

    private fun MangaItem.toCatalogDetails(): CatalogMangaDetails = CatalogMangaDetails(
        identity = SourceMangaIdentity.of(
            sourceId = sourceId.ifBlank { MangaSource.LOCAL_SOURCE_ID },
            sourceMangaKey = sourceMangaKey.ifBlank { id.toString() }
        ),
        title = title,
        author = author,
        description = description,
        coverUrl = coverUri,
        genres = categories,
        statusLabel = status.displayName
    )
}
