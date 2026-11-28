package com.mangaflow.app.data.download.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mangaflow.app.MangaFlowApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles Pause/Cancel notification actions for the background download foreground service.
 * Not exported; only reachable through the app's own immutable [android.app.PendingIntent]s.
 */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val chapterId = intent.getLongExtra(DownloadNotifications.EXTRA_CHAPTER_ID, -1L)
        if (chapterId <= 0L) return
        val app = context.applicationContext as? MangaFlowApplication ?: return
        val manager = app.container.offlineDownloadManager
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    DownloadNotifications.ACTION_PAUSE -> manager.pauseDownload(chapterId)
                    DownloadNotifications.ACTION_CANCEL -> manager.cancelDownload(chapterId)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
