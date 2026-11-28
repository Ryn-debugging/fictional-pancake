package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mangaflow.app.data.local.database.entity.WatchedFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchedFolderDao {
    @Query("SELECT * FROM watched_folders ORDER BY display_name ASC, id ASC")
    fun observeAll(): Flow<List<WatchedFolderEntity>>

    @Query("SELECT * FROM watched_folders ORDER BY display_name ASC, id ASC")
    suspend fun getAll(): List<WatchedFolderEntity>

    @Query("SELECT * FROM watched_folders WHERE tree_uri = :treeUri LIMIT 1")
    suspend fun getByTreeUri(treeUri: String): WatchedFolderEntity?

    @Query("SELECT * FROM watched_folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WatchedFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchedFolderEntity): Long

    @Query("UPDATE watched_folders SET is_enabled = :enabled WHERE id = :folderId")
    suspend fun setEnabled(folderId: Long, enabled: Boolean)

    @Query(
        """
        UPDATE watched_folders
        SET last_scanned_at = :scannedAtMillis,
            last_imported_count = :importedCount,
            last_error = :errorMessage
        WHERE id = :folderId
        """
    )
    suspend fun recordScanResult(
        folderId: Long,
        scannedAtMillis: Long,
        importedCount: Int,
        errorMessage: String?
    )

    @Query("DELETE FROM watched_folders WHERE id = :folderId")
    suspend fun deleteById(folderId: Long)
}
