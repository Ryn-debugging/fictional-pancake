package com.mangaflow.app.data.source.mapper

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.data.source.dto.JsonCatalogResponseDto
import com.mangaflow.app.data.source.dto.JsonChapterDto
import com.mangaflow.app.data.source.dto.JsonChapterListResponseDto
import com.mangaflow.app.data.source.dto.JsonHealthDto
import com.mangaflow.app.data.source.dto.JsonMangaDto
import com.mangaflow.app.data.source.dto.JsonPageListDto
import com.mangaflow.app.domain.source.CatalogChapter
import com.mangaflow.app.domain.source.CatalogMangaDetails
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceMangaIdentity
import com.mangaflow.app.domain.source.toAppError

/**
 * Pure mappers validating wire DTOs from authorized JSON endpoints and converting them into
 * domain catalog models, rejecting missing mandatory fields with [SourceError.InvalidPayload].
 */
object SourceDtoMappers {

    fun mapCatalogResponse(
        dto: JsonCatalogResponseDto,
        sourceId: String,
        requestedPage: Int,
        maxPageSize: Int
    ): AppResult<CatalogSearchPage> {
        val rawItems = dto.items
            ?: return SourceError.InvalidPayload("Catalog payload missing required 'items' array")
                .toAppError()

        val mappedItems = ArrayList<CatalogMangaSummary>(rawItems.size.coerceAtMost(maxPageSize))
        for (item in rawItems) {
            when (val mapped = mapMangaSummary(item, sourceId)) {
                is AppResult.Error -> return mapped
                is AppResult.Success -> mappedItems += mapped.data
            }
            if (mappedItems.size >= maxPageSize) break
        }

        return AppResult.Success(
            CatalogSearchPage(
                items = mappedItems,
                page = dto.page.takeIf { it >= 1 } ?: requestedPage,
                hasNextPage = dto.hasNextPage
            )
        )
    }

    fun mapMangaSummary(dto: JsonMangaDto, sourceId: String): AppResult<CatalogMangaSummary> {
        val rawKey = (dto.key ?: dto.id)?.trim().orEmpty()
        if (rawKey.isBlank()) {
            return SourceError.InvalidPayload("Manga payload missing required 'key' or 'id'")
                .toAppError()
        }
        val title = dto.title?.trim().orEmpty()
        if (title.isBlank()) {
            return SourceError.InvalidPayload("Manga payload '$rawKey' missing required 'title'")
                .toAppError()
        }

        return AppResult.Success(
            CatalogMangaSummary(
                identity = SourceMangaIdentity.of(sourceId = sourceId, sourceMangaKey = rawKey),
                title = title,
                author = dto.author?.trim().orEmpty(),
                description = dto.description?.trim().orEmpty(),
                coverUrl = dto.coverUrl?.trim()?.takeIf { it.isNotEmpty() },
                genres = dto.genres.mapNotNull { genre -> genre.trim().takeIf { it.isNotEmpty() } },
                statusLabel = dto.status?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
    }

    fun mapMangaDetails(dto: JsonMangaDto, sourceId: String): AppResult<CatalogMangaDetails> {
        val rawKey = (dto.key ?: dto.id)?.trim().orEmpty()
        if (rawKey.isBlank()) {
            return SourceError.InvalidPayload("Manga details payload missing required 'key' or 'id'")
                .toAppError()
        }
        val title = dto.title?.trim().orEmpty()
        if (title.isBlank()) {
            return SourceError.InvalidPayload("Manga details '$rawKey' missing required 'title'")
                .toAppError()
        }

        return AppResult.Success(
            CatalogMangaDetails(
                identity = SourceMangaIdentity.of(sourceId = sourceId, sourceMangaKey = rawKey),
                title = title,
                author = dto.author?.trim().orEmpty(),
                description = dto.description?.trim().orEmpty(),
                coverUrl = dto.coverUrl?.trim()?.takeIf { it.isNotEmpty() },
                genres = dto.genres.mapNotNull { genre -> genre.trim().takeIf { it.isNotEmpty() } },
                statusLabel = dto.status?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
    }

    fun mapChapterList(dto: JsonChapterListResponseDto): AppResult<List<CatalogChapter>> {
        val rawChapters = dto.chapters
            ?: return SourceError.InvalidPayload("Chapter list payload missing required 'chapters' array")
                .toAppError()

        return mapChapterDtos(rawChapters)
    }

    fun mapChapterDtos(rawChapters: List<JsonChapterDto>): AppResult<List<CatalogChapter>> {
        val chapters = ArrayList<CatalogChapter>(rawChapters.size)
        for ((idx, item) in rawChapters.withIndex()) {
            val key = (item.key ?: item.id)?.trim().orEmpty()
            if (key.isBlank()) {
                return SourceError.InvalidPayload("Chapter entry #$idx missing required 'key' or 'id'")
                    .toAppError()
            }
            val title = item.title?.trim().orEmpty()
            if (title.isBlank()) {
                return SourceError.InvalidPayload("Chapter '$key' missing required 'title'")
                    .toAppError()
            }
            val number = item.chapterNumber ?: (idx + 1).toDouble()
            chapters += CatalogChapter(
                sourceChapterKey = key,
                chapterNumber = number,
                title = title,
                publishedAt = item.publishedAt.coerceAtLeast(0L),
                pageCount = item.pageCount.coerceAtLeast(0),
                contentUrl = item.contentUrl?.trim().orEmpty()
            )
        }
        return AppResult.Success(chapters.sortedBy { it.chapterNumber })
    }

    fun mapPageList(dto: JsonPageListDto): AppResult<List<CatalogPage>> {
        val rawPages = dto.pages
            ?: return SourceError.InvalidPayload("Page list payload missing required 'pages' array")
                .toAppError()

        val pages = ArrayList<CatalogPage>(rawPages.size)
        for ((fallbackIdx, item) in rawPages.withIndex()) {
            val url = item.url?.trim().orEmpty()
            if (url.isBlank()) {
                return SourceError.InvalidPayload("Page entry #$fallbackIdx missing required 'url'")
                    .toAppError()
            }
            val pageIndex = item.index?.takeIf { it >= 0 } ?: fallbackIdx
            pages += CatalogPage(
                index = pageIndex,
                imageUrlOrUri = url
            )
        }
        return AppResult.Success(pages.sortedBy { it.index })
    }

    fun isHealthyPayload(dto: JsonHealthDto): Boolean {
        val normalized = dto.status?.trim()?.lowercase().orEmpty()
        return normalized in setOf("ok", "healthy", "available", "up")
    }
}
