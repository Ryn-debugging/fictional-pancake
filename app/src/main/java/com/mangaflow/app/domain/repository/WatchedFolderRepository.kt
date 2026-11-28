package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.WatchedFolder
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract managing persisted SAF folders monitored for new local comics.
 */
interface WatchedFolderRepository {
    fun observeWatchedFolders(): Flow<List<WatchedFolder>>
    suspend fun getAllWatchedFolders(): List<WatchedFolder>
    suspend fun addOrUpdateWatchedFolder(treeUri: String, displayName: String): WatchedFolder
    suspend fun setWatchedFolderEnabled(folderId: Long, enabled: Boolean)
    suspend fun recordScanResult(
        folderId: Long,
        scannedAtMillis: Long,
        importedCount: Int,
        errorMessage: String?
    )
    suspend fun removeWatchedFolder(folderId: Long)
}
