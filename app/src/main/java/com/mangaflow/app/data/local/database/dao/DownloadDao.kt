package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.mangaflow.app.data.local.database.entity.DownloadEntity
import com.mangaflow.app.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY created_at ASC, id ASC")
    fun observeAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE manga_id = :mangaId ORDER BY created_at ASC, id ASC")
    fun observeDownloadsForManga(mangaId: Long): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE chapter_id = :chapterId LIMIT 1")
    suspend fun getByChapterId(chapterId: Long): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Transaction
    suspend fun upsertForChapter(entity: DownloadEntity): Long {
        val existing = getByChapterId(entity.chapterId)
        return if (existing == null) {
            insert(entity)
        } else {
            update(
                entity.copy(
                    id = existing.id,
                    createdAt = existing.createdAt
                )
            )
            existing.id
        }
    }

    @Query(
        """
        UPDATE downloads
        SET status = :status,
            downloaded_pages = :downloadedPages,
            total_pages = :totalPages,
            destination_uri = :destinationUri,
            error_message = :errorMessage,
            updated_at = :updatedAt
        WHERE chapter_id = :chapterId
        """
    )
    suspend fun updateDownloadState(
        chapterId: Long,
        status: DownloadStatus,
        downloadedPages: Int,
        totalPages: Int,
        destinationUri: String?,
        errorMessage: String?,
        updatedAt: Long
    )

    @Query("UPDATE downloads SET attempt_count = :attemptCount WHERE chapter_id = :chapterId")
    suspend fun setAttemptCount(chapterId: Long, attemptCount: Int)

    @Query(
        """
        UPDATE downloads SET status = 'QUEUED', updated_at = :updatedAt
        WHERE status = 'DOWNLOADING'
        """
    )
    suspend fun resetStaleDownloading(updatedAt: Long): Int

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'DOWNLOADING') ORDER BY created_at ASC, id ASC")
    suspend fun getPendingOrdered(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status = 'PAUSED' ORDER BY created_at ASC, id ASC")
    suspend fun getPausedOrdered(): List<DownloadEntity>

    @Query("DELETE FROM downloads WHERE chapter_id = :chapterId")
    suspend fun deleteByChapterId(chapterId: Long)
}
