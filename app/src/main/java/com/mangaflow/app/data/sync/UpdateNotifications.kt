package com.mangaflow.app.data.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mangaflow.app.MainActivity
import com.mangaflow.app.R

/**
 * Safe notification helper posting grouped new-chapter update alerts without leaking source URLs,
 * API credentials, or session cookies.
 */
object UpdateNotifications {
    const val CHANNEL_ID: String = "library_updates"
    const val NOTIFICATION_ID: Int = 5_001
    const val ACTION_REQUIRED_NOTIFICATION_ID: Int = 5_002

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_library_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_library_updates_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun notifyNewChapters(
        context: Context,
        newChaptersCount: Int,
        updatedTitles: List<String>
    ) {
        if (newChaptersCount <= 0) return
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanTitles = updatedTitles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val bodyText = when {
            cleanTitles.isEmpty() -> "$newChaptersCount new chapter(s) detected in your library."
            cleanTitles.size == 1 -> "${cleanTitles.first()}: $newChaptersCount new chapter(s)."
            else -> {
                val preview = cleanTitles.take(3).joinToString(", ")
                val suffix = if (cleanTitles.size > 3) " +${cleanTitles.size - 3} more" else ""
                "$newChaptersCount new chapter(s) in $preview$suffix."
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("MangaFlow Library Updates")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; keep background update state silent.
        }
    }

    fun notifySourceActionRequired(
        context: Context,
        affectedSources: List<String>,
        detailMessage: String
    ) {
        if (affectedSources.isEmpty()) return
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ACTION_REQUIRED_NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanSources = affectedSources.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val sourceList = cleanSources.take(3).joinToString(", ")
        val extra = if (cleanSources.size > 3) " +${cleanSources.size - 3} more" else ""
        val cleanReason = detailMessage.trim().take(120)
        val bodyText = buildString {
            append("Source login or verification required for ")
            append(sourceList)
            append(extra)
            if (cleanReason.isNotEmpty()) {
                append(": ")
                append(cleanReason)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("MangaFlow Source Sync Paused")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            NotificationManagerCompat.from(context).notify(ACTION_REQUIRED_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; keep background update state silent.
        }
    }
}
