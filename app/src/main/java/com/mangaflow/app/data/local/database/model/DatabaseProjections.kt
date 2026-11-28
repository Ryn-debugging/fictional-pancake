package com.mangaflow.app.data.local.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation
import com.mangaflow.app.data.local.database.entity.CategoryEntity
import com.mangaflow.app.data.local.database.entity.ChapterEntity
import com.mangaflow.app.data.local.database.entity.MangaCategoryCrossRef
import com.mangaflow.app.data.local.database.entity.MangaEntity
import com.mangaflow.app.data.local.database.entity.ReadingProgressEntity

/**
 * Aggregated SQL row combining a [MangaEntity] with chapter counts and latest reading progress
 * in a single query without N+1 roundtrips.
 */
data class MangaSummaryCoreRow(
    @Embedded
    val manga: MangaEntity,

    @ColumnInfo(name = "total_chapters")
    val totalChapters: Int,

    @ColumnInfo(name = "read_chapters")
    val readChapters: Int,

    @ColumnInfo(name = "active_chapter_id")
    val activeChapterId: Long?,

    @ColumnInfo(name = "active_chapter_title")
    val activeChapterTitle: String?,

    @ColumnInfo(name = "current_page")
    val currentPage: Int,

    @ColumnInfo(name = "total_pages")
    val totalPages: Int,

    @ColumnInfo(name = "last_read_at")
    val lastReadAt: Long,

    @ColumnInfo(name = "source_name")
    val sourceName: String = "Local Storage"
)

/**
 * Full transactional Room relation pairing [MangaSummaryCoreRow] with its assigned [CategoryEntity] list.
 */
data class MangaSummaryWithCategories(
    @Embedded
    val summary: MangaSummaryCoreRow,

    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = MangaCategoryCrossRef::class,
            parentColumn = "manga_id",
            entityColumn = "category_id"
        )
    )
    val categories: List<CategoryEntity>
)

/**
 * Chapter row joined with optional [ReadingProgressEntity] fields.
 */
data class ChapterWithProgressRow(
    @Embedded
    val chapter: ChapterEntity,

    @ColumnInfo(name = "progress_current_page")
    val currentPage: Int,

    @ColumnInfo(name = "progress_total_pages")
    val progressTotalPages: Int,

    @ColumnInfo(name = "progress_is_completed")
    val isCompleted: Boolean
)

/**
 * Chronological reading history row joining [ReadingProgressEntity] with chapter title and manga summary.
 */
data class ReadingHistoryWithDetailRow(
    @Embedded(prefix = "rp_")
    val progress: ReadingProgressEntity,

    @ColumnInfo(name = "chapter_title")
    val chapterTitle: String,

    @Embedded
    val mangaSummary: MangaSummaryCoreRow
)

/**
 * Aggregate library counts returned in a single SQL query for the Home dashboard.
 */
data class CollectionStatsRow(
    @ColumnInfo(name = "total_titles")
    val totalTitles: Int,

    @ColumnInfo(name = "in_progress_count")
    val inProgressCount: Int,

    @ColumnInfo(name = "completed_count")
    val completedCount: Int,

    @ColumnInfo(name = "total_chapters_read")
    val totalChaptersRead: Int
)

/**
 * Category row paired with the number of library manga assigned to it.
 */
data class CategoryWithCountRow(
    @Embedded
    val category: CategoryEntity,

    @ColumnInfo(name = "manga_count")
    val mangaCount: Int
)
