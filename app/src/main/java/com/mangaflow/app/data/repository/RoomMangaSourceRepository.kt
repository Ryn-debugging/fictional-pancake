package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.dao.MangaSourceDao
import com.mangaflow.app.data.mapper.toDomain
import com.mangaflow.app.data.mapper.toEntity
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.repository.MangaSourceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomMangaSourceRepository(
    private val sourceDao: MangaSourceDao,
    private val dispatchers: DispatcherProvider
) : MangaSourceRepository {

    override fun observeSources(onlyEnabled: Boolean): Flow<List<MangaSource>> {
        val flow = if (onlyEnabled) {
            sourceDao.observeEnabledSources()
        } else {
            sourceDao.observeAllSources()
        }
        return flow
            .map { list -> list.map { it.toDomain() } }
            .flowOn(dispatchers.io)
    }

    override suspend fun getAllSources(): List<MangaSource> =
        withContext(dispatchers.io) {
            sourceDao.getAllSourcesOnce().map { it.toDomain() }
        }

    override suspend fun getSourceById(sourceId: String): MangaSource? =
        withContext(dispatchers.io) {
            sourceDao.getById(sourceId)?.toDomain()
        }

    override suspend fun ensureLocalSourceRegistered() {
        withContext(dispatchers.io) {
            sourceDao.insertIgnore(MangaSource.defaultLocalSource().toEntity())
        }
    }

    override suspend fun upsertSource(source: MangaSource) {
        withContext(dispatchers.io) {
            sourceDao.saveSource(source.toEntity())
        }
    }

    override suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        withContext(dispatchers.io) {
            sourceDao.setSourceEnabled(sourceId, enabled)
        }
    }

    override suspend fun setSourceArchivedAndEnabled(sourceId: String, archived: Boolean, enabled: Boolean) {
        withContext(dispatchers.io) {
            sourceDao.setArchivedAndEnabled(sourceId, archived, enabled)
        }
    }

    override suspend fun deleteSource(sourceId: String) {
        withContext(dispatchers.io) {
            sourceDao.deleteById(sourceId)
        }
    }
}
