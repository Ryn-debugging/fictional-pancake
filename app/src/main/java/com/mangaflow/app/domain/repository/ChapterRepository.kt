package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for chapter persistence and reactive chapter list observation.
 */
interface ChapterRepository {
    fun observeChaptersForManga(mangaId: Long): Flow<List<ChapterItem>>
    suspend fun getChapterById(chapterId: Long): ChapterItem?
    suspend fun getChapterBySourceKey(mangaId: Long, sourceChapterKey: String): ChapterItem?
    suspend fun upsertChapter(request: ChapterUpsertRequest): Long
    suspend fun upsertChapters(requests: List<ChapterUpsertRequest>): List<Long>
    suspend fun deleteChapter(chapterId: Long)
}
