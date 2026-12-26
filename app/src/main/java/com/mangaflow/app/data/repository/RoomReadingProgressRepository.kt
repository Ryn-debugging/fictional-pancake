package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.dao.ReadingProgressDao
import com.mangaflow.app.data.local.database.entity.ReadingProgressEntity
import com.mangaflow.app.data.mapper.toDomain
import com.mangaflow.app.data.mapper.toUiModel
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ReadingProgressRecord
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomReadingProgressRepository(
    private val progressDao: ReadingProgressDao,
    private val dispatchers: DispatcherProvider
) : ReadingProgressRepository {

    override fun observeRecentHistory(limit: Int): Flow<List<ReadingHistoryItem>> =
        progressDao.observeRecentHistory(limit)
            .map { rows -> rows.map { it.toUiModel() } }
            .flowOn(dispatchers.io)

    override fun observeAllProgress(): Flow<List<ReadingProgressRecord>> =
        progressDao.observeAllProgress()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(dispatchers.io)

    override fun observeProgressForChapter(chapterId: Long): Flow<ReadingProgressRecord?> =
        progressDao.observeByChapterId(chapterId)
            .map { it?.toDomain() }
            .flowOn(dispatchers.io)

    override suspend fun getProgressForChapter(chapterId: Long): ReadingProgressRecord? =
        withContext(dispatchers.io) {
            progressDao.getByChapterId(chapterId)?.toDomain()
        }

    override suspend fun recordProgress(
        mangaId: Long,
        chapterId: Long,
        currentPage: Int,
        totalPages: Int,
        scrollOffset: Int,
        lastReadAt: Long
    ) {
        withContext(dispatchers.io) {
            val existing = progressDao.getByChapterId(chapterId)
            val effectiveTotal = maxOf(totalPages.coerceAtLeast(0), existing?.totalPages ?: 0)
            val safeCurrent = if (effectiveTotal > 0) {
                currentPage.coerceIn(0, effectiveTotal)
            } else {
                currentPage.coerceAtLeast(0)
            }
            val reachedEnd = effectiveTotal > 0 && safeCurrent >= effectiveTotal
            // Once a chapter is completed, reopening it at an earlier page must not downgrade isCompleted.
            // Only an explicit markChapterCompleted(..., completed = false) action resets completion.
            val completed = (existing?.isCompleted == true) || reachedEnd
            progressDao.saveProgress(
                ReadingProgressEntity(
                    mangaId = mangaId,
                    chapterId = chapterId,
                    currentPage = safeCurrent,
                    totalPages = effectiveTotal,
                    scrollOffset = scrollOffset.coerceAtLeast(0),
                    isCompleted = completed,
                    lastReadAt = lastReadAt
                )
            )
        }
    }

    override suspend fun markChapterCompleted(
        mangaId: Long,
        chapterId: Long,
        totalPages: Int,
        completed: Boolean,
        timestampMillis: Long
    ) {
        withContext(dispatchers.io) {
            if (!completed) {
                progressDao.deleteByChapterId(chapterId)
            } else {
                val safeTotal = totalPages.coerceAtLeast(1)
                progressDao.saveProgress(
                    ReadingProgressEntity(
                        mangaId = mangaId,
                        chapterId = chapterId,
                        currentPage = safeTotal,
                        totalPages = safeTotal,
                        scrollOffset = 0,
                        isCompleted = true,
                        lastReadAt = timestampMillis
                    )
                )
            }
        }
    }

    override suspend fun markChaptersCompleted(
        mangaId: Long,
        chapterTotals: Map<Long, Int>,
        completed: Boolean,
        timestampMillis: Long
    ) {
        if (chapterTotals.isEmpty()) return
        withContext(dispatchers.io) {
            if (!completed) {
                progressDao.deleteByChapterIds(chapterTotals.keys.toList())
            } else {
                val entities = chapterTotals.entries.map { (chapterId, total) ->
                    val safeTotal = total.coerceAtLeast(1)
                    ReadingProgressEntity(
                        mangaId = mangaId,
                        chapterId = chapterId,
                        currentPage = safeTotal,
                        totalPages = safeTotal,
                        scrollOffset = 0,
                        isCompleted = true,
                        lastReadAt = timestampMillis
                    )
                }
                progressDao.saveProgressBatch(entities)
            }
        }
    }

    override suspend fun clearHistoryForChapter(chapterId: Long) {
        withContext(dispatchers.io) {
            progressDao.deleteByChapterId(chapterId)
        }
    }

    override suspend fun clearHistoryForManga(mangaId: Long) {
        withContext(dispatchers.io) {
            progressDao.deleteForManga(mangaId)
        }
    }

    override suspend fun clearAllHistory() {
        withContext(dispatchers.io) {
            progressDao.deleteAll()
        }
    }
}
