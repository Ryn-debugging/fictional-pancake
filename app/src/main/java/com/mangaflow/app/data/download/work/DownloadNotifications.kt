package com.mangaflow.app.data.download.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.mangaflow.app.R

/**
 * Notification channel and builders for the background download foreground service.
 * Notifications never contain URLs, source IDs, or credentials.
 */
object DownloadNotifications {
    const val CHANNEL_ID: String = "downloads"
    const val ACTION_PAUSE: String = "com.mangaflow.app.action.DOWNLOAD_PAUSE"
    const val ACTION_CANCEL: String = "com.mangaflow.app.action.DOWNLOAD_CANCEL"
    const val EXTRA_CHAPTER_ID: String = "chapter_id"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.download_channel_description)
                setShowBadge(false)
            }
        )
    }

    fun foregroundInfo(
        context: Context,
        notificationId: Int,
        chapterId: Long,
        downloadedPages: Int,
        totalPages: Int
    ): ForegroundInfo {
        val notification = build(context, chapterId, downloadedPages, totalPages)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    fun build(
        context: Context,
        chapterId: Long,
        downloadedPages: Int,
        totalPages: Int
    ): Notification {
        ensureChannel(context)
        val indeterminate = totalPages <= 0
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.download_notification_title))
            .setContentText(
                if (indeterminate) {
                    context.getString(R.string.download_notification_preparing)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.download_notification_progress,
                        totalPages,
                        downloadedPages,
                        totalPages
                    )
                }
            )
            .setProgress(totalPages.coerceAtLeast(0), downloadedPages.coerceAtLeast(0), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(
                0,
                context.getString(R.string.download_action_pause),
                actionIntent(context, ACTION_PAUSE, chapterId)
            )
            .addAction(
                0,
                context.getString(R.string.download_action_cancel),
                actionIntent(context, ACTION_CANCEL, chapterId)
            )
            .build()
    }

    private fun actionIntent(context: Context, action: String, chapterId: Long): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_CHAPTER_ID, chapterId)
            setPackage(context.packageName)
        }
        val requestCode = (chapterId * 2 + if (action == ACTION_PAUSE) 0 else 1).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
