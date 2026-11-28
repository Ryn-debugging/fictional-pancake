package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ReadingProgressRecord
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for saving chapter/page progress and observing reading history.
 */
interface ReadingProgressRepository {
    fun observeRecentHistory(limit: Int = 50): Flow<List<ReadingHistoryItem>>
    fun observeAllProgress(): Flow<List<ReadingProgressRecord>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeProgressForChapter(chapterId: Long): Flow<ReadingProgressRecord?>
    suspend fun getProgressForChapter(chapterId: Long): ReadingProgressRecord?
    suspend fun recordProgress(
        mangaId: Long,
        chapterId: Long,
        currentPage: Int,
        totalPages: Int,
        scrollOffset: Int = 0,
        lastReadAt: Long = System.currentTimeMillis()
    )
    suspend fun markChapterCompleted(
        mangaId: Long,
        chapterId: Long,
        totalPages: Int,
        completed: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    )
    suspend fun markChaptersCompleted(
        mangaId: Long,
        chapterTotals: Map<Long, Int>,
        completed: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        chapterTotals.forEach { (chapterId, total) ->
            markChapterCompleted(mangaId, chapterId, total, completed, timestampMillis)
        }
    }
    suspend fun clearHistoryForChapter(chapterId: Long) {}
    suspend fun clearHistoryForManga(mangaId: Long)
    suspend fun clearAllHistory() {}
}
