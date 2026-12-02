package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.mangaflow.app.data.local.database.entity.MangaEntity
import com.mangaflow.app.data.local.database.model.CollectionStatsRow
import com.mangaflow.app.data.local.database.model.MangaSummaryWithCategories
import com.mangaflow.app.domain.model.ReadingStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: MangaEntity): Long

    @Update
    suspend fun update(entity: MangaEntity)

    @Query("SELECT * FROM manga WHERE source_id = :sourceId AND source_manga_key = :sourceMangaKey LIMIT 1")
    suspend fun getEntityBySourceKey(sourceId: String, sourceMangaKey: String): MangaEntity?

    @Query("SELECT id FROM manga WHERE source_id = :sourceId AND source_manga_key = :sourceMangaKey LIMIT 1")
    suspend fun getIdBySourceKey(sourceId: String, sourceMangaKey: String): Long?

    /**
     * Non-destructively inserts or updates a manga by ([MangaEntity.sourceId], [MangaEntity.sourceMangaKey])
     * without triggering ON DELETE CASCADE on child chapters or reading progress.
     */
    @Transaction
    suspend fun upsertBySourceKey(entity: MangaEntity): Long {
        val existing = getEntityBySourceKey(entity.sourceId, entity.sourceMangaKey)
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
    @Query(
        """
        SELECT m.*,
            (SELECT COUNT(*) FROM chapters c WHERE c.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress rp WHERE rp.manga_id = m.id AND rp.is_completed = 1) AS read_chapters,
            (SELECT rp.chapter_id FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_id,
            (SELECT c.title FROM reading_progress rp INNER JOIN chapters c ON c.id = rp.chapter_id WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_title,
            COALESCE((SELECT rp.current_page FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS current_page,
            COALESCE((SELECT rp.total_pages FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS total_pages,
            COALESCE((SELECT MAX(rp.last_read_at) FROM reading_progress rp WHERE rp.manga_id = m.id), 0) AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM manga m
        WHERE m.in_library = 1
        ORDER BY last_read_at DESC, m.date_added DESC, m.id DESC
        """
    )
    fun observeLibrarySummaries(): Flow<List<MangaSummaryWithCategories>>

    @Transaction
    @Query(
        """
        SELECT m.*,
            (SELECT COUNT(*) FROM chapters c WHERE c.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress rp WHERE rp.manga_id = m.id AND rp.is_completed = 1) AS read_chapters,
            (SELECT rp.chapter_id FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_id,
            (SELECT c.title FROM reading_progress rp INNER JOIN chapters c ON c.id = rp.chapter_id WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_title,
            COALESCE((SELECT rp.current_page FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS current_page,
            COALESCE((SELECT rp.total_pages FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS total_pages,
            COALESCE((SELECT MAX(rp.last_read_at) FROM reading_progress rp WHERE rp.manga_id = m.id), 0) AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM manga m
        INNER JOIN manga_categories mc ON mc.manga_id = m.id
        WHERE m.in_library = 1 AND mc.category_id = :categoryId
        ORDER BY last_read_at DESC, m.date_added DESC
        """
    )
    fun observeLibrarySummariesByCategory(categoryId: Long): Flow<List<MangaSummaryWithCategories>>

    @Transaction
    @Query(
        """
        SELECT m.*,
            (SELECT COUNT(*) FROM chapters c WHERE c.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress rp WHERE rp.manga_id = m.id AND rp.is_completed = 1) AS read_chapters,
            (SELECT rp.chapter_id FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_id,
            (SELECT c.title FROM reading_progress rp INNER JOIN chapters c ON c.id = rp.chapter_id WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_title,
            COALESCE((SELECT rp.current_page FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS current_page,
            COALESCE((SELECT rp.total_pages FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS total_pages,
            COALESCE((SELECT MAX(rp.last_read_at) FROM reading_progress rp WHERE rp.manga_id = m.id), 0) AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM manga m
        WHERE m.in_library = 1
          AND (
            :query = ''
            OR m.title LIKE '%' || :query || '%'
            OR m.author LIKE '%' || :query || '%'
            OR m.description LIKE '%' || :query || '%'
            OR EXISTS (
                SELECT 1 FROM manga_categories mc
                INNER JOIN categories cat ON cat.id = mc.category_id
                WHERE mc.manga_id = m.id AND cat.name LIKE '%' || :query || '%'
            )
          )
        ORDER BY m.title COLLATE NOCASE ASC
        """
    )
    fun searchLibrarySummaries(query: String): Flow<List<MangaSummaryWithCategories>>

    @Transaction
    @Query(
        """
        SELECT m.*,
            (SELECT COUNT(*) FROM chapters c WHERE c.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress rp WHERE rp.manga_id = m.id AND rp.is_completed = 1) AS read_chapters,
            (SELECT rp.chapter_id FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_id,
            (SELECT c.title FROM reading_progress rp INNER JOIN chapters c ON c.id = rp.chapter_id WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_title,
            COALESCE((SELECT rp.current_page FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS current_page,
            COALESCE((SELECT rp.total_pages FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS total_pages,
            COALESCE((SELECT MAX(rp.last_read_at) FROM reading_progress rp WHERE rp.manga_id = m.id), 0) AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM manga m
        WHERE m.id = :mangaId
        LIMIT 1
        """
    )
    fun observeSummaryById(mangaId: Long): Flow<MangaSummaryWithCategories?>

    @Transaction
    @Query(
        """
        SELECT m.*,
            (SELECT COUNT(*) FROM chapters c WHERE c.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress rp WHERE rp.manga_id = m.id AND rp.is_completed = 1) AS read_chapters,
            (SELECT rp.chapter_id FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_id,
            (SELECT c.title FROM reading_progress rp INNER JOIN chapters c ON c.id = rp.chapter_id WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_title,
            COALESCE((SELECT rp.current_page FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS current_page,
            COALESCE((SELECT rp.total_pages FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS total_pages,
            COALESCE((SELECT MAX(rp.last_read_at) FROM reading_progress rp WHERE rp.manga_id = m.id), 0) AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM manga m
        WHERE m.id = :mangaId
        LIMIT 1
        """
    )
    suspend fun getSummaryById(mangaId: Long): MangaSummaryWithCategories?

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM manga WHERE in_library = 1) AS total_titles,
            (SELECT COUNT(*) FROM manga WHERE in_library = 1 AND reading_status = 'READING') AS in_progress_count,
            (SELECT COUNT(*) FROM manga WHERE in_library = 1 AND reading_status = 'COMPLETED') AS completed_count,
            (SELECT COUNT(*) FROM reading_progress rp INNER JOIN manga m ON m.id = rp.manga_id WHERE m.in_library = 1 AND rp.is_completed = 1) AS total_chapters_read
        """
    )
    fun observeCollectionStats(): Flow<CollectionStatsRow>

    @Transaction
    @Query(
        """
        SELECT m.*,
            (SELECT COUNT(*) FROM chapters c WHERE c.manga_id = m.id) AS total_chapters,
            (SELECT COUNT(*) FROM reading_progress rp WHERE rp.manga_id = m.id AND rp.is_completed = 1) AS read_chapters,
            (SELECT rp.chapter_id FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_id,
            (SELECT c.title FROM reading_progress rp INNER JOIN chapters c ON c.id = rp.chapter_id WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1) AS active_chapter_title,
            COALESCE((SELECT rp.current_page FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS current_page,
            COALESCE((SELECT rp.total_pages FROM reading_progress rp WHERE rp.manga_id = m.id ORDER BY rp.last_read_at DESC LIMIT 1), 0) AS total_pages,
            COALESCE((SELECT MAX(rp.last_read_at) FROM reading_progress rp WHERE rp.manga_id = m.id), 0) AS last_read_at,
            COALESCE((SELECT ms.name FROM manga_sources ms WHERE ms.source_id = m.source_id LIMIT 1), m.source_id) AS source_name
        FROM manga m
        WHERE m.source_id = :sourceId
        ORDER BY m.title COLLATE NOCASE ASC, m.id ASC
        """
    )
    suspend fun getSummariesBySource(sourceId: String): List<MangaSummaryWithCategories>

    @Query("SELECT * FROM manga ORDER BY id ASC")
    suspend fun getAllEntities(): List<MangaEntity>

    @Query("UPDATE manga SET reading_status = :status, updated_at = :updatedAt WHERE id = :mangaId")
    suspend fun updateReadingStatus(mangaId: Long, status: ReadingStatus, updatedAt: Long)

    @Query("UPDATE manga SET is_favorite = :isFavorite, updated_at = :updatedAt WHERE id = :mangaId")
    suspend fun updateFavorite(mangaId: Long, isFavorite: Boolean, updatedAt: Long)

    @Query("UPDATE manga SET in_library = :inLibrary, updated_at = :updatedAt WHERE id = :mangaId")
    suspend fun updateInLibrary(mangaId: Long, inLibrary: Boolean, updatedAt: Long)

    @Query("SELECT COUNT(*) FROM manga WHERE source_id = :sourceId")
    suspend fun countBySource(sourceId: String): Int

    @Query("SELECT id FROM manga WHERE source_id = :sourceId")
    suspend fun getIdsBySource(sourceId: String): List<Long>

    @Query("DELETE FROM manga WHERE source_id = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)

    @Query("DELETE FROM manga WHERE id = :mangaId")
    suspend fun deleteById(mangaId: Long)

    /**
     * Removes stale browse-cached manga (`in_library = 0`) older than [cutoffMillis] that have
     * neither reading progress nor download records, preventing unbounded DB growth from catalog browsing.
     */
    @Query(
        """
        DELETE FROM manga
        WHERE in_library = 0
          AND updated_at < :cutoffMillis
          AND NOT EXISTS (SELECT 1 FROM reading_progress rp WHERE rp.manga_id = manga.id)
          AND NOT EXISTS (
              SELECT 1 FROM downloads d
              INNER JOIN chapters c ON c.id = d.chapter_id
              WHERE c.manga_id = manga.id
          )
        """
    )
    suspend fun purgeStaleBrowseCache(cutoffMillis: Long): Int
}
