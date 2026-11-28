package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.dao.CategoryDao
import com.mangaflow.app.data.mapper.toDomain
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomCategoryRepository(
    private val categoryDao: CategoryDao,
    private val dispatchers: DispatcherProvider
) : CategoryRepository {

    override fun observeCategories(): Flow<List<Category>> =
        categoryDao.observeCategoriesWithCount()
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(dispatchers.io)

    override fun observeCategoriesForManga(mangaId: Long): Flow<List<Category>> =
        categoryDao.observeCategoriesForManga(mangaId)
            .map { list -> list.map { it.toDomain() } }
            .flowOn(dispatchers.io)

    override suspend fun createCategory(name: String, sortOrder: Int): Long =
        withContext(dispatchers.io) {
            categoryDao.createOrGetCategory(
                name = name,
                sortOrder = sortOrder,
                createdAt = System.currentTimeMillis()
            )
        }

    override suspend fun renameCategory(categoryId: Long, newName: String) {
        withContext(dispatchers.io) {
            val trimmed = newName.trim()
            require(trimmed.isNotEmpty()) { "Category name must not be blank" }
            categoryDao.renameCategory(categoryId, trimmed)
        }
    }

    override suspend fun deleteCategory(categoryId: Long) {
        withContext(dispatchers.io) {
            categoryDao.deleteCategoryById(categoryId)
        }
    }

    override suspend fun setCategoriesForManga(mangaId: Long, categoryIds: Set<Long>) {
        withContext(dispatchers.io) {
            categoryDao.replaceCategoriesForManga(mangaId, categoryIds)
        }
    }

    override suspend fun addCategoriesToManga(mangaId: Long, categoryIds: Set<Long>) {
        withContext(dispatchers.io) {
            categoryDao.addCategoriesToManga(mangaId, categoryIds)
        }
    }
}
