package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.MangaSource
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract managing registered manga sources (built-in Local Storage and future
 * authorized online providers).
 */
interface MangaSourceRepository {
    fun observeSources(onlyEnabled: Boolean = false): Flow<List<MangaSource>>
    suspend fun getAllSources(): List<MangaSource>
    suspend fun getSourceById(sourceId: String): MangaSource?
    suspend fun ensureLocalSourceRegistered()
    suspend fun upsertSource(source: MangaSource)
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)
    suspend fun setSourceArchivedAndEnabled(sourceId: String, archived: Boolean, enabled: Boolean)
    suspend fun deleteSource(sourceId: String)
}
