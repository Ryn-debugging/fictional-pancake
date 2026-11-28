package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.Category
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for managing custom user categories and manga-category assignments.
 */
interface CategoryRepository {
    fun observeCategories(): Flow<List<Category>>
    fun observeCategoriesForManga(mangaId: Long): Flow<List<Category>>
    suspend fun createCategory(name: String, sortOrder: Int = 0): Long
    suspend fun renameCategory(categoryId: Long, newName: String)
    suspend fun deleteCategory(categoryId: Long)
    suspend fun setCategoriesForManga(mangaId: Long, categoryIds: Set<Long>)
    suspend fun addCategoriesToManga(mangaId: Long, categoryIds: Set<Long>) {
        setCategoriesForManga(mangaId, categoryIds)
    }
}
