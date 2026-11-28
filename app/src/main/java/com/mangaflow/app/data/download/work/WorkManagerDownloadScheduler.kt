package com.mangaflow.app.data.download.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mangaflow.app.data.download.DownloadScheduler
import java.util.concurrent.TimeUnit

/**
 * Production [DownloadScheduler] backed by WorkManager so downloads survive app/process death
 * and device reboot. Transient failures use exponential backoff.
 */
class WorkManagerDownloadScheduler(
    context: Context
) : DownloadScheduler {

    private val appContext = context.applicationContext

    private fun workManager(): WorkManager = WorkManager.getInstance(appContext)

    override fun schedule(mangaId: Long, chapterId: Long, wifiOnly: Boolean, replaceExisting: Boolean) {
        val request = OneTimeWorkRequestBuilder<ChapterDownloadWorker>()
            .setInputData(
                workDataOf(
                    ChapterDownloadWorker.KEY_MANGA_ID to mangaId,
                    ChapterDownloadWorker.KEY_CHAPTER_ID to chapterId
                )
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                    )
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .addTag(ChapterDownloadWorker.TAG)
            .build()
        workManager().enqueueUniqueWork(
            ChapterDownloadWorker.uniqueWorkName(chapterId),
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    override fun cancel(chapterId: Long) {
        workManager().cancelUniqueWork(ChapterDownloadWorker.uniqueWorkName(chapterId))
    }

    override fun cancelAll() {
        workManager().cancelAllWorkByTag(ChapterDownloadWorker.TAG)
    }

    private companion object {
        const val BACKOFF_SECONDS: Long = 15L
    }
}
