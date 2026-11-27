package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.mangaflow.app.data.local.database.entity.MangaSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaSourceDao {

    @Query("SELECT * FROM manga_sources ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    fun observeAllSources(): Flow<List<MangaSourceEntity>>

    @Query("SELECT * FROM manga_sources WHERE is_enabled = 1 ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    fun observeEnabledSources(): Flow<List<MangaSourceEntity>>

    @Query("SELECT * FROM manga_sources WHERE source_id = :sourceId LIMIT 1")
    suspend fun getById(sourceId: String): MangaSourceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: MangaSourceEntity): Long

    @Update
    suspend fun update(entity: MangaSourceEntity)

    @Transaction
    suspend fun saveSource(entity: MangaSourceEntity) {
        val existing = getById(entity.sourceId)
        if (existing == null) {
            insertIgnore(entity)
        } else {
            update(entity.copy(createdAt = existing.createdAt))
        }
    }

    @Query("UPDATE manga_sources SET is_enabled = :enabled WHERE source_id = :sourceId")
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)
}
