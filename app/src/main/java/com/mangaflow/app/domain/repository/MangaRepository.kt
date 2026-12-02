package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for unified local + online manga persistence and library observation.
 */
interface MangaRepository {
    fun observeLibraryManga(): Flow<List<MangaItem>>
    fun observeLibraryByCategory(categoryId: Long): Flow<List<MangaItem>>
    fun searchLibraryManga(query: String): Flow<List<MangaItem>>
    fun observeCollectionStats(): Flow<CollectionStats>
    fun observeMangaById(mangaId: Long): Flow<MangaItem?>
    suspend fun getMangaById(mangaId: Long): MangaItem?
    suspend fun getMangaIdBySourceKey(sourceId: String, sourceMangaKey: String): Long?
    suspend fun getMangaBySourceKey(sourceId: String, sourceMangaKey: String): MangaItem?
    suspend fun getMangaBySource(sourceId: String): List<MangaItem>
    suspend fun upsertManga(request: MangaUpsertRequest): Long
    suspend fun updateReadingStatus(mangaId: Long, status: ReadingStatus)
    suspend fun setFavorite(mangaId: Long, isFavorite: Boolean)
    suspend fun setInLibrary(mangaId: Long, inLibrary: Boolean)
    suspend fun countMangaBySource(sourceId: String): Int
    suspend fun getMangaIdsBySource(sourceId: String): List<Long>
    suspend fun deleteMangaBySource(sourceId: String)
    suspend fun deleteManga(mangaId: Long)
    suspend fun purgeStaleBrowseCache(cutoffMillis: Long): Int = 0
}
