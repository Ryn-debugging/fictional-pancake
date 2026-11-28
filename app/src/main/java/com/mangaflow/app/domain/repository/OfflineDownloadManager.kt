package com.mangaflow.app.domain.repository

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.DownloadItem
import kotlinx.coroutines.flow.Flow

/**
 * Aggregated storage footprint for offline downloaded chapters and cached cover thumbnails.
 */
data class StorageUsageSummary(
    val downloadedChaptersCount: Int = 0,
    val downloadsBytes: Long = 0L,
    val thumbnailCacheBytes: Long = 0L
) {
    val totalManagedBytes: Long
        get() = (downloadsBytes + thumbnailCacheBytes).coerceAtLeast(0L)
}

/**
 * Domain orchestrator managing offline chapter downloads, duplicate prevention,
 * pause/resume, cancel/retry/delete lifecycle, and local storage cleanup.
 */
interface OfflineDownloadManager {
    fun observeDownloads(): Flow<List<DownloadItem>>
    fun observeDownloadsForManga(mangaId: Long): Flow<List<DownloadItem>>
    fun observeStorageUsage(): Flow<StorageUsageSummary>
    suspend fun getStorageUsage(): StorageUsageSummary

    suspend fun enqueueChapterDownload(mangaId: Long, chapterId: Long): AppResult<DownloadItem>
    suspend fun pauseDownload(chapterId: Long): AppResult<DownloadItem?>
    suspend fun resumeDownload(chapterId: Long): AppResult<DownloadItem>
    suspend fun cancelDownload(chapterId: Long): AppResult<Unit>
    suspend fun retryDownload(chapterId: Long): AppResult<DownloadItem>
    suspend fun deleteDownloadedChapter(chapterId: Long): AppResult<Unit>
    suspend fun clearThumbnailCache(): AppResult<Long>
    suspend fun deleteAllDownloads(): AppResult<Unit>
}
