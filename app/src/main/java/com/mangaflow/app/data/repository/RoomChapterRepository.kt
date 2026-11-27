package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.dao.ChapterDao
import com.mangaflow.app.data.mapper.toEntity
import com.mangaflow.app.data.mapper.toUiModel
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.repository.ChapterRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomChapterRepository(
    private val chapterDao: ChapterDao,
    private val dispatchers: DispatcherProvider
) : ChapterRepository {

    override fun observeChaptersForManga(mangaId: Long): Flow<List<ChapterItem>> =
        chapterDao.observeChaptersWithProgress(mangaId)
            .map { rows -> rows.map { it.toUiModel() } }
            .flowOn(dispatchers.io)

    override suspend fun getChapterById(chapterId: Long): ChapterItem? =
        withContext(dispatchers.io) {
            chapterDao.getChapterWithProgressById(chapterId)?.toUiModel()
        }

    override suspend fun getChapterBySourceKey(
        mangaId: Long,
        sourceChapterKey: String
    ): ChapterItem? =
        withContext(dispatchers.io) {
            chapterDao.getChapterWithProgressBySourceKey(mangaId, sourceChapterKey)?.toUiModel()
        }

    override suspend fun upsertChapter(request: ChapterUpsertRequest): Long =
        withContext(dispatchers.io) {
            chapterDao.upsertBySourceKey(request.toEntity())
        }

    override suspend fun upsertChapters(requests: List<ChapterUpsertRequest>): List<Long> =
        withContext(dispatchers.io) {
            chapterDao.upsertChaptersBySourceKey(requests.map { it.toEntity() })
        }

    override suspend fun deleteChapter(chapterId: Long) {
        withContext(dispatchers.io) {
            chapterDao.deleteById(chapterId)
        }
    }
}
