package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.mangaflow.app.data.local.database.entity.ReadingProgressEntity
import com.mangaflow.app.data.local.database.model.ReadingHistoryWithDetailRow
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingProgressDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ReadingProgressEntity): Long

    @Update
    suspend fun update(entity: ReadingProgressEntity)

    @Query("SELECT * FROM reading_progress WHERE chapter_id = :chapterId LIMIT 1")
    suspend fun getByChapterId(chapterId: Long): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE chapter_id = :chapterId LIMIT 1")
    fun observeByChapterId(chapterId: Long): Flow<ReadingProgressEntity?>

    @Transaction
    suspend fun saveProgress(entity: ReadingProgressEntity): Long {
        val existing = getByChapterId(entity.chapterId)
        return if (existing == null) {
            insert(entity)
        } else {
            update(entity.copy(id = existing.id))
            existing.id
        }
    }

    @Query(
        """
        SELECT
            rp.id AS rp_id,
            rp.manga_id AS rp_manga_id,
            rp.chapter_id AS rp_chapter_id,
            rp.current_page AS rp_current_page,
            rp.total_pages AS rp_total_pages,
            rp.scroll_offset AS rp_scroll_offset,
            rp.is_completed AS rp_is_completed,
            rp.last_read_at AS rp_last_read_at,
            c.title AS chapter_title,
            m.*,
            (SELECT COUNT(*) FROM chapters ch WHERE ch.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress r2 WHERE r2.manga_id = m.id AND r2.is_completed = 1) AS read_chapters,
            rp.chapter_id AS active_chapter_id,
            c.title AS active_chapter_title,
            rp.current_page AS current_page,
            rp.total_pages AS total_pages,
            rp.last_read_at AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM reading_progress rp
        INNER JOIN chapters c ON c.id = rp.chapter_id
        INNER JOIN manga m ON m.id = rp.manga_id
        ORDER BY rp.last_read_at DESC, rp.id DESC
        LIMIT :limit
        """
    )
    fun observeRecentHistory(limit: Int = 50): Flow<List<ReadingHistoryWithDetailRow>>

    @Query("SELECT * FROM reading_progress ORDER BY last_read_at DESC, id DESC")
    fun observeAllProgress(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress ORDER BY last_read_at DESC, id DESC")
    suspend fun getAllProgress(): List<ReadingProgressEntity>

    @Query("DELETE FROM reading_progress WHERE chapter_id = :chapterId")
    suspend fun deleteByChapterId(chapterId: Long)

    @Query("DELETE FROM reading_progress WHERE manga_id = :mangaId")
    suspend fun deleteForManga(mangaId: Long)

    @Query("DELETE FROM reading_progress")
    suspend fun deleteAll()

    @Transaction
    suspend fun saveProgressBatch(entities: List<ReadingProgressEntity>) {
        entities.forEach { saveProgress(it) }
    }

    @Transaction
    suspend fun deleteByChapterIds(chapterIds: List<Long>) {
        chapterIds.forEach { deleteByChapterId(it) }
    }
}
