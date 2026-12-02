package com.mangaflow.app.data.mapper

import com.mangaflow.app.data.local.database.entity.CategoryEntity
import com.mangaflow.app.data.local.database.entity.ChapterEntity
import com.mangaflow.app.data.local.database.entity.DownloadEntity
import com.mangaflow.app.data.local.database.entity.MangaEntity
import com.mangaflow.app.data.local.database.entity.MangaSourceEntity
import com.mangaflow.app.data.local.database.entity.ReadingProgressEntity
import com.mangaflow.app.data.local.database.model.CategoryWithCountRow
import com.mangaflow.app.data.local.database.model.ChapterWithProgressRow
import com.mangaflow.app.data.local.database.model.CollectionStatsRow
import com.mangaflow.app.data.local.database.model.MangaSummaryCoreRow
import com.mangaflow.app.data.local.database.model.MangaSummaryWithCategories
import com.mangaflow.app.data.local.database.model.ReadingHistoryWithDetailRow
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ReadingProgressRecord
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val HistoryTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d • HH:mm", Locale.US)

fun MangaSourceEntity.toDomain(): MangaSource {
    val resolvedConnectorType = SourceConnectorType.entries.firstOrNull {
        it.name.equals(connectorType, ignoreCase = true)
    } ?: if (kind == SourceKind.LOCAL) {
        SourceConnectorType.LOCAL
    } else {
        SourceConnectorType.AUTHORIZED_JSON
    }
    return MangaSource(
        sourceId = sourceId,
        name = name,
        kind = kind,
        languageCode = languageCode,
        baseUrl = baseUrl,
        isEnabled = isEnabled,
        sortOrder = sortOrder,
        createdAt = createdAt,
        connectorType = resolvedConnectorType,
        allowLocalCleartextHttp = allowLocalCleartextHttp,
        timeoutMillis = timeoutMillis.coerceAtLeast(1L),
        maxPageSize = maxPageSize.coerceIn(1, 100),
        isArchived = isArchived,
        connectorConfigJson = connectorConfigJson,
        useWebViewCookies = useWebViewCookies
    )
}

fun MangaSource.toEntity(): MangaSourceEntity = MangaSourceEntity(
    sourceId = sourceId,
    name = name,
    kind = kind,
    languageCode = languageCode,
    baseUrl = baseUrl,
    isEnabled = isEnabled,
    sortOrder = sortOrder,
    createdAt = createdAt,
    connectorType = connectorType.name,
    allowLocalCleartextHttp = allowLocalCleartextHttp,
    timeoutMillis = timeoutMillis.coerceAtLeast(1L),
    maxPageSize = maxPageSize.coerceIn(1, 100),
    isArchived = isArchived,
    connectorConfigJson = connectorConfigJson,
    useWebViewCookies = useWebViewCookies
)

fun MangaUpsertRequest.toEntity(): MangaEntity = MangaEntity(
    sourceId = sourceId,
    sourceMangaKey = sourceMangaKey,
    title = title.trim(),
    author = author.trim(),
    description = description.trim(),
    coverUri = coverUri,
    publicUri = publicUri,
    formatLabel = formatLabel,
    coverPaletteIndex = coverPaletteIndex,
    inLibrary = inLibrary,
    readingStatus = readingStatus,
    isFavorite = isFavorite,
    dateAdded = timestampMillis,
    updatedAt = timestampMillis
)

fun MangaSummaryWithCategories.toUiModel(): MangaItem =
    summary.toUiModel(categoryNames = categories.map { it.name })

