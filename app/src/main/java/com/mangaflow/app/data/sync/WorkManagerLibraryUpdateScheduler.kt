package com.mangaflow.app.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed [LibraryUpdateScheduler] scheduling periodic background library & SAF
 * watched-folder scans with battery/network constraints.
 */
class WorkManagerLibraryUpdateScheduler(
    context: Context
) : LibraryUpdateScheduler {

    private val appContext = context.applicationContext

    private fun workManager(): WorkManager = WorkManager.getInstance(appContext)

    override fun applySchedule(intervalHours: Int, wifiOnly: Boolean) {
        if (intervalHours !in SUPPORTED_INTERVALS) {
            cancelPeriodic()
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<LibraryUpdateWorker>(
            intervalHours.toLong(),
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .addTag(PERIODIC_WORK_TAG)
            .build()

        workManager().enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    override fun triggerImmediateCheck(wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .build()

        val request = OneTimeWorkRequestBuilder<LibraryUpdateWorker>()
            .setConstraints(constraints)
            .addTag(IMMEDIATE_WORK_TAG)
            .build()

        workManager().enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    override fun cancelPeriodic() {
        workManager().cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK_NAME: String = "mangaflow_library_periodic_sync"
        const val UNIQUE_IMMEDIATE_WORK_NAME: String = "mangaflow_library_immediate_sync"
        const val PERIODIC_WORK_TAG: String = "library_periodic_sync"
        const val IMMEDIATE_WORK_TAG: String = "library_immediate_sync"
        private val SUPPORTED_INTERVALS = setOf(12, 24)
    }
}
