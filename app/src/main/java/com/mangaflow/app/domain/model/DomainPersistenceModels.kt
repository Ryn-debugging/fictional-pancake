package com.mangaflow.app.domain.model

/**
 * Underlying storage or delivery format for a chapter.
 */
enum class ChapterSourceFormat {
    CBZ,
    PDF,
    IMAGE_FOLDER,
    SINGLE_IMAGE,
    REMOTE
}

/**
 * Domain payload for creating or updating a manga uniquely identified by ([sourceId], [sourceMangaKey]).
 */
data class MangaUpsertRequest(
    val sourceId: String,
    val sourceMangaKey: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val coverUri: String? = null,
    val publicUri: String? = null,
    val formatLabel: String = "CBZ",
    val coverPaletteIndex: Int = 0,
    val inLibrary: Boolean = true,
    val readingStatus: ReadingStatus = ReadingStatus.PLAN_TO_READ,
    val isFavorite: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis()
)

/**
 * Domain payload for creating or updating a chapter uniquely identified by ([mangaId], [sourceChapterKey]).
 */
data class ChapterUpsertRequest(
    val mangaId: Long,
    val sourceChapterKey: String,
    val chapterNumber: Double,
    val title: String,
    val sourceUri: String,
    val sourceFormat: ChapterSourceFormat = ChapterSourceFormat.CBZ,
    val pageCount: Int = 0,
    val dateAdded: Long = System.currentTimeMillis()
)

/**
 * Domain representation of saved reading position for a specific chapter.
 */
data class ReadingProgressRecord(
    val id: Long,
    val mangaId: Long,
    val chapterId: Long,
    val currentPage: Int,
    val totalPages: Int,
    val scrollOffset: Int = 0,
    val isCompleted: Boolean = false,
    val lastReadAt: Long
)

/**
 * User-defined custom shelf category.
 */
data class Category(
    val id: Long,
    val name: String,
    val sortOrder: Int = 0,
    val mangaCount: Int = 0,
    val createdAt: Long = 0L
)

/**
 * Lifecycle states for future offline chapter downloads of authorized online content.
 */
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED
}

/**
 * Domain model representing an offline chapter download queue entry.
 */
data class DownloadItem(
    val id: Long,
    val mangaId: Long,
    val chapterId: Long,
    val status: DownloadStatus,
    val downloadedPages: Int,
    val totalPages: Int,
    val destinationUri: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val attemptCount: Int = 0
)
