package com.mangaflow.app.data.repository

import com.mangaflow.app.data.local.database.dao.WatchedFolderDao
import com.mangaflow.app.data.local.database.entity.WatchedFolderEntity
import com.mangaflow.app.domain.model.WatchedFolder
import com.mangaflow.app.domain.repository.WatchedFolderRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomWatchedFolderRepository(
    private val watchedFolderDao: WatchedFolderDao
) : WatchedFolderRepository {

    override fun observeWatchedFolders(): Flow<List<WatchedFolder>> =
        watchedFolderDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getAllWatchedFolders(): List<WatchedFolder> =
        watchedFolderDao.getAll().map { it.toDomain() }

    override suspend fun addOrUpdateWatchedFolder(
        treeUri: String,
        displayName: String
    ): WatchedFolder {
        val normalizedUri = treeUri.trim()
        val normalizedName = displayName.trim().ifBlank { "Local Folder" }
        val existing = watchedFolderDao.getByTreeUri(normalizedUri)
        val entity = if (existing != null) {
            existing.copy(
                displayName = normalizedName,
                isEnabled = true
            )
        } else {
            WatchedFolderEntity(
                treeUri = normalizedUri,
                displayName = normalizedName,
                isEnabled = true
            )
        }
        val rowId = watchedFolderDao.upsert(entity)
        val resolved = watchedFolderDao.getByTreeUri(normalizedUri)
            ?: watchedFolderDao.getById(rowId)
            ?: entity.copy(id = rowId)
        return resolved.toDomain()
    }

    override suspend fun setWatchedFolderEnabled(folderId: Long, enabled: Boolean) {
        watchedFolderDao.setEnabled(folderId = folderId, enabled = enabled)
    }

    override suspend fun recordScanResult(
        folderId: Long,
        scannedAtMillis: Long,
        importedCount: Int,
        errorMessage: String?
    ) {
        watchedFolderDao.recordScanResult(
            folderId = folderId,
            scannedAtMillis = scannedAtMillis,
            importedCount = importedCount,
            errorMessage = errorMessage
        )
    }

    override suspend fun removeWatchedFolder(folderId: Long) {
        watchedFolderDao.deleteById(folderId)
    }

    private fun WatchedFolderEntity.toDomain(): WatchedFolder = WatchedFolder(
        id = id,
        treeUri = treeUri,
        displayName = displayName,
        isEnabled = isEnabled,
        lastScannedAt = lastScannedAt,
        lastImportedCount = lastImportedCount,
        lastError = lastError
    )
}