fun MangaSummaryCoreRow.toUiModel(categoryNames: List<String> = emptyList()): MangaItem = MangaItem(
    id = manga.id,
    title = manga.title,
    author = manga.author.ifBlank { "Unknown Author" },
    description = manga.description,
    status = manga.readingStatus,
    isFavorite = manga.isFavorite,
    categories = categoryNames,
    formatLabel = manga.formatLabel,
    coverPaletteIndex = manga.coverPaletteIndex,
    coverUri = manga.coverUri,
    totalChapters = totalChapters,
    readChapters = readChapters,
    activeChapterId = activeChapterId ?: 1L,
    activeChapterTitle = activeChapterTitle,
    currentPage = currentPage,
    totalPages = totalPages,
    addedOrder = (manga.dateAdded / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    lastReadOrder = (lastReadAt / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    sourceId = manga.sourceId,
    sourceMangaKey = manga.sourceMangaKey,
    sourceName = sourceName.ifBlank { manga.sourceId },
    inLibrary = manga.inLibrary,
    dateAddedMillis = manga.dateAdded,
    lastReadAtMillis = lastReadAt
)

fun ChapterUpsertRequest.toEntity(): ChapterEntity = ChapterEntity(
    mangaId = mangaId,
    sourceChapterKey = sourceChapterKey,
    chapterNumber = chapterNumber,
    title = title.trim(),
    sourceUri = sourceUri,
    sourceFormat = sourceFormat,
    pageCount = pageCount,
    dateAdded = dateAdded
)

fun ChapterWithProgressRow.toUiModel(): ChapterItem {
    val effectiveTotal = if (progressTotalPages > 0) progressTotalPages else chapter.pageCount
    val effectiveCurrent = if (isCompleted && effectiveTotal > 0) {
        effectiveTotal
    } else {
        currentPage.coerceAtLeast(0)
    }
    val formatTag = when (chapter.sourceFormat) {
        ChapterSourceFormat.CBZ -> "Local • CBZ"
        ChapterSourceFormat.PDF -> "Local • PDF"
        ChapterSourceFormat.IMAGE_FOLDER -> "Local • Folder"
        ChapterSourceFormat.SINGLE_IMAGE -> "Local • Image"
        ChapterSourceFormat.REMOTE -> "Authorized Remote"
    }
    return ChapterItem(
        id = chapter.id,
        mangaId = chapter.mangaId,
        chapterNumber = chapter.chapterNumber.roundToInt(),
        title = chapter.title,
        currentPage = effectiveCurrent,
        totalPages = effectiveTotal,
        releaseOrImportDate = formatTag,
        sourceUri = chapter.sourceUri,
        sourceFormat = chapter.sourceFormat,
        sourceChapterKey = chapter.sourceChapterKey
    )
}

fun ReadingProgressEntity.toDomain(): ReadingProgressRecord = ReadingProgressRecord(
    id = id,
    mangaId = mangaId,
    chapterId = chapterId,
    currentPage = currentPage,
    totalPages = totalPages,
    scrollOffset = scrollOffset,
    isCompleted = isCompleted,
    lastReadAt = lastReadAt
)

fun ReadingHistoryWithDetailRow.toUiModel(): ReadingHistoryItem {
    val formattedTime = if (progress.lastReadAt > 0L) {
        Instant.ofEpochMilli(progress.lastReadAt)
            .atZone(ZoneId.systemDefault())
            .format(HistoryTimeFormatter)
    } else {
        "Recently read"
    }
    return ReadingHistoryItem(
        id = progress.id,
        manga = mangaSummary.toUiModel(),
        chapterId = progress.chapterId,
        chapterTitle = chapterTitle,
        currentPage = progress.currentPage,
        totalPages = progress.totalPages,
        lastReadRelativeTime = formattedTime
    )
}

fun CollectionStatsRow.toDomain(): CollectionStats = CollectionStats(
    totalTitles = totalTitles,
    inProgressCount = inProgressCount,
    completedCount = completedCount,
    totalChaptersRead = totalChaptersRead
)

fun CategoryWithCountRow.toDomain(): Category = Category(
    id = category.id,
    name = category.name,
    sortOrder = category.sortOrder,
    mangaCount = mangaCount,
    createdAt = category.createdAt
)

fun CategoryEntity.toDomain(mangaCount: Int = 0): Category = Category(
    id = id,
    name = name,
    sortOrder = sortOrder,
    mangaCount = mangaCount,
    createdAt = createdAt
)

fun DownloadEntity.toDomain(): DownloadItem = DownloadItem(
    id = id,
    mangaId = mangaId,
    chapterId = chapterId,
    status = status,
    downloadedPages = downloadedPages,
    totalPages = totalPages,
    destinationUri = destinationUri,
    errorMessage = errorMessage,
    createdAt = createdAt,
    updatedAt = updatedAt,
    attemptCount = attemptCount
)
