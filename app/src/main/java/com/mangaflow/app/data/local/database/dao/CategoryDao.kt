package com.mangaflow.app.data.local.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.mangaflow.app.data.local.database.entity.CategoryEntity
import com.mangaflow.app.data.local.database.entity.MangaCategoryCrossRef
import com.mangaflow.app.data.local.database.model.CategoryWithCountRow
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    @Query(
        """
        SELECT cat.*,
            (SELECT COUNT(*) FROM manga_categories mc
             INNER JOIN manga m ON m.id = mc.manga_id
             WHERE mc.category_id = cat.id AND m.in_library = 1) AS manga_count
        FROM categories cat
        ORDER BY cat.sort_order ASC, cat.name COLLATE NOCASE ASC
        """
    )
    fun observeCategoriesWithCount(): Flow<List<CategoryWithCountRow>>

    @Query(
        """
        SELECT cat.* FROM categories cat
        INNER JOIN manga_categories mc ON mc.category_id = cat.id
        WHERE mc.manga_id = :mangaId
        ORDER BY cat.sort_order ASC, cat.name COLLATE NOCASE ASC
        """
    )
    fun observeCategoriesForManga(mangaId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getByNameIgnoreCase(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(entity: CategoryEntity): Long

    @Transaction
    suspend fun createOrGetCategory(name: String, sortOrder: Int, createdAt: Long): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Category name must not be blank" }
        val existing = getByNameIgnoreCase(trimmed)
        return existing?.id ?: insertCategory(
            CategoryEntity(
                name = trimmed,
                sortOrder = sortOrder,
                createdAt = createdAt
            )
        )
    }

    @Query("UPDATE categories SET name = :newName WHERE id = :categoryId")
    suspend fun renameCategory(categoryId: Long, newName: String)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategoryById(categoryId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(refs: List<MangaCategoryCrossRef>)

    @Query("DELETE FROM manga_categories WHERE manga_id = :mangaId")
    suspend fun clearCategoriesForManga(mangaId: Long)

    @Query("SELECT * FROM categories ORDER BY sort_order ASC, name COLLATE NOCASE ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query(
        """
        SELECT cat.* FROM categories cat
        INNER JOIN manga_categories mc ON mc.category_id = cat.id
        WHERE mc.manga_id = :mangaId
        ORDER BY cat.sort_order ASC, cat.name COLLATE NOCASE ASC
        """
    )
    suspend fun getCategoriesForMangaSync(mangaId: Long): List<CategoryEntity>

    @Transaction
    suspend fun addCategoriesToManga(mangaId: Long, categoryIds: Set<Long>) {
        if (categoryIds.isNotEmpty()) {
            insertCrossRefs(
                categoryIds.map { categoryId ->
                    MangaCategoryCrossRef(mangaId = mangaId, categoryId = categoryId)
                }
            )
        }
    }

    @Transaction
    suspend fun replaceCategoriesForManga(mangaId: Long, categoryIds: Set<Long>) {
        clearCategoriesForManga(mangaId)
        if (categoryIds.isNotEmpty()) {
            insertCrossRefs(
                categoryIds.map { categoryId ->
                    MangaCategoryCrossRef(mangaId = mangaId, categoryId = categoryId)
                }
            )
        }
    }
}
