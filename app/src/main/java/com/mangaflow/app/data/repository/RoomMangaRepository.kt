package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.dao.MangaDao
import com.mangaflow.app.data.local.database.dao.MangaSourceDao
import com.mangaflow.app.data.mapper.toDomain
import com.mangaflow.app.data.mapper.toEntity
import com.mangaflow.app.data.mapper.toUiModel
import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.MangaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomMangaRepository(
    private val mangaDao: MangaDao,
    private val sourceDao: MangaSourceDao,
    private val dispatchers: DispatcherProvider
) : MangaRepository {

    override fun observeLibraryManga(): Flow<List<MangaItem>> =
        mangaDao.observeLibrarySummaries()
            .map { rows -> rows.map { it.toUiModel() } }
            .flowOn(dispatchers.io)

    override fun observeLibraryByCategory(categoryId: Long): Flow<List<MangaItem>> =
        mangaDao.observeLibrarySummariesByCategory(categoryId)
            .map { rows -> rows.map { it.toUiModel() } }
            .flowOn(dispatchers.io)

    override fun searchLibraryManga(query: String): Flow<List<MangaItem>> =
        mangaDao.searchLibrarySummaries(query.trim())
            .map { rows -> rows.map { it.toUiModel() } }
            .flowOn(dispatchers.io)

    override fun observeCollectionStats(): Flow<CollectionStats> =
        mangaDao.observeCollectionStats()
            .map { it.toDomain() }
            .flowOn(dispatchers.io)

    override fun observeMangaById(mangaId: Long): Flow<MangaItem?> =
        mangaDao.observeSummaryById(mangaId)
            .map { it?.toUiModel() }
            .flowOn(dispatchers.io)

    override suspend fun getMangaById(mangaId: Long): MangaItem? =
        withContext(dispatchers.io) {
            mangaDao.getSummaryById(mangaId)?.toUiModel()
        }

    override suspend fun getMangaIdBySourceKey(sourceId: String, sourceMangaKey: String): Long? =
        withContext(dispatchers.io) {
            mangaDao.getIdBySourceKey(sourceId, sourceMangaKey)
        }

    override suspend fun getMangaBySourceKey(sourceId: String, sourceMangaKey: String): MangaItem? =
        withContext(dispatchers.io) {
            val id = mangaDao.getIdBySourceKey(sourceId, sourceMangaKey) ?: return@withContext null
            mangaDao.getSummaryById(id)?.toUiModel()
        }

    override suspend fun getMangaBySource(sourceId: String): List<MangaItem> =
        withContext(dispatchers.io) {
            mangaDao.getSummariesBySource(sourceId).map { it.toUiModel() }
        }

    override suspend fun upsertManga(request: MangaUpsertRequest): Long =
        withContext(dispatchers.io) {
            if (request.sourceId == MangaSource.LOCAL_SOURCE_ID) {
                sourceDao.insertIgnore(MangaSource.defaultLocalSource().toEntity())
            }
            mangaDao.upsertBySourceKey(request.toEntity())
        }

    override suspend fun updateReadingStatus(mangaId: Long, status: ReadingStatus) {
        withContext(dispatchers.io) {
            mangaDao.updateReadingStatus(
                mangaId = mangaId,
                status = status,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setFavorite(mangaId: Long, isFavorite: Boolean) {
        withContext(dispatchers.io) {
            mangaDao.updateFavorite(
                mangaId = mangaId,
                isFavorite = isFavorite,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setInLibrary(mangaId: Long, inLibrary: Boolean) {
        withContext(dispatchers.io) {
            mangaDao.updateInLibrary(
                mangaId = mangaId,
                inLibrary = inLibrary,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    override suspend fun countMangaBySource(sourceId: String): Int =
        withContext(dispatchers.io) {
            mangaDao.countBySource(sourceId)
        }

    override suspend fun getMangaIdsBySource(sourceId: String): List<Long> =
        withContext(dispatchers.io) {
            mangaDao.getIdsBySource(sourceId)
        }

    override suspend fun deleteMangaBySource(sourceId: String) {
        withContext(dispatchers.io) {
            mangaDao.deleteBySourceId(sourceId)
        }
    }

    override suspend fun deleteManga(mangaId: Long) {
        withContext(dispatchers.io) {
            mangaDao.deleteById(mangaId)
        }
    }

    override suspend fun purgeStaleBrowseCache(cutoffMillis: Long): Int =
        withContext(dispatchers.io) {
            mangaDao.purgeStaleBrowseCache(cutoffMillis)
        }
}
