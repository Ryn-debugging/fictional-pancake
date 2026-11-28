package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.dao.DownloadDao
import com.mangaflow.app.data.local.database.entity.DownloadEntity
import com.mangaflow.app.data.mapper.toDomain
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomDownloadRepository(
    private val downloadDao: DownloadDao,
    private val dispatchers: DispatcherProvider
) : DownloadRepository {

    override fun observeAllDownloads(): Flow<List<DownloadItem>> =
        downloadDao.observeAllDownloads()
            .map { list -> list.map { it.toDomain() } }
            .flowOn(dispatchers.io)

    override fun observeDownloadsForManga(mangaId: Long): Flow<List<DownloadItem>> =
        downloadDao.observeDownloadsForManga(mangaId)
            .map { list -> list.map { it.toDomain() } }
            .flowOn(dispatchers.io)

    override suspend fun getDownloadForChapter(chapterId: Long): DownloadItem? =
        withContext(dispatchers.io) {
            downloadDao.getByChapterId(chapterId)?.toDomain()
        }

    override suspend fun enqueueDownload(mangaId: Long, chapterId: Long, totalPages: Int): Long =
        withContext(dispatchers.io) {
            val now = System.currentTimeMillis()
            downloadDao.upsertForChapter(
                DownloadEntity(
                    mangaId = mangaId,
                    chapterId = chapterId,
                    status = DownloadStatus.QUEUED,
                    downloadedPages = 0,
                    totalPages = totalPages.coerceAtLeast(0),
                    destinationUri = null,
                    errorMessage = null,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

    override suspend fun updateDownloadProgress(
        chapterId: Long,
        status: DownloadStatus,
        downloadedPages: Int,
        totalPages: Int,
        destinationUri: String?,
        errorMessage: String?
    ) {
        withContext(dispatchers.io) {
            downloadDao.updateDownloadState(
                chapterId = chapterId,
                status = status,
                downloadedPages = downloadedPages.coerceAtLeast(0),
                totalPages = totalPages.coerceAtLeast(0),
                destinationUri = destinationUri,
                errorMessage = errorMessage,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    override suspend fun setAttemptCount(chapterId: Long, attemptCount: Int) {
        withContext(dispatchers.io) {
            downloadDao.setAttemptCount(chapterId, attemptCount.coerceAtLeast(0))
        }
    }

    override suspend fun resetStaleDownloading(): Int = withContext(dispatchers.io) {
        downloadDao.resetStaleDownloading(System.currentTimeMillis())
    }

    override suspend fun getPendingDownloads(): List<DownloadItem> = withContext(dispatchers.io) {
        downloadDao.getPendingOrdered().map { it.toDomain() }
    }

    override suspend fun getPausedDownloads(): List<DownloadItem> = withContext(dispatchers.io) {
        downloadDao.getPausedOrdered().map { it.toDomain() }
    }

    override suspend fun removeDownload(chapterId: Long) {
        withContext(dispatchers.io) {
            downloadDao.deleteByChapterId(chapterId)
        }
    }
}
