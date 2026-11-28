package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

/**
 * Foundational repository contract managing the offline download queue for authorized sources.
 */
interface DownloadRepository {
    suspend fun setAttemptCount(chapterId: Long, attemptCount: Int)
    suspend fun resetStaleDownloading(): Int
    suspend fun getPendingDownloads(): List<DownloadItem>
    suspend fun getPausedDownloads(): List<DownloadItem>

    fun observeAllDownloads(): Flow<List<DownloadItem>>
    fun observeDownloadsForManga(mangaId: Long): Flow<List<DownloadItem>>
    suspend fun getDownloadForChapter(chapterId: Long): DownloadItem?
    suspend fun enqueueDownload(mangaId: Long, chapterId: Long, totalPages: Int = 0): Long
    suspend fun updateDownloadProgress(
        chapterId: Long,
        status: DownloadStatus,
        downloadedPages: Int,
        totalPages: Int,
        destinationUri: String? = null,
        errorMessage: String? = null
    )
    suspend fun removeDownload(chapterId: Long)
}
