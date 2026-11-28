package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.mangaflow.app.data.local.database.entity.ChapterEntity
import com.mangaflow.app.data.local.database.model.ChapterWithProgressRow
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ChapterEntity): Long

    @Update
    suspend fun update(entity: ChapterEntity)

    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId AND source_chapter_key = :sourceChapterKey LIMIT 1")
    suspend fun getEntityBySourceKey(mangaId: Long, sourceChapterKey: String): ChapterEntity?

    /**
     * Non-destructively inserts or updates a chapter by ([ChapterEntity.mangaId], [ChapterEntity.sourceChapterKey])
     * preserving the existing chapter ID so reading progress and download entries remain intact.
     */
    @Transaction
    suspend fun upsertBySourceKey(entity: ChapterEntity): Long {
        val existing = getEntityBySourceKey(entity.mangaId, entity.sourceChapterKey)
        return if (existing == null) {
            insert(entity)
        } else {
            update(
                entity.copy(
                    id = existing.id,
                    dateAdded = existing.dateAdded
                )
            )
            existing.id
        }
    }

    @Transaction
    suspend fun upsertChaptersBySourceKey(entities: List<ChapterEntity>): List<Long> =
        entities.map { upsertBySourceKey(it) }

    @Query(
        """
        SELECT c.*,
            COALESCE(rp.current_page, 0) AS progress_current_page,
            COALESCE(rp.total_pages, c.page_count) AS progress_total_pages,
            COALESCE(rp.is_completed, 0) AS progress_is_completed
        FROM chapters c
        LEFT JOIN reading_progress rp ON rp.chapter_id = c.id
        WHERE c.manga_id = :mangaId
        ORDER BY c.chapter_number ASC, c.id ASC
        """
    )
    fun observeChaptersWithProgress(mangaId: Long): Flow<List<ChapterWithProgressRow>>

    @Query(
        """
        SELECT c.*,
            COALESCE(rp.current_page, 0) AS progress_current_page,
            COALESCE(rp.total_pages, c.page_count) AS progress_total_pages,
            COALESCE(rp.is_completed, 0) AS progress_is_completed
        FROM chapters c
        LEFT JOIN reading_progress rp ON rp.chapter_id = c.id
        WHERE c.id = :chapterId
        LIMIT 1
        """
    )
    suspend fun getChapterWithProgressById(chapterId: Long): ChapterWithProgressRow?

    @Query(
        """
        SELECT c.*,
            COALESCE(rp.current_page, 0) AS progress_current_page,
            COALESCE(rp.total_pages, c.page_count) AS progress_total_pages,
            COALESCE(rp.is_completed, 0) AS progress_is_completed
        FROM chapters c
        LEFT JOIN reading_progress rp ON rp.chapter_id = c.id
        WHERE c.manga_id = :mangaId AND c.source_chapter_key = :sourceChapterKey
        LIMIT 1
        """
    )
    suspend fun getChapterWithProgressBySourceKey(
        mangaId: Long,
        sourceChapterKey: String
    ): ChapterWithProgressRow?

    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY chapter_number ASC, id ASC")
    suspend fun getEntitiesForManga(mangaId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters ORDER BY manga_id ASC, chapter_number ASC, id ASC")
    suspend fun getAllEntities(): List<ChapterEntity>

    @Query("DELETE FROM chapters WHERE id = :chapterId")
    suspend fun deleteById(chapterId: Long)
}
