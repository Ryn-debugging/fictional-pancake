package com.mangaflow.app.data.download.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.mangaflow.app.MangaFlowApplication
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.download.DownloadRunOutcome
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Runs one queued chapter download as expedited-style foreground work (`dataSync`).
 * Credentials are resolved at execution time from the encrypted store; nothing sensitive is
 * placed in WorkManager input data.
 */
class ChapterDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val mangaId: Long = inputData.getLong(KEY_MANGA_ID, -1L)
    private val chapterId: Long = inputData.getLong(KEY_CHAPTER_ID, -1L)

    override suspend fun getForegroundInfo(): ForegroundInfo =
        DownloadNotifications.foregroundInfo(
            context = applicationContext,
            notificationId = notificationIdFor(chapterId),
            chapterId = chapterId,
            downloadedPages = 0,
            totalPages = 0
        )

    override suspend fun doWork(): Result {
        if (mangaId <= 0L || chapterId <= 0L) return Result.failure()
        val app = applicationContext as? MangaFlowApplication ?: return Result.failure()
        val container = app.container
        val manager = container.offlineDownloadManager as? DefaultOfflineDownloadManager
            ?: return Result.failure()

        // Foreground promotion can be refused (e.g., notifications blocked); the download itself
        // keeps running as regular WorkManager work in that case.
        runCatching { setForeground(getForegroundInfo()) }

        return coroutineScope {
            val progressJob = launch {
                container.downloadRepository.observeAllDownloads()
                    .map { list -> list.firstOrNull { it.chapterId == chapterId } }
                    .collect { item ->
                        if (item != null && item.totalPages > 0) {
                            runCatching {
                                setForeground(
                                    DownloadNotifications.foregroundInfo(
                                        context = applicationContext,
                                        notificationId = notificationIdFor(chapterId),
                                        chapterId = chapterId,
                                        downloadedPages = item.downloadedPages,
                                        totalPages = item.totalPages
                                    )
                                )
                            }
                        }
                    }
            }
            try {
                when (manager.runQueuedDownload(mangaId, chapterId)) {
                    DownloadRunOutcome.DONE -> Result.success()
                    DownloadRunOutcome.RETRY -> Result.retry()
                }
            } finally {
                progressJob.cancel()
            }
        }
    }

    companion object {
        const val KEY_MANGA_ID: String = "manga_id"
        const val KEY_CHAPTER_ID: String = "chapter_id"
        const val TAG: String = "chapter_download"

        fun uniqueWorkName(chapterId: Long): String = "download_chapter_$chapterId"

        fun notificationIdFor(chapterId: Long): Int = 4_000 + (chapterId % 100_000L).toInt()
    }
}
