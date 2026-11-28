package com.mangaflow.app.domain.model

/**
 * Immutable summary model representing a manga/comic title in the UI layer.
 * Designed to map cleanly from Room entities in Phase 3 without altering UI composables.
 */
data class MangaItem(
    val id: Long,
    val title: String,
    val author: String,
    val description: String,
    val status: ReadingStatus,
    val isFavorite: Boolean,
    val categories: List<String>,
    val formatLabel: String,
    val coverPaletteIndex: Int,
    val coverUri: String? = null,
    val totalChapters: Int,
    val readChapters: Int,
    val activeChapterId: Long = 1L,
    val activeChapterTitle: String? = null,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val addedOrder: Int = 0,
    val lastReadOrder: Int = 0,
    val sourceId: String = MangaSource.LOCAL_SOURCE_ID,
    val sourceMangaKey: String = "",
    val sourceName: String = "Local Storage",
    val inLibrary: Boolean = true,
    val dateAddedMillis: Long = addedOrder.toLong() * 1000L,
    val lastReadAtMillis: Long = lastReadOrder.toLong() * 1000L
) {
    val unreadChapters: Int
        get() = (totalChapters - readChapters).coerceAtLeast(0)

    val overallProgressFraction: Float
        get() = if (totalChapters > 0) {
            (readChapters.toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val activeChapterProgressFraction: Float
        get() = if (totalPages > 0) {
            (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Immutable chapter representation for detail lists and the reader header.
 */
data class ChapterItem(
    val id: Long,
    val mangaId: Long,
    val chapterNumber: Int,
    val title: String,
    val currentPage: Int,
    val totalPages: Int,
    val releaseOrImportDate: String,
    val sourceUri: String = "",
    val sourceFormat: ChapterSourceFormat = ChapterSourceFormat.CBZ,
    val sourceChapterKey: String = ""
) {
    val isCompleted: Boolean
        get() = totalPages > 0 && currentPage >= totalPages

    val progressFraction: Float
        get() = if (totalPages > 0) {
            (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Entry in the chronological reading history feed.
 */
data class ReadingHistoryItem(
    val id: Long,
    val manga: MangaItem,
    val chapterId: Long,
    val chapterTitle: String,
    val currentPage: Int,
    val totalPages: Int,
    val lastReadRelativeTime: String
) {
    val progressFraction: Float
        get() = if (totalPages > 0) {
            (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Aggregate library metrics displayed on the Home screen.
 */
data class CollectionStats(
    val totalTitles: Int = 0,
    val inProgressCount: Int = 0,
    val completedCount: Int = 0,
    val totalChaptersRead: Int = 0
)
